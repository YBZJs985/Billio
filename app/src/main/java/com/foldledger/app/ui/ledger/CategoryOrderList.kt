package com.foldledger.app.ui.ledger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Space
import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.rememberPickerTick
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** 外层滚动视口信息，供非定高单栏排序列表在拖动时保持视口坐标并驱动外层滚动。 */
internal class CategoryParentScroll(
    val scrollState: ScrollState,
    var topInsetPx: Float = 0f,
    var bottomInsetPx: Float = 0f,
    var viewportTopInRoot: Float = 0f,
    var viewportHeightPx: Float = 0f
)

internal val LocalCategoryParentScroll = compositionLocalOf<CategoryParentScroll?> { null }

// 手指始终处于视口坐标系内，列表在手指下方滚动时通过 scroll - origin 精确映射槽位。
private class CategoryDrag(
    val id: Long,
    val start: Int,
    top: Float,
    val originInScroll: Float
) {
    var screenTop by mutableFloatStateOf(top)

    fun position(scroll: Int, pitch: Float, last: Int): Float =
        ((screenTop + scroll - originInScroll) / pitch).coerceIn(0f, last.toFloat())
}

@Composable
internal fun CategoryPrimaryOrderList(
    categories: List<PreviewCategory>,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    selectedId: Long? = null,
    rowTestTagPrefix: String = "category_primary_card_",
    useExternalScroll: Boolean = false,
    showSubArrow: Boolean = false,
    canClickRow: (PreviewCategory) -> Boolean = { true },
    onRowClick: ((PreviewCategory) -> Unit)? = null
) {
    val fonts = LocalPreviewFontSet.current
    val currentReorder by rememberUpdatedState(onReorder)
    val externalScroll = if (useExternalScroll) LocalCategoryParentScroll.current else null
    val ownScroll = rememberScrollState()
    val scroll = externalScroll?.scrollState ?: ownScroll
    val reduced = LocalReduceMotion.current
    val tick = rememberPickerTick()
    val rowHeight = 58.dp
    val pitch = with(LocalDensity.current) { rowHeight.roundToPx().toFloat() }

    // 异步持久化期间本地乐观保持松手顺序，防止回流前短暂弹回；集合变动或超时后以数据源为准。
    var pendingIds by remember { mutableStateOf<List<Long>?>(null) }
    val sourceIds = remember(categories) { categories.map { it.id } }
    LaunchedEffect(sourceIds) {
        val pending = pendingIds
        if (pending != null && (sourceIds == pending || sourceIds.toSet() != pending.toSet())) {
            pendingIds = null
        }
    }
    var drag by remember(pitch) { mutableStateOf<CategoryDrag?>(null) }
    var lastSourceIds by remember { mutableStateOf(sourceIds) }
    LaunchedEffect(pendingIds, drag) {
        if (pendingIds != null && drag == null) {
            delay(1500)
            pendingIds = null
        }
    }
    LaunchedEffect(sourceIds) {
        if (sourceIds != lastSourceIds) {
            lastSourceIds = sourceIds
            if (drag != null) drag = null
        }
    }
    val ordered = remember(categories, pendingIds) {
        val pending = pendingIds
        if (pending != null && pending.size == categories.size) {
            val byId = categories.associateBy { it.id }
            val mapped = pending.mapNotNull { byId[it] }
            if (mapped.size == categories.size) mapped else categories
        } else {
            categories
        }
    }

    var listTopInRoot by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(ordered)
    val target by remember(pitch, scroll) {
        derivedStateOf {
            val item = drag ?: return@derivedStateOf -1
            val last = latest.lastIndex
            if (last < 0) -1 else item.position(scroll.value, pitch, last).roundToInt()
        }
    }

    LaunchedEffect(sourceIds) {
        val activeId = drag?.id
        if (activeId != null && activeId !in sourceIds) {
            drag = null
        }
    }

    fun move(id: Long, to: Int) {
        val snapshot = latest
        val from = snapshot.indexOfFirst { it.id == id }
        if (from < 0 || to !in snapshot.indices || to == from) return
        val next = snapshot.toMutableList()
        val moved = next.removeAt(from)
        next.add(to, moved)
        val ids = next.map { it.id }
        pendingIds = ids
        currentReorder(ids)
    }

    LaunchedEffect(drag, externalScroll) {
        val item = drag ?: return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (drag === item) {
            val frame = withFrameNanos { it }
            val seconds = ((frame - previous) / 1_000_000_000f).coerceAtMost(.05f)
            previous = frame
            val viewportHeight = externalScroll?.viewportHeightPx ?: scroll.viewportSize.toFloat()
            if (viewportHeight <= 0f) continue
            val topBound = externalScroll?.topInsetPx ?: 0f
            val bottomBound = viewportHeight - (externalScroll?.bottomInsetPx ?: 0f)
            val edge = pitch * .65f
            val distance = when {
                item.screenTop < topBound + edge -> item.screenTop - (topBound + edge)
                else -> (item.screenTop + pitch + edge - bottomBound).coerceAtLeast(0f)
            }
            if (distance != 0f) {
                scroll.scrollBy(distance.coerceIn(-pitch, pitch) * 9f * seconds)
            }
        }
    }

    LaunchedEffect(target) {
        if (target >= 0) tick()
    }

    val containerModifier = modifier
        .fillMaxWidth()
        .then(if (externalScroll == null) Modifier.verticalScroll(ownScroll) else Modifier)
        .padding(vertical = 6.dp)
        .onGloballyPositioned { coords -> listTopInRoot = coords.positionInRoot().y }

    Column(containerModifier) {
        ordered.forEachIndexed { index, cat ->
            key(cat.id) {
                val active = drag?.takeIf { it.id == cat.id }
                val start = drag?.start ?: -1
                val slot = when {
                    active != null -> target.coerceIn(0, ordered.lastIndex)
                    drag != null && index > start && index <= target -> index - 1
                    drag != null && index < start && index >= target -> index + 1
                    else -> index
                }
                val isSelected = selectedId == cat.id
                // 绝对槽位坐标随 key 跨位置保留，仅在松手落位时写入新顺序。
                val position = remember { Animatable(index.toFloat()) }
                LaunchedEffect(active, slot, reduced, pitch) {
                    if (active != null) {
                        snapshotFlow { active.position(scroll.value, pitch, latest.lastIndex.coerceAtLeast(0)) }
                            .collect { position.snapTo(it) }
                    } else if (reduced) {
                        position.snapTo(slot.toFloat())
                    } else {
                        position.animateTo(slot.toFloat(), FoldLedgerMotion.emphasizedSpring())
                    }
                }
                val lift by animateFloatAsState(
                    targetValue = if (active != null) 1f else 0f,
                    animationSpec = if (reduced) snap() else FoldLedgerMotion.snappySpring(),
                    label = "category_drag_lift"
                )
                val iconKey = cat.iconKeyOverride ?: cat.icon.name.lowercase()
                val rowSource = remember(cat.id) { MutableInteractionSource() }
                val rowBg = when {
                    isSelected -> lerp(Colors.WarmSelectedWash, GlassPalette.panel, lift.coerceIn(0f, 1f))
                    lift > 0.001f -> GlassPalette.panel.copy(alpha = lift.coerceIn(0f, 1f))
                    else -> Color.Transparent
                }
                val clickEnabled = onRowClick != null && drag == null && canClickRow(cat)

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .zIndex(if (active != null) 2f else lift)
                        .graphicsLayer {
                            val top = active?.position(scroll.value, pitch, latest.lastIndex.coerceAtLeast(0))
                                ?: position.value
                            translationY = (top - index) * pitch
                            shape = Space.ControlShape
                            shadowElevation = 9.dp.toPx() * lift
                            scaleX = 1f - .018f * lift
                            scaleY = 1f + .04f * lift
                        }
                        .background(rowBg, Space.ControlShape)
                        .testTag(rowTestTagPrefix + cat.id)
                ) {
                    Row(
                        Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 点击区域仅覆盖左侧内容，与抓手平级，避免合并抓手语义与无障碍自定义操作。
                        Row(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .then(
                                    if (clickEnabled) {
                                        Modifier.clickable(
                                            interactionSource = rowSource,
                                            indication = null,
                                            role = if (selectedId != null) Role.Tab else Role.Button
                                        ) { onRowClick(cat) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(start = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CategoryIconView(
                                iconKey = iconKey,
                                slot = CategoryIconSlot.SUB_CATEGORY,
                                categoryLabel = cat.name,
                                iconSizeOverride = 28.dp
                            )
                            Text(
                                text = cat.name,
                                modifier = Modifier.weight(1f),
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = Colors.WarmInk
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (cat.subCategories.isNotEmpty() || selectedId != null) {
                                Text(
                                    text = "${cat.subCategories.size}",
                                    style = TextStyle(
                                        fontFamily = fonts.numeric,
                                        fontSize = 11.5.sp,
                                        color = Colors.WarmMutedInk,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                            if (showSubArrow && cat.subCategories.isNotEmpty()) {
                                Icon(
                                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                                    contentDescription = "排序${cat.name}的二级分类",
                                    tint = RedesignTokens.InkMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Box(
                            Modifier
                                .size(48.dp)
                                .testTag("category_drag_handle_${cat.id}")
                                .semantics {
                                    contentDescription = "拖动排序，${cat.name}"
                                    stateDescription = "第${index + 1}项，共${ordered.size}项"
                                    customActions = buildList {
                                        if (index > 0) {
                                            add(CustomAccessibilityAction("上移") { move(cat.id, index - 1); true })
                                        }
                                        if (index < ordered.lastIndex) {
                                            add(CustomAccessibilityAction("下移") { move(cat.id, index + 1); true })
                                        }
                                    }
                                }
                                .pointerInput(cat.id, pitch, externalScroll) {
                                    detectDragGestures(
                                        onDragStart = {
                                            val i = latest.indexOfFirst { it.id == cat.id }
                                            if (drag == null && i >= 0) {
                                                val topInScroll = if (externalScroll != null) {
                                                    listTopInRoot - externalScroll.viewportTopInRoot + i * pitch
                                                } else {
                                                    i * pitch - scroll.value
                                                }
                                                val origin = if (externalScroll != null) {
                                                    listTopInRoot - externalScroll.viewportTopInRoot + scroll.value
                                                } else {
                                                    0f
                                                }
                                                drag = CategoryDrag(cat.id, i, topInScroll, origin)
                                            }
                                        },
                                        onDragEnd = {
                                            val activeDrag = drag
                                            if (activeDrag?.id == cat.id) {
                                                val destination = target
                                                move(cat.id, destination)
                                                drag = null
                                            }
                                        },
                                        onDragCancel = {
                                            if (drag?.id == cat.id) drag = null
                                        }
                                    ) { change, delta ->
                                        if (drag?.id == cat.id) {
                                            change.consume()
                                            drag?.let { it.screenTop += delta.y }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val ink = if (active == null) Colors.WarmMutedInk else Colors.TintGoldInk
                            Canvas(Modifier.size(20.dp)) {
                                for (x in 0..1) {
                                    for (y in 0..2) {
                                        drawCircle(
                                            color = ink,
                                            radius = 1.45.dp.toPx(),
                                            center = Offset(
                                                size.width * (.35f + x * .3f),
                                                size.height * (.2f + y * .3f)
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (index < ordered.lastIndex && active == null) {
                        HorizontalDivider(
                            Modifier.align(Alignment.BottomCenter),
                            color = Colors.WarmLine,
                            thickness = Space.DividerThickness
                        )
                    }
                }
            }
        }
    }
}
