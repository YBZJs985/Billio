package com.foldledger.app.core.data.importer

internal object Xiaoxing {
    const val SOURCE = "小星记账"
    private val headers = listOf("id", "时间", "账本", "分类", "二级分类", "类型", "金额", "币种",
        "账户1", "账户2", "备注", "商家", "标签", "角色", "关联账单", "计入收支", "计入预算", "图片")
    val mapping = DetectedImportMapping(SOURCE, ImportColumnMapping(dateCol = 1, ledgerBookCol = 2,
        primaryCategoryCol = 3, subCategoryCol = 4, typeCol = 5, amountCol = 6, externalRefCol = 0,
        noteCol = 10, merchantCol = 11, includeInTotalsCol = 15, includeInBudgetCol = 16, imageCols = listOf(17)))

    fun read(bytes: ByteArray): RawTabularSheet {
        val sheets = try {
            LegacyWorkbook.sheets(bytes)
        } catch (e: Exception) {
            throw IllegalArgumentException("无法读取 XLS，请选择未加密的小星记账原始导出文件", e)
        }
        return normalize(sheets)
    }

    fun recognizes(sheets: Map<String, List<Map<Int, String>>>): Boolean =
        listOf("支出", "收入").any { name ->
            sheets[name].orEmpty().take(12).any { row ->
                val names = row.values.map { it.trim() }
                name + "日期" in names && name + "金额" in names && name + "大类" in names
            }
        }

    fun normalize(sheets: Map<String, List<Map<Int, String>>>): RawTabularSheet {
        require(recognizes(sheets)) { "当前 XLS 仅支持小星记账原始导出文件" }
        val result = mutableListOf<RawTabularRow>()
        val seen = mutableMapOf<String, Int>()
        for ((name, data) in sheets) {
            if (data.isEmpty()) continue
            val headerAt = data.take(12).indexOfFirst { row -> row.values.any { it.trim() == name + "日期" } }.coerceAtLeast(0)
            val columns = data[headerAt].entries.associate { it.value.trim() to it.key }
            val transfer = name == "转账"
            val supported = transfer || name == "支出" || name == "收入"
            val required = if (transfer) listOf("转账类别", "金额", "转出账户", "转入账户")
                else listOf(name + "大类", name + "小类", name + "金额", name + "账户")
            require(!supported || columns.keys.containsAll(required + listOf("账本", name + "日期", "币种"))) {
                "小星记账「$name」表缺少必要列，请使用原始导出文件"
            }
            val image = columns.keys.firstOrNull { it.startsWith("图片名") }.orEmpty()
            for (row in data.drop(headerAt + 1)) {
                if (row.values.all(String::isBlank)) continue
                fun get(key: String) = row[columns[key]].orEmpty().trim()
                fun flag(key: String) = when (get(key)) {
                    "", "计入", "是", "计入收支", "计入预算" -> "是"
                    "不计入", "否", "不计入收支", "不计入预算" -> "否"
                    else -> "未知"
                }
                val totals = flag("收支统计设置")
                val budget = flag("预算统计设置")
                val special = listOf("优惠", "退款", "手续费").any {
                    get(it).isNotBlank() && StatementImportEngine.parseYuanSignedToMinor(get(it)) != 0L
                } || get("报销") !in setOf("", "非报销", "否") || get("关联标记").isNotEmpty() ||
                    totals == "未知" || budget == "未知"
                val type = if (!transfer) name else when (get("转账类别")) {
                    "信用还款", "还款" -> "还款"
                    "转账", "账户转账", "普通转账", "内部转账" -> "转账"
                    else -> "未识别的转账"
                }
                val amount = get(if (transfer) "金额" else name + "金额")
                val date = get(name + "日期")
                val canonicalDate = StatementImportEngine.parseEpochMs(date, java.time.ZoneOffset.UTC)?.toString() ?: date
                val from = get(if (transfer) "转出账户" else name + "账户")
                val to = if (transfer) get("转入账户") else ""
                // No transaction ID is exported. Use stable source fields and an occurrence number
                // so identical legitimate rows survive, including overlapping re-exports.
                val key = listOf(name, canonicalDate, amount.toBigDecimalOrNull()?.stripTrailingZeros()?.toString().orEmpty(),
                    get("账本"), from, to, get("备注"), get("商家"), get(name + "大类"), get(name + "小类"))
                    .joinToString("") { it.length.toString() + ":" + it }
                val hash = StatementImportEngine.sha256Hex(key.toByteArray())
                val order = seen.getOrDefault(hash, 0) + 1
                seen[hash] = order
                val cells = listOf("xx-$hash-$order", date, get("账本"), get(name + "大类"), get(name + "小类"),
                    type, amount, get("币种"), from, to, get("备注"), get("商家"), get("标签"), get("角色"),
                    when {
                        !supported -> "暂不支持「$name」表，未计入收支"
                        get("收支方向").let { it.isNotBlank() && it != type } -> "收支方向与工作表冲突"
                        special -> "含优惠、退款、关联或特殊统计设置，请单独核对"
                        else -> ""
                    }, totals, budget, get(image))
                result += RawTabularRow(result.size + 2, cells)
            }
        }
        return RawTabularSheet(ImportFileFormat.XLS, "BIFF8", SOURCE, headers, result, isXiaoxing = true)
    }
}
