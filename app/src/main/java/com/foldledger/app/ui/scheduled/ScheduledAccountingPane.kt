package com.foldledger.app.ui.scheduled

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.scheduled.ScheduledScheduleMath
import com.foldledger.app.core.data.scheduled.ScheduledTransactionRepository
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.ScheduledRunEntity
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.BillioActionRow
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.BillioStickyFooter
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.SettingsCard
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

data class ScheduledRulePrefill(
    val title: String = "",
    val type: TransactionType = TransactionType.EXPENSE,
    val amountMinor: Long = 0L,
    val primaryCategoryId: Long? = null,
    val subCategoryId: Long? = null,
    val ledgerId: Long? = null,
    val assetId: Long? = null,
    val note: String = ""
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduledAccountingPane(
    rules: List<ScheduledTransactionEntity>,
    pendingRuns: List<ScheduledRunEntity>,
    allCategories: List<CategoryEntity>,
    books: List<LedgerBookEntity>,
    assets: List<AssetAccountEntity>,
    repository: ScheduledTransactionRepository,
    onNotice: (String) -> Unit,
    onOpenEditor: ((Long?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val categoryById = remember(allCategories) { allCategories.associateBy { it.id } }
    val bookById = remember(books) { books.associateBy { it.id } }
    val assetById = remember(assets) { assets.associateBy { it.id } }
    val ruleById = remember(rules) { rules.associateBy { it.id } }

    var editingRuleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var detailRuleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteRuleId by rememberSaveable { mutableStateOf<Long?>(null) }

    val openEditorAction: (Long?) -> Unit = { ruleId ->
        if (onOpenEditor != null) {
            onOpenEditor(ruleId)
        } else {
            editingRuleId = ruleId
            editorOpen = true
        }
    }

    val enabledRules = remember(rules) { rules.filter { it.isEnabled } }
    val editingRule = editingRuleId?.let { ruleById[it] }
    val detailRule = detailRuleId?.let { ruleById[it] }
    val deleteTarget = deleteRuleId?.let { ruleById[it] }

    Column(
        modifier = modifier.fillMaxWidth().testTag("settings_detail_scheduled"),
        verticalArrangement = Arrangement.spacedBy(Workspace.CardGap)
    ) {
        com.foldledger.app.ui.assets.CreditExecutions()
        if (pendingRuns.isNotEmpty()) {
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BillioFeatureIcon(BillioFeatureGlyph.NOTIFICATIONS, size = 22.dp)
                    Text("待确认定时记账", Modifier.weight(1f), fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = Colors.WarmInk)
                    Text("${pendingRuns.size} 笔", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Colors.IconToneAmberInk)
                }
                pendingRuns.forEachIndexed { idx, run ->
                    val rule = ruleById[run.ruleId] ?: return@forEachIndexed
                    val due = LocalDate.ofEpochDay(run.scheduledDay)
                    if (idx > 0) HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(Workspace.ControlShape)
                            .background(Colors.SheetSurface)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val cat = categoryById[rule.primaryCategoryId]
                        CategoryIconView(cat?.iconKey ?: "other", CategoryIconSlot.COMPACT_CONTEXT, rule.title, iconSizeOverride = 24.dp)
                        Column(Modifier.weight(1f)) {
                            Text(rule.title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Colors.WarmInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${due.monthValue}/${due.dayOfMonth} · ${MoneyFormatter.formatDisplay(rule.amountMinor)}", fontSize = 11.5.sp, color = Colors.WarmMutedInk)
                        }
                        FoldLedgerTextAction("跳过", {
                            scope.launch {
                                repository.skipPendingRun(run.id)
                                onNotice("已跳过本期")
                            }
                        })
                        FoldLedgerPrimaryButton("入账", {
                            scope.launch {
                                repository.confirmPendingRun(run.id)
                                onNotice("已确认入账「${rule.title}」")
                            }
                        })
                    }
                }
            }
        }

        if (rules.isNotEmpty()) SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BillioFeatureIcon(BillioFeatureGlyph.SCHEDULED_ACCOUNTING, size = 28.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("共 ${rules.size} 条规则", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Colors.WarmInk)
                    val nextRule = enabledRules.minByOrNull { it.nextRunDay }
                    val subtitle = when {
                        enabledRules.isEmpty() -> "全部已暂停"
                        nextRule != null -> "${enabledRules.size} 条运行中 · 下次 ${ScheduledScheduleMath.relativeNextLabel(nextRule.nextRunDay, today)}"
                        else -> "${enabledRules.size} 条运行中"
                    }
                    Text(text = subtitle, fontSize = 12.sp, color = Colors.WarmMutedInk)
                }
                FoldLedgerPrimaryButton(
                    text = "新建",
                    onClick = { openEditorAction(null) },
                    modifier = Modifier.testTag("scheduled_new_btn")
                )
            }
        }

        if (rules.isEmpty()) {
            SettingsCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BillioFeatureIcon(BillioFeatureGlyph.SCHEDULED_ACCOUNTING, size = 40.dp)
                    Text("还没有定时记账规则", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                    FoldLedgerPrimaryButton(
                        text = "新建定时记账",
                        onClick = { openEditorAction(null) },
                        modifier = Modifier.testTag("scheduled_new_btn")
                    )
                }
            }
        } else {
            SettingsCard {
                rules.forEachIndexed { idx, rule ->
                    val cat = categoryById[rule.primaryCategoryId]
                    val sub = rule.subCategoryId?.let { categoryById[it] }
                    val book = rule.ledgerId?.let { bookById[it] }
                    val asset = rule.assetId?.let { assetById[it] }
                    val income = rule.type == TransactionType.INCOME
                    if (idx > 0) {
                        HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryIconView(
                                iconKey = sub?.iconKey ?: cat?.iconKey ?: "other",
                                slot = CategoryIconSlot.LEDGER_LIST,
                                categoryLabel = rule.title,
                                parentIconKey = cat?.iconKey,
                                iconSizeOverride = 36.dp
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = rule.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (rule.isEnabled) Colors.WarmInk else Colors.WarmMutedInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    ScheduledScheduleMath.frequencySummary(rule),
                                    if (rule.autoPost) "自动入账" else "提醒确认",
                                    book?.name,
                                    asset?.name
                                ).joinToString(" · ")
                                Text(
                                    text = meta,
                                    fontSize = 11.5.sp,
                                    color = Colors.WarmMutedInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = (if (income) "+" else "-") + MoneyFormatter.formatDisplay(rule.amountMinor),
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        !rule.isEnabled -> Colors.WarmMutedInk
                                        income -> Colors.IncomeGreen
                                        else -> Colors.WarmInk
                                    }
                                )
                                if (rule.isEnabled) {
                                    Text(
                                        text = ScheduledScheduleMath.relativeNextLabel(rule.nextRunDay, today),
                                        fontSize = 11.sp,
                                        color = Colors.IconToneGoldInk
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FoldLedgerTextAction("编辑规则", {
                                openEditorAction(rule.id)
                            })
                            FoldLedgerTextAction("详情与操作", { detailRuleId = rule.id })
                        }
                    }
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(detailRule) { rule, open ->
        val cat = categoryById[rule.primaryCategoryId]
        val sub = rule.subCategoryId?.let { categoryById[it] }
        FoldLedgerBottomSheet(
            title = rule.title,
            onDismiss = { detailRuleId = null },
            open = open,
            size = OverlaySize.ACTIONS,
            footerContent = {
                BillioStickyFooter {
                    FoldLedgerSecondaryButton("编辑", {
                        detailRuleId = null
                        openEditorAction(rule.id)
                    })
                    FoldLedgerPrimaryButton(
                        text = "立即记一笔",
                        onClick = {
                            detailRuleId = null
                            scope.launch {
                                runCatching { repository.runRuleNow(rule.id) }
                                    .onSuccess { onNotice("已记入「${rule.title}」") }
                                    .onFailure { onNotice(it.message ?: "记账失败") }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIconView(
                    iconKey = sub?.iconKey ?: cat?.iconKey ?: "other",
                    slot = CategoryIconSlot.PRIMARY_GRID,
                    categoryLabel = rule.title,
                    parentIconKey = cat?.iconKey,
                    iconSizeOverride = 42.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ScheduledScheduleMath.frequencySummary(rule), fontSize = 12.5.sp, color = Colors.WarmMutedInk)
                    Text(
                        text = (if (rule.type == TransactionType.INCOME) "+" else "-") + MoneyFormatter.formatDisplay(rule.amountMinor),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (rule.type == TransactionType.INCOME) Colors.IncomeGreen else Colors.WarmInk
                    )
                }
                FoldLedgerStatusPill(
                    text = if (rule.isEnabled) "运行中" else "已暂停",
                    tint = if (rule.isEnabled) FoldLedgerTint.GREEN else FoldLedgerTint.SLATE
                )
            }
            HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
            FoldLedgerSelectionRow(
                label = if (rule.isEnabled) "启用定时执行" else "已暂停执行",
                checked = rule.isEnabled,
                onCheckedChange = { enabled ->
                    scope.launch {
                        repository.setEnabled(rule.id, enabled)
                        onNotice(if (enabled) "已启用「${rule.title}」" else "已暂停「${rule.title}」")
                    }
                },
                horizontalPadding = 2.dp
            )
            BillioActionRow(
                title = "删除此规则",
                subtitle = "不影响已入账的历史账单",
                danger = true,
                onClick = {
                    detailRuleId = null
                    deleteRuleId = rule.id
                }
            )
        }
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { editorOpen }) { _, open ->
        ScheduledRuleEditorSheet(
            editing = editingRule,
            prefill = null,
            allCategories = allCategories,
            books = books,
            assets = assets,
            open = open,
            onDismiss = { editorOpen = false },
            onSave = { title, type, amountMinor, primaryId, subId, ledgerId, assetId, note, freq, interval, dom, dow, moy, minute, autoPost ->
                scope.launch {
                    try {
                        val existing = editingRule
                        if (existing == null) {
                            repository.createRule(title, type, amountMinor, primaryId, subId, ledgerId, assetId, note, freq, interval, dom, dow, moy, minute, autoPost)
                            onNotice("已创建定时记账「$title」")
                        } else {
                            repository.updateRule(existing.id, title, type, amountMinor, primaryId, subId, ledgerId, assetId, note, freq, interval, dom, dow, moy, minute, autoPost)
                            onNotice("已更新定时记账「$title」")
                        }
                        editorOpen = false
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        onNotice(e.message ?: "保存失败")
                    }
                }
            }
        )
    }

    FoldLedgerRetainedOverlay(deleteTarget) { target, open ->
        FoldLedgerDangerDialog(
            title = "删除定时「${target.title}」？",
            message = "删除后不再按计划自动记账，已入账的历史账单完整保留。",
            confirmText = "确认删除",
            onConfirm = {
                val id = target.id
                deleteRuleId = null
                scope.launch {
                    repository.deleteRule(id)
                    onNotice("已删除定时规则")
                }
            },
            onDismiss = { deleteRuleId = null },
            open = open
        )
    }
}
