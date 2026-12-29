package com.foldledger.app.ui.subscriptions

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.foldConcentricSelection
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import com.foldledger.app.ui.components.selectionMark
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.foldledger.app.core.designsystem.CategoryIconAssetLoader
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.SubscriptionStatusGlowTokens
import com.foldledger.app.core.designsystem.SubscriptionStatusTokens
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class SubscriptionDueKind {
    OVERDUE,
    TODAY,
    SOON,
    OK,
    IDLE
}

internal fun resolveDueKind(row: SubscriptionEntity, today: LocalDate): SubscriptionDueKind {
    if (!row.statusType.scheduled) return SubscriptionDueKind.IDLE
    val days = row.dueDate.toEpochDay() - today.toEpochDay()
    return when {
        days < 0L -> SubscriptionDueKind.OVERDUE
        days == 0L -> SubscriptionDueKind.TODAY
        days <= 7L -> SubscriptionDueKind.SOON
        else -> SubscriptionDueKind.OK
    }
}

internal fun duePillText(row: SubscriptionEntity, today: LocalDate): String {
    if (!row.statusType.scheduled) {
        return if (row.statusType == SubscriptionStatus.PAUSED) "已暂停" else "已停止"
    }
    val days = row.dueDate.toEpochDay() - today.toEpochDay()
    return when {
        days < 0L -> "已逾期 ${-days} 天"
        days == 0L -> "今天到期"
        days <= 7L -> "${days} 天后到期"
        else -> "剩余 ${days} 天"
    }
}

internal fun cycleDisplayLabel(cycle: SubscriptionCycle, customDays: Int?): String =
    if (cycle == SubscriptionCycle.CUSTOM && customDays != null) "每 $customDays 天" else cycle.label

internal fun formatMd(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

internal fun formatYmdCn(date: LocalDate): String = "${date.year}年${date.monthValue}月${date.dayOfMonth}日"

internal enum class SubscriptionPillTone {
    OVERDUE,
    TODAY,
    SOON,
    NORMAL,
    IDLE,
    OK_BADGE,
    AUTO_TAG
}

internal fun SubscriptionDueKind.toPillTone(): SubscriptionPillTone = when (this) {
    SubscriptionDueKind.OVERDUE -> SubscriptionPillTone.OVERDUE
    SubscriptionDueKind.TODAY -> SubscriptionPillTone.TODAY
    SubscriptionDueKind.SOON -> SubscriptionPillTone.SOON
    SubscriptionDueKind.OK -> SubscriptionPillTone.NORMAL
    SubscriptionDueKind.IDLE -> SubscriptionPillTone.IDLE
}

/**
 * 统一无圆点状态胶囊（已移除小圆点与左侧指示线，统一通过文字、文字色与底色分级）。
 */
@Composable
internal fun SubscriptionStatusPill(
    text: String,
    tone: SubscriptionPillTone,
    modifier: Modifier = Modifier
) {
    val (bg, fg, weight) = when (tone) {
        SubscriptionPillTone.OVERDUE -> Triple(SubscriptionStatusTokens.overdueSurface, SubscriptionStatusTokens.overdueInk, FontWeight.SemiBold)
        SubscriptionPillTone.TODAY -> Triple(SubscriptionStatusTokens.dueTodaySurface, SubscriptionStatusTokens.dueTodayInk, FontWeight.SemiBold)
        SubscriptionPillTone.SOON -> Triple(SubscriptionStatusTokens.dueSoonSurface, SubscriptionStatusTokens.dueSoonInk, FontWeight.SemiBold)
        SubscriptionPillTone.NORMAL -> Triple(SubscriptionStatusTokens.normalSurface, SubscriptionStatusTokens.normalInk, FontWeight.Medium)
        SubscriptionPillTone.IDLE -> Triple(SubscriptionStatusTokens.idleSurface, SubscriptionStatusTokens.idleInk, FontWeight.Medium)
        SubscriptionPillTone.OK_BADGE -> Triple(SubscriptionStatusTokens.okBadgeSurface, SubscriptionStatusTokens.okBadgeInk, FontWeight.SemiBold)
        SubscriptionPillTone.AUTO_TAG -> Triple(SubscriptionStatusTokens.autoTagSurface, SubscriptionStatusTokens.autoTagInk, FontWeight.Medium)
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = weight,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 方案 B：仅对逾期、今天到期及即将到期卡片在右下角叠加低成本径向扩散晕影。
 */
internal fun Modifier.subscriptionStatusGlow(kind: SubscriptionDueKind, corner: androidx.compose.ui.unit.Dp): Modifier {
    val colors = when (kind) {
        SubscriptionDueKind.OVERDUE -> listOf(
            SubscriptionStatusGlowTokens.overdueCenter,
            SubscriptionStatusGlowTokens.overdueMid,
            SubscriptionStatusGlowTokens.overdueEdge
        )
        SubscriptionDueKind.TODAY -> listOf(
            SubscriptionStatusGlowTokens.dueTodayCenter,
            SubscriptionStatusGlowTokens.dueTodayMid,
            SubscriptionStatusGlowTokens.dueTodayEdge
        )
        SubscriptionDueKind.SOON -> listOf(
            SubscriptionStatusGlowTokens.dueSoonCenter,
            SubscriptionStatusGlowTokens.dueSoonMid,
            SubscriptionStatusGlowTokens.dueSoonEdge
        )
        SubscriptionDueKind.OK, SubscriptionDueKind.IDLE -> return this
    }
    return drawBehind {
        val radius = minOf(90.dp.toPx(), size.minDimension * .68f)
        val inset = corner.toPx()
        val center = Offset(size.width - inset, size.height - inset)
        drawRoundRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to colors[0],
                    0.56f to colors[1],
                    1f to colors[2]
                ),
                center = center,
                radius = radius
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(inset)
        )
    }
}

@Composable
internal fun SubscriptionFilterChip(
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onInsetSurface: Boolean = false,
    compact: Boolean = false,
    asTab: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    val bg = when {
        asTab -> androidx.compose.ui.graphics.Color.Transparent
        selected -> FoldLedgerColors.AccentYellowSoft
        onInsetSurface -> FoldLedgerColors.SheetSurface
        else -> FoldLedgerColors.SoftRecessedBg
    }
    val fg = if (selected) FoldLedgerColors.InkPrimary else FoldLedgerColors.InkSecondary
    val borderColor = when {
        asTab -> null
        selected -> FoldLedgerColors.AccentYellowPressed.copy(alpha = 0.55f)
        onInsetSurface -> FoldLedgerColors.InputBorder
        else -> null
    }
    Row(
        modifier = modifier
            .heightIn(min = if (asTab) 48.dp else if (compact) 30.dp else 36.dp)
            .then(if (asTab) Modifier.selectable(selected, source, indication = null, role = Role.Tab, onClick = onClick)
                .padding(vertical = 7.dp) else Modifier)
            .previewPress(source)
            .then(when {
                liquidPreview -> Modifier.neutralControl(CircleShape, selected, compact = true)
                selected && !asTab -> Modifier.foldConcentricSelection(selected = true, shape = CircleShape, compact = true)
                else -> Modifier.selectionMark(asTab && selected).clip(CircleShape).background(bg).then(
                    if (borderColor != null) Modifier.border(
                        BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, borderColor),
                        CircleShape
                    ) else Modifier
                )
            })
            .foldInteractionLayer(source)
            .then(if (asTab) Modifier else Modifier.clickable(source, indication = null, role = Role.Tab, onClick = onClick))
            .padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact || asTab) 4.dp else 7.dp
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (count != null) "$label $count" else label,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}


@Composable
internal fun SubscriptionBadge(
    iconSourceType: String,
    brandId: String,
    customImageId: String,
    fallbackIconKey: String,
    label: String,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    size: Dp = 44.dp,
    dimmed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(FoldLedgerActionTokens.Radius)
    val source = SubscriptionIconSource.fromWire(iconSourceType)
    val alphaMod = if (dimmed) Modifier.alpha(0.68f) else Modifier

    if (source == SubscriptionIconSource.CUSTOM_IMAGE && customImageId.isNotBlank()) {
        var bitmap by remember(customImageId) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(customImageId) {
            bitmap = withContext(Dispatchers.IO) { customImageStore.loadBitmap(customImageId) }
        }
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = remember(bmp) { bmp.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .size(size)
                    .then(alphaMod)
                    .clip(shape)
                    .background(FoldLedgerColors.SoftRecessedBg)
            )
            return
        }
    }

    if (source == SubscriptionIconSource.BRAND && brandId.isNotBlank()) {
        val assetPath = remember(brandRegistry, brandId) {
            brandRegistry.findById(brandId)?.let { it.localIconPath ?: it.approvedAssetPath }
        }
        if (assetPath != null) {
            val context = LocalContext.current
            val px = with(LocalDensity.current) { size.roundToPx() }
            var image by remember(assetPath, px) {
                mutableStateOf(CategoryIconAssetLoader.getCached(assetPath, px))
            }
            // The composer also embeds this badge inside a scrolling form. Decode only visible tiles.
            var visible by remember(assetPath) { mutableStateOf(false) }
            var decodeFailed by remember(assetPath, px) { mutableStateOf(false) }
            LaunchedEffect(assetPath, px, visible) {
                image = if (visible) CategoryIconAssetLoader.load(context, assetPath, px) else null
                decodeFailed = visible && image == null
            }
            Box(
                modifier = modifier
                    .size(size)
                    .then(alphaMod)
                    .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty },
                contentAlignment = Alignment.Center
            ) {
                if (decodeFailed) {
                    CategoryIconView(
                        iconKey = fallbackIconKey.ifBlank { "membership" },
                        slot = CategoryIconSlot.LEDGER_LIST,
                        categoryLabel = label,
                        contentDescription = null,
                        iconSizeOverride = size * 0.72f
                    )
                }
                image?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(size)
                    )
                }
            }
            return
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .then(alphaMod)
            .clip(shape)
            .background(FoldLedgerColors.SoftRecessedBg),
        contentAlignment = Alignment.Center
    ) {
        CategoryIconView(
            iconKey = fallbackIconKey,
            slot = CategoryIconSlot.LEDGER_LIST,
            categoryLabel = label,
            contentDescription = null,
            iconSizeOverride = size * 0.72f
        )
    }
}
