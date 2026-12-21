package com.foldledger.app.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.data.backup.BackupRestoreRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.system.measureTimeMillis

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ImportPerformanceStressTest {

    private lateinit var context: Context
    private lateinit var sourceDb: FoldLedgerDatabase
    private lateinit var targetDb: FoldLedgerDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sourceDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        targetDb = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun synthetic10000Bills_endToEndImportBackupAndRestore_completesWithinBudgetWithExactTotals() = runTest {
        val ledgerRepo = LocalLedgerRepository(sourceDb)
        ledgerRepo.ensureDefaultCategoriesSeeded()
        val importRepo = ImportExecutionRepository(sourceDb)
        val sourceBackupRepo = BackupRestoreRepository(sourceDb, FakePrefs())
        val targetBackupRepo = BackupRestoreRepository(targetDb, FakePrefs())

        val totalRows = 10_000
        val baseDateTime = LocalDateTime.of(2025, 7, 1, 8, 0, 0)
        val dtFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        var expectedExpenseMinor = 0L
        var expectedIncomeMinor = 0L
        var expectedExpenseCount = 0
        var expectedIncomeCount = 0
        var targetPeakRowIndex = -1

        val expensePairs = listOf(
            "餐饮" to "咖啡",
            "餐饮" to "外卖",
            "交通" to "打车",
            "购物" to "数码",
            "居住" to ""
        )
        val incomeCats = listOf("工资", "理财")

        val csvBuilder = StringBuilder(totalRows * 68)
        csvBuilder.append("日期,类型,金额,一级分类,二级分类,备注\n")
        for (i in 0 until totalRows) {
            // 跨 18 个月分布：约每天 18 笔
            val dt = baseDateTime.plusMinutes((i * 75L))
            val isSamplePeak = (i == 9500)
            val isZeroExpense = (i in 100..109)
            val isIncome = !isSamplePeak && !isZeroExpense && (i % 13 == 0)

            if (isIncome) {
                val minor = 120_000L + (i % 50) * 1_000L
                val cat = incomeCats[i % incomeCats.size]
                expectedIncomeMinor += minor
                expectedIncomeCount++
                csvBuilder.append(dtFmt.format(dt))
                    .append(",收入,")
                    .append(formatMinorToYuan(minor))
                    .append(',')
                    .append(cat)
                    .append(",,合成收入_#")
                    .append(i)
                    .append('\n')
            } else if (isZeroExpense) {
                expectedExpenseCount++
                csvBuilder.append(dtFmt.format(dt))
                    .append(",支出,0.00,餐饮,咖啡,合成零元_#")
                    .append(i)
                    .append('\n')
            } else if (isSamplePeak) {
                targetPeakRowIndex = i
                // 锁定至 2026-12-10 作为该日明确最大单笔消费，验证二级分类图标优先规则
                val peakMinor = 888_800L
                expectedExpenseMinor += peakMinor
                expectedExpenseCount++
                csvBuilder.append("2026-12-10 19:30:00,支出,-8888.00,餐饮,咖啡,合成峰值消费_#")
                    .append(i)
                    .append('\n')
            } else {
                val minor = 1_050L + (i % 200) * 125L
                val (pCat, sCat) = expensePairs[i % expensePairs.size]
                expectedExpenseMinor += minor
                expectedExpenseCount++
                csvBuilder.append(dtFmt.format(dt))
                    .append(",支出,-")
                    .append(formatMinorToYuan(minor))
                    .append(',')
                    .append(pCat)
                    .append(',')
                    .append(sCat)
                    .append(",合成消费_#")
                    .append(i)
                    .append('\n')
            }
        }
        assertTrue(targetPeakRowIndex > 0)
        val csvBytes = csvBuilder.toString().toByteArray(StandardCharsets.UTF_8)

        Runtime.getRuntime().gc()
        val baselineMemMb = currentHeapUsedMb()
        var peakMemMb = baselineMemMb

        lateinit var analysis: ImportAnalysisResult
        val analyzeMs = measureTimeMillis {
            analysis = importRepo.analyzeBytes(csvBytes, "synthetic_10k.csv", zoneId = ZoneOffset.UTC)
        }
        peakMemMb = maxOf(peakMemMb, currentHeapUsedMb())

        assertEquals(totalRows, analysis.totalDataRows)
        assertEquals(totalRows, analysis.candidates.size)
        assertEquals(0, analysis.issues.size)
        assertEquals(expectedExpenseCount, analysis.expenseCount)
        assertEquals(expectedIncomeCount, analysis.incomeCount)
        assertEquals(expectedExpenseMinor, analysis.totalExpenseMinor)
        assertEquals(expectedIncomeMinor, analysis.totalIncomeMinor)

        val plan = ImportExecutionPlan(
            analysis = analysis,
            mappingDecisions = analysis.categoryMappings.associate { it.key to it.recommendedDecision },
            duplicateActions = analysis.candidates.associate { it.rowIndex to DuplicateAction.KEEP }
        )

        lateinit var report: ImportCommitReport
        val commitMs = measureTimeMillis {
            report = importRepo.commitImport(plan)
        }
        peakMemMb = maxOf(peakMemMb, currentHeapUsedMb())

        assertEquals(totalRows, report.importedCount)
        assertEquals(expectedExpenseMinor, report.importedExpenseMinor)
        assertEquals(expectedIncomeMinor, report.importedIncomeMinor)

        // 抽样校验 2026-12 日历主消费事件（必须识别 2026-12-10 8888 元并优先展示二级「咖啡」图标）
        val decStart = YearMonth.of(2026, 12).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val decEnd = YearMonth.of(2026, 12).plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val decTxs = sourceDb.transactionDao().getActiveByDateRangeOnce(decStart, decEnd)
        val catById = sourceDb.categoryDao().getAllOnce().associateBy { it.id }
        val decCal = CalendarAggregator.buildMonthCalendar(
            yearMonth = YearMonth.of(2026, 12),
            monthTransactions = decTxs,
            categoryById = catById,
            selectedDate = LocalDate.of(2026, 12, 10),
            zoneId = ZoneOffset.UTC
        )
        val dec10Cell = decCal.cells.first { it.date == LocalDate.of(2026, 12, 10) }
        assertNotNull(dec10Cell.primaryExpenseEvent)
        assertEquals(888_800L, dec10Cell.primaryExpenseEvent!!.amountMinor)
        assertEquals("coffee", dec10Cell.primaryExpenseEvent!!.iconKey)
        assertEquals("咖啡", dec10Cell.primaryExpenseEvent!!.label)

        // 备份与独立目标库恢复压测
        lateinit var backupBytes: ByteArray
        val backupMs = measureTimeMillis {
            backupBytes = sourceBackupRepo.createBackupBytes("0.1.0-stress")
        }
        peakMemMb = maxOf(peakMemMb, currentHeapUsedMb())

        lateinit var restoreResult: com.foldledger.app.core.data.backup.RestoreResult
        val restoreMs = measureTimeMillis {
            restoreResult = targetBackupRepo.restoreFromBackup(backupBytes, appVersionName = "0.1.0-stress")
        }
        peakMemMb = maxOf(peakMemMb, currentHeapUsedMb())

        assertEquals(totalRows, restoreResult.restoredTransactions)
        val restoredTxs = targetDb.transactionDao().getAllActiveForDedup()
        assertEquals(totalRows, restoredTxs.size)
        assertEquals(expectedExpenseMinor, restoredTxs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountMinor })
        assertEquals(expectedIncomeMinor, restoredTxs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountMinor })

        val deltaMemMb = (peakMemMb - baselineMemMb).coerceAtLeast(0.0)
        println(
            "[STRESS_10K] csvBytes=${csvBytes.size}, backupBytes=${backupBytes.size}, " +
                "analyzeMs=$analyzeMs, commitMs=$commitMs, backupMs=$backupMs, restoreMs=$restoreMs, " +
                "baselineHeapMb=${"%.1f".format(baselineMemMb)}, peakHeapMb=${"%.1f".format(peakMemMb)}, deltaHeapMb=${"%.1f".format(deltaMemMb)}"
        )

        assertTrue("analyzeBytes 超时: ${analyzeMs}ms", analyzeMs < 60_000L)
        assertTrue("commitImport 超时: ${commitMs}ms", commitMs < 60_000L)
        assertTrue("createBackupBytes 超时: ${backupMs}ms", backupMs < 60_000L)
        assertTrue("restoreFromBackup 超时: ${restoreMs}ms", restoreMs < 60_000L)
    }

    private fun formatMinorToYuan(minor: Long): String {
        val yuan = minor / 100
        val cents = minor % 100
        return "$yuan.${cents.toString().padStart(2, '0')}"
    }

    private fun currentHeapUsedMb(): Double {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
    }

    private class FakePrefs : UserPreferencesStore {
        private val auto = MutableStateFlow(false)
        private val side = MutableStateFlow(NavRailSide.RIGHT)
        override val isAutoAccountingEnabled: Flow<Boolean> = auto
        override val navRailSide: Flow<NavRailSide> = side
        override suspend fun setAutoAccountingEnabled(enabled: Boolean) {
            auto.value = enabled
        }
        override suspend fun setNavRailSide(side: NavRailSide) {
            this.side.value = side
        }
    }
}
