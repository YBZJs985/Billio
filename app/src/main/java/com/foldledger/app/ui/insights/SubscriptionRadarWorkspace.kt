package com.foldledger.app.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.designpreview.PreviewIconKey
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.foldledger.app.core.designsystem.FLRadarVisual
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.ui.subscriptions.SubscriptionBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.subscriptions.RadarEntry
import com.foldledger.app.core.data.subscriptions.SubscriptionRadarRepository
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectField
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SubscriptionRadarWorkspace(repository: SubscriptionRadarRepository, spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance, today: LocalDate,
    brands: SubscriptionBrandRegistry, images: SubscriptionCustomImageStore, onBack: () -> Unit, onSubscriptions: (Long?) -> Unit) {
    val snapshot by remember(today) { repository.observe(today) }.collectAsStateWithLifecycle(null)
    val data = snapshot
    var entryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var mode by rememberSaveable { mutableStateOf("detail") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var paidPage by rememberSaveable { mutableIntStateOf(0) }
    var duplicate by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = data?.entries?.firstOrNull { it.subscription.id == entryId }
    fun select(id: Long) { entryId = id; mode = "detail"; paidPage = 0 }
    val overview: LazyListScope.() -> Unit = {
        val future = data?.due.orEmpty().filterNot { it.pending }
        val next = future.minByOrNull { it.day }
        if (next != null) item("next") {
            FoldLedgerCard(surfaceColor = FLRadarVisual.Indigo, onClick = { select(next.subscription.id) }) {
                val sub = next.subscription
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                    Column(Modifier.weight(1f)) {
                        Text("预计续费 · ${next.day.monthValue} 月 ${next.day.dayOfMonth} 日", color = FLRadarVisual.Date)
                        Text(sub.name, color = FLRadarVisual.Paper, style = MaterialTheme.typography.headlineSmall)
                    }
                    SubscriptionBadge(sub.iconSourceType, sub.brandId, sub.customImageId, sub.iconKey, sub.name, brands, images, 72.dp)
                }
                val amount = MoneyFormatter.formatDisplay(sub.expectedMinor)
                Text(amount, color = FLRadarVisual.Paper, fontWeight = FontWeight.Bold,
                    style = if (amount.length <= 12) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge)
                val points = remember(future) { future.groupBy { it.day }.mapValues { group -> group.value.sumMinorOf { it.subscription.expectedMinor } } }
                val peak = points.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                Canvas(Modifier.fillMaxWidth().height(84.dp)) {
                    val y = size.height - 5.dp.toPx()
                    drawLine(FLRadarVisual.Paper.copy(alpha = .45f), Offset(0f,y), Offset(size.width,y), 1.dp.toPx())
                    repeat(3) { i ->
                        val x = size.width * (i + 1) / 4f
                        drawLine(FLRadarVisual.Paper.copy(alpha = .18f), Offset(x,0f), Offset(x,y), 1.dp.toPx())
                    }
                    points.forEach { (date, value) ->
                        val x = 4.dp.toPx() + (size.width - 8.dp.toPx()) * (date.toEpochDay() - today.toEpochDay()) / 89f
                        val top = Offset(x, y - (y - 5.dp.toPx()) * (value.toFloat() / peak))
                        drawLine(FLRadarVisual.Marker, Offset(x,y), top, 2.dp.toPx())
                        if (value == peak) drawCircle(FLRadarVisual.Marker.copy(alpha = .24f), 9.dp.toPx(), top)
                        drawCircle(FLRadarVisual.Marker, if (value == peak) 5.dp.toPx() else 3.dp.toPx(), top)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("今天", color = FLRadarVisual.Paper)
                    Text("第 90 天", color = FLRadarVisual.Paper)
                }
            }
        }
        // The first key must survive the asynchronous load. Otherwise LazyColumn
        // anchors to the old summary and scrolls the next payment offscreen.
        item(if (next == null) "next" else "funding") {
            FoldLedgerCard {
                if (data == null) FoldLedgerBody("正在读取订阅…", secondary = true)
                else if (data.costs.activeCount == 0) InsightEmpty("暂无有效订阅")
                else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                        Column(Modifier.weight(1f)) {
                            FoldLedgerBody("未来 90 天预计", secondary = true)
                            Text(MoneyFormatter.formatDisplay(data.futureMinor), color = FLRadarVisual.Indigo,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        if (data.pendingMinor > 0L) Column(Modifier.weight(1f)) {
                            FoldLedgerBody("待确认", secondary = true)
                            Text(MoneyFormatter.formatDisplay(data.pendingMinor), style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold, color = com.foldledger.app.ui.designpreview.redesign.RedesignTokens.InkPrimary)
                        }
                    }
                    data.peak?.takeIf { it.second > 0L }?.let { (month, amount) ->
                        FoldLedgerBody("${month.monthValue} 月预计最多 · ${MoneyFormatter.formatDisplay(amount)}", secondary = true)
                    }
                    var more by rememberSaveable { mutableStateOf(false) }
                    com.foldledger.app.ui.components.FoldLedgerTextAction(if (more) "收起折算" else "按月 / 年折算", { more = !more })
                    if (more) FoldLedgerBody("月等效 ${MoneyFormatter.formatDisplay(data.costs.monthlyEquivalentMinor)}  ·  年等效 ${MoneyFormatter.formatDisplay(data.costs.expectedAnnualMinor)}", secondary = true)
                }
                FoldLedgerSecondaryButton("查看订阅", { onSubscriptions(null) }, Modifier.fillMaxWidth())
            }
        }
    }
    val details: LazyListScope.() -> Unit = {
        if (data != null && data.due.isNotEmpty()) {
            val currentPage = page.coerceAtMost((data.due.size - 1) / 20)
            item("schedule") {
                FoldLedgerCard {
                    FoldLedgerBody("续费日程")
                    data.due.drop(currentPage * 20).take(20).forEach { due ->
                        val sub = due.subscription
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
                            SubscriptionBadge(sub.iconSourceType, sub.brandId, sub.customImageId, sub.iconKey, sub.name, brands, images)
                            InsightRow("${due.day.monthValue}/${due.day.dayOfMonth}  ${sub.name}",
                                MoneyFormatter.formatDisplay(sub.expectedMinor) + if (due.pending) " · 待确认" else "",
                                { select(sub.id) }, Modifier.weight(1f), stacked = true)
                        }
                    }
                    if (currentPage > 0 || (currentPage + 1) * 20 < data.due.size) {
                        FoldLedgerPanelActions {
                            FoldLedgerSecondaryButton("上一页", { page = currentPage - 1 }, enabled = currentPage > 0)
                            FoldLedgerSecondaryButton("下一页", { page = currentPage + 1 }, enabled = (currentPage + 1) * 20 < data.due.size)
                        }
                    }
                }
            }
        }
        if (data != null && data.duplicates.isNotEmpty()) item("duplicates") {
            FoldLedgerCard {
                FoldLedgerBody("可能重复")
                data.duplicates.forEachIndexed { index, group ->
                    InsightRow(group.evidence, "${group.subscriptions.size} 项 · ${group.subscriptions.first().name}",
                        { duplicate = index }, Modifier.fillMaxWidth(), stacked = false)
                }
            }
        }
        if (data != null && data.entries.isNotEmpty()) {
            item("entries-card") {
                FoldLedgerCard {
                    FoldLedgerBody("使用与价格 (${data.entries.size})", secondary = true)
                    data.entries.forEachIndexed { idx, entry ->
                        InsightRow(entry.subscription.name, usageLabel(entry.usage), { select(entry.subscription.id) },
                            Modifier.fillMaxWidth(), stacked = false)
                        if (idx < data.entries.lastIndex) {
                            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                        }
                    }
                }
            }
        }
    }
    InsightWorkspace(spec, clearance, "订阅雷达", onBack, overview = overview, details = details)

    FoldLedgerRetainedOverlay(duplicate?.let { data?.duplicates?.getOrNull(it) }) { group, open ->
        FoldLedgerBottomSheet(group.evidence, onDismiss = { duplicate = null }, open = open) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FoldLedgerWorkspaceTokens.TileShape)
                    .background(FoldLedgerColors.SheetSurface)
                    .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                group.subscriptions.forEachIndexed { idx, sub ->
                    FoldLedgerDetailRow(
                        title = sub.name,
                        value = MoneyFormatter.formatDisplay(sub.expectedMinor),
                        iconKey = PreviewIconKey.SUBSCRIPTIONS,
                        tint = FoldLedgerTint.VIOLET,
                        onClick = { duplicate = null; select(sub.id) }
                    )
                    if (idx < group.subscriptions.lastIndex) {
                        HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                    }
                }
            }
        }
    }
    FoldLedgerRetainedOverlay(selected) { entry, open ->
        when (mode) {
            "edit" -> UsageEditor(entry, repository, open) { mode = "detail" }
            "history" -> FoldLedgerBottomSheet("实付历史", onDismiss = { mode = "detail" }, open = open, size = OverlaySize.FORM) {
                if (entry.history.isEmpty()) FoldLedgerBody("暂无实付记录", secondary = true)
                val max = ((entry.history.size - 1).coerceAtLeast(0)) / 30
                val current = paidPage.coerceAtMost(max)
                val slice = entry.history.asReversed().drop(current * 30).take(30)
                if (slice.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(FoldLedgerWorkspaceTokens.TileShape)
                            .background(FoldLedgerColors.SheetSurface)
                            .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        slice.forEachIndexed { idx, payment ->
                            val date = LocalDate.ofEpochDay(requireNotNull(payment.renewal.paidDay))
                            FoldLedgerDetailRow(
                                title = date.toString(),
                                subtitle = if (payment.net != payment.paid) "净 ${MoneyFormatter.formatDisplay(payment.net)}" else null,
                                value = MoneyFormatter.formatDisplay(payment.paid),
                                iconKey = PreviewIconKey.SUBSCRIPTIONS,
                                tint = FoldLedgerTint.VIOLET
                            )
                            if (idx < slice.lastIndex) {
                                HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                            }
                        }
                    }
                }
                if (max > 0) FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("上一页", { paidPage = current - 1 }, enabled = current > 0)
                    FoldLedgerSecondaryButton("下一页", { paidPage = current + 1 }, enabled = current < max)
                }
            }
            else -> FoldLedgerBottomSheet(entry.subscription.name, onDismiss = { entryId = null }, open = open, size = OverlaySize.FORM) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(FoldLedgerWorkspaceTokens.TileShape)
                        .background(FoldLedgerColors.SubtleRowSurface)
                        .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("预计每期", fontSize = 11.5.sp, color = RedesignTokens.InkMuted)
                        Text(MoneyFormatter.formatDisplay(entry.subscription.expectedMinor), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = RedesignTokens.InkPrimary)
                    }
                    entry.price?.let { compare ->
                        val delta = compare.latest.paid - compare.earlier.paid
                        FoldLedgerStatusPill(
                            text = when {
                                delta > 0L -> "涨价 +${MoneyFormatter.formatDisplay(delta)}"
                                delta < 0L -> "降价 ${MoneyFormatter.formatDisplay(-delta)}"
                                else -> "价格稳定"
                            },
                            tint = when {
                                delta > 0L -> FoldLedgerTint.CORAL
                                delta < 0L -> FoldLedgerTint.GREEN
                                else -> FoldLedgerTint.SLATE
                            }
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(FoldLedgerWorkspaceTokens.TileShape)
                        .background(FoldLedgerColors.SheetSurface)
                        .border(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.CardBorderLight, FoldLedgerWorkspaceTokens.TileShape)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    FoldLedgerDetailRow(
                        title = "长期实付",
                        value = if (entry.history.isEmpty()) "暂无" else MoneyFormatter.formatDisplay(entry.history.sumMinorOf { it.paid }),
                        iconKey = PreviewIconKey.STATS,
                        tint = FoldLedgerTint.BLUE,
                        onClick = { mode = "history" }
                    )
                    HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                    FoldLedgerDetailRow(
                        title = "使用频次",
                        value = usageLabel(entry.usage),
                        pillText = if (entry.usage?.low == true) "低频" else null,
                        pillTint = FoldLedgerTint.AMBER,
                        iconKey = PreviewIconKey.CLOCK,
                        tint = FoldLedgerTint.VIOLET,
                        onClick = { mode = "edit" }
                    )
                }
                FoldLedgerSecondaryButton("前往订阅管理", { onSubscriptions(entry.subscription.id) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun UsageEditor(entry: RadarEntry, repository: SubscriptionRadarRepository, open: Boolean, onDismiss: () -> Unit) {
    var count by rememberSaveable { mutableStateOf(entry.usage?.count?.toString().orEmpty()) }
    var days by rememberSaveable { mutableStateOf(entry.usage?.days?.toString().orEmpty()) }
    var low by rememberSaveable { mutableStateOf(entry.usage?.low ?: false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    FoldLedgerBottomSheet("记录使用情况", onDismiss = { if (!busy) onDismiss() }, open = open, size = OverlaySize.FORM, footerContent = {
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton("返回", onDismiss, enabled = !busy)
            FoldLedgerPrimaryButton("保存记录", {
                val visits = count.trim().toIntOrNull()
                val span = days.trim().toIntOrNull()
                if ((count.isNotBlank() && visits == null) || (days.isNotBlank() && span == null)) {
                    error = "使用次数和观察天数须为整数。"
                    return@FoldLedgerPrimaryButton
                }
                if (busy) return@FoldLedgerPrimaryButton
                busy = true
                scope.launch {
                    try { repository.saveUsage(SubscriptionUsageNote(entry.subscription.id, visits, span, low)); onDismiss() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { error = failure.message ?: "暂未保存，请重试" }
                    finally { busy = false }
                }
            }, Modifier.weight(1f), enabled = !busy)
        }
    }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
            FoldLedgerInputField(count, { count = it }, Modifier.weight(1f), label = "使用次数（可选）", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            FoldLedgerInputField(days, { days = it }, Modifier.weight(1f), label = "观察天数（可选）", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        FoldLedgerSelectionRow("主动标记低使用", low, { low = it })
        error?.let { FoldLedgerBody(it) }
    }
}

private fun usageLabel(note: SubscriptionUsageNote?): String = when {
    note == null -> "未记录"
    note.count != null -> "${note.count}次 / ${note.days}天"
    note.low -> "低频"
    else -> "未记录"
}
