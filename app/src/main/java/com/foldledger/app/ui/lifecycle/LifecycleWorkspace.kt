package com.foldledger.app.ui.lifecycle

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.CircleShape
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.lifecycle.*
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.designsystem.BillioForecastTokens as F
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import com.foldledger.app.ui.forecast.ForecastAmount
import com.foldledger.app.ui.forecast.forecastMoney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigInteger
import java.time.LocalDate

@Composable
internal fun LifecycleWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance, model: LifecycleViewModel, onBack: () -> Unit) {
    val snapshot by model.state.collectAsStateWithLifecycle()
    val records = snapshot?.records.orEmpty()
    val pins = homePins()
    val selected = records.firstOrNull { it.item.id == model.selectedId } ?: records.firstOrNull()
    val listState = rememberLazyListState()
    val wideDetailState = rememberLazyListState()
    val detailState = rememberLazyListState()
    var showRecommendations by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("lifecycle_workspace")) {
        val dual = spec.isDualPane && maxWidth >= 585.dp
        val portrait = !dual && spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT && maxWidth >= 465.dp
        val detail = model.showDetail && !dual && selected != null
        val suggested = if (!detail || showRecommendations) {
            val bills by model.purchaseRecommendations.collectAsStateWithLifecycle(emptyList())
            bills
        } else emptyList()
        val onRecommend: (() -> Unit)? = if (suggested.isNotEmpty()) ({ showRecommendations = true }) else null
        val back = { if (detail) model.showDetail = false else onBack() }
        BackHandler(enabled = com.foldledger.app.ui.insights.LocalInsightBackEnabled.current &&
            model.panel == null && !model.waitingForEntry, onBack = back)
        Column(Modifier.fillMaxSize().padding(horizontal = 13.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = (clearance.topDp + 2).dp, start = clearance.startDp.dp, end = clearance.endDp.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerIconAction(Icons.AutoMirrored.Rounded.ArrowBack, if (detail) "返回物品总览" else "返回", back)
                Text(if (detail) "物品详情" else "值不值", Modifier.weight(1f), fontSize = 23.sp,
                    fontWeight = FontWeight.Bold, color = Ink.InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!detail) FoldLedgerTextAction("＋ 新增物品", model::openNew)
            }
            Spacer(Modifier.height(8.dp))
            when {
                snapshot == null -> FoldLedgerBody("正在读取物品", secondary = true)
                dual -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LifecycleScroll(listState, Modifier.weight(.83f)) { overview(records, pins, model, selected?.item?.id, onRecommend) }
                    LifecycleScroll(wideDetailState, Modifier.weight(1.17f), inner = true) {
                        if (selected != null) detail(selected, requireNotNull(snapshot).today, model, false)
                        else item("select") { LifecycleEmpty("物品详情", "创建物品后即可查看费用和持有记录") }
                    }
                    LaunchedEffect(selected?.item?.id) { wideDetailState.scrollToItem(0) }
                }
                detail -> {
                    LifecycleScroll(detailState) { detail(requireNotNull(selected), requireNotNull(snapshot).today, model, portrait) }
                    LaunchedEffect(selected?.item?.id) { detailState.scrollToItem(0) }
                }
                portrait && records.isNotEmpty() -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OverviewCard(records, model)
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        LifecycleScroll(listState, Modifier.weight(1.16f)) { recommendationEntry(onRecommend); itemList(records, pins, model, null) }
                        LifecycleScroll(rememberLazyListState(), Modifier.weight(.84f)) { rank(records, model) }
                    }
                }
                else -> LifecycleScroll(listState) { overview(records, pins, model, null, onRecommend) }
            }
        }
        FoldLedgerRetainedOverlay(suggested.takeIf { showRecommendations }) { bills, open ->
            FoldLedgerSelectionSheetOrDialog(
                title = "推荐建档", subtitle = "¥100 起的非餐饮支出", options = bills.map(::recommendationOption),
                selectedValue = null, onSelect = { id ->
                    showRecommendations = false
                    model.fromBill(id)
                }, onDismiss = { showRecommendations = false }, open = open,
                emptyText = "暂时没有合适的账单"
            )
        }
    }
}

private fun recommendationOption(bill: LifecycleBill) = FoldLedgerSelectionOption(
    value = bill.transaction.id, title = bill.title,
    subtitle = "${bill.categoryName} · ${forecastMoney(bill.transaction.amountMinor.toBigInteger(), false)}",
    leadingContent = { LifecyclePicture(bill.categoryIcon, null, 35.dp) }
)

@Composable
private fun LifecycleScroll(state: LazyListState, modifier: Modifier = Modifier, inner: Boolean = false, content: LazyListScope.() -> Unit) {
    val bottom = LocalFLBottomBarHeight.current
    val color = Ink.CanvasBg
    val view = if (inner) Modifier.clip(F.Surface.shapeForLifecycle()).background(color) else
        Modifier.flScrollEdgeEffect(listState = state, sides = FLScrollEdgeSides.BottomOnly,
            bottomOccludedPadding = flEffectiveBottomEdgeOcclusion(bottom, LocalFLHasBottomNavChrome.current))
    LazyColumn(modifier.fillMaxSize().then(view), state = state, contentPadding = PaddingValues(start = 2.dp, end = 2.dp,
        top = 2.dp, bottom = if (inner) 12.dp else bottom + 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

private fun com.foldledger.app.core.designsystem.FoldLedgerSurfaceStyle.shapeForLifecycle() =
    androidx.compose.foundation.shape.RoundedCornerShape(radius.dp)

private fun LazyListScope.overview(records: List<LifecycleRecord>, pins: List<String>, model: LifecycleViewModel, selected: String?, onRecommend: (() -> Unit)?) {
    if (records.isNotEmpty()) item("overview") { OverviewCard(records, model) }
    recommendationEntry(onRecommend)
    itemList(records, pins, model, selected)
    rank(records, model)
}

private fun LazyListScope.recommendationEntry(show: (() -> Unit)?) {
    if (show != null) item("purchase_recommendations") {
        FoldLedgerCard(
            modifier = Modifier.fillMaxWidth().testTag("lifecycle_recommendations"),
            onClick = show
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldLedgerIconBadge(PreviewIconKey.SPARKLE, FoldLedgerTint.GOLD, size = 34.dp, iconSize = 17.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("大额消费可记入物品", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink.InkPrimary)
                    LifecycleSmall("一键加入持有清单")
                }
                Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, tint = Ink.InkSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun LifecycleInlineAction(
    label: String,
    iconKey: PreviewIconKey,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: Boolean = false
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!trailingIcon) {
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = null,
                tint = Ink.InkSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = Ink.InkSecondary,
            maxLines = 1
        )
        if (trailingIcon) {
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = null,
                tint = Ink.InkSecondary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

private fun LazyListScope.itemList(records: List<LifecycleRecord>, pins: List<String>, model: LifecycleViewModel, selected: String?) {
    item("items_header") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LifecycleHeading("我的物品", Modifier.weight(1f))
            if (records.isNotEmpty()) {
                LifecycleInlineAction("筛选", PreviewIconKey.FILTER, { model.selectChoice(LifecycleChoice.STATUS) })
                LifecycleInlineAction("排序", PreviewIconKey.ARROW_DOWN, { model.selectChoice(LifecycleChoice.SORT) })
            }
        }
    }
    val visible = orderedItems(records.filter { row ->
        (model.categoryFilter == null || row.item.category == model.categoryFilter?.key) && when (model.filter) {
            ItemFilter.ALL -> true
            ItemFilter.ACTIVE -> row.active
            ItemFilter.CLOSED -> !row.active
            ItemFilter.CHECK -> row.issues.isNotEmpty()
        }
    }, model.sort).sortedBy { if (it.active && it.complete) pinOrder(it.item.id, pins) else Int.MAX_VALUE }
    if (model.filter != ItemFilter.ALL || model.categoryFilter != null) item("filters") {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            FoldLedgerBody(listOfNotNull(model.filter.label.takeUnless { it == "全部" }, model.categoryFilter?.label).joinToString(" · "),
                Modifier.weight(1f), secondary = true)
            LifecycleInlineAction("清除筛选", PreviewIconKey.CLOSE, model::clearFilters)
        }
    }
    if (visible.isEmpty()) item("items_empty") {
        LifecycleEmpty(if (records.isEmpty()) "还没有物品" else "没有匹配的物品",
            if (records.isEmpty()) "从已有账单选一笔，或手动创建" else null)
    }
    items(visible, key = { "item-${it.item.id}" }, contentType = { "item" }) {
        ItemRow(it, selected == it.item.id, model, pins)
    }
}

private fun LazyListScope.rank(records: List<LifecycleRecord>, model: LifecycleViewModel) {
    val best = orderedItems(records.filter { if (model.rank == ItemSort.DAYS) it.days != null else it.complete }, model.rank).take(3)
    if (best.isEmpty()) return
    item("rank") {
        FoldLedgerCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    LifecycleHeading("持有排行", Modifier.weight(1f))
                    LifecycleInlineAction(
                        label = model.rank.label,
                        iconKey = PreviewIconKey.CHEVRON_DOWN,
                        onClick = { model.selectChoice(LifecycleChoice.RANK) },
                        trailingIcon = true
                    )
                }
                best.forEachIndexed { index, row ->
                    LifecycleRow(onClick = { model.select(row.item.id) }) {
                        Text("${index + 1}", color = F.Forecast, fontSize = 13.sp)
                        Column(Modifier.weight(1f)) {
                            LifecycleTitle(row.item.name, lines = 1)
                            LifecycleSmall(row.status)
                        }
                        val value = when (model.rank) {
                            ItemSort.DAYS -> "${row.days} 天"
                            ItemSort.GROSS -> forecastMoney(row.gross, false)
                            ItemSort.DAILY -> "${forecastMoney(requireNotNull(row.daily), false)}/天"
                            else -> ""
                        }
                        LifecycleTitle(value, lines = 1)
                    }
                }
            }
        }
    }
}

private fun orderedItems(records: List<LifecycleRecord>, mode: ItemSort): List<LifecycleRecord> = when (mode) {
    ItemSort.DAYS -> records.sortedByDescending { it.days }
    ItemSort.GROSS -> records.sortedWith(compareByDescending<LifecycleRecord> { it.complete }.thenByDescending { it.gross })
    ItemSort.DAILY -> records.sortedByDescending { it.daily }
    ItemSort.RECENT -> records
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewCard(records: List<LifecycleRecord>, model: LifecycleViewModel) {
    val active = records.filter { it.active }
    val valid = records.filter { it.complete }
    val total = valid.fold(BigInteger.ZERO) { sum, item -> sum + item.gross }
    val ongoing = valid.filter { it.active }.fold(BigInteger.ZERO) { sum, item -> sum + item.gross }
    FoldLedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LifecycleSmall("累计投入")
                    if (valid.isNotEmpty()) {
                        BillioEditorialBigMoney(
                            amountMinor = total,
                            color = FoldLedgerColors.WarmInk,
                            decimalColor = FoldLedgerColors.WarmSecondaryInk,
                            integerSize = if (total.toString().length > 9) 28.sp else 38.sp,
                            decimalSize = if (total.toString().length > 9) 17.sp else 21.sp,
                            symbolSize = if (total.toString().length > 9) 18.sp else 22.sp
                        )
                    } else {
                        Text("—", fontSize = 38.sp, fontWeight = FontWeight.Bold, color = FoldLedgerColors.WarmInk)
                    }
                }
                LifecycleThumbnails(active, model, 32.dp, 3)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FoldLedgerStatusPill("${active.size} 持有中", FoldLedgerTint.GREEN, showDot = true)
                if (records.size > active.size) {
                    FoldLedgerStatusPill("${records.size - active.size} 已结束", FoldLedgerTint.SLATE)
                }
                if (records.size != valid.size) {
                    FoldLedgerStatusPill("${records.size - valid.size} 待核对", FoldLedgerTint.AMBER)
                }
            }
            if (total.signum() > 0) {
                FoldLedgerVisualBar(
                    segments = listOf(ongoing.toFloat() to FoldLedgerColors.IncomeGreen, (total - ongoing).toFloat() to FoldLedgerColors.WarmLine),
                    height = 6.dp,
                    animationKey = ongoing to total
                )
                HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.WarmLine)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(FoldLedgerColors.IncomeGreen))
                            Text("持有中", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                        }
                        Text(
                            text = forecastMoney(ongoing, false),
                            style = androidx.compose.ui.text.TextStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.WarmInk,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(FoldLedgerColors.WarmMutedInk))
                            Text("已结束", fontSize = 11.5.sp, color = FoldLedgerColors.WarmMutedInk)
                        }
                        Text(
                            text = forecastMoney(total - ongoing, false),
                            style = androidx.compose.ui.text.TextStyle(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.WarmInk,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemRow(row: LifecycleRecord, selected: Boolean, model: LifecycleViewModel, pins: List<String>) {
    val photo = rememberLifecyclePhoto(row.item.id, row.hasPhoto, model)
    FoldLedgerCard {
        LifecycleRow(selected, Modifier.testTag("lifecycle_item_${row.item.id}"), { model.select(row.item.id) }) {
            if (row.active && row.complete) HomePin(row.item.id, pins)
            LifecyclePicture(row.item.icon, photo, 43.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                LifecycleTitle(row.item.name, lines = 2)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LifecycleSmall(ItemCategory.from(row.item.category).label)
                    FoldLedgerStatusPill(
                        text = row.status,
                        tint = when {
                            row.issues.isNotEmpty() -> FoldLedgerTint.AMBER
                            row.active -> FoldLedgerTint.GREEN
                            else -> FoldLedgerTint.SLATE
                        }
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val amount = row.daily?.let { forecastMoney(it, false) + if (row.active) "/天" else " 结算/天" } ?: "待核对"
                Text(amount, maxLines = 1, softWrap = false, fontSize = if (amount.length > 10) 12.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun LazyListScope.detail(row: LifecycleRecord, today: Long, model: LifecycleViewModel, portrait: Boolean) {
    item("item_title") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                LifecycleHeading(row.item.name)
                LifecycleSmall(listOfNotNull(ItemCategory.from(row.item.category).label, row.status,
                    row.item.endDay?.let(::dateLabel)).joinToString(" · "))
            }

            FoldLedgerIconAction(Icons.Rounded.Edit, "编辑物品", { model.edit(row) })
        }
    }
    item("item_hero") { DetailHero(row, today, model) }
    if (row.issues.isNotEmpty()) item("item_issues") {
        FoldLedgerCard(surfaceColor = FoldLedgerColors.TintAmberSoft) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldLedgerIconBadge(PreviewIconKey.ALERT, FoldLedgerTint.AMBER, size = 34.dp, iconSize = 17.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    LifecycleTitle(if (row.complete) "退款待核对" else "成本待核对")
                    LifecycleSmall(row.issues.joinToString("、") { it.label })
                }
            }
            if (LifecycleIssue.SALE_MISSING in row.issues) FoldLedgerSecondaryButton("补充出售所得", {
                model.openEnd(row)
                model.openBills(BillPurpose.SALE, row)
            }) else if (!row.complete) FoldLedgerSecondaryButton("查看关联", { model.linkedTab = true })
        }
    }
    if (portrait) item("item_columns") {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(Modifier.weight(.87f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                DetailStats(row, false)
                DetailBreakdown(row)
                DetailActions(row, model)
            }
            Column(Modifier.weight(1.13f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TimelineToolbar(row, model)
                if (model.linkedTab) row.links.take(6).forEach { LinkRow(row, it, model) }
                else row.events.asReversed().take(6).forEach { EventRow(it) }
                if ((if (model.linkedTab) row.links.size else row.events.size) > 6) {
                    // The remainder continues below both columns in the same lazy scroller.
                    LifecycleSmall("向下查看其余记录")
                }
            }
        }
    } else {
        item("item_stats") { DetailStats(row, true) }
        item("item_timeline_title") { TimelineToolbar(row, model) }
    }
    val skip = if (portrait) 6 else 0
    if (model.linkedTab) {
        if (row.links.isEmpty()) item("item_no_links") { LifecycleEmpty("暂无关联账单", null) }
        items(row.links.drop(skip), key = { "link-${it.source.id}" }, contentType = { "link" }) { LinkRow(row, it, model) }
    } else items(row.events.asReversed().drop(skip), key = { "event-${it.key}" }, contentType = { "event" }) { EventRow(it) }
    if (!portrait) {
        item("item_breakdown") { DetailBreakdown(row) }
        item("item_actions") { DetailActions(row, model) }
    }
}

@Composable
private fun DetailHero(row: LifecycleRecord, today: Long, model: LifecycleViewModel) {
    val photo = rememberLifecyclePhoto(row.item.id, row.hasPhoto, model)
    FoldLedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    LifecycleSmall(if (!row.complete) "已确认净成本" else if (row.active) "累计净成本" else "最终净成本")
                    ForecastAmount(row.net, if (row.net.abs().toString().length > 9) 28.sp else 42.sp, false)
                    LifecycleSmall(when {
                        row.net.signum() < 0 -> "回收金额超过投入"
                        row.refunds.signum() > 0 -> "已冲减退款 ${forecastMoney(row.refunds, false)}"
                        else -> "累计投入 ${forecastMoney(row.gross, false)}"
                    })
                }
                LifecyclePicture(row.item.icon, photo, 72.dp)
            }
            if (row.complete && row.events.any { it.amount != null }) LifecycleChart(row, today)
        }
    }
}

@Composable
private fun DetailStats(row: LifecycleRecord, horizontal: Boolean) {
    val due = row.daily?.let { forecastMoney(it, false) }?.let { "$it/天" } ?: "—"
    if (horizontal) Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        DetailStat("持有时间", row.days?.let { "$it 天" } ?: "—", Modifier.weight(1f))
        DetailStat(if (row.active) "每日持有成本" else "结算日均成本", due, Modifier.weight(1f))
    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DetailStat("持有时间", row.days?.let { "$it 天" } ?: "—")
        DetailStat(if (row.active) "每日持有成本" else "结算日均成本", due)
    }
}

@Composable
private fun DetailStat(title: String, value: String, modifier: Modifier = Modifier) {
    FoldLedgerCard(modifier) { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        LifecycleSmall(title)
        Text(value, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, fontSize = when { value.length > 11 -> 13.sp; value.length > 7 -> 17.sp; else -> 21.sp }, fontWeight = FontWeight.Bold, color = Ink.InkPrimary)
    } }
}

@Composable
private fun TimelineToolbar(row: LifecycleRecord, model: LifecycleViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        FoldLedgerSegmentedPill(listOf("时间线", "关联账单"), if (model.linkedTab) 1 else 0,
            { model.linkedTab = it == 1 }, Modifier.weight(1f), height = 48.dp, liquid = true)
        FoldLedgerIconAction(Icons.Rounded.Add, "关联账单", { model.openBills(BillPurpose.ATTACH, row) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailBreakdown(row: LifecycleRecord) {
    var expanded by rememberSaveable(row.item.id) { mutableStateOf(false) }
    FoldLedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FoldLedgerSelectionRow("费用构成与里程碑", expanded, { expanded = it }, kind = FoldLedgerSelectionKind.Disclosure)
            if (expanded) {
                val recovered = row.refunds + row.proceeds
                if (row.gross.signum() > 0) {
                    val remaining = (row.gross - recovered).max(BigInteger.ZERO)
                    FoldLedgerVisualBar(
                        segments = listOf(recovered.toFloat() to Ink.IncomeGreen, remaining.toFloat() to F.Actual),
                        height = 6.dp,
                        animationKey = row.item.id to recovered
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FoldLedgerMetricTile("投入", forecastMoney(row.gross, false), Modifier.weight(1f), dotColor = F.Actual)
                    FoldLedgerMetricTile("退款", forecastMoney(row.refunds, false), Modifier.weight(1f), dotColor = Ink.IncomeGreen)
                    FoldLedgerMetricTile("回血", forecastMoney(row.proceeds, false), Modifier.weight(1f), dotColor = FoldLedgerColors.AccentYellow)
                }
                val heldDays = row.days ?: 0
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(30, 100, 365, 730, 1000).forEach { mark ->
                        val reached = heldDays >= mark
                        FoldLedgerStatusPill(
                            text = "${mark}天",
                            tint = if (reached) FoldLedgerTint.GOLD else FoldLedgerTint.SLATE,
                            iconKey = if (reached) PreviewIconKey.CHECK_CIRCLE else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailActions(row: LifecycleRecord, model: LifecycleViewModel) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (!row.active) FoldLedgerSecondaryButton("恢复持有", { model.requestReopen(row) })
        FoldLedgerSecondaryButton(if (row.active) "结束持有" else "编辑结算", { model.openEnd(row) })
    }
}

@Composable
private fun LinkRow(row: LifecycleRecord, link: LifecycleLink, model: LifecycleViewModel) {
    FoldLedgerCard { LifecycleRow(onClick = { model.manage(row, link) }) {
        Column(Modifier.weight(1f)) {
            LifecycleTitle(link.bill?.title ?: "原账单缺失")
            LifecycleSmall(link.issue?.label ?: ItemCost.entries.firstOrNull { it.key == link.source.kind }?.label.orEmpty())
        }
        LifecycleTitle(forecastMoney(link.source.amountMinor.toBigInteger(), false), lines = 2)
    } }
}

@Composable
private fun EventRow(event: LifecycleEvent) {
    FoldLedgerCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val color = if ((event.amount ?: 0) < 0) Ink.IncomeGreen else F.Forecast
            Canvas(Modifier.size(10.dp).padding(top = 2.dp)) { drawCircle(color, style = Stroke(1.6.dp.toPx())) }
            Column(Modifier.weight(1f)) {
                LifecycleTitle(event.label)
                LifecycleSmall(listOf(dateLabel(event.day), event.note).filter(String::isNotEmpty).joinToString(" · "))
            }
            event.amount?.let { Text(forecastMoney(it.toBigInteger(), false), color = if (it < 0) Ink.IncomeGreen else Ink.InkPrimary,
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

private data class CurvePoint(val day: Long, val cost: BigInteger)

@Composable
private fun LifecycleChart(row: LifecycleRecord, today: Long) {
    val range = remember(row, today) {
        val byDay = row.events.filter { it.amount != null }.groupBy(LifecycleEvent::day).toSortedMap()
        val start = minOf(row.item.acquiredDay, byDay.firstKey())
        val end = maxOf(row.item.endDay ?: today, byDay.lastKey())
        var cost = BigInteger.ZERO
        val points = mutableListOf<CurvePoint>()
        if (start < byDay.firstKey()) points += CurvePoint(start, cost)
        for ((day, entries) in byDay) {
            cost += entries.fold(BigInteger.ZERO) { total, event -> total + requireNotNull(event.amount).toBigInteger() }
            points += CurvePoint(day, cost)
        }
        if (end > points.last().day) points += CurvePoint(end, cost)
        points
    }
    val low = range.minOf { it.cost }
    val high = range.maxOf { it.cost }
    val first = range.first().day
    val last = range.last().day
    var reading by rememberSaveable(row.item.id, last) { mutableStateOf<Long?>(null) }
    val picked = reading?.let { requested -> range.lastOrNull { it.day <= requested } }
    val line = F.Actual
    val fill = F.Band
    val grid = Ink.SubtleDivider
    Canvas(Modifier.fillMaxWidth().height(66.dp)
        .semantics { contentDescription = "净成本曲线 ${dateLabel(first)} 至 ${dateLabel(last)}，当前 ${forecastMoney(row.net, false)}" }
        .pointerInput(first, last) { detectTapGestures { p -> reading = first + ((last - first) * (p.x / size.width).coerceIn(0f, 1f)).toLong() } }) {
        val pad = 3.dp.toPx()
        val width = size.width - 2 * pad
        val height = size.height - 2 * pad
        fun x(day: Long) = pad + (day - first).toFloat() / (last - first).coerceAtLeast(1) * width
        fun y(amount: BigInteger) = if (high == low) size.height / 2 else pad + height *
            (1f - (((amount - low) * 1000.toBigInteger()) / (high - low)).toInt() / 1000f)
        for (t in listOf(0f, .5f, 1f)) drawLine(grid, Offset(pad, pad + height * t), Offset(size.width - pad, pad + height * t), 1.dp.toPx())
        val curve = Path().apply {
            moveTo(x(first), y(range.first().cost))
            range.zipWithNext().forEach { (previous, next) -> lineTo(x(next.day), y(previous.cost)); lineTo(x(next.day), y(next.cost)) }
            if (first == last) lineTo(size.width - pad, y(range.last().cost))
        }
        val endX = if (first == last) size.width - pad else x(last)
        val area = Path().apply { addPath(curve); lineTo(endX, size.height - pad); lineTo(pad, size.height - pad); close() }
        drawPath(area, fill)
        drawPath(curve, line, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (picked != null) drawCircle(line, 4.dp.toPx(), Offset(x(picked.day), y(picked.cost)))
        else drawCircle(line, 3.dp.toPx(), Offset(endX, y(range.last().cost)))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LifecycleSmall(if (picked == null) dateLabel(first) else "${dateLabel(picked.day)} · ${forecastMoney(picked.cost, false)}")
        LifecycleSmall(if (last == today && row.active) "今天" else dateLabel(last))
    }
}

@Composable internal fun LifecycleHeading(title: String, modifier: Modifier = Modifier) =
    Text(title, modifier, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink.InkPrimary)

@Composable internal fun LifecycleTitle(text: String, modifier: Modifier = Modifier, lines: Int = 2) =
    Text(text, modifier, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink.InkPrimary, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable internal fun LifecycleSmall(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontSize = 12.sp, color = Ink.InkSecondary)

@Composable internal fun LifecycleEmpty(title: String, detail: String?) = FoldLedgerCard {
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LifecyclePicture("shopping", null, 44.dp)
        LifecycleTitle(title)
        detail?.let { LifecycleSmall(it) }
    }
}

@Composable
internal fun LifecycleRow(selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).then(if (selected) Modifier.background(Ink.AccentYellowSoft) else Modifier)
        .foldInteractionLayer(source).clickable(source, indication = null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        content = content)
}

@Composable
internal fun LifecycleThumbnails(rows: List<LifecycleRecord>, model: LifecycleViewModel, size: Dp, limit: Int, pinned: List<String> = emptyList()) {
    val order = model.sort
    val visible = remember(rows, limit, pinned, order) { homeThumbnailRows(orderedItems(rows, order), limit, pinned) }
    Row(horizontalArrangement = Arrangement.spacedBy(size * -.19f), verticalAlignment = Alignment.CenterVertically) {
        visible.forEachIndexed { index, row ->
            key(row.item.id) {
                val photo = rememberLifecyclePhoto(row.item.id, row.hasPhoto, model)
                if (photo == null) {
                    CategoryIconView(row.item.icon, CategoryIconSlot.PRIMARY_GRID, row.item.name, iconSizeOverride = size)
                } else {
                    val tilt = if (visible.size == 1) 0f else if (index % 2 == 0) -5f else 4f
                    Image(photo, row.item.name, Modifier.size(size).graphicsLayer {
                        rotationZ = tilt
                        shape = FoldLedgerWorkspaceTokens.ControlShape
                        clip = true
                        shadowElevation = if (visible.size > 1) 2.dp.toPx() else 0f
                    }, contentScale = ContentScale.Fit)
                }
            }
        }
    }
}

@Composable
internal fun LifecyclePicture(icon: String, photo: ImageBitmap?, size: Dp) {
    Box(Modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius))
        .background(Ink.SoftRecessedBg), contentAlignment = Alignment.Center) {
        if (photo != null) Image(photo, "物品照片", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else CategoryIconView(icon, CategoryIconSlot.LEDGER_LIST, contentDescription = null, iconSizeOverride = size * .86f)
    }
}

@Composable
internal fun rememberLifecyclePhoto(id: String, enabled: Boolean, model: LifecycleViewModel): ImageBitmap? {
    if (!enabled) return null
    val bytes by remember(model, id) { model.photo(id) }.collectAsStateWithLifecycle(null)
    return decodeLifecyclePhoto(bytes)
}

@Composable
internal fun decodeLifecyclePhoto(bytes: ByteArray?): ImageBitmap? {
    val result by produceState<ImageBitmap?>(null, bytes) {
        value = withContext(Dispatchers.Default) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    }
    return result
}

internal fun dateLabel(day: Long): String = runCatching {
    LocalDate.ofEpochDay(day).toString().replace('-', '.')
}.getOrDefault("日期待核对")

@Composable
internal fun homePins(): List<String> {
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("home_items", 0)
    var ids by remember(prefs) { mutableStateOf(prefs.getString("pins", "").orEmpty()) }
    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, _ -> ids = p.getString("pins", "").orEmpty() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return ids.split('|').filter(String::isNotBlank)
}

@Composable
private fun HomePin(id: String, pins: List<String>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pinned = id in pins
    com.foldledger.app.ui.components.FoldLedgerIconAction(previewIcon(PreviewIconKey.PIN),
        if (pinned) "取消置顶" else "首页置顶", onClick = {
        val next = if (pinned) pins - id else (listOf(id) + pins).take(2)
        context.getSharedPreferences("home_items", 0).edit().putString("pins", next.joinToString("|")).apply()
    }, circular = true, iconSize = 22.dp,
        containerColor = if (pinned) Ink.AccentYellow else androidx.compose.ui.graphics.Color.Transparent)
}

private fun pinOrder(id: String, pins: List<String>) = pins.indexOf(id).takeIf { it >= 0 } ?: Int.MAX_VALUE

internal fun homeThumbnailRows(rows: List<LifecycleRecord>, limit: Int, pins: List<String>): List<LifecycleRecord> {
    return rows.sortedBy { pinOrder(it.item.id, pins) }.take(limit)
}
