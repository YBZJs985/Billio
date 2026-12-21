package com.foldledger.app.ui.lifecycle

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.data.lifecycle.*
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import com.foldledger.app.ui.forecast.forecastMoney
import com.foldledger.app.ui.ledger.CategoryIconPickerOverlay
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun LifecycleOverlays(model: LifecycleViewModel, openQuickEntry: () -> Unit) {
    val panel = model.panel
    FoldLedgerRetainedOverlay(panel) { kind, open ->
        when (kind) {
            LifecyclePanel.NEW -> FoldLedgerSelectionSheetOrDialog("新增物品", listOf(
                FoldLedgerSelectionOption(0, "手动创建"), FoldLedgerSelectionOption(1, "从已有账单创建"),
                FoldLedgerSelectionOption(2, "从有数导入")
            ), null, { when (it) {
                0 -> model.edit()
                1 -> model.openBills(BillPurpose.CREATE)
                else -> model.openImport()
            } }, model::dismiss, open = open)
            LifecyclePanel.IMPORT -> LifecycleImport(model, open)
            LifecyclePanel.EDITOR -> LifecycleEditor(model, open, openQuickEntry)
            LifecyclePanel.CHOICES -> LifecycleChoices(model, open)
            LifecyclePanel.PICK_BILL -> LifecycleBillPicker(model, open)
            LifecyclePanel.ALLOCATION -> LifecycleAllocationEditor(model, open)
            LifecyclePanel.MANAGE_LINK -> LifecycleManageLink(model, open)
            LifecyclePanel.END -> LifecycleEndEditor(model, open)
            LifecyclePanel.UNLINK -> ConfirmLifecycle(model, open, "解除这笔关联？", "该费用及对应退款将退出物品成本。原账单保留。", "解除关联", model::unlink, true)
            LifecyclePanel.REOPEN -> ConfirmLifecycle(model, open, "恢复持有？", "持有天数将继续累计，出售所得关联会解除。原账单保留。", "恢复持有", model::reopen, false)
            LifecyclePanel.DISCARD -> ConfirmLifecycle(model, open, "放弃未保存的更改？", "下次打开时会使用上一次保存的内容。", "放弃更改", model::discard, true)
        }
    }
}

@Composable
private fun ConfirmLifecycle(model: LifecycleViewModel, open: Boolean, title: String, message: String, confirm: String,
    action: () -> Unit, destructive: Boolean) {
    FoldLedgerConfirmDialog(title, message, confirm, if (model.panel == LifecyclePanel.DISCARD) "继续编辑" else "取消",
        action, model::dismiss, confirmEnabled = !model.busy, destructive = destructive, open = open,
        previewContent = { FormError(model.error) })
}

@Composable
private fun LifecycleEditor(model: LifecycleViewModel, open: Boolean, openQuickEntry: () -> Unit) {
    val draft = model.editor ?: return
    val entry = draft.item
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) model.photoPicked(resolver, uri) }
    var iconPicker by rememberSaveable(entry.id) { mutableStateOf(false) }
    val photo = when (val change = draft.photo) {
        LifecyclePhotoChange.Keep -> rememberLifecyclePhoto(entry.id, draft.hasPhoto, model)
        LifecyclePhotoChange.Remove -> null
        is LifecyclePhotoChange.Replace -> decodeLifecyclePhoto(change.image)
    }
    FoldLedgerFormSheetOrDialog(title = if (draft.editing) "编辑物品" else "新增物品",
        confirmText = if (draft.editing) "保存更改" else "保存物品", onConfirm = model::saveEditor, onDismiss = model::dismiss,
        confirmEnabled = !model.busy && entry.name.isNotBlank() && !model.readingPhoto, open = open) {
        FoldLedgerInputField(entry.name, { value -> model.updateItem { it.copy(name = value.take(60)) } },
            Modifier.fillMaxWidth(), label = "物品名称", placeholder = "例如 相机、电脑", textFieldModifier = Modifier.testTag("lifecycle_name"))
        FLFormRow(first = {
            FoldLedgerSelectField("物品分类", ItemCategory.from(entry.category).label, { model.selectChoice(LifecycleChoice.CATEGORY) }, Modifier.fillMaxWidth(), stacked = false, flat = true)
        }, second = {
            FoldLedgerPickerField("购入或取得日期", LocalDate.ofEpochDay(entry.acquiredDay).toString(), { value ->
                model.updateItem { it.copy(acquiredDay = LocalDate.parse(value).toEpochDay()) }
            }, Modifier.fillMaxWidth(), flat = true)
        })
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LifecyclePicture(entry.icon, photo, 70.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LifecycleTitle(if (photo != null) "本地照片" else "物品外观")
                    if (model.readingPhoto) LifecycleSmall("正在读取照片")
                    FoldLedgerTextAction(if (draft.photo is LifecyclePhotoChange.Replace || draft.hasPhoto && draft.photo == LifecyclePhotoChange.Keep) "替换照片" else "添加照片",
                        { picker.launch("image/*") }, enabled = !model.busy)
                }
                FoldLedgerIconAction(Icons.Rounded.Edit, "选择图标", { iconPicker = true })
            }
        }
        if (draft.photo is LifecyclePhotoChange.Replace || draft.hasPhoto && draft.photo == LifecyclePhotoChange.Keep) {
            FoldLedgerTextAction("移除照片", model::removePhoto, enabled = !model.busy)
        }
        val hasPurchase = draft.allocation != null || (draft.editing && model.record?.links?.any { it.source.kind == ItemCost.PURCHASE.key } == true)
        FoldLedgerSelectionRow("零成本取得", entry.zeroCost, { value -> model.updateItem { it.copy(zeroCost = value) } },
            kind = FoldLedgerSelectionKind.Checkbox, enabled = !hasPurchase)
        if (!draft.editing && !entry.zeroCost) {
            val assigned = draft.allocation
            if (assigned == null) {
                FLFormRow(first = { FoldLedgerTextAction("关联购入账单", { model.openBills(BillPurpose.PURCHASE) }) },
                    second = { FoldLedgerTextAction("先补记账单", openQuickEntry) })
            } else LifecycleRow(onClick = model::removePurchase) {
                Column(Modifier.weight(1f)) {
                    LifecycleTitle(assigned.bill.title)
                    LifecycleSmall("购入 · ${forecastMoney(assigned.amount.toBigInteger(), false)}")
                }
                LifecycleSmall("移除")
            }
        }
        FormError(model.error)
    }
    FoldLedgerRetainedOverlay(Unit.takeIf { iconPicker && open }) { _, pickerOpen ->
        CategoryIconPickerOverlay(entry.icon, { icon -> model.updateItem { it.copy(icon = icon) }; iconPicker = false },
            { iconPicker = false }, pickerOpen, includeItems = true)
    }
}

@Composable
private fun LifecycleChoices(model: LifecycleViewModel, open: Boolean) {
    when (model.choice) {
        LifecycleChoice.CATEGORY, LifecycleChoice.FILTER_CATEGORY -> LifecycleCategories(model, open)
        LifecycleChoice.STATUS -> FoldLedgerSelectionSheetOrDialog("筛选物品", ItemFilter.entries.map { FoldLedgerSelectionOption(it, it.label) },
            model.filter, { model.filter = it; model.finishChoice() }, model::dismiss, open = open,
            footerContent = { FoldLedgerSecondaryButton("按分类筛选", { model.finishChoice(); model.selectChoice(LifecycleChoice.FILTER_CATEGORY) }) })
        LifecycleChoice.SORT, LifecycleChoice.RANK -> {
            val rank = model.choice == LifecycleChoice.RANK
            val options = ItemSort.entries.filterNot { rank && it == ItemSort.RECENT }.map { FoldLedgerSelectionOption(it, it.label) }
            FoldLedgerSelectionSheetOrDialog(if (rank) "持有排行" else "物品排序", options, if (rank) model.rank else model.sort,
                { if (rank) model.rank = it else model.sort = it; model.finishChoice() }, model::dismiss, open = open)
        }
        LifecycleChoice.COST -> FoldLedgerSelectionSheetOrDialog("成本类型", ItemCost.entries.filter {
            if (model.allocation?.bill?.isPrincipalPayment == true) it == ItemCost.INTEREST else it != ItemCost.SALE
        }.map { FoldLedgerSelectionOption(it, it.label) }, model.allocation?.kind, { kind ->
            model.updateAllocation { it.copy(kind = kind, confirmedInterest = false) }; model.finishChoice()
        }, model::dismiss, open = open)
        LifecycleChoice.END_TYPE -> FoldLedgerSelectionSheetOrDialog("结束方式", ItemEnd.entries.map { FoldLedgerSelectionOption(it, it.label) },
            model.end?.kind, { kind -> model.updateEnd { it.copy(kind = kind) }; model.finishChoice() }, model::dismiss, open = open)
    }
}

@Composable
private fun LifecycleBillPicker(model: LifecycleViewModel, open: Boolean) {
    val close = model::dismiss
    val list = rememberLazyListState()
    val selling = model.purpose == BillPurpose.SALE
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val keyboard = LocalSoftwareKeyboardController.current
    FoldLedgerModalContainer(close, modifier = Modifier.testTag("lifecycle_bill_picker"), size = OverlaySize.WORKSPACE, open = open) {
        FoldLedgerModalHeader(if (selling) "选择出售收入" else "选择已有账单", onClose = close)
        FoldLedgerInputField(model.search, { model.updateSearch(it) }, Modifier.fillMaxWidth(), placeholder = "搜索账单备注或分类",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            textFieldModifier = Modifier.testTag("lifecycle_bill_search"))
        Spacer(Modifier.height(7.dp))
        if (model.bills.isEmpty() && !model.moreBills) LifecycleSmall(if (model.searching) "正在读取账单" else "没有符合条件的账单")
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 370.dp).flScrollEdgeEffect(listState = list,
            sides = FLScrollEdgeSides.BottomOnly, fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
            blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            items(model.bills, key = { it.transaction.id }) { bill ->
                LifecycleRow(onClick = { if (open) model.chooseBill(bill) }) { BillInformation(bill) }
            }
            if (model.moreBills) item { FoldLedgerSecondaryButton(if (model.searching) "正在读取" else "加载更多账单", model::loadMore,
                enabled = !model.searching && open) }
        }
        FormError(model.error)
        if (!imeVisible) FoldLedgerPanelActions { FoldLedgerSecondaryButton("返回", close) }
    }
}

@Composable
private fun RowScope.BillInformation(bill: LifecycleBill) {
    LifecyclePicture(bill.categoryIcon, null, 37.dp)
    Column(Modifier.weight(1f)) {
        LifecycleTitle(bill.title, lines = 2)
        val localDay = Instant.ofEpochMilli(bill.transaction.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        LifecycleSmall(listOfNotNull(dateLabel(localDay), if (!bill.transaction.includeInTotals) "不计入账本收支" else null).joinToString(" · "))
    }
    LifecycleTitle(forecastMoney(bill.transaction.amountMinor.toBigInteger(), false))
}

@Composable
private fun LifecycleAllocationEditor(model: LifecycleViewModel, open: Boolean) {
    val value = model.allocation ?: return
    FoldLedgerFormSheetOrDialog(if (value.editing) "编辑金额分摊" else "确认账单关联", confirmText = if (value.editing) "保存分摊" else "确认关联",
        cancelText = "返回", onConfirm = model::saveAllocation, onDismiss = model::dismiss, confirmEnabled = !model.busy, open = open) {
        FoldLedgerCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { BillInformation(value.bill) }
                LifecycleSmall("可分摊 ${forecastMoney(value.available.toBigInteger(), false)}")
            }
        }
        val amount: @Composable () -> Unit = {
            FoldLedgerInputField(value.amount, { text -> model.updateAllocation { it.copy(amount = text.take(21)) } }, Modifier.fillMaxWidth(),
                label = "计入金额（元）", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), textFieldModifier = Modifier.testTag("lifecycle_amount"))
        }
        if (value.purpose == BillPurpose.ATTACH && value.kind != ItemCost.SALE) {
            FLFormRow(first = amount, second = { FoldLedgerSelectField("成本类型", value.kind.label, { model.selectChoice(LifecycleChoice.COST) }, Modifier.fillMaxWidth()) })
        } else amount()
        if (value.purpose == BillPurpose.ATTACH && value.kind == ItemCost.PURCHASE &&
            model.record?.item?.importCostMinor != null) LifecycleSmall("关联后按购入账单计算，导入购价不重复计入。")
        if (value.kind == ItemCost.INTEREST) {
            FoldLedgerSelectionRow("确认只计入利息", value.confirmedInterest, { checked -> model.updateAllocation { it.copy(confirmedInterest = checked) } },
                kind = FoldLedgerSelectionKind.Checkbox)
            LifecycleSmall("按已知利息填写，避免重复计入贷款本金。")
        }
        FormError(model.error)
    }
}

@Composable
private fun LifecycleManageLink(model: LifecycleViewModel, open: Boolean) {
    val link = model.managing ?: return
    FoldLedgerBottomSheet("关联账单", onDismiss = model::dismiss, open = open, footerContent = {
        FoldLedgerPanelActions {
            FoldLedgerDangerButton("解除关联", { if (open) model.requestUnlink() })
            val bill = link.bill
            if (bill != null && !bill.transaction.isDeleted) FoldLedgerPrimaryButton("编辑分摊", {
                if (open) model.chooseBill(bill, BillPurpose.ATTACH, link.source)
            })
        }
    }) {
        LifecycleTitle(link.bill?.title ?: "原账单缺失")
        LifecycleSmall("计入 ${forecastMoney(link.source.amountMinor.toBigInteger(), false)}")
        link.issue?.let { LifecycleSmall(it.label) }
        FormError(model.error)
    }
}

@Composable
private fun LifecycleEndEditor(model: LifecycleViewModel, open: Boolean) {
    val draft = model.end ?: return
    val sale = draft.kind == ItemEnd.SALE
    val row = draft.record
    val replacesImport = draft.sale != null && row.item.importSaleMinor != null &&
        row.links.none { it.source.kind == ItemCost.SALE.key }
    val linked = if (sale && !draft.detachSales && !replacesImport) row.proceeds else BigInteger.ZERO
    val recovered = linked + if (sale) (draft.sale?.amount ?: 0L).toBigInteger() else BigInteger.ZERO
    val limit = draft.date - row.item.acquiredDay + 1
    val zone = ZoneId.systemDefault()
    val dateConflict = row.links.any { link ->
        val tx = link.bill?.transaction ?: return@any false
        if (link.issue != null) return@any false
        val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zone).toLocalDate().toEpochDay()
        when (link.source.kind) {
            ItemCost.SALE.key -> sale && !draft.detachSales && day < draft.date
            ItemCost.DISPOSAL.key -> day < draft.date
            else -> day > draft.date
        }
    } || (sale && draft.sale?.bill?.transaction?.let { Instant.ofEpochMilli(it.occurredAtEpochMs).atZone(zone).toLocalDate().toEpochDay() < draft.date } == true)
    FoldLedgerFormSheetOrDialog(if (row.active) "结束持有" else "编辑结算", confirmText = if (row.active) "确认结束" else "保存结算",
        onConfirm = model::saveEnd, onDismiss = model::dismiss, confirmEnabled = !model.busy && !dateConflict && limit > 0 && draft.date <= model.today, open = open) {
        FLFormRow(first = { FoldLedgerSelectField("结束方式", draft.kind.label, { model.selectChoice(LifecycleChoice.END_TYPE) }, Modifier.fillMaxWidth()) },
            second = { FoldLedgerPickerField("结束日期", LocalDate.ofEpochDay(draft.date).toString(), { value ->
                model.updateEnd { it.copy(date = LocalDate.parse(value).toEpochDay()) }
            }, Modifier.fillMaxWidth()) })
        if (sale) {
            if (recovered.signum() > 0) LifecycleRow(onClick = { model.updateEnd { it.copy(sale = null, detachSales = true) } }) {
                LifecycleTitle("出售所得 ${forecastMoney(recovered, false)}", Modifier.weight(1f))
                LifecycleSmall("移除")
            }
            if (!draft.noProceeds && draft.sale == null) FoldLedgerSecondaryButton("关联出售收入", { model.openBills(BillPurpose.SALE, row) })
            if (recovered.signum() == 0) {
                FoldLedgerSelectionRow("确认没有出售所得", draft.noProceeds, { value -> model.updateEnd { it.copy(noProceeds = value) } },
                    kind = FoldLedgerSelectionKind.Checkbox)
                if (!draft.noProceeds) LifecycleSmall("可先结束，到账后再关联。")
            }
        } else if (row.proceeds.signum() > 0) LifecycleSmall("保存后会解除出售收入关联。原账单保留。")
        FoldLedgerCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                when {
                    dateConflict -> LifecycleTitle("结束日期与已关联费用或到账冲突")
                    limit <= 0 || draft.date > model.today -> LifecycleTitle("请选择取得日至今天之间的日期")
                    else -> {
                        LifecycleTitle("持有时间将冻结为 $limit 天")
                        val incomplete = row.issues.any { it !in listOf(LifecycleIssue.SALE_MISSING, LifecycleIssue.REFUND_CAP) }
                        LifecycleSmall(if (incomplete || sale && recovered.signum() == 0 && !draft.noProceeds) "净成本待核对"
                            else "净成本试算 ${forecastMoney(row.gross - row.refunds - recovered, false)}")
                    }
                }
            }
        }
        FormError(model.error)
    }
}

@Composable
private fun FormError(error: String?) {
    if (error != null) Text(error, color = Ink.DangerRed)
}

@Composable
private fun LifecycleCategories(model: LifecycleViewModel, open: Boolean) {
    val filter = model.choice == LifecycleChoice.FILTER_CATEGORY
    val selected = if (filter) model.categoryFilter else model.editor?.let { ItemCategory.from(it.item.category) }
    val hint = if (filter) "" else model.editor?.item?.name.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    val groups = remember { listOf("") + ItemCategory.groups }
    val choices = remember(query, group, hint) { ItemCategory.search(query, group, hint) }
    val keyboard = LocalSoftwareKeyboardController.current
    val grid = rememberLazyGridState()
    val tabs = rememberLazyListState()
    LaunchedEffect(query, group) {
        grid.scrollToItem(0)
        if (group.isEmpty()) tabs.scrollToItem(0)
    }
    FoldLedgerModalContainer(model::dismiss, size = OverlaySize.WORKSPACE, open = open) {
        FoldLedgerModalHeader(if (filter) "按分类筛选" else "物品分类", onClose = model::dismiss)
        FoldLedgerInputField(query, { query = it; group = "" }, Modifier.fillMaxWidth(),
            placeholder = "搜索分类，如耳机、数码产品",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            textFieldModifier = Modifier.testTag("item_category_search"))
        LazyRow(Modifier.fillMaxWidth(), state = tabs, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(groups, key = { it }) { tab ->
                val active = group == tab
                Box(Modifier.clip(CircleShape).background(if (active) Ink.AccentYellow else Ink.SoftRecessedBg)
                    .selectable(selected = active, enabled = open, role = Role.Tab) {
                        keyboard?.hide()
                        group = tab
                        query = ""
                    }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    LifecycleTitle(tab.ifBlank { "全部" }, lines = 1)
                }
            }
        }

        LazyVerticalGrid(GridCells.Adaptive(66.dp), state = grid,
            modifier = Modifier.fillMaxWidth().height(360.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (choices.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { LifecycleSmall("没有匹配的分类") }
            items(choices, key = { it.key }) { category ->
                val active = selected == category
                Column(Modifier.clip(FoldLedgerWorkspaceTokens.ControlShape)
                    .then(if (active) Modifier.background(Ink.AccentYellowSoft) else Modifier)
                    .selectable(selected = active, enabled = open, role = Role.RadioButton) {
                        keyboard?.hide()
                        model.chooseCategory(category)
                    }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LifecyclePicture(category.icon, null, 36.dp)
                    LifecycleTitle(category.label)
                }
            }
        }
        if (filter) FoldLedgerSecondaryButton("全部分类", { model.categoryFilter = null; model.finishChoice() })
    }
}

@Composable
private fun LifecycleImport(model: LifecycleViewModel, open: Boolean) {
    val context = LocalContext.current.applicationContext
    var password by remember { mutableStateOf("") }
    var usePassword by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && model.panel == LifecyclePanel.IMPORT) {
            password = ""
            usePassword = false
            model.readArchive(context, uri)
        }
    }
    val data = model.preview
    FoldLedgerModalContainer(model::dismiss, size = OverlaySize.WORKSPACE, open = open) {
        FoldLedgerModalHeader("从有数导入", onClose = model::dismiss)
        if (data == null) {
            if (!usePassword) LifecycleSmall("支持 IAS、JSON、CSV 和 XLSX")
            if (!model.locked) LifecycleSmall("表格需含物品名称、购入日期和购入价（元）")
            if (model.locked && !usePassword) {
                LifecycleTitle("这份备份已加密")
                LifecycleSmall("如果导出时没设密码，请改选可读取的物品清单。请勿输入登录密码或锁屏密码。")
                FoldLedgerSecondaryButton("我有单独的备份密码", { usePassword = true }, enabled = open && !model.busy)
            }
            if (model.locked && usePassword) {
                FoldLedgerInputField(password, { password = it }, Modifier.fillMaxWidth(), label = "备份密码",
                    placeholder = "仅限这份备份的密码", enabled = !model.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                FoldLedgerPrimaryButton("预览物品", {
                    model.readArchive(context, password = password)
                    password = ""
                }, enabled = open && !model.busy && password.isNotEmpty())
            }
            FoldLedgerSecondaryButton(if (model.busy) "正在读取" else if (model.locked) "改选其他文件" else "选择物品文件",
                { picker.launch(arrayOf("*/*")) }, enabled = open && !model.busy)
        } else {
            var selected by remember(data) { mutableStateOf(data.rows.map { it.item.id }.toSet()) }
            LifecycleSmall("重复 " + data.duplicates + " 件 · 未识别 " + data.skipped + " 件 · 仅添加物品，账单不变")
            if (data.rows.isEmpty()) LifecycleSmall("没有可新增的物品")
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 370.dp)) {
                items(data.rows, key = { it.item.id }) { row ->
                    val entry = row.item
                    FoldLedgerSelectionRow(entry.name, entry.id in selected, { on ->
                        selected = if (on) selected + entry.id else selected - entry.id
                    }, kind = FoldLedgerSelectionKind.Checkbox, enabled = open && !model.busy, labelContent = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LifecyclePicture(entry.icon, decodeLifecyclePhoto(row.photo), 38.dp)
                            Column(Modifier.weight(1f)) {
                                LifecycleTitle(entry.name)
                                LifecycleSmall(dateLabel(entry.acquiredDay) + " · " + ItemCategory.from(entry.category).label +
                                    " · " + forecastMoney(requireNotNull(entry.importCostMinor).toBigInteger(), false))
                                entry.endDay?.let { end ->
                                    val status = ItemEnd.entries.first { kind -> kind.key == entry.endKind }.status
                                    LifecycleSmall(status + " · " + dateLabel(end) +
                                        (entry.importSaleMinor?.let { amount -> " · " + forecastMoney(amount.toBigInteger(), false) } ?: ""))
                                }
                                if (row.missingPhoto) LifecycleSmall("未匹配照片")
                            }
                        }
                    })
                }
            }
            FoldLedgerPrimaryButton("确认导入 " + selected.size + " 件", { model.importSelection(selected) },
                enabled = open && !model.busy && selected.isNotEmpty())
        }
        FormError(model.error)
    }
}
