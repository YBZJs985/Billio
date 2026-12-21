package com.foldledger.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance

/** Independent bounded panes. A separating vertical fold is expressed in window dp. */
@Composable
internal fun FoldLedgerWorkArea(
    dual: Boolean,
    modifier: Modifier = Modifier,
    maxReadingWidth: Dp = 680.dp,
    split: Float = .46f,
    foldStart: Dp? = null,
    foldEnd: Dp? = null,
    minGap: Dp = 0.dp,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit
) {
    val baseGap = maxOf((LocalFoldLedgerAppearance.current.surface?.gap ?: 14).dp, minGap)
    var origin by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.onGloballyPositioned {
        origin = with(density) { it.positionInWindow().x.toDp().value }
    }, contentAlignment = Alignment.TopCenter) {
        if (!dual) {
            Box(Modifier.widthIn(max = maxReadingWidth).fillMaxSize()) { trailing() }
        } else {
            val hasFold = foldStart != null && foldEnd != null && foldEnd >= foldStart
            val realLeft = if (hasFold) (foldStart - origin.dp).coerceIn(0.dp, maxWidth) else null
            val hingeGap = if (hasFold) (foldEnd - foldStart).coerceAtLeast(baseGap) else baseGap
            val remaining = (maxWidth - hingeGap).coerceAtLeast(0.dp)
            val widths = if (realLeft != null && realLeft > 0.dp && realLeft < remaining) {
                realLeft
            } else {
                remaining * split
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Start) {
                Box(Modifier.width(widths)) { leading() }
                Box(Modifier.width(hingeGap).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (!hasFold) Spacer(Modifier.width(1.dp).fillMaxHeight().sectionRule(left = true, inset = 12.dp))
                }
                Box(Modifier.weight(1f)) { trailing() }
            }
        }
    }
}
