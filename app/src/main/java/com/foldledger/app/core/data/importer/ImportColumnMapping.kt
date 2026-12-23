package com.foldledger.app.core.data.importer

import java.util.Locale

enum class ImportDirection(val label: String) {
    EXPENSE("全部支出"), INCOME("全部收入"), SIGNED("按正负号")
}

data class ImportColumnMapping(
    val dateCol: Int? = null,
    val timeCol: Int? = null,
    val typeCol: Int? = null,
    val amountCol: Int? = null,
    val primaryCategoryCol: Int? = null,
    val subCategoryCol: Int? = null,
    val noteCol: Int? = null,
    val merchantCol: Int? = null,
    val externalRefCol: Int? = null,
    val ledgerBookCol: Int? = null,
    val includeInTotalsCol: Int? = null,
    val includeInBudgetCol: Int? = null,
    val splitDetailCol: Int? = null,
    val imageCols: List<Int> = emptyList(),
    val refundOriginalRefCol: Int? = null,
    val signedBankAmount: Boolean = false,
    val direction: ImportDirection? = null
) {
    val isReadyForImport: Boolean
        get() = dateCol != null && amountCol != null && (typeCol != null || direction != null || primaryCategoryCol != null || signedBankAmount)
}

data class DetectedImportMapping(
    val sourceApp: String,
    val mapping: ImportColumnMapping
)

object ImportColumnMapper {

    fun detectProfileAndMapping(headers: List<String>): DetectedImportMapping {
        val normalized = headers.map { it.trim().lowercase(Locale.ROOT).replace("（", "(").replace("）", ")").replace("／", "/").replace(" ", "") }
        if (QianjiProfile.matches(normalized)) {
            fun index(name: String) = normalized.indexOf(name).takeIf { it >= 0 }
            return DetectedImportMapping(QianjiProfile.SOURCE, ImportColumnMapping(
                dateCol = index("时间"), typeCol = index("类型"), amountCol = index("金额"),
                primaryCategoryCol = index("分类"), subCategoryCol = index("二级分类"),
                externalRefCol = index("id"), ledgerBookCol = index("账本"), noteCol = index("备注"),
                imageCols = listOfNotNull(index("账单图片"))
            ))
        }
        val isXiaohei = normalized.containsAll(
            listOf("账本", "日期", "分类", "类型", "金额", "计入收支", "计入预算", "备注")
        )
        if (isXiaohei) {
            val imageCols = normalized.mapIndexedNotNull { idx, h ->
                if (h.startsWith("图片")) idx else null
            }
            return DetectedImportMapping(
                sourceApp = "小黑记账",
                mapping = ImportColumnMapping(
                    dateCol = normalized.indexOf("日期"),
                    typeCol = normalized.indexOf("类型"),
                    amountCol = normalized.indexOf("金额"),
                    primaryCategoryCol = normalized.indexOf("分类"),
                    noteCol = normalized.indexOf("备注"),
                    ledgerBookCol = normalized.indexOf("账本"),
                    includeInTotalsCol = normalized.indexOf("计入收支"),
                    includeInBudgetCol = normalized.indexOf("计入预算"),
                    splitDetailCol = normalized.indexOf("分摊明细").takeIf { it >= 0 },
                    imageCols = imageCols
                )
            )
        }

        // FoldLedger exports the local calendar date and clock time as separate columns.
        val ownExport = normalized.containsAll(listOf("日期", "时间", "收支", "金额(元)", "一级分类", "计入预算"))
        val wallet = when {
            "交易对方" in normalized && "商品" in normalized -> "微信支付"
            "交易对方" in normalized && "商品说明" in normalized -> "支付宝"
            else -> null
        }
        val bank = !ownExport && normalized.any { it in setOf("交易日期","记账日期","入账日期","交易时间","日期") } &&
            normalized.any { it in setOf("交易金额","交易金额(元)","交易金额(人民币)","交易金额(人民币元)",
                "发生额","发生金额","发生额(元)","借贷标志","借贷方向","对方户名","对方账户名称","交易流水号",
                "交易对手名称","收付标志") || it.substringBefore("(") in setOf("借方发生额","借方金额","支出金额") }
        val source = wallet ?: if (bank) "银行流水" else "通用表格"
        fun column(headers: List<String>, candidates: List<String>): Int? =
            if (source !in paymentSources) findFirstIndex(headers,candidates)
            else candidates.firstNotNullOfOrNull { name -> headers.indexOf(name).takeIf { it>=0 } }
        val dateCol = if (ownExport) normalized.indexOf("日期") else column(
            normalized,
            listOf("日期时间", "交易日期", "记账日期", "入账日期", "交易时间", "记账时间", "时间", "日期", "datetime", "date", "occurred_at")
        )
        val timeCol = if (dateCol != null && normalized[dateCol].endsWith("日期")) {
            column(normalized, listOf("交易时间", "时间", "时刻", "time"))
        } else {
            null
        }
        val fixed = when {
            source != "通用表格" -> null
            "支出金额" in normalized && "收入金额" !in normalized -> ImportDirection.EXPENSE
            "收入金额" in normalized && "支出金额" !in normalized -> ImportDirection.INCOME
            else -> null
        }
        val typeCol = column(
            normalized.map { if (it.contains("统计") || it.contains("计入")) "" else it },
            listOf("收/支", "收支方向", "收支", "收支类型", "借贷标志", "收付标志", "资金方向", "借贷方向", "收付方向", "类型", "direction", "type", "交易类型")
        )
        val amountCol = column(
            normalized,
            listOf("金额(元)", "金额", "交易金额", "交易金额(元)", "交易金额(人民币)", "发生额", "发生金额", "发生额(元)", "交易金额(人民币元)", "amount", "money")
        )
        val primaryCol = column(
            normalized,
            listOf("一级分类", "支出大类", "收入大类", "主分类", "分类", "交易分类", "类别", "category", "primary_category")
        )
        val subCol = column(
            normalized,
            listOf("二级分类", "支出小类", "收入小类", "子分类", "子类", "细分", "subcategory", "sub_category")
        )
        val noteCol = column(
            normalized,
            listOf("备注", "说明", "描述", "商品说明", "摘要", "note", "remark", "memo")
        )
        val merchantCol = column(
            normalized,
            listOf("交易对方", "对方户名", "对方账户名称", "对方名称", "交易对手", "交易对手名称", "对方账号名称", "商户名称", "商户", "商家", "merchant", "payee")
        )
        val refCol = column(
            normalized,
            listOf("交易单号", "交易订单号", "交易流水号", "交易号", "订单号", "流水号", "账单id", "记录id", "external_ref", "transaction_id", "id")
        )
        val refundOriginalRefCol = normalized.indexOfFirst {
            it in setOf("原交易单号", "原订单号", "原交易流水号", "refund_of_ref", "original_transaction_id")
        }.takeIf { it >= 0 }
        val ledgerCol = findFirstIndex(normalized, listOf("账本", "账户", "ledger", "book"))
        val totalsCol = findFirstIndex(normalized, listOf("计入收支", "计入统计"))
        val budgetCol = findFirstIndex(normalized, listOf("计入预算"))
        val splitCol = findFirstIndex(normalized, listOf("分摊明细"))
        val imageCols = normalized.mapIndexedNotNull { idx, h ->
            if (h.startsWith("图片") || h.startsWith("image")) idx else null
        }

        return DetectedImportMapping(
            sourceApp = source,
            mapping = ImportColumnMapping(
                dateCol = dateCol,
                timeCol = timeCol?.takeIf { it != dateCol },
                typeCol = typeCol,
                direction = fixed.takeIf { typeCol == null },
                signedBankAmount = source == "银行流水" && amountCol != null && normalized[amountCol].let { it.startsWith("交易金额") || it.startsWith("发生额") || it=="发生金额" },
                amountCol = amountCol,
                primaryCategoryCol = primaryCol,
                subCategoryCol = subCol?.takeIf { it != primaryCol },
                noteCol = noteCol,
                merchantCol = merchantCol,
                externalRefCol = refCol?.takeIf { it != refundOriginalRefCol },
                refundOriginalRefCol = refundOriginalRefCol,
                ledgerBookCol = ledgerCol,
                includeInTotalsCol = totalsCol,
                includeInBudgetCol = budgetCol,
                splitDetailCol = splitCol,
                imageCols = imageCols
            )
        )
    }

    private fun findFirstIndex(headers: List<String>, candidates: List<String>): Int? {
        for (candidate in candidates) {
            val exact = headers.indexOfFirst { it == candidate }
            if (exact >= 0) return exact
        }
        for (candidate in candidates) {
            val partial = headers.indexOfFirst { it.contains(candidate) }
            if (partial >= 0) return partial
        }
        return null
    }
}
