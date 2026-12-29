package com.foldledger.app.ui.subscriptions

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.subscriptions.RenewalRequest
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.defaultNextDate
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerActionMenu
import com.foldledger.app.ui.components.FoldLedgerMenuItem
import com.foldledger.app.ui.components.FoldLedgerSelectField
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerPickerField
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldConcentricSelection
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@Composable
internal fun SubscriptionRenewalSheet(
    row: SubscriptionEntity,
    today: LocalDate,
    categories: List<PreviewCategory>,
    model: SubscriptionViewModel,
    busy: Boolean,
    issue: String?,
    open: Boolean = true,
    onBack: (() -> Unit)? = null,
    dismiss: () -> Unit
) {
    var linkMode by rememberSaveable(row.id, row.nextDueDay) { mutableStateOf(false) }
    var query by rememberSaveable(row.id) { mutableStateOf("") }
    var chosenId by rememberSaveable(row.id) { mutableStateOf<Long?>(null) }
    var paymentAmount by rememberSaveable(row.id, row.nextDueDay) { mutableStateOf(MoneyFormatter.formatEdit(row.expectedMinor)) }
    var paymentDate by rememberSaveable(row.id, row.nextDueDay) { mutableStateOf(today.toString()) }
    var nextDate by rememberSaveable(row.id, row.nextDueDay) { mutableStateOf("") }
    var primary by rememberSaveable(row.id) { mutableStateOf(row.primaryCategoryId) }
    var sub by rememberSaveable(row.id) { mutableStateOf(row.subCategoryId) }
    var note by rememberSaveable(row.id, row.nextDueDay) { mutableStateOf(listOf(row.name, row.note).filter(String::isNotBlank).distinct().joinToString(" · ").take(500)) }
    var updatePrice by rememberSaveable(row.id) { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val source = remember(linkMode, query, model) {
        if (linkMode) model.linkable(query) else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val candidates by androidx.compose.runtime.key(source) {
        source.collectAsStateWithLifecycle(initialValue = emptyList())
    }
    val chosen = candidates.firstOrNull { it.id == chosenId }
    val paid = if (linkMode) chosen?.let { billDate(it, zone) } else parseDate(paymentDate)
    val minor = if (linkMode) chosen?.amountMinor else MoneyFormatter.parseYuanToMinorOrNull(paymentAmount)
    val calculated = paid?.let(row::defaultNextDate) ?: row.defaultNextDate(today)
    val next = if (nextDate.isBlank()) calculated else parseDate(nextDate)
    val valid = (if (linkMode) chosen != null else primary != null) && minor != null && minor > 0L &&
        paid != null && paid <= today && next != null && next > row.dueDate && next > paid

    val feedback = LocalFeedbackController.current
    val feedbackView = LocalView.current
    val dueKind = remember(row, today) { resolveDueKind(row, today) }
    val itemShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)

    val guardedDismiss = { if (!busy) dismiss() }
    FoldLedgerModalContainer(onDismissRequest = guardedDismiss, size = OverlaySize.FORM, open = open) {
        FoldLedgerModalHeader("续费记账", onClose = guardedDismiss, onBack = onBack)
        FoldLedgerCard(level = FoldLedgerCardLevel.Inset) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubscriptionBadge(
                    iconSourceType = row.iconSourceType,
                    brandId = row.brandId,
                    customImageId = row.customImageId,
                    fallbackIconKey = row.iconKey,
                    label = row.name,
                    brandRegistry = model.brandRegistry,
                    customImageStore = model.customImageStore,
                    size = 38.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = row.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FoldLedgerColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${cycleDisplayLabel(row.cycleType, row.customDays)} · 原到期 ${formatMd(row.dueDate)}",
                        fontSize = 12.sp,
                        color = FoldLedgerColors.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = cost(row.expectedMinor),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = FoldLedgerColors.InkPrimary
                    )
                    SubscriptionStatusPill(duePillText(row, today), dueKind.toPillTone())
                }
            }
        }
        FoldLedgerSegmentedPill(listOf("新增账单", "关联已有账单"), if (linkMode) 1 else 0, {
            feedback?.perform(feedbackView, FeedbackCue.Tick)
            linkMode = it == 1
            model.clearError()
        }, Modifier.fillMaxWidth(), liquid = true)
        val bodyScroll = rememberScrollState()
        Column(
            Modifier
                .weight(1f, fill = false)
                .flScrollEdgeEffect(
                    scrollState = bodyScroll,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
                .verticalScroll(bodyScroll),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (linkMode) {
                val categoryById = remember(categories) { categories.associateBy { it.id } }
                SubscriptionField(query, { query = it.take(90); chosenId = null }, "搜索账单备注或商户", "renewal_link_search")
                if (candidates.isEmpty()) {
                    FoldLedgerEmptyGraphic(
                        iconKey = PreviewIconKey.TRANSFER,
                        title = "暂无可关联的支出",
                        tint = FoldLedgerTint.SLATE
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    candidates.take(25).forEach { bill ->
                        val day = billDate(bill, zone)
                        val title = bill.merchant?.takeIf(String::isNotBlank) ?: bill.note.ifBlank { day.toString() }
                        val selectedRow = chosenId == bill.id
                        val amountMatch = bill.amountMinor == row.expectedMinor
                        val rowSource = remember(bill.id) { MutableInteractionSource() }
                        val matchedCat = categoryById[bill.primaryCategoryId]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .foldConcentricSelection(
                                    selected = selectedRow,
                                    shape = itemShape,
                                    idle = FoldLedgerColors.PillSurface
                                )
                                .foldInteractionLayer(rowSource)
                                .clickable(rowSource, indication = null, role = Role.RadioButton) {
                                    feedback?.perform(feedbackView, FeedbackCue.Tick)
                                    chosenId = bill.id
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryIconView(
                                iconKey = matchedCat?.iconKeyOverride ?: matchedCat?.icon?.name?.lowercase() ?: "other",
                                slot = CategoryIconSlot.COMPACT_CONTEXT,
                                categoryLabel = matchedCat?.name ?: title,
                                iconSizeOverride = 24.dp
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FoldLedgerColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatYmdCn(day)}${bill.note.takeIf { it.isNotBlank() && it != title }?.let { " · $it" } ?: ""}",
                                    fontSize = 12.sp,
                                    color = FoldLedgerColors.InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (amountMatch) {
                                SubscriptionStatusPill("金额一致", SubscriptionPillTone.OK_BADGE)
                            }
                            Text(
                                text = cost(bill.amountMinor),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.InkPrimary
                            )
                        }
                    }
                }
                if (chosen != null) {
                    Text(
                        text = "已选账单日期：${formatYmdCn(billDate(chosen, zone))}（关联已有账单不会重复扣款记账）",
                        fontSize = 12.sp,
                        color = FoldLedgerColors.InkSecondary
                    )
                }
            } else {
                SubscriptionField(paymentAmount, { paymentAmount = it.take(22) }, "实付金额（元）", "renewal_paid_amount", KeyboardType.Decimal)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoldLedgerPickerField(
                        label = "支付日期",
                        value = paymentDate,
                        onValueChange = { paymentDate = it },
                        modifier = Modifier.weight(1f).testTag("renewal_paid_date")
                    )
                    FoldLedgerPickerField(
                        label = "新到期日",
                        value = nextDate.ifBlank { calculated.toString() },
                        onValueChange = { nextDate = it },
                        modifier = Modifier.weight(1f).testTag("renewal_next_due")
                    )
                }
                CategoryChoices(categories, primary, sub, { primary = it; sub = null }, { sub = it }, onInsetSurface = false)
                SubscriptionField(note, { note = it.take(500) }, "账单备注", "renewal_paid_note", placeholder = "输入备注")
            }
            if (linkMode) {
                FoldLedgerPickerField(
                    label = "新到期日",
                    value = nextDate.ifBlank { calculated.toString() },
                    onValueChange = { nextDate = it },
                    modifier = Modifier.fillMaxWidth().testTag("renewal_next_due")
                )
            }
            if (minor != null && minor != row.expectedMinor) {
                FoldLedgerSelectionRow("用本次实付更新预计金额", updatePrice, { updatePrice = it })
            }
        }
        if (issue != null) FormIssue(issue)
        FoldLedgerPanelActions {
            FoldLedgerPrimaryButton(if (busy) "处理中…" else if (linkMode) "确认关联" else "确认记账", {
                if (!valid) return@FoldLedgerPrimaryButton
                model.renew(RenewalRequest(row.id, row.dueDate, requireNotNull(minor), requireNotNull(paid),
                    next, primary, sub, note.trim(), chosen?.id?.takeIf { linkMode }, updatePrice)) {
                    dismiss()
                }
            }, enabled = valid && !busy, modifier = Modifier.weight(1f).testTag("renewal_confirm"))
        }
    }
}

@Composable
internal fun CategoryChoices(
    categories: List<PreviewCategory>,
    primary: Long?,
    sub: Long?,
    onPrimary: (Long) -> Unit,
    onSub: (Long?) -> Unit,
    onInsetSurface: Boolean = true
) {
    val category = categories.firstOrNull { it.id == primary }
    val children = listOf(null to "无") + category?.subCategoryIds.orEmpty().map { (name, id) -> id to name }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(
            label = "一级分类",
            options = categories,
            selected = category,
            text = { it.name },
            set = { onPrimary(it.id) },
            modifier = Modifier.weight(1f),
            onInsetSurface = onInsetSurface,
            leading = { cat ->
                CategoryIconView(
                    iconKey = cat.iconKeyOverride,
                    slot = CategoryIconSlot.SUB_CATEGORY,
                    categoryLabel = cat.name,
                    contentDescription = null,
                    iconSizeOverride = 22.dp
                )
            }
        )
        Choice(
            label = "二级分类",
            options = children,
            selected = children.firstOrNull { it.first == sub },
            text = { it.second },
            set = { onSub(it.first) },
            modifier = Modifier.weight(1f),
            onInsetSurface = onInsetSurface,
            leading = { (subId, subName) ->
                if (subId != null) {
                    CategoryIconView(
                        iconKey = category?.subCategoryIconKeys?.get(subName),
                        slot = CategoryIconSlot.SUB_CATEGORY,
                        categoryLabel = subName,
                        parentIconKey = category?.iconKeyOverride,
                        contentDescription = null,
                        iconSizeOverride = 20.dp
                    )
                }
            }
        )
    }
}

@Composable
internal fun <T> Choice(
    label: String,
    options: List<T>,
    selected: T?,
    text: (T) -> String,
    set: (T) -> Unit,
    modifier: Modifier,
    onInsetSurface: Boolean = true,
    leading: (@Composable (T) -> Unit)? = null
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        FoldLedgerSelectField(
            label = label,
            value = selected?.let(text).orEmpty(),
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            onInsetSurface = onInsetSurface,
            enabled = options.isNotEmpty(),
            stacked = true
        )
        FoldLedgerActionMenu(open, { open = false }, options.mapIndexed { index, item ->
            val iconSlot: (@Composable () -> Unit)? = if (leading != null) {
                { leading(item) }
            } else null
            FoldLedgerMenuItem(
                id = index.toString(),
                label = text(item),
                leadingContent = iconSlot
            ) { set(item) }
        }, constrainToWindow = true)
    }
}

@Composable
internal fun SubscriptionField(
    value: String,
    change: (String) -> Unit,
    label: String,
    tag: String,
    keyboard: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier,
    note: String? = null,
    placeholder: String = "",
    singleLine: Boolean = true,
    onInsetSurface: Boolean = false
) {
    FoldLedgerInputField(
        value = value,
        onValueChange = change,
        modifier = modifier.fillMaxWidth(),
        label = label,
        placeholder = placeholder,
        singleLine = singleLine,
        textFieldModifier = Modifier.testTag(tag),
        supportingText = note,
        showClearButton = false,
        onInsetSurface = onInsetSurface,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard)
    )
}

@Composable
internal fun FormIssue(value: String) {
    Text(value, fontSize = 13.sp, color = FoldLedgerColors.DangerRed)
}

internal fun parseDate(text: String) = runCatching { LocalDate.parse(text.trim()) }.getOrNull()?.takeIf { it.year in 1900..2200 }
internal fun parseMinute(text: String): Int? {
    val time = runCatching { LocalTime.parse(text.trim()) }.getOrNull() ?: return null
    return time.hour * 60 + time.minute
}
private fun billDate(row: TransactionEntity, zone: ZoneId) = Instant.ofEpochMilli(row.occurredAtEpochMs).atZone(zone).toLocalDate()
