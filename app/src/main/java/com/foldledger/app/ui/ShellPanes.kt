package com.foldledger.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.DualPanePairing
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.designsystem.LocalFoldLedgerTokens
import com.foldledger.app.core.model.QuickEntryDraft
import com.foldledger.app.core.model.TransactionType

@Composable
internal fun PrimaryWorkspacePane(
    uiState: MainShellUiState,
    spec: AdaptiveLayoutSpec,
    onNavRailSideChange: (NavRailSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFoldLedgerTokens.current
    val verticalGap = if (spec.isShortHeight) tokens.spacing.xs else tokens.spacing.md

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(verticalGap)
    ) {
        Text(
            text = uiState.selectedDestination.label,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("destination_title")
        )

        val summaryItems = listOf(
            "窗口规格" to "${spec.windowWidthDp}×${spec.windowHeightDp}dp · ${spec.layoutMode.name}",
            "账单记录" to "${uiState.activeTransactionCount} 条"
        )

        if (spec.summaryGridColumns >= 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
            ) {
                summaryItems.forEach { (title, value) ->
                    SummaryMetricCard(
                        title = title,
                        value = value,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            summaryItems.forEach { (title, value) ->
                SummaryMetricCard(
                    title = title,
                    value = value,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Card(
            shape = RoundedCornerShape(tokens.radius.md),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .testTag("adaptive_metrics_card")
        ) {
            Column(
                modifier = Modifier.padding(tokens.spacing.md),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
            ) {
                Text(
                    text = "分类列数: ${spec.categoryGridColumns} · 导航: ${spec.navigationChrome.name} (${spec.navRailSide.name})",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "记账容器: ${spec.quickEntryPresentation.name} · 矮屏紧凑: ${spec.isShortHeight}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!spec.isDualPane && uiState.selectedDestination == AppDestination.SETTINGS) {
            NavRailSidePreferenceCard(
                currentSide = uiState.navRailSide,
                onNavRailSideChange = onNavRailSideChange
            )
        }
    }
}

@Composable
internal fun SummaryMetricCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFoldLedgerTokens.current
    Card(
        shape = RoundedCornerShape(tokens.radius.md),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.md),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
internal fun QuickEntryPanelCard(
    draft: QuickEntryDraft,
    spec: AdaptiveLayoutSpec,
    closable: Boolean,
    onClose: () -> Unit,
    onDraftTypeChange: (TransactionType) -> Unit,
    onDraftAmountChange: (String) -> Unit,
    onDraftNoteChange: (String) -> Unit,
    onClearDraft: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFoldLedgerTokens.current
    val spacing = if (spec.isShortHeight) tokens.spacing.xs else tokens.spacing.sm

    Surface(
        shape = RoundedCornerShape(tokens.radius.lg),
        tonalElevation = tokens.elevation.level2,
        shadowElevation = tokens.elevation.level2,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .padding(tokens.spacing.md)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "快速记账",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (closable) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("btn_close_quick_entry")
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                FilterChip(
                    selected = draft.type == TransactionType.EXPENSE,
                    onClick = { onDraftTypeChange(TransactionType.EXPENSE) },
                    label = { Text("支出") },
                    modifier = Modifier.testTag("chip_type_expense")
                )
                FilterChip(
                    selected = draft.type == TransactionType.INCOME,
                    onClick = { onDraftTypeChange(TransactionType.INCOME) },
                    label = { Text("收入") },
                    modifier = Modifier.testTag("chip_type_income")
                )
            }

            OutlinedTextField(
                value = draft.amountInput,
                onValueChange = onDraftAmountChange,
                label = { Text("金额") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_draft_amount")
            )

            OutlinedTextField(
                value = draft.note,
                onValueChange = onDraftNoteChange,
                label = { Text("备注") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_draft_note")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
            ) {
                OutlinedButton(
                    onClick = onClearDraft,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_clear_draft")
                ) {
                    Text("清空")
                }
                Button(
                    onClick = { if (closable) onClose() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("btn_draft_ready")
                ) {
                    Text("保留草稿")
                }
            }
        }
    }
}

@Composable
internal fun StatsDetailPaneCard(modifier: Modifier = Modifier) {
    val tokens = LocalFoldLedgerTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.radius.lg),
        tonalElevation = tokens.elevation.level2,
        shadowElevation = tokens.elevation.level2,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .padding(tokens.spacing.md)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            Text(
                text = DualPanePairing.STATS_OVERVIEW_AND_DETAIL.secondaryRole,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "按分类占比与趋势下钻（M3 实现）",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SettingsDetailPaneCard(
    currentSide: NavRailSide,
    onNavRailSideChange: (NavRailSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFoldLedgerTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.radius.lg),
        tonalElevation = tokens.elevation.level2,
        shadowElevation = tokens.elevation.level2,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .padding(tokens.spacing.md)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            Text(
                text = DualPanePairing.SETTINGS_MENU_AND_DETAIL.secondaryRole,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            NavRailSidePreferenceCard(
                currentSide = currentSide,
                onNavRailSideChange = onNavRailSideChange
            )
        }
    }
}

@Composable
internal fun NavRailSidePreferenceCard(
    currentSide: NavRailSide,
    onNavRailSideChange: (NavRailSide) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalFoldLedgerTokens.current
    Card(
        shape = RoundedCornerShape(tokens.radius.md),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.md),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)
        ) {
            Text(
                text = "侧边导航栏位置",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                FilterChip(
                    selected = currentSide == NavRailSide.RIGHT,
                    onClick = { onNavRailSideChange(NavRailSide.RIGHT) },
                    label = { Text("右侧（默认）") },
                    modifier = Modifier.testTag("toggle_nav_rail_right")
                )
                FilterChip(
                    selected = currentSide == NavRailSide.LEFT,
                    onClick = { onNavRailSideChange(NavRailSide.LEFT) },
                    label = { Text("左侧") },
                    modifier = Modifier.testTag("toggle_nav_rail_left")
                )
            }
        }
    }
}
