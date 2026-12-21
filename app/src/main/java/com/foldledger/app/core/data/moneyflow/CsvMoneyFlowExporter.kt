package com.foldledger.app.core.data.moneyflow

import com.foldledger.app.core.data.backup.CsvBillExporter
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.model.MoneyFormatter
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 款项往来明细 CSV 导出器：
 * - UTF-8 BOM 编码，兼容 Excel 直接打开不乱码；
 * - 复用防 CSV 公式注入转义逻辑；
 * - 独立导出往来方向、对象、项目、款项名称、总额、已归还/已收、免除/核销、剩余未结、状态、发生时间、约定日期与备注。
 */
object CsvMoneyFlowExporter {
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun exportToCsvBytes(
        snapshot: MoneyFlowOverviewSnapshot,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("往来对象,方向,类型,项目名称,款项名称,约定总额(元),已归还或已收(元),已免除或核销(元),剩余未结(元),状态,发生时间,约定日期,自动计入收入,备注\r\n")
        val sorted = snapshot.allItems.sortedWith(
            compareByDescending<MoneyFlowItemSummary> { it.item.occurredAtEpochMs }.thenByDescending { it.item.id }
        )
        for (row in sorted) {
            val item = row.item
            val occurredStr = dateTimeFormatter.format(Instant.ofEpochMilli(item.occurredAtEpochMs).atZone(zoneId))
            val dueStr = item.dueDay?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty()
            val autoIncomeStr = if (item.kindType == MoneyFlowItemKind.RECEIVABLE) {
                if (item.autoRecordIncome) "是" else "否"
            } else {
                "否"
            }
            val cols = listOf(
                escape(row.contactName, true),
                escape(item.kindType.directionStateLabel, false),
                escape(item.subType.label, false),
                escape(row.projectName.orEmpty(), true),
                escape(item.title, true),
                escape(MoneyFormatter.formatExchange(item.principalMinor), false),
                escape(MoneyFormatter.formatExchange(row.paidMinor), false),
                escape(MoneyFormatter.formatExchange(row.waivedMinor), false),
                escape(MoneyFormatter.formatExchange(row.remainingMinor), false),
                escape(row.status.displayLabel(item.kindType), false),
                escape(occurredStr, false),
                escape(dueStr, false),
                escape(autoIncomeStr, false),
                escape(item.note, true)
            )
            sb.append(cols.joinToString(",")).append("\r\n")
        }
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        return bom + sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun escape(raw: String, protectFormula: Boolean): String {
        val safe = if (protectFormula) CsvBillExporter.sanitizeFormulaCell(raw) else raw
        val needsQuotes = safe.indexOfAny(charArrayOf(',', '"', '\n', '\r')) >= 0
        if (!needsQuotes) return safe
        return "\"${safe.replace("\"", "\"\"")}\""
    }
}
