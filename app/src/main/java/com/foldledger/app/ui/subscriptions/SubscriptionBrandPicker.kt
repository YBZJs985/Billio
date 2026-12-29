package com.foldledger.app.ui.subscriptions

import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.foldConcentricSelection
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandTemplate
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.SubscriptionStatusTokens
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer

/**
 * 新增/编辑订阅第一步：品牌选择区（自定义入口 / 我的常用+置顶 / 热门推荐 / 全部服务分组+搜索）。
 */
@Composable
internal fun SubscriptionBrandPicker(
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    brandUsage: List<SubscriptionBrandUsageEntity>,
    selectedBrandId: String,
    isCustomMode: Boolean,
    subscriptionCountsByBrand: Map<String, Int>,
    onPickCustom: () -> Unit,
    onPickBrand: (SubscriptionBrandTemplate) -> Unit,
    onTogglePin: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    var activeGroup by rememberSaveable { mutableStateOf("all") }
    val pinnedIds = remember(brandUsage) {
        brandUsage.asSequence().filter { it.pinned }.map { it.brandId }.toSet()
    }
    val frequentBrands = remember(brandUsage, brandRegistry) {
        brandRegistry.sortFrequent(brandUsage, limit = 8)
    }
    val popularBrands = remember(brandRegistry) {
        brandRegistry.popularBrands
    }
    val filteredBrands = remember(query, activeGroup, brandRegistry) {
        brandRegistry.search(query = query, groupId = if (query.isBlank()) activeGroup else null)
    }
    val feedback = LocalFeedbackController.current
    val view = LocalView.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FoldLedgerInputField(
            value = query,
            onValueChange = { query = it.take(40) },
            placeholder = "搜索服务名、英文或缩写（如 gpt / b站 / 88vip）",
            leadingContent = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = FoldLedgerColors.InkMuted,
                    modifier = Modifier.size(16.dp)
                )
            },
            textFieldModifier = Modifier.testTag("subscription_brand_search"),
            modifier = Modifier.fillMaxWidth()
        )

        CustomBrandEntryRow(
            selected = isCustomMode,
            onClick = {
                feedback?.perform(view, FeedbackCue.Tick)
                onPickCustom()
            }
        )

        if (query.isNotBlank()) {
            BrandSectionHeader("搜索结果", "${filteredBrands.size} 项")
            if (filteredBrands.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius))
                        .background(FoldLedgerColors.SoftRecessedBg)
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "未找到“$query”，点击上方「自定义订阅」即可直接创建。",
                        fontSize = 13.sp,
                        color = FoldLedgerColors.InkSecondary
                    )
                }
            } else {
                BrandTemplateGrid(
                    items = filteredBrands,
                    brandRegistry = brandRegistry,
                    customImageStore = customImageStore,
                    selectedBrandId = selectedBrandId,
                    isCustomMode = isCustomMode,
                    pinnedIds = pinnedIds,
                    counts = subscriptionCountsByBrand,
                    showPinButton = true,
                    onPick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        onPickBrand(it)
                    },
                    onTogglePin = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        onTogglePin(it)
                    }
                )
            }
            return@Column
        }

        if (frequentBrands.isNotEmpty()) {
            BrandSectionHeader("我的常用", "置顶与高频优先")
            BrandTemplateGrid(
                items = frequentBrands,
                brandRegistry = brandRegistry,
                customImageStore = customImageStore,
                selectedBrandId = selectedBrandId,
                isCustomMode = isCustomMode,
                pinnedIds = pinnedIds,
                counts = subscriptionCountsByBrand,
                showPinButton = true,
                onPick = {
                    feedback?.perform(view, FeedbackCue.Tick)
                    onPickBrand(it)
                },
                onTogglePin = {
                    feedback?.perform(view, FeedbackCue.Tick)
                    onTogglePin(it)
                }
            )
        }

        if (popularBrands.isNotEmpty()) {
            BrandSectionHeader("热门推荐", "${popularBrands.size} 项")
            BrandTemplateGrid(
                items = popularBrands,
                brandRegistry = brandRegistry,
                customImageStore = customImageStore,
                selectedBrandId = selectedBrandId,
                isCustomMode = isCustomMode,
                pinnedIds = pinnedIds,
                counts = subscriptionCountsByBrand,
                showPinButton = true,
                onPick = {
                    feedback?.perform(view, FeedbackCue.Tick)
                    onPickBrand(it)
                },
                onTogglePin = {
                    feedback?.perform(view, FeedbackCue.Tick)
                    onTogglePin(it)
                }
            )
        }

        BrandSectionHeader("全部服务", "${filteredBrands.size} 项")
        val groupRowState = rememberLazyListState()
        LazyRow(
            state = groupRowState,
            modifier = Modifier
                .fillMaxWidth()
                .flHorizontalScrollEdgeEffect(groupRowState),
            contentPadding = PaddingValues(end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "all") {
                SubscriptionFilterChip(
                    label = "全部",
                    count = brandRegistry.brands.size,
                    selected = activeGroup == "all",
                    onClick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        activeGroup = "all"
                    }
                )
            }
            items(brandRegistry.groups, key = { it.id }) { group ->
                SubscriptionFilterChip(
                    label = group.label,
                    count = null,
                    selected = activeGroup == group.id,
                    onClick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        activeGroup = group.id
                    }
                )
            }
        }
        BrandTemplateGrid(
            items = filteredBrands,
            brandRegistry = brandRegistry,
            customImageStore = customImageStore,
            selectedBrandId = selectedBrandId,
            isCustomMode = isCustomMode,
            pinnedIds = pinnedIds,
            counts = subscriptionCountsByBrand,
            showPinButton = true,
            onPick = {
                feedback?.perform(view, FeedbackCue.Tick)
                onPickBrand(it)
            },
            onTogglePin = {
                feedback?.perform(view, FeedbackCue.Tick)
                onTogglePin(it)
            }
        )
    }
}

@Composable
private fun CustomBrandEntryRow(
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .previewPress(source)
            .then(if (liquidPreview) Modifier.neutralControl(shape, selected)
                else Modifier.foldConcentricSelection(selected, shape, idle = FoldLedgerColors.PillSurface))
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .testTag("subscription_custom_entry")
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) FoldLedgerColors.PillSurface else FoldLedgerColors.AccentYellow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = FoldLedgerColors.InkPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "自定义订阅",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = FoldLedgerColors.InkPrimary
            )
            Text(
                text = "自由输入名称，可选 3D 图标或本地图片",
                fontSize = 11.sp,
                color = FoldLedgerColors.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            SubscriptionStatusPill("当前使用", SubscriptionPillTone.TODAY)
        }
    }
}

@Composable
private fun BrandSectionHeader(title: String, hint: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = FoldLedgerColors.InkPrimary
        )
        Text(
            text = hint,
            fontSize = 11.sp,
            color = FoldLedgerColors.InkMuted
        )
    }
}

@Composable
private fun BrandTemplateGrid(
    items: List<SubscriptionBrandTemplate>,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    selectedBrandId: String,
    isCustomMode: Boolean,
    pinnedIds: Set<String>,
    counts: Map<String, Int>,
    showPinButton: Boolean,
    onPick: (SubscriptionBrandTemplate) -> Unit,
    onTogglePin: (String) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = when {
            maxWidth >= 500.dp -> 4
            maxWidth >= 320.dp -> 3
            else -> 2
        }
        val rows = remember(items, cols) { items.chunked(cols) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { tpl ->
                        BrandTile(
                            tpl = tpl,
                            brandRegistry = brandRegistry,
                            customImageStore = customImageStore,
                            selected = !isCustomMode && selectedBrandId == tpl.id,
                            pinned = tpl.id in pinnedIds,
                            existingCount = counts[tpl.id] ?: 0,
                            showPinButton = showPinButton,
                            onPick = { onPick(tpl) },
                            onTogglePin = { onTogglePin(tpl.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandTile(
    tpl: SubscriptionBrandTemplate,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    selected: Boolean,
    pinned: Boolean,
    existingCount: Int,
    showPinButton: Boolean,
    onPick: () -> Unit,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 96.dp)
            .previewPress(source)
            .then(if (liquidPreview) Modifier.neutralControl(shape, selected)
                else Modifier.foldConcentricSelection(selected, shape, idle = FoldLedgerColors.PillSurface))
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onPick)
            .testTag("brand_tile_${tpl.id}")
            .padding(horizontal = 8.dp, vertical = 9.dp)
    ) {
        if (showPinButton) {
            val pinSource = remember(tpl.id) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .clip(CircleShape)
                    .foldInteractionLayer(pinSource)
                    .clickable(pinSource, indication = null, role = Role.Button, onClick = onTogglePin)
                    .semantics { contentDescription = if (pinned) "取消置顶 ${tpl.name}" else "置顶 ${tpl.name}" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = when {
                        pinned && selected -> FoldLedgerColors.TintGoldInk
                        pinned -> FoldLedgerColors.AccentYellowPressed
                        selected -> FoldLedgerColors.InkSecondary.copy(alpha = 0.55f)
                        else -> FoldLedgerColors.InkMuted.copy(alpha = 0.45f)
                    },
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Spacer(Modifier.height(2.dp))
            SubscriptionBadge(
                iconSourceType = SubscriptionIconSource.BRAND.name,
                brandId = tpl.id,
                customImageId = "",
                fallbackIconKey = "membership",
                label = tpl.name,
                brandRegistry = brandRegistry,
                customImageStore = customImageStore,
                size = 36.dp
            )
            Text(
                text = tpl.name,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = FoldLedgerColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (existingCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(SubscriptionStatusTokens.okBadgeSurface)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "已建 $existingCount",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SubscriptionStatusTokens.okBadgeInk,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
