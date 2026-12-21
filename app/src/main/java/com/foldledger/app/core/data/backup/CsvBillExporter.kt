package com.foldledger.app.core.data.backup

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 通用账单 CSV 导出器：
 * - 前置 UTF-8 BOM (`EF BB BF`)，兼容中文 Windows Excel 直接双击打开不乱码；
 * - 对可能被 Excel 误识别为公式的文本（以 `=`, `+`, `-`, `@`, `\t`, `\r` 开头）前置 `'`，防止 CSV 公式注入；
 * - 完整导出日期、时间、收支类型、金额（元）、一级分类、二级分类、备注、商户及计入标记。
 */
object CsvBillExporter {

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun exportToCsvBytes(
        transactions: List<TransactionEntity>,
        categoryById: Map<Long, CategoryEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("日期,时间,收支,金额(元),一级分类,二级分类,备注,商户,计入收支,计入预算\r\n")

        val activeSorted = transactions
            .filter { !it.isDeleted }
            .sortedWith(compareByDescending<TransactionEntity> { it.occurredAtEpochMs }.thenByDescending { it.id })

        for (tx in activeSorted) {
            val zdt = Instant.ofEpochMilli(tx.occurredAtEpochMs).atZone(zoneId)
            val dateStr = dateFormatter.format(zdt)
            val timeStr = timeFormatter.format(zdt)
            val typeStr = if (tx.type == TransactionType.EXPENSE) "支出" else "收入"
            val amountStr = MoneyFormatter.formatExchange(tx.amountMinor)
            val primaryName = categoryById[tx.primaryCategoryId]?.name ?: "其他"
            val subName = tx.subCategoryId?.let { categoryById[it]?.name }.orEmpty()
            val includeTotalsStr = if (tx.includeInTotals) "是" else "否"
            val includeBudgetStr = if (tx.includeInBudget) "是" else "否"

            val row = listOf(
                escapeCsvCell(dateStr, protectFormula = false),
                escapeCsvCell(timeStr, protectFormula = false),
                escapeCsvCell(typeStr, protectFormula = false),
                escapeCsvCell(amountStr, protectFormula = false),
                escapeCsvCell(primaryName, protectFormula = true),
                escapeCsvCell(subName, protectFormula = true),
                escapeCsvCell(tx.note, protectFormula = true),
                escapeCsvCell(tx.merchant.orEmpty(), protectFormula = true),
                escapeCsvCell(includeTotalsStr, protectFormula = false),
                escapeCsvCell(includeBudgetStr, protectFormula = false)
            ).joinToString(",")
            sb.append(row).append("\r\n")
        }

        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val body = sb.toString().toByteArray(StandardCharsets.UTF_8)
        return bom + body
    }

    internal fun sanitizeFormulaCell(raw: String): String {
        if (raw.isEmpty()) return ""
        val first = raw.trimStart().firstOrNull() ?: return raw
        return if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            "'$raw"
        } else {
            raw
        }
    }

    private fun escapeCsvCell(raw: String, protectFormula: Boolean): String {
        val safe = if (protectFormula) sanitizeFormulaCell(raw) else raw
        val needsQuotes = safe.indexOfAny(charArrayOf(',', '"', '\n', '\r')) >= 0
        if (!needsQuotes) return safe
        val escaped = safe.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
