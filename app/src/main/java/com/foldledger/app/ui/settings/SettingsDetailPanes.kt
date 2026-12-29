package com.foldledger.app.ui.settings
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.selection.selectable
import com.foldledger.app.ui.runway.LocalFusion
import com.foldledger.app.core.data.AppThemeMode
import com.foldledger.app.core.data.BillRowDensity
import com.foldledger.app.core.data.FusionAccent
import com.foldledger.app.ui.designpreview.redesign.LocalBillRowDensity

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectableGroup
import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.ui.components.SettingsCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.foldledger.app.ui.components.BillioWheelTimePickerDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.BuildConfig
import com.foldledger.app.R
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatus
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.KeySoundStyle
import com.foldledger.app.ui.components.SaveSoundStyle
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.data.DataManagementEntryCard
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.ledger.CategoryManagementSection
import com.foldledger.app.ui.feedback.BasicFeedbackAction
import com.foldledger.app.ui.update.CheckAppUpdateRow

@Composable
internal fun SettingsSectionDetailPane(
    section: SettingsSection,
    callbacks: SettingsWorkspaceCallbacks,
    fillDualHeight: Boolean,
    modifier: Modifier = Modifier
) {
    when (section) {
        SettingsSection.LEDGERS -> callbacks.ledgersContent(modifier)
        SettingsSection.ASSETS -> callbacks.assetsContent(modifier)
        SettingsSection.CATEGORIES -> {
            CategoryManagementSection(
                expenseCategories = callbacks.expenseCategories,
                incomeCategories = callbacks.incomeCategories,
                onCreateCategory = callbacks.onCreateCategory,
                onUpdateCategory = callbacks.onUpdateCategory,
                onReorderCategories = callbacks.onReorderCategories,
                onQueryDeleteImpact = callbacks.onQueryDeleteImpact,
                onDeleteCategory = callbacks.onDeleteCategory,
                spec = callbacks.spec,
                fillViewportHeight = fillDualHeight,
                modifier = if (fillDualHeight) modifier.fillMaxSize() else modifier.fillMaxWidth(),
                onOpenOrganizeSheet = callbacks.onOpenOrganizeSheet,
                archivedCount = callbacks.archivedCategoryCount,
                onImportPersonalTemplate = callbacks.onImportPersonalTemplate
            )
        }

        SettingsSection.SCHEDULED -> callbacks.scheduledContent(modifier)
        SettingsSection.APPEARANCE -> AppearanceDetailPane(callbacks, modifier)
        SettingsSection.FEEDBACK -> FeedbackDetailPane(callbacks, modifier)
        SettingsSection.NOTIFICATIONS -> NotificationsDetailPane(callbacks, modifier)
        SettingsSection.DATA -> DataManagementEntryCard(
            batchCount = callbacks.importBatchCount,
            onOpenDataManagement = callbacks.onOpenDataManagement,
            onStartQuickImport = callbacks.onStartQuickImport,
            modifier = modifier
        )

        SettingsSection.AUTO_ACCOUNTING -> callbacks.autoAccountingContent(modifier)
        SettingsSection.AI -> AiPane(modifier)
        SettingsSection.PRIVACY -> PrivacyDetailPane(callbacks.onOpenDataManagement, modifier)
        SettingsSection.ABOUT -> AboutDetailPane(callbacks.spec, modifier)
    }
}

@Composable
private fun AppearanceDetailPane(
    callbacks: SettingsWorkspaceCallbacks,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val spec = callbacks.spec
    val isCompactPortrait = spec.layoutMode == AppLayoutMode.COMPACT_PORTRAIT
    val modeLabel = when (spec.layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT -> "外屏竖屏"
        AppLayoutMode.MEDIUM_PORTRAIT -> "内屏竖屏"
        AppLayoutMode.EXPANDED_DUAL_PANE -> "内屏横屏"
        AppLayoutMode.COMPACT_LANDSCAPE -> "紧凑横屏"
    }

    val navPositionCard: @Composable (Modifier) -> Unit = { cardModifier ->
        SettingsCard(modifier = cardModifier) {
            Text(
                text = "内屏侧边导航位置",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
            FoldLedgerSegmentedPill(
                liquid = true,
                options = listOf("居左", "居右"),
                selectedIndex = if (spec.navRailSide == NavRailSide.LEFT) 0 else 1,
                onSelect = { index ->
                    callbacks.onNavRailSideChange(if (index == 0) NavRailSide.LEFT else NavRailSide.RIGHT)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    val displayModeCard: @Composable (Modifier) -> Unit = { cardModifier ->
        SettingsCard(modifier = cardModifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldLedgerIconBadge(PreviewIconKey.GRID, FoldLedgerTint.SLATE, size = 30.dp, iconSize = 15.dp)
                Text(
                    text = "当前形态",
                    modifier = Modifier.weight(1f),
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = RedesignTokens.InkPrimary
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldLedgerStatusPill(modeLabel, FoldLedgerTint.GOLD)
                Text(
                    text = "${spec.windowWidthDp} × ${spec.windowHeightDp} dp",
                    fontFamily = fonts.numeric,
                    fontSize = 11.5.sp,
                    color = RedesignTokens.InkMuted
                )
            }
        }
    }

    val controls = LocalFusion.current
    val themeModes = AppThemeMode.entries
    val selectedThemeIndex = themeModes.indexOf(controls.layout.themeMode).coerceAtLeast(0)
    val densities = BillRowDensity.entries
    val effectiveDensity = controls.layout.billRowDensity ?: LocalBillRowDensity.current
    val selectedDensityIndex = densities.indexOf(effectiveDensity).coerceAtLeast(0)
    Column(modifier.fillMaxWidth().testTag("settings_detail_appearance"),
        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)) {
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerIconBadge(PreviewIconKey.APPEARANCE, FoldLedgerTint.SLATE, size = 30.dp, iconSize = 15.dp)
                Text("外观模式", color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            FoldLedgerSegmentedPill(
                liquid = true,
                options = themeModes.map { it.label },
                selectedIndex = selectedThemeIndex,
                onSelect = { index ->
                    val chosen = themeModes.getOrNull(index) ?: AppThemeMode.FOLLOW_SYSTEM
                    controls.update { it.copy(themeMode = chosen) }
                },
                modifier = Modifier.fillMaxWidth().testTag("settings_theme_mode_selector")
            )
        }
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerIconBadge(PreviewIconKey.LEDGER, FoldLedgerTint.BLUE, size = 30.dp, iconSize = 15.dp)
                Text("账单行间距", color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            FoldLedgerSegmentedPill(
                liquid = true,
                options = densities.map { it.label },
                selectedIndex = selectedDensityIndex,
                onSelect = { index ->
                    val chosen = densities.getOrNull(index) ?: BillRowDensity.STANDARD
                    controls.update { it.copy(billRowDensity = chosen) }
                },
                modifier = Modifier.fillMaxWidth().testTag("settings_bill_density_selector")
            )
        }
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerIconBadge(PreviewIconKey.APPEARANCE, FoldLedgerTint.GOLD, size = 30.dp, iconSize = 15.dp)
                Text("主题色", color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
            val accents = FusionAccent.entries
            FoldLedgerSegmentedPill(
                liquid = true,
                options = accents.map { it.label },
                selectedIndex = accents.indexOf(controls.layout.accent),
                onSelect = { index -> controls.update { it.copy(accent = accents[index]) } },
                modifier = Modifier.fillMaxWidth().testTag("settings_accent_selector")
            )
        }
        SettingsCard(Modifier.testTag("settings_net_worth_hero")) {
            FoldLedgerSelectionRow("首页黑卡切换净资产", controls.layout.allowNetWorthHero, { enabled ->
                controls.update { it.copy(allowNetWorthHero = enabled) }
            }, horizontalPadding = 0.dp)
        }
        MonthStartDaySettingsCard()
        AppearancePanels(isCompactPortrait, navPositionCard, displayModeCard)
    }
}

@Composable
private fun MonthStartDaySettingsCard() {
    val fonts = LocalPreviewFontSet.current
    val app = com.foldledger.app.ui.ledger.iconContainer()
    val budget by remember(app) {
        app?.preferencesRepository?.budget ?: kotlinx.coroutines.flow.flowOf(com.foldledger.app.core.data.MonthlyBudget())
    }.collectAsStateWithLifecycle(com.foldledger.app.core.data.MonthlyBudget())
    var editing by rememberSaveable { mutableStateOf(false) }
    val today = java.time.LocalDate.now()
    val billingMonth = com.foldledger.app.core.model.BillingMonthCycle.monthOf(today, budget.firstDay)
    val span = com.foldledger.app.core.model.BillingMonthCycle.compactSpanLabel(billingMonth, budget.firstDay)
    SettingsCard(Modifier.testTag("settings_month_start_day")) {
        val src = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                .foldInteractionLayer(src, outline = FoldLedgerWorkspaceTokens.ControlShape)
                .clickable(
                    interactionSource = src,
                    indication = null,
                    enabled = app != null,
                    role = Role.Button,
                    onClick = { editing = true }
                )
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FoldLedgerIconBadge(PreviewIconKey.CALENDAR, FoldLedgerTint.GOLD, size = 30.dp, iconSize = 15.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "每月起始日",
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = RedesignTokens.InkPrimary
                    )
                )
                if (span != null) {
                    Text(
                        text = "本期 $span",
                        style = TextStyle(
                            fontFamily = fonts.numeric,
                            fontSize = 12.sp,
                            color = RedesignTokens.InkSecondary
                        )
                    )
                }
            }
            Text(
                text = "每月 ${budget.firstDay} 日",
                style = TextStyle(
                    fontFamily = fonts.numeric,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    color = RedesignTokens.InkSecondary
                )
            )
            Icon(
                imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                contentDescription = null,
                tint = RedesignTokens.InkMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    if (editing) {
        com.foldledger.app.ui.insights.MonthStartDayDialog(today) { editing = false }
    }
}

@Composable
private fun AppearancePanels(isCompactPortrait: Boolean, navPositionCard: @Composable (Modifier) -> Unit,
    displayModeCard: @Composable (Modifier) -> Unit) {
    val modifier = Modifier
    if (isCompactPortrait) {
        // 外屏竖屏改为紧凑左右排布，显著减少纵向占位；内屏横屏保留上下排布
        Row(
            modifier = modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap),
            verticalAlignment = Alignment.Top
        ) {
            navPositionCard(Modifier.weight(1f))
            displayModeCard(Modifier.weight(1f))
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
        ) {
            navPositionCard(Modifier.fillMaxWidth())
            displayModeCard(Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedbackDetailPane(
    callbacks: SettingsWorkspaceCallbacks,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    val controller = callbacks.feedbackController
    val view = LocalView.current
    val context = LocalContext.current
    var audioObserveTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(controller) { controller.prepare() }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                audioObserveTick++
            }
        }
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    @Suppress("UNUSED_VARIABLE")
    val refreshToken = audioObserveTick

    val primaryControlsCard: @Composable (Modifier) -> Unit = { cardModifier ->
        SettingsCard(modifier = cardModifier) {
            FoldLedgerSelectionRow("键盘按键音", controller.keySoundEnabled, controller::setKeySound)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "按键音风格",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                )
                SoundStyleGroup {
                    KeySoundStyle.entries.forEach { style ->
                        SoundPresetChip(
                            modifier = Modifier.weight(1f),
                            label = style.label,
                            selected = controller.keySoundStyle == style,
                            tag = "sound_key_style_${style.name.lowercase()}",
                            onClick = {
                                controller.setKeyStyle(style)
                                controller.perform(view, FeedbackCue.Key, preview = true)
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerSelectionRow("记账成功音效", controller.saveSoundEnabled, controller::setSaveSound)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "记账成功风格",
                    style = TextStyle(fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
                )
                SoundStyleGroup {
                    SaveSoundStyle.entries.forEach { style ->
                        SoundPresetChip(
                            modifier = Modifier.weight(1f),
                            label = style.label,
                            selected = controller.saveSoundStyle == style,
                            tag = "sound_save_style_${style.name.lowercase()}",
                            onClick = {
                                controller.setSaveStyle(style)
                                controller.perform(view, FeedbackCue.Saved, preview = true)
                            }
                        )
                    }
                }
            }
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerSelectionRow("触觉反馈", controller.hapticEnabled, controller::setHaptic)
        }
    }

    val previewStatusCard: @Composable (Modifier) -> Unit = { cardModifier ->
        SettingsCard(modifier = cardModifier) {
            Text(
                text = "试听与音频状态",
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
            controller.systemSoundBlockReason()?.let { reason ->
                FoldLedgerStatus(title = reason)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("试听按键" to FeedbackCue.Key, "试听成功" to FeedbackCue.Saved).forEach { (label, cue) ->
                    val source = remember(cue) { MutableInteractionSource() }
                    val enabled = controller.canPreview(cue)
                    val shape = FoldLedgerWorkspaceTokens.ChoiceShape
                    Box(Modifier.weight(1f).heightIn(min = 46.dp).foldTactilePress(source, enabled = enabled)
                        .clip(shape).background(GlassPalette.panel)
                        .border(FoldLedgerWorkspaceTokens.Hairline, GlassPalette.hairline, shape)
                        .foldInteractionLayer(source, enabled, outline = shape)
                        .clickable(source, null, enabled, role = Role.Button) { controller.perform(view, cue, preview = true) }
                        .padding(horizontal = 8.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 14.sp, color = if (enabled) RedesignTokens.InkPrimary else FoldLedgerColors.WarmMutedInk)
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_detail_feedback"),
                horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap),
                verticalAlignment = Alignment.Top
            ) {
                primaryControlsCard(Modifier.weight(1.42f))
                previewStatusCard(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_detail_feedback"),
                verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
            ) {
                primaryControlsCard(Modifier.fillMaxWidth())
                previewStatusCard(Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundStyleGroup(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val label = with(androidx.compose.ui.platform.LocalDensity.current) { 52.sp.toDp() }
        val columns = if (maxWidth >= (label + 30.dp) * 4 + 18.dp) 4 else 2
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content)
    }
}

@Composable
private fun SoundPresetChip(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    val source = remember(label) { MutableInteractionSource() }
    val shape = FoldLedgerWorkspaceTokens.ChoiceShape
    Box(
        modifier = modifier.heightIn(min = 42.dp).foldTactilePress(source)
            .clip(shape)
            .background(if (selected) GlassPalette.choice else GlassPalette.panel)
            .then(if (selected) Modifier else Modifier.border(FoldLedgerWorkspaceTokens.Hairline, GlassPalette.hairline, shape))
            .foldInteractionLayer(source, outline = shape)
            .selectable(selected, source, indication = null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = RedesignTokens.InkPrimary
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NotificationsDetailPane(
    callbacks: SettingsWorkspaceCallbacks,
    modifier: Modifier = Modifier
) {
    val daily = callbacks.dailyExpense
    val delivery = callbacks.dailyDelivery
    var editingTime by rememberSaveable { mutableStateOf(false) }
    if (editingTime) {
        BillioWheelTimePickerDialog(
            title = "日报通知时间", initial = daily.time,
            onConfirm = { time ->
                callbacks.onDailyExpenseChange(daily.copy(minute = time.hour * 60 + time.minute))
                editingTime = false
            },
            onDismiss = { editingTime = false }
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_detail_notifications"),
        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
    ) {
        SettingsCard {
            FoldLedgerSelectionRow(
                "支出日报", daily.enabled,
                { callbacks.onDailyExpenseChange(daily.copy(enabled = it)) },
                horizontalPadding = 6.dp
            ) { label ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BillioFeatureIcon(BillioFeatureGlyph.NOTIFICATIONS, size = 24.dp)
                    Text(label, color = RedesignTokens.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            }
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "通知时间", value = "每天 ${daily.time}",
                iconKey = PreviewIconKey.CLOCK, tint = FoldLedgerTint.SLATE,
                onClick = { editingTime = true }
            )
            if (delivery == DailyDelivery.APP_BLOCKED || delivery == DailyDelivery.CHANNEL_BLOCKED) {
                val blockedApp = delivery == DailyDelivery.APP_BLOCKED
                FoldLedgerStatus(
                    title = "日报已暂停",
                    detail = if (blockedApp) "系统未允许应用发送通知。" else "系统已关闭支出日报通知。",
                    action = if (blockedApp) "开启通知权限" else "开启日报通知",
                    onAction = if (blockedApp) callbacks.onEnableNotifications else callbacks.onOpenDailyChannel
                )
            }
        }
        if (delivery != DailyDelivery.APP_BLOCKED) {
            SettingsCard {
                FoldLedgerDetailRow(
                    title = if (callbacks.notificationAvailable) "系统通知设置" else "开启通知权限",
                    subtitle = if (callbacks.notificationAvailable) null else "支出日报与定时记账提醒需要通知权限",
                    iconKey = PreviewIconKey.SETTINGS,
                    onClick = callbacks.onEnableNotifications
                )
            }
        }
    }
}

@Composable
private fun PrivacyDetailPane(
    onOpenDataManagement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_detail_privacy"),
        verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)
    ) {
        SettingsCard {
            FoldLedgerDetailRow(
                title = "网络访问",
                value = if (BuildConfig.BUILD_TYPE == "release") "云端 AI、模型与更新" else "云端 AI 与模型下载",
                iconKey = PreviewIconKey.SHIELD,
                tint = FoldLedgerTint.GREEN
            )
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "数据存储",
                value = "本机私有空间",
                iconKey = PreviewIconKey.LOCK,
                tint = FoldLedgerTint.BLUE
            )
            HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
            FoldLedgerDetailRow(
                title = "系统云备份",
                value = "已关闭",
                iconKey = PreviewIconKey.CHECK_CIRCLE,
                tint = FoldLedgerTint.SLATE
            )
        }
        SettingsCard(onClick = onOpenDataManagement) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldLedgerIconBadge(PreviewIconKey.DATA, FoldLedgerTint.GOLD, size = 34.dp, iconSize = 17.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("换机前请本地备份", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                    Text("卸载会清除本机数据，前往数据管理导出", fontSize = 11.5.sp, color = RedesignTokens.InkSecondary)
                }
                Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, tint = RedesignTokens.InkMuted, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
internal fun AboutDetailPane(spec: AdaptiveLayoutSpec, modifier: Modifier = Modifier) {
    val fonts = LocalPreviewFontSet.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val source = remember { MutableInteractionSource() }
    Column(
        modifier.fillMaxWidth().testTag("settings_detail_about"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AboutLogo()
            Text(stringResource(R.string.app_name), fontFamily = fonts.sans, fontWeight = FontWeight.Bold,
                fontSize = 20.sp, color = RedesignTokens.InkPrimary)
            Text(BuildConfig.VERSION_NAME, fontFamily = fonts.sans, fontSize = 13.sp,
                color = RedesignTokens.InkSecondary)
        }
        SettingsCard {
            Column {
                CheckAppUpdateRow()
                BetaRow()
                BasicFeedbackAction(spec)
            }
        }
        SupportAuthor(spec.layoutMode == AppLayoutMode.COMPACT_PORTRAIT)
        Row(
            Modifier.heightIn(min = 48.dp)
                .clip(FoldLedgerWorkspaceTokens.PillShape)
                .foldInteractionLayer(source, outline = FoldLedgerWorkspaceTokens.PillShape)
                .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
                .clickable(source, indication = null, role = Role.Button,
                    onClickLabel = if (expanded) "收起" else "展开") { expanded = !expanded }
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("开源组件", fontFamily = fonts.sans, fontSize = 12.sp, color = RedesignTokens.InkSecondary)
            Icon(previewIcon(PreviewIconKey.CHEVRON_DOWN), null, tint = RedesignTokens.InkSecondary,
                modifier = Modifier.size(12.dp).rotate(if (expanded) 180f else 0f))
        }
        if (expanded) {
            SettingsCard {
                Text("Apache-2.0", fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                Text("Jetpack Compose、Material 3、Room、Window、DataStore、kotlinx.serialization",
                    fontFamily = fonts.sans, fontSize = 12.sp, lineHeight = 19.sp, color = RedesignTokens.InkSecondary)
                HorizontalDivider(color = FoldLedgerColors.SubtleDivider, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                Text("Bloub 3.0 · MIT License", fontFamily = fonts.sans, fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp, color = RedesignTokens.InkPrimary)
                Text(
                    "Copyright (c) 2026 Jérémy Perret, MeowSora\n\n" +
                        "Permission is hereby granted, free of charge, to any person obtaining a copy " +
                        "of this software and associated documentation files (the \"Software\"), to deal " +
                        "in the Software without restriction, including without limitation the rights " +
                        "to use, copy, modify, merge, publish, distribute, sublicense, and/or sell " +
                        "copies of the Software, and to permit persons to whom the Software is " +
                        "furnished to do so, subject to the following conditions:\n\n" +
                        "The above copyright notice and this permission notice shall be included in all " +
                        "copies or substantial portions of the Software.\n\n" +
                        "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR " +
                        "IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, " +
                        "FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE " +
                        "AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER " +
                        "LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, " +
                        "OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE " +
                        "SOFTWARE.",
                    fontFamily = fonts.sans, fontSize = 11.5.sp, lineHeight = 17.sp, color = RedesignTokens.InkSecondary
                )
            }
        }
    }
}
