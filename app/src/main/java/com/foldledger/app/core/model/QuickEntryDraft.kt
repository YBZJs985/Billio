package com.foldledger.app.core.model

import kotlinx.serialization.Serializable

/**
 * 正在编辑中的快速记账草稿。
 * 通过 SavedStateHandle 持久化，确保折叠/展开、旋转及配置变更时不丢失未提交输入。
 */
@Serializable
data class QuickEntryDraft(
    val type: TransactionType = TransactionType.EXPENSE,
    val amountInput: String = "",
    val primaryCategoryId: Long? = null,
    val subCategoryId: Long? = null,
    val note: String = "",
    val occurredAtEpochMs: Long = 0L,
    val isPanelExpanded: Boolean = false
)
