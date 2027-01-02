package com.foldledger.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.AppThemeMode
import com.foldledger.app.core.data.DailyExpenseScheduler
import com.foldledger.app.core.data.parseReportTime
import com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService
import com.foldledger.app.core.data.moneyflow.MoneyFlowReminderScheduler
import com.foldledger.app.core.data.scheduled.ScheduledTransactionScheduler
import com.foldledger.app.core.data.subscriptions.SubscriptionReminderScheduler
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import com.foldledger.app.ui.ledger.LedgerRealApp
import com.foldledger.app.ui.update.AppUpdateHost
import com.foldledger.app.ui.update.AppUpdateViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    override fun onStop() {
        if (!isChangingConfigurations) (application as FoldLedgerApplication).appContainer.pauseDownloads()
        super.onStop()
    }

    private val updates by viewModels<AppUpdateViewModel>()
    private var dailyReportAt by mutableStateOf<java.time.ZonedDateTime?>(null)
    private val widgetEntry = MutableStateFlow<Pair<String, Long>?>(null)
    private val paymentTarget = MutableStateFlow(false)
    private val paymentSettingsTarget = MutableStateFlow(false)
    private val editTransactionTarget = MutableStateFlow<Long?>(null)
    private val scheduledTarget = MutableStateFlow(false)
    private val subscriptionTarget = MutableStateFlow<String?>(null)
    private val moneyFlowTarget = MutableStateFlow<String?>(null)
    private val container get() = (application as FoldLedgerApplication).appContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.BUILD_TYPE == "release") updates.start()
        applyAdaptiveMaxRefreshRate()
        applyEdgeToEdge(darkTheme = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        container.subscriptionReminders.start()
        container.scheduledScheduler.start()
        container.moneyFlowReminders.start()
        if (savedInstanceState == null) readTargets(intent)
        else dailyReportAt = parseReportTime(savedInstanceState.getString(DailyExpenseScheduler.REPORT_TIME))

        setContent {
            val themeMode by container.preferencesRepository.themeMode
                .collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
            val systemDark = isSystemInDarkTheme()
            val resolvedDark = when (themeMode) {
                AppThemeMode.FOLLOW_SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            if (FoldLedgerColors.darkMode.value != resolvedDark) {
                FoldLedgerColors.darkMode.value = resolvedDark
            }
            LaunchedEffect(resolvedDark) {
                applyEdgeToEdge(darkTheme = resolvedDark)
            }
            FoldLedgerDesignTheme(darkTheme = resolvedDark) {
                val appContent: @Composable () -> Unit = {
                    LedgerRealApp(
                        activity = this,
                        appContainer = container,
                        dailyReportAt = dailyReportAt,
                        onCloseDailyReport = { dailyReportAt = null },
                        subscriptionTarget = subscriptionTarget,
                        onSubscriptionTargetHandled = { subscriptionTarget.value = null },
                        widgetEntry = widgetEntry,
                        onWidgetHandled = { widgetEntry.value = null },
                        paymentTarget = paymentTarget,
                        onPaymentTargetHandled = { paymentTarget.value = false },
                        paymentSettingsTarget = paymentSettingsTarget,
                        onPaymentSettingsTargetHandled = { paymentSettingsTarget.value = false },
                        editTransactionTarget = editTransactionTarget,
                        onEditTransactionTargetHandled = { editTransactionTarget.value = null },
                        scheduledTarget = scheduledTarget,
                        onScheduledTargetHandled = { scheduledTarget.value = false },
                        moneyFlowTarget = moneyFlowTarget,
                        onMoneyFlowTargetHandled = { moneyFlowTarget.value = null }
                    )
                }
                if (BuildConfig.BUILD_TYPE == "release") AppUpdateHost(updates, appContent)
                else appContent()
            }
        }
    }

    private fun applyEdgeToEdge(darkTheme: Boolean) {
        val barStyle = if (darkTheme) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
    }

    @Deprecated("System dispatch for both ActivityResult and external intents")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        val external = BuildConfig.BUILD_TYPE == "release" && intent.component?.packageName != packageName
        super.startActivityForResult(intent, requestCode, options)
        if (external) updates.leftForExternal()
    }

    override fun onResume() {
        super.onResume()
        if (BuildConfig.BUILD_TYPE == "release") updates.resumed()
        applyAdaptiveMaxRefreshRate()
        container.subscriptionReminders.reschedule()
        container.scheduledScheduler.reschedule()
        container.moneyFlowReminders.reschedule()
        container.dailyExpense.reschedule()
        if (!container.paymentDiagnostics.state.value.listenerConnected) {
            com.foldledger.app.core.data.autoaccounting.PaymentNoticeListener.requestRebindIfAuthorized(this)
        }
    }

    /**
     * 自适应请求当前屏幕支持的最大刷新率（如 120Hz / 144Hz），
     * 避免高刷设备在 Compose 动效期间被系统动态降频锁至 60Hz。
     */
    @Suppress("DEPRECATION")
    private fun applyAdaptiveMaxRefreshRate() {
        runCatching {
            val activeDisplay: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: windowManager.defaultDisplay
            } else {
                windowManager.defaultDisplay
            } ?: return
            val currentMode = activeDisplay.mode ?: return
            val bestMode = activeDisplay.supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: currentMode
            val params = window.attributes
            var changed = false
            if (params.preferredDisplayModeId != bestMode.modeId) {
                params.preferredDisplayModeId = bestMode.modeId
                changed = true
            }
            if (params.preferredRefreshRate != bestMode.refreshRate) {
                params.preferredRefreshRate = bestMode.refreshRate
                changed = true
            }
            if (changed) {
                window.attributes = params
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(DailyExpenseScheduler.REPORT_TIME, dailyReportAt?.toString())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readTargets(intent)
    }

    private fun readTargets(intent: Intent?) {
        val action = intent?.action
        if (action == com.foldledger.app.widget.TODAY) dailyReportAt = java.time.ZonedDateTime.now()
        if (action != null && com.foldledger.app.widget.widgetDestination(action) != null) {
            dailyReportAt = null
            widgetEntry.value = action to intent.getLongExtra("bill", -1L)
        }
        if (intent?.action == DailyExpenseScheduler.OPEN_ACTION) {
            dailyReportAt = parseReportTime(intent.getStringExtra(DailyExpenseScheduler.REPORT_TIME))
        }
        if (intent?.action == PaymentAccessibilityService.OPEN_QUEUE) paymentTarget.value = true
        if (intent?.action == PaymentAccessibilityService.OPEN_SETTINGS) paymentSettingsTarget.value = true
        if (intent?.action == PaymentAccessibilityService.OPEN_EDIT_TRANSACTION) {
            editTransactionTarget.value = intent.getLongExtra(
                PaymentAccessibilityService.EDIT_TRANSACTION_ID, 0L
            ).takeIf { it > 0L }
        }
        if (intent?.action == ScheduledTransactionScheduler.OPEN_ACTION) scheduledTarget.value = true
        if (intent?.action == MoneyFlowReminderScheduler.OPEN_ACTION) {
            moneyFlowTarget.value = intent.getStringExtra(MoneyFlowReminderScheduler.ITEM_NOTIFICATION_KEY)
                ?.takeIf { it.isNotBlank() }
        }
        if (intent?.action != SubscriptionReminderScheduler.OPEN_ACTION) return
        subscriptionTarget.value = intent.getStringExtra(SubscriptionReminderScheduler.SUBSCRIPTION_KEY)
            ?.takeIf { it.length == 36 }
    }
}
