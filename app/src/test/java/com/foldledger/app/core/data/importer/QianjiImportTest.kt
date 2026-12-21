package com.foldledger.app.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class QianjiImportTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val header = "ID,时间,账本,分类,二级分类,类型,金额,币种,账户1,账户2,备注,已报销,手续费,优惠券,记账者,账单标记,标签,账单图片,关联账单"
    private val spend = "abc001,2026-02-03 13:24:56,日常账本,食物,午饭,支出,12.34,CNY,花呗,,面条,,,2"
    private val income = "abc002,2026-02-03 13:20:00,日常账本,工资,,收入,200,CNY,微信"
    private val transfer = "abc003,2026-02-03 15:20:00,日常账本,转账,,转账,25,CNY,微信,现金"
    private val repay = "abc004,2026-02-03 15:28:00,日常账本,还款,,还款,12.34,CNY,现金,花呗,还清"
    private val sample = listOf(header, spend, income, transfer, repay).joinToString("\n").toByteArray()

    private fun checkInMemory(block: suspend (FoldLedgerDatabase, ImportExecutionRepository) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        try {
            LocalLedgerRepository(db).ensureDefaultCategoriesSeeded()
            block(db, ImportExecutionRepository(db))
        } finally { db.close() }
    }

    private suspend fun ImportExecutionRepository.load(bytes: ByteArray, name: String = "renamed.csv"): ImportCommitReport {
        val ready = analyzeBytes(bytes, name, zoneId = zone)
        assertEquals("钱迹", ready.sourceApp)
        assertTrue(ready.sourceApp in automaticImportSources)
        return importRecognizedStatement(bytes, ready, zone) {}.second
    }

    @Test fun classifiesByHeadersAndDoesNotGuessUnsupportedRows() = checkInMemory { _, repo ->
        val generic = repo.analyzeBytes("时间,分类,类型,金额\n2026-01-01,餐饮,支出,20".toByteArray(), "QianJi.csv")
        assertEquals("通用表格", generic.sourceApp)
        val rows = listOf("导出说明", header, spend, spend, income.replace("CNY","USD"),
            transfer.replace("微信,现金","微信,微信"), repay.replace("还款,12.34","还款,-1"),
            spend.replace("支出,12.34","支出,1.111"), income.replace("收入,200",",200"))
        val analysis = repo.analyzeBytes(rows.joinToString("\n").toByteArray(), "renamed.csv")
        assertEquals(5, analysis.issues.size)
        assertEquals(1, analysis.exactDuplicateCount)
        assertTrue(analysis.internalFlows.isEmpty())
    }

    @Test fun incrementalExportsAndRollbackAreBatchScoped() = checkInMemory { db, repo ->
        val assets = db.assetAccountDao()
        val untouched = assets.insertAccount(AssetAccountEntity(name = "微信", kind = "WECHAT", initialBalanceMinor = 5588))
        val report = repo.load(sample)
        assertEquals(4, report.importedCount)
        assertEquals(1234L, report.importedExpenseMinor)
        assertEquals(20000L, report.importedIncomeMinor)
        assertEquals(1, report.repaymentCount)
        assertEquals(1, report.transferCount)
        assertEquals(2, db.transactionDao().getAllActiveForDedup().size)
        assertTrue(assets.getAllTransactionAssetsOnce().none { it.assetId == untouched })
        assertTrue(assets.getAllAccountsOnce().filter { it.id != untouched }.none { it.includeInNetWorth })
        assertEquals(4, repo.inspectBatchRollback(report.batchId)!!.untouchedCount)
        assertEquals(0, repo.load(sample).importedCount)
        val extra = listOf(header, repay, transfer, spend, income, transfer.replace("abc003","abc005"))
        val second = repo.load(extra.joinToString("\n").toByteArray())
        assertEquals(1, second.importedCount)
        assertEquals(4, second.skippedDuplicateCount)
        assertEquals(4, repo.rollbackImportBatch(report.batchId).rolledBackCount)
        assertEquals(1, assets.getAllTransfersOnce().size)
        assertEquals(0, db.transactionDao().getAllActiveForDedup().size)
        assertEquals(4, repo.load(sample).importedCount)
    }

    @Test fun distinctIdsWithIdenticalContentAreKeptAndEditedRowsSurviveRollback() = checkInMemory { db, repo ->
        val first = repo.load("$header\n$spend".toByteArray())
        val next = repo.load("$header\n$spend\n${spend.replace("abc001", "abc010")}".toByteArray())
        assertEquals(1, next.importedCount)
        assertEquals(1, next.skippedDuplicateCount)
        val tx = db.transactionDao().getByImportBatchId(first.batchId).single()
        db.transactionDao().update(tx.copy(updatedAtEpochMs = tx.updatedAtEpochMs + 1))
        assertEquals(1, repo.inspectBatchRollback(first.batchId)!!.editedTransactions.size)
        assertEquals(1, repo.rollbackImportBatch(first.batchId).preservedEditedCount)
        assertEquals(2, db.transactionDao().getAllActiveForDedup().size)
    }

    @Test fun historicalWalletDoesNotInterceptAutomaticPayments() = checkInMemory { db, repo ->
        repo.load(sample)
        val repository = com.foldledger.app.core.data.assets.AssetAccountRepository(db)
        assertNull(repository.findMatchingAssetForPackage("com.tencent.mm"))
        val wallet = db.assetAccountDao().insertAccount(AssetAccountEntity(name = "微信", kind = "WECHAT"))
        assertEquals(wallet, repository.findMatchingAssetForPackage("com.tencent.mm"))
    }

    @Test fun roundTripPreservesBothLegsDatesCategoriesAndAmounts() = checkInMemory { db, repo ->
        // An optional local fixture can be checked against a digest generated by an independent reader.
        val local = System.getenv("BILLIO_TEST_QIANJI_XLSX")?.let(::File)
        val bytes = local?.readBytes() ?: sample
        val name = if (local == null) "renamed.csv" else "renamed.xlsx"
        val report = repo.load(bytes, name)
        val accounts = db.assetAccountDao().getAllAccountsOnce().associate { it.id to it.name.removePrefix("钱迹 · ") }
        val books = db.ledgerBookDao().getAllBooksOnce().associate { it.id to it.name }
        val categories = db.categoryDao().getAllActiveOnce().associate { it.id to it.name }
        val assets = db.assetAccountDao().getAllTransactionAssetsOnce().associate { it.transactionId to accounts.getValue(it.assetId) }
        val ledgers = db.ledgerBookDao().getAllTransactionLedgersOnce().associate { it.transactionId to books.getValue(it.ledgerId) }
        val rows = db.transactionDao().getAllActiveForDedup()
        val movements = db.assetAccountDao().getAllTransfersOnce()
        assertEquals(0, report.skippedByMappingOrIssueCount)
        assertEquals(0, report.skippedDuplicateCount)
        assertEquals(report.importedCount, rows.size + movements.size)
        val lines = rows.map { tx ->
            val meta = Json.decodeFromString<Map<String, String>>(tx.extraMetadataJson!!)
            listOf(tx.externalRef!!, if (tx.type == TransactionType.EXPENSE) "支出" else "收入",
                tx.occurredAtEpochMs, tx.amountMinor, assets[tx.id].orEmpty(), "", tx.note, ledgers.getValue(tx.id),
                categories.getValue(tx.primaryCategoryId), tx.subCategoryId?.let { categories.getValue(it) }.orEmpty(),
                meta["qianji_优惠券"].orEmpty()).joinToString("\u001f")
        } + movements.map { flow ->
            listOf(flow.originKey!!.removePrefix(flowPrefix(report.batchId)),
                if (flow.transferKind == TransferKind.TRANSFER) "转账" else "还款", flow.occurredAtEpochMs, flow.amountMinor,
                accounts.getValue(flow.fromAssetId), accounts.getValue(flow.toAssetId), flow.note).joinToString("\u001f")
        }
        if (local != null) {
            val digest = StatementImportEngine.sha256Hex(lines.sorted().joinToString("\n").toByteArray())
            assertTrue("Rows differ from independent worksheet reader", digest == System.getenv("BILLIO_TEST_QIANJI_DIGEST"))
        } else {
            assertEquals(4, lines.size)
            assertTrue(lines.any { it.endsWith("食物\u001f午饭\u001f2") })
        }
        if (local != null) {
            println("Verified QianJi rows=${lines.size}, ordinary=${rows.size}, transfers=${report.transferCount}, repayments=${report.repaymentCount}")
        }
        val again = repo.load(bytes, name)
        assertEquals(0, again.importedCount)
        assertEquals(report.importedCount, again.skippedDuplicateCount)
        assertEquals(report.importedCount, repo.rollbackImportBatch(report.batchId).rolledBackCount)
        assertTrue(db.transactionDao().getAllActiveForDedup().isEmpty())
        assertTrue(db.assetAccountDao().getAllTransfersOnce().isEmpty())
    }
}
