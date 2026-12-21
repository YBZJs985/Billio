package com.foldledger.app.ui.insights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PriceChartTest {
    @Test fun twoPurchasesHaveExactAxisBounds() {
        assertEquals(listOf(1700, 1800, 1900, 2000, 2100).map { it.toBigInteger() },
            priceTicks(listOf(2000.toBigInteger(), 1800.toBigInteger())))
    }

    @Test fun flatAndExtremePricesHaveDistinctNonnegativeTicks() {
        for (low in listOf(BigInteger.ZERO, BigInteger.ONE, Long.MAX_VALUE.toBigInteger() * 1000.toBigInteger())) {
            for (high in listOf(low, low + BigInteger.ONE, low * 3.toBigInteger())) {
                val ticks = priceTicks(listOf(low, high))
                assertTrue(ticks.first() >= BigInteger.ZERO && ticks.first() <= low && ticks.last() >= high)
                assertTrue(ticks.zipWithNext().all { (a, b) -> a < b })
            }
        }
    }
}
