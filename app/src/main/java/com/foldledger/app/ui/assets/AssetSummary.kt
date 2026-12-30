package com.foldledger.app.ui.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.runway.FeatureGlyph
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import java.time.*
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

internal class AssetUi(val data: AssetPortfolioSnapshot, val repo: AssetAccountRepository,
    val notice: (String) -> Unit, val notifications: () -> Unit, val scheduledNotifications: Boolean = false)
internal val LocalAssets = compositionLocalOf<AssetUi?> { null }
internal fun AssetPortfolioSnapshot.show(value: Long) = if (prefs.hidden) "****" else MoneyFormatter.formatDisplay(value)

@Composable
internal fun accountDate(): LocalDate {
    val date by produceState(LocalDate.now()) {
        while (true) { value = LocalDate.now(); kotlinx.coroutines.delay(30000) }
    }
    return date
}

@Composable
internal fun Privacy(data: AssetPortfolioSnapshot, repo: AssetAccountRepository, compact: Boolean = false) {
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("净资产", fontSize=if (compact) 12.sp else 16.sp, lineHeight=if (compact) 15.sp else 22.sp,
            fontWeight=FontWeight.SemiBold, color=Colors.WarmInk)
        Spacer(Modifier.width(6.dp))
        val globalReveal = com.foldledger.app.ui.designpreview.redesign.LocalGlobalIncomeReveal.current
        val eyeShown = globalReveal?.value ?: !data.prefs.hidden
        com.foldledger.app.ui.designpreview.redesign.PrivacyEye(
            eyeShown, Colors.WarmSecondaryInk, "资产", "asset_privacy", compact
        ) {
            val nextVisible = !eyeShown
            globalReveal?.value = nextVisible
            scope.launch { repo.preferences { it.copy(hidden = !nextVisible) } }
        }
    }
}

@Composable
private fun AssetPortfolioSnapshot.Amount(
    amount: Long, size: Int, modifier: Modifier = Modifier, height: Int = size + 4,
    ink: androidx.compose.ui.graphics.Color = Colors.WarmInk, weight: FontWeight = FontWeight.Normal
) {
    BillioPrivacyAmount(revealed = !prefs.hidden, actualText = MoneyFormatter.formatDisplay(amount),
        maskedText = "****", color = ink, fontSize = size.sp, lineHeight = height.sp,
        fontWeight = weight, modifier = modifier)
}

@Composable
internal fun Worth(data: AssetPortfolioSnapshot, compact: Boolean = false) {
    data.Amount(data.netWorthMinor, if (compact) 18 else 32, Modifier.fillMaxWidth(),
        height = if (compact) 20 else 38, weight = FontWeight.Bold)
}

@Composable
internal fun Metrics(data: AssetPortfolioSnapshot, best: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        val cells = buildList<Pair<String, Long?>> {
            add("总资产" to data.totalAssetsMinor)
            add("总负债" to data.totalLiabilitiesMinor)
            if (best != null) add("今日免息" to null)
            else if (data.installments > 0) add("分期" to data.installments)
        }
        cells.forEach { (name,value) ->
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(name,color=Colors.WarmMutedInk,fontSize=12.sp)
                if (value == null) Text(best.orEmpty(),color=Colors.WarmInk,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                else data.Amount(value, 14, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold)
            }
        }
    }
}

internal fun Upcoming.homeName() = when (card.name) {
    "京东白条" -> "白条"
    "蚂蚁花呗" -> "花呗"
    else -> card.name
}

internal fun Upcoming.deductionLabel(today: LocalDate) = when (val days = ChronoUnit.DAYS.between(today, date)) {
    0L -> "今天扣款"
    1L -> "明天扣款"
    else -> "${days}天后扣款"
}

internal fun AssetPortfolioSnapshot.nextDebit(today: LocalDate) =
    upcoming(today).firstOrNull { it.automatic && it.date <= today.plusDays(7) }

@Composable
private fun HomeAssetTile(ui: AssetUi, today: LocalDate, best: String?, manage: () -> Unit) {
    val data = ui.data
    val debit = data.nextDebit(today)
    val attention = data.pocketAttention(today).firstOrNull()
    val muted = Colors.WarmSecondaryInk
    // Keep the 48dp horizontal hit slop, without covering the next line of this 72dp tile.
    val host = LocalViewConfiguration.current
    val topRow = remember(host) {
        object : ViewConfiguration by host {
            override val minimumTouchTargetSize = DpSize(48.dp, 22.dp)
        }
    }
    Column(Modifier.fillMaxSize().testTag("asset_home"),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FeatureGlyph(FeatureCard.ASSETS, 18.dp)
            Spacer(Modifier.width(6.dp))
            CompositionLocalProvider(LocalViewConfiguration provides topRow) { Privacy(data, ui.repo, true) }
            Spacer(Modifier.weight(1f))
            Text(if (best != null) "今日免息 · $best  ›" else "管理账户  ›",
                Modifier.clip(CircleShape).background(Colors.WarmSelectedChip).clickable(onClick = manage)
                    .padding(horizontal = 9.dp, vertical = 1.dp),
                color = if (best == null) Colors.InkPrimary else Colors.TintGoldInk, fontSize = 11.sp, lineHeight = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Worth(data, true) }
            if (debit != null) Text(debit.deductionLabel(today), color = Colors.TintGoldInk,
                fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (attention != null) Text(attention.pocketHint(data, today), Modifier.weight(1f).clickable(onClick = manage),
                color = Colors.TintGoldInk, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("资产 ", color = muted, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
                data.Amount(data.totalAssetsMinor, 11, Modifier.weight(1f, false), 13, muted)
                Text(" · 待还 ", color = muted, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
                data.Amount(data.creditDebt, 11, Modifier.weight(1f, false), 13, muted)
            }
            if (debit != null) {
                Spacer(Modifier.width(6.dp))
                Row(Modifier.widthIn(max = 115.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(debit.homeName(), Modifier.weight(1f, false), color = Colors.WarmInk,
                        fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(4.dp))
                    data.Amount(debit.amount, 11, height = 13, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun AssetSummary(today: LocalDate, compact: Boolean, manage: () -> Unit) {
    val ui = LocalAssets.current ?: return
    val data = ui.data
    val best = data.ranking(today).firstOrNull()?.let { "${it.first.name} ${it.second.days}天" }
    if (compact) {
        HomeAssetTile(ui, today, best, manage)
        return
    }
    val upcoming = data.upcoming(today)
    var confirming by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("asset_insight"),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Privacy(data, ui.repo)
            Text("管理账户  ›", Modifier.clip(CircleShape).background(GlassPalette.panel).clickable(onClick = manage)
                .padding(horizontal = 9.dp, vertical = 7.dp), color = Colors.InkPrimary, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Worth(data)
        Metrics(data,best ?: "—")
        data.pocketAttention(today).forEach { row ->
            key(row.account.id) { PocketDue(row, data, ui.repo, today) }
        }
        upcoming.take(2).forEach { p ->
            HorizontalDivider(thickness=0.5.dp,color=Colors.WarmLine)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                AccountLogo(p.card, 28.dp)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text("${p.date.monthValue}月${p.date.dayOfMonth}日 · " + if (p.automatic) "自动扣款" else "待还款",
                        fontSize=12.sp,color=Colors.WarmSecondaryInk)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.card.name + "  ", Modifier.weight(1f, false),fontSize=15.sp,color=Colors.WarmInk,
                            fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        data.Amount(p.amount, 15, weight = FontWeight.SemiBold)
                    }
                }
                FoldLedgerTextAction("已还",{ confirming = p.card.id },
                    Modifier.clip(CircleShape).background(GlassPalette.panel).testTag("asset_settle_${p.card.id}"))
            }
        }
    }
    val current = upcoming.find { it.card.id == confirming }
    FoldLedgerRetainedOverlay(current) { payment, open ->
        ConfirmRepayment(ui, payment, open) { confirming = null }
    }
}

@Composable
private fun ConfirmRepayment(ui: AssetUi, p: Upcoming, open: Boolean, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val funds = ui.data.accounts.map { it.account }.filter { it.accountGroup == AccountGroup.FUND }
    var source by rememberSaveable(p.card.id) { mutableStateOf(p.source?.id ?: funds.singleOrNull()?.id) }
    var busy by remember { mutableStateOf(false) }
    FoldLedgerBottomSheet("确认已还",onDismiss=close,open=open,size=OverlaySize.FORM,footerContent={
        BillioStickyFooter {
            FoldLedgerSecondaryButton("取消",close)
            FoldLedgerPrimaryButton("确认已还", {
                val id = source ?: return@FoldLedgerPrimaryButton
                if (busy) return@FoldLedgerPrimaryButton
                busy = true
                scope.launch {
                    runCatching {
                        ui.repo.atomic {
                            val actual = ui.repo.snapshot().upcoming(LocalDate.now()).find { it.card.id == p.card.id }
                            require(actual == p) { "金额或还款日已变化，请重新核对" }
                            ui.repo.recordTransfer(id,p.card.id,p.amount,note="洞察确认还款")
                        }
                    }.onSuccess { ui.notice("已记录内部还款"); close() }
                        .onFailure { ui.notice(it.message ?: "还款未记录") }
                    busy = false
                }
            },Modifier.weight(1f),enabled=!busy && funds.any { it.id == source })
        }
    }) {
        Text("${p.card.name}  ${ui.data.show(p.amount)}",fontSize=22.sp,fontWeight=FontWeight.Bold,color=Colors.WarmInk)
        Text("仅记录内部还款，不发起银行扣款",fontSize=13.sp,color=Colors.WarmSecondaryInk)
        if (funds.isEmpty()) Text("请先添加资金账户",color=Colors.WarmDangerInk)
        funds.forEach { account -> BillioOptionRow(account.name,source == account.id,{ source=account.id }, leading = { AccountLogo(account, 24.dp) }) }
    }
}

@Composable
internal fun AssetRow(row: AssetAccountOverview, data: AssetPortfolioSnapshot,today: LocalDate, click: () -> Unit) {
    val a = row.account
    val credit = row.isCreditCard
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(vertical=13.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        AccountLogo(a, 38.dp)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(a.name + if (a.lastFour.isBlank()) "" else " · ${a.lastFour}",Modifier.weight(1f),color=Colors.WarmInk,
                    fontWeight=FontWeight.SemiBold,fontSize=15.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                val label = if (!credit) "" else if (row.currentBalanceMinor > 0) "溢缴 " else "待还 "
                Text(label + data.show(if (credit && row.currentBalanceMinor <= 0) row.creditDebtMinor else row.currentBalanceMinor),
                    color=Colors.WarmInk,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
            }
            if (credit) {
                val limit = a.creditLimitMinor
                if (limit != null && limit > 0 && !data.prefs.hidden) {
                    val used = 1f - (row.availableCreditMinor ?: 0).toFloat()/limit.toFloat()
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Colors.WarmLine)) {
                        Box(Modifier.fillMaxWidth(used.coerceIn(0f,1f)).height(4.dp).clip(CircleShape)
                            .background(if (used > .8f) Colors.CostWarnAmber else Colors.AccentYellow))
                    }
                }
                val next = data.upcoming(today).firstOrNull { it.card.id == a.id }
                val status = when {
                    row.creditDebtMinor == 0L -> if (a.lastSettledCycleKey == cycleOf(today)) "已还款" else "无欠款"
                    next == null -> "待还款"
                    else -> "${next.date.monthValue}月${next.date.dayOfMonth}日" +
                        if (next.automatic) "${next.source?.name}自动扣" else "还款"
                }
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(status, Modifier.weight(1f),color=Colors.WarmSecondaryInk,fontSize=12.sp)
                    row.availableCreditMinor?.let { Text("可用 ${data.show(it)}",color=Colors.WarmSecondaryInk,fontSize=12.sp) }
                }
            }
            if (!a.includeInNetWorth) Text("未计入净资产",color=Colors.WarmSecondaryInk,fontSize=11.sp)
        }
    }
}

@Composable
internal fun AccountHistory(repo: AssetAccountRepository, data: AssetPortfolioSnapshot, id: Long,
    onDelete: (AssetTransferEntity) -> Unit) {
    var manage by rememberSaveable(id) { mutableStateOf(false) }
    var limit by rememberSaveable(id) { mutableIntStateOf(20) }
    val bills by remember(repo,id,limit) { repo.bills(id,limit) }.collectAsStateWithLifecycle(emptyList())
    val moves by remember(repo,id,limit) { repo.transfers(id,limit) }.collectAsStateWithLifecycle(emptyList())
    val names = data.accounts.associate { it.account.id to it.account.name }
    data class HistoryRow(val at: Long, val label: String, val amount: Long, val move: AssetTransferEntity? = null)
    val entries = bills.map {
        val expense = it.type.name == "EXPENSE"
        HistoryRow(it.occurredAtEpochMs,it.note.ifBlank { if (expense) "支出" else "收入" }, if (expense) -it.amountMinor else it.amountMinor)
    } + moves.map {
        HistoryRow(it.occurredAtEpochMs,"",if (it.fromAssetId == id) -it.amountMinor-it.feeMinor else it.amountMinor, it)
    }
    if (moves.any { it.canDeleteIndividually }) {
        FoldLedgerTextAction(if (manage) "完成" else "管理转账", { manage = !manage })
    }
    entries.sortedByDescending { it.at }.take(limit).forEach { (at,label,amount,move) ->
        Row(Modifier.fillMaxWidth().padding(vertical=6.dp), horizontalArrangement=Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            if (move != null) {
                TransferMarks(move, data, 30.dp)
                Column(Modifier.weight(1f)) {
                    TransferRoute(names[move.fromAssetId] ?: "已归档账户", names[move.toAssetId] ?: "已归档账户", 13.sp)
                    Text(date, color = Colors.WarmSecondaryInk, fontSize = 12.sp)
                }
            } else {
                Text(date, color = Colors.WarmSecondaryInk, fontSize = 12.sp)
                Text(label, Modifier.weight(1f), color = Colors.WarmInk, fontSize = 13.sp)
            }
            Text(data.show(amount),color=Colors.WarmInk,fontSize=13.sp)
            if (manage && move != null && move.canDeleteIndividually) {
                FoldLedgerTextAction(if (move.canEditAmount) "编辑" else "删除", { onDelete(move) }, danger = !move.canEditAmount, horizontalPadding = 4.dp)
            }
        }
    }
    if (entries.size >= limit) FoldLedgerTextAction("更多流水",{ limit += 20 })
}

@Composable
internal fun CreditExecutions() {
    val ui = LocalAssets.current ?: return
    val runs by remember(ui.repo) { ui.repo.executions() }.collectAsStateWithLifecycle(emptyList())
    if (runs.isNotEmpty()) SettingsCard {
        Text("还款执行记录",color=Colors.WarmInk,fontWeight=FontWeight.Bold)
        val names = ui.data.accounts.associate { it.account.id to it.account.name }
        runs.forEach {
            Column {
                Text("${it.cycleKey} · ${it.note}", color = Colors.WarmSecondaryInk, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferRoute(names[it.fromAssetId] ?: "已归档账户", names[it.toAssetId] ?: "已归档账户", 13.sp, Modifier.weight(1f))
                    Text(ui.data.show(it.amountMinor), color = Colors.WarmInk, fontSize = 13.sp)
                }
            }
        }
    }
}
