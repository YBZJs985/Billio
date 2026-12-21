package com.foldledger.app.uilab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.*
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.ui.calendar.CalendarBillOverlay
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignNumericKeypad
import com.foldledger.app.ui.ledger.CategoryIconPickerOverlay
import com.foldledger.app.ui.ledger.SortableSubCategoryList
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun LabScenes(
    scene: LabScene, onScene: (LabScene) -> Unit, spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?,
    store: LabDecisions, evidence: String, quickRequest: Int, onQuickConsumed: () -> Unit,
    onSession: (InputSessionMode) -> Unit
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    val sceneHolder = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        if (LocalImeAdaptiveSpec.current?.shouldTemporarilyHideChrome != true) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                AnchoredChoice(scene.label, menu, { menu = it }, LabScene.entries.map { it.label }) { selected ->
                    onScene(LabScene.entries.first { it.label == selected })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            sceneHolder.SaveableStateProvider(scene.name) {
                when (scene) {
                    LabScene.COMPOSITION -> LabComposition(spec, foldStart, foldEnd, store, evidence)
                    LabScene.BOOK -> LabBook(spec, foldStart, foldEnd, quickRequest, onQuickConsumed, onSession)
                    LabScene.CALENDAR -> LabCalendar(spec)
                    LabScene.SUBSCRIPTION -> LabSubscription(spec, foldStart, foldEnd)
                    LabScene.CATEGORY -> LabCategory(spec, foldStart, foldEnd)
                }
            }
        }
    }
}

@Composable
private fun LabBook(
    spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?, request: Int, consumed: () -> Unit,
    onSession: (InputSessionMode) -> Unit
) {
    var showEntry by rememberSaveable { mutableStateOf(spec.isDualPane) }
    var editingNote by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var savedBillsJson by rememberSaveable { mutableStateOf("[]") }
    val savedBills = remember(savedBillsJson) {
        val array = JSONArray(savedBillsJson)
        List(array.length()) { array.getJSONObject(it) }
    }
    var selectedCategory by rememberSaveable { mutableStateOf(1L) }
    var selectedChild by rememberSaveable { mutableStateOf<Long?>(null) }
    var inputMessage by rememberSaveable { mutableStateOf("") }
    var chooseDate by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableIntStateOf(13) }
    val ime = LocalImeAdaptiveSpec.current
    val focus = LocalFocusManager.current
    val listState = rememberLazyListState()

    fun changeNote(active: Boolean) {
        if (!active) focus.clearFocus()
        editingNote = active
        onSession(if (active) InputSessionMode.NOTE_IME_INPUT else InputSessionMode.QUICK_ENTRY_KEYPAD)
    }
    fun showQuickEntry() {
        showEntry = true
        onSession(if (editingNote) InputSessionMode.NOTE_IME_INPUT else InputSessionMode.QUICK_ENTRY_KEYPAD)
    }
    fun hideEntry() {
        focus.clearFocus()
        showEntry = false
        onSession(InputSessionMode.BROWSING)
    }
    LaunchedEffect(request) {
        if (request > 0) { showQuickEntry(); consumed() }
    }
    BackHandler(enabled = showEntry) {
        if (editingNote) changeNote(false) else hideEntry()
    }

    val summary: @Composable () -> Unit = {
        val draftValue = MoneyFormatter.parseYuanToMinorOrNull(amount) ?: 0L
        if (editingNote) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FoldLedgerHeading("备注")
                FoldLedgerAmount(draftValue)
            }
        } else {
            FoldLedgerHeading("快速记账")
            FoldLedgerAmount(draftValue, display = true)
        }
        FoldLedgerBody(listOfNotNull(SampleCategories[selectedCategory]?.name, SampleCategories[selectedChild]?.name)
            .joinToString(" / ") + " · 8 月 $day 日", secondary = true)
    }
    val actions: @Composable () -> Unit = {
        if (editingNote) FoldLedgerPrimaryButton("完成备注", { changeNote(false) }, Modifier.fillMaxWidth(), height = 48.dp)
        else FoldLedgerSecondaryButton("收起快记", { hideEntry() }, Modifier.fillMaxWidth(), height = 48.dp)
    }
    val noteInput: @Composable () -> Unit = {
        val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val imeBottom = rememberImeBottomDp()
        var sawIme by remember { mutableStateOf(false) }
        LaunchedEffect(focusRequester) {
            delay(100)
            focusRequester.requestFocus()
            keyboard?.show()
        }
        LaunchedEffect(imeBottom) {
            if (imeBottom > 0) sawIme = true
            else if (sawIme) changeNote(false)
        }
        FoldLedgerInputField(note, { note = it }, label = "账单备注", placeholder = "输入或选择常用备注",
            singleLine = false, textFieldModifier = Modifier.focusRequester(focusRequester))
    }
    val suggestions: @Composable () -> Unit = {
        FlowActions(listOf("工作日午餐", "通勤", "周末咖啡").map { phrase -> phrase to { note = phrase } })
    }
    val edit: @Composable () -> Unit = {
        FoldLedgerPanelBody(header = summary, actions = actions) {
            if (editingNote) {
                if (ime?.shouldUseHorizontalImeSplit == true) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) { noteInput() }
                        Box(Modifier.weight(1f)) { suggestions() }
                    }
                } else {
                    noteInput()
                    suggestions()
                }
            } else {
                FlowActions(listOf(1L, 2L, 3L).map { id ->
                    val category = SampleCategories.getValue(id)
                    (if (id == selectedCategory) "✓ ${category.name}" else category.name) to {
                        selectedCategory = id
                        selectedChild = null
                    }
                })
                val children = SampleCategories.values.filter { it.parentId == selectedCategory }
                if (children.isNotEmpty()) FlowActions(children.map { item ->
                    (if (item.id == selectedChild) "✓ ${item.name}" else item.name) to { selectedChild = item.id }
                })
                FoldLedgerTextAction(if (note.isEmpty()) "添加备注" else note, { changeNote(true) })
                RedesignNumericKeypad("8月 $day 日", keyHeight = 48.dp,
                    onDigitTap = { digit ->
                        if (amount.length < 15 && (digit != "." || "." !in amount)) {
                            amount += if (digit == "." && amount.isEmpty()) "0." else digit
                            inputMessage = ""
                        }
                    },
                    onOperatorTap = { operator ->
                        val cents = MoneyFormatter.parseYuanToMinorOrNull(amount)
                        if (cents != null) {
                            val adjusted = if (operator == "+") cents + 100 else (cents - 100).coerceAtLeast(0L)
                            amount = MoneyFormatter.formatCny(adjusted, includeSymbol = false)
                        }
                    },
                    onBackspaceTap = { amount = amount.dropLast(1) },
                    onDateTap = { chooseDate = true },
                    onConfirmTap = {
                        val cents = MoneyFormatter.parseYuanToMinorOrNull(amount)
                        if (cents == null || cents == 0L) inputMessage = "请输入大于 0 的金额"
                        else {
                            val entry = JSONObject().put("cents", cents).put("day", day)
                                .put("category", selectedChild ?: selectedCategory).put("note", note)
                            savedBillsJson = JSONArray(savedBillsJson).put(entry).toString()
                            amount = ""
                            note = ""
                            inputMessage = "样例账单已添加"
                        }
                    })
                if (inputMessage.isNotEmpty()) FoldLedgerStatus(inputMessage)
            }
        }
    }
    val list: @Composable () -> Unit = {
        EdgeAwareLazyListCard(listState, Modifier.fillMaxSize()) {
            item {
                FoldLedgerHeading("本月账单")
                FoldLedgerAmount(184251 + savedBills.sumOf { it.getLong("cents") }, display = true)
                FoldLedgerBody("8 月 · 样例余额 ¥15,624.18", secondary = true)
                FoldLedgerPrimaryButton("添加样例账单", { showQuickEntry() }, height = 48.dp)
            }
            items(savedBills.reversed()) { bill ->
                val category = SampleCategories.getValue(bill.getLong("category"))
                val title = bill.getString("note").ifBlank { category.name }
                LabBillRow("$title · 8 月 ${bill.getInt("day")} 日", category.iconKey, bill.getLong("cents"))
            }
            items(SampleBills.take(48), key = { it.id }) { bill ->
                val category = SampleCategories.getValue(bill.subCategoryId ?: bill.primaryCategoryId)
                LabBillRow(category.name, category.iconKey, bill.amountMinor)
            }
            item { FoldLedgerBody("已到列表末尾", secondary = true) }
        }
    }
    FoldLedgerWorkArea(spec.isDualPane, Modifier.fillMaxSize(), foldStart = foldStart, foldEnd = foldEnd,
        leading = list,
        trailing = {
            if (spec.isDualPane) {
                if (showEntry) FoldLedgerCard { edit() }
                else FoldLedgerCard {
                    FoldLedgerHeading("余额")
                    FoldLedgerAmount(1562418, display = true)
                    FoldLedgerPrimaryButton("展开快记", { showQuickEntry() }, height = 48.dp)
                }
            } else list()
        })
    if (!spec.isDualPane && showEntry) FoldLedgerModalContainer(
        onDismissRequest = { if (editingNote) changeNote(false) else hideEntry() },
        size = OverlaySize.FORM
    ) { edit() }
    if (chooseDate) FoldLedgerModalContainer({ chooseDate = false }, size = OverlaySize.CONFIRMATION) {
        FoldLedgerHeading("选择日期")
        FlowActions(listOf(12, 13, 14, 15, 16).map { value -> "$value 日" to {
            day = value
            chooseDate = false
        } })
    }
}

@Composable
internal fun LabBillRow(name: String, key: String, amount: Long) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 5.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CategoryIconView(key, CategoryIconSlot.LEDGER_LIST, name, contentDescription = null)
        FoldLedgerBody(name, Modifier.weight(1f))
        FoldLedgerAmount(amount)
    }
}

@Composable
private fun LabCalendar(spec: AdaptiveLayoutSpec) {
    var delta by rememberSaveable { mutableIntStateOf(0) }
    var pickedDay by rememberSaveable { mutableIntStateOf(13) }
    var pickedBill by rememberSaveable { mutableStateOf("") }
    val month = SampleMonth.plusMonths(delta.toLong())
    val snapshot = remember(month, pickedDay) {
        CalendarAggregator.buildMonthCalendar(month, SampleBills.filter { YearMonth.from(billDate(it)) == month },
            SampleCategories, month.atDay(pickedDay.coerceAtMost(month.lengthOfMonth())), SampleZone)
    }
    CalendarBillOverlay(spec, snapshot, topCutoutClearance = LocalizedCutoutClearance(),
        onShiftMonth = { delta += it.toInt(); pickedDay = 1 },
        onSelectDate = { date -> delta = ((date.year - SampleMonth.year) * 12 + date.monthValue - SampleMonth.monthValue); pickedDay = date.dayOfMonth },
        onSelectTransaction = { pickedBill = it.note },
        onClose = { delta = 0; pickedDay = 13 })
    if (pickedBill.isNotEmpty()) FoldLedgerModalContainer({ pickedBill = "" }, size = OverlaySize.CONFIRMATION) {
        FoldLedgerHeading("账单详情")
        FoldLedgerBody(pickedBill)
        FoldLedgerSecondaryButton("关闭", { pickedBill = "" }, height = 48.dp)
    }
}

@Composable
private fun LabSubscription(spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?) {
    var panel by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("Creative Cloud") }
    var amount by rememberSaveable { mutableStateOf("29.90") }
    var reminder by rememberSaveable { mutableStateOf(true) }
    var pause by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf(false) }
    var flag by rememberSaveable { mutableStateOf("正常") }
    var validation by rememberSaveable { mutableStateOf("") }
    var paid by rememberSaveable { mutableLongStateOf(0L) }
    var settled by rememberSaveable { mutableStateOf(false) }
    var savedName by rememberSaveable { mutableStateOf("Creative Cloud") }
    var savedAmount by rememberSaveable { mutableLongStateOf(2990L) }
    val busy = status == "保存中"
    val focus = LocalFocusManager.current
    var pendingCents by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(busy) {
        if (busy) {
            delay(680)
            if (flag == "模拟失败") {
                status = ""
                validation = "保存失败，请重试"
            } else {
                if (panel == "续费") { paid += pendingCents; settled = true }
                else { savedAmount = pendingCents; savedName = label }
                panel = ""
                status = "样例已保存"
            }
        }
    }
    fun openPanel(action: String) {
        label = if (action == "新增") "" else savedName
        amount = if (action == "新增") "" else MoneyFormatter.formatCny(savedAmount, includeSymbol = false)
        mode = 0
        selected = false
        validation = if (action == "续费" && settled) "本期已确认" else ""
        panel = action
    }
    val overview: @Composable () -> Unit = {
        FoldLedgerCard {
            FoldLedgerHeading("订阅成本")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    FoldLedgerBody("本月实付", secondary = true)
                    FoldLedgerAmount(paid, display = true)
                }
                Column(Modifier.weight(1f)) {
                    FoldLedgerBody("预计续费", secondary = true)
                    FoldLedgerAmount(savedAmount, display = true)
                }
            }
        }
    }
    val list: @Composable () -> Unit = {
        FoldLedgerCard {
            FoldLedgerHeading("订阅列表")
            if (flag == "空列表") FoldLedgerStatus("暂无订阅", action = "新增订阅") { openPanel("新增") }
            else {
                LabBillRow(savedName, "codex_3d", savedAmount)
                FoldLedgerBody(if (settled) "已续费 · 下一期 9 月 13 日" else if (pause) "已暂停" else "下一期 8 月 13 日", secondary = true)
                FlowActions(listOf(
                    "续费" to { openPanel("续费") },
                    "编辑" to { openPanel("编辑") },
                    (if (pause) "恢复" else "暂停") to { pause = !pause }
                ))
            }
            FoldLedgerTextAction("新增订阅", { openPanel("新增") })
            if (status.isNotEmpty() && !busy) FoldLedgerStatus(status)
        }
    }
    FoldLedgerWorkArea(spec.isDualPane, Modifier.fillMaxSize(), foldStart = foldStart, foldEnd = foldEnd,
        leading = { LabScrollColumn { overview() } }, trailing = {
            LabScrollColumn {
                if (!spec.isDualPane) overview()
                list()
                FoldLedgerCard {
                    FoldLedgerHeading("样例状态")
                    FoldLedgerSegmentedPill(listOf("正常", "空列表", "模拟失败"),
                        listOf("正常", "空列表", "模拟失败").indexOf(flag), { flag = listOf("正常", "空列表", "模拟失败")[it] })
                    FoldLedgerSelectionRow("提醒授权可用", reminder, { reminder = it })
                    if (!reminder) FoldLedgerStatus("通知授权关闭", "到期仍在应用内显示")
                }
            }
        })
    if (panel.isNotEmpty()) FoldLedgerModalContainer({ if (!busy) panel = "" },
        dismissOnBackPress = !busy, dismissOnClickOutside = !busy, size = OverlaySize.FORM) {
        FoldLedgerPanelBody(header = { FoldLedgerHeading("$panel 订阅") }, actions = {
            FlowActions(listOf("取消" to { if (!busy) panel = "" }))
            FoldLedgerPrimaryButton(if (busy) "保存中…" else "保存", {
                val cents = if (panel == "续费" && mode == 1) 2590L.takeIf { selected }
                    else MoneyFormatter.parseYuanToMinorOrNull(amount)
                validation = when {
                    panel != "续费" && label.isBlank() -> "请填写订阅名称"
                    cents == null || cents <= 0 -> if (mode == 1 && panel == "续费") "请选择账单" else "请输入有效金额"
                    else -> ""
                }
                if (validation.isEmpty() && cents != null) {
                    pendingCents = cents
                    focus.clearFocus()
                    status = "保存中"
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && !(panel == "续费" && settled), height = 48.dp)
        }) {
            if (panel == "续费") FoldLedgerSegmentedPill(listOf("新增账单", "关联已有"), mode, { mode = it })
            else FoldLedgerInputField(label, { label = it }, label = "名称", enabled = !busy)
            if (panel == "续费" && mode == 1) FoldLedgerSelectionRow("数字服务 · ¥25.90", selected, { selected = it },
                kind = FoldLedgerSelectionKind.Radio, enabled = !busy)
            else FoldLedgerInputField(amount, { amount = it; validation = "" },
                label = if (panel == "续费") "实付金额" else "预计金额", enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            FoldLedgerInputField("2026-08-13", {}, label = "到期日", readOnly = true)
            FoldLedgerSelectionRow("自动续费", reminder, { reminder = it }, enabled = !busy)
            if (validation.isNotEmpty()) FoldLedgerStatus(validation)
        }
    }
}

@Composable
private fun LabCategory(spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?) {
    var order by rememberSaveable { mutableStateOf(longArrayOf(9L, 10L, 21L, 22L)) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf("dining") }
    var action by rememberSaveable { mutableStateOf("") }
    val icons = order.toList().associateWith { id -> when (id) {
        9L -> "coffee"; 10L -> "meal"; 21L -> "takeout"; else -> "bread"
    } }
    val titles = order.toList().associateWith { id -> when (id) {
        9L -> "咖啡"; 10L -> "午餐"; 21L -> "外卖"; else -> "面包与烘焙"
    } }
    val parent = PreviewCategory(1, "餐饮", PreviewIconKey.DINING, titles.values.toList(),
        iconKeyOverride = selected, subCategoryIds = titles.entries.associate { it.value to it.key },
        subCategoryIconKeys = titles.entries.associate { it.value to icons.getValue(it.key) })
    val manage: @Composable () -> Unit = {
        FoldLedgerCard {
            FoldLedgerHeading("数据操作")
            FlowActions(listOf("选择图标" to { picker = true }, "导入预检" to { action = "检测到 2 条重复样例" },
                "恢复确认" to { action = "恢复只覆盖当前样例" }))
            if (action.isNotEmpty()) FoldLedgerStatus(action, action = "关闭") { action = "" }
        }
    }
    FoldLedgerWorkArea(spec.isDualPane, Modifier.fillMaxSize(), foldStart = foldStart, foldEnd = foldEnd,
        leading = { LabScrollColumn { manage() } }, trailing = {
            LabScrollColumn {
                FoldLedgerCard {
                    FoldLedgerHeading("二级分类排序")
                    LabBillRow("餐饮", selected, 0L)
                    SortableSubCategoryList(parent, restoreOnCancel = true) { if (it.isNotEmpty()) order = it.toLongArray() }
                    FoldLedgerTextAction("恢复原顺序", { order = longArrayOf(9L, 10L, 21L, 22L) })
                }
                if (!spec.isDualPane) manage()
            }
        })
    if (picker) CategoryIconPickerOverlay(selected,
        onSelectIconKey = { selected = it; picker = false }, onDismiss = { picker = false })
}
