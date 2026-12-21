package com.foldledger.app.ui.insights

import com.foldledger.app.ui.components.neutralControl
import com.foldledger.app.ui.components.liquidPreview
import com.foldledger.app.ui.components.previewPress
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.data.AnnualReport
import com.foldledger.app.core.data.annual.AnnualDecorStyle
import com.foldledger.app.core.data.annual.AnnualPersonaTag
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterDataBlock
import com.foldledger.app.core.data.annual.AnnualPosterTemplate
import com.foldledger.app.core.data.annual.AnnualPosterThemeMode
import com.foldledger.app.core.data.annual.AnnualStickerTone
import com.foldledger.app.core.data.annual.AnnualTagEvaluation
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerCardLevel
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerSelectionKind
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.insights.poster.AnnualPosterRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AnnualPosterStudioWorkspace(
    report: AnnualReport,
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appIsDark = FoldLedgerColors.isDark

    var templateIdx by rememberSaveable(report.year) { mutableStateOf(0) }
    var themeIdx by rememberSaveable(report.year) { mutableStateOf(0) }
    var decorIdx by rememberSaveable(report.year) { mutableStateOf(1) }
    var hideAmounts by rememberSaveable(report.year) { mutableStateOf(false) }
    var selectedTagIds by rememberSaveable(report.year) {
        mutableStateOf(report.tags.defaultSelectedIds)
    }
    var enabledBlockNames by rememberSaveable(report.year) {
        mutableStateOf(
            listOf(
                AnnualPosterDataBlock.MONTHLY_RHYTHM.name,
                AnnualPosterDataBlock.TOP_CATEGORIES.name,
                AnnualPosterDataBlock.KEY_MILESTONES.name,
                AnnualPosterDataBlock.EDITORIAL_QUOTE.name
            )
        )
    }
    var inspectingTag by remember { mutableStateOf<AnnualPersonaTag?>(null) }
    var zoomPreviewOpen by rememberSaveable { mutableStateOf(false) }
    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val template = AnnualPosterTemplate.entries[templateIdx.coerceIn(0, AnnualPosterTemplate.entries.lastIndex)]
    val themeMode = AnnualPosterThemeMode.entries[themeIdx.coerceIn(0, AnnualPosterThemeMode.entries.lastIndex)]
    val decorStyle = AnnualDecorStyle.entries[decorIdx.coerceIn(0, AnnualDecorStyle.entries.lastIndex)]
    val enabledBlocks = remember(enabledBlockNames) {
        enabledBlockNames.mapNotNull { name -> AnnualPosterDataBlock.entries.firstOrNull { it.name == name } }.toSet()
    }

    val config = remember(template, themeMode, selectedTagIds, enabledBlocks, hideAmounts, decorStyle) {
        AnnualPosterConfig(
            template = template,
            themeMode = themeMode,
            selectedTagIds = selectedTagIds,
            enabledBlocks = enabledBlocks,
            hideSensitiveAmounts = hideAmounts,
            decorStyle = decorStyle
        )
    }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, report, config, appIsDark) {
        if (value != null) {
            kotlinx.coroutines.delay(60L)
        }
        value = withContext(Dispatchers.Default) {
            AnnualPosterRenderer.render(
                context = context,
                profile = report.semantic,
                monthlyPoints = report.ledger.points,
                through = report.through,
                eligibleTags = report.tags.eligibleTags,
                config = config,
                currentAppIsDark = appIsDark
            )
        }
    }

    fun launchOutput(errorMsg: String, block: suspend (Bitmap) -> Unit) {
        if (busy) return
        busy = true
        statusMessage = null
        scope.launch {
            try {
                val bmp = previewBitmap ?: withContext(Dispatchers.Default) {
                    AnnualPosterRenderer.render(
                        context, report.semantic, report.ledger.points, report.through,
                        report.tags.eligibleTags, config, appIsDark
                    )
                }
                block(bmp)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                statusMessage = errorMsg
            } finally {
                busy = false
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            launchOutput("图片保存失败，请重试") { bmp ->
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out))
                    }
                }
                statusMessage = "高清海报已保存"
            }
        }
    }

    val isMediumPortrait = spec.layoutMode == AppLayoutMode.MEDIUM_PORTRAIT
    val previewMaxHeight = when {
        spec.isDualPane -> (spec.windowHeightDp - 230).coerceIn(220, 440).dp
        isMediumPortrait -> (spec.windowHeightDp * 0.44f).toInt().coerceIn(260, 440).dp
        else -> (spec.windowHeightDp * 0.45f).toInt().coerceIn(240, 360).dp
    }

    fun toggleTag(tagId: String) {
        statusMessage = null
        selectedTagIds = if (tagId in selectedTagIds) {
            selectedTagIds - tagId
        } else if (selectedTagIds.size < AnnualTagEvaluation.MAX_SELECTED_TAGS) {
            selectedTagIds + tagId
        } else {
            selectedTagIds.drop(1) + tagId
        }
    }

    fun toggleBlock(block: AnnualPosterDataBlock) {
        statusMessage = null
        enabledBlockNames = if (block.name in enabledBlockNames) {
            enabledBlockNames - block.name
        } else {
            enabledBlockNames + block.name
        }
    }

    InsightWorkspace(
        spec = spec,
        clearance = clearance,
        title = "年度海报定制",
        onBack = onBack,
        overview = {
            item("poster-preview") {
                PosterPreviewStageCard(
                    bitmap = previewBitmap,
                    maxPreviewHeight = previewMaxHeight,
                    statusMessage = statusMessage,
                    busy = busy,
                    onZoom = { if (previewBitmap != null) zoomPreviewOpen = true },
                    onSave = {
                        val themeSuffix = AnnualPosterRenderer.resolveDarkTheme(themeMode, appIsDark)
                            .let { if (it) "dark" else "light" }
                        saveLauncher.launch("Billio-${report.year}-${template.name.lowercase()}-$themeSuffix.png")
                    },
                    onShare = {
                        launchOutput("图片分享失败，请重试") { bmp ->
                            val chooser = withContext(Dispatchers.IO) {
                                prepareAnnualShare(context, bmp, report.year)
                            }
                            context.startActivity(chooser)
                        }
                    }
                )
            }
        },
        details = {
            if (isMediumPortrait && !spec.isDualPane) {
                item("poster-controls-medium-grid") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                        ) {
                            PosterStyleControlCard(
                                templateIdx = templateIdx,
                                onTemplateChange = { templateIdx = it; statusMessage = null },
                                themeIdx = themeIdx,
                                onThemeChange = { themeIdx = it; statusMessage = null },
                                decorIdx = decorIdx,
                                onDecorChange = { decorIdx = it; statusMessage = null },
                                hideAmounts = hideAmounts,
                                onToggleHide = { hideAmounts = !hideAmounts; statusMessage = null }
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)
                        ) {
                            if (report.tags.eligibleTags.isNotEmpty()) {
                                PosterTagSelectionCard(
                                    eligibleTags = report.tags.eligibleTags,
                                    selectedIds = selectedTagIds,
                                    onToggleTag = ::toggleTag,
                                    onInspectTag = { inspectingTag = it }
                                )
                            }
                            PosterDataBlocksCard(
                                enabledBlocks = enabledBlocks,
                                onToggleBlock = ::toggleBlock
                            )
                        }
                    }
                }
            } else {
                item("poster-style-controls") {
                    PosterStyleControlCard(
                        templateIdx = templateIdx,
                        onTemplateChange = { templateIdx = it; statusMessage = null },
                        themeIdx = themeIdx,
                        onThemeChange = { themeIdx = it; statusMessage = null },
                        decorIdx = decorIdx,
                        onDecorChange = { decorIdx = it; statusMessage = null },
                        hideAmounts = hideAmounts,
                        onToggleHide = { hideAmounts = !hideAmounts; statusMessage = null }
                    )
                }
                if (report.tags.eligibleTags.isNotEmpty()) {
                    item("poster-tags-controls") {
                        PosterTagSelectionCard(
                            eligibleTags = report.tags.eligibleTags,
                            selectedIds = selectedTagIds,
                            onToggleTag = ::toggleTag,
                            onInspectTag = { inspectingTag = it }
                        )
                    }
                }
                item("poster-blocks-controls") {
                    PosterDataBlocksCard(
                        enabledBlocks = enabledBlocks,
                        onToggleBlock = ::toggleBlock
                    )
                }
            }
        }
    )

    FoldLedgerRetainedOverlay(inspectingTag) { tag, open ->
        AnnualTagReasonSheet(
            tag = tag,
            open = open,
            hideAmounts = hideAmounts,
            onDismiss = { inspectingTag = null }
        )
    }

    FoldLedgerRetainedOverlay(previewBitmap?.takeIf { zoomPreviewOpen }) { bmp, open ->
        FoldLedgerBottomSheet(
            title = "${report.year} · ${template.title}",
            onDismiss = { zoomPreviewOpen = false },
            size = OverlaySize.FORM,
            open = open
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "年度海报大图预览",
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium),
                contentScale = ContentScale.FillWidth
            )
        }
    }
}

@Composable
private fun PosterPreviewStageCard(
    bitmap: Bitmap?,
    maxPreviewHeight: Dp,
    statusMessage: String?,
    busy: Boolean,
    onZoom: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    FoldLedgerCard(modifier = Modifier.testTag("annual_poster_preview_card")) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = maxPreviewHeight)
                .foldLedgerCard(FoldLedgerCardLevel.Inset)
                .clip(MaterialTheme.shapes.medium)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = bitmap != null,
                    onClick = onZoom
                )
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "年度报告海报实时预览",
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(MaterialTheme.shapes.small),
                    contentScale = ContentScale.Fit
                )
            } else {
                FoldLedgerBody("正在渲染高清预览…", secondary = true)
            }
        }
        statusMessage?.let { msg ->
            FoldLedgerStatusPill(text = msg, tint = FoldLedgerTint.GREEN)
        }
        FoldLedgerPanelActions {
            FoldLedgerSecondaryButton(
                text = "保存高清图",
                onClick = onSave,
                enabled = bitmap != null && !busy,
                modifier = Modifier.testTag("annual_poster_save")
            )
            FoldLedgerPrimaryButton(
                text = "分享海报",
                onClick = onShare,
                modifier = Modifier.weight(1f).testTag("annual_poster_share"),
                enabled = bitmap != null && !busy
            )
        }
    }
}

@Composable
private fun PosterStyleControlCard(
    templateIdx: Int,
    onTemplateChange: (Int) -> Unit,
    themeIdx: Int,
    onThemeChange: (Int) -> Unit,
    decorIdx: Int,
    onDecorChange: (Int) -> Unit,
    hideAmounts: Boolean,
    onToggleHide: () -> Unit
) {
    FoldLedgerCard {
        Text("海报模板", style = MaterialTheme.typography.titleMedium, color = FoldLedgerColors.InkPrimary)
        val templates = AnnualPosterTemplate.entries
        Column(
            modifier = Modifier.fillMaxWidth().testTag("annual_poster_template_picker"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            templates.chunked(3).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEachIndexed { colIdx, tpl ->
                        val idx = rowIdx * 3 + colIdx
                        val selected = idx == templateIdx
                        val source = remember(tpl) { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                                .background(if (selected) FoldLedgerColors.AccentYellow else FoldLedgerColors.SoftRecessedBg)
                                .border(
                                    FoldLedgerWorkspaceTokens.DividerThickness,
                                    if (selected) FoldLedgerColors.WarmSelectedBorder else FoldLedgerColors.SubtleDivider,
                                    FoldLedgerWorkspaceTokens.ControlShape
                                )
                                .clickable(source, indication = null, role = Role.RadioButton) { onTemplateChange(idx) }
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tpl.title,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) FoldLedgerColors.OnAccentYellow else FoldLedgerColors.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        FoldLedgerSegmentedPill(
            liquid = true,
            options = AnnualPosterThemeMode.entries.map { it.title },
            selectedIndex = themeIdx,
            onSelect = onThemeChange,
            modifier = Modifier.fillMaxWidth().testTag("annual_poster_theme_picker")
        )
        FoldLedgerSegmentedPill(
            liquid = true,
            options = AnnualDecorStyle.entries.map { it.title },
            selectedIndex = decorIdx,
            onSelect = onDecorChange,
            modifier = Modifier.fillMaxWidth().testTag("annual_poster_decor_picker")
        )
        HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.SubtleDivider)
        FoldLedgerSelectionRow(
            "隐藏敏感金额",
            hideAmounts,
            { onToggleHide() },
            kind = FoldLedgerSelectionKind.Switch
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PosterTagSelectionCard(
    eligibleTags: List<AnnualPersonaTag>,
    selectedIds: List<String>,
    onToggleTag: (String) -> Unit,
    onInspectTag: (AnnualPersonaTag) -> Unit
) {
    FoldLedgerCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("消费标签贴纸", style = MaterialTheme.typography.titleMedium, color = FoldLedgerColors.InkPrimary)
            FoldLedgerStatusPill(
                text = "${selectedIds.size} / ${AnnualTagEvaluation.MAX_SELECTED_TAGS}",
                tint = FoldLedgerTint.GOLD
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            eligibleTags.forEach { tag ->
                val isSelected = tag.id in selectedIds
                AnnualInteractiveTagChip(
                    tag = tag,
                    selected = isSelected,
                    onClick = { onToggleTag(tag.id) },
                    onInfoClick = { onInspectTag(tag) }
                )
            }
        }
    }
}

@Composable
private fun PosterDataBlocksCard(
    enabledBlocks: Set<AnnualPosterDataBlock>,
    onToggleBlock: (AnnualPosterDataBlock) -> Unit
) {
    FoldLedgerCard {
        Text("展示内容模块", style = MaterialTheme.typography.titleMedium, color = FoldLedgerColors.InkPrimary)
        AnnualPosterDataBlock.entries.forEach { block ->
            FoldLedgerSelectionRow(
                block.title,
                block in enabledBlocks,
                { onToggleBlock(block) },
                kind = FoldLedgerSelectionKind.Checkbox
            )
        }
    }
}

@Composable
internal fun AnnualInteractiveTagChip(
    tag: AnnualPersonaTag,
    selected: Boolean,
    onClick: () -> Unit,
    onInfoClick: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    val bg = if (selected) FoldLedgerColors.WarmSelectedWash else FoldLedgerColors.SoftRecessedBg
    val borderColor = if (selected) FoldLedgerColors.WarmSelectedBorder else FoldLedgerColors.SubtleDivider
    Row(
        modifier = Modifier
            .previewPress(source)
            .then(if (liquidPreview) Modifier.neutralControl(MaterialTheme.shapes.medium, selected)
                else Modifier.clip(MaterialTheme.shapes.medium).background(bg)
                    .border(FoldLedgerWorkspaceTokens.DividerThickness, borderColor, MaterialTheme.shapes.medium))
            .foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        CategoryIconView(
            iconKey = tag.iconKey.removePrefix("brand:"),
            slot = CategoryIconSlot.SUB_CATEGORY,
            categoryLabel = tag.title,
            iconSizeOverride = 22.dp
        )
        Text(
            text = tag.title,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = FoldLedgerColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (onInfoClick != null) {
            val infoSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(FoldLedgerColors.SheetSurface)
                    .clickable(infoSource, indication = null, role = Role.Button, onClick = onInfoClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.INFO),
                    contentDescription = "查看${tag.title}获得原因",
                    tint = FoldLedgerColors.InkSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

private val PrivacyCurrencyPattern = Regex("[¥￥$€£]\\s*[0-9,]+(\\.[0-9]+)?")

@Composable
internal fun AnnualTagReasonSheet(
    tag: AnnualPersonaTag,
    open: Boolean,
    hideAmounts: Boolean = false,
    onDismiss: () -> Unit
) {
    val displayDetail = if (hideAmounts) {
        PrivacyCurrencyPattern.replace(tag.reasonDetail, "¥••••")
    } else {
        tag.reasonDetail
    }
    val tint = when (tag.tone) {
        AnnualStickerTone.GOLD -> FoldLedgerTint.GOLD
        AnnualStickerTone.MINT -> FoldLedgerTint.GREEN
        AnnualStickerTone.SKY -> FoldLedgerTint.BLUE
        AnnualStickerTone.CORAL -> FoldLedgerTint.CORAL
        AnnualStickerTone.VIOLET -> FoldLedgerTint.VIOLET
        AnnualStickerTone.OBSIDIAN -> FoldLedgerTint.SLATE
    }
    FoldLedgerBottomSheet(
        title = tag.title,
        onDismiss = onDismiss,
        size = OverlaySize.SELECTION,
        open = open,
        footerContent = {
            FoldLedgerPrimaryButton("知道了", onDismiss, Modifier.fillMaxWidth())
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryIconView(
                iconKey = tag.iconKey.removePrefix("brand:"),
                slot = CategoryIconSlot.PRIMARY_GRID,
                categoryLabel = tag.title,
                iconSizeOverride = 54.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FoldLedgerStatusPill(text = "${tag.group.displayTitle}  ·  ${tag.metricBadge}", tint = tint)
                Text(
                    text = tag.reasonTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = FoldLedgerColors.InkPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        HorizontalDivider(thickness = FoldLedgerWorkspaceTokens.DividerThickness, color = FoldLedgerColors.SubtleDivider)
        FoldLedgerBody(displayDetail)
    }
}
