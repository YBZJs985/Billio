package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.PriceObservation
import java.math.BigDecimal
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceTrackingTest {
    @Test fun sameDimensionUnitsNormalizeToTheSameQuantity() {
        assertEquals(250_000L, PriceUnit.GRAM.normalize("250"))
        assertEquals(PriceUnit.GRAM.normalize("250"), PriceUnit.KILOGRAM.normalize("0.250"))
        assertEquals(PriceUnit.MILLILITRE.normalize("1000"), PriceUnit.LITRE.normalize("1"))
        assertNull(PriceUnit.ITEM.normalize("0"))
        assertNull(PriceUnit.KILOGRAM.normalize("99999999999999"))
    }

    @Test fun comparingUnitPriceAccountsForDifferentQuantities() {
        val before = PriceObservation(1, "sample", 5000, 250_000)
        val latest = PriceObservation(2, "sample", 9000, 500_000)
        assertEquals(BigInteger.valueOf(2000), unitMinor(before, PriceDimension.MASS))
        assertEquals(BigInteger.valueOf(1800), unitMinor(latest, PriceDimension.MASS))
        assertEquals(BigDecimal("-10.0"), priceChangePercent(before, latest))
        val extreme = PriceObservation(3, "sample", Long.MAX_VALUE, 1)
        assertEquals(Long.MAX_VALUE.toBigInteger() * 100_000.toBigInteger(), unitMinor(extreme, PriceDimension.MASS))
    }
}
