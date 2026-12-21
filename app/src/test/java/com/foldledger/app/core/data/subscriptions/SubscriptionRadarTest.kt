package com.foldledger.app.core.data.subscriptions

import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionRadarTest {
    private val today = LocalDate.of(2026, 2, 5)

    @Test fun overdueKeepsOnePendingRowAndProjectsFutureAnchorDates() {
        val due = LocalDate.of(2026, 1, 31)
        val active = sample(1, "云空间", due)
        val paused = sample(2, "暂停", due).copy(status = SubscriptionStatus.PAUSED.name)
        val agenda = projectRadarSchedule(listOf(active, paused), today)
        assertEquals(listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31),
            LocalDate.of(2026, 4, 30)), agenda.map { it.day })
        assertEquals(listOf(due), agenda.filter { it.pending }.map { it.day })
        assertTrue(agenda.all { it.subscription.id == active.id })
    }

    @Test fun possibleDuplicatesRequireAnExplicitNameOrBrandMatch() {
        val active = sample(1, "Ｃｌｏｕｄ", today)
        val duplicate = sample(2, "cloud", today)
        val unrelated = sample(3, "mail", today).copy(iconKey = active.iconKey)
        val stopped = sample(4, "cloud", today).copy(status = SubscriptionStatus.STOPPED.name)
        val result = radarDuplicates(listOf(active, duplicate, unrelated, stopped)).single()
        assertEquals("同名订阅", result.evidence)
        assertEquals(listOf(1L, 2L), result.subscriptions.map { it.id })
    }

    @Test fun comparesOnlyAdjacentPaidPeriodsWithTheMatchingCycle() {
        val sub = sample(1, "云空间", LocalDate.of(2026, 1, 31))
        val first = payment(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), 1500)
        val second = payment(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), 1800)
        assertNotNull(compareRadarPrice(sub, listOf(first, second)))
        assertNull(compareRadarPrice(sub.copy(cycle = SubscriptionCycle.YEAR.name), listOf(first, second)))
        assertNull(compareRadarPrice(sub, listOf(second)))
    }

    @Test fun noUsageConclusionIsInferredFromMissingOrZeroCounts() {
        assertTrue(SubscriptionUsageNote(1, 0, 30, low = false).isValid())
        assertTrue(SubscriptionUsageNote(1, null, null, low = true).isValid())
        assertFalse(SubscriptionUsageNote(1, 3, null, low = false).isValid())
    }

    private fun payment(due: LocalDate, next: LocalDate, cents: Long) = RadarPayment(
        SubscriptionRenewalEntity(subscriptionId = 1, dueDay = due.toEpochDay(), nextDueDay = next.toEpochDay(),
            expectedMinor = cents, paidMinor = cents, paidDay = due.toEpochDay(), transactionId = null), cents, cents
    )

    private fun sample(id: Long, name: String, due: LocalDate) = SubscriptionEntity(id = id, name = name,
        iconKey = "software", themeKey = "blue", expectedMinor = 1800, primaryCategoryId = null, subCategoryId = null,
        startDay = due.minusMonths(1).toEpochDay(), nextDueDay = due.toEpochDay(), anchorDay = due.dayOfMonth,
        cycle = SubscriptionCycle.MONTH.name, customDays = null, autoRenew = false, reminderDays = "",
        reminderMinute = 0, note = "", status = SubscriptionStatus.ACTIVE.name)
}
