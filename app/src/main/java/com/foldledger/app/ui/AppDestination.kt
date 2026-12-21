package com.foldledger.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 主导航目的地（三大核心分区）。
 */
enum class AppDestination(
    val label: String,
    val icon: ImageVector,
    val testTag: String
) {
    LEDGER(
        label = "账单",
        icon = Icons.Outlined.Home,
        testTag = "nav_item_ledger"
    ),
    STATS(
        label = "统计",
        icon = Icons.Outlined.DateRange,
        testTag = "nav_item_stats"
    ),
    SETTINGS(
        label = "管理",
        icon = Icons.Outlined.Settings,
        testTag = "nav_item_settings"
    )
}
