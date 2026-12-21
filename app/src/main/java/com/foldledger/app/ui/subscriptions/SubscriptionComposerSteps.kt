package com.foldledger.app.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandTemplate
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerHeading
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerPickerField
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.PickerCell
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignNumericKeypad
import java.time.LocalDate

@Composable
internal fun ComposerBrandStep(
    name: String,
    onNameChange: (String) -> Unit,
    onOpenIconPicker: () -> Unit,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    brandUsage: List<SubscriptionBrandUsageEntity>,
    selectedBrandId: String,
    isCustomMode: Boolean,
    subscriptionCountsByBrand: Map<String, Int>,
    onPickCustom: () -> Unit,
    onPickBrand: (SubscriptionBrandTemplate) -> Unit,
    onTogglePin: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerInputField(
            value = name,
            onValueChange = onNameChange,
            label = "订阅名称",
            placeholder = "例如 ChatGPT Plus / 哔哩哔哩大会员",
            textFieldModifier = Modifier.testTag("subscription_name"),
            modifier = Modifier.fillMaxWidth(),
            onInsetSurface = false,
            valueStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.WarmInk)
        )

        SubscriptionBrandPicker(
            brandRegistry = brandRegistry,
            customImageStore = customImageStore,
            brandUsage = brandUsage,
            selectedBrandId = selectedBrandId,
            isCustomMode = isCustomMode,
            subscriptionCountsByBrand = subscriptionCountsByBrand,
            onPickCustom = onPickCustom,
            onPickBrand = onPickBrand,
            onTogglePin = onTogglePin
        )
    }
}

@Composable
internal fun ComposerMoneyStep(
    amount: String,
    onAmountChange: (String) -> Unit,
    cycle: SubscriptionCycle,
    onCycleChange: (SubscriptionCycle) -> Unit,
    customCycleDays: String,
    onCustomCycleDaysChange: (String) -> Unit,
    suggestedHistoryMinor: Long?,
    onApplySuggestedHistory: (Long) -> Unit,
    dueTextForKeypad: String,
    compactHeight: Boolean,
    ultraCompactHeight: Boolean = false,
    scrollableForm: Boolean = false,
    onJumpDateStep: () -> Unit,
    onKeypadConfirm: () -> Unit
) {
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    val formScroll = rememberScrollState()
    // Reserve the full keypad and the amount. On short sheets the cycle choices scroll sideways.
    val denseForm = ultraCompactHeight || (scrollableForm && compactHeight)
    val sectionGap = if (denseForm) 4.dp else if (compactHeight) 6.dp else 10.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(sectionGap)
    ) {
        val boxShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
        val formModifier = if (scrollableForm) {
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(formScroll)
        } else {
            Modifier.fillMaxWidth()
        }
        Column(
            modifier = formModifier,
            verticalArrangement = Arrangement.spacedBy(sectionGap)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (denseForm) 2.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 5.dp else 8.dp)
            ) {
                if (!denseForm) {
                    Text("扣款周期", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkSecondary)
                }
                if (denseForm) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(SubscriptionCycle.entries, key = { it.name }) { item ->
                            SubscriptionFilterChip(
                                label = item.label,
                                count = null,
                                selected = cycle == item,
                                onClick = {
                                    feedback?.perform(view, FeedbackCue.Tick)
                                    onCycleChange(item)
                                },
                                onInsetSurface = true,
                                compact = true
                            )
                        }
                    }
                } else {
                    val cycleRows = remember { SubscriptionCycle.entries.chunked(3) }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 6.dp)) {
                        cycleRows.forEach { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowItems.forEach { item ->
                                    SubscriptionFilterChip(
                                        label = item.label,
                                        count = null,
                                        selected = cycle == item,
                                        onClick = {
                                            feedback?.perform(view, FeedbackCue.Tick)
                                            onCycleChange(item)
                                        },
                                        modifier = Modifier.weight(1f),
                                        onInsetSurface = true,
                                        compact = compactHeight
                                    )
                                }
                            }
                        }
                    }
                }

            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (denseForm) 2.dp else 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (denseForm) 2.dp else if (compactHeight) 4.dp else 6.dp)
            ) {
                if (denseForm) {
                    Text("预计每次扣款金额", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = FoldLedgerColors.WarmMutedInk)
                }
                FoldLedgerInputField(
                    value = amount,
                    onValueChange = onAmountChange,
                    label = if (denseForm) null else "预计每次扣款金额",
                    placeholder = "0.00",
                    textFieldModifier = Modifier.testTag("subscription_amount"),
                    showClearButton = amount.isNotEmpty(),
                    onInsetSurface = false,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    leadingContent = { FoldLedgerHeading("¥") },
                    valueStyle = TextStyle(
                        fontSize = if (compactHeight) 21.sp else 26.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                        color = FoldLedgerColors.WarmInk
                    )
                )
                FoldLedgerDisclosure(cycle == SubscriptionCycle.CUSTOM) {
                    SubscriptionField(
                        value = customCycleDays,
                        change = onCustomCycleDaysChange,
                        label = "自定义间隔天数（1–3650 天）",
                        tag = "subscription_custom_cycle",
                        keyboard = KeyboardType.Number,
                        onInsetSurface = true
                    )
                }
                if (suggestedHistoryMinor != null && suggestedHistoryMinor > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SubscriptionStatusPill("历史实付 ${cost(suggestedHistoryMinor)}", SubscriptionPillTone.OK_BADGE)
                        FoldLedgerTextAction("填入此金额", {
                            feedback?.perform(view, FeedbackCue.Tick)
                            onApplySuggestedHistory(suggestedHistoryMinor)
                        }, Modifier.testTag("composer_apply_history_price"))
                    }
                }
            }
        }

        RedesignNumericKeypad(
            dateLabel = dueTextForKeypad,
            keyHeight = if (ultraCompactHeight) 30.dp else if (compactHeight) 38.dp else 44.dp,
            rowSpacing = if (ultraCompactHeight) 3.dp else if (compactHeight) 5.dp else 7.dp,
            confirmEmphasized = false,
            onDigitTap = { token ->
                feedback?.perform(view, FeedbackCue.Key)
                onAmountChange(applyKeypadToAmount(amount, token))
            },
            onOperatorTap = { op ->
                feedback?.perform(view, FeedbackCue.Key)
                val baseMinor = MoneyFormatter.parseYuanToMinorOrNull(amount) ?: 0L
                val nextMinor = if (op == "+") {
                    (baseMinor + 100L).coerceAtMost(999_999_999L)
                } else {
                    (baseMinor - 100L).coerceAtLeast(0L)
                }
                onAmountChange(MoneyFormatter.formatEdit(nextMinor))
            },
            onBackspaceTap = {
                feedback?.perform(view, FeedbackCue.Key)
                onAmountChange(applyKeypadToAmount(amount, "DEL"))
            },
            onDateTap = {
                onJumpDateStep()
            },
            onConfirmTap = {
                onKeypadConfirm()
            }
        )
    }
}

@Composable
internal fun ComposerDateStep(
    displayedDue: String,
    dueEdited: Boolean,
    startDate: LocalDate?,
    dueDate: LocalDate?,
    dateRangeError: String?,
    onDueChange: (String) -> Unit,
    onResetDue: () -> Unit,
    autoRenew: Boolean,
    onAutoRenewChange: (Boolean) -> Unit,
    offsets: String,
    offsetsList: List<Int>?,
    onOffsetsChange: (String) -> Unit,
    time: String,
    onTimeChange: (String) -> Unit
) {
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    val base = startDate ?: LocalDate.now()
    val hasCustomOffsets = remember(offsetsList) {
        offsetsList == null || offsetsList.any { it !in setOf(0, 1, 3, 7) }
    }
    var customDaysExpanded by rememberSaveable { mutableStateOf(hasCustomOffsets) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 区块一：下次续费日期（通栏清晰展示 + 等宽三联快捷跳选）
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("扣款与续费日期", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.InkPrimary)
                if (dueEdited) {
                    FoldLedgerTextAction("按周期重算", {
                        feedback?.perform(view, FeedbackCue.Tick)
                        onResetDue()
                    })
                }
            }
            FoldLedgerPickerField(
                label = "下次续费日期",
                value = displayedDue,
                onValueChange = onDueChange,
                modifier = Modifier.fillMaxWidth().testTag("subscription_due"),
                onInsetSurface = false
            )
            val quickPresets = listOf(
                "1个月后" to base.plusMonths(1),
                "3个月后" to base.plusMonths(3),
                "1年后" to base.plusYears(1)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickPresets.forEach { (label, target) ->
                    val chosen = dueDate == target
                    SubscriptionFilterChip(
                        label = label,
                        count = null,
                        selected = chosen,
                        onClick = {
                            feedback?.perform(view, FeedbackCue.Tick)
                            onDueChange(target.toString())
                        },
                        modifier = Modifier.weight(1f),
                        onInsetSurface = false
                    )
                }
            }
            if (dateRangeError != null) {
                FormIssue(dateRangeError)
            }
        }

        HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)

        // 区块二：自动续费与到期提醒（平铺清爽排版，避免多层套娃灰框）
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FoldLedgerSelectionRow(
                label = "开启自动续费",
                checked = autoRenew,
                onCheckedChange = {
                    feedback?.perform(view, FeedbackCue.Tick)
                    onAutoRenewChange(it)
                },
                horizontalPadding = 0.dp
            )
            FoldLedgerPickerField(
                label = "提醒时间",
                value = time,
                onValueChange = onTimeChange,
                modifier = Modifier.fillMaxWidth().testTag("subscription_reminder_time"),
                time = true,
                onInsetSurface = false
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("提前提醒", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = FoldLedgerColors.InkPrimary)
                FoldLedgerTextAction(
                    text = if (customDaysExpanded) "收起自定义" else "自定义天数",
                    onClick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        customDaysExpanded = !customDaysExpanded
                    }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 1, 3, 7).forEach { days ->
                    val set = offsetsList.orEmpty()
                    PickerCell(
                        text = if (days == 0) "当天" else "${days}天前",
                        selected = days in set,
                        onClick = {
                            feedback?.perform(view, FeedbackCue.Tick)
                            val next = (if (days in set) set - days else set + days).sortedDescending().joinToString(",")
                            onOffsetsChange(next)
                        },
                        modifier = Modifier.weight(1f),
                        multiSelect = true
                    )
                }
            }
            FoldLedgerDisclosure(customDaysExpanded) {
                SubscriptionField(
                    value = offsets,
                    change = onOffsetsChange,
                    label = "自定义提醒天数",
                    tag = "subscription_reminder_days",
                    placeholder = "逗号分隔，如 7,3,1,0",
                    onInsetSurface = false
                )
            }
        }
    }
}

@Composable
internal fun ComposerMoreStep(
    isEditing: Boolean,
    categories: List<PreviewCategory>,
    primary: Long?,
    sub: Long?,
    onPrimaryChange: (Long) -> Unit,
    onSubChange: (Long?) -> Unit,
    start: String,
    onStartChange: (String) -> Unit,
    dateRangeError: String?,
    status: SubscriptionStatus,
    onStatusChange: (SubscriptionStatus) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit
) {
    val selectedCategory = categories.firstOrNull { it.id == primary }
    val selectedSubName = selectedCategory?.subCategoryIds?.entries?.firstOrNull { it.value == sub }?.key
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedCategory != null) {
                    CategoryIconView(
                        iconKey = selectedSubName?.let { selectedCategory.subCategoryIconKeys[it] }
                            ?: selectedCategory.iconKeyOverride,
                        slot = CategoryIconSlot.LEDGER_LIST,
                        categoryLabel = selectedSubName ?: selectedCategory.name,
                        parentIconKey = selectedCategory.iconKeyOverride,
                        contentDescription = null,
                        iconSizeOverride = 26.dp
                    )
                }
                Text("记账分类", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.InkPrimary)
            }
            CategoryChoices(categories, primary, sub, onPrimaryChange, onSubChange, onInsetSurface = false)
        }

        HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isEditing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FoldLedgerPickerField(
                        label = "订阅开始日期",
                        value = start,
                        onValueChange = onStartChange,
                        modifier = Modifier.weight(1f).testTag("subscription_start"),
                        onInsetSurface = false
                    )
                    Choice(
                        label = "订阅状态",
                        options = SubscriptionStatus.entries,
                        selected = status,
                        text = { it.label },
                        set = onStatusChange,
                        modifier = Modifier.weight(1f),
                        onInsetSurface = false
                    )
                }
            } else {
                FoldLedgerPickerField(
                    label = "订阅开始日期",
                    value = start,
                    onValueChange = onStartChange,
                    modifier = Modifier.fillMaxWidth().testTag("subscription_start"),
                    onInsetSurface = false
                )
            }
            if (dateRangeError != null) {
                FormIssue(dateRangeError)
            }
            SubscriptionField(
                value = note,
                change = onNoteChange,
                label = "备注（账号 / 套餐说明）",
                tag = "subscription_note",
                placeholder = "输入账号、套餐或扣款说明",
                singleLine = false,
                onInsetSurface = false
            )
        }
    }
}
