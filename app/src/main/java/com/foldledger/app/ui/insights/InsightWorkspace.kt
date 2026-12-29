package com.foldledger.app.ui.insights
import com.foldledger.app.ui.components.foldConcentricSelection
import com.foldledger.app.ui.components.previewPress
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.foldledger.app.ui.runway.LocalFusion
import com.foldledger.app.ui.runway.FeatureGlyph
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.FLTopChromeEdgeBackdrop
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerWorkArea
import com.foldledger.app.ui.components.LocalFLBottomBarHeight
import com.foldledger.app.ui.components.LocalFLHasBottomNavChrome
import com.foldledger.app.ui.components.flEffectiveBottomEdgeOcclusion
import com.foldledger.app.ui.components.flEffectiveTopEdgeOcclusion
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.runway.FeatureControl

// A quick-entry overlay leaves the originating tab composed underneath it.
internal val LocalInsightBackEnabled = androidx.compose.runtime.compositionLocalOf { true }

@Composable
internal fun InsightWorkspace(spec: AdaptiveLayoutSpec, clearance: LocalizedCutoutClearance, title: String,
    onBack: (() -> Unit)?, headerAction: @Composable () -> Unit = {},
    overview: LazyListScope.() -> Unit, details: LazyListScope.() -> Unit) {
    if (onBack != null) androidx.activity.compose.BackHandler(enabled = LocalInsightBackEnabled.current, onBack = onBack)
    val separating = (spec.posture as? FoldingPosture.BookHalfOpened)?.takeIf { it.isSeparating }
    val bottom = LocalFLBottomBarHeight.current
    val hasBar = LocalFLHasBottomNavChrome.current
    val occlusion = flEffectiveBottomEdgeOcclusion(bottom, hasBar)
    val spacing = Arrangement.spacedBy(RedesignSpacing.SectionGap)
    val density = LocalDensity.current
    // Reserve the same chrome on re-entry. A zero-height first measure otherwise
    // clamps the restored list position upward when returning from the final card.
    var topDp by rememberSaveable(spec.windowWidthDp, density.fontScale) { mutableStateOf(48f + RedesignSpacing.SectionGap.value + clearance.topDp) }
    val top = topDp.dp
    val padding = PaddingValues(top = top, bottom = bottom + RedesignSpacing.OuterVertical)
    val left = rememberLazyListState()
    val right = rememberLazyListState()
    val single = rememberLazyListState()
    val dual = spec.isDualPane
    val fade = if (hasBar) FLScrollEdgeTokens.Default.bottomNavFadeDistance else FLScrollEdgeTokens.Default.modalFadeDistance
    Box(Modifier.fillMaxSize().padding(horizontal = RedesignSpacing.OuterHorizontal)) {
        FoldLedgerWorkArea(dual = dual, modifier = Modifier.fillMaxSize(), split = .52f,
            foldStart = separating?.leftDp?.dp, foldEnd = separating?.leftDp?.let { (it + separating.hingeWidthDp).dp },
            minGap = separating?.hingeWidthDp?.dp ?: 0.dp,
            leading = {
                LazyColumn(Modifier.fillMaxSize().flScrollEdgeEffect(listState = left, sides = FLScrollEdgeSides.Vertical,
                    topOccludedPadding = flEffectiveTopEdgeOcclusion(top),
                    fadeDistance = fade, bottomOccludedPadding = occlusion), state = left, contentPadding = padding,
                    verticalArrangement = spacing, content = overview)
            }, trailing = {
                val scroll = if (dual) right else single
                LazyColumn(Modifier.fillMaxSize().flScrollEdgeEffect(listState = scroll, sides = FLScrollEdgeSides.Vertical,
                    topOccludedPadding = flEffectiveTopEdgeOcclusion(top),
                    fadeDistance = fade, bottomOccludedPadding = occlusion), state = scroll, contentPadding = padding,
                    verticalArrangement = spacing) {
                    if (!dual) overview()
                    details()
                }
            })
        FLTopChromeEdgeBackdrop(top)
        Row(Modifier.fillMaxWidth().onSizeChanged { topDp = with(density) { it.height.toDp().value } }.padding(start = clearance.startDp.dp, end = clearance.endDp.dp,
            top = clearance.topDp.dp, bottom = RedesignSpacing.SectionGap), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = spacing) {
            if (onBack != null) FeatureControl("返回", "back", onBack)
            Text(title, Modifier.weight(1f), color = RedesignTokens.InkPrimary,
                fontSize = if (onBack != null) 22.sp else if (spec.windowWidthDp < 600) 24.sp else 28.sp,
                fontWeight = FontWeight.SemiBold)
            headerAction()
        }
    }
}

@Composable
internal fun InsightRow(title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    icon: String? = null, stacked: Boolean = false, enabled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp)
        .foldTactilePress(source, enabled = enabled)
        .clip(MaterialTheme.shapes.medium).foldInteractionLayer(source, enabled)
        .clickable(source, indication = null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RedesignSpacing.SectionGap)) {
        if (icon != null) CategoryIconView(icon, CategoryIconSlot.LEDGER_LIST, iconSizeOverride = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = RedesignTokens.InkPrimary)
            if (stacked) FoldLedgerBody(value, secondary = true)
        }
        if (!stacked) Text(value, Modifier.weight(1.35f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MaterialTheme.typography.titleSmall, color = RedesignTokens.InkPrimary)
        if (enabled) Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, tint = RedesignTokens.InkMuted, modifier = Modifier.size(15.dp))
    }
}

@Composable
internal fun InsightEmpty(label: String) {
    FoldLedgerEmptyGraphic(
        iconKey = PreviewIconKey.SPARKLE,
        title = label,
        tint = FoldLedgerTint.GOLD
    )
}

@Composable
internal fun InsightDesk(
    spec: AdaptiveLayoutSpec,
    clearance: LocalizedCutoutClearance,
    page: String?,
    select: (String) -> Unit,
    content: @Composable (AdaptiveLayoutSpec, LocalizedCutoutClearance) -> Unit
) {
    val fold = (spec.posture as? FoldingPosture.BookHalfOpened)?.takeIf { it.isSeparating }
    val controls = LocalFusion.current
    val moduleScroll = rememberLazyListState()
    val dual = page != null && spec.isDualPane
    FoldLedgerWorkArea(dual, Modifier.fillMaxSize(), split = .32f,
        foldStart = fold?.leftDp?.dp, foldEnd = fold?.leftDp?.let { (it + fold.hingeWidthDp).dp },
        leading = {
            Column(Modifier.fillMaxSize().padding(start = FoldLedgerWorkspaceTokens.PageInset,
                top = clearance.topDp.dp, bottom = LocalFLBottomBarHeight.current)) {
                Row(Modifier.fillMaxWidth().padding(start = clearance.startDp.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("洞察", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = RedesignTokens.InkPrimary)
                    FeatureControl("编辑洞察", "settings", controls.edit, floating = true)
                }
                LazyColumn(Modifier.weight(1f).selectableGroup().testTag("insight_modules")
                    .flScrollEdgeEffect(listState = moduleScroll, sides = FLScrollEdgeSides.Vertical),
                    contentPadding = PaddingValues(vertical = 10.dp), state = moduleScroll) {
                    items(controls.layout.visible, key = { it.key }) { card ->
                        val active = page == card.key
                        val source = remember { MutableInteractionSource() }
                        Row(Modifier.fillMaxWidth().heightIn(min = 51.dp)
                            .previewPress(source)
                            .foldConcentricSelection(
                                selected = active,
                                shape = FoldLedgerWorkspaceTokens.InsetShape,
                                idle = androidx.compose.ui.graphics.Color.Transparent,
                                compact = true
                            )
                            .foldInteractionLayer(source)
                            .selectable(active, source, null, role = androidx.compose.ui.semantics.Role.Tab, onClick = { select(card.key) })
                            .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            FeatureGlyph(card, 24.dp)
                            Text(card.label, fontSize = 14.sp, color = RedesignTokens.InkPrimary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }, trailing = {
            if (!dual) content(spec, clearance)
            else BoxWithConstraints(Modifier.fillMaxSize().testTag("insight_detail")) {
                val pane = calculateAdaptiveLayoutSpec(maxWidth.value.toInt(), maxHeight.value.toInt(),
                    navRailSide = spec.navRailSide).copy(isDualPane = false)
                content(pane, clearance.copy(startDp = 0f))
            }
        })
}
