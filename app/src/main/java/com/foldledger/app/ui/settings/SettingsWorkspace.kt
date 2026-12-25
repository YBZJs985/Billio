package com.foldledger.app.ui.settings

import com.foldledger.app.core.designsystem.FoldLedgerColors

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import com.foldledger.app.ui.insights.LocalInsightBackEnabled
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import com.foldledger.app.ui.ledger.CategoryParentScroll
import com.foldledger.app.ui.ledger.LocalCategoryParentScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.settingsSurface
import com.foldledger.app.ui.components.sectionRule
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.NavigationChromeType
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FLTopChromeEdgeBackdrop
import com.foldledger.app.ui.components.FoldLedgerDestinationMotion
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.runway.LocalFusion
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTabletPageHeader
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

@Composable
internal fun SettingsWorkspace(
    backRequest: Int = 0,
    onAiVisibilityChange: (Boolean) -> Unit = {},
    callbacks: SettingsWorkspaceCallbacks,
    topCutoutClearance: LocalizedCutoutClearance,
    modifier: Modifier = Modifier
) {
    val spec = callbacks.spec
    val fonts = LocalPreviewFontSet.current
    val hPad = RedesignSpacing.OuterHorizontal
    val vPad = RedesignSpacing.OuterVertical
    val navBottomInset = if (spec.navigationChrome != NavigationChromeType.BOTTOM_BAR) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }
    val bottomOverlay = LocalFLBottomBarHeight.current
    val hasFloatingBottom = LocalFLHasBottomNavChrome.current && spec.navigationChrome == NavigationChromeType.BOTTOM_BAR
    val effectiveBottomInset = maxOf(navBottomInset, bottomOverlay)
    val bottomEdgeOcclusion = flEffectiveBottomEdgeOcclusion(effectiveBottomInset, hasFloatingBottom)
    val bottomPad = vPad + effectiveBottomInset
    val density = LocalDensity.current
    val edgeFadeDistance = if (hasFloatingBottom) {
        FLScrollEdgeTokens.Default.bottomNavFadeDistance
    } else {
        FLScrollEdgeTokens.Default.topChromeFadeDistance
    }
    val headerModifier = Modifier.padding(
        start = topCutoutClearance.startDp.dp,
        end = topCutoutClearance.endDp.dp
    )
    var selectedSectionName by rememberSaveable { mutableStateOf(SettingsSection.CATEGORIES.name) }
    var showCompactDetail by rememberSaveable { mutableStateOf(false) }
    var handled by remember { androidx.compose.runtime.mutableIntStateOf(backRequest) }
    LaunchedEffect(backRequest) {
        if (handled != backRequest) {
            handled = backRequest
            showCompactDetail = false
        }
    }
    val selectedSection = rememberSectionByName(selectedSectionName)
    val aiVisible = selectedSection == SettingsSection.AI && (spec.isDualPane || showCompactDetail)
    androidx.compose.runtime.DisposableEffect(aiVisible) {
        onAiVisibilityChange(aiVisible)
        onDispose { onAiVisibilityChange(false) }
    }
    val stateHolder = rememberSaveableStateHolder()

    LaunchedEffect(callbacks.requestedSection) {
        val target = callbacks.requestedSection ?: return@LaunchedEffect
        if (target == SettingsSection.DATA) {
            callbacks.onOpenDataManagement()
        } else {
            selectedSectionName = target.name
            showCompactDetail = true
        }
        callbacks.onRequestedSectionHandled()
    }

    // P1 内屏横屏：左（设置目录）+ 中（详情面板）与右（侧边导航栏）三板块顶底严格齐平，彻底消除阶梯错位
    if (spec.isDualPane) {
        val alignedTopPad = vPad + topCutoutClearance.topDp.dp
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = hPad)
                .testTag("settings_dual_workspace")
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
            ) {
                stateHolder.SaveableStateProvider("dual_directory") {
                    val dirScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .weight(0.35f)
                            .fillMaxHeight()
                            .sectionRule(right = true, inset = alignedTopPad)
                            .padding(end = 10.dp)
                            .flScrollEdgeEffect(
                                scrollState = dirScroll,
                                sides = FLScrollEdgeSides.BottomOnly,
                                fadeDistance = edgeFadeDistance,
                                bottomOccludedPadding = bottomEdgeOcclusion
                            )
                            .verticalScroll(dirScroll)
                            .padding(top = alignedTopPad, bottom = bottomPad)
                            .testTag("settings_dual_directory"),
                        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
                    ) {
                        SettingsDirectoryGroups(
                            callbacks = callbacks,
                            selected = selectedSection,
                            inlineGroupHeaders = true,
                            onSelect = { section ->
                                selectedSectionName = section.name
                                showCompactDetail = true
                            }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(0.65f)
                        .fillMaxHeight()
                        .testTag("settings_dual_detail")
                ) {
                    FoldLedgerDestinationMotion(
                        destination = selectedSection.ordinal,
                        modifier = Modifier.fillMaxSize(),
                        vertical = true
                    ) { ord ->
                        val section = SettingsSection.entries.getOrElse(ord) { selectedSection }
                        stateHolder.SaveableStateProvider("settings_detail_${section.name}") {
                            if (section == SettingsSection.CATEGORIES) {
                                Box(Modifier.fillMaxSize().padding(top = alignedTopPad, bottom = bottomPad)) {
                                    SettingsSectionDetailPane(section, callbacks, fillDualHeight = true)
                                }
                            } else {
                                val detailScroll = rememberScrollState()
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .flScrollEdgeEffect(
                                            scrollState = detailScroll,
                                            sides = FLScrollEdgeSides.BottomOnly,
                                            fadeDistance = edgeFadeDistance,
                                            bottomOccludedPadding = bottomEdgeOcclusion
                                        )
                                        .verticalScroll(detailScroll)
                                        .padding(top = alignedTopPad, bottom = bottomPad),
                                    verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
                                ) {
                                    SettingsSectionDetailPane(section, callbacks, fillDualHeight = false)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // P0 外屏竖屏 & P2 内屏竖屏：一级目录 -> 二级页面层级导航
    BackHandler(enabled = showCompactDetail && LocalInsightBackEnabled.current) {
        showCompactDetail = false
    }

    val openSection: (SettingsSection) -> Unit = { section ->
        if (section == SettingsSection.DATA) {
            callbacks.onOpenDataManagement()
        } else {
            selectedSectionName = section.name
            showCompactDetail = true
        }
    }
    FoldLedgerDestinationMotion(
        destination = if (showCompactDetail) selectedSection.ordinal else -1,
        modifier = modifier.fillMaxSize(),
        vertical = false
    ) { ord ->
        val sub = ord.takeIf { it >= 0 }?.let { SettingsSection.entries.getOrElse(it) { selectedSection } }
        if (sub == null) {
            stateHolder.SaveableStateProvider("compact_directory_${spec.layoutMode.name}") {
                val rootScroll = rememberScrollState()
                var rootTopDpValue by rememberSaveable { mutableFloatStateOf(0f) }
                val rootTopDp = rootTopDpValue.dp
                val rootTopOcclusion = flEffectiveTopEdgeOcclusion(rootTopDp)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = hPad)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(
                                scrollState = rootScroll,
                                sides = FLScrollEdgeSides.Vertical,
                                fadeDistance = edgeFadeDistance,
                                topOccludedPadding = rootTopOcclusion,
                                bottomOccludedPadding = bottomEdgeOcclusion
                            )
                            .verticalScroll(rootScroll)
                            .padding(
                                top = rootTopDp,
                                bottom = bottomPad
                            )
                            .testTag("settings_directory_root"),
                        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
                    ) {
                        if (spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT) {
                            MediumPortraitSettingsDirectoryGrid(callbacks, openSection)
                        } else {
                            SettingsDirectoryGroups(callbacks, selected = null, onSelect = openSection)
                        }
                    }
                    Box(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                        if (rootTopDp > 0.dp) {
                            FLTopChromeEdgeBackdrop(totalHeight = rootTopDp)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    val heightDp = with(density) { size.height.toDp() }
                                    if (kotlin.math.abs(heightDp.value - rootTopDpValue) > 0.5f) {
                                        rootTopDpValue = heightDp.value
                                    }
                                }
                                .padding(
                                    top = vPad + topCutoutClearance.topDp.dp,
                                    bottom = FoldLedgerWorkspaceTokens.CardGap
                                )
                        ) {
                            if (spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT) {
                                RedesignTabletPageHeader(title = "管理", monthLabel = null, modifier = headerModifier)
                            } else {
                                Text(
                                    text = "管理",
                                    style = TextStyle(
                                        fontFamily = fonts.sans,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 26.sp,
                                        color = RedesignTokens.InkPrimary
                                    ),
                                    modifier = headerModifier
                                )
                            }
                        }
                    }
                }
            }
        } else {
            stateHolder.SaveableStateProvider("settings_detail_${sub.name}") {
                val subScroll = rememberScrollState()
                var subTopDpValue by rememberSaveable { mutableFloatStateOf(0f) }
                val subTopDp = subTopDpValue.dp
                val subTopOcclusion = flEffectiveTopEdgeOcclusion(subTopDp)
                val parentScroll = if (sub == SettingsSection.CATEGORIES) {
                    remember(subScroll) { CategoryParentScroll(subScroll) }
                } else {
                    null
                }
                if (parentScroll != null) {
                    val topInsetPx = with(density) { subTopOcclusion.toPx() }
                    val bottomInsetPx = with(density) { bottomEdgeOcclusion.toPx() }
                    SideEffect {
                        parentScroll.topInsetPx = topInsetPx
                        parentScroll.bottomInsetPx = bottomInsetPx
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = hPad),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = if (sub == SettingsSection.AI) 504.dp else 720.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .then(
                                if (parentScroll != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        parentScroll.viewportTopInRoot = coords.positionInRoot().y
                                        parentScroll.viewportHeightPx = coords.size.height.toFloat()
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("settings_subpage_${sub.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    scrollState = subScroll,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = edgeFadeDistance,
                                    topOccludedPadding = subTopOcclusion,
                                    bottomOccludedPadding = bottomEdgeOcclusion
                                )
                                .verticalScroll(subScroll)
                                .padding(top = subTopDp, bottom = bottomPad),
                            verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
                        ) {
                            CompositionLocalProvider(LocalCategoryParentScroll provides parentScroll) {
                                SettingsSectionDetailPane(
                                    section = sub,
                                    callbacks = callbacks,
                                    fillDualHeight = false
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                            if (subTopDp > 0.dp) {
                                FLTopChromeEdgeBackdrop(
                                    totalHeight = subTopDp,
                                    blendColor = if (sub == SettingsSection.AI) com.foldledger.app.core.designsystem.AiPalette.canvas
                                        else FLScrollEdgeTokens.Default.canvasBlendColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { size ->
                                        val heightDp = with(density) { size.height.toDp() }
                                        if (kotlin.math.abs(heightDp.value - subTopDpValue) > 0.5f) {
                                            subTopDpValue = heightDp.value
                                        }
                                    }
                                    .padding(
                                        top = vPad + topCutoutClearance.topDp.dp,
                                        bottom = FoldLedgerWorkspaceTokens.CardGap
                                    )
                            ) {
                                FoldLedgerSettingsSubHeader(
                                    title = sub.displayTitle(),
                                    onBack = { showCompactDetail = false },
                                    modifier = headerModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rememberSectionByName(name: String): SettingsSection {
    return runCatching { SettingsSection.valueOf(name) }.getOrDefault(SettingsSection.CATEGORIES)
}

@Composable
private fun SettingsDirectoryGroups(
    callbacks: SettingsWorkspaceCallbacks,
    selected: SettingsSection?,
    inlineGroupHeaders: Boolean = false,
    onSelect: (SettingsSection) -> Unit
) {
    val useShortcutHub = selected == null && callbacks.spec.windowWidthDp >= 320
    if (useShortcutHub) AccountShortcuts(callbacks, onSelect)

    SettingsGroup.entries.forEach { group ->
        // Once the four shortcuts are promoted, group the remaining related rows together.
        val sections = when {
            useShortcutHub && group == SettingsGroup.COMMON -> emptyList()
            useShortcutHub && group == SettingsGroup.DATA_AND_REMINDERS -> listOf(
                SettingsSection.CATEGORIES, SettingsSection.DATA,
                SettingsSection.NOTIFICATIONS, SettingsSection.AI
            )
            else -> SettingsSection.entries.filter { it.group == group }
        }
        if (sections.isEmpty()) return@forEach
        val title = if (useShortcutHub && group == SettingsGroup.DATA_AND_REMINDERS) "记账与数据" else group.title
        FoldLedgerSettingsGroupCard(title = title, inlineTitle = inlineGroupHeaders) {
            sections.forEachIndexed { idx, section ->
                FoldLedgerSettingsEntryRow(
                    section = section,
                    title = section.displayTitle(),
                    summary = sectionSummary(section, callbacks),
                    selected = selected == section,
                    showDivider = idx < sections.lastIndex,
                    badgeCount = sectionBadgeCount(section, callbacks),
                    tag = "settings_entry_${section.name.lowercase()}",
                    onClick = { onSelect(section) }
                )
            }
        }
    }
}

@Composable
private fun MediumPortraitSettingsDirectoryGrid(
    callbacks: SettingsWorkspaceCallbacks,
    onSelect: (SettingsSection) -> Unit
) {
    val rows = SettingsGroup.entries.chunked(2)
    rows.forEach { pair ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
        ) {
            pair.forEach { group ->
                val sections = SettingsSection.entries.filter { it.group == group }
                FoldLedgerSettingsGroupCard(
                    title = group.title,
                    modifier = Modifier.weight(1f)
                ) {
                    sections.forEachIndexed { idx, section ->
                        FoldLedgerSettingsEntryRow(
                            section = section,
                            title = section.displayTitle(),
                            summary = sectionSummary(section, callbacks),
                            showDivider = idx < sections.lastIndex,
                            badgeCount = sectionBadgeCount(section, callbacks),
                            tag = "settings_entry_${section.name.lowercase()}",
                            onClick = { onSelect(section) }
                        )
                    }
                }
            }
            if (pair.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun sectionBadgeCount(section: SettingsSection, callbacks: SettingsWorkspaceCallbacks): Int = when (section) {
    SettingsSection.AUTO_ACCOUNTING -> callbacks.pendingPaymentCount
    SettingsSection.SCHEDULED -> callbacks.pendingScheduledCount
    else -> 0
}

@Composable
private fun sectionSummary(
    section: SettingsSection,
    callbacks: SettingsWorkspaceCallbacks
): String = when (section) {
    SettingsSection.LEDGERS -> when {
        callbacks.bookCount > 0 && callbacks.activeBookName == "全部账本" ->
            "共 ${callbacks.bookCount} 个账本"
        callbacks.bookCount > 0 && callbacks.activeBookName.isNotBlank() ->
            "${callbacks.activeBookName} · ${callbacks.bookCount} 个账本"
        callbacks.bookCount > 0 -> "${callbacks.bookCount} 个账本"
        else -> "多场景分类账本"
    }
    SettingsSection.ASSETS -> when {
        callbacks.netWorthSummary.isNotBlank() -> "净资产 ${callbacks.netWorthSummary}"
        callbacks.assetCount > 0 -> "${callbacks.assetCount} 个账户"
        else -> "银行卡、微信、支付宝"
    }
    SettingsSection.CATEGORIES -> {
        val archived = if (callbacks.archivedCategoryCount > 0) " · 隐藏 ${callbacks.archivedCategoryCount}" else ""
        "支出 ${callbacks.expenseCategories.size} 类 · 收入 ${callbacks.incomeCategories.size} 类$archived"
    }
    SettingsSection.SCHEDULED -> when {
        callbacks.scheduledRuleCount > 0 -> "${callbacks.scheduledRuleCount} 条生效规则"
        else -> "固定收支自动记账"
    }
    SettingsSection.APPEARANCE -> {
        val layout = LocalFusion.current.layout
        "${layout.themeMode.label} · ${layout.accent.label}"
    }
    SettingsSection.FEEDBACK -> {
        val fb = callbacks.feedbackController
        val soundText = when {
            fb.keySoundEnabled && fb.saveSoundEnabled -> "按键与保存"
            fb.keySoundEnabled -> "仅按键音"
            fb.saveSoundEnabled -> "仅保存音"
            else -> "音效关闭"
        }
        val hapticText = if (fb.hapticEnabled) "触觉开" else "触觉关"
        "$soundText · $hapticText"
    }
    SettingsSection.NOTIFICATIONS -> when (callbacks.dailyDelivery) {
        DailyDelivery.APP_BLOCKED -> "日报暂停 · 需要通知权限"
        DailyDelivery.CHANNEL_BLOCKED -> "日报暂停 · 通知渠道已关"
        DailyDelivery.SCHEDULED -> "支出日报 · 每天 ${callbacks.dailyExpense.time}"
        DailyDelivery.OFF -> "支出日报与本地提醒"
    }
    SettingsSection.DATA -> "导入、备份与恢复"
    SettingsSection.AUTO_ACCOUNTING -> "支付识别与导入"
    SettingsSection.AI -> "服务商与云端切换"
    SettingsSection.PRIVACY -> ""
    SettingsSection.ABOUT -> ""
}

@Composable
private fun AccountShortcuts(callbacks: SettingsWorkspaceCallbacks, onSelect: (SettingsSection) -> Unit) {
    val rows = listOf(
        listOf(SettingsSection.LEDGERS, SettingsSection.ASSETS),
        listOf(SettingsSection.SCHEDULED, SettingsSection.AUTO_ACCOUNTING)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSurface()
            .padding(vertical = 4.dp)
    ) {
        rows.forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                pair.forEachIndexed { colIdx, section ->
                    val badge = sectionBadgeCount(section, callbacks)
                    val attention = badge > 0
                    val glyph = settingsSectionGlyph(section)
                    val countPill = when (section) {
                        SettingsSection.ASSETS -> if (callbacks.assetCount > 0) "${callbacks.assetCount} 个账户" else null
                        SettingsSection.SCHEDULED, SettingsSection.AUTO_ACCOUNTING ->
                            if (badge > 0) "$badge 笔待确认" else null
                        else -> null
                    }
                    val source = remember(section) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                            .clip(FoldLedgerWorkspaceTokens.InsetShape)
                            .foldInteractionLayer(source, outline = FoldLedgerWorkspaceTokens.InsetShape)
                            .clickable(source, indication = null, role = Role.Button) { onSelect(section) }
                            .padding(horizontal = 16.dp, vertical = 11.dp)
                            .testTag("settings_entry_${section.name.lowercase()}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BillioFeatureIcon(glyph = glyph, size = 24.dp)
                            if (countPill != null) {
                                Text(
                                    text = countPill,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (attention) FoldLedgerColors.IconToneAmberInk else FoldLedgerColors.WarmMutedInk,
                                    maxLines = 2
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = section.title,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = FoldLedgerColors.WarmInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = sectionSummary(section, callbacks),
                                color = if (attention) FoldLedgerColors.WarmInk else FoldLedgerColors.WarmMutedInk,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (colIdx == 0) {
                        VerticalDivider(
                            thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                            color = FoldLedgerColors.WarmLine,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    }
                }
            }
            if (rowIdx == 0) {
                HorizontalDivider(
                    thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                    color = FoldLedgerColors.WarmLine,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
                )
            }
        }
    }
}
