package com.foldledger.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon

/**
 * 轻量分区标题，克制字重与柔灰字色，不增加多余背景或装饰线。
 */
@Composable
internal fun BillioSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        color = Colors.WarmMutedInk,
        modifier = modifier.padding(top = 10.dp, bottom = 4.dp)
    )
}

/**
 * 大数字金额直接编辑组件：无厚重边框输入框，上方可选极简文字分段，下方等宽大数字居中编辑。
 */
@Composable
internal fun BillioHeroAmountInput(
    amountText: String,
    onAmountChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<String> = emptyList(),
    selectedTabIndex: Int = 0,
    onTabSelect: ((Int) -> Unit)? = null,
    currencySymbol: String = "¥",
    placeholder: String = "0.00",
    hintText: String? = null,
    fontSize: TextUnit = 46.sp,
    amountTestTag: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current
    val currencyTargetColor = if (focused) Colors.WarmInk else Colors.WarmMutedInk
    val currencyColor by animateColorAsState(
        targetValue = currencyTargetColor,
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "hero_currency_color"
    )
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) { if (focused) bringIntoView.bringIntoView() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoView),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (tabs.isNotEmpty() && onTabSelect != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 2.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = idx == selectedTabIndex
                    val source = remember(label) { MutableInteractionSource() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(Workspace.ControlShape)
                            .clickable(source, indication = null, role = Role.Tab) { onTabSelect(idx) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Colors.WarmInk else Colors.WarmMutedInk
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 16.dp, height = 3.dp)
                                .clip(Workspace.PillShape)
                                .background(if (selected) Colors.AccentYellow else Color.Transparent)
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = currencySymbol,
                fontSize = 23.sp,
                fontWeight = FontWeight.Medium,
                color = currencyColor,
                modifier = Modifier.padding(end = 5.dp, top = 3.dp)
            )
            androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = Modifier.weight(1f, fill = false),
                contentAlignment = Alignment.Center
            ) {
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val digits = amountText.ifEmpty { placeholder }.length.coerceAtLeast(4)
                val fitted = minOf(fontSize.value, maxWidth.value / (digits * .68f * scale)).sp
                val fieldWidth = minOf(maxWidth, (digits * .68f * fitted.value * scale + 4f).dp)
                if (amountText.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = fitted,
                        fontWeight = FontWeight.SemiBold,
                        color = Colors.WarmRadioBorder,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                BasicTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        val cleaned = buildString {
                            var dotSeen = false
                            for (ch in raw) {
                                when {
                                    ch.isDigit() -> append(ch)
                                    ch == '.' && !dotSeen -> {
                                        dotSeen = true
                                        append(ch)
                                    }
                                }
                            }
                        }
                        val limited = cleaned.split('.').let { parts ->
                            if (parts.size == 2) "${parts[0].take(9)}.${parts[1].take(2)}"
                            else cleaned.take(9)
                        }
                        onAmountChange(limited)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = fitted,
                        fontWeight = FontWeight.SemiBold,
                        color = Colors.WarmInk,
                        textAlign = TextAlign.Center,
                        letterSpacing = (-1.5).sp,
                        fontFeatureSettings = "tnum"
                    ),
                    cursorBrush = SolidColor(Colors.WarmInk),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .width(fieldWidth)
                        .then(if (amountTestTag != null) Modifier.testTag(amountTestTag) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = "金额" }
                )
            }
        }
        if (!hintText.isNullOrBlank()) {
            Text(
                text = hintText,
                fontSize = 11.sp,
                color = if (focused) Colors.WarmSecondaryInk else Colors.WarmMutedInk,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }
}

/**
 * 无边框轻量文本输入行：纸白底 + 底部极细分割线（聚焦时平滑加深，绝无暗黄/土黄聚焦框）。
 */
@Composable
internal fun BillioFormFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    iconKey: PreviewIconKey? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    showBottomDivider: Boolean = true,
    fieldTestTag: String? = null
) {
    var focused by remember { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current
    val lineTarget = if (focused) Colors.WarmLineFocused else Colors.WarmLine
    val lineColor by animateColorAsState(
        targetValue = lineTarget,
        animationSpec = FoldLedgerMotion.settle(if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS),
        label = "form_field_line"
    )
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) { if (focused) bringIntoView.bringIntoView() }

    Column(modifier = modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Workspace.FormRowMinHeight)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (iconKey != null) {
                Icon(
                    imageVector = previewIcon(iconKey),
                    contentDescription = null,
                    tint = Colors.WarmMutedInk,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = Colors.WarmSecondaryInk,
                maxLines = 1
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 14.sp,
                        color = Colors.WarmMutedInk,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (enabled) Colors.WarmInk else Colors.WarmMutedInk,
                        textAlign = TextAlign.End,
                        fontFeatureSettings = "tnum"
                    ),
                    cursorBrush = SolidColor(Colors.WarmInk),
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = label }
                )
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                thickness = if (focused) Workspace.BorderHairline else Workspace.DividerThickness,
                color = lineColor
            )
        }
    }
}

/**
 * 无边框轻量选择行：统一与文本输入行的视觉基线，右侧支持自定义值展示（如 3D 分类图标 / 品牌标）。
 */
@Composable
internal fun BillioFormSelectRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconKey: PreviewIconKey? = null,
    leadingCustom: (@Composable () -> Unit)? = null,
    valueLeading: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    mutedValue: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = true,
    showBottomDivider: Boolean = true
) {
    val source = remember(label, value) { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = Workspace.FormRowMinHeight)
                .clip(Workspace.ControlShape)
                .foldInteractionLayer(source, enabled, outline = Workspace.ControlShape)
                .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                leadingCustom != null -> leadingCustom()
                iconKey != null -> Icon(
                    imageVector = previewIcon(iconKey),
                    contentDescription = null,
                    tint = Colors.WarmMutedInk,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Colors.WarmSecondaryInk,
                    maxLines = 1
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Colors.WarmMutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (valueLeading != null) {
                    valueLeading()
                }
                Text(
                    text = value,
                    fontSize = 14.sp,
                    fontWeight = if (mutedValue) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (mutedValue || !enabled) Colors.WarmMutedInk else Colors.WarmInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showChevron) {
                    Icon(
                        imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                        contentDescription = null,
                        tint = Colors.WarmMutedInk,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                thickness = Workspace.DividerThickness,
                color = Colors.WarmLine
            )
        }
    }
}

/**
 * 精致单选圆点：未选极简细灰环，选中纯黄圆底 + 墨色细对勾。
 */
@Composable
internal fun BillioRadioDot(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(Workspace.RadioSize)
            .clip(CircleShape)
            .background(if (selected) Colors.AccentYellow else Color.Transparent)
            .then(
                if (selected) Modifier
                else Modifier.border(BorderStroke(Workspace.RadioBorderWidth, Colors.WarmRadioBorder), CircleShape)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = Colors.OnAccentYellow,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

/**
 * 精致多选方圆点：与单选视觉同源，避免原生厚重 Checkbox 割裂感。
 */
@Composable
internal fun BillioCheckDot(
    checked: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(Workspace.RadioSize)
            .clip(Workspace.ChipShape)
            .background(if (checked) Colors.AccentYellow else Color.Transparent)
            .then(
                if (checked) Modifier
                else Modifier.border(BorderStroke(Workspace.RadioBorderWidth, Colors.WarmRadioBorder), Workspace.ChipShape)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已勾选",
                tint = Colors.OnAccentYellow,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

/**
 * 统一单选/多选选项行：纸白行 + 极细底部分割线 + 右侧圆点，彻底告别每项套灰框。
 */
@Composable
internal fun BillioOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    multiSelect: Boolean = false,
    showBottomDivider: Boolean = true
) {
    val source = remember(title) { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = Workspace.FormRowMinHeight)
                .clip(Workspace.ControlShape)
                .foldInteractionLayer(source, outline = Workspace.ControlShape)
                .clickable(
                    source,
                    indication = null,
                    role = if (multiSelect) Role.Checkbox else Role.RadioButton,
                    onClick = onClick
                )
                .padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (leading != null) leading()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = Colors.WarmInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Colors.WarmMutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (multiSelect) BillioCheckDot(checked = selected) else BillioRadioDot(selected = selected)
        }
        if (showBottomDivider) {
            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
        }
    }
}

/**
 * 轻量操作行（用于分类操作、账单扩展菜单、设置二级入口等；危险项采用优雅砖红文字，不抢主视线）。
 */
@Composable
internal fun BillioActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    danger: Boolean = false,
    showChevron: Boolean = true,
    showTopDivider: Boolean = true,
    enabled: Boolean = true
) {
    val source = remember(title) { MutableInteractionSource() }
    val ink = if (!enabled) Colors.WarmMutedInk else if (danger) Colors.WarmDangerInk else Colors.WarmInk
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
        }
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = Workspace.FormRowMinHeight)
                .clip(Workspace.ControlShape)
                .foldInteractionLayer(source, enabled, outline = Workspace.ControlShape)
                .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            if (leading != null) leading()
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Colors.WarmMutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) trailing()
            if (showChevron) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                    contentDescription = null,
                    tint = if (danger) Colors.WarmDangerInk.copy(alpha = 0.7f) else Colors.WarmMutedInk,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * 底部固定操作区：由上方滚动容器自身的真实边缘模糊完成过渡，此处仅保留细腻分割过渡，不叠加半透明灰罩。
 */
@Composable
internal fun BillioStickyFooter(
    modifier: Modifier = Modifier,
    surfaceColor: Color = Colors.SheetSurface,
    content: @Composable RowScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(surfaceColor)
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * 折叠屏双栏编辑容器：
 * - 宽屏（内屏横屏 >= 620dp）左右独立分栏，左栏常驻并带竖分割线，右栏独立滚动不牵动左栏；
 * - 窄屏/内屏竖屏单栏自然纵排并自带边缘柔化滚动。
 */
@Composable
internal fun BillioSplitEditorLayout(
    leftPane: @Composable ColumnScope.(isWide: Boolean) -> Unit,
    rightPane: @Composable ColumnScope.(isWide: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    wideThreshold: Dp = 620.dp
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWide = maxWidth >= wideThreshold
        if (isWide) {
            val leftScroll = rememberScrollState()
            val rightScroll = rememberScrollState()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .flScrollEdgeEffect(
                            scrollState = leftScroll,
                            sides = FLScrollEdgeSides.BottomOnly,
                            fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                            blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                        )
                        .verticalScroll(leftScroll)
                ) {
                    leftPane(true)
                }
                VerticalDivider(
                    thickness = Workspace.DividerThickness,
                    color = Colors.WarmLine,
                    modifier = Modifier.heightIn(min = 240.dp)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .flScrollEdgeEffect(
                            scrollState = rightScroll,
                            sides = FLScrollEdgeSides.BottomOnly,
                            fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                            blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                        )
                        .verticalScroll(rightScroll)
                ) {
                    rightPane(true)
                }
            }
        } else {
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .flScrollEdgeEffect(
                        scrollState = scroll,
                        sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                    )
                    .verticalScroll(scroll)
            ) {
                leftPane(false)
                Spacer(Modifier.height(6.dp))
                rightPane(false)
            }
        }
    }
}

/**
 * 金额隐私切换组件：支持双向错峰老虎机滚筒动画（明文滚出 & 滚回 **），
 * 共享固定单行容器与基线，杜绝布局高度跳变与隐藏态语义泄露。
 */
@Composable
internal fun BillioPrivacyAmount(
    revealed: Boolean,
    actualText: String,
    maskedText: String = "**",
    color: Color,
    maskedColor: Color = color.copy(alpha = 0.72f),
    fontSize: TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    textAlign: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = TextUnit.Unspecified
) {
    val reduceMotion = LocalReduceMotion.current
    val targetText = if (revealed) actualText else maskedText
    val targetColor = if (revealed) color else maskedColor
        val textMeasurer = rememberTextMeasurer()

    val rollAnim = remember { Animatable(1f) }
    var previousRevealed by remember { mutableStateOf(revealed) }
    var rollingFrom by remember { mutableStateOf(targetText) }
    var rollingTo by remember { mutableStateOf(targetText) }
    var rollingToReveal by remember { mutableStateOf(revealed) }

    LaunchedEffect(revealed, targetText, reduceMotion) {
        if (reduceMotion) {
            previousRevealed = revealed
            rollingFrom = targetText
            rollingTo = targetText
            rollAnim.snapTo(1f)
        } else if (previousRevealed != revealed || rollingTo != targetText) {
            rollingFrom = rollingTo
            rollingTo = targetText
            rollingToReveal = revealed
            previousRevealed = revealed
            rollAnim.snapTo(0f)
            rollAnim.animateTo(1f, FoldLedgerMotion.settle(FoldLedgerMotion.BarsMs))
        } else {
            rollingTo = targetText
        }
    }

    val textStyle = TextStyle(
        fontSize = fontSize,
        fontWeight = fontWeight,
        color = targetColor,
        lineHeight = lineHeight,
        textAlign = textAlign,
        fontFeatureSettings = "tnum"
    )

    val pendingRoll = !reduceMotion && (previousRevealed != revealed || rollingTo != targetText)
    val isRolling = !reduceMotion && (pendingRoll || rollAnim.value < 1f)
    val effectiveFrom = if (pendingRoll) rollingTo else rollingFrom
    val effectiveTo = if (pendingRoll) targetText else rollingTo
    val effectiveToReveal = if (pendingRoll) revealed else rollingToReveal
    val fromLayout = remember(effectiveFrom, textStyle) { textMeasurer.measure(effectiveFrom, style = textStyle) }
    val toLayout = remember(effectiveTo, textStyle) { textMeasurer.measure(effectiveTo, style = textStyle) }

    val layoutText = targetText
    Text(
        text = layoutText,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        style = textStyle,
        modifier = modifier
            .then(
                if (isRolling) {
                    Modifier
                        .clip(Workspace.ControlShape)
                        .drawWithContent {
                            val p = if (pendingRoll) 0f else rollAnim.value.coerceIn(0f, 1f)
                            val cols = maxOf(effectiveFrom.length, effectiveTo.length).coerceIn(1, 16)
                            val direction = if (effectiveToReveal) 1f else -1f
                            val slotH = size.height.coerceAtLeast(1f)
                            val reelDigits = charArrayOf('8', '3', '6', '1', '9', '5', '2', '7')

                            val toTotalW = toLayout.size.width.toFloat()
                            val toStartX = when (textAlign) {
                                TextAlign.End, TextAlign.Right -> (size.width - toTotalW).coerceAtLeast(0f)
                                TextAlign.Center -> ((size.width - toTotalW) / 2f).coerceAtLeast(0f)
                                else -> 0f
                            }
                            val fromTotalW = fromLayout.size.width.toFloat()
                            val fromStartX = when (textAlign) {
                                TextAlign.End, TextAlign.Right -> (size.width - fromTotalW).coerceAtLeast(0f)
                                TextAlign.Center -> ((size.width - fromTotalW) / 2f).coerceAtLeast(0f)
                                else -> 0f
                            }

                            for (i in 0 until cols) {
                                val startChar = effectiveFrom.getOrNull(i)
                                val endChar = effectiveTo.getOrNull(i)
                                if (startChar == null && endChar == null) continue

                                val stagger = (i.toFloat() / cols.coerceAtLeast(1)) * 0.28f
                                val localP = ((p - stagger) / (1f - stagger).coerceAtLeast(0.24f)).coerceIn(0f, 1f)

                                // 精确使用 TextMeasurer 的真实字形包围盒坐标，确保 localP=1.0 时与静态 Text 0px 误差衔接
                                val endBox = if (endChar != null && i < effectiveTo.length) toLayout.getBoundingBox(i) else null
                                val startBox = if (startChar != null && i < effectiveFrom.length) fromLayout.getBoundingBox(i) else null
                                val drawX = when {
                                    endBox != null -> toStartX + endBox.left
                                    startBox != null -> fromStartX + startBox.left
                                    else -> toStartX
                                }
                                if (drawX > size.width + 2f) continue

                                // 对于即将消失的尾部字符（如金额收起为 "**"），平滑向上/下滚出淡出，不引起宽度跳变
                                if (endChar == null && startChar != null) {
                                    val fadeAlpha = (1f - localP).coerceIn(0f, 1f)
                                    if (fadeAlpha > 0.02f) {
                                        val layout = textMeasurer.measure(startChar.toString(), style = textStyle)
                                        val offsetY = -direction * localP * slotH * 0.65f
                                        drawText(
                                            textLayoutResult = layout,
                                            color = targetColor,
                                            alpha = fadeAlpha,
                                            topLeft = androidx.compose.ui.geometry.Offset(drawX, offsetY)
                                        )
                                    }
                                    continue
                                }

                                val safeStart = startChar ?: (if (effectiveToReveal) '*' else ' ')
                                val safeEnd = endChar!!
                                val isPunctuation = safeEnd == '.' || safeEnd == ',' || safeEnd == '¥' || safeEnd == '+' || safeEnd == '-'
                                val steps = if (isPunctuation) 1 else 3
                                val exactStep = localP * steps
                                val stepIdx = exactStep.toInt().coerceIn(0, steps)
                                val frac = exactStep - stepIdx

                                fun charAtStep(s: Int): Char = when {
                                    s <= 0 -> safeStart
                                    s >= steps -> safeEnd
                                    isPunctuation -> safeEnd
                                    else -> reelDigits[(i * 3 + s) % reelDigits.size]
                                }

                                val curCh = charAtStep(stepIdx).toString()
                                val curLayout = textMeasurer.measure(curCh, style = textStyle)
                                // 与真实 Text 保持同一顶部基线（y = 0f），彻底消除收尾 1-2px 纵向抽动
                                val baseY = 0f
                                val offsetCurY = if (stepIdx >= steps) baseY else baseY - direction * frac * slotH * 0.78f
                                val curAlpha = if (stepIdx >= steps) 1f else (1f - frac * 0.80f).coerceIn(0f, 1f)
                                drawText(
                                    textLayoutResult = curLayout,
                                    color = targetColor,
                                    alpha = curAlpha,
                                    topLeft = androidx.compose.ui.geometry.Offset(drawX, offsetCurY)
                                )

                                if (stepIdx < steps && frac > 0.02f) {
                                    val nextCh = charAtStep((stepIdx + 1).coerceAtMost(steps)).toString()
                                    val nextLayout = textMeasurer.measure(nextCh, style = textStyle)
                                    val offsetNextY = baseY + direction * (1f - frac) * slotH * 0.78f
                                    drawText(
                                        textLayoutResult = nextLayout,
                                        color = targetColor,
                                        alpha = (0.20f + frac * 0.80f).coerceIn(0f, 1f),
                                        topLeft = androidx.compose.ui.geometry.Offset(drawX, offsetNextY)
                                    )
                                }
                            }
                        }
                } else Modifier
            )
            .then(
                if (revealed) Modifier else Modifier.clearAndSetSemantics {
                    contentDescription = "已隐藏金额"
                }
            )
    )
}

/**
 * 通用删除与迁移确认主体：大图标摘要 + 明确不可逆后果说明 + 迁移目标选择行。
 */
@Composable
internal fun BillioDeleteMigrationConfirm(
    title: String,
    consequenceText: String,
    heroIcon: @Composable () -> Unit,
    targetLabel: String,
    targetValue: String,
    onPickTarget: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(Workspace.InsetShape)
                    .background(Colors.WarmSoftSurface),
                contentAlignment = Alignment.Center
            ) {
                heroIcon()
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Colors.WarmInk
                )
                Text(
                    text = consequenceText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Colors.WarmMutedInk
                )
            }
        }
        BillioSectionLabel(text = "迁移目标")
        BillioFormSelectRow(
            label = targetLabel,
            value = targetValue,
            onClick = onPickTarget,
            iconKey = PreviewIconKey.PRICE_TAG,
            showBottomDivider = false
        )
    }
}
