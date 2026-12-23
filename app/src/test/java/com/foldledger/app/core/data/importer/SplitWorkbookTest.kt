package com.foldledger.app.core.data.importer

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.entity.TransferKind
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SplitWorkbookTest {
    private fun workbook(vararg tabs: Pair<String, List<String>>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun entry(path: String, text: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            val sheets = StringBuilder()
            val rels = StringBuilder()
            tabs.forEachIndexed { index, (name, rows) ->
                val path = "worksheets/sheet${tabs.size - index}.xml"
                sheets.append("<sheet name='$name' r:id='r$index'/>")
                rels.append("<Relationship Id='r$index' Target='$path'/>")
                val data = rows.mapIndexed { n, line ->
                    val cells = line.split('|').joinToString("") { "<c t='inlineStr'><is><t>$it</t></is></c>" }
                    "<row r='${n+1}'>$cells</row>"
                }.joinToString("")
                entry("xl/$path", "<worksheet><sheetData>$data</sheetData></worksheet>")
            }
            entry("xl/workbook.xml", "<workbook xmlns:r='urn:rel'><sheets>$sheets</sheets></workbook>")
            entry("xl/_rels/workbook.xml.rels", "<Relationships>$rels</Relationships>")
        }
        return bytes.toByteArray()
    }

    private fun analyze(bytes: ByteArray, mapping: ImportColumnMapping? = null) =
        StatementImportEngine.parseAndAnalyze(bytes, "sample", emptyList(), emptyList(), emptySet(), mapping)

    @Test fun absoluteAmountsInReorderedXiaoxingSheets() {
        val books = workbook(
            "总览" to listOf("说明"),
            "收入" to listOf("账本|收入日期|收入大类|收入小类|收入金额|币种|收入账户", "测试|2026-01-03|工作|工资|55|人民币|卡"),
            "转账" to listOf("账本|转账日期|转账类别|金额|币种|转出账户|转入账户",
                "测试|2026-01-03|信用还款|13|人民币|卡|信用卡", "测试|2026-01-03|转账|11|人民币|卡|钱包"),
            "支出" to listOf("账本|支出日期|支出大类|支出小类|支出金额|支出账户|币种", "测试|45292.5|餐饮|午饭|22.56|卡|人民币"),
            "应收款" to listOf("账本|收入日期|收入金额", "测试|2026-01-03|99"))
        val result = analyze(books)
        assertEquals("小星记账", result.sourceApp)
        assertEquals(2256L, result.totalExpenseMinor)
        assertEquals(5500L, result.totalIncomeMinor)
        assertEquals(1, result.issues.size)
        assertEquals(listOf(TransferKind.CREDIT_REPAYMENT, TransferKind.TRANSFER), result.internalFlows.map { it.kind })
        assertEquals(5, result.totalDataRows)
    }

    @Test fun genericNamedTabsSkipDebtsAndConflicts() {
        val result = analyze(workbook(
            "收入" to listOf("日期|金额", "2026-01-01|120"),
            "支出" to listOf("日期|金额|收支", "2026-01-01|30|支出", "2026-01-01|12|收入"),
            "借贷" to listOf("日期|金额", "2026-01-01|88")))
        assertEquals(12000L, result.totalIncomeMinor)
        assertEquals(3000L, result.totalExpenseMinor)
        assertEquals(2, result.issues.size)
    }

    @Test fun unsignedAmountsRequireAnExplicitDirection() {
        val csv = "日期,分类,金额,收支统计设置\n2026-01-01,午饭,28.80,计入".toByteArray()
        val unknown = analyze(csv)
        assertEquals(0, unknown.incomeCount)
        assertTrue(unknown.issues.isNotEmpty())
        assertEquals(2880L, analyze(csv, unknown.columnMapping.copy(direction = ImportDirection.EXPENSE)).totalExpenseMinor)
        assertEquals(2880L, analyze(csv, unknown.columnMapping.copy(direction = ImportDirection.INCOME)).totalIncomeMinor)
        assertEquals(2880L, analyze("支出日期,支出大类,支出金额\n2026-01-01,餐饮,28.8".toByteArray()).totalExpenseMinor)
    }
}
