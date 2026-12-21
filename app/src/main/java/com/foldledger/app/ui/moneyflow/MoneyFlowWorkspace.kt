package com.foldledger.app.ui.moneyflow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.moneyflow.MoneyFlowContactSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowDeleteImpact
import com.foldledger.app.core.data.moneyflow.MoneyFlowEngine
import com.foldledger.app.core.data.moneyflow.MoneyFlowFilter
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.moneyflow.MoneyFlowItemSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowOverviewSnapshot
import com.foldledger.app.core.data.moneyflow.MoneyFlowScope
import com.foldledger.app.core.data.moneyflow.MoneyFlowSort
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FLTopChromeEdgeBackdrop
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerWorkArea
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.insights.LocalInsightBackEnabled
import com.foldledger.app.ui.runway.FeatureControl
import java.time.LocalDate

private data class SettleSession(
    val contactId: Long,
    val direction: MoneyFlowItemKind,
    val eventType: SettlementEventType,
    val preselectedItemId: Long? = null,
    val editingSettlement: MoneyFlowSettlementEntity? = null
)

private data class ItemEditorSession(
    val editing: MoneyFlowItemSummary? = null,
    val initialKind: MoneyFlowItemKind = MoneyFlowItemKind.LENT_OUT,
    val initialContactId: Long? = null
)

private data class ProjectEditorSession(
    val contactId: Long,
    val contactName: String,
    val editing: MoneyFlowProjectEntity? = null
)

private sealed interface DeleteDialogTarget {
    data class Contact(val contactId: Long, val impact: MoneyFlowDeleteImpact) : DeleteDialogTarget
    data class Item(val itemId: Long, val impact: MoneyFlowDeleteImpact) : DeleteDialogTarget
    data class Settlement(val settlement: MoneyFlowSettlementEntity, val impact: MoneyFlowDeleteImpact) : DeleteDialogTarget
}

/**
 * 「款项往来」全形态自适应工作区：
 * - P0 外屏竖屏 (`COMPACT_PORTRAIT`)：紧凑单栏目录 → 详情下钻；
 * - P1 内屏横屏 (`EXPANDED_DUAL_PANE`)：左侧头寸总览与人物目录 + 右侧独立实时详情双栏联动（避让物理铰链折痕）；
 * - P2 内屏竖屏 (`MEDIUM_PORTRAIT`)：限制舒适阅读宽（680dp）并重组为双列人物卡网格。
 */
@Composable
internal fun MoneyFlowWorkspace(
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    viewModel: MoneyFlowViewModel,
    imageStore: MoneyFlowImageStore?,
    incomeCategories: List<CategoryEntity>,
    assets: List<AssetAccountEntity>,
    books: List<LedgerBookEntity>,
    notificationAvailable: Boolean,
    onEnableNotifications: () -> Unit,
    onExportCsv: () -> Unit,
    onBack: (() -> Unit)?
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val scope by viewModel.scope.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedContactId by viewModel.selectedContactId.collectAsStateWithLifecycle()

    val effectiveSnapshot = snapshot ?: MoneyFlowOverviewSnapshot(
        today = LocalDate.now(),
        contacts = emptyList(),
        allItems = emptyList(),
        recentTitleSuggestions = com.foldledger.app.core.data.moneyflow.MoneyFlowTitlePresets.receivableDefaults,
        totalLentOutRemainingMinor = 0L,
        totalBorrowedInRemainingMinor = 0L,
        totalReceivableRemainingMinor = 0L,
        activeContactCount = 0,
        lentOutPeopleCount = 0,
        borrowedInPeopleCount = 0,
        receivablePayerCount = 0,
        openItemCount = 0,
        overdueItemCount = 0,
        dueSoonItemCount = 0,
        settledContactCount = 0
    )

    val filteredContacts = remember(effectiveSnapshot.contacts, scope, filter, searchQuery, sort) {
        MoneyFlowEngine.filterAndSortContacts(effectiveSnapshot.contacts, scope, filter, searchQuery, sort)
    }

    val isDual = spec.isDualPane
    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT

    // P1 双栏下自动高亮首个联系人，避免右侧空白
    LaunchedEffect(isDual, filteredContacts, selectedContactId) {
        if (isDual && selectedContactId == null && filteredContacts.isNotEmpty()) {
            viewModel.selectContact(filteredContacts.first().contact.id)
        }
    }

    val selectedContact = remember(effectiveSnapshot.contacts, selectedContactId) {
        selectedContactId?.let { id -> effectiveSnapshot.contacts.firstOrNull { it.contact.id == id } }
    }

    var detailTab by rememberSaveable { mutableStateOf(DetailViewTab.ITEMS) }
    var contactEditorOpen by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<MoneyFlowContactEntity?>(null) }
    var itemSession by remember { mutableStateOf<ItemEditorSession?>(null) }
    var settleSession by remember { mutableStateOf<SettleSession?>(null) }
    var projectSession by remember { mutableStateOf<ProjectEditorSession?>(null) }
    var adjustReceivableTarget by remember { mutableStateOf<MoneyFlowItemSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<DeleteDialogTarget?>(null) }
    var previewVoucherId by remember { mutableStateOf<String?>(null) }

    val showingSingleDetail = !isDual && selectedContact != null
    val backEnabled = LocalInsightBackEnabled.current && (showingSingleDetail || onBack != null)
    BackHandler(enabled = backEnabled) {
        if (showingSingleDetail) {
            viewModel.selectContact(null)
        } else {
            onBack?.invoke()
        }
    }

    val openQuickSettleForContact: (MoneyFlowContactSummary) -> Unit = { c ->
        val defaultDir = when {
            c.lentOutRemainingMinor > 0L -> MoneyFlowItemKind.LENT_OUT
            c.receivableRemainingMinor > 0L -> MoneyFlowItemKind.RECEIVABLE
            else -> MoneyFlowItemKind.BORROWED_IN
        }
        val defaultEvent = if (defaultDir == MoneyFlowItemKind.RECEIVABLE) SettlementEventType.RECEIPT else SettlementEventType.REPAYMENT
        settleSession = SettleSession(contactId = c.contact.id, direction = defaultDir, eventType = defaultEvent)
    }

    val buildDetailCallbacks: (MoneyFlowContactSummary) -> ContactDetailCallbacks = { c ->
        ContactDetailCallbacks(
            onEditContact = {
                editingContact = c.contact
                contactEditorOpen = true
            },
            onDeleteContact = {
                viewModel.loadContactDeleteImpact(c.contact.id) { impact ->
                    deleteTarget = DeleteDialogTarget.Contact(c.contact.id, impact)
                }
            },
            onAddPersonalItem = {
                itemSession = ItemEditorSession(
                    initialKind = MoneyFlowItemKind.LENT_OUT,
                    initialContactId = c.contact.id
                )
            },
            onAddReceivableItem = {
                itemSession = ItemEditorSession(
                    initialKind = MoneyFlowItemKind.RECEIVABLE,
                    initialContactId = c.contact.id
                )
            },
            onAddProject = {
                projectSession = ProjectEditorSession(c.contact.id, c.contact.name, null)
            },
            onEditProject = { pid ->
                val proj = c.projects.firstOrNull { it.id == pid }
                if (proj != null) {
                    projectSession = ProjectEditorSession(c.contact.id, c.contact.name, proj)
                }
            },
            onSettleDirection = { dir, preItemId ->
                val ev = if (dir == MoneyFlowItemKind.RECEIVABLE) SettlementEventType.RECEIPT else SettlementEventType.REPAYMENT
                settleSession = SettleSession(c.contact.id, dir, ev, preselectedItemId = preItemId)
            },
            onWaiveItem = { itemSummary ->
                val dir = itemSummary.item.kindType
                val ev = if (dir == MoneyFlowItemKind.RECEIVABLE) SettlementEventType.WRITE_OFF else SettlementEventType.WAIVER
                settleSession = SettleSession(c.contact.id, dir, ev, preselectedItemId = itemSummary.item.id)
            },
            onEditItem = { itemSummary ->
                itemSession = ItemEditorSession(
                    editing = itemSummary,
                    initialKind = itemSummary.item.kindType,
                    initialContactId = c.contact.id
                )
            },
            onAdjustReceivable = { itemSummary ->
                adjustReceivableTarget = itemSummary
            },
            onDeleteItem = { itemSummary ->
                viewModel.loadItemDeleteImpact(itemSummary.item.id) { impact ->
                    deleteTarget = DeleteDialogTarget.Item(itemSummary.item.id, impact)
                }
            },
            onEditSettlement = { s ->
                settleSession = SettleSession(
                    contactId = c.contact.id,
                    direction = s.directionType,
                    eventType = s.eventKind,
                    editingSettlement = s
                )
            },
            onDeleteSettlement = { s ->
                val impact = MoneyFlowDeleteImpact(
                    targetLabel = "${c.contact.name} · ${s.eventKind.label}",
                    itemCount = 0,
                    settlementCount = 1,
                    linkedIncomeBillCount = if (s.linkedTransactionId != null) 1 else 0,
                    linkedIncomeTotalMinor = if (s.linkedTransactionId != null) s.amountMinor else 0L
                )
                deleteTarget = DeleteDialogTarget.Settlement(s, impact)
            },
            onPreviewVoucher = { id -> previewVoucherId = id }
        )
    }

    val separating = (spec.posture as? FoldingPosture.BookHalfOpened)?.takeIf { it.isSeparating }
    val bottom = LocalFLBottomBarHeight.current
    val hasBar = LocalFLHasBottomNavChrome.current
    val occlusion = flEffectiveBottomEdgeOcclusion(bottom, hasBar)
    val density = LocalDensity.current
    var topDp by rememberSaveable(spec.windowWidthDp, density.fontScale) {
        mutableStateOf(52f + RedesignSpacing.SectionGap.value + clearance.topDp)
    }
    val top = topDp.dp
    val listPadding = PaddingValues(top = top, bottom = bottom + RedesignSpacing.OuterVertical + 24.dp)
    val fade = if (hasBar) FLScrollEdgeTokens.Default.bottomNavFadeDistance else FLScrollEdgeTokens.Default.modalFadeDistance
    val spacing = Arrangement.spacedBy(RedesignSpacing.SectionGap)
    val leftScroll = rememberLazyListState()
    val rightScroll = rememberLazyListState()
    val singleScroll = rememberLazyListState()

    val hasActiveReminders = remember(effectiveSnapshot.allItems) {
        effectiveSnapshot.allItems.any { !it.status.isClosed && it.item.reminderEnabled && it.item.dueDay != null }
    }

    val directoryItems: LazyListScope.() -> Unit = {
        item(key = "hero_stage") {
            MoneyFlowHeroStage(
                snapshot = effectiveSnapshot,
                scope = scope,
                onScopeSelect = viewModel::selectScope,
                onFilterOverdue = { viewModel.selectFilter(MoneyFlowFilter.OVERDUE) }
            )
        }
        if (hasActiveReminders && !notificationAvailable) {
            item(key = "notif_banner") {
                FoldLedgerCard(surfaceColor = Colors.MoneyFlowReceivableSoft) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("已开启到期提醒，但通知权限未授权", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkPrimary)
                            Text("开启通知后可在约定归还日前自动提醒", fontSize = 11.5.sp, color = Colors.InkSecondary)
                        }
                        CompactPrimaryPill(text = "去开启", onClick = onEnableNotifications)
                    }
                }
            }
        }
        item(key = "search_and_filters") {
            MoneyFlowSearchFilterBar(
                query = searchQuery,
                onQueryChange = viewModel::updateSearchQuery,
                scope = scope,
                filter = filter,
                onFilterSelect = viewModel::selectFilter,
                sort = sort,
                onSortSelect = viewModel::selectSort
            )
        }
        if (filteredContacts.isEmpty()) {
            item(key = "contacts_empty") {
                if (effectiveSnapshot.isEmpty) {
                    FoldLedgerCard(modifier = Modifier.testTag("money_flow_empty_state")) {
                        FoldLedgerEmptyGraphic(
                            iconKey = PreviewIconKey.WALLET,
                            title = "记录你的第一笔款项往来\n个人借还、垫付与商业待收独立核算",
                            tint = FoldLedgerTint.BLUE
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FoldLedgerPrimaryButton(
                                text = "记一笔借还",
                                onClick = { itemSession = ItemEditorSession(initialKind = MoneyFlowItemKind.LENT_OUT) },
                                modifier = Modifier.weight(1f).testTag("empty_add_loan_btn")
                            )
                            FoldLedgerSecondaryButton(
                                text = "记待收项目款",
                                onClick = { itemSession = ItemEditorSession(initialKind = MoneyFlowItemKind.RECEIVABLE) },
                                modifier = Modifier.weight(1f).testTag("empty_add_rec_btn")
                            )
                        }
                    }
                } else {
                    FoldLedgerCard {
                        FoldLedgerEmptyGraphic(
                            iconKey = PreviewIconKey.SEARCH,
                            title = "没有符合筛选条件的往来对象\n试试切换筛选项或清除搜索词",
                            tint = FoldLedgerTint.SLATE
                        )
                        FoldLedgerSecondaryButton(
                            text = "显示全部往来",
                            onClick = {
                                viewModel.updateSearchQuery("")
                                viewModel.selectScope(MoneyFlowScope.ALL)
                                viewModel.selectFilter(MoneyFlowFilter.ALL)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        } else if (isMediumPortrait && !isDual) {
            // P2 内屏竖屏：重组为双列人物卡网格，拒绝等比放大外屏单栏
            val rows = filteredContacts.chunked(2)
            rows.forEachIndexed { rIdx, pair ->
                item(key = "contact_grid_row_${pair.first().contact.id}_$rIdx") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Workspace.CardGap)
                    ) {
                        pair.forEach { summary ->
                            MoneyFlowContactCard(
                                summary = summary,
                                selected = summary.contact.id == selectedContactId,
                                today = effectiveSnapshot.today,
                                imageStore = imageStore,
                                onClick = { viewModel.selectContact(summary.contact.id) },
                                onQuickSettle = { openQuickSettleForContact(summary) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            filteredContacts.forEach { summary ->
                item(key = "contact_row_${summary.contact.id}") {
                    MoneyFlowContactCard(
                        summary = summary,
                        selected = isDual && summary.contact.id == selectedContactId,
                        today = effectiveSnapshot.today,
                        imageStore = imageStore,
                        onClick = { viewModel.selectContact(summary.contact.id) },
                        onQuickSettle = { openQuickSettleForContact(summary) }
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Colors.CanvasBg)
            .padding(horizontal = RedesignSpacing.OuterHorizontal)
            .testTag("money_flow_workspace"),
        contentAlignment = Alignment.TopCenter
    ) {
        val workspaceModifier = if (isMediumPortrait) {
            Modifier.widthIn(max = (spec.contentMaxWidthDp ?: 680).dp).fillMaxSize()
        } else {
            Modifier.fillMaxSize()
        }

        Box(workspaceModifier) {
            FoldLedgerWorkArea(
                dual = isDual,
                modifier = Modifier.fillMaxSize(),
                split = 0.45f,
                foldStart = separating?.leftDp?.dp,
                foldEnd = separating?.leftDp?.let { (it + separating.hingeWidthDp).dp },
                minGap = separating?.hingeWidthDp?.dp ?: 0.dp,
                leading = {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(
                                listState = leftScroll,
                                sides = FLScrollEdgeSides.Vertical,
                                topOccludedPadding = flEffectiveTopEdgeOcclusion(top),
                                fadeDistance = fade,
                                bottomOccludedPadding = occlusion
                            )
                            .testTag("money_flow_left_list"),
                        state = leftScroll,
                        contentPadding = listPadding,
                        verticalArrangement = spacing,
                        content = directoryItems
                    )
                },
                trailing = {
                    if (isDual) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = rightScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    topOccludedPadding = flEffectiveTopEdgeOcclusion(top),
                                    fadeDistance = fade,
                                    bottomOccludedPadding = occlusion
                                )
                                .testTag("money_flow_right_detail"),
                            state = rightScroll,
                            contentPadding = listPadding,
                            verticalArrangement = spacing
                        ) {
                            val active = selectedContact
                            if (active != null) {
                                moneyFlowContactDetailItems(
                                    summary = active,
                                    activeTab = detailTab,
                                    onSelectTab = { detailTab = it },
                                    imageStore = imageStore,
                                    callbacks = buildDetailCallbacks(active)
                                )
                            } else {
                                item(key = "dual_empty_detail") {
                                    FoldLedgerCard {
                                        FoldLedgerEmptyGraphic(
                                            iconKey = PreviewIconKey.SPARKLE,
                                            title = "在左侧选择往来人物或甲方\n右侧将同步展开分方向余额、项目待收与完整时间轴",
                                            tint = FoldLedgerTint.BLUE
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = singleScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    topOccludedPadding = flEffectiveTopEdgeOcclusion(top),
                                    fadeDistance = fade,
                                    bottomOccludedPadding = occlusion
                                )
                                .testTag(if (showingSingleDetail) "money_flow_single_detail" else "money_flow_single_list"),
                            state = singleScroll,
                            contentPadding = listPadding,
                            verticalArrangement = spacing
                        ) {
                            val active = selectedContact
                            if (active != null) {
                                moneyFlowContactDetailItems(
                                    summary = active,
                                    activeTab = detailTab,
                                    onSelectTab = { detailTab = it },
                                    imageStore = imageStore,
                                    callbacks = buildDetailCallbacks(active)
                                )
                            } else {
                                directoryItems()
                            }
                        }
                    }
                }
            )

            FLTopChromeEdgeBackdrop(top)

            // 顶部自适应工具栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { topDp = with(density) { it.height.toDp().value } }
                    .padding(
                        start = clearance.startDp.dp,
                        end = clearance.endDp.dp,
                        top = clearance.topDp.dp,
                        bottom = RedesignSpacing.SectionGap
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showingSingleDetail) {
                    FeatureControl("返回往来列表", "back", { viewModel.selectContact(null) }, floating = true)
                } else if (onBack != null) {
                    FeatureControl("返回", "back", onBack, floating = true)
                }
                Text(
                    text = if (showingSingleDetail) selectedContact?.contact?.name ?: "往来详情" else "款项往来",
                    modifier = Modifier.weight(1f),
                    color = Colors.InkPrimary,
                    fontSize = if (showingSingleDetail || onBack != null) 21.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!showingSingleDetail) {
                    if (effectiveSnapshot.allItems.isNotEmpty()) {
                        CompactOutlineAction(text = "导出", onClick = onExportCsv)
                    }
                    CompactOutlineAction(
                        text = "+ 人物",
                        onClick = {
                            editingContact = null
                            contactEditorOpen = true
                        }
                    )
                }
                CompactPrimaryPill(
                    text = "+ 记一笔",
                    onClick = {
                        val defaultKind = if (scope == MoneyFlowScope.COMMERCIAL) MoneyFlowItemKind.RECEIVABLE else MoneyFlowItemKind.LENT_OUT
                        itemSession = ItemEditorSession(
                            initialKind = defaultKind,
                            initialContactId = selectedContact?.contact?.id
                        )
                    },
                    testTag = "money_flow_add_btn"
                )
            }
        }
    }

    // --- 全部自适应弹层与对话框 ---

    if (contactEditorOpen) {
        MoneyFlowContactEditorSheet(
            open = true,
            editing = editingContact,
            initialKind = if (scope == MoneyFlowScope.COMMERCIAL) MoneyFlowContactKind.CLIENT else MoneyFlowContactKind.PERSON,
            imageStore = imageStore,
            onDismiss = { contactEditorOpen = false; editingContact = null },
            onSave = { name, nickname, kind, token, imgId, note ->
                viewModel.saveContact(editingContact?.id, name, nickname, kind, token, imgId, note) { savedId ->
                    contactEditorOpen = false
                    editingContact = null
                    viewModel.selectContact(savedId)
                }
            }
        )
    }

    projectSession?.let { ps ->
        MoneyFlowProjectEditorSheet(
            open = true,
            contactName = ps.contactName,
            editing = ps.editing,
            onDismiss = { projectSession = null },
            onSave = { name, note ->
                viewModel.saveProject(ps.contactId, ps.editing?.id, name, note) {
                    projectSession = null
                }
            }
        )
    }

    itemSession?.let { session ->
        MoneyFlowItemEditorSheet(
            open = true,
            editing = session.editing,
            initialKind = session.initialKind,
            initialContactId = session.initialContactId,
            contacts = effectiveSnapshot.contacts,
            recentTitles = effectiveSnapshot.recentTitleSuggestions,
            incomeCategories = incomeCategories,
            assets = assets,
            books = books,
            imageStore = imageStore,
            onCreateInlineContact = { name, kind, onCreated ->
                viewModel.saveContact(null, name, "", kind, if (kind == MoneyFlowContactKind.CLIENT) "blue" else "green", "", "", onCreated)
            },
            onCreateInlineProject = { cid, name, onCreated ->
                viewModel.saveProject(cid, null, name, "", onCreated)
            },
            onDismiss = { itemSession = null },
            onSave = { contactId, kind, subType, amountMinor, occurredAtMs, projectId, title, dueDay, reminderEnabled, reminderDays, reminderMinute, autoIncome, incPrimary, incSub, assetId, ledgerId, note, voucherId, reqKey ->
                viewModel.saveItem(
                    editingItemId = session.editing?.item?.id,
                    contactId = contactId,
                    kind = kind,
                    subType = subType,
                    amountMinor = amountMinor,
                    occurredAtEpochMs = occurredAtMs,
                    projectId = projectId,
                    title = title,
                    dueDay = dueDay,
                    reminderEnabled = reminderEnabled,
                    reminderDays = reminderDays,
                    reminderMinute = reminderMinute,
                    autoRecordIncome = autoIncome,
                    incomePrimaryCategoryId = incPrimary,
                    incomeSubCategoryId = incSub,
                    defaultAssetId = assetId,
                    defaultLedgerId = ledgerId,
                    note = note,
                    voucherImageId = voucherId,
                    requestKey = reqKey,
                    onSaved = { itemSession = null }
                )
            }
        )
    }

    settleSession?.let { ss ->
        val contact = effectiveSnapshot.contacts.firstOrNull { it.contact.id == ss.contactId }
        if (contact != null) {
            MoneyFlowSettleSheet(
                open = true,
                contactSummary = contact,
                direction = ss.direction,
                initialEventType = ss.eventType,
                preselectedItemId = ss.preselectedItemId,
                editingSettlement = ss.editingSettlement,
                incomeCategories = incomeCategories,
                assets = assets,
                books = books,
                imageStore = imageStore,
                onDismiss = { settleSession = null },
                onSave = { eventType, amountMinor, occurredAtMs, customAllocations, recordAsIncome, incPrimary, incSub, assetId, ledgerId, note, voucherId, reqKey ->
                    viewModel.saveSettlement(
                        editingSettlementId = ss.editingSettlement?.id,
                        contactId = ss.contactId,
                        direction = ss.direction,
                        eventType = eventType,
                        amountMinor = amountMinor,
                        occurredAtEpochMs = occurredAtMs,
                        customAllocations = customAllocations,
                        recordAsIncome = recordAsIncome,
                        incomePrimaryCategoryId = incPrimary,
                        incomeSubCategoryId = incSub,
                        assetId = assetId,
                        ledgerId = ledgerId,
                        note = note,
                        voucherImageId = voucherId,
                        requestKey = reqKey,
                        onSaved = { settleSession = null }
                    )
                }
            )
        }
    }

    adjustReceivableTarget?.let { target ->
        MoneyFlowReceivableAdjustSheet(
            open = true,
            summary = target,
            onDismiss = { adjustReceivableTarget = null },
            onAdjustAmount = { newPrincipal, auditNote ->
                val item = target.item
                viewModel.saveItem(
                    editingItemId = item.id,
                    contactId = item.contactId,
                    kind = item.kindType,
                    subType = item.subType,
                    amountMinor = newPrincipal,
                    occurredAtEpochMs = item.occurredAtEpochMs,
                    projectId = item.projectId,
                    title = item.title,
                    dueDay = item.dueDay,
                    reminderEnabled = item.reminderEnabled,
                    reminderDays = item.reminderDays,
                    reminderMinute = item.reminderMinute,
                    autoRecordIncome = item.autoRecordIncome,
                    incomePrimaryCategoryId = item.incomePrimaryCategoryId,
                    incomeSubCategoryId = item.incomeSubCategoryId,
                    defaultAssetId = item.defaultAssetId,
                    defaultLedgerId = item.defaultLedgerId,
                    note = auditNote,
                    voucherImageId = item.voucherImageId,
                    requestKey = null,
                    onSaved = { adjustReceivableTarget = null }
                )
            },
            onToggleCancelled = { cancelled, reason ->
                viewModel.setItemCancelled(target.item.id, cancelled, reason)
                adjustReceivableTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        val (title, impact) = when (target) {
            is DeleteDialogTarget.Contact -> "删除往来对象及历史？" to target.impact
            is DeleteDialogTarget.Item -> "删除该笔款项记录？" to target.impact
            is DeleteDialogTarget.Settlement -> "删除该笔归还 / 收款记录？" to target.impact
        }
        MoneyFlowDeleteImpactDialog(
            impact = impact,
            title = title,
            onDismiss = { deleteTarget = null },
            onConfirm = { syncBills ->
                when (target) {
                    is DeleteDialogTarget.Contact -> viewModel.deleteContact(target.contactId, syncBills)
                    is DeleteDialogTarget.Item -> viewModel.deleteItem(target.itemId, syncBills)
                    is DeleteDialogTarget.Settlement -> viewModel.deleteSettlement(target.settlement.id, syncBills)
                }
                deleteTarget = null
            }
        )
    }

    MoneyFlowVoucherPreviewDialog(
        imageId = previewVoucherId,
        imageStore = imageStore,
        onDismiss = { previewVoucherId = null }
    )
}

@Composable
private fun MoneyFlowSearchFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    scope: MoneyFlowScope,
    filter: MoneyFlowFilter,
    onFilterSelect: (MoneyFlowFilter) -> Unit,
    sort: MoneyFlowSort,
    onSortSelect: (MoneyFlowSort) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 紧凑搜索框 + 排序切换胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(Workspace.SearchBarShape)
                    .background(Colors.SheetSurface)
                    .border(BorderStroke(Workspace.DividerThickness, Colors.WarmLine), Workspace.SearchBarShape)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.SEARCH),
                    contentDescription = null,
                    tint = Colors.InkMuted,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "搜索人物、甲方、项目或备注",
                            fontSize = 13.sp,
                            color = Colors.InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.5.sp, color = Colors.InkPrimary),
                        cursorBrush = SolidColor(Colors.InkPrimary),
                        modifier = Modifier.fillMaxWidth().testTag("money_flow_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    val clearSource = remember { MutableInteractionSource() }
                    Text(
                        text = "清除",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Colors.InkSecondary,
                        modifier = Modifier.clickable(clearSource, null) { onQueryChange("") }
                    )
                }
            }

            // 排序一键循环切换
            val nextSort = MoneyFlowSort.entries[(sort.ordinal + 1) % MoneyFlowSort.entries.size]
            val sortSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable(sortSource, null, role = Role.Button) { onSortSelect(nextSort) }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("money_flow_sort_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sort.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Colors.InkSecondary
                )
            }
        }

        // 横向极简筛选文字条（减少多余圆角容器）
        val visibleFilters = remember(scope) {
            when (scope) {
                MoneyFlowScope.ALL -> MoneyFlowFilter.entries
                MoneyFlowScope.PERSONAL -> listOf(MoneyFlowFilter.ALL, MoneyFlowFilter.LENT_OUT, MoneyFlowFilter.BORROWED_IN, MoneyFlowFilter.OVERDUE, MoneyFlowFilter.SETTLED)
                MoneyFlowScope.COMMERCIAL -> listOf(MoneyFlowFilter.ALL, MoneyFlowFilter.RECEIVABLE, MoneyFlowFilter.OVERDUE, MoneyFlowFilter.SETTLED)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            visibleFilters.forEach { option ->
                val selected = filter == option
                val filterSource = remember(option) { MutableInteractionSource() }
                Text(
                    text = option.label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Colors.InkPrimary else Colors.InkMuted,
                    modifier = Modifier
                        .clickable(filterSource, null, role = Role.RadioButton) { onFilterSelect(option) }
                        .padding(vertical = 4.dp)
                        .testTag("filter_${option.name.lowercase()}")
                )
            }
        }
    }
}
