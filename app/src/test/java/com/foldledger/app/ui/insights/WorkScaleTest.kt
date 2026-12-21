package com.foldledger.app.ui.insights

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkScaleTest {
    @Test fun exactAndOverflowWindowsKeepAllMinutes() {
        val limit = 10560.toBigInteger()
        for (minutes in listOf(0, 1, 10560, 21120, 51315).map { it.toBigInteger() } + Long.MAX_VALUE.toBigInteger().pow(2)) {
            val (rows, visible) = workScaleWindow(minutes, limit)
            assertEquals(minutes, rows * limit + visible)
            assertEquals(true, visible <= limit && (minutes.signum() == 0 || visible.signum() > 0))
        }
        assertEquals(4.toBigInteger() to 9075.toBigInteger(), workScaleWindow(51315.toBigInteger(), limit))
    }
}
