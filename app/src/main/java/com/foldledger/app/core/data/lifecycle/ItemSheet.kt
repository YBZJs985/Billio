package com.foldledger.app.core.data.lifecycle

import com.foldledger.app.core.data.importer.ImportFileFormat
import com.foldledger.app.core.data.importer.SpreadsheetReader
import kotlinx.serialization.json.*
import java.time.LocalDate

/** Only inventory sheets with explicit name, acquisition date and original price can be imported. */
internal object ItemSheet {
    private val aliases = mapOf(
        "name" to listOf("物品名称", "物品名", "资产名称", "资产名", "名称", "name", "assetname"),
        "buy_date" to listOf("购入日期", "购买日期", "购入时间", "购买时间", "取得日期", "入手日期", "buydate", "purchasedate"),
        "price" to listOf("购入价", "购入价格", "购入金额", "购买价格", "购买金额", "购买价", "入手价", "价格", "原价", "price", "buyprice", "purchaseprice"),
        "category" to listOf("分类", "物品分类", "资产分类", "类别", "category"),
        "currency" to listOf("币种", "货币", "currency", "currencycode"),
        "status" to listOf("状态", "物品状态", "资产状态", "status"),
        "sell_date" to listOf("出售日期", "售出日期", "出售时间", "售出时间", "selldate", "solddate"),
        "sell_price" to listOf("售价", "出售价格", "出售金额", "售出价格", "卖出价", "sellprice", "soldprice"),
        "retirement_date" to listOf("报废日期", "退役日期", "retirementdate"),
        "end_date" to listOf("结束日期", "enddate")
    )
    private val numbers = Regex("[0-9]{1,3}(,[0-9]{3})+([.][0-9]+)?")
    private val date = Regex("""(\d{4})[-/年.](\d{1,2})[-/月.](\d{1,2})日?([ T].*)?""")
    private val serial = Regex("""[0-9]{1,5}([.]\d+)?""")

    private fun normalizeDate(raw: String, excel: Boolean): String {
        val parts = date.matchEntire(raw)?.groupValues
        if (parts != null) return parts[1] + "-" + parts[2].padStart(2, '0') + "-" + parts[3].padStart(2, '0')
        if (excel && serial.matches(raw)) {
            val days = raw.substringBefore('.').toLong()
            if (days >= 61) return LocalDate.of(1899, 12, 30).plusDays(days).toString()
        }
        return "invalid"
    }

    private fun field(header: String): String {
        val base = header.trim().lowercase().replace("_", "").replace(" ", "")
        return base.removeSuffix("（元）").removeSuffix("(元)")
    }

    fun preview(bytes: ByteArray): ItemPreview {
        val sheet = SpreadsheetReader.read(bytes, "inventory")
        val keys = sheet.headers.map(::field)
        val columns = aliases.mapValues { (_, names) ->
            val matches = keys.indices.filter { keys[it] in names }
            require(matches.size <= 1) { "表格有重复的物品字段，请只保留一列" }
            matches.singleOrNull()
        }
        require(listOf("name", "buy_date", "price").all { columns[it] != null }) {
            "物品清单首行需包含物品名称、购入日期和购入价（元）"
        }
        require(sheet.rows.size in 1..2000) { "支持一次预览 1 至 2000 件物品" }
        val records = buildJsonArray {
            for (row in sheet.rows) addJsonObject {
                columns.forEach { (key, column) ->
                    if (column == null) return@forEach
                    val raw = row.cells.getOrNull(column)?.trim().orEmpty()
                    if (raw.isBlank()) return@forEach
                    val value = when (key) {
                        "buy_date", "sell_date", "retirement_date", "end_date" ->
                            normalizeDate(raw, sheet.format == ImportFileFormat.XLSX)
                        "price", "sell_price" -> raw.removePrefix("¥").removePrefix("￥").trim().let {
                            if (numbers.matches(it)) it.replace(",", "") else it
                        }
                        "status" -> when (raw) {
                            "在用", "持有", "正常" -> "active"
                            "已售出", "已卖出", "已售" -> "sold"
                            "已退役" -> "retired"
                            else -> raw
                        }
                        else -> raw
                    }
                    put(key, value)
                }
            }
        }
        return YoushuArchive.parse(records.toString())
    }
}
