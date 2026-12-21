package com.foldledger.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.designsystem.GlassPalette
import java.time.LocalTime
import kotlinx.coroutines.launch
import kotlin.math.abs

// The highlight and the white glass share a single clip and rim instead of two nested shapes.
internal fun Modifier.timePickerGlass(shape: Shape, selected: Boolean): Modifier =
    if (selected) background(GlassPalette.selectedMist, shape).border(1.dp, GlassPalette.selectionRim, shape)
    else softGlass(shape)

/**
 * 精致 24 小时制双列惯性吸附滚轮时间选择器（仅小时与分钟，不显示秒数）。
 * 使用 rememberUpdatedState 与程序化滚动隔离标志，彻底避免双列并发滑动互相覆盖或点击回跳。
 */
@Composable
internal fun BillioWheelTimePickerContent(
    hour: Int,
    minute: Int,
    onTimeChange: (hour: Int, minute: Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = Workspace.WheelItemHeight,
    visibleCount: Int = Workspace.WheelVisibleItems
) {
    val tick = rememberPickerTick()
    val latestHour by rememberUpdatedState(hour.coerceIn(0, 23))
    val latestMinute by rememberUpdatedState(minute.coerceIn(0, 59))
    val latestOnTimeChange by rememberUpdatedState(onTimeChange)
    val totalHeight = itemHeight * visibleCount

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
            .testTag("billio_wheel_time_picker"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .height(itemHeight)
                .clip(Workspace.PillShape)
                .then(if (liquidPreview) Modifier.timePickerGlass(Workspace.PillShape, selected = true) else Modifier.background(Colors.WarmSoftSurface))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            TimeWheelColumn(
                count = 24,
                selectedIndex = latestHour,
                onSelectedChange = { nextHour ->
                    if (nextHour != latestHour) {
                        tick()
                        latestOnTimeChange(nextHour, latestMinute)
                    }
                },
                labelPrefix = "小时",
                itemHeight = itemHeight,
                visibleCount = visibleCount,
                modifier = Modifier
                    .width(92.dp)
                    .testTag("wheel_time_hour")
            )
            Text(
                text = ":",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Colors.WarmInk,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
            )
            TimeWheelColumn(
                count = 60,
                selectedIndex = latestMinute,
                onSelectedChange = { nextMinute ->
                    if (nextMinute != latestMinute) {
                        tick()
                        latestOnTimeChange(latestHour, nextMinute)
                    }
                },
                labelPrefix = "分钟",
                itemHeight = itemHeight,
                visibleCount = visibleCount,
                modifier = Modifier
                    .width(92.dp)
                    .testTag("wheel_time_minute")
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimeWheelColumn(
    count: Int,
    selectedIndex: Int,
    onSelectedChange: (Int) -> Unit,
    labelPrefix: String,
    itemHeight: Dp,
    visibleCount: Int,
    modifier: Modifier = Modifier
) {
    val paddingSlots = visibleCount / 2
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceIn(0, count - 1))
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current

    val latestSelected by rememberUpdatedState(selectedIndex.coerceIn(0, count - 1))
    val latestOnSelectedChange by rememberUpdatedState(onSelectedChange)
    var programmaticTarget by remember { mutableStateOf<Int?>(null) }

    val centeredIndex by remember(state, count, itemHeightPx) {
        derivedStateOf {
            val offsetSlot = if (itemHeightPx > 0f) {
                (state.firstVisibleItemScrollOffset / itemHeightPx + 0.5f).toInt()
            } else 0
            (state.firstVisibleItemIndex + offsetSlot).coerceIn(0, count - 1)
        }
    }

    LaunchedEffect(centeredIndex) {
        val target = programmaticTarget
        if (target != null) {
            if (centeredIndex == target) programmaticTarget = null
            return@LaunchedEffect
        }
        if (centeredIndex != latestSelected) {
            latestOnSelectedChange(centeredIndex)
        }
    }

    LaunchedEffect(selectedIndex) {
        if (!state.isScrollInProgress && programmaticTarget == null && centeredIndex != selectedIndex) {
            state.scrollToItem(selectedIndex.coerceIn(0, count - 1))
        }
    }

    LazyColumn(
        state = state,
        flingBehavior = fling,
        contentPadding = PaddingValues(vertical = itemHeight * paddingSlots),
        modifier = modifier
            .height(itemHeight * visibleCount)
            .flScrollEdgeEffect(
                listState = state,
                sides = FLScrollEdgeSides.Vertical,
                fadeDistance = itemHeight * 1.05f,
                blurRadius = 7.dp,
                enableBlur = true
            )
            .semantics {
                contentDescription = "$labelPrefix ${selectedIndex.toString().padStart(2, '0')}"
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items(count = count, key = { it }) { index ->
            val distance = abs(index - centeredIndex)
            val alphaValue = when (distance) {
                0 -> 1f
                1 -> 0.48f
                else -> 0.2f
            }
            val scaleValue = when (distance) {
                0 -> 1f
                1 -> 0.9f
                else -> 0.82f
            }
            val text = index.toString().padStart(2, '0')
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clickable(
                        interactionSource = remember(index) { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            programmaticTarget = index
                            latestOnSelectedChange(index)
                            scope.launch {
                                try {
                                    if (reduceMotion) state.scrollToItem(index)
                                    else state.animateScrollToItem(index)
                                } finally {
                                    if (programmaticTarget == index) programmaticTarget = null
                                }
                            }
                        }
                    )
                    .graphicsLayer {
                        alpha = alphaValue
                        scaleX = scaleValue
                        scaleY = scaleValue
                    }
                    .testTag("wheel_${labelPrefix}_$text"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    fontSize = if (distance == 0) 24.sp else 19.sp,
                    fontWeight = if (distance == 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (distance == 0) Colors.WarmInk else Colors.WarmMutedInk,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

/**
 * 居中弹出的滚轮式时间选择器弹窗（支持取消不修改原时间与确认应用，重开时自动同步为 initial）。
 */
@Composable
internal fun BillioWheelTimePickerDialog(
    title: String,
    initial: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true,
    embedded: Boolean = false
) {
    var draftHour by rememberSaveable(initial) { mutableIntStateOf(initial.hour) }
    var draftMinute by rememberSaveable(initial) { mutableIntStateOf(initial.minute) }
    LaunchedEffect(open, initial) {
        if (open) {
            draftHour = initial.hour
            draftMinute = initial.minute
        }
    }
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.CONFIRMATION,
        open = open,
        embedded = embedded,
        placement = OverlayPlacement.CENTER
    ) {
        FoldLedgerModalHeader(
            title = title,
            subtitle = "${draftHour.toString().padStart(2, '0')}:${draftMinute.toString().padStart(2, '0')}",
            onClose = onDismiss
        )
        BillioWheelTimePickerContent(
            hour = draftHour,
            minute = draftMinute,
            onTimeChange = { h, m ->
                draftHour = h
                draftMinute = m
            }
        )
        FoldLedgerPanelActions(showTopDivider = true) {
            FoldLedgerSecondaryButton(
                text = "取消",
                onClick = { if (open) onDismiss() },
                modifier = Modifier.weight(1f)
            )
            FoldLedgerPrimaryButton(
                text = "确定",
                onClick = { if (open) onConfirm(LocalTime.of(draftHour, draftMinute)) },
                enabled = open,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
