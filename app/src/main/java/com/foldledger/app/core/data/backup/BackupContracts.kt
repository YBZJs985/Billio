package com.foldledger.app.core.data.backup

import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.LedgerBookCategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowTitleHistoryEntity
import com.foldledger.app.core.database.entity.ScheduledRunEntity
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
data class BackupCategoryRecord(
    val id: Long,
    val parentId: Long? = null,
    val type: TransactionType,
    val name: String,
    val iconKey: String,
    val colorToken: String = "default",
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val isSystemDefault: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class BackupTransactionRecord(
    val id: Long,
    val type: TransactionType,
    val amountMinor: Long,
    val currencyCode: String = "CNY",
    val occurredAtEpochMs: Long,
    val primaryCategoryId: Long,
    val subCategoryId: Long? = null,
    val note: String = "",
    val merchant: String? = null,
    val source: TransactionSource = TransactionSource.MANUAL,
    val importBatchId: Long? = null,
    val dedupFingerprint: String? = null,
    val externalRef: String? = null,
    val includeInTotals: Boolean = true,
    val includeInBudget: Boolean = true,
    val extraMetadataJson: String? = null,
    val importedBaselineHash: String? = null,
    val isDeleted: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val customIconType: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val customIconValue: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val iconLocked: Boolean = false
)

@Serializable
data class BackupNoteUsageStatRecord(
    val id: Long,
    val categoryId: Long,
    val normalizedNote: String,
    val displayNote: String,
    val useCount: Int,
    val lastUsedAtEpochMs: Long
)

@Serializable
data class BackupImportBatchRecord(
    val id: Long,
    val sourceApp: String,
    val fileName: String,
    val fileSha256: String,
    val status: ImportBatchStatus,
    val totalRows: Int = 0,
    val importedRows: Int = 0,
    val skippedDuplicateRows: Int = 0,
    val failedRows: Int = 0,
    val createdAtEpochMs: Long,
    val rolledBackAtEpochMs: Long? = null,
    val notes: String? = null
)

// Absent evidence must retain the v15 serialized payload and SHA-256 exactly.
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BackupPendingAutoRecord(
    val id: Long,
    val sourcePackage: String,
    val ruleId: String,
    val detectedType: TransactionType,
    val amountMinor: Long,
    val merchant: String? = null,
    val displayName: String? = null,
    val suggestedPrimaryCategoryId: Long? = null,
    val suggestedSubCategoryId: Long? = null,
    val suggestedNote: String = "",
    val dedupKey: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val tradeKey: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val paymentChannel: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sessionKey: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val accountKey: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val viaPackage: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val originalMinor: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val possibleId: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val possibleCount: Long? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val linkedId: Long? = null,
    val status: PendingAutoRecordStatus = PendingAutoRecordStatus.PENDING,
    val confirmedTransactionId: Long? = null,
    val detectedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class BackupPreferencesSnapshot(
    val isAutoAccountingEnabled: Boolean = false,
    val navRailSide: NavRailSide = NavRailSide.RIGHT,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val budget: com.foldledger.app.core.data.MonthlyBudget? = null
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class BackupPayload(
    val categories: List<BackupCategoryRecord>,
    val transactions: List<BackupTransactionRecord>,
    val noteUsageStats: List<BackupNoteUsageStatRecord>,
    val importBatches: List<BackupImportBatchRecord>,
    val pendingAutoRecords: List<BackupPendingAutoRecord>,
    val preferences: BackupPreferencesSnapshot = BackupPreferencesSnapshot(),
    val extensions: Map<String, String> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val merchantIconRules: List<com.foldledger.app.core.database.MerchantIconRule> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val billIconImages: Map<String, String> = emptyMap()
)

@Serializable
internal data class BackupCustomImageRecord(
    val imageId: String,
    val base64Data: String
)

@Serializable
internal data class SubscriptionBackup(
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val renewals: List<SubscriptionRenewalEntity> = emptyList(),
    val brandUsage: List<SubscriptionBrandUsageEntity> = emptyList(),
    val customImages: List<BackupCustomImageRecord> = emptyList(),
    val usageNotes: List<SubscriptionUsageNote> = emptyList()
) {
    companion object {
        const val KEY = "foldledger.subscriptions.v1"
    }
}

@Serializable
internal data class LivingCostBackup(
    val categoryProfiles: List<CategoryCostProfileEntity> = emptyList(),
    val transactionTags: List<TransactionCostTagEntity> = emptyList(),
    val includeOneOffInLivingCost: Boolean = false
) {
    companion object {
        const val KEY = "foldledger.living_cost.v1"
    }
}

@Serializable
internal data class LedgersAssetsSchedulesBackup(
    val ledgerBooks: List<LedgerBookEntity> = emptyList(),
    val ledgerBookCategories: List<LedgerBookCategoryEntity> = emptyList(),
    val transactionLedgers: List<TransactionLedgerEntity> = emptyList(),
    val assetPreferences: com.foldledger.app.core.database.entity.AssetPreferences? = null,
    val assetAccounts: List<AssetAccountEntity> = emptyList(),
    val transactionAssets: List<TransactionAssetEntity> = emptyList(),
    val reimbursement: com.foldledger.app.core.reimbursement.ClaimBackup = com.foldledger.app.core.reimbursement.ClaimBackup(),
    val assetTransfers: List<AssetTransferEntity> = emptyList(),
    val savingEntries: List<com.foldledger.app.core.database.entity.SavingEntry> = emptyList(),
    val scheduledRules: List<ScheduledTransactionEntity> = emptyList(),
    val scheduledRuns: List<ScheduledRunEntity> = emptyList()
) {
    companion object {
        const val KEY = "foldledger.ledgers_assets_schedules.v1"
    }
}

@Serializable
internal data class MoneyFlowBackup(
    val contacts: List<MoneyFlowContactEntity> = emptyList(),
    val projects: List<MoneyFlowProjectEntity> = emptyList(),
    val items: List<MoneyFlowItemEntity> = emptyList(),
    val settlements: List<MoneyFlowSettlementEntity> = emptyList(),
    val allocations: List<MoneyFlowAllocationEntity> = emptyList(),
    val titleHistory: List<MoneyFlowTitleHistoryEntity> = emptyList(),
    val images: List<BackupCustomImageRecord> = emptyList()
) {
    companion object {
        const val KEY = "foldledger.money_flow.v1"
    }
}

@Serializable
data class BackupSummaryMeta(
    val totalTransactions: Int,
    val activeTransactions: Int,
    val categoryCount: Int,
    val importBatchCount: Int,
    val noteStatCount: Int,
    val activeExpenseMinor: Long,
    val activeIncomeMinor: Long,
    val earliestEpochMs: Long? = null,
    val latestEpochMs: Long? = null
)

@Serializable
data class BackupEnvelope(
    val format: String = FORMAT_MAGIC,
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val dbSchemaVersion: Int = CURRENT_DB_SCHEMA_VERSION,
    val createdAtEpochMs: Long,
    val appVersionName: String,
    val payloadSha256: String,
    val summary: BackupSummaryMeta,
    val payload: BackupPayload
) {
    companion object {
        const val FORMAT_MAGIC = "FOLDLEDGER_BACKUP"
        const val CURRENT_FORMAT_VERSION = 1
        const val CURRENT_DB_SCHEMA_VERSION = 23
    }
}

data class BackupPreview(
    val createdAtEpochMs: Long,
    val appVersionName: String,
    val formatVersion: Int,
    val dbSchemaVersion: Int,
    val totalTransactions: Int,
    val activeTransactions: Int,
    val categoryCount: Int,
    val importBatchCount: Int,
    val noteStatCount: Int,
    val activeExpenseMinor: Long,
    val activeIncomeMinor: Long,
    val earliestEpochMs: Long?,
    val latestEpochMs: Long?
)

sealed interface BackupInspectionResult {
    data class Valid(val preview: BackupPreview, val envelope: BackupEnvelope) : BackupInspectionResult
    data class Invalid(val reason: String) : BackupInspectionResult
}

data class RestoreResult(
    val restoredTransactions: Int,
    val restoredCategories: Int,
    val restoredImportBatches: Int,
    val restoredNoteStats: Int,
    val safetyBackupFilePath: String?,
    val warning: String? = null
)
