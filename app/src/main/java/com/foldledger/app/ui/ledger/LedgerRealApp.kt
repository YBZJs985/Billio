package com.foldledger.app.ui.ledger
import com.foldledger.app.core.data.BillRowDensity
import com.foldledger.app.ui.designpreview.redesign.LocalBillRowDensity
import com.foldledger.app.core.designsystem.CategoryIconAssetLoader
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.data.InsightOverviewRepository
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import com.foldledger.app.ui.designpreview.redesign.LocalBillFlash
import com.foldledger.app.ui.components.LocalMonthSpend
import com.foldledger.app.ui.components.LocalMonthSummary
import com.foldledger.app.ui.designpreview.redesign.HomeHero
import com.foldledger.app.ui.designpreview.redesign.LocalHomeHero
import com.foldledger.app.ui.designpreview.redesign.LocalHeroBarsState
import com.foldledger.app.ui.runway.FusionControls
import com.foldledger.app.ui.runway.LocalFusion
import com.foldledger.app.ui.runway.EditInsights
import com.foldledger.app.core.data.FusionLayout
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.ui.insights.InsightDesk
import androidx.compose.runtime.key

import com.foldledger.app.ui.components.DialogFocus
import com.foldledger.app.ui.components.LocalDialogFocus
import com.foldledger.app.ui.components.focusBackdrop
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing
import com.foldledger.app.core.adaptive.NavRailSide
import android.Manifest
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalizedCutoutClearance
import com.foldledger.app.ui.insights.InsightOverview
import com.foldledger.app.ui.insights.RefundIndex
import com.foldledger.app.ui.insights.SubscriptionRadarWorkspace
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.core.data.cost.RunwayEngine
import com.foldledger.app.ui.runway.BillioFeatureCarousel
import com.foldledger.app.ui.forecast.ForecastViewModel
import com.foldledger.app.ui.forecast.ForecastWorkspace
import com.foldledger.app.ui.lifecycle.LifecycleViewModel
import com.foldledger.app.ui.lifecycle.LifecycleWorkspace
import com.foldledger.app.ui.lifecycle.LifecycleOverlays
import com.foldledger.app.ui.runway.RunwayViewModel
import com.foldledger.app.ui.runway.HistoricalCostWorkspace
import com.foldledger.app.ui.runway.RunwayWorkspace
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.ui.reimbursement.*
import com.foldledger.app.core.reimbursement.ClaimSnapshot
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.core.adaptive.calculateTopHeaderCutoutClearance
import com.foldledger.app.core.adaptive.rememberDisplayCutoutInfo
import com.foldledger.app.core.adaptive.rememberFoldingPosture
import com.foldledger.app.core.adaptive.rememberImeBottomDp
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.ui.calendar.CalendarBillOverlay
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.LocalMonthPickerSelection
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.settings.SettingsSection
import com.foldledger.app.ui.settings.SettingsWorkspace
import com.foldledger.app.ui.settings.SettingsWorkspaceCallbacks
import com.foldledger.app.ui.assets.AssetAccountPickerSheet
import com.foldledger.app.ui.assets.*
import com.foldledger.app.ui.assets.assetKindIcon
import com.foldledger.app.ui.assets.assetKindTint
import com.foldledger.app.ui.books.LedgerBookSwitcherSheet
import com.foldledger.app.ui.books.LedgerBooksPane
import com.foldledger.app.ui.scheduled.ScheduledAccountingPane
import com.foldledger.app.ui.scheduled.ScheduledRuleEditorSheet
import com.foldledger.app.ui.scheduled.ScheduledRulePrefill
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.data.observeDailyExpenses
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.StatsDetailPage
import com.foldledger.app.core.model.StatsDetailScope
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.components.rememberFeedbackController
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.repeatOnLifecycle
import com.foldledger.app.ui.components.MonthPickerSelection
import com.foldledger.app.ui.components.rememberSystemReduceMotion
import com.foldledger.app.ui.data.DataManagementOverlay
import com.foldledger.app.ui.data.DataManagementViewModel
import com.foldledger.app.ui.data.ImportWizardOverlay
import com.foldledger.app.ui.data.ImportWizardStep
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignImeNoteScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.foldledger.app.core.data.StatisticsReportRepository
import com.foldledger.app.core.data.moneyflow.CsvMoneyFlowExporter
import com.foldledger.app.core.data.subscriptions.SubscriptionReminderScheduler
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.moneyflow.MoneyFlowViewModel
import com.foldledger.app.ui.moneyflow.MoneyFlowWorkspace
import com.foldledger.app.ui.subscriptions.SUBSCRIPTIONS_TAB
import com.foldledger.app.widget.Quick
import com.foldledger.app.ui.subscriptions.SubscriptionViewModel
import com.foldledger.app.ui.subscriptions.SubscriptionWorkspace
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import com.foldledger.app.ui.statistics.LivingCostViewModel
import com.foldledger.app.ui.statistics.StatisticsReportViewModel
import com.foldledger.app.ui.statistics.StatisticsReportWorkspace
import com.foldledger.app.ui.statistics.StatisticsDetailDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun LedgerRealApp(
    activity: Activity,
    appContainer: AppContainer,
    subscriptionTarget: StateFlow<String?>,
    onSubscriptionTargetHandled: () -> Unit,
    widgetEntry: StateFlow<Pair<String, Long>?> = kotlinx.coroutines.flow.MutableStateFlow(null),
    onWidgetHandled: () -> Unit = {},
    paymentTarget: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false),
    onPaymentTargetHandled: () -> Unit = {},
    paymentSettingsTarget: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false),
    onPaymentSettingsTargetHandled: () -> Unit = {},
    editTransactionTarget: StateFlow<Long?> = kotlinx.coroutines.flow.MutableStateFlow(null),
    onEditTransactionTargetHandled: () -> Unit = {},
    scheduledTarget: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false),
    onScheduledTargetHandled: () -> Unit = {},
    moneyFlowTarget: StateFlow<String?> = kotlinx.coroutines.flow.MutableStateFlow(null),
    onMoneyFlowTargetHandled: () -> Unit = {},
    dailyReportAt: java.time.ZonedDateTime? = null,
    onCloseDailyReport: () -> Unit = {}
) {
    val ledgerViewModel: LedgerViewModel = viewModel(
        factory = LedgerViewModel.provideFactory(
            ledgerRepository = appContainer.ledgerRepository,
            preferencesStore = appContainer.preferencesRepository,
            legacyYearStatistics = false,
            ledgerBookRepository = appContainer.ledgerBooks,
            assetAccountRepository = appContainer.assetAccounts
        )
    )
    val dataViewModel: DataManagementViewModel = viewModel(
        factory = DataManagementViewModel.provideFactory(
            importRepository = appContainer.importExecutionRepository,
            backupRepository = appContainer.backupRestoreRepository
        )
    )
    val reportFactory = remember(appContainer) {
        viewModelFactory {
            initializer {
                StatisticsReportViewModel(
                    StatisticsReportRepository(appContainer.database),
                    createSavedStateHandle(),
                    monthStartDayFlow = appContainer.preferencesRepository.budget
                        .map { it.firstDay }
                        .distinctUntilChanged()
                )
            }
        }
    }
    val reportViewModel: StatisticsReportViewModel = viewModel(factory = reportFactory)
    val livingCostFactory = remember(appContainer) {
        viewModelFactory {
            initializer { LivingCostViewModel(appContainer.livingCostRepository, createSavedStateHandle()) }
        }
    }
    val livingCostViewModel: LivingCostViewModel = viewModel(factory = livingCostFactory)
    val runwayFactory = remember(appContainer) { viewModelFactory { initializer { RunwayViewModel(appContainer.runway, InsightOverviewRepository(appContainer.database),
        appContainer.moneyFlow) } } }
    val runwayModel: RunwayViewModel = viewModel(factory = runwayFactory)
    val forecastFactory = remember(appContainer) { viewModelFactory { initializer { ForecastViewModel(appContainer.forecast) } } }
    val forecastModel: ForecastViewModel = viewModel(factory = forecastFactory)
    val lifecycleFactory = remember(appContainer) { viewModelFactory { initializer { LifecycleViewModel(appContainer.lifecycle) } } }
    val lifecycleModel: LifecycleViewModel = viewModel(factory = lifecycleFactory)
    val moneyFlowFactory = remember(appContainer) { viewModelFactory { initializer { MoneyFlowViewModel(appContainer.moneyFlow) } } }
    val moneyFlowModel: MoneyFlowViewModel = viewModel(factory = moneyFlowFactory)
    var claimHome by rememberSaveable { mutableStateOf(false) }
    var fromInsights by rememberSaveable { mutableStateOf(false) }
    val claimEntryEnabled by appContainer.preferencesRepository.claimEntryEnabled.collectAsStateWithLifecycle<Boolean?>(null)
    val claims by remember(appContainer) { appContainer.claims.observe() }.collectAsStateWithLifecycle(ClaimSnapshot())
    var featurePage by rememberSaveable { mutableStateOf<FeatureCard?>(null) }
    val featureHapticView = androidx.compose.ui.platform.LocalView.current
    val subscriptionFactory = remember(appContainer) {
        viewModelFactory {
            initializer {
                SubscriptionViewModel(
                    repository = appContainer.subscriptions,
                    brandRegistry = appContainer.subscriptionBrandRegistry,
                    customImageStore = appContainer.subscriptionCustomImageStore,
                    saved = createSavedStateHandle()
                )
            }
        }
    }
    val subscriptionViewModel: SubscriptionViewModel = viewModel(factory = subscriptionFactory)
    val targetSubscription by subscriptionTarget.collectAsStateWithLifecycle()
    val targetMoneyFlow by moneyFlowTarget.collectAsStateWithLifecycle()
    val requestPaymentInbox by paymentTarget.collectAsStateWithLifecycle()
    val requestPaymentSettings by paymentSettingsTarget.collectAsStateWithLifecycle()
    val requestEditTransaction by editTransactionTarget.collectAsStateWithLifecycle()
    val requestScheduled by scheduledTarget.collectAsStateWithLifecycle()
    val pendingPayments by appContainer.autoAccounting.queue.collectAsStateWithLifecycle(emptyList())
    val scheduledRules by appContainer.scheduledTransactions.observeRules().collectAsStateWithLifecycle(emptyList())
    val pendingScheduledRuns by appContainer.scheduledTransactions.observePendingRuns().collectAsStateWithLifecycle(emptyList())
    var paymentInbox by rememberSaveable { mutableStateOf(false) }
    var paymentDiagnosticOpen by rememberSaveable { mutableStateOf(false) }
    var paymentFeedbackReport by rememberSaveable { mutableStateOf<String?>(null) }
    var aiConfigOpen by remember { mutableStateOf(false) }
    var settingsBack by remember { mutableIntStateOf(0) }
    var requestedSettingsSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var homeLedgerSwitcherOpen by rememberSaveable { mutableStateOf(false) }
    var entryLedgerPickerOpen by rememberSaveable { mutableStateOf(false) }
    var entryAssetPickerOpen by rememberSaveable { mutableStateOf(false) }
    val scheduledSessionSaver = remember {
        androidx.compose.runtime.saveable.listSaver<ScheduledEditorSession?, Any?>(
            save = { session ->
                if (session == null) emptyList()
                else {
                    val p = session.prefill
                    if (p == null) listOf(session.editingRuleId, false)
                    else listOf(
                        session.editingRuleId, true,
                        p.title, p.type.name, p.amountMinor, p.primaryCategoryId, p.subCategoryId, p.ledgerId, p.assetId, p.note
                    )
                }
            },
            restore = { list ->
                if (list.isEmpty()) null
                else {
                    val editingId = list[0] as Long?
                    val hasPrefill = list[1] as Boolean
                    val prefill = if (!hasPrefill) null else ScheduledRulePrefill(
                        title = list[2] as String,
                        type = TransactionType.valueOf(list[3] as String),
                        amountMinor = list[4] as Long,
                        primaryCategoryId = list[5] as Long?,
                        subCategoryId = list[6] as Long?,
                        ledgerId = list[7] as Long?,
                        assetId = list[8] as Long?,
                        note = list[9] as String
                    )
                    ScheduledEditorSession(editingRuleId = editingId, prefill = prefill)
                }
            }
        )
    }
    var scheduledSession by rememberSaveable(stateSaver = scheduledSessionSaver) { mutableStateOf<ScheduledEditorSession?>(null) }
    LaunchedEffect(requestPaymentInbox) {
        if (requestPaymentInbox) {
            paymentInbox = true
            onPaymentTargetHandled()
        }
    }
    LaunchedEffect(requestPaymentSettings) {
        if (requestPaymentSettings) {
            paymentInbox = false
            ledgerViewModel.selectTab(2)
            requestedSettingsSection = SettingsSection.AUTO_ACCOUNTING
            onPaymentSettingsTargetHandled()
        }
    }
    LaunchedEffect(requestEditTransaction) {
        val id = requestEditTransaction ?: return@LaunchedEffect
        ledgerViewModel.openEditEntryById(id)
        onEditTransactionTargetHandled()
    }
    LaunchedEffect(requestScheduled) {
        if (requestScheduled) {
            ledgerViewModel.selectTab(2)
            requestedSettingsSection = SettingsSection.SCHEDULED
            onScheduledTargetHandled()
        }
    }
    var notificationAvailable by remember { mutableStateOf(appContainer.subscriptionReminders.canNotify()) }
    val dailySettings by appContainer.dailyExpense.settings.collectAsStateWithLifecycle()
    val notificationManager = remember(activity) { activity.getSystemService(android.app.NotificationManager::class.java) }
    var appNotifications by remember { mutableStateOf(notificationManager.areNotificationsEnabled()) }
    var dailyChannel by remember { mutableStateOf(appContainer.dailyExpense.channelEnabled()) }
    var scheduledNotifications by remember { mutableStateOf(appContainer.scheduledScheduler.canNotify()) }
    var notificationAsked by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationAvailable = appContainer.subscriptionReminders.canNotify()
        appNotifications = notificationManager.areNotificationsEnabled()
        dailyChannel = appContainer.dailyExpense.channelEnabled()
        scheduledNotifications = appContainer.scheduledScheduler.canNotify()
        appContainer.dailyExpense.reschedule()
        appContainer.subscriptionReminders.reschedule()
        appContainer.moneyFlowReminders.reschedule()
    }
    fun enableNotifications(channel: String?) {
        val missing = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (missing && (!notificationAsked || activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            notificationAsked = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val settings = Intent(if (missing || channel == null || !appNotifications) Settings.ACTION_APP_NOTIFICATION_SETTINGS
                else Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            if (channel != null) settings.putExtra(Settings.EXTRA_CHANNEL_ID, channel)
            activity.startActivity(settings)
        }
    }
    val enableSubscriptionNotifications: () -> Unit = { enableNotifications(SubscriptionReminderScheduler.CHANNEL) }
    DisposableEffect(activity, reportViewModel, livingCostViewModel, runwayModel, forecastModel, lifecycleModel) {
        val lifecycle = (activity as androidx.lifecycle.LifecycleOwner).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reportViewModel.refreshDay()
                livingCostViewModel.refreshDay()
                runwayModel.refreshDay()
                forecastModel.refreshDay()
                lifecycleModel.refreshDay()
                subscriptionViewModel.refreshDay()
                moneyFlowModel.refreshDay()
                notificationAvailable = appContainer.subscriptionReminders.canNotify()
                appNotifications = notificationManager.areNotificationsEnabled()
                dailyChannel = appContainer.dailyExpense.channelEnabled()
                scheduledNotifications = appContainer.scheduledScheduler.canNotify()
                appContainer.scheduledScheduler.reschedule()
                appContainer.moneyFlowReminders.reschedule()
            }
        }
        val calendarChanges = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                reportViewModel.refreshDay()
                livingCostViewModel.refreshDay()
                runwayModel.refreshDay()
                forecastModel.refreshDay()
                lifecycleModel.refreshDay()
                subscriptionViewModel.refreshDay()
                moneyFlowModel.refreshDay()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(activity, calendarChanges, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            activity.unregisterReceiver(calendarChanges)
        }
    }
    val statsDetail by ledgerViewModel.statsDetail.collectAsStateWithLifecycle()
    val activeTabIndex by ledgerViewModel.activeTabIndex.collectAsStateWithLifecycle()
    val uiState by ledgerViewModel.uiState.collectAsStateWithLifecycle()
    val topNoteStats by ledgerViewModel.topNoteCategoryStats.collectAsStateWithLifecycle()
    val dataState by dataViewModel.uiState.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    val feedback = rememberFeedbackController()
    val feedbackView = LocalView.current
    var ledgerNotice by remember { mutableStateOf<String?>(null) }
    var noticeSequence by remember { mutableIntStateOf(0) }
    val feedbackLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ledgerViewModel, subscriptionViewModel, lifecycleModel, feedback, feedbackView, feedbackLifecycle) {
        feedbackLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                ledgerViewModel.entrySaved.collect { edited ->
                    feedback.perform(feedbackView, FeedbackCue.Saved)
                    ledgerNotice = if (edited) "已保存修改" else "记账成功"
                    noticeSequence++
                }
            }
            launch { ledgerViewModel.entryRecorded.collect(lifecycleModel::returnFromQuickEntry) }
            launch {
                ledgerViewModel.entryRestored.collect {
                    feedback.perform(feedbackView, FeedbackCue.Tick)
                    ledgerNotice = "已恢复账单"
                    noticeSequence++
                }
            }
            launch {
                subscriptionViewModel.feedbackCue.collect { cue ->
                    feedback.perform(feedbackView, cue)
                }
            }
            launch {
                moneyFlowModel.feedbackCue.collect { cue ->
                    feedback.perform(feedbackView, cue)
                }
            }
            launch {
                moneyFlowModel.notice.collect { msg ->
                    ledgerNotice = msg
                    noticeSequence++
                }
            }
        }
    }
    LaunchedEffect(noticeSequence) {
        if (ledgerNotice != null) {
            delay(2_200L)
            ledgerNotice = null
        }
    }

    val posture = rememberFoldingPosture(activity)
    val liveImeDp = rememberImeBottomDp()
    val rawCutoutInfo = rememberDisplayCutoutInfo()
    val density = LocalDensity.current.density.coerceAtLeast(1f)

    var containerOriginXDp by remember { mutableFloatStateOf(0f) }
    var containerOriginYDp by remember { mutableFloatStateOf(0f) }
    var datePickerEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    var showCategoryOrganizeSheet by rememberSaveable { mutableStateOf(false) }
    val billSaver = remember {
        androidx.compose.runtime.saveable.Saver<PreviewTransaction?, String>(
            save = { tx -> tx?.let { kotlinx.serialization.json.Json.encodeToString(PreviewTransaction.serializer(), it) } },
            restore = { value -> runCatching { kotlinx.serialization.json.Json.decodeFromString(PreviewTransaction.serializer(), value) }.getOrNull() }
        )
    }
    var actionTargetTx by rememberSaveable(stateSaver = billSaver) { mutableStateOf<PreviewTransaction?>(null) }
    var widgetBudget by rememberSaveable { mutableStateOf(false) }
    val entryRequest by widgetEntry.collectAsStateWithLifecycle()
    LaunchedEffect(entryRequest, uiState.books.isNotEmpty(), uiState.allCategories.isNotEmpty()) {
        val (action, bill) = entryRequest ?: return@LaunchedEffect
        if (uiState.books.isEmpty() || uiState.allCategories.isEmpty()) return@LaunchedEffect
        if (uiState.isEntryActive || uiState.isImeNoteOpen) {
            android.widget.Toast.makeText(activity, "请先完成当前账单", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            if (uiState.isCalendarOpen) ledgerViewModel.closeCalendar()
            if (uiState.isSearchOpen) ledgerViewModel.closeSearch()
            actionTargetTx = null
            featurePage = null
            val openSection: (SettingsSection) -> Unit = { section ->
                ledgerViewModel.selectTab(2)
                requestedSettingsSection = section
            }
            when (action) {
                Quick.TRANSFER.action -> ledgerViewModel.openTransferEntry()
                Quick.ASSETS.action -> openSection(SettingsSection.ASSETS)
                Quick.AUTO.action -> openSection(SettingsSection.AUTO_ACCOUNTING)
                Quick.SCHEDULE.action -> openSection(SettingsSection.SCHEDULED)
                Quick.BOOKS.action -> openSection(SettingsSection.LEDGERS)
                Quick.IMPORT.action -> dataViewModel.openImportWizard()
                Quick.SEARCH.action -> { ledgerViewModel.selectTab(0); ledgerViewModel.openSearch() }
                Quick.CALENDAR.action -> { ledgerViewModel.selectTab(0); ledgerViewModel.openCalendar() }
                Quick.BUDGET.action -> widgetBudget = true
                Quick.STATS.action -> ledgerViewModel.selectTab(1)
                Quick.SUBS.action -> ledgerViewModel.selectTab(SUBSCRIPTIONS_TAB)
                com.foldledger.app.widget.REMINDER -> {
                    ledgerViewModel.selectTab(2)
                    requestedSettingsSection = SettingsSection.NOTIFICATIONS
                }
                com.foldledger.app.widget.REPEAT -> {
                    val suggestion = runCatching { com.foldledger.app.widget.frequentBill(appContainer.database) }.getOrNull()
                    if (bill == -1L && suggestion == null && !ledgerViewModel.uiState.value.isEntryActive) {
                        android.widget.Toast.makeText(activity, "暂无常记推荐，先记一笔", android.widget.Toast.LENGTH_SHORT).show()
                        ledgerViewModel.openNewEntry()
                    } else if (suggestion?.transaction?.id == bill && !ledgerViewModel.uiState.value.isEntryActive) {
                        ledgerViewModel.openNewEntry(suggestion.transaction.type, suggestion)
                    } else android.widget.Toast.makeText(activity, "常记项目已变化，请重新选择", android.widget.Toast.LENGTH_SHORT).show()
                }
                else -> com.foldledger.app.widget.widgetEntryType(action)?.let { ledgerViewModel.openNewEntry(it) }
            }
        }
        onWidgetHandled()
    }
    var refundTarget by rememberSaveable { mutableStateOf<Long?>(null) }
    var timeTarget by rememberSaveable { mutableStateOf<Long?>(null) }
    var insightPage by rememberSaveable { mutableStateOf<String?>(null) }
    val subscriptionStateHolder = rememberSaveableStateHolder()
    val insightStates = rememberSaveableStateHolder()
    val openBillTime: (Long) -> Unit = remember { { timeTarget = it } }
    var refundedDeleteTarget by rememberSaveable(stateSaver = billSaver) { mutableStateOf<PreviewTransaction?>(null) }
    val layout by appContainer.preferencesRepository.fusionLayout.collectAsStateWithLifecycle(FusionLayout())
    val selectedNetWorth by appContainer.preferencesRepository.netWorthHero.collectAsStateWithLifecycle(false)
    val netWorthHero = layout.allowNetWorthHero && selectedNetWorth
    val homeCards = remember(layout, netWorthHero) { layout.homeCards(netWorthHero) }
    val heroBarsExpanded by appContainer.preferencesRepository.heroBarsExpanded.collectAsStateWithLifecycle(true)
    val toggleHeroBars: () -> Unit = remember(appContainer, coroutineScope, heroBarsExpanded) {
        {
            coroutineScope.launch {
                runCatching { appContainer.preferencesRepository.setHeroBarsExpanded(!heroBarsExpanded) }
            }
        }
    }
    var editingInsights by rememberSaveable { mutableStateOf(false) }
    val storedFeature by runwayModel.feature.collectAsStateWithLifecycle()
    var browsed by rememberSaveable { mutableStateOf<FeatureCard?>(null) }
    LaunchedEffect(layout.pinned) { if (layout.pinned != null) browsed = null }
    val controls = FusionControls(layout, update = { change ->
        coroutineScope.launch {
            try {
                appContainer.preferencesRepository.customize(change)
            } catch (_: java.io.IOException) {
                ledgerNotice = "未保存偏好，请重试"
                noticeSequence++
            }
        }
    }, edit = { editingInsights = true })
    val openRefunds: (Long) -> Unit = remember { { refundTarget = it } }
    val deleteWithRefundReview: (PreviewTransaction) -> Unit = { transaction ->
        coroutineScope.launch {
            if (transaction.type == TransactionType.EXPENSE && (appContainer.refunds.hasActiveRefunds(transaction.id) || appContainer.database.claimDao().find(transaction.id) != null)) {
                refundedDeleteTarget = transaction
            } else {
                ledgerViewModel.softDeleteTransaction(transaction)
            }
        }
    }

    var subscriptionSource by rememberSaveable { mutableIntStateOf(INSIGHTS_TAB) }
    val billSubscription: (Long) -> Unit = remember(ledgerViewModel, subscriptionViewModel, activeTabIndex) {
        { id ->
            subscriptionSource = activeTabIndex.takeUnless { it == SUBSCRIPTIONS_TAB } ?: INSIGHTS_TAB
            ledgerViewModel.selectTab(SUBSCRIPTIONS_TAB)
            subscriptionViewModel.fromBill(id)
        }
    }
    val billLifecycle: (Long) -> Unit = remember(ledgerViewModel, lifecycleModel) {
        { id ->
            ledgerViewModel.selectTab(0)
            featurePage = FeatureCard.LIFECYCLE
            lifecycleModel.fromBill(id)
        }
    }

    val selectHistoricalCost: () -> Unit = {
        val day = java.time.LocalDate.now()
        livingCostViewModel.selectCustomRange(day.minusDays(RunwayEngine.HISTORY), day.minusDays(1))
    }

    var documentRequest by rememberSaveable { mutableStateOf<DocumentRequest?>(null) }
    val moneyFlowCsvCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (documentRequest != DocumentRequest.MoneyFlowCsv) return@rememberLauncherForActivityResult
        documentRequest = null
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val snapshot = appContainer.moneyFlow.getSnapshotOnce()
                    val bytes = CsvMoneyFlowExporter.exportToCsvBytes(snapshot)
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("无法写入款项往来导出文件")
                    }
                    snapshot.allItems.size
                }.onSuccess { count ->
                    ledgerNotice = "已导出 $count 笔款项往来记录"
                    noticeSequence++
                }.onFailure { err ->
                    ledgerNotice = "导出款项往来失败：${err.message}"
                    noticeSequence++
                }
            }
        }
    }

    // Both the home deck and Insights open the same live workspace, with their own return path.
    val showFeature: @Composable (FeatureCard, AdaptiveLayoutSpec, LocalizedCutoutClearance, () -> Unit) -> Unit =
        { feature, spec, clearance, close ->
            when (feature) {
                FeatureCard.RUNWAY -> RunwayWorkspace(spec, clearance, runwayModel.state.collectAsStateWithLifecycle().value, runwayModel, close)
                FeatureCard.FORECAST -> ForecastWorkspace(spec, clearance, forecastModel.state.collectAsStateWithLifecycle().value, close)
                FeatureCard.COST -> HistoricalCostWorkspace(spec, clearance, livingCostViewModel, close)
                FeatureCard.LIFECYCLE -> LifecycleWorkspace(spec, clearance, lifecycleModel, close)
                FeatureCard.TIME -> com.foldledger.app.ui.insights.ConsumptionTimeWorkspace(
                    appContainer.consumptionTime, spec, clearance, onBack = close, onBills = ledgerViewModel::openStatsDetails)
                FeatureCard.ASSETS -> com.foldledger.app.ui.insights.InsightWorkspace(spec.copy(isDualPane = false), clearance,
                    "资产账户", close, overview = { item {
                        AssetAccountsPane(uiState.assetPortfolio, appContainer.assetAccounts,
                            { ledgerNotice = it; noticeSequence++ }, Modifier.widthIn(max = 680.dp))
                    } }, details = {})
                FeatureCard.PRICE, FeatureCard.BUDGET, FeatureCard.SAVINGS -> Unit
                FeatureCard.ANNUAL -> com.foldledger.app.ui.insights.AnnualReportWorkspace(
                    appContainer.annualReport, spec, clearance, onBack = close, onBills = ledgerViewModel::openStatsDetails)
                FeatureCard.REFUNDS -> RefundIndex(spec, clearance, appContainer, close, openRefunds)
                FeatureCard.PLANS, FeatureCard.SUBSCRIPTIONS -> {
                    BackHandler(com.foldledger.app.ui.insights.LocalInsightBackEnabled.current, onBack = close)
                    SubscriptionWorkspace(spec, clearance, subscriptionViewModel, uiState.expenseCategories,
                        notificationAvailable, enableSubscriptionNotifications, onBack = close)
                }
                FeatureCard.MONEY_FLOW -> {
                    MoneyFlowWorkspace(
                        spec = spec,
                        clearance = clearance,
                        viewModel = moneyFlowModel,
                        imageStore = appContainer.moneyFlowImageStore,
                        incomeCategories = uiState.allActiveCategories.filter { it.type == TransactionType.INCOME },
                        assets = uiState.assetPortfolio.accounts.map { it.account }.filter { it.accountGroup == com.foldledger.app.core.database.entity.AccountGroup.FUND },
                        books = uiState.books.map { it.book },
                        notificationAvailable = notificationAvailable,
                        onEnableNotifications = enableSubscriptionNotifications,
                        onExportCsv = {
                            val stamp = DateTimeFormatter.ofPattern("yyyyMMdd").format(LocalDateTime.now())
                            documentRequest = DocumentRequest.MoneyFlowCsv
                            moneyFlowCsvCreator.launch("Billio_款项往来_$stamp.csv")
                        },
                        onBack = close
                    )
                }
            }
        }

    LaunchedEffect(targetMoneyFlow, dataState.isDataManagementOpen, dataState.isImportWizardOpen) {
        val targetKey = targetMoneyFlow ?: return@LaunchedEffect
        if (dataState.isDataManagementOpen || dataState.isImportWizardOpen) return@LaunchedEffect
        datePickerEpoch = null
        showCategoryOrganizeSheet = false
        actionTargetTx = null
        ledgerViewModel.closeCalendar()
        ledgerViewModel.closeSearch()
        ledgerViewModel.selectTab(0)
        featurePage = FeatureCard.MONEY_FLOW
        moneyFlowModel.openNotificationTarget(targetKey)
        onMoneyFlowTargetHandled()
    }

    LaunchedEffect(targetSubscription, dataState.isDataManagementOpen, dataState.isImportWizardOpen) {
        val targetKey = targetSubscription ?: return@LaunchedEffect
        if (dataState.isDataManagementOpen || dataState.isImportWizardOpen) return@LaunchedEffect
        datePickerEpoch = null
        showCategoryOrganizeSheet = false
        actionTargetTx = null
        ledgerViewModel.closeCalendar()
        ledgerViewModel.closeSearch()
        subscriptionSource = activeTabIndex.takeUnless { it == SUBSCRIPTIONS_TAB } ?: INSIGHTS_TAB
        ledgerViewModel.selectTab(SUBSCRIPTIONS_TAB)
        subscriptionViewModel.openNotification(targetKey)
        onSubscriptionTargetHandled()
    }

    // Only remember intent and date bounds while Android owns the document picker.
    // A recreated ViewModel must not interpret a scoped export as an all-history export.
    var csvFirstDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var csvLastDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val consumeDocumentRequest: (DocumentRequest) -> Boolean = consume@ { expected ->
        if (documentRequest != expected) return@consume false
        documentRequest = null
        if (!dataViewModel.uiState.value.isDataManagementOpen && !dataViewModel.uiState.value.isImportWizardOpen) dataViewModel.openDataManagement()
        when (expected) {
            DocumentRequest.Import -> dataViewModel.openImportWizard()
            DocumentRequest.Csv -> dataViewModel.updateExportDateRange(
                csvFirstDay?.let(LocalDate::ofEpochDay), csvLastDay?.let(LocalDate::ofEpochDay)
            )
            else -> Unit
        }
        true
    }
    val importFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri==null && documentRequest==DocumentRequest.Import) {
            documentRequest=null
            val state = dataViewModel.uiState.value
            if (state.isImportWizardOpen && !state.isDataManagementOpen && state.wizardStep==ImportWizardStep.SELECT_FILE)
                dataViewModel.closeImportWizard()
            return@rememberLauncherForActivityResult
        }
        if (!consumeDocumentRequest(DocumentRequest.Import)) return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val loaded = withContext(Dispatchers.IO) { readSafDocument(activity, uri) }
                loaded.onSuccess { (fileName, bytes) ->
                    dataViewModel.onImportFileLoaded(fileName, bytes)
                }.onFailure { err ->
                    dataViewModel.notifyError(err.message ?: "无法读取所选账单文件")
                }
            }
        }
    }

    val pickStatement: () -> Unit = pick@{
        if (documentRequest!=null) return@pick
        documentRequest=DocumentRequest.Import
        importFilePicker.launch(arrayOf("application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/csv","text/comma-separated-values","application/octet-stream","*/*"))
    }

    val backupCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (!consumeDocumentRequest(DocumentRequest.Backup)) return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                runCatching {
                    val bytes = dataViewModel.generateBackupBytes(BuildConfig.VERSION_NAME)
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("无法写入备份目标位置")
                    }
                }.onSuccess {
                    dataViewModel.notifyStatus("完整本地备份已保存")
                }.onFailure { err ->
                    dataViewModel.notifyError("保存备份失败：${err.message}")
                }
            }
        }
    }

    val restoreFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (!consumeDocumentRequest(DocumentRequest.Restore)) return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val loaded = withContext(Dispatchers.IO) { readSafDocument(activity, uri, maxBytes = com.foldledger.app.core.data.backup.BackupRestoreRepository.MAX_BACKUP_BYTES) }
                loaded.onSuccess { (_, bytes) ->
                    dataViewModel.inspectRestoreFile(bytes)
                }.onFailure { err ->
                    dataViewModel.notifyError(err.message ?: "无法读取所选备份文件")
                }
            }
        }
    }

    val csvExportCreator = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (!consumeDocumentRequest(DocumentRequest.Csv)) return@rememberLauncherForActivityResult
        if (uri != null) {
            val range = dataViewModel.currentPendingCsvRange()
            coroutineScope.launch {
                runCatching {
                    val (count, bytes) = dataViewModel.generateCsvExportBytes(range.first, range.second)
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("无法写入导出目标位置")
                    }
                    count
                }.onSuccess { count ->
                    dataViewModel.notifyStatus("已导出 $count 笔账单为 CSV")
                }.onFailure { err ->
                    dataViewModel.notifyError("导出 CSV 失败：${err.message}")
                }
            }
        }
    }

    val localCutoutInfo = remember(rawCutoutInfo, containerOriginXDp, containerOriginYDp) {
        rawCutoutInfo.offsetToLocalContainer(-containerOriginXDp, -containerOriginYDp)
    }

    val firstIcons = remember(uiState.expenseCategories) {
        uiState.expenseCategories.take(12).map { (it.iconKeyOverride ?: it.icon.name.lowercase()) to it.name }
    }
    LaunchedEffect(activity, firstIcons) {
        if (firstIcons.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        val context = activity.applicationContext
        val density = context.resources.displayMetrics.density
        withContext(Dispatchers.IO) {
            runCatching { CategoryIconCatalog.preload(context) }.getOrElse { return@withContext }
            val insights = listOf("membership", "home", "shopping", "refund", "finance").map { it to null }
            for ((key, label) in firstIcons + insights) {
                val icon = CategoryIconRegistry.resolve(context, key, label)
                val px = ((if (label == null) 44 else 30) * density * 1.5f).roundToInt().coerceAtLeast(64)
                val res = icon.drawableResId.takeIf { it != 0 } ?: icon.fallbackParentResId
                val asset = icon.assetPath ?: icon.fallbackParentAssetPath
                if (icon.drawableResId != 0 || (icon.assetPath == null && res != 0)) {
                    CategoryIconAssetLoader.loadDrawable(context, res, px)
                } else if (asset != null) CategoryIconAssetLoader.load(context, asset, px)
            }
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        if (uiState.errorMessage != null) {
            delay(2_600L)
            ledgerViewModel.clearError()
        }
    }

    LaunchedEffect(dataState.errorMessage) {
        if (dataState.errorMessage != null) {
            delay(3_000L)
            dataViewModel.clearError()
        }
    }

    LaunchedEffect(dataState.statusMessage) {
        if (dataState.statusMessage != null) {
            delay(2_600L)
            dataViewModel.clearStatus()
        }
    }

    LaunchedEffect(uiState.undoBanner) {
        uiState.undoBanner?.let { pending ->
            delay(5_000L)
            ledgerViewModel.dismissUndoBanner(pending)
        }
    }

    BackHandler(
        enabled = datePickerEpoch != null || statsDetail != null || actionTargetTx != null ||
            homeLedgerSwitcherOpen || entryLedgerPickerOpen || entryAssetPickerOpen || scheduledSession != null ||
            showCategoryOrganizeSheet || dataState.isImportWizardOpen || dataState.isDataManagementOpen ||
            uiState.isBatchSelectionMode || uiState.isCalendarOpen ||
            uiState.isSearchOpen || uiState.isImeNoteOpen || uiState.isEntryActive
    ) {
        when {
            scheduledSession != null -> scheduledSession = null
            entryAssetPickerOpen -> entryAssetPickerOpen = false
            entryLedgerPickerOpen -> entryLedgerPickerOpen = false
            homeLedgerSwitcherOpen -> homeLedgerSwitcherOpen = false
            datePickerEpoch != null -> datePickerEpoch = null
            statsDetail != null -> ledgerViewModel.closeStatsDetails()
            actionTargetTx != null -> actionTargetTx = null
            showCategoryOrganizeSheet -> showCategoryOrganizeSheet = false
            dataState.isImportWizardOpen -> {
                if (dataState.wizardStep != ImportWizardStep.IMPORTING) {
                    dataViewModel.closeImportWizard()
                }
            }
            dataState.isDataManagementOpen -> dataViewModel.closeDataManagement()
            uiState.isBatchSelectionMode -> ledgerViewModel.exitBatchSelection()
            uiState.isCalendarOpen -> ledgerViewModel.closeCalendar()
            uiState.isSearchOpen -> ledgerViewModel.closeSearch()
            uiState.isImeNoteOpen -> ledgerViewModel.closeImeNote(uiState.draft.noteText)
            uiState.isEntryActive -> {
                ledgerViewModel.closeEntry()
                lifecycleModel.returnFromQuickEntry(null)
            }
        }
    }

    var homeLedgerAnchor by remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }
    val activeBookOverview = remember(uiState.books, uiState.activeLedgerId) {
        uiState.books.firstOrNull { it.book.id == uiState.activeLedgerId }
    }
    val homeLedgerPickerState = remember(activeBookOverview, uiState.books, homeLedgerSwitcherOpen) {
        if (uiState.books.isEmpty()) null else HomeLedgerPickerState(
            label = activeBookOverview?.book?.name ?: "全部账本",
            iconKey = activeBookOverview?.book?.iconKey,
            tintToken = activeBookOverview?.book?.colorToken,
            isFiltered = activeBookOverview != null,
            expanded = homeLedgerSwitcherOpen,
            onAnchorChanged = { homeLedgerAnchor = it },
            onClick = { homeLedgerSwitcherOpen = !homeLedgerSwitcherOpen }
        )
    }
    val entryMetaPickerState = remember(uiState.books, uiState.assetPortfolio.accounts, uiState.draft.ledgerId, uiState.draft.assetId) {
        val book = uiState.books.firstOrNull { it.book.id == uiState.draft.ledgerId }
            ?: uiState.books.firstOrNull { it.book.isDefault }
        val asset = uiState.assetPortfolio.accounts.firstOrNull { it.account.id == uiState.draft.assetId }
        if (uiState.books.isEmpty() && uiState.assetPortfolio.accounts.isEmpty()) null
        else EntryMetaPickerState(
            ledgerLabel = book?.book?.name,
            ledgerIconKey = book?.book?.iconKey,
            assetLabel = asset?.account?.name,
            assetIcon = asset?.account?.kindType?.let(::assetKindIcon),
            assetTint = asset?.account?.kindType?.let(::assetKindTint),
            onPickLedger = { entryLedgerPickerOpen = true },
            onPickAsset = { entryAssetPickerOpen = true }
        )
    }
    val openBillSchedule: (PreviewTransaction) -> Unit = remember {
        { tx ->
            scheduledSession = ScheduledEditorSession(
                editingRuleId = null,
                prefill = ScheduledRulePrefill(
                    title = tx.note.ifBlank { tx.subCategory ?: tx.primaryCategory },
                    type = tx.type,
                    amountMinor = tx.amountMinor,
                    primaryCategoryId = tx.primaryCategoryId,
                    subCategoryId = tx.subCategoryId,
                    ledgerId = tx.ledgerId,
                    assetId = tx.assetId,
                    note = tx.note
                )
            )
        }
    }

    val insightCalendar by runwayModel.calendar.collectAsStateWithLifecycle()
    val sharedBudget = if (FeatureCard.BUDGET in layout.visible) {
        com.foldledger.app.ui.insights.observeBudgetPeriod(insightCalendar.first, insightCalendar.second)
    } else null
    // Retain both snapshots across navigation, without recomposing this host on each revision.
    if (FeatureCard.MONEY_FLOW in layout.visible) runwayModel.balanceOverview.collectAsStateWithLifecycle()
    if (FeatureCard.FORECAST in layout.visible) forecastModel.state.collectAsStateWithLifecycle()

    val dialogFocus = remember { DialogFocus() }
    val reduceMotion = rememberSystemReduceMotion()
    LaunchedEffect(layout.accent, reduceMotion, com.foldledger.app.core.designsystem.FoldLedgerColors.isDark) {
        FoldLedgerActionTokens.changeAccent(layout.accent, reduceMotion, FoldLedgerMotion.settle(245))
    }
    val isFoldableHardware = remember(activity) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
    }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isExpandedOrMediumForm = posture !is com.foldledger.app.core.adaptive.FoldingPosture.Flat || configuration.screenWidthDp >= 560
    val effectiveBillRowDensity = layout.billRowDensity
        ?: BillRowDensity.defaultForDevice(isFoldableHardware, isExpandedOrMediumForm)
    val storedIncomePref by remember(appContainer) {
        appContainer.preferencesRepository.incomeVisible.map { Pair(true, it) }
    }.collectAsStateWithLifecycle(initialValue = Pair(false, null))
    val syncedIncomeVisible = storedIncomePref.second ?: !uiState.assetPortfolio.prefs.hidden
    val globalIncomeReveal = com.foldledger.app.ui.designpreview.redesign.rememberPersistedPrivacyReveal(
        loaded = storedIncomePref.first,
        syncedValue = syncedIncomeVisible
    ) { next ->
        runCatching { appContainer.preferencesRepository.setIncomeVisible(next) }
    }
    CompositionLocalProvider(
        androidx.compose.foundation.LocalIndication provides com.foldledger.app.ui.components.QuietIndication,
        LocalDisplayCutoutInfo provides localCutoutInfo,
        LocalDialogFocus provides dialogFocus,
        LocalReduceMotion provides reduceMotion,
        LocalFeedbackController provides feedback,
        com.foldledger.app.ui.insights.LocalBudgetPeriod provides sharedBudget,
        LocalFusion provides controls,
        LocalBillRowDensity provides effectiveBillRowDensity,
        com.foldledger.app.ui.designpreview.redesign.LocalGlobalIncomeReveal provides globalIncomeReveal,
        com.foldledger.app.ui.designpreview.redesign.LocalGlobalIncomeVisible provides globalIncomeReveal.value,
        LocalBillRefundAction provides openRefunds,
        LocalBillSubscriptionAction provides billSubscription,
        LocalBillLifecycleAction provides billLifecycle,
        LocalBillScheduleAction provides openBillSchedule,
        LocalHomeLedgerPicker provides homeLedgerPickerState,
        LocalClaimEntry provides claimEntryEnabled,
        LocalClaims provides claims,
        LocalClaimRepo provides appContainer.claims,
        LocalEntryMetaPicker provides entryMetaPickerState,
        com.foldledger.app.ui.insights.LocalInsightBackEnabled provides (!uiState.isEntryActive && !uiState.isImeNoteOpen && statsDetail == null &&
            actionTargetTx == null && datePickerEpoch == null && !paymentInbox && !showCategoryOrganizeSheet &&
            !homeLedgerSwitcherOpen && !entryLedgerPickerOpen && !entryAssetPickerOpen && scheduledSession == null &&
            refundTarget == null && timeTarget == null && refundedDeleteTarget == null),
        com.foldledger.app.ui.insights.LocalBillTimeAction provides openBillTime,
        LocalLedgerRefundCash provides uiState.monthlyRefundMinor,
        LocalMonthNetExpense provides uiState.monthlyNetExpense
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusBackdrop(dialogFocus.active)
                .background(RedesignTokens.CanvasBg)
        ) {
            val contentInsets = Modifier
                .statusBarsPadding()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Keep the old content metrics and local cutout coordinates. The two P1
                // overlays are window siblings, outside the scrolled/padded destinations.
                val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
                val baseSpec = calculateAdaptiveLayoutSpec(
                    windowWidthDp = maxWidth.value.roundToInt(),
                    windowHeightDp = (maxHeight - statusTop).value.roundToInt(),
                    posture = posture,
                    navRailSide = uiState.navRailSide
                )

                LaunchedEffect(baseSpec.isDualPane, activeTabIndex) {
                    if (baseSpec.isDualPane && activeTabIndex == INSIGHTS_TAB && insightPage == "reimbursement") {
                        insightPage = null
                        featurePage = null
                        fromInsights = true
                        claimHome = true
                        ledgerViewModel.selectTab(0)
                    } else if (!baseSpec.isDualPane && activeTabIndex == 0 && claimHome) {
                        claimHome = false
                        fromInsights = false
                        insightPage = "reimbursement"
                        ledgerViewModel.selectTab(INSIGHTS_TAB)
                    }
                }
                val screenKey = when {
                    dataState.isImportWizardOpen -> "wizard"
                    dataState.isDataManagementOpen -> "data_mgmt"
                    uiState.isImeNoteOpen -> "ime_note"
                    uiState.isCalendarOpen && uiState.calendarSnapshot != null -> "calendar"
                    uiState.isSearchOpen -> "search"
                    else -> "main"
                }

                val changed by ledgerViewModel.changedBill.collectAsStateWithLifecycle()
                LaunchedEffect(changed) {
                    val event = changed ?: return@LaunchedEffect
                    kotlinx.coroutines.delay(1300L)
                    ledgerViewModel.changedBill.compareAndSet(event, null)
                }
                val monthStartDay by ledgerViewModel.monthStartDay.collectAsStateWithLifecycle()
                var monthStartDayDialogOpen by rememberSaveable { mutableStateOf(false) }
                val currentBillingMonth = com.foldledger.app.core.model.YearMonthKey.from(
                    com.foldledger.app.core.model.BillingMonthCycle.monthOf(java.time.LocalDate.now(), monthStartDay)
                )
                val monthPicker = MonthPickerSelection(
                    uiState.selectedMonth,
                    ledgerViewModel::selectMonth,
                    ledgerViewModel::resetToCurrentMonth,
                    currentMonth = currentBillingMonth
                )
                val detailOnLeft = baseSpec.isDualPane && activeTabIndex == 0 && screenKey == "main" && (featurePage == null || featurePage == FeatureCard.ASSETS)
                val billOverlay: @Composable (Boolean) -> Unit = { embedded ->
                    FoldLedgerRetainedOverlay(actionTargetTx) { tx, open ->
                        val markedRefund by androidx.compose.runtime.produceState(false, tx.id) {
                            value = appContainer.refunds.isMarked(tx.id)
                        }
                        LedgerTransactionActionDialog(
                            embedded = embedded,
                            transaction = tx,
                            onIconChanged = { if (actionTargetTx?.id == it.id) actionTargetTx = it },
                            onEdit = { ledgerViewModel.openEditEntry(tx) },
                            onDelete = { deleteWithRefundReview(tx) },
                            onDismiss = { actionTargetTx = null },
                            onCreateSubscription = if (tx.type != TransactionType.EXPENSE || tx.amountMinor <= 0) null else ({
                                ledgerViewModel.closeCalendar()
                                ledgerViewModel.closeSearch()
                                billSubscription(tx.id)
                            }),
                            onCreateLifecycleItem = if (tx.type != TransactionType.EXPENSE || tx.amountMinor <= 0) null else ({
                                ledgerViewModel.closeCalendar()
                                ledgerViewModel.closeSearch()
                                billLifecycle(tx.id)
                            }),
                            onManageRefunds = if (markedRefund || (tx.type == TransactionType.EXPENSE && tx.amountMinor > 0L)) ({ openRefunds(tx.id) }) else null,
                            onConsumptionTime = if (tx.type == TransactionType.EXPENSE) ({ openBillTime(tx.id) }) else null,
                            onCreateScheduled = if (!tx.isRefundCredit && tx.amountMinor > 0L) ({ openBillSchedule(tx) }) else null,
                            open = open
                        )
                    }
                }
                val stateHolder = rememberSaveableStateHolder()
                val wideEntry = baseSpec.isDualPane && screenKey == "main" && uiState.isEntryActive
                val closeEntry: () -> Unit = {
                    ledgerViewModel.closeEntry()
                    lifecycleModel.returnFromQuickEntry(null)
                }
                val pickDate: (com.foldledger.app.ui.designpreview.PreviewEntryDraft) -> Unit = {
                    ledgerViewModel.updateDraft(it)
                    datePickerEpoch = it.occurredAtEpochMs ?: System.currentTimeMillis()
                }
                val rail = RedesignSpacing.NavRailWidth + RedesignSpacing.OuterHorizontal
                AnimatedContent(
                    modifier = Modifier
                        .focusBackdrop(
                            active = wideEntry,
                            leftOnly = detailOnLeft && actionTargetTx != null,
                            railOffset = when {
                                !baseSpec.isDualPane -> null
                                baseSpec.navRailSide == NavRailSide.LEFT -> rail
                                else -> -rail
                            }
                        )
                        .then(contentInsets).onGloballyPositioned { coords ->
                        val pos = coords.positionInWindow()
                        containerOriginXDp = pos.x / density
                        containerOriginYDp = pos.y / density
                    }.then(if (wideEntry) Modifier.clearAndSetSemantics {} else Modifier),
                    targetState = screenKey,
                    transitionSpec = {
                        val instant = reduceMotion || initialState == "ime_note" || targetState == "ime_note"
                        if (instant) {
                            (EnterTransition.None togetherWith ExitTransition.None).using(SizeTransform(clip = false))
                        } else {
                            val enter = fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS))
                            val exit = fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.DEST_EXIT_MS))
                            (enter togetherWith exit).using(SizeTransform(clip = false))
                        }
                    },
                    label = "root screen transition"
                ) { currentScreen ->
                    stateHolder.SaveableStateProvider(currentScreen) {
                    when (currentScreen) {
                        "wizard" -> {
                            val wizardClearance = calculateTopHeaderCutoutClearance(
                                cutoutInfo = localCutoutInfo,
                                slotLeftDp = 0f,
                                slotRightDp = baseSpec.windowWidthDp.toFloat(),
                                slotTopDp = 0f,
                                slotHeightDp = 52f
                            )
                            ImportWizardOverlay(
                                spec = baseSpec,
                                state = dataState,
                                expenseCategories = uiState.expenseCategories,
                                incomeCategories = uiState.incomeCategories,
                                topCutoutClearance = wizardClearance,
                                onPickFileClick = { pickStatement() },
                                onUpdateColumnMapping = dataViewModel::updateColumnMapping,
                                onUpdateCategoryDecision = dataViewModel::updateCategoryDecision,
                                onUpdateRowDecision = dataViewModel::updateRowCategoryDecision,
                                onClearRowDecision = dataViewModel::clearRowCategoryDecision,
                                onApplyPersonalTemplate = dataViewModel::applyPersonalTemplateAndReanalyze,
                                onSetDuplicateAction = dataViewModel::setDuplicateAction,
                                onSetAllSuspectedAction = dataViewModel::setAllSuspectedDuplicatesAction,
                                onSetAllExactAction = dataViewModel::setAllExactDuplicatesAction,
                                onGoToStep = dataViewModel::goToStep,
                                onConfirmImport = dataViewModel::confirmAndRunImport,
                                onCancelImport = dataViewModel::cancelActiveImport,
                                onCloseWizard = dataViewModel::closeImportWizard
                            )
                        }

                        "data_mgmt" -> {
                            val dmClearance = calculateTopHeaderCutoutClearance(
                                cutoutInfo = localCutoutInfo,
                                slotLeftDp = 0f,
                                slotRightDp = baseSpec.windowWidthDp.toFloat(),
                                slotTopDp = 0f,
                                slotHeightDp = 56f
                            )
                            DataManagementOverlay(
                                spec = baseSpec,
                                state = dataState,
                                topCutoutClearance = dmClearance,
                                onOpenImportWizard = { pickStatement() },
                                onCreateBackupClick = {
                                    val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm").format(LocalDateTime.now())
                                    documentRequest = DocumentRequest.Backup
                                    backupCreator.launch("Billio_折叠记账_Backup_$stamp.flbak")
                                },
                                onSelectRestoreFileClick = {
                                    documentRequest = DocumentRequest.Restore
                                    restoreFilePicker.launch(arrayOf("*/*"))
                                },
                                onConfirmRestore = {
                                    dataViewModel.confirmRestoreBackup(
                                        safetyBackupDir = File(activity.filesDir, "safety_backups"),
                                        appVersionName = BuildConfig.VERSION_NAME
                                    )
                                },
                                onDismissRestorePreview = dataViewModel::dismissRestorePreview,
                                onInspectSafetyBackup = dataViewModel::inspectSafetyBackup,
                                onExportCsvClick = {
                                    dataViewModel.validateAndPrepareCsvExportRange().onSuccess { (first, last) ->
                                        csvFirstDay = first?.toEpochDay()
                                        csvLastDay = last?.toEpochDay()
                                        documentRequest = DocumentRequest.Csv
                                        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd").format(LocalDateTime.now())
                                        csvExportCreator.launch("Billio_折叠记账_Bills_$stamp.csv")
                                    }
                                },
                                onCsvUseCustomRangeChange = dataViewModel::setCsvUseCustomRange,
                                onCsvStartDateTextChange = dataViewModel::updateCsvStartDateText,
                                onCsvEndDateTextChange = dataViewModel::updateCsvEndDateText,
                                onRequestRollback = dataViewModel::requestBatchRollback,
                                onConfirmRollback = dataViewModel::confirmBatchRollback,
                                onDismissRollback = dataViewModel::dismissBatchRollbackPreview,
                                onClose = dataViewModel::closeDataManagement
                            )
                        }

                        "ime_note" -> {
                            val imeSpec = calculateImeAdaptiveSpec(
                                baseLayoutSpec = baseSpec,
                                inputMode = InputSessionMode.NOTE_IME_INPUT,
                                imeBottomDp = liveImeDp
                            )
                            RedesignImeNoteScreen(
                                imeSpec = imeSpec,
                                draft = uiState.draft,
                                expenseCategories = uiState.expenseCategories,
                                incomeCategories = uiState.incomeCategories,
                                noteSuggestionsOverride = uiState.noteSuggestions,
                                historicalNoteStats = topNoteStats,
                                showSimulatedImeRegion = false,
                                onNoteChange = ledgerViewModel::updateDraftNote,
                                onApplyRecommendedCategory = ledgerViewModel::applyDraftCategorySelection,
                                onBackToKeypad = { text ->
                                    ledgerViewModel.closeImeNote(text)
                                },
                                onDoneClick = { text ->
                                    ledgerViewModel.closeImeNote(text)
                                }
                            )
                        }

                        "calendar" -> {
                            val calSnapshot = uiState.calendarSnapshot
                            if (calSnapshot != null) {
                                val calClearance = calculateTopHeaderCutoutClearance(
                                    cutoutInfo = localCutoutInfo,
                                    slotLeftDp = 0f,
                                    slotRightDp = baseSpec.windowWidthDp.toFloat(),
                                    slotTopDp = 0f,
                                    slotHeightDp = 56f
                                )
                                CompositionLocalProvider(
                                    LocalBillFlash provides changed,
                                    LocalMonthSpend provides ledgerViewModel::pickerExpenses,
                                    LocalMonthSummary provides ledgerViewModel::pickerMonthSummaries,
                                    LocalMonthPickerSelection provides monthPicker
                                ) {
                                    CalendarBillOverlay(
                                        spec = baseSpec,
                                        snapshot = calSnapshot,
                                        monthlyExpenseMinor = uiState.monthlyNetExpense ?: uiState.monthlyExpenseMinor,
                                        monthlyIncomeMinor = uiState.monthlyIncomeMinor,
                                        topCutoutClearance = calClearance,
                                        onShiftMonth = ledgerViewModel::shiftMonth,
                                        onSelectDate = ledgerViewModel::selectCalendarDate,
                                        onSelectTransaction = { tx -> actionTargetTx = tx },
                                        onClose = ledgerViewModel::closeCalendar,
                                        onOpenStartDay = { monthStartDayDialogOpen = true }
                                    )
                                    if (monthStartDayDialogOpen) {
                                        com.foldledger.app.ui.insights.MonthStartDayDialog {
                                            monthStartDayDialogOpen = false
                                        }
                                    }
                                }
                            }
                        }

                        "search" -> HistoryFilterBatchOverlay(
                            filter = uiState.historyFilter,
                            results = uiState.searchResults,
                            expenseCategories = uiState.expenseCategories,
                            incomeCategories = uiState.incomeCategories,
                            isBatchMode = uiState.isBatchSelectionMode,
                            selectedBatchIds = uiState.selectedBatchTxIds,
                            onQueryChange = ledgerViewModel::updateSearchQuery,
                            onUpdateFilter = ledgerViewModel::updateHistoryFilter,
                            onResetFilter = ledgerViewModel::resetHistoryFilter,
                            onSelectTx = { tx -> actionTargetTx = tx },
                            onEnterBatchMode = ledgerViewModel::enterBatchSelection,
                            onExitBatchMode = ledgerViewModel::exitBatchSelection,
                            onToggleBatchSelect = ledgerViewModel::toggleBatchSelectTx,
                            onSelectAllBatch = ledgerViewModel::selectAllBatchTx,
                            onBatchSoftDelete = ledgerViewModel::batchSoftDeleteSelected,
                            onBatchUpdateCategory = ledgerViewModel::batchUpdateCategoryForSelected,
                            onClose = ledgerViewModel::closeSearch
                        )

                        else -> CompositionLocalProvider(
                            LocalQuickTransfer provides ledgerViewModel.transferAvailable,
                            com.foldledger.app.ui.assets.LocalSavingRows provides com.foldledger.app.ui.assets.monthSavings(appContainer.database, uiState.selectedMonth, uiState.activeLedgerId, monthStartDay),
                            LocalTransferRows provides monthTransfers(appContainer.database, uiState.selectedMonth, uiState.activeLedgerId, monthStartDay),
                            LocalBillFlash provides changed,
                            LocalMonthSpend provides ledgerViewModel::pickerExpenses,
                            LocalMonthSummary provides ledgerViewModel::pickerMonthSummaries,
                            LocalAssets provides AssetUi(uiState.assetPortfolio, appContainer.assetAccounts,
                                { ledgerNotice = it; noticeSequence++ }, { enableNotifications(com.foldledger.app.core.data.scheduled.ScheduledTransactionScheduler.CHANNEL) }, scheduledNotifications),
                            LocalHomeHero provides if (!layout.allowNetWorthHero) null else HomeHero(netWorthHero, toggle = {
                                coroutineScope.launch {
                                    try {
                                        appContainer.preferencesRepository.toggleNetWorthHero()
                                    } catch (_: java.io.IOException) {
                                        ledgerNotice = "未保存偏好，请重试"
                                        noticeSequence++
                                    }
                                }
                            }, manage = {
                                if (detailOnLeft) actionTargetTx = null
                                featurePage = FeatureCard.ASSETS
                            }),
                            LocalHeroBarsState provides (heroBarsExpanded to toggleHeroBars),
                            LocalMonthPickerSelection provides monthPicker,
                            com.foldledger.app.ui.designpreview.redesign.LocalMonthStartDay provides monthStartDay,
                            com.foldledger.app.ui.designpreview.redesign.LocalHistoricalNoteStats provides topNoteStats
                        ) {
                            com.foldledger.app.ui.designpreview.redesign.AiHost(appContainer, baseSpec.isDualPane,
                                activeTabIndex == 0 && featurePage == null, uiState.isEntryActive) {
                            RedesignAdaptiveLedgerScreen(
                                windowOverlays = baseSpec.isDualPane,
                                spec = baseSpec,
                                isEntryActive = uiState.isEntryActive,
                                draft = uiState.draft,
                                dayGroups = uiState.dayGroups,
                                monthlyExpenseMinor = uiState.monthlyExpenseMinor,
                                monthlyIncomeMinor = uiState.monthlyIncomeMinor,
                                selectedTabIndex = activeTabIndex,
                                yearText = uiState.selectedMonth.yearText,
                                monthText = uiState.selectedMonth.monthText,
                                expenseCategories = uiState.expenseCategories,
                                incomeCategories = uiState.incomeCategories,
                                noteSuggestionsOverride = uiState.noteSuggestions,
                                breakdownEntries = uiState.breakdownEntries,
                                isPreviewMode = false,
                                onSelectTab = { destination ->
                                    if (detailOnLeft) actionTargetTx = null
                                    if (claimHome) { claimHome = false; fromInsights = false }
                                    if (destination == INSIGHTS_TAB && activeTabIndex == SUBSCRIPTIONS_TAB) insightPage = null
                                    if (destination == activeTabIndex) {
                                        when (destination) {
                                            0 -> featurePage = null
                                            INSIGHTS_TAB -> insightPage = null
                                            2 -> settingsBack++
                                        }
                                    }
                                    ledgerViewModel.selectTab(destination)
                                },
                                homeInsights = { inset, firstCard ->
                                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                                        val pane = calculateAdaptiveLayoutSpec(maxWidth.value.toInt(), maxHeight.value.toInt())
                                            .copy(isDualPane = false)
                                        if (claimHome && featurePage == null) {
                                            ClaimWorkspace(pane, inset) {
                                                claimHome = false
                                                if (fromInsights) ledgerViewModel.selectTab(INSIGHTS_TAB)
                                                fromInsights = false
                                            }
                                        } else if (featurePage == FeatureCard.ASSETS) {
                                            showFeature(FeatureCard.ASSETS, pane, inset) { featurePage = null }
                                        } else InsightOverview(pane, inset, runwayModel, forecastModel, lifecycleModel, { key ->
                                            if (key == "reimbursement") {
                                                claimHome = true
                                                fromInsights = false
                                                return@InsightOverview
                                            }
                                            val opened = FeatureCard.fromKey(key)
                                            if (detailOnLeft) actionTargetTx = null
                                            if (opened == FeatureCard.COST) selectHistoricalCost()
                                            featurePage = opened
                                        }, firstCard, browsed ?: layout.pinned ?: storedFeature, homeCards)
                                    }
                                },
                                homeFeature = if (homeCards.isEmpty()) null else ({
                                    val cards = homeCards
                                    val selection = (browsed ?: layout.pinned ?: storedFeature).takeIf { it in cards } ?: cards.first()
                                    key(cards) {
                                        BillioFeatureCarousel(selection, onSelect = {
                                            browsed = it
                                            runwayModel.select(it)
                                        }, onOpen = { opened ->
                                            if (opened == FeatureCard.COST) selectHistoricalCost()
                                            featurePage = opened
                                        }, onTick = {
                                            if (feedback.hapticEnabled) featureHapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        }, lifecycleModel = lifecycleModel, forecastModel = forecastModel,
                                            app = appContainer, runwayModel = runwayModel, cards = cards)
                                    }
                                }),
                                featureContentOverride = featurePage?.takeUnless { baseSpec.isDualPane && it == FeatureCard.ASSETS }?.let { opened ->
                                    { spec, clearance -> showFeature(opened, spec, clearance) { featurePage = null } }
                                },
                                onDraftChange = ledgerViewModel::updateDraft,
                                onEntryActiveChange = { active ->
                                    if (active) {
                                        actionTargetTx = null
                                        ledgerViewModel.openNewEntry()
                                    } else closeEntry()
                                },
                                onDateFieldClick = pickDate,
                                onOpenImeNote = ledgerViewModel::openImeNote,
                                onConfirmEntry = ledgerViewModel::confirmEntry,
                                onNavRailSideChange = ledgerViewModel::setNavRailSide,
                                onSearchClick = ledgerViewModel::openSearch,
                                onCalendarClick = ledgerViewModel::openCalendar,
                                onTransactionClick = { tx -> actionTargetTx = tx },
                                onEditTransaction = ledgerViewModel::openEditEntry,
                                onDeleteTransaction = deleteWithRefundReview,
                                aiConfigOpen = aiConfigOpen,
                                settingsContentOverride = { currentSpec, settingsClearance ->
                                    SettingsWorkspace(
                                        backRequest = settingsBack,
                                        onAiVisibilityChange = { aiConfigOpen = it },
                                        callbacks = SettingsWorkspaceCallbacks(
                                            spec = currentSpec,
                                            feedbackController = feedback,
                                            expenseCategories = uiState.expenseCategories,
                                            incomeCategories = uiState.incomeCategories,
                                            archivedCategoryCount = uiState.archivedCategoryCount,
                                            pendingPaymentCount = pendingPayments.size,
                                            importBatchCount = dataState.importBatches.size,
                                            notificationAvailable = appNotifications,
                                            dailyExpense = dailySettings,
                                            dailyChannelEnabled = dailyChannel,
                                            onOpenDailyChannel = { enableNotifications(com.foldledger.app.core.data.DailyExpenseScheduler.CHANNEL) },
                                            onDailyExpenseChange = { value ->
                                                val turningOn = value.enabled && !dailySettings.enabled
                                                appContainer.dailyExpense.configure(value)
                                                if (turningOn && !appNotifications) enableNotifications(null)
                                            },
                                            onNavRailSideChange = ledgerViewModel::setNavRailSide,
                                            onCreateCategory = ledgerViewModel::createCategory,
                                            onUpdateCategory = ledgerViewModel::updateCategory,
                                            onReorderCategories = ledgerViewModel::reorderCategories,
                                            onQueryDeleteImpact = ledgerViewModel::queryCategoryDeleteImpact,
                                            onDeleteCategory = ledgerViewModel::deleteCategorySafely,
                                            onOpenOrganizeSheet = { showCategoryOrganizeSheet = true },
                                            onImportPersonalTemplate = {
                                                ledgerViewModel.importPersonalCategoryTemplate { res ->
                                                    dataViewModel.notifyStatus(
                                                        "已导入模板：新增 ${res.createdPrimaries + res.createdSubs} 项"
                                                    )
                                                }
                                            },
                                            onOpenDataManagement = dataViewModel::openDataManagement,
                                            onStartQuickImport = dataViewModel::openImportWizard,
                                            onEnableNotifications = { enableNotifications(null) },
                                            bookCount = uiState.books.size,
                                            activeBookName = activeBookOverview?.book?.name ?: "全部账本",
                                            assetCount = uiState.assetPortfolio.accounts.size,
                                            netWorthSummary = if (uiState.assetPortfolio.accounts.isNotEmpty()) {
                                                uiState.assetPortfolio.show(uiState.assetPortfolio.netWorthMinor)
                                            } else "",
                                            scheduledRuleCount = scheduledRules.count { it.isEnabled },
                                            pendingScheduledCount = pendingScheduledRuns.size,
                                            requestedSection = requestedSettingsSection,
                                            onRequestedSectionHandled = { requestedSettingsSection = null },
                                            ledgersContent = { mod ->
                                                LedgerBooksPane(
                                                    books = uiState.books,
                                                    activeBookId = uiState.activeLedgerId,
                                                    allCategories = uiState.allActiveCategories,
                                                    assets = uiState.assetPortfolio.accounts.map { it.account },
                                                    repository = appContainer.ledgerBooks,
                                                    onSelectActiveBook = { bookId ->
                                                        ledgerViewModel.selectActiveLedger(bookId)
                                                        ledgerNotice = if (bookId == 0L) "已切换至全部账本" else "已切换当前账本"
                                                        noticeSequence++
                                                    },
                                                    onNotice = { msg ->
                                                        ledgerNotice = msg
                                                        noticeSequence++
                                                    },
                                                    modifier = mod
                                                )
                                            },
                                            assetsContent = { mod ->
                                                AssetAccountsPane(
                                                    portfolio = uiState.assetPortfolio,
                                                    repository = appContainer.assetAccounts,
                                                    onNotice = { msg ->
                                                        ledgerNotice = msg
                                                        noticeSequence++
                                                    },
                                                    modifier = mod
                                                )
                                            },
                                            scheduledContent = { mod ->
                                                ScheduledAccountingPane(
                                                    rules = scheduledRules,
                                                    pendingRuns = pendingScheduledRuns,
                                                    allCategories = uiState.allActiveCategories,
                                                    books = uiState.books.map { it.book },
                                                    assets = uiState.assetPortfolio.accounts.map { it.account },
                                                    repository = appContainer.scheduledTransactions,
                                                    onNotice = { msg ->
                                                        ledgerNotice = msg
                                                        noticeSequence++
                                                        appContainer.scheduledScheduler.reschedule()
                                                    },
                                                    onOpenEditor = { ruleId ->
                                                        scheduledSession = ScheduledEditorSession(editingRuleId = ruleId, prefill = null)
                                                    },
                                                    modifier = mod
                                                )
                                            },
                                            autoAccountingContent = { modifier ->
                                                com.foldledger.app.ui.autoaccounting.AutoAccountingSettings(
                                                    appContainer.preferencesRepository, pendingPayments.size,
                                                    { paymentInbox = true }, appContainer.paymentDiagnostics,
                                                    baseSpec, modifier, onImport = { dataViewModel.openPaymentImport(); pickStatement() },
                                                    diagnosticOpen = paymentDiagnosticOpen,
                                                    onDiagnosticChange = {
                                                        paymentDiagnosticOpen = it
                                                        if (!it) paymentFeedbackReport = null
                                                    },
                                                    feedbackReport = paymentFeedbackReport,
                                                    onFeedbackReportChange = { paymentFeedbackReport = it }
                                                )
                                            }
                                        ),
                                        topCutoutClearance = settingsClearance
                                    )
                                },
                                statsContentOverride = { spec, clearance ->
                                    StatisticsReportWorkspace(
                                        spec, clearance, reportViewModel, ledgerViewModel::openStatsDetails, livingCostViewModel
                                    )
                                },
                                insightsContent = { spec, clearance ->
                                    val page = insightPage
                                    val select: (String) -> Unit = { key ->
                                        if (key == FeatureCard.COST.key) selectHistoricalCost()
                                        if (key == "reimbursement" && baseSpec.isDualPane) {
                                            insightPage = null
                                            fromInsights = true
                                            claimHome = true
                                            featurePage = null
                                            ledgerViewModel.selectTab(0)
                                        } else insightPage = key
                                    }
                                    InsightDesk(spec, clearance, page, select) { pane, inset ->
                                        insightStates.SaveableStateProvider(page ?: "overview") {
                                            if (page == null) InsightOverview(pane, inset, runwayModel,
                                                forecastModel, lifecycleModel, select)
                                            else if (page == "reimbursement") ClaimWorkspace(pane, inset) { insightPage = null }
                                            else showFeature(FeatureCard.fromKey(page), pane, inset) { insightPage = null }
                                        }
                                    }
                                },
                                subscriptionsContent = { currentSpec, clearance ->
                                    val close: () -> Unit = { ledgerViewModel.selectTab(subscriptionSource) }
                                    BackHandler(com.foldledger.app.ui.insights.LocalInsightBackEnabled.current, onBack = close)
                                    subscriptionStateHolder.SaveableStateProvider("subscriptions") {
                                        SubscriptionWorkspace(currentSpec, clearance, subscriptionViewModel,
                                            uiState.expenseCategories, notificationAvailable, enableSubscriptionNotifications,
                                            onBack = close)
                                    }
                                }
                            )
                            }
                        }
                    }
                    }
                }

                FoldLedgerRetainedOverlay(datePickerEpoch) { epoch, open ->
                    LedgerDatePickerSheet(
                        currentEpochMs = epoch,
                        onPickEpochMs = ledgerViewModel::updateDraftDate,
                        onDismiss = { datePickerEpoch = null },
                        open = open
                    )
                }

                FoldLedgerRetainedOverlay(statsDetail) { page, open ->
                    StatisticsDetailDialog(
                        page = page,
                        onPage = ledgerViewModel::changeStatsDetailPage,
                        onSelectTransaction = { tx ->
                            ledgerViewModel.closeStatsDetails()
                            actionTargetTx = tx
                        },
                        onDismiss = ledgerViewModel::closeStatsDetails,
                        open = open
                    )
                }

                if (baseSpec.isDualPane && screenKey == "main") {
                    CompositionLocalProvider(
                        LocalAssets provides AssetUi(uiState.assetPortfolio, appContainer.assetAccounts,
                            { ledgerNotice = it; noticeSequence++ }, { enableNotifications(com.foldledger.app.core.data.scheduled.ScheduledTransactionScheduler.CHANNEL) }, scheduledNotifications),
                        LocalQuickTransfer provides ledgerViewModel.transferAvailable,
                        com.foldledger.app.ui.designpreview.redesign.LocalHistoricalNoteStats provides topNoteStats) {
                        WideLedgerOverlays(baseSpec, wideEntry, uiState.draft, uiState.expenseCategories,
                            uiState.incomeCategories, uiState.noteSuggestions, ledgerViewModel::updateDraft,
                            closeEntry, pickDate, ledgerViewModel::openImeNote, ledgerViewModel::confirmEntry) {
                            if (detailOnLeft) billOverlay(true)
                        }
                    }
                }
                if (!detailOnLeft) billOverlay(false)

                FoldLedgerRetainedOverlay(Unit.takeIf { homeLedgerSwitcherOpen }) { _, open ->
                    LedgerBookSwitcherSheet(
                        books = uiState.books,
                        selectedBookId = uiState.activeLedgerId,
                        includeAllOption = true,
                        open = open,
                        anchorBounds = homeLedgerAnchor,
                        onSelect = { id ->
                            ledgerViewModel.selectActiveLedger(id)
                            ledgerNotice = if (id == 0L) "已切换至全部账本" else {
                                val name = uiState.books.firstOrNull { it.book.id == id }?.book?.name ?: "账本"
                                "已切换至「$name」"
                            }
                            noticeSequence++
                        },
                        onManageBooks = {
                            ledgerViewModel.selectTab(2)
                            requestedSettingsSection = SettingsSection.LEDGERS
                        },
                        onDismiss = { homeLedgerSwitcherOpen = false }
                    )
                }

                FoldLedgerRetainedOverlay(Unit.takeIf { entryLedgerPickerOpen }) { _, open ->
                    val currentDraftBookId = uiState.draft.ledgerId
                        ?: uiState.books.firstOrNull { it.book.isDefault }?.book?.id
                        ?: 0L
                    LedgerBookSwitcherSheet(
                        books = uiState.books,
                        selectedBookId = currentDraftBookId,
                        includeAllOption = false,
                        open = open,
                        onSelect = { id ->
                            val pickedBook = uiState.books.firstOrNull { it.book.id == id }
                            val nextAsset = pickedBook?.book?.defaultAssetId ?: uiState.draft.assetId
                            ledgerViewModel.updateDraft(uiState.draft.copy(ledgerId = id, assetId = nextAsset))
                        },
                        onManageBooks = {
                            ledgerViewModel.closeEntry()
                            ledgerViewModel.selectTab(2)
                            requestedSettingsSection = SettingsSection.LEDGERS
                        },
                        onDismiss = { entryLedgerPickerOpen = false }
                    )
                }

                FoldLedgerRetainedOverlay(Unit.takeIf { entryAssetPickerOpen }) { _, open ->
                    AssetAccountPickerSheet(
                        accounts = uiState.assetPortfolio.accounts,
                        hidden = uiState.assetPortfolio.prefs.hidden,
                        selectedAssetId = uiState.draft.assetId,
                        open = open,
                        onSelect = { aid ->
                            ledgerViewModel.updateDraft(uiState.draft.copy(assetId = aid))
                        },
                        onManageAssets = {
                            ledgerViewModel.closeEntry()
                            ledgerViewModel.selectTab(2)
                            requestedSettingsSection = SettingsSection.ASSETS
                        },
                        onDismiss = { entryAssetPickerOpen = false }
                    )
                }

                FoldLedgerRetainedOverlay(scheduledSession) { session, open ->
                    val currentEditing = session.editingRuleId?.let { id -> scheduledRules.firstOrNull { it.id == id } }
                    ScheduledRuleEditorSheet(
                        editing = currentEditing,
                        prefill = session.prefill,
                        allCategories = uiState.allActiveCategories,
                        books = uiState.books.map { it.book },
                        assets = uiState.assetPortfolio.accounts.map { it.account },
                        open = open,
                        onDismiss = { scheduledSession = null },
                        onSave = { title, type, amountMinor, primaryId, subId, ledgerId, assetId, note, freq, interval, dom, dow, moy, minute, autoPost ->
                            coroutineScope.launch {
                                runCatching {
                                    if (currentEditing == null) {
                                        appContainer.scheduledTransactions.createRule(
                                            title, type, amountMinor, primaryId, subId, ledgerId, assetId,
                                            note, freq, interval, dom, dow, moy, minute, autoPost
                                        )
                                    } else {
                                        appContainer.scheduledTransactions.updateRule(
                                            currentEditing.id, title, type, amountMinor, primaryId, subId, ledgerId, assetId,
                                            note, freq, interval, dom, dow, moy, minute, autoPost
                                        )
                                    }
                                }.onSuccess {
                                    val isUpdate = currentEditing != null
                                    scheduledSession = null
                                    appContainer.scheduledScheduler.reschedule()
                                    feedback.perform(feedbackView, FeedbackCue.Saved)
                                    ledgerNotice = if (isUpdate) "已更新定时记账「$title」" else "已设为定时记账"
                                    noticeSequence++
                                }.onFailure { err ->
                                    ledgerNotice = err.message ?: "保存定时规则失败"
                                    noticeSequence++
                                }
                            }
                        }
                    )
                }

                FoldLedgerRetainedOverlay(refundTarget) { id, open ->
                    RefundWorkspace(id, appContainer.refunds, open, baseSpec.isDualPane,
                        onDismiss = { refundTarget = null }, onShowOriginal = openRefunds, onSaved = { notice ->
                            ledgerNotice = notice
                            noticeSequence++
                            feedback.perform(feedbackView, FeedbackCue.Saved)
                        })
                }

                FoldLedgerRetainedOverlay(timeTarget) { id, open ->
                    com.foldledger.app.ui.insights.ConsumptionTimeBillSheet(id, appContainer.consumptionTime, open) { timeTarget = null }
                }



                if (widgetBudget) com.foldledger.app.ui.insights.BudgetDialog(insightCalendar.first) { widgetBudget = false }
                val claimReview by ledgerViewModel.claimEdit.collectAsStateWithLifecycle()
                claimReview?.let { draft ->
                    FoldLedgerConfirmDialog("修改已报销账单？", "修改金额将撤回该笔回款并退回已提交，改为收入将同时取消报销。",
                        "确认修改", onConfirm = { ledgerViewModel.resolveClaimEdit(draft) },
                        onDismiss = { ledgerViewModel.resolveClaimEdit(null) })
                }
                FoldLedgerRetainedOverlay(refundedDeleteTarget) { tx, open ->
                    com.foldledger.app.ui.components.FoldLedgerConfirmDialog(
                        title = "删除这笔支出？",
                        message = if (claims.lines.any { it.id == tx.id }) "将取消报销并撤回关联回款。撤销删除仅恢复原账单。" else "退款到账凭证会保留，原支出和对应净消费会退出统计。恢复账单会重新计算。",
                        confirmText = "删除支出", destructive = true, open = open,
                        onConfirm = { refundedDeleteTarget = null; ledgerViewModel.softDeleteTransaction(tx) },
                        onDismiss = { refundedDeleteTarget = null }
                    )
                }

                FoldLedgerRetainedOverlay(Unit.takeIf { showCategoryOrganizeSheet }) { _, open ->
                    CategoryOrganizationSheet(
                        allCategories = uiState.allCategories,
                        onLoadTxCounts = ledgerViewModel::loadCategoryTxCounts,
                        onPreviewHideCategory = ledgerViewModel::previewHideCategory,
                        onSetCategoryArchived = ledgerViewModel::setCategoryArchived,
                        onPreviewMoveSubCategory = ledgerViewModel::previewMoveSubCategory,
                        onMoveSubCategoryToPrimary = ledgerViewModel::moveSubCategoryToPrimary,
                        onPreviewMergeCategories = ledgerViewModel::previewMergeCategories,
                        onMergeCategoriesSafely = ledgerViewModel::mergeCategoriesSafely,
                        onNotify = dataViewModel::notifyStatus,
                        onDismiss = { showCategoryOrganizeSheet = false },
                        open = open
                    )
                }

                LifecycleOverlays(lifecycleModel) {
                    lifecycleModel.beginQuickEntry()
                    ledgerViewModel.openLifecycleEntry()
                }

                // A notification is a read-only overlay. Keep the current tab, filters and draft intact.
                FoldLedgerRetainedOverlay(dailyReportAt) { instant, open ->
                    key(instant) {
                        val categories = uiState.allCategories
                        val scope = remember(instant) {
                            val date = instant.toLocalDate()
                            val time = instant.format(DateTimeFormatter.ofPattern("HH:mm"))
                            StatsDetailScope("支出日报 · 截至 $time", date, date.plusDays(1), TransactionType.EXPENSE)
                        }
                        val pages = remember(appContainer, instant, categories) {
                            val index = categories.associateBy { it.id }
                            appContainer.database.observeDailyExpenses(instant).map { rows ->
                                StatsDetailPage(scope, groups = LedgerDataMapper.mapTransactionsToDayGroups(
                                    rows, index, instant.zone
                                ), loading = false)
                            }.flowOn(Dispatchers.Default)
                        }
                        val page by pages.collectAsStateWithLifecycle(initialValue = StatsDetailPage(scope))
                        StatisticsDetailDialog(
                            page = page, onPage = {}, onSelectTransaction = null,
                            onDismiss = onCloseDailyReport, open = open,
                            emptyLabel = "${instant.monthValue}月${instant.dayOfMonth}日暂无支出"
                        )
                    }
                }

                val undo = uiState.undoBanner
                val itemNotice = lifecycleModel.notice
                val itemUndo = lifecycleModel.undo
                LaunchedEffect(itemNotice, itemUndo) {
                    if (itemNotice != null) {
                        kotlinx.coroutines.delay(if (itemUndo == null) 3200 else 9000)
                        lifecycleModel.clearNotice()
                    }
                }
                EditInsights(editingInsights) { editingInsights = false }
                val showItemUndo = itemUndo != null && itemNotice != null && undo == null
                AnimatedVisibility(
                    visible = showItemUndo,
                    enter = if (reduceMotion) EnterTransition.None
                        else slideInVertically(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) { it / 2 } +
                            fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)),
                    exit = if (reduceMotion) ExitTransition.None
                        else slideOutVertically(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)) { it / 2 } +
                            fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    if (itemNotice != null) {
                        com.foldledger.app.ui.components.FoldLedgerUndoBar(
                            itemNotice,
                            bottomBar = baseSpec.navigationChrome == com.foldledger.app.core.adaptive.NavigationChromeType.BOTTOM_BAR,
                            onUndo = lifecycleModel::restoreLink
                        )
                    }
                }
                val retainedUndo = remember { mutableStateOf(undo) }
                if (undo != null) retainedUndo.value = undo
                AnimatedVisibility(
                    visible = undo != null,
                    enter = if (reduceMotion) EnterTransition.None
                        else slideInVertically(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) { it / 2 } +
                            fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)),
                    exit = if (reduceMotion) ExitTransition.None
                        else slideOutVertically(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)) { it / 2 } +
                            fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    retainedUndo.value?.let { pending ->
                        val hasBottomBar = baseSpec.navigationChrome == com.foldledger.app.core.adaptive.NavigationChromeType.BOTTOM_BAR &&
                            !uiState.isEntryActive && screenKey == "main"
                        com.foldledger.app.ui.components.FoldLedgerUndoBar(
                            "已删除 ${pending.summaryLabel}",
                            bottomBar = hasBottomBar,
                            onUndo = { ledgerViewModel.undoLastDelete(pending) }
                        )
                    }
                }

                if (paymentInbox) {
                    com.foldledger.app.ui.autoaccounting.AutoAccountingInbox(
                        pendingPayments, appContainer.autoAccounting, baseSpec, appContainer.paymentDiagnostics,
                        { paymentInbox = false }
                    )
                }

                val isErrorToast = dataState.errorMessage != null || uiState.errorMessage != null
                val toastText = dataState.errorMessage ?: uiState.errorMessage ?: itemNotice?.takeIf { itemUndo == null } ?: ledgerNotice ?: dataState.statusMessage
                val retainedToast = remember { mutableStateOf<Pair<String, Boolean>?>(null) }
                if (toastText != null) retainedToast.value = toastText to isErrorToast
                val topBannerClearance = calculateTopHeaderCutoutClearance(
                    cutoutInfo = localCutoutInfo,
                    slotLeftDp = 20f,
                    slotRightDp = (baseSpec.windowWidthDp - 20).coerceAtLeast(100).toFloat(),
                    slotTopDp = 12f,
                    slotHeightDp = 40f
                )
                AnimatedVisibility(
                    visible = toastText != null,
                    enter = if (reduceMotion) EnterTransition.None
                        else slideInVertically(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) { -it / 2 } +
                            fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)),
                    exit = if (reduceMotion) ExitTransition.None
                        else slideOutVertically(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)) { -it / 2 } +
                            fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS)),
                    modifier = Modifier.align(Alignment.TopCenter).then(contentInsets)
                ) {
                    retainedToast.value?.let { (message, isErr) ->
                        val fonts = LocalPreviewFontSet.current
                        Row(
                            modifier = Modifier
                                .padding(
                                    top = (12f + topBannerClearance.topDp).dp,
                                    start = (20f + topBannerClearance.startDp).dp,
                                    end = (20f + topBannerClearance.endDp).dp
                                )
                                .clip(CircleShape)
                                .background(FoldLedgerColors.ToastSurface)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = previewIcon(if (isErr) PreviewIconKey.ALERT else PreviewIconKey.CHECK_CIRCLE),
                                contentDescription = null,
                                tint = if (isErr) FoldLedgerColors.DangerRed else FoldLedgerColors.AccentYellow,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = message,
                                style = TextStyle(
                                    fontFamily = fonts.sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp,
                                    color = FoldLedgerColors.BrandWhite
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class ScheduledEditorSession(
    val editingRuleId: Long?,
    val prefill: ScheduledRulePrefill?
)

private enum class DocumentRequest { Import, Restore, Csv, Backup, MoneyFlowCsv }

private const val MAX_SAF_FILE_BYTES = 48L * 1024L * 1024L

private fun readSafDocument(context: Context, uri: Uri, maxBytes: Long = MAX_SAF_FILE_BYTES): Result<Pair<String, ByteArray>> = runCatching {
    var fileName: String? = null
    var reportedSize = -1L
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) fileName = cursor.getString(nameIdx)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
            }
        }
    }
    if (reportedSize > maxBytes) {
        val maxMb = (maxBytes / (1024 * 1024)).toInt()
        error("所选文件体积过大（超过 ${maxMb}MB 上限），请拆分后再试")
    }
    val resolvedName = fileName ?: uri.lastPathSegment ?: "import_file"
    val input = context.contentResolver.openInputStream(uri)
        ?: error("无法打开所选文件流")
    val bytes = input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                val maxMb = (maxBytes / (1024 * 1024)).toInt()
                error("文件读取体积超过 ${maxMb}MB 安全上限，已中止")
            }
            out.write(buf, 0, read)
        }
        out.toByteArray()
    }
    resolvedName to bytes
}
