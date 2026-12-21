package com.foldledger.app.ui.books

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.ledgerbook.LedgerBookOverview
import com.foldledger.app.core.data.ledgerbook.LedgerBookPresets
import com.foldledger.app.core.data.ledgerbook.LedgerBookRepository
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.BillioFormFieldRow
import com.foldledger.app.ui.components.BillioOptionRow
import com.foldledger.app.ui.components.BillioSectionLabel
import com.foldledger.app.ui.components.BillioStickyFooter
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.SettingsCard
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldChoiceSurface
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.components.tintFromToken
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.ledger.CategoryIconPickerOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val BOOK_COLORS = listOf("gold", "blue", "green", "coral", "violet", "slate")

@Composable
internal fun LedgerBooksPane(
    books: List<LedgerBookOverview>,
    activeBookId: Long,
    allCategories: List<CategoryEntity>,
    assets: List<AssetAccountEntity>,
    repository: LedgerBookRepository,
    onSelectActiveBook: (Long) -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var editingBookId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var deleteTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val primaryCategories = remember(allCategories) {
        allCategories.filter { it.parentId == null && !it.isArchived }
    }
    val categoryById = remember(primaryCategories) { primaryCategories.associateBy { it.id } }
    val totalTx = remember(books) { books.sumOf { it.txCount } }
    val editingOverview = remember(books, editingBookId) { books.firstOrNull { it.book.id == editingBookId } }
    val deleteTarget = remember(books, deleteTargetId) { books.firstOrNull { it.book.id == deleteTargetId } }

    Column(
        modifier = modifier.fillMaxWidth().testTag("settings_detail_ledgers"),
        verticalArrangement = Arrangement.spacedBy(Workspace.CardGap)
    ) {
        if (books.isNotEmpty()) SettingsCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BillioFeatureIcon(BillioFeatureGlyph.LEDGER_BOOKS, size = 28.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val activeLabel = if (activeBookId == LedgerBookRepository.ALL_BOOKS_FILTER_ID) {
                        "全部账本"
                    } else {
                        books.firstOrNull { it.book.id == activeBookId }?.book?.name ?: "日常账本"
                    }
                    Text("当前 · $activeLabel", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Colors.WarmInk)
                    Text("${books.size} 个账本 · $totalTx 笔", fontSize = 12.sp, color = Colors.WarmMutedInk)
                }
                FoldLedgerPrimaryButton(
                    text = "新建",
                    onClick = { editingBookId = null; editorOpen = true }
                )
            }
        }

        if (books.isEmpty()) {
            SettingsCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BillioFeatureIcon(BillioFeatureGlyph.LEDGER_BOOKS, size = 38.dp)
                    Text("暂无账本", fontSize = 14.sp, color = Colors.WarmMutedInk)
                    FoldLedgerPrimaryButton("新建账本", { editingBookId = null; editorOpen = true })
                }
            }
        } else {
            books.forEach { overview ->
                val book = overview.book
                val isViewing = activeBookId == book.id
                val tint = tintFromToken(book.colorToken)
                val (tintBg, _) = tint.colors()
                val boundIcons = remember(overview.categoryIds, categoryById) {
                    overview.categoryIds.mapNotNull { categoryById[it] }.take(5)
                }
                val defaultAssetName = remember(book.defaultAssetId, assets) {
                    assets.firstOrNull { it.id == book.defaultAssetId }?.name
                }
                SettingsCard(
                    onClick = { editingBookId = book.id; editorOpen = true }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryIconView(
                            iconKey = book.iconKey,
                            slot = CategoryIconSlot.LEDGER_LIST,
                            categoryLabel = book.name,
                            iconSizeOverride = 38.dp
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = book.name,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Colors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (book.isDefault) {
                                    FoldLedgerStatusPill("默认", FoldLedgerTint.GOLD)
                                }
                                if (isViewing) {
                                    FoldLedgerStatusPill("当前", FoldLedgerTint.GREEN, showDot = true)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (book.useAllCategories) "全部分类" else "专属 ${overview.categoryIds.size} 类",
                                    fontSize = 12.sp,
                                    color = Colors.InkSecondary
                                )
                                if (defaultAssetName != null) {
                                    FoldLedgerStatusPill(defaultAssetName, FoldLedgerTint.SLATE, iconKey = PreviewIconKey.WALLET)
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = MoneyFormatter.formatDisplay(overview.expenseMinor),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Colors.InkPrimary
                            )
                            Text("${overview.txCount} 笔", fontSize = 11.5.sp, color = Colors.InkMuted)
                        }
                    }

                    if (!book.useAllCategories && boundIcons.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            boundIcons.forEach { cat ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    CategoryIconView(cat.iconKey, CategoryIconSlot.COMPACT_CONTEXT, cat.name, iconSizeOverride = 17.dp)
                                    Text(cat.name, fontSize = 11.5.sp, color = Colors.WarmMutedInk, maxLines = 1)
                                }
                            }
                            if (overview.categoryIds.size > boundIcons.size) {
                                Text("+${overview.categoryIds.size - boundIcons.size}", fontSize = 11.sp, color = Colors.WarmMutedInk)
                            }
                        }
                    }

                    HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FoldLedgerTextAction(
                                text = if (isViewing) "切回全部" else "切换查看",
                                onClick = {
                                    val next = if (isViewing) LedgerBookRepository.ALL_BOOKS_FILTER_ID else book.id
                                    onSelectActiveBook(next)
                                    onNotice(if (next == 0L) "已切换至全部账本" else "已切换至「${book.name}」")
                                }
                            )
                            if (!book.isDefault) {
                                FoldLedgerTextAction(
                                    text = "设为默认",
                                    onClick = {
                                        scope.launch {
                                            runCatching { repository.setDefaultBook(book.id) }
                                                .onSuccess { onNotice("已设为默认账本") }
                                        }
                                    }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FoldLedgerTextAction("编辑", { editingBookId = book.id; editorOpen = true })
                            if (!book.isDefault) {
                                FoldLedgerTextAction("删除", { deleteTargetId = book.id }, danger = true)
                            }
                        }
                    }
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { editorOpen }) { _, open ->
        LedgerBookEditorSheet(
            editing = editingOverview,
            primaryCategories = primaryCategories,
            assets = assets,
            open = open,
            onDismiss = { editorOpen = false },
            onSave = { name, iconKey, colorToken, useAll, selectedCatIds, defaultAssetId ->
                scope.launch {
                    try {
                        val existing = editingOverview
                        if (existing == null) {
                            repository.createBook(name, iconKey, colorToken, useAll, selectedCatIds, defaultAssetId)
                            onNotice("已创建账本「$name」")
                        } else {
                            repository.updateBook(existing.book.id, name, iconKey, colorToken, useAll, selectedCatIds, defaultAssetId)
                            onNotice("已更新账本「$name」")
                        }
                        editorOpen = false
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        onNotice(e.message ?: "保存失败")
                    }
                }
            }
        )
    }

    FoldLedgerRetainedOverlay(deleteTarget) { target, open ->
        FoldLedgerDangerDialog(
            title = "删除「${target.book.name}」？",
            message = "该账本下的 ${target.txCount} 笔账单将安全迁移至默认账本，不会丢失。",
            confirmText = "确认删除",
            onConfirm = {
                val id = target.book.id
                deleteTargetId = null
                scope.launch {
                    runCatching { repository.deleteBookSafely(id) }
                        .onSuccess {
                            if (activeBookId == id) onSelectActiveBook(LedgerBookRepository.ALL_BOOKS_FILTER_ID)
                            onNotice("已删除账本并保留全部账单")
                        }
                        .onFailure { onNotice(it.message ?: "删除失败") }
                }
            },
            onDismiss = { deleteTargetId = null },
            open = open
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LedgerBookEditorSheet(
    editing: LedgerBookOverview?,
    primaryCategories: List<CategoryEntity>,
    assets: List<AssetAccountEntity>,
    open: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Boolean, Set<Long>, Long?) -> Unit
) {
    var name by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.book?.name.orEmpty()) }
    var iconKey by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.book?.iconKey ?: "home") }
    var colorToken by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.book?.colorToken ?: "gold") }
    var useAll by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.book?.useAllCategories ?: true) }
    var selectedIdList by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.categoryIds?.toList().orEmpty()) }
    val selectedIds = remember(selectedIdList) { selectedIdList.toSet() }
    var defaultAssetId by rememberSaveable(editing?.book?.id) { mutableStateOf(editing?.book?.defaultAssetId) }
    var iconPickerOpen by rememberSaveable { mutableStateOf(false) }
    val (tintBg, _) = tintFromToken(colorToken).colors()

    FoldLedgerBottomSheet(
        title = if (editing == null) "新建账本" else "编辑账本",
        onDismiss = onDismiss,
        open = open,
        size = OverlaySize.FORM,
        footerContent = {
            BillioStickyFooter {
                FoldLedgerSecondaryButton("取消", onDismiss)
                FoldLedgerPrimaryButton(
                    text = "保存",
                    onClick = { onSave(name.trim(), iconKey, colorToken, useAll, selectedIds, defaultAssetId) },
                    modifier = Modifier.weight(1f),
                    enabled = name.trim().isNotEmpty()
                )
            }
        }
    ) {
        if (editing == null) {
            BillioSectionLabel("场景模板")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LedgerBookPresets.all.forEach { preset ->
                    val chosen = name == preset.name && iconKey == preset.iconKey
                    val src = remember(preset.id) { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .foldTactilePress(src, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                            .foldChoiceSurface(chosen, Workspace.ChipShape)
                            .foldInteractionLayer(src, outline = Workspace.ChipShape)
                            .clickable(src, indication = null, role = Role.Button) {
                                name = preset.name
                                iconKey = preset.iconKey
                                colorToken = preset.colorToken
                                useAll = preset.useAllCategories
                                selectedIdList = LedgerBookPresets.matchCategoryIds(primaryCategories, preset).toList()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CategoryIconView(preset.iconKey, CategoryIconSlot.COMPACT_CONTEXT, preset.name, iconSizeOverride = 18.dp)
                        Text(preset.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                    }
                }
            }
        }

        // Centered tappable 3D icon avatar
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            val iconSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .foldTactilePress(iconSource)
                    .size(68.dp)
                    .clip(Workspace.CardShape)
                    .background(tintBg)
                    .foldInteractionLayer(iconSource, outline = Workspace.CardShape)
                    .clickable(iconSource, indication = null, role = Role.Button) { iconPickerOpen = true },
                contentAlignment = Alignment.Center
            ) {
                CategoryIconView(iconKey, CategoryIconSlot.PRIMARY_GRID, name.ifBlank { "账本" }, iconSizeOverride = 42.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Colors.SheetSurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(previewIcon(PreviewIconKey.EDIT), contentDescription = "更换图标", tint = Colors.WarmInk, modifier = Modifier.size(12.dp))
                }
            }
        }

        BillioFormFieldRow(
            label = "账本名称",
            value = name,
            onValueChange = { name = it.take(20) },
            placeholder = "例如：旅行账本、装修账本"
        )

        // Color swatches
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BOOK_COLORS.forEach { token ->
                val selected = colorToken == token
                val solid = Colors.semanticSolid(token)
                val swatchSource = remember(token) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .foldTactilePress(swatchSource)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(solid)
                        .then(
                            if (selected) Modifier.border(BorderStroke(Workspace.BorderHairline, Colors.InkPrimary), CircleShape)
                            else Modifier
                        )
                        .clickable(swatchSource, indication = null, role = Role.RadioButton) { colorToken = token },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(
                            previewIcon(PreviewIconKey.CHECK),
                            contentDescription = null,
                            tint = if (token == "gold") Colors.InkPrimary else Colors.SheetSurface,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Category scope toggle
        FoldLedgerSegmentedPill(
            liquid = true,
            options = listOf("全部分类", "专属分类"),
            selectedIndex = if (useAll) 0 else 1,
            onSelect = { useAll = it == 0 },
            modifier = Modifier.fillMaxWidth()
        )

        FoldLedgerDisclosure(visible = !useAll) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val expenseCats = remember(primaryCategories) { primaryCategories.filter { it.type == TransactionType.EXPENSE } }
                val incomeCats = remember(primaryCategories) { primaryCategories.filter { it.type == TransactionType.INCOME } }
                if (expenseCats.isNotEmpty()) {
                    BillioSectionLabel("支出分类")
                    CategoryMultiSelectFlow(expenseCats, selectedIds) { id ->
                        selectedIdList = if (id in selectedIds) selectedIdList - id else selectedIdList + id
                    }
                }
                if (incomeCats.isNotEmpty()) {
                    BillioSectionLabel("收入分类")
                    CategoryMultiSelectFlow(incomeCats, selectedIds) { id ->
                        selectedIdList = if (id in selectedIds) selectedIdList - id else selectedIdList + id
                    }
                }
            }
        }

        if (assets.isNotEmpty()) {
            Text("默认关联账户", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val noneSrc = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .foldChoiceSurface(defaultAssetId == null, Workspace.PillShape)
                        .clickable(noneSrc, indication = null, role = Role.RadioButton) { defaultAssetId = null }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("不指定", fontSize = 12.sp, color = Colors.InkPrimary)
                }
                assets.forEach { asset ->
                    val chosen = defaultAssetId == asset.id
                    val src = remember(asset.id) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .foldChoiceSurface(chosen, Workspace.PillShape)
                            .clickable(src, indication = null, role = Role.RadioButton) { defaultAssetId = asset.id }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(asset.name, fontSize = 12.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal, color = Colors.InkPrimary)
                    }
                }
            }
        }
    }

    FoldLedgerRetainedOverlay(Unit.takeIf { iconPickerOpen }) { _, pickerOpen ->
        CategoryIconPickerOverlay(
            selectedIconKey = iconKey,
            onSelectIconKey = { iconKey = it; iconPickerOpen = false },
            onDismiss = { iconPickerOpen = false },
            open = pickerOpen
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryMultiSelectFlow(
    categories: List<CategoryEntity>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        categories.forEach { cat ->
            val selected = cat.id in selectedIds
            val src = remember(cat.id) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .foldTactilePress(src, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                    .foldChoiceSurface(selected, Workspace.PillShape)
                    .foldInteractionLayer(src, outline = Workspace.PillShape)
                    .clickable(src, indication = null, role = Role.Checkbox) { onToggle(cat.id) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CategoryIconView(cat.iconKey, CategoryIconSlot.COMPACT_CONTEXT, cat.name, iconSizeOverride = 18.dp)
                Text(
                    text = cat.name,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = Colors.InkPrimary
                )
            }
        }
    }
}

/**
 * 首页与快记共用的轻量账本切换弹层：
 * - 当从首页顶栏「全部账本」触发并传入 anchorBounds 时，采用与点击月份一致的顶部锚定缩放弹出动画。
 * - 当从记账台底部触发无顶部锚点时，回退至居中模态弹窗。
 */
@Composable
internal fun LedgerBookSwitcherSheet(
    books: List<LedgerBookOverview>,
    selectedBookId: Long,
    includeAllOption: Boolean,
    open: Boolean,
    onSelect: (Long) -> Unit,
    onManageBooks: (() -> Unit)? = null,
    anchorBounds: androidx.compose.ui.unit.IntRect? = null,
    onDismiss: () -> Unit
) {
    val bodyContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        val listScroll = androidx.compose.foundation.rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(listScroll)
        ) {
            if (includeAllOption) {
                val allSelected = selectedBookId == LedgerBookRepository.ALL_BOOKS_FILTER_ID
                val totalTx = books.sumOf { it.txCount }
                BillioOptionRow(
                    title = "全部账本",
                    subtitle = "${books.size} 个账本 · $totalTx 笔",
                    selected = allSelected,
                    leading = { BillioFeatureIcon(BillioFeatureGlyph.LEDGER_BOOKS, size = 22.dp) },
                    onClick = {
                        onSelect(LedgerBookRepository.ALL_BOOKS_FILTER_ID)
                        onDismiss()
                    },
                    showBottomDivider = books.isNotEmpty()
                )
            }
            books.forEachIndexed { idx, overview ->
                val book = overview.book
                val selected = selectedBookId == book.id
                BillioOptionRow(
                    title = book.name,
                    subtitle = "${overview.txCount} 笔 · ${MoneyFormatter.formatDisplay(overview.expenseMinor)}",
                    selected = selected,
                    leading = {
                        CategoryIconView(book.iconKey, CategoryIconSlot.SUB_CATEGORY, book.name, iconSizeOverride = 24.dp)
                    },
                    onClick = {
                        onSelect(book.id)
                        onDismiss()
                    },
                    showBottomDivider = idx < books.lastIndex
                )
            }
        }
        if (onManageBooks != null) {
            FoldLedgerTextAction(
                text = "管理账本",
                onClick = { onDismiss(); onManageBooks() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (anchorBounds != null && anchorBounds != androidx.compose.ui.unit.IntRect.Zero) {
        com.foldledger.app.ui.components.FoldLedgerTopAnchoredPopup(
            anchor = anchorBounds,
            open = open,
            onDismiss = onDismiss
        ) {
            bodyContent()
        }
    } else {
        FoldLedgerModalContainer(
            onDismissRequest = onDismiss,
            open = open,
            size = OverlaySize.SELECTION,
            placement = OverlayPlacement.CENTER
        ) {
            FoldLedgerModalHeader(title = "选择账本", onClose = onDismiss)
            bodyContent()
        }
    }
}
