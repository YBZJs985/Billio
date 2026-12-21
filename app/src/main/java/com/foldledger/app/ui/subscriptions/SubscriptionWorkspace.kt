package com.foldledger.app.ui.subscriptions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FLTopChromeEdgeBackdrop
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerWorkArea
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.PreviewCategory
import java.time.LocalDate

@Composable
internal fun SubscriptionWorkspace(
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    model: SubscriptionViewModel,
    expenseCategories: List<PreviewCategory>,
    notificationAvailable: Boolean,
    requestNotification: () -> Unit,
    onOpenRadar: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val rows by model.subscriptions.collectAsStateWithLifecycle()
    val brandUsage by model.brandUsage.collectAsStateWithLifecycle()
    val stashedDraft by model.stashedDraft.collectAsStateWithLifecycle()
    val costs by model.costs.collectAsStateWithLifecycle()
    val today by model.day.collectAsStateWithLifecycle()
    val id by model.selectedId.collectAsStateWithLifecycle()
    val editor by model.editing.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val issue by model.issue.collectAsStateWithLifecycle()

    var showCosts by rememberSaveable { mutableStateOf(false) }
    var filterTab by rememberSaveable { mutableStateOf(SubscriptionFilterTab.ALL) }
    var quickRenewId by rememberSaveable { mutableStateOf<Long?>(null) }

    val selected = rows.firstOrNull { it.id == id }
    val quickRenewRow = rows.firstOrNull { it.id == quickRenewId }

    val dueAlertRows = remember(rows, today) {
        rows.filter { row ->
            val kind = resolveDueKind(row, today)
            kind == SubscriptionDueKind.OVERDUE || kind == SubscriptionDueKind.TODAY || kind == SubscriptionDueKind.SOON
        }.sortedBy { it.nextDueDay }
    }
    val dueBadgeCount = remember(rows, today) {
        rows.count { row ->
            val kind = resolveDueKind(row, today)
            kind == SubscriptionDueKind.OVERDUE || kind == SubscriptionDueKind.TODAY || kind == SubscriptionDueKind.SOON
        }
    }
    val filteredRows = remember(rows, filterTab, today) {
        val base = when (filterTab) {
            SubscriptionFilterTab.ALL -> rows
            SubscriptionFilterTab.DUE -> rows.filter {
                val k = resolveDueKind(it, today)
                k == SubscriptionDueKind.OVERDUE || k == SubscriptionDueKind.TODAY || k == SubscriptionDueKind.SOON
            }
            SubscriptionFilterTab.ACTIVE -> rows.filter { it.statusType.scheduled }
            SubscriptionFilterTab.PAUSED -> rows.filter { !it.statusType.scheduled }
        }
        base.sortedWith(
            compareBy<SubscriptionEntity> { resolveDueKind(it, today).ordinal }
                .thenBy { it.nextDueDay }
                .thenByDescending { it.expectedMinor }
                .thenBy { it.id }
        )
    }

    val feedback = LocalFeedbackController.current
    val feedbackView = LocalView.current

    val fold = (spec.posture as? FoldingPosture.BookHalfOpened)?.takeIf { it.isSeparating }
    val isDualPane = fold != null || spec.isDualPane || spec.windowWidthDp >= 720
    val isMediumWide = !isDualPane && spec.windowWidthDp >= 540

    val overviewBlock: @Composable (Boolean) -> Unit = { wide ->
        SubscriptionOverviewCard(
            costs = costs,
            rows = rows,
            categories = expenseCategories,
            expanded = showCosts,
            wideHorizontal = wide,
            today = today,
            brandRegistry = model.brandRegistry,
            imageStore = model.customImageStore,
            onToggle = {
                feedback?.perform(feedbackView, FeedbackCue.Tick)
                showCosts = !showCosts
            }
        )
    }
    val alertsBlock: @Composable () -> Unit = {
        SubscriptionAlertsCard(
            dueRows = dueAlertRows,
            today = today,
            brandRegistry = model.brandRegistry,
            customImageStore = model.customImageStore,
            onSelect = { model.select(it) },
            onRenew = { model.clearError(); quickRenewId = it }
        )
    }
    val rhythmBlock: @Composable () -> Unit = {
        SubscriptionRhythmCard(
            rows = rows,
            today = today,
            brandRegistry = model.brandRegistry,
            customImageStore = model.customImageStore,
            onSelect = { model.select(it) }
        )
    }
    val noticeBlock: @Composable () -> Unit = {
        SubscriptionNotificationCard(requestNotification)
    }
    val filterHeaderBlock: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val filterScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .flHorizontalScrollEdgeEffect(filterScroll)
                    .horizontalScroll(filterScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SubscriptionFilterTab.entries.forEach { tab ->
                    val count = when (tab) {
                        SubscriptionFilterTab.ALL -> rows.size
                        SubscriptionFilterTab.DUE -> dueBadgeCount
                        SubscriptionFilterTab.ACTIVE -> rows.count { it.statusType.scheduled }
                        SubscriptionFilterTab.PAUSED -> rows.count { !it.statusType.scheduled }
                    }
                    SubscriptionFilterChip(
                        label = tab.label,
                        count = count.takeIf { rows.isNotEmpty() },
                        asTab = true,
                        selected = filterTab == tab,
                        onClick = {
                            feedback?.perform(feedbackView, FeedbackCue.Tick)
                            filterTab = tab
                        },
                        modifier = Modifier.testTag("subscription_filter_${tab.name}")
                    )
                }
            }
        }
    }
    val emptyBlock: @Composable () -> Unit = {
        FoldLedgerCard {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (rows.isEmpty()) "暂无订阅" else "这个筛选下还没有订阅",
                    fontWeight = FontWeight.SemiBold,
                    color = FoldLedgerColors.InkPrimary
                )
                if (rows.isNotEmpty() && filterTab != SubscriptionFilterTab.ALL) {
                    FoldLedgerTextAction("看全部", { filterTab = SubscriptionFilterTab.ALL })
                }
            }
        }
    }

    val leftListState = rememberLazyListState()
    val rightGridState = rememberLazyGridState()
    val singleGridState = rememberLazyGridState()
    val density = LocalDensity.current
    var topChromeDp by remember { mutableStateOf(0.dp) }
    var rightFilterDp by remember { mutableStateOf(0.dp) }

    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = FoldLedgerWorkspaceTokens.PageInset)
            .testTag("subscriptions_workspace")
    ) {
        val bottomOverlay = LocalFLBottomBarHeight.current
        val hasFloatingBottom = LocalFLHasBottomNavChrome.current
        val bottomEdgeOcclusion = flEffectiveBottomEdgeOcclusion(bottomOverlay, hasFloatingBottom)
        val topEdgeOcclusion = flEffectiveTopEdgeOcclusion(topChromeDp)
        val edgeFadeDistance = if (hasFloatingBottom) FLScrollEdgeTokens.Default.bottomNavFadeDistance else FLScrollEdgeTokens.Default.topChromeFadeDistance
        val pad = PaddingValues(top = topChromeDp, bottom = FoldLedgerWorkspaceTokens.VerticalInset * 2 + bottomOverlay)
        val spacing = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
        if (isDualPane) {
            FoldLedgerWorkArea(
                dual = true,
                modifier = Modifier.fillMaxSize(),
                split = 0.41f,
                foldStart = fold?.leftDp?.dp,
                foldEnd = fold?.leftDp?.let { (it + fold.hingeWidthDp).dp },
                leading = {
                    LazyColumn(
                        state = leftListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(
                                listState = leftListState,
                                sides = FLScrollEdgeSides.Vertical,
                                fadeDistance = edgeFadeDistance,
                                topOccludedPadding = topEdgeOcclusion,
                                bottomOccludedPadding = bottomEdgeOcclusion
                            ),
                        contentPadding = pad,
                        verticalArrangement = spacing
                    ) {
                        item("overview") { overviewBlock(false) }
                        item("rhythm") { rhythmBlock() }
                        if (!notificationAvailable) item("notice") { noticeBlock() }
                    }
                }
            ) {
                val rightTopDp = topChromeDp + rightFilterDp
                val rightPad = PaddingValues(top = rightTopDp, bottom = FoldLedgerWorkspaceTokens.VerticalInset * 2 + bottomOverlay)
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(180.dp),
                        state = rightGridState,
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(
                                gridState = rightGridState,
                                sides = FLScrollEdgeSides.Vertical,
                                fadeDistance = edgeFadeDistance,
                                topOccludedPadding = flEffectiveTopEdgeOcclusion(rightTopDp),
                                bottomOccludedPadding = bottomEdgeOcclusion
                            ),
                        contentPadding = rightPad,
                        horizontalArrangement = spacing,
                        verticalArrangement = spacing
                    ) {
                        if (filteredRows.isEmpty()) item("empty", span = { GridItemSpan(maxLineSpan) }) { emptyBlock() }
                        items(filteredRows, key = { it.id }, span = { row ->
                            GridItemSpan(if (cost(row.expectedMinor).length > 13) maxLineSpan else 1)
                        }) { row ->
                            SubscriptionGridCard(row, today, model.brandRegistry, model.customImageStore) { model.select(row.id) }
                        }
                    }
                    Box(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                        if (rightTopDp > 0.dp) {
                            FLTopChromeEdgeBackdrop(totalHeight = rightTopDp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = topChromeDp)
                                .onSizeChanged { size ->
                                    val heightDp = with(density) { size.height.toDp() }
                                    if (kotlin.math.abs(heightDp.value - rightFilterDp.value) > 0.5f) {
                                        rightFilterDp = heightDp
                                    }
                                }
                                .padding(bottom = 10.dp)
                        ) {
                            filterHeaderBlock()
                        }
                    }
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = (maxWidth.value / 168f).toInt().coerceIn(1, 3)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = singleGridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .flScrollEdgeEffect(
                            gridState = singleGridState,
                            sides = FLScrollEdgeSides.Vertical,
                            fadeDistance = edgeFadeDistance,
                            topOccludedPadding = topEdgeOcclusion,
                            bottomOccludedPadding = bottomEdgeOcclusion
                        ),
                    contentPadding = pad,
                    horizontalArrangement = spacing,
                    verticalArrangement = spacing
                ) {
                    item("overview", span = { GridItemSpan(maxLineSpan) }) { overviewBlock(isMediumWide) }
                    if (isMediumWide) item("rhythm", span = { GridItemSpan(maxLineSpan) }) { rhythmBlock() }
                    item("filters", span = { GridItemSpan(maxLineSpan) }) { filterHeaderBlock() }
                    if (filteredRows.isEmpty()) item("empty", span = { GridItemSpan(maxLineSpan) }) { emptyBlock() }
                    items(filteredRows, key = { it.id }, span = { row ->
                        GridItemSpan(if (cost(row.expectedMinor).length > 13) maxLineSpan else 1)
                    }) { row ->
                        SubscriptionGridCard(row, today, model.brandRegistry, model.customImageStore) { model.select(row.id) }
                    }
                    if (!isMediumWide) item("rhythm_tail", span = { GridItemSpan(maxLineSpan) }) { rhythmBlock() }
                    if (!notificationAvailable) item("notice", span = { GridItemSpan(maxLineSpan) }) { noticeBlock() }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            if (topChromeDp > 0.dp) {
                if (isDualPane) {
                    // 双栏下仅左栏需顶栏托底；右栏由内部连贯的 filterBackdrop 统一承托
                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(0.41f)) {
                            FLTopChromeEdgeBackdrop(totalHeight = topChromeDp)
                        }
                        Spacer(Modifier.weight(0.59f))
                    }
                } else {
                    FLTopChromeEdgeBackdrop(totalHeight = topChromeDp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val heightDp = with(density) { size.height.toDp() }
                        if (kotlin.math.abs(heightDp.value - topChromeDp.value) > 0.5f) {
                            topChromeDp = heightDp
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = clearance.startDp.dp,
                            end = (clearance.endDp + 1).dp,
                            top = (4 + clearance.topDp).dp,
                            bottom = 10.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onBack != null) com.foldledger.app.ui.runway.FeatureControl("返回", "back", onBack)
                    Column(Modifier.weight(1f)) {
                        Text("订阅", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.InkPrimary)
                        if (dueBadgeCount > 0) Text("$dueBadgeCount 项待续费", fontSize = 12.sp, color = FoldLedgerColors.InkMuted)
                    }
                    FoldLedgerPrimaryButton(
                        text = "新增订阅",
                        onClick = { model.new(expenseCategories.firstOrNull()?.id) },
                        modifier = Modifier
                            .testTag("subscription_add")
                    )
                }
                if (issue != null && editor == null && selected == null && quickRenewRow == null) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(issue.orEmpty(), Modifier.weight(1f), fontSize = 13.sp, color = FoldLedgerColors.DangerRed)
                        FoldLedgerTextAction("关闭", model::clearError)
                    }
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(editor) { draft, open ->
        androidx.compose.runtime.key(draft.sessionId) {
            SubscriptionEditorSheet(
                draft = draft,
                categories = expenseCategories,
                busy = busy,
                issue = issue,
                onDismiss = model::dismissEditor,
                open = open,
                onSave = { entity -> model.save(entity) },
                model = model,
                brandRegistry = model.brandRegistry,
                customImageStore = model.customImageStore,
                existingSubscriptions = rows,
                brandUsage = brandUsage,
                stashedDraft = stashedDraft,
                onStashDraft = model::stashDraft,
                onClearStashedDraft = model::clearStashedDraft,
                onSaveWithKeepImages = { entity, keep -> model.save(entity, keep) }
            )
        }
    }
    val events by model.history.collectAsStateWithLifecycle()
    FoldLedgerRetainedOverlay(quickRenewRow.takeIf { editor == null }) { renewRow, renewOpen ->
        SubscriptionRenewalSheet(
            row = renewRow,
            today = today,
            categories = expenseCategories,
            model = model,
            busy = busy,
            issue = issue,
            open = renewOpen
        ) {
            quickRenewId = null
            model.clearError()
        }
    }
    FoldLedgerRetainedOverlay(selected.takeIf { editor == null && quickRenewRow == null }) { detailRow, detailOpen ->
        SubscriptionDetail(
            row = detailRow,
            today = today,
            model = model,
            events = events.filter { it.subscriptionId == detailRow.id },
            categories = expenseCategories,
            open = detailOpen
        )
    }
}

@Composable
private fun SubscriptionNotificationCard(requestNotification: () -> Unit) {
    FoldLedgerCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "系统通知已关闭，仍可在这里查看到期提醒。",
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                color = FoldLedgerColors.InkSecondary
            )
            FoldLedgerTextAction("开启通知", requestNotification, Modifier.testTag("subscription_notification_permission"))
        }
    }
}

@Composable
internal fun SubscriptionHeading(label: String) {
    Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.InkPrimary)
}

internal fun cost(amount: Long) = MoneyFormatter.formatDisplay(amount)
