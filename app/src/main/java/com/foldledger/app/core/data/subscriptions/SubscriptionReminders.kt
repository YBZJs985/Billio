package com.foldledger.app.core.data.subscriptions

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
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.SubscriptionEntity
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SubscriptionReminder(
    val subscription: SubscriptionEntity,
    val lead: Int,
    val at: Instant
) {
    val key: String get() = "${subscription.notificationKey}/${subscription.nextDueDay}/$lead"
}

internal fun reminderCandidates(
    subscriptions: List<SubscriptionEntity>,
    now: Instant,
    zone: ZoneId
): List<SubscriptionReminder> {
    val today = now.atZone(zone).toLocalDate()
    return subscriptions.filter { it.statusType.scheduled && it.dueDate >= today }.flatMap { subscription ->
        parseReminderDays(subscription.reminderDays).orEmpty().map { lead ->
            val scheduledDay = subscription.dueDate.minusDays(lead.toLong())
            val at = scheduledDay.atStartOfDay()
                .plusMinutes(subscription.reminderMinute.toLong()).atZone(zone).toInstant()
            SubscriptionReminder(subscription, lead, at)
        }
    }
}

internal class SubscriptionReminderScheduler(
    private val context: Context,
    private val db: FoldLedgerDatabase,
    private val clock: Clock = Clock.systemUTC()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val platformNotifications = context.getSystemService(NotificationManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)
    private val prefs = context.getSharedPreferences("subscription_reminders", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val alarm by lazy {
        PendingIntent.getBroadcast(context, 0, Intent(context, SubscriptionReminderReceiver::class.java).setAction(ALARM_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private var observing = false

    @Synchronized
    fun start() {
        if (observing) return
        observing = true
        ensureChannel()
        scope.launch { db.subscriptionDao().observeSubscriptions().collect { refresh() } }
    }

    private fun ensureChannel() {
        platformNotifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "订阅到期", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) && notifications.areNotificationsEnabled() &&
            platformNotifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun reschedule() {
        scope.launch { refresh() }
    }

    suspend fun refresh() = lock.withLock {
        ensureChannel()
        val now = clock.instant()
        val zone = ZoneId.systemDefault()
        val rows = db.subscriptionDao().subscriptions()
        val candidates = reminderCandidates(rows, now, zone)
        val currentPeriods = rows.mapTo(mutableSetOf()) { "${it.notificationKey}/${it.nextDueDay}" }
        val delivered = prefs.getStringSet("delivered", emptySet()).orEmpty().filterTo(mutableSetOf()) {
            it.substringBeforeLast('/') in currentPeriods
        }
        val previousNotifications = prefs.getStringSet("visible", emptySet()).orEmpty()
        val permitted = canNotify()
        val eligibleTags = if (permitted) candidates.mapTo(mutableSetOf()) { it.subscription.notificationTag() } else emptySet()
        val visible = previousNotifications.intersect(eligibleTags).toMutableSet()
        (previousNotifications - eligibleTags).forEach { notifications.cancel(it, 0) }

        val today = now.atZone(zone).toLocalDate()
        if (permitted) {
            candidates.filter { it.key !in delivered && it.at <= now &&
                it.at.atZone(zone).toLocalDate() >= today.minusDays(1) }
                .groupBy { it.subscription.id }
                .values.forEach { due ->
                    val reminder = due.maxBy { it.at }
                    if (post(reminder, today)) {
                        delivered.addAll(due.map { it.key })
                        visible.add(reminder.subscription.notificationTag())
                    }
                }
        }
        // Synchronous receipt persistence keeps a reboot immediately after notification from repeating it.
        prefs.edit(commit = true) {
            putStringSet("delivered", delivered)
            putStringSet("visible", visible)
        }
        val next = candidates.filter { it.key !in delivered && it.at > now }.minOfOrNull { it.at }
        alarms.cancel(alarm)
        if (permitted && next != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), alarm)
    }

    private fun post(reminder: SubscriptionReminder, today: LocalDate): Boolean {
        val row = reminder.subscription
        val intent = Intent(context, MainActivity::class.java).apply {
            action = OPEN_ACTION
            data = "foldledger://subscription/${row.notificationKey}".toUri()
            putExtra(SUBSCRIPTION_KEY, row.notificationKey)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val days = row.dueDate.toEpochDay() - today.toEpochDay()
        val text = if (days == 0L) "今天到期" else "${days} 天后到期 · ${row.dueDate}"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setContentTitle(row.name)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_subscription_notification)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return try {
            if (!canNotify()) return false
            // UI Lab compiles this shared source with no permission and no reminder entry point.
            @Suppress("NotificationPermission")
            notifications.notify(row.notificationTag(), 0, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun SubscriptionEntity.notificationTag() = "subscription:$notificationKey:$nextDueDay"

    companion object {
        const val CHANNEL = "subscription_due"
        const val ALARM_ACTION = "com.foldledger.app.SUBSCRIPTION_DUE"
        const val OPEN_ACTION = "com.foldledger.app.OPEN_SUBSCRIPTION"
        const val SUBSCRIPTION_KEY = "subscription_key"
    }
}

class SubscriptionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SubscriptionReminderScheduler.ALARM_ACTION,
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
                app.appContainer.subscriptionReminders.refresh()
            } finally {
                completion.finish()
            }
        }
    }
}
