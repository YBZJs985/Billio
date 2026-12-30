package com.foldledger.app.ui.ledger

import com.foldledger.app.core.designsystem.GlassPalette
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.foldledger.app.core.data.TransactionIconMatcher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import androidx.compose.material3.HorizontalDivider
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.BillioStickyFooter
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerDatePicker
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.OverlayPresentation
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val LocalBillSubscriptionAction = staticCompositionLocalOf<((Long) -> Unit)?> { null }
internal val LocalBillLifecycleAction = staticCompositionLocalOf<((Long) -> Unit)?> { null }
internal val LocalBillScheduleAction = staticCompositionLocalOf<((PreviewTransaction) -> Unit)?> { null }

internal data class HomeLedgerPickerState(
    val label: String,
    val iconKey: String?,
    val tintToken: String?,
    val isFiltered: Boolean,
    val expanded: Boolean = false,
    val onAnchorChanged: (androidx.compose.ui.unit.IntRect) -> Unit = {},
    val onClick: () -> Unit
)

internal val LocalHomeLedgerPicker = compositionLocalOf<HomeLedgerPickerState?> { null }

internal data class EntryMetaPickerState(
    val ledgerLabel: String?,
    val ledgerIconKey: String?,
    val assetLabel: String?,
    val assetIcon: PreviewIconKey?,
    val assetTint: FoldLedgerTint?,
    val onPickLedger: () -> Unit,
    val onPickAsset: () -> Unit
)

internal val LocalEntryMetaPicker = compositionLocalOf<EntryMetaPickerState?> { null }

@Composable
internal fun LedgerDatePickerSheet(
    currentEpochMs: Long,
    onPickEpochMs: (Long) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean
) {
    val zone = ZoneId.systemDefault()
    val original = Instant.ofEpochMilli(currentEpochMs).atZone(zone)
    com.foldledger.app.ui.components.FoldLedgerEntryDateTimePicker(
        title = "记账日期与时间",
        initialDateTime = original.toLocalDateTime(),
        onPick = { dateTime ->
            onPickEpochMs(dateTime.atZone(zone).toInstant().toEpochMilli())
            onDismiss()
        },
        onDismiss = onDismiss,
        open = open
    )
}

@Composable
internal fun LedgerTransactionActionDialog(
    transaction: PreviewTransaction,
    onIconChanged: (PreviewTransaction) -> Unit,
    embedded: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onCreateSubscription: (() -> Unit)? = null,
    onCreateLifecycleItem: (() -> Unit)? = null,
    onManageRefunds: (() -> Unit)? = null,
    onConsumptionTime: (() -> Unit)? = null,
    onCreateScheduled: (() -> Unit)? = null,
    open: Boolean = true
) {
    val globalIncomeVisible = com.foldledger.app.ui.designpreview.redesign.LocalGlobalIncomeVisible.current
    val protected = transaction.type == TransactionType.INCOME && !transaction.isRefundCredit && !globalIncomeVisible
    val disclosed = remember(transaction.id) { mutableStateOf(false) }
    val reduceMotion = LocalReduceMotion.current
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { disclosed.value = false }
    val locked = protected && !disclosed.value

    val timeLabel = remember(transaction.occurredAtEpochMs, transaction.timeText) {
        val ms = transaction.occurredAtEpochMs
        if (ms != null) {
            Instant.ofEpochMilli(ms)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm"))
        } else {
            transaction.timeText
        }
    }

    val picking = androidx.compose.runtime.saveable.rememberSaveable(transaction.id) { mutableStateOf(false) }
    val pickerVisible = picking.value && !locked
    val dismiss = { if (pickerVisible) picking.value = false else onDismiss() }
    androidx.activity.compose.BackHandler(enabled = embedded && open, onBack = dismiss)
    FoldLedgerBottomSheet(
        title = when {
            locked -> "收入已隐藏"
            pickerVisible -> "自定义展示图标"
            else -> "账单详情"
        },
        embedded = embedded,
        scrollBody = !pickerVisible,
        presentationOverride = if (LocalConfiguration.current.screenWidthDp < 600) OverlayPresentation.COMPACT_BOTTOM_SHEET else null,
        draggableHeader = true,
        size = OverlaySize.FORM,
        onDismiss = dismiss,
        open = open,
        footerContent = if (locked || pickerVisible) null else ({
            BillPanelActions(onEdit, onDelete, open, onDismiss)
        })
    ) {
        if (pickerVisible) {
            val db = iconContainer()?.database
            IconPicker(transaction.displayIcon, transaction.merchant, transaction.note, showHeader = false,
                close = { picking.value = false }) { choice ->
                TransactionIconMatcher.change(requireNotNull(db), transaction.id, choice)
                onIconChanged(transaction.copy(displayIcon = choice.icon, iconLocked = true))
                picking.value = false
            }
            return@FoldLedgerBottomSheet
        }
        AnimatedContent(
            targetState = locked,
            transitionSpec = {
                if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                else fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) togetherWith
                    fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS))
            },
            label = "bill_detail_lock_reveal"
        ) { isLocked ->
            if (isLocked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    BillioFeatureIcon(
                        glyph = BillioFeatureGlyph.PRIVACY,
                        size = 42.dp
                    )
                    Text(
                        text = "已开启收入隐私保护",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = FoldLedgerColors.WarmMutedInk
                    )
                    FoldLedgerPrimaryButton(
                        text = "查看此笔收入",
                        onClick = { if (open) disclosed.value = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    BillSummary(transaction, timeLabel, openPicker = { picking.value = true })
                    if (transaction.type == TransactionType.EXPENSE && open)
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.foldledger.app.ui.reimbursement.LocalClaimInline provides embedded
                        ) { com.foldledger.app.ui.reimbursement.ClaimBillSection(transaction.id) }
                    BillActions(
                        refunds = onManageRefunds,
                        time = onConsumptionTime,
                        subscribe = onCreateSubscription,
                        createItem = onCreateLifecycleItem,
                        schedule = onCreateScheduled,
                        enabled = open,
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
internal fun BillPanelActions(onEdit: () -> Unit, onDelete: (() -> Unit)?, open: Boolean = true, onDismiss: () -> Unit = {}) {
    BillioStickyFooter(surfaceColor = androidx.compose.ui.graphics.Color.Transparent) {
        if (onDelete != null) {
            val delete = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f).height(48.dp)
                    .foldTactilePress(delete, enabled = open)
                    .clip(FoldLedgerWorkspaceTokens.ActionShape)
                    .background(FoldLedgerColors.WarmDangerInk.copy(alpha = .09f))
                    .foldInteractionLayer(delete, open, outline = FoldLedgerWorkspaceTokens.ActionShape)
                    .clickable(delete, null, enabled = open, role = Role.Button) { onDismiss(); onDelete() }
                    .padding(horizontal = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.TRASH),
                    contentDescription = null,
                    tint = FoldLedgerColors.WarmDangerInk,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "删除",
                    color = FoldLedgerColors.WarmDangerInk,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                )
            }
        }
        FoldLedgerPrimaryButton(
            text = "编辑账单",
            onClick = { if (open) { onDismiss(); onEdit() } },
            modifier = Modifier.weight(2.3f).height(48.dp), height = 48.dp, cornerRadius = 16.dp, enabled = open
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BillSummary(transaction: PreviewTransaction, date: String, openPicker: (() -> Unit)? = null, onIconChanged: (PreviewTransaction) -> Unit = {}) {
    val fonts = LocalPreviewFontSet.current
    val incoming = transaction.type == TransactionType.INCOME
    val title = listOfNotNull(transaction.primaryCategory, transaction.subCategory).joinToString(" · ")
    val amount = MoneyFormatter.formatDisplay(transaction.amountMinor, false)
    val ink = when {
        !transaction.includeInTotals -> FoldLedgerColors.WarmMutedInk
        incoming -> RedesignTokens.IncomeGreen
        else -> FoldLedgerColors.WarmInk
    }
    val picking = androidx.compose.runtime.saveable.rememberSaveable(transaction.id) { mutableStateOf(false) }
    val currentIcon = remember(transaction.id, transaction.displayIcon) { mutableStateOf(transaction.displayIcon) }
    if (picking.value) {
        val database = iconContainer()?.database
        // Stay in this sheet, including the AI split view's left-only pane.
        androidx.activity.compose.BackHandler { picking.value = false }
        Column(Modifier.fillMaxWidth().height(430.dp)) {
            IconPicker(currentIcon.value, transaction.merchant, transaction.note, close = { picking.value = false }) { choice ->
                TransactionIconMatcher.change(requireNotNull(database), transaction.id, choice)
                currentIcon.value = choice.icon
                onIconChanged(transaction.copy(displayIcon = choice.icon, iconLocked = true))
                picking.value = false
            }
        }
        return
    }
    val hasRefundOffset = com.foldledger.app.ui.reimbursement.LocalClaims.current.byId[transaction.id] == null && transaction.netMinor != null && transaction.netMinor < transaction.amountMinor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.changeBadge { if (openPicker != null) openPicker() else picking.value = true }, contentAlignment = Alignment.Center) {
                TransactionIconBadge(transaction.copy(displayIcon = currentIcon.value), 42.dp, CategoryIconSlot.PRIMARY_GRID)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    color = FoldLedgerColors.WarmInk,
                    fontFamily = fonts.sans,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (date.isNotBlank()) {
                    Text(
                        text = date,
                        fontSize = 12.sp,
                        fontFamily = fonts.numeric,
                        color = FoldLedgerColors.WarmMutedInk
                    )
                }
            }
            if (transaction.isRefundCredit) {
                FoldLedgerStatusPill(
                    text = "退款",
                    tint = FoldLedgerTint.GREEN
                )
            } else if (!transaction.includeInTotals) {
                FoldLedgerStatusPill(
                    text = "不计收支",
                    tint = FoldLedgerTint.SLATE
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val headline = if (amount.length > 15) 21.sp else if (amount.length > 10) 28.sp else 38.sp
            SplitAmountText(
                symbol = if (incoming) "+¥" else "-¥",
                amountText = amount,
                intStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    fontSize = headline,
                    color = ink
                ),
                decStyle = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    fontSize = headline * .62f,
                    color = ink
                ),
                softWrap = true,
                maxLines = 3
            )
            if (hasRefundOffset) {
                val refundedMinor = (transaction.amountMinor - (transaction.netMinor ?: transaction.amountMinor)).coerceAtLeast(0L)
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "+¥${MoneyFormatter.formatDisplay(refundedMinor, false)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = RedesignTokens.IncomeGreen,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    FoldLedgerStatusPill(
                        text = "净 ${MoneyFormatter.formatDisplay(transaction.netMinor ?: 0L)}",
                        tint = FoldLedgerTint.GREEN
                    )
                }
            }
        }

        val metaItems = listOfNotNull(
            transaction.ledgerName?.takeIf { it.isNotBlank() }?.let { PreviewIconKey.BOOK to it },
            transaction.assetName?.takeIf { it.isNotBlank() }?.let { PreviewIconKey.WALLET to it }
        )
        if (metaItems.isNotEmpty() || transaction.note.isNotBlank()) {
            HorizontalDivider(
                thickness = FoldLedgerWorkspaceTokens.Hairline,
                color = GlassPalette.hairline
            )
        }
        if (metaItems.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                metaItems.forEach { (iconKey, text) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = previewIcon(iconKey),
                            contentDescription = null,
                            tint = FoldLedgerColors.WarmMutedInk,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = text,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = FoldLedgerColors.WarmSecondaryInk
                        )
                    }
                }
            }
        }

        if (transaction.note.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.NOTE),
                    contentDescription = null,
                    tint = FoldLedgerColors.WarmMutedInk,
                    modifier = Modifier.padding(top = 2.dp).size(15.dp)
                )
                Text(
                    text = transaction.note,
                    fontSize = 14.sp,
                    color = FoldLedgerColors.WarmInk,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

private data class BillActionSpec(
    val label: String,
    val glyph: BillioFeatureGlyph,
    val action: () -> Unit
)

@Composable
internal fun BillActions(
    refunds: (() -> Unit)?,
    time: (() -> Unit)?,
    subscribe: (() -> Unit)?,
    createItem: (() -> Unit)?,
    schedule: (() -> Unit)? = null,
    enabled: Boolean = true,
    onDismiss: () -> Unit = {}
) {
    val actions = buildList {
        refunds?.let { add(BillActionSpec("退款", BillioFeatureGlyph.REFUND, it)) }
        time?.let { add(BillActionSpec("工时", BillioFeatureGlyph.CONSUMPTION_TIME, it)) }
        subscribe?.let { add(BillActionSpec("订阅", BillioFeatureGlyph.SUBSCRIPTIONS, it)) }
        createItem?.let { add(BillActionSpec("物品", BillioFeatureGlyph.LIFECYCLE, it)) }
        schedule?.let { add(BillActionSpec("定时", BillioFeatureGlyph.SCHEDULED_ACCOUNTING, it)) }
    }
    if (actions.isEmpty()) return

    HorizontalDivider(
        thickness = FoldLedgerWorkspaceTokens.Hairline,
        color = GlassPalette.hairline
    )

    val columns = actions.size
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        actions.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                rowItems.forEach { item ->
                    val source = remember(item.label) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE, enabled = enabled)
                            .clip(FoldLedgerWorkspaceTokens.ControlShape)
                            .foldInteractionLayer(source, enabled, outline = FoldLedgerWorkspaceTokens.ControlShape)
                            .clickable(
                                interactionSource = source,
                                indication = null,
                                enabled = enabled,
                                role = Role.Button
                            ) {
                                onDismiss()
                                item.action()
                            }
                            .padding(vertical = 10.dp, horizontal = 1.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(40.dp).background(GlassPalette.chip, CircleShape),
                            contentAlignment = Alignment.Center) {
                            BillioFeatureIcon(glyph = item.glyph, size = 22.dp)
                        }
                        Text(
                            text = item.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) FoldLedgerColors.WarmSecondaryInk else FoldLedgerColors.WarmMutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
