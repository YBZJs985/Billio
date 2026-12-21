package com.foldledger.app.ui.data

import com.foldledger.app.core.designsystem.FoldLedgerColors
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.data.cost.RunwaySettings
import com.foldledger.app.ui.components.*
import kotlinx.coroutines.launch

internal enum class ClearPart(val title: String) {
    BILLS("全部账本的账单（含已删除）"), ITEMS("值不值 · 物品及照片"), PLANS("订阅管理及续费历史"),
    DEBTS("款项往来及联系人"), COST("生活成本 · 分类及标记"), TIME("消费时间 · 工时配置"),
    PRICE("历史商品价格数据"), REFUND("退款记录 · 关联关系"), REVIEW("消费复盘评价"),
    AI("Billio AI · 本机对话记录"), RUNWAY("生活续航 · 资金与计划")
}

internal suspend fun clearSelected(db: FoldLedgerDatabase, parts: Set<ClearPart>) = db.withTransaction {
    require(parts.isNotEmpty() && ClearPart.RUNWAY !in parts)
    val bills = ClearPart.BILLS in parts
    if (ClearPart.AI in parts) db.chatStore().clear()
    else if (bills || ClearPart.PLANS in parts) db.chatStore().detachAfterReplacement()
    if (bills || ClearPart.REFUND in parts) db.refundDao().clear()
    if (bills || ClearPart.REVIEW in parts) db.reviewDao().clear()
    if (ClearPart.PRICE in parts) db.priceDao().clear()
    if (ClearPart.TIME in parts) db.consumptionTimeDao().clear()
    if (ClearPart.ITEMS in parts) db.lifecycleDao().deleteItems()
    if (ClearPart.PLANS in parts) {
        db.subscriptionDao().deleteAllBrandUsage()
        db.subscriptionDao().deleteAllSubscriptions()
    }
    if (ClearPart.DEBTS in parts) with(db.moneyFlowDao()) {
        deleteAllAllocations()
        deleteAllSettlements()
        deleteAllItems()
        deleteAllProjects()
        deleteAllContacts()
        deleteAllTitleHistory()
    }
    if (ClearPart.COST in parts) with(db.costInsightDao()) {
        deleteAllTransactionCostTags()
        deleteAllCategoryCostProfiles()
    }
    if (bills) {
        // Preserve rule execution history so an already posted occurrence cannot run again.
        with(db.openHelper.writableDatabase) {
            execSQL("DELETE FROM lifecycle_links")
            execSQL("DELETE FROM price_observations")
            execSQL("UPDATE subscription_renewals SET transaction_id = NULL")
            execSQL("UPDATE money_flow_settlements SET linked_transaction_id = NULL")
            execSQL("UPDATE scheduled_runs SET transaction_id = NULL")
            execSQL("UPDATE scheduled_transactions SET last_transaction_id = NULL")
        }
        db.pendingAutoRecordDao().deleteAll()
        db.transactionDao().deleteAll()
        db.noteUsageStatDao().deleteAll()
        db.importBatchDao().deleteAll()
    }
}

@Composable
internal fun ClearSelection(enabled: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext as? FoldLedgerApplication ?: return
    var step by remember { mutableIntStateOf(0) }
    var parts by remember { mutableStateOf(emptySet<ClearPart>()) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    FoldLedgerCard(surfaceColor = FoldLedgerColors.DangerSurfaceSoft,
        onClick = if (enabled && !busy) ({ parts = emptySet(); step = 1 }) else null) {
        androidx.compose.material3.Text("清除账单或洞察数据", color = FoldLedgerColors.WarmDangerInk,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        androidx.compose.material3.Text("删除后不可恢复", color = FoldLedgerColors.WarmDangerInk,
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
    }
    if (step == 0) return
    val summary = parts.joinToString("、") { it.title }
    val consequence = if (ClearPart.BILLS in parts)
        "所有月份的账单、待确认、导入历史、备注推荐、价格观测、复盘及账单关联将删除。资产余额、物品成本和报告会重算。"
    else if (ClearPart.REFUND in parts) "保留账单。清除退款关联会改变收支统计。" else "保留账单和未选中的板块。"
    LaunchedEffect(step) {
        ready = false
        if (step == 3) kotlinx.coroutines.delay(1200)
        ready = true
    }
    FoldLedgerDangerDialog(
        title = when (step) { 1 -> "选择清除范围"; 2 -> "核对删除范围"; else -> "永久删除？" },
        message = if (step == 1) "默认不选。预测、打卡和年度报告随账单重算。" else "清除后无法恢复",
        confirmText = when { busy -> "处理中…"; step == 1 -> "下一步"; step == 2 -> "我已了解后果"; else -> "永久清除" },
        confirmEnabled = enabled && parts.isNotEmpty() && !busy && ready,
        onDismiss = { if (!busy) step = 0 },
        onConfirm = {
            if (!busy && ready && enabled && parts.isNotEmpty()) {
                ready = false
                if (step < 3) step++ else {
                    busy = true
                    val selected = parts
                    scope.launch {
                        val result = try {
                            if (ClearPart.RUNWAY in selected) app.appContainer.preferencesRepository.replaceRunwaySettings(RunwaySettings())
                            else clearSelected(app.appContainer.database, selected)
                            if (ClearPart.ITEMS in selected) context.getSharedPreferences("home_items", 0).edit().remove("pins").apply()
                            "已清除所选数据"
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { "清除失败，请重新核对" }
                        finally { busy = false; step = 0 }
                        android.widget.Toast.makeText(context, result, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (step == 1) {
                ClearPart.entries.forEach { part ->
                    FoldLedgerSelectionRow(part.title, part in parts, { checked ->
                        parts = if (checked) parts + part else parts - part
                    }, kind = FoldLedgerSelectionKind.Checkbox, enabled = parts.isEmpty() || (part == ClearPart.RUNWAY) == (ClearPart.RUNWAY in parts))
                }
                FoldLedgerBody("生活续航配置单独清除。", secondary = true)
            } else {
                FoldLedgerHeading(summary)
                Spacer(Modifier.height(12.dp))
                FoldLedgerBody(consequence)
                FoldLedgerBody("无法撤销。请先导出备份，已有备份文件不会删除。")
            }
        }
    }
}
