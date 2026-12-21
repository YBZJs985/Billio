package com.foldledger.app.ui.insights

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.foldledger.app.ui.calendar.bookingDates
import com.foldledger.app.ui.calendar.summarizeDays
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.R
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.AnnualReport
import com.foldledger.app.core.data.AnnualReportRepository
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.data.annual.AnnualSampleTier
import com.foldledger.app.core.data.priceChangePercent
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.BillioEditorialMoney
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionKind
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
internal fun AnnualReportWorkspace(
    repository: AnnualReportRepository,
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    onBack: () -> Unit,
    onBills: (StatsDetailScope) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var year by rememberSaveable { mutableStateOf(today.year) }
    val dates = bookingDates()
    val years = remember(dates) { dates.map { it.year }.distinct() }
    androidx.compose.runtime.LaunchedEffect(years) {
        if (years.isNotEmpty() && year !in years) year = years.first()
    }
    val habit = remember(dates, year, today) { summarizeDays(dates.filter { it.year == year }, today) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var showYears by rememberSaveable { mutableStateOf(false) }
    var showStudio by rememberSaveable { mutableStateOf(false) }
    var activeReasonTag by remember { mutableStateOf<AnnualPersonaTag?>(null) }

    val flow = remember(year, today, zone) { repository.observe(year, today, zone) }
    val loaded by flow.collectAsStateWithLifecycle(null)
    val report = loaded?.takeIf { it.year == year }

    if (showStudio && report != null && report.hasData) {
        AnnualPosterStudioWorkspace(
            report = report,
            spec = spec,
            clearance = clearance,
            onBack = { showStudio = false }
        )
        return
    }

    InsightWorkspace(
        spec = spec,
        clearance = clearance,
        title = "年度消费报告",
        onBack = onBack,
        headerAction = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.semantics { contentDescription = "报告年份" }
                    .clickable(enabled = years.isNotEmpty()) { showYears = true }
                    .padding(horizontal = 8.dp, vertical = 10.dp).pointerInput(years, year) {
                    var dx = 0f
                    detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                        if (kotlin.math.abs(dx) >= 24.dp.toPx()) {
                            years.getOrNull(years.indexOf(year) + if (dx > 0) 1 else -1)?.let { year = it }
                        }
                    }) { change, amount -> change.consume(); dx += amount }
                }
            ) {
                Text(if (years.isEmpty()) "暂无年份" else "${year}年", fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)
                androidx.compose.material3.Icon(com.foldledger.app.ui.designpreview.previewIcon(
                    com.foldledger.app.ui.designpreview.PreviewIconKey.CHEVRON_DOWN), null,
                    Modifier.size(14.dp), tint = FoldLedgerColors.InkSecondary)
            }
        },
        overview = {
            item("cover") {
                when {
                    report == null -> FoldLedgerBody("正在读取报告", secondary = true)
                    !report.hasData -> InsightEmpty("这一年暂无记录，可切换年份")
                    else -> AnnualHeroCoverCard(
                        report = report,
                        isCurrentYear = year == today.year,
                        onOpenPosterStudio = { showStudio = true }
                    )
                }
            }
            if (report != null && report.hasData) item("habit") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    SectionTitle("打卡 ${habit.days.size} 天    最长连续 ${habit.longest} 天")
                    androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
                    FoldLedgerBody("想换张海报？把提示词发给 AI，画出你的消费画像。", secondary = true)
                    Row(Modifier.clickable {
                        val prompt = annualImagePrompt(report.semantic, habit.days.size, habit.longest)
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("年度账单", prompt))
                        android.widget.Toast.makeText(context, "提示词已复制", android.widget.Toast.LENGTH_SHORT).show()
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val ink = FoldLedgerColors.InkPrimary
                        androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
                            val radius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                            drawRoundRect(ink, androidx.compose.ui.geometry.Offset(1.dp.toPx(), 1.dp.toPx()),
                                androidx.compose.ui.geometry.Size(10.dp.toPx(), 12.dp.toPx()), radius, style = stroke)
                            val origin = androidx.compose.ui.geometry.Offset(6.dp.toPx(), 5.dp.toPx())
                            val page = androidx.compose.ui.geometry.Size(10.dp.toPx(), 12.dp.toPx())
                            drawRoundRect(FoldLedgerColors.SheetSurface, origin, page, radius)
                            drawRoundRect(ink, origin, page, radius, style = stroke)
                        }
                        Text("复制 AI 制图提示词", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }
            if (report != null && report.tags.eligibleTags.isNotEmpty()) {
                item("persona-tags") {
                    AnnualPersonaTagsCard(
                        tags = report.tags.eligibleTags,
                        quote = report.semantic.editorialQuote,
                        onTagClick = { activeReasonTag = it }
                    )
                }
            }
            if (report != null && report.history.visibleBills > 0) {
                item("report-months") {
                    AnnualCashflowCard(report = report, onBills = onBills)
                }
                val categories = report.ledger.rankings[TransactionType.EXPENSE].orEmpty().take(5)
                if (categories.isNotEmpty()) {
                    item("report-categories") {
                        val topAmount = categories.first().amountMinor.coerceAtLeast(1L).toFloat()
                        FoldLedgerCard {
                            SectionTitle("支出流向  ·  ${report.semantic.concentrationKind.label}")
                            categories.forEach { category ->
                                InsightRow(
                                    title = category.name,
                                    value = MoneyFormatter.formatDisplay(category.amountMinor),
                                    onClick = {
                                        onBills(
                                            StatsDetailScope(
                                                category.name,
                                                report.ledger.range.start,
                                                report.ledger.range.end,
                                                TransactionType.EXPENSE,
                                                category.primaryCategoryId
                                            )
                                        )
                                    },
                                    icon = category.iconKey
                                )
                                val frac = (category.amountMinor.toFloat() / topAmount).coerceIn(0.04f, 1f)
                                FoldLedgerVisualBar(
                                    segments = listOf(
                                        frac to FoldLedgerColors.AccentYellow,
                                        (1f - frac).coerceAtLeast(0f) to FoldLedgerColors.SoftRecessedBg
                                    ),
                                    height = 5.dp,
                                    animationKey = category.primaryCategoryId
                                )
                            }
                        }
                    }
                }
            }
        },
        details = {
            report?.takeIf { it.hasData }?.let {
                annualChapters(
                    report = it,
                    portraitGrid = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
                )
            }
        }
    )

    FoldLedgerRetainedOverlay(Unit.takeIf { showYears }) { _, open ->
        FoldLedgerBottomSheet(
            title = "选择报告年份",
            onDismiss = { showYears = false },
            size = OverlaySize.FORM,
            scrollBody = false,
            open = open
        ) {
            if (years.isEmpty()) FoldLedgerBody("暂无账单", secondary = true)
            LazyColumn(Modifier.fillMaxWidth(), state = rememberLazyListState(years.indexOf(year).coerceAtLeast(0))) {
                items(years, key = { it }) { choice ->
                    FoldLedgerSelectionRow(
                        "$choice 年",
                        choice == year,
                        { year = choice; showYears = false },
                        kind = FoldLedgerSelectionKind.Radio
                    )
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(activeReasonTag) { tag, open ->
        AnnualTagReasonSheet(tag = tag, open = open, onDismiss = { activeReasonTag = null })
    }
}

@Composable
private fun AnnualHeroCoverCard(
    report: AnnualReport,
    isCurrentYear: Boolean,
    onOpenPosterStudio: () -> Unit
) {
    val coverInk = FoldLedgerColors.AnnualCoverPrimaryInk
    val coverSecondary = FoldLedgerColors.AnnualCoverSecondaryInk
    val yellow = FoldLedgerColors.AccentYellow

    FoldLedgerCard(
        modifier = Modifier
            .testTag("annual_hero_cover_card")
            .then(
                if (FoldLedgerColors.isDark) {
                    Modifier.border(
                        FoldLedgerWorkspaceTokens.DividerThickness,
                        FoldLedgerColors.AnnualCoverBorder,
                        MaterialTheme.shapes.large
                    )
                } else Modifier
            ),
        surfaceColor = FoldLedgerColors.AnnualCoverBg
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = report.year.toString(),
                    style = MaterialTheme.typography.displayLarge,
                    color = yellow,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = report.semantic.personaHeadline,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = coverInk
                )
            }
            Image(painterResource(R.drawable.ic_app_logo), contentDescription = null, modifier = Modifier.size(84.dp))
        }
        val dateText = if (isCurrentYear) {
            "截至 ${report.through.monthValue} 月 ${report.through.dayOfMonth} 日"
        } else {
            "全年"
        }
        Text(
            text = "$dateText   /   ${report.history.visibleBills} 笔账单   /   活跃 ${report.semantic.activeDays} 天",
            color = coverSecondary,
            fontSize = 13.sp
        )
        if (report.history.visibleBills > 0) {
            Text("年度净消费", color = yellow, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            BillioEditorialMoney(
                amountMinor = report.ledger.totals.expense,
                color = coverInk,
                decimalColor = coverSecondary,
                integerSize = 36.sp,
                decimalSize = 20.sp,
                symbolSize = 21.sp
            )
            MonthlyTrend(report.ledger.points)
        }
        FoldLedgerPrimaryButton(
            text = "定制年度报告海报",
            onClick = onOpenPosterStudio,
            modifier = Modifier.fillMaxWidth().testTag("open_annual_poster_studio")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnualPersonaTagsCard(
    tags: List<AnnualPersonaTag>,
    quote: String,
    onTagClick: (AnnualPersonaTag) -> Unit
) {
    var index by remember(tags) { mutableStateOf(0) }
    FoldLedgerCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("年度消费画像")
            if (tags.size > 1) FoldLedgerSecondaryButton("换一个", { index = (index + 1) % tags.size })
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tags.getOrNull(index)?.let { tag ->
                val src = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.medium)
                        .background(FoldLedgerColors.WarmSoftSurface)
                        .border(
                            FoldLedgerWorkspaceTokens.DividerThickness,
                            FoldLedgerColors.WarmLine,
                            MaterialTheme.shapes.medium
                        )
                        .foldInteractionLayer(src)
                        .clickable(src, indication = null, role = Role.Button) { onTagClick(tag) }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    CategoryIconView(
                        iconKey = tag.iconKey.removePrefix("brand:"),
                        slot = CategoryIconSlot.SUB_CATEGORY,
                        categoryLabel = tag.title,
                        iconSizeOverride = 22.dp
                    )
                    Text(
                        text = tag.title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FoldLedgerColors.InkPrimary
                    )
                }
            }
        }
        HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.SubtleDivider)
        Text(
            text = "“$quote”",
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = FoldLedgerColors.InkSecondary
        )
    }
}

@Composable
private fun AnnualCashflowCard(report: AnnualReport, onBills: (StatsDetailScope) -> Unit) {
    FoldLedgerCard {
        SectionTitle("01   /   年度收支")
        FoldLedgerVisualBar(
            segments = listOf(
                report.ledger.totals.income.toFloat() to FoldLedgerColors.IncomeGreen,
                report.history.grossCashExpense.toFloat() to FoldLedgerColors.InkPrimary
            ),
            height = 7.dp,
            animationKey = report.year
        )
        HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.WarmLine)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(FoldLedgerColors.IncomeGreen))
                    Text("收入", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                }
                Text(
                    text = MoneyFormatter.formatDisplay(report.ledger.totals.income),
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.WarmInk, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(FoldLedgerColors.WarmInk))
                    Text("实付", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                }
                Text(
                    text = MoneyFormatter.formatDisplay(report.history.grossCashExpense),
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.WarmInk, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (report.history.cashRefunds > 0L) {
            AmountLine("累计退款冲抵", report.history.cashRefunds)
        }
        report.semantic.yoyShift?.let { yoy ->
            val sign = if (yoy.deltaPercent >= 0) "+${yoy.deltaPercent}%" else "${yoy.deltaPercent}%"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FoldLedgerBody("较 ${yoy.previousYear} 年净消费变化", secondary = true)
                FoldLedgerStatusPill(
                    text = sign,
                    tint = if (yoy.deltaPercent > 0) FoldLedgerTint.CORAL else FoldLedgerTint.GREEN
                )
            }
        }
        FoldLedgerSecondaryButton(
            text = "查看年度账单",
            onClick = { onBills(StatsDetailScope("${report.year} 年账单", report.ledger.range.start, report.ledger.range.end)) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MonthlyTrend(points: List<ReportPoint>) {
    val max = points.maxOfOrNull { maxOf(it.income, it.expense) }?.coerceAtLeast(1L) ?: 1L
    val chartLabel = points.joinToString("，") {
        "${it.start.monthValue}月，净消费 ${MoneyFormatter.formatDisplay(it.expense)}，收入 ${MoneyFormatter.formatDisplay(it.income)}"
    }
    val secondaryInk = FoldLedgerColors.AnnualCoverSecondaryInk
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).background(FoldLedgerColors.AccentYellow, CircleShape))
        Text("净消费", color = FoldLedgerColors.AnnualCoverPrimaryInk, style = MaterialTheme.typography.labelMedium)
        Box(Modifier.size(8.dp).background(secondaryInk, CircleShape))
        Text("正常收入", color = secondaryInk, style = MaterialTheme.typography.labelMedium)
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = chartLabel },
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        points.forEach { point ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.height(62.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        Modifier
                            .width(6.dp)
                            .height((60 * (point.expense.toDouble() / max)).coerceIn(0.0, 60.0).dp)
                            .background(FoldLedgerColors.AccentYellow, CircleShape)
                    )
                    Box(
                        Modifier
                            .width(6.dp)
                            .height((60 * (point.income.toDouble() / max)).coerceIn(0.0, 60.0).dp)
                            .background(secondaryInk, CircleShape)
                    )
                }
                Text(
                    text = point.start.monthValue.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryInk
                )
            }
        }
    }
}

private fun LazyListScope.annualChapters(report: AnnualReport, portraitGrid: Boolean) {
    if (report.semantic.sampleTier == AnnualSampleTier.SUFFICIENT) {
        item("report-semantic-rhythm") {
            AnnualSemanticRhythmChapter(report)
        }
    }
    if (portraitGrid) {
        item("report-costs-grid") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                AnnualLifeChapter(report, Modifier.weight(1f))
                AnnualRecurringChapter(report, Modifier.weight(1f))
            }
        }
    } else {
        item("report-life") { AnnualLifeChapter(report) }
        item("report-recurring") { AnnualRecurringChapter(report) }
    }
}

@Composable
private fun AnnualSemanticRhythmChapter(report: AnnualReport) {
    val s = report.semantic
    FoldLedgerCard {
        SectionTitle("02   /   消费节奏与画像维度")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerMetricTile(
                label = "零消费留白",
                value = "${s.quietDays} 天",
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.IncomeGreen
            )
            FoldLedgerMetricTile(
                label = "日常小额占比 (≤¥35)",
                value = "${(s.microTxCountRatio * 100).roundToInt()}%",
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.AccentYellow
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerMetricTile(
                label = "活跃时段倾向",
                value = s.dominantTimeSlot?.label ?: "全天均衡",
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.TintBlueInk
            )
            FoldLedgerMetricTile(
                label = "前3大单权重",
                value = "${(s.top3TxShare * 100).roundToInt()}%",
                modifier = Modifier.weight(1f),
                dotColor = FoldLedgerColors.TintVioletInk
            )
        }
        if (s.frequentItems.isNotEmpty()) {
            HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.SubtleDivider)
            Text("年度高频消费项目", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkSecondary)
            s.frequentItems.take(3).forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CategoryIconView(item.iconKey, CategoryIconSlot.SUB_CATEGORY, iconSizeOverride = 28.dp)
                    Text(item.title, Modifier.weight(1f), color = FoldLedgerColors.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${item.count} 次 · ${MoneyFormatter.formatDisplay(item.totalMinor)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FoldLedgerColors.InkSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AnnualLifeChapter(report: AnnualReport, modifier: Modifier = Modifier) {
    val cardInk = FoldLedgerColors.AnnualYellowCardInk
    val cardSec = FoldLedgerColors.AnnualYellowCardSecondary
    val accent = FoldLedgerColors.AnnualYellowCardAccent
    val tileBg = FoldLedgerColors.AnnualYellowCardTileBg

    FoldLedgerCard(
        modifier = modifier.then(
            if (FoldLedgerColors.isDark) {
                Modifier.border(
                    FoldLedgerWorkspaceTokens.DividerThickness,
                    FoldLedgerColors.TintAmberBorder,
                    MaterialTheme.shapes.large
                )
            } else Modifier
        ),
        surfaceColor = FoldLedgerColors.AnnualYellowCardBg
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("03   /   日常开销", style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
                if (report.costs.txCount > 0) {
                    Text(
                        text = MoneyFormatter.formatDisplay(report.costs.actualDailyMinor),
                        style = MaterialTheme.typography.headlineLarge,
                        color = cardInk,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "日均 · ${report.costs.periodDays}天 ${report.costs.txCount}笔",
                        fontSize = 13.sp,
                        color = cardSec
                    )
                } else {
                    Text("暂无样本", fontSize = 13.sp, color = cardSec)
                }
            }
            CategoryIconView("coffee", CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 72.dp)
        }
        val work = report.workMinutes
        if (work != null && report.history.visibleBills > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (report.costs.txCount > 0) {
                    AnnualThemedTile("生活成本", MoneyFormatter.formatDisplay(report.costs.actualTotalMinor), tileBg, cardSec, cardInk, Modifier.weight(1f))
                }
                AnnualThemedTile("折合工时", workTimeLabel(work), tileBg, cardSec, cardInk, Modifier.weight(1f))
            }
        } else if (report.costs.txCount > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("生活成本合计", fontSize = 13.sp, color = cardSec)
                Text(MoneyFormatter.formatDisplay(report.costs.actualTotalMinor), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = cardInk)
            }
        }
    }
}

@Composable
private fun AnnualThemedTile(
    label: String,
    value: String,
    bg: androidx.compose.ui.graphics.Color,
    labelColor: androidx.compose.ui.graphics.Color,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, fontSize = 11.5.sp, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AnnualRecurringChapter(report: AnnualReport, modifier: Modifier = Modifier) {
    FoldLedgerCard(modifier) {
        SectionTitle("04   /   长期持有与订阅")
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CategoryIconView("shopping", CategoryIconSlot.PRIMARY_GRID, iconSizeOverride = 52.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${report.items.sampledItems} 件物品", style = MaterialTheme.typography.headlineSmall, color = FoldLedgerColors.InkPrimary)
                if (report.items.sampledItems > 0) {
                    FoldLedgerStatusPill("新增 ${report.items.acquisitions} · 退役 ${report.items.dispositions}", FoldLedgerTint.SLATE)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (report.history.subscriptions.isNotEmpty()) {
                FoldLedgerMetricTile(
                    label = "订阅 (${report.history.subscriptions.size}期)",
                    value = MoneyFormatter.formatDisplay(report.paidSubscriptionMinor),
                    modifier = Modifier.weight(1f),
                    dotColor = FoldLedgerColors.TintVioletInk
                )
            }
            report.items.linkedExpenses?.let {
                FoldLedgerMetricTile("物品支出", unitPriceLabel(it), Modifier.weight(1f), dotColor = FoldLedgerColors.AccentYellow)
            }
        }
        report.items.recovered?.let {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FoldLedgerBody("二手回血", secondary = true)
                FoldLedgerBody(unitPriceLabel(it))
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = FoldLedgerColors.InkPrimary)
}

@Composable
private fun AmountLine(label: String, amountMinor: Long) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) { FoldLedgerBody(label, secondary = true) }
        FoldLedgerBody(MoneyFormatter.formatDisplay(amountMinor))
    }
}

private val posterCategories = setOf("餐饮", "饮品", "交通", "购物", "日用", "居住", "娱乐", "医疗", "学习", "其他",
    "外卖", "旅行", "旅游", "运动", "数码", "宠物", "服饰", "通讯", "订阅", "美食", "出行", "住房", "教育", "生活")

internal fun annualImagePrompt(profile: com.foldledger.app.core.data.annual.AnnualSemanticProfile,
    days: Int, longest: Int): String = with(profile) {
    val interests = listOf("咖啡茶饮" to coffeeTeaCount, "居家采买" to homeGroceryCount,
        "餐饮" to diningTotalCount, "数码科技" to techAffinity.txCount, "宠物" to petAffinity.txCount,
        "旅行" to travelCount, "通勤" to commuteCount, "兴趣爱好" to hobbyAffinity.txCount,
        "数字订阅" to subscriptionPaidCount).filter { it.second > 0 }.sortedByDescending { it.second }
        .take(8).joinToString("、") { "${it.first} ${it.second} 笔" }
    buildString {
        appendLine("请直接生成一张 9:16 竖版中文海报《${year} 年度账单》。")
        appendLine("我打卡了 ${days} 天，最长连续 ${longest} 天，全年记录消费 ${expenseTxCount} 笔。")
        fun percent(portion: Float) = "${(portion * 1000).roundToInt() / 10.0}%"
        if (expenseTxCount > 0) {
            appendLine("有消费记录的日子共 ${activeDays} 天，覆盖 ${distinctPrimaryCategories} 类。")
            val categories = topByAmount.take(8).mapIndexed { index, category ->
                val name = category.name.takeIf { it in posterCategories } ?: "类别${index + 1}"
                "$name ${category.txCount} 笔（笔数占比 ${percent(category.countShare)}，消费占比 ${percent(category.amountShare)}）"
            }.joinToString("；")
            if (categories.isNotEmpty()) appendLine("按全年净消费占比排序：$categories。")
            if (monthlyCounts.sum() == expenseTxCount) {
                appendLine("各月记录笔数：" + monthlyCounts.mapIndexedNotNull { i, count ->
                    if (count > 0) "${i + 1}月 $count 笔" else null
                }.joinToString("、") + "。")
                appendLine("周一至周五 ${expenseTxCount - weekendCount} 笔，周末 ${weekendCount} 笔。")
            }
            if (timedTxCount > 0 && slotCounts.isNotEmpty()) {
                appendLine("有明确时间的 ${timedTxCount} 笔中：" + slotCounts.filterValues { it > 0 }.toList()
                    .sortedByDescending { it.second }.joinToString("、") { (slot, count) ->
                        "${slot.rangeLabel} 有 $count 笔（${percent(count.toFloat() / timedTxCount)}）"
                    } + "。")
                dominantTimeSlot?.let { appendLine("最常消费的时段是${it.rangeLabel}。") }
            }
        }
        if (interests.isNotEmpty()) appendLine("兴趣线索（可能重叠，不相加）：$interests。")
        if (frequentBrands.isNotEmpty()) appendLine("记录中常见的品牌或平台关键词：" +
            frequentBrands.joinToString("、") { (brand, count) -> "$brand ${count} 次" } + "。次数指账单记录，不推断具体商品。")
        if (subscriptionPaidCount > 0) appendLine("涉及 ${distinctSubscriptionCount} 项付费订阅。")
        if (trackedLifecycleItems > 0) appendLine("追踪物品 ${trackedLifecycleItems} 件。")
        appendLine("从素材中挑 4 到 6 个有辨识度的事实，优先展示高频品牌、消费偏好和时间习惯。素材不足就少放，区分笔数占比和消费占比。")
        appendLine("根据这些习惯提炼消费取向，原创一个生动、友善的中文消费画像词作为大标题。数据少时围绕记账习惯创作。")
        append("用兴趣相关的手绘物件组成主视觉，搭配醒目的打卡数字和简短注解。留足边距，中文清晰。不要展示金额、虚构交易或输出说明。")
    }
}
