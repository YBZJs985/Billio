package com.foldledger.app.ui.components


import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupPositionProvider
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.YearMonthKey
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon

internal data class MonthPickerSelection(
    val selectedMonth: YearMonthKey,
    val onSelectMonth: (YearMonthKey) -> Unit,
    val onResetToCurrent: () -> Unit,
    val currentMonth: YearMonthKey = YearMonthKey.from(java.time.YearMonth.now())
)

internal data class MonthSummary(
    val expenseMinor: Long = 0L,
    val incomeMinor: Long = 0L
)

internal val LocalMonthExpanded = compositionLocalOf { false }
internal val LocalMonthSpend = compositionLocalOf<((Int) -> kotlinx.coroutines.flow.Flow<List<Long>>)?> { null }
internal val LocalMonthSummary = compositionLocalOf<((Int) -> kotlinx.coroutines.flow.Flow<List<MonthSummary>>)?> { null }
internal val LocalMonthPickerSelection = compositionLocalOf<MonthPickerSelection?> { null }

@Composable
internal fun FoldLedgerMonthPickerAnchor(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (() -> Unit) -> Unit
) {
    val selection = LocalMonthPickerSelection.current
    if (selection == null) {
        Box(modifier) { content(onClick) }
        return
    }

    var expanded by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(IntRect.Zero) }
    Box(modifier.onGloballyPositioned {
        anchor = it.boundsInWindow().roundToIntRect()
    }) {
        CompositionLocalProvider(LocalMonthExpanded provides expanded) { content { expanded = !expanded } }
        MonthPickerPopup(selection, anchor, expanded, onDismiss = { expanded = false })
    }
}

internal class MonthPickerPosition(
    private val gap: Int,
    private val margin: Int,
    private val alignEnd: Boolean = false
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val maxX = windowSize.width - popupContentSize.width
        val maxY = windowSize.height - popupContentSize.height
        val minX = margin.coerceAtMost((maxX / 2).coerceAtLeast(0))
        val minY = margin.coerceAtMost((maxY / 2).coerceAtLeast(0))
        val anchorX = if ((layoutDirection == LayoutDirection.Ltr) != alignEnd) {
            anchorBounds.left
        } else {
            anchorBounds.right - popupContentSize.width
        }
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val y = when {
            below <= maxY - minY -> below
            above >= minY -> above
            windowSize.height - anchorBounds.bottom >= anchorBounds.top -> below
            else -> above
        }
        return IntOffset(
            anchorX.coerceIn(minX, (maxX - minX).coerceAtLeast(minX)),
            y.coerceIn(minY, (maxY - minY).coerceAtLeast(minY))
        )
    }
}

/**
 * 与月份选择器一致的顶部锚定弹出容器：从顶部胶囊按钮正下方以左上角锚定缩放 + 淡入遮罩丝滑弹出。
 */
@Composable
internal fun FoldLedgerTopAnchoredPopup(
    anchor: IntRect,
    open: Boolean,
    onDismiss: () -> Unit,
    maxWidth: androidx.compose.ui.unit.Dp = 344.dp,
    maxHeight: androidx.compose.ui.unit.Dp = 440.dp,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    if (!open && (reduceMotion || visible.isIdle)) return
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { MonthPickerPosition(gap = 6.dp.roundToPx(), margin = 8.dp.roundToPx()) }
    }
    val enter = if (reduceMotion) 0 else FoldLedgerMotion.MonthOpenMs * playback
    val exit = if (reduceMotion) 0 else FoldLedgerMotion.MonthCloseMs * playback
    val origin = TransformOrigin(0f, 0f)
    FoldLedgerEdgeDialog(onDismiss, open) {
        val safe = WindowInsets.safeDrawing
        AnimatedVisibility(
            visibleState = visible,
            enter = fadeIn(FoldLedgerMotion.settle(enter)),
            exit = fadeOut(FoldLedgerMotion.depart(exit))
        ) {
            Box(Modifier.fillMaxSize().foldLedgerSafeDrawing()) {
                Box(Modifier.matchParentSize().pointerInput(open) { detectTapGestures { if (open) onDismiss() } })
                val shadowPad = 20.dp
                val shadowPadPx = with(density) { shadowPad.roundToPx() }
                Box(
                    Modifier
                        .layout { measurable, constraints ->
                            val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            val cardW = (child.width - shadowPadPx * 2).coerceAtLeast(0)
                            val cardH = (child.height - shadowPadPx * 2).coerceAtLeast(0)
                            val offset = position.calculatePosition(
                                anchor.translate(IntOffset(-safe.getLeft(this, layoutDirection), -safe.getTop(this))),
                                IntSize(constraints.maxWidth, constraints.maxHeight),
                                layoutDirection,
                                IntSize(cardW, cardH)
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                child.place(offset.x - shadowPadPx, offset.y - shadowPadPx)
                            }
                        }
                        .animateEnterExit(
                            enter = scaleIn(
                                FoldLedgerMotion.settle(enter),
                                initialScale = .92f,
                                transformOrigin = origin
                            ),
                            exit = scaleOut(
                                FoldLedgerMotion.depart(exit),
                                targetScale = .92f,
                                transformOrigin = origin
                            )
                        )
                        .padding(shadowPad)
                ) {
                    FoldLedgerCard(
                        Modifier
                            .foldLedgerControlShadow(com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens.InsetRadius)
                            .widthIn(min = 260.dp, max = maxWidth)
                            .heightIn(max = maxHeight),
                        level = FoldLedgerCardLevel.Inset,
                        surfaceColor = FoldLedgerColors.SheetSurface,
                        floating = true,
                        content = content
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthPickerPopup(selection: MonthPickerSelection, anchor: IntRect, open: Boolean, onDismiss: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    if (!open && (reduceMotion || visible.isIdle)) return
    var year by remember { mutableIntStateOf(selection.selectedMonth.year) }
    var yearPicker by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(open, selection.selectedMonth) {
        if (open) year = selection.selectedMonth.year
    }
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { MonthPickerPosition(gap = 6.dp.roundToPx(), margin = 8.dp.roundToPx()) }
    }
    val loadSummary = LocalMonthSummary.current
    val loadLegacy = LocalMonthSpend.current
    val summaries = key(year) {
        if (loadSummary != null) {
            remember(year, loadSummary) { loadSummary.invoke(year) }
                .collectAsStateWithLifecycle(null).value.orEmpty()
        } else {
            remember(year, loadLegacy) { loadLegacy?.invoke(year) }
                ?.collectAsStateWithLifecycle(null)?.value.orEmpty()
                .map { MonthSummary(expenseMinor = it, incomeMinor = 0L) }
        }
    }
    val now = selection.currentMonth.toJavaYearMonth()
    val enter = if (reduceMotion) 0 else FoldLedgerMotion.MonthOpenMs * playback
    val exit = if (reduceMotion) 0 else FoldLedgerMotion.MonthCloseMs * playback
    val origin = TransformOrigin(0f, 0f)
    FoldLedgerEdgeDialog(onDismiss, open) {
        val safe = WindowInsets.safeDrawing
        val tick = rememberPickerTick()
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(androidx.compose.animation.core.tween(enter, easing = FoldLedgerMotion.MonthEase)),
            exit = fadeOut(FoldLedgerMotion.depart(exit))) {
            Box(Modifier.fillMaxSize().foldLedgerSafeDrawing()) {
                Box(Modifier.matchParentSize().pointerInput(open) { detectTapGestures { if (open) onDismiss() } })
                val shadowPad = 20.dp
                val shadowPadPx = with(density) { shadowPad.roundToPx() }
                Box(
                    Modifier
                        .layout { measurable, constraints ->
                            val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            val cardW = (child.width - shadowPadPx * 2).coerceAtLeast(0)
                            val cardH = (child.height - shadowPadPx * 2).coerceAtLeast(0)
                            val offset = position.calculatePosition(
                                anchor.translate(IntOffset(-safe.getLeft(this, layoutDirection), -safe.getTop(this))),
                                IntSize(constraints.maxWidth, constraints.maxHeight),
                                layoutDirection,
                                IntSize(cardW, cardH)
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                child.place(offset.x - shadowPadPx, offset.y - shadowPadPx)
                            }
                        }
                        .animateEnterExit(
                            enter = scaleIn(
                                androidx.compose.animation.core.tween(enter, easing = FoldLedgerMotion.MonthEase),
                                initialScale = .92f,
                                transformOrigin = origin
                            ),
                            exit = scaleOut(
                                FoldLedgerMotion.depart(exit),
                                targetScale = .92f,
                                transformOrigin = origin
                            )
                        )
                        .padding(shadowPad)
                ) {
                    Column(
                        Modifier
                            .foldLedgerControlShadow(FoldLedgerWorkspaceTokens.FloatingRadius, raised = true)
                            .widthIn(max = 356.dp)
                            .heightIn(max = 440.dp)
                            .testTag("month_picker_popover")
                            .pointerInput(Unit) { detectTapGestures {} }
                            .fillMaxWidth()
                            .modalGlass(FoldLedgerWorkspaceTokens.FloatingShape)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.ToolbarGap)
                    ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FoldLedgerIconAction(previewIcon(PreviewIconKey.CHEVRON_LEFT), "上一年", {
                            tick(); year--
                        }, enabled = open && year > FirstPickerDate.year, containerColor = Color.Transparent)
                        FoldLedgerPeriodMotion(year) { shown ->
                            Text("${shown}年", Modifier.clip(CircleShape).clickable(enabled = open,
                                onClickLabel = "跳转年份") { yearPicker = !yearPicker }.padding(8.dp),
                                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)
                        }
                        FoldLedgerIconAction(previewIcon(PreviewIconKey.CHEVRON_RIGHT), "下一年", {
                            tick(); year++
                        }, enabled = open && year < LastPickerDate.year, containerColor = Color.Transparent)
                        Spacer(Modifier.weight(1f))
                        Text("回本月", Modifier.clip(CircleShape).clickable(enabled = open) {
                            tick(); selection.onResetToCurrent(); onDismiss()
                        }.padding(horizontal = 6.dp, vertical = 12.dp), fontSize = 12.sp, color = FoldLedgerColors.InkPrimary)
                    }
                    if (yearPicker) PickerYears(year) {
                        if (open) { tick(); year = it; yearPicker = false }
                    } else Column(
                        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (1..12).chunked(3).forEach { months ->
                            Row(
                                modifier = Modifier.fillMaxWidth().sectionRule(top = true),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                months.forEach { month ->
                                    val candidate = YearMonthKey(year, month)
                                    val active = candidate == selection.selectedMonth
                                    val summary = summaries.getOrNull(month - 1) ?: MonthSummary()
                                    val future = candidate.toJavaYearMonth() > now
                                    val tone = if (!active && future) FoldLedgerColors.WarmMutedInk else FoldLedgerColors.WarmInk
                                    val hasExpense = summary.expenseMinor > 0L
                                    val hasIncome = summary.incomeMinor > 0L
                                    val source = remember(candidate) { MutableInteractionSource() }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 3.dp)
                                            .heightIn(min = 58.dp)
                                            .foldTactilePress(source)
                                            .foldChoiceSurface(
                                                selected = active,
                                                shape = FoldLedgerWorkspaceTokens.ControlShape,
                                                idle = Color.Transparent
                                            )
                                            .foldInteractionLayer(source, enabled = open, outline = FoldLedgerWorkspaceTokens.ControlShape)
                                            .selectable(active, source, null, enabled = open, role = Role.RadioButton) {
                                                tick(); selection.onSelectMonth(candidate); onDismiss()
                                            }
                                            .semantics { contentDescription = candidate.displayCn }
                                            .padding(horizontal = 6.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                                    ) {
                                        Text(
                                            text = candidate.monthText,
                                            fontSize = 14.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                            color = tone
                                        )
                                        if (hasExpense || hasIncome) {
                                            if (hasExpense) {
                                                Text(
                                                    text = "-${formatMonthPickerAmount(summary.expenseMinor)}",
                                                    style = androidx.compose.ui.text.TextStyle(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = FoldLedgerColors.WarmDangerInk,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    maxLines = 1
                                                )
                                            }
                                            if (hasIncome) {
                                                Text(
                                                    text = "+${formatMonthPickerAmount(summary.incomeMinor)}",
                                                    style = androidx.compose.ui.text.TextStyle(
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = FoldLedgerColors.IncomeGreen,
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

internal fun formatMonthPickerAmount(minor: Long): String {
    if (minor <= 0L) return "0"
    if (minor < 100L) return "<1"
    val scale = when {
        minor >= 10_000_000_000L -> 10 to "亿"
        minor >= 10_000_000L -> 6 to "万"
        else -> 2 to ""
    }
    return java.math.BigDecimal.valueOf(minor, scale.first)
        .setScale(if (scale.first == 2) 0 else 1, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString() + scale.second
}

internal fun shortSpend(minor: Long?): String {
    if (minor == null || minor <= 0L) return "—"
    if (minor < 100L) return "<1"
    val scale = when {
        minor >= 10_000_000_000L -> 10 to "亿"
        minor >= 1_000_000L -> 6 to "万"
        else -> 2 to ""
    }
    return java.math.BigDecimal.valueOf(minor, scale.first)
        .setScale(if (scale.first == 2) 0 else 1, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString() + scale.second
}
