package com.foldledger.app.ui.reimbursement
import com.foldledger.app.ui.components.foldConcentricSelection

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

import androidx.compose.foundation.lazy.items
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.ui.insights.InsightWorkspace
import com.foldledger.app.ui.ledger.TransactionIconBadge
import com.foldledger.app.ui.runway.FeatureControl
import java.time.LocalDate

@Composable
internal fun ClaimCard(open: () -> Unit) {
    val data = LocalClaims.current
    val pending = data.lines.filter { it.record.status == PENDING }
    val sent = data.lines.filter { it.record.status == SUBMITTED }
    val empty = data.ongoingCount == 0 && pending.isEmpty() && sent.isEmpty()
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 12.dp, vertical = 16.dp),
        Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("项目报销", Modifier.weight(1f), 17, true)
            Label(when {
                !data.data.prefs.enabled || LocalClaimEntry.current != true -> "开启报销  ›"
                data.ongoingCount > 0 -> "${data.ongoingCount} 个进行中项目  ›"
                !empty -> "查看明细  ›"
                data.settledIds.isNotEmpty() -> "已全部结清  ›"
                else -> "暂无待报销  ›"
            })
        }
        if (!empty) Label("待报销 ${pending.size} 笔 · ${pending.sumClaims().yuan()}" +
            if (sent.isEmpty()) "" else " · 已提交 ${sent.sumClaims().yuan()} 待打款")
    }
}

@Composable
private fun Summary(project: ClaimProject?, lines: List<ClaimLine>, category: Long?, filter: (Long?) -> Unit) {
    val pending = lines.filter { it.record.status == PENDING }
    Paper {
        Label("待报销")
        Label(pending.sumClaims().yuan(), size = 30, bold = true)
        Row(Modifier.fillMaxWidth()) {
            states.forEach { (id, _) ->
                Column(Modifier.weight(1f)) {
                    ClaimStatus(id)
                    Label(if (id == PENDING) "${pending.size} 笔" else lines.filter { it.record.status == id }.sumClaims().yuan(),
                        size = 14, bold = true)
                }
            }
        }
        project?.budget?.let { limit ->
            val used = lines.map { it.cost }.totalMinor()
            val fraction = used.toFloat() / limit
            Label("已发生报销 ${used.yuan()} / 预算 ${limit.yuan()}", size = 12)
            Box(Modifier.fillMaxWidth().height(5.dp).clip(Shape.PillShape).background(C.SubtleDivider)) {
                Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .background(if (fraction > .8f) C.CostWarnAmber else C.AccentYellow))
            }
        }
        if (lines.isNotEmpty()) {
            Rule()
            Strip {
                lines.groupBy { it.category }.toList().sortedByDescending { it.second.sumClaims() }.forEach { (cat, items) ->
                    Row(Modifier
                        .foldConcentricSelection(
                            selected = category == cat.id,
                            shape = Shape.ChipShape,
                            idle = androidx.compose.ui.graphics.Color.Transparent,
                            compact = true
                        )
                        .clickable { filter(cat.id.takeUnless { category == it }) }.padding(7.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClaimCategoryIcon(cat.name, 22.dp)
                        Label(cat.name, size = 12, bold = category == cat.id)
                        Label(items.sumClaims().yuan(), size = 13, bold = true)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClaimStatus(status: String, modifier: Modifier = Modifier) {
    val color = when (status) {
        PENDING -> C.WarmDangerInk
        SUBMITTED -> C.TintGoldInk
        else -> C.IncomeGreen
    }
    LedgerRecordStatus(states.getValue(status), color, modifier, dot = if (status == SUBMITTED) C.AccentYellow else color)
}

@Composable
private fun Detail(line: ClaimLine, multiple: Boolean, checked: Boolean, select: () -> Unit, advance: () -> Unit) {
    val row = line.record
    val note = row.note.trim().takeIf { it.isNotEmpty() && it != line.title.trim() }
    val files = remember(row.files) { row.paths().size }
    val advanceLabel = when (row.status) {
        PENDING -> "标记为已提交"
        SUBMITTED -> "确认报销到账"
        else -> "编辑报销信息"
    }
    LedgerRecordRow(
        title = line.title,
        selected = multiple && checked,
        clickLabel = if (multiple) "选择账单" else "编辑报销信息",
        onClick = select,
        leading = {
            if (multiple) BillioCheckDot(checked)
            else TransactionIconBadge(line.bill.customIconValue?.let {
                com.foldledger.app.core.data.DisplayIcon(line.bill.customIconType.orEmpty(), it)
            }, 36.dp) { ClaimCategoryIcon(line.category.name, 36.dp) }
        },
        details = {
            if (note != null) Text(note, fontSize = 13.sp, color = C.InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(line.date.toString(), line.project?.name, line.category.name.takeUnless { it == line.title })
                .joinToString(" · "), fontSize = 12.sp, color = C.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (row.receipt != "NONE" || files > 0 || line.overdue(LocalDate.now())) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (row.receipt != "NONE") {
                        ReceiptIcon(row.receipt, 15.dp)
                        Label(receipts.getValue(row.receipt), size = 11)
                    }
                    if (files > 0) Label("$files 张凭证", size = 11)
                    if (line.overdue(LocalDate.now())) Label("超过 30 天", size = 11, color = C.WarmDangerInk)
                }
            }
            if (line.amount != line.cost) Label("实报 ${line.amount.yuan()} · 自费 ${line.own.yuan()}", size = 11)
        },
        trailing = {
            LedgerRecordAmount(line.cost.yuan())
            ClaimStatus(row.status, Modifier.then(if (multiple) Modifier else Modifier.clickable(
                role = androidx.compose.ui.semantics.Role.Button, onClickLabel = advanceLabel, onClick = advance))
                .heightIn(min = 34.dp))
        }
    )
}

@Composable
internal fun ClaimWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance, back: () -> Unit) {
    val data = LocalClaims.current
    var settings by rememberSaveable { mutableStateOf(false) }
    var projectId by rememberSaveable { mutableStateOf<Long?>(null) }
    var category by rememberSaveable { mutableStateOf<Long?>(null) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val project = data.data.projects.find { it.id == projectId }
    val lines = data.lines.filter { project == null || it.record.projectId == project.id }
    LaunchedEffect(data.data.categories, project) {
        if (category != null && data.data.categories.none { it.id == category }) category = null
        if (project == null) projectId = null
    }
    val status = states.keys.elementAtOrNull(index)
    val visible = lines.filter { (category == null || it.category.id == category) && (status == null || it.record.status == status) }
    var multi by rememberSaveable { mutableStateOf(false) }
    var ids by remember(projectId, category, index) { mutableStateOf(setOf<Long>()) }
    val selected = visible.filter { it.id in ids }
    var form by remember { mutableStateOf<ClaimProject?>(null) }
    var closing by remember { mutableStateOf<ClaimProject?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var copy by rememberSaveable { mutableStateOf(false) }
    var editor by remember { mutableStateOf<ClaimLine?>(null) }
    var settle by remember { mutableStateOf(listOf<ClaimLine>()) }
    val action = claimAction()
    val context = LocalContext.current
    fun clear() { ids = emptySet(); multi = false }
    val close = { if (settings) settings = false else if (multi) clear() else back() }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            key(settings) {
                InsightWorkspace(spec.copy(isDualPane = false), clearance, if (settings) "项目报销设置" else "项目报销",
                    close, headerAction = {
                        if (!settings) FeatureControl("报销设置", "settings", { settings = true })
                    }, overview = {
                        if (settings) {
                            item { Paper { ClaimSwitches() } }
                            item { Paper {
                                Strip {
                                    Label("项目管理", size = 16, bold = true)
                                    Pill("＋ 新建") { form = ClaimProject(name = "") }
                                }
                                data.data.projects.forEach { row ->
                                    Rule()
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Label(row.name + when { row.archived -> " · 已结束"; row.id in data.settledIds -> " · 已结清"; row.pinned -> " · 默认"; else -> "" },
                                            Modifier.weight(1f).clickable { projectId = row.id; category = null; index = 3; settings = false }, 14, true)
                                        Pill(if (row.archived) "重新开启" else "结束") { closing = row }
                                        Spacer(Modifier.width(6.dp))
                                        Pill("编辑") { form = row }
                                    }
                                }
                            } }
                            item { CategoryManager() }
                        } else {
                            item {
                                ClaimEntrySwitch()
                                Rule()
                            }
                            item { ProjectPicker(project?.id, true) { projectId = it; category = null } }
                            if (project != null) item {
                                Strip {
                                    Label(when {
                                        project.archived -> "已结束"
                                        project.id in data.settledIds -> "已结清"
                                        else -> "进行中"
                                    }, bold = true)
                                    Pill(if (project.archived) "重新开启" else "结束项目") { closing = project }
                                }
                            }
                            item { Summary(project, lines, category) { category = it } }
                            item {
                                Column {
                                    LiquidGlassSegmentedControl(states.values.toList() + "全部", index, { index = it },
                                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp))
                                    Strip {
                                        FoldLedgerTextAction("一键复制", { copy = true })
                                        FoldLedgerTextAction(if (multi) "完成" else "多选", { if (multi) clear() else multi = true })
                                        if (data.data.prefs.enabled && project?.archived != true)
                                            FoldLedgerTextAction("＋ 从历史订单转入", { history = true })
                                    }
                                }
                            }
                            if (visible.isEmpty()) item { Label("暂无符合条件的报销单", Modifier.padding(12.dp)) }
                            items(visible, key = { it.id }) { line ->
                                Detail(line, multi, line.id in ids, {
                                    if (multi) ids = if (line.id in ids) ids - line.id else ids + line.id else editor = line
                                }) {
                                    when (line.record.status) {
                                        PENDING -> action { change(listOf(line.record), SUBMITTED) }
                                        SUBMITTED -> settle = listOf(line)
                                        else -> editor = line
                                    }
                                }
                            }
                        }
                    }, details = {})
            }
        }
        if (multi && !settings) {
            Column(Modifier.fillMaxWidth().background(C.PillSurface, Shape.CardShape)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .padding(bottom = com.foldledger.app.ui.components.LocalFLBottomBarHeight.current)) {
                Label("已选 ${selected.size} 笔 · ${selected.sumClaims().yuan()}", bold = true)
                Strip {
                    Pill("全选") { ids = visible.map { it.id }.toSet() }
                    if (selected.isNotEmpty()) {
                        if (selected.none { it.record.status == PAID }) {
                            Pill("标记已提交") { action { change(selected.map { it.record }, SUBMITTED); clear() } }
                            Pill("批量已报销", true) { settle = selected }
                        }
                        Pill("分享凭证") { action { ReceiptStore(context).share(context, selected.flatMap { it.record.paths() }) } }
                    }
                }
            }
        }
    }
    closing?.let { row ->
        val outstanding = data.lines.count { it.record.projectId == row.id && it.record.status != PAID }
        val verb = if (row.archived) "重新开启" else "结束项目"
        FoldLedgerConfirmDialog(if (row.archived) "重新开启「${row.name}」？" else "结束「${row.name}」？",
            when {
                row.archived -> "可再次向此项目添加报销单。"
                outstanding > 0 -> "仍有 $outstanding 笔未回款，结束后仍需处理。保留全部明细、凭证和回款记录。"
                else -> "保留明细、凭证和回款记录，可在项目管理中重新开启。"
            }, verb, onDismiss = { closing = null }, onConfirm = {
                action {
                    project(row.copy(archived = !row.archived))
                    closing = null
                    if (row.id == projectId && !row.archived) { projectId = null; category = null; clear() }
                }
            })
    }
    form?.let { ProjectForm(it, { form = null }) }
    if (history) HistorySheet(project?.takeUnless { it.archived }?.id ?: data.pinned?.id, { history = false }) {
        projectId = it; category = null; index = 0; history = false
    }
    if (copy) CopySheet(project, visible, lines.filter { it.record.status != PAID }) { copy = false }
    editor?.let { ClaimEditor(it) { editor = null } }
    if (settle.isNotEmpty()) SettleSheet(settle, { settle = emptyList() }) { settle = emptyList(); clear() }
}

@Composable
private fun HistorySheet(initial: Long?, close: () -> Unit, done: (Long?) -> Unit) {
    val repo = LocalClaimRepo.current ?: return
    val data = LocalClaims.current
    var project by rememberSaveable { mutableStateOf(initial) }
    var word by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable(word) { mutableIntStateOf(40) }
    var ids by remember { mutableStateOf(setOf<Long>()) }
    val rows by produceState(emptyList<com.foldledger.app.core.database.entity.TransactionEntity>(), word, limit) {
        value = repo.db.claimDao().candidates(word.trim(), limit)
    }
    val save = claimAction { done(project) }
    FoldLedgerFormSheetOrDialog("从历史订单转入", confirmText = "转入 ${ids.size} 笔", onDismiss = close,
        confirmEnabled = ids.isNotEmpty(), onConfirm = { save { mark(ids.toList(), project) } }) {
        ProjectPicker(project) { project = it }
        FoldLedgerInputField(word, { word = it }, placeholder = "搜索商户、备注或分类")
        rows.forEach { tx ->
            val date = java.time.Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val title = tx.note.ifBlank { tx.merchant ?: data.names[tx.primaryCategoryId].orEmpty() }
            FoldLedgerSelectionRow("$date  $title  ${tx.amountMinor.yuan()}", tx.id in ids,
                { ids = if (it) ids + tx.id else ids - tx.id })
        }
        if (rows.size == limit) Pill("加载更早账单") { limit += 40 }
    }
}

@Composable
private fun CopySheet(project: ClaimProject?, filtered: List<ClaimLine>, open: List<ClaimLine>, close: () -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    var totals by rememberSaveable { mutableStateOf(true) }
    var status by rememberSaveable { mutableStateOf(true) }
    val rows = if (all) open else filtered
    val context = LocalContext.current
    fun copy(table: Boolean) {
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("报销清单", claimExport(rows, project, totals, status, table)))
        close()
    }
    FoldLedgerFormSheetOrDialog("复制报销清单", confirmText = "复制文本", onConfirm = { copy(false) },
        confirmEnabled = rows.isNotEmpty(), onDismiss = close) {
        LiquidGlassSegmentedControl(listOf("当前筛选", "项目未结清"), if (all) 1 else 0, { all = it == 1 }, Modifier.fillMaxWidth())
        FoldLedgerSelectionRow("文本附分类小计", totals, { totals = it })
        FoldLedgerSelectionRow("附带状态", status, { status = it })
        if (rows.isNotEmpty()) {
            Pill("复制表格 · TSV", true) { copy(true) }
            Label(claimExport(rows, project, totals, status))
        } else Label("没有可复制的记录")
    }
}
