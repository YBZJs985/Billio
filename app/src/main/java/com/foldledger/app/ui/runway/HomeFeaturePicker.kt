package com.foldledger.app.ui.runway
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.FusionLayout
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.BillioRadioDot
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

internal data class FusionControls(
    val layout: FusionLayout = FusionLayout(),
    val update: ((FusionLayout) -> FusionLayout) -> Unit = {},
    val edit: () -> Unit = {}
)
internal val LocalFusion = compositionLocalOf { FusionControls() }

@Composable
internal fun HomeFeaturePicker(
    open: Boolean,
    visibleCards: List<FeatureCard>,
    selected: FeatureCard,
    onDismiss: () -> Unit,
    onSelect: (FeatureCard) -> Unit
) {
    val controls = LocalFusion.current
    FoldLedgerBottomSheet(
        title = "首页功能",
        onDismiss = onDismiss,
        size = OverlaySize.SELECTION,
        open = open,
        footerContent = {
            FoldLedgerTextAction(
                text = "编辑洞察",
                onClick = { onDismiss(); controls.edit() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            visibleCards.forEachIndexed { idx, card ->
                key(card) {
                    val active = card == selected
                    val interactions = remember(card) { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .foldTactilePress(interactions, targetScale = com.foldledger.app.ui.components.FoldLedgerMotion.TACTILE_PRESS_SCALE)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .foldInteractionLayer(interactions, outline = FoldLedgerWorkspaceTokens.ControlShape)
                            .selectable(
                                selected = active,
                                interactionSource = interactions,
                                indication = null,
                                role = Role.RadioButton,
                                enabled = open,
                                onClick = { onSelect(card) }
                            )
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FeatureGlyph(card, 24.dp)
                        Text(
                            text = card.label,
                            modifier = Modifier.weight(1f),
                            fontSize = 14.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = FoldLedgerColors.WarmInk
                        )
                        if (controls.layout.pinned == card) {
                            PinGlyphIndicator(active = true, modifier = Modifier.semantics {
                                contentDescription = "默认首屏展示"
                            })
                        } else {
                            FeatureMiniGraphic(card = card, active = active)
                        }
                        BillioRadioDot(selected = active)
                    }
                    if (idx < visibleCards.lastIndex) {
                        HorizontalDivider(
                            color = FoldLedgerColors.WarmLine,
                            thickness = FoldLedgerWorkspaceTokens.DividerThickness
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureMiniGraphic(card: FeatureCard, active: Boolean) {
    val strokeInk = if (active) FoldLedgerColors.WarmInk else FoldLedgerColors.WarmMutedInk.copy(alpha = 0.7f)
    val trackInk = FoldLedgerColors.WarmLine
    Canvas(Modifier.size(width = 44.dp, height = 22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (card) {
            FeatureCard.BUDGET -> {
                val start = Offset(3.dp.toPx(), h * .5f)
                drawLine(strokeInk.copy(alpha = .24f), start, Offset(w - start.x, start.y), 5.dp.toPx(), StrokeCap.Round)
                drawLine(strokeInk, start, Offset(w * .56f, start.y), 5.dp.toPx(), StrokeCap.Round)
            }
            FeatureCard.FORECAST -> {
                drawLine(trackInk, Offset(0f, h * 0.88f), Offset(w, h * 0.88f), 1.dp.toPx(), StrokeCap.Round)
                val path = Path().apply {
                    moveTo(2f, h * 0.78f)
                    lineTo(w * 0.25f, h * 0.58f)
                    lineTo(w * 0.45f, h * 0.68f)
                    lineTo(w * 0.68f, h * 0.3f)
                    lineTo(w * 0.82f, h * 0.44f)
                    lineTo(w - 2f, h * 0.14f)
                }
                drawPath(path, strokeInk, style = stroke)
            }
            FeatureCard.COST -> {
                val heights = listOf(0.38f, 0.72f, 0.3f, 0.86f, 0.52f)
                val step = w / heights.size
                heights.forEachIndexed { i, frac ->
                    val x = (i + 0.5f) * step
                    drawLine(strokeInk, Offset(x, h * 0.88f), Offset(x, h * (0.88f - frac * 0.74f)), 3.2.dp.toPx(), StrokeCap.Round)
                }
            }
            FeatureCard.PLANS, FeatureCard.SUBSCRIPTIONS -> {
                val boxSize = Size(w * 0.22f, h * 0.44f)
                val cr = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
                repeat(3) { i ->
                    drawRoundRect(strokeInk, Offset(w * (0.08f + i * 0.31f), h * 0.28f), boxSize, cr, style = stroke)
                }
            }
            FeatureCard.LIFECYCLE, FeatureCard.RUNWAY -> {
                drawLine(trackInk, Offset(2f, h * 0.65f), Offset(w - 2f, h * 0.65f), 3.4.dp.toPx(), StrokeCap.Round)
                drawLine(strokeInk, Offset(2f, h * 0.65f), Offset(w * 0.62f, h * 0.65f), 3.4.dp.toPx(), StrokeCap.Round)
                drawLine(trackInk, Offset(2f, h * 0.25f), Offset(w * 0.42f, h * 0.25f), 1.5.dp.toPx(), StrokeCap.Round)
            }
            FeatureCard.MONEY_FLOW -> {
                drawLine(strokeInk, Offset(2f, h * 0.24f), Offset(w * 0.85f, h * 0.24f), 2.8.dp.toPx(), StrokeCap.Round)
                drawLine(strokeInk, Offset(2f, h * 0.54f), Offset(w * 0.62f, h * 0.54f), 2.8.dp.toPx(), StrokeCap.Round)
                drawLine(trackInk, Offset(2f, h * 0.84f), Offset(w * 0.44f, h * 0.84f), 2.8.dp.toPx(), StrokeCap.Round)
            }
            else -> {
                drawLine(strokeInk, Offset(2f, h * 0.24f), Offset(w * 0.68f, h * 0.24f), 1.6.dp.toPx(), StrokeCap.Round)
                drawLine(strokeInk, Offset(2f, h * 0.52f), Offset(w * 0.9f, h * 0.52f), 1.6.dp.toPx(), StrokeCap.Round)
                drawLine(trackInk, Offset(2f, h * 0.8f), Offset(w * 0.48f, h * 0.8f), 1.6.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun EditInsights(open: Boolean, dismiss: () -> Unit) {
    val controls = LocalFusion.current
    FoldLedgerBottomSheet("编辑洞察", onDismiss = dismiss, size = OverlaySize.FORM, open = open, scrollBody = false) {
        InsightOrderList(controls)
    }
}

@Composable
private fun PinGlyphIndicator(active: Boolean, modifier: Modifier = Modifier) {
    val ink = if (active) FoldLedgerColors.TintGoldInk else RedesignTokens.InkSecondary
    Box(
        modifier = modifier
            .size(28.dp)
            .foldConcentricSelection(
                selected = active,
                shape = FoldLedgerWorkspaceTokens.ControlShape,
                idle = FoldLedgerColors.SheetSurface,
                compact = true
            ),
        contentAlignment = Alignment.Center
    ) {
        DrawPinIcon(ink = ink, filled = active)
    }
}

@Composable
internal fun PinActionButton(title: String, pinned: Boolean, onClick: () -> Unit) {
    val description = if (pinned) "取消默认首屏展示：$title" else "设为首页默认展示：$title"
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(44.dp)
            .foldConcentricSelection(
                selected = pinned,
                shape = FoldLedgerWorkspaceTokens.ControlShape,
                idle = FoldLedgerColors.SheetSurface,
                compact = true
            )
            .foldInteractionLayer(interaction)
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        DrawPinIcon(
            ink = if (pinned) FoldLedgerColors.TintGoldInk else RedesignTokens.InkSecondary,
            filled = pinned
        )
    }
}

@Composable
private fun DrawPinIcon(ink: Color, filled: Boolean) {
    Canvas(Modifier.size(17.dp)) {
        val w = size.width
        val stroke = Stroke(1.65.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val capPath = Path().apply {
            moveTo(w * 0.30f, w * 0.16f)
            lineTo(w * 0.70f, w * 0.16f)
            lineTo(w * 0.64f, w * 0.44f)
            lineTo(w * 0.78f, w * 0.58f)
            lineTo(w * 0.22f, w * 0.58f)
            lineTo(w * 0.36f, w * 0.44f)
            close()
        }
        if (filled) {
            drawPath(capPath, ink.copy(alpha = 0.24f))
        }
        drawPath(capPath, ink, style = stroke)
        drawLine(ink, Offset(w * 0.50f, w * 0.58f), Offset(w * 0.50f, w * 0.88f), 1.65.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun VisibilityActionButton(title: String, visible: Boolean, onClick: () -> Unit) {
    val description = if (visible) "隐藏$title" else "显示$title"
    val interaction = remember { MutableInteractionSource() }
    val ink = if (visible) RedesignTokens.InkPrimary else RedesignTokens.InkMuted
    Box(
        Modifier
            .size(44.dp)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .foldInteractionLayer(interaction)
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            val edge = 1.6.dp.toPx()
            val eye = Path().apply {
                moveTo(.08f * w, .5f * w)
                cubicTo(.28f * w, .18f * w, .72f * w, .18f * w, .92f * w, .5f * w)
                cubicTo(.72f * w, .82f * w, .28f * w, .82f * w, .08f * w, .5f * w)
                close()
            }
            drawPath(eye, ink, style = Stroke(edge))
            drawCircle(ink, w * .13f, style = Stroke(edge))
            if (!visible) {
                drawLine(ink, Offset(.16f * w, .16f * w), Offset(.84f * w, .84f * w), edge, StrokeCap.Round)
            }
        }
    }
}
