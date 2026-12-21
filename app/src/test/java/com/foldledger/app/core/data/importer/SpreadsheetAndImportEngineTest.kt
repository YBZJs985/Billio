package com.foldledger.app.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.CalendarAggregator
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.data.PersonalCategoryTemplateCatalog
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SpreadsheetAndImportEngineTest {

    private lateinit var context: Context
    private lateinit var database: FoldLedgerDatabase
    private lateinit var ledgerRepository: LocalLedgerRepository
    private lateinit var importRepository: ImportExecutionRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ledgerRepository = LocalLedgerRepository(database)
        importRepository = ImportExecutionRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun explicitReferencedRefundPreservesSignedSourceWithoutAcceptingNegativeIncome() {
        val csv = """
            日期,类型,金额,分类,交易单号,原交易单号
            2026-12-01,支出,25.00,餐饮,order-1,
            2026-12-02,退款,-12.00,退款,refund-1,order-1
            2026-12-03,收入,-12.00,工资,pay-1,
            2026-12-04,退款,3.00,退款,refund-2,
            2026-12-05,账户互转,9.00,其他,transfer-1,
        """.trimIndent()
        val report = StatementImportEngine.parseAndAnalyze(csv.toByteArray(), "refund.csv",
            existingTransactions = emptyList(), existingCategories = emptyList(),
            committedFileSha256s = emptySet(), zoneId = ZoneOffset.UTC)
        val refund = report.candidates.single { it.externalRef == "refund-1" }
        assertEquals(TransactionType.INCOME, refund.type)
        assertEquals(1200L, refund.amountMinor)
        assertTrue(refund.extraMetadataJson.orEmpty().contains("refund_of_ref"))
        assertEquals(listOf("order-1", "refund-1"), report.candidates.map { it.externalRef })
    }

    @Test
    fun xlsxSharedStringsAndSparseCells_neverLeaksStringIndices() = runTest {
        val shared = listOf(
            "账本", "", "日期", "分类", "类型", "金额", "计入收支", "计入预算", "备注",
            "系统账本", "2026-10-21 19:52:22", "服饰", "支出", "0.00", "是", "餐饮", "-18.50", "午饭\n加辣"
        )
        val sheetRows = listOf(
            listOf(0, 2, 3, 4, 5, 6, 7, 8),
            // 备注列指向共享字符串空串索引 1，绝不可输出 "1"
            listOf(9, 10, 11, 12, 13, 14, 14, 1),
            // 富文本及带换行备注
            listOf(9, 10, 15, 12, 16, 14, 14, 17)
        )
        val xlsxBytes = buildSyntheticXlsx(sharedStrings = shared, rowsOfStringIndices = sheetRows)
        val analysis = StatementImportEngine.parseAndAnalyze(
            bytes = xlsxBytes,
            fileName = "synthetic_xiaohei.xlsx",
            existingTransactions = emptyList(),
            existingCategories = emptyList(),
            committedFileSha256s = emptySet(),
            zoneId = ZoneOffset.UTC
        )

        assertEquals("小黑记账", analysis.sourceApp)
        assertEquals(ImportFileFormat.XLSX, analysis.fileFormat)
        assertEquals(2, analysis.candidates.size)

        val zeroRow = analysis.candidates[0]
        assertEquals(0L, zeroRow.amountMinor)
        assertTrue(zeroRow.isZeroAmount)
        assertEquals("", zeroRow.note)
        assertEquals("服饰", zeroRow.rawPrimaryCategory)

        val secondRow = analysis.candidates[1]
        assertEquals(1850L, secondRow.amountMinor)
        assertEquals("午饭\n加辣", secondRow.note)
    }

    @Test
    fun csvEncodingQuotesIssuesSpecialTypesAndDuplicateDetection_workAccurately() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csvContent = """
            交易时间,收支类型,金额,一级分类,二级分类,备注,商户,交易单号
            2026-11-05 12:30:00,支出,-32.50,餐饮,咖啡,"手冲, ""燕麦""
热",蓝瓶咖啡,TX-1001
            2026-11-01 09:00:00,收入,5000.00,工资,,月薪,,TX-1002
            2026-11-02 10:00:00,支出,0.00,日用,,赠品,,TX-1003
            2026-11-03 10:00:00,转账,100.00,内部转账,,转入卡,,TX-1004
            bad-date,支出,12.00,餐饮,,坏日期,,TX-1005
            2026-11-04 10:00:00,支出,-20.00,餐饮,,重复样本1,,
            2026-11-04 10:00:00,支出,-20.00,餐饮,,重复样本1,,
        """.trimIndent()
        val gbkBytes = csvContent.toByteArray(Charset.forName("GB18030"))
        val analysis = importRepository.analyzeBytes(gbkBytes, "gbk_sample.csv", zoneId = ZoneOffset.UTC)

        assertEquals("GB18030", analysis.detectedEncoding)
        assertEquals(5, analysis.candidates.size)
        assertEquals(2, analysis.issues.size)
        assertTrue(analysis.issues.any { it.issueType == ImportIssueType.UNSUPPORTED_TYPE })
        assertTrue(analysis.issues.any { it.issueType == ImportIssueType.INVALID_DATE })

        // 同文件两条完全相同记录：均默认保留并标记为疑似重复
        val dupPair = analysis.candidates.filter { it.note == "重复样本1" }
        assertEquals(2, dupPair.size)
        assertTrue(dupPair.all { it.duplicateStatus == DuplicateStatus.SUSPECTED_DUPLICATE })
        assertTrue(dupPair.all { it.defaultAction == DuplicateAction.KEEP })

        // 不按顺序排列的 CSV 仍得出正确全局最早/最晚时间
        val minTs = LocalDateTime.of(2026, 11, 1, 9, 0, 0).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
        val maxTs = LocalDateTime.of(2026, 11, 5, 12, 30, 0).atZone(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(minTs, analysis.earliestEpochMs)
        assertEquals(maxTs, analysis.latestEpochMs)

        // 执行提交后，同一文件再次导入必须识别为 EXACT_DUPLICATE 且默认跳过
        val plan = ImportExecutionPlan(
            analysis = analysis,
            mappingDecisions = analysis.categoryMappings.associate { it.key to it.recommendedDecision },
            duplicateActions = analysis.candidates.associate { it.rowIndex to it.defaultAction }
        )
        val report = importRepository.commitImport(plan)
        assertEquals(5, report.importedCount)

        val reAnalysis = importRepository.analyzeBytes(gbkBytes, "gbk_sample.csv", zoneId = ZoneOffset.UTC)
        assertTrue(reAnalysis.isSameFilePreviouslyImported)
        assertEquals(5, reAnalysis.exactDuplicateCount)
        assertTrue(reAnalysis.candidates.all { it.defaultAction == DuplicateAction.SKIP })
    }

    @Test
    fun categoryMatcher_distinguishesExpenseIncomeAndSameNameSubsUnderDifferentParents() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val diningId = ledgerRepository.createCategory(TransactionType.EXPENSE, null, "美食实验", "dining")
        val shoppingId = ledgerRepository.createCategory(TransactionType.EXPENSE, null, "网购实验", "shopping")
        val subA = ledgerRepository.createCategory(TransactionType.EXPENSE, diningId, "会员", "membership")
        val subB = ledgerRepository.createCategory(TransactionType.EXPENSE, shoppingId, "会员", "membership")
        val incomeOther = ledgerRepository.createCategory(TransactionType.INCOME, null, "补贴实验", "allowance")
        val categories = database.categoryDao().getAllActiveOnce()

        val csv = """
            日期,类型,一级分类,二级分类,金额,备注
            2026-10-01 10:00:00,支出,美食实验,会员,-15.00,餐饮会员
            2026-10-02 10:00:00,支出,网购实验,会员,-25.00,购物会员
            2026-10-03 10:00:00,支出,会员,,-10.00,模糊会员
            2026-10-04 10:00:00,收入,补贴实验,,200.00,奖金
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val analysis = StatementImportEngine.parseAndAnalyze(
            bytes = csv,
            fileName = "categories.csv",
            existingTransactions = emptyList(),
            existingCategories = categories,
            committedFileSha256s = emptySet()
        )
        val mapByKey = analysis.categoryMappings.associateBy { it.key }
        val diningDecision = mapByKey.getValue(CategoryMappingKey(TransactionType.EXPENSE, "美食实验", "会员")).recommendedDecision
        val shoppingDecision = mapByKey.getValue(CategoryMappingKey(TransactionType.EXPENSE, "网购实验", "会员")).recommendedDecision
        assertEquals(CategoryMappingDecision.MapToExisting(diningId, subA), diningDecision)
        assertEquals(CategoryMappingDecision.MapToExisting(shoppingId, subB), shoppingDecision)

        // 扁平同名“会员”命中多个父分类下的二级分类时，不得强行合并，应标记 AMBIGUOUS_CONFLICT 并列出全部候选
        val ambiguousGroup = mapByKey.getValue(CategoryMappingKey(TransactionType.EXPENSE, "会员", null))
        assertEquals(MappingConfidence.AMBIGUOUS_CONFLICT, ambiguousGroup.confidence)
        assertTrue(ambiguousGroup.ambiguousCandidates.size >= 2)
        assertTrue(ambiguousGroup.ambiguousCandidates.contains(CategoryMappingDecision.MapToExisting(diningId, subA)))
        assertTrue(ambiguousGroup.ambiguousCandidates.contains(CategoryMappingDecision.MapToExisting(shoppingId, subB)))

        val incDecision = mapByKey.getValue(CategoryMappingKey(TransactionType.INCOME, "补贴实验", null)).recommendedDecision
        assertEquals(CategoryMappingDecision.MapToExisting(incomeOther, null), incDecision)
    }

    @Test
    fun transactionCancelAndSafeBatchRollback_preservesUserEditedTransactionsAndUpdatesCalendarIcon() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csv = """
            日期,类型,一级分类,二级分类,金额,备注
            2026-12-01 12:00:00,支出,餐饮,咖啡,-42.00,手冲拿铁
            2026-12-01 18:00:00,支出,餐饮,外卖,-28.00,晚餐外卖
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val analysis = importRepository.analyzeBytes(csv, "rollback.csv", zoneId = ZoneOffset.UTC)
        val plan = ImportExecutionPlan(
            analysis = analysis,
            mappingDecisions = analysis.categoryMappings.associate { it.key to it.recommendedDecision },
            duplicateActions = analysis.candidates.associate { it.rowIndex to it.defaultAction }
        )

        // 模拟进度回调时取消协程 -> 事务原子回滚，零半成品残留
        var caughtCancel = false
        try {
            importRepository.commitImport(plan) { progress ->
                if (progress.processedRows > 0) throw CancellationException("用户取消")
            }
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
        assertTrue(database.transactionDao().getAllIncludingDeleted().isEmpty())

        // 正常提交并验证日历主消费事件二级优先图标
        val report = importRepository.commitImport(plan)
        assertEquals(2, report.importedCount)
        val cats = database.categoryDao().getAllActiveOnce().associateBy { it.id }
        val activeTxs = database.transactionDao().getAllActiveForDedup()
        val cal = CalendarAggregator.buildMonthCalendar(
            yearMonth = YearMonth.of(2026, 12),
            monthTransactions = activeTxs,
            categoryById = cats,
            selectedDate = LocalDate.of(2026, 12, 1),
            zoneId = ZoneOffset.UTC
        )
        val dec1 = cal.cells.first { it.inCurrentMonth && it.date == LocalDate.of(2026, 12, 1) }
        assertEquals("coffee", dec1.primaryExpenseEvent?.iconKey)
        assertEquals(7000L, dec1.totalExpenseMinor)

        // 用户修改其中 1 笔账单后，默认撤销批次必须保留已编辑账单，仅撤销未编辑账单
        val coffeeTx = activeTxs.first { it.note == "手冲拿铁" }
        ledgerRepository.updateTransaction(
            id = coffeeTx.id,
            type = coffeeTx.type,
            amountMinor = 4500L,
            primaryCategoryId = coffeeTx.primaryCategoryId,
            subCategoryId = coffeeTx.subCategoryId,
            note = "手冲拿铁(已改)",
            occurredAtEpochMs = coffeeTx.occurredAtEpochMs
        )
        val preview = importRepository.inspectBatchRollback(report.batchId)
        assertNotNull(preview)
        assertEquals(1, preview!!.editedTransactions.size)
        assertEquals(1, preview.untouchedCount)

        val rollbackResult = importRepository.rollbackImportBatch(report.batchId, includeEdited = false)
        assertEquals(1, rollbackResult.rolledBackCount)
        assertEquals(1, rollbackResult.preservedEditedCount)

        val remaining = database.transactionDao().getAllActiveForDedup()
        assertEquals(1, remaining.size)
        assertEquals("手冲拿铁(已改)", remaining.single().note)
        assertEquals(ImportBatchStatus.ROLLED_BACK, database.importBatchDao().getById(report.batchId)?.status)
    }

    @Test
    fun personalCategoryTemplate_has24PrimariesAnd75SubsAllMappedTo595Icons() = runTest {
        val template = PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate
        val expPrimaries = template.filter { it.type == TransactionType.EXPENSE }
        val incPrimaries = template.filter { it.type == TransactionType.INCOME }
        assertEquals(14, expPrimaries.size)
        assertEquals(10, incPrimaries.size)
        assertEquals(24, template.size)
        assertEquals(71, expPrimaries.sumOf { it.subCategories.size })
        assertEquals(4, incPrimaries.sumOf { it.subCategories.size })
        assertEquals(75, template.sumOf { it.subCategories.size })

        // 校验模板全部 99 个图标均存在于 595 枚正式图库中
        CategoryIconCatalog.clearCacheForTesting()
        val selectableIconKeys = CategoryIconCatalog.allIcons(context).map { it.iconKey }.toSet()
        assertEquals(595, selectableIconKeys.size)
        for (p in template) {
            assertTrue("Missing primary iconKey=${p.iconKey} for ${p.name}", p.iconKey in selectableIconKeys)
            for (s in p.subCategories) {
                assertTrue("Missing sub iconKey=${s.iconKey} for ${p.name}/${s.name}", s.iconKey in selectableIconKeys)
            }
        }

        // 1. 验证个人模板不影响既有默认分类，可幂等复用导入
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val beforeCount = database.categoryDao().getAllActiveOnce().size
        assertTrue(beforeCount > 0)
        val firstApply = ledgerRepository.applyPersonalCategoryTemplate()
        assertEquals(24, firstApply.totalTemplatePrimaries)
        assertEquals(75, firstApply.totalTemplateSubs)
        assertTrue(firstApply.reusedPrimaries > 0 && firstApply.reusedSubs > 0)
        val afterFirstCount = database.categoryDao().getAllActiveOnce().size

        val secondApply = ledgerRepository.applyPersonalCategoryTemplate()
        assertEquals(0, secondApply.createdPrimaries)
        assertEquals(0, secondApply.createdSubs)
        assertEquals(24, secondApply.reusedPrimaries)
        assertEquals(75, secondApply.reusedSubs)
        assertEquals(afterFirstCount, database.categoryDao().getAllActiveOnce().size)

    }

    @Test
    fun spreadsheetReader_ignoresPhoneticRubyAndParsesXmlBom_andSerialDateRoundsToNearestSecond() = runTest {
        // 1. 验证 XML UTF-8 BOM + <rPh><t> 拼音注音被忽略
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun writeEntryWithBom(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                zos.write(xml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
            writeEntryWithBom(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.worksheet+xml"/><Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-package.spreadsheetml.sharedStrings+xml"/></Types>"""
            )
            writeEntryWithBom(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
            )
            writeEntryWithBom(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>"""
            )
            writeEntryWithBom(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/></Relationships>"""
            )
            writeEntryWithBom(
                "xl/sharedStrings.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="5" uniqueCount="5"><si><t>日期</t></si><si><t>类型</t></si><si><t>金额</t></si><si><t>分类</t></si><si><t>东京</t><rPh sb="0" eb="2"><t>トウキョウ</t></rPh></si></sst>"""
            )
            writeEntryWithBom(
                "xl/worksheets/sheet1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c></row><row r="2"><c r="A2"><v>46000.5</v></c><c r="B2" t="str"><v>支出</v></c><c r="C2"><v>-15.50</v></c><c r="D2" t="s"><v>4</v></c></row></sheetData></worksheet>"""
            )
        }
        val sheet = SpreadsheetReader.read(baos.toByteArray(), "bom_rph.xlsx")
        assertEquals(1, sheet.rows.size)
        assertEquals("东京", sheet.rows.single().cells[3])

        // 2. 验证 Excel 序列日期小数部分毫秒四舍五入无 1ms 截断偏差
        val serialEpoch = StatementImportEngine.parseEpochMs("46000.828032407406", ZoneOffset.UTC)
        assertNotNull(serialEpoch)
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(serialEpoch!!), ZoneOffset.UTC)
        assertEquals(19, dt.hour)
        assertEquals(52, dt.minute)
        assertEquals(22, dt.second)

        // 3. 验证重复撤销同一批次保持幂等，不覆盖原有 notes
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val csv = """
            日期,类型,金额,分类,备注
            2026-12-01 10:00:00,支出,-12.00,餐饮,幂等测试
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val analysis = importRepository.analyzeBytes(csv, "idempotent.csv", zoneId = ZoneOffset.UTC)
        val report = importRepository.commitImport(ImportExecutionPlan(analysis, analysis.categoryMappings.associate { it.key to it.recommendedDecision }, emptyMap()))
        val tx = database.transactionDao().getAllActiveForDedup().single()
        ledgerRepository.updateTransaction(tx.id, tx.type, tx.amountMinor, tx.primaryCategoryId, tx.subCategoryId, "用户已修改", tx.occurredAtEpochMs)
        val firstRb = importRepository.rollbackImportBatch(report.batchId, includeEdited = false)
        assertEquals(1, firstRb.preservedEditedCount)
        val secondRb = importRepository.rollbackImportBatch(report.batchId, includeEdited = false)
        assertEquals(0, secondRb.rolledBackCount)
        assertEquals(0, secondRb.preservedEditedCount)
        val batchAfter = database.importBatchDao().getById(report.batchId)!!
        assertEquals(ImportBatchStatus.ROLLED_BACK, batchAfter.status)
        assertTrue(batchAfter.notes!!.contains("保留 1 笔"))
    }

    @Test
    fun walletXlsxDeduplicatesThroughCommitAndBankReimport() = runTest {
        ledgerRepository.ensureDefaultCategoriesSeeded()
        val cells = listOf("合成微信支付流水", "交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "当前状态", "交易单号",
            "2026-12-16 12:02:01", "商户消费", "京东", "蓝牙耳机", "支出", "39.50", "支付成功", "TEST-00001")
        val row = (9..16).toList()
        val bytes = buildSyntheticXlsx(cells, listOf(listOf(0), (1..8).toList(), row, row))
        val analysis = importRepository.analyzeBytes(bytes, "wechat.xlsx", zoneId = ZoneOffset.UTC)
        val plan = ImportExecutionPlan(analysis, analysis.categoryMappings.associate { it.key to it.recommendedDecision }, emptyMap())
        assertEquals(1, importRepository.commitImport(plan).importedCount)
        val tx = database.transactionDao().getAllActiveForDedup().single()
        assertEquals(3950L, tx.amountMinor)
        assertEquals("蓝牙耳机 · 京东", tx.note)
        assertEquals("数码", database.categoryDao().getAllActiveOnce().first { it.id == tx.subCategoryId }.name)
        assertTrue(runCatching { importRepository.commitImport(plan) }.isFailure)
        val bank = "交易日期,交易时间,交易金额,对方户名,摘要\n2026-12-16,12:02:53,-39.50,微信支付,网上支付"
        val next = importRepository.analyzeBytes(bank.toByteArray(charset("GB18030")), "bank.csv", zoneId = ZoneOffset.UTC)
        assertEquals(DuplicateAction.SKIP, next.candidates.single().defaultAction)
    }

    private fun buildSyntheticXlsx(
        sharedStrings: List<String>,
        rowsOfStringIndices: List<List<Int>>
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
                </Types>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/workbook.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets>
                </workbook>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
                </Relationships>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            val sstBody = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">""")
                sharedStrings.forEach { raw ->
                    val escaped = raw
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                    append("<si><t>$escaped</t></si>")
                }
                append("</sst>")
            }
            zos.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zos.write(sstBody.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            val sheetBody = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                rowsOfStringIndices.forEachIndexed { rIdx, cols ->
                    val rowNum = rIdx + 1
                    append("""<row r="$rowNum">""")
                    cols.forEachIndexed { cIdx, sIdx ->
                        val colLetter = ('A' + cIdx)
                        append("""<c r="$colLetter$rowNum" t="s"><v>$sIdx</v></c>""")
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(sheetBody.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
