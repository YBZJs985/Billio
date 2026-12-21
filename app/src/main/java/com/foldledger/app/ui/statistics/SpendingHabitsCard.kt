package com.foldledger.app.ui.statistics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.SpendingHabits
import com.foldledger.app.core.database.dao.HabitGroup
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerDisclosureGlyph
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun SpendingHabitsCard(open: Boolean, onToggle: () -> Unit, habits: SpendingHabits?) {
    var byAmount by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val reduceMotion = LocalReduceMotion.current
    FoldLedgerCard {
        val preview = if (!open && habits != null && habits.count > 0) {
            "${habits.count}笔 · 均 ${currency(habits.average)}"
        } else null
        HabitSectionToggleRow(
            title = "消费习惯",
            statusLabel = if (open) "收起" else "展开",
            previewPill = preview,
            expanded = open,
            onToggle = onToggle
        )
        FoldLedgerDisclosure(visible = open) {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (habits == null) {
                    Text("读取中…", fontSize = 13.sp, color = RedesignTokens.InkSecondary)
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FoldLedgerMetricTile("总笔数", "${habits.count} 笔", Modifier.weight(1f), dotColor = FoldLedgerColors.TintBlueInk)
                        FoldLedgerMetricTile("笔均金额", currency(habits.average), Modifier.weight(1f), dotColor = FoldLedgerColors.AccentYellow)
                    }

                    if (habits.largest.isNotEmpty()) {
                        SectionTitle("单笔 Top ${habits.largest.size}")
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            habits.largest.forEachIndexed { idx, tx ->
                                val day = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.size(20.dp).clip(CircleShape).background(FoldLedgerColors.WarmAccentSoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary)
                                    }
                                    Text(
                                        text = tx.note.ifBlank { tx.merchant.orEmpty().ifBlank { day.toString() } },
                                        modifier = Modifier.weight(1f),
                                        fontSize = 13.sp,
                                        color = RedesignTokens.InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(currency(tx.amountMinor), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                                }
                            }
                        }
                    }

                    FoldLedgerSegmentedPill(
                        liquid = true,
                        options = listOf("金额", "星期", "时段"),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                            else fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) togetherWith
                                fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS))
                        },
                        label = "habit_distribution_tab"
                    ) { currentTab ->
                        when (currentTab) {
                            0 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SectionTitle("单笔区间")
                                    FoldLedgerSegmentedPill(listOf("笔数", "金额"), if (byAmount) 1 else 0, { byAmount = it == 1 }, Modifier.width(120.dp), liquid = true)
                                }
                                FrequencyRows(listOf("¥0–20", "¥20–100", "¥100–500", "¥500–2千", "≥ ¥2千"), habits.amounts, 0, byAmount)
                            }
                            1 -> FrequencyRows(listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日"), habits.weekdays, 40)
                            else -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val unknown = habits.hours.firstOrNull { it.groupId == 34 }?.entries ?: 0
                                HourlyHistogram(hours = habits.hours.filter { it.groupId < 34 })
                                if (unknown > 0) {
                                    Text("另 $unknown 笔无具体时刻", color = RedesignTokens.InkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitSectionToggleRow(
    title: String,
    statusLabel: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    previewPill: String? = null
) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.ControlRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
            .clip(shape)
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SectionTitle(title, Modifier.weight(1f))
        if (!previewPill.isNullOrBlank()) {
            FoldLedgerStatusPill(previewPill, FoldLedgerTint.SLATE)
        } else {
            Text(statusLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = RedesignTokens.InkSecondary)
        }
        FoldLedgerDisclosureGlyph(expanded)
    }
}

@Composable
private fun FrequencyRows(labels: List<String>, groups: List<HabitGroup>, firstId: Int, byAmount: Boolean = false) {
    val maximum = groups.maxOfOrNull { if (byAmount) it.amount else it.entries.toLong() }?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { index, label ->
            val group = groups.firstOrNull { it.groupId == index + firstId }
            val count = group?.entries ?: 0
            val amount = group?.amount ?: 0L
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, Modifier.width(68.dp), fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                Column(Modifier.weight(1f)) {
                    ProgressLine(((if (byAmount) amount else count.toLong()).toDouble() / maximum).toFloat())
                }
                Text(
                    text = if (byAmount) currency(amount) else "${count}笔",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = RedesignTokens.InkPrimary
                )
            }
        }
    }
}
