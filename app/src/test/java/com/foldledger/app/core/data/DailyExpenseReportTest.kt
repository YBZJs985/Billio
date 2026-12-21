package com.foldledger.app.core.data

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.time.Clock
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DailyExpenseReportTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(app, FoldLedgerDatabase::class.java).build()
    private val prefs = app.getSharedPreferences("daily_expense", Context.MODE_PRIVATE)
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val now = ZonedDateTime.parse("2026-12-19T21:00:00+08:00[Asia/Shanghai]")
    private fun scheduler(at: ZonedDateTime) = DailyExpenseScheduler(app, db, Clock.fixed(at.toInstant(), at.zone))

    @Before fun prepare() {
        prefs.edit().clear().commit()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        manager.cancelAll()
    }

    @After fun close() = db.close()

    @Test fun totalsMatchCountedExpensesFromLocalMidnightThroughNow() = runBlocking {
        val start = now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()
        val end = now.toInstant().toEpochMilli()
        val category = db.categoryDao().insert(CategoryEntity(
            type = TransactionType.EXPENSE, name = "餐饮", iconKey = "dining", colorToken = "default",
            sortOrder = 0, isArchived = false, isSystemDefault = false, createdAtEpochMs = start, updatedAtEpochMs = start
        ))
        val row = TransactionEntity(type = TransactionType.EXPENSE, amountMinor = 1234, occurredAtEpochMs = start,
            primaryCategoryId = category, createdAtEpochMs = start, updatedAtEpochMs = start)
        listOf(row, row.copy(occurredAtEpochMs = end, amountMinor = 66),
            row.copy(occurredAtEpochMs = start - 1), row.copy(occurredAtEpochMs = end + 1),
            row.copy(isDeleted = true), row.copy(includeInTotals = false), row.copy(type = TransactionType.INCOME)
        ).forEach { db.transactionDao().insert(it) }
        assertEquals(DailyExpense(1300, 2), db.dailyExpense(now))
        assertEquals("今日支出 ¥13.00 · 2 笔", db.dailyExpense(now).title)
        assertEquals(listOf(66L, 1234L), db.observeDailyExpenses(now).first().map { it.amountMinor })
        assertTrue(db.observeDailyExpenses(now.minusDays(1).withHour(1)).first().isEmpty())
        assertEquals(DailyExpense(0, 0), db.dailyExpense(now.minusDays(1).withHour(1)))
    }

    @Test fun tappingADailyNotificationPreservesTheReportingZoneAndUsesTheLatestDay() = runBlocking {
        prefs.edit().putBoolean("enabled", true).putInt("minute", 1260).commit()
        for (sentAt in listOf(now, now.plusDays(1))) {
            scheduler(sentAt).refresh()
            val open = shadowOf(manager.activeNotifications.single().notification.contentIntent).savedIntent
            assertEquals(DailyExpenseScheduler.OPEN_ACTION, open.action)
            assertEquals(sentAt, parseReportTime(open.getStringExtra(DailyExpenseScheduler.REPORT_TIME)))
        }
    }

    @Test fun invalidNotificationDatesCannotOpenAnUnboundedReport() {
        for (value in listOf(null, "", "not a date", "2026-12-18", "x".repeat(200), "+999999999-01-01T00:00Z")) {
            assertNull(parseReportTime(value))
        }
    }

    @Test fun onlyOncePerDayEvenAfterRestartAndDifferentCopyTomorrow() = runBlocking {
        assertFalse(scheduler(now).settings.value.enabled)
        assertEquals(1260, scheduler(now).settings.value.minute)
        prefs.edit().putBoolean("enabled", true).putInt("minute", 1260).commit()
        scheduler(now.minusMinutes(1)).refresh()
        assertTrue(manager.activeNotifications.isEmpty())
        scheduler(now).refresh()
        val notice = manager.activeNotifications.single().notification
        assertEquals(com.foldledger.app.R.mipmap.ic_launcher, notice.getLargeIcon().resId)
        assertEquals(android.graphics.Color.WHITE, app.getColor(com.foldledger.app.R.color.ic_launcher_background))
        assertEquals(com.foldledger.app.R.drawable.ic_subscription_notification, notice.smallIcon.resId)
        assertEquals("今天还没有记下支出", notice.extras.getCharSequence(Notification.EXTRA_TITLE))
        val text = notice.extras.getCharSequence(Notification.EXTRA_TEXT)
        assertTrue(text.toString() in DailyExpenseCopy.emptyLines)
        manager.cancelAll()
        scheduler(now.plusMinutes(20)).refresh()
        assertTrue(manager.activeNotifications.isEmpty())
        scheduler(now.plusDays(1)).refresh()
        assertNotEquals(text, manager.activeNotifications.single().notification.extras.getCharSequence(Notification.EXTRA_TEXT))
    }

    @Test fun deniedPermissionCanRecoverAndDisableWithdrawsNotification() = runBlocking {
        prefs.edit().putBoolean("enabled", true).putInt("minute", 1234).commit()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        scheduler(now).refresh()
        assertTrue(manager.activeNotifications.isEmpty())
        assertFalse(prefs.contains("delivered"))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        scheduler(now).refresh()
        assertEquals(1, manager.activeNotifications.size)
        prefs.edit().putBoolean("enabled", false).commit()
        scheduler(now).refresh()
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test fun pickedTimePersistsAndPastTimeStartsTomorrow() = runBlocking {
        val original = scheduler(now)
        original.configure(DailyExpenseSettings(true, 18 * 60 + 15))
        original.refresh()
        assertTrue(manager.activeNotifications.isEmpty())
        val reopened = scheduler(now.plusMinutes(1))
        assertEquals("18:15", reopened.settings.value.time.toString())
        reopened.configure(DailyExpenseSettings(true, 21 * 60 + 5))
        reopened.refresh()
        scheduler(now.plusMinutes(4)).refresh()
        assertTrue(manager.activeNotifications.isEmpty())
        scheduler(now.plusMinutes(5)).refresh()
        assertEquals(1, manager.activeNotifications.size)
    }

    @Test fun hasTwentyDistinctMessages() {
        assertEquals(20, DailyExpenseCopy.lines.distinct().size)
        assertTrue(DailyExpenseCopy.lines.none { it.isBlank() })
    }
}
