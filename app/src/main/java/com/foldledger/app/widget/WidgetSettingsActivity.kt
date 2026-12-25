package com.foldledger.app.widget

import com.foldledger.app.core.data.BudgetPeriod
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import com.foldledger.app.ui.components.*
import kotlinx.coroutines.launch

class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val fallback = widgetShape(id) ?: return finish()
        val opts = AppWidgetManager.getInstance(this).getAppWidgetOptions(id)
        val width = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val shape = if (width > 0 && height > 0) shapeFor(width, height) else fallback
        setContent {
            var encoded by rememberSaveable { mutableStateOf(styles().getString(id.toString(), null)) }
            var saving by remember { mutableStateOf(false) }
            val style = Style.decode(encoded, fallback)
            val container = (application as FoldLedgerApplication).appContainer
            var page by rememberSaveable { mutableIntStateOf(0) }
            var slot by rememberSaveable { mutableIntStateOf(0) }
            var keySlot by rememberSaveable { mutableIntStateOf(0) }
            val slots = style.slots(shape)
            val settings by container.preferencesRepository.budget.collectAsState(null)
            val budget by produceState<BudgetPeriod?>(null, settings, style.hidden, style.first, style.second) {
                value = null
                if (!style.hidden && (style.first.needsBudget || style.second.needsBudget)) {
                    val zone = java.time.ZoneId.systemDefault()
                    settings?.observe(container.database, java.time.LocalDate.now(zone), zone)?.collect { value = it }
                }
            }
            val stats by produceState<Totals?>(null, style.period, settings?.firstDay) {
                value = null
                value = readTotals(container, style.period)
            }
            val other by produceState<Totals?>(null, style.period, style.period2, settings?.firstDay) {
                value = null
                if (style.period2 != style.period) value = readTotals(container, style.period2)
            }
            val portfolio by produceState<AssetPortfolioSnapshot?>(null) {
                value = runCatching { container.assetAccounts.snapshot() }.getOrNull()
            }
            val recommendation by produceState<FrequentBill?>(null, style.first, style.second) {
                value = if (style.first == Metric.REPEAT || style.second == Metric.REPEAT)
                    runCatching { frequentBill(container.database) }.getOrNull() else null
            }
            val count by produceState(0) {
                value = runCatching { container.database.pendingAutoRecordDao().pendingCount() }.getOrDefault(0)
            }
            FoldLedgerDesignTheme(darkTheme = isSystemInDarkTheme()) {
                Column(Modifier.fillMaxSize().background(FoldLedgerColors.CanvasBg).foldLedgerSafeDrawing(),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.widthIn(max = 580.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            FoldLedgerHeading("桌面小组件", Modifier.weight(1f))
                            FoldLedgerTextAction("取消", { finish() })
                        }
                        val pages = listOf("预览", "方案", "指标", "快捷键", "外观")
                        val tab = pages.getOrElse(page) { "预览" }
                        FoldLedgerSegmentedPill(pages, page.coerceAtMost(pages.lastIndex), { page = it }, Modifier.fillMaxWidth())
                        fun update(next: Style) { encoded = next.encode() }
                        val daily by container.dailyExpense.settings.collectAsState()
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val pinned = tab != "预览" && maxHeight >= (shape.height + 222).dp
                            @Composable fun Preview() {
                                WidgetGallery(id, shape, style, stats, recommendation, count,
                                    if (style.period2 == style.period) stats else other, portfolio, budget, tab == "预览")
                            }
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (pinned) Preview()
                                key(tab) {
                                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        if (!pinned) Preview()
                                        when (tab) {
                                            "预览" -> {
                                                FoldLedgerSegmentedPill(Palette.entries.map { it.label }, style.palette.ordinal,
                                                    { update(style.copy(palette = Palette.entries[it])) }, Modifier.fillMaxWidth())
                                                if (slots > 0) FoldLedgerSelectionRow("在桌面显示金额", !style.hidden,
                                                    { update(style.copy(hidden = !it)) })
                                            }
                                            "方案" -> {
                                                FoldLedgerBody("常用组合")
                                                val options = presets(style)
                                                ChoiceGrid(options.map { it.first }, options.indexOfFirst { it.second == style }, 2) {
                                                    update(options[it].second)
                                                }
                                                FoldLedgerTextAction("恢复默认", { update(Style.decode(null, fallback)) })
                                            }
                                            "快捷键" -> {
                                                FoldLedgerSelectionRow("显示快捷入口", style.showActions,
                                                    { update(style.copy(showActions = it)) })
                                                if (style.showActions) {
                                                    val vertical = shape in setOf(Shape.TALL, Shape.COLUMN, Shape.RAIL)
                                                    val labels = if (vertical) listOf("上方", "下方") else listOf("左侧", "右侧")
                                                    FoldLedgerSegmentedPill(listOf(labels[0] + " · " + style.primary.label,
                                                        labels[1] + " · " + style.secondary.label), keySlot,
                                                        { keySlot = it }, Modifier.fillMaxWidth())
                                                    val current = if (keySlot == 0) style.primary else style.secondary
                                                    ChoiceGrid(Quick.entries.map { it.label }, current.ordinal, 4) {
                                                        val next = Quick.entries[it]
                                                        val a = style.primary
                                                        val b = style.secondary
                                                        update(if (keySlot == 0) style.actions(next, if (next == b) a else b)
                                                            else style.actions(if (next == a) b else a, next))
                                                    }
                                                    FoldLedgerTextAction("交换位置", { update(style.actions(style.secondary, style.primary)) })
                                                    if (current == Quick.COMMON) FrequentHint()
                                                }
                                            }
                                            "指标" -> {
                                                if (slots == 0) FoldLedgerTextAction("切换为仅显示指标", {
                                                    update(style.copy(showActions = false))
                                                })
                                                if (slots == 2) {
                                                    val names = if (shape in setOf(Shape.COLUMN, Shape.SQUARE, Shape.RAIL)) listOf("上方", "下方") else listOf("左侧", "右侧")
                                                    FoldLedgerSegmentedPill(listOf(names[0] + " · " + style.first.label,
                                                        names[1] + " · " + style.second.label), slot, { slot = it }, Modifier.fillMaxWidth())
                                                }
                                                if (slots > 0) MetricControls(style, slot == 1 && slots == 2, portfolio, ::update)
                                            }
                                            else -> {
                                                FoldLedgerBody("配色")
                                                FoldLedgerSegmentedPill(Palette.entries.map { it.label }, style.palette.ordinal,
                                                    { update(style.copy(palette = Palette.entries[it])) }, Modifier.fillMaxWidth())
                                                FoldLedgerSelectionRow("提示待确认账单", style.showPending,
                                                    { update(style.copy(showPending = it)) })
                                                if (slots > 0) FoldLedgerSelectionRow("在桌面显示金额", !style.hidden,
                                                    { update(style.copy(hidden = !it)) })
                                                FoldLedgerTextAction("每日支出提醒 · " + (if (daily.enabled) daily.time.toString() else "未开启") + "  ›", {
                                                    startActivity(Intent(this@WidgetSettingsActivity, com.foldledger.app.MainActivity::class.java)
                                                        .setAction(REMINDER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                                                })
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                }
                            }
                        }
                        FoldLedgerPrimaryButton("保存", {
                            if (!saving && widgetShape(id) != null) {
                                saving = true
                                styles().edit().putString(id.toString(), style.encode()).apply()
                                lifecycleScope.launch {
                                    WidgetUpdates.update(application as FoldLedgerApplication)
                                    setResult(RESULT_OK, result)
                                    finish()
                                }
                            }
                        }, Modifier.fillMaxWidth(), enabled = !saving)
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetGallery(
    id: Int, current: Shape, style: Style, stats: Totals?, recommendation: FrequentBill?, count: Int,
    second: Totals?, portfolio: AssetPortfolioSnapshot?, budget: BudgetPeriod?, all: Boolean
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(FoldLedgerColors.SubtleDivider, FoldLedgerWorkspaceTokens.SettingsShape)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        // Measure at the launcher's logical size, then scale all four previews together.
        val ratio = (maxWidth / Shape.PANEL.width.dp).coerceIn(.01f, 1f)
        @Composable
        fun Sample(shape: Shape, label: String, modifier: Modifier = Modifier) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(shape.width.dp * ratio, shape.height.dp * ratio),
                    contentAlignment = Alignment.Center) {
                    AndroidView(
                        factory = { FrameLayout(it).apply {
                            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        } },
                        modifier = Modifier.requiredSize(shape.width.dp, shape.height.dp).scale(ratio),
                        update = { frame ->
                            val views = render(frame.context, id, shape, style, stats, recommendation, count, preview = true,
                                secondTotals = second, portfolio = portfolio, budget = budget)
                            frame.removeAllViews()
                            frame.addView(views.apply(frame.context, frame))
                        }
                    )
                }
                if (all) FoldLedgerBody(if (current == shape) "$label · 当前" else label, secondary = current != shape)
            }
        }
        if (!all) Sample(current, "") else Column(Modifier.width(Shape.PANEL.width.dp * ratio), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Sample(Shape.SHORT, "2×1", Modifier.weight(1f))
                Sample(Shape.SQUARE, "2×2", Modifier.weight(1f))
            }
            Sample(Shape.WIDE, "4×1")
            Sample(Shape.PANEL, "4×2")
            // Keep the actual portrait layout visible when a launcher has resized the widget.
            when (current) {
                Shape.TALL -> Sample(current, "1×2")
                Shape.RAIL -> Sample(current, "1×4")
                Shape.COLUMN -> Sample(current, "2×4")
                else -> Unit
            }
        }
    }
}

@Composable
private fun FrequentHint() = FoldLedgerBody("近 60 天至少 3 天重复的手记账单，点按后可修改。", secondary = true)

@Composable
private fun ChoiceGrid(labels: List<String>, index: Int, columns: Int, choose: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.indices.chunked(columns).forEach { group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in group) {
                    val active = i == index
                    FoldLedgerTextAction(labels[i], { choose(i) },
                        Modifier.weight(1f).semantics { selected = active }.background(
                            if (active) FoldLedgerColors.AccentYellow else FoldLedgerColors.PillSurface,
                            FoldLedgerWorkspaceTokens.ChoiceShape),
                        contentColor = if (active) FoldLedgerColors.OnAccentYellow else FoldLedgerColors.InkPrimary,
                        horizontalPadding = 3.dp)
                }
                repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MetricControls(style: Style, second: Boolean, portfolio: AssetPortfolioSnapshot?, update: (Style) -> Unit) {
    val metric = if (second) style.second else style.first
    val period = if (second) style.period2 else style.period
    val account = if (second) style.account2 else style.account
    if (metric.periodBased) {
        FoldLedgerSegmentedPill(Period.entries.map { it.label }, period.ordinal, {
            update(if (second) style.copy(period2 = Period.entries[it]) else style.copy(period = Period.entries[it]))
        }, Modifier.fillMaxWidth())
    }
    if (metric == Metric.ACCOUNT) {
        val accounts = portfolio?.accounts.orEmpty()
        if (accounts.isEmpty()) FoldLedgerBody("暂无可选账户", secondary = true)
        else ChoiceGrid(accounts.map { it.account.name }, accounts.indexOfFirst { it.account.id == account }, 2) {
            val id = accounts[it].account.id
            update(if (second) style.copy(account2 = id) else style.copy(account = id))
        }
    }
    if (metric.needsAssets && portfolio?.prefs?.hidden == true) {
        FoldLedgerBody("资产账户已隐藏金额", secondary = true)
    } else if (!metric.publicCount) {
        FoldLedgerSelectionRow("在桌面显示金额", !style.hidden, { update(style.copy(hidden = !it)) })
    }
    if (metric == Metric.REPEAT) FrequentHint()
    for ((name, group) in listOf(
        "收支 · 全部账本" to Metric.entries.filter { it.periodBased },
        "支出预算" to Metric.entries.filter { it.needsBudget },
        "资产" to Metric.entries.filter { it.needsAssets },
        "记账" to listOf(Metric.REPEAT, Metric.PENDING)
    )) {
        FoldLedgerBody(name, secondary = true)
        ChoiceGrid(group.map { it.label }, group.indexOf(metric), 3) {
            val next = group[it]
            val id = account ?: portfolio?.accounts?.firstOrNull()?.account?.id
            update(if (second) style.copy(second = next, account2 = if (next == Metric.ACCOUNT) id else null)
                else style.copy(first = next, account = if (next == Metric.ACCOUNT) id else null))
        }
    }
}

internal fun presets(base: Style): List<Pair<String, Style>> {
    fun preset(first: Metric, second: Metric, left: Quick, right: Quick,
        period: Period = Period.DAY, period2: Period = period) =
        base.actions(left, right).copy(first = first, second = second, period = period, period2 = period2,
            account = null, account2 = null)
    return listOf(
        "日常收支" to preset(Metric.SPEND, Metric.EARN, Quick.OUT, Quick.IN),
        "支出预算" to base.copy(first = Metric.BUDGET_LEFT, second = Metric.BUDGET_DAILY,
            account = null, account2 = null, showActions = false),
        "今日与本月" to preset(Metric.SPEND, Metric.NET, Quick.DAILY, Quick.OUT, Period.DAY, Period.MONTH),
        "高频记账" to preset(Metric.REPEAT, Metric.COUNT, Quick.COMMON, Quick.OUT),
        "账单核对" to preset(Metric.PENDING, Metric.COUNT, Quick.QUEUE, Quick.SEARCH),
        "资产与负债" to preset(Metric.WORTH, Metric.DEBT, Quick.ASSETS, Quick.TRANSFER),
        "每月结余" to preset(Metric.NET, Metric.RATE, Quick.IN, Quick.STATS, Period.MONTH),
        "消费习惯" to preset(Metric.DAILY, Metric.AVERAGE, Quick.CALENDAR, Quick.STATS, Period.MONTH),
        "固定开销" to preset(Metric.SPEND, Metric.OUT_COUNT, Quick.SUBS, Quick.SCHEDULE, Period.MONTH)
    )
}
