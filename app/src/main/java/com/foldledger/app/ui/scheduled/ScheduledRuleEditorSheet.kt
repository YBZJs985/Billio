package com.foldledger.app.ui.scheduled

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.glassSelection
import com.foldledger.app.ui.components.LiquidGlassSegmentedControl
import com.foldledger.app.ui.components.liquidPreview
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.scheduled.ScheduledScheduleMath
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.ScheduleFrequency
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.BillioCategoryPickerContent
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.BillioFormFieldRow
import com.foldledger.app.ui.components.BillioFormSelectRow
import com.foldledger.app.ui.components.BillioHeroAmountInput
import com.foldledger.app.ui.components.BillioOptionRow
import com.foldledger.app.ui.components.BillioSectionLabel
import com.foldledger.app.ui.components.BillioStickyFooter
import com.foldledger.app.ui.components.BillioWheelTimePickerDialog
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import java.time.LocalDate
import java.time.LocalTime

private enum class ScheduledEditorPane {
    FORM,
    CATEGORIES,
    SCHEDULE,
    ACCOUNTS,
    LEDGERS
}

@Composable
internal fun ScheduledRuleEditorSheet(
    editing: ScheduledTransactionEntity?,
    prefill: ScheduledRulePrefill?,
    allCategories: List<CategoryEntity>,
    books: List<LedgerBookEntity>,
    assets: List<AssetAccountEntity>,
    open: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        type: TransactionType,
        amountMinor: Long,
        primaryCategoryId: Long,
        subCategoryId: Long?,
        ledgerId: Long?,
        assetId: Long?,
        note: String,
        frequency: ScheduleFrequency,
        intervalValue: Int,
        dayOfMonth: Int?,
        dayOfWeek: Int?,
        monthOfYear: Int?,
        executionMinute: Int,
        autoPost: Boolean
    ) -> Unit
) {
    val today = remember { LocalDate.now() }
    val initKey = editing?.id?.let { "edit_$it" }
        ?: prefill?.let { "prefill_${it.type.name}_${it.amountMinor}_${it.primaryCategoryId}_${it.subCategoryId}_${it.title}" }
        ?: "new"

    var type by rememberSaveable(initKey) { mutableStateOf(editing?.type ?: prefill?.type ?: TransactionType.EXPENSE) }
    var title by rememberSaveable(initKey) { mutableStateOf(editing?.title ?: prefill?.title.orEmpty()) }
    var amountText by rememberSaveable(initKey) {
        val minor = editing?.amountMinor ?: prefill?.amountMinor ?: 0L
        mutableStateOf(if (minor > 0L) MoneyFormatter.formatEdit(minor) else "")
    }
    val primaryChoices = remember(allCategories, type) {
        allCategories.filter { it.parentId == null && !it.isArchived && it.type == type }
            .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
    }
    val subByParent = remember(allCategories, type) {
        allCategories.filter { it.parentId != null && !it.isArchived && it.type == type }
            .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
            .groupBy { it.parentId!! }
    }
    var primaryId by rememberSaveable(initKey) {
        val desired = editing?.takeIf { it.type == type }?.primaryCategoryId
            ?: prefill?.takeIf { it.type == type }?.primaryCategoryId
        mutableStateOf(desired?.takeIf { id -> primaryChoices.any { it.id == id } } ?: primaryChoices.firstOrNull()?.id ?: 0L)
    }
    var subId by rememberSaveable(initKey) {
        val subs = subByParent[primaryId].orEmpty()
        val desired = editing?.subCategoryId ?: prefill?.subCategoryId
        mutableStateOf(desired?.takeIf { id -> subs.any { it.id == id } })
    }
    LaunchedEffect(primaryChoices) {
        if (primaryChoices.isEmpty()) {
            primaryId = 0L
            subId = null
        } else if (primaryChoices.none { it.id == primaryId }) {
            val nextPrimary = primaryChoices.first().id
            primaryId = nextPrimary
            if (subByParent[nextPrimary].orEmpty().none { it.id == subId }) subId = null
        }
    }
    LaunchedEffect(primaryId, subByParent) {
        if (subId != null && subByParent[primaryId].orEmpty().none { it.id == subId }) {
            subId = null
        }
    }
    val handleTypeChange: (TransactionType) -> Unit = { nextType ->
        if (type != nextType) {
            type = nextType
            val nextPrimaries = allCategories.filter { it.parentId == null && !it.isArchived && it.type == nextType }
                .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
            primaryId = nextPrimaries.firstOrNull()?.id ?: 0L
            subId = null
        }
    }
    var frequency by rememberSaveable(initKey) { mutableStateOf(editing?.frequencyType ?: ScheduleFrequency.MONTHLY) }
    var intervalText by rememberSaveable(initKey) { mutableStateOf((editing?.intervalValue ?: 7).coerceIn(2, 365).toString()) }
    val handleIntervalChange: (String) -> Unit = { raw ->
        val digits = raw.filter(Char::isDigit).take(3)
        val parsed = digits.toIntOrNull()
        intervalText = if (parsed != null && parsed > 365) "365" else digits
    }
    var dayOfMonth by rememberSaveable(initKey) { mutableIntStateOf(editing?.dayOfMonth ?: today.dayOfMonth) }
    var dayOfWeek by rememberSaveable(initKey) { mutableIntStateOf(editing?.dayOfWeek ?: today.dayOfWeek.value) }
    var monthOfYear by rememberSaveable(initKey) { mutableIntStateOf(editing?.monthOfYear ?: today.monthValue) }
    var executionMinute by rememberSaveable(initKey) { mutableIntStateOf(editing?.executionMinute ?: 540) }
    var autoPost by rememberSaveable(initKey) { mutableStateOf(editing?.autoPost ?: true) }
    var ledgerId by rememberSaveable(initKey) { mutableStateOf(editing?.ledgerId ?: prefill?.ledgerId) }
    var assetId by rememberSaveable(initKey) { mutableStateOf(editing?.assetId ?: prefill?.assetId) }
    var note by rememberSaveable(initKey) { mutableStateOf(editing?.note ?: prefill?.note.orEmpty()) }
    var categoryQuery by rememberSaveable(initKey) { mutableStateOf("") }

    // 同窗导航栈：打开子选择页时始终保持父表单状态存活，绝不退回首页
    var activePane by rememberSaveable(initKey) { mutableStateOf(ScheduledEditorPane.FORM) }
    var centerPicker by rememberSaveable(initKey) { mutableStateOf<ScheduledEditorPane?>(null) }
    var timePickerOpen by rememberSaveable(initKey) { mutableStateOf(false) }

    val selectedPrimary = primaryChoices.firstOrNull { it.id == primaryId }
    val selectedSub = selectedPrimary?.let { p -> subByParent[p.id].orEmpty().firstOrNull { it.id == subId } }
    val selectedBook = books.firstOrNull { it.id == ledgerId } ?: books.firstOrNull { it.isDefault } ?: books.firstOrNull()
    val selectedAsset = assets.firstOrNull { it.id == assetId }
    val amountMinor = MoneyFormatter.parseYuanToMinorOrNull(amountText)
    val intervalVal = intervalText.toIntOrNull()?.coerceIn(2, 365) ?: 7
    val effectiveTitle = title.trim().ifEmpty { selectedSub?.name ?: selectedPrimary?.name.orEmpty() }
    val canSave = effectiveTitle.isNotEmpty() && amountMinor != null && amountMinor > 0L && primaryId > 0L
    val reduceMotion = LocalReduceMotion.current

    val scheduleSummaryText = remember(frequency, intervalVal, dayOfMonth, dayOfWeek, monthOfYear, executionMinute) {
        val time = ScheduledScheduleMath.formatMinute(executionMinute)
        val freqPart = when (frequency) {
            ScheduleFrequency.DAILY -> "每天"
            ScheduleFrequency.WEEKLY -> "每${ScheduledScheduleMath.weekdayCn(dayOfWeek)}"
            ScheduleFrequency.MONTHLY -> "每月 $dayOfMonth 日"
            ScheduleFrequency.YEARLY -> "每年 $monthOfYear 月 $dayOfMonth 日"
            ScheduleFrequency.CUSTOM_DAYS -> "每隔 $intervalVal 天"
        }
        "$freqPart · $time"
    }

    val performSave = {
        val minor = amountMinor
        if (effectiveTitle.isNotEmpty() && minor != null && minor > 0L && primaryId > 0L) {
            onSave(
                effectiveTitle,
                type,
                minor,
                primaryId,
                subId,
                ledgerId,
                assetId,
                note,
                frequency,
                if (frequency == ScheduleFrequency.CUSTOM_DAYS) intervalVal else 1,
                dayOfMonth,
                dayOfWeek,
                monthOfYear,
                executionMinute,
                autoPost
            )
        }
    }

    FoldLedgerModalContainer(
        onDismissRequest = {
            when {
                timePickerOpen -> timePickerOpen = false
                centerPicker != null -> centerPicker = null
                activePane != ScheduledEditorPane.FORM -> activePane = ScheduledEditorPane.FORM
                else -> onDismiss()
            }
        },
        size = OverlaySize.SUBSCRIPTION_EDITOR,
        open = open,
        showDragHandle = true,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
    ) {
        BackHandler(enabled = timePickerOpen || centerPicker != null || activePane != ScheduledEditorPane.FORM) {
            when {
                timePickerOpen -> timePickerOpen = false
                centerPicker != null -> centerPicker = null
                else -> activePane = ScheduledEditorPane.FORM
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val isWide = maxWidth >= 600.dp

            // 头部导航栏：横屏保持主标题；窄屏子视图显示返回按钮，不退回首页
            Column(modifier = Modifier.fillMaxWidth()) {
                val headerTitle = if (isWide) {
                    if (editing == null) "新建定时记账" else "编辑定时记账"
                } else {
                    when (activePane) {
                        ScheduledEditorPane.FORM -> if (editing == null) "新建定时记账" else "编辑定时记账"
                        ScheduledEditorPane.CATEGORIES -> "选择分类"
                        ScheduledEditorPane.SCHEDULE -> "执行规则"
                        ScheduledEditorPane.ACCOUNTS -> "选择账户"
                        ScheduledEditorPane.LEDGERS -> "选择账本"
                    }
                }
                FoldLedgerModalHeader(
                    title = headerTitle,
                    onBack = if (!isWide && activePane != ScheduledEditorPane.FORM) ({ activePane = ScheduledEditorPane.FORM }) else null,
                    onClose = onDismiss
                )
                Spacer(Modifier.height(6.dp))

                if (isWide) {
                    // 内屏横屏：左栏核心账单常驻 + 右栏实时规则或原地子选择面板，无大面积空白且绝不丢上下文
                    val leftScroll = rememberScrollState()
                    val rightScroll = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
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
                            ScheduledCoreFields(
                                type = type,
                                onTypeChange = handleTypeChange,
                                amountText = amountText,
                                onAmountChange = { amountText = it },
                                title = title,
                                onTitleChange = { title = it.take(40) },
                                selectedPrimary = selectedPrimary,
                                selectedSub = selectedSub,
                                selectedAssetName = selectedAsset?.name ?: "默认账户",
                                selectedBookName = selectedBook?.name ?: "默认账本",
                                showBooks = books.isNotEmpty(),
                                showAssets = assets.isNotEmpty(),
                                onOpenCategories = { activePane = ScheduledEditorPane.CATEGORIES },
                                onOpenAccounts = { centerPicker = ScheduledEditorPane.ACCOUNTS },
                                onOpenLedgers = { centerPicker = ScheduledEditorPane.LEDGERS },
                                heroFontSize = 52.sp
                            )
                        }
                        VerticalDivider(
                            thickness = Workspace.DividerThickness,
                            color = Colors.WarmLine,
                            modifier = Modifier.heightIn(min = 260.dp)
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
                            AnimatedContent(
                                targetState = activePane,
                                transitionSpec = {
                                    val ms = if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS
                                    fadeIn(FoldLedgerMotion.settle(ms)) togetherWith fadeOut(FoldLedgerMotion.depart(ms))
                                },
                                label = "wide_right_pane"
                            ) { pane ->
                                when (pane) {
                                    ScheduledEditorPane.CATEGORIES -> {
                                        Column(Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                BillioSectionLabel("选择分类")
                                                Text(
                                                    text = "返回规则",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Colors.WarmSecondaryInk,
                                                    modifier = Modifier
                                                        .clip(Workspace.ControlShape)
                                                        .clickable { activePane = ScheduledEditorPane.FORM }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            BillioCategoryPickerContent(
                                                primaries = primaryChoices,
                                                subCategoriesByParent = subByParent,
                                                selectedPrimaryId = primaryId,
                                                selectedSubId = subId,
                                                onSelect = { pId, sId ->
                                                    primaryId = pId
                                                    subId = sId
                                                },
                                                query = categoryQuery,
                                                onQueryChange = { categoryQuery = it }
                                            )
                                        }
                                    }
                                    else -> {
                                        // 默认在右侧完整呈现执行规则交互（精简摘要 + 周期 + 日期/时间 + 入账方式 + 备注），充实不留尴尬大空白
                                        Column(Modifier.fillMaxWidth()) {
                                            ScheduleRuleSummaryHeader(
                                                summaryText = scheduleSummaryText,
                                                autoPost = autoPost,
                                                onClick = null
                                            )
                                            ScheduleRuleConfigurator(
                                                frequency = frequency,
                                                onFrequencyChange = { frequency = it },
                                                dayOfMonth = dayOfMonth,
                                                onDayOfMonthChange = { dayOfMonth = it },
                                                dayOfWeek = dayOfWeek,
                                                onDayOfWeekChange = { dayOfWeek = it },
                                                monthOfYear = monthOfYear,
                                                onMonthOfYearChange = { monthOfYear = it },
                                                intervalText = intervalText,
                                                onIntervalTextChange = handleIntervalChange,
                                                executionMinute = executionMinute,
                                                onOpenTimeWheel = { timePickerOpen = true },
                                                autoPost = autoPost,
                                                onAutoPostChange = { autoPost = it }
                                            )
                                            BillioFormFieldRow(
                                                label = "备注",
                                                value = note,
                                                onValueChange = { note = it.take(150) },
                                                placeholder = "选填",
                                                showBottomDivider = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    BillioStickyFooter {
                        FoldLedgerPrimaryButton(
                            text = if (activePane == ScheduledEditorPane.CATEGORIES) "完成分类" else "保存定时",
                            onClick = {
                                if (activePane == ScheduledEditorPane.CATEGORIES) activePane = ScheduledEditorPane.FORM
                                else performSave()
                            },
                            enabled = activePane == ScheduledEditorPane.CATEGORIES || canSave,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    // 外屏竖屏 & 内屏竖屏：同窗平推导航栈，按子页面维护独立滚动状态，返回时还原父表单位置
                    val formScroll = rememberScrollState()
                    val categoriesScroll = rememberScrollState()
                    val scheduleScroll = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        AnimatedContent(
                            targetState = activePane,
                            transitionSpec = {
                                val enterMs = if (reduceMotion) 0 else FoldLedgerMotion.PANEL_ENTER_MS
                                val exitMs = if (reduceMotion) 0 else FoldLedgerMotion.PANEL_EXIT_MS
                                val forward = targetState != ScheduledEditorPane.FORM
                                if (reduceMotion) {
                                    fadeIn(FoldLedgerMotion.settle(0)) togetherWith fadeOut(FoldLedgerMotion.depart(0))
                                } else {
                                    (slideInHorizontally(FoldLedgerMotion.settle(enterMs)) { if (forward) it / 4 else -it / 4 } +
                                        fadeIn(FoldLedgerMotion.settle(enterMs))) togetherWith
                                        (slideOutHorizontally(FoldLedgerMotion.depart(exitMs)) { if (forward) -it / 5 else it / 5 } +
                                            fadeOut(FoldLedgerMotion.depart(exitMs)))
                                }
                            },
                            label = "scheduled_editor_pane"
                        ) { pane ->
                            val currentScroll = when (pane) {
                                ScheduledEditorPane.CATEGORIES -> categoriesScroll
                                ScheduledEditorPane.SCHEDULE -> scheduleScroll
                                else -> formScroll
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .flScrollEdgeEffect(
                                        scrollState = currentScroll,
                                        sides = FLScrollEdgeSides.BottomOnly,
                                        fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                                        blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                                    )
                                    .verticalScroll(currentScroll)
                                    .padding(top = 2.dp, bottom = 8.dp)
                            ) {
                                when (pane) {
                                    ScheduledEditorPane.FORM -> {
                                        ScheduledCoreFields(
                                            type = type,
                                            onTypeChange = handleTypeChange,
                                            amountText = amountText,
                                            onAmountChange = { amountText = it },
                                            title = title,
                                            onTitleChange = { title = it.take(40) },
                                            selectedPrimary = selectedPrimary,
                                            selectedSub = selectedSub,
                                            selectedAssetName = selectedAsset?.name ?: "默认账户",
                                            selectedBookName = selectedBook?.name ?: "默认账本",
                                            showBooks = books.isNotEmpty(),
                                            showAssets = assets.isNotEmpty(),
                                            onOpenCategories = { activePane = ScheduledEditorPane.CATEGORIES },
                                            onOpenAccounts = { centerPicker = ScheduledEditorPane.ACCOUNTS },
                                            onOpenLedgers = { centerPicker = ScheduledEditorPane.LEDGERS },
                                            heroFontSize = 42.sp
                                        )
                                        BillioSectionLabel("执行规则")
                                        ScheduleRuleSummaryHeader(
                                            summaryText = scheduleSummaryText,
                                            autoPost = autoPost,
                                            onClick = { activePane = ScheduledEditorPane.SCHEDULE }
                                        )
                                        BillioFormFieldRow(
                                            label = "备注",
                                            value = note,
                                            onValueChange = { note = it.take(150) },
                                            placeholder = "选填",
                                            showBottomDivider = false
                                        )
                                    }
                                    ScheduledEditorPane.CATEGORIES -> {
                                        BillioCategoryPickerContent(
                                            primaries = primaryChoices,
                                            subCategoriesByParent = subByParent,
                                            selectedPrimaryId = primaryId,
                                            selectedSubId = subId,
                                            onSelect = { pId, sId ->
                                                primaryId = pId
                                                subId = sId
                                            },
                                            query = categoryQuery,
                                            onQueryChange = { categoryQuery = it }
                                        )
                                    }
                                    ScheduledEditorPane.SCHEDULE -> {
                                        ScheduleRuleConfigurator(
                                            frequency = frequency,
                                            onFrequencyChange = { frequency = it },
                                            dayOfMonth = dayOfMonth,
                                            onDayOfMonthChange = { dayOfMonth = it },
                                            dayOfWeek = dayOfWeek,
                                            onDayOfWeekChange = { dayOfWeek = it },
                                            monthOfYear = monthOfYear,
                                            onMonthOfYearChange = { monthOfYear = it },
                                            intervalText = intervalText,
                                            onIntervalTextChange = handleIntervalChange,
                                            executionMinute = executionMinute,
                                            onOpenTimeWheel = { timePickerOpen = true },
                                            autoPost = autoPost,
                                            onAutoPostChange = { autoPost = it }
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }

                    BillioStickyFooter {
                        when (activePane) {
                            ScheduledEditorPane.FORM -> FoldLedgerPrimaryButton(
                                text = "保存定时",
                                onClick = performSave,
                                enabled = canSave,
                                modifier = Modifier.weight(1f)
                            )
                            ScheduledEditorPane.CATEGORIES -> FoldLedgerPrimaryButton(
                                text = "确认分类",
                                onClick = { activePane = ScheduledEditorPane.FORM },
                                modifier = Modifier.weight(1f)
                            )
                            ScheduledEditorPane.SCHEDULE -> FoldLedgerPrimaryButton(
                                text = "完成",
                                onClick = { activePane = ScheduledEditorPane.FORM },
                                modifier = Modifier.weight(1f)
                            )
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    // 账户 / 账本小尺寸弹窗：居中悬浮在当前定时记账表单之上，退场动效连贯且关闭后 100% 保留父表单状态与背景
    val activeCenterPicker = centerPicker?.takeIf {
        open && (it == ScheduledEditorPane.ACCOUNTS || it == ScheduledEditorPane.LEDGERS)
    }
    FoldLedgerRetainedOverlay(activeCenterPicker) { picker, pickerOpen ->
        val isAccount = picker == ScheduledEditorPane.ACCOUNTS
        FoldLedgerModalContainer(
            onDismissRequest = { centerPicker = null },
            size = OverlaySize.CONFIRMATION,
            open = pickerOpen,
            placement = OverlayPlacement.CENTER
        ) {
            FoldLedgerModalHeader(
                title = if (isAccount) "选择账户" else "选择账本",
                onClose = { centerPicker = null }
            )
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (isAccount) {
                    BillioOptionRow(
                        title = "默认账户",
                        selected = assetId == null,
                        onClick = { assetId = null; centerPicker = null },
                        showBottomDivider = assets.isNotEmpty()
                    )
                    assets.forEachIndexed { idx, asset ->
                        BillioOptionRow(
                            title = asset.name,
                            subtitle = asset.kindType.label.takeUnless { it == asset.name },
                            selected = assetId == asset.id,
                            onClick = { assetId = asset.id; centerPicker = null },
                            showBottomDivider = idx < assets.lastIndex
                        )
                    }
                } else {
                    books.forEachIndexed { idx, book ->
                        val chosen = (ledgerId == book.id) || (ledgerId == null && book.isDefault)
                        BillioOptionRow(
                            title = book.name,
                            selected = chosen,
                            onClick = { ledgerId = book.id; centerPicker = null },
                            showBottomDivider = idx < books.lastIndex
                        )
                    }
                }
            }
        }
    }

    // 24 小时制双列惯性吸附滚轮时间选择器（居中弹出在当前表单上层，退场动效连贯且取消不修改原时间）
    FoldLedgerRetainedOverlay(Unit.takeIf { open && timePickerOpen }) { _, wheelOpen ->
        BillioWheelTimePickerDialog(
            title = "选择执行时间",
            initial = LocalTime.of((executionMinute / 60).coerceIn(0, 23), (executionMinute % 60).coerceIn(0, 59)),
            onConfirm = { picked ->
                executionMinute = picked.hour * 60 + picked.minute
                timePickerOpen = false
            },
            onDismiss = { timePickerOpen = false },
            open = wheelOpen
        )
    }
}

@Composable
private fun ScheduledCoreFields(
    type: TransactionType,
    onTypeChange: (TransactionType) -> Unit,
    amountText: String,
    onAmountChange: (String) -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    selectedPrimary: CategoryEntity?,
    selectedSub: CategoryEntity?,
    selectedAssetName: String,
    selectedBookName: String,
    showBooks: Boolean,
    showAssets: Boolean,
    onOpenCategories: () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenLedgers: () -> Unit,
    heroFontSize: androidx.compose.ui.unit.TextUnit
) {
    BillioHeroAmountInput(
        amountText = amountText,
        onAmountChange = onAmountChange,
        tabs = listOf("支出", "收入"),
        selectedTabIndex = if (type == TransactionType.EXPENSE) 0 else 1,
        onTabSelect = { onTypeChange(if (it == 0) TransactionType.EXPENSE else TransactionType.INCOME) },
        fontSize = heroFontSize,
        amountTestTag = "scheduled_amount_input"
    )
    HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
    BillioFormFieldRow(
        label = "规则名称",
        value = title,
        onValueChange = onTitleChange,
        placeholder = if (type == TransactionType.INCOME) "例如：每月工资" else "例如：每月房租",
        fieldTestTag = "scheduled_title_input"
    )
    val catDisplay = buildString {
        append(selectedPrimary?.name ?: "选择分类")
        if (selectedSub != null) append(" / ${selectedSub.name}")
    }
    BillioFormSelectRow(
        label = "分类",
        value = catDisplay,
        onClick = onOpenCategories,
        iconKey = PreviewIconKey.PRICE_TAG,
        valueLeading = selectedPrimary?.let { primary ->
            {
                CategoryIconView(
                    iconKey = selectedSub?.iconKey ?: primary.iconKey,
                    slot = CategoryIconSlot.SUB_CATEGORY,
                    categoryLabel = selectedSub?.name ?: primary.name,
                    parentIconKey = primary.iconKey,
                    iconSizeOverride = 22.dp
                )
            }
        }
    )
    if (showAssets) {
        BillioFormSelectRow(
            label = "账户",
            value = selectedAssetName,
            onClick = onOpenAccounts,
            iconKey = PreviewIconKey.WALLET,
            showBottomDivider = showBooks
        )
    }
    if (showBooks) {
        BillioFormSelectRow(
            label = "账本",
            value = selectedBookName,
            onClick = onOpenLedgers,
            iconKey = PreviewIconKey.BOOK,
            showBottomDivider = false
        )
    }
}

@Composable
private fun ScheduleRuleSummaryHeader(
    summaryText: String,
    autoPost: Boolean,
    onClick: (() -> Unit)?
) {
    val source = remember { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Workspace.ControlShape)
                .then(
                    if (onClick != null) {
                        Modifier.previewPress(source)
                            .foldInteractionLayer(source, outline = Workspace.ControlShape)
                            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
                    } else Modifier
                )
                .padding(vertical = 12.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 全新 B 类日历+时钟复合双色矢量图标，无浅黄方框底座
            BillioFeatureIcon(
                glyph = BillioFeatureGlyph.SCHEDULED_ACCOUNTING,
                size = 26.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Colors.WarmInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (autoPost) "到点自动入账" else "到点提醒确认",
                    fontSize = 11.5.sp,
                    color = Colors.WarmMutedInk
                )
            }
            if (onClick != null) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                    contentDescription = null,
                    tint = Colors.WarmMutedInk,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
    }
}

@Composable
private fun ScheduleRuleConfigurator(
    frequency: ScheduleFrequency,
    onFrequencyChange: (ScheduleFrequency) -> Unit,
    dayOfMonth: Int,
    onDayOfMonthChange: (Int) -> Unit,
    dayOfWeek: Int,
    onDayOfWeekChange: (Int) -> Unit,
    monthOfYear: Int,
    onMonthOfYearChange: (Int) -> Unit,
    intervalText: String,
    onIntervalTextChange: (String) -> Unit,
    executionMinute: Int,
    onOpenTimeWheel: () -> Unit,
    autoPost: Boolean,
    onAutoPostChange: (Boolean) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    Column(modifier = Modifier.fillMaxWidth()) {
        BillioSectionLabel("重复周期")
        val options = listOf(
            ScheduleFrequency.DAILY to "每天",
            ScheduleFrequency.WEEKLY to "每周",
            ScheduleFrequency.MONTHLY to "每月",
            ScheduleFrequency.YEARLY to "每年",
            ScheduleFrequency.CUSTOM_DAYS to "间隔"
        )
        if (liquidPreview) {
            LiquidGlassSegmentedControl(
                options.map { it.second }, options.indexOfFirst { it.first == frequency },
                { onFrequencyChange(options[it].first) }, Modifier.fillMaxWidth(), height = 42.dp
            )
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Workspace.ControlShape)
                .background(Colors.WarmSoftSurface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEach { (freq, label) ->
                val selected = frequency == freq
                val src = remember(freq) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 34.dp)
                        .clip(Workspace.ChipShape)
                        .background(if (selected) Colors.SheetSurface else Color.Transparent)
                        .clickable(src, indication = null, role = Role.Tab) { onFrequencyChange(freq) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) Colors.WarmInk else Colors.WarmMutedInk,
                        maxLines = 1
                    )
                }
            }
        }

        AnimatedContent(
            targetState = frequency,
            transitionSpec = {
                val ms = if (reduceMotion) 0 else FoldLedgerMotion.MICRO_MS
                fadeIn(FoldLedgerMotion.settle(ms)) togetherWith fadeOut(FoldLedgerMotion.depart(ms))
            },
            label = "frequency_dynamic_options"
        ) { currentFreq ->
            Column(modifier = Modifier.fillMaxWidth()) {
                when (currentFreq) {
                    ScheduleFrequency.DAILY -> Unit
                    ScheduleFrequency.WEEKLY -> {
                        BillioSectionLabel("选择星期")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            (1..7).forEach { dow ->
                                DateNumberCell(
                                    text = ScheduledScheduleMath.weekdayCn(dow).removePrefix("周"),
                                    selected = dayOfWeek == dow,
                                    onClick = { onDayOfWeekChange(dow) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    ScheduleFrequency.MONTHLY -> {
                        BillioSectionLabel("选择日期")
                        MonthDayGrid(selectedDay = dayOfMonth, onSelect = onDayOfMonthChange)
                    }
                    ScheduleFrequency.YEARLY -> {
                        BillioSectionLabel("选择月份")
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            (1..12).chunked(6).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    row.forEach { m ->
                                        DateNumberCell(
                                            text = "${m}月",
                                            selected = monthOfYear == m,
                                            onClick = { onMonthOfYearChange(m) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                        BillioSectionLabel("选择日期")
                        MonthDayGrid(selectedDay = dayOfMonth, onSelect = onDayOfMonthChange)
                    }
                    ScheduleFrequency.CUSTOM_DAYS -> {
                        BillioFormFieldRow(
                            label = "每隔（天）",
                            value = intervalText,
                            onValueChange = onIntervalTextChange,
                            placeholder = "7",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
            }
        }

        BillioSectionLabel("执行设置")
        BillioFormSelectRow(
            label = "执行时间",
            value = ScheduledScheduleMath.formatMinute(executionMinute),
            onClick = onOpenTimeWheel,
            iconKey = PreviewIconKey.CLOCK,
            modifier = Modifier.testTag("scheduled_time_row")
        )
        BillioOptionRow(
            title = "到点自动入账",
            selected = autoPost,
            onClick = { onAutoPostChange(true) }
        )
        BillioOptionRow(
            title = "到点提醒确认",
            selected = !autoPost,
            onClick = { onAutoPostChange(false) },
            showBottomDivider = false
        )
    }
}

@Composable
private fun MonthDayGrid(
    selectedDay: Int,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        (1..31).chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { day ->
                    DateNumberCell(
                        text = day.toString(),
                        selected = selectedDay == day,
                        onClick = { onSelect(day) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(7 - week.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DateNumberCell(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val src = remember(text) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(34.dp)
            .foldTactilePress(src, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(Workspace.ChipShape)
            .then(if (liquidPreview && selected) Modifier.glassSelection(compact = true)
                else Modifier.background(if (selected) Colors.AccentYellow else Color.Transparent))
            .clickable(src, indication = null, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (!selected) Colors.WarmSecondaryInk else if (liquidPreview) Colors.WarmInk else Colors.OnAccentYellow,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
        )
    }
}
