package com.foldledger.app.ui.assets

import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewTransaction
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class TransferTimelineTest {
    @Test fun transfersHaveIndependentKeysAndNeverChangeDayTotals() {
        val tx = PreviewTransaction(1, TransactionType.EXPENSE, "购物", null, PreviewIconKey.TRANSFER,
            "", "", 500, occurredAtEpochMs = 300L)
        val day = PreviewDayGroup("1月1日", "周四", 500, 0, listOf(tx), "1970-01-01")
        val move = AssetTransferEntity(1, 1, 2, 1100, 90, 600)
        val days = timeline(listOf(day), listOf(move, move.copy(id = 2, occurredAtEpochMs = 86400000)), ZoneOffset.UTC)
        assertEquals(2, days.size)
        assertEquals(0L, days.first().group.dayExpenseMinor)
        assertEquals(500L, days.last().group.dayExpenseMinor)
        assertEquals(move, days.last().rows.first().transfer)
        assertEquals(tx, days.last().rows.last().bill)
        assertEquals(3, days.flatMap { it.rows }.map { it.key }.distinct().size)
    }
}
