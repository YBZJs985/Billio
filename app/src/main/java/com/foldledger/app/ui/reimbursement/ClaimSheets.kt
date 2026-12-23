package com.foldledger.app.ui.reimbursement

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Shape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as C
import com.foldledger.app.core.reimbursement.*
import com.foldledger.app.ui.components.*
import kotlinx.coroutines.launch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.asImageBitmap
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettleSheet(lines: List<ClaimLine>, dismiss: () -> Unit, done: () -> Unit) {
    var account by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val costs = lines.map { it.cost }
    var total by rememberSaveable { mutableStateOf(costs.totalMinor().decimal()) }
    var values by remember { mutableStateOf(costs.map { it.decimal() }) }
    var individual by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    val amounts = if (individual) values.mapNotNull { it.minor() } else total.minor()?.let { allocate(it, costs) }.orEmpty()
    val save = claimAction(done)
    fun commit(allow: Boolean) = save { settle(lines, account, amounts, note, allow) }
    ClaimForm("确认报销到账", "${lines.size} 笔 · 实付 ${costs.totalMinor().yuan()}", "确认核销",
        onConfirm = { if (amounts.indices.any { amounts[it] > costs[it] }) over = true else commit(false) },
        onDismiss = dismiss, confirmEnabled = amounts.size == lines.size) {
        Label("收款账户", bold = true)
        Strip {
            Pill("仅标记状态", account == null) { account = null }
            LocalClaims.current.funds.forEach { fund -> Pill(fund.name, fund.id == account) { account = fund.id } }
        }
        if (lines.size > 1) LiquidGlassSegmentedControl(listOf("总额按比例分摊", "逐笔填写"), if (individual) 1 else 0, {
            if (amounts.size == lines.size) {
                if (individual) total = amounts.totalMinor().decimal() else values = amounts.map { it.decimal() }
            }
            individual = it == 1
        }, Modifier.fillMaxWidth())
        if (!individual) FoldLedgerInputField(total, { total = it }, label = "实报总额（元）")
        lines.forEachIndexed { index, line ->
            if (individual) FoldLedgerInputField(values[index], { value -> values = values.toMutableList().apply { set(index, value) } },
                label = "${line.title} · ${line.cost.yuan()}")
            else if (lines.size > 1 && amounts.size == lines.size) Label("${line.title}  ${amounts[index].yuan()}")
        }
        if (amounts.size == lines.size) Label("合计 ${amounts.totalMinor().yuan()} · 不计入个人收入", bold = true)
        FoldLedgerInputField(note, { note = it }, label = "回款备注")
    }
    if (over) FoldLedgerConfirmDialog("实报金额超过实付", "超出部分不会计为收入，自费差额按零计算。", "确认核销",
        onConfirm = { over = false; commit(true) }, onDismiss = { over = false })
}

@Composable
private fun Thumbs(files: List<String>, remove: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    if (files.isNotEmpty()) Strip {
        files.forEach { name ->
            val thumb by produceState<android.graphics.Bitmap?>(null, name) {
                value = withContext(Dispatchers.IO) { ReceiptStore(context).thumb(name) }
            }
            thumb?.let { image ->
                Image(image.asImageBitmap(), "报销凭证", Modifier.size(52.dp).clip(Shape.ChipShape))
                if (remove != null) Pill("移除") { remove(name) }
            }
        }
    }
}

@Composable
internal fun ClaimEditor(line: ClaimLine, close: () -> Unit) {
    val row = line.record
    var project by rememberSaveable { mutableStateOf(row.projectId) }
    var category by rememberSaveable { mutableLongStateOf(row.categoryId) }
    var note by rememberSaveable { mutableStateOf(row.note) }
    var receipt by rememberSaveable { mutableStateOf(row.receipt) }
    var files by remember { mutableStateOf(row.paths()) }
    var actual by rememberSaveable { mutableStateOf(line.amount.decimal()) }
    var status by rememberSaveable { mutableStateOf(row.status) }
    var confirmation by remember { mutableStateOf("") }
    var settle by remember { mutableStateOf<ClaimLine?>(null) }
    val context = LocalContext.current
    val store = remember { ReceiptStore(context) }
    val staged = remember { mutableStateListOf<String>() }
    DisposableEffect(store) { onDispose { store.discard(staged.toList()) } }
    val attach = claimAction()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        attach { uris.forEach { uri ->
            val file = withContext(Dispatchers.IO) { store.add(uri) }
            staged.add(file)
            files = files + file
            receipt = "HAS_RECEIPT"
        } }
    }
    val save = claimAction { if (settle == null) close() }
    fun commit(action: String) = save {
        db.withTransaction {
            when (action) {
                "取消报销标记" -> change(listOf(row), null)
                "撤销整批回款" -> undoBatch(requireNotNull(line.batch))
                else -> {
                    val updated = edit(row, project, category, receipt, note, files,
                        if (row.status == PAID && status == PAID) actual.minor() else row.actual, true)
                    if (status != row.status) {
                        if (status == PAID) settle = line.copy(record = updated)
                        else change(listOf(updated), status)
                    }
                }
            }
        }
        if (action != "取消报销标记" && action != "撤销整批回款") staged.removeAll(files.toSet())
        if (action != "撤销整批回款") withContext(Dispatchers.IO) {
            store.discard(if (action == "取消报销标记") row.paths() else row.paths() - files.toSet())
        }
    }
    settle?.let {
        SettleSheet(listOf(it), close, close)
        return
    }
    if (confirmation.isEmpty() || !LocalClaimInline.current) ClaimForm("报销信息", "${line.title} · ${line.cost.yuan()}", onDismiss = close,
        confirmEnabled = row.status != PAID || status != PAID || actual.minor() != null,
        onConfirm = {
            confirmation = when {
                row.status == PAID && status != PAID -> "撤回本笔回款"
                row.status == PAID && (actual.minor() ?: 0L) > line.cost -> "实报超过实付"
                else -> ""
            }
            if (confirmation.isEmpty()) commit("")
        }) {
        ProjectPicker(project) { project = it }
        Column(Modifier.fillMaxWidth().clip(Shape.InsetShape).background(C.SoftRecessedBg)) {
            ClaimFields(category, receipt, { category = it }, { receipt = it })
        }
        Label("报销状态", bold = true)
        LiquidGlassSegmentedControl(states.values.toList(), states.keys.indexOf(status), { status = states.keys.elementAt(it) }, Modifier.fillMaxWidth())
        if (row.status == PAID && status == PAID) {
            FoldLedgerInputField(actual, { actual = it }, label = "实报金额（元）")
            line.batch?.let { batch ->
                val account = LocalClaims.current.funds.find { it.id == batch.accountId }?.name
                Label("批次 #${batch.id} · ${batch.total.yuan()} · ${account ?: if (batch.accountId == null) "仅标记" else "已归档账户"} ${batch.note}")
            }
        }
        FoldLedgerInputField(note, { note = it }, label = "报销备注", placeholder = "选填")
        Thumbs(files) { files = files - it }
        Strip {
            Pill("＋ 凭证") { picker.launch("image/*") }
            if (files.isNotEmpty()) Pill("分享凭证") { attach { store.share(context, files) } }
        }
        Rule()
        Strip {
            Pill("取消报销标记", danger = true) { confirmation = "取消报销标记" }
            if (row.status == PAID) Pill("撤销整批回款", danger = true) { confirmation = "撤销整批回款" }
        }
    }
    if (confirmation.isNotEmpty()) ClaimForm("$confirmation？", when (confirmation) {
        "撤销整批回款" -> "撤销批次 #${row.batchId} 的 ${line.batch?.total?.yuan()}，恢复整批账单核销前的状态。"
        "实报超过实付" -> "将按实报金额更新回款，自费差额按零计算。"
        "取消报销标记" -> "将撤回本笔关联回款并恢复普通支出，报销备注和凭证将移除。"
        else -> "将从原核销批次扣除 ${line.amount.yuan()}，同步调整收款账户。"
    }, "确认", onDismiss = { confirmation = "" }, onConfirm = { val action = confirmation; confirmation = ""; commit(action) }) {}
}

@Composable
internal fun ClaimBillSection(id: Long) {
    val data = LocalClaims.current
    val line = data.lines.find { it.id == id }
    if (LocalClaimRepo.current == null || !data.data.prefs.enabled && line == null) return
    var editing by remember { mutableStateOf(false) }
    var project by remember { mutableStateOf(data.pinned?.id) }
    val save = claimAction { editing = false }
    if (line == null) {
        Pill("转为报销") { editing = true }
        if (editing) ClaimForm("转为报销", onDismiss = { editing = false },
            onConfirm = { save { mark(listOf(id), project) } }) { ProjectPicker(project) { project = it } }
    } else {
        Rule()
        Strip {
            Label("报销信息", bold = true)
            Pill("${states[line.record.status]} · 编辑") { editing = true }
        }
        Label(listOfNotNull(line.project?.name, line.category.name, receipts[line.record.receipt],
            line.record.actual?.let { "实报 ${it.yuan()}" }, line.record.note.takeIf { it.isNotBlank() }).joinToString(" · "))
        Thumbs(line.record.paths())
        if (editing) ClaimEditor(line) { editing = false }
    }
}

@Composable
internal fun BatchHistory(show: (Long) -> String, accountId: Long? = null) {
    val data = LocalClaims.current
    val rows = data.data.batches.filter { it.accountId != null && (accountId == null || it.accountId == accountId) }
    var history by remember { mutableStateOf(false) }
    if (rows.isNotEmpty()) Pill("报销回款 · ${rows.size} 批") { history = true }
    if (history) FoldLedgerBottomSheet("报销回款", onDismiss = { history = false }) {
        rows.forEach { row ->
            val date = java.time.Instant.ofEpochMilli(row.settledAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            Label("$date  ${data.funds.find { it.id == row.accountId }?.name ?: "已归档账户"}  +${show(row.total)}", bold = true)
            Label("批次 #${row.id} · ${data.lines.count { it.record.batchId == row.id }} 笔  ${row.note}")
            Rule()
        }
    }
}
