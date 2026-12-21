package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsumptionTimeTest {
    @Test fun roundsFromAggregatedMinorUnitsAndSupportsLongRange() {
        val profile = ConsumptionTimeProfile(monthlyIncomeMinor = 1_280_000, workDays = 22, dailyMinutes = 480)
        assertEquals(BigInteger.valueOf(1072), profile.minutesFor(129_900))
        assertEquals(BigInteger.valueOf(865), profile.minutesFor(104_900))
        assertEquals(BigInteger.ZERO, profile.minutesFor(0))
        val large = ConsumptionTimeProfile(monthlyIncomeMinor = 1, workDays = 31, dailyMinutes = 1440)
        assertEquals(Long.MAX_VALUE.toBigInteger() * 44640.toBigInteger(), large.minutesFor(Long.MAX_VALUE))
    }

    @Test fun manualInputsAreBoundedAndZeroIncomeCannotBeUsed() {
        val profile = ConsumptionTimeProfile(monthlyIncomeMinor = 1000, workDays = 1, dailyMinutes = 1440)
        assertTrue(profile.isValid())
        assertFalse(profile.copy(monthlyIncomeMinor = 0).isValid())
        assertFalse(profile.copy(workDays = 32).isValid())
        assertFalse(profile.copy(dailyMinutes = 1441).isValid())
        assertFalse(profile.copy(id = 2).isValid())
    }
}
