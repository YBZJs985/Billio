package com.foldledger.app.ui.designpreview.redesign
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalMonthPickerSelection
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.ledger.LocalEntryMetaPicker
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset

import com.foldledger.app.core.designsystem.GlassPalette
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.foldledger.app.ui.reimbursement.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.glassFinish
import com.foldledger.app.ui.components.GlassSurface
import com.foldledger.app.ui.components.MotionTravel
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldSettleOnChange
import com.foldledger.app.ui.components.foldTactilePress
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import com.foldledger.app.ui.components.FoldLedgerTextAction
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.statistics.legendShares
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.SplitAmountText
import com.foldledger.app.ui.designpreview.previewIcon

data class RedesignCategoryBreakdown(
    val name: String,
    val iconKey: String,
    val amountMinor: Long,
    val ratio: Float,
    val barColor: Color
)

internal object RedesignSampleAnalytics {
    val monthlyBreakdown: List<RedesignCategoryBreakdown> = listOf(
        RedesignCategoryBreakdown("居住", "home", 145000L, 0.338f, RedesignTokens.BreakdownColors[0]),
        RedesignCategoryBreakdown("餐饮", "dining", 118650L, 0.277f, RedesignTokens.BreakdownColors[1]),
        RedesignCategoryBreakdown("购物", "shopping", 78000L, 0.182f, RedesignTokens.BreakdownColors[2]),
        RedesignCategoryBreakdown("日用", "daily", 54000L, 0.126f, RedesignTokens.BreakdownColors[3]),
        RedesignCategoryBreakdown("娱乐", "entertainment", 33000L, 0.077f, RedesignTokens.BreakdownColors[4])
    )
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun RedesignLedgerSheet(
    dayGroups: List<PreviewDayGroup>,
    selectedTxId: Long?,
    compact: Boolean = false,
    onSelectTransaction: (PreviewTransaction) -> Unit = {},
    modifier: Modifier = Modifier,
    bottomOverlayPadding: Dp = 0.dp,
    header: (@Composable () -> Unit)? = null
) {
    val listState = LocalHomeScroll.current ?: rememberLazyListState()
    val month = LocalMonthPickerSelection.current?.selectedMonth
    val lastMonth = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(month?.displayCn) }
    LaunchedEffect(month) {
        if (lastMonth.value != month?.displayCn) {
            listState.scrollToItem(0)
            lastMonth.value = month?.displayCn
        }
    }
    val chat = LocalFlight.current?.chat
    val linked = chat?.filter != null
    val flash = chat?.flash ?: LocalBillFlash.current
    val assets = com.foldledger.app.ui.assets.LocalAssets.current
    val portfolio = assets?.data
    val editSaving = assets?.let { com.foldledger.app.ui.assets.rememberSavingEditor(it.repo, it.data) }
    val removeTransfer = assets?.let { com.foldledger.app.ui.assets.rememberTransferRemoval(it.data, it.repo, it.notice) }
    val editTransfer = if (assets != null && removeTransfer != null) com.foldledger.app.ui.assets.rememberTransferEditor(assets.data, assets.repo, assets.notice, removeTransfer) else null
    val moves = if (linked || portfolio == null) emptyList() else com.foldledger.app.ui.assets.LocalTransferRows.current
    val zone = java.time.ZoneId.systemDefault()
    val savings = if (linked || portfolio == null) emptyList() else com.foldledger.app.ui.assets.LocalSavingRows.current
    val days = remember(dayGroups, moves, savings, zone) { com.foldledger.app.ui.assets.timeline(dayGroups, moves, zone, savings) }
    val target=chat?.flash?.first
    val targetIndex=androidx.compose.runtime.remember(target,days,header!=null) {
        if(target==null) null else {
            var index=if(header==null) 0 else 1
            days.firstNotNullOfOrNull { group ->
                val row=group.rows.indexOfFirst { it.bill?.id==target }
                // Leave one row of space above the target for the sticky day header.
                if(row>=0) index+row else { index+=1+group.rows.size; null }
            }
        }
    }
    LaunchedEffect(linked, chat?.flash,targetIndex) {
        if(linked) listState.scrollToItem(0)
        else if(targetIndex!=null) listState.scrollToItem(targetIndex)
    }
    val reduce = LocalReduceMotion.current
    val hasFloatingBottomEdge = LocalFLHasBottomNavChrome.current && bottomOverlayPadding > 0.dp
    val bottomEdgeOcclusion = flEffectiveBottomEdgeOcclusion(bottomOverlayPadding, hasFloatingBottomChrome = hasFloatingBottomEdge)
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .flScrollEdgeEffect(
                listState = listState,
                sides = FLScrollEdgeSides.BottomOnly,
                fadeDistance = FLScrollEdgeTokens.Default.bottomNavFadeDistance,
                bottomOccludedPadding = bottomEdgeOcclusion
            )
            .foldSettleOnChange(month?.displayCn.orEmpty(), MotionTravel.Amount, horizontal = true)
            .testTag("redesign_ledger_list"),
        contentPadding = PaddingValues(
            bottom = RedesignSpacing.OuterVertical + bottomOverlayPadding
        )
    ) {
        if (header != null) item(key = "month-summary", contentType = "hero") {
            Column(Modifier.fillMaxWidth()) { header() }
        }
        if (days.isEmpty()) item("empty") {
            Box(Modifier.fillMaxWidth().padding(top = 16.dp).foldLedgerCard().padding(24.dp),
                contentAlignment = Alignment.Center) {
                Text("本月暂无账单", fontWeight = FontWeight.Medium, fontSize = 15.sp, color = RedesignTokens.InkSecondary)
            }
        }
        days.forEachIndexed { index, day ->
            val group = day.group
            val hdrKey = group.dateKey.ifEmpty { "${index}_${group.dateLabel}" }
            stickyHeader(key = "header_$hdrKey", contentType = "day") {
                RedesignDayGroupPill(
                    group = group,
                    compact = compact,
                    modifier = Modifier.background(RedesignTokens.CanvasBg).sectionRule(top = true, inset = 4.dp)
                )
            }
            itemsIndexed(day.rows, key = { _, item -> item.key },
                contentType = { _, item -> if (item.bill == null) "transfer" else "bill" }) { row, item ->
                val tx = item.bill
                if (tx == null) {
                    if (portfolio != null && item.saving != null && editSaving != null) com.foldledger.app.ui.assets.SavingRow(item.saving, portfolio, editSaving)
                    if (portfolio != null && item.transfer != null && removeTransfer != null) {
                        com.foldledger.app.ui.assets.TransferTimelineRow(item.transfer, portfolio, editTransfer, removeTransfer)
                    }
                    return@itemsIndexed
                }
                RedesignTransactionRow(
                    item = tx,
                    isSelected = linked || tx.id == selectedTxId,
                    compact = compact,
                    onClick = { onSelectTransaction(tx) },
                    // Keep placement animation on insert/delete. A month replacement must not draw
                    // the prior month's rows beneath the incoming text.
                    modifier = (if (reduce) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                        .background(RedesignTokens.CanvasBg)
                        .then(if (flash?.first == tx.id && !reduce) Modifier.billHighlight(flash.second) else Modifier)
                        .drawWithContent {
                            drawContent()
                            if (row != day.rows.lastIndex) {
                                val x = (FoldLedgerWorkspaceTokens.RowInset + FoldLedgerWorkspaceTokens.RowIcon + 9.dp).toPx()
                                val y = size.height - .5f
                                drawLine(RedesignTokens.InputBorderSubtle, Offset(x, y),
                                    Offset(size.width - FoldLedgerWorkspaceTokens.RowInset.toPx(), y), 1f)
                            }
                        }
                )
            }
        }
    }
}

@Composable
fun RedesignMonthlyBreakdownSection(
    monthlyExpenseMinor: Long = PreviewSampleData.MONTHLY_EXPENSE_MINOR,
    maxItems: Int = 5,
    compact: Boolean = false,
    items: List<RedesignCategoryBreakdown>? = null,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val activeItems = items ?: RedesignSampleAnalytics.monthlyBreakdown
    val shares = remember(activeItems) { legendShares(activeItems.map { it.amountMinor }) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "本月支出构成",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 12.sp else 13.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
        }

        if (activeItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (compact) 12.dp else 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "本月暂无支出构成",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontSize = 12.sp,
                        color = RedesignTokens.InkMuted
                    )
                )
            }
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 6.dp else 7.dp)
                .clip(RoundedCornerShape(999.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            activeItems.forEach { entry ->
                Box(
                    modifier = Modifier
                        .weight(entry.ratio.coerceAtLeast(0.001f))
                        .fillMaxHeight()
                        .background(entry.barColor)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 9.dp)) {
            activeItems.take(maxItems).forEachIndexed { index, entry ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryIconView(
                        iconKey = entry.iconKey,
                        slot = CategoryIconSlot.COMPACT_CONTEXT,
                        categoryLabel = entry.name
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = entry.name,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (compact) 12.sp else 13.sp,
                            color = RedesignTokens.InkPrimary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(min = 42.dp, max = 72.dp)
                    )
                    Text(
                        text = shares[index],
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = RedesignTokens.InkMuted,
                            fontFeatureSettings = "tnum"
                        ),
                        modifier = Modifier.width(40.dp)
                    )
                    if (!compact) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(RedesignTokens.SoftRecessedBg)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(entry.ratio.coerceIn(0.05f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(entry.barColor)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    Text(
                        text = "¥${PreviewSampleData.formatAmount(entry.amountMinor)}",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (compact) 12.sp else 13.sp,
                            color = RedesignTokens.InkPrimary,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun RedesignRightDetailPane(
    onCloseDetail: (() -> Unit)? = null,
    selectedTx: PreviewTransaction?,
    selectedDayLabel: String? = "12月3日 周四",
    monthlyExpenseMinor: Long = PreviewSampleData.MONTHLY_EXPENSE_MINOR,
    breakdownEntries: List<RedesignCategoryBreakdown>? = null,
    topCutoutClearance: LocalizedCutoutClearance = LocalizedCutoutClearance(),
    onEditClick: () -> Unit = {},
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current

    Column(
        modifier = modifier
            .fillMaxHeight()
            .foldLedgerCard()
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = 18.dp + topCutoutClearance.topDp.dp,
                bottom = 18.dp
            )
            .testTag("redesign_detail_pane"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶部固定：账单详情标题 + 局部开孔安全避让
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = topCutoutClearance.startDp.dp, end = topCutoutClearance.endDp.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "账单详情",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            if (onCloseDetail != null) com.foldledger.app.ui.components.FoldLedgerIconAction(
                previewIcon(PreviewIconKey.CLOSE), "关闭账单详情", onCloseDetail, circular = true)
        }

        val detailScroll = rememberSaveable(selectedTx?.id, saver = ScrollState.Saver) { ScrollState(0) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .foldSettleOnChange(selectedTx?.id ?: -1L, MotionTravel.Destination, horizontal = true)
                .verticalScroll(detailScroll),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {

            if (selectedTx != null) {
                val formattedDate = remember(selectedTx.occurredAtEpochMs, selectedDayLabel, selectedTx.timeText) {
                    val ms = selectedTx.occurredAtEpochMs
                    if (ms != null) {
                        java.time.Instant.ofEpochMilli(ms)
                            .atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm"))
                    } else {
                        "${selectedDayLabel.orEmpty()} · ${selectedTx.timeText}"
                    }
                }
                com.foldledger.app.ui.ledger.BillSummary(selectedTx, formattedDate)
                val expense = selectedTx.type == TransactionType.EXPENSE
                val purchase = expense && selectedTx.amountMinor > 0L
                if (purchase) ClaimBillSection(selectedTx.id)
                val schedAction = com.foldledger.app.ui.ledger.LocalBillScheduleAction.current
                com.foldledger.app.ui.ledger.BillActions(
                    refunds = com.foldledger.app.ui.ledger.LocalBillRefundAction.current
                        ?.takeIf { purchase || selectedTx.isRefundCredit }?.let { { it(selectedTx.id) } },
                    time = com.foldledger.app.ui.insights.LocalBillTimeAction.current
                        ?.takeIf { expense }?.let { { it(selectedTx.id) } },
                    subscribe = com.foldledger.app.ui.ledger.LocalBillSubscriptionAction.current
                        ?.takeIf { purchase }?.let { { it(selectedTx.id) } },
                    createItem = com.foldledger.app.ui.ledger.LocalBillLifecycleAction.current
                        ?.takeIf { purchase }?.let { { it(selectedTx.id) } },
                    schedule = schedAction?.takeIf { !selectedTx.isRefundCredit && selectedTx.amountMinor > 0L }
                        ?.let { { it(selectedTx) } }
                )
            } else {
                FoldLedgerEmptyGraphic(
                    iconKey = PreviewIconKey.LEDGER,
                    title = "点选账单查看详情",
                    tint = FoldLedgerTint.GOLD,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }

        }
        Box(Modifier.fillMaxWidth()) {
            if (selectedTx != null) com.foldledger.app.ui.ledger.BillPanelActions(onEditClick, onDeleteClick)
        }
    }
}

@Composable
fun RedesignEntryWorkbench(
    initialDraft: PreviewEntryDraft,
    isDualPaneEmbedded: Boolean,
    fillFullHeight: Boolean = true,
    expenseCategories: List<PreviewCategory> = PreviewSampleData.expenseCategories,
    incomeCategories: List<PreviewCategory> = PreviewSampleData.incomeCategories,
    noteSuggestionsOverride: List<String>? = null,
    topCutoutClearance: LocalizedCutoutClearance = LocalizedCutoutClearance(),
    onDraftChange: (PreviewEntryDraft) -> Unit = {},
    onCloseClick: () -> Unit = {},
    onDateTap: (PreviewEntryDraft) -> Unit = {},
    onNoteFieldClick: (PreviewEntryDraft) -> Unit = {},
    onConfirmClick: (PreviewEntryDraft) -> Unit = {},
    showTopCloseButton: Boolean = true,
    openIconPicker: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    var draft by remember(initialDraft) { mutableStateOf(initialDraft) }

    val feedback = LocalFeedbackController.current
    val feedbackView = LocalView.current
    val manageRefunds = com.foldledger.app.ui.ledger.LocalBillRefundAction.current

    fun updateDraft(next: PreviewEntryDraft) {
        draft = next
        onDraftChange(next)
    }

    val applyKey: (PreviewEntryDraft) -> Unit = { next ->
        if (next != draft) {
            updateDraft(next)
            feedback?.perform(feedbackView, FeedbackCue.Key)
        }
    }

    val safeExpenseCategories = expenseCategories.ifEmpty { PreviewSampleData.expenseCategories }
    val safeIncomeCategories = incomeCategories.ifEmpty { PreviewSampleData.incomeCategories }
    val categories = if (draft.type == TransactionType.EXPENSE) safeExpenseCategories else safeIncomeCategories
    val selectedCategory = categories.firstOrNull { it.id == draft.selectedPrimaryId } ?: categories.first()
    val selectedParentKey = selectedCategory.iconKeyOverride ?: selectedCategory.icon.name.lowercase()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (fillFullHeight) Modifier.fillMaxHeight() else Modifier.wrapContentHeight())
            .then(
                when {
                    isDualPaneEmbedded -> Modifier.clip(FoldLedgerWorkspaceTokens.FloatingShape)
                        .background(GlassPalette.panel)
                    else -> Modifier.background(GlassPalette.panel)
                }
            )
            // Hit-test the entire entry surface, leaving child gestures untouched.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .testTag("redesign_entry_workbench")
    ) {
        val scale = LocalDensity.current.fontScale
        // A wrapping sheet can have just as little usable height as an embedded pane.
        val compact = maxHeight < 650.dp || (maxHeight < 740.dp && scale >= 1.2f)
        val tightPane = compact && (maxHeight < 568.dp || (maxHeight < 680.dp && scale >= 1.2f))
        val availableAmountWidth = maxWidth.value - 104f
        val shortWindow = maxHeight < 475.dp || (maxHeight < 550.dp && scale > 1.2f)
        val keyHeight = when {
            shortWindow -> 35.dp
            tightPane && isDualPaneEmbedded -> 38.dp
            maxHeight >= 700.dp -> 48.dp
            else -> 43.dp
        }
        val editingId = draft.editingTransactionId
        val assets = com.foldledger.app.ui.assets.LocalAssets.current
        val showTransfer = editingId == null && assets != null && com.foldledger.app.ui.assets.LocalQuickTransfer.current
        val transferMode = showTransfer && draft.transfer
        val claimData = LocalClaims.current
        val entryEnabled = LocalClaimEntry.current
        val canClaim = showTransfer && entryEnabled == true && claimData.data.prefs.enabled && LocalClaimRepo.current != null
        val claimMode = canClaim && draft.claim && !transferMode && draft.type == TransactionType.EXPENSE
        LaunchedEffect(entryEnabled, canClaim, draft.claim) {
            if (draft.claim && (entryEnabled == false || !claimData.data.prefs.enabled || draft.transfer || draft.type != TransactionType.EXPENSE)) updateDraft(draft.copy(claim = false))
        }
        val switchClaim: (() -> Unit)? = if (!canClaim) null else ({
            val expense = draft.type == TransactionType.EXPENSE
            updateDraft(draft.copy(type = TransactionType.EXPENSE, transfer = false, claim = true,
                selectedPrimaryId = if (expense) draft.selectedPrimaryId else safeExpenseCategories.first().id,
                selectedSubCategory = draft.selectedSubCategory.takeIf { expense },
                selectedSubCategoryId = draft.selectedSubCategoryId.takeIf { expense },
                claimProject = draft.claimProject ?: claimData.pinned?.id))
        })
        val switchTransfer: (() -> Unit)? = if (!showTransfer) null else ({
            val funds = assets.data.accounts.map { it.account }.filter {
                it.accountGroup == com.foldledger.app.core.database.entity.AccountGroup.FUND
            }
            val from = draft.transferFrom ?: funds.firstOrNull { it.id == draft.assetId }?.id ?: funds.firstOrNull()?.id
            updateDraft(draft.copy(transfer = true, claim = false, transferFrom = from,
                transferTo = draft.transferTo ?: funds.firstOrNull { it.id != from }?.id))
        })
        val hasRefundAction = editingId != null && draft.type == TransactionType.EXPENSE && manageRefunds != null
        val refundAction: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (hasRefundAction) {
                    FoldLedgerTextAction("退款", { manageRefunds(editingId) })
                }
            }
        }
        val subcategories: @Composable () -> Unit = {
            key(selectedCategory.id) {
                RedesignSubCategoryStrip(
                    subCategories = selectedCategory.subCategories,
                    parentIconKey = selectedParentKey,
                    selectedSubCategory = draft.selectedSubCategory,
                    subCategoryIconKeys = selectedCategory.subCategoryIconKeys,
                    onToggleSubCategory = { sub ->
                        updateDraft(
                            draft.copy(
                                selectedSubCategory = sub,
                                selectedSubCategoryId = sub?.let { selectedCategory.subCategoryIds[it] }
                            )
                        )
                    },
                    parentName = selectedCategory.name
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillFullHeight) Modifier.fillMaxHeight() else Modifier.wrapContentHeight())
        ) {
            // 顶部导航与收支切换：使用 Box 绝对居中锁定「支出 / 收入」，切换类型或显隐右侧操作时零位移
            val onSwitchType: (TransactionType) -> Unit = { newType ->
                val nextList = if (newType == TransactionType.EXPENSE) {
                    safeExpenseCategories
                } else {
                    safeIncomeCategories
                }
                updateDraft(
                    draft.copy(
                        type = newType, transfer = false, claim = false,
                        selectedPrimaryId = nextList.first().id,
                        selectedSubCategory = null,
                        selectedSubCategoryId = null
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .padding(
                        start = 14.dp + topCutoutClearance.startDp.dp,
                        end = 14.dp + topCutoutClearance.endDp.dp,
                        top = (if (compact) 3.dp else 7.dp) + topCutoutClearance.topDp.dp,
                        bottom = if (compact) 1.dp else 3.dp
                    )
            ) {
                val navHitSize = 48.dp
                if (isDualPaneEmbedded) {
                    if (hasRefundAction) {
                        Box(Modifier.align(Alignment.CenterStart)) { refundAction() }
                    }
                    RedesignTypeSegmentedPill(
                        selectedType = draft.type,
                        onSelectType = onSwitchType,
                        transfer = transferMode, onTransfer = switchTransfer,
                        claim = claimMode, onClaim = switchClaim,
                        liquid = true,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    if (showTopCloseButton) {
                        RedesignCircleIconButton(
                            iconKey = PreviewIconKey.CLOSE,
                            contentDescription = "关闭记账",
                            onClick = onCloseClick,
                            visualSize = 32.dp,
                            hitSize = navHitSize,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                } else {
                    RedesignCircleIconButton(
                        iconKey = PreviewIconKey.CHEVRON_LEFT,
                        contentDescription = "返回",
                        onClick = onCloseClick,
                        visualSize = 32.dp,
                        hitSize = navHitSize,
                        modifier = Modifier.align(Alignment.CenterStart)
                    )
                    RedesignTypeSegmentedPill(
                        selectedType = draft.type,
                        onSelectType = onSwitchType,
                        transfer = transferMode, onTransfer = switchTransfer,
                        claim = claimMode, onClaim = switchClaim,
                        liquid = true,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    if (hasRefundAction) {
                        Box(Modifier.align(Alignment.CenterEnd)) { refundAction() }
                    }
                }
            }

            if (claimMode) {
                EntryClaim(draft, categories, selectedCategory, ::updateDraft,
                    Modifier.fillMaxWidth().weight(1f, fill = fillFullHeight))
            } else if (transferMode) {
                com.foldledger.app.ui.assets.QuickTransferAccounts(assets, draft, ::updateDraft,
                    Modifier.fillMaxWidth().weight(1f, fill = fillFullHeight), tightPane)
            } else {
            // The scroll viewport is exactly two measured rows. Round each row down in px
            // so a fractional density never leaks a sliver of the third row.
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = fillFullHeight)
                .padding(horizontal = 14.dp, vertical = if (tightPane) 3.dp else 6.dp),
                contentAlignment = Alignment.Center) {
                val gap = if (compact) 4.dp else 8.dp
                val density = LocalDensity.current
                val rowHeight = with(density) {
                    entryRowHeightPx(constraints.maxHeight, gap.roundToPx(),
                        (if (compact) 68.dp else 86.dp).roundToPx()).toDp()
                }
                val scroll = key(draft.type) { rememberScrollState() }
                Box(Modifier.fillMaxWidth().height(rowHeight * 2 + gap)
                    .flScrollEdgeEffect(scroll, sides = FLScrollEdgeSides.BottomOnly,
                        fadeDistance = 10.dp, enableBlur = false)
                    .verticalScroll(scroll).testTag("redesign_entry_category_scroll")) {
                    RedesignPrimaryCategoryGrid(
                        categories = categories,
                        selectedPrimaryId = selectedCategory.id,
                        columns = 5,
                        compact = compact,
                        rowHeight = rowHeight,
                        gap = gap,
                        onSelectCategory = { cat ->
                            updateDraft(
                                draft.copy(
                                    selectedPrimaryId = cat.id,
                                    selectedSubCategory = null,
                                    selectedSubCategoryId = null
                                )
                            )
                        }
                    )
                }
            }

            // Child choices never scroll through the category viewport.
            if (selectedCategory.subCategories.isNotEmpty()) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = if (tightPane) 1.dp else 4.dp)) { subcategories() }
            }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassPalette.panel)
                    .sectionRule(top = true, inset = 18.dp)
                    .then(if (!isDualPaneEmbedded) Modifier.navigationBarsPadding() else Modifier)
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = if (shortWindow || tightPane) 3.dp else if (compact) 7.dp else 10.dp,
                        bottom = if (shortWindow || tightPane) 8.dp else if (compact) 14.dp else 18.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(if (tightPane) 3.dp else if (compact) 5.dp else 8.dp)
            ) {
                    // 金额展示行（左侧当前分类上下文标签 + 右侧大金额及轻量表达式）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val contextChip = if (transferMode) "转账" else if (claimMode) "垫付金额" else if (draft.selectedSubCategory != null) {
                            "${selectedCategory.name} · ${draft.selectedSubCategory}"
                        } else {
                            selectedCategory.name
                        }
                        if (!transferMode) com.foldledger.app.ui.ledger.DraftBadge(draft, selectedCategory, ::updateDraft, openIconPicker)
                        RedesignEntryNote(contextChip, draft.noteText,
                            onNoteClick = { onNoteFieldClick(draft) },
                            modifier = Modifier.weight(1f).padding(end = 6.dp))

                        Column(horizontalAlignment = Alignment.End) {
                            val hint = draft.expressionHint
                            if (!hint.isNullOrBlank()) {
                                Text(
                                    text = if (draft.pendingOperandReset) hint else "$hint ${draft.amountDisplay}",
                                    style = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 10.5.sp,
                                        color = RedesignTokens.InkMuted,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    maxLines = 1
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val amountSize = minOf(
                                    if (compact) 34f else 40f,
                                    availableAmountWidth / ((draft.amountDisplay.length + 1) * 0.62f * scale)
                                ).coerceAtLeast(13f)
                                SplitAmountText(
                                    symbol = "¥",
                                    amountText = draft.amountDisplay,
                                    maxLines = 2,
                                    softWrap = true,
                                    modifier = Modifier.foldSettleOnChange(draft.amountDisplay, MotionTravel.Amount),
                                    intStyle = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = amountSize.sp,
                                        color = RedesignTokens.InkPrimary
                                    ),
                                    decStyle = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (amountSize * 0.66f).sp,
                                        color = RedesignTokens.InkPrimary
                                    ),
                                    symbolStyle = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 16.sp,
                                        color = RedesignTokens.InkSecondary
                                    )
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                val reduceMotion = LocalReduceMotion.current
                                val cursorAlphaState = if (reduceMotion) {
                                    null
                                } else {
                                    val pulse = rememberInfiniteTransition(label = "entry_cursor_pulse")
                                    pulse.animateFloat(
                                        initialValue = 1f,
                                        targetValue = 0.22f,
                                        animationSpec = infiniteRepeatable(
                                            animation = FoldLedgerMotion.settle(FoldLedgerMotion.BarsMs),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "entry_cursor_alpha"
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(22.dp)
                                        .graphicsLayer { alpha = cursorAlphaState?.value ?: 1f }
                                        .clip(FoldLedgerWorkspaceTokens.PillShape)
                                        .background(RedesignTokens.AccentYellow)
                                )
                            }
                        }
                    }

                    if (!transferMode) {
                    if (!claimMode) {
                    val noteContext = androidx.compose.ui.platform.LocalContext.current
                    val historicalNoteStats = LocalHistoricalNoteStats.current
                    val topCategoryRec = remember(draft.noteText, categories, historicalNoteStats, noteContext) {
                        if (draft.noteText.isBlank()) null
                        else com.foldledger.app.core.data.NoteCategoryRecommender.recommend(
                            context = noteContext,
                            noteText = draft.noteText,
                            categories = categories,
                            historicalStats = historicalNoteStats,
                            limit = 2
                        ).firstOrNull { rec ->
                            rec.primaryId != draft.selectedPrimaryId || rec.subCategoryName != draft.selectedSubCategory
                        }
                    }
                    if (topCategoryRec != null && !shortWindow) {
                        val recSource = remember(topCategoryRec.primaryId, topCategoryRec.subCategoryName) {
                            MutableInteractionSource()
                        }
                        Row(
                            modifier = Modifier
                                .clip(FoldLedgerWorkspaceTokens.PillShape)
                                .background(RedesignTokens.AccentYellowSoft)
                                .foldInteractionLayer(recSource)
                                .clickable(
                                    interactionSource = recSource,
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    updateDraft(
                                        draft.copy(
                                            selectedPrimaryId = topCategoryRec.primaryId,
                                            selectedSubCategory = topCategoryRec.subCategoryName,
                                            selectedSubCategoryId = topCategoryRec.subCategoryId
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("entry_note_recommended_category"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CategoryIconView(
                                iconKey = topCategoryRec.iconKey,
                                slot = CategoryIconSlot.COMPACT_CONTEXT,
                                categoryLabel = topCategoryRec.subCategoryName ?: topCategoryRec.primaryName,
                                iconSizeOverride = 16.dp
                            )
                            Text(
                                text = "推荐 ${topCategoryRec.displayLabel}",
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp,
                                    color = RedesignTokens.InkPrimary
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    // 推荐备注行紧贴金额与备注输入区，账本与账户切换行移至其下方紧临键盘
                    val resolvedFrequentNotes = remember(selectedCategory.id, draft.selectedSubCategory, noteSuggestionsOverride) {
                        val override = noteSuggestionsOverride?.filter { it.isNotBlank() }.orEmpty()
                        if (noteSuggestionsOverride != null) {
                            if (override.isNotEmpty()) override else selectedCategory.frequentNotes
                        } else {
                            PreviewSampleData.resolveFrequentNotes(selectedCategory, draft.selectedSubCategory)
                        }
                    }
                    key(selectedCategory.id, draft.selectedSubCategory) {
                        RedesignNoteChips(
                            noteText = draft.noteText,
                            frequentNotes = resolvedFrequentNotes,
                            onSelectChip = { chip -> updateDraft(draft.copy(noteText = chip)) }
                        )
                    }

                    }
                    val metaPicker = LocalEntryMetaPicker.current
                    if (metaPicker != null && (!shortWindow || isDualPaneEmbedded || claimMode)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EntryCompactMetaPill(
                                label = metaPicker.ledgerLabel ?: "账本",
                                icon = PreviewIconKey.BOOK,
                                tint = FoldLedgerTint.GOLD,
                                active = !metaPicker.ledgerLabel.isNullOrBlank(),
                                onClick = metaPicker.onPickLedger,
                                tag = "entry_ledger_pill"
                            )
                            EntryCompactMetaPill(
                                label = metaPicker.assetLabel ?: "账户",
                                icon = metaPicker.assetIcon ?: PreviewIconKey.WALLET,
                                tint = metaPicker.assetTint ?: FoldLedgerTint.BLUE,
                                active = !metaPicker.assetLabel.isNullOrBlank(),
                                onClick = metaPicker.onPickAsset,
                                tag = "entry_asset_pill"
                            )
                        }
                    }

                    }
                    val entryTimeHint = remember(draft.occurredAtEpochMs) {
                        draft.occurredAtEpochMs?.let { epoch ->
                            val zdt = java.time.Instant.ofEpochMilli(epoch)
                                .atZone(java.time.ZoneId.systemDefault())
                            "%02d:%02d".format(zdt.hour, zdt.minute)
                        }
                    }

                    RedesignNumericKeypad(
                        liquid = true,
                        dateLabel = draft.dateLabel,
                        timeLabel = entryTimeHint,
                        keyHeight = keyHeight,
                        rowSpacing = if (shortWindow || tightPane) 3.dp else if (compact) 5.dp else 6.dp,
                        onDigitTap = { digit ->
                            val baseInput = if (draft.pendingOperandReset) "0" else draft.amountDisplay
                            val next = applyKeypadInput(baseInput, digit)
                            applyKey(draft.copy(amountDisplay = next, pendingOperandReset = false))
                        },
                        onOperatorTap = { op ->
                            val hint = draft.expressionHint
                            if (draft.pendingOperandReset && !hint.isNullOrBlank()) {
                                val leftToken = hint.trim().substringBefore(' ')
                                applyKey(draft.copy(expressionHint = "$leftToken $op"))
                            } else {
                                val currentResolved = evaluateExpression(hint, draft.amountDisplay)
                                applyKey(
                                    draft.copy(
                                        amountDisplay = currentResolved,
                                        expressionHint = "$currentResolved $op",
                                        pendingOperandReset = true
                                    )
                                )
                            }
                        },
                        onBackspaceTap = {
                            if (draft.pendingOperandReset) {
                                applyKey(draft.copy(expressionHint = null, pendingOperandReset = false))
                            } else {
                                val dropped = draft.amountDisplay.dropLast(1)
                                applyKey(draft.copy(amountDisplay = dropped.ifEmpty { "0" }))
                            }
                        },
                        onDateTap = { onDateTap(draft) },
                        onConfirmTap = {
                            val resolved = if (draft.pendingOperandReset) {
                                normalizeAmountInput(draft.amountDisplay)
                            } else {
                                evaluateExpression(draft.expressionHint, draft.amountDisplay)
                            }
                            val finalDraft = draft.copy(
                                amountDisplay = resolved,
                                expressionHint = null,
                                pendingOperandReset = false
                            )
                            updateDraft(finalDraft)
                            onConfirmClick(finalDraft)
                        }
                    )
                }
        }
    }
}

internal fun applyKeypadInput(current: String, key: String): String {
    if (key == "." && current.contains('.')) return current
    if (current == "0") {
        return if (key == ".") "0." else key
    }
    val dotIdx = current.indexOf('.')
    if (dotIdx >= 0 && current.length - dotIdx > 2) return current
    val candidate = current + key
    if (candidate.substringBefore('.').length > 10) return current
    return candidate
}

internal fun normalizeAmountInput(raw: String): String {
    val trimmed = raw.trim().trimEnd('.')
    return if (trimmed.isEmpty()) "0" else trimmed
}

internal fun evaluateExpression(expressionHint: String?, currentRight: String): String {
    val cleanRight = normalizeAmountInput(currentRight)
    if (expressionHint.isNullOrBlank()) return cleanRight
    val parts = expressionHint.trim().split(' ')
    if (parts.size != 2) return "—"
    // Keep out-of-range values visible for correction. Only the final checked
    // conversion to integer cents is allowed to pass into the ledger.
    val left = normalizeAmountInput(parts[0]).toBigDecimalOrNull() ?: return "—"
    val right = cleanRight.toBigDecimalOrNull() ?: return "—"
    if (left.scale() !in 0..2 || right.scale() !in 0..2) return "—"
    val result = when (parts[1]) {
        "+" -> left + right
        "-" -> left - right
        else -> return "—"
    }
    return result.setScale(2).toPlainString()
}

internal val LocalBillFlash = androidx.compose.runtime.compositionLocalOf<Pair<Long, Long>?> { null }

@Composable
private fun EntryCompactMetaPill(
    label: String,
    icon: PreviewIconKey,
    tint: FoldLedgerTint,
    active: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val fonts = LocalPreviewFontSet.current
    val tintInk = tint.colors().second
    val src = remember(tag) { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .widthIn(max = 148.dp)
            .foldTactilePress(src)
            .clip(FoldLedgerWorkspaceTokens.ControlShape)
            .background(GlassPalette.chip)
            .foldInteractionLayer(src)
            .clickable(src, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = previewIcon(icon),
            contentDescription = null,
            tint = if (active) tintInk else RedesignTokens.InkMuted,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = label,
            fontFamily = fonts.sans,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) RedesignTokens.InkPrimary else RedesignTokens.InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = previewIcon(PreviewIconKey.CHEVRON_DOWN),
            contentDescription = null,
            tint = if (active) tintInk else RedesignTokens.InkMuted,
            modifier = Modifier.size(11.dp)
        )
    }
}

@Composable
private fun Modifier.billHighlight(event: Long): Modifier {
    val strength = remember(event) { androidx.compose.animation.core.Animatable(.16f) }
    LaunchedEffect(event) { strength.animateTo(0f, FoldLedgerMotion.depart(FoldLedgerMotion.InsertMs)) }
    return drawWithContent {
        drawContent()
        drawRect(RedesignTokens.AccentYellow.copy(alpha = strength.value))
    }
}
