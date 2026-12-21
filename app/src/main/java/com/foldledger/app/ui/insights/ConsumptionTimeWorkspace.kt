package com.foldledger.app.ui.insights

import com.foldledger.app.ui.components.BillioFormFieldRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.BillioEditorialMetaRow
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.designpreview.PreviewIconKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.designsystem.FLTimeVisual
import com.foldledger.app.ui.components.FLFormRow
import com.foldledger.app.ui.components.FoldLedgerHeading
import com.foldledger.app.core.data.ConsumptionTimeRepository
import com.foldledger.app.core.data.minutesFor
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.PrimaryCategoryRankItem
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerDatePicker
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerSelectField
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalBillTimeAction = staticCompositionLocalOf<((Long) -> Unit)?> { null }

@Composable
internal fun ConsumptionTimeWorkspace(repository: ConsumptionTimeRepository, spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance, onBack: () -> Unit, onBills: (StatsDetailScope) -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var yearMode by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(day)
    val range = if (yearMode) ReportRange.year(selected.year) else ReportRange.month(YearMonth.from(selected))
    val loadedProfile by remember(repository) {
        repository.profile.map { Result.success(it) }
    }.collectAsStateWithLifecycle(null)
    val profile = loadedProfile?.getOrNull()
    val report by remember(range, today, zone) { repository.report(range, today, zone) }.collectAsStateWithLifecycle(null)
    val matching = report?.takeIf { it.range == range }
    // 切换月度/年度时保留上一帧有效报表直至新数据就绪，彻底消除中间空盒闪白和列表销毁重绘
    var cachedReport by remember { mutableStateOf(matching) }
    androidx.compose.runtime.LaunchedEffect(matching) {
        if (matching != null) cachedReport = matching
    }
    val shownReport = matching ?: cachedReport
    var profileOpen by rememberSaveable { mutableStateOf(false) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var selectedCategory by rememberSaveable(range.start.toString(), yearMode) { mutableStateOf<Long?>(null) }
    val ranking = shownReport?.rankings?.get(TransactionType.EXPENSE).orEmpty()
    val exactProfile = profile

    val overview: LazyListScope.() -> Unit = {
        item("summary") {
            Column(Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                if (loadedProfile == null || shownReport == null) {
                    Box(Modifier.fillMaxWidth().height(164.dp))
                } else if (exactProfile != null && ranking.isNotEmpty()) {
                    val minutes = exactProfile.minutesFor(shownReport.totals.expense)
                    WorkScale(minutes, exactProfile, yearMode, MoneyFormatter.formatDisplay(shownReport.totals.expense))
                } else if (exactProfile != null) InsightEmpty("本周期暂无消费记录")
                if (loadedProfile != null) {
                    FoldLedgerBody("按你的时薪，算出赚回这些钱要工作多久。", secondary = true)
                    FoldLedgerSecondaryButton(exactProfile?.let {
                        val hours = it.dailyMinutes.toBigDecimal().divide(60.toBigDecimal(), 2, java.math.RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString()
                        "${it.workDays}天/月 · ${hours}h/天"
                    } ?: "设置收入与工时", { profileOpen = true })
                }
            }
        }
        item("calendar") {
            FoldLedgerCard {
                FoldLedgerSegmentedPill(listOf("月度", "年度"), if (yearMode) 1 else 0, { yearMode = it == 1 }, Modifier.fillMaxWidth(), liquid = true)
                val period = if (yearMode) "${selected.year}年" else "${selected.year}年${selected.monthValue}月"
                FoldLedgerSelectField("消费周期", period, { pickerOpen = true }, Modifier.fillMaxWidth(), stacked = false)
            }
        }
    }
    val details: LazyListScope.() -> Unit = {
        if (exactProfile != null && ranking.isNotEmpty()) {
            val peakAmount = ranking.maxOfOrNull { it.amountMinor }?.coerceAtLeast(1L) ?: 1L
            item("group-title") { FoldLedgerHeading("分类用时", Modifier.padding(horizontal = 12.dp)) }
            if (!spec.isDualPane && spec.windowWidthDp >= 600) {
                items(ranking.chunked(2), key = { it.first().primaryCategoryId }) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                        pair.forEach { category -> TimeCategoryCard(category, exactProfile, peakAmount, { selectedCategory = it }, Modifier.weight(1f), stacked = true) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else items(ranking, key = { it.primaryCategoryId }) { category -> TimeCategoryCard(category, exactProfile, peakAmount, { selectedCategory = it }) }
        }
    }
    InsightWorkspace(spec, clearance, "消费时间", onBack, overview = overview, details = details)
    FoldLedgerRetainedOverlay(Unit.takeIf { pickerOpen }) { _, open ->
        FoldLedgerDatePicker(if (yearMode) "选择年度中的日期" else "选择月份中的日期", selected, onPick = {
            day = it.toEpochDay(); pickerOpen = false
        }, onDismiss = { pickerOpen = false }, open = open)
    }
    FoldLedgerRetainedOverlay(Unit.takeIf { profileOpen }) { _, open ->
        TimeProfileSheet(profile, open, onDismiss = { profileOpen = false }, persist = repository::save)
    }
    val category = ranking.firstOrNull { it.primaryCategoryId == selectedCategory }
    FoldLedgerRetainedOverlay(category) { selectedRank, open ->
        FoldLedgerBottomSheet(selectedRank.name, onDismiss = { selectedCategory = null }, open = open, size = OverlaySize.WORKSPACE) {
            if (exactProfile != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(FoldLedgerWorkspaceTokens.TileShape)
                        .background(FoldLedgerColors.TintBlueSoft)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FoldLedgerIconBadge(PreviewIconKey.CLOCK, FoldLedgerTint.BLUE, size = 38.dp, iconSize = 19.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = workTimeLabel(exactProfile.minutesFor(selectedRank.amountMinor)),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = RedesignTokens.InkPrimary
                        )
                        Text(
                            text = "净消费 ${MoneyFormatter.formatDisplay(selectedRank.amountMinor)}",
                            fontSize = 12.sp,
                            color = RedesignTokens.InkSecondary
                        )
                    }
                }
                if (selectedRank.subItems.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        selectedRank.subItems.forEachIndexed { idx, item ->
                            FoldLedgerDetailRow(
                                title = item.name,
                                value = workTimeLabel(exactProfile.minutesFor(item.amountMinor)),
                                subtitle = MoneyFormatter.formatDisplay(item.amountMinor),
                                iconKey = PreviewIconKey.CLOCK,
                                tint = FoldLedgerTint.BLUE,
                                onClick = {
                                    selectedCategory = null
                                    onBills(StatsDetailScope(item.name, range.start, range.end, TransactionType.EXPENSE,
                                        selectedRank.primaryCategoryId, item.subCategoryId, directOnly = item.subCategoryId == null))
                                }
                            )
                            if (idx < selectedRank.subItems.lastIndex) {
                                HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                            }
                        }
                    }
                }
                FoldLedgerSecondaryButton("查看全部账单", {
                    selectedCategory = null
                    onBills(StatsDetailScope(selectedRank.name, range.start, range.end, TransactionType.EXPENSE, selectedRank.primaryCategoryId))
                }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun TimeCategoryCard(
    category: PrimaryCategoryRankItem,
    profile: ConsumptionTimeProfile,
    peakAmount: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false
) {
    Column(modifier = modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InsightRow(category.name, workTimeLabel(profile.minutesFor(category.amountMinor)),
            { onSelect(category.primaryCategoryId) }, Modifier.fillMaxWidth(), icon = category.iconKey, stacked = stacked)
        val frac = (category.amountMinor.toFloat() / peakAmount.toFloat()).coerceIn(0.03f, 1f)
        FoldLedgerVisualBar(
            segments = listOf(frac to FLTimeVisual.Clock, (1f - frac).coerceAtLeast(0f) to FoldLedgerColors.SoftRecessedBg),
            height = 4.dp,
            animationKey = category.primaryCategoryId to category.amountMinor
        )
    }
}

@Composable
internal fun ConsumptionTimeBillSheet(id: Long, repository: ConsumptionTimeRepository, open: Boolean, onDismiss: () -> Unit) {
    val bill by remember(id, repository) { repository.observeBill(id) }.collectAsStateWithLifecycle(null)
    var editor by rememberSaveable(id) { mutableStateOf(false) }
    val snapshot = bill
    if (editor) TimeProfileSheet(snapshot?.profile, open, onDismiss = { editor = false }, persist = repository::save)
    else FoldLedgerBottomSheet("消费工时", onDismiss = onDismiss, open = open, size = OverlaySize.ACTIONS) {
        val profile = snapshot?.profile
        val net = snapshot?.netMinor
        if (snapshot == null) FoldLedgerBody("暂不可用", secondary = true)
        else {
            when {
                net == null -> FoldLedgerBody("未计入工时换算", secondary = true)
                profile == null -> FoldLedgerBody("先设置收入和工时", secondary = true)
                else -> {
                    val mins = profile.minutesFor(net)
                    val rem = mins.mod(profile.dailyMinutes.toBigInteger())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FoldLedgerWorkspaceTokens.TileShape)
                            .background(FoldLedgerColors.WarmSoftSurface)
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = snapshot.source.note.ifBlank { "消费支出" },
                                fontSize = 12.5.sp,
                                color = RedesignTokens.InkSecondary
                            )
                            Text(
                                text = workTimeLabel(mins),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = RedesignTokens.InkPrimary
                            )
                            FoldLedgerStatusPill(
                                text = "净 ${MoneyFormatter.formatDisplay(net)}",
                                tint = FoldLedgerTint.BLUE
                            )
                        }
                        WorkdayArc(rem.toFloat() / profile.dailyMinutes.coerceAtLeast(1))
                    }
                }
            }
            FoldLedgerSecondaryButton("编辑收入与工时", { editor = true }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TimeProfileSheet(profile: ConsumptionTimeProfile?, open: Boolean, onDismiss: () -> Unit,
    persist: suspend (ConsumptionTimeProfile) -> Unit) {
    var income by rememberSaveable { mutableStateOf(profile?.let { MoneyFormatter.formatEdit(it.monthlyIncomeMinor) }.orEmpty()) }
    var days by rememberSaveable { mutableStateOf(profile?.workDays?.toString().orEmpty()) }
    var minutes by rememberSaveable { mutableStateOf(profile?.dailyMinutes?.toString().orEmpty()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    FoldLedgerBottomSheet("消费时间换算设置", onDismiss = { if (!busy) onDismiss() }, open = open, size = OverlaySize.FORM, footerContent = {
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton("取消", onDismiss, enabled = !busy)
            FoldLedgerPrimaryButton("保存设置", {
                if (busy) return@FoldLedgerPrimaryButton
                val candidate = ConsumptionTimeProfile(monthlyIncomeMinor = MoneyFormatter.parseYuanToMinorOrNull(income) ?: 0L,
                    workDays = days.toIntOrNull() ?: 0, dailyMinutes = minutes.toIntOrNull() ?: 0)
                busy = true
                scope.launch {
                    try { persist(candidate); onDismiss() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { error = failure.message ?: "暂未保存，请重试" }
                    finally { busy = false }
                }
            }, Modifier.weight(1f), enabled = !busy)
        }
    }) {
        BillioFormFieldRow("月可支配收入（元）", income, { income = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        BillioFormFieldRow("每月工作天数", days, { days = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        BillioFormFieldRow("每天工作分钟", minutes, { minutes = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        FoldLedgerBody("历史消费也按当前设置换算。", secondary = true)
        error?.let { FoldLedgerBody(it) }
    }
}

internal fun workTimeLabel(minutes: BigInteger): String {
    val (hours, part) = minutes.divideAndRemainder(60.toBigInteger())
    return if (hours.signum() == 0) "$part 分钟" else if (part.signum() == 0) "$hours 小时" else "$hours 小时 $part 分钟"
}

private fun workDaysLabel(minutes: BigInteger, workingDay: Int): String {
    val (days, extra) = minutes.divideAndRemainder(workingDay.toBigInteger())
    return if (days.signum() == 0) "少于 1 个工作日" else if (extra.signum() == 0) "$days 个工作日" else "$days 个工作日 ${workTimeLabel(extra)}"
}


@Composable
private fun TimeReading(minutes: BigInteger, profile: ConsumptionTimeProfile) {
    val daily = profile.dailyMinutes.toBigInteger()
    val (hours, part) = minutes.divideAndRemainder(60.toBigInteger())
    val month = daily * profile.workDays.toBigInteger()
    val (months, remainder) = minutes.divideAndRemainder(month)
    val number = remember(minutes) { NumberFormat.getIntegerInstance(Locale.CHINA).format(if (hours.signum() == 0) part else hours) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap),
        verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(number, color = FLTimeVisual.Content, fontWeight = FontWeight.Black,
                style = MaterialTheme.typography.displayMedium.copy(fontSize = when {
                    number.length <= 4 -> 56.sp
                    number.length <= 7 -> 36.sp
                    else -> 22.sp
                }, fontFeatureSettings = "tnum"))
            Text(if (hours.signum() == 0) "分钟" else if (part.signum() == 0) "小时" else "小时 $part 分钟", color = FLTimeVisual.Tick, style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.width(116.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().height(68.dp)) {
                val center = Offset(size.width / 2, size.height - 6.dp.toPx())
                val r = center.x - 6.dp.toPx()
                val bounds = Size(2*r, 2*r)
                val top = center - Offset(r,r)
                val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                drawArc(FLTimeVisual.Inactive, 180f, 180f, false, top, bounds, style = stroke)
                val fraction = remainder.toFloat() / month.toFloat()
                if (fraction > 0f) drawArc(FLTimeVisual.Tick, 180f, 180f * fraction, false, top, bounds, style = stroke)
                fun radial(f: Float, radius: Float): Offset {
                    val angle = Math.PI * (1 + f)
                    return center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * radius
                }
                repeat(25) { i ->
                    drawLine(FLTimeVisual.Tick, radial(i/24f,r-10.dp.toPx()),
                        radial(i/24f,r-(if (i%6 == 0) 18 else 13).dp.toPx()), 1.dp.toPx())
                }
                drawCircle(RedesignTokens.AccentYellow, 5.dp.toPx(), radial(fraction,r))
            }
            val (h, m) = remainder.divideAndRemainder(60.toBigInteger())
            Text(if (months.signum() > 0) "$months 个月 + ${h}时${m}分" else "本月工时占比",
                style = MaterialTheme.typography.labelMedium, color = FLTimeVisual.Content)
        }
    }
}

@Composable
private fun WorkScale(minutes: BigInteger, profile: ConsumptionTimeProfile, yearMode: Boolean, amount: String) {
    val daily = profile.dailyMinutes.toBigInteger()
    val cells = if (yearMode) 12 else profile.workDays
    val unit = if (yearMode) daily * profile.workDays.toBigInteger() else daily
    val limit = unit * cells.toBigInteger()
    val (fullRows, visible) = workScaleWindow(minutes, limit)
    FoldLedgerCard(surfaceColor = FLTimeVisual.Blueprint) {
        Text("净消费 $amount", color = FLTimeVisual.Content, style = MaterialTheme.typography.labelLarge)
        TimeReading(minutes, profile)
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val gap = 2.dp.toPx()
            val span = size.width / cells
            val width = (span - gap).coerceAtLeast(0f)
            repeat(cells) { i ->
                val used = (visible - unit * i.toBigInteger()).coerceIn(BigInteger.ZERO, unit)
                val inset = if (i % 5 == 0) 0f else 6.dp.toPx()
                val offset = Offset(i * span, inset)
                drawRect(FLTimeVisual.Inactive, offset, Size(width, size.height - inset))
                if (used.signum() > 0) drawRect(FLTimeVisual.Tick, offset, Size(width * used.toFloat() / unit.toFloat(), size.height - inset))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(workDaysLabel(minutes, profile.dailyMinutes), color = FLTimeVisual.Content, style = MaterialTheme.typography.labelMedium)
            Text(
                if (fullRows.signum() > 0) "+${fullRows}${if (yearMode) "年" else "月"}" else "${if (yearMode) profile.workDays * 12 else profile.workDays} 工日",
                color = FLTimeVisual.Tick,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}


// Keep a full final row for an exact multiple, otherwise show the partial row.
internal fun workScaleWindow(minutes: BigInteger, limit: BigInteger): Pair<BigInteger, BigInteger> {
    val complete = (minutes - BigInteger.ONE).max(BigInteger.ZERO) / limit
    return complete to (minutes - complete * limit)
}
