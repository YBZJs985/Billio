package com.foldledger.app.ui.designpreview.redesign
import com.foldledger.app.ui.components.reserveHorizontalSwipe
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.foldledger.app.ui.components.LocalMonthExpanded
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.MutableState
import androidx.compose.ui.semantics.stateDescription
import com.foldledger.app.ui.components.ledgerRowPress
import com.foldledger.app.ui.components.foldInteractionLayer

import com.foldledger.app.ui.components.foldLedgerControlShadow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.foldledger.app.R
import com.foldledger.app.ui.components.LocalMotionPlayback
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.saveable.rememberSaveable
import kotlin.math.sqrt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.foldledger.app.core.data.BillRowDensity
import com.foldledger.app.core.model.MoneyFormatter
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.foldledger.app.ui.ledger.INSIGHTS_TAB
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.foldLedgerActionSurface
import com.foldledger.app.ui.components.glassSelection
import com.foldledger.app.ui.components.LiquidGlassTrack
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.glassDock
import com.foldledger.app.ui.components.glassFinish
import com.foldledger.app.ui.components.GlassSurface
import androidx.compose.ui.Modifier
import com.foldledger.app.ui.components.FoldLedgerMonthPickerAnchor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.BillioNavIcon
import com.foldledger.app.ui.components.BillioPrivacyAmount
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.foldNavigationGlyph
import com.foldledger.app.ui.components.MotionTravel
import com.foldledger.app.ui.components.foldSettleOnChange
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.subscriptions.SUBSCRIPTIONS_TAB

/**
 * 大屏（内屏竖屏 / 内屏横屏）统一版式间距 Token：
 * 保证画面左外边距、双栏/双卡中缝、内容区到侧边导轨间距与导轨外侧留白四向严密对齐。
 */
object RedesignSpacing {
    val OuterHorizontal = FoldLedgerWorkspaceTokens.PageInset
    val OuterVertical = FoldLedgerWorkspaceTokens.VerticalInset
    val PaneGutter = OuterHorizontal
    val SectionGap = FoldLedgerWorkspaceTokens.CardGap
    val CardPadding = FoldLedgerWorkspaceTokens.CardPadding
    val NavRailWidth = 66.dp
}

/**
 * 内屏竖屏 / 内屏横屏统一单行页头：
 * 页面标题与轻盈月份胶囊建立稳定水平基线，右侧承载搜索或视图切换等主操作。
 */
@Composable
fun RedesignTabletPageHeader(
    title: String,
    monthLabel: String? = null,
    onMonthClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    trailingContent: @Composable () -> Unit = {}
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("redesign_tablet_header"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    color = RedesignTokens.InkPrimary
                ),
                maxLines = 1
            )
            if (!monthLabel.isNullOrBlank()) {
                FoldLedgerMonthPickerAnchor(onMonthClick) { openMonthPicker ->
                    val monthSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .foldInteractionLayer(monthSource)
                            .clickable(monthSource, indication = null, role = Role.Button, onClick = openMonthPicker)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = monthLabel,
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                color = RedesignTokens.InkPrimary,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1
                        )
                        Icon(
                            imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                            contentDescription = "切换月份",
                            tint = RedesignTokens.InkSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
        trailingContent()
    }
}

@Composable
fun RedesignMonthPill(
    yearText: String,
    monthText: String,
    compact: Boolean = false,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val interactionSource = remember { MutableInteractionSource() }
    FoldLedgerMonthPickerAnchor(onClick = onClick, modifier = modifier) { openMonthPicker ->
        Row(
            modifier = Modifier
                .foldTactilePress(interactionSource = interactionSource)
                .glassFinish(FoldLedgerWorkspaceTokens.ControlShape, GlassSurface.Control)
                .foldInteractionLayer(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = openMonthPicker
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                if (yearText == java.time.Year.now().value.toString()) monthText else "${yearText}年$monthText",
                color = RedesignTokens.InkPrimary, fontFamily = fonts.sans,
                fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1
            )
            val turn = animateFloatAsState(if (LocalMonthExpanded.current) 180f else 0f,
                FoldLedgerMotion.settle(if (LocalReduceMotion.current) 0 else FoldLedgerMotion.MonthOpenMs), label = "month arrow")
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
                contentDescription = "切换月份",
                tint = RedesignTokens.InkSecondary,
                modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = turn.value }
            )
        }
    }
}

@Composable
fun RedesignCircleIconButton(
    iconKey: PreviewIconKey,
    contentDescription: String,
    onClick: () -> Unit = {},
    visualSize: Dp = 36.dp,
    hitSize: Dp = 48.dp,
    hitWidth: Dp = hitSize,
    visualAlignment: Alignment = Alignment.Center,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .width(hitWidth)
            .height(hitSize)
            .foldTactilePress(interactionSource = interactionSource, targetScale = 0.92f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = visualAlignment
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .clip(CircleShape).foldInteractionLayer(interactionSource, outline = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = contentDescription,
                tint = RedesignTokens.InkPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

internal val LocalIncomeReveal = compositionLocalOf<MutableState<Boolean>?> { null }
internal val LocalGlobalIncomeReveal = compositionLocalOf<MutableState<Boolean>?> { null }
internal val LocalGlobalIncomeVisible = compositionLocalOf { false }
internal val LocalHeroBarsState = compositionLocalOf<Pair<Boolean, () -> Unit>?> { null }

private class PersistedPrivacyState(
    private val backing: MutableState<Boolean>,
    private val onToggle: (Boolean) -> Unit
) : MutableState<Boolean> {
    override var value: Boolean
        get() = backing.value
        set(next) {
            backing.value = next
            onToggle(next)
        }
    override operator fun component1(): Boolean = value
    override operator fun component2(): (Boolean) -> Unit = { value = it }
}

/**
 * 全局小眼睛隐私状态：
 * - 首帧持久化未读出前保守返回 false，杜绝冷启动明文闪烁；
 * - 快速连点时通过 pendingWrites 计数器抑制过期中间异步回流，避免状态回跳。
 */
@Composable
internal fun rememberPersistedPrivacyReveal(
    loaded: Boolean,
    syncedValue: Boolean,
    onPersist: suspend (Boolean) -> Unit
): MutableState<Boolean> {
    val scope = rememberCoroutineScope()
    val backing = remember { mutableStateOf(false) }
    val pendingWrites = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val latestPersist by androidx.compose.runtime.rememberUpdatedState(onPersist)
    LaunchedEffect(loaded, syncedValue) {
        if (loaded && pendingWrites.get() == 0) {
            backing.value = syncedValue
        }
    }
    return remember(scope, backing) {
        PersistedPrivacyState(backing) { next ->
            pendingWrites.incrementAndGet()
            scope.launch {
                try {
                    latestPersist(next)
                } finally {
                    pendingWrites.decrementAndGet()
                }
            }
        }
    }
}

@Composable
internal fun PrivacyEye(
    visible: Boolean, color: Color, label: String, tag: String,
    compact: Boolean = false, onDark: Boolean = false, onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val description = (if (visible) "隐藏" else "显示") + label
    val reduced = LocalReduceMotion.current
    val animMs = if (reduced) 0 else FoldLedgerMotion.MonthOpenMs
    val openProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = FoldLedgerMotion.settle(animMs),
        label = "eye_open_progress"
    )
    Box(
        Modifier
            .height(if (compact) 17.dp else 24.dp)
            .width(28.dp)
            .clip(CircleShape)
            .foldTactilePress(source)
            .foldInteractionLayer(source, outline = CircleShape, onDark = onDark)
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.size(17.dp)) {
            val w = size.width
            val h = size.height
            val openT = openProgress.coerceIn(0f, 1f)
            val closeT = 1f - openT
            val strokePx = 1.5.dp.toPx()

            // 下眼睑（张开时温和下弯；闭合时形成精致舒展的微笑弯弧）
            val startX = 0.08f * w
            val endX = 0.92f * w
            val midY = (0.50f - 0.04f * closeT) * h
            val lowerCtrlY = (0.84f - 0.09f * closeT) * h
            // 上眼睑：张开时向上拱起，闭合时丝滑垂落与下眼睑重合
            val upperCtrlY = (0.16f + (lowerCtrlY / h - 0.16f) * closeT) * h

            val lowerLid = androidx.compose.ui.graphics.Path().apply {
                moveTo(startX, midY)
                cubicTo(0.30f * w, lowerCtrlY, 0.70f * w, lowerCtrlY, endX, midY)
            }
            drawPath(lowerLid, color, style = Stroke(strokePx, cap = StrokeCap.Round))

            if (openT > 0.04f) {
                val upperLid = androidx.compose.ui.graphics.Path().apply {
                    moveTo(startX, midY)
                    cubicTo(0.30f * w, upperCtrlY, 0.70f * w, upperCtrlY, endX, midY)
                }
                drawPath(upperLid, color, style = Stroke(strokePx, cap = StrokeCap.Round))

                val pupilR = w * 0.145f * openT
                drawCircle(
                    color = RedesignTokens.AccentYellow.copy(alpha = openT),
                    radius = pupilR,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = Stroke(strokePx)
                )
            }

            // 闭眼态：三根均匀细致的下垂睫毛，现代极简且辨识度极高
            if (closeT > 0.18f) {
                val lashT = ((closeT - 0.18f) / 0.82f).coerceIn(0f, 1f)
                val lashLen = 0.18f * h * lashT
                val lashAlpha = lashT * 0.92f
                val lashColor = color.copy(alpha = color.alpha * lashAlpha)

                // 中央睫毛
                val cStart = Offset(0.50f * w, 0.68f * h)
                val cEnd = Offset(0.50f * w, 0.68f * h + lashLen)
                drawLine(lashColor, cStart, cEnd, strokePx * 0.95f, StrokeCap.Round)

                // 左下睫毛
                val lStart = Offset(0.28f * w, 0.63f * h)
                val lEnd = Offset(0.28f * w - lashLen * 0.58f, 0.63f * h + lashLen * 0.84f)
                drawLine(lashColor, lStart, lEnd, strokePx * 0.95f, StrokeCap.Round)

                // 右下睫毛
                val rStart = Offset(0.72f * w, 0.63f * h)
                val rEnd = Offset(0.72f * w + lashLen * 0.58f, 0.63f * h + lashLen * 0.84f)
                drawLine(lashColor, rStart, rEnd, strokePx * 0.95f, StrokeCap.Round)
            }
        }
    }
}

@Composable
fun RedesignMonthlyHero(
    expenseMinor: Long,
    incomeMinor: Long,
    balanceMinor: Long,
    compact: Boolean,
    twoColumnMetrics: Boolean = false,
    stackSubMetrics: Boolean = false,
    embeddedInk: Boolean = false,
    modifier: Modifier = Modifier,
    dayGroups: List<PreviewDayGroup> = emptyList(),
    monthText: String = "",
    yearText: String = "",
    home: Boolean = false
) {
    val fonts = LocalPreviewFontSet.current
    val scale = LocalDensity.current.fontScale
    val reveal = LocalIncomeReveal.current ?: remember { mutableStateOf(false) }
    val amount = MoneyFormatter.formatDisplay(expenseMinor, includeSymbol = false)
    val narrow = stackSubMetrics
    val ink = if (narrow && !embeddedInk) RedesignTokens.InkPrimary else RedesignTokens.HeroCardInk
    val secondary = if (narrow && !embeddedInk) RedesignTokens.InkSecondary else RedesignTokens.HeroCardSecondary
    val digits = amount.length * scale
    val headline = when {
        narrow -> if (digits > 11) 19.sp else 29.sp
        digits > 17 -> 21.sp
        digits > 11 -> 29.sp
        compact -> 36.sp
        else -> 40.sp
    }
    val monthStartDay = LocalMonthStartDay.current
    val bars = remember(dayGroups, yearText, monthText, monthStartDay) {
        ledgerDays(yearText, monthText, dayGroups, monthStartDay)
    }
    val barDates = remember(yearText, monthText, monthStartDay) {
        ledgerDayDates(yearText, monthText, monthStartDay)
    }
    val externalBarsState = LocalHeroBarsState.current
    var localBarsExpanded by rememberSaveable { mutableStateOf(true) }
    val barsExpanded = externalBarsState?.first ?: localBarsExpanded
    val toggleBars: () -> Unit = externalBarsState?.second ?: { localBarsExpanded = !localBarsExpanded }
    val control = if (home) LocalHomeHero.current else null
    val showAssets = control?.netWorth == true
    val canCollapseBars = bars.isNotEmpty() && !narrow && !showAssets
    val cardClickSource = remember { MutableInteractionSource() }
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val key = (yearText.toIntOrNull() ?: 0) * 12 + (monthText.removeSuffix("月").toIntOrNull() ?: 0)
    val handleTargetAlpha = if (canCollapseBars && !barsExpanded) 1f else 0f
    val handleAlpha by animateFloatAsState(
        targetValue = handleTargetAlpha,
        animationSpec = FoldLedgerMotion.heroCollapseSpec(reduced, playback),
        label = "hero_handle_alpha"
    )
    val useStandaloneHeroBox = !narrow && !embeddedInk
    val heroShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.HeroRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("redesign_monthly_hero")
            .then(if (embeddedInk) Modifier else Modifier.monthSwipe())
            .then(
                if (!useStandaloneHeroBox) Modifier
                else Modifier.glassFinish(heroShape, GlassSurface.Summary)
            )
            .then(
                if (canCollapseBars) {
                    Modifier.clickable(
                        interactionSource = cardClickSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = if (barsExpanded) "收起每日支出图表" else "展开每日支出图表",
                        onClick = toggleBars
                    )
                } else Modifier
            )
    ) {
        if (useStandaloneHeroBox) {
            HeroCornerMascotLogo(
                compact = compact,
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        }
        val contentPadding = if (!useStandaloneHeroBox) Modifier
            else Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp)
        HeroContent(control, contentPadding, compact, narrow, embeddedInk) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (control != null) HeroTitle(false, control.toggle)
                    else Text("本月支出", fontFamily = fonts.sans, fontSize = 12.sp, color = secondary, fontWeight = FontWeight.Medium)
                    AnimatedContent(key to amount, transitionSpec = {
                        val sign = if (targetState.first >= initialState.first) 1 else -1
                        val ms = if (reduced) 0 else FoldLedgerMotion.AmountMs
                        (slideInVertically(FoldLedgerMotion.settle(ms)) { sign * it } + fadeIn(FoldLedgerMotion.settle(ms)))
                            .togetherWith(slideOutVertically(FoldLedgerMotion.settle(ms)) { -sign * it } +
                                fadeOut(FoldLedgerMotion.depart(ms))).using(SizeTransform(clip = true,
                                sizeAnimationSpec = { _, _ -> FoldLedgerMotion.settle(ms) }))
                    }, label = "month amount") { shown ->
                        SplitAmountText(
                            symbol = "¥", amountText = shown.second,
                            intStyle = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum", fontSize = headline, color = ink),
                            decStyle = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.Medium,
                                fontSize = headline * .60f, color = ink),
                            symbolStyle = TextStyle(fontFamily = fonts.numeric, fontWeight = FontWeight.Medium,
                                fontSize = headline * .52f, color = if (narrow && !embeddedInk) secondary else RedesignTokens.AccentYellow),
                            softWrap = true, maxLines = 3
                        )
                    }
                }
            }
            // 小眼睛移至「收入」左侧，远离右下角歪头 Logo；收入与结余在隐藏/显示态下共用固定行高
            val heroAssets = com.foldledger.app.ui.assets.LocalAssets.current
            val eyeScope = rememberCoroutineScope()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp, bottom = 5.dp, end = if (useStandaloneHeroBox) 48.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp)
            ) {
                PrivacyEye(reveal.value, secondary, "收入", "income_visibility", onDark = true) {
                    val nextVisible = !reveal.value
                    reveal.value = nextVisible
                    if (heroAssets != null) {
                        eyeScope.launch { heroAssets.repo.preferences { it.copy(hidden = !nextVisible) } }
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = if (narrow) 82.dp else 124.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("收入", fontFamily = fonts.sans, fontSize = 12.sp, color = secondary, maxLines = 1)
                    BillioPrivacyAmount(
                        revealed = reveal.value,
                        actualText = MoneyFormatter.formatDisplay(incomeMinor),
                        maskedText = "**",
                        color = secondary,
                        maskedColor = secondary.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("结余", fontFamily = fonts.sans, fontSize = 12.sp, color = secondary, maxLines = 1)
                    BillioPrivacyAmount(
                        revealed = reveal.value,
                        actualText = MoneyFormatter.formatDisplay(balanceMinor),
                        maskedText = "**",
                        color = secondary,
                        maskedColor = secondary.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            if (bars.isNotEmpty()) {
                AnimatedVisibility(
                    visible = barsExpanded || narrow,
                    enter = expandVertically(FoldLedgerMotion.heroExpandSpec(reduced, playback), expandFrom = Alignment.Top) +
                        fadeIn(FoldLedgerMotion.heroExpandSpec(reduced, playback)),
                    exit = shrinkVertically(FoldLedgerMotion.heroCollapseSpec(reduced, playback), shrinkTowards = Alignment.Top) +
                        fadeOut(FoldLedgerMotion.heroCollapseSpec(reduced, playback))
                ) {
                    DailyExpenseBars(
                        days = bars,
                        dates = barDates,
                        monthText = monthText,
                        compactHeight = if (embeddedInk) 28.dp else 24.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = 2.dp,
                                end = if (useStandaloneHeroBox) 54.dp else 0.dp
                            )
                    )
                }
            }
        }
        // 收起态提示横条叠在卡片底缘不参与高度流计算，彻底消除展开首帧突缩抽动
        if (canCollapseBars && (handleAlpha > 0.01f || !barsExpanded)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .graphicsLayer { alpha = handleAlpha }
                    .testTag("hero_bars_collapsed_handle")
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(RedesignTokens.HeroCardTrack)
                )
            }
        }
    }
}

/**
 * 嵌入黑色卡片右下角的歪头 Billio Logo：
 * 完全贴合右下角并被黑卡圆角裁切，展开/收起卡片时随外层 Box 底部平滑下移。
 */
@Composable
internal fun HeroCornerMascotLogo(
    compact: Boolean,
    modifier: Modifier = Modifier,
    clipRadius: Dp = FoldLedgerWorkspaceTokens.HeroRadius
) {
    val flight = LocalFlight.current
    androidx.compose.runtime.SideEffect { flight?.homeRadius = clipRadius }
    CornerFriend(compact, modifier)
}

internal val LocalMonthStartDay = androidx.compose.runtime.compositionLocalOf { 1 }

internal fun ledgerDayDates(yearText: String, monthText: String, firstDay: Int = 1): List<java.time.LocalDate> {
    val month = runCatching {
        java.time.YearMonth.of(yearText.toInt(), monthText.removeSuffix("月").toInt())
    }.getOrNull() ?: return emptyList()
    val (start, endExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(month, firstDay)
    val count = java.time.temporal.ChronoUnit.DAYS.between(start, endExclusive).toInt()
    return List(count) { start.plusDays(it.toLong()) }
}

internal fun ledgerDays(
    yearText: String,
    monthText: String,
    groups: List<PreviewDayGroup>,
    firstDay: Int = 1
): List<Long> {
    val month = runCatching {
        java.time.YearMonth.of(yearText.toInt(), monthText.removeSuffix("月").toInt())
    }.getOrNull() ?: return emptyList()
    val (start, endExclusive) = com.foldledger.app.core.model.BillingMonthCycle.bounds(month, firstDay)
    val count = java.time.temporal.ChronoUnit.DAYS.between(start, endExclusive).toInt()
    val values = MutableList(count) { 0L }
    for (group in groups) {
        val date = runCatching { java.time.LocalDate.parse(group.dateKey) }.getOrNull() ?: continue
        if (date.isBefore(start) || !date.isBefore(endExclusive)) continue
        val idx = java.time.temporal.ChronoUnit.DAYS.between(start, date).toInt()
        if (idx in values.indices) values[idx] = group.dayExpenseMinor
    }
    return values.takeIf { it.any { amount -> amount > 0 } }.orEmpty()
}

/**
 * 温和非线性柱高映射（65% 平方根压缩 + 35% 线性）：
 * 既保持单日大额峰值最醒目，又避免日常小额开销被大额碾压成看不清的平线。
 */
internal fun dailyBarVisualFraction(amountMinor: Long, peakMinor: Long): Float {
    if (amountMinor <= 0L || peakMinor <= 0L) return 0f
    val linear = (amountMinor.toDouble() / peakMinor.toDouble()).coerceIn(0.0, 1.0)
    return (0.65 * sqrt(linear) + 0.35 * linear).toFloat().coerceIn(0.10f, 1f)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyExpenseBars(
    days: List<Long>,
    dates: List<java.time.LocalDate> = emptyList(),
    monthText: String,
    compactHeight: Dp,
    modifier: Modifier
) {
    val peak = days.maxOrNull() ?: return
    if (peak <= 0L) return
    val peakDayIdx = remember(days, peak) { days.indexOf(peak) }
    val activeDaysCount = remember(days) { days.count { it > 0L }.coerceAtLeast(1) }
    val totalSpend = remember(days) { days.sum() }
    val activeDailyAvg = remember(totalSpend, activeDaysCount) { totalSpend / activeDaysCount }
    val fractions = remember(days, peak) {
        days.map { amount -> dailyBarVisualFraction(amount, peak) }
    }
    val avgFraction = remember(activeDailyAvg, peak) { dailyBarVisualFraction(activeDailyAvg, peak) }
    var inspectedIdx by remember(days) { mutableStateOf<Int?>(null) }
    val reduced = LocalReduceMotion.current
    val growth = remember { Animatable(1f) }
    val old = remember { arrayOf(days) }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    LaunchedEffect(days, reduced) {
        if (reduced) growth.snapTo(1f)
        else if (days != old[0]) {
            old[0] = days
            growth.snapTo(0f)
            growth.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.BarsMs))
        }
    }
    val captions = remember(inspectedIdx, days, dates, monthText, activeDailyAvg, peak, peakDayIdx) {
        val selected = inspectedIdx?.takeIf { it in days.indices }
        val crossMonth = dates.isNotEmpty() && dates.first().monthValue != dates.last().monthValue
        if (selected != null) {
            val d = dates.getOrNull(selected)
            val label = if (d != null) "${d.monthValue}月${d.dayOfMonth}日" else "${monthText}${selected + 1}日"
            listOf("$label · ${MoneyFormatter.formatDisplay(days[selected])}")
        } else {
            val peakDate = dates.getOrNull(peakDayIdx)
            val peakLabel = when {
                peakDate != null && crossMonth -> "${peakDate.monthValue}/${peakDate.dayOfMonth}最高"
                peakDate != null -> "${peakDate.dayOfMonth}日最高"
                else -> "${peakDayIdx + 1}日最高"
            }
            listOf(
                "$activeDaysCount 个消费日 · 日均 ${MoneyFormatter.formatDisplay(activeDailyAvg)}",
                "$peakLabel ${MoneyFormatter.formatDisplay(peak)}"
            )
        }
    }
    Column(
        modifier = modifier.testTag("hero_daily_bars_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(compactHeight)
                .reserveHorizontalSwipe().pointerInput(days) {
                    detectTapGestures { offset ->
                        if (size.width <= 0) return@detectTapGestures
                        val idx = ((offset.x / size.width.toFloat()) * days.size).toInt().coerceIn(days.indices)
                        inspectedIdx = if (inspectedIdx == idx) null else idx
                    }
                }
                .semantics {
                    contentDescription = "每日支出分布"
                }
        ) {
            val stride = size.width / days.size
            val width = (stride * .62f).coerceAtMost(5.dp.toPx())
            val curve = CornerRadius(width / 2f)
            // 日均虚线参考基线
            if (avgFraction > 0.08f) {
                val avgY = size.height - (avgFraction * size.height).coerceIn(2.dp.toPx(), size.height - 2.dp.toPx())
                drawLine(
                    color = RedesignTokens.HeroCardTrack,
                    start = Offset(0f, avgY),
                    end = Offset(size.width, avgY),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = dashEffect
                )
            }
            fractions.forEachIndexed { index, fraction ->
                val phase = (growth.value * 1.25f - index * .25f / days.size).coerceIn(0f, 1f)
                val height = if (days[index] == 0L) 1.5.dp.toPx() else (fraction * size.height).coerceAtLeast(3.dp.toPx()) * phase
                val isInspected = inspectedIdx == index
                val barColor = when {
                    isInspected -> RedesignTokens.AccentYellow
                    days[index] == 0L -> RedesignTokens.HeroCardInk.copy(alpha = .22f)
                    days[index] == peak && inspectedIdx == null -> RedesignTokens.AccentYellow
                    inspectedIdx != null -> RedesignTokens.HeroCardInk.copy(alpha = .45f)
                    else -> RedesignTokens.HeroCardInk.copy(alpha = .86f)
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(index * stride, size.height - height),
                    size = Size(width, height),
                    cornerRadius = curve
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val labelStyle = TextStyle(
                fontFamily = LocalPreviewFontSet.current.numeric,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = RedesignTokens.HeroCardInk.copy(alpha = 0.80f),
                fontFeatureSettings = "tnum"
            )
            captions.forEach { label ->
                Text(label, style = labelStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal val LocalBillRowDensity = compositionLocalOf { BillRowDensity.COMPACT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RedesignDayGroupPill(
    group: PreviewDayGroup,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val reveal = LocalIncomeReveal.current
    val density = LocalBillRowDensity.current
    val topPad = when (density) {
        BillRowDensity.COMPACT -> 11.dp
        BillRowDensity.STANDARD -> 14.dp
        BillRowDensity.WIDE -> 17.dp
    }
    val bottomPad = when (density) {
        BillRowDensity.COMPACT -> 5.dp
        BillRowDensity.STANDARD -> 6.dp
        BillRowDensity.WIDE -> 8.dp
    }
    // Search and report rows already show income. Only the home screen supplies a privacy switch.
    val visible = reveal?.value != false
    val showDayIncome = group.dayIncomeMinor > 0L
    val tailText = buildList {
        if (group.dayRefundMinor > 0L) add("退款 ${PreviewSampleData.formatAmount(group.dayRefundMinor)}")
        if (group.dayExpenseMinor > 0L) add("支出 ${PreviewSampleData.formatAmount(group.dayExpenseMinor)}")
    }

    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = topPad, bottom = bottomPad),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text("${group.dateLabel} ${group.weekdayLabel}", fontFamily = fonts.sans, fontSize = 13.sp,
            color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(end = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (showDayIncome) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "收",
                        fontFamily = fonts.sans,
                        fontSize = 11.5.sp,
                        color = RedesignTokens.InkSecondary
                    )
                    BillioPrivacyAmount(
                        revealed = visible,
                        actualText = PreviewSampleData.formatAmount(group.dayIncomeMinor),
                        maskedText = "••••",
                        color = RedesignTokens.InkSecondary,
                        maskedColor = RedesignTokens.InkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
            }
            tailText.forEach { total ->
                Text(
                    text = total,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontFeatureSettings = "tnum",
                        fontSize = 11.5.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        color = RedesignTokens.InkSecondary
                    )
                )
            }
        }
    }
}

@Composable
fun RedesignTransactionRow(
    item: PreviewTransaction,
    isSelected: Boolean = false,
    compact: Boolean = false,
    onClick: (() -> Unit)? = {},
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val reveal = LocalIncomeReveal.current
    val masked = item.type == TransactionType.INCOME && !item.isRefundCredit && reveal?.value == false
    val category = item.subCategory?.trim()?.takeIf { it.isNotBlank() }
        ?: item.primaryCategory.trim().ifEmpty { "未分类" }
    val note = item.note.trim().takeUnless { masked || it.isBlank() }
    val categoryTitle = if (item.isRefundCredit) "退款到账" else note ?: category
    val claim = com.foldledger.app.ui.reimbursement.LocalClaims.current.byId[item.id]
    val claimNote = claim?.record?.note?.trim()?.takeUnless { masked || it.isBlank() || it == categoryTitle }
    val showTime = reveal != null
    val detail = remember(item, masked, showTime) {
        listOfNotNull(
            if (item.isRefundCredit) note else if (note != null) category else item.primaryCategory.trim(),
            item.assetName?.trim()?.takeUnless { masked || it.isBlank() },
            item.timeText.takeIf { showTime && it.isNotBlank() }
        ).filter { it.isNotBlank() && it != categoryTitle }.distinct().joinToString(" · ")
    }
    val amountPrefix = if (item.type == TransactionType.INCOME) "+" else "-"
    val amountColor = when {
        masked -> RedesignTokens.InkMuted
        !item.includeInTotals -> RedesignTokens.InkSecondary
        item.type == TransactionType.INCOME -> RedesignTokens.IncomeGreen
        else -> RedesignTokens.InkPrimary
    }

    val density = LocalBillRowDensity.current
    val rowMinHeight = when (density) {
        BillRowDensity.COMPACT -> FoldLedgerWorkspaceTokens.RowMin
        BillRowDensity.STANDARD -> 58.dp
        BillRowDensity.WIDE -> 68.dp
    }
    val rowVerticalPadding = when (density) {
        BillRowDensity.COMPACT -> 6.dp
        BillRowDensity.STANDARD -> 10.dp
        BillRowDensity.WIDE -> 14.dp
    }
    val rowTextGap = when (density) {
        BillRowDensity.COMPACT -> 1.dp
        BillRowDensity.STANDARD -> 2.5.dp
        BillRowDensity.WIDE -> 4.dp
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = rowMinHeight)
            .then(if (reveal == null) Modifier.clip(FoldLedgerWorkspaceTokens.InsetShape) else Modifier)
            .background(if (isSelected) RedesignTokens.AccentYellowSoft else Color.Transparent)
            .then(if (onClick != null) Modifier.ledgerRowPress(onClick) else Modifier)
            .padding(horizontal = FoldLedgerWorkspaceTokens.RowInset, vertical = rowVerticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.foldledger.app.ui.ledger.TransactionIconBadge(item, FoldLedgerWorkspaceTokens.RowIcon)
        Spacer(modifier = Modifier.width(9.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(rowTextGap)
        ) {
            Text(
                text = categoryTitle,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = RedesignTokens.InkPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (claimNote != null) {
                Text(claimNote, color = RedesignTokens.InkSecondary, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!item.includeInTotals) {
                Text("不计收支", color = RedesignTokens.InkSecondary, fontFamily = fonts.sans,
                    fontWeight = FontWeight.Medium, fontSize = 11.sp)
            }
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = RedesignTokens.InkSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val isPrivacyControlled = item.type == TransactionType.INCOME && !item.isRefundCredit && reveal != null
            val formattedAmount = remember(item.amountMinor, amountPrefix) {
                "$amountPrefix${MoneyFormatter.formatDisplay(item.amountMinor, false)}"
            }
            val refundedMinor = if (item.type == TransactionType.EXPENSE && item.netMinor != null && item.netMinor < item.amountMinor) {
                item.amountMinor - item.netMinor
            } else 0L
            val amountFontSize = if (item.amountMinor > 999_999_999L) 13.sp else 16.sp
            if (isPrivacyControlled) {
                BillioPrivacyAmount(
                    revealed = !masked,
                    actualText = formattedAmount,
                    maskedText = "••••",
                    color = if (!item.includeInTotals) RedesignTokens.InkSecondary else RedesignTokens.IncomeGreen,
                    maskedColor = RedesignTokens.InkMuted,
                    fontSize = amountFontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            } else {
                Text(
                    text = formattedAmount,
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.Medium,
                        fontSize = amountFontSize,
                        color = amountColor,
                        fontFeatureSettings = "tnum",
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    ),
                    maxLines = 3
                )
                // 某笔支出账单发生退款时，同一账单行同时展示原支出数字与绿色退款收入数字
                if (claim != null) {
                    com.foldledger.app.ui.reimbursement.ClaimStatus(claim.record.status)
                } else if (refundedMinor > 0L) {
                    Text(
                        text = "+${MoneyFormatter.formatDisplay(refundedMinor, false)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = RedesignTokens.IncomeGreen,
                            fontFeatureSettings = "tnum",
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        ),
                        maxLines = 1
                    )
                }
            }
            if (reveal == null && item.timeText.isNotBlank()) {
                Text(item.timeText, fontSize = 11.sp, fontFamily = fonts.numeric, color = RedesignTokens.InkSecondary)
            }
        }
    }
}

@Composable
internal fun RedesignNavigationItem(
    index: Int,
    label: String,
    icon: PreviewIconKey,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    movingIndicator: Boolean = false,
    feedback: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    // 底部与侧边导航切换去除手指按压变灰反馈，使用统一 B 类双色描边小图标
    val tint = if (selected) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .foldInteractionLayer(source)
            .then(if (selected && !movingIndicator) Modifier.glassSelection(compact = true, shape = FoldLedgerWorkspaceTokens.ControlShape) else Modifier)
            .selectable(selected, source, indication = null, role = Role.Tab, onClick = onClick)
            .testTag("redesign_nav_item_$index")
            .then(feedback)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BillioNavIcon(
            tabIndex = index,
            selected = selected,
            size = FoldLedgerWorkspaceTokens.DockGlyph + 2.dp,
            modifier = Modifier.foldNavigationGlyph(selected)
        )
        Text(label, fontFamily = LocalPreviewFontSet.current.sans, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 10.sp, lineHeight = 12.sp, color = tint, maxLines = 1)

    }
}

internal fun redesignDestinations(withSubscriptions: Boolean) = buildList {
    add(Triple(0, "账单", PreviewIconKey.LEDGER))
    if (withSubscriptions) add(Triple(INSIGHTS_TAB, "洞察", PreviewIconKey.INSIGHTS))
    add(Triple(1, "统计", PreviewIconKey.STATS))
    add(Triple(2, "管理", PreviewIconKey.GRID))
}

@Composable
fun RedesignBottomNavBar(
    selectedTabIndex: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    onAddClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    withSubscriptions: Boolean = false,
    hideFab: Boolean = false,
    onFabBounds: ((Rect) -> Unit)? = null,
    backdrop: GraphicsLayer? = null,
    bottomInset: Dp = 0.dp
) {
    val tabs = remember(withSubscriptions) { redesignDestinations(withSubscriptions) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .glassDock(backdrop, bottomInset + 6.dp)
            .padding(horizontal = 5.dp, vertical = 4.dp)
    ) {
        val index = tabs.indexOfFirst { it.first == selectedTabIndex ||
            (it.first == INSIGHTS_TAB && selectedTabIndex == SUBSCRIPTIONS_TAB) }.coerceAtLeast(0)
        val narrow = maxWidth < 348.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (liquidPreview) {
                LiquidGlassTrack(tabs.size, index, Modifier.weight(1f).padding(vertical = 4.dp), navigation = true,
                    onSelect = { onSelectTab(tabs[it].first) }) { i, cell, feedback ->
                    val (id, label, icon) = tabs[i]
                    RedesignNavigationItem(id, label, icon, i == index, { onSelectTab(id) },
                        cell, movingIndicator = true, feedback = feedback)
                }
            } else {
                val position = animateFloatAsState(index.toFloat(), if (LocalReduceMotion.current)
                    androidx.compose.animation.core.snap() else FoldLedgerMotion.dockSpring(), label = "dock selection")
                Row(
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp).selectableGroup()
                        .glassSelection(tabs.size, index, position, shape = FoldLedgerWorkspaceTokens.PillShape),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { (idx, label, iconKey) ->
                        RedesignNavigationItem(idx, label, iconKey, (idx == selectedTabIndex || idx == INSIGHTS_TAB && selectedTabIndex == SUBSCRIPTIONS_TAB),
                            onClick = { onSelectTab(idx) }, modifier = Modifier.weight(1f), movingIndicator = true)
                    }
                }
            }
            Spacer(modifier = Modifier.width(if (narrow) 4.dp else 8.dp))
            if (LocalFlight.current != null) {
                AiEntry(if (narrow) 48.dp else 56.dp)
                Spacer(Modifier.width(if (narrow) 5.dp else 9.dp))
            }
            RedesignQuickAction(
                onAddClick,
                Modifier
                    .onGloballyPositioned { coords -> onFabBounds?.invoke(coords.boundsInWindow()) }
                    .graphicsLayer { alpha = if (hideFab) 0f else 1f }
                    .testTag("redesign_add_btn"),
                22.dp
            )
        }
    }
}


@Composable
private fun RedesignQuickAction(
    onClick: () -> Unit,
    modifier: Modifier,
    iconSize: Dp,
    buttonSize: Dp = 56.dp,
    isExpanded: Boolean = false
) {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val rotationTarget = if (isExpanded) 45f else 0f
    val iconRotation by animateFloatAsState(
        targetValue = rotationTarget,
        animationSpec = FoldLedgerMotion.fabRotationSpec(reduced, playback),
        label = "quick_action_fab_rotation"
    )
    Box(
        modifier
            .requiredSize(buttonSize)
            .then(if (isExpanded) Modifier.clip(CircleShape)
                .background(com.foldledger.app.core.designsystem.GlassPalette.panel)
                .clickable(role = Role.Button, onClick = onClick)
            else Modifier.foldLedgerActionSurface(onClick, shape = CircleShape)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = previewIcon(PreviewIconKey.ADD),
            contentDescription = if (isExpanded) "关闭记账" else "记一笔",
            tint = if (isExpanded) RedesignTokens.InkPrimary else RedesignTokens.OnAccentYellow,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { rotationZ = iconRotation }
        )
    }
}

@Composable
fun RedesignNavigationRail(
    railSide: NavRailSide,
    topCutoutClearanceDp: Dp = 0.dp,
    selectedTabIndex: Int = 0,
    isEntryActive: Boolean = false,
    onSelectTab: (Int) -> Unit = {},
    onAddClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    showAdd: Boolean = true,
    withSubscriptions: Boolean = false
) {
    val items = remember(withSubscriptions) { redesignDestinations(withSubscriptions) }

    val outerPadding = if (railSide == NavRailSide.RIGHT) {
        PaddingValues(
            top = RedesignSpacing.OuterVertical + topCutoutClearanceDp,
            bottom = RedesignSpacing.OuterVertical,
            start = 0.dp,
            end = RedesignSpacing.OuterHorizontal
        )
    } else {
        PaddingValues(
            top = RedesignSpacing.OuterVertical + topCutoutClearanceDp,
            bottom = RedesignSpacing.OuterVertical,
            start = RedesignSpacing.OuterHorizontal,
            end = 0.dp
        )
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .navigationBarsPadding()
            .padding(outerPadding)
    ) {
        Column(
            modifier = Modifier
                .width(RedesignSpacing.NavRailWidth)
                .fillMaxHeight()
                .testTag("redesign_nav_rail")
                .glassDock()
                .padding(vertical = 14.dp, horizontal = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            val scroll = rememberScrollState()
            val rail = Modifier.weight(1f, fill = false).verticalScroll(scroll)
            if (liquidPreview) {
                val index = items.indexOfFirst { it.first == selectedTabIndex ||
                    (it.first == INSIGHTS_TAB && selectedTabIndex == SUBSCRIPTIONS_TAB) }.coerceAtLeast(0)
                LiquidGlassTrack(items.size, index, rail, vertical = true, navigation = true, showSelection = !isEntryActive,
                    allowDrag = scroll.maxValue == 0,
                    onSelect = { onSelectTab(items[it].first) }) { i, cell, feedback ->
                    val (id, label, icon) = items[i]
                    RedesignNavigationItem(id, label, icon, i == index && !isEntryActive, { onSelectTab(id) },
                        cell, movingIndicator = true, feedback = feedback)
                }
            } else Column(
                modifier = rail.selectableGroup(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { (idx, label, iconKey) ->
                    RedesignNavigationItem(idx, label, iconKey, (idx == selectedTabIndex || idx == INSIGHTS_TAB && selectedTabIndex == SUBSCRIPTIONS_TAB) && !isEntryActive,
                        onClick = { onSelectTab(idx) }, modifier = Modifier.fillMaxWidth())
                }
            }

            val reduced = LocalReduceMotion.current
            val duration = FoldLedgerMotion.PANEL_ENTER_MS * LocalMotionPlayback.current
            androidx.compose.animation.AnimatedVisibility(
                visible = showAdd,
                enter = if (reduced) androidx.compose.animation.EnterTransition.None else
                    androidx.compose.animation.scaleIn(FoldLedgerMotion.settle(duration)),
                exit = if (reduced) androidx.compose.animation.ExitTransition.None else
                    androidx.compose.animation.scaleOut(FoldLedgerMotion.settle(duration))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!isEntryActive && LocalFlight.current != null) AiEntry(52.dp)
                RedesignQuickAction(
                    onClick = onAddClick,
                    modifier = Modifier
                        .testTag("redesign_rail_add_btn"),
                    iconSize = 21.dp,
                    buttonSize = 52.dp,
                    isExpanded = isEntryActive
                )
                }
            }
        }
    }
}
