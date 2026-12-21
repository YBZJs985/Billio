package com.foldledger.app.ui.settings

import com.foldledger.app.ui.components.settingsSurface
import com.foldledger.app.core.designsystem.GlassPalette
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.StrokeCap
import com.foldledger.app.ui.components.liquidPreview
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.FoldLedgerIconAction
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldLedgerCard
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens

@Composable
internal fun FoldLedgerSettingsGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    inlineTitle: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val fonts = LocalPreviewFontSet.current
    if (inlineTitle) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .settingsSurface().padding(horizontal = 6.dp)
                .padding(vertical = 6.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.4.sp,
                    color = FoldLedgerColors.WarmMutedInk
                ),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            )
            content()
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.4.sp,
                    color = FoldLedgerColors.WarmMutedInk
                ),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal = 6.dp)) {
                content()
            }
        }
    }
}

internal fun settingsSectionGlyph(section: SettingsSection): BillioFeatureGlyph = when (section) {
    SettingsSection.LEDGERS -> BillioFeatureGlyph.LEDGER_BOOKS
    SettingsSection.ASSETS -> BillioFeatureGlyph.ASSET_ACCOUNTS
    SettingsSection.CATEGORIES -> BillioFeatureGlyph.CATEGORY_MANAGEMENT
    SettingsSection.SCHEDULED -> BillioFeatureGlyph.SCHEDULED_ACCOUNTING
    SettingsSection.AUTO_ACCOUNTING -> BillioFeatureGlyph.AUTO_ACCOUNTING
    SettingsSection.DATA -> BillioFeatureGlyph.DATA_MANAGEMENT
    SettingsSection.NOTIFICATIONS -> BillioFeatureGlyph.NOTIFICATIONS
    SettingsSection.APPEARANCE -> BillioFeatureGlyph.APPEARANCE
    SettingsSection.FEEDBACK -> BillioFeatureGlyph.FEEDBACK
    SettingsSection.AI -> BillioFeatureGlyph.SPARKLE_INSIGHT
    SettingsSection.PRIVACY -> BillioFeatureGlyph.PRIVACY
    SettingsSection.ABOUT -> BillioFeatureGlyph.ABOUT
}

@Composable
internal fun FoldLedgerSettingsEntryRow(
    section: SettingsSection,
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showDivider: Boolean = false,
    badgeCount: Int = 0,
    tag: String? = null
) {
    val fonts = LocalPreviewFontSet.current
    val source = remember(title) { MutableInteractionSource() }
    val glyph = settingsSectionGlyph(section)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics { this.selected = selected }
                .foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                .clip(FoldLedgerWorkspaceTokens.ControlShape)
                .then(if (selected) Modifier.background(GlassPalette.selectionWash).drawBehind {
                    val start = Offset(2.dp.toPx(), center.y - 10.dp.toPx())
                    drawLine(FoldLedgerColors.AccentYellow, start, start.copy(y = center.y + 10.dp.toPx()),
                        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                } else Modifier)
                .foldInteractionLayer(source, outline = FoldLedgerWorkspaceTokens.ControlShape)
                .clickable(source, indication = null, role = Role.Button, onClick = onClick)
                .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BillioFeatureIcon(
                glyph = glyph,
                size = 22.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = TextStyle(
                        fontFamily = fonts.sans,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = FoldLedgerColors.WarmInk
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = TextStyle(
                            fontFamily = fonts.sans,
                            fontSize = 11.5.sp,
                            color = FoldLedgerColors.WarmMutedInk
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (badgeCount > 0) {
                FoldLedgerStatusPill(badgeCount.toString(), FoldLedgerTint.AMBER)
            }
            if (!selected) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                    contentDescription = null,
                    tint = FoldLedgerColors.WarmMutedInk,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        if (showDivider && !selected) {
            HorizontalDivider(
                color = FoldLedgerColors.WarmLine,
                thickness = FoldLedgerWorkspaceTokens.DividerThickness,
                modifier = Modifier.padding(start = 38.dp, end = 4.dp)
            )
        }
    }
}

@Composable
internal fun FoldLedgerSettingsSubHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fonts = LocalPreviewFontSet.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_sub_header"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FoldLedgerIconAction(
            icon = previewIcon(PreviewIconKey.CHEVRON_LEFT),
            label = "返回管理",
            onClick = onBack,
            circular = true,
            containerColor = RedesignTokens.SheetSurface,
            modifier = Modifier.testTag("settings_back_btn")
        )
        Text(
            text = title,
            style = TextStyle(
                fontFamily = fonts.sans,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = FoldLedgerColors.WarmInk
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
