package com.foldledger.app.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandTemplate
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.data.subscriptions.parseReminderDays
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerStepMotion
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.OverlayPresentation
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.PreviewCategory
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 订阅新增 / 编辑四步拼装台（原生 Compose 实现，对应 Demo 验收基线）。
 */
@Composable
internal fun SubscriptionEditorSheet(
    draft: SubscriptionEditor,
    categories: List<PreviewCategory>,
    busy: Boolean,
    issue: String?,
    onDismiss: () -> Unit,
    open: Boolean = true,
    onSave: (SubscriptionEntity) -> Unit,
    model: SubscriptionViewModel? = null,
    brandRegistry: SubscriptionBrandRegistry? = null,
    customImageStore: SubscriptionCustomImageStore? = null,
    existingSubscriptions: List<SubscriptionEntity> = emptyList(),
    brandUsage: List<SubscriptionBrandUsageEntity> = emptyList(),
    stashedDraft: SubscriptionEntity? = null,
    onStashDraft: ((SubscriptionEntity) -> Unit)? = null,
    onClearStashedDraft: (() -> Unit)? = null,
    onSaveWithKeepImages: ((SubscriptionEntity, Set<String>) -> Unit)? = null
) {
    val context = LocalContext.current
    val registry = brandRegistry ?: model?.brandRegistry ?: remember(context) { SubscriptionBrandRegistry(context) }
    val imageStore = customImageStore ?: model?.customImageStore ?: remember(context) { SubscriptionCustomImageStore(context) }
    val feedback = LocalFeedbackController.current
    val view = LocalView.current

    val initial = draft.original
    val isEditing = initial.id != 0L
    val sessionKey = draft.sessionId

    var step by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    var maxUnlocked by rememberSaveable(sessionKey) { mutableIntStateOf(if (isEditing) 3 else 0) }
    var name by rememberSaveable(sessionKey) { mutableStateOf(initial.name) }
    var userEditedName by rememberSaveable(sessionKey) {
        mutableStateOf((isEditing || draft.suggestedPayment != null) && initial.name.isNotBlank())
    }
    var iconSourceWire by rememberSaveable(sessionKey) { mutableStateOf(initial.iconSourceType) }
    var brandId by rememberSaveable(sessionKey) { mutableStateOf(initial.brandId) }
    var iconKey by rememberSaveable(sessionKey) { mutableStateOf(initial.iconKey) }
    var customImageId by rememberSaveable(sessionKey) { mutableStateOf(initial.customImageId) }
    var themeKey by rememberSaveable(sessionKey) { mutableStateOf(initial.themeKey) }
    var amount by rememberSaveable(sessionKey) {
        mutableStateOf(if (initial.expectedMinor > 0L) MoneyFormatter.formatEdit(initial.expectedMinor) else "")
    }
    var primary by rememberSaveable(sessionKey) { mutableStateOf(initial.primaryCategoryId) }
    var sub by rememberSaveable(sessionKey) { mutableStateOf(initial.subCategoryId) }
    var start by rememberSaveable(sessionKey) { mutableStateOf(LocalDate.ofEpochDay(initial.startDay).toString()) }
    var due by rememberSaveable(sessionKey) { mutableStateOf(initial.dueDate.toString()) }
    var dueEdited by rememberSaveable(sessionKey) { mutableStateOf(isEditing) }
    var cycle by rememberSaveable(sessionKey) { mutableStateOf(initial.cycleType) }
    var customDaysText by rememberSaveable(sessionKey) { mutableStateOf(initial.customDays?.toString().orEmpty()) }
    var autoRenew by rememberSaveable(sessionKey) { mutableStateOf(initial.autoRenew) }
    var offsets by rememberSaveable(sessionKey) { mutableStateOf(initial.reminderDays) }
    var time by rememberSaveable(sessionKey) { mutableStateOf(LocalTime.ofSecondOfDay(initial.reminderMinute * 60L).toString()) }
    var note by rememberSaveable(sessionKey) { mutableStateOf(initial.note) }
    var status by rememberSaveable(sessionKey) { mutableStateOf(initial.statusType) }
    var showIconPicker by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var showDiscardGuard by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var draftPromptDismissed by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var suggestedHistoryMinor by remember(sessionKey) { mutableStateOf<Long?>(null) }

    val iconSource = SubscriptionIconSource.fromWire(iconSourceWire)
    val startDate = parseDate(start)
    val customDays = customDaysText.toIntOrNull()?.takeIf { it in 1..3650 }
    val suggestedDue = startDate?.takeIf { cycle != SubscriptionCycle.CUSTOM || customDays != null }
        ?.let { cycle.advance(it, it.dayOfMonth, customDays) }
    val displayedDue = if (!dueEdited && suggestedDue != null) suggestedDue.toString() else due
    val dueDate = parseDate(displayedDue)
    val minor = MoneyFormatter.parseYuanToMinorOrNull(amount)
    val offsetsList = parseReminderDays(offsets)
    val minute = parseMinute(time)

    val linkedBillPaidDay = remember(draft.suggestedPayment) {
        draft.suggestedPayment?.let { Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate() }
    }
    val dateOrderValid = startDate != null && dueDate != null && if (linkedBillPaidDay != null) {
        dueDate > startDate && dueDate > linkedBillPaidDay
    } else {
        dueDate >= startDate
    }
    val dateRangeError = when {
        startDate == null || dueDate == null -> null
        linkedBillPaidDay != null && (dueDate <= startDate || dueDate <= linkedBillPaidDay) -> "关联首付账单时，下次续费日须晚于开始日与原支付日"
        dueDate < startDate -> "下次续费不能早于开始日期"
        else -> null
    }

    val brandValid = name.isNotBlank()
    val moneyValid = minor != null && minor > 0L && (cycle != SubscriptionCycle.CUSTOM || customDays != null)
    val dateValid = dateOrderValid && offsetsList != null && minute != null
    val ready = brandValid && moneyValid && dateValid && primary != null

    val countsByBrand = remember(existingSubscriptions) {
        existingSubscriptions.asSequence()
            .filter { it.brandId.isNotBlank() }
            .groupingBy { it.brandId }
            .eachCount()
    }

    LaunchedEffect(brandId, model) {
        suggestedHistoryMinor = if (brandId.isNotBlank() && model != null) {
            withContext(Dispatchers.IO) { runCatching { model.suggestedAmountMinor(brandId) }.getOrNull() }
        } else {
            null
        }
    }

    val buildEntity: () -> SubscriptionEntity = {
        val safeStart = startDate ?: LocalDate.ofEpochDay(initial.startDay)
        val safeDue = dueDate ?: initial.dueDate
        val anchor = when {
            !isEditing && suggestedDue == safeDue -> safeStart.dayOfMonth
            isEditing && initial.dueDate == safeDue -> initial.anchorDay
            else -> safeDue.dayOfMonth
        }
        initial.copy(
            name = name.trim(),
            iconKey = iconKey,
            themeKey = themeKey,
            expectedMinor = minor ?: 0L,
            primaryCategoryId = primary,
            subCategoryId = sub,
            startDay = safeStart.toEpochDay(),
            nextDueDay = safeDue.toEpochDay(),
            anchorDay = anchor,
            cycle = cycle.name,
            customDays = if (cycle == SubscriptionCycle.CUSTOM) customDays else null,
            autoRenew = autoRenew,
            reminderDays = (offsetsList ?: listOf(3, 1)).joinToString(","),
            reminderMinute = minute ?: (9 * 60),
            note = note.trim(),
            status = status.name,
            iconSourceType = iconSource.name,
            brandId = if (iconSource == SubscriptionIconSource.BRAND) brandId else "",
            customImageId = if (iconSource == SubscriptionIconSource.CUSTOM_IMAGE) customImageId else ""
        )
    }

    val initialAmount = remember(sessionKey) {
        if (initial.expectedMinor > 0L) MoneyFormatter.formatEdit(initial.expectedMinor) else ""
    }
    val initialStart = remember(sessionKey) { LocalDate.ofEpochDay(initial.startDay).toString() }
    val initialTime = remember(sessionKey) { LocalTime.ofSecondOfDay(initial.reminderMinute * 60L).toString() }
    val hasChanges = name != initial.name ||
        amount != initialAmount ||
        iconSourceWire != initial.iconSourceType ||
        brandId != initial.brandId ||
        iconKey != initial.iconKey ||
        customImageId != initial.customImageId ||
        themeKey != initial.themeKey ||
        cycle != initial.cycleType ||
        customDaysText != initial.customDays?.toString().orEmpty() ||
        primary != initial.primaryCategoryId ||
        sub != initial.subCategoryId ||
        start != initialStart ||
        displayedDue != initial.dueDate.toString() ||
        autoRenew != initial.autoRenew ||
        offsets != initial.reminderDays ||
        time != initialTime ||
        note != initial.note ||
        status != initial.statusType

    val requestClose: () -> Unit = {
        if (!busy) {
            if (hasChanges) showDiscardGuard = true else onDismiss()
        }
    }

    val triggerSave: () -> Unit = {
        if (open && ready && !busy) {
            val entity = buildEntity()
            val keep = setOfNotNull(entity.customImageId.takeIf { it.isNotBlank() })
            if (onSaveWithKeepImages != null) {
                onSaveWithKeepImages(entity, keep)
            } else if (model != null) {
                model.save(entity, keep)
            } else {
                onSave(entity)
            }
        }
    }

    val handlePickBrand: (SubscriptionBrandTemplate) -> Unit = { tpl ->
        iconSourceWire = SubscriptionIconSource.BRAND.name
        brandId = tpl.id
        customImageId = ""
        if (!userEditedName || name.isBlank()) {
            name = tpl.name
        }
        themeKey = brandThemeForGroup(tpl.group)
        runCatching { SubscriptionCycle.valueOf(tpl.cycle) }.getOrNull()?.let { cycle = it }
        matchCategoryByHint(tpl.cat, categories)?.let { matched ->
            primary = matched
            sub = null
        }
        if (maxUnlocked < 1) maxUnlocked = 1
    }

    val handlePickCustom: () -> Unit = {
        brandId = ""
        if (iconSource == SubscriptionIconSource.BRAND) {
            iconSourceWire = SubscriptionIconSource.CAT3D.name
        }
        if (maxUnlocked < 1) maxUnlocked = 1
        showIconPicker = true
    }

    val advanceStep: (Int) -> Unit = { target ->
        feedback?.perform(view, FeedbackCue.Tick)
        step = target.coerceIn(0, 3)
        if (step > maxUnlocked) maxUnlocked = step
    }

    FoldLedgerModalContainer(
        onDismissRequest = requestClose,
        size = OverlaySize.SUBSCRIPTION_EDITOR,
        open = open,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) { presentation ->
        FoldLedgerModalHeader(if (isEditing) "编辑订阅" else "新增订阅", onClose = requestClose)

        if (!isEditing && stashedDraft != null && !draftPromptDismissed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius))
                    .background(FoldLedgerColors.AccentYellowSoft)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "有未保存草稿「${stashedDraft.name.ifBlank { "未命名订阅" }}」",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = FoldLedgerColors.InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                FoldLedgerTextAction("恢复", {
                    feedback?.perform(view, FeedbackCue.Tick)
                    name = stashedDraft.name
                    userEditedName = stashedDraft.name.isNotBlank()
                    iconSourceWire = stashedDraft.iconSourceType
                    brandId = stashedDraft.brandId
                    iconKey = stashedDraft.iconKey
                    customImageId = stashedDraft.customImageId
                    themeKey = stashedDraft.themeKey
                    amount = if (stashedDraft.expectedMinor > 0L) MoneyFormatter.formatEdit(stashedDraft.expectedMinor) else ""
                    primary = stashedDraft.primaryCategoryId ?: primary
                    sub = stashedDraft.subCategoryId
                    start = LocalDate.ofEpochDay(stashedDraft.startDay).toString()
                    due = stashedDraft.dueDate.toString()
                    dueEdited = true
                    cycle = stashedDraft.cycleType
                    customDaysText = stashedDraft.customDays?.toString().orEmpty()
                    autoRenew = stashedDraft.autoRenew
                    offsets = stashedDraft.reminderDays
                    time = LocalTime.ofSecondOfDay(stashedDraft.reminderMinute * 60L).toString()
                    note = stashedDraft.note
                    maxUnlocked = 3
                    onClearStashedDraft?.invoke()
                    draftPromptDismissed = true
                }, Modifier.testTag("composer_restore_draft"))
                FoldLedgerTextAction("忽略", {
                    onClearStashedDraft?.invoke()
                    draftPromptDismissed = true
                })
            }
        }

        val stepBody: @Composable (Boolean, Boolean, Boolean, Int) -> Unit = { compact, ultraCompact, scrollableMoneyForm, targetStep ->
            when (targetStep) {
                0 -> ComposerBrandStep(
                    name = name,
                    onNameChange = {
                        name = it.take(80)
                        userEditedName = it.isNotBlank()
                    },
                    onOpenIconPicker = { showIconPicker = true },
                    brandRegistry = registry,
                    customImageStore = imageStore,
                    brandUsage = brandUsage,
                    selectedBrandId = brandId,
                    isCustomMode = iconSource != SubscriptionIconSource.BRAND,
                    subscriptionCountsByBrand = countsByBrand,
                    onPickCustom = handlePickCustom,
                    onPickBrand = handlePickBrand,
                    onTogglePin = { id -> model?.toggleBrandPin(id) }
                )
                1 -> ComposerMoneyStep(
                    amount = amount,
                    onAmountChange = { amount = it.take(22) },
                    cycle = cycle,
                    onCycleChange = { cycle = it },
                    customCycleDays = customDaysText,
                    onCustomCycleDaysChange = { customDaysText = it.filter(Char::isDigit).take(4) },
                    suggestedHistoryMinor = suggestedHistoryMinor,
                    onApplySuggestedHistory = { amount = MoneyFormatter.formatEdit(it) },
                    dueTextForKeypad = dueDate?.let(::formatMd) ?: "到期日",
                    compactHeight = compact,
                    ultraCompactHeight = ultraCompact,
                    scrollableForm = scrollableMoneyForm,
                    onJumpDateStep = { if (moneyValid) advanceStep(2) },
                    onKeypadConfirm = {
                        if (isEditing && ready) {
                            triggerSave()
                        } else if (moneyValid) {
                            advanceStep(2)
                        }
                    }
                )
                2 -> ComposerDateStep(
                    displayedDue = displayedDue,
                    dueEdited = dueEdited,
                    startDate = startDate,
                    dueDate = dueDate,
                    dateRangeError = dateRangeError,
                    onDueChange = { due = it; dueEdited = true },
                    onResetDue = { dueEdited = false; due = suggestedDue?.toString().orEmpty() },
                    autoRenew = autoRenew,
                    onAutoRenewChange = { autoRenew = it },
                    offsets = offsets,
                    offsetsList = offsetsList,
                    onOffsetsChange = { offsets = it.take(60) },
                    time = time,
                    onTimeChange = { time = it }
                )
                else -> ComposerMoreStep(
                    isEditing = isEditing,
                    categories = categories,
                    primary = primary,
                    sub = sub,
                    onPrimaryChange = { primary = it; sub = null },
                    onSubChange = { sub = it },
                    start = start,
                    onStartChange = { start = it },
                    dateRangeError = dateRangeError,
                    status = status,
                    onStatusChange = { status = it },
                    note = note,
                    onNoteChange = { note = it.take(500) }
                )
            }
        }

        val leftScroll = rememberScrollState()
        val rightScroll = rememberScrollState()
        val singleScroll = rememberScrollState()
        LaunchedEffect(step) {
            singleScroll.scrollTo(0)
            rightScroll.scrollTo(0)
        }

        BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            val isDual = presentation == OverlayPresentation.EXPANDED_DIALOG && maxWidth >= 560.dp
            if (isDual) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.92f)
                            .flScrollEdgeEffect(
                                scrollState = leftScroll,
                                sides = FLScrollEdgeSides.BottomOnly,
                                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                            )
                            .verticalScroll(leftScroll)
                            .padding(bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ComposerPreviewCard(
                            name = name,
                            iconSource = iconSource,
                            brandId = brandId,
                            iconKey = iconKey,
                            customImageId = customImageId,
                            minor = minor,
                            cycle = cycle,
                            customDays = customDays,
                            dueDate = dueDate,
                            autoRenew = autoRenew,
                            brandRegistry = registry,
                            customImageStore = imageStore,
                            onEditIcon = { showIconPicker = true },
                            onJumpStep = { target -> if (target <= maxUnlocked) advanceStep(target) }
                        )
                        ComposerStepperBar(
                            currentStep = step,
                            unlockedStep = maxUnlocked,
                            vertical = true,
                            onStepClick = { advanceStep(it) }
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1.22f)
                            .clipToBounds()
                            .flScrollEdgeEffect(
                                scrollState = rightScroll,
                                sides = FLScrollEdgeSides.BottomOnly,
                                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                            )
                            .verticalScroll(rightScroll)
                            .padding(bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FoldLedgerStepMotion(step) { targetStep ->
                            stepBody(false, false, false, targetStep)
                        }
                    }
                }
            } else {
                val compact = maxHeight < 600.dp
                val ultraCompact = maxHeight < 360.dp
                val showSteps = maxHeight >= 200.dp
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (ultraCompact) 4.dp else if (compact) 8.dp else 10.dp)
                ) {
                    if (showSteps) ComposerStepperBar(
                        currentStep = step,
                        unlockedStep = maxUnlocked,
                        vertical = false,
                        onStepClick = { advanceStep(it) }
                    )
                    FoldLedgerStepMotion(
                        step = step,
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    ) { targetStep ->
                        if (targetStep == 1) {
                            stepBody(compact, ultraCompact, true, 1)
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clipToBounds()
                                    .flScrollEdgeEffect(
                                        scrollState = singleScroll,
                                        sides = FLScrollEdgeSides.BottomOnly,
                                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                                    )
                                    .verticalScroll(singleScroll)
                                    .padding(bottom = if (ultraCompact) 2.dp else 6.dp),
                                verticalArrangement = Arrangement.spacedBy(if (ultraCompact) 4.dp else if (compact) 8.dp else 10.dp)
                            ) {
                                ComposerPreviewCard(
                                    name = name,
                                    iconSource = iconSource,
                                    brandId = brandId,
                                    iconKey = iconKey,
                                    customImageId = customImageId,
                                    minor = minor,
                                    cycle = cycle,
                                    customDays = customDays,
                                    dueDate = dueDate,
                                    autoRenew = autoRenew,
                                    brandRegistry = registry,
                                    customImageStore = imageStore,
                                    onEditIcon = { showIconPicker = true },
                                    onJumpStep = { target -> if (target <= maxUnlocked) advanceStep(target) }
                                )
                                stepBody(compact, ultraCompact, false, targetStep)
                            }
                        }
                    }
                }
            }
        }

        if (issue != null) FormIssue(issue)

        val stepCanAdvance = when (step) {
            0 -> brandValid
            1 -> moneyValid
            2 -> dateValid
            else -> ready
        }
        FoldLedgerPanelActions {
            if (step > 0) {
                FoldLedgerSecondaryButton("上一步", { advanceStep(step - 1) }, enabled = !busy)
            }
            if (step < 3) {
                if (ready) {
                    FoldLedgerSecondaryButton("保存", triggerSave, enabled = open && !busy, modifier = Modifier.testTag("subscription_quick_save"))
                }
                FoldLedgerPrimaryButton(
                    text = "下一步",
                    onClick = { advanceStep(step + 1) },
                    enabled = open && !busy && stepCanAdvance,
                    modifier = Modifier.weight(1f).testTag("composer_next_step")
                )
            } else {
                FoldLedgerPrimaryButton(
                    text = if (busy) "保存中…" else "保存订阅",
                    onClick = triggerSave,
                    enabled = open && ready && !busy,
                    modifier = Modifier.weight(1f).testTag("subscription_save")
                )
            }
        }
    }

    FoldLedgerRetainedOverlay(if (showIconPicker) Unit else null) { _, pickerOpen ->
        SubscriptionIconPickerSheet(
            currentSource = iconSource,
            currentBrandId = brandId,
            currentIconKey = iconKey,
            currentCustomImageId = customImageId,
            brandRegistry = registry,
            customImageStore = imageStore,
            open = pickerOpen,
            onPicked = { picked ->
                iconSourceWire = picked.source.name
                brandId = picked.brandId
                iconKey = picked.iconKey
                customImageId = picked.customImageId
            },
            onDismiss = { showIconPicker = false },
            onBack = { showIconPicker = false }
        )
    }

    FoldLedgerRetainedOverlay(if (showDiscardGuard) Unit else null) { _, guardOpen ->
        UnsavedDraftGuardDialog(
            canStash = !isEditing && onStashDraft != null,
            open = guardOpen,
            onContinue = { showDiscardGuard = false },
            onStash = {
                onStashDraft?.invoke(buildEntity())
                showDiscardGuard = false
                onDismiss()
            },
            onDiscard = {
                showDiscardGuard = false
                onDismiss()
            }
        )
    }
}

private fun brandThemeForGroup(group: String): String = when (group) {
    "ai_chat", "ai_code", "cloud" -> "blue"
    "ai_creative", "video", "gaming" -> "lilac"
    "music", "reading" -> "mint"
    "shopping" -> "rose"
    else -> "sand"
}

private fun matchCategoryByHint(hint: String, categories: List<PreviewCategory>): Long? {
    if (categories.isEmpty()) return null
    val keywords = when (hint) {
        "ai", "dev", "office", "cloud", "server" -> listOf("办公", "工具", "软件", "效率", "订阅", "会员", "数码")
        "video", "music", "gaming", "media" -> listOf("娱乐", "影音", "会员", "游戏", "订阅", "文化")
        "shopping" -> listOf("购物", "日用", "生活", "会员")
        "reading" -> listOf("学习", "阅读", "教育", "书籍")
        "telecom" -> listOf("通讯", "话费", "网络", "订阅")
        else -> listOf("订阅", "会员", "其他")
    }
    return categories.firstOrNull { cat ->
        keywords.any { kw -> cat.name.contains(kw, ignoreCase = true) }
    }?.id
}
