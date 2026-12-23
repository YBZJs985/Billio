package com.foldledger.app.core.di

import android.content.Context
import com.foldledger.app.core.data.AnnualReportRepository
import com.foldledger.app.core.data.ConsumptionTimeRepository
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.PreferencesRepository
import com.foldledger.app.core.data.PriceTrackingRepository
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.data.assets.AssetAccountRepository
import com.foldledger.app.core.data.autoaccounting.AutoAccountingRepository
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.data.cost.LivingCostRepository
import com.foldledger.app.core.data.cost.RunwayRepository
import com.foldledger.app.core.data.cost.ForecastRepository
import com.foldledger.app.core.data.importer.ImportExecutionRepository
import com.foldledger.app.core.data.ledgerbook.LedgerBookRepository
import com.foldledger.app.core.data.lifecycle.LifecycleRepository
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.moneyflow.MoneyFlowReminderScheduler
import com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
import com.foldledger.app.core.data.scheduled.ScheduledTransactionRepository
import com.foldledger.app.core.data.scheduled.ScheduledTransactionScheduler
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionRepository
import com.foldledger.app.core.data.subscriptions.SubscriptionReminderScheduler
import com.foldledger.app.core.data.subscriptions.SubscriptionRadarRepository

/**
 * 轻量级手动依赖注入容器。
 * 避免引入重型反射或编译期生成框架带来的过度工程化，同时便于测试替换仓储。
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: FoldLedgerDatabase by lazy {
        FoldLedgerDatabase.create(appContext)
    }

    private val models=lazy {
        com.foldledger.app.core.ai.LocalModelManager(appContext,
            com.foldledger.app.core.ai.OnDeviceAiEngine(com.foldledger.app.core.ai.runtimeFactory()))
    }
    internal val localModels get()=models.value
    internal fun trimModels() { if(models.isInitialized()) models.value.trim() }
    internal fun pauseDownloads() { if(models.isInitialized()) models.value.pause() }

    internal val aiVault by lazy { com.foldledger.app.core.ai.AiVault(appContext) }
    internal val offlineSamples by lazy {
        com.foldledger.app.core.ai.DistillationQueue(appContext.noBackupFilesDir.resolve("billio-offline-samples.json"))
    }
    private val offlineModel by lazy {
        runCatching { appContext.assets.open("ai/intent_weights.json").bufferedReader().use {
            com.foldledger.app.core.ai.TinyIntentClassifier(it.readText())
        } }.getOrNull()
    }
    internal val billioAi by lazy {
        com.foldledger.app.core.ai.BillioAi(database, aiVault::read, device = localModels, samples = offlineSamples, model = { offlineModel }, reschedule = { subscriptionReminders.reschedule() })
    }

    internal val billIcons by lazy { com.foldledger.app.core.data.LocalBillIcons(appContext) }
    private val localLedger by lazy { LocalLedgerRepository(database) }
    val ledgerRepository: LedgerRepository get() = localLedger
    // Once a receipt is parsed its Room transaction must survive service detachment.
    internal val paymentScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
    )
    internal val autoAccounting by lazy { AutoAccountingRepository(database, localLedger) }
    internal val paymentDiagnostics by lazy { PaymentDiagnostics(appContext, preferencesRepository.enabledPaymentSources) }

    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(appContext)
    }

    val importExecutionRepository: ImportExecutionRepository by lazy {
        ImportExecutionRepository(database)
    }

    internal val subscriptionCustomImageStore: SubscriptionCustomImageStore by lazy {
        SubscriptionCustomImageStore(appContext)
    }
    internal val subscriptionBrandRegistry: SubscriptionBrandRegistry by lazy {
        SubscriptionBrandRegistry(appContext)
    }
    internal val subscriptions: SubscriptionRepository by lazy {
        SubscriptionRepository(database, ledgerRepository, subscriptionCustomImageStore)
    }
    internal val dailyExpense by lazy { com.foldledger.app.core.data.DailyExpenseScheduler(appContext, database) }
    internal val subscriptionReminders: SubscriptionReminderScheduler by lazy { SubscriptionReminderScheduler(appContext, database) }

    internal val runway by lazy { RunwayRepository(database, preferencesRepository) }
    internal val forecast by lazy { ForecastRepository(database, preferencesRepository) }
    internal val lifecycle by lazy { LifecycleRepository(database) }
    internal val refunds by lazy { RefundRepository(database) }
    internal val consumptionTime by lazy { ConsumptionTimeRepository(database) }
    internal val subscriptionRadar by lazy { SubscriptionRadarRepository(database) }
    internal val priceTracking by lazy { PriceTrackingRepository(database) }
    internal val annualReport by lazy { AnnualReportRepository(database, preferencesRepository) }

    val livingCostRepository: LivingCostRepository by lazy {
        LivingCostRepository(database, preferencesRepository)
    }

    val ledgerBooks: LedgerBookRepository by lazy { LedgerBookRepository(database) }
    internal val claims by lazy { com.foldledger.app.core.reimbursement.ClaimRepository(database) }
    val assetAccounts: AssetAccountRepository by lazy { AssetAccountRepository(database) }
    val scheduledTransactions: ScheduledTransactionRepository by lazy { ScheduledTransactionRepository(database) }
    internal val scheduledScheduler: ScheduledTransactionScheduler by lazy {
        ScheduledTransactionScheduler(appContext, database, scheduledTransactions)
    }

    internal val moneyFlowImageStore: MoneyFlowImageStore by lazy {
        MoneyFlowImageStore(appContext)
    }
    val moneyFlow: MoneyFlowRepository by lazy {
        MoneyFlowRepository(database)
    }
    internal val moneyFlowReminders: MoneyFlowReminderScheduler by lazy {
        MoneyFlowReminderScheduler(appContext, database)
    }

    val backupRestoreRepository: BackupRestoreRepository by lazy {
        BackupRestoreRepository(database, preferencesRepository, subscriptionCustomImageStore, moneyFlowImageStore, billIcons,
            com.foldledger.app.core.reimbursement.ReceiptStore(appContext))
    }
}
