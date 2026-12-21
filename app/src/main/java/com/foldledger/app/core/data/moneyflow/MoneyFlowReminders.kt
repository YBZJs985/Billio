package com.foldledger.app.core.data.moneyflow

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.MainActivity
import com.foldledger.app.R
import com.foldledger.app.core.data.subscriptions.parseReminderDays
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.model.MoneyFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class MoneyFlowReminderCandidate(
    val summary: MoneyFlowItemSummary,
    val leadDays: Int,
    val triggerAt: Instant
) {
    val deliveryKey: String get() = "${summary.item.notificationKey}/${summary.item.dueDay}/$leadDays"
    val notificationTag: String get() = "money_flow:${summary.item.notificationKey}:${summary.item.dueDay}"
}

internal fun computeMoneyFlowReminderCandidates(
    items: List<MoneyFlowItemSummary>,
    now: Instant,
    zone: ZoneId
): List<MoneyFlowReminderCandidate> {
    val today = now.atZone(zone).toLocalDate()
    return items.filter { summary ->
        val dueDay = summary.item.dueDay
        !summary.status.isClosed &&
            summary.remainingMinor > 0L &&
            summary.item.reminderEnabled &&
            dueDay != null &&
            LocalDate.ofEpochDay(dueDay) >= today
    }.flatMap { summary ->
        val dueDate = LocalDate.ofEpochDay(summary.item.dueDay!!)
        val days = parseReminderDays(summary.item.reminderDays).orEmpty().ifEmpty { listOf(0) }
        days.map { lead ->
            val scheduledDay = dueDate.minusDays(lead.toLong())
            val triggerAt = scheduledDay.atStartOfDay()
                .plusMinutes(summary.item.reminderMinute.toLong())
                .atZone(zone)
                .toInstant()
            MoneyFlowReminderCandidate(summary, lead, triggerAt)
        }
    }
}

/**
 * 复用 Billio 既有本地非精确闹钟与系统通知机制的「款项往来」到期提醒调度器：
 * - 支持到期前提醒与到期当天提醒；
 * - 款项结清、取消、关闭提醒或删除后自动撤销通知与闹钟；
 * - 响应重启、时间、时区与日期变更自动重算。
 */
internal class MoneyFlowReminderScheduler(
    private val context: Context,
    private val db: FoldLedgerDatabase,
    private val clock: Clock = Clock.systemUTC()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val platformNotifications = context.getSystemService(NotificationManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)
    private val prefs = context.getSharedPreferences("money_flow_reminders", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val alarm by lazy {
        PendingIntent.getBroadcast(
            context,
            4091,
            Intent(context, MoneyFlowReminderReceiver::class.java).setAction(ALARM_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private var observing = false

    @Synchronized
    fun start() {
        if (observing) return
        observing = true
        ensureChannel()
        scope.launch {
            val dao = db.moneyFlowDao()
            combine(
                dao.observeAllItems(),
                dao.observeAllSettlements(),
                dao.observeAllAllocations()
            ) { items, settlements, allocations -> Triple(items.size, settlements.size, allocations.size) }
                .collect { refresh() }
        }
    }

    private fun ensureChannel() {
        platformNotifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "款项往来提醒", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) &&
            notifications.areNotificationsEnabled() &&
            platformNotifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun reschedule() {
        scope.launch { refresh() }
    }

    suspend fun refresh() = lock.withLock {
        ensureChannel()
        val now = clock.instant()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        val dao = db.moneyFlowDao()
        val snapshot = MoneyFlowEngine.buildSnapshot(
            today = today,
            contacts = dao.getAllContactsOnce(),
            projects = dao.getAllProjectsOnce(),
            items = dao.getAllItemsOnce(),
            settlements = dao.getAllSettlementsOnce(),
            allocations = dao.getAllAllocationsOnce(),
            titleHistory = emptyList()
        )
        val candidates = computeMoneyFlowReminderCandidates(snapshot.allItems, now, zone)
        val activeScopes = candidates.mapTo(mutableSetOf()) { "${it.summary.item.notificationKey}/${it.summary.item.dueDay}" }
        val delivered = prefs.getStringSet("delivered", emptySet()).orEmpty().filterTo(mutableSetOf()) {
            it.substringBeforeLast('/') in activeScopes
        }
        val previousVisible = prefs.getStringSet("visible", emptySet()).orEmpty()
        val permitted = canNotify()
        val eligibleTags = if (permitted) candidates.mapTo(mutableSetOf()) { it.notificationTag } else emptySet()
        val visible = previousVisible.intersect(eligibleTags).toMutableSet()
        // 已结清、已取消或关闭提醒的款项自动撤回通知
        (previousVisible - eligibleTags).forEach { notifications.cancel(it, 0) }

        if (permitted) {
            candidates.filter {
                it.deliveryKey !in delivered &&
                    it.triggerAt <= now &&
                    it.triggerAt.atZone(zone).toLocalDate() >= today.minusDays(1)
            }.groupBy { it.summary.item.id }.values.forEach { dueGroup ->
                val latest = dueGroup.maxBy { it.triggerAt }
                if (post(latest, today)) {
                    delivered.addAll(dueGroup.map { it.deliveryKey })
                    visible.add(latest.notificationTag)
                }
            }
        }
        prefs.edit(commit = true) {
            putStringSet("delivered", delivered)
            putStringSet("visible", visible)
        }
        val next = candidates.filter { it.deliveryKey !in delivered && it.triggerAt > now }.minOfOrNull { it.triggerAt }
        alarms.cancel(alarm)
        if (permitted && next != null) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), alarm)
        }
    }

    private fun post(candidate: MoneyFlowReminderCandidate, today: LocalDate): Boolean {
        val summary = candidate.summary
        val item = summary.item
        val dueDate = LocalDate.ofEpochDay(item.dueDay ?: today.toEpochDay())
        val daysLeft = dueDate.toEpochDay() - today.toEpochDay()
        val amountStr = MoneyFormatter.formatDisplay(summary.remainingMinor)
        val who = summary.contactName.ifBlank { "往来对象" }
        val title = when (item.kindType) {
            MoneyFlowItemKind.LENT_OUT -> "$who 欠我 $amountStr"
            MoneyFlowItemKind.BORROWED_IN -> "我欠 $who $amountStr"
            MoneyFlowItemKind.RECEIVABLE -> {
                val label = item.title.ifBlank { item.subType.label }
                "待收 $who「$label」$amountStr"
            }
        }
        val text = when {
            daysLeft <= 0L -> "今天约定到期（$dueDate）"
            daysLeft == 1L -> "明天约定到期（$dueDate）"
            else -> "${daysLeft} 天后约定到期（$dueDate）"
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN_ACTION
            data = "foldledger://money_flow/${item.notificationKey}".toUri()
            putExtra(ITEM_NOTIFICATION_KEY, item.notificationKey)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openIntent = PendingIntent.getActivity(
            context,
            item.id.toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_subscription_notification)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return try {
            if (!canNotify()) return false
            @Suppress("NotificationPermission")
            notifications.notify(candidate.notificationTag, 0, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        const val CHANNEL = "money_flow_due"
        const val ALARM_ACTION = "com.foldledger.app.MONEY_FLOW_DUE"
        const val OPEN_ACTION = "com.foldledger.app.OPEN_MONEY_FLOW"
        const val ITEM_NOTIFICATION_KEY = "money_flow_notification_key"
    }
}

class MoneyFlowReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MoneyFlowReminderScheduler.ALARM_ACTION,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val app = context.applicationContext as FoldLedgerApplication
        val completion = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.appContainer.moneyFlowReminders.refresh()
            } finally {
                completion.finish()
            }
        }
    }
}
