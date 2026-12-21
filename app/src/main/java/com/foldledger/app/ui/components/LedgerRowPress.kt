package com.foldledger.app.ui.components

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.scale
import com.foldledger.app.core.designsystem.FoldLedgerActionColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The day edge shape is already clipped by the list. Allocate only on interaction.
@Composable
internal fun Modifier.ledgerRowPress(onClick: () -> Unit) = clickable(
    interactionSource = null,
    indication = QuietIndication,
    role = Role.Button,
    onClick = onClick
)

@Composable
internal fun Modifier.keypadPress(colors: FoldLedgerActionColors, onClick: () -> Unit): Modifier {
    if (colors == FoldLedgerActionTokens.Primary) return foldLedgerActionSurface(onClick, FoldLedgerWorkspaceTokens.InsetShape)
    val release = if (LocalReduceMotion.current) 0 else FoldLedgerActionTokens.ReleaseMs * LocalMotionPlayback.current
    return clip(FoldLedgerWorkspaceTokens.InsetShape)
        .clickable(null, RowIndication(release, colors), role = Role.Button, onClick = onClick)
}

private data class RowIndication(val release: Int, val colors: FoldLedgerActionColors? = null) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource, release, colors)
}

private class PressNode(private val events: InteractionSource, private val release: Int, private val colors: FoldLedgerActionColors?) :
    Modifier.Node(), DrawModifierNode {
    private var alpha = Animatable(0f)
    private var focused = false
    private var fade: Job? = null
    private var active: PressInteraction.Press? = null

    override fun onAttach() {
        coroutineScope.launch {
            var start = 0L
            events.interactions.collect { event ->
                when (event) {
                    is FocusInteraction.Focus -> { focused = true; invalidateDraw() }
                    is FocusInteraction.Unfocus -> { focused = false; invalidateDraw() }
                    is PressInteraction.Press -> {
                        fade?.cancel()
                        active = event
                        start = SystemClock.uptimeMillis()
                        alpha.snapTo(.105f)
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val origin = if (event is PressInteraction.Release) event.press else (event as PressInteraction.Cancel).press
                        if (origin !== active) return@collect
                        active = null
                        if (release == 0) alpha.snapTo(0f)
                        else fade = launch {
                            if (event is PressInteraction.Release) delay((FoldLedgerActionTokens.PressHoldMs - SystemClock.uptimeMillis() + start).coerceAtLeast(0))
                            alpha.animateTo(0f, tween(release, easing = FoldLedgerMotion.StandardEasing))
                        }
                    }
                }
            }
        }
    }

    override fun onReset() {
        fade?.cancel()
        focused = false
        active = null
        alpha = Animatable(0f)
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val progress = (alpha.value / .105f).coerceIn(0f, 1f)
        if (colors != null && progress > 0f) drawRect(colors.pressed, alpha = progress)
        scale(if (release == 0) 1f else 1f - .04f * progress) { this@draw.drawContent() }
        if (focused) drawRect(FoldLedgerColors.InkPrimary, style = Stroke(2.dp.toPx()))
    }
}
