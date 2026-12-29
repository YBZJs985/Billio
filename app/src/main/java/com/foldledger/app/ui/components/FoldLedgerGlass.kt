package com.foldledger.app.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.designsystem.GlassPalette as Glass
import kotlin.math.abs

// Only the destination is recorded. Its sibling overlays never become part of the source.
@Composable
internal fun rememberGlassSource(enabled: Boolean): GraphicsLayer? =
    if (enabled && Build.VERSION.SDK_INT >= 31 && !LocalInspectionMode.current &&
        LocalView.current.isHardwareAccelerated) rememberGraphicsLayer() else null

internal fun Modifier.glassSource(layer: GraphicsLayer?): Modifier =
    if (layer == null) this else drawWithContent {
        if (drawContext.canvas.nativeCanvas.isHardwareAccelerated && size.minDimension >= 1f) {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        } else drawContent()
    }

// Render the strip behind the dock or the header of the sheet, never a screen-size blur.
// The unfiltered layer stays on the GPU. No bitmaps, readback or per-frame shader builds.
@Composable
internal fun Modifier.glassBackdrop(
    source: GraphicsLayer?,
    bottom: Dp = 0.dp,
    sheet: Boolean = false
): Modifier {
    if (source == null || Build.VERSION.SDK_INT < 31) return this
    val strip = rememberGraphicsLayer()
    return drawWithCache {
        val height = if (sheet) size.height.coerceAtMost(132.dp.toPx()) else size.height
        val crop = IntSize(size.width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1))
        val inset = bottom.toPx()
        val radius = if (sheet) Workspace.SheetTopRadius else Workspace.NavContainerRadius
        val blur = (if (sheet) 13.dp else if (liquidPreview) 12.dp else 6.dp).toPx()
        strip.clip = true
        strip.renderEffect = glassFilter(crop, radius.toPx(), blur)
        onDrawBehind {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated && source.size.width > 0 &&
                source.size.height > 0 && !source.isReleased && size.minDimension >= 1f) {
                val x = (size.width - source.size.width) / 2f
                val y = size.height + inset - source.size.height
                strip.record(size = crop) { translate(x, y) { drawLayer(source) } }
                drawLayer(strip)
            }
        }
    }
}

@RequiresApi(31)
private fun glassFilter(size: IntSize, radius: Float, blur: Float): androidx.compose.ui.graphics.RenderEffect {
    val frost = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
    if (liquidPreview) {
        if (Colors.isDark) return frost.asComposeRenderEffect()
        // Lift dark pixels before the white veil, without bending text around the dock.
        val lift = android.graphics.ColorMatrixColorFilter(floatArrayOf(
            .82f, 0f, 0f, 0f, 46f, 0f, .82f, 0f, 0f, 46f,
            0f, 0f, .82f, 0f, 46f, 0f, 0f, 0f, 1f, 0f
        ))
        return RenderEffect.createColorFilterEffect(lift, frost).asComposeRenderEffect()
    }
    val filter = if (Build.VERSION.SDK_INT >= 33) {
        runCatching { refract(size, radius, frost) }.getOrDefault(frost)
    } else frost
    return filter.asComposeRenderEffect()
}

@RequiresApi(33)
private fun refract(size: IntSize, radius: Float, frost: RenderEffect): RenderEffect {
    // The rounded edge bends light along its normal. Preserve the undistorted centre.
    val lens = RuntimeShader("""
        uniform shader source;
        uniform float2 bounds;
        uniform float radius;
        half4 main(float2 p) {
            float2 a = p - bounds * 0.5;
            float2 q = abs(a) - bounds * 0.5 + radius;
            float2 v = max(q, float2(0.0));
            float dist = radius - length(v) - min(max(q.x, q.y), 0.0);
            float2 n = sign(a) * v / max(length(v), 1.0);
            float bend = 1.0 - smoothstep(0.0, radius * 0.78, max(dist, 0.0));
            float2 uv = p - n * (radius * 0.34 * bend);
            return source.eval(clamp(uv, float2(0.5), bounds - float2(0.5)));
        }
    """)
    lens.setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
    lens.setFloatUniform("radius", minOf(radius, size.width * .5f, size.height * .5f))
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "source"), frost)
}

// The clip keeps the inner half of a 1.2 dp stroke. The vertical sides fade to transparent.
internal fun Modifier.softGlass(shape: Shape, live: Boolean = false, panel: Boolean = false): Modifier =
    clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val edge = Brush.verticalGradient(
            0f to Glass.highlight, .28f to Color.Transparent,
            .72f to Color.Transparent, 1f to Glass.highlight.copy(alpha = Glass.highlight.alpha * .66f)
        )
        val stroke = Stroke(1.2.dp.toPx())
        val mist = Glass.mist.copy(alpha = if (live) .81f else .91f)
        // A sheet samples only its header. Make the body opaque before the sampled strip ends.
        val body = if (panel) Brush.verticalGradient(
            listOf(if (live) mist else Glass.mist, Colors.CanvasBg), endY = 124.dp.toPx()
        ) else null
        onDrawWithContent {
            if (body != null) drawRect(body) else drawRect(mist)
            drawContent()
            drawOutline(outline, edge, style = stroke)
        }
    }

internal enum class GlassSurface { Dock, Sheet, Panel, Summary, Control }

private fun rim(dark: Boolean) = Brush.linearGradient(
    0f to Glass.light.copy(alpha = if (dark) .48f else .96f),
    .21f to Glass.edge.copy(alpha = .28f),
    .45f to Glass.light.copy(alpha = if (dark) .1f else .78f),
    .76f to Glass.edge.copy(alpha = .32f),
    1f to Glass.light.copy(alpha = if (dark) .35f else .92f)
)

@Composable
internal fun Modifier.glassFinish(shape: Shape, kind: GlassSurface, live: Boolean = false): Modifier {
    if (liquidPreview) {
        when (kind) {
            GlassSurface.Dock -> return softGlass(shape, live)
            GlassSurface.Sheet, GlassSurface.Panel -> return softGlass(shape, live, panel = true)
            GlassSurface.Control -> return neutralControl(shape)
            GlassSurface.Summary -> Unit
        }
    }
    val summary = kind == GlassSurface.Summary
    val dark = Colors.isDark || summary
    val line = androidx.compose.runtime.remember(dark, Glass.edge) { rim(dark) }
    return clip(shape).border(1.dp, line, shape).drawWithCache {
        val base = Colors.SheetSurface
        val wash = when (kind) {
            GlassSurface.Summary -> Brush.linearGradient(
                0f to Glass.smoke, .44f to Glass.graphite, 1f to Glass.smoke
            )
            GlassSurface.Sheet -> Brush.verticalGradient(
                0f to Glass.frost.copy(alpha = if (live) .81f else .97f),
                .46f to Glass.pearl.copy(alpha = if (live) .92f else 1f),
                1f to Colors.CanvasBg, endY = 130.dp.toPx()
            )
            GlassSurface.Panel -> Brush.verticalGradient(
                0f to Glass.pearl.copy(alpha = .95f), 1f to base,
                endY = 180.dp.toPx()
            )
            GlassSurface.Dock -> Brush.linearGradient(
                0f to Glass.frost.copy(alpha = if (live) .66f else .96f),
                .44f to Glass.pearl.copy(alpha = if (live) .72f else .98f),
                1f to Glass.reflection.copy(alpha = if (live) .78f else .97f)
            )
            GlassSurface.Control -> Brush.linearGradient(
                listOf(Glass.frost.copy(alpha = .64f), Glass.pearl, Glass.reflection.copy(alpha = .61f))
            )
        }
        val sheen = Brush.radialGradient(
            colors = listOf((if (summary) Glass.haze else Glass.light).copy(
                alpha = if (summary) .14f else if (dark) .09f else .68f), Color.Transparent),
            center = Offset(size.width * .24f, -size.height * .12f),
            radius = (size.minDimension * 1.6f).coerceIn(1f, 210.dp.toPx())
        )
        val reflection = if (summary || kind == GlassSurface.Sheet || kind == GlassSurface.Panel)
            Brush.radialGradient(
                colors = listOf((if (summary) Glass.accent else Glass.reflection).copy(
                    alpha = if (summary) .13f else .48f), Color.Transparent),
                center = Offset(size.width * .96f, if (summary) size.height else 0f),
                radius = minOf(180.dp.toPx(), size.width * .45f).coerceAtLeast(1f)
            ) else null
        onDrawBehind {
            drawRect(wash)
            drawRect(sheen)
            reflection?.let { drawRect(it) }
        }
    }
}

/**
 * 计算与外层形状保持严格同心关系的圆角矩形（内角半径 = 外角半径 - 内收间距），
 * 杜绝圆角矩形外框内部画出正圆或全圆胶囊导致四角露出大块白角。
 */
internal fun concentricInsetRoundRect(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    insetPx: Float,
    outerSize: Size,
    shape: Shape?,
    density: Density,
    layoutDirection: LayoutDirection,
    fallbackCornerPx: Float
): RoundRect {
    val w = (right - left).coerceAtLeast(0f)
    val h = (bottom - top).coerceAtLeast(0f)
    val maxInner = minOf(w, h) / 2f
    if (shape is CornerBasedShape) {
        val maxOuter = outerSize.minDimension / 2f
        val ts = (shape.topStart.toPx(outerSize, density).coerceAtMost(maxOuter) - insetPx).coerceIn(0f, maxInner)
        val te = (shape.topEnd.toPx(outerSize, density).coerceAtMost(maxOuter) - insetPx).coerceIn(0f, maxInner)
        val be = (shape.bottomEnd.toPx(outerSize, density).coerceAtMost(maxOuter) - insetPx).coerceIn(0f, maxInner)
        val bs = (shape.bottomStart.toPx(outerSize, density).coerceAtMost(maxOuter) - insetPx).coerceIn(0f, maxInner)
        val rtl = layoutDirection == LayoutDirection.Rtl
        return RoundRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            topLeftCornerRadius = CornerRadius(if (rtl) te else ts),
            topRightCornerRadius = CornerRadius(if (rtl) ts else te),
            bottomRightCornerRadius = CornerRadius(if (rtl) bs else be),
            bottomLeftCornerRadius = CornerRadius(if (rtl) be else bs)
        )
    }
    val r = fallbackCornerPx.coerceIn(0f, maxInner)
    return RoundRect(left, top, right, bottom, CornerRadius(r))
}

// The lens uses the existing spring as its sole clock. A snap (reduced motion) has zero stretch.
internal fun Modifier.glassSelection(
    count: Int = 1,
    target: Int = 0,
    position: State<Float>? = null,
    compact: Boolean = false,
    navigation: Boolean = false,
    shape: Shape? = null,
    inset: Dp? = null
): Modifier = drawWithCache {
    val cell = size.width / count
    val defaultGap = when {
        inset != null -> inset.toPx()
        navigation || compact -> Workspace.SelectionCompactInset.toPx()
        size.minDimension <= 42.dp.toPx() -> Workspace.SelectionCompactInset.toPx()
        else -> Workspace.SelectionInset.toPx()
    }
    val gap = defaultGap.coerceIn(0f, size.minDimension / 4f)
    val path = Path()
    onDrawBehind {
        val progress = position?.value ?: 0f
        val x = (if (layoutDirection == LayoutDirection.Rtl) count - 1 - progress else progress) * cell
        val stretch = minOf(abs(target - progress) * .13f, .12f) * cell
        val left = (x + gap - stretch).coerceAtLeast(gap)
        val right = (x + cell - gap + stretch).coerceAtMost(size.width - gap)
        val top = gap
        val bottom = size.height - gap
        val rect = Size(right - left, bottom - top)
        if (rect.minDimension > 0f) {
            val fallbackCorner = minOf(rect.minDimension / 2f, if (compact) Workspace.ControlRadius.toPx() else rect.minDimension / 2f)
            val rr = concentricInsetRoundRect(
                left, top, right, bottom, gap, size, shape, this, layoutDirection,
                if (navigation) rect.minDimension / 2f else fallbackCorner
            )
            path.reset()
            path.addRoundRect(rr)
            drawPath(path, if (navigation) Glass.navMist else Glass.selectionFill)
        }
    }
}

// 弹窗底板使用实色高质感表面（暖纸白 / 深岩），彻底消除底层页面与下层弹窗的透底重影。
internal val panelShadow get() = Glass.penumbra.copy(alpha = if (Colors.isDark) .38f else .20f)

@Composable
internal fun Modifier.modalGlass(shape: Shape): Modifier {
    val dark = Colors.isDark
    val fill = Glass.modalSurface
    val edge = Brush.linearGradient(listOf(
        Glass.light.copy(alpha = if (dark) .22f else .98f),
        Glass.hairline.copy(alpha = if (dark) .16f else .85f),
        Glass.light.copy(alpha = if (dark) .14f else .92f)
    ))
    return clip(shape).border(Workspace.BorderHairline, edge, shape).drawWithCache {
        val sheen = Brush.radialGradient(
            listOf(Glass.light.copy(alpha = if (dark) .05f else .42f), Color.Transparent),
            center = Offset(size.width * .18f, 0f),
            radius = size.width.coerceAtLeast(1f) * .75f
        )
        onDrawBehind {
            drawRect(fill)
            drawRect(sheen)
        }
    }
}
