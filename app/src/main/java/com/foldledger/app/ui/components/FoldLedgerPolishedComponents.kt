package com.foldledger.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon

internal enum class FoldLedgerTint {
    GOLD,
    BLUE,
    GREEN,
    CORAL,
    VIOLET,
    SLATE,
    AMBER,
    DANGER,
    WECHAT,
    ALIPAY;

    fun colors(): Pair<Color, Color> = when (this) {
        GOLD -> Colors.TintGoldSoft to Colors.TintGoldInk
        BLUE -> Colors.TintBlueSoft to Colors.TintBlueInk
        GREEN -> Colors.TintGreenSoft to Colors.TintGreenInk
        CORAL -> Colors.TintCoralSoft to Colors.TintCoralInk
        VIOLET -> Colors.TintVioletSoft to Colors.TintVioletInk
        SLATE -> Colors.TintSlateSoft to Colors.TintSlateInk
        AMBER -> Colors.TintAmberSoft to Colors.TintAmberInk
        DANGER -> Colors.DangerSurfaceSoft to Colors.DangerRed
        WECHAT -> Colors.WeChatGreenSoft to Colors.WeChatGreen
        ALIPAY -> Colors.AlipayBlueSoft to Colors.AlipayBlue
    }
}

internal fun tintFromToken(token: String): FoldLedgerTint = when (token.lowercase()) {
    "gold", "yellow" -> FoldLedgerTint.GOLD
    "blue" -> FoldLedgerTint.BLUE
    "alipay" -> FoldLedgerTint.ALIPAY
    "green", "emerald" -> FoldLedgerTint.GREEN
    "wechat" -> FoldLedgerTint.WECHAT
    "coral", "red", "rose" -> FoldLedgerTint.CORAL
    "violet", "purple", "indigo" -> FoldLedgerTint.VIOLET
    "amber" -> FoldLedgerTint.AMBER
    else -> FoldLedgerTint.SLATE
}

/**
 * 统一升级为无方块底座的双色描边小图标（彻底替换「浅色圆角方块底座 + 线条图标」风格）。
 */
@Composable
internal fun FoldLedgerIconBadge(
    icon: ImageVector,
    tint: FoldLedgerTint = FoldLedgerTint.SLATE,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    circular: Boolean = false
) {
    val glyphSize = (iconSize + 5.dp).coerceAtMost(size)
    val (_, accentInk) = tint.colors()
    Box(
        modifier = modifier.size(glyphSize),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (tint == FoldLedgerTint.DANGER || tint == FoldLedgerTint.WECHAT || tint == FoldLedgerTint.ALIPAY) accentInk else Colors.IconStrokePrimary,
            modifier = Modifier.size(glyphSize)
        )
    }
}

@Composable
internal fun FoldLedgerIconBadge(
    iconKey: PreviewIconKey,
    tint: FoldLedgerTint = FoldLedgerTint.SLATE,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    circular: Boolean = false
) {
    val glyph = remember(iconKey, tint) { mapPreviewIconToFeatureGlyph(iconKey, tint) }
    val glyphSize = (iconSize + 6.dp).coerceAtMost(size)
    Box(
        modifier = modifier.size(glyphSize),
        contentAlignment = Alignment.Center
    ) {
        BillioFeatureIcon(
            glyph = glyph,
            size = glyphSize
        )
    }
}

/**
 * 语义化精简胶囊标签（可选圆点或小图标，可选点击）。
 */
@Composable
internal fun FoldLedgerStatusPill(
    text: String,
    tint: FoldLedgerTint = FoldLedgerTint.SLATE,
    modifier: Modifier = Modifier,
    iconKey: PreviewIconKey? = null,
    showDot: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val (bg, fg) = tint.colors()
    val source = remember(text) { MutableInteractionSource() }
    val base = modifier
        .then(if (onClick != null) Modifier.foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE) else Modifier)
        .clip(Workspace.PillShape)
        .background(bg)
        .then(
            if (onClick != null) {
                Modifier
                    .foldInteractionLayer(source, outline = Workspace.PillShape)
                    .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            } else Modifier
        )
        .padding(horizontal = 8.dp, vertical = 4.dp)
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showDot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
        }
        if (iconKey != null) {
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
            )
        }
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 带柔色图形徽章的精致动作磁贴，彻底替代粗糙纯灰容器+纯文字按钮。
 */
@Composable
internal fun FoldLedgerActionTile(
    title: String,
    iconKey: PreviewIconKey,
    tint: FoldLedgerTint,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badge: String? = null,
    enabled: Boolean = true
) {
    val source = remember(title) { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE, enabled = enabled)
            .clip(Workspace.ControlShape)
            .background(Colors.WarmSoftSurface)
            .foldInteractionLayer(source, enabled, outline = Workspace.ControlShape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val (_, fg) = tint.colors()
        Icon(
            imageVector = previewIcon(iconKey),
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(19.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Colors.InkPrimary else Colors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = Colors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            FoldLedgerStatusPill(badge, tint)
        } else {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                contentDescription = null,
                tint = Colors.InkMuted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/**
 * 精致图标信息行 / 跳转行（替代丑陋纯灰文字 KV 与误用的下拉 SelectField）。
 */
@Composable
internal fun FoldLedgerDetailRow(
    title: String,
    value: String? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconKey: PreviewIconKey? = null,
    tint: FoldLedgerTint = FoldLedgerTint.SLATE,
    valueTint: Color = Colors.InkPrimary,
    pillText: String? = null,
    pillTint: FoldLedgerTint = FoldLedgerTint.SLATE,
    onClick: (() -> Unit)? = null
) {
    val source = remember(title, value) { MutableInteractionSource() }
    val clickableMod = if (onClick != null) {
        Modifier
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(Workspace.ControlShape)
            .foldInteractionLayer(source, outline = Workspace.ControlShape)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
    } else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(clickableMod)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconKey != null) {
            val (_, fg) = tint.colors()
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Colors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = Colors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!pillText.isNullOrBlank()) {
            FoldLedgerStatusPill(pillText, pillTint)
        }
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                contentDescription = null,
                tint = Colors.InkMuted,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * 带丝滑动效的多段比例条（用图形直观表达公式、构成、抵扣、额度与进度）。
 */
@Composable
internal fun FoldLedgerVisualBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = Colors.SoftRecessedBg,
    animationKey: Any = segments
) {
    val reduced = LocalReduceMotion.current
    val playback = LocalMotionPlayback.current
    var started by remember(animationKey) { mutableStateOf(reduced) }
    LaunchedEffect(animationKey, reduced) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = FoldLedgerMotion.settle(if (reduced) 0 else FoldLedgerMotion.BarsMs * playback),
        label = "visual_bar_reveal"
    )
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(trackColor, cornerRadius = radius)
        val total = segments.sumOf { it.first.coerceAtLeast(0f).toDouble() }.toFloat()
        if (total <= 0f) return@Canvas
        val gap = if (segments.count { it.first > 0f } > 1) 2.5.dp.toPx() else 0f
        var cursorX = 0f
        val availableWidth = size.width
        segments.forEachIndexed { idx, (raw, color) ->
            val frac = (raw.coerceAtLeast(0f) / total).coerceIn(0f, 1f)
            if (frac <= 0f) return@forEachIndexed
            val segWidth = (availableWidth * frac * progress - if (idx > 0) gap else 0f).coerceAtLeast(0f)
            if (segWidth > 0.5f) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cursorX, 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = radius
                )
            }
            cursorX += availableWidth * frac * progress
        }
    }
}

/**
 * 精致指标小卡（替代无层次的灰块文字）。
 */
@Composable
internal fun FoldLedgerMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    valueColor: Color = Colors.InkPrimary
) {
    Column(
        modifier = modifier
            .clip(Workspace.ControlShape)
            .background(Colors.WarmSoftSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (dotColor != null) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Colors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 图形化空态占位，取代冰冷的一行字。
 */
@Composable
internal fun FoldLedgerEmptyGraphic(
    iconKey: PreviewIconKey,
    title: String,
    modifier: Modifier = Modifier,
    tint: FoldLedgerTint = FoldLedgerTint.GOLD,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FoldLedgerIconBadge(
            iconKey = iconKey,
            tint = tint,
            size = 52.dp,
            iconSize = 24.dp,
            circular = true
        )
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = Colors.InkSecondary,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.width(1.dp))
            FoldLedgerSecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}
