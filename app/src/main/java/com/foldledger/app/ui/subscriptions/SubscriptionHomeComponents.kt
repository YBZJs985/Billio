package com.foldledger.app.ui.subscriptions

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.designsystem.FLRadarVisual
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCosts
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.SubscriptionStatusTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerAmount
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerDisclosureGlyph
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.ui.designpreview.PreviewCategory
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal enum class SubscriptionFilterTab(val label: String) {
    ALL("全部"),
    DUE("待续费"),
    ACTIVE("生效中"),
    PAUSED("已暂停")
}

internal fun subscriptionMonthlyEquivalentMinor(row: SubscriptionEntity): Long {
    val annual = row.cycleType.annual(row.expectedMinor, row.customDays)
    return annual.divide(BigDecimal(12), 0, RoundingMode.HALF_UP).min(BigDecimal.valueOf(Long.MAX_VALUE)).longValueExact()
}

@Composable
internal fun SubscriptionOverviewCard(
    costs: SubscriptionCosts?,
    rows: List<SubscriptionEntity>,
    categories: List<PreviewCategory>,
    expanded: Boolean,
    wideHorizontal: Boolean,
    today: LocalDate,
    brandRegistry: SubscriptionBrandRegistry,
    imageStore: SubscriptionCustomImageStore,
    onToggle: () -> Unit
) {
    val monthlyEst = costs?.monthlyEquivalentMinor
    val yearlyEst = costs?.expectedAnnualMinor
    val active = remember(rows, today) {
        rows.filter { it.statusType.scheduled && it.startDay <= today.toEpochDay() }.sortedBy { it.nextDueDay }
    }
    val breakdown = remember(active, categories, expanded) {
        if (!expanded) emptyList() else {
            val names = categories.associate { it.id to it.name }
            val groups = active.groupBy { it.primaryCategoryId }.map { (id, group) ->
                (names[id] ?: "未分类") to group.sumMinorOf(::subscriptionMonthlyEquivalentMinor)
            }.filter { it.second > 0L }.sortedByDescending { it.second }
            val max = groups.firstOrNull()?.second ?: 1L
            groups.map { Triple(it.first, it.second, it.second.toFloat() / max.toFloat()) }
        }
    }
    FoldLedgerCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("本月订阅实付", fontSize = 13.sp, color = FoldLedgerColors.InkSecondary)
                if (costs != null) FoldLedgerAmount(costs.paidThisMonthMinor, display = true,
                    color = FoldLedgerColors.InkPrimary, displayLimit = if (wideHorizontal) 35 else 32)
                else Text("—", color = FoldLedgerColors.InkMuted, fontSize = 26.sp)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (active.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        active.take(3).asReversed().forEach { row ->
                            SubscriptionBadge(row.iconSourceType, row.brandId, row.customImageId, row.iconKey,
                                row.name, brandRegistry, imageStore, size = 30.dp)
                        }
                    }
                }
                Text("${active.size} 项有效订阅", color = FoldLedgerColors.InkSecondary, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OverviewStatTile("预计每月", monthlyEst, Modifier.weight(1f))
            OverviewStatTile("预计每年", yearlyEst, Modifier.weight(1f))
        }
        val toggleSource = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth().heightIn(min = 42.dp)
                .clip(RoundedCornerShape(FoldLedgerActionTokens.Radius))
                .foldInteractionLayer(toggleSource)
                .clickable(toggleSource, indication = null, role = Role.Button, onClick = onToggle)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (expanded) "收起成本构成" else "查看成本构成",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = FoldLedgerColors.InkSecondary
            )
            FoldLedgerDisclosureGlyph(expanded)
        }

        FoldLedgerDisclosure(expanded) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (breakdown.isEmpty()) {
                    Text("暂无有效订阅构成", fontSize = 12.sp, color = FoldLedgerColors.InkMuted)
                } else {
                    breakdown.forEach { (name, minor, ratio) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = name,
                                modifier = Modifier.width(66.dp),
                                fontSize = 12.sp,
                                color = FoldLedgerColors.InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(SubscriptionStatusTokens.progressTrack)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratio.coerceIn(0.03f, 1f))
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(FoldLedgerColors.AccentYellow)
                                )
                            }
                            Text(
                                text = MoneyFormatter.formatDisplay(minor),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = FoldLedgerColors.InkPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewStatTile(label: String, minor: Long?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, fontSize = 11.sp, color = FoldLedgerColors.InkSecondary)
        if (minor == null) Text("—", color = FoldLedgerColors.InkSecondary)
        else FoldLedgerAmount(minor, display = false)
    }
}

@Composable
internal fun SubscriptionAlertsCard(
    dueRows: List<SubscriptionEntity>,
    today: LocalDate,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onSelect: (Long) -> Unit,
    onRenew: (Long) -> Unit
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val overdueCount = dueRows.count { resolveDueKind(it, today) == SubscriptionDueKind.OVERDUE }
    val todayCount = dueRows.count { resolveDueKind(it, today) == SubscriptionDueKind.TODAY }

    FoldLedgerCard {
        if (dueRows.isEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("近期没有到期订阅", modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)

            }
            return@FoldLedgerCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("到期提醒", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)
            Text("${dueRows.size} 项", fontSize = 12.sp, color = FoldLedgerColors.InkMuted)
            Spacer(Modifier.weight(1f))
            if (overdueCount > 0) SubscriptionStatusPill("逾期 $overdueCount", SubscriptionPillTone.OVERDUE)
            if (todayCount > 0) SubscriptionStatusPill("今天 $todayCount", SubscriptionPillTone.TODAY)
        }

        val headRows = dueRows.take(2)
        val extraRows = dueRows.drop(2)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            headRows.forEach { row ->
                DueAlertItemRow(row, today, brandRegistry, customImageStore, onSelect, onRenew)
            }
            FoldLedgerDisclosure(showAll && extraRows.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    extraRows.forEach { row ->
                        DueAlertItemRow(row, today, brandRegistry, customImageStore, onSelect, onRenew)
                    }
                }
            }
        }
        if (extraRows.isNotEmpty()) {
            FoldLedgerTextAction(if (showAll) "收起" else "还有 ${extraRows.size} 项", { showAll = !showAll })
        }
    }
}

@Composable
private fun DueAlertItemRow(
    row: SubscriptionEntity,
    today: LocalDate,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onSelect: (Long) -> Unit,
    onRenew: (Long) -> Unit
) {
    val kind = resolveDueKind(row, today)
    val rowSource = remember(row.id) { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FoldLedgerWorkspaceTokens.InsetShape)
            .foldInteractionLayer(rowSource)
            .clickable(rowSource, indication = null, role = Role.Button) { onSelect(row.id) }
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SubscriptionBadge(
            iconSourceType = row.iconSourceType,
            brandId = row.brandId,
            customImageId = row.customImageId,
            fallbackIconKey = row.iconKey,
            label = row.name,
            brandRegistry = brandRegistry,
            customImageStore = customImageStore,
            size = 38.dp
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${formatMd(row.dueDate)} · ${MoneyFormatter.formatDisplay(row.expectedMinor)}", fontSize = 12.sp, color = FoldLedgerColors.InkSecondary, maxLines = 1)
            if (row.autoRenew && kind != SubscriptionDueKind.SOON) {
                SubscriptionStatusPill("自动续费 · 待确认", SubscriptionPillTone.AUTO_TAG, Modifier.padding(top = 2.dp))
            }
        }
        if (kind == SubscriptionDueKind.OVERDUE || kind == SubscriptionDueKind.TODAY) {
            FoldLedgerPrimaryButton("确认续费", { onRenew(row.id) }, height = 36.dp)
        } else {
            FoldLedgerSecondaryButton("查看", { onSelect(row.id) }, height = 36.dp)
        }
    }
}

@Composable
internal fun SubscriptionRhythmCard(
    rows: List<SubscriptionEntity>,
    today: LocalDate,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onSelect: (Long) -> Unit
) {
    var selectedDayEpoch by rememberSaveable(today.toEpochDay()) { mutableStateOf(today.toEpochDay()) }
    val days = remember(today) { (0L until 21L).map { today.plusDays(it) } }
    val activeRows = remember(rows) { rows.filter { it.statusType.scheduled } }
    val selectedDay = LocalDate.ofEpochDay(selectedDayEpoch)
    val selectedDayRows = remember(activeRows, selectedDay) { activeRows.filter { it.dueDate == selectedDay } }

    FoldLedgerCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("续费日程", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)
            Spacer(Modifier.weight(1f))
            LegendDot("今天", SubscriptionStatusTokens.axisTodayDot)
            LegendDot("7天内", SubscriptionStatusTokens.axisSoonDot)
            LegendDot("之后", SubscriptionStatusTokens.axisLaterDot)
        }

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cellWidth = (maxWidth / 13f).coerceAtLeast(44.dp)
            val axisScrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .flHorizontalScrollEdgeEffect(axisScrollState)
                    .horizontalScroll(axisScrollState),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                days.forEach { d ->
                    val daySubs = activeRows.filter { it.dueDate == d }
                    val topSub = daySubs.maxWithOrNull(compareBy<SubscriptionEntity> { it.expectedMinor }.thenBy { -it.id })
                    val hasMultiple = daySubs.size > 1
                    val isSelected = d == selectedDay
                    val isToday = d == today
                    val dotColor = when {
                        isToday -> SubscriptionStatusTokens.axisTodayDot
                        d <= today.plusDays(7) -> SubscriptionStatusTokens.axisSoonDot
                        else -> SubscriptionStatusTokens.axisLaterDot
                    }
                    val src = remember(d) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .width(cellWidth)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .background(if (isSelected) FoldLedgerColors.WarmSelectedWash else FoldLedgerColors.SheetSurface)
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        FoldLedgerWorkspaceTokens.DividerThickness,
                                        FoldLedgerColors.WarmSelectedBorder,
                                        FoldLedgerWorkspaceTokens.ControlShape
                                    )
                                } else Modifier
                            )
                            .foldInteractionLayer(src)
                            .clickable(src, indication = null, role = Role.Button) { selectedDayEpoch = d.toEpochDay() }
                            .padding(vertical = 6.dp, horizontal = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = d.dayOfMonth.toString(),
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected || isToday) FoldLedgerColors.InkPrimary else FoldLedgerColors.InkMuted
                        )
                        Column(
                            modifier = Modifier.height(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (topSub != null) {
                                Box(if (isSelected) Modifier.border(1.dp, FoldLedgerColors.InkPrimary.copy(alpha = .24f), CircleShape) else Modifier) {
                                SubscriptionBadge(
                                    iconSourceType = topSub.iconSourceType,
                                    brandId = topSub.brandId,
                                    customImageId = topSub.customImageId,
                                    fallbackIconKey = topSub.iconKey,
                                    label = topSub.name,
                                    brandRegistry = brandRegistry,
                                    customImageStore = customImageStore,
                                    size = 22.dp
                                )
                                }
                                if (hasMultiple) {
                                    Row(
                                        modifier = Modifier.padding(top = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        repeat(3) {
                                            Box(Modifier.size(3.5.dp).clip(CircleShape).background(dotColor))
                                        }
                                    }
                                }
                            } else if (isToday) {
                                Box(Modifier.size(4.dp).clip(CircleShape).background(dotColor.copy(alpha = 0.45f)))
                            }
                        }
                    }
                }
            }
        }

        androidx.compose.material3.HorizontalDivider(
            thickness = FoldLedgerWorkspaceTokens.DividerThickness,
            color = FoldLedgerColors.SubtleDivider
        )

        val reduced = LocalReduceMotion.current
        val playback = LocalMotionPlayback.current
        val dayDetails: @Composable (LocalDate) -> Unit = { day ->
            val rowsForDay = activeRows
                .filter { it.dueDate == day }
                .sortedWith(compareByDescending<SubscriptionEntity> { it.expectedMinor }.thenBy { it.id })
            if (rowsForDay.isEmpty()) {
                Text(
                    text = "${formatMd(day)} 没有续费项目",
                    fontSize = 12.5.sp,
                    color = FoldLedgerColors.InkMuted,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                Column(Modifier.fillMaxWidth()) {
                    rowsForDay.forEachIndexed { index, row ->
                        val kind = resolveDueKind(row, today)
                        val src = remember(row.id) { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                                .foldInteractionLayer(src)
                                .clickable(src, indication = null, role = Role.Button) { onSelect(row.id) }
                                .padding(vertical = 9.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SubscriptionBadge(
                                iconSourceType = row.iconSourceType,
                                brandId = row.brandId,
                                customImageId = row.customImageId,
                                fallbackIconKey = row.iconKey,
                                label = row.name,
                                brandRegistry = brandRegistry,
                                customImageStore = customImageStore,
                                size = 34.dp
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = row.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FoldLedgerColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${cycleDisplayLabel(row.cycleType, row.customDays)} · ${MoneyFormatter.formatDisplay(row.expectedMinor)}",
                                    fontSize = 12.sp,
                                    color = FoldLedgerColors.InkSecondary
                                )
                            }
                            SubscriptionStatusPill(duePillText(row, today), kind.toPillTone())
                        }
                        if (index < rowsForDay.lastIndex) {
                            androidx.compose.material3.HorizontalDivider(
                                thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                                color = FoldLedgerColors.SubtleDivider
                            )
                        }
                    }
                }
            }
        }
        if (reduced) {
            dayDetails(selectedDay)
        } else {
            AnimatedContent(
                targetState = selectedDay,
                transitionSpec = {
                    val enterMs = FoldLedgerMotion.MICRO_MS * playback
                    val exitMs = FoldLedgerMotion.PANEL_EXIT_MS * playback
                    (fadeIn(FoldLedgerMotion.settle(enterMs)) togetherWith fadeOut(FoldLedgerMotion.depart(exitMs)))
                        .using(SizeTransform(clip = false))
                },
                label = "rhythm day"
            ) { day ->
                dayDetails(day)
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, color = FoldLedgerColors.InkMuted)
    }
}

@Composable
internal fun SubscriptionGridCard(
    row: SubscriptionEntity,
    today: LocalDate,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onSelect: () -> Unit
) {
    val kind = resolveDueKind(row, today)
    val paused = !row.statusType.scheduled
    val cardBg = if (paused) SubscriptionStatusTokens.pausedCardSurface else FoldLedgerColors.SheetSurface
    val radius = LocalFoldLedgerAppearance.current.surface?.radius?.dp ?: FoldLedgerWorkspaceTokens.CardRadius
    val shape = RoundedCornerShape(radius)
    // Plain page sections clip to bounds. Subscription status light needs an actual rounded surface.
    val surface = if (liquidPreview && !paused) Modifier.background(cardBg, shape).neutralControl(shape)
        else Modifier.foldLedgerCard(FoldLedgerCardLevel.Main, surfaceColor = cardBg).clip(shape)
    val source = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 148.dp)
            .testTag("subscription_card_${row.id}")
            .then(surface)
            .subscriptionStatusGlow(kind, radius)
            .foldInteractionLayer(source, outline = shape)
            .clickable(source, indication = null, role = Role.Button, onClick = onSelect)
            .padding(FoldLedgerWorkspaceTokens.CardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SubscriptionBadge(
                iconSourceType = row.iconSourceType,
                brandId = row.brandId,
                customImageId = row.customImageId,
                fallbackIconKey = row.iconKey,
                label = row.name,
                brandRegistry = brandRegistry,
                customImageStore = customImageStore,
                size = 44.dp,
                dimmed = paused
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = row.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FoldLedgerColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subMeta = cycleDisplayLabel(row.cycleType, row.customDays) +
                    if (row.autoRenew && !paused) " · 自动续费" else ""
                Text(
                    text = subMeta,
                    fontSize = 12.sp,
                    color = FoldLedgerColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        FoldLedgerAmount(
            amountMinor = row.expectedMinor,
            display = true,
            displayLimit = 21,
            color = if (paused) FoldLedgerColors.InkMuted else FoldLedgerColors.InkPrimary
        )

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compactCard = maxWidth < 175.dp
            val dateText = when {
                paused -> "—"
                compactCard -> formatMd(row.dueDate)
                else -> "${formatMd(row.dueDate)} 续费"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = dateText,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = FoldLedgerColors.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                SubscriptionStatusPill(duePillText(row, today), kind.toPillTone())
            }
        }
    }
}
