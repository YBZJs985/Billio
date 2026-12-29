package com.foldledger.app.ui.components

import android.provider.Settings
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

/** Shared timing for immediate press, directional changes and spatially anchored panels. */
object FoldLedgerMotion {
    internal val FeatureSettleMillis = 360
    internal val FeatureReturnMillis = 260
    internal val RunwayEnterMillis = 680
    internal val RunwayChangeMillis = 420
    internal val ForecastEnterMillis = 620
    internal val ForecastChangeMillis = 420

    const val PRESS_MS = 75
    const val MICRO_MS = 160
    const val PANEL_ENTER_MS = 210
    const val PANEL_EXIT_MS = 125
    const val CHART_MS = 520
    internal const val AmountMs = 240
    internal const val BarsMs = 320
    internal const val InsertMs = 900
    internal const val FocusInMs = 440
    internal const val FocusOutMs = 310
    internal const val MonthOpenMs = 310
    internal const val MonthCloseMs = 210
    internal const val QuickOpenMs = 300
    internal const val DetailOpenMs = 280
    private const val MonthStart = .18f
    private const val DockDamping = .8f
    internal object LiquidMotionTokens {
        const val Resistance = .22f
        const val Stretch = .12f
        fun press() = spring<Float>(dampingRatio = .68f, stiffness = 900f, visibilityThreshold = .002f)
        fun settle() = spring<Float>(dampingRatio = .72f, stiffness = 520f, visibilityThreshold = .002f)
    }
    internal fun dockSpring() = spring<Float>(dampingRatio = DockDamping, stiffness = 600f)
    internal val MonthEase = CubicBezierEasing(MonthStart, .7f, .1f, 1f)
    internal const val InstantMs = 0
    internal const val SelectionMs = 145
    internal const val PeriodMs = 150
    internal const val DEST_ENTER_MS = 220
    internal const val DEST_EXIT_MS = 95
    internal const val STEP_ENTER_MS = 210
    internal const val STEP_EXIT_MS = 100
    internal const val DEST_SCALE_INIT = 0.988f
    internal const val DIALOG_SCALE_INIT = 0.96f
    internal const val DIALOG_SCALE_EXIT = 0.975f
    internal const val TACTILE_PRESS_SCALE = 0.975f
    internal const val DEST_OFFSET_DIVISOR = 28
    internal const val STEP_OFFSET_DIVISOR = 16
    private const val SHEET_OFFSET_DIVISOR = 7
    private const val DIALOG_OFFSET_DIVISOR = 24
    private const val MENU_ENTER_MS = 155
    private const val MENU_EXIT_MS = 100

    private const val FAST_OUT_X = .16f
    private const val TAIL_X = .3f
    private const val END = 1f
    val StandardEasing = CubicBezierEasing(FAST_OUT_X, END, TAIL_X, END)
    private const val ExitStart = .4f
    val ExitEasing = CubicBezierEasing(ExitStart, 0f, 1f, 1f)
    private const val SlowFastStartX = 0.45f
    private const val SlowFastEndX = 0.55f
    private const val Zero = 0f
    private const val FlightIn = 0.42f
    private const val FlightOut = 0.38f
    private const val FlightMillis = 440
    internal val flightCurve = CubicBezierEasing(FlightIn, Zero, FlightOut, END)
    internal fun focusRamp(active: Boolean, reduced: Boolean, playback: Int) = tween<Float>(
        if (reduced) InstantMs else (if (active) FocusInMs else FocusOutMs) * playback,
        easing = androidx.compose.animation.core.LinearEasing
    )

    internal fun <T> flight() = tween<T>(FlightMillis, easing = flightCurve)
    val SlowFastSlowEasing = CubicBezierEasing(SlowFastStartX, Zero, SlowFastEndX, END)
    internal const val HeroExpandMs = 320
    internal const val HeroCollapseMs = 280
    internal const val CornerRevealEnterMs = 320
    internal const val CornerRevealExitMs = 250
    internal const val FabRotateMs = 280

    internal fun <T> settle(ms: Int) = tween<T>(ms, easing = StandardEasing)
    internal fun <T> depart(ms: Int) = tween<T>(ms, easing = ExitEasing)
    internal fun <T> slowFastSlow(ms: Int) = tween<T>(ms, easing = SlowFastSlowEasing)
    internal fun <T> heroExpandSpec(reduced: Boolean, playback: Int = 1) =
        slowFastSlow<T>(if (reduced) InstantMs else HeroExpandMs * playback)
    internal fun <T> heroCollapseSpec(reduced: Boolean, playback: Int = 1) =
        slowFastSlow<T>(if (reduced) InstantMs else HeroCollapseMs * playback)
    internal fun <T> cornerRevealSpec(opening: Boolean, reduced: Boolean, playback: Int = 1) =
        if (reduced) tween<T>(InstantMs)
        else if (opening) settle<T>(CornerRevealEnterMs * playback)
        else slowFastSlow<T>(CornerRevealExitMs * playback)
    internal fun <T> fabRotationSpec(reduced: Boolean, playback: Int = 1) =
        if (reduced) tween<T>(InstantMs)
        else slowFastSlow<T>(FabRotateMs * playback)

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 620f
    )

    fun <T> emphasizedSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = 460f
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessLow
    )

    fun scrimEnter(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) EnterTransition.None
        else fadeIn(tween(durationMillis = MICRO_MS, easing = StandardEasing))

    fun scrimExit(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) ExitTransition.None
        else fadeOut(tween(durationMillis = PANEL_EXIT_MS, easing = ExitEasing))

    fun dialogEnter(reduceMotion: Boolean, playback: Int = 1): EnterTransition =
        if (reduceMotion) EnterTransition.None
        else slideInVertically(settle(PANEL_ENTER_MS * playback)) { it / DIALOG_OFFSET_DIVISOR } +
            scaleIn(
                initialScale = DIALOG_SCALE_INIT,
                animationSpec = settle(PANEL_ENTER_MS * playback)
            ) +
            fadeIn(settle(PANEL_ENTER_MS * playback))

    fun dialogExit(reduceMotion: Boolean, playback: Int = 1): ExitTransition =
        if (reduceMotion) ExitTransition.None
        else slideOutVertically(depart(PANEL_EXIT_MS * playback)) { it / DIALOG_OFFSET_DIVISOR } +
            scaleOut(
                targetScale = DIALOG_SCALE_EXIT,
                animationSpec = depart(PANEL_EXIT_MS * playback)
            ) +
            fadeOut(depart(PANEL_EXIT_MS * playback))

    fun sheetEnter(reduceMotion: Boolean, playback: Int = 1): EnterTransition =
        if (reduceMotion) EnterTransition.None
        else slideInVertically(
            initialOffsetY = { it / SHEET_OFFSET_DIVISOR },
            animationSpec = settle(DetailOpenMs * playback)
        ) + fadeIn(settle(MICRO_MS * playback))

    fun sheetExit(reduceMotion: Boolean, playback: Int = 1): ExitTransition =
        if (reduceMotion) ExitTransition.None
        else slideOutVertically(
            targetOffsetY = { it / SHEET_OFFSET_DIVISOR },
            animationSpec = depart(PANEL_EXIT_MS * playback)
        ) + fadeOut(depart(PANEL_EXIT_MS * playback))

    fun bottomBarEnter(reduceMotion: Boolean, playback: Int = 1): EnterTransition =
        if (reduceMotion) EnterTransition.None
        else slideInVertically(
            initialOffsetY = { it },
            animationSpec = settle(PANEL_ENTER_MS * playback)
        ) + fadeIn(settle(MICRO_MS * playback))

    fun bottomBarExit(reduceMotion: Boolean, playback: Int = 1): ExitTransition =
        if (reduceMotion) ExitTransition.None
        else slideOutVertically(
            targetOffsetY = { it },
            animationSpec = depart(PANEL_EXIT_MS * playback)
        ) + fadeOut(depart(PANEL_EXIT_MS * playback))

    fun menuEnter(
        reduceMotion: Boolean,
        origin: TransformOrigin = TransformOrigin(1f, 0f),
        playback: Int = 1
    ): EnterTransition =
        if (reduceMotion) EnterTransition.None
        else fadeIn(settle(MENU_ENTER_MS * playback)) +
            scaleIn(
                initialScale = 0.965f,
                transformOrigin = origin,
                animationSpec = settle(MENU_ENTER_MS * playback)
            )

    fun menuExit(
        reduceMotion: Boolean,
        origin: TransformOrigin = TransformOrigin(1f, 0f),
        playback: Int = 1
    ): ExitTransition =
        if (reduceMotion) ExitTransition.None
        else fadeOut(depart(MENU_EXIT_MS * playback)) +
            scaleOut(
                targetScale = 0.98f,
                transformOrigin = origin,
                animationSpec = depart(MENU_EXIT_MS * playback)
            )

    internal fun discloseEnter(playback: Int): EnterTransition =
        expandVertically(settle(PANEL_ENTER_MS * playback), expandFrom = Alignment.Top) +
            fadeIn(settle(MICRO_MS * playback))

    internal fun discloseExit(playback: Int): ExitTransition =
        shrinkVertically(depart(PANEL_EXIT_MS * playback), shrinkTowards = Alignment.Top) +
            fadeOut(depart(PANEL_EXIT_MS * playback))
}

val LocalReduceMotion = compositionLocalOf { false }

/**
 * 读取系统动画缩放比例，当系统关闭动画（scale == 0f）时自动开启减动效模式。
 */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val setting = Settings.Global.ANIMATOR_DURATION_SCALE
    val reduced = remember(resolver) { mutableStateOf(Settings.Global.getFloat(resolver, setting, 1f) <= 0f) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced.value = Settings.Global.getFloat(resolver, setting, 1f) <= 0f
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(setting), false, observer)
        observer.onChange(false)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced.value
}

/**
 * 统一按钮/控制件按压微缩与弹性回弹反馈，支持减动效模式自动降级。
 */
fun Modifier.foldTactilePress(
    interactionSource: MutableInteractionSource,
    targetScale: Float? = null,
    enabled: Boolean = true
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    val feedback = LocalFoldLedgerAppearance.current.feedback
    if (!enabled || reduceMotion) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) {
            targetScale ?: feedback?.scale ?: 0.965f
        } else 1f,
        animationSpec = if (pressed) {
            tween(
                durationMillis = (feedback?.duration(feedback.pressMs) ?: FoldLedgerMotion.PRESS_MS) * playback,
                easing = FoldLedgerMotion.StandardEasing
            )
        } else if (playback != 1) {
            FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS * playback)
        } else if (feedback == null) {
            FoldLedgerMotion.snappySpring()
        } else if (feedback.springRelease && feedback.timeMultiplier == 1f) {
            spring(dampingRatio = feedback.damping, stiffness = feedback.stiffness)
        } else {
            tween(feedback.duration(feedback.releaseMs), easing = FoldLedgerMotion.StandardEasing)
        },
        label = "fold_tactile_press"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * 分段选项只标出当前位置，保留原有的选中语义与位移反馈。
 */
internal fun Modifier.selectionMark(visible: Boolean = true) = if (!visible) this else drawBehind {
    val half = minOf(11.dp.toPx(), size.width * .25f)
    val y = size.height - 2.dp.toPx()
    drawLine(RedesignTokens.AccentYellow, Offset(center.x - half, y), Offset(center.x + half, y),
        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
}

@Composable
fun FoldLedgerSegmentedPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    selectedWeight: FontWeight = FontWeight.Medium,
    liquid: Boolean = false
) {
    if (options.isEmpty()) return
    if (liquidPreview) {
        LiquidGlassSegmentedControl(options, selectedIndex, onSelect, modifier, height, selectedWeight)
        return
    }
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val reduceMotion = LocalReduceMotion.current
    val shape = FoldLedgerWorkspaceTokens.ControlShape

    BoxWithConstraints(modifier = modifier.height(height)
        .glassFinish(FoldLedgerWorkspaceTokens.PillShape, GlassSurface.Control)) {
        val segmentWidth = maxWidth / options.size
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * safeIndex,
            animationSpec = if (reduceMotion) {
                tween(0)
            } else {
                FoldLedgerMotion.snappySpring()
            },
            label = "segmented_pill_offset"
        )

        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .glassSelection(shape = FoldLedgerWorkspaceTokens.PillShape)
        )

        Row(modifier = Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { index, label ->
                val isSelected = index == safeIndex
                val interactionSource = remember(index) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .foldInteractionLayer(interactionSource)
                        .selectable(
                            selected = isSelected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { if (index != safeIndex) onSelect(index) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) maxOf(selectedWeight, FontWeight.SemiBold) else FontWeight.Normal,
                        color = if (isSelected) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
