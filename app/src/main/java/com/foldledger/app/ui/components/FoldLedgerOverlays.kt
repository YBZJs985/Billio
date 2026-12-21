package com.foldledger.app.ui.components

import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import com.foldledger.app.core.adaptive.LocalImeAdaptiveSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.LocalFoldLedgerAppearance
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow

@Immutable
data class FoldLedgerMenuItem(
    val id: String,
    val label: String,
    val icon: ImageVector? = null,
    val leadingContent: (@Composable () -> Unit)? = null,
    val isDanger: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

@Immutable
data class FoldLedgerSelectionOption<T>(
    val value: T,
    val title: String,
    val subtitle: String? = null,
    val leadingContent: (@Composable () -> Unit)? = null
)

/**
 * 1. 统一锚定圆角操作菜单（替代原生直角白色 DropdownMenu / PopupMenu）。
 */
@Composable
fun FoldLedgerActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<FoldLedgerMenuItem>,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopEnd,
    offsetY: Dp = 6.dp,
    minWidth: Dp = 168.dp,
    maxWidth: Dp = 232.dp,
    constrainToWindow: Boolean = false
) {
    val appearance = LocalFoldLedgerAppearance.current
    val style = appearance.control
    val reduceMotion = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    RequestDialogFocus(expanded && items.isNotEmpty())
    val retainExit = !reduceMotion
    if (items.isEmpty() || (!expanded && !retainExit)) return
    val visibleState = remember(retainExit) { MutableTransitionState(false) }
    visibleState.targetState = expanded
    if (!expanded && visibleState.isIdle) return
    val density = LocalDensity.current
    val shadowPadH = 16.dp
    val shadowPadV = 18.dp
    val shadowPadVPx = with(density) { shadowPadV.roundToPx() }
    val shadowPadHPx = with(density) { shadowPadH.roundToPx() }
    val yPx = with(density) { offsetY.roundToPx() } - shadowPadVPx

    val maxMenuHeight = LocalImeAdaptiveSpec.current?.availableHeightDp?.dp?.minus(24.dp)
        ?.coerceIn(48.dp, 340.dp) ?: 300.dp
    val origin = if (alignment == Alignment.TopStart) TransformOrigin(0f, 0f) else TransformOrigin(1f, 0f)
    val popupContent: @Composable () -> Unit = {
        AnimatedVisibility(
            visibleState = visibleState,
            enter = FoldLedgerMotion.menuEnter(reduceMotion, origin, playback),
            exit = FoldLedgerMotion.menuExit(reduceMotion, origin, playback)
        ) {
            val menuRadius = style?.menuRadius?.dp ?: 18.dp
            val menuShape = RoundedCornerShape(menuRadius)
            // 为外扩阴影预留充足缓冲区，避免 AnimatedVisibility 离屏层和 Popup 边界在动画结束时裁剪阴影产生闪烁
            Box(modifier = Modifier.padding(horizontal = shadowPadH, vertical = shadowPadV)) {
                Column(
                    modifier = modifier
                        .widthIn(min = minWidth, max = maxWidth)
                        .softFloatingShadow(
                            cornerRadius = menuRadius,
                            backgroundColor = androidx.compose.ui.graphics.Color.Transparent,
                            shadowColor = panelShadow,
                            elevationDp = 4.dp,
                            blurDp = 12.dp
                        )
                        .modalGlass(menuShape)
                        .then(if (constrainToWindow) Modifier.heightIn(max = maxMenuHeight).verticalScroll(rememberScrollState()) else Modifier)
                        .padding(vertical = 6.dp)
                ) {
                items.forEachIndexed { index, item ->
                    val interactionSource = remember(item.id) { MutableInteractionSource() }
                    val itemColor = when {
                        !item.enabled -> RedesignTokens.InkMuted
                        item.isDanger -> RedesignTokens.DangerRed
                        else -> RedesignTokens.InkPrimary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(style?.radius?.dp ?: 12.dp))
                            .foldInteractionLayer(interactionSource, item.enabled)
                            .foldTactilePress(
                                interactionSource = interactionSource,
                                targetScale = 0.98f,
                                enabled = item.enabled
                            )
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                enabled = item.enabled && expanded,
                                role = Role.Button,
                                onClick = {
                                    onDismissRequest()
                                    item.onClick()
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (item.leadingContent != null) {
                            item.leadingContent.invoke()
                        } else if (item.icon != null) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = itemColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = item.label,
                            fontSize = 14.sp,
                            fontWeight = if (item.isDanger) FontWeight.SemiBold else FontWeight.Medium,
                            color = itemColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (index < items.lastIndex && items[index + 1].isDanger && !item.isDanger) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            thickness = 0.8.dp,
                            color = RedesignTokens.SubtleDivider
                        )
                    }
                }
            }
            }
        }
    }
    val properties = PopupProperties(focusable = expanded, dismissOnBackPress = expanded, dismissOnClickOutside = expanded)
    if (constrainToWindow) {
        val margin = with(density) { 8.dp.roundToPx() }
        val gap = with(density) { offsetY.roundToPx() }
        val alignEnd = alignment == Alignment.TopEnd || alignment == Alignment.BottomEnd
        val innerPosition = remember(gap, margin, alignEnd) { MonthPickerPosition(gap, margin, alignEnd) }
        val compensatedPosition = remember(innerPosition, shadowPadHPx, shadowPadVPx) {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: androidx.compose.ui.unit.IntRect,
                    windowSize: androidx.compose.ui.unit.IntSize,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    popupContentSize: androidx.compose.ui.unit.IntSize
                ): IntOffset {
                    val contentW = (popupContentSize.width - shadowPadHPx * 2).coerceAtLeast(0)
                    val contentH = (popupContentSize.height - shadowPadVPx * 2).coerceAtLeast(0)
                    val base = innerPosition.calculatePosition(
                        anchorBounds,
                        windowSize,
                        layoutDirection,
                        androidx.compose.ui.unit.IntSize(contentW, contentH)
                    )
                    return IntOffset(base.x - shadowPadHPx, base.y - shadowPadVPx)
                }
            }
        }
        Popup(compensatedPosition, onDismissRequest, properties, content = popupContent)
    } else {
        val xOffset = if (alignment == Alignment.TopStart || alignment == Alignment.BottomStart) -shadowPadHPx else shadowPadHPx
        Popup(alignment, IntOffset(xOffset, yPx), onDismissRequest, properties, content = popupContent)
    }
}

@Composable
internal fun FoldLedgerPanelActions(
    showTopDivider: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(
                thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                color = FoldLedgerColors.InputBorderSubtle
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * 2. 统一确认弹层组件（浅灰次要按钮 + 黄色主确认按钮 + 清晰层级）。
 */
@Composable
fun FoldLedgerConfirmDialog(
    title: String,
    message: String? = null,
    confirmText: String = "确认",
    cancelText: String = "取消",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    presentationOverride: OverlayPresentation? = null,
    open: Boolean = true,
    previewContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        presentationOverride = presentationOverride,
        size = OverlaySize.CONFIRMATION,
        open = open,
        placement = OverlayPlacement.CENTER
    ) {
        FoldLedgerModalHeader(title = title, subtitle = message, onClose = onDismiss)
        if (previewContent != null) {
            val previewScroll = rememberScrollState()
            HorizontalDivider(
                thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                color = FoldLedgerColors.WarmLine
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(previewScroll)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = previewContent
            )
        }
        FoldLedgerPanelActions(showTopDivider = previewContent != null) {
            FoldLedgerSecondaryButton(
                text = cancelText,
                onClick = onDismiss
            )
            if (destructive) FoldLedgerDangerButton(confirmText, onConfirm, enabled = confirmEnabled)
            else FoldLedgerPrimaryButton(
                text = confirmText,
                onClick = onConfirm,
                enabled = confirmEnabled
            )
        }
    }
}

/**
 * 3. 统一危险操作确认组件（克制红警示徽章 + 影响说明 + 可选迁移选项槽 + 红色确认按钮）。
 */
@Composable
fun FoldLedgerDangerDialog(
    title: String,
    message: String,
    confirmText: String = "确认删除",
    cancelText: String = "取消",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    presentationOverride: OverlayPresentation? = null,
    open: Boolean = true,
    bodyContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        presentationOverride = presentationOverride,
        size = if (bodyContent == null) OverlaySize.CONFIRMATION else OverlaySize.FORM,
        open = open,
        placement = if (bodyContent == null) OverlayPlacement.CENTER else OverlayPlacement.AUTO
    ) {
        FoldLedgerModalHeader(
            title = title,
            subtitle = message,
            onClose = onDismiss,
            leadingBadge = {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(RedesignTokens.DangerRed.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = RedesignTokens.DangerRed,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
        if (bodyContent != null) {
            val bodyScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .flScrollEdgeEffect(
                        scrollState = bodyScroll,
                        sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                    )
                    .verticalScroll(bodyScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = bodyContent
            )
        }
        FoldLedgerPanelActions(showTopDivider = bodyContent != null) {
            FoldLedgerSecondaryButton(
                text = cancelText,
                onClick = { if (open) onDismiss() }
            )
            FoldLedgerDangerButton(
                text = confirmText,
                onClick = { if (open) onConfirm() },
                enabled = confirmEnabled
            )
        }
    }
}

/**
 * 4. 统一表单编辑弹层组件（P0 底部编辑面板 / P1-P2 受控居中编辑卡片，自带滚动表单体与固定操作区）。
 */
@Composable
fun FoldLedgerFormSheetOrDialog(
    title: String,
    subtitle: String? = null,
    confirmText: String = "保存",
    cancelText: String = "取消",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    presentationOverride: OverlayPresentation? = null,
    open: Boolean = true,
    formContent: @Composable ColumnScope.() -> Unit
) {
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        presentationOverride = presentationOverride,
        size = OverlaySize.FORM,
        open = open
    ) {
        FoldLedgerModalHeader(title = title, subtitle = subtitle, onClose = onDismiss)
        val formScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .flScrollEdgeEffect(
                    scrollState = formScroll,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
                .verticalScroll(formScroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = formContent
        )
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton(
                text = cancelText,
                onClick = { if (open) onDismiss() }
            )
            FoldLedgerPrimaryButton(
                text = confirmText,
                onClick = { if (open) onConfirm() },
                enabled = confirmEnabled
            )
        }
    }
}

/**
 * 5. 统一底部操作面板组件（账单详情快捷操作、日期面板等通用操作承载）。
 */
@Composable
fun FoldLedgerBottomSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    presentationOverride: OverlayPresentation? = null,
    size: OverlaySize = OverlaySize.ACTIONS,
    scrollBody: Boolean = true,
    open: Boolean = true,
    draggableHeader: Boolean = false,
    embedded: Boolean = false,
    footerContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val drag = remember { mutableFloatStateOf(0f) }
    val limit = with(LocalDensity.current) { 64.dp.toPx() }
    FoldLedgerModalContainer(
        embedded = embedded,
        modifier = if (draggableHeader) Modifier.graphicsLayer { translationY = drag.floatValue } else Modifier,
        onDismissRequest = onDismiss,
        presentationOverride = presentationOverride,
        size = size,
        open = open
    ) {
        val handle = if (draggableHeader && it == OverlayPresentation.COMPACT_BOTTOM_SHEET)
            Modifier.draggable(rememberDraggableState { dy ->
                drag.floatValue = (drag.floatValue + dy).coerceAtLeast(0f)
            }, Orientation.Vertical, enabled = open, onDragStopped = { speed ->
                if (drag.floatValue >= limit || speed > limit * 8) onDismiss()
                else drag.floatValue = 0f
            }) else Modifier
        Box(handle) { FoldLedgerModalHeader(title = title, subtitle = subtitle, onClose = onDismiss) }
        val sheetScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .then(
                    if (scrollBody) {
                        Modifier
                            .flScrollEdgeEffect(
                                scrollState = sheetScroll,
                                sides = if (footerContent != null) FLScrollEdgeSides.BottomOnly else FLScrollEdgeSides.None,
                                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                            )
                            .verticalScroll(sheetScroll)
                    } else Modifier
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
        if (footerContent != null) {
            footerContent()
        }
    }
}

/**
 * 6. 统一选择列表组件（支持副标题与前置图标，选中态柔和暖黄高亮）。
 */
@Composable
fun <T> FoldLedgerSelectionSheetOrDialog(
    title: String,
    options: List<FoldLedgerSelectionOption<T>>,
    selectedValue: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    presentationOverride: OverlayPresentation? = null,
    emptyText: String = "暂无可选项",
    open: Boolean = true,
    placement: OverlayPlacement = OverlayPlacement.CENTER,
    onBack: (() -> Unit)? = null,
    footerContent: (@Composable () -> Unit)? = null
) {
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        presentationOverride = presentationOverride,
        size = OverlaySize.SELECTION,
        open = open,
        placement = placement
    ) {
        FoldLedgerModalHeader(title = title, subtitle = subtitle, onClose = onDismiss, onBack = onBack)
        if (options.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emptyText,
                    fontSize = 13.sp,
                    color = FoldLedgerColors.WarmMutedInk
                )
            }
        } else {
            val selectionListState = rememberLazyListState()
            LazyColumn(
                state = selectionListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp)
                    .flScrollEdgeEffect(
                        listState = selectionListState,
                        sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                    )
            ) {
                itemsIndexed(
                    items = options,
                    key = { index, option -> "${index}_${option.title}" }
                ) { index, option ->
                    val isSelected = option.value == selectedValue
                    val interactionSource = remember(index, option.title) { MutableInteractionSource() }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = FoldLedgerWorkspaceTokens.FormRowMinHeight)
                                .foldTactilePress(interactionSource = interactionSource, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                                .foldInteractionLayer(interactionSource, outline = FoldLedgerWorkspaceTokens.ControlShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option.value) }
                                )
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            if (option.leadingContent != null) {
                                option.leadingContent.invoke()
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = option.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = FoldLedgerColors.WarmInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!option.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = option.subtitle,
                                        fontSize = 12.sp,
                                        color = FoldLedgerColors.WarmMutedInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            BillioRadioDot(selected = isSelected)
                        }
                        if (index < options.lastIndex) {
                            HorizontalDivider(
                                thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                                color = FoldLedgerColors.WarmLine
                            )
                        }
                    }
                }
            }
        }
        if (footerContent != null) {
            footerContent()
        }
    }
}
