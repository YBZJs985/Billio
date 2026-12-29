package com.foldledger.app.ui.subscriptions

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.foldConcentricSelection
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.SubscriptionStatusTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import java.time.LocalDate

internal val composerStepLabels = listOf("品牌", "金额", "日期", "更多")

/**
 * 顶部 / 左侧实时预览卡：同步展示名称、图标（点此可切图标库或裁切图片）、周期、金额与下次到期日。
 */
@Composable
internal fun ComposerPreviewCard(
    name: String,
    iconSource: SubscriptionIconSource,
    brandId: String,
    iconKey: String,
    customImageId: String,
    minor: Long?,
    cycle: SubscriptionCycle,
    customDays: Int?,
    dueDate: LocalDate?,
    autoRenew: Boolean,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onEditIcon: () -> Unit,
    onJumpStep: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val iconShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
    val textShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    val iconSourceTouch = remember { MutableInteractionSource() }
    val nameSourceTouch = remember { MutableInteractionSource() }
    val amountSourceTouch = remember { MutableInteractionSource() }
    val editBadgeSource = remember { MutableInteractionSource() }
    FoldLedgerCard(level = FoldLedgerCardLevel.Inset, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(iconShape)
                    .foldInteractionLayer(iconSourceTouch)
                    .clickable(iconSourceTouch, indication = null, role = Role.Button, onClick = onEditIcon)
                    .testTag("composer_preview_icon")
            ) {
                SubscriptionBadge(
                    iconSourceType = iconSource.name,
                    brandId = brandId,
                    customImageId = customImageId,
                    fallbackIconKey = iconKey,
                    label = name.ifBlank { "订阅" },
                    brandRegistry = brandRegistry,
                    customImageStore = customImageStore,
                    size = 46.dp
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(textShape)
                    .then(
                        if (onJumpStep != null) {
                            Modifier
                                .foldInteractionLayer(nameSourceTouch)
                                .clickable(nameSourceTouch, indication = null, role = Role.Button) { onJumpStep(0) }
                        } else Modifier
                    )
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = name.ifBlank { "未命名订阅" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = FoldLedgerColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${cycleDisplayLabel(cycle, customDays)} · ${dueDate?.let(::formatMd) ?: "待定到期日"}",
                        fontSize = 12.sp,
                        color = FoldLedgerColors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (autoRenew) {
                        SubscriptionStatusPill("自动续费", SubscriptionPillTone.AUTO_TAG)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .clip(textShape)
                    .then(
                        if (onJumpStep != null) {
                            Modifier
                                .foldInteractionLayer(amountSourceTouch)
                                .clickable(amountSourceTouch, indication = null, role = Role.Button) { onJumpStep(1) }
                        } else Modifier
                    ),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (minor != null && minor > 0L) MoneyFormatter.formatDisplay(minor) else "¥ —",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = FoldLedgerColors.InkPrimary,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .previewPress(editBadgeSource)
                        .then(if (liquidPreview) Modifier.neutralControl(CircleShape)
                            else Modifier.clip(CircleShape).background(FoldLedgerColors.SheetSurface)
                                .border(BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.InputBorder), CircleShape))
                        .foldInteractionLayer(editBadgeSource)
                        .clickable(editBadgeSource, indication = null, role = Role.Button, onClick = onEditIcon)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "换图标",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FoldLedgerColors.InkPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 四步拼装台进度条（横向/纵向均可复用），已解锁或编辑态允许点击直达。
 */
@Composable
internal fun ComposerStepperBar(
    currentStep: Int,
    unlockedStep: Int,
    vertical: Boolean,
    onStepClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (vertical) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            composerStepLabels.forEachIndexed { idx, label ->
                StepTabCell(
                    index = idx,
                    label = label,
                    active = idx == currentStep,
                    done = idx < currentStep,
                    enabled = idx <= unlockedStep,
                    onClick = { onStepClick(idx) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            composerStepLabels.forEachIndexed { idx, label ->
                StepTabCell(
                    index = idx,
                    label = label,
                    active = idx == currentStep,
                    done = idx < currentStep,
                    enabled = idx <= unlockedStep,
                    onClick = { onStepClick(idx) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StepTabCell(
    index: Int,
    label: String,
    active: Boolean,
    done: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
    val source = remember { MutableInteractionSource() }
    val bg = when {
        active -> FoldLedgerColors.WarmSelectedWash
        done -> SubscriptionStatusTokens.okBadgeSurface
        else -> FoldLedgerColors.WarmSoftSurface
    }
    Row(
        modifier = modifier
            .previewPress(source, enabled)
            .then(when {
                active && liquidPreview -> Modifier.neutralControl(shape, selected = true, compact = true)
                active -> Modifier.foldConcentricSelection(selected = true, shape = shape, compact = true)
                !done && liquidPreview -> Modifier.neutralControl(shape, selected = false, compact = true)
                else -> Modifier.clip(shape).background(bg)
            })
            .foldInteractionLayer(source, enabled = enabled)
            .clickable(source, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
            .testTag("composer_step_$index")
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(
                    when {
                        active -> FoldLedgerColors.PillSurface
                        done -> SubscriptionStatusTokens.okBadgeInk
                        else -> FoldLedgerColors.SheetSurface
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = FoldLedgerColors.SheetSurface,
                    modifier = Modifier.size(11.dp)
                )
            } else {
                Text(
                    text = "${index + 1}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active || enabled) FoldLedgerColors.InkPrimary else FoldLedgerColors.InkMuted
                )
            }
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (enabled) FoldLedgerColors.InkPrimary else FoldLedgerColors.InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 退出/返回时若表单有未保存更改，弹出三选防护弹层（继续编辑 / 暂存草稿 / 放弃）。
 */
@Composable
internal fun UnsavedDraftGuardDialog(
    canStash: Boolean,
    open: Boolean = true,
    onContinue: () -> Unit,
    onStash: () -> Unit,
    onDiscard: () -> Unit
) {
    FoldLedgerModalContainer(onDismissRequest = onContinue, size = OverlaySize.CONFIRMATION, open = open) {
        FoldLedgerModalHeader(
            title = "尚未保存修改",
            subtitle = if (canStash) "可暂存草稿，下次新建时继续填写" else "离开后本次修改将不会保留",
            onClose = onContinue
        )
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerPrimaryButton("继续编辑", onContinue, Modifier.fillMaxWidth())
            if (canStash) {
                FoldLedgerSecondaryButton("暂存草稿", onStash, Modifier.fillMaxWidth())
            }
            FoldLedgerTextAction("放弃修改", onDiscard, Modifier.align(Alignment.CenterHorizontally), danger = true)
        }
    }
}

/**
 * 数字键盘按键对金额文本的安全编辑辅助方法（最多两位小数、禁止非法多小数点）。
 */
internal fun applyKeypadToAmount(current: String, token: String): String {
    val clean = if (current == "0.00" || current == "0.0") "" else current
    return when (token) {
        "DEL" -> if (clean.isEmpty()) "" else clean.dropLast(1)
        "." -> when {
            clean.contains('.') -> clean
            clean.isEmpty() -> "0."
            else -> "$clean."
        }
        else -> {
            if (token.length != 1 || token[0] !in '0'..'9') return clean
            val dotIdx = clean.indexOf('.')
            if (dotIdx >= 0 && clean.length - dotIdx - 1 >= 2) return clean
            val next = if (clean == "0") token else clean + token
            if (next.length > 12) clean else next
        }
    }
}
