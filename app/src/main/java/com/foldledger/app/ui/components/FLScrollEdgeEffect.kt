package com.foldledger.app.ui.components

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * 外屏底部悬浮导航栏（或侧栏模式系统手势栏）实时占高，供主页面滚动容器补充末尾安全留白与边缘过渡偏移，
 * 确保滚到底时最后一条记录完整离开遮挡区并可正常点击。
 */
internal val LocalFLBottomBarHeight = compositionLocalOf { 0.dp }

/**
 * 当前主界面是否处于外屏悬浮底部导航栏模式；用于区分“延伸入悬浮底栏下方”与“普通贴边手势区”。
 */
internal val LocalFLHasBottomNavChrome = compositionLocalOf { false }

/**
 * 计算给 [Modifier.flScrollEdgeEffect] 使用的有效底部遮挡终点偏移。
 * 列表末尾 `contentPadding` 仍保留完整 `bottomOverlay` 确保末项可达；但渲染模糊的消失边界允许向下侵入
 * 悬浮底栏上沿（或视口手势区），让内容实实在在滑入下方容器边线后再柔和模糊融入，避免过早压缩阅读区。
 */
internal fun flEffectiveBottomEdgeOcclusion(
    bottomOverlay: Dp,
    hasFloatingBottomChrome: Boolean
): Dp {
    val intrusion = if (hasFloatingBottomChrome) {
        FLScrollEdgeTokens.Default.bottomNavIntrusion
    } else {
        FLScrollEdgeTokens.Default.edgeViewportIntrusion
    }
    return (bottomOverlay - intrusion).coerceAtLeast(0.dp)
}

/**
 * 计算给 [Modifier.flScrollEdgeEffect] 使用的有效顶部遮挡终点偏移。
 * 列表顶部 `contentPadding` 仍保留完整顶栏高度确保静止时首张卡片完全露出；
 * 滚动后允许卡片继续上滑侵入顶栏底边以下 `topChromeIntrusion`，进入控件下方再渐进模糊消隐。
 */
internal fun flEffectiveTopEdgeOcclusion(topOverlay: Dp): Dp {
    return (topOverlay - FLScrollEdgeTokens.Default.topChromeIntrusion).coerceAtLeast(0.dp)
}

/**
 * 滚动边缘启用方位配置，仅在确实被外部容器/操作栏/视口边界遮挡的一侧开启。
 */
@Immutable
data class FLScrollEdgeSides(
    val top: Boolean = false,
    val bottom: Boolean = false,
    val start: Boolean = false,
    val end: Boolean = false
) {
    val any: Boolean get() = top || bottom || start || end

    companion object {
        val None = FLScrollEdgeSides(top = false, bottom = false)
        val Vertical = FLScrollEdgeSides(top = true, bottom = true)
        val TopOnly = FLScrollEdgeSides(top = true, bottom = false)
        val BottomOnly = FLScrollEdgeSides(top = false, bottom = true)
        val Horizontal = FLScrollEdgeSides(top = false, bottom = false, start = true, end = true)
    }
}

/**
 * 对纵向 [ScrollState] 滚动容器应用渐进式边缘模糊消隐。
 * 仅在 `sides` 指定且对应边缘存在实际未露出的滚动溢出时平滑激活；全禁用或静止到边后零额外开销。
 */
fun Modifier.flScrollEdgeEffect(
    scrollState: ScrollState,
    sides: FLScrollEdgeSides = FLScrollEdgeSides.BottomOnly,
    fadeDistance: Dp = FLScrollEdgeTokens.Default.fadeDistance,
    blurRadius: Dp = FLScrollEdgeTokens.Default.blurRadius,
    topOccludedPadding: Dp = 0.dp,
    bottomOccludedPadding: Dp = 0.dp,
    enableBlur: Boolean = true
): Modifier {
    if (!sides.any) return this
    return composed {
        val fadePx = with(LocalDensity.current) { fadeDistance.toPx().coerceAtLeast(1f) }
        val topFactor by remember(scrollState, sides.top, fadePx) {
            derivedStateOf {
                if (!sides.top || !scrollState.canScrollBackward) 0f
                else (scrollState.value / fadePx).coerceIn(0f, 1f)
            }
        }
        val bottomFactor by remember(scrollState, sides.bottom, fadePx) {
            derivedStateOf {
                if (!sides.bottom || !scrollState.canScrollForward) 0f
                else {
                    val remaining = (scrollState.maxValue - scrollState.value).coerceAtLeast(0)
                    (remaining / fadePx).coerceIn(0f, 1f)
                }
            }
        }
        flScrollEdgeEffectCore(
            topFactor = { topFactor },
            bottomFactor = { bottomFactor },
            startFactor = { 0f },
            endFactor = { 0f },
            fadeDistance = fadeDistance,
            blurRadius = blurRadius,
            topOccludedPadding = topOccludedPadding,
            bottomOccludedPadding = bottomOccludedPadding,
            enableBlur = enableBlur
        )
    }
}

/**
 * 对横向 [ScrollState] 滚动容器应用左右边缘渐隐（默认采用纯平滑淡出，不糊字）。
 */
fun Modifier.flHorizontalScrollEdgeEffect(
    scrollState: ScrollState,
    fadeDistance: Dp = FLScrollEdgeTokens.Default.horizontalFadeDistance,
    blurRadius: Dp = FLScrollEdgeTokens.Default.modalBlurRadius,
    enableBlur: Boolean = false
): Modifier = composed {
    val fadePx = with(LocalDensity.current) { fadeDistance.toPx().coerceAtLeast(1f) }
    val startFactor by remember(scrollState, fadePx) {
        derivedStateOf {
            if (!scrollState.canScrollBackward) 0f
            else (scrollState.value / fadePx).coerceIn(0f, 1f)
        }
    }
    val endFactor by remember(scrollState, fadePx) {
        derivedStateOf {
            if (!scrollState.canScrollForward) 0f
            else ((scrollState.maxValue - scrollState.value).coerceAtLeast(0) / fadePx).coerceIn(0f, 1f)
        }
    }
    flScrollEdgeEffectCore(
        topFactor = { 0f },
        bottomFactor = { 0f },
        startFactor = { startFactor },
        endFactor = { endFactor },
        fadeDistance = fadeDistance,
        blurRadius = blurRadius,
        topOccludedPadding = 0.dp,
        bottomOccludedPadding = 0.dp,
        enableBlur = enableBlur
    )
}

/**
 * 对 [LazyListState] 滚动列表应用渐进式边缘模糊消隐。
 */
fun Modifier.flScrollEdgeEffect(
    listState: LazyListState,
    sides: FLScrollEdgeSides = FLScrollEdgeSides.BottomOnly,
    fadeDistance: Dp = FLScrollEdgeTokens.Default.fadeDistance,
    blurRadius: Dp = FLScrollEdgeTokens.Default.blurRadius,
    topOccludedPadding: Dp = 0.dp,
    bottomOccludedPadding: Dp = 0.dp,
    enableBlur: Boolean = true
): Modifier {
    if (!sides.any) return this
    return composed {
        val fadePx = with(LocalDensity.current) { fadeDistance.toPx().coerceAtLeast(1f) }
        val topFactor by remember(listState, sides.top, fadePx) {
            derivedStateOf {
                if (!sides.top || !listState.canScrollBackward) 0f
                else if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
            }
        }
        val bottomFactor by remember(listState, sides.bottom, fadePx) {
            derivedStateOf {
                if (!sides.bottom || !listState.canScrollForward) 0f
                else {
                    val info = listState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    if (last == null || last.index < info.totalItemsCount - 1) 1f
                    else {
                        val overflow = (last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)).coerceAtLeast(0)
                        (overflow / fadePx).coerceIn(0f, 1f)
                    }
                }
            }
        }
        flScrollEdgeEffectCore(
            topFactor = { topFactor },
            bottomFactor = { bottomFactor },
            startFactor = { 0f },
            endFactor = { 0f },
            fadeDistance = fadeDistance,
            blurRadius = blurRadius,
            topOccludedPadding = topOccludedPadding,
            bottomOccludedPadding = bottomOccludedPadding,
            enableBlur = enableBlur
        )
    }
}

/**
 * 对 [LazyGridState] 滚动网格应用渐进式边缘模糊消隐。
 */
fun Modifier.flScrollEdgeEffect(
    gridState: LazyGridState,
    sides: FLScrollEdgeSides = FLScrollEdgeSides.BottomOnly,
    fadeDistance: Dp = FLScrollEdgeTokens.Default.fadeDistance,
    blurRadius: Dp = FLScrollEdgeTokens.Default.blurRadius,
    topOccludedPadding: Dp = 0.dp,
    bottomOccludedPadding: Dp = 0.dp,
    enableBlur: Boolean = true
): Modifier {
    if (!sides.any) return this
    return composed {
        val fadePx = with(LocalDensity.current) { fadeDistance.toPx().coerceAtLeast(1f) }
        val topFactor by remember(gridState, sides.top, fadePx) {
            derivedStateOf {
                if (!sides.top || !gridState.canScrollBackward) 0f
                else if (gridState.firstVisibleItemIndex > 0) 1f
                else (gridState.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
            }
        }
        val bottomFactor by remember(gridState, sides.bottom, fadePx) {
            derivedStateOf {
                if (!sides.bottom || !gridState.canScrollForward) 0f
                else {
                    val info = gridState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    if (last == null || last.index < info.totalItemsCount - 1) 1f
                    else {
                        val overflow = (last.offset.y + last.size.height - (info.viewportEndOffset - info.afterContentPadding)).coerceAtLeast(0)
                        (overflow / fadePx).coerceIn(0f, 1f)
                    }
                }
            }
        }
        flScrollEdgeEffectCore(
            topFactor = { topFactor },
            bottomFactor = { bottomFactor },
            startFactor = { 0f },
            endFactor = { 0f },
            fadeDistance = fadeDistance,
            blurRadius = blurRadius,
            topOccludedPadding = topOccludedPadding,
            bottomOccludedPadding = bottomOccludedPadding,
            enableBlur = enableBlur
        )
    }
}

/**
 * 对横向 [LazyListState]（如筛选芯片行）应用左右边缘自然渐隐（默认纯平滑淡出，不产生文字晕影）。
 */
fun Modifier.flHorizontalScrollEdgeEffect(
    listState: LazyListState,
    fadeDistance: Dp = FLScrollEdgeTokens.Default.horizontalFadeDistance,
    blurRadius: Dp = FLScrollEdgeTokens.Default.modalBlurRadius,
    enableBlur: Boolean = true
): Modifier = composed {
    val fadePx = with(LocalDensity.current) { fadeDistance.toPx().coerceAtLeast(1f) }
    val startFactor by remember(listState, fadePx) {
        derivedStateOf {
            if (!listState.canScrollBackward) 0f
            else if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / fadePx).coerceIn(0f, 1f)
        }
    }
    val endFactor by remember(listState, fadePx) {
        derivedStateOf {
            if (!listState.canScrollForward) 0f
            else {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()
                if (last == null || last.index < info.totalItemsCount - 1) 1f
                else {
                    val overflow = (last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)).coerceAtLeast(0)
                    (overflow / fadePx).coerceIn(0f, 1f)
                }
            }
        }
    }
    flScrollEdgeEffectCore(
        topFactor = { 0f },
        bottomFactor = { 0f },
        startFactor = { startFactor },
        endFactor = { endFactor },
        fadeDistance = fadeDistance,
        blurRadius = blurRadius,
        topOccludedPadding = 0.dp,
        bottomOccludedPadding = 0.dp,
        enableBlur = enableBlur
    )
}

/**
 * 悬浮底部导航栏背后的极简底托：
 * 内容逐渐消失完全交给 `FLScrollEdgeEffect` 的连续边缘模糊，此处仅在底栏最底部的系统手势与胶囊下缘做温和收底，不盖半透明遮罩在列表内容上。
 */
@Composable
internal fun FLBottomNavEdgeBackdrop(
    totalHeight: Dp,
    modifier: Modifier = Modifier,
    blendColor: Color = FLScrollEdgeTokens.Default.canvasBlendColor,
    fadeHeight: Dp = FLScrollEdgeTokens.Default.bottomNavIntrusion
) {
    if (totalHeight <= 0.dp) return
    val baseHeight = (totalHeight * 0.42f).coerceAtMost(fadeHeight + 16.dp).coerceAtLeast(12.dp)
    val brush = remember(blendColor) {
        Brush.verticalGradient(
            0.0f to blendColor.copy(alpha = 0f),
            0.35f to blendColor.copy(alpha = 0.16f),
            0.70f to blendColor.copy(alpha = 0.62f),
            1.0f to blendColor.copy(alpha = 0.94f)
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(baseHeight)
            .background(brush)
    )
}

/**
 * 顶部固定栏背后的柔和托底：
 * 顶部固定栏内容区实底承托，边缘仅留极薄柔化衔接，让列表向上滚入时由 `FLScrollEdgeEffect` 完成真实渐进模糊消失。
 */
@Composable
internal fun FLTopChromeEdgeBackdrop(
    totalHeight: Dp,
    modifier: Modifier = Modifier,
    blendColor: Color = FLScrollEdgeTokens.Default.canvasBlendColor,
    fadeHeight: Dp = FLScrollEdgeTokens.Default.topChromeIntrusion
) {
    if (totalHeight <= 0.dp) return
    val softTail = (fadeHeight * 0.55f).coerceIn(4.dp, totalHeight * 0.35f)
    val fadeRatio = (softTail / totalHeight).coerceIn(0.08f, 0.35f)
    val solidEnd = (1f - fadeRatio).coerceIn(0.65f, 0.92f)
    val brush = remember(blendColor, solidEnd, fadeRatio) {
        Brush.verticalGradient(
            0.0f to blendColor,
            solidEnd to blendColor,
            solidEnd + fadeRatio * 0.45f to blendColor.copy(alpha = 0.48f),
            1.0f to blendColor.copy(alpha = 0f)
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .background(brush)
    )
}

private fun Modifier.flScrollEdgeEffectCore(
    topFactor: () -> Float,
    bottomFactor: () -> Float,
    startFactor: () -> Float,
    endFactor: () -> Float,
    fadeDistance: Dp,
    blurRadius: Dp,
    topOccludedPadding: Dp,
    bottomOccludedPadding: Dp,
    enableBlur: Boolean
): Modifier = composed {
    val density = LocalDensity.current
    val fadePx = with(density) { fadeDistance.toPx().coerceAtLeast(1f) }
    val blurPx = with(density) { blurRadius.toPx().coerceAtLeast(0f) }
    val topOccPx = with(density) { topOccludedPadding.toPx().coerceAtLeast(0f) }
    val bottomOccPx = with(density) { bottomOccludedPadding.toPx().coerceAtLeast(0f) }
    val maskPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    }
    val dstInAlphaPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
    }
    val supportsApi31 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && enableBlur
    val contentLayer = if (supportsApi31) rememberGraphicsLayer() else null
    val topLayers = if (supportsApi31) rememberEdgeStripLayerSet() else null
    val bottomLayers = if (supportsApi31) rememberEdgeStripLayerSet() else null
    val startLayers = if (supportsApi31) rememberEdgeStripLayerSet() else null
    val endLayers = if (supportsApi31) rememberEdgeStripLayerSet() else null
    drawWithContent {
        val tF = topFactor().coerceIn(0f, 1f)
        val bF = bottomFactor().coerceIn(0f, 1f)
        val sF = startFactor().coerceIn(0f, 1f)
        val eF = endFactor().coerceIn(0f, 1f)
        val hasActiveEdge = tF > 0.005f || bF > 0.005f || sF > 0.005f || eF > 0.005f
        val w = size.width
        val h = size.height
        if (!hasActiveEdge || w <= 1f || h <= 1f) {
            drawContent()
            return@drawWithContent
        }

        val nativeCanvas = drawContext.canvas.nativeCanvas
        val useLocalBlur = shouldUseLocalScrollBlur(
            enableBlur = enableBlur,
            blurPx = blurPx,
            hasRenderNodes = contentLayer != null,
            sdkInt = Build.VERSION.SDK_INT,
            isHardwareAccelerated = nativeCanvas.isHardwareAccelerated
        )

        if (Build.VERSION.SDK_INT >= 31 && useLocalBlur && contentLayer != null &&
            topLayers != null && bottomLayers != null && startLayers != null && endLayers != null
        ) {
            drawContentWithComposeEdgeBlur(
                contentLayer = contentLayer,
                topLayers = topLayers,
                bottomLayers = bottomLayers,
                startLayers = startLayers,
                endLayers = endLayers,
                w = w,
                h = h,
                fadePx = fadePx,
                topOccPx = topOccPx,
                bottomOccPx = bottomOccPx,
                blurPx = blurPx,
                tF = tF,
                bF = bF,
                sF = sF,
                eF = eF
            )
        } else {
            val saveLayerCount = nativeCanvas.saveLayer(0f, 0f, w, h, null)
            try {
                drawContent()
                applyEdgeFadeMasks(
                    canvas = nativeCanvas,
                    paint = maskPaint,
                    solidAlphaPaint = dstInAlphaPaint,
                    w = w,
                    h = h,
                    fadePx = fadePx,
                    topOccPx = topOccPx,
                    bottomOccPx = bottomOccPx,
                    tF = tF,
                    bF = bF,
                    sF = sF,
                    eF = eF
                )
            } finally {
                nativeCanvas.restoreToCount(saveLayerCount)
            }
        }
    }
}

private class EdgeStripLayerSet(val edge: GraphicsLayer, val attenuatedLayer: GraphicsLayer) {
    var spec: EdgeSpec? = null
    val blur by lazy { if (Build.VERSION.SDK_INT >= 33) VariableEdgeBlur() else null }
}

@Composable
private fun rememberEdgeStripLayerSet(): EdgeStripLayerSet {
    val edge = rememberGraphicsLayer()
    val tail = rememberGraphicsLayer()
    return remember(edge, tail) { EdgeStripLayerSet(edge, tail) }
}

@RequiresApi(31)
private fun ContentDrawScope.drawContentWithComposeEdgeBlur(
    contentLayer: GraphicsLayer,
    topLayers: EdgeStripLayerSet,
    bottomLayers: EdgeStripLayerSet,
    startLayers: EdgeStripLayerSet,
    endLayers: EdgeStripLayerSet,
    w: Float,
    h: Float,
    fadePx: Float,
    topOccPx: Float,
    bottomOccPx: Float,
    blurPx: Float,
    tF: Float,
    bF: Float,
    sF: Float,
    eF: Float
) {
    val wInt = ceil(w).toInt().coerceAtLeast(1)
    val hInt = ceil(h).toInt().coerceAtLeast(1)
    contentLayer.record(size = IntSize(wInt, hInt)) {
        this@drawContentWithComposeEdgeBlur.drawContent()
    }

    val safeTopOccInt = if (tF > 0.005f) kotlin.math.floor(topOccPx).toInt().coerceIn(0, (hInt * 0.45f).toInt()) else 0
    val safeBottomOccInt = if (bF > 0.005f) kotlin.math.floor(bottomOccPx).toInt().coerceIn(0, (hInt * 0.45f).toInt()) else 0
    val maxV = ((hInt - safeTopOccInt - safeBottomOccInt) * 0.48f).coerceAtLeast(1f)
    val maxH = (wInt * 0.45f).coerceAtLeast(1f)

    // 全整数像素对齐分割点：安全裁剪区与模糊条带零亚像素缝隙，彻底消除 1px 接缝
    val topLen = if (tF > 0.005f) kotlin.math.round((fadePx * tF).coerceAtMost(maxV)).toInt().coerceAtLeast(1) else 0
    val bottomLen = if (bF > 0.005f) kotlin.math.round((fadePx * bF).coerceAtMost(maxV)).toInt().coerceAtLeast(1) else 0
    val startLen = if (sF > 0.005f) kotlin.math.round((fadePx * sF).coerceAtMost(maxH)).toInt().coerceAtLeast(1) else 0
    val endLen = if (eF > 0.005f) kotlin.math.round((fadePx * eF).coerceAtMost(maxH)).toInt().coerceAtLeast(1) else 0

    val safeLInt = startLen
    val safeRInt = (wInt - endLen).coerceAtLeast(safeLInt)
    val safeTInt = (safeTopOccInt + topLen).coerceIn(0, hInt)
    val bottomBoundInt = (hInt - safeBottomOccInt).coerceIn(safeTInt, hInt)
    val safeBInt = (bottomBoundInt - bottomLen).coerceIn(safeTInt, bottomBoundInt)

    // 1. 中央无遮挡清晰阅读区：零模糊、零离屏合层直绘，保持文字对比度 100% 锐利
    if (safeRInt > safeLInt && safeBInt > safeTInt) {
        clipRect(safeLInt.toFloat(), safeTInt.toFloat(), safeRInt.toFloat(), safeBInt.toFloat()) {
            drawLayer(contentLayer)
        }
    }

    val padPx = ceil(blurPx * 2.0f).toInt()

    // 2. 顶部溢出遮挡（若激活）：过渡尾部 [0, safeTopOccInt] + 连续过渡区 [safeTopOccInt, safeTInt]
    if (topLen > 0 && safeTInt > safeTopOccInt) {
        if (safeTopOccInt > 0 && tF < 0.995f) {
            drawAttenuatedStripLayer(topLayers.attenuatedLayer, contentLayer, 0, 0, wInt, safeTopOccInt, 1f - tF)
        }
        val zoneTop = (safeTopOccInt - padPx).coerceIn(0, hInt - 1)
        val zoneBottom = (safeTInt + padPx).coerceIn(zoneTop + 1, hInt)
        drawProgressiveBlurredEdgeStrip(
            layers = topLayers,
            contentLayer = contentLayer,
            stripLeft = 0,
            stripTop = safeTopOccInt,
            stripWidth = wInt,
            stripHeight = safeTInt - safeTopOccInt,
            zoneLeft = 0,
            zoneTop = zoneTop,
            zoneWidth = wInt,
            zoneHeight = zoneBottom - zoneTop,
            vertical = true,
            reverseFromOuter = false,
            factor = tF,
            radius = blurPx
        )
    }

    // 3. 底部被遮挡边缘：紧贴下沿 [safeBInt, bottomBoundInt] + 侵入后余影 [bottomBoundInt, hInt]
    if (bottomLen > 0 && bottomBoundInt > safeBInt) {
        if (safeBottomOccInt > 0 && bF < 0.995f) {
            drawAttenuatedStripLayer(bottomLayers.attenuatedLayer, contentLayer, 0, bottomBoundInt, wInt, hInt - bottomBoundInt, 1f - bF)
        }
        val stripHeight = bottomBoundInt - safeBInt
        val zoneTop = (safeBInt - padPx).coerceIn(0, hInt - 1)
        val zoneBottom = (bottomBoundInt + padPx).coerceIn(zoneTop + 1, hInt)
        drawProgressiveBlurredEdgeStrip(
            layers = bottomLayers,
            contentLayer = contentLayer,
            stripLeft = 0,
            stripTop = safeBInt,
            stripWidth = wInt,
            stripHeight = stripHeight,
            zoneLeft = 0,
            zoneTop = zoneTop,
            zoneWidth = wInt,
            zoneHeight = zoneBottom - zoneTop,
            vertical = true,
            reverseFromOuter = true,
            factor = bF,
            radius = blurPx
        )
    }

    // 4. 左右边缘（开启横向真实模糊时激活）
    if (startLen > 0 && safeBInt > safeTInt) {
        val zoneW = (startLen + padPx).coerceIn(1, wInt)
        drawProgressiveBlurredEdgeStrip(
            layers = startLayers,
            contentLayer = contentLayer,
            stripLeft = 0,
            stripTop = safeTInt,
            stripWidth = startLen,
            stripHeight = safeBInt - safeTInt,
            zoneLeft = 0,
            zoneTop = 0,
            zoneWidth = zoneW,
            zoneHeight = hInt,
            vertical = false,
            reverseFromOuter = false,
            factor = sF,
            radius = blurPx
        )
    }
    if (endLen > 0 && safeBInt > safeTInt && wInt > safeRInt) {
        val stripWidth = wInt - safeRInt
        val zoneW = (endLen + padPx).coerceIn(1, wInt)
        val zoneLeft = (wInt - zoneW).coerceAtLeast(0)
        drawProgressiveBlurredEdgeStrip(
            layers = endLayers,
            contentLayer = contentLayer,
            stripLeft = safeRInt,
            stripTop = safeTInt,
            stripWidth = stripWidth,
            stripHeight = safeBInt - safeTInt,
            zoneLeft = zoneLeft,
            zoneTop = 0,
            zoneWidth = zoneW,
            zoneHeight = hInt,
            vertical = false,
            reverseFromOuter = true,
            factor = eF,
            radius = blurPx
        )
    }
}

private fun ContentDrawScope.drawAttenuatedStripLayer(
    layer: GraphicsLayer,
    contentLayer: GraphicsLayer,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
    alpha: Float
) {
    val safeAlpha = alpha.coerceIn(0f, 1f)
    if (safeAlpha <= 0.005f || width <= 0 || height <= 0) return
    layer.clip = true
    layer.alpha = safeAlpha
    layer.record(size = IntSize(width, height)) {
        translate(left = -left.toFloat(), top = -top.toFloat()) {
            drawLayer(contentLayer)
        }
    }
    translate(left = left.toFloat(), top = top.toFloat()) {
        drawLayer(layer)
    }
}

private data class EdgeSpec(
    val vertical: Boolean, val start: Float, val end: Float, val radius: Float, val factor: Float
)

@RequiresApi(31)
private fun ContentDrawScope.drawProgressiveBlurredEdgeStrip(
    layers: EdgeStripLayerSet,
    contentLayer: GraphicsLayer,
    stripLeft: Int, stripTop: Int, stripWidth: Int, stripHeight: Int,
    zoneLeft: Int, zoneTop: Int, zoneWidth: Int, zoneHeight: Int,
    vertical: Boolean, reverseFromOuter: Boolean, factor: Float, radius: Float
) {
    val low = (if (vertical) stripTop - zoneTop else stripLeft - zoneLeft).toFloat()
    val high = low + if (vertical) stripHeight else stripWidth
    val spec = EdgeSpec(vertical, if (reverseFromOuter) high else low,
        if (reverseFromOuter) low else high, radius, factor)
    val edge = layers.edge
    if (layers.spec != spec) {
        val effect = if (Build.VERSION.SDK_INT >= 33) {
            runCatching { layers.blur?.create(spec) }.getOrNull()
        } else null
        edge.renderEffect = (effect ?: spec.continuousBlend()).asComposeRenderEffect()
        edge.clip = true
        layers.spec = spec
    }
    edge.record(size = IntSize(zoneWidth, zoneHeight)) {
        translate(-zoneLeft.toFloat(), -zoneTop.toFloat()) { drawLayer(contentLayer) }
    }
    clipRect(stripLeft.toFloat(), stripTop.toFloat(),
        (stripLeft + stripWidth).toFloat(), (stripTop + stripHeight).toFloat()) {
        translate(zoneLeft.toFloat(), zoneTop.toFloat()) { drawLayer(edge) }
    }
}

// Android 12: combine premultiplied source and blur with complementary continuous weights.
@RequiresApi(31)
private fun EdgeSpec.continuousBlend(): android.graphics.RenderEffect {
    fun weighted(input: android.graphics.RenderEffect, blurred: Boolean): android.graphics.RenderEffect {
        val weights = IntArray(33) { i ->
            val u = i / 32f
            val mix = factor * (1f - u) * (1f - u)
            val alpha = 1f - factor * (1f - u * u * (3f - 2f * u))
            (255f * alpha * (if (blurred) mix else 1f - mix)).roundToInt() shl 24
        }
        val gradient = if (vertical) LinearGradient(0f, start, 0f, end, weights, null, Shader.TileMode.CLAMP)
            else LinearGradient(start, 0f, end, 0f, weights, null, Shader.TileMode.CLAMP)
        return android.graphics.RenderEffect.createBlendModeEffect(input,
            android.graphics.RenderEffect.createShaderEffect(gradient), android.graphics.BlendMode.DST_IN)
    }
    val raw = android.graphics.RenderEffect.createOffsetEffect(0f, 0f)
    val blurred = android.graphics.RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
    return android.graphics.RenderEffect.createBlendModeEffect(
        weighted(raw, false), weighted(blurred, true), android.graphics.BlendMode.PLUS)
}

@RequiresApi(33)
private class VariableEdgeBlur {
    // Evaluate a 13-tap kernel only in the local edge layer. Radius and alpha are continuous
    // and both reach the unmodified source with zero slope at the reading boundary.
    private val shader by lazy {
        android.graphics.RuntimeShader("""
            uniform shader source;
            uniform float2 axis;
            uniform float2 rangePx;
            uniform float2 strength;
            half4 main(float2 p) {
                float u = clamp((dot(p, axis) - rangePx.x) / (rangePx.y - rangePx.x), 0.0, 1.0);
                float r = strength.x * strength.y * (1.0-u) * (1.0-u);
                half4 c = source.eval(p);
                if (r > 0.05) {
                    float2 x = float2(r * 0.5, 0.0);
                    float2 y = x.yx;
                    c = c * 0.20 +
                        (source.eval(p+x) + source.eval(p-x) + source.eval(p+y) + source.eval(p-y)) * 0.10 +
                        (source.eval(p+x+y) + source.eval(p+x-y) + source.eval(p-x+y) + source.eval(p-x-y)) * 0.065 +
                        (source.eval(p+x*2.0) + source.eval(p-x*2.0) +
                         source.eval(p+y*2.0) + source.eval(p-y*2.0)) * 0.035;
                }
                return c * mix(1.0, smoothstep(0.0, 1.0, u), strength.y);
            }
        """.trimIndent())
    }

    fun create(spec: EdgeSpec): android.graphics.RenderEffect {
        if (spec.vertical) shader.setFloatUniform("axis", 0f, 1f) else shader.setFloatUniform("axis", 1f, 0f)
        shader.setFloatUniform("rangePx", spec.start, spec.end)
        shader.setFloatUniform("strength", spec.radius, spec.factor)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "source")
    }
}

private fun applyEdgeFadeMasks(
    canvas: android.graphics.Canvas,
    paint: Paint,
    solidAlphaPaint: Paint,
    w: Float,
    h: Float,
    fadePx: Float,
    topOccPx: Float,
    bottomOccPx: Float,
    tF: Float,
    bF: Float,
    sF: Float,
    eF: Float
) {
    val safeTopOcc = if (tF > 0.005f) topOccPx.coerceIn(0f, h * 0.45f) else 0f
    val safeBottomOcc = if (bF > 0.005f) bottomOccPx.coerceIn(0f, h * 0.45f) else 0f
    val maxV = ((h - safeTopOcc - safeBottomOcc) * 0.48f).coerceAtLeast(1f)
    val maxH = (w * 0.45f).coerceAtLeast(1f)

    if (tF > 0.005f) {
        if (safeTopOcc > 0.5f) {
            solidAlphaPaint.color = ((1f - tF).coerceIn(0f, 1f) * 255f).roundToInt() shl 24 or 0x00FFFFFF
            canvas.drawRect(0f, 0f, w, safeTopOcc, solidAlphaPaint)
        }
        val len = (fadePx * tF).coerceAtMost(maxV)
        val fadeEnd = safeTopOcc + len
        paint.shader = LinearGradient(
            0f, safeTopOcc, 0f, fadeEnd,
            smoothFadeColors(tF), SMOOTH_FADE_POSITIONS, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, safeTopOcc, w, fadeEnd, paint)
    }

    if (bF > 0.005f) {
        val boundary = h - safeBottomOcc
        val len = (fadePx * bF).coerceAtMost(maxV)
        val fadeStart = boundary - len
        paint.shader = LinearGradient(
            0f, boundary, 0f, fadeStart,
            smoothFadeColors(bF), SMOOTH_FADE_POSITIONS, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, fadeStart, w, boundary, paint)
        if (safeBottomOcc > 0.5f) {
            solidAlphaPaint.color = ((1f - bF).coerceIn(0f, 1f) * 255f).roundToInt() shl 24 or 0x00FFFFFF
            canvas.drawRect(0f, boundary, w, h, solidAlphaPaint)
        }
    }

    if (sF > 0.005f) {
        val len = (fadePx * sF).coerceAtMost(maxH)
        paint.shader = LinearGradient(
            0f, 0f, len, 0f,
            smoothFadeColors(sF), SMOOTH_FADE_POSITIONS, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, len, h, paint)
    }
    if (eF > 0.005f) {
        val len = (fadePx * eF).coerceAtMost(maxH)
        val left = w - len
        paint.shader = LinearGradient(
            w, 0f, left, 0f,
            smoothFadeColors(eF), SMOOTH_FADE_POSITIONS, Shader.TileMode.CLAMP
        )
        canvas.drawRect(left, 0f, w, h, paint)
    }
    paint.shader = null
}

private val SMOOTH_FADE_POSITIONS = floatArrayOf(0f, 0.24f, 0.54f, 0.82f, 1f)

private fun smoothFadeColors(factor: Float): IntArray {
    val f = factor.coerceIn(0f, 1f)
    fun alphaColor(a: Float): Int {
        val effective = (1f - f) + f * a
        return ((effective.coerceIn(0f, 1f) * 255f).roundToInt() shl 24) or 0x00FFFFFF
    }
    return intArrayOf(
        alphaColor(0f),
        alphaColor(0.20f),
        alphaColor(0.56f),
        alphaColor(0.88f),
        alphaColor(1f)
    )
}

internal fun shouldUseLocalScrollBlur(
    enableBlur: Boolean,
    blurPx: Float,
    hasRenderNodes: Boolean,
    sdkInt: Int,
    isHardwareAccelerated: Boolean
): Boolean = enableBlur &&
    blurPx >= 0.5f &&
    hasRenderNodes &&
    sdkInt >= Build.VERSION_CODES.S &&
    isHardwareAccelerated
