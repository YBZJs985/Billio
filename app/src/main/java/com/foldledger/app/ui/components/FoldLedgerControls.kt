package com.foldledger.app.ui.components

import kotlinx.coroutines.launch
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import com.foldledger.app.core.designsystem.GlassPalette
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink

internal fun foldFadeIn(ms: Int) = fadeIn(tween(ms, easing = FoldLedgerMotion.StandardEasing))
internal fun foldFadeOut(ms: Int) = fadeOut(tween(ms, easing = FoldLedgerMotion.ExitEasing))

internal fun Modifier.foldInteractionLayer(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    outline: androidx.compose.ui.graphics.Shape? = null,
    onDark: Boolean = false
): Modifier = composed {
    val appearance = LocalFoldLedgerAppearance.current
    val style = appearance.feedback
    if (!enabled || (appearance.control == null && style == null)) return@composed this
    val focus = source.collectIsFocusedAsState()
    val shape = outline ?: RoundedCornerShape(appearance.control?.radius?.dp ?: 14.dp)
    val focusColor = if (onDark) Ink.HeroCardInk else Ink.WarmLineFocused
    val focused = focus.value && enabled && (style != null || appearance.control != null)
    val focusBorder = if (focused) Modifier.border(FoldLedgerWorkspaceTokens.FocusBorderWidth, focusColor, shape) else Modifier
    this.then(focusBorder)
}

@Composable
internal fun FoldLedgerBody(text: String, modifier: Modifier = Modifier, secondary: Boolean = false) {
    val type = LocalFoldLedgerAppearance.current.type
    Text(
        text, modifier,
        style = TextStyle(
            color = if (secondary) type?.secondary ?: Ink.InkSecondary else Ink.InkPrimary,
            fontSize = (type?.bodySize ?: 14).sp,
            lineHeight = (type?.bodyLineHeight ?: 20).sp
        )
    )
}

@Composable
internal fun FoldLedgerHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Ink.InkPrimary, fontSize = 19.sp,
        lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun FoldLedgerTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    role: Role = Role.Button,
    contentColor: Color = Ink.InkPrimary,
    horizontalPadding: Dp = 12.dp
) {
    val source = remember { MutableInteractionSource() }
    val radius = (LocalFoldLedgerAppearance.current.control?.radius ?: 14).dp
    Box(
        modifier.heightIn(min = 48.dp).previewPress(source, enabled).clip(RoundedCornerShape(radius))
            .foldInteractionLayer(source, enabled)
            .clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = when {
            !enabled -> Ink.InkMuted
            danger -> Ink.DangerRed
            else -> contentColor
        }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal enum class FoldLedgerSelectionKind { Switch, Checkbox, Radio, Disclosure }

@Composable
internal fun FoldLedgerIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visualSize: Dp = FoldLedgerWorkspaceTokens.IconActionVisualSize,
    circular: Boolean = false,
    containerColor: Color = Ink.SoftRecessedBg,
    iconSize: Dp = 18.dp
) {
    val source = remember { MutableInteractionSource() }
    val controlRadius = LocalFoldLedgerAppearance.current.control?.radius?.dp
        ?: FoldLedgerWorkspaceTokens.ControlRadius
    val innerShape = if (circular) CircleShape else RoundedCornerShape(controlRadius)
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(visualSize)
                .previewPress(source, enabled)
                .then(if (liquidPreview && containerColor == Ink.SoftRecessedBg) Modifier.neutralControl(innerShape)
                    else Modifier.clip(innerShape).background(containerColor))
                .foldInteractionLayer(source, enabled),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (enabled) Ink.InkPrimary else Ink.InkMuted,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
internal fun BillioSwitch(checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    // The enclosing row owns the single accessible switch and the full touch target.
    val offset by animateDpAsState(
        if (checked) 18.dp else 0.dp,
        FoldLedgerMotion.settle(if (LocalReduceMotion.current) 0 else FoldLedgerMotion.SelectionMs * LocalMotionPlayback.current),
        label = "switch thumb"
    )
    Box(modifier.size(46.dp, 28.dp).alpha(if (enabled) 1f else .58f)
        .background(if (checked) Ink.AccentYellow else GlassPalette.switchTrack, CircleShape).padding(3.dp)) {
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(offset.roundToPx(), 0) }.size(22.dp).background(GlassPalette.light, CircleShape))
    }
}

@Composable
internal fun FoldLedgerSelectionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    kind: FoldLedgerSelectionKind = FoldLedgerSelectionKind.Switch,
    enabled: Boolean = true,
    horizontalPadding: Dp = 10.dp,
    labelContent: (@Composable (String) -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    val style = LocalFoldLedgerAppearance.current.control
    val radius = (style?.radius ?: 14).dp
    val role = when (kind) {
        FoldLedgerSelectionKind.Switch -> Role.Switch
        FoldLedgerSelectionKind.Checkbox -> Role.Checkbox
        FoldLedgerSelectionKind.Radio -> Role.RadioButton
        FoldLedgerSelectionKind.Disclosure -> Role.Button
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(radius))
            .foldInteractionLayer(source, enabled)
            .toggleable(checked, source, indication = null, enabled = enabled, role = role,
                onValueChange = onCheckedChange)
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (labelContent == null) {
            FoldLedgerBody(label, Modifier.weight(1f), secondary = !enabled)
        } else {
            Box(Modifier.weight(1f)) { labelContent(label) }
        }
        when (kind) {
            FoldLedgerSelectionKind.Switch -> BillioSwitch(checked, Modifier.previewPress(source, enabled), enabled)
            FoldLedgerSelectionKind.Checkbox -> Checkbox(checked, null, enabled = enabled,
                colors = CheckboxDefaults.colors(checkedColor = Ink.AccentYellow, checkmarkColor = Ink.OnAccentYellow))
            FoldLedgerSelectionKind.Radio -> RadioButton(checked, null, enabled = enabled,
                colors = RadioButtonDefaults.colors(selectedColor = Ink.InkPrimary))
            FoldLedgerSelectionKind.Disclosure -> FoldLedgerDisclosureGlyph(checked)
        }
    }
}

@Composable
internal fun FoldLedgerStatus(
    title: String,
    detail: String? = null,
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
        .background(GlassPalette.warningWash, FoldLedgerWorkspaceTokens.ChoiceShape)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(6.dp).background(Ink.AccentYellow, CircleShape))
            FoldLedgerBody(title)
        }
        detail?.let { FoldLedgerBody(it, secondary = true) }
        action?.let { FoldLedgerTextAction(it, onAction) }
    }
}

@Composable
internal fun FoldLedgerPanelBody(
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val state = androidx.compose.foundation.rememberScrollState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        header()
        Column(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.InsetShape)
                .flScrollEdgeEffect(
                    scrollState = state,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
                .verticalScroll(state)
                .padding(bottom = 4.dp)
        ) {
            content()
        }
        actions()
    }
}

@Composable
internal fun FoldLedgerSelectField(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
    placeholder: String = "请选择",
    onInsetSurface: Boolean = false,
    enabled: Boolean = true,
    stacked: Boolean = true,
    flat: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    val controlRadius = LocalFoldLedgerAppearance.current.control?.radius?.dp
        ?: FoldLedgerWorkspaceTokens.ControlRadius
    val shape = RoundedCornerShape(controlRadius)
    val display = value.ifBlank { placeholder }
    val isPlaceholder = value.isBlank()
    val bg = if (onInsetSurface) Ink.SheetSurface else FoldLedgerColors.WarmSoftSurface
    val borderColor = if (enabled) FoldLedgerColors.WarmLine else Ink.SubtleDivider
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE, enabled = enabled)
            .clip(shape)
            .then(when {
                flat -> Modifier
                liquidPreview -> Modifier.neutralControl(shape)
                else -> Modifier.background(bg).border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, borderColor), shape)
            })
            .foldInteractionLayer(source, enabled)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label，$display" }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.FieldInnerGap)
    ) {
        if (stacked) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink.InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = display,
                    fontSize = 14.sp,
                    fontWeight = if (isPlaceholder) FontWeight.Normal else FontWeight.SemiBold,
                    color = when {
                        !enabled -> Ink.InkMuted
                        isPlaceholder -> Ink.InkMuted
                        else -> Ink.InkPrimary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Ink.InkSecondary,
                maxLines = 1
            )
            Text(
                text = display,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
                fontWeight = if (isPlaceholder) FontWeight.Normal else FontWeight.SemiBold,
                color = when {
                    !enabled -> Ink.InkMuted
                    isPlaceholder -> Ink.InkMuted
                    else -> Ink.InkPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = if (enabled) Ink.InkSecondary else Ink.InkMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

/** Label and trigger remain available even when no range endpoint has been chosen. */
@Composable
internal fun FoldLedgerPickerField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    time: Boolean = false,
    dense: Boolean = false,
    allowDateTyping: Boolean = false,
    onInsetSurface: Boolean = false,
    flat: Boolean = false
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var session by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val launch = {
        if (!open) {
            session++
            open = true
        }
    }
    val display = value.ifBlank { "选择日期" }
    if (allowDateTyping && !time) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom) {
            FoldLedgerInputField(value, onValueChange, Modifier.weight(1f), label = label,
                placeholder = "YYYY-MM-DD", showClearButton = false,
                onInsetSurface = onInsetSurface,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii))
            FoldLedgerIconAction(
                previewIcon(PreviewIconKey.CALENDAR),
                "选择$label", launch
            )
        }
    } else {
        val trailing = if (time) {
            previewIcon(PreviewIconKey.CHEVRON_DOWN)
        } else {
            previewIcon(PreviewIconKey.CALENDAR)
        }
        FoldLedgerSelectField(
            label = label,
            value = display,
            onClick = launch,
            modifier = modifier,
            trailingIcon = trailing,
            onInsetSurface = onInsetSurface,
            stacked = !flat, flat = flat
        )
    }
    if (session != 0) androidx.compose.runtime.key(session) {
        val dismiss = { open = false }
        if (time) {
            val initial = remember { runCatching { java.time.LocalTime.parse(value) }.getOrDefault(java.time.LocalTime.of(9, 0)) }
            FoldLedgerTimePicker(label, initial, { onValueChange(it.toString()); dismiss() }, dismiss, open)
        } else {
            val initial = remember { runCatching { java.time.LocalDate.parse(value) }.getOrElse { java.time.LocalDate.now() } }
            FoldLedgerDatePicker(label, initial, { onValueChange(it.toString()); dismiss() }, dismiss, open)
        }
    }
}

/** Anchored above the active bottom bar, or above the system navigation area beside a rail. */
@Composable
internal fun FoldLedgerUndoBar(
    label: String, bottomBar: Boolean, onUndo: () -> Unit
) {
    Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .padding(horizontal = 16.dp).widthIn(max = 460.dp).fillMaxWidth()
        .padding(bottom = if (bottomBar) 84.dp else 12.dp)
        .clip(RoundedCornerShape(com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens.InsetRadius)).background(Ink.ToastSurface)
        .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink.HeroCardInk, fontSize = 13.sp,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        FoldLedgerTextAction("撤销", onUndo, contentColor = Ink.AccentYellow)
    }
}

internal data object QuietIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource) = QuietNode(interactionSource)
}
internal class QuietNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private var focused = androidx.compose.runtime.mutableStateOf(false)
    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect {
                if (it is androidx.compose.foundation.interaction.FocusInteraction) {
                    focused.value = it is androidx.compose.foundation.interaction.FocusInteraction.Focus
                }
            }
        }
    }
    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused.value) drawRect(FoldLedgerColors.AccentYellow, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}
