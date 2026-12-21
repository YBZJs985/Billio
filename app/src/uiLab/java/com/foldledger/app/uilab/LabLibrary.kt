package com.foldledger.app.uilab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import org.json.JSONObject
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignNavigationItem
import com.foldledger.app.ui.designpreview.redesign.RedesignNumericKeypad

@Composable
internal fun LabLibrary(
    group: LabGroup, onGroup: (LabGroup) -> Unit, spec: AdaptiveLayoutSpec, foldStart: Dp?, foldEnd: Dp?,
    multiplier: Float, store: LabDecisions, evidence: String
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    val groupStates = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    BackHandler(!spec.isDualPane && !showCatalog) { showCatalog = true }
    val catalog: @Composable () -> Unit = {
        FoldLedgerCard {
            FoldLedgerHeading("组件目录")
            FoldLedgerInputField(query, { query = it }, label = "搜索组件", placeholder = "例如：金额、菜单")
            LabGroup.entries.filter { "${it.label} ${it.fixture}".contains(query.trim(), ignoreCase = true) }.let { results ->
                if (results.isEmpty()) FoldLedgerStatus("没有匹配组件", action = "清空搜索") { query = "" }
                results.forEach { item ->
                    FoldLedgerTextAction((if (item == group) "✓ " else "") + item.label,
                        { focus.clearFocus(); onGroup(item); showCatalog = false }, Modifier.fillMaxWidth())
                }
            }
        }
    }
    FoldLedgerWorkArea(spec.isDualPane, Modifier.fillMaxSize(), foldStart = foldStart, foldEnd = foldEnd,
        leading = { LabScrollColumn { catalog() } },
        trailing = {
            Column(Modifier.fillMaxSize()) {
                if (!spec.isDualPane) {
                    if (showCatalog) {
                        LabScrollColumn { catalog() }
                        return@Column
                    }
                    FoldLedgerTextAction("组件目录 ▾", { showCatalog = true })
                }
                groupStates.SaveableStateProvider(group.name) {
                    LabCompare(group, multiplier, store, evidence, spec.windowWidthDp >= 600)
                }
            }
        })
}

@Composable
private fun LabCompare(
    group: LabGroup, multiplier: Float, store: LabDecisions, evidence: String, wide: Boolean
) {
    var option by rememberSaveable { mutableIntStateOf(0) }
    var current by rememberSaveable { mutableIntStateOf(1) }
    var adjusting by rememberSaveable { mutableStateOf(false) }
    var compareTogether by rememberSaveable { mutableStateOf(false) }
    val staticFixture = group in listOf(LabGroup.SHAPE, LabGroup.SPACE, LabGroup.TYPE)
    var status by rememberSaveable { mutableStateOf("") }
    var editsByOption by rememberSaveable(group) {
        mutableStateOf(JSONObject().apply {
            for (id in 1..2) put(id.toString(), JSONObject(store.savedOption(group, id)))
        }.toString())
    }
    val edits = remember(editsByOption, option) {
        val stored = JSONObject(editsByOption).optJSONObject(option.toString()) ?: JSONObject()
        stored.keys().asSequence().associateWith { stored.getDouble(it).toFloat() }
    }
    fun replaceEdits(values: Map<String, Float>) {
        editsByOption = JSONObject(editsByOption).put(option.toString(), JSONObject(values)).toString()
    }
    val appearance = appearanceFor(group, option, edits, multiplier)
    LabScrollColumn {
        FoldLedgerCard {
            FoldLedgerHeading(group.label)
            FoldLedgerBody(if (option == 0) "R3 正式 · ${group.fixture}" else "R2 归档 · ${group.fixture}", secondary = true)
            FoldLedgerSegmentedPill(listOf("正式", "A", "B"), option, {
                option = it
                if (it != 0) current = it
                status = ""
            })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val caption = when {
                    option == 0 && group == LabGroup.ACTION -> "既有按钮尺寸 · 已确认纯色"
                    option == 0 -> "R3 正式"
                    else -> group.options[option - 1]
                }
                FoldLedgerBody(caption, Modifier.weight(1f))
                FoldLedgerTextAction("快切 A/B", {
                    option = if (option == 0) current else 3 - option
                    current = option
                })
            }
            if (wide && staticFixture) FoldLedgerTextAction(if (compareTogether) "单项预览" else "A/B 同屏",
                { compareTogether = !compareTogether })
        }
        if (compareTogether && wide && staticFixture) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (number in 1..2) {
                    val configured = JSONObject(editsByOption).optJSONObject(number.toString()) ?: JSONObject()
                    val values = configured.keys().asSequence().associateWith { configured.getDouble(it).toFloat() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FoldLedgerBody(if (number == 1) "A · ${group.options[0]}" else "B · ${group.options[1]}")
                        FoldLedgerLightDesignTheme(appearanceFor(group, number, values, multiplier)) {
                            if (group == LabGroup.TYPE) TypeExample() else SurfaceExample()
                        }
                    }
                }
            }
        } else FoldLedgerLightDesignTheme(appearance) {
            when (group) {
                LabGroup.SHAPE, LabGroup.SPACE -> SurfaceExample()
                LabGroup.TYPE -> TypeExample()
                LabGroup.ACTION -> ActionExample()
                LabGroup.FORM -> FormExample(m51 = option == 0)
                LabGroup.MOTION -> MotionExample()
            }
        }
        if (option != 0) {
            FoldLedgerCard {
                FoldLedgerHeading("候选参数")
                FoldLedgerTextAction(if (adjusting) "收起参数" else "调整参数", { adjusting = !adjusting })
                if (adjusting) {
                    parametersFor(group, option, edits).forEach { parameter ->
                        FoldLedgerBody("${parameter.label}   ${parameter.value.labValue()}")
                        Slider(parameter.value, {
                            replaceEdits(edits + (parameter.id to it))
                            status = ""
                        }, valueRange = parameter.range)
                    }
                }
                FlowActions(listOf(
                    "恢复候选默认" to { replaceEdits(emptyMap()); status = "已恢复候选起始值" },
                    "保存候选" to {
                        val id = if (option == 1) "A" else "B"
                        store.save("${group.name}:$option", decisionRecord(id, group.label,
                            tokenRecord(group, option, edits), evidence, group.fixture, edits))
                        status = "已保存 $id · 待确认"
                    }
                ))
                if (status.isNotEmpty()) FoldLedgerBody(status, secondary = true)
            }
        }
    }
}

@Composable
private fun SurfaceExample() {
    val surface = LocalFoldLedgerAppearance.current.surface
    Column(verticalArrangement = Arrangement.spacedBy((surface?.gap ?: 14).dp)) {
        FoldLedgerCard {
            FoldLedgerHeading("本月账单")
            FoldLedgerAmount(184251, display = true)
            FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
                FoldLedgerBody("本月固定支出", secondary = true)
                FoldLedgerAmount(44900)
            }
        }
        FoldLedgerCard {
            FoldLedgerHeading("最近账单")
            SampleAmounts()
        }
    }
}

@Composable
private fun TypeExample() {
    FoldLedgerCard {
        FoldLedgerHeading("本月支出")
        FoldLedgerAmount(184251, display = true)
        FoldLedgerBody("12 月 1 日至 5 日 · 较上期多支出 ¥62.10", secondary = true)
        SampleAmounts()
    }
}

@Composable
private fun SampleAmounts() {
    FoldLedgerCompositionRow("餐饮", "dining", 92012, 184251, false, onSelect = {})
    FoldLedgerCompositionRow("影音与 Creative Cloud 年付订阅", "codex_3d", 24540, 184251, false, onSelect = {})
    FoldLedgerCompositionRow("交通", "transport", 0, 184251, false, onSelect = {})
}

@Composable
internal fun ActionExample() {
    var status by rememberSaveable { mutableStateOf("等待操作") }
    var auto by rememberSaveable { mutableStateOf(true) }
    var notice by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    FoldLedgerCard {
        FoldLedgerHeading("动作与选择")
        FoldLedgerPrimaryButton("保存样例", { status = "保存成功" }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerSecondaryButton("次要操作", { status = "次要操作已触发" }, Modifier.weight(1f))
            FoldLedgerDangerButton("移除", { status = "已移除样例" }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerTextAction("文字操作", { status = "已触发文字操作" })
            FoldLedgerIconAction(previewIcon(PreviewIconKey.ADD), "图标动作", { status = "已触发图标动作" })
        }
        FoldLedgerPrimaryButton("处理中…", {}, enabled = false)
        FoldLedgerSelectionRow("自动续费", auto, { auto = it })
        FoldLedgerSelectionRow("应用内提醒", notice, { notice = it }, kind = FoldLedgerSelectionKind.Checkbox)
        FoldLedgerSelectionRow("关联已有账单", mode == 1, { mode = if (it) 1 else 0 }, kind = FoldLedgerSelectionKind.Radio)
        FoldLedgerSegmentedPill(listOf("新增账单", "关联已有"), mode, { mode = it })
        FoldLedgerBody(status, secondary = true)
    }
}

@Composable
internal fun FormExample(m51: Boolean) {
    var label by rememberSaveable { mutableStateOf("Creative Cloud 年度订阅") }
    var input by rememberSaveable { mutableStateOf("29.90") }
    var auto by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf(false) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var modal by rememberSaveable { mutableStateOf("closed") }
    var interval by rememberSaveable { mutableStateOf("每月") }
    val focused = LocalFocusManager.current
    FoldLedgerCard {
        FoldLedgerHeading("新增订阅")
        if (m51) {
            FoldLedgerLightDesignTheme {
                OutlinedTextField(label, { label = it }, label = { FoldLedgerBody("订阅名称") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(input, { input = it }, label = { FoldLedgerBody("预计金额") }, isError = error,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                    supportingText = if (error) ({ FoldLedgerBody("输入有效金额") }) else null,
                    modifier = Modifier.fillMaxWidth())
                FoldLedgerSelectionRow("自动续费", auto, { auto = it })
            }
        } else {
            FoldLedgerInputField(label, { label = it }, label = "订阅名称", placeholder = "名称")
            FoldLedgerInputField(input, { input = it; error = false }, label = "预计金额",
                isError = error, supportingText = if (error) "输入有效金额" else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            FoldLedgerSelectionRow("自动续费", auto, { auto = it })
        }
        AnchoredChoice(interval, menu, { menu = it }, listOf("每周", "每月", "每季度", "每年")) { interval = it }
        FlowActions(listOf(
            "保存" to {
                if ((MoneyFormatter.parseYuanToMinorOrNull(input) ?: 0) <= 0) error = true else {
                    focused.clearFocus()
                    modal = "saved"
                }
            },
            "错误状态" to { input = ""; error = true },
            "确认面板" to { focused.clearFocus(); modal = "confirm" }
        ))
    }
    ExamplePanel(modal, { modal = "closed" })
}

@Composable
internal fun AnchoredChoice(
    label: String, expanded: Boolean, setExpanded: (Boolean) -> Unit, options: List<String>, select: (String) -> Unit
) {
    Box {
        FoldLedgerSecondaryButton("$label ▾", { setExpanded(!expanded) }, height = 48.dp)
        FoldLedgerActionMenu(expanded, { setExpanded(false) }, options.map { item ->
            FoldLedgerMenuItem(item, item, onClick = { select(item) })
        }, alignment = Alignment.BottomStart, constrainToWindow = true)
    }
}

@Composable
private fun MotionExample() {
    var hits by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var modal by rememberSaveable { mutableStateOf("closed") }
    var menu by rememberSaveable { mutableStateOf(false) }
    FoldLedgerCard {
        FoldLedgerHeading("按压与取消")
        FoldLedgerPrimaryButton("点按测试", { hits++ }, Modifier.fillMaxWidth(), height = 48.dp)
        FoldLedgerBody("已触发 $hits 次", secondary = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("账单" to PreviewIconKey.LEDGER, "统计" to PreviewIconKey.STATS, "订阅" to PreviewIconKey.SUBSCRIPTIONS)
                .forEachIndexed { index, (label, icon) ->
                    RedesignNavigationItem(index, label, icon, page == index, { page = index }, Modifier.weight(1f))
                }
        }
        FoldLedgerBody(listOf("本月支出", "消费构成", "即将到期")[page])
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerSecondaryButton("确认面板", { modal = "confirm" }, height = 48.dp)
            AnchoredChoice("操作菜单", menu, { menu = it }, listOf("设为重点", "移出关注")) { hits++ }
        }
    }
    FoldLedgerCard {
        FoldLedgerHeading("数字键盘")
        RedesignNumericKeypad("8月 13 日", keyHeight = 48.dp,
            onDigitTap = { hits++ }, onOperatorTap = { hits++ }, onBackspaceTap = { hits++ },
            onConfirmTap = { hits++ }, onDateTap = { modal = "confirm" })
    }
    ExamplePanel(modal, { modal = "closed" })
}

@Composable
internal fun ExamplePanel(state: String, onClose: () -> Unit) {
    val shown = state != "closed"
    var lastState by rememberSaveable { mutableStateOf(state) }
    if (shown) SideEffect { lastState = state }
    val kind = if (shown) state else lastState
    FoldLedgerModalContainer(onClose, size = OverlaySize.CONFIRMATION, open = shown) {
        FoldLedgerPanelBody(header = { FoldLedgerHeading(if (kind == "saved") "已保存" else "确认操作") },
            actions = { FoldLedgerPrimaryButton("完成", onClose, Modifier.fillMaxWidth(), enabled = shown) }) {
            FoldLedgerBody(if (kind == "saved") "本次修改已应用到样例。" else "确认后更新实验室样例。")
        }
    }
}
