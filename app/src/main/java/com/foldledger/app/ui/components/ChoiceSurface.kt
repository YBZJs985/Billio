package com.foldledger.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.GlassPalette

/**
 * 全局统一同心内收选中高亮：
 * 选中时保留外层白色轮廓（深色下为柔和抬升轮廓）并叠加 1dp 细腻外缘线，
 * 内部暖黄高亮按外层形状精确同心内收（outerRadius - inset），四周呈现均匀一致的白色描边。
 */
internal fun Modifier.foldConcentricSelection(
    selected: Boolean,
    shape: Shape = FoldLedgerWorkspaceTokens.PillShape,
    idle: Color = FoldLedgerColors.PillSurface,
    compact: Boolean = false,
    inset: Dp? = null
): Modifier {
    if (!selected) {
        return if (idle == Color.Transparent) {
            clip(shape)
        } else {
            clip(shape).background(idle, shape)
        }
    }
    return clip(shape)
        .background(GlassPalette.selectionFrame, shape)
        .border(FoldLedgerWorkspaceTokens.BorderHairline, GlassPalette.selectionRimLight, shape)
        .glassSelection(compact = compact, shape = shape, inset = inset)
}

@Composable
internal fun Modifier.foldChoiceSurface(
    selected: Boolean,
    shape: Shape = FoldLedgerWorkspaceTokens.PillShape,
    idle: Color = FoldLedgerColors.WarmSoftSurface,
    compact: Boolean = false
): Modifier {
    if (selected) {
        return foldConcentricSelection(selected = true, shape = shape, idle = idle, compact = compact)
    }
    if (liquidPreview && idle != Color.Transparent) {
        return neutralControl(shape, selected = false, compact = compact)
    }
    return if (idle == Color.Transparent) clip(shape) else clip(shape).background(idle, shape)
}
