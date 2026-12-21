package com.foldledger.app.ui.insights

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.foldledger.app.core.data.PriceBillPage
import com.foldledger.app.core.data.PriceTrackingRepository
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.designpreview.redesign.RedesignTransactionRow
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun ExpenseBillPicker(repository: PriceTrackingRepository, categories: List<CategoryEntity>, open: Boolean, onDismiss: () -> Unit, onChoose: (Long) -> Unit) {
    var term by rememberSaveable { mutableStateOf("") }
    var before by rememberSaveable { mutableStateOf<Long?>(null) }
    var beforeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var page by remember { mutableStateOf<PriceBillPage?>(null) }
    LaunchedEffect(term, before, beforeId) {
        page = null
        page = repository.candidates(term, before?.let { it to (beforeId ?: Long.MAX_VALUE) })
    }
    FoldLedgerBottomSheet("选择历史支出", onDismiss = onDismiss, open = open, size = OverlaySize.WORKSPACE) {
        FoldLedgerInputField(term, { term = it; before = null; beforeId = null }, label = "搜索历史支出")
        if (page?.rows?.isEmpty() == true) FoldLedgerBody("这页没有合适的支出。", secondary = true)
        val groups = remember(page, categories) {
            LedgerDataMapper.mapTransactionsToDayGroups(page?.rows.orEmpty().map {
                if (it.note.isBlank()) it.copy(note = it.merchant.orEmpty()) else it
            }, categories.associateBy { it.id })
        }
        groups.forEach { group ->
            FoldLedgerBody(group.dateKey, secondary = true)
            group.items.forEach { bill ->
                RedesignTransactionRow(bill, onClick = { onChoose(bill.id) })
            }
        }
        FoldLedgerPanelActions {
            if (before != null) FoldLedgerSecondaryButton("回到第一页", { before = null; beforeId = null })
            page?.next?.let { next -> FoldLedgerSecondaryButton("下一页", { before = next.first; beforeId = next.second }) }
        }
    }
}

internal fun priceTicks(values: List<BigInteger>): List<BigInteger> {
    val low = values.min()
    val step = (values.max() - low + BigInteger.ONE) / 2.toBigInteger()
    val interval = step.max(BigInteger.ONE)
    val start = (low - interval).max(BigInteger.ZERO)
    return (0..4).map { start + interval * it.toBigInteger() }
}

internal fun unitPriceLabel(cents: BigInteger): String = if (cents <= Long.MAX_VALUE.toBigInteger())
    MoneyFormatter.formatDisplay(cents.toLong()) else NumberFormat.getCurrencyInstance(Locale.CHINA).format(cents.toBigDecimal(2))
