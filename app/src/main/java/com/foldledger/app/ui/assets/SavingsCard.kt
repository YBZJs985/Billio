package com.foldledger.app.ui.assets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Icon
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun PocketRule.frequencyLabel() =
    if (autoDepositFrequency == ScheduleFrequency.DAILY && everyDays > 1) "每 $everyDays 天" else autoDepositFrequency.label

@Composable
internal fun JarLogo(account: AssetAccountEntity, size: Dp) {
    val badge = when {
        "险" in account.name || "保费" in account.name -> "a10_insurance"
        "车" in account.name -> "a10_purchase"
        else -> null
    }
    Box(Modifier.size(size)) {
        CategoryIconView("savings", CategoryIconSlot.LEDGER_LIST, "存钱罐", iconSizeOverride = size)
        if (badge != null) Box(Modifier.align(Alignment.BottomEnd).background(Colors.CanvasBg, CircleShape).padding(1.dp)) {
            CategoryIconView(badge, CategoryIconSlot.COMPACT_CONTEXT, iconSizeOverride = size * .46f)
        }
    }
}

private fun stamp(at: Long, format: String) =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(format))

@Composable
internal fun SavingRow(entry: SavingEntry, data: AssetPortfolioSnapshot, edit: (SavingEntry, Boolean) -> Unit) {
    val jar = data.accounts.find { it.account.id == entry.jarId }?.account
    Row(Modifier.fillMaxWidth().combinedClickable(onClickLabel = "编辑存取记录", onLongClickLabel = "删除存取记录",
        onClick = { edit(entry, false) }, onLongClick = { edit(entry, true) }).padding(horizontal = Workspace.RowInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (jar != null) JarLogo(jar, Workspace.RowIcon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text((if (entry.amount > 0) "存入" else "取出") + " · " + (jar?.name ?: "已归档存钱罐"),
                color = Colors.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(stamp(entry.atMs, "HH:mm"), entry.note).filter { it.isNotBlank() }.joinToString(" · "),
                color = Colors.InkSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(data.show(kotlin.math.abs(entry.amount)), Modifier.widthIn(max = 150.dp), color = Colors.InkPrimary,
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Icon(previewIcon(PreviewIconKey.EDIT), null, tint = Colors.InkMuted, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun JarHistory(repo: AssetAccountRepository, data: AssetPortfolioSnapshot, id: Long) {
    var limit by rememberSaveable(id) { mutableIntStateOf(12) }
    val history by remember(repo, id, limit) { repo.jarHistory(id, limit + 1) }.collectAsStateWithLifecycle(emptyList())
    val edit = rememberSavingEditor(repo, data)
    if (history.isNotEmpty()) BillioSectionLabel("独立存取记录")
    history.take(limit).forEach { entry ->
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "编辑存取记录") { edit(entry, false) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FoldLedgerBody(entry.note.ifBlank { if (entry.amount > 0) "存入" else "取出" })
                Text(stamp(entry.atMs, "yyyy/M/d HH:mm"), color = Colors.InkSecondary, fontSize = 12.sp)
            }
            FoldLedgerBody((if (entry.amount > 0) "存入 " else "取出 ") + data.show(kotlin.math.abs(entry.amount)))
            Icon(previewIcon(PreviewIconKey.EDIT), null, tint = Colors.InkMuted, modifier = Modifier.padding(start = 6.dp).size(16.dp))
        }
    }
    if (history.size > limit) FoldLedgerTextAction("更多存取记录", { limit += 12 })
}

@Composable
internal fun StandaloneActions(row: AssetAccountOverview, repo: AssetAccountRepository) {
    var direction by rememberSaveable(row.account.id) { mutableIntStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerPrimaryButton("存一笔", { direction = 1 }, Modifier.weight(1f))
        FoldLedgerSecondaryButton("取出", { direction = -1 }, Modifier.weight(1f), enabled = row.currentBalanceMinor > 0)
    }
    if (direction == 0) return
    val save = direction > 0
    val verb = if (save) "存入" else "取出"
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf(if (save) row.account.pocket?.depositNote.orEmpty() else "") }
    var error by remember { mutableStateOf<String?>(null) }
    val value = MoneyFormatter.parseYuanToMinorOrNull(amount)
    val short = !save && value != null && value > row.currentBalanceMinor
    FoldLedgerBottomSheet("$verb · ${row.account.name}", onDismiss = { if (!busy) direction = 0 },
        size = OverlaySize.FORM, footerContent = {
            FoldLedgerPrimaryButton("确认$verb", {
                if (!busy && value != null) {
                    busy = true
                    scope.launch {
                        try {
                            repo.pockets.move(row.account.id, value * direction, note.ifBlank { "手动$verb" })
                            direction = 0
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.message ?: "未能保存" }
                        finally { busy = false }
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && value != null && value in 1..99999999999L && !short)
        }) {
        BillioFormFieldRow("金额", amount, { amount = it; error = null }, placeholder = "0.00",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        BillioFormFieldRow("备注", note, { note = it.take(100) }, placeholder = "选填")
        FoldLedgerBody(if (short) "余额不足" else error ?: "只调整存钱罐余额，不计入收支。", secondary = true)
    }
}

@Composable
internal fun SavingsCard(homeId: Long? = null, closeHome: (() -> Unit)? = null) {
    val ui = LocalAssets.current ?: return
    val rows = ui.data.activeJars()
    var id by rememberSaveable { mutableStateOf(homeId) }
    var editor by rememberSaveable { mutableStateOf(closeHome != null && homeId == null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var transfer by rememberSaveable { mutableStateOf(false) }
    val selected = rows.find { it.account.id == id }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun submit(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { ui.notice(e.message ?: "保存失败") }
            finally { busy = false }
        }
    }
    if (closeHome == null) Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("存钱罐", Modifier.weight(1f), color = Colors.InkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            FoldLedgerTextAction("＋ 新建存钱罐", { id = null; editor = true }, horizontalPadding = 4.dp)
        }
        val today = accountDate()
        rows.forEach { row ->
            PocketRow(row, ui.data, ui.repo, today) { id = row.account.id }
        }
    }
    if (editor && (id == null || selected != null)) {
        val close: () -> Unit = {
            editor = false
            if (id == null) closeHome?.invoke()
        }
        PocketEditor(selected, ui.data.accounts.map { it.account }.filter {
            it.accountGroup == AccountGroup.FUND && it.includeInNetWorth
        }, ui.repo, true, close, close) { account, edit ->
            submit {
                ui.repo.saveAccount(account, edit)
                close()
                ui.notice("已保存「${account.name}」")
            }
        }
    } else if (selected != null && transfer) {
        AssetTransferSheet(ui.data.accounts.map { it.account }, selected, true, { transfer = false }) { from, to, value, fee, note ->
            submit {
                var duplicate = false
                ui.repo.recordTransfer(from, to, value, fee, note = note, onDuplicate = { duplicate = true })
                transfer = false
                ui.notice(if (duplicate) "已合并今天的同额转入" else "已记录转账")
            }
        }
    } else if (selected != null) {
        if (deleting) FoldLedgerDangerDialog("删除存钱罐「${selected.account.name}」？", jarDeleteMessage(selected, ui.data),
            confirmText = "删除存钱罐", confirmEnabled = !busy, onDismiss = { deleting = false }, onConfirm = {
                deleting = false
                submit {
                    ui.repo.deleteAccount(selected.account.id)
                    id = null
                    closeHome?.invoke()
                    ui.notice("已删除存钱罐")
                }
            })
        val remove = rememberTransferRemoval(ui.data, ui.repo, ui.notice)
        val edit = rememberTransferEditor(ui.data, ui.repo, ui.notice, remove)
        FoldLedgerBottomSheet(selected.account.name, onDismiss = { id = null; closeHome?.invoke() }, size = OverlaySize.FORM,
            footerContent = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoldLedgerTextAction("删除存钱罐", { deleting = true }, danger = true)
                    FoldLedgerSecondaryButton("编辑存钱罐", { editor = true }, Modifier.weight(1f))
                }
            }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                JarLogo(selected.account, 42.dp)
                Text(ui.data.show(selected.currentBalanceMinor), color = Colors.InkPrimary, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            }
            FoldLedgerBody(if (selected.account.includeInNetWorth) "计入净资产" else "未计入净资产", secondary = true)
            PocketActions(selected, ui.data, ui.repo) { transfer = true }
            JarHistory(ui.repo, ui.data, selected.account.id)
            AccountHistory(ui.repo, ui.data, selected.account.id, edit)
        }
    }
}

internal fun AssetPortfolioSnapshot.activeJars() = accounts.filter {
    it.account.pocket != null && !it.account.isArchived
}

@Composable
internal fun HomeJarTile(jars: List<AssetAccountOverview>, index: Int, advance: (() -> Unit)?) {
    val data = LocalAssets.current?.data ?: return
    val jar = jars.getOrNull(index)
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (jar == null) {
            CategoryIconView("savings", CategoryIconSlot.LEDGER_LIST, "存钱罐", iconSizeOverride = 36.dp)
            Text("新建存钱罐", color = Colors.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            return@Row
        }
        JarLogo(jar.account, 38.dp)
        val goal = jar.account.pocket?.targetAmountMinor
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("存钱罐 · " + jar.account.name, color = Colors.InkSecondary, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(buildAnnotatedString {
                append(data.show(jar.currentBalanceMinor))
                if (goal != null && !data.prefs.hidden) {
                    withStyle(SpanStyle(color = Colors.InkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Normal)) {
                        append(" / " + data.show(goal))
                    }
                }
            }, color = Colors.InkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (goal != null && !data.prefs.hidden) {
                val ratio = (jar.currentBalanceMinor.toFloat() / goal).coerceIn(0f, 1f)
                FoldLedgerVisualBar(listOf(ratio to Colors.AccentYellow, (1 - ratio) to Colors.SoftRecessedBg), height = 4.dp)
            }
        }
        if (jars.size > 1) {
            FoldLedgerTextAction("切换 ${index + 1}/${jars.size}", { advance?.invoke() }, enabled = advance != null,
                horizontalPadding = 6.dp)
        }
    }
}

internal fun jarDeleteMessage(row: AssetAccountOverview, data: AssetPortfolioSnapshot): String {
    val scope = if (row.account.includeInNetWorth) "净资产将扣除当前余额 ${data.show(row.currentBalanceMinor)}。"
        else "此罐未计入净资产，删除不会改变净资产。"
    return "将删除存钱罐余额、独立存取流水和计划，已记支出保留。$scope" +
        "不影响真实账户或银行扣款，删除后无法撤销。"
}

@Composable
internal fun rememberSavingEditor(repo: AssetAccountRepository, data: AssetPortfolioSnapshot): (SavingEntry, Boolean) -> Unit {
    var selected by remember { mutableStateOf<SavingEntry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    selected?.let { entry ->
        val jar = data.accounts.find { it.account.id == entry.jarId }
        val action = if (entry.amount > 0) "存入" else "取出"
        var amount by rememberSaveable(entry.id) { mutableStateOf(MoneyFormatter.formatEdit(kotlin.math.abs(entry.amount))) }
        var memo by rememberSaveable(entry.id) { mutableStateOf(entry.note) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val value = MoneyFormatter.parseYuanToMinorOrNull(amount)
        val day = stamp(entry.atMs, "yyyy/M/d HH:mm")
        fun submit(replacement: Long?) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    repo.pockets.revise(entry, replacement, memo)
                    selected = null
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    deleting = false
                    error = (e as? IllegalArgumentException)?.message ?: "未能保存，请核对记录"
                } finally { busy = false }
            }
        }
        FoldLedgerBottomSheet("编辑$action", onDismiss = { if (!busy) selected = null }, size = OverlaySize.FORM,
            footerContent = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FoldLedgerTextAction("删除这笔", { deleting = true }, danger = true, enabled = !busy)
                    FoldLedgerPrimaryButton("保存修改", { if (value != null) submit(value) }, Modifier.weight(1f),
                        enabled = !busy && value != null && value in 1L..99999999999L &&
                            (value != kotlin.math.abs(entry.amount) || memo != entry.note))
                }
            }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (jar != null) JarLogo(jar.account, 36.dp)
                Column {
                    FoldLedgerBody(jar?.account?.name.orEmpty())
                    FoldLedgerBody(day, secondary = true)
                }
            }
            BillioFormFieldRow("${action}金额", amount, { amount = it; error = null },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            BillioFormFieldRow("备注", memo, { memo = it.take(200) }, placeholder = "选填")
            error?.let { FoldLedgerBody(it) }
        }
        if (deleting) {
            val effect = if (entry.amount > 0) "减少" else "增加"
            FoldLedgerDangerDialog("删除这笔$action？",
                "$day · ${jar?.account?.name.orEmpty()}余额将$effect ${data.show(kotlin.math.abs(entry.amount))}。后续计划不变，删除后无法撤销。",
                onConfirm = { submit(null) }, confirmEnabled = !busy, onDismiss = { if (!busy) deleting = false })
        }
    }
    return { entry, remove -> selected = entry; deleting = remove }
}
