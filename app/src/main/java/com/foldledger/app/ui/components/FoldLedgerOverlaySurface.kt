package com.foldledger.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.WindowWidthTier
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow

enum class OverlayPresentation {
    COMPACT_BOTTOM_SHEET,
    MEDIUM_DIALOG,
    EXPANDED_DIALOG
}

enum class OverlayPlacement {
    AUTO,
    BOTTOM_SHEET,
    CENTER
}

/**
 * 基于窗口实时 dp 尺寸映射三形态弹层呈现方式，禁止等比放大外屏弹窗。
 */
fun resolveOverlayPresentation(
    maxWidth: Dp,
    maxHeight: Dp
): OverlayPresentation {
    return when {
        maxWidth < 520.dp -> OverlayPresentation.COMPACT_BOTTOM_SHEET
        maxWidth >= 720.dp && maxWidth > maxHeight -> OverlayPresentation.EXPANDED_DIALOG
        else -> OverlayPresentation.MEDIUM_DIALOG
    }
}

/**
 * 基于全局 AdaptiveLayoutSpec 推导三形态弹层呈现方式。
 */
fun resolveOverlayPresentation(spec: AdaptiveLayoutSpec?): OverlayPresentation {
    if (spec == null) return OverlayPresentation.COMPACT_BOTTOM_SHEET
    return when (spec.layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT -> OverlayPresentation.COMPACT_BOTTOM_SHEET
        AppLayoutMode.COMPACT_LANDSCAPE -> {
            if (spec.windowWidthDp >= 720) OverlayPresentation.EXPANDED_DIALOG
            else OverlayPresentation.MEDIUM_DIALOG
        }
        AppLayoutMode.MEDIUM_PORTRAIT -> OverlayPresentation.MEDIUM_DIALOG
        AppLayoutMode.EXPANDED_DUAL_PANE -> {
            if (spec.widthTier == WindowWidthTier.EXPANDED) OverlayPresentation.EXPANDED_DIALOG
            else OverlayPresentation.MEDIUM_DIALOG
        }
    }
}

@Composable
fun FoldLedgerPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    cornerRadius: Dp? = null
) {
    val style = LocalFoldLedgerAppearance.current.control
    val radius = cornerRadius ?: style?.radius?.dp ?: FoldLedgerActionTokens.Radius
    val shape = RoundedCornerShape(radius)
    val textColor = if (enabled) FoldLedgerActionTokens.OnPrimary else RedesignTokens.InkMuted

    Box(
        modifier = modifier
            .then(if (style == null) Modifier.height(height) else Modifier.heightIn(min = style.minHeight.dp))
            .foldLedgerActionSurface(onClick, shape, enabled)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = if (style == null) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FoldLedgerSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val style = LocalFoldLedgerAppearance.current.control
    val radius = style?.radius?.dp ?: FoldLedgerActionTokens.Radius
    val shape = RoundedCornerShape(radius)

    Box(
        modifier = modifier
            .then(if (style == null) Modifier.height(height) else Modifier.heightIn(min = style.minHeight.dp))
            .foldTactilePress(interactionSource = interactionSource, enabled = enabled)
            .then(if (liquidPreview) Modifier.neutralControl(shape)
                else Modifier.clip(shape).background(FoldLedgerColors.WarmSoftSurface)
                    .border(BorderStroke(FoldLedgerWorkspaceTokens.DividerThickness, FoldLedgerColors.WarmLine), shape))
            .foldInteractionLayer(interactionSource, enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { if (enabled) onClick() }
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) RedesignTokens.InkPrimary else RedesignTokens.InkMuted,
            maxLines = if (style == null) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FoldLedgerDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    cornerRadius: Dp? = null
) {
    val style = LocalFoldLedgerAppearance.current.control
    val radius = cornerRadius ?: style?.radius?.dp ?: FoldLedgerActionTokens.Radius
    val shape = RoundedCornerShape(radius)

    Box(
        modifier = modifier
            .then(if (style == null) Modifier.height(height) else Modifier.heightIn(min = style.minHeight.dp))
            .foldLedgerActionSurface(onClick, shape, enabled, colors = FoldLedgerActionTokens.Danger)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) FoldLedgerColors.SheetSurface else RedesignTokens.InkSecondary,
            maxLines = if (style == null) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 轻拟态圆角凹槽输入框，用于表单编辑、搜索与自定义筛选条件输入。
 */
@Composable
fun FoldLedgerInputField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    singleLine: Boolean = true,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingContent: (@Composable () -> Unit)? = null,
    showClearButton: Boolean = true,
    readOnly: Boolean = false,
    textFieldModifier: Modifier = Modifier,
    valueStyle: TextStyle? = null,
    onInsetSurface: Boolean = false,
    revealPassword: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val bringIntoView = remember { BringIntoViewRequester() }
    val imeBottom = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    LaunchedEffect(focused, imeBottom) { if (focused) bringIntoView.bringIntoView() }
    val appearance = LocalFoldLedgerAppearance.current
    val style = appearance.control
    val type = appearance.type
    val secondary = type?.secondary ?: RedesignTokens.InkSecondary
    val shape = RoundedCornerShape(style?.radius?.dp ?: FoldLedgerWorkspaceTokens.ControlRadius)
    val borderColor = when {
        isError -> RedesignTokens.DangerRed
        focused -> FoldLedgerColors.WarmLineFocused
        else -> if (style?.filledField == false) secondary else FoldLedgerColors.WarmLine
    }
    val borderWidth = if (focused || isError) {
        FoldLedgerWorkspaceTokens.FocusBorderWidth
    } else {
        FoldLedgerWorkspaceTokens.BorderHairline
    }
    val containerBg = if (onInsetSurface || style?.filledField == false) {
        RedesignTokens.SheetSurface
    } else {
        FoldLedgerColors.WarmSoftSurface
    }

    Column(modifier = modifier.bringIntoViewRequester(bringIntoView)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = secondary,
                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = style?.minHeight?.dp ?: 46.dp)
                .then(if (liquidPreview) Modifier.neutralControl(shape) else Modifier.clip(shape).background(containerBg))
                .then(if (liquidPreview && !focused && !isError) Modifier else Modifier.border(borderWidth, borderColor, shape))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = valueStyle?.fontSize ?: 14.sp,
                        color = RedesignTokens.InkMuted,
                        maxLines = if (singleLine) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    readOnly = readOnly,
                    singleLine = singleLine,
                    textStyle = valueStyle ?: TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = RedesignTokens.InkPrimary
                    ),
                    cursorBrush = SolidColor(RedesignTokens.InkPrimary),
                    keyboardOptions = keyboardOptions,
                    visualTransformation = if (!revealPassword && keyboardOptions.keyboardType == androidx.compose.ui.text.input.KeyboardType.Password)
                        androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    keyboardActions = keyboardActions,
                    modifier = textFieldModifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .semantics {
                            val fieldName = label?.takeIf { it.isNotBlank() } ?: placeholder
                            if (fieldName.isNotBlank()) contentDescription = fieldName
                            if (isError && supportingText != null) error(supportingText)
                        }
                )
            }
            if (showClearButton && value.isNotEmpty() && enabled && !readOnly) {
                Box(
                    modifier = Modifier
                        .size(FoldLedgerWorkspaceTokens.IconActionVisualSize)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClick = { onValueChange("") }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(FoldLedgerWorkspaceTokens.ClearIconVisualSize)
                            .clip(CircleShape)
                            .background(FoldLedgerColors.ClearButtonBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空",
                            tint = RedesignTokens.InkSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
        if (!supportingText.isNullOrBlank()) {
            Text(
                text = supportingText,
                fontSize = 11.sp,
                color = if (isError) RedesignTokens.DangerRed else secondary,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }
    }
}

enum class OverlaySize(
    internal val minWidth: Dp,
    internal val maxWidth: Dp,
    internal val maxHeight: Dp
) {
    CONFIRMATION(260.dp, 344.dp, 390.dp),
    ACTIONS(260.dp, 360.dp, 410.dp),
    FORM(280.dp, 420.dp, 612.dp),
    SELECTION(272.dp, 400.dp, 510.dp),
    WORKSPACE(300.dp, 480.dp, 500.dp),
    DATE_PICKER(260.dp, 600.dp, 548.dp),
    SUBSCRIPTION_EDITOR(280.dp, 720.dp, 620.dp),
    AUTO_PAYMENT(272.dp, 530.dp, 490.dp),
    PAYMENT_DIAGNOSTICS(280.dp, 760.dp, 720.dp)
}

@Composable
internal fun Modifier.foldLedgerSafeDrawing(fallback: WindowInsets? = null): Modifier {
    val safeDrawing = WindowInsets.safeDrawing
    return windowInsetsPadding(if (fallback == null) safeDrawing else safeDrawing.union(fallback))
}

@Composable
fun FoldLedgerModalContainer(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    presentationOverride: OverlayPresentation? = null,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    size: OverlaySize = OverlaySize.SELECTION,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    open: Boolean = true,
    embedded: Boolean = false,
    panelRegion: PaddingValues = PaddingValues(0.dp),
    fallbackSafeInsets: WindowInsets? = null,
    onExitFinished: (() -> Unit)? = null,
    placement: OverlayPlacement = OverlayPlacement.AUTO,
    showDragHandle: Boolean = false,
    content: @Composable ColumnScope.(OverlayPresentation) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val appearance = LocalFoldLedgerAppearance.current
    val style = appearance.control
    val feedback = appearance.feedback
    val visibleState = remember { MutableTransitionState(reduceMotion && open) }
    val scrimState = remember { MutableTransitionState(reduceMotion && open) }
    visibleState.targetState = open
    scrimState.targetState = open
    if (!open && (reduceMotion || (visibleState.isIdle && (!embedded || scrimState.isIdle)))) {
        androidx.compose.runtime.LaunchedEffect(onExitFinished) { onExitFinished?.invoke() }
        return
    }
    val playback = LocalMotionPlayback.current
    val isCompactAlert = size == OverlaySize.CONFIRMATION
    val stack = LocalDialogOverlayStack.current
    val dialogId = remember(stack) { stack.allocateId() }
    if (!embedded) {
        DisposableEffect(stack, dialogId) {
            stack.register(dialogId, isCompactAlert, open)
            onDispose { stack.unregister(dialogId) }
        }
        LaunchedEffect(stack, dialogId, isCompactAlert, open) {
            stack.update(dialogId, isCompactAlert, open)
        }
    }
    val coveredByFull by remember(stack, dialogId, embedded) {
        derivedStateOf { !embedded && stack.isCoveredByFullDialog(dialogId) }
    }
    val coveredByAlert by remember(stack, dialogId, embedded) {
        derivedStateOf { !embedded && stack.isCoveredByAlertOnly(dialogId) }
    }
    val hasLowerDialog by remember(stack, dialogId, embedded) {
        derivedStateOf { !embedded && stack.hasOpenLowerDialog(dialogId) }
    }
    val stackDuration = if (reduceMotion) 0 else FoldLedgerMotion.PANEL_EXIT_MS * playback
    val stackAlphaTarget = if (coveredByFull) 0f else 1f
    val stackAlpha by animateFloatAsState(
        targetValue = stackAlphaTarget,
        animationSpec = FoldLedgerMotion.settle(stackDuration),
        label = "dialog_stack_alpha"
    )
    val stackScaleTarget = when {
        coveredByFull -> 0.96f
        coveredByAlert -> 0.975f
        else -> 1f
    }
    val stackScale by animateFloatAsState(
        targetValue = stackScaleTarget,
        animationSpec = FoldLedgerMotion.settle(stackDuration),
        label = "dialog_stack_scale"
    )

    val surface: @Composable () -> Unit = {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = stackAlpha }
        ) {
            val presentation = presentationOverride ?: resolveOverlayPresentation(maxWidth, maxHeight)
            val atBottom = when (placement) {
                OverlayPlacement.BOTTOM_SHEET -> true
                OverlayPlacement.CENTER -> false
                OverlayPlacement.AUTO -> presentation == OverlayPresentation.COMPACT_BOTTOM_SHEET
            }
            AnimatedVisibility(
                visibleState = scrimState,
                enter = if (feedback == null || reduceMotion) FoldLedgerMotion.scrimEnter(reduceMotion)
                    else foldFadeIn(feedback.duration(feedback.panelMs) * playback),
                exit = if (feedback == null || reduceMotion) FoldLedgerMotion.scrimExit(reduceMotion)
                    else foldFadeOut(feedback.duration(feedback.panelMs) * playback)
            ) {
                val scrimColor = when {
                    embedded && LocalPaymentWindow.current -> FoldLedgerColors.ScrimOverlay
                    !open && !isCompactAlert && hasLowerDialog -> Color.Transparent
                    isCompactAlert -> GlassPalette.modalAlertScrim
                    else -> GlassPalette.modalScrim
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = dismissOnClickOutside && open && !coveredByFull && !coveredByAlert,
                            onClick = onDismissRequest
                        )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .foldLedgerSafeDrawing(fallbackSafeInsets)
                    .padding(panelRegion),
                contentAlignment = if (atBottom) Alignment.BottomCenter else Alignment.Center
            ) {
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = if (atBottom) FoldLedgerMotion.sheetEnter(reduceMotion, playback)
                        else FoldLedgerMotion.dialogEnter(reduceMotion, playback),
                    exit = if (atBottom) FoldLedgerMotion.sheetExit(reduceMotion, playback)
                        else FoldLedgerMotion.dialogExit(reduceMotion, playback)
                ) {
                    val radius = if (embedded) FoldLedgerWorkspaceTokens.FloatingRadius else style?.panelRadius?.dp ?: 22.dp
                    val shape = RoundedCornerShape(radius)
                    val shadowBlur = style?.panelShadow?.dp ?: 18.dp
                    // 将阴影外扩留白包入 AnimatedVisibility 的离屏层内部，消除动画末帧阴影突现闪烁
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = stackScale
                                scaleY = stackScale
                            }
                            .padding(
                                horizontal = if (embedded) 8.dp else 16.dp,
                                vertical = if (embedded || atBottom) 16.dp else 22.dp
                            )
                    ) {
                        Column(
                            modifier = modifier
                                .widthIn(min = size.minWidth, max = if (size == OverlaySize.SUBSCRIPTION_EDITOR && atBottom) OverlaySize.FORM.maxWidth else size.maxWidth)
                                .heightIn(max = size.maxHeight)
                                .softFloatingShadow(
                                    cornerRadius = radius,
                                    backgroundColor = Color.Transparent,
                                    shadowColor = panelShadow,
                                    elevationDp = 6.dp,
                                    blurDp = shadowBlur
                                )
                                .modalGlass(shape)
                                .pointerInput(open, coveredByFull, coveredByAlert) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            if (!open || coveredByFull || coveredByAlert) {
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                                }
                                .padding(contentPadding),
                            verticalArrangement = Arrangement.spacedBy(
                                if (size == OverlaySize.AUTO_PAYMENT) 6.dp else FoldLedgerWorkspaceTokens.ModalSectionGap
                            )
                        ) {
                            if (showDragHandle && atBottom) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(
                                                width = FoldLedgerWorkspaceTokens.HandleWidth,
                                                height = FoldLedgerWorkspaceTokens.HandleHeight
                                            )
                                            .clip(FoldLedgerWorkspaceTokens.PillShape)
                                            .background(FoldLedgerColors.WarmHandle)
                                    )
                                }
                            }
                            content(presentation)
                        }
                    }
                }
            }
        }
    }
    if (embedded) surface()
    else FoldLedgerEdgeDialog(
        onDismissRequest = onDismissRequest,
        open = open,
        dismissOnBackPress = dismissOnBackPress && !coveredByFull && !coveredByAlert,
        dismissOnClickOutside = dismissOnClickOutside && !coveredByFull && !coveredByAlert,
        blurBackdrop = coveredByAlert,
        surface = surface
    )
}

@Composable
internal fun FoldLedgerEdgeDialog(
    onDismissRequest: () -> Unit,
    open: Boolean,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    blurBackdrop: Boolean = false,
    surface: @Composable () -> Unit
) {
    RequestDialogFocus(open)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val darkTheme = FoldLedgerColors.isDark
        DisposableEffect(dialogWindow, darkTheme) {
            dialogWindow?.let { window ->
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
                window.setDimAmount(0f)
                window.setWindowAnimations(0)
                @Suppress("DEPRECATION")
                window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
            onDispose {}
        }
        val children = remember { DialogFocus() }
        val nextDepth = LocalDialogDepth.current + 1
        androidx.compose.runtime.CompositionLocalProvider(
            LocalDialogFocus provides children,
            LocalDialogDepth provides nextDepth
        ) {
            Box(Modifier.fillMaxSize().focusBackdrop(children.active || blurBackdrop)) { surface() }
        }
    }
}

@Composable
internal fun FoldLedgerModalHeader(
    title: String,
    subtitle: String? = null,
    onClose: (() -> Unit)? = null,
    leadingBadge: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onBack != null) {
            FoldLedgerIconAction(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                label = "返回",
                onClick = onBack,
                visualSize = FoldLedgerWorkspaceTokens.CompactIconActionVisualSize,
                circular = true,
                containerColor = Color.Transparent,
                iconSize = 20.dp
            )
        }
        if (leadingBadge != null) {
            leadingBadge()
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = FoldLedgerColors.WarmInk
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = FoldLedgerColors.WarmMutedInk
                )
            }
        }
        if (onClose != null) {
            FoldLedgerIconAction(
                icon = Icons.Rounded.Close,
                label = "关闭",
                onClick = onClose,
                visualSize = FoldLedgerWorkspaceTokens.CompactIconActionVisualSize,
                circular = true,
                containerColor = Color.Transparent,
                iconSize = 18.dp
            )
        }
    }
}
