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

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import kotlin.math.roundToInt

internal val LocalClaimInline = compositionLocalOf { false }

@Composable
internal fun ClaimForm(title: String, subtitle: String? = null, confirmText: String = "保存",
    onConfirm: () -> Unit, onDismiss: () -> Unit, confirmEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit) {
    if (!LocalClaimInline.current) {
        FoldLedgerFormSheetOrDialog(title, subtitle, confirmText, onConfirm = onConfirm, onDismiss = onDismiss,
            confirmEnabled = confirmEnabled, formContent = content)
        return
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Label(title, size = 16, bold = true)
        subtitle?.let { Label(it) }
        content()
        FoldLedgerPanelActions(false) {
            FoldLedgerSecondaryButton("取消", onDismiss)
            FoldLedgerPrimaryButton(confirmText, onConfirm, Modifier.weight(1f), enabled = confirmEnabled)
        }
    }
}

internal val LocalClaims = compositionLocalOf { ClaimSnapshot() }
internal val LocalClaimRepo = staticCompositionLocalOf<ClaimRepository?> { null }

@Composable
internal fun claimAction(done: () -> Unit = {}): (suspend ClaimRepository.() -> Unit) -> Unit {
    val repo = LocalClaimRepo.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    return { block ->
        if (!busy && repo != null) {
            busy = true
            scope.launch {
                try { repo.block(); done() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) {
                    android.widget.Toast.makeText(context, (e as? IllegalArgumentException)?.message
                        ?: "未能保存，请重试", android.widget.Toast.LENGTH_SHORT).show()
                } finally { busy = false }
            }
        }
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, size: Int = 13, bold: Boolean = false,
    color: androidx.compose.ui.graphics.Color = if (bold) C.WarmInk else C.WarmSecondaryInk) {
    Text(text, modifier, fontSize = size.sp, lineHeight = (size + 5).sp, color = color,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically, content)
}

@Composable
internal fun Pill(label: String, selected: Boolean = false, danger: Boolean = false, click: () -> Unit) {
    val shape = Shape.PillShape
    Box(Modifier.heightIn(min = 34.dp).clip(shape).background(when {
        selected -> C.AccentYellow.copy(alpha = if (C.isDark) .32f else .55f)
        danger -> C.DangerSurfaceSoft
        else -> C.InkMuted.copy(alpha = .075f)
    }).clickable(onClick = click).padding(horizontal = 12.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
        Label(label, size = 12, bold = selected, color = if (danger) C.WarmDangerInk else C.WarmInk)
    }
}

@Composable
internal fun Rule() = Spacer(Modifier.fillMaxWidth().height(.5.dp).background(C.SubtleDivider))

@Composable
internal fun Paper(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.PillSurface, Shape.CardShape).padding(16.dp),
        Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun ProjectPicker(id: Long?, all: Boolean = false, change: (Long?) -> Unit) {
    val snap = LocalClaims.current
    var create by rememberSaveable { mutableStateOf(false) }
    Strip {
        Pill(if (all) "全部项目" else "无项目", id == null) { change(null) }
        snap.data.projects.filter { !it.archived || it.id == id }.forEach {
            Pill((if (it.pinned) "⚑ " else "") + it.name, id == it.id) { change(it.id) }
        }
        Pill("＋ 新建") { create = true }
    }
    if (create) ProjectForm(ClaimProject(name = ""), { create = false }) { change(it) }
}

@Composable
internal fun CategoryPicker(category: Long, receipt: String, select: (Long) -> Unit, mark: (String) -> Unit,
    more: @Composable RowScope.() -> Unit = {}) {
    val snap = LocalClaims.current
    val initial = remember { category }
    Strip {
        more()
        Pill(if (receipt == "NONE") "票据" else receipts.getValue(receipt), receipt != "NONE") {
            mark(when (receipt) { "NONE" -> "HAS_RECEIPT"; "HAS_RECEIPT" -> "NO_RECEIPT"; else -> "NONE" })
        }
        snap.data.categories.sortedBy { it.id != initial }.forEach { row -> Pill(row.name, category == row.id) { select(row.id) } }
    }
}

@Composable
internal fun EntryClaim(draft: PreviewEntryDraft, name: String, update: (PreviewEntryDraft) -> Unit) {
    var note by remember { mutableStateOf(false) }
    ProjectPicker(draft.claimProject) { update(draft.copy(claimProject = it)) }
    CategoryPicker(draft.claimCategory ?: LocalClaims.current.guess(name).id, draft.claimReceipt,
        { update(draft.copy(claimCategory = it)) }, { update(draft.copy(claimReceipt = it)) }) {
        Pill("报销备注", draft.claimNote.isNotBlank()) { note = true }
    }
    if (note) {
        var value by remember { mutableStateOf(draft.claimNote) }
        ClaimForm("报销备注", onConfirm = { update(draft.copy(claimNote = value)); note = false },
            onDismiss = { note = false }) { FoldLedgerInputField(value, { value = it }, placeholder = "默认使用账单备注") }
    }
}

@Composable
internal fun ProjectForm(row: ClaimProject, close: () -> Unit, select: (Long) -> Unit = {}) {
    var name by rememberSaveable { mutableStateOf(row.name) }
    var budget by rememberSaveable { mutableStateOf(row.budget?.decimal().orEmpty()) }
    var target by rememberSaveable { mutableStateOf(row.target) }
    var note by rememberSaveable { mutableStateOf(row.note) }
    var pin by rememberSaveable { mutableStateOf(row.pinned) }
    var archive by rememberSaveable { mutableStateOf(row.archived) }
    var remove by remember { mutableStateOf(false) }
    var cancel by remember { mutableStateOf(false) }
    val save = claimAction(close)
    ClaimForm(if (row.id == 0L) "新建项目" else "编辑项目", onDismiss = close,
        confirmEnabled = name.isNotBlank() && (budget.isBlank() || (budget.minor() ?: 0) > 0),
        onConfirm = { save { select(project(row.copy(name = name, budget = budget.minor(), target = target,
            note = note, pinned = pin, archived = archive))) } }) {
        FoldLedgerInputField(name, { name = it }, label = "项目名称")
        FoldLedgerInputField(budget, { budget = it }, label = "项目预算（元）", placeholder = "不限")
        FoldLedgerInputField(target, { target = it }, label = "结算对象")
        FoldLedgerInputField(note, { note = it }, label = "默认报销备注")
        if (!archive) FoldLedgerSelectionRow("设为默认锁定项目", pin, { pin = it })
        if (row.id > 0) {
            FoldLedgerSelectionRow("归档", archive, { archive = it })
            Pill("删除项目", danger = true) { remove = true }
        }
    }
    if (remove) FoldLedgerConfirmDialog("删除「${row.name}」？", "默认保留报销记录，归为无项目。取消报销将撤销关联回款、恢复个人支出。",
        "删除项目", destructive = true, onDismiss = { remove = false }, onConfirm = { save { removeProject(row, cancel) } },
        previewContent = { FoldLedgerSelectionRow("同时取消报销并撤回回款", cancel, { cancel = it }) })
}

@Composable
internal fun ClaimSwitches(short: Boolean = false) {
    val prefs = LocalClaims.current.data.prefs
    val update = claimAction()
    FoldLedgerSelectionRow("启用项目报销", prefs.enabled, { on -> update { settings { it.copy(enabled = on) } } })
    if (!short) {
        Rule()
        FoldLedgerSelectionRow("计入个人日常预算与生活成本", prefs.personal, { on -> update { settings { it.copy(personal = on) } } })
        Label("关闭时仍扣减付款账户余额，个人预算与生活成本仅计入自费差额。", size = 12)
        Rule()
    }
    FoldLedgerSelectionRow("将待报销/已提交金额计入净资产", prefs.netWorth, { on -> update { settings { it.copy(netWorth = on) } } })
}

@Composable
internal fun CategoryManager() {
    val rows = LocalClaims.current.data.categories
    var edit by remember { mutableStateOf<ClaimCategory?>(null) }
    var remove by remember { mutableStateOf(false) }
    val save = claimAction { edit = null; remove = false }
    val move = claimAction()
    val height = with(LocalDensity.current) { 55.dp.toPx() }
    var dragging by remember { mutableStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    Paper {
        Strip { Label("报销类别", size = 16, bold = true); Pill("＋ 新增") { edit = ClaimCategory(name = "", sortOrder = 0) } }
        rows.forEachIndexed { index, row ->
            Rule()
            Row(Modifier.fillMaxWidth().height(35.dp), verticalAlignment = Alignment.CenterVertically) {
                Label("☰", Modifier.pointerInput(rows) {
                    detectDragGesturesAfterLongPress(onDragStart = { dragging = index; offset = 0f },
                        onDragCancel = { dragging = -1 }, onDragEnd = {
                            val target = (index + (offset / height).roundToInt()).coerceIn(rows.indices)
                            dragging = -1
                            if (index != target) move { reorder(rows.toMutableList().apply { add(target, removeAt(index)) }) }
                        }) { change, delta -> change.consume(); offset += delta.y }
                }.padding(horizontal = 12.dp, vertical = 6.dp))
                Label(row.name, Modifier.weight(1f), 15, true)
                if (dragging == index) Label("移至第 ${(index + (offset / height).roundToInt()).coerceIn(rows.indices) + 1} 位")
                else if (!row.fallback) Pill("编辑") { edit = row }
            }
        }
    }
    edit?.let { row ->
        var name by remember { mutableStateOf(row.name) }
        ClaimForm("报销类别", onDismiss = { edit = null }, confirmEnabled = name.isNotBlank(),
            onConfirm = { save { category(name, row.takeIf { it.id > 0 }) } }) {
            FoldLedgerInputField(name, { name = it }, label = "类别名称")
            if (row.id > 0) Pill("删除类别", danger = true) { remove = true }
        }
        if (remove) FoldLedgerConfirmDialog("删除「${row.name}」？", "原有报销单将归入「其它」。", "删除",
            onDismiss = { remove = false }, destructive = true, onConfirm = { save { removeCategory(row) } })
    }
}
