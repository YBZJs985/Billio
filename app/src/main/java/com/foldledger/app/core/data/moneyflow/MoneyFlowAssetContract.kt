package com.foldledger.app.core.data.moneyflow

import kotlinx.coroutines.flow.Flow

/**
 * 为未来资产管理模块预留的规范财务头寸与资金联动契约。
 *
 * 财务记账边界说明：
 * 1. 「别人欠我」（personalReceivableMinor）与「待收项目款」（commercialReceivableMinor）均属于应收债权资产，
 *    但商业未到账款项在确认实收前绝不计入实际收入；
 * 2. 「我欠别人」（personalPayableMinor）属于应付债务负债；
 * 3. 未来资产管理接入现金账户联动时，借款出账与本金归还仅调整现金账户与应收/应付头寸，
 *    绝不误计为普通消费支出或普通收入，并避免与实收已入账的资产余额重复统计净资产。
 */
data class MoneyFlowAssetPosition(
    val personalReceivableMinor: Long,
    val commercialReceivableMinor: Long,
    val personalPayableMinor: Long,
    val activePersonalCreditorCount: Int,
    val activePersonalDebtorCount: Int,
    val activeCommercialPayerCount: Int,
    val asOfEpochMs: Long
) {
    val totalReceivableAssetsMinor: Long get() = personalReceivableMinor + commercialReceivableMinor
    val netClaimPositionMinor: Long get() = totalReceivableAssetsMinor - personalPayableMinor
}

enum class MoneyFlowAssetFlowKind {
    PRINCIPAL_LENT_OUT,
    PRINCIPAL_BORROWED_IN,
    PRINCIPAL_REPAID_TO_ME,
    PRINCIPAL_REPAID_BY_ME,
    COMMERCIAL_RECEIPT_NON_INCOME
}

data class MoneyFlowAssetFlowEvent(
    val eventKey: String,
    val flowKind: MoneyFlowAssetFlowKind,
    val assetAccountId: Long?,
    val amountMinor: Long,
    val occurredAtEpochMs: Long,
    val contactId: Long,
    val linkedIncomeTransactionId: Long?,
    val isPrincipalMovement: Boolean = true
)

interface MoneyFlowAssetLedgerBridge {
    fun observeAssetPosition(): Flow<MoneyFlowAssetPosition>
    fun observePrincipalFlowEvents(): Flow<List<MoneyFlowAssetFlowEvent>>
}
