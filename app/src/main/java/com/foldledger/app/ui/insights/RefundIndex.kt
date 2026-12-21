package com.foldledger.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.InsightOverviewRepository
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerHeading
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import java.time.ZoneId

@Composable
internal fun RefundIndex(
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    appContainer: AppContainer,
    onBack: () -> Unit,
    onRefund: (Long) -> Unit
) {
    var pick by rememberSaveable { mutableStateOf(false) }
    var cursorTime by rememberSaveable { mutableStateOf<Long?>(null) }
    var cursorId by rememberSaveable { mutableStateOf<Long?>(null) }
    val repository = remember(appContainer) { InsightOverviewRepository(appContainer.database) }
    val zone = ZoneId.systemDefault()
    val cursor = cursorTime?.let { it to (cursorId ?: Long.MAX_VALUE) }
    key(cursor, zone) {
        val page by remember(repository) { repository.receipts(zone, cursor) }.collectAsStateWithLifecycle(null)
        InsightWorkspace(spec, clearance, "退款记录", onBack, overview = {
            item("total") {
                FoldLedgerCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            FoldLedgerBody("累计退款", secondary = true)
                            val label = page?.let { MoneyFormatter.formatDisplay(it.total) } ?: "—"
                            Text(label, color = FoldLedgerColors.IncomeGreen, fontWeight = FontWeight.ExtraBold,
                                style = if (label.length < 12) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge)
                            page?.let { FoldLedgerStatusPill("共 ${it.count} 笔", FoldLedgerTint.GREEN) }
                        }
                        CategoryIconView("refund", CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 64.dp)
                    }
                    FoldLedgerPrimaryButton("从账单新增退款", { pick = true }, Modifier.fillMaxWidth())
                }
            }
        }, details = {
            item("history") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FoldLedgerHeading("到账明细", Modifier.weight(1f))
                    if (cursor != null) FoldLedgerSecondaryButton("第一页", { cursorTime = null; cursorId = null })
                }
            }
            if (page == null) item("loading") { FoldLedgerBody("读取中…", secondary = true) }
            val rows = page?.rows.orEmpty()
            if (page != null && rows.isEmpty()) {
                item("empty") {
                    FoldLedgerCard {
                        FoldLedgerEmptyGraphic(PreviewIconKey.REFUND, "暂无退款记录", tint = FoldLedgerTint.GREEN)
                    }
                }
            } else if (rows.isNotEmpty()) {
                item("receipt-list") {
                    FoldLedgerCard {
                        rows.forEachIndexed { idx, receipt ->
                            val id = receipt.originalId
                            val badge = when {
                                id == null -> "未关联" to FoldLedgerTint.AMBER
                                !receipt.counted -> "不计收支" to FoldLedgerTint.SLATE
                                else -> null
                            }
                            FoldLedgerDetailRow(
                                title = receipt.title,
                                subtitle = receipt.day.toString(),
                                value = "+${MoneyFormatter.formatDisplay(receipt.amount)}",
                                valueTint = FoldLedgerColors.IncomeGreen,
                                iconKey = PreviewIconKey.REFUND,
                                tint = FoldLedgerTint.GREEN,
                                pillText = badge?.first,
                                pillTint = badge?.second ?: FoldLedgerTint.SLATE,
                                onClick = if (id != null) ({ onRefund(id) }) else null
                            )
                            if (idx < rows.lastIndex) {
                                HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                            }
                        }
                    }
                }
            }
            page?.next?.let { next ->
                item("next") {
                    FoldLedgerSecondaryButton("下一页", { cursorTime = next.first; cursorId = next.second }, Modifier.fillMaxWidth())
                }
            }
        })
    }
    FoldLedgerRetainedOverlay(Unit.takeIf { pick }) { _, open ->
        val categories by remember(appContainer) { appContainer.database.categoryDao().observeAllCategories() }
            .collectAsStateWithLifecycle(emptyList())
        ExpenseBillPicker(appContainer.priceTracking, categories, open, { pick = false }) { billId ->
            pick = false
            onRefund(billId)
        }
    }
}
