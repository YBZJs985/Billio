package com.foldledger.app.uilab

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.foldledger.app.core.adaptive.*
import com.foldledger.app.core.designsystem.FoldLedgerAppearance
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.core.designsystem.FoldLedgerTypeStyle
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.RedesignNavigationItem
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.time.OffsetDateTime
import java.util.Locale

class UiLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.light(transparent, transparent), SystemBarStyle.light(transparent, transparent))
        val features = WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this)
        setContent {
            val posture = rememberFoldingPosture(this)
            val fold by remember { features.map {
                it.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { feature -> feature.isSeparating }
            } }.collectAsState(initial = null)
            UiLab(posture, fold)
        }
    }
}

private enum class LabTab(val label: String, val icon: PreviewIconKey) {
    HOME("总览", PreviewIconKey.LEDGER), LIBRARY("组件", PreviewIconKey.SETTINGS),
    SCENES("场景", PreviewIconKey.STATS), DEVICE("设备", PreviewIconKey.NOTE)
}

internal enum class LabScene(val label: String) {
    COMPOSITION("统计环图"), BOOK("账单与快记"), CALENDAR("日历"), SUBSCRIPTION("订阅与续费"), CATEGORY("分类与管理")
}

internal class LabDecisions(private val context: Context) {
    private val preferences = context.getSharedPreferences("design_decisions", Context.MODE_PRIVATE)
    var records by mutableStateOf(preferences.getString("records", "{}") ?: "{}")
        private set

    fun savedOption(group: LabGroup, option: Int): Map<String, Float> {
        val edits = JSONObject(records).optJSONObject("${group.name}:$option")?.optJSONObject("adjustments")
            ?: return emptyMap()
        return edits.keys().asSequence().associateWith { edits.getDouble(it).toFloat() }
    }

    fun save(id: String, entry: JSONObject) {
        records = JSONObject(records).put(id, entry).toString()
        preferences.edit().putString("records", records).apply()
    }

    fun export(): String = JSONObject().put("schema", 1).put("status", "pending")
        .put("records", JSONObject(records)).toString(2)
}

internal fun decisionRecord(id: String, group: String, tokens: JSONObject, evidence: String,
    fixture: String, edits: Map<String, Float> = emptyMap()
) = JSONObject().put("candidate", id).put("componentFamily", group).put("tokens", tokens)
    .put("status", "pending").put("device", Build.MODEL).put("window", evidence)
    .put("fixture", fixture).put("decidedBy", JSONObject.NULL).put("datedAt", OffsetDateTime.now().toString())
    .put("adjustments", JSONObject(edits))

@Composable
private fun UiLab(posture: FoldingPosture, fold: FoldingFeature?) {
    val context = LocalContext.current
    val store = remember { LabDecisions(context) }
    var tab by rememberSaveable { mutableStateOf(LabTab.HOME) }
    var group by rememberSaveable { mutableStateOf(LabGroup.SHAPE) }
    var scene by rememberSaveable { mutableStateOf(LabScene.COMPOSITION) }
    var railLeft by rememberSaveable { mutableStateOf(false) }
    var reduce by rememberSaveable { mutableStateOf(false) }
    var showBounds by rememberSaveable { mutableStateOf(false) }
    var slow by rememberSaveable { mutableStateOf(false) }
    var quickRequest by rememberSaveable { mutableIntStateOf(0) }
    var simulate by rememberSaveable { mutableIntStateOf(0) }
    var session by rememberSaveable { mutableStateOf(InputSessionMode.BROWSING) }
    var exportState by rememberSaveable { mutableStateOf("") }
    val density = LocalDensity.current
    val holder = rememberSaveableStateHolder()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            exportState = runCatching {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                    it.write(store.export().toByteArray(Charsets.UTF_8))
                }
                "已导出设计决策"
            }.getOrElse { "导出失败，可重试" }
        }
    }
    val systemDuration = rememberAnimatorScale()
    val imeBottom = rememberImeBottomDp()
    val cutout = rememberDisplayCutoutInfo()
    val navSide = if (railLeft) NavRailSide.LEFT else NavRailSide.RIGHT
    val choice = if (simulate == 0) null else listOf(425 to 623, 860 to 608, 608 to 860)[simulate - 1]
    BackHandler(tab != LabTab.HOME) { tab = LabTab.HOME; session = InputSessionMode.BROWSING }
    FoldLedgerLightDesignTheme {
        CompositionLocalProvider(LocalReduceMotion provides (reduce || systemDuration == 0f)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(Ink.CanvasBg), contentAlignment = Alignment.TopCenter) {
                val realWidth = maxWidth
                val realHeight = maxHeight
                val previewWidth = choice?.first?.dp?.coerceAtMost(realWidth) ?: realWidth
                val previewHeight = choice?.second?.dp?.coerceAtMost(realHeight) ?: realHeight
                val spec = calculateAdaptiveLayoutSpec(previewWidth.value.toInt(), previewHeight.value.toInt(),
                    if (choice == null) posture else FoldingPosture.Flat, navSide)
                val actualSession = if (imeBottom > 0 && session == InputSessionMode.BROWSING)
                    InputSessionMode.GENERAL_TEXT_INPUT else session
                val ime = calculateImeAdaptiveSpec(spec, actualSession, imeBottom)
                val isRail = spec.navigationChrome == NavigationChromeType.NAVIGATION_RAIL
                val diagnostic = "${spec.windowWidthDp} × ${spec.windowHeightDp} dp · ${spec.layoutMode.name}"
                val foldStart = if (choice == null && fold?.orientation == FoldingFeature.Orientation.VERTICAL)
                    with(density) { fold.bounds.left.toDp() } else null
                val foldEnd = if (choice == null && fold?.orientation == FoldingFeature.Orientation.VERTICAL)
                    with(density) { fold.bounds.right.toDp() } else null
                val evidence = "${if (choice == null) "当前窗口" else "受限模拟窗口"} · $diagnostic"
                val tabletop = if (choice == null && fold?.orientation == FoldingFeature.Orientation.HORIZONTAL) fold else null
                val topSpan = tabletop?.let { with(density) { it.bounds.top.toDp() }.coerceIn(0.dp, previewHeight) }
                val lowerStart = tabletop?.let { with(density) { it.bounds.bottom.toDp() }.coerceIn(0.dp, previewHeight) }
                val below = (previewHeight - (lowerStart ?: previewHeight)).coerceAtLeast(0.dp)
                val bottomPane = topSpan != null && below > topSpan
                val contentHeight = if (topSpan == null) previewHeight else if (bottomPane) below else topSpan
                val verticalModifier = Modifier.width(previewWidth)
                    .offset(y = if (bottomPane) lowerStart ?: 0.dp else 0.dp)
                    .height(contentHeight)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .then(if (showBounds) Modifier.border(1.dp, Color(0xFF766000)) else Modifier)
                CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec, LocalImeAdaptiveSpec provides ime) {
                    Column(verticalModifier) {
                        Row(Modifier.weight(1f)) {
                            val railVisible = isRail && !ime.shouldTemporarilyHideChrome
                            val navigation: @Composable () -> Unit = {
                                LabNavigation(tab, true) { tab = it; session = InputSessionMode.BROWSING }
                            }
                            if (railVisible && railLeft) navigation()
                            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 16.dp)) {
                                if (!ime.shouldTemporarilyHideChrome) LabHeader(tab, spec, choice != null) {
                                    scene = LabScene.BOOK
                                    tab = LabTab.SCENES
                                    quickRequest++
                                }
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    holder.SaveableStateProvider(tab.name) {
                                        when (tab) {
                                            LabTab.HOME -> LabHome(spec, foldStart, foldEnd,
                                                onGroup = { group = it; tab = LabTab.LIBRARY },
                                                onScene = { scene = it; tab = LabTab.SCENES },
                                                onDevice = { tab = LabTab.DEVICE })
                                            LabTab.LIBRARY -> LabLibrary(group, { group = it }, spec, foldStart, foldEnd,
                                                if (slow) 3f else 1f, store, evidence)
                                            LabTab.SCENES -> LabScenes(scene, { scene = it; session = InputSessionMode.BROWSING },
                                                spec, foldStart, foldEnd, store, evidence, quickRequest, { quickRequest = 0 },
                                                onSession = { session = it })
                                            LabTab.DEVICE -> LabDevice(spec, evidence, posture, fold, ime, cutout,
                                                density.density, density.fontScale, systemDuration, railLeft, { railLeft = it },
                                                reduce, { reduce = it }, slow, { slow = it }, showBounds, { showBounds = it },
                                                simulate, { simulate = it }, JSONObject(store.records).length(), exportState) {
                                                    launcher.launch("FoldLedger-R2-design-decisions.json")
                                                }
                                        }
                                    }
                                }
                            }
                            if (railVisible && !railLeft) navigation()
                        }
                        if (!isRail && !ime.shouldTemporarilyHideChrome) {
                            LabNavigation(tab, false) { tab = it; session = InputSessionMode.BROWSING }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberAnimatorScale(): Float {
    val resolver = LocalContext.current.contentResolver
    val name = Settings.Global.ANIMATOR_DURATION_SCALE
    var value by remember(resolver) { mutableFloatStateOf(Settings.Global.getFloat(resolver, name, 1f)) }
    DisposableEffect(resolver) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = Settings.Global.getFloat(resolver, name, 1f)
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(name), false, observer)
        value = Settings.Global.getFloat(resolver, name, 1f)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return value
}

@Composable
private fun LabHeader(tab: LabTab, spec: AdaptiveLayoutSpec, preview: Boolean, onQuick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (tab == LabTab.HOME) "Billio 折叠记账 UI Lab" else tab.label, fontSize = 23.sp,
                lineHeight = 28.sp, color = Ink.InkPrimary, fontWeight = FontWeight.Bold)
            val layout = when (spec.layoutMode) {
                AppLayoutMode.COMPACT_PORTRAIT -> "P0 · 外屏竖屏"
                AppLayoutMode.EXPANDED_DUAL_PANE -> "P1 · 内屏横屏"
                AppLayoutMode.MEDIUM_PORTRAIT -> "P2 · 内屏竖屏"
                AppLayoutMode.COMPACT_LANDSCAPE -> "紧凑横屏"
            }
            FoldLedgerBody(if (preview) "模拟窗口 · $layout" else layout, secondary = true)
        }
        FoldLedgerPrimaryButton("＋ 快记", onQuick, height = 48.dp)
    }
}

@Composable
private fun LabNavigation(tab: LabTab, rail: Boolean, onSelect: (LabTab) -> Unit) {
    val items: @Composable RowScope.() -> Unit = {
        LabTab.entries.forEach { item ->
            RedesignNavigationItem(item.ordinal, item.label, item.icon, item == tab,
                { onSelect(item) }, Modifier.weight(1f))
        }
    }
    if (rail) {
        Column(Modifier.width(70.dp).fillMaxHeight().padding(horizontal = 6.dp, vertical = 10.dp)
            .foldLedgerCard().selectableGroup().verticalScroll(rememberScrollState()).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LabTab.entries.forEach { item ->
                RedesignNavigationItem(item.ordinal, item.label, item.icon, item == tab, { onSelect(item) },
                    Modifier.fillMaxWidth())
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp), content = items)
    }
}

@Composable
private fun LabHome(
    spec: AdaptiveLayoutSpec, foldStart: androidx.compose.ui.unit.Dp?, foldEnd: androidx.compose.ui.unit.Dp?,
    onGroup: (LabGroup) -> Unit, onScene: (LabScene) -> Unit, onDevice: () -> Unit
) {
    val groups: @Composable () -> Unit = {
        FoldLedgerCard {
            FoldLedgerHeading("基础样式")
            LabGroup.entries.chunked(if (spec.isDualPane) 1 else 2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { group ->
                        FoldLedgerSecondaryButton(group.label, { onGroup(group) }, Modifier.weight(1f), height = 48.dp)
                    }
                }
            }
        }
    }
    FoldLedgerWorkArea(spec.isDualPane, Modifier.fillMaxSize(), foldStart = foldStart, foldEnd = foldEnd,
        leading = { LabScrollColumn { groups() } },
        trailing = {
            LabScrollColumn {
                FoldLedgerCard(surfaceColor = Ink.AccentYellowSoft) {
                    Text("设计验收", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink.InkPrimary)
                    FoldLedgerBody("R3 正式基座 · R2 方案归档")
                    val activity = LocalContext.current
                    FoldLedgerPrimaryButton("Motion Lab", { activity.startActivity(android.content.Intent(activity, MotionLabActivity::class.java)) }, height = 48.dp)
                    FoldLedgerSecondaryButton("比较统计环图", { onScene(LabScene.COMPOSITION) }, height = 48.dp)
                }
                if (!spec.isDualPane) groups()
                FoldLedgerCard {
                    FoldLedgerHeading("组合场景")
                    FlowActions(LabScene.entries.map { it.label to { onScene(it) } })
                }
                FoldLedgerSecondaryButton("设备与验收", onDevice, Modifier.fillMaxWidth(), height = 48.dp)
            }
        })
}

@Composable
internal fun LabScrollColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowActions(actions: List<Pair<String, () -> Unit>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        actions.forEach { (label, click) -> FoldLedgerSecondaryButton(label, click, height = 48.dp) }
    }
}

@Composable
private fun LabDevice(
    spec: AdaptiveLayoutSpec, evidence: String, posture: FoldingPosture, fold: FoldingFeature?, ime: ImeAdaptiveSpec,
    cutout: DisplayCutoutInfo, density: Float, font: Float, animation: Float,
    railLeft: Boolean, onRail: (Boolean) -> Unit, reduce: Boolean, onReduce: (Boolean) -> Unit,
    slow: Boolean, onSlow: (Boolean) -> Unit, showBounds: Boolean, onBounds: (Boolean) -> Unit,
    simulate: Int, onSimulate: (Int) -> Unit, decisions: Int, status: String, export: () -> Unit
) {
    LabScrollColumn {
        FoldLedgerCard {
            FoldLedgerHeading("窗口与输入")
            FoldLedgerBody(evidence)
            FoldLedgerBody("密度 $density · 字体 ${font}× · 系统动效 ${animation}×", secondary = true)
            FoldLedgerBody("输入 ${ime.inputMode.name} · IME ${ime.imeBottomDp} dp · 净高 ${ime.availableHeightDp} dp", secondary = true)
            FoldLedgerBody("姿态 $posture · 铰链 ${fold?.bounds?.toShortString() ?: "未报告"} · ${spec.navRailSide}", secondary = true)
            FoldLedgerBody("开孔 $cutout", secondary = true)
            FoldLedgerSelectionRow("导轨移至左侧", railLeft, onRail)
            FoldLedgerSelectionRow("减动效观察", reduce, onReduce)
            FoldLedgerSelectionRow("候选动效慢放 ×3", slow, onSlow)
            FoldLedgerSelectionRow("显示安全区边界", showBounds, onBounds)
            FlowActions(listOf("实际窗口", "模拟 P0", "模拟 P1", "模拟 P2").mapIndexed { index, label ->
                (if (simulate == index) "✓ $label" else label) to { onSimulate(index) }
            })
        }
        FoldLedgerCard {
            FoldLedgerHeading("设计决策")
            FoldLedgerBody("已保存 $decisions 份候选 · 待集中确认")
            FoldLedgerPrimaryButton("导出 JSON", export, height = 48.dp)
            if (status.isNotEmpty()) FoldLedgerBody(status, secondary = true)
        }
    }
}

internal fun Float.labValue(): String = String.format(Locale.ROOT, if (this < 3f) "%.3f" else "%.0f", this)
