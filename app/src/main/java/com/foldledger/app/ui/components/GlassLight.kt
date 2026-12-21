package com.foldledger.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.GlassPalette

internal val liquidPreview = FoldLedgerColors.usesGlass

// Share the track's gesture state, including during a drag when the press spring relaxes.
internal fun Modifier.touchLight(press: LiquidPress, engagement: LiquidValue): Modifier = drawWithCache {
    val shades = listOf(GlassPalette.light.copy(alpha = if (FoldLedgerColors.isDark) .12f else .25f), Color.Transparent)
    val radius = (size.minDimension * 1.25f).coerceAtLeast(1f)
    onDrawBehind {
        val alpha = engagement.value.coerceIn(0f, 1f)
        if (alpha > 0f) drawRect(Brush.radialGradient(shades, press.point, radius), alpha = alpha)
    }
}
