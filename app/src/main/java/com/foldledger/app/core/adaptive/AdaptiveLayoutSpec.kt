package com.foldledger.app.core.adaptive

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 窗口宽度断点（以实时窗口 dp 为依据，严禁使用物理像素分辨率判断）。
 */
enum class WindowWidthTier {
    COMPACT,  // < 600dp
    MEDIUM,   // 600dp .. 839dp
    EXPANDED  // >= 840dp
}

/**
 * 窗口高度断点。
 */
enum class WindowHeightTier {
    COMPACT,  // < 480dp
    MEDIUM,   // 480dp .. 899dp
    EXPANDED  // >= 900dp
}

/**
 * 折叠屏物理姿态抽象，用于避让铰链与适配桌面/书本半折态。
 */
@Immutable
sealed interface FoldingPosture {
    data object Flat : FoldingPosture

    data class BookHalfOpened(
        val hingeWidthDp: Int,
        val isSeparating: Boolean,
        val leftDp: Int? = null
    ) : FoldingPosture

    data class TabletopHalfOpened(
        val hingeHeightDp: Int,
        val isSeparating: Boolean
    ) : FoldingPosture
}

/**
 * 语义化应用布局形态，业务层与 UI 组件仅感知布局角色，不维护独立分叉业务代码。
 */
enum class AppLayoutMode {
    COMPACT_PORTRAIT,
    COMPACT_LANDSCAPE,
    MEDIUM_PORTRAIT,
    EXPANDED_DUAL_PANE
}

enum class NavigationChromeType {
    BOTTOM_BAR,
    NAVIGATION_RAIL
}

/**
 * 侧边纵向导航栏所在位置。
 * 默认位于右侧，释放纵向空间并贴合大屏双手握持右手热区；预留设置切换至左侧的能力。
 */
enum class NavRailSide {
    RIGHT,
    LEFT
}

/**
 * 双栏模式下的功能配对角色契约：
 * 两栏内容必须互补，禁止左右重复展示同一信息。
 */
enum class DualPanePairing(
    val primaryRole: String,
    val secondaryRole: String
) {
    LEDGER_AND_QUICK_ENTRY("账单流", "快速记账/详情"),
    STATS_OVERVIEW_AND_DETAIL("统计概览", "详细分析"),
    SETTINGS_MENU_AND_DETAIL("设置菜单", "设置详情")
}

enum class QuickEntryPresentation {
    BOTTOM_SHEET,
    CENTERED_SHEET,
    SIDE_PANE
}

/**
 * 全局共享的响应式布局规格契约。
 */
@Immutable
data class AdaptiveLayoutSpec(
    val windowWidthDp: Int,
    val windowHeightDp: Int,
    val widthTier: WindowWidthTier,
    val heightTier: WindowHeightTier,
    val posture: FoldingPosture,
    val layoutMode: AppLayoutMode,
    val navigationChrome: NavigationChromeType,
    val navRailSide: NavRailSide,
    val quickEntryPresentation: QuickEntryPresentation,
    val isDualPane: Boolean,
    val isShortHeight: Boolean,
    val categoryGridColumns: Int,
    val summaryGridColumns: Int,
    val contentMaxWidthDp: Int?,
    val hingeGapDp: Int
)

val LocalAdaptiveLayoutSpec = staticCompositionLocalOf {
    calculateAdaptiveLayoutSpec(
        windowWidthDp = 412,
        windowHeightDp = 915,
        posture = FoldingPosture.Flat,
        navRailSide = NavRailSide.RIGHT
    )
}

/**
 * 纯函数推导当前窗口应采用的自适应布局规格，便于单元测试覆盖全部边界形态。
 */
fun calculateAdaptiveLayoutSpec(
    windowWidthDp: Int,
    windowHeightDp: Int,
    posture: FoldingPosture = FoldingPosture.Flat,
    navRailSide: NavRailSide = NavRailSide.RIGHT
): AdaptiveLayoutSpec {
    val safeWidth = windowWidthDp.coerceAtLeast(1)
    val safeHeight = windowHeightDp.coerceAtLeast(1)

    val widthTier = when {
        safeWidth < 600 -> WindowWidthTier.COMPACT
        safeWidth < 840 -> WindowWidthTier.MEDIUM
        else -> WindowWidthTier.EXPANDED
    }

    val heightTier = when {
        safeHeight < 480 -> WindowHeightTier.COMPACT
        safeHeight < 900 -> WindowHeightTier.MEDIUM
        else -> WindowHeightTier.EXPANDED
    }

    val isBookSeparating =
        posture is FoldingPosture.BookHalfOpened && posture.isSeparating && safeWidth >= 600
    val layoutMode = when {
        widthTier == WindowWidthTier.EXPANDED || isBookSeparating ->
            AppLayoutMode.EXPANDED_DUAL_PANE

        heightTier == WindowHeightTier.COMPACT ||
            (widthTier == WindowWidthTier.COMPACT && safeWidth > safeHeight) ->
            AppLayoutMode.COMPACT_LANDSCAPE

        widthTier == WindowWidthTier.MEDIUM ->
            AppLayoutMode.MEDIUM_PORTRAIT

        else ->
            AppLayoutMode.COMPACT_PORTRAIT
    }

    val isDualPane = layoutMode == AppLayoutMode.EXPANDED_DUAL_PANE
    val navigationChrome = when (layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT -> NavigationChromeType.BOTTOM_BAR
        AppLayoutMode.COMPACT_LANDSCAPE,
        AppLayoutMode.MEDIUM_PORTRAIT,
        AppLayoutMode.EXPANDED_DUAL_PANE -> NavigationChromeType.NAVIGATION_RAIL
    }

    val quickEntryPresentation = when (layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT,
        AppLayoutMode.COMPACT_LANDSCAPE -> QuickEntryPresentation.BOTTOM_SHEET
        AppLayoutMode.MEDIUM_PORTRAIT -> QuickEntryPresentation.CENTERED_SHEET
        AppLayoutMode.EXPANDED_DUAL_PANE -> QuickEntryPresentation.SIDE_PANE
    }

    val isShortHeight = safeHeight < 680

    val categoryGridColumns = when (layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT -> if (safeWidth >= 420) 5 else 4
        AppLayoutMode.COMPACT_LANDSCAPE -> 5
        AppLayoutMode.MEDIUM_PORTRAIT -> 6
        AppLayoutMode.EXPANDED_DUAL_PANE -> 4
    }

    val summaryGridColumns = when (layoutMode) {
        AppLayoutMode.COMPACT_PORTRAIT -> 1
        AppLayoutMode.COMPACT_LANDSCAPE,
        AppLayoutMode.MEDIUM_PORTRAIT,
        AppLayoutMode.EXPANDED_DUAL_PANE -> 2
    }

    val contentMaxWidthDp = when (layoutMode) {
        AppLayoutMode.MEDIUM_PORTRAIT -> 680
        else -> null
    }

    val hingeGapDp = when (posture) {
        is FoldingPosture.BookHalfOpened -> maxOf(posture.hingeWidthDp, 16)
        else -> if (isDualPane) 16 else 0
    }

    return AdaptiveLayoutSpec(
        windowWidthDp = safeWidth,
        windowHeightDp = safeHeight,
        widthTier = widthTier,
        heightTier = heightTier,
        posture = posture,
        layoutMode = layoutMode,
        navigationChrome = navigationChrome,
        navRailSide = navRailSide,
        quickEntryPresentation = quickEntryPresentation,
        isDualPane = isDualPane,
        isShortHeight = isShortHeight,
        categoryGridColumns = categoryGridColumns,
        summaryGridColumns = summaryGridColumns,
        contentMaxWidthDp = contentMaxWidthDp,
        hingeGapDp = hingeGapDp
    )
}
