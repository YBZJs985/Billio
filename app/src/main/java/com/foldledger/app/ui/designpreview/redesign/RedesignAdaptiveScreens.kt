package com.foldledger.app.ui.designpreview.redesign
import com.foldledger.app.ui.components.focusBackdrop
import com.foldledger.app.ui.components.destinationSwipe
import com.foldledger.app.ui.components.LocalDestinationGestures
import com.foldledger.app.ui.components.DestinationGestures
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.roundToIntRect
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import kotlin.math.hypot
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.TransformOrigin
import com.foldledger.app.ui.components.FoldLedgerCornerBlurReveal
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.compositionLocalOf
import com.foldledger.app.core.model.MoneyFormatter
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.selectionMark
import com.foldledger.app.ui.components.glassBackdrop
import com.foldledger.app.ui.components.glassFinish
import com.foldledger.app.ui.components.glassSource
import com.foldledger.app.ui.components.rememberGlassSource
import com.foldledger.app.ui.components.GlassSurface
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.ledger.HomeLedgerPickerState
import com.foldledger.app.ui.ledger.LocalHomeLedgerPicker
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.foldledger.app.ui.ledger.INSIGHTS_TAB
import com.foldledger.app.ui.subscriptions.SUBSCRIPTIONS_TAB
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.foldLedgerCard
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.NavigationChromeType
import com.foldledger.app.core.adaptive.calculateRailTopCutoutClearanceDp
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FLBottomNavEdgeBackdrop
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerDestinationMotion
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.MotionTravel
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldSettleOnChange
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import kotlin.math.roundToInt

internal fun usesEntryOverlay(spec: AdaptiveLayoutSpec, tab: Int, featureOpen: Boolean): Boolean =
    (!spec.isDualPane && spec.layoutMode != AppLayoutMode.MEDIUM_PORTRAIT) || tab != 0 || featureOpen

/**
 * M1.1R.1 全形态自适应主屏：
 * - P0 外屏竖屏：紧凑月度概览 + 纯白连续账单流（一屏可容纳 5–6 条）+ 底部导航亮黄主记账键。
 * - P1 内屏横屏：左右等宽 1f:1f 互补双栏（切换不跳动），侧边导航与键盘确认不重复。
 * - P2 内屏竖屏：顶部双列重组（月度汇总 + 本月支出构成卡）+ 连续账单流，绝不直接放大外屏。
 * - 实体开孔：仅由 DisplayCutout 动态计算受影响局部控件的避让间距，不压低整页，不画假圆点。
 */
@Composable
fun RedesignAdaptiveLedgerScreen(
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    draft: PreviewEntryDraft = PreviewSampleData.defaultDraft,
    dayGroups: List<PreviewDayGroup> = PreviewSampleData.dayGroups,
    monthlyExpenseMinor: Long = PreviewSampleData.MONTHLY_EXPENSE_MINOR,
    monthlyIncomeMinor: Long = PreviewSampleData.MONTHLY_INCOME_MINOR,
    selectedTabIndex: Int? = null,
    cutoutInfo: DisplayCutoutInfo = LocalDisplayCutoutInfo.current,
    yearText: String = PreviewSampleData.YEAR.toString(),
    monthText: String = "${PreviewSampleData.MONTH}月",
    expenseCategories: List<PreviewCategory> = PreviewSampleData.expenseCategories,
    incomeCategories: List<PreviewCategory> = PreviewSampleData.incomeCategories,
    noteSuggestionsOverride: List<String>? = null,
    breakdownEntries: List<RedesignCategoryBreakdown>? = null,
    isPreviewMode: Boolean = true,
    onSelectTab: (Int) -> Unit = {},
    onDraftChange: (PreviewEntryDraft) -> Unit = {},
    onEntryActiveChange: (Boolean) -> Unit = {},
    onDateFieldClick: (PreviewEntryDraft) -> Unit = {},
    onOpenImeNote: (PreviewEntryDraft) -> Unit = {},
    onConfirmEntry: (PreviewEntryDraft) -> Unit = {},
    onNavRailSideChange: (NavRailSide) -> Unit = {},
    onResetPreviewData: () -> Unit = {},
    onMonthClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onTransactionClick: ((PreviewTransaction) -> Unit)? = null,
    onEditTransaction: ((PreviewTransaction) -> Unit)? = null,
    onDeleteTransaction: ((PreviewTransaction) -> Unit)? = null,
    settingsExtraContent: (@Composable () -> Unit)? = null,
    aiConfigOpen: Boolean = false,
    settingsContentOverride: (@Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit)? = null,
    insightsContent: (@Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit)? = null,
    statsContentOverride: (@Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit)? = null,
    onCalendarClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subscriptionsContent: (@Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit)? = null,
    homeFeature: (@Composable () -> Unit)? = null,
    homeInsights: (@Composable (LocalizedCutoutClearance, @Composable () -> Modifier) -> Unit)? = null,
    windowOverlays: Boolean = false,
    featureContentOverride: (@Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit)? = null
) {
    val density = LocalDensity.current
    val statusTopDp = with(density) { WindowInsets.statusBars.getTop(density).toDp().value }
    val effectiveBaseTopDp = if (cutoutInfo.isContainerLocal) 0f else statusTopDp
    val ai = LocalFlight.current
    val useBottomBar = spec.navigationChrome == NavigationChromeType.BOTTOM_BAR ||
        (ai != null && spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT)
    var internalTab by remember { mutableIntStateOf(0) }
    val activeTab = selectedTabIndex ?: internalTab
    val configuringAi = (aiConfigOpen && activeTab == 2) || (ai?.mounted == true && ai.setup)
    val hideNavigation = configuringAi && !spec.isDualPane
    val showRail = !useBottomBar && !hideNavigation
    // Every top-level destination already has a sheet or a dedicated entry pane.
    val showRailActions = !configuringAi && !(isEntryActive && windowOverlays)
    val destinationStates = rememberSaveableStateHolder()
    val gestures = remember { if (liquidPreview && !isPreviewMode) DestinationGestures() else null }
    val pages = remember(subscriptionsContent != null) { redesignDestinations(subscriptionsContent != null).map { it.first } }
    var swipeTarget by remember { mutableIntStateOf(-1) }
    val handleSelectTab: (Int) -> Unit = { idx ->
        swipeTarget = -1
        val select = {
            if (selectedTabIndex == null) internalTab = idx
            onSelectTab(idx)
            if (isEntryActive) onEntryActiveChange(false)
        }
        if (ai == null) select() else ai.then(select)
    }

    // Persist eye visibility globally across tab switches and app pauses when backed by preferences.
    val homeScroll = rememberLazyListState()
    val globalIncomeReveal = LocalGlobalIncomeReveal.current
    val fallbackIncomeReveal = rememberSaveable { mutableStateOf(false) }
    val incomeReveal = globalIncomeReveal ?: fallbackIncomeReveal
    val detailClosed = rememberSaveable { mutableStateOf(false) }
    // Save the next wide layout while still on the cover, before the first wide frame.
    if (spec.layoutMode == AppLayoutMode.COMPACT_PORTRAIT) {
        androidx.compose.runtime.SideEffect { detailClosed.value = !isEntryActive }
    }
    val toggleEntry = {
        if (!isEntryActive && spec.isDualPane && activeTab == 0 && featureContentOverride == null) {
            detailClosed.value = false
        }
        onEntryActiveChange(!isEntryActive)
    }
    val toggleRailEntry = { if (ai == null) toggleEntry() else ai.then(toggleEntry) }
    var selectedTxId by rememberSaveable { mutableLongStateOf(-1L) }
    val selectedPair: Pair<PreviewTransaction?, String?> = remember(dayGroups, selectedTxId, spec.isDualPane, activeTab, incomeReveal.value) {
        if (!spec.isDualPane || activeTab != 0) return@remember null to null
        dayGroups.firstNotNullOfOrNull { group ->
            group.items.firstOrNull { it.id == selectedTxId &&
                (it.type != com.foldledger.app.core.model.TransactionType.INCOME || it.isRefundCredit || incomeReveal.value)
            }?.let { tx ->
                tx to "${group.dateLabel} ${group.weekdayLabel}"
            }
        } ?: dayGroups.firstNotNullOfOrNull { group ->
            group.items.firstOrNull { it.type == com.foldledger.app.core.model.TransactionType.EXPENSE }?.let {
                it to "${group.dateLabel} ${group.weekdayLabel}"
            }
        } ?: (null to null)
    }
    val selectedTx = selectedPair.first
    val selectedDayLabel = selectedPair.second
    val refundCash = com.foldledger.app.ui.ledger.LocalLedgerRefundCash.current
    val balanceMinor = com.foldledger.app.core.data.saturatedCashBalance(monthlyIncomeMinor, refundCash, monthlyExpenseMinor)

    val railWidthDp = 80f
    val railTopCutoutDp = if (showRail) {
        calculateRailTopCutoutClearanceDp(
            cutoutInfo = cutoutInfo,
            windowWidthDp = spec.windowWidthDp.toFloat(),
            railSide = spec.navRailSide,
            railWidthDp = railWidthDp,
            baseTopInsetDp = effectiveBaseTopDp
        )
    } else {
        0f
    }

    val contentLeftEdgeDp = if (showRail && spec.navRailSide == NavRailSide.LEFT) railWidthDp else 0f
    val contentRightEdgeDp = if (showRail && spec.navRailSide == NavRailSide.RIGHT) {
        (spec.windowWidthDp - railWidthDp).coerceAtLeast(contentLeftEdgeDp + 180f)
    } else {
        spec.windowWidthDp.toFloat()
    }

    val singlePaneHeaderClearance = calculateTopHeaderCutoutClearance(
        cutoutInfo = cutoutInfo,
        slotLeftDp = contentLeftEdgeDp,
        slotRightDp = contentRightEdgeDp,
        slotTopDp = effectiveBaseTopDp,
        slotHeightDp = 56f
    )
    val dualLeftHeaderClearance = calculateTopHeaderCutoutClearance(
        cutoutInfo = cutoutInfo,
        slotLeftDp = contentLeftEdgeDp,
        slotRightDp = (contentLeftEdgeDp + (contentRightEdgeDp - contentLeftEdgeDp) * 0.5f),
        slotTopDp = effectiveBaseTopDp,
        slotHeightDp = 56f
    )
    val dualRightHeaderClearance = calculateTopHeaderCutoutClearance(
        cutoutInfo = cutoutInfo,
        slotLeftDp = (contentLeftEdgeDp + (contentRightEdgeDp - contentLeftEdgeDp) * 0.5f),
        slotRightDp = contentRightEdgeDp,
        slotTopDp = effectiveBaseTopDp,
        slotHeightDp = 56f
    )

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(when {
                configuringAi -> com.foldledger.app.core.designsystem.AiPalette.canvas
                spec.isDualPane && ai?.mounted == true -> com.foldledger.app.core.designsystem.AiPalette.workspace
                else -> RedesignTokens.CanvasBg
            })
            .testTag("redesign_adaptive_root")
    ) {
        if (showRail && spec.navRailSide == NavRailSide.LEFT) {
            RedesignNavigationRail(
                railSide = NavRailSide.LEFT,
                topCutoutClearanceDp = railTopCutoutDp.dp,
                selectedTabIndex = activeTab,
                isEntryActive = isEntryActive,
                onSelectTab = handleSelectTab,
                onAddClick = toggleRailEntry,
                showAdd = showRailActions,
                withSubscriptions = subscriptionsContent != null
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val reduceMotion = LocalReduceMotion.current
            val playback = LocalMotionPlayback.current
            var measuredBottomBarPx by remember { mutableIntStateOf(0) }
            var fabBoundsWindow by remember { mutableStateOf<Rect?>(null) }
            var confirmBoundsWindow by remember { mutableStateOf<Rect?>(null) }
            val measuredBottomBarDp = with(density) { measuredBottomBarPx.toDp() }
            val systemNavBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
            val activeBottomOverlayDp = if (useBottomBar && !hideNavigation) {
                if (measuredBottomBarDp > 0.dp) measuredBottomBarDp else 64.dp + systemNavBottomDp
            } else {
                systemNavBottomDp
            }
            val glassLayer = rememberGlassSource(useBottomBar && !hideNavigation)
            val effectiveTabKey = activeTab
            val outerOverlayActive = usesEntryOverlay(spec, activeTab, featureContentOverride != null)
            val showOuterSheet = isEntryActive && outerOverlayActive && !windowOverlays
            CompositionLocalProvider(
                LocalDestinationGestures provides gestures,
                LocalHomeScroll provides homeScroll,
                LocalIncomeReveal provides incomeReveal.takeIf { activeTab == 0 && featureContentOverride == null },
                LocalFLBottomBarHeight provides activeBottomOverlayDp,
                LocalFLHasBottomNavChrome provides (useBottomBar && !hideNavigation)
            ) {
                FoldLedgerDestinationMotion(
                    destination = effectiveTabKey,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusBackdrop(showOuterSheet)
                        .glassSource(glassLayer)
                        .destinationSwipe(
                            enabled = !isEntryActive && !configuringAi && ai?.mounted != true &&
                                com.foldledger.app.ui.insights.LocalInsightBackEnabled.current,
                            pages = pages, current = activeTab
                        ) { next ->
                            handleSelectTab(next)
                            swipeTarget = next
                        }
                        .then(if (showOuterSheet) Modifier.clearAndSetSemantics {} else Modifier),
                    vertical = !useBottomBar && swipeTarget != activeTab
                ) { tabKey ->
                    destinationStates.SaveableStateProvider(tabKey) {
                        when {
                            tabKey == 1 -> {
                                if (statsContentOverride != null) {
                                    statsContentOverride(spec, singlePaneHeaderClearance)
                                } else {
                                    RedesignStatsPreviewWorkspace(
                                        spec = spec,
                                        dayGroups = dayGroups,
                                        expenseMinor = monthlyExpenseMinor,
                                        incomeMinor = monthlyIncomeMinor,
                                        balanceMinor = balanceMinor,
                                        yearText = yearText,
                                        monthText = monthText,
                                        breakdownEntries = breakdownEntries,
                                        onMonthClick = onMonthClick,
                                        topCutoutClearance = singlePaneHeaderClearance
                                    )
                                }
                            }

                            tabKey == INSIGHTS_TAB && insightsContent != null ->
                                insightsContent(spec, singlePaneHeaderClearance)

                            tabKey == SUBSCRIPTIONS_TAB && subscriptionsContent != null ->
                                subscriptionsContent(spec, singlePaneHeaderClearance)

                            tabKey == 2 -> {
                                if (!isPreviewMode && settingsContentOverride != null) {
                                    settingsContentOverride(spec, singlePaneHeaderClearance)
                                } else {
                                    RedesignSettingsPreviewWorkspace(
                                        spec = spec,
                                        cutoutInfo = cutoutInfo,
                                        topCutoutClearance = singlePaneHeaderClearance,
                                        isPreviewMode = isPreviewMode,
                                        onNavRailSideChange = onNavRailSideChange,
                                        onResetPreviewData = onResetPreviewData,
                                        settingsExtraContent = settingsExtraContent
                                    )
                                }
                            }

                            tabKey == 0 && featureContentOverride != null ->
                                featureContentOverride(spec, singlePaneHeaderClearance)

                            spec.isDualPane -> RedesignDualPaneWorkspace(
                                homeFeature = homeFeature, homeInsights = homeInsights, detailClosed = detailClosed,
                                windowOverlays = windowOverlays,
                                spec = spec,
                                isEntryActive = isEntryActive && !windowOverlays,
                                dayGroups = dayGroups,
                                monthlyExpenseMinor = monthlyExpenseMinor,
                                monthlyIncomeMinor = monthlyIncomeMinor,
                                balanceMinor = balanceMinor,
                                yearText = yearText,
                                monthText = monthText,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                noteSuggestionsOverride = noteSuggestionsOverride,
                                breakdownEntries = breakdownEntries,
                                selectedTxId = selectedTx?.id,
                                selectedTx = selectedTx,
                                selectedDayLabel = selectedDayLabel,
                                draft = draft,
                                leftTopCutoutClearance = dualLeftHeaderClearance,
                                rightTopCutoutClearance = dualRightHeaderClearance,
                                onSelectTx = { tx, _ ->
                                    if (windowOverlays && onTransactionClick != null) {
                                        onTransactionClick(tx)
                                    } else if (tx.type == com.foldledger.app.core.model.TransactionType.INCOME &&
                                        !tx.isRefundCredit && !incomeReveal.value) {
                                        onTransactionClick?.invoke(tx)
                                    } else selectedTxId = tx.id
                                },
                                onMonthClick = onMonthClick,
                                onSearchClick = onSearchClick,
                                onCalendarClick = onCalendarClick,
                                onDraftChange = onDraftChange,
                                onOpenEntry = {
                                    if (selectedTx != null && onEditTransaction != null) {
                                        onEditTransaction(selectedTx)
                                    } else {
                                        onEntryActiveChange(true)
                                    }
                                },
                                onDeleteTx = if (onDeleteTransaction != null && selectedTx != null) {
                                    { onDeleteTransaction(selectedTx) }
                                } else {
                                    null
                                },
                                onCloseEntry = { onEntryActiveChange(false) },
                                onDateTap = onDateFieldClick,
                                onNoteClick = onOpenImeNote,
                                onConfirmEntry = onConfirmEntry
                            )

                            spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT -> RedesignMediumPortraitWorkspace(
                                homeFeature = homeFeature,
                                spec = spec,
                                isEntryActive = isEntryActive,
                                dayGroups = dayGroups,
                                monthlyExpenseMinor = monthlyExpenseMinor,
                                monthlyIncomeMinor = monthlyIncomeMinor,
                                balanceMinor = balanceMinor,
                                yearText = yearText,
                                monthText = monthText,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                noteSuggestionsOverride = noteSuggestionsOverride,
                                breakdownEntries = breakdownEntries,
                                draft = draft,
                                topCutoutClearance = singlePaneHeaderClearance,
                                onSelectTx = { tx, _ ->
                                    selectedTxId = tx.id
                                    onTransactionClick?.invoke(tx)
                                },
                                onMonthClick = onMonthClick,
                                onSearchClick = onSearchClick,
                                onCalendarClick = onCalendarClick,
                                onDraftChange = onDraftChange,
                                onCloseEntry = { onEntryActiveChange(false) },
                                onDateTap = onDateFieldClick,
                                onNoteClick = onOpenImeNote,
                                onConfirmEntry = onConfirmEntry
                            )

                            else -> RedesignCompactHomeBody(
                                homeFeature = homeFeature,
                                compact = spec.isShortHeight,
                                dayGroups = dayGroups,
                                monthlyExpenseMinor = monthlyExpenseMinor,
                                monthlyIncomeMinor = monthlyIncomeMinor,
                                balanceMinor = balanceMinor,
                                yearText = yearText,
                                monthText = monthText,
                                selectedTxId = null,
                                topCutoutClearance = singlePaneHeaderClearance,
                                onMonthClick = onMonthClick,
                                onSearchClick = onSearchClick,
                                onCalendarClick = onCalendarClick,
                                onSelectTx = { tx, _ ->
                                    selectedTxId = tx.id
                                    onTransactionClick?.invoke(tx)
                                }
                            )
                        }
                    }
                }
            }

            if (!spec.isDualPane && spec.isShortHeight && outerOverlayActive) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showOuterSheet,
                    modifier = Modifier.zIndex(1f),
                    enter = if (useBottomBar) EnterTransition.None else FoldLedgerMotion.sheetEnter(reduceMotion, playback),
                    exit = if (useBottomBar) ExitTransition.None else FoldLedgerMotion.sheetExit(reduceMotion, playback)
                ) {
                    val morphEnabled = useBottomBar && !reduceMotion
                    val phaseState = rememberEntryRevealPhase(morphEnabled, playback)
                    val isMorphing by remember(morphEnabled, phaseState) {
                        androidx.compose.runtime.derivedStateOf {
                            val p = phaseState.value
                            morphEnabled && p > 0.001f && p < 0.999f
                        }
                    }
                    val containerBoundsRef = remember { mutableStateOf<Rect?>(null) }
                    CompositionLocalProvider(
                        LocalEntryConfirmBoundsReporter provides { confirmBoundsWindow = it },
                        LocalEntryConfirmHidden provides isMorphing
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { containerBoundsRef.value = it.boundsInWindow() }
                                .circularEntryRevealWithFabMorph(
                                    enabled = morphEnabled,
                                    phaseState = phaseState,
                                    bottom = systemNavBottomDp,
                                    containerBoundsState = containerBoundsRef,
                                    fabBoundsWindow = fabBoundsWindow,
                                    confirmBoundsWindow = confirmBoundsWindow
                                )
                                .background(RedesignTokens.CanvasBg)
                        ) {
                            Box(Modifier.fillMaxSize().graphicsLayer { }) {
                                RedesignEntryWorkbench(
                                    initialDraft = draft,
                                    isDualPaneEmbedded = false,
                                    fillFullHeight = true,
                                    expenseCategories = expenseCategories,
                                    incomeCategories = incomeCategories,
                                    noteSuggestionsOverride = noteSuggestionsOverride,
                                    topCutoutClearance = singlePaneHeaderClearance,
                                    onDraftChange = onDraftChange,
                                    onCloseClick = { onEntryActiveChange(false) },
                                    onDateTap = onDateFieldClick,
                                    onNoteFieldClick = onOpenImeNote,
                                    onConfirmClick = onConfirmEntry
                                )
                            }
                        }
                    }
                }
            } else {
                androidx.compose.animation.AnimatedVisibility(
                    visible = showOuterSheet,
                    enter = FoldLedgerMotion.scrimEnter(reduceMotion),
                    exit = FoldLedgerMotion.scrimExit(reduceMotion)
                ) {
                    val scrimInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = scrimInteraction,
                                indication = null
                            ) { onEntryActiveChange(false) }
                            .testTag("redesign_entry_scrim")
                    )
                }
                val cornerOrigin = if (spec.navRailSide == NavRailSide.LEFT) {
                    TransformOrigin(0f, 1f)
                } else {
                    TransformOrigin(1f, 1f)
                }
                val sheetWidthModifier = if (spec.isDualPane) {
                    Modifier.fillMaxHeight().fillMaxWidth(.5f)
                        .padding(start = maxOf(7, spec.hingeGapDp / 2).dp, end = RedesignSpacing.OuterHorizontal,
                            top = RedesignSpacing.OuterVertical, bottom = RedesignSpacing.OuterVertical + systemNavBottomDp)
                } else {
                    Modifier.widthIn(max = 540.dp).fillMaxWidth().wrapContentHeight()
                        .clip(FoldLedgerWorkspaceTokens.SheetTopShape)
                        .glassBackdrop(glassLayer, sheet = true)
                        .glassFinish(FoldLedgerWorkspaceTokens.SheetTopShape, GlassSurface.Sheet, glassLayer != null)
                }
                if (!useBottomBar) {
                    FoldLedgerCornerBlurReveal(
                        visible = showOuterSheet,
                        origin = cornerOrigin,
                        modifier = Modifier
                            .align(if (spec.isDualPane) Alignment.CenterEnd else Alignment.BottomCenter)
                            .then(sheetWidthModifier)
                    ) {
                        RedesignEntryWorkbench(
                            initialDraft = draft,
                            isDualPaneEmbedded = spec.isDualPane,
                            fillFullHeight = spec.isDualPane,
                            topCutoutClearance = if (spec.isDualPane) dualRightHeaderClearance else LocalizedCutoutClearance(),
                            expenseCategories = expenseCategories,
                            incomeCategories = incomeCategories,
                            noteSuggestionsOverride = noteSuggestionsOverride,
                            onDraftChange = onDraftChange,
                            onCloseClick = { onEntryActiveChange(false) },
                            onDateTap = onDateFieldClick,
                            onNoteFieldClick = onOpenImeNote,
                            onConfirmClick = onConfirmEntry,
                            showTopCloseButton = false
                        )
                    }
                } else {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showOuterSheet,
                        enter = EnterTransition.None,
                        exit = ExitTransition.None,
                        modifier = Modifier.zIndex(1f).align(if (spec.isDualPane) Alignment.CenterEnd else Alignment.BottomCenter)
                    ) {
                        val morphEnabled = !reduceMotion
                        val phaseState = rememberEntryRevealPhase(morphEnabled, playback)
                        val isMorphing by remember(morphEnabled, phaseState) {
                            androidx.compose.runtime.derivedStateOf {
                                val p = phaseState.value
                                morphEnabled && p > 0.001f && p < 0.999f
                            }
                        }
                        val containerBoundsRef = remember { mutableStateOf<Rect?>(null) }
                        CompositionLocalProvider(
                            LocalEntryConfirmBoundsReporter provides { confirmBoundsWindow = it },
                            LocalEntryConfirmHidden provides isMorphing
                        ) {
                            Box(
                                modifier = Modifier
                                    .onGloballyPositioned { containerBoundsRef.value = it.boundsInWindow() }
                                    .circularEntryRevealWithFabMorph(
                                        enabled = morphEnabled,
                                        phaseState = phaseState,
                                        bottom = systemNavBottomDp,
                                        containerBoundsState = containerBoundsRef,
                                        fabBoundsWindow = fabBoundsWindow,
                                        confirmBoundsWindow = confirmBoundsWindow
                                    )
                                    .then(sheetWidthModifier)
                            ) {
                                Box(Modifier.graphicsLayer { }) {
                                    RedesignEntryWorkbench(
                                        initialDraft = draft,
                                        isDualPaneEmbedded = spec.isDualPane,
                                        fillFullHeight = spec.isDualPane,
                                        topCutoutClearance = if (spec.isDualPane) dualRightHeaderClearance else LocalizedCutoutClearance(),
                                        expenseCategories = expenseCategories,
                                        incomeCategories = incomeCategories,
                                        noteSuggestionsOverride = noteSuggestionsOverride,
                                        onDraftChange = onDraftChange,
                                        onCloseClick = { onEntryActiveChange(false) },
                                        onDateTap = onDateFieldClick,
                                        onNoteFieldClick = onOpenImeNote,
                                        onConfirmClick = onConfirmEntry
                                    )
                                }
                            }
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = useBottomBar && !isEntryActive && !hideNavigation,
                enter = FoldLedgerMotion.bottomBarEnter(reduceMotion, playback),
                exit = FoldLedgerMotion.bottomBarExit(reduceMotion, playback),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (measuredBottomBarDp > 0.dp) {
                        FLBottomNavEdgeBackdrop(
                            totalHeight = measuredBottomBarDp + 6.dp
                        )
                    }
                    RedesignBottomNavBar(
                        backdrop = glassLayer,
                        bottomInset = systemNavBottomDp,
                        selectedTabIndex = activeTab,
                        onSelectTab = handleSelectTab,
                        onAddClick = { onEntryActiveChange(true) },
                        modifier = Modifier.onSizeChanged { measuredBottomBarPx = it.height },
                        withSubscriptions = subscriptionsContent != null,
                        hideFab = isEntryActive,
                        onFabBounds = { if (!isEntryActive && !it.isEmpty) fabBoundsWindow = it }
                    )
                }
            }
        }

        if (showRail && spec.navRailSide == NavRailSide.RIGHT) {
            RedesignNavigationRail(
                railSide = NavRailSide.RIGHT,
                topCutoutClearanceDp = railTopCutoutDp.dp,
                selectedTabIndex = activeTab,
                isEntryActive = isEntryActive,
                onSelectTab = handleSelectTab,
                onAddClick = toggleRailEntry,
                showAdd = showRailActions,
                withSubscriptions = subscriptionsContent != null
            )
        }
    }
}

@Composable
private fun RedesignCompactHomeBody(
    homeFeature: (@Composable () -> Unit)? = null,
    compact: Boolean,
    dayGroups: List<PreviewDayGroup>,
    monthlyExpenseMinor: Long,
    monthlyIncomeMinor: Long,
    balanceMinor: Long,
    yearText: String,
    monthText: String,
    selectedTxId: Long?,
    topCutoutClearance: LocalizedCutoutClearance,
    onMonthClick: () -> Unit,
    onSearchClick: () -> Unit,
    onCalendarClick: (() -> Unit)? = null,
    onSelectTx: (PreviewTransaction, String) -> Unit
) {
    val bottomOverlay = LocalFLBottomBarHeight.current
    Column(Modifier.fillMaxSize().background(RedesignTokens.CanvasBg)
        .padding(horizontal = RedesignSpacing.OuterHorizontal)
        .padding(top = topCutoutClearance.topDp.dp)) {
        CompactLedgerHeader(yearText, monthText, monthlyExpenseMinor, topCutoutClearance,
            onMonthClick, onCalendarClick, onSearchClick)
        RedesignLedgerSheet(
            dayGroups, selectedTxId, compact, { tx -> onSelectTx(tx, resolveDayLabelForTx(dayGroups, tx.id)) },
            Modifier.weight(1f), bottomOverlay
        ) {
            RedesignMonthlyHero(monthlyExpenseMinor, monthlyIncomeMinor, balanceMinor, compact,
                home = true, modifier = Modifier.padding(top = 8.dp),
                dayGroups = dayGroups, yearText = yearText, monthText = monthText)
            if (homeFeature != null) Box(Modifier.padding(top = 6.dp)) { homeFeature() }
        }
    }
}

internal val LocalHomeScroll = compositionLocalOf<LazyListState?> { null }

@Composable
private fun CompactLedgerHeader(
    yearText: String, monthText: String, amount: Long, clearance: LocalizedCutoutClearance,
    month: () -> Unit, calendar: (() -> Unit)?, search: () -> Unit
) {
    val scroll = LocalHomeScroll.current
    val ledgerPicker = LocalHomeLedgerPicker.current
    Row(Modifier.fillMaxWidth().padding(start = clearance.startDp.dp, end = clearance.endDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RedesignMonthPill(yearText, monthText, compact = true, onClick = month)
        if (ledgerPicker != null) {
            RedesignHomeLedgerPill(ledgerPicker)
        }
        Box(Modifier.weight(1f).padding(horizontal = 2.dp)) {
            if (scroll != null) {
                val shown by remember(scroll) { androidx.compose.runtime.derivedStateOf {
                    scroll.firstVisibleItemIndex > 0 || scroll.firstVisibleItemScrollOffset > 0
                } }
                if (shown) Text("支出 " + MoneyFormatter.formatDisplay(amount),
                    Modifier.graphicsLayer {
                        val progress = if (scroll.firstVisibleItemIndex > 0) 1f
                        else ((scroll.firstVisibleItemScrollOffset / 84.dp.toPx() - .32f) / .68f).coerceIn(0f, 1f)
                        alpha = progress
                        translationY = (1f - progress) * 9.dp.toPx()
                    }, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = RedesignTokens.InkPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (calendar != null) {
            RedesignCircleIconButton(
                iconKey = PreviewIconKey.CALENDAR,
                contentDescription = "日历账单",
                onClick = calendar,
                visualSize = 32.dp,
                hitWidth = 38.dp,
                visualAlignment = Alignment.CenterEnd
            )
        }
        RedesignCircleIconButton(
            iconKey = PreviewIconKey.SEARCH,
            contentDescription = "搜索账单",
            onClick = search,
            visualSize = 32.dp,
            hitWidth = 36.dp,
            visualAlignment = Alignment.CenterEnd
        )
    }
}

@Composable
private fun RedesignHomeLedgerPill(state: HomeLedgerPickerState, modifier: Modifier = Modifier) {
    val fonts = LocalPreviewFontSet.current
    val source = remember { MutableInteractionSource() }
    val arrowTurn = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (state.expanded) 180f else 0f,
        animationSpec = FoldLedgerMotion.settle(if (LocalReduceMotion.current) 0 else FoldLedgerMotion.MonthOpenMs),
        label = "ledger_pill_arrow"
    )
    Row(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val rect = coords.boundsInWindow().roundToIntRect()
                state.onAnchorChanged(rect)
            }
            .height(34.dp)
            .widthIn(max = 124.dp)
            .foldTactilePress(source)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .selectionMark(state.isFiltered)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = state.onClick)
            .padding(horizontal = 9.dp)
            .testTag("home_ledger_switcher"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!state.iconKey.isNullOrBlank()) {
            CategoryIconView(
                iconKey = state.iconKey,
                slot = CategoryIconSlot.COMPACT_CONTEXT,
                iconSizeOverride = 16.dp,
                categoryLabel = state.label
            )
        } else {
            Icon(
                imageVector = previewIcon(PreviewIconKey.BOOK),
                contentDescription = null,
                tint = if (state.isFiltered) FoldLedgerColors.TintGoldInk else RedesignTokens.InkSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = state.label,
            fontFamily = fonts.sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            color = RedesignTokens.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
            contentDescription = "切换账本",
            tint = RedesignTokens.InkMuted,
            modifier = Modifier.size(12.dp).graphicsLayer { rotationZ = arrowTurn.value }
        )
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun RedesignDualPaneWorkspace(
    detailClosed: androidx.compose.runtime.MutableState<Boolean>,
    windowOverlays: Boolean,
    homeFeature: (@Composable () -> Unit)? = null,
    homeInsights: (@Composable (LocalizedCutoutClearance, @Composable () -> Modifier) -> Unit)? = null,
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    dayGroups: List<PreviewDayGroup>,
    monthlyExpenseMinor: Long,
    monthlyIncomeMinor: Long,
    balanceMinor: Long,
    yearText: String,
    monthText: String,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    noteSuggestionsOverride: List<String>?,
    breakdownEntries: List<RedesignCategoryBreakdown>?,
    selectedTxId: Long?,
    selectedTx: PreviewTransaction?,
    selectedDayLabel: String?,
    draft: PreviewEntryDraft,
    leftTopCutoutClearance: LocalizedCutoutClearance,
    rightTopCutoutClearance: LocalizedCutoutClearance,
    onSelectTx: (PreviewTransaction, String) -> Unit,
    onMonthClick: () -> Unit,
    onSearchClick: () -> Unit,
    onCalendarClick: (() -> Unit)? = null,
    onDraftChange: (PreviewEntryDraft) -> Unit,
    onOpenEntry: () -> Unit,
    onDeleteTx: (() -> Unit)?,
    onCloseEntry: () -> Unit,
    onDateTap: (PreviewEntryDraft) -> Unit,
    onNoteClick: (PreviewEntryDraft) -> Unit,
    onConfirmEntry: (PreviewEntryDraft) -> Unit
) {
    val dualPaneGutter = if (spec.posture is FoldingPosture.BookHalfOpened) {
        maxOf(14, spec.hingeGapDp).dp
    } else {
        RedesignSpacing.PaneGutter
    }

    val choosingIcon = rememberSaveable(isEntryActive, draft.editingTransactionId) { mutableStateOf(false) }
    val showInsights = (windowOverlays || detailClosed.value) && homeInsights != null
    val reduced = LocalReduceMotion.current
    val duration = FoldLedgerMotion.FeatureSettleMillis * LocalMotionPlayback.current
    androidx.compose.animation.SharedTransitionLayout(Modifier.fillMaxSize()) {
        val scene = this
        val bridge: @Composable (androidx.compose.animation.AnimatedVisibilityScope) -> Modifier = { visibility ->
            if (reduced) Modifier else with(scene) {
                Modifier.sharedBounds(rememberSharedContentState("home-insight"), visibility,
                    boundsTransform = { _, _ -> FoldLedgerMotion.settle(duration) },
                    enter = fadeIn(FoldLedgerMotion.settle(duration / 3)),
                    exit = fadeOut(FoldLedgerMotion.settle(duration / 3)),
                    resizeMode = androidx.compose.animation.SharedTransitionScope.ResizeMode.ScaleToBounds())
            }
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = RedesignSpacing.OuterHorizontal, vertical = RedesignSpacing.OuterVertical)
                .testTag("redesign_dual_pane"),
            verticalAlignment = Alignment.Top
        ) {
            // 左右分栏始终保持等宽 1f:1f，首页与记账页切换零跳动，外边距与中缝严格对称
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = leftTopCutoutClearance.topDp.dp)
                        .flightAnchor(Stop.LEFT)
                        .testTag("redesign_dual_left_pane"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CompactLedgerHeader(yearText, monthText, monthlyExpenseMinor, leftTopCutoutClearance,
                        onMonthClick, onCalendarClick, onSearchClick)
                    val flight = LocalFlight.current
                    val linked = flight?.chat?.filter
                    if (linked != null) FilterBar(linked) { flight.chat.filter = null }
                    RedesignLedgerSheet(linked ?: dayGroups, selectedTxId.takeUnless { showInsights || flight?.mounted == true }, true,
                        { tx ->
                            if (flight?.mounted == true) flight.detail = tx
                            else {
                                if (!windowOverlays) detailClosed.value = false
                                onSelectTx(tx, resolveDayLabelForTx(dayGroups, tx.id))
                            }
                        }, Modifier.weight(1f)) {
                        RedesignMonthlyHero(monthlyExpenseMinor, monthlyIncomeMinor, balanceMinor, true, true,
                            home = true, modifier = Modifier.padding(top = 6.dp),
                            dayGroups = dayGroups, monthText = monthText, yearText = yearText)
                        if (homeFeature != null) androidx.compose.animation.AnimatedVisibility(
                            visible = !showInsights,
                            enter = if (reduced) EnterTransition.None else androidx.compose.animation.expandVertically(FoldLedgerMotion.settle(duration)),
                            exit = if (reduced) ExitTransition.None else androidx.compose.animation.shrinkVertically(FoldLedgerMotion.settle(duration))
                        ) {
                            Box(Modifier.padding(top = 6.dp).then(bridge(this))) { homeFeature() }
                        }
                    }
                }
                if (isEntryActive && choosingIcon.value) {
                    com.foldledger.app.ui.ledger.DraftIconPicker(draft, true, onDraftChange) { choosingIcon.value = false }
                }
            }

            Box(Modifier.width(dualPaneGutter).fillMaxHeight(), contentAlignment = Alignment.Center) {
                if (spec.posture !is FoldingPosture.BookHalfOpened) {
                    Spacer(Modifier.width(1.dp).fillMaxHeight().sectionRule(left = true, inset = 8.dp))
                }
            }

            val conversation = LocalFlight.current
            val dualOrigin = if (spec.navRailSide == NavRailSide.LEFT) {
                TransformOrigin(0f, 1f)
            } else {
                TransformOrigin(1f, 1f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .flightAnchor(Stop.RIGHT)
                    .graphicsLayer { alpha = 1f - (conversation?.progress?.value ?: 0f) }
                    .testTag("redesign_dual_right_pane")
            ) {
                com.foldledger.app.ui.components.FoldLedgerDetailShrinkBehind(
                    shrunk = isEntryActive,
                    origin = TransformOrigin(1f, 1f),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(Modifier.fillMaxSize()) {
                        androidx.compose.animation.AnimatedVisibility(!showInsights,
                            enter = if (reduced) EnterTransition.None else fadeIn(FoldLedgerMotion.settle(duration)),
                            exit = if (reduced) ExitTransition.None else fadeOut(FoldLedgerMotion.settle(FoldLedgerMotion.PANEL_EXIT_MS))) {
                            RedesignRightDetailPane(
                                onCloseDetail = if (homeInsights == null) null else ({ detailClosed.value = true }),
                                selectedTx = selectedTx,
                                selectedDayLabel = selectedDayLabel,
                                monthlyExpenseMinor = monthlyExpenseMinor,
                                breakdownEntries = breakdownEntries,
                                topCutoutClearance = rightTopCutoutClearance,
                                onEditClick = onOpenEntry,
                                onDeleteClick = onDeleteTx
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(showInsights,
                            enter = if (reduced) EnterTransition.None else fadeIn(FoldLedgerMotion.settle(duration)),
                            exit = if (reduced) ExitTransition.None else fadeOut(FoldLedgerMotion.settle(duration))) {
                            val visibility = this
                            homeInsights?.invoke(rightTopCutoutClearance) { bridge(visibility) }
                        }
                    }
                }
                FoldLedgerCornerBlurReveal(
                    visible = isEntryActive,
                    origin = dualOrigin,
                    modifier = Modifier.fillMaxSize()
                ) {
                    RedesignEntryWorkbench(
                        initialDraft = draft,
                        isDualPaneEmbedded = true,
                        openIconPicker = { choosingIcon.value = true },
                        fillFullHeight = true,
                        expenseCategories = expenseCategories,
                        incomeCategories = incomeCategories,
                        noteSuggestionsOverride = noteSuggestionsOverride,
                        topCutoutClearance = rightTopCutoutClearance,
                        onDraftChange = onDraftChange,
                        onCloseClick = onCloseEntry,
                        onDateTap = onDateTap,
                        onNoteFieldClick = onNoteClick,
                        onConfirmClick = onConfirmEntry,
                        showTopCloseButton = false
                    )
                }
            }
        }
    }
}

@Composable
private fun RedesignMediumPortraitWorkspace(
    homeFeature: (@Composable () -> Unit)? = null,
    spec: AdaptiveLayoutSpec,
    isEntryActive: Boolean,
    dayGroups: List<PreviewDayGroup>,
    monthlyExpenseMinor: Long,
    monthlyIncomeMinor: Long,
    balanceMinor: Long,
    yearText: String,
    monthText: String,
    expenseCategories: List<PreviewCategory>,
    incomeCategories: List<PreviewCategory>,
    noteSuggestionsOverride: List<String>?,
    breakdownEntries: List<RedesignCategoryBreakdown>?,
    draft: PreviewEntryDraft,
    topCutoutClearance: LocalizedCutoutClearance,
    onSelectTx: (PreviewTransaction, String) -> Unit,
    onMonthClick: () -> Unit,
    onSearchClick: () -> Unit,
    onCalendarClick: (() -> Unit)? = null,
    onDraftChange: (PreviewEntryDraft) -> Unit,
    onCloseEntry: () -> Unit,
    onDateTap: (PreviewEntryDraft) -> Unit,
    onNoteClick: (PreviewEntryDraft) -> Unit,
    onConfirmEntry: (PreviewEntryDraft) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val outerContentWidthDp = minOf(maxWidth.value, (spec.contentMaxWidthDp ?: 680).toFloat()) -
            (RedesignSpacing.OuterHorizontal.value * 2f)
        val leftHeroInnerWidthDp = ((outerContentWidthDp - RedesignSpacing.PaneGutter.value) * 0.5f -
            (RedesignSpacing.CardPadding.value * 2f)).coerceAtLeast(100f)
        val stackHeroSubMetrics = leftHeroInnerWidthDp < 250f

        Column(
            modifier = Modifier
                .widthIn(max = (spec.contentMaxWidthDp ?: 680).dp)
                .fillMaxSize()
                .padding(
                    start = RedesignSpacing.OuterHorizontal,
                    end = RedesignSpacing.OuterHorizontal,
                    top = RedesignSpacing.OuterVertical + topCutoutClearance.topDp.dp,
                    bottom = RedesignSpacing.OuterVertical
                )
                .testTag("redesign_medium_portrait"),
            verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
        ) {
            RedesignTabletPageHeader(
                title = "账单",
                monthLabel = "${yearText}年${monthText}",
                onMonthClick = onMonthClick,
                modifier = Modifier.padding(
                    start = topCutoutClearance.startDp.dp,
                    end = topCutoutClearance.endDp.dp
                )
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LocalHomeLedgerPicker.current?.let { picker ->
                        RedesignHomeLedgerPill(picker)
                    }
                    if (onCalendarClick != null) {
                        RedesignCircleIconButton(
                            iconKey = PreviewIconKey.CALENDAR,
                            contentDescription = "日历账单",
                            onClick = onCalendarClick,
                            visualSize = 34.dp,
                            hitSize = 48.dp,
                            hitWidth = 40.dp,
                            visualAlignment = Alignment.CenterEnd
                        )
                    }
                    RedesignCircleIconButton(
                        iconKey = PreviewIconKey.SEARCH,
                        contentDescription = "搜索账单",
                        onClick = onSearchClick,
                        visualSize = 34.dp,
                        hitSize = 48.dp,
                        hitWidth = 38.dp,
                        visualAlignment = Alignment.CenterEnd
                    )
                }
            }

            val summary: @Composable () -> Unit = {
                // 内屏竖屏专用严格对称双列区（1f : 1f），左外边距 == 中缝 == 到右侧导轨间隙（14dp）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .testTag("redesign_p2_reorganized_summary"),
                    horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.PaneGutter)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("redesign_p2_left_card")
                            .monthSwipe()
                            .glassFinish(FoldLedgerWorkspaceTokens.CardShape, GlassSurface.Summary)
                    ) {
                        HeroCornerMascotLogo(
                            compact = true,
                            clipRadius = FoldLedgerWorkspaceTokens.CardRadius,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(RedesignSpacing.CardPadding),
                            verticalArrangement = Arrangement.Center
                        ) {
                            RedesignMonthlyHero(
                                dayGroups = dayGroups, monthText = monthText, yearText = yearText,
                                expenseMinor = monthlyExpenseMinor,
                                incomeMinor = monthlyIncomeMinor,
                                balanceMinor = balanceMinor,
                                compact = false,
                                twoColumnMetrics = false,
                                home = true, embeddedInk = true, stackSubMetrics = stackHeroSubMetrics
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("redesign_p2_right_card")
                            .foldLedgerCard()
                            .padding(RedesignSpacing.CardPadding),
                        verticalArrangement = Arrangement.Center
                    ) {
                        RedesignMonthlyBreakdownSection(
                            monthlyExpenseMinor = monthlyExpenseMinor,
                            maxItems = 3,
                            compact = true,
                            items = breakdownEntries
                        )
                    }
                }
                if (homeFeature != null) Box(Modifier.padding(top = 8.dp)) { homeFeature() }
            }

            val p2Origin = if (spec.navRailSide == NavRailSide.LEFT) {
                TransformOrigin(0f, 1f)
            } else {
                TransformOrigin(1f, 1f)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                RedesignLedgerSheet(
                    dayGroups = dayGroups,
                    selectedTxId = null,
                    onSelectTransaction = { tx ->
                        onSelectTx(tx, resolveDayLabelForTx(dayGroups, tx.id))
                    },
                    bottomOverlayPadding = if (LocalFLHasBottomNavChrome.current) LocalFLBottomBarHeight.current else 0.dp,
                    modifier = Modifier.fillMaxSize(), header = summary
                )
                FoldLedgerCornerBlurReveal(
                    visible = isEntryActive,
                    origin = p2Origin,
                    modifier = Modifier.fillMaxSize()
                ) {
                    RedesignEntryWorkbench(
                        // Back the rounded corners with paper so the P2 summary cannot peek through.
                        modifier = Modifier.background(RedesignTokens.CanvasBg),
                        initialDraft = draft,
                        isDualPaneEmbedded = true,
                        fillFullHeight = true,
                        expenseCategories = expenseCategories,
                        incomeCategories = incomeCategories,
                        noteSuggestionsOverride = noteSuggestionsOverride,
                        onDraftChange = onDraftChange,
                        onCloseClick = onCloseEntry,
                        onDateTap = onDateTap,
                        onNoteFieldClick = onNoteClick,
                        onConfirmClick = onConfirmEntry,
                        showTopCloseButton = LocalFLHasBottomNavChrome.current
                    )
                }
            }
        }
    }
}

@Composable
private fun RedesignStatsPreviewWorkspace(
    spec: AdaptiveLayoutSpec,
    dayGroups: List<PreviewDayGroup>,
    expenseMinor: Long,
    incomeMinor: Long,
    balanceMinor: Long,
    yearText: String,
    monthText: String,
    breakdownEntries: List<RedesignCategoryBreakdown>?,
    onMonthClick: () -> Unit,
    topCutoutClearance: LocalizedCutoutClearance
) {
    val fonts = LocalPreviewFontSet.current
    val useBottomBar = spec.navigationChrome == NavigationChromeType.BOTTOM_BAR
    var focusType by remember { mutableStateOf(TransactionType.EXPENSE) }

    val allItems = remember(dayGroups) {
        dayGroups.flatMap { group -> group.items.map { tx -> group.dateLabel to tx } }
    }
    val focusedItems = remember(allItems, focusType) {
        allItems.filter { it.second.type == focusType }
    }
    val topRankedItems = remember(focusedItems) {
        focusedItems.sortedByDescending { it.second.amountMinor }.take(4)
    }
    val txCount = focusedItems.size
    val activeDays = dayGroups.size.coerceAtLeast(1)
    val focusTotalMinor = if (focusType == TransactionType.EXPENSE) expenseMinor else incomeMinor
    val dailyAvgMinor = focusTotalMinor / activeDays
    val maxSingleMinor = topRankedItems.firstOrNull()?.second?.amountMinor ?: 0L
    val savingsRatePct = if (incomeMinor > 0L) {
        ((incomeMinor - expenseMinor).toDouble() * 100.0 / incomeMinor.toDouble()).roundToInt()
    } else {
        0
    }

    val horizontalPad = RedesignSpacing.OuterHorizontal
    val verticalPad = RedesignSpacing.OuterVertical
    val dualPaneGutter = if (spec.posture is FoldingPosture.BookHalfOpened) {
        maxOf(14, spec.hingeGapDp).dp
    } else {
        RedesignSpacing.PaneGutter
    }

    val statsScroll = rememberScrollState()
    val bottomOverlay = LocalFLBottomBarHeight.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!useBottomBar) Modifier.navigationBarsPadding() else Modifier)
            .flScrollEdgeEffect(
                scrollState = statsScroll,
                fadeDistance = FLScrollEdgeTokens.Default.fadeDistance,
                bottomOccludedPadding = if (useBottomBar) bottomOverlay else 0.dp
            )
            .verticalScroll(statsScroll)
            .padding(
                start = horizontalPad,
                end = horizontalPad,
                top = verticalPad + topCutoutClearance.topDp.dp,
                bottom = verticalPad + if (useBottomBar) bottomOverlay else 0.dp
            )
            .testTag("redesign_stats_workspace"),
        verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
    ) {
        val headerModifier = Modifier.padding(
            start = topCutoutClearance.startDp.dp,
            end = topCutoutClearance.endDp.dp
        )
        if (useBottomBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(headerModifier),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RedesignMonthPill(
                    yearText = yearText,
                    monthText = monthText,
                    compact = true,
                    onClick = onMonthClick
                )
                RedesignTypeSegmentedPill(
                    selectedType = focusType,
                    onSelectType = { focusType = it }
                )
            }
        } else {
            RedesignTabletPageHeader(
                title = "统计",
                monthLabel = "${yearText}年${monthText}",
                onMonthClick = onMonthClick,
                modifier = headerModifier
            ) {
                RedesignTypeSegmentedPill(
                    selectedType = focusType,
                    onSelectType = { focusType = it }
                )
            }
        }

        if (spec.isDualPane) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("redesign_stats_dual_columns"),
                horizontalArrangement = Arrangement.spacedBy(dualPaneGutter),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .foldLedgerCard()
                            .padding(RedesignSpacing.CardPadding)
                    ) {
                        RedesignMonthlyHero(
                            expenseMinor = expenseMinor,
                            incomeMinor = incomeMinor,
                            balanceMinor = balanceMinor,
                            compact = false
                        )
                    }
                    RedesignStatsMetricsCard(
                        focusType = focusType,
                        txCount = txCount,
                        dailyAvgMinor = dailyAvgMinor,
                        maxSingleMinor = maxSingleMinor,
                        savingsRatePct = savingsRatePct
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .foldLedgerCard()
                            .padding(RedesignSpacing.CardPadding)
                    ) {
                        RedesignMonthlyBreakdownSection(
                            monthlyExpenseMinor = expenseMinor,
                            maxItems = 5,
                            compact = false,
                            items = breakdownEntries
                        )
                    }
                    RedesignStatsTopItemsCard(
                        focusType = focusType,
                        items = topRankedItems
                    )
                }
            }
        } else if (!useBottomBar) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val leftInnerW = ((maxWidth.value - RedesignSpacing.PaneGutter.value) * 0.5f -
                    RedesignSpacing.CardPadding.value * 2f).coerceAtLeast(100f)
                val stackSub = leftInnerW < 250f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .testTag("redesign_stats_top_row"),
                    horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.PaneGutter)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .foldLedgerCard()
                            .padding(RedesignSpacing.CardPadding),
                        verticalArrangement = Arrangement.Center
                    ) {
                        RedesignMonthlyHero(
                            expenseMinor = expenseMinor,
                            incomeMinor = incomeMinor,
                            balanceMinor = balanceMinor,
                            compact = false,
                            stackSubMetrics = stackSub
                        )
                    }
                    RedesignStatsMetricsCard(
                        focusType = focusType,
                        txCount = txCount,
                        dailyAvgMinor = dailyAvgMinor,
                        maxSingleMinor = maxSingleMinor,
                        savingsRatePct = savingsRatePct,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .padding(RedesignSpacing.CardPadding)
            ) {
                RedesignMonthlyBreakdownSection(
                    monthlyExpenseMinor = expenseMinor,
                    maxItems = 5,
                    compact = false,
                    items = breakdownEntries
                )
            }

            RedesignStatsTopItemsCard(
                focusType = focusType,
                items = topRankedItems
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .padding(RedesignSpacing.CardPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                RedesignMonthlyHero(
                    expenseMinor = expenseMinor,
                    incomeMinor = incomeMinor,
                    balanceMinor = balanceMinor,
                    compact = true
                )
                RedesignMonthlyBreakdownSection(
                    monthlyExpenseMinor = expenseMinor,
                    maxItems = 5,
                    compact = false,
                    items = breakdownEntries
                )
            }
            RedesignStatsTopItemsCard(
                focusType = focusType,
                items = topRankedItems
            )
        }
    }
}

@Composable
private fun RedesignStatsMetricsCard(
    focusType: TransactionType,
    txCount: Int,
    dailyAvgMinor: Long,
    maxSingleMinor: Long,
    savingsRatePct: Int,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val typeLabel = if (focusType == TransactionType.EXPENSE) "支出" else "收入"
    val rows = listOf(
        "${typeLabel}笔数" to "$txCount 笔",
        "记录日均" to "¥${PreviewSampleData.formatAmount(dailyAvgMinor)}",
        "单笔最高" to "¥${PreviewSampleData.formatAmount(maxSingleMinor)}",
        "本月结余率" to "$savingsRatePct%"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("redesign_stats_metrics_card"),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "本月指标",
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = RedesignTokens.InkSecondary
            )
        )
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            rows.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = RedesignTokens.InkMuted
                        )
                    )
                    Text(
                        text = value,
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun RedesignStatsTopItemsCard(
    focusType: TransactionType,
    items: List<Pair<String, PreviewTransaction>>,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val title = if (focusType == TransactionType.EXPENSE) "大额支出排行" else "大额收入排行"
    val prefix = if (focusType == TransactionType.EXPENSE) "-" else "+"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .foldLedgerCard()
            .padding(RedesignSpacing.CardPadding)
            .testTag("redesign_stats_top_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = RedesignTokens.InkSecondary
            )
        )
        if (items.isEmpty()) {
            Text(
                text = "暂无记录",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontSize = 12.5.sp,
                    color = RedesignTokens.InkMuted
                )
            )
        } else items.forEach { (dateLabel, tx) ->
            val parentKey = tx.iconKeyOverride ?: tx.icon.name.lowercase()
            val iconKey = tx.subCategoryIconKey ?: tx.subCategory?.let {
                CategoryIconRegistry.normalizeIconKey(rawKey = it, categoryLabel = it)
            } ?: parentKey
            val catTitle = if (tx.subCategory != null) "${tx.primaryCategory} · ${tx.subCategory}" else tx.primaryCategory
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIconView(
                    iconKey = iconKey,
                    slot = CategoryIconSlot.LEDGER_LIST,
                    categoryLabel = tx.subCategory ?: tx.primaryCategory,
                    parentIconKey = parentKey
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = catTitle,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = RedesignTokens.InkPrimary
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "$dateLabel · ${tx.note}",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.InkMuted
                        ),
                        maxLines = 1
                    )
                }
                Text(
                    text = "$prefix¥${PreviewSampleData.formatAmount(tx.amountMinor)}",
                    style = TextStyle(
                        fontFamily = fonts.numeric,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = if (focusType == TransactionType.INCOME) RedesignTokens.IncomeGreen else RedesignTokens.InkPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RedesignSettingsPreviewWorkspace(
    spec: AdaptiveLayoutSpec,
    cutoutInfo: DisplayCutoutInfo,
    topCutoutClearance: LocalizedCutoutClearance,
    isPreviewMode: Boolean,
    onNavRailSideChange: (NavRailSide) -> Unit,
    onResetPreviewData: () -> Unit,
    settingsExtraContent: (@Composable () -> Unit)? = null
) {
    val fonts = LocalPreviewFontSet.current
    val useBottomBar = spec.navigationChrome == NavigationChromeType.BOTTOM_BAR
    val hPad = RedesignSpacing.OuterHorizontal
    val vPad = RedesignSpacing.OuterVertical
    val headerModifier = Modifier.padding(
        start = topCutoutClearance.startDp.dp,
        end = topCutoutClearance.endDp.dp
    )

    // P1 内屏横屏正式业务态采用受窗口高度约束的双栏工作区，不再由外层 verticalScroll 整体滚走
    if (!isPreviewMode && spec.isDualPane) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(
                    start = hPad,
                    end = hPad,
                    top = vPad + topCutoutClearance.topDp.dp,
                    bottom = vPad
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RedesignTabletPageHeader(
                title = "管理",
                monthLabel = null,
                modifier = headerModifier,
                trailingContent = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(RedesignTokens.SheetSurface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "侧栏",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = RedesignTokens.InkSecondary
                            )
                        )
                        listOf(NavRailSide.RIGHT to "居右", NavRailSide.LEFT to "居左").forEach { (side, label) ->
                            val selected = spec.navRailSide == side
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) RedesignTokens.AccentYellow else RedesignTokens.SoftRecessedBg)
                                    .clickable { onNavRailSideChange(side) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontFamily = fonts.sans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.5.sp,
                                        color = if (selected) RedesignTokens.OnAccentYellow else RedesignTokens.InkPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                settingsExtraContent?.invoke()
            }
        }
        return
    }

    val singleScrollState = rememberScrollState()
    val bottomOverlay = LocalFLBottomBarHeight.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!useBottomBar) Modifier.navigationBarsPadding() else Modifier)
            .flScrollEdgeEffect(
                scrollState = singleScrollState,
                fadeDistance = FLScrollEdgeTokens.Default.fadeDistance,
                bottomOccludedPadding = if (useBottomBar) bottomOverlay else 0.dp
            )
            .verticalScroll(singleScrollState)
            .padding(
                start = hPad,
                end = hPad,
                top = vPad + topCutoutClearance.topDp.dp,
                bottom = vPad + if (useBottomBar) bottomOverlay else 0.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!useBottomBar) {
            RedesignTabletPageHeader(
                title = "管理",
                monthLabel = null,
                modifier = headerModifier
            )
        } else {
            Text(
                text = if (isPreviewMode) "交互预览与自适应诊断" else "管理",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isPreviewMode) 18.sp else 21.sp,
                    color = RedesignTokens.InkPrimary
                ),
                modifier = headerModifier
            )
        }
        if (isPreviewMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .foldLedgerCard()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "当前窗口：${spec.windowWidthDp}×${spec.windowHeightDp}dp · ${spec.layoutMode.name}",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                )
                Text(
                    text = "开孔检测：${if (cutoutInfo.hasCutouts) "${cutoutInfo.boundingRectsDp.size} 处" else "无"} · 导航位置：${spec.navRailSide.name}",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.5.sp, color = RedesignTokens.InkSecondary)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(NavRailSide.RIGHT to "导轨居右", NavRailSide.LEFT to "导轨居左").forEach { (side, label) ->
                        val selected = spec.navRailSide == side
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) RedesignTokens.AccentYellow else RedesignTokens.SoftRecessedBg)
                                .clickable { onNavRailSideChange(side) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = label,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = RedesignTokens.InkPrimary
                                )
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(RedesignTokens.SoftRecessedBg)
                            .clickable(onClick = onResetPreviewData)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "重置演示数据",
                            style = TextStyle(
                                fontFamily = fonts.sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = RedesignTokens.InkPrimary
                            )
                        )
                    }
                }
            }
        } else {
            if (!useBottomBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .foldLedgerCard()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "侧边导航栏",
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = RedesignTokens.InkSecondary
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(NavRailSide.RIGHT to "居右", NavRailSide.LEFT to "居左").forEach { (side, label) ->
                            val selected = spec.navRailSide == side
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) RedesignTokens.AccentYellow else RedesignTokens.SoftRecessedBg)
                                    .clickable { onNavRailSideChange(side) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontFamily = fonts.sans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = RedesignTokens.InkPrimary
                                    )
                                )
                            }
                        }
                    }
                }
            }
            settingsExtraContent?.invoke()
        }
    }
}

private fun resolveDayLabelForTx(dayGroups: List<PreviewDayGroup>, txId: Long): String {
    val group = dayGroups.firstOrNull { g -> g.items.any { it.id == txId } }
        ?: dayGroups.firstOrNull()
        ?: return "今天"
    return "${group.dateLabel} ${group.weekdayLabel}"
}

@Composable
private fun androidx.compose.animation.AnimatedVisibilityScope.rememberEntryRevealPhase(
    enabled: Boolean,
    playback: Int
): androidx.compose.runtime.State<Float> {
    if (!enabled) return remember { mutableStateOf(1f) }
    return transition.animateFloat(transitionSpec = {
        if (targetState == EnterExitState.Visible) FoldLedgerMotion.settle(FoldLedgerMotion.QuickOpenMs * playback)
        else FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS * playback)
    }, label = "quick entry circular phase") { state ->
        if (state == EnterExitState.Visible) 1f else 0f
    }
}

/**
 * 圆形扩散遮罩 + 黄色圆形「+」无缝变形为数字键盘右下角方形「✓」：
 * - 仅在绘制阶段读取 `phaseState.value`，动画全程零重组，确保高刷屏满帧丝滑；
 * - 内容层从 FAB 圆心以真圆遮罩平滑划开，不缩放扭曲任何文字或按钮；
 * - 过渡期间在顶层实时插值绘制 FAB → Confirm Key 的位置、宽高、圆角及「+ → ✓」笔画形变，动画抵达终点零像素误差交棒给静态确认键。
 */
@Composable
private fun Modifier.circularEntryRevealWithFabMorph(
    enabled: Boolean,
    phaseState: androidx.compose.runtime.State<Float>,
    bottom: androidx.compose.ui.unit.Dp,
    containerBoundsState: androidx.compose.runtime.State<Rect?>,
    fabBoundsWindow: Rect?,
    confirmBoundsWindow: Rect?
): Modifier {
    if (!enabled) return this
    val contour = remember { Path() }
    val fillPrimary = FoldLedgerActionTokens.Primary.fill
    val glyphTint = FoldLedgerActionTokens.OnPrimary
    return drawWithContent {
        val phase = phaseState.value
        if (phase >= 0.999f) return@drawWithContent drawContent()
        if (phase <= 0.001f) return@drawWithContent

        val containerBounds = containerBoundsState.value

        val fabRadius = 28.dp.toPx()
        val origin = containerBounds?.topLeft ?: Offset.Zero
        val fallbackCx = size.width - RedesignSpacing.OuterHorizontal.toPx() - fabRadius
        val fallbackCy = size.height - bottom.toPx() - 6.dp.toPx() - fabRadius

        val startRect = if (containerBounds != null && fabBoundsWindow != null && !fabBoundsWindow.isEmpty) {
            fabBoundsWindow.translate(-origin.x, -origin.y)
        } else {
            Rect(fallbackCx - fabRadius, fallbackCy - fabRadius, fallbackCx + fabRadius, fallbackCy + fabRadius)
        }
        val endRect = if (containerBounds != null && confirmBoundsWindow != null && !confirmBoundsWindow.isEmpty) {
            confirmBoundsWindow.translate(-origin.x, -origin.y)
        } else {
            val btnW = ((size.width - 52.dp.toPx()) / 4f).coerceAtLeast(64.dp.toPx())
            val btnH = 46.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val bot = size.height - bottom.toPx() - 10.dp.toPx()
            Rect(right - btnW, bot - btnH, right, bot)
        }

        val cx = startRect.center.x
        val cy = startRect.center.y
        val maxRadius = hypot(maxOf(cx, size.width - cx), maxOf(cy, size.height - cy)) + 16.dp.toPx()
        val currentRadius = fabRadius + (maxRadius - fabRadius) * phase

        contour.reset()
        contour.addOval(Rect(cx - currentRadius, cy - currentRadius, cx + currentRadius, cy + currentRadius))
        clipPath(contour) {
            this@drawWithContent.drawContent()
        }

        // FAB 圆形「+」无缝变形位移为数字键盘右下角黄色圆角方形「✓」
        val morphT = phase.coerceIn(0f, 1f)
        val curLeft = startRect.left + (endRect.left - startRect.left) * morphT
        val curTop = startRect.top + (endRect.top - startRect.top) * morphT
        val curRight = startRect.right + (endRect.right - startRect.right) * morphT
        val curBottom = startRect.bottom + (endRect.bottom - startRect.bottom) * morphT
        val curW = (curRight - curLeft).coerceAtLeast(1f)
        val curH = (curBottom - curTop).coerceAtLeast(1f)
        val startCorner = (startRect.minDimension / 2f)
        val endCorner = FoldLedgerWorkspaceTokens.InsetRadius.toPx()
        val curCorner = startCorner + (endCorner - startCorner) * morphT

        drawRoundRect(
            color = fillPrimary,
            topLeft = Offset(curLeft, curTop),
            size = Size(curW, curH),
            cornerRadius = CornerRadius(curCorner, curCorner)
        )

        val gCx = (curLeft + curRight) / 2f
        val gCy = (curTop + curBottom) / 2f
        // 同步 22dp 图标在 24 单位视口内的起止路径。
        val unit = 22.dp.toPx() / 24f
        val strokeW = 2f * unit
        val p1StartX = -7f * unit
        val p1StartY = .5f * unit * morphT
        val p1EndX = (7f - 9.2f * morphT) * unit
        val p1EndY = 5.2f * unit * morphT
        val p2StartX = -2.2f * unit * morphT
        val p2StartY = (7f - 1.8f * morphT) * unit
        val p2EndX = 7f * unit * morphT
        val p2EndY = (-7f + 2.2f * morphT) * unit

        drawLine(
            color = glyphTint,
            start = Offset(gCx + p1StartX, gCy + p1StartY),
            end = Offset(gCx + p1EndX, gCy + p1EndY),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = glyphTint,
            start = Offset(gCx + p2StartX, gCy + p2StartY),
            end = Offset(gCx + p2EndX, gCy + p2EndY),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}
