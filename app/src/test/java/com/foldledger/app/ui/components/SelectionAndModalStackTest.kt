package com.foldledger.app.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionAndModalStackTest {

    @Test
    fun concentricInsetPreservesRoundedRectOutlineForSquareTile() {
        val density = Density(density = 1f)
        val outer = Size(104f, 104f)
        val rr = concentricInsetRoundRect(
            left = 3f,
            top = 3f,
            right = 101f,
            bottom = 101f,
            insetPx = 3f,
            outerSize = outer,
            shape = RoundedCornerShape(14.dp),
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            fallbackCornerPx = 49f
        )
        // 外框 14dp 圆角方砖内收 3dp 后必须是 11dp 圆角矩形，而不是 49dp 正圆
        assertEquals(11f, rr.topLeftCornerRadius.x, 0.01f)
        assertEquals(11f, rr.topRightCornerRadius.x, 0.01f)
        assertEquals(11f, rr.bottomRightCornerRadius.x, 0.01f)
        assertEquals(11f, rr.bottomLeftCornerRadius.x, 0.01f)
    }

    @Test
    fun concentricInsetPreservesRoundedRectOutlineForWideRow() {
        val density = Density(density = 1f)
        val outer = Size(340f, 58f)
        val rr = concentricInsetRoundRect(
            left = 3f,
            top = 3f,
            right = 337f,
            bottom = 55f,
            insetPx = 3f,
            outerSize = outer,
            shape = RoundedCornerShape(14.dp),
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            fallbackCornerPx = 26f
        )
        // 外框 14dp 长条卡内收 3dp 后必须是 11dp 圆角矩形，而不是 26dp 全圆胶囊
        assertEquals(11f, rr.topLeftCornerRadius.x, 0.01f)
        assertEquals(11f, rr.bottomRightCornerRadius.x, 0.01f)
    }

    @Test
    fun concentricInsetPreservesPillForCircleShapeAndSwapsInRtl() {
        val density = Density(density = 1f)
        val pillOuter = Size(120f, 36f)
        val pill = concentricInsetRoundRect(
            left = 2f,
            top = 2f,
            right = 118f,
            bottom = 34f,
            insetPx = 2f,
            outerSize = pillOuter,
            shape = CircleShape,
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            fallbackCornerPx = 10f
        )
        assertEquals(16f, pill.topLeftCornerRadius.x, 0.01f)

        val asymmetric = RoundedCornerShape(topStart = 16.dp, topEnd = 8.dp, bottomEnd = 6.dp, bottomStart = 12.dp)
        val rtl = concentricInsetRoundRect(
            left = 2f,
            top = 2f,
            right = 98f,
            bottom = 58f,
            insetPx = 2f,
            outerSize = Size(100f, 60f),
            shape = asymmetric,
            density = density,
            layoutDirection = LayoutDirection.Rtl,
            fallbackCornerPx = 10f
        )
        assertEquals(6f, rtl.topLeftCornerRadius.x, 0.01f)
        assertEquals(14f, rtl.topRightCornerRadius.x, 0.01f)
        assertEquals(10f, rtl.bottomRightCornerRadius.x, 0.01f)
        assertEquals(4f, rtl.bottomLeftCornerRadius.x, 0.01f)
    }

    @Test
    fun dialogOverlayStackCoordinatesFullAlertExitAndReopenWithoutZOrderInversion() {
        val stack = DialogOverlayStack()
        val detailId = stack.allocateId()
        val renewId = stack.allocateId()
        val confirmId = stack.allocateId()

        stack.register(detailId, isCompactAlert = false, open = true)
        assertFalse(stack.isCoveredByFullDialog(detailId))
        assertFalse(stack.isCoveredByAlertOnly(detailId))
        assertFalse(stack.hasOpenLowerDialog(detailId))

        // 完整二级弹窗覆盖：下层大弹窗隐去让位，上层识别下层存在以防退出期双遮罩
        stack.register(renewId, isCompactAlert = false, open = true)
        assertTrue(stack.isCoveredByFullDialog(detailId))
        assertFalse(stack.isCoveredByAlertOnly(detailId))
        assertFalse(stack.isCoveredByFullDialog(renewId))
        assertTrue(stack.hasOpenLowerDialog(renewId))

        // 下层快速切换 open=false -> open=true（窗口未销毁时）绝不反转物理 Z 序
        stack.update(detailId, isCompactAlert = false, open = false)
        stack.update(detailId, isCompactAlert = false, open = true)
        assertTrue(stack.isCoveredByFullDialog(detailId))
        assertFalse(stack.isCoveredByFullDialog(renewId))

        // 再叠加小型确认框：中间大弹窗柔和退后虚化，最底层仍保持隐去
        stack.register(confirmId, isCompactAlert = true, open = true)
        assertTrue(stack.isCoveredByFullDialog(detailId))
        assertTrue(stack.isCoveredByAlertOnly(renewId))
        assertFalse(stack.isCoveredByFullDialog(renewId))
        assertFalse(stack.isCoveredByAlertOnly(confirmId))

        // 关闭小确认框（退出期 open=false 即刻解除对中间层的覆盖）
        stack.update(confirmId, isCompactAlert = true, open = false)
        assertFalse(stack.isCoveredByAlertOnly(renewId))
        stack.unregister(confirmId)

        // 关闭完整二级弹窗（退出期 open=false 立刻释放底层且仍感知下层，避免双层 scrim 重叠）
        stack.update(renewId, isCompactAlert = false, open = false)
        assertFalse(stack.isCoveredByFullDialog(detailId))
        assertTrue(stack.hasOpenLowerDialog(renewId))
        stack.unregister(renewId)

        stack.unregister(detailId)
        assertTrue(stack.entries.isEmpty())
    }
}
