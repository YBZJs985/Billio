package com.foldledger.app.core.data.importer

import org.junit.Assert.*
import org.junit.Test

class XiaoxingTest {
    private fun row(vararg text: String) = text.withIndex().associate { it.index to it.value }
    private val spending = row("账本", "支出大类", "支出小类", "支出金额", "支出日期", "币种", "支出账户", "报销", "退款", "收支统计设置")
    private val lunch = row("日常", "餐饮", "午餐", "15.4", "2026-01-01 10:20:30", "人民币", "钱包", "非报销")
    private fun sheet(vararg items: Map<Int, String>) = Xiaoxing.normalize(mapOf(
        "支出" to listOf(spending, *items),
        "收入" to listOf(row("账本", "收入日期", "收入大类", "收入小类", "币种", "收入账户", "收入金额"),
            row("日常", "2026-01-02 10:00:00", "职业", "工资", "人民币", "工资卡", "200")),
        "转账" to listOf(row("账本", "转账日期", "转账类别", "金额", "币种", "转出账户", "转入账户"),
            row("日常", "2026-01-03 10:00:00", "信用还款", "20.0", "人民币", "工资卡", "信用卡")),
        "应付款" to listOf(spending, lunch)
    ))

    @Test fun mapsByColumnNameAndKeepsRepaymentsSeparate() {
        val rows = sheet(lunch, lunch).rows
        assertEquals(listOf("支出", "支出", "收入", "还款", "应付款"), rows.map { it.cells[5] })
        assertEquals("工资卡", rows[2].cells[8])
        assertEquals("信用卡", rows[3].cells[9])
        assertTrue(rows[4].cells[14].isNotBlank())
        assertEquals(5, rows.map { it.cells.first() }.distinct().size)
        assertEquals(rows[2].cells.first(), sheet().rows.first().cells.first())
    }

    @Test fun marksSpecialRowsForReviewAndHandlesExplicitExclusions() {
        val rows = sheet(lunch + (8 to "3"), lunch + (9 to "不计入收支")).rows
        assertTrue(rows[0].cells[14].isNotBlank())
        assertEquals("否", rows[1].cells[15])
    }

    @Test fun textAndNumericDatesResolveToTheSameLocalTime() {
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val expected = StatementImportEngine.parseEpochMs("2024-01-01 12:00:00", zone)
        assertNotNull(expected)
        assertEquals(expected, StatementImportEngine.parseEpochMs("45292.5", zone))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTruncatedBinaryWorkbook() {
        SpreadsheetReader.read(byteArrayOf(-48, -49, 17, -32, -95, -79, 26, -31), "bad.xls")
    }
}
