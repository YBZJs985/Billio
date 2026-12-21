package com.foldledger.app.ui.components

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerSurfaceStyle
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow

enum class FoldLedgerCardLevel { Main, Inset }

/** Use only at boundaries between independently scrollable panes or unrelated sections. */
internal fun Modifier.sectionRule(
    top: Boolean = false,
    bottom: Boolean = false,
    left: Boolean = false,
    right: Boolean = false,
    inset: androidx.compose.ui.unit.Dp = 0.dp
) = drawWithContent {
    drawContent()
    val w = Workspace.DividerThickness.toPx()
    val margin = inset.toPx()
    val line = FoldLedgerColors.SubtleDivider
    if (top) drawLine(line, Offset(margin, w / 2), Offset(size.width - margin, w / 2), w)
    if (bottom) drawLine(line, Offset(margin, size.height - w / 2), Offset(size.width - margin, size.height - w / 2), w)
    if (left) drawLine(line, Offset(w / 2, margin), Offset(w / 2, size.height - margin), w)
    if (right) drawLine(line, Offset(size.width - w / 2, margin), Offset(size.width - w / 2, size.height - margin), w)
}

@Composable
fun Modifier.foldLedgerCard(
    level: FoldLedgerCardLevel = FoldLedgerCardLevel.Main,
    surfaceColor: Color? = null
): Modifier {
    if (level == FoldLedgerCardLevel.Main && (surfaceColor == null || surfaceColor == RedesignTokens.SheetSurface)) {
        // A pane can cover another destination during entry or navigation. Keep it opaque
        // using the same color as the surrounding page, without a visible card outline.
        return clipToBounds().background(RedesignTokens.CanvasBg)
    }
    return styledFoldLedgerCard(level, surfaceColor, LocalFoldLedgerAppearance.current.surface)
}

@Composable
internal fun Modifier.settingsSurface(): Modifier =
    clip(Workspace.SettingsShape).background(com.foldledger.app.core.designsystem.GlassPalette.panel)

@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val touch = if (onClick == null) Modifier else {
        val source = remember { MutableInteractionSource() }
        Modifier.previewPress(source).foldInteractionLayer(source, outline = Workspace.SettingsShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
    }
    Column(modifier.fillMaxWidth().settingsSurface().then(touch).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap), content = content)
}

@Composable
fun Modifier.foldLedgerNavContainer(): Modifier = glassDock()

@Composable
internal fun Modifier.glassDock(
    backdrop: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp
): Modifier {
    val style = LocalFoldLedgerAppearance.current.surface
    val floating = if (style?.shadowAlpha == 0f) this else
        foldLedgerControlShadow(cornerRadius = Workspace.NavContainerRadius, clipToShape = false)
    return floating.clip(Workspace.NavContainerShape)
        .glassBackdrop(backdrop, bottomInset)
        .glassFinish(Workspace.NavContainerShape, GlassSurface.Dock, backdrop != null)
}

@Composable
internal fun Modifier.segmentSurface(height: androidx.compose.ui.unit.Dp): Modifier {
    val radius = height / 2
    return foldLedgerControlShadow(radius, raised = true).softGlass(Workspace.PillShape)
}

@Composable
internal fun Modifier.foldLedgerControlShadow(
    cornerRadius: androidx.compose.ui.unit.Dp,
    backgroundColor: Color = Color.Transparent,
    clipToShape: Boolean = backgroundColor != Color.Transparent,
    shadowInk: Color = FoldLedgerColors.ShadowInk,
    raised: Boolean = false
): Modifier {
    val style = LocalFoldLedgerAppearance.current.surface
    val soft = liquidPreview && backgroundColor == Color.Transparent
    val ink = when {
        raised -> com.foldledger.app.core.designsystem.GlassPalette.controlShadow
        soft -> com.foldledger.app.core.designsystem.GlassPalette.penumbra
        else -> shadowInk
    }
    return styledFoldLedgerCard(
        level = FoldLedgerCardLevel.Main,
        surfaceColor = backgroundColor,
        style = if ((soft || raised) && style?.shadowAlpha != 0f) (style ?: FoldLedgerSurfaceStyle()).copy(
            elevation = if (raised) 2 else 1, blur = if (raised) 6 else 10, shadowAlpha = ink.alpha, outlineAlpha = 0f
        ) else style,
        cornerRadiusOverride = cornerRadius,
        drawOutline = false,
        clipToShape = clipToShape,
        shadowInk = ink
    )
}

private fun Modifier.styledFoldLedgerCard(
    level: FoldLedgerCardLevel,
    surfaceColor: Color?,
    style: FoldLedgerSurfaceStyle?,
    cornerRadiusOverride: androidx.compose.ui.unit.Dp? = null,
    drawOutline: Boolean = true,
    clipToShape: Boolean = true,
    shadowInk: Color = FoldLedgerColors.ShadowInk
): Modifier {
    val radius = cornerRadiusOverride ?: if (level == FoldLedgerCardLevel.Main) {
        style?.radius?.dp ?: Workspace.CardRadius
    } else {
        style?.insetRadius?.dp ?: Workspace.InsetRadius
    }
    val surface = surfaceColor ?: if (level == FoldLedgerCardLevel.Main) RedesignTokens.SheetSurface else RedesignTokens.SoftRecessedBg
    val shape = RoundedCornerShape(radius)
    val drawsShadowAndBg = level == FoldLedgerCardLevel.Main && style?.shadowAlpha != 0f
    val layer = if (drawsShadowAndBg) {
        softFloatingShadow(
            cornerRadius = radius,
            backgroundColor = surface,
            shadowColor = style?.let { shadowInk.copy(alpha = it.shadowAlpha) }
                ?: shadowInk.copy(alpha = .065f),
            elevationDp = style?.elevation?.dp ?: Workspace.CardElevation,
            blurDp = style?.blur?.dp ?: Workspace.CardShadowBlur
        )
    } else this
    val outline = if (drawOutline) (style?.outlineAlpha ?: 0f) else 0f
    val darkOutline = FoldLedgerColors.isDark && drawOutline && clipToShape &&
        (level == FoldLedgerCardLevel.Main || surface != Color.Transparent)
    val clipped = if (clipToShape) layer.clip(shape) else layer
    return clipped
        .then(if (drawsShadowAndBg || surface == Color.Transparent) Modifier else Modifier.background(surface, shape))
        .then(
            when {
                darkOutline -> Modifier.border(Workspace.BorderHairline, FoldLedgerColors.CardBorderLight, shape)
                outline > 0f && clipToShape -> Modifier.border(Workspace.BorderHairline, RedesignTokens.InkPrimary.copy(alpha = outline), shape)
                else -> Modifier
            }
        )
}

@Composable
internal fun Modifier.foldLedgerViewportSurface(): Modifier =
    foldLedgerCard()

@Composable
fun FoldLedgerCard(
    modifier: Modifier = Modifier,
    level: FoldLedgerCardLevel = FoldLedgerCardLevel.Main,
    surfaceColor: Color? = null,
    onClick: (() -> Unit)? = null,
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalFoldLedgerAppearance.current.surface
    val plain = level == FoldLedgerCardLevel.Main && (surfaceColor == null || surfaceColor == RedesignTokens.SheetSurface)
    val inset = style?.padding?.dp ?: Workspace.CardPadding
    val interaction = if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        val dark = surfaceColor?.let { it.luminance() < .38f } == true
        val radius = if (level == FoldLedgerCardLevel.Main) style?.radius?.dp ?: Workspace.CardRadius
            else style?.insetRadius?.dp ?: Workspace.InsetRadius
        Modifier.previewPress(source).foldInteractionLayer(source, outline = RoundedCornerShape(radius), onDark = dark).clickable(source, indication = null, role = Role.Button, onClick = onClick)
    } else Modifier
    val surface = when {
        !floating || !liquidPreview -> Modifier.foldLedgerCard(level, surfaceColor)
        level == FoldLedgerCardLevel.Inset -> Modifier.glassFinish(
            RoundedCornerShape(style?.insetRadius?.dp ?: Workspace.InsetRadius), GlassSurface.Panel)
        else -> Modifier.background(FoldLedgerColors.SheetSurface, Workspace.CardShape).neutralControl(Workspace.CardShape)
    }
    Column(
        modifier = modifier.fillMaxWidth().then(surface)
            .then(interaction)
            .padding(horizontal = if (plain) Workspace.SectionInset else inset,
                vertical = if (plain) Workspace.VerticalInset else inset),
        verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap),
        content = content
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoldLedgerWorkspaceToolbar(
    title: @Composable () -> Unit,
    selector: @Composable () -> Unit,
    actions: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val minimumRowWidth = 300.dp + 230.dp * LocalDensity.current.fontScale
        if (maxWidth < minimumRowWidth) {
            Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { title() }
                    selector()
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap),
                    verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)
                ) { actions() }
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Workspace.CardGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) { title() }
                selector()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap),
                    verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)
                ) { actions() }
            }
        }
    }
}

@Composable
internal fun FoldLedgerToolbarAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    if (!emphasized) {
        FoldLedgerTextAction(text, onClick, modifier.widthIn(min = 48.dp), horizontalPadding = 6.dp)
        return
    }
    val shape = RoundedCornerShape(Workspace.ControlRadius)
    val button = modifier.heightIn(min = 48.dp).foldLedgerActionSurface(onClick, shape)
    Box(
        button
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = FoldLedgerActionTokens.OnPrimary)
    }
}
