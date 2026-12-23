package com.foldledger.app.core.data.scheduled

import android.Manifest
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.entity.AutoRepayMode
import com.foldledger.app.core.model.MoneyFormatter
import kotlinx.coroutines.flow.merge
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
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.MainActivity
import com.foldledger.app.R
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 纯本地离线定时记账调度器（AlarmManager + 本地通知，零网络权限）。
 */
internal class ScheduledTransactionScheduler(
    private val context: Context,
    private val database: FoldLedgerDatabase,
    private val repository: ScheduledTransactionRepository,
    private val clock: Clock = Clock.systemUTC()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val platformNotifications = context.getSystemService(NotificationManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)
    private val lock = Mutex()
    private val alarm by lazy {
        PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            Intent(context, ScheduledTransactionReceiver::class.java).setAction(ALARM_ACTION),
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
            merge(database.scheduledTransactionDao().observeRules(), database.assetAccountDao().observeActiveAccounts(),
                database.invalidationTracker.createFlow("transactions", "transaction_assets", "asset_transfers", "saving_entries", emitInitialState = false)).collect {
                refreshAndSchedule()
            }
        }
    }

    fun reschedule() {
        scope.launch { refreshAndSchedule() }
    }

    suspend fun refreshAndSchedule(): ScheduledCatchUpResult = lock.withLock {
        ensureChannel()
        val now = clock.instant()
        val zone = ZoneId.systemDefault()
        val result = repository.executeDueRules(now, zone)
        if (result.autoPostedCount > 0 || result.pendingConfirmCount > 0) {
            postCatchUpNotification(result)
        }
        val today = now.atZone(zone).toLocalDate()
        val credit = database.assetAccountDao().getAllAccountsOnce().any { !it.isArchived && it.autoRepayEnabled }
        if (credit) Repayments(database, clock::millis).run(today, canNotify()).forEach(::notifyCredit)
        val pockets = database.assetAccountDao().getAllAccountsOnce().any { !it.isArchived && it.pocket != null }
        if (pockets) Pockets(database, clock::millis).run(today, canNotify(), zone).forEach(::notifyPocket)
        val nextRule = database.scheduledTransactionDao().getAllRulesOnce()
            .filter { it.isEnabled }
            .map { rule ->
                LocalDate.ofEpochDay(rule.nextRunDay)
                    .atStartOfDay()
                    .plusMinutes(rule.executionMinute.coerceIn(0, 1439).toLong())
                    .atZone(zone)
                    .toInstant()
            }
            .filter { it > now }
            .minOrNull()
        val nextAt = listOfNotNull(nextRule, if (credit || pockets) today.plusDays(1).atTime(9, 0).atZone(zone).toInstant() else null).minOrNull()
        alarms.cancel(alarm)
        if (nextAt != null) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt.toEpochMilli(), alarm)
        }
        result
    }

    private fun notifyPocket(notice: PocketNotice) {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val whenDue = if (notice.days == 0L) "今天到期" else "${notice.days} 天后到期"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_subscription_notification)
            .setContentTitle("${notice.name} · $whenDue")
            .setContentText("请在资产账户核对余额与支取记录")
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        try {
            @Suppress("NotificationPermission")
            notifications.notify("pocket:${notice.id}", 0, notification)
        } catch (_: SecurityException) { /* Permission changed. */ }
    }

    private fun notifyCredit(notice: RepaymentNotice) {
        val p = notice.payment
        val id = p.card.id
        val prefix = when {
            notice.executed -> "已记录自动还款"
            notice.days == 0L -> "今日还款"
            else -> "${notice.days}天后还款"
        }
        val title = "$prefix · ${p.card.name}"
        val amount = if (notice.hidden) "****" else MoneyFormatter.formatDisplay(p.amount)
        val body = when {
            notice.executed -> "${p.source?.name} → ${p.card.name} $amount · 仅账内转账"
            p.automatic -> "将由${p.source?.name}自动扣款 $amount · 仅账内记录"
            else -> "待还 $amount"
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(context, OPEN_REQUEST_CODE,
            Intent(context, MainActivity::class.java).setAction(OPEN_ACTION), flags)
        val builder = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_subscription_notification)
            .setContentTitle(title).setContentText(body).setContentIntent(open).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (p.card.autoRepayMode == AutoRepayMode.REMINDER_ONLY && p.source != null) {
            val action = Intent(context, ScheduledTransactionReceiver::class.java).setAction(CONFIRM)
                .setData(android.net.Uri.parse("billio://repayment/$id/${p.date}"))
                .putExtra("card", id).putExtra("source", p.source.id).putExtra("due", p.date.toEpochDay())
                .putExtra("amount", p.amount)
            builder.addAction(0, "确认已还", PendingIntent.getBroadcast(context, 0, action, flags))
        }
        try {
            @Suppress("NotificationPermission")
            notifications.notify("credit:$id", 0, builder.build())
        } catch (_: SecurityException) { /* Permission changed after scheduling. */ }
    }

    suspend fun confirm(intent: Intent) {
        val id = intent.getLongExtra("card", -1)
        val ok = Repayments(database, clock::millis).confirm(clock.instant().atZone(ZoneId.systemDefault()).toLocalDate(),
            LocalDate.ofEpochDay(intent.getLongExtra("due", 0)), id, intent.getLongExtra("source", -1),
            intent.getLongExtra("amount", 0))
        notifications.cancel("credit:$id", 0)
        if (!ok) kotlinx.coroutines.withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(context, "本期金额或设置已变化，请核对账户", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun ensureChannel() {
        platformNotifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "定时记账", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    internal fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) &&
            notifications.areNotificationsEnabled() &&
            platformNotifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun postCatchUpNotification(result: ScheduledCatchUpResult) {
        if (!canNotify()) return
        val title = when {
            result.pendingConfirmCount > 0 && result.autoPostedCount > 0 ->
                "定时记账已入账 ${result.autoPostedCount} 笔 · ${result.pendingConfirmCount} 笔待确认"
            result.pendingConfirmCount > 0 ->
                "定时记账 · ${result.pendingConfirmCount} 笔待确认"
            else ->
                "定时记账已自动入账 ${result.autoPostedCount} 笔"
        }
        val body = (result.pendingTitles + result.postedTitles).take(3).joinToString("、")
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN_ACTION
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            OPEN_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setContentTitle(title)
            .setContentText(body)
            .setSmallIcon(R.drawable.ic_subscription_notification)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        try {
            @Suppress("NotificationPermission")
            notifications.notify(NOTIFICATION_TAG, 0, notification)
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; in-app pending state remains visible.
        }
    }

    companion object {
        const val CONFIRM = "com.foldledger.app.CONFIRM_CREDIT"
        const val CHANNEL = "scheduled_accounting"
        const val ALARM_ACTION = "com.foldledger.app.SCHEDULED_ACCOUNTING_DUE"
        const val OPEN_ACTION = "com.foldledger.app.OPEN_SCHEDULED_ACCOUNTING"
        private const val NOTIFICATION_TAG = "scheduled_accounting_summary"
        private const val ALARM_REQUEST_CODE = 4801
        private const val OPEN_REQUEST_CODE = 4802
    }
}

class ScheduledTransactionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ScheduledTransactionScheduler.CONFIRM,
            ScheduledTransactionScheduler.ALARM_ACTION,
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
                if (intent.action == ScheduledTransactionScheduler.CONFIRM) app.appContainer.scheduledScheduler.confirm(intent)
                app.appContainer.scheduledScheduler.refreshAndSchedule()
            } finally {
                completion.finish()
            }
        }
    }
}
