package com.foldledger.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FoldLedgerActionColors
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance

@Composable
internal fun rememberActionPressed(
    source: MutableInteractionSource, reduced: Boolean, enabled: Boolean = true
): State<Boolean> {
    val pressed = remember(source, reduced, enabled) { mutableStateOf(false) }
    if (enabled) LaunchedEffect(source, reduced) {
        var started = 0L
        source.interactions.filterIsInstance<PressInteraction>().collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    started = SystemClock.uptimeMillis()
                    pressed.value = true
                }
                is PressInteraction.Release -> {
                    if (!reduced) {
                        delay((FoldLedgerActionTokens.PressHoldMs - (SystemClock.uptimeMillis() - started)).coerceAtLeast(0))
                    }
                    pressed.value = false
                }
                is PressInteraction.Cancel -> pressed.value = false
            }
        }
    }
    return pressed
}

/** The same clipped outline contains both the solid fill and its pressed color. */
@Composable
internal fun Modifier.foldLedgerActionSurface(
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(FoldLedgerActionTokens.Radius),
    enabled: Boolean = true,
    colors: FoldLedgerActionColors = FoldLedgerActionTokens.Primary
): Modifier {
    val source = remember { MutableInteractionSource() }
    val reduced = LocalReduceMotion.current
    val appearance = LocalFoldLedgerAppearance.current
    val pressed = rememberActionPressed(source, reduced, enabled).value
    val focused = source.collectIsFocusedAsState().value
    val playback = LocalMotionPlayback.current
    val releaseMs = appearance.feedback?.let { it.duration(it.releaseMs) } ?: FoldLedgerActionTokens.ReleaseMs
    val fill = animateColorAsState(
        when {
            !enabled -> colors.disabled
            pressed -> colors.pressed
            else -> colors.fill
        },
        animationSpec = tween(
            if (reduced || pressed || !enabled) 0 else releaseMs * playback,
            easing = FoldLedgerMotion.StandardEasing
        ),
        label = "solid action fill"
    )
    val focus = if (focused && enabled) {
        Modifier.border(1.5.dp, appearance.type?.focus ?: RedesignTokens.InkPrimary, shape)
    } else Modifier
    return foldTactilePress(source, targetScale = .975f, enabled = enabled)
        .clip(shape)
        .drawBehind { drawRect(fill.value) }
        .then(focus)
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}
