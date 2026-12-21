package com.foldledger.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.NavigationChromeType
import com.foldledger.app.core.adaptive.QuickEntryPresentation
import com.foldledger.app.core.designsystem.LocalFoldLedgerTokens
import com.foldledger.app.core.model.QuickEntryDraft
import com.foldledger.app.core.model.TransactionType

/**
 * 折叠屏与直板机共享的应用壳层骨架（M0 验证用）。
 * - 外屏竖屏：底部导航栏 + 高信息密度单栏。
 * - 内屏横屏：默认右侧常驻纵向导航栏（支持设置切换至左侧）+ 按功能互补的动态双栏布局。
 * - 内屏竖屏：按窗口可用宽度重组信息密度，不简单放大外屏。
 */
@Composable
fun AdaptiveAppShell(
    uiState: MainShellUiState,
    onSelectDestination: (AppDestination) -> Unit,
    onToggleQuickEntry: (Boolean) -> Unit,
    onDraftTypeChange: (TransactionType) -> Unit,
    onDraftAmountChange: (String) -> Unit,
    onDraftNoteChange: (String) -> Unit,
    onClearDraft: () -> Unit,
    onNavRailSideChange: (NavRailSide) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val spec = LocalAdaptiveLayoutSpec.current
    val tokens = LocalFoldLedgerTokens.current

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            bottomBar = {
                if (spec.navigationChrome == NavigationChromeType.BOTTOM_BAR) {
                    NavigationBar(modifier = Modifier.testTag("nav_bottom_bar")) {
                        AppDestination.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = uiState.selectedDestination == destination,
                                onClick = { onSelectDestination(destination) },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) },
                                modifier = Modifier.testTag(destination.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (!spec.isDualPane && !uiState.draft.isPanelExpanded) {
                    FloatingActionButton(
                        onClick = { onToggleQuickEntry(true) },
                        modifier = Modifier.testTag("fab_quick_entry")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "记一笔")
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (spec.navigationChrome == NavigationChromeType.NAVIGATION_RAIL &&
                    spec.navRailSide == NavRailSide.LEFT
                ) {
                    AppNavigationRail(
                        selectedDestination = uiState.selectedDestination,
                        onSelectDestination = onSelectDestination
                    )
                }

                if (spec.isDualPane) {
                    DualPaneWorkspace(
                        uiState = uiState,
                        spec = spec,
                        onDraftTypeChange = onDraftTypeChange,
                        onDraftAmountChange = onDraftAmountChange,
                        onDraftNoteChange = onDraftNoteChange,
                        onClearDraft = onClearDraft,
                        onNavRailSideChange = onNavRailSideChange,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(tokens.spacing.md)
                            .testTag("dual_pane_container")
                    )
                } else {
                    SinglePaneWorkspace(
                        uiState = uiState,
                        spec = spec,
                        onNavRailSideChange = onNavRailSideChange,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(tokens.spacing.md)
                    )
                }

                if (spec.navigationChrome == NavigationChromeType.NAVIGATION_RAIL &&
                    spec.navRailSide == NavRailSide.RIGHT
                ) {
                    AppNavigationRail(
                        selectedDestination = uiState.selectedDestination,
                        onSelectDestination = onSelectDestination
                    )
                }
            }
        }

        if (!spec.isDualPane && uiState.draft.isPanelExpanded) {
            BackHandler(enabled = true) {
                onToggleQuickEntry(false)
            }
            QuickEntryOverlayContainer(
                draft = uiState.draft,
                spec = spec,
                onDismiss = { onToggleQuickEntry(false) },
                onDraftTypeChange = onDraftTypeChange,
                onDraftAmountChange = onDraftAmountChange,
                onDraftNoteChange = onDraftNoteChange,
                onClearDraft = onClearDraft
            )
        }
    }
}

@Composable
private fun AppNavigationRail(
    selectedDestination: AppDestination,
    onSelectDestination: (AppDestination) -> Unit
) {
    NavigationRail(modifier = Modifier.testTag("nav_rail")) {
        AppDestination.entries.forEach { destination ->
            NavigationRailItem(
                selected = selectedDestination == destination,
                onClick = { onSelectDestination(destination) },
                icon = { Icon(destination.icon, contentDescription = destination.label) },
                label = { Text(destination.label) },
                modifier = Modifier.testTag(destination.testTag)
            )
        }
    }
}

@Composable
private fun DualPaneWorkspace(
    uiState: MainShellUiState,
    spec: AdaptiveLayoutSpec,
    onDraftTypeChange: (TransactionType) -> Unit,
    onDraftAmountChange: (String) -> Unit,
    onDraftNoteChange: (String) -> Unit,
    onClearDraft: () -> Unit,
    onNavRailSideChange: (NavRailSide) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier) {
        PrimaryWorkspacePane(
            uiState = uiState,
            spec = spec,
            onNavRailSideChange = onNavRailSideChange,
            modifier = Modifier
                .weight(1.1f)
                .fillMaxHeight()
                .testTag("primary_pane")
        )
        Spacer(modifier = Modifier.width(spec.hingeGapDp.dp))
        val secondaryModifier = Modifier
            .weight(0.9f)
            .fillMaxHeight()
        when (uiState.selectedDestination) {
            AppDestination.LEDGER -> QuickEntryPanelCard(
                draft = uiState.draft,
                spec = spec,
                closable = false,
                onClose = {},
                onDraftTypeChange = onDraftTypeChange,
                onDraftAmountChange = onDraftAmountChange,
                onDraftNoteChange = onDraftNoteChange,
                onClearDraft = onClearDraft,
                modifier = secondaryModifier.testTag("secondary_pane_quick_entry")
            )

            AppDestination.STATS -> StatsDetailPaneCard(
                modifier = secondaryModifier.testTag("secondary_pane_stats_detail")
            )

            AppDestination.SETTINGS -> SettingsDetailPaneCard(
                currentSide = uiState.navRailSide,
                onNavRailSideChange = onNavRailSideChange,
                modifier = secondaryModifier.testTag("secondary_pane_settings_detail")
            )
        }
    }
}

@Composable
private fun SinglePaneWorkspace(
    uiState: MainShellUiState,
    spec: AdaptiveLayoutSpec,
    onNavRailSideChange: (NavRailSide) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter
    ) {
        val maxWidthModifier = spec.contentMaxWidthDp?.let { maxDp ->
            Modifier.widthIn(max = maxDp.dp)
        } ?: Modifier

        PrimaryWorkspacePane(
            uiState = uiState,
            spec = spec,
            onNavRailSideChange = onNavRailSideChange,
            modifier = maxWidthModifier
                .fillMaxSize()
                .testTag("primary_pane")
        )
    }
}

@Composable
private fun QuickEntryOverlayContainer(
    draft: QuickEntryDraft,
    spec: AdaptiveLayoutSpec,
    onDismiss: () -> Unit,
    onDraftTypeChange: (TransactionType) -> Unit,
    onDraftAmountChange: (String) -> Unit,
    onDraftNoteChange: (String) -> Unit,
    onClearDraft: () -> Unit
) {
    val tokens = LocalFoldLedgerTokens.current
    val sheetAlignment = when (spec.quickEntryPresentation) {
        QuickEntryPresentation.CENTERED_SHEET -> Alignment.Center
        QuickEntryPresentation.BOTTOM_SHEET,
        QuickEntryPresentation.SIDE_PANE -> Alignment.BottomCenter
    }
    val overlayModifier = if (spec.quickEntryPresentation == QuickEntryPresentation.CENTERED_SHEET) {
        Modifier.widthIn(max = 520.dp)
    } else {
        Modifier.fillMaxWidth()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
            .safeDrawingPadding()
            .imePadding()
            .padding(tokens.spacing.md),
        contentAlignment = sheetAlignment
    ) {
        QuickEntryPanelCard(
            draft = draft,
            spec = spec,
            closable = true,
            onClose = onDismiss,
            onDraftTypeChange = onDraftTypeChange,
            onDraftAmountChange = onDraftAmountChange,
            onDraftNoteChange = onDraftNoteChange,
            onClearDraft = onClearDraft,
            modifier = overlayModifier
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                )
                .testTag("quick_entry_overlay_panel")
        )
    }
}
