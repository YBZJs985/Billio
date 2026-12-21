package com.foldledger.app.core.model

import kotlinx.serialization.Serializable

/**
 * 账单及分类的收支方向。
 */
@Serializable
enum class TransactionType {
    EXPENSE,
    INCOME
}
