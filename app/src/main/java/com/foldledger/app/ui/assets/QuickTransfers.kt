package com.foldledger.app.ui.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.foldledger.app.core.data.assets.canDeleteIndividually
import com.foldledger.app.core.data.assets.canEditAmount
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.assets.AssetAccountOverview
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AccountGroup
import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.database.entity.SavingEntry
import com.foldledger.app.core.database.entity.TransferKind
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.previewIcon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val LocalQuickTransfer = compositionLocalOf { false }
internal val LocalTransferRows = compositionLocalOf<List<AssetTransferEntity>> { emptyList() }

@Composable
internal fun monthTransfers(db: FoldLedgerDatabase, month: YearMonthKey, book: Long, firstDay: Int = 1): List<AssetTransferEntity> {
    // Transfers are portfolio movements, with no per-book association or effect on totals.
    if (book != 0L) return emptyList()
    val zone = ZoneId.systemDefault()
    return key(month, zone, firstDay) {
        val flow = remember(db, month, zone, firstDay) {
            val (start, end) = com.foldledger.app.core.model.BillingMonthCycle.bounds(month.toJavaYearMonth(), firstDay)
            db.assetAccountDao().monthTransfers(start.atStartOfDay(zone).toInstant().toEpochMilli(),
                end.atStartOfDay(zone).toInstant().toEpochMilli())
        }
        flow.collectAsStateWithLifecycle(initialValue = emptyList()).value
    }
}

internal val LocalSavingRows = compositionLocalOf<List<SavingEntry>> { emptyList() }

@Composable
internal fun monthSavings(db: FoldLedgerDatabase, month: YearMonthKey, book: Long, firstDay: Int = 1): List<SavingEntry> {
    // Transfers are portfolio movements, with no per-book association or effect on totals.
    if (book != 0L) return emptyList()
    val zone = ZoneId.systemDefault()
    return key(month, zone, firstDay) {
        val flow = remember(db, month, zone, firstDay) {
            val (start, end) = com.foldledger.app.core.model.BillingMonthCycle.bounds(month.toJavaYearMonth(), firstDay)
            db.assetAccountDao().monthSavings(start.atStartOfDay(zone).toInstant().toEpochMilli(),
                end.atStartOfDay(zone).toInstant().toEpochMilli())
        }
        flow.collectAsStateWithLifecycle(initialValue = emptyList()).value
    }
}

internal data class TimelineItem(val bill: PreviewTransaction? = null, val transfer: AssetTransferEntity? = null,
                                val saving: SavingEntry? = null) {
    val key: Any get() = bill?.id ?: saving?.let { "saving_${it.id}" } ?: "transfer_" + requireNotNull(transfer).id
    val time get() = bill?.occurredAtEpochMs ?: transfer?.occurredAtEpochMs ?: saving?.atMs ?: 0L
}
internal data class TimelineDay(val group: PreviewDayGroup, val rows: List<TimelineItem>)

internal fun timeline(groups: List<PreviewDayGroup>, transfers: List<AssetTransferEntity>, zone: ZoneId, savings: List<SavingEntry> = emptyList()): List<TimelineDay> {
    fun bills(day: PreviewDayGroup) = day.items.map { TimelineItem(bill = it) }
    if (transfers.isEmpty() && savings.isEmpty()) return groups.map { TimelineDay(it, bills(it)) }
    val days = groups.associateBy { it.dateKey }.toMutableMap()
    val byDate = (transfers.map { TimelineItem(transfer = it) } + savings.map { TimelineItem(saving = it) })
        .groupBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
    byDate.keys.forEach { date ->
        days.getOrPut(date.toString()) {
            PreviewDayGroup("${date.monthValue}月${date.dayOfMonth}日", LedgerDataMapper.formatWeekdayCn(date.dayOfWeek),
                0, 0, emptyList(), date.toString())
        }
    }
    val moves = byDate.mapKeys { it.key.toString() }
    return days.values.sortedByDescending { it.dateKey }.map { day ->
        val items = bills(day) + moves[day.dateKey].orEmpty()
        TimelineDay(day, items.sortedByDescending { it.time })
    }
}

@Composable
internal fun TransferMarks(item: AssetTransferEntity, portfolio: AssetPortfolioSnapshot, size: Dp) {
    val from = portfolio.accounts.find { it.account.id == item.fromAssetId }?.account
    val to = portfolio.accounts.find { it.account.id == item.toAssetId }?.account
    if (from == null || to == null) {
        Icon(previewIcon(PreviewIconKey.TRANSFER), null, tint = Colors.TintGoldInk, modifier = Modifier.size(size))
        return
    }
    Box(Modifier.size(size)) {
        AccountLogo(from, size * .69f)
        Box(Modifier.align(Alignment.BottomEnd).background(Colors.CanvasBg, CircleShape).padding(1.dp)) {
            AccountLogo(to, size * .69f)
        }
    }
}

@Composable
internal fun TransferRoute(from: String, to: String, fontSize: TextUnit = 14.sp, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics { contentDescription = "从${from}转入${to}" },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(from, Modifier.weight(1f, fill = false), fontSize = fontSize, fontWeight = FontWeight.SemiBold,
            color = Colors.InkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Icon(previewIcon(PreviewIconKey.ARROW_UP), null, Modifier.size(18.dp).rotate(90f), tint = Colors.InkSecondary)
        Text(to, Modifier.weight(1f, fill = false), fontSize = fontSize, fontWeight = FontWeight.SemiBold,
            color = Colors.InkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TransferTimelineRow(item: AssetTransferEntity, portfolio: AssetPortfolioSnapshot,
    edit: ((AssetTransferEntity) -> Unit)? = null, requestRemoval: (AssetTransferEntity) -> Unit) {
    val jar = portfolio.accounts.firstOrNull { it.account.id == item.toAssetId }?.account?.takeIf { it.pocket != null }
    val editable = item.canEditAmount && edit != null
    fun name(id: Long) = portfolio.accounts.firstOrNull { it.account.id == id }?.account?.name ?: "已归档账户"
    val at = Instant.ofEpochMilli(item.occurredAtEpochMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    val kind = if (item.transferKind == TransferKind.CREDIT_REPAYMENT) "还款" else "转账"
    val action = if (item.canDeleteIndividually) Modifier.combinedClickable(
        role = Role.Button, onClickLabel = if (editable) "编辑转账" else "删除转账", onLongClickLabel = "删除转账",
        onClick = { if (editable) edit?.invoke(item) else requestRemoval(item) }, onLongClick = { requestRemoval(item) }
    ) else Modifier
    Row(Modifier.fillMaxWidth().then(action).padding(horizontal = Workspace.RowInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (jar != null) JarLogo(jar, Workspace.RowIcon) else TransferMarks(item, portfolio, Workspace.RowIcon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (jar != null) Text("存入 · ${jar.name}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = Colors.InkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            else TransferRoute(name(item.fromAssetId), name(item.toAssetId))
            val subtitle = listOfNotNull(if (jar != null) name(item.fromAssetId) else kind, at, if (item.feeMinor > 0) "手续费 " + portfolio.show(item.feeMinor) else null,
                item.note.takeIf { it.isNotBlank() }).joinToString(" · ")
            Text(subtitle, fontSize = 12.sp, color = Colors.InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(portfolio.show(item.amountMinor), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = Colors.InkPrimary, modifier = Modifier.widthIn(max = 150.dp))
        if (item.canDeleteIndividually) {
            Icon(previewIcon(if (editable) PreviewIconKey.EDIT else PreviewIconKey.TRASH), null, tint = Colors.InkMuted, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun QuickTransferAccounts(ui: AssetUi, draft: PreviewEntryDraft, change: (PreviewEntryDraft) -> Unit,
    modifier: Modifier, compact: Boolean) {
    val accounts = ui.data.accounts
    val from = accounts.firstOrNull { it.account.id == draft.transferFrom }
    val to = accounts.firstOrNull { it.account.id == draft.transferTo }
    var picker by rememberSaveable { mutableStateOf(0) }
    val repay = to?.account?.accountGroup == AccountGroup.CREDIT
    val pocket = to?.account?.accountGroup == AccountGroup.SAVINGS_POCKET
    val amount = MoneyFormatter.parseYuanToMinorOrNull(draft.amountDisplay) ?: 0L
    val fee = MoneyFormatter.parseYuanToMinorOrNull(draft.transferFee) ?: 0L
    val out = if (amount <= Long.MAX_VALUE - fee) MoneyFormatter.formatDisplay(amount + fee) else "—"
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 15.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)) {
        TransferAccount(from, "转出账户", "−$out", ui.data, compact) { picker = 1 }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            FoldLedgerBody(if (repay) "信用还款" else "内部转账", secondary = true)
            val canSwap = from != null && to != null && !repay &&
                (from.account.accountGroup != AccountGroup.SAVINGS_POCKET || to.account.accountGroup == AccountGroup.FUND)
            val ink = if (canSwap) Colors.InkPrimary else Colors.InkMuted
            Row(Modifier.heightIn(min = 48.dp).clickable(enabled = canSwap, role = Role.Button) {
                change(draft.copy(transferFrom = draft.transferTo, transferTo = draft.transferFrom, transferFee = ""))
            }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(previewIcon(PreviewIconKey.TRANSFER), null, Modifier.size(18.dp).rotate(90f), tint = ink)
                Text("交换", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink)
            }
        }
        TransferAccount(to, "转入账户", "+" + MoneyFormatter.formatDisplay(amount), ui.data, compact) { picker = 2 }
        if (!repay && !pocket) {
            FoldLedgerTextAction(if (draft.transferFee.isBlank()) "＋ 手续费" else "手续费 " + MoneyFormatter.formatDisplay(fee),
                { picker = 3 })
        }
        if (accounts.size < 2) FoldLedgerBody("请先在资产账户中添加另一个账户", secondary = true)
    }
    if (picker == 1 || picker == 2) {
        val source = picker == 1
        val choices = accounts.filter { row ->
            val acc = row.account
            if (source) acc.id != draft.transferTo && acc.accountGroup != AccountGroup.CREDIT &&
                (!repay && !pocket || acc.accountGroup == AccountGroup.FUND && (!pocket || acc.includeInNetWorth))
            else acc.id != draft.transferFrom && (acc.accountGroup != AccountGroup.CREDIT &&
                acc.accountGroup != AccountGroup.SAVINGS_POCKET || from?.account?.accountGroup == AccountGroup.FUND)
        }
        AssetAccountPickerSheet(accounts = choices, hidden = ui.data.prefs.hidden, allowUnbound = false,
            selectedAssetId = if (source) draft.transferFrom else draft.transferTo, open = true,
            onSelect = { next ->
                val noFee = choices.firstOrNull { it.account.id == next }?.account?.accountGroup in
                    setOf(AccountGroup.CREDIT, AccountGroup.SAVINGS_POCKET)
                change(if (source) draft.copy(transferFrom = next) else draft.copy(transferTo = next,
                    transferFee = if (noFee) "" else draft.transferFee))
            }, onDismiss = { picker = 0 })
    }
    if (picker == 3) {
        var text by rememberSaveable { mutableStateOf(draft.transferFee) }
        FoldLedgerBottomSheet(title = "转账手续费", onDismiss = { picker = 0 }, open = true, size = OverlaySize.FORM,
            footerContent = {
                FoldLedgerPrimaryButton("完成", { change(draft.copy(transferFee = text)); picker = 0 },
                    Modifier.fillMaxWidth(), enabled = text.isBlank() || MoneyFormatter.parseYuanToMinorOrNull(text) != null)
            }) {
            BillioFormFieldRow("手续费", text, { text = it.take(16) }, placeholder = "0.00",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }
}

@Composable
private fun TransferAccount(row: AssetAccountOverview?, label: String, amount: String,
    data: AssetPortfolioSnapshot, compact: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(if (amount.startsWith("−")) Colors.TintGoldInk.copy(alpha = 0.10f) else Colors.IncomeGreen.copy(alpha = 0.08f),
            com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens.ChoiceShape)
        .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = if (compact) 7.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (row != null) AccountLogo(row.account, 28.dp)
        Column(Modifier.weight(1f)) {
            Text(row?.account?.name ?: label, color = Colors.InkPrimary, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row != null) Text(label + " · " + data.show(row.currentBalanceMinor), color = Colors.InkSecondary,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, color = Colors.InkPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp,
            modifier = Modifier.widthIn(max = 155.dp))
    }
}
