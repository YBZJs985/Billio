package com.foldledger.app.core.data.importer

import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

internal fun flowPrefix(batchId: Long) = "qianji:$batchId:"

/** Called inside the import transaction. Historical movements alone are not current balances. */
internal suspend fun FoldLedgerDatabase.writeQianjiLinks(
    analysis: ImportAnalysisResult, rows: Map<Int, Long>, batchId: Long, now: Long
) {
    val books = ledgerBookDao()
    val assets = assetAccountDao()
    val activeBooks = books.getAllBooksOnce().filterNot { it.isArchived }.associateBy { it.name }.toMutableMap()
    val accounts = assets.getAllAccountsOnce()
    val prefix = if (analysis.sourceApp == Xiaoxing.SOURCE) XIAOXING_ACCOUNT_NOTE else QIANJI_ACCOUNT_NOTE
    val imported = accounts.filter { it.note.startsWith(prefix) && !it.isArchived }
        .associateBy { it.note.removePrefix(prefix) }.toMutableMap()
    var sort = (accounts.maxOfOrNull { it.sortOrder } ?: 0) + 1
    val creditNames = analysis.internalFlows.filter { it.kind == TransferKind.CREDIT_REPAYMENT }.map { it.to }.toSet()
    suspend fun account(name: String): Long {
        val existing = imported[name]
        val credit = name in creditNames || listOf("花呗","白条","信用卡","月付").any { it in name }
        if (existing != null) {
            if (credit && existing.accountGroup == AccountGroup.FUND && existing.createdAtEpochMs == existing.updatedAtEpochMs) {
                val updated = existing.copy(accountGroup = AccountGroup.CREDIT, kind = AssetAccountKind.CREDIT_CARD.name,
                    iconKey = AssetAccountKind.CREDIT_CARD.defaultIconKey)
                assets.updateAccount(updated)
                imported[name] = updated
            }
            return existing.id
        }
        val kind = when {
            credit -> AssetAccountKind.CREDIT_CARD
            "微信" in name -> AssetAccountKind.WECHAT
            "支付宝" in name -> AssetAccountKind.ALIPAY
            "现金" in name -> AssetAccountKind.CASH
            else -> AssetAccountKind.BANK_CARD
        }
        val row = AssetAccountEntity(
            name = "${analysis.sourceApp} · $name", note = prefix + name, kind = kind.name,
            accountGroup = if (credit) AccountGroup.CREDIT else AccountGroup.FUND,
            iconKey = kind.defaultIconKey, colorToken = kind.defaultColorToken, sortOrder = sort++,
            includeInNetWorth = false, createdAtEpochMs = now, updatedAtEpochMs = now
        )
        val id = assets.insertAccount(row)
        imported[name] = row.copy(id = id)
        return id
    }

    val assetLinks = mutableListOf<TransactionAssetEntity>()
    val bookLinks = mutableListOf<TransactionLedgerEntity>()
    for ((index, id) in rows) {
        coroutineContext.ensureActive()
        analysis.accountNames[index]?.let { assetLinks += TransactionAssetEntity(id, account(it)) }
        analysis.bookNames[index]?.let { name ->
            val book = activeBooks.getOrPut(name) {
                val draft = LedgerBookEntity(name = name, sortOrder = activeBooks.size,
                    createdAtEpochMs = now, updatedAtEpochMs = now)
                draft.copy(id = books.insertBook(draft))
            }
            bookLinks += TransactionLedgerEntity(id, book.id)
        }
    }
    assetLinks.chunked(500).forEach { assets.bindTransactionAssets(it) }
    bookLinks.chunked(500).forEach { books.bindTransactionLedgers(it) }
    for (flow in analysis.internalFlows) {
        coroutineContext.ensureActive()
        assets.insertTransfer(AssetTransferEntity(
            fromAssetId = account(flow.from), toAssetId = account(flow.to), amountMinor = flow.amountMinor,
            feeMinor = flow.feeMinor, occurredAtEpochMs = flow.occurredAt, transferKind = flow.kind,
            note = flow.note, createdAtEpochMs = now, originKey = flowPrefix(batchId) + flow.ref
        ))
    }
}
