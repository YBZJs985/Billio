package com.foldledger.app.ui.components

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Close a copy of the actually visible trace. Never interpolate a new extremum. */
internal fun DrawScope.trendArea(trace: Path, color: Color, bottom: Float, strength: Float = .28f) {
    val bounds = trace.getBounds()
    if (bounds.width <= 0f || bounds.top >= bottom) return
    val area = Path().apply {
        addPath(trace)
        lineTo(bounds.right, bottom)
        lineTo(bounds.left, bottom)
        close()
    }
    drawPath(area, Brush.verticalGradient(
        0f to color.copy(alpha = strength), .55f to color.copy(alpha = strength * .50f),
        1f to color.copy(alpha = 0f), startY = bounds.top, endY = bottom
    ))
}
