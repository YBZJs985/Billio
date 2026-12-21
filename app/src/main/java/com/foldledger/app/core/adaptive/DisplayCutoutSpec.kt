package com.foldledger.app.core.adaptive

import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * 窗口内坐标系的显示开孔区域（单位 dp），来源于 Android DisplayCutout / WindowInsets。
 */
@Immutable
data class CutoutBoundsDp(
    val leftDp: Float,
    val topDp: Float,
    val rightDp: Float,
    val bottomDp: Float
) {
    val widthDp: Float get() = (rightDp - leftDp).coerceAtLeast(0f)
    val heightDp: Float get() = (bottomDp - topDp).coerceAtLeast(0f)

    fun offsetBy(dxDp: Float, dyDp: Float): CutoutBoundsDp = CutoutBoundsDp(
        leftDp = leftDp + dxDp,
        topDp = topDp + dyDp,
        rightDp = rightDp + dxDp,
        bottomDp = bottomDp + dyDp
    )
}

@Immutable
data class DisplayCutoutInfo(
    val boundingRectsDp: List<CutoutBoundsDp> = emptyList(),
    val safeTopDp: Float = 0f,
    val safeLeftDp: Float = 0f,
    val safeRightDp: Float = 0f,
    val safeBottomDp: Float = 0f,
    val isContainerLocal: Boolean = false
) {
    val hasCutouts: Boolean get() = boundingRectsDp.isNotEmpty()

    fun offsetToLocalContainer(dxDp: Float, dyDp: Float): DisplayCutoutInfo {
        if (!hasCutouts) return copy(isContainerLocal = true)
        return copy(
            boundingRectsDp = boundingRectsDp.map { it.offsetBy(dxDp, dyDp) },
            isContainerLocal = true
        )
    }

    companion object {
        val Empty = DisplayCutoutInfo()
    }
}

@Immutable
data class LocalizedCutoutClearance(
    val topDp: Float = 0f,
    val startDp: Float = 0f,
    val endDp: Float = 0f
)

val LocalDisplayCutoutInfo = staticCompositionLocalOf { DisplayCutoutInfo.Empty }

/**
 * 监听实时 Android WindowInsets 中的 DisplayCutout boundingRects。
 * 仅只读获取系统根 Insets（不覆盖 Compose 的 OnApplyWindowInsetsListener），
 * 不硬编码坐标，不将全局页面无意义压低，仅向下游局部控件提供实际开孔位置。
 */
@Composable
fun rememberDisplayCutoutInfo(): DisplayCutoutInfo {
    val view = LocalView.current
    val densityObj = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val density = densityObj.density.coerceAtLeast(1f)
    val cutoutInsets = WindowInsets.displayCutout
    val insetsKey = Triple(
        cutoutInsets.getTop(densityObj),
        cutoutInsets.getRight(densityObj, layoutDirection),
        cutoutInsets.getLeft(densityObj, layoutDirection)
    )
    var info by remember(view, density) {
        mutableStateOf(extractDisplayCutoutInfo(view, density))
    }

    SideEffect {
        val updated = extractDisplayCutoutInfo(view, density)
        if (updated != info) info = updated
    }

    DisposableEffect(view, density, insetsKey) {
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val updated = extractDisplayCutoutInfo(view, density)
            if (updated != info) info = updated
        }
        view.addOnLayoutChangeListener(listener)
        onDispose {
            view.removeOnLayoutChangeListener(listener)
        }
    }
    return info
}

private fun extractDisplayCutoutInfo(view: View, density: Float): DisplayCutoutInfo {
    val insets = ViewCompat.getRootWindowInsets(view) ?: return DisplayCutoutInfo.Empty
    return extractFromInsets(view, insets, density)
}

private fun extractFromInsets(
    view: View,
    insets: WindowInsetsCompat,
    density: Float
): DisplayCutoutInfo {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return DisplayCutoutInfo.Empty
    val cutout = insets.displayCutout ?: return DisplayCutoutInfo.Empty
    val location = IntArray(2)
    view.getLocationInWindow(location)
    val originX = location[0]
    val originY = location[1]

    val rects = cutout.boundingRects.mapNotNull { rect ->
        val left = (rect.left - originX) / density
        val top = (rect.top - originY) / density
        val right = (rect.right - originX) / density
        val bottom = (rect.bottom - originY) / density
        if (right > left && bottom > top) {
            CutoutBoundsDp(leftDp = left, topDp = top, rightDp = right, bottomDp = bottom)
        } else {
            null
        }
    }

    return DisplayCutoutInfo(
        boundingRectsDp = rects,
        safeTopDp = cutout.safeInsetTop / density,
        safeLeftDp = cutout.safeInsetLeft / density,
        safeRightDp = cutout.safeInsetRight / density,
        safeBottomDp = cutout.safeInsetBottom / density
    )
}

/**
 * 仅对处于开孔覆盖范围内的纵向导航栏顶部增加局部避让高度，不压低左右内容栏。
 */
fun calculateRailTopCutoutClearanceDp(
    cutoutInfo: DisplayCutoutInfo,
    windowWidthDp: Float,
    railSide: NavRailSide,
    railWidthDp: Float,
    baseTopInsetDp: Float = 0f,
    safetyMarginDp: Float = 8f
): Float {
    if (!cutoutInfo.hasCutouts) return 0f
    val railLeft = if (railSide == NavRailSide.RIGHT) {
        (windowWidthDp - railWidthDp).coerceAtLeast(0f)
    } else {
        0f
    }
    val railRight = railLeft + railWidthDp
    var maxExtraTop = 0f
    for (rect in cutoutInfo.boundingRectsDp) {
        val intersectsHoriz = rect.rightDp + safetyMarginDp > railLeft &&
            rect.leftDp - safetyMarginDp < railRight
        val overlapsVerticalBand = rect.bottomDp > baseTopInsetDp
        val nearTopEdge = rect.topDp <= baseTopInsetDp + 64f
        if (intersectsHoriz && overlapsVerticalBand && nearTopEdge) {
            val neededTop = (rect.bottomDp + safetyMarginDp - baseTopInsetDp).coerceAtLeast(0f)
            if (neededTop > maxExtraTop) maxExtraTop = neededTop
        }
    }
    return maxExtraTop
}

/**
 * 计算顶部操作栏受左右或局部居中开孔影响的局部避让间距：
 * - 右上角局部开孔优先向右端收缩 endDp（不无意义压低整个顶部栏）。
 * - 左上角局部开孔优先向左端收缩 startDp。
 * - 若开孔位于较宽槽位中部或槽位过窄，仅对该局部区域补充 topDp。
 */
fun calculateTopHeaderCutoutClearance(
    cutoutInfo: DisplayCutoutInfo,
    slotLeftDp: Float,
    slotRightDp: Float,
    slotTopDp: Float,
    slotHeightDp: Float,
    safetyMarginDp: Float = 8f
): LocalizedCutoutClearance {
    if (!cutoutInfo.hasCutouts) return LocalizedCutoutClearance()
    val slotBottomDp = slotTopDp + slotHeightDp
    var maxStartClearance = 0f
    var maxEndClearance = 0f
    var maxTopClearance = 0f
    val slotWidth = (slotRightDp - slotLeftDp).coerceAtLeast(0f)

    for (rect in cutoutInfo.boundingRectsDp) {
        val intersectsHoriz = rect.rightDp + safetyMarginDp > slotLeftDp &&
            rect.leftDp - safetyMarginDp < slotRightDp
        val intersectsVert = rect.bottomDp > slotTopDp && rect.topDp < slotBottomDp
        if (intersectsHoriz && intersectsVert) {
            val isNearRightEdge = rect.leftDp >= slotLeftDp + slotWidth * 0.60f
            val isNearLeftEdge = rect.rightDp <= slotLeftDp + slotWidth * 0.40f
            when {
                isNearRightEdge && slotWidth >= 180f -> {
                    val endOffset = (slotRightDp - rect.leftDp + safetyMarginDp).coerceAtLeast(0f)
                    if (endOffset > maxEndClearance) maxEndClearance = endOffset
                }
                isNearLeftEdge && slotWidth >= 180f -> {
                    val startOffset = (rect.rightDp - slotLeftDp + safetyMarginDp).coerceAtLeast(0f)
                    if (startOffset > maxStartClearance) maxStartClearance = startOffset
                }
                else -> {
                    val topOffset = (rect.bottomDp + safetyMarginDp - slotTopDp).coerceAtLeast(0f)
                    if (topOffset > maxTopClearance) maxTopClearance = topOffset
                }
            }
        }
    }
    return LocalizedCutoutClearance(
        topDp = maxTopClearance,
        startDp = maxStartClearance,
        endDp = maxEndClearance
    )
}
