package com.foldledger.app.core.data.importer

import com.foldledger.app.core.model.TransactionType
import java.io.InputStream

/**
 * 通用历史账单导入解析契约（向下兼容 M0 既有接口并扩展 M4 完整解析/映射/去重模型）。
 */
interface StatementParser {
    val sourceId: String
    val displayName: String
    fun supports(fileName: String, headerSample: String): Boolean
    suspend fun parse(inputStream: InputStream, fileName: String): ImportPreviewResult
}

data class ParsedRecordCandidate(
    val rowIndex: Int,
    val type: TransactionType,
    val amountMinor: Long,
    val occurredAtEpochMs: Long,
    val rawPrimaryCategory: String,
    val rawSubCategory: String?,
    val note: String,
    val merchant: String?,
    val dedupFingerprint: String,
    val dbMatchFingerprint: String = dedupFingerprint,
    val externalRef: String? = null,
    val includeInTotals: Boolean = true,
    val includeInBudget: Boolean = true,
    val extraMetadataJson: String? = null,
    val isZeroAmount: Boolean = false,
    val duplicateStatus: DuplicateStatus = DuplicateStatus.NONE,
    val duplicateReason: String? = null,
    val defaultAction: DuplicateAction = DuplicateAction.KEEP
)

enum class DuplicateStatus {
    NONE,
    EXACT_DUPLICATE,
    SUSPECTED_DUPLICATE
}

enum class DuplicateAction {
    KEEP,
    SKIP
}

enum class ImportIssueType {
    INVALID_DATE,
    INVALID_AMOUNT,
    UNSUPPORTED_TYPE,
    EMPTY_REQUIRED_FIELD
}

data class ImportRowIssue(
    val rowIndex: Int,
    val issueType: ImportIssueType,
    val rawSummary: String,
    val reason: String,
    val suggestedHandling: String = "已跳过，建议在原表修正或手动补录"
)

data class CategoryMappingKey(
    val type: TransactionType,
    val rawPrimaryCategory: String,
    val rawSubCategory: String?
)

enum class MappingConfidence {
    EXACT,
    ALIAS_SUGGESTION,
    AMBIGUOUS_CONFLICT,
    NEEDS_USER_CHOICE
}

sealed interface CategoryMappingDecision {
    data class MapToExisting(val primaryCategoryId: Long, val subCategoryId: Long?) : CategoryMappingDecision
    data class CreateNew(val primaryName: String, val subName: String?) : CategoryMappingDecision
    data class CreateNewPrimary(val name: String, val iconKey: String) : CategoryMappingDecision
    data class CreateNewSub(
        val parentPrimaryId: Long,
        val parentPrimaryName: String,
        val name: String,
        val iconKey: String
    ) : CategoryMappingDecision
    data object SkipRow : CategoryMappingDecision
}

data class CategoryMappingGroup(
    val key: CategoryMappingKey,
    val rowCount: Int,
    val totalAmountMinor: Long,
    val recommendedDecision: CategoryMappingDecision,
    val confidence: MappingConfidence,
    val suggestionReason: String,
    val ambiguousCandidates: List<CategoryMappingDecision.MapToExisting> = emptyList()
)

data class ImportRowError(
    val rowIndex: Int,
    val rawContentPreview: String,
    val reason: String
)

data class ImportPreviewResult(
    val sourceApp: String,
    val totalRows: Int,
    val candidates: List<ParsedRecordCandidate>,
    val unknownCategoryPairs: Set<Pair<String, String?>>,
    val duplicateFingerprints: Set<String>,
    val errors: List<ImportRowError>
)

data class ImportAnalysisResult(
    val sourceApp: String,
    val fileFormat: ImportFileFormat,
    val detectedEncoding: String,
    val fileName: String,
    val fileSha256: String,
    val headers: List<String>,
    val sampleRows: List<List<String>>,
    val columnMapping: ImportColumnMapping,
    val totalDataRows: Int,
    val candidates: List<ParsedRecordCandidate>,
    val issues: List<ImportRowIssue>,
    val categoryMappings: List<CategoryMappingGroup>,
    val expenseCount: Int,
    val incomeCount: Int,
    val totalExpenseMinor: Long,
    val totalIncomeMinor: Long,
    val netBalanceMinor: Long,
    val earliestEpochMs: Long?,
    val latestEpochMs: Long?,
    val exactDuplicateCount: Int,
    val suspectedDuplicateCount: Int,
    val isSameFilePreviouslyImported: Boolean,
    val internalFlows: List<ImportedFlow> = emptyList(),
    val skippedFlows: Int = 0,
    val accountNames: Map<Int, String> = emptyMap(),
    val bookNames: Map<Int, String> = emptyMap()
)
