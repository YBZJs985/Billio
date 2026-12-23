package com.foldledger.app.core.data

import android.Manifest
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.MainActivity
import com.foldledger.app.R
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import java.time.Clock
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class DailyExpenseSettings(val enabled: Boolean = false, val minute: Int = 21 * 60) {
    val time: LocalTime get() = LocalTime.of(minute / 60, minute % 60)
}

internal data class DailyExpense(val amount: Long, val count: Int) {
    val title: String get() = if (count == 0) "今天还没有记下支出"
        else "今日支出 ${MoneyFormatter.formatDisplay(amount)} · ${count} 笔"
}

private fun reportWindow(now: ZonedDateTime): Pair<Long, Long> =
    now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli() to
        (now.toInstant().toEpochMilli() + 1)

// Keep the notification's day and time zone even if it is opened after midnight.
internal fun parseReportTime(value: String?): ZonedDateTime? {
    if (value.isNullOrBlank() || value.length > 128) return null
    return runCatching { ZonedDateTime.parse(value) }.getOrNull()?.takeIf { it.year in 1970..9998 }
}

// Use the same gross, counted expenses as the notification, including later-refunded purchases.
internal fun FoldLedgerDatabase.observeDailyExpenses(now: ZonedDateTime) = reportWindow(now).let { (start, end) ->
    invalidationTracker.createFlow("transactions", "claims", "claim_prefs").map {
        withTransaction {
            val personal = RefundRepository(this@observeDailyExpenses).read().personal(start, end)
            transactionDao().readMonthRows(start, end).filter { it.type == TransactionType.EXPENSE && it.includeInTotals }
                .map { tx -> personal[tx.id]?.let { tx.copy(amountMinor = it) } ?: tx }.filter { it.amountMinor > 0 }
        }
    }
}

// Use the same counted gross expenses as the bill header, up to the notification instant.
internal suspend fun FoldLedgerDatabase.dailyExpense(now: ZonedDateTime): DailyExpense {
    val rows = transactionDao().readStatsBuckets(statsBucketQuery(listOf(reportWindow(now)), countedOnly = true,
        refundOverrides = reportWindow(now).let { RefundRepository(this).read().personal(it.first, it.second) }))
        .filter { it.type == TransactionType.EXPENSE }
    return DailyExpense(rows.sumMinorOf { it.toTotal().totalMinor }, rows.sumOf { it.txCount })
}

internal object DailyExpenseCopy {
    val lines = listOf(
        "账本翻到今天，这些钱里，哪一笔花得最开心？",
        "我把小票摞好了。你只管瞄一眼，别给自己开会。",
        "今天有没有哪笔钱，花得你想给自己点个赞？",
        "钱包发来一条近况，托我转交给你。",
        "要是今天有笔钱换来了好心情，那就挺值。",
        "今天的账算好了，忘记的小零头现在补也来得及。",
        "有些钱买的是东西，有些钱买的是多睡十分钟。",
        "今天过得怎么样？账本只记得花销，故事还得你来讲。",
        "猜猜今天花了多少？好吧，我把答案写在上面了。",
        "钱花在哪儿了？我替你记着呢，想看就来翻翻。",
        "算账这件小事交给我，你忙你的。",
        "如果今天有一笔是请自己吃顿好的，我投赞成票。",
        "今日份的小账单，趁你有空递一下。",
        "想想今天最满意的一笔消费。想不到也没事。",
        "生活有时候很琐碎，还好加法我挺拿手。",
        "有没有一笔小花销，让今天顺利了不少？",
        "账算到这儿，先伸个懒腰吧。",
        "来对个暗号，今天的开销跟你猜的差多少？",
        "账本今天也来报个到，看完就可以把我揣回兜里了。",
        "今天给自己留点时间吧，这一项不用记账。"
    )
    val emptyLines = listOf(
        "账本上还是空的。要是忘了记，趁现在还记得。",
        "今天这页还空着。真没花钱的话，那就明天见啦。",
        "我翻了翻，暂时没找到支出。漏记了就来补一笔吧。",
        "今天的加法有点简单，暂时还没轮到我上场。"
    )
}

internal class DailyExpenseScheduler(
    private val context: Context,
    private val database: FoldLedgerDatabase,
    private val clock: Clock? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val prefs = context.getSharedPreferences("daily_expense", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val current = MutableStateFlow(DailyExpenseSettings(
        prefs.getBoolean("enabled", false), prefs.getInt("minute", 21 * 60)
    ))
    val settings = current.asStateFlow()
    private val alarm by lazy {
        PendingIntent.getBroadcast(context, ID,
            Intent(context, DailyExpenseReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE)
    }

    init {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "支出日报", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun channelEnabled() = notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun configure(value: DailyExpenseSettings) {
        require(value.minute in 0 until 1440)
        val now = ZonedDateTime.now(clock ?: Clock.systemDefaultZone())
        val date = now.toLocalDate()
        val firstDay = if (date.atTime(value.time).atZone(now.zone).isAfter(now)) date else date.plusDays(1)
        prefs.edit {
            putBoolean("enabled", value.enabled)
            putInt("minute", value.minute)
            putLong("firstDay", firstDay.toEpochDay())
        }
        current.value = value
        reschedule()
    }

    fun reschedule() {
        scope.launch { refresh() }
    }

    suspend fun refresh() = lock.withLock {
        val value = current.value
        if (!value.enabled) {
            alarms.cancel(alarm)
            notifications.cancel(ID)
            return@withLock
        }
        // Read the current device zone on each refresh, including after travel.
        val now = ZonedDateTime.now(clock ?: Clock.systemDefaultZone())
        val date = now.toLocalDate()
        val today = date.toEpochDay()
        val trigger = date.atTime(value.time).atZone(now.zone)
        val delivered = prefs.getLong("delivered", Long.MIN_VALUE) == today
        val due = !trigger.isAfter(now)
        val next = if (due || delivered) date.plusDays(1).atTime(value.time).atZone(now.zone) else trigger
        // Arm the next day before accessing Room so a failed query cannot break future reports.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), alarm)
        if (!due || delivered || today < prefs.getLong("firstDay", Long.MIN_VALUE) || !channelEnabled() || !notifications.areNotificationsEnabled()) return@withLock
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return@withLock
        try {
            val report = database.dailyExpense(now)
            if (current.value != value) return@withLock
            val lines = if (report.count == 0) DailyExpenseCopy.emptyLines else DailyExpenseCopy.lines
            val key = if (report.count == 0) "emptyCopy" else "copy"
            val last = prefs.getInt(key, -1)
            val index = lines.indices.filter { it != last }.random()
            val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
                .setAction(OPEN_ACTION)
                .putExtra(REPORT_TIME, now.toString())
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_subscription_notification)
                .setLargeIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                .setContentTitle(report.title)
                .setContentText(lines[index])
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines[index]))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
            notifications.notify(ID, notice)
            prefs.edit(commit = true) { putLong("delivered", today); putInt(key, index) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RuntimeException) {
            Log.w("DailyExpense", "Report unavailable: ${error.javaClass.simpleName}")
        }
    }

    companion object {
        const val CHANNEL = "daily_expense"
        const val OPEN_ACTION = "com.foldledger.app.OPEN_DAILY_EXPENSE"
        const val REPORT_TIME = "daily_expense_at"
        const val ACTION = "com.foldledger.app.DAILY_EXPENSE"
        const val ID = 4093
    }
}

class DailyExpenseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            DailyExpenseScheduler.ACTION, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val app = context.applicationContext as FoldLedgerApplication
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { app.appContainer.dailyExpense.refresh() } finally { pending.finish() }
        }
    }
}
