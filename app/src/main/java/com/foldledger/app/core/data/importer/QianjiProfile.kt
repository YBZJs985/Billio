package com.foldledger.app.core.data.importer

import com.foldledger.app.core.database.entity.TransferKind

internal val ledgerImportSources = setOf(QianjiProfile.SOURCE, Xiaoxing.SOURCE)
internal val automaticImportSources = paymentSources + ledgerImportSources

data class ImportedFlow(
    val ref: String,
    val kind: TransferKind,
    val from: String,
    val to: String,
    val amountMinor: Long,
    val feeMinor: Long,
    val occurredAt: Long,
    val note: String
)

/** QianJi uses a single local timestamp, positive amounts and explicit movement directions. */
internal class QianjiProfile(
    headers: List<String>,
    private val existingFlows: Set<String>,
    private val existingTransactions: Set<String>,
    private val source: String = SOURCE
) {
    companion object {
        const val SOURCE = "钱迹"
        private val fields = setOf("id", "时间", "账本", "分类", "二级分类", "类型", "金额", "币种", "账户1", "账户2")
        fun matches(names: List<String>) = names.containsAll(fields) &&
            names.any { it == "账单标记" || it == "记账者" || it == "关联账单" || it == "优惠券" }
    }

    val accounts = mutableMapOf<Int, String>()
    val books = mutableMapOf<Int, String>()
    val flows = mutableListOf<ImportedFlow>()
    val duplicateRows = hashSetOf<Int>()
    var skipped = 0
        private set
    private val seen = hashSetOf<String>()
    private val columns = headers.withIndex().associate { it.value.lowercase() to it.index }
    private val optional = listOf("账户1", "账户2", "优惠券", "手续费", "已报销", "账单标记", "标签", "关联账单", "记账者")
    private fun List<String>.cell(key: String) = getOrNull(columns[key] ?: -1).orEmpty().trim()

    fun metadata(cells: List<String>, target: MutableMap<String, String>) {
        if (source == Xiaoxing.SOURCE) {
            for (key in listOf("账户1", "标签", "角色")) cells.cell(key).takeIf(String::isNotEmpty)?.let { target["xiaoxing_$key"] = it }
            return
        }
        for (key in optional) cells.cell(key).takeIf(String::isNotEmpty)?.let { target["qianji_$key"] = it }
    }

    fun read(row: RawTabularRow, type: String, amount: Long, time: Long, mapping: ImportColumnMapping): ImportRowIssue? {
        val cells = row.cells
        val index = row.rowNumber
        fun issue(reason: String, kind: ImportIssueType = ImportIssueType.UNSUPPORTED_TYPE) =
            ImportRowIssue(index, kind, "", reason)
        val ref = cells.cell("id")
        if (ref in setOf("", "-", "/", "无")) return issue("缺少钱迹账单 ID", ImportIssueType.EMPTY_REQUIRED_FIELD)
        if (cells.cell("币种").uppercase() !in setOf("人民币", "CNY", "RMB")) return issue("仅支持人民币账单")
        if (amount <= 0) return issue("${source}金额须大于零", ImportIssueType.INVALID_AMOUNT)
        if (type !in setOf("支出", "收入", "转账", "还款")) return issue("暂不支持该${source}账单类型")
        val from = cells.cell("账户1")
        val to = cells.cell("账户2")
        val fee = StatementImportEngine.parseYuanSignedToMinor(cells.cell("手续费").ifEmpty { "0" })
        if (fee == null || fee < 0 || fee > Long.MAX_VALUE - amount) return issue("手续费异常", ImportIssueType.INVALID_AMOUNT)
        if (type == "转账" || type == "还款") {
            if (from.isEmpty() || to.isEmpty() || from == to) return issue("转出和转入账户缺失或相同")
            if (!seen.add(ref) || ref in existingFlows || ref in existingTransactions) {
                skipped++
            } else {
                val kind = if (type == "还款") TransferKind.CREDIT_REPAYMENT else TransferKind.TRANSFER
                flows += ImportedFlow(ref, kind, from, to, amount, fee, time, cells.cell("备注"))
            }
        } else {
            if (fee != 0L || cells.cell("已报销") !in setOf("", "0", "否", "0.00") ||
                cells.cell("关联账单").isNotEmpty() || cells.cell("账单标记").isNotEmpty()) {
                return issue("附带特殊结算或标记，需核对收支口径")
            }
            if (!seen.add(ref)) duplicateRows.add(index)
            if (from.isNotBlank()) accounts[index] = from
            cells.getOrNull(mapping.ledgerBookCol ?: -1)?.trim()?.takeIf(String::isNotBlank)?.let { books[index] = it }
        }
        return null
    }
}
