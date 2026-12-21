package com.foldledger.app.core.model

import kotlinx.serialization.Serializable

/**
 * 账单记录来源。
 */
@Serializable
enum class TransactionSource {
    MANUAL,
    IMPORT,
    AUTO_ACCESSIBILITY,
    SCHEDULED
}

/**
 * 自动记账待确认队列状态。
 */
@Serializable
enum class PendingAutoRecordStatus {
    PENDING,
    CONFIRMED,
    DISMISSED,
    DUPLICATE_SKIPPED
}

/**
 * 历史账单导入批次状态。
 */
@Serializable
enum class ImportBatchStatus {
    PREVIEWING,
    COMMITTED,
    ROLLED_BACK,
    FAILED
}
