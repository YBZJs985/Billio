package com.foldledger.app.ui.assets

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.ui.components.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.assets.AssetAccountOverview
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.BillioFormFieldRow
import com.foldledger.app.ui.components.BillioHeroAmountInput
import com.foldledger.app.ui.components.BillioOptionRow
import com.foldledger.app.ui.components.BillioSectionLabel
import com.foldledger.app.ui.components.BillioStickyFooter
import com.foldledger.app.ui.components.FoldLedgerAmount
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.core.data.assets.canDeleteIndividually
import com.foldledger.app.core.data.assets.canEditAmount
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldChoiceSurface
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun assetKindIcon(kind: AssetAccountKind): PreviewIconKey = when (kind) {
    AssetAccountKind.WECHAT -> PreviewIconKey.WECHAT
    AssetAccountKind.ALIPAY -> PreviewIconKey.ALIPAY
    AssetAccountKind.BANK_CARD -> PreviewIconKey.BANK_CARD
    AssetAccountKind.CREDIT_CARD -> PreviewIconKey.BANK_CARD
    AssetAccountKind.CASH -> PreviewIconKey.WALLET
    AssetAccountKind.INVESTMENT -> PreviewIconKey.FINANCE
    AssetAccountKind.OTHER -> PreviewIconKey.WALLET
}

internal fun assetKindTint(kind: AssetAccountKind): FoldLedgerTint = when (kind) {
    AssetAccountKind.WECHAT -> FoldLedgerTint.WECHAT
    AssetAccountKind.ALIPAY -> FoldLedgerTint.ALIPAY
    AssetAccountKind.BANK_CARD -> FoldLedgerTint.BLUE
    AssetAccountKind.CREDIT_CARD -> FoldLedgerTint.CORAL
    AssetAccountKind.CASH -> FoldLedgerTint.GOLD
    AssetAccountKind.INVESTMENT -> FoldLedgerTint.VIOLET
    AssetAccountKind.OTHER -> FoldLedgerTint.SLATE
}

@Composable
internal fun rememberTransferEditor(
    portfolio: AssetPortfolioSnapshot, repository: AssetAccountRepository, onNotice: (String) -> Unit,
    remove: (com.foldledger.app.core.database.entity.AssetTransferEntity) -> Unit
): (com.foldledger.app.core.database.entity.AssetTransferEntity) -> Unit {
    var editing by remember { mutableStateOf<com.foldledger.app.core.database.entity.AssetTransferEntity?>(null) }
    val scope = rememberCoroutineScope()
    editing?.let { row ->
        val deposit = portfolio.accounts.any { it.account.id == row.toAssetId && it.account.pocket != null }
        var memo by rememberSaveable(row.id) { mutableStateOf(row.note) }
        var amount by rememberSaveable(row.id) { mutableStateOf(MoneyFormatter.formatEdit(row.amountMinor)) }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val parsed = MoneyFormatter.parseYuanToMinorOrNull(amount)
        fun name(id: Long) = portfolio.accounts.find { it.account.id == id }?.account?.name ?: "已归档账户"
        FoldLedgerBottomSheet(title = if (deposit) "编辑存入" else "编辑转账", onDismiss = { if (!saving) editing = null },
            open = true, size = OverlaySize.FORM, footerContent = {
                FoldLedgerPrimaryButton("保存修改", {
                    if (!saving && parsed != null) {
                        saving = true
                        scope.launch {
                            try {
                                repository.editTransferAmount(row, parsed, memo)
                                editing = null
                                onNotice(if (deposit) "已修改存入记录" else "已修改转账金额")
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = (e as? IllegalArgumentException)?.message ?: "无法保存，请核对金额" }
                            finally { saving = false }
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !saving && parsed != null && parsed > 0 && (parsed != row.amountMinor || memo != row.note))
            }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TransferMarks(row, portfolio, 32.dp)
                TransferRoute(name(row.fromAssetId), name(row.toAssetId))
            }
            BillioFormFieldRow(if (deposit) "存入金额" else "转账金额", amount, { if (!saving) { amount = it; error = null } },
                placeholder = "0.00", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            if (deposit) {
                BillioFormFieldRow("备注", memo, { memo = it.take(200) }, placeholder = "选填")
                FoldLedgerBody("只改这笔，两边账户余额同步调整，后续计划不变。", secondary = true)
            }
            if (row.feeMinor > 0) FoldLedgerBody("手续费 ${portfolio.show(row.feeMinor)} 保持不变", secondary = true)
            error?.let { FoldLedgerBody(it) }
            FoldLedgerTextAction(if (deposit) "删除这笔存入" else "删除转账", { editing = null; remove(row) }, enabled = !saving, danger = true)
        }
    }
    return { if (it.canEditAmount) editing = it else remove(it) }
}

// Own the confirmation outside lazy rows so a list refresh cannot retarget an action.
@Composable
internal fun rememberTransferRemoval(
    portfolio: AssetPortfolioSnapshot,
    repository: AssetAccountRepository,
    onNotice: (String) -> Unit
): (com.foldledger.app.core.database.entity.AssetTransferEntity) -> Unit {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var removeTransfer by remember { mutableStateOf<com.foldledger.app.core.database.entity.AssetTransferEntity?>(null) }
    FoldLedgerRetainedOverlay(removeTransfer) { transfer, open ->
        val from = portfolio.accounts.find { it.account.id == transfer.fromAssetId }?.account?.name ?: "转出账户"
        val to = portfolio.accounts.find { it.account.id == transfer.toAssetId }?.account?.name ?: "转入账户"
        val fee = if (transfer.feeMinor > 0) "及手续费 " + portfolio.show(transfer.feeMinor) else ""
        val recurring = if (transfer.isRecurringTransfer) "后续定时转入不变。" else ""
        val at = Instant.ofEpochMilli(transfer.occurredAtEpochMs).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"))
        FoldLedgerDangerDialog(
            title = "删除这笔转账？",
            message = "$at  ·  ${portfolio.show(transfer.amountMinor)}",
            bodyContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TransferMarks(transfer, portfolio, 32.dp)
                    TransferRoute(from, to)
                }
                Text("转出账户将加回 ${portfolio.show(transfer.amountMinor)}$fee，转入账户将扣回相应本金。$recurring" +
                    "仅修改账本，删除后无法撤销。", color = Colors.InkSecondary, fontSize = 14.sp)
            },
            confirmText = "删除转账",
            confirmEnabled = !saving,
            onConfirm = {
                if (open && !saving) {
                    saving = true
                    scope.launch {
                        try {
                            repository.deleteTransfer(transfer)
                            onNotice("已删除转账")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            onNotice(e.message ?: "删除失败")
                        } finally {
                            saving = false
                            removeTransfer = null
                        }
                    }
                }
            },
            onDismiss = { if (!saving) removeTransfer = null },
            open = open
        )
    }

    return { if (!saving && it.canDeleteIndividually) removeTransfer = it }
}

@Composable
internal fun AssetAccountsPane(
    portfolio: AssetPortfolioSnapshot,
    repository: AssetAccountRepository,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val icons = com.foldledger.app.ui.ledger.iconContainer()?.billIcons
    var detailAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var repayId by rememberSaveable { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    var manageTransfers by rememberSaveable { mutableStateOf(false) }
    val remove = rememberTransferRemoval(portfolio, repository, onNotice)
    val requestRemoval = rememberTransferEditor(portfolio, repository, onNotice, remove)
    var transferOpen by rememberSaveable { mutableStateOf(false) }
    var deleteAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    val accountById = remember(portfolio.accounts) { portfolio.accounts.associateBy { it.account.id } }
    val detailAccount = detailAccountId?.let { accountById[it] }
    val editingAccount = editingAccountId?.let { accountById[it] }
    val deleteTarget = deleteAccountId?.let { accountById[it] }

    Column(
        modifier = modifier.fillMaxWidth().testTag("settings_detail_assets"),
        verticalArrangement = Arrangement.spacedBy(Workspace.CardGap)
    ) {
        val today = accountDate()
        val ranked = portfolio.ranking(today)
        var ranking by rememberSaveable { mutableStateOf(false) }
        var settings by rememberSaveable { mutableStateOf(false) }
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Privacy(portfolio, repository)
                Spacer(Modifier.weight(1f))
                FoldLedgerTextAction("设置", { settings = true })
            }
            Worth(portfolio)
            Metrics(portfolio, null)
            if (portfolio.accounts.any { it.account.pocket != null }) {
                Text("自由资金 ${portfolio.show(portfolio.freeFundsMinor)} · 专款预留 ${portfolio.show(portfolio.reservedMinor)}",
                    fontSize = 13.sp, color = Colors.WarmSecondaryInk)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoldLedgerPrimaryButton("+ 添加账户", { editingAccountId = null; editorOpen = true }, Modifier.weight(1f))
                FoldLedgerSecondaryButton("转账 / 还款", { repayId = null; transferOpen = true },
                    Modifier.weight(1f), enabled = portfolio.accounts.size >= 2)
            }
        }
        if (ranked.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().settingsSurface()
                .clickable { ranking = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(previewIcon(PreviewIconKey.CALENDAR),null, Modifier.size(30.dp).clip(CircleShape).background(Colors.AccentYellow).padding(6.dp),tint=Colors.OnAccentYellow)
                Text("今日免息",Modifier.padding(start=7.dp),color=Colors.WarmInk,fontSize=14.sp)
                Spacer(Modifier.weight(1f))
                val (a, period) = ranked.first()
                Text("${a.name}  ${period.days}天  ›",color=Colors.WarmInk,fontWeight=FontWeight.Bold,fontSize=14.sp)
            }
        }
        FoldLedgerRetainedOverlay(Unit.takeIf { ranking }) { _, open ->
            FoldLedgerBottomSheet("今日免息", onDismiss = { ranking = false }, open = open, size = OverlaySize.FORM) {
                ranked.forEach { (a, period) ->
                    BillioFormSelectRow(a.name, "${period.days} 天", {}, enabled = false, showChevron = false, leadingCustom = { AccountLogo(a, 26.dp) },
                        subtitle = "${period.statement} 出账 · ${period.due} 还款")
                }
            }
        }
        FoldLedgerRetainedOverlay(Unit.takeIf { settings }) { _, open ->
            FoldLedgerBottomSheet("净资产设置", onDismiss = { settings = false }, open = open, size = OverlaySize.FORM) {
                com.foldledger.app.ui.reimbursement.ClaimSwitches(short = true)
                com.foldledger.app.ui.reimbursement.BatchHistory(portfolio::show)
                FoldLedgerSelectionRow("将款项往来计入净资产",portfolio.prefs.includeClaims,{ enabled ->
                    scope.launch { repository.preferences { it.copy(includeClaims = enabled) } }
                })
                FoldLedgerSelectionRow("计入未出账分期本金",portfolio.prefs.includeInstallments,{ enabled ->
                    scope.launch { repository.preferences { it.copy(includeInstallments = enabled) } }
                })
                Text("净资产 = 资金 + 专款 + 储值 − 信用待还" +
                    (if (portfolio.prefs.includeInstallments) " − 未出账分期" else "") +
                    (if (portfolio.pendingClaims > 0) " + 应收报销" else "") +
                    (if (portfolio.prefs.includeClaims) " + 别人欠我 + 待收项目款 − 我欠别人" else ""),
                    color = Colors.WarmSecondaryInk, fontSize = 13.sp)
                if (portfolio.pendingClaims > 0) Text("应收报销 ${portfolio.show(portfolio.pendingClaims)}", color=Colors.WarmInk)
                if (portfolio.prefs.includeClaims) Text("应收 ${portfolio.show(portfolio.claims)}   应付 ${portfolio.show(portfolio.payables)}",color=Colors.WarmInk)
            }
        }
        listOf(AccountGroup.CREDIT to "信用账户",AccountGroup.FUND to "资金账户",AccountGroup.SAVINGS_POCKET to "存钱罐",AccountGroup.PREPAID to "储值账户").forEach { (group, label) ->
            val rows = portfolio.accounts.filter { it.account.accountGroup == group }
            if (rows.isNotEmpty()) key(group) {
                var expanded by rememberSaveable { mutableStateOf(true) }
                SettingsCard {
                    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min=42.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(label,Modifier.weight(1f),fontWeight=FontWeight.Bold,color=Colors.WarmInk,fontSize=15.sp)
                        Text(portfolio.show(rows.sumOf { if (it.isCreditCard) -it.creditDebtMinor else it.currentBalanceMinor }),
                            fontWeight=FontWeight.SemiBold,color=Colors.WarmInk,fontSize=15.sp)
                        Icon(previewIcon(PreviewIconKey.CHEVRON_DOWN), if (expanded) "收起" else "展开",
                            Modifier.padding(start=8.dp).size(16.dp).rotate(if (expanded) 180f else 0f),tint=Colors.WarmMutedInk)
                    }
                    if (expanded) rows.forEach { row ->
                        HorizontalDivider(color=Colors.WarmLine,thickness=0.5.dp)
                        if (row.account.pocket != null) PocketRow(row, portfolio, repository, today) {
                            detailAccountId = row.account.id
                        } else AssetRow(row,portfolio,today) { detailAccountId = row.account.id }
                    }
                }
            }
        }

        if (portfolio.recentTransfers.isNotEmpty()) {
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("近期转账与还款", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Colors.InkPrimary)
                    if (portfolio.recentTransfers.any { it.canDeleteIndividually }) {
                        FoldLedgerTextAction(if (manageTransfers) "完成" else "管理", { manageTransfers = !manageTransfers })
                    } else Text("${portfolio.recentTransfers.size} 笔", fontSize = 12.sp, color = Colors.InkMuted)
                }
                portfolio.recentTransfers.take(if (manageTransfers) portfolio.recentTransfers.size else 8).forEachIndexed { idx, xfer ->
                    if (idx > 0) HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                    val fromName = accountById[xfer.fromAssetId]?.account?.name ?: "已删账户"
                    val toName = accountById[xfer.toAssetId]?.account?.name ?: "已删账户"
                    val dateStr = remember(xfer.occurredAtEpochMs) {
                        Instant.ofEpochMilli(xfer.occurredAtEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("M/d HH:mm"))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TransferMarks(xfer, portfolio, 32.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            TransferRoute(fromName, toName, 13.5.sp)
                            Text(
                                text = listOfNotNull(dateStr, xfer.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                                fontSize = 11.5.sp,
                                color = Colors.InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(portfolio.show(xfer.amountMinor), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Colors.InkPrimary)
                        if (manageTransfers && xfer.canDeleteIndividually) {
                            FoldLedgerTextAction(if (xfer.canEditAmount) "编辑" else "删除", { requestRemoval(xfer) }, danger = !xfer.canEditAmount, horizontalPadding = 4.dp)
                        }
                    }
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(detailAccount) { item, open ->
        AssetAccountDetailSheet(
            overview = item, repository = repository, portfolio = portfolio,
            onRemoveTransfer = requestRemoval,
            onRepay = { detailAccountId = null; repayId = item.account.id; transferOpen = true },
            open = open,
            onDismiss = { detailAccountId = null },
            onCalibrate = { targetMinor ->
                scope.launch {
                    runCatching { repository.calibrateBalance(item.account.id, targetMinor, item.currentBalanceMinor) }
                        .onSuccess { onNotice("已校准「${item.account.name}」余额") }
                        .onFailure { onNotice(it.message ?: "校准失败") }
                }
            },
            onSetDefault = {
                scope.launch {
                    runCatching { repository.setDefaultAccount(item.account.id) }
                        .onSuccess { onNotice("已设为默认账户") }
                }
            },
            onEdit = {
                detailAccountId = null
                editingAccountId = item.account.id
                editorOpen = true
            },
            onDelete = {
                detailAccountId = null
                deleteAccountId = item.account.id
            }
        )
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { editorOpen }) { _, open ->
        AssetAccountEditorSheet(
            editing = editingAccount, repository = repository,
            open = open,
            onDismiss = { editorOpen = false },
            funds = portfolio.accounts.map { it.account }.filter { it.accountGroup == AccountGroup.FUND },
            onSave = save@{ value, photo, balanceEdit ->
                if (saving) return@save
                saving = true
                scope.launch {
                    try {
                        repository.atomic {
                            if (photo != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                requireNotNull(icons).restore(requireNotNull(value.brandIconKey), photo)
                            }
                            repository.saveAccount(value, balanceEdit)
                        }
                        onNotice("已保存「${value.name}」")
                        editorOpen = false
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        onNotice(e.message ?: "保存失败")
                    } finally { saving = false }
                }
            }
        )
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { transferOpen }) { _, open ->
        AssetTransferSheet(
            accounts = portfolio.accounts.map { it.account },
            target = repayId?.let { accountById[it] },
            open = open,
            onDismiss = { transferOpen = false },
            onSubmit = transfer@{ fromId, toId, amountMinor, feeMinor, note ->
                if (saving) return@transfer
                saving = true
                scope.launch {
                    var duplicate = false
                    runCatching { repository.recordTransfer(fromId, toId, amountMinor, feeMinor, note = note,
                        onDuplicate = { duplicate = true }) }
                        .onSuccess {
                            transferOpen = false
                            onNotice(if (duplicate) "已合并今天的同额转入，未重复扣款" else "已记录内部转账")
                        }
                        .onFailure { onNotice(it.message ?: "转账失败") }
                    saving = false
                }
            }
        )
    }

    FoldLedgerRetainedOverlay(deleteTarget) { target, open ->
        FoldLedgerDangerDialog(
            title = if (target.account.pocket != null) "删除存钱罐「${target.account.name}」？" else "删除账户「${target.account.name}」？",
            message = if (target.account.pocket != null) jarDeleteMessage(target, portfolio) else "删除后历史账单仍完整保留，仅解除与该账户的关联。",
            confirmText = if (target.account.pocket != null) "删除存钱罐" else "删除账户",
            onConfirm = {
                val id = target.account.id
                deleteAccountId = null
                scope.launch {
                    runCatching { repository.deleteAccount(id) }
                        .onSuccess { onNotice("已删除账户") }
                        .onFailure { onNotice(it.message ?: "删除失败") }
                }
            },
            onDismiss = { deleteAccountId = null },
            open = open
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssetAccountDetailSheet(
    overview: AssetAccountOverview,
    repository: AssetAccountRepository,
    portfolio: AssetPortfolioSnapshot,
    onRemoveTransfer: (com.foldledger.app.core.database.entity.AssetTransferEntity) -> Unit,
    onRepay: () -> Unit,
    open: Boolean,
    onDismiss: () -> Unit,
    onCalibrate: (Long) -> Unit,
    onSetDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val acc = overview.account
    var calibrating by rememberSaveable(acc.id) { mutableStateOf(false) }
    var targetText by rememberSaveable(acc.id) {
        mutableStateOf(
            if (overview.isCreditCard) MoneyFormatter.formatEdit(overview.creditDebtMinor)
            else MoneyFormatter.formatEdit(overview.currentBalanceMinor)
        )
    }

    FoldLedgerBottomSheet(
        title = acc.name,
        onDismiss = onDismiss,
        open = open,
        size = OverlaySize.FORM,
        footerContent = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoldLedgerSecondaryButton("编辑", onEdit)
                FoldLedgerPrimaryButton(
                    text = if (calibrating) "保存余额" else "校准余额",
                    onClick = {
                        if (!calibrating) {
                            calibrating = true
                        } else {
                            val parsed = parseSignedYuanToMinor(targetText) ?: return@FoldLedgerPrimaryButton
                            val signed = if (overview.isCreditCard && parsed > 0L) -parsed else parsed
                            onCalibrate(signed)
                            calibrating = false
                            onDismiss()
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
            if (acc.pocket != null) JarLogo(acc, 32.dp) else AccountLogo(acc, 32.dp)
            Column(Modifier.weight(1f)) {
                Text(if (overview.isCreditCard) "当前待还" else "当前余额", fontSize = 12.sp, color = Colors.WarmMutedInk)
                if (portfolio.prefs.hidden) Text("****", color=Colors.WarmInk) else FoldLedgerAmount(
                    amountMinor = if (overview.isCreditCard) overview.creditDebtMinor else overview.currentBalanceMinor,
                    display = true,
                    displayLimit = 28
                )
            }
        }

        if (acc.pocket != null) {
            PocketActions(overview, portfolio, repository, onRepay)
        }
        FoldLedgerDisclosure(visible = calibrating) {
            BillioFormFieldRow(
                label = if (overview.isCreditCard) "实际待还" else "实际余额",
                value = targetText,
                onValueChange = { targetText = it },
                placeholder = "0.00",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        }

        HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
        if (overview.isCreditCard) {
            BillioFormSelectRow("还款与自动扣款设置", if (acc.autoRepayEnabled) "已开启" else "设置", onEdit)
            if (overview.creditDebtMinor > 0) FoldLedgerSecondaryButton("还款", onRepay, Modifier.fillMaxWidth())
        }
        Text("累计支出 ${portfolio.show(overview.expenseMinor)}  ·  收入 ${portfolio.show(overview.incomeMinor)}", color=Colors.WarmSecondaryInk, fontSize=13.sp)
        com.foldledger.app.ui.reimbursement.BatchHistory(portfolio::show, acc.id)
        if (acc.pocket != null) JarHistory(repository, portfolio, acc.id)
        AccountHistory(repository, portfolio, acc.id, onRemoveTransfer)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (acc.pocket == null && !acc.isDefault) {
                FoldLedgerTextAction("设为默认账户", { onSetDefault(); onDismiss() })
            } else if (acc.isDefault) {
                FoldLedgerStatusPill("当前默认账户", FoldLedgerTint.GOLD)
            }
            FoldLedgerTextAction(if (acc.pocket != null) "删除存钱罐" else "删除账户", onDelete, danger = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssetTransferSheet(
    accounts: List<AssetAccountEntity>,
    target: AssetAccountOverview?,
    open: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Long, Long, Long, Long, String) -> Unit
) {
    var fromId by rememberSaveable { mutableStateOf(target?.account?.pocket?.autoDepositSourceAccountId ?: target?.account?.autoRepaySourceAccountId ?: accounts.firstOrNull { it.accountGroup == AccountGroup.FUND }?.id ?: 0L) }
    var toId by rememberSaveable { mutableStateOf(target?.account?.id ?: accounts.firstOrNull { it.id != fromId }?.id ?: 0L) }
    var amountText by rememberSaveable { mutableStateOf(target?.let { MoneyFormatter.formatEdit(it.account.pocket?.autoDepositAmountMinor ?: it.creditDebtMinor) }.orEmpty()) }
    val repay = accounts.find { it.id == toId }?.accountGroup == AccountGroup.CREDIT
    val pocket = accounts.find { it.id == toId }?.pocket != null
    var feeText by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val amountMinor = MoneyFormatter.parseYuanToMinorOrNull(amountText)
    val feeMinor = if (repay || pocket || feeText.isBlank()) 0L else MoneyFormatter.parseYuanToMinorOrNull(feeText) ?: -1L
    val valid = accounts.any { it.id == fromId && (!repay && !pocket || it.accountGroup == AccountGroup.FUND && (!pocket || it.includeInNetWorth)) } &&
        toId > 0L && fromId != toId && amountMinor != null && amountMinor > 0L && feeMinor >= 0L

    FoldLedgerBottomSheet(
        title = if (repay) "信用还款" else "转账 / 还款",
        onDismiss = onDismiss,
        open = open,
        size = OverlaySize.FORM,
        footerContent = {
            BillioStickyFooter {
                FoldLedgerSecondaryButton("取消", onDismiss)
                FoldLedgerPrimaryButton(
                    text = if (repay) "确认还款" else "确认转账",
                    onClick = { onSubmit(fromId, toId, requireNotNull(amountMinor), feeMinor, note) },
                    modifier = Modifier.weight(1f),
                    enabled = valid
                )
            }
        }
    ) {
        BillioHeroAmountInput(
            amountText = amountText,
            onAmountChange = { amountText = it },
            hintText = "输入转账金额",
            fontSize = 44.sp
        )
        HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)

        BillioSectionLabel("转出账户")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.filter { it.accountGroup != AccountGroup.CREDIT && (!repay && !pocket || it.accountGroup == AccountGroup.FUND && (!pocket || it.includeInNetWorth)) }.forEach { acc ->
                val chosen = fromId == acc.id
                val src = remember("from_${acc.id}") { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .foldChoiceSurface(chosen, CircleShape)
                        .clickable(src, indication = null, role = Role.RadioButton) { fromId = acc.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AccountLogo(acc, 19.dp)
                    Text(acc.name, fontSize = 12.5.sp, color = Colors.WarmInk)
                }
            }
        }

        BillioSectionLabel("转入账户")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.filter { target == null || it.id == target.account.id }.forEach { acc ->
                val chosen = toId == acc.id
                val src = remember("to_${acc.id}") { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .foldChoiceSurface(chosen, CircleShape)
                        .clickable(src, indication = null, role = Role.RadioButton) { toId = acc.id }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AccountLogo(acc, 19.dp)
                    Text(acc.name, fontSize = 12.5.sp, color = Colors.WarmInk)
                }
            }
        }

        if (repay || pocket) Text(if (pocket) "转入专款 · 不计入支出" else "内部还款 · 不计入支出",color=Colors.TintGoldInk) else BillioFormFieldRow(
            label = "手续费",
            value = feeText,
            onValueChange = { feeText = it },
            placeholder = "0.00",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        BillioFormFieldRow(
            label = "备注",
            value = note,
            onValueChange = { note = it.take(120) },
            placeholder = "例如：还信用卡、零钱提现",
            showBottomDivider = false
        )
    }
}

/**
 * 记账快捷居中选择资产账户弹窗。
 */
@Composable
internal fun AssetAccountPickerSheet(
    accounts: List<AssetAccountOverview>,
    hidden: Boolean = false,
    selectedAssetId: Long?,
    allowUnbound: Boolean = true,
    open: Boolean,
    onSelect: (Long?) -> Unit,
    onManageAssets: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        open = open,
        size = OverlaySize.SELECTION,
        placement = OverlayPlacement.CENTER
    ) {
        FoldLedgerModalHeader(title = "选择账户", onClose = onDismiss)
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (allowUnbound) BillioOptionRow(
                title = "不关联账户",
                selected = selectedAssetId == null,
                leading = {
                    Icon(previewIcon(PreviewIconKey.WALLET), null, tint = Colors.WarmMutedInk, modifier = Modifier.size(18.dp))
                },
                onClick = { onSelect(null); onDismiss() },
                showBottomDivider = accounts.isNotEmpty()
            )
            accounts.forEachIndexed { idx, overview ->
                val acc = overview.account
                val selected = selectedAssetId == acc.id
                BillioOptionRow(
                    title = acc.name,
                    subtitle = if (hidden) "****" else if (overview.isCreditCard) "待还 ${MoneyFormatter.formatDisplay(overview.creditDebtMinor)}"
                        else MoneyFormatter.formatDisplay(overview.currentBalanceMinor),
                    selected = selected,
                    leading = {
                        AccountLogo(acc, 23.dp)
                    },
                    onClick = { onSelect(acc.id); onDismiss() },
                    showBottomDivider = idx < accounts.lastIndex
                )
            }
        }
        if (onManageAssets != null) {
            FoldLedgerTextAction(
                text = "管理资产账户",
                onClick = { onDismiss(); onManageAssets() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun parseSignedYuanToMinor(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val negative = trimmed.startsWith("-")
    val absStr = if (negative) trimmed.drop(1).trim() else trimmed
    val minor = MoneyFormatter.parseYuanToMinorOrNull(absStr) ?: return null
    return if (negative) -minor else minor
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(options: List<String>, current: String?, select: (String) -> Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            val chosen = current == option
            // Inset the entire capsule so both ends keep the same centre and rim width.
            Text(option, Modifier.softGlass(CircleShape)
                .selectable(chosen, role = Role.RadioButton) { select(option) }
                .padding(2.dp)
                .background(if (chosen) Colors.AccentYellow else Color.Transparent, CircleShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
                color = if (chosen) Colors.OnAccentYellow else Colors.WarmInk,
                fontSize = 13.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
internal fun AccountDayGrid(selected: Int?, onPick: (Int?) -> Unit) {
    val tick = rememberPickerTick()
    Column(Modifier.fillMaxWidth().testTag("account_day_grid")) {
        repeat(5) { row ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { column ->
                    val day = 1 + row * 7 + column
                    if (day <= 31) {
                        PickerCell(day.toString(), selected == day, { tick(); onPick(day) },
                            Modifier.weight(1f), description = "每月${day}日")
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
        FoldLedgerTextAction("未设置", { onPick(null) }, Modifier.align(Alignment.End))
    }
}

@Composable
private fun AssetAccountEditorSheet(
    editing: AssetAccountOverview?, repository: AssetAccountRepository, open: Boolean, onDismiss: () -> Unit,
    funds: List<AssetAccountEntity>, onSave: (AssetAccountEntity, ByteArray?, JarBalanceEdit?) -> Unit
) {
    val old = editing?.account
    var group by rememberSaveable { mutableStateOf(old?.accountGroup ?: AccountGroup.FUND) }
    var kind by rememberSaveable { mutableStateOf(old?.kindType ?: AssetAccountKind.BANK_CARD) }
    var pendingPhoto by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    var logo by rememberSaveable { mutableStateOf(old?.brandIconKey) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var balance by rememberSaveable { mutableStateOf("") }
    var tail by rememberSaveable { mutableStateOf(old?.lastFour.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var keywords by rememberSaveable { mutableStateOf(old?.autoMatchKeywords.orEmpty()) }
    var include by rememberSaveable { mutableStateOf(old?.includeInNetWorth ?: true) }
    var limit by rememberSaveable { mutableStateOf(old?.creditLimitMinor?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var installments by rememberSaveable { mutableStateOf(old?.installmentRemainingMinor?.takeIf { it > 0 }?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var statement by rememberSaveable { mutableStateOf(old?.billingDay) }
    var due by rememberSaveable { mutableStateOf(old?.repaymentDay) }
    var selecting by rememberSaveable { mutableStateOf("") }
    var enabled by rememberSaveable { mutableStateOf(old?.autoRepayEnabled ?: false) }
    var source by rememberSaveable { mutableStateOf(old?.autoRepaySourceAccountId) }
    var mode by rememberSaveable { mutableStateOf(old?.autoRepayMode ?: AutoRepayMode.REMINDER_ONLY) }
    var fixed by rememberSaveable { mutableStateOf(old?.autoRepayFixedAmountMinor?.let(MoneyFormatter::formatEdit).orEmpty()) }
    var days by rememberSaveable { mutableStateOf(old?.remindDaysBefore ?: 3) }
    val groups = mapOf("资金账户" to AccountGroup.FUND,"信用账户" to AccountGroup.CREDIT,"储值账户" to AccountGroup.PREPAID, "存钱罐" to AccountGroup.SAVINGS_POCKET)
    if (group == AccountGroup.SAVINGS_POCKET) {
        PocketEditor(editing, funds.filter { it.includeInNetWorth }, repository, open, onDismiss,
            { group = AccountGroup.FUND }, { value, edit -> onSave(value, null, edit) })
        return
    }
    val credit = group == AccountGroup.CREDIT
    val type = when (group) {
        AccountGroup.FUND -> kind
        AccountGroup.CREDIT -> AssetAccountKind.CREDIT_CARD
        AccountGroup.SAVINGS_POCKET, AccountGroup.PREPAID -> AssetAccountKind.OTHER
    }
    val modes = mapOf("自动全额还清" to AutoRepayMode.FULL_BALANCE, "自动定额还款" to AutoRepayMode.FIXED_AMOUNT, "仅到期提醒" to AutoRepayMode.REMINDER_ONLY)
    val start = if (balance.isBlank()) 0L else parseSignedYuanToMinor(balance)
    val amount = MoneyFormatter.parseYuanToMinorOrNull(fixed)
    val creditLimit = MoneyFormatter.parseYuanToMinorOrNull(limit)
    val principal = if (installments.isBlank()) 0L else MoneyFormatter.parseYuanToMinorOrNull(installments)
    val valid = start != null && (!credit || (principal != null && (limit.isBlank() || (creditLimit ?: 0L) > 0L) &&
        (!enabled || (due != null && funds.any { it.id == source } && (mode != AutoRepayMode.FIXED_AMOUNT || (amount ?: 0L) > 0)))))
    val moneyKeys = KeyboardOptions(keyboardType=KeyboardType.Decimal)
    val ui = LocalAssets.current
    val title = if (old == null) "添加账户" else if (credit) "还款与自动扣款设置" else "编辑账户"
    FoldLedgerBottomSheet(title,onDismiss=onDismiss,open=open,size=OverlaySize.FORM,footerContent={
        BillioStickyFooter {
            FoldLedgerSecondaryButton("取消",onDismiss)
            FoldLedgerPrimaryButton("保存",{
                val label = name.trim().ifBlank { if (group==AccountGroup.PREPAID) "储值卡" else type.label }
                val initial = requireNotNull(start)
                onSave((old ?: AssetAccountEntity(name=label)).copy(name=label,kind=type.name,accountGroup=group,
                    brandIconKey=logo,iconKey=type.defaultIconKey,colorToken=type.defaultColorToken,
                    initialBalanceMinor=if (credit && initial > 0) -initial else initial,
                    lastFour=tail,note=note,includeInNetWorth=include,autoMatchKeywords=keywords.trim().ifBlank { null },
                    creditLimitMinor=creditLimit.takeIf { credit },billingDay=statement.takeIf { credit },repaymentDay=due.takeIf { credit },
                    installmentRemainingMinor=if (credit) principal ?: 0 else 0,
                    autoRepayEnabled=credit && enabled,autoRepayMode=mode,autoRepaySourceAccountId=source.takeIf { credit },
                    autoRepayFixedAmountMinor=amount.takeIf { credit && mode == AutoRepayMode.FIXED_AMOUNT },remindDaysBefore=days), pendingPhoto, null)
            },Modifier.weight(1f),enabled=valid)
        }
    }) {
        if (old == null) Choices(groups.keys.toList(),groups.entries.first { it.value == group }.key) {
            group = groups.getValue(it)
        }
        if (group == AccountGroup.FUND) {
            val options = AssetAccountKind.entries.filterNot { it.isLiability }
            Choices(options.map { it.label },kind.label) { picked -> kind = options.first { it.label == picked } }
        }
        BillioFormFieldRow("账户名称",name,{ name=it.take(24) },placeholder=when(group) {
            AccountGroup.CREDIT -> "信用卡、花呗、京东白条"
            AccountGroup.PREPAID -> "饭卡、公交卡"
            else -> type.label
        })
        BrandField(logo, name, type, pendingPhoto) { key, brand, photo ->
            pendingPhoto = photo
            logo = key
            if (old == null && name.isBlank() && brand != null) {
                name = brand.title
                if (brand.group == BrandGroup.CREDIT) group = AccountGroup.CREDIT
                if (group == AccountGroup.FUND) kind = when (brand.key) {
                    "alipay" -> AssetAccountKind.ALIPAY
                    "wechat" -> AssetAccountKind.WECHAT
                    else -> AssetAccountKind.BANK_CARD
                }
            }
        }
        if (old == null) BillioFormFieldRow(if (credit) "当前待还" else "当前余额",balance,{ balance=it },placeholder="0.00",keyboardOptions=moneyKeys)
        if (credit) {
            BillioFormFieldRow("信用额度",limit,{ limit=it },placeholder="选填",keyboardOptions=moneyKeys)
            listOf("账单日" to statement,"还款日" to due).forEach { (label,day) ->
                BillioFormSelectRow(label,day?.let { "每月 ${it} 日" } ?: "选择日期",{ selecting=if (selecting==label) "" else label })
            }
            FoldLedgerRetainedOverlay(selecting.takeIf { it.isNotBlank() }) { label, visible ->
                FoldLedgerBottomSheet(label, onDismiss = { selecting = "" }, open = visible, size = OverlaySize.SELECTION) {
                    AccountDayGrid(if (label == "账单日") statement else due) {
                        if (label == "账单日") statement = it else due = it
                        selecting = ""
                    }
                }
            }
            if (statement != null && due != null) {
                val period = interestPeriod(accountDate(),requireNotNull(statement),requireNotNull(due))
                Text("今日免息 ${period.days} 天 · ${period.due} 还款",color=Colors.TintGoldInk,fontSize=13.sp)
            }
            BillioFormFieldRow("未出账分期本金",installments,{ installments=it },placeholder="0.00",keyboardOptions=moneyKeys)
            FoldLedgerSelectionRow("到期扣款 / 提醒",enabled,{ enabled=it })
            if (enabled) {
                Text("仅自动记入账本，不发起银行扣款",color=Colors.WarmSecondaryInk,fontSize=12.sp)
                if (due == null) Text("请先选择还款日",color=Colors.WarmDangerInk)
                BillioSectionLabel("扣款资金账户")
                if (funds.isEmpty()) Text("请先添加资金账户",color=Colors.WarmDangerInk)
                funds.forEach { a -> BillioOptionRow(a.name + a.lastFour,source == a.id,{ source=a.id }, leading = { AccountLogo(a, 24.dp) }) }
                BillioSectionLabel("扣款模式")
                Choices(modes.keys.toList(),modes.entries.first { it.value==mode }.key) { mode=modes.getValue(it) }
                if (mode == AutoRepayMode.FIXED_AMOUNT) BillioFormFieldRow("定额还款",fixed,{fixed=it},placeholder="0.00",keyboardOptions=moneyKeys)
                BillioSectionLabel("提前提醒")
                Choices(listOf("1 天","3 天","5 天"),"$days 天") { days=it.first().digitToInt() }
                if (ui != null) FoldLedgerTextAction("通知权限",ui.notifications)
            }
        }
        if (type == AssetAccountKind.BANK_CARD || credit) BillioFormFieldRow("卡尾号",tail,
            { tail=it.filter(Char::isDigit).take(4) },placeholder="选填",keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        BillioFormFieldRow("自动记账匹配词",keywords,{ keywords=it.take(160) },placeholder="4859,招商银行")
        FoldLedgerSelectionRow("计入净资产",include,{include=it})
        BillioFormFieldRow("备注",note,{note=it.take(200)},placeholder="选填")
    }
}
