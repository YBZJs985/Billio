package com.foldledger.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FeedbackController
import com.foldledger.app.ui.designpreview.PreviewCategory

internal enum class SettingsGroup(val title: String) {
    COMMON("账本、资产与分类"),
    DATA_AND_REMINDERS("自动记账与数据"),
    EXPERIENCE("使用偏好"),
    SYSTEM("应用信息")
}

internal enum class SettingsSection(
    val title: String,
    val group: SettingsGroup
) {
    LEDGERS("账本管理", SettingsGroup.COMMON),
    ASSETS("资产账户", SettingsGroup.COMMON),
    CATEGORIES("分类管理", SettingsGroup.COMMON),
    SCHEDULED("定时记账", SettingsGroup.DATA_AND_REMINDERS),
    AUTO_ACCOUNTING("自动记账", SettingsGroup.DATA_AND_REMINDERS),
    AI("Billio AI 与模型配置", SettingsGroup.DATA_AND_REMINDERS),
    DATA("数据管理", SettingsGroup.DATA_AND_REMINDERS),
    NOTIFICATIONS("通知与提醒", SettingsGroup.DATA_AND_REMINDERS),
    APPEARANCE("外观与布局", SettingsGroup.EXPERIENCE),
    FEEDBACK("声音与触感", SettingsGroup.EXPERIENCE),
    PRIVACY("隐私与安全", SettingsGroup.SYSTEM),
    ABOUT("关于 Billio 折叠记账", SettingsGroup.SYSTEM)
}

internal enum class DailyDelivery { OFF, APP_BLOCKED, CHANNEL_BLOCKED, SCHEDULED }

internal fun dailyDelivery(enabled: Boolean, notifications: Boolean, channel: Boolean) = when {
    !enabled -> DailyDelivery.OFF
    !notifications -> DailyDelivery.APP_BLOCKED
    !channel -> DailyDelivery.CHANNEL_BLOCKED
    else -> DailyDelivery.SCHEDULED
}

internal val SettingsWorkspaceCallbacks.dailyDelivery: DailyDelivery
    get() = dailyDelivery(dailyExpense.enabled, notificationAvailable, dailyChannelEnabled)

@Composable
internal fun SettingsSection.displayTitle(): String = if (this == SettingsSection.ABOUT) {
    "关于 " + androidx.compose.ui.res.stringResource(com.foldledger.app.R.string.app_name)
} else title

internal data class SettingsWorkspaceCallbacks(
    val spec: AdaptiveLayoutSpec,
    val feedbackController: FeedbackController,
    val expenseCategories: List<PreviewCategory>,
    val incomeCategories: List<PreviewCategory>,
    val archivedCategoryCount: Int,
    val importBatchCount: Int,
    val notificationAvailable: Boolean,
    val onNavRailSideChange: (NavRailSide) -> Unit,
    val onCreateCategory: (TransactionType, Long?, String, String) -> Unit,
    val onUpdateCategory: (Long, String, String) -> Unit,
    val onReorderCategories: (List<Long>) -> Unit,
    val onQueryDeleteImpact: suspend (Long) -> CategoryDeleteImpact,
    val onDeleteCategory: (Long, Long?, Long?) -> Unit,
    val onOpenOrganizeSheet: () -> Unit,
    val onImportPersonalTemplate: () -> Unit,
    val onOpenDataManagement: () -> Unit,
    val onStartQuickImport: () -> Unit,
    val onEnableNotifications: () -> Unit,
    val dailyExpense: com.foldledger.app.core.data.DailyExpenseSettings = com.foldledger.app.core.data.DailyExpenseSettings(),
    val onDailyExpenseChange: (com.foldledger.app.core.data.DailyExpenseSettings) -> Unit = {},
    val dailyChannelEnabled: Boolean = true,
    val onOpenDailyChannel: () -> Unit = {},
    val pendingPaymentCount: Int = 0,
    val autoAccountingContent: @Composable (Modifier) -> Unit = {},
    val bookCount: Int = 0,
    val activeBookName: String = "",
    val assetCount: Int = 0,
    val netWorthSummary: String = "",
    val scheduledRuleCount: Int = 0,
    val pendingScheduledCount: Int = 0,
    val requestedSection: SettingsSection? = null,
    val onRequestedSectionHandled: () -> Unit = {},
    val ledgersContent: @Composable (Modifier) -> Unit = {},
    val assetsContent: @Composable (Modifier) -> Unit = {},
    val scheduledContent: @Composable (Modifier) -> Unit = {}
)
