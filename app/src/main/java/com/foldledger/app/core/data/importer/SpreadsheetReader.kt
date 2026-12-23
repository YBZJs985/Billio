package com.foldledger.app.core.data.importer

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipInputStream

enum class ImportFileFormat {
    XLS,
    XLSX,
    CSV
}

data class RawTabularRow(
    val rowNumber: Int,
    val cells: List<String>
)

data class RawTabularSheet(
    val format: ImportFileFormat,
    val detectedEncoding: String,
    val sheetName: String,
    val headers: List<String>,
    val rows: List<RawTabularRow>,
    val isXiaoxing: Boolean = false,
    val splitLedger: Boolean = false
)

/**
 * 纯本地零第三方大依赖的电子表格读取器：
 * - XLSX：严格解析 OOXML ZIP 内 `xl/sharedStrings.xml`（含富文本 `<r><t>` 与空 `<si>` 槽位，绝不跳过导致索引错位），
 *   按 `r` 属性（如 `A1`/`R20`/`AA3`）精准对齐列号，区分 `t="s"` 共享字符串索引与纯数值/空值；
 * - CSV：自动识别 UTF-8 BOM、UTF-8 与 GB18030/GBK，按 RFC 4180 完整处理双引号、逗号、转义引号 `""` 与跨行换行备注。
 */
object SpreadsheetReader {

    private const val MAX_ZIP_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_ROWS = 200_000

    fun read(bytes: ByteArray, fileName: String): RawTabularSheet {
        require(bytes.isNotEmpty()) { "文件内容为空" }
        if (LegacyWorkbook.matches(bytes)) return Xiaoxing.read(bytes)
        val isZipMagic = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
        val isXlsxName = fileName.trim().lowercase(Locale.ROOT).endsWith(".xlsx")
        return if (isZipMagic || isXlsxName) {
            readXlsx(bytes)
        } else {
            readCsv(bytes)
        }
    }

    // Export metadata above the real header is not a transaction.
    private fun statementRows(rows: List<RawTabularRow>): List<RawTabularRow> {
        val first = rows.take(80).indexOfFirst { row ->
            val names = row.cells.map { it.trim() }
            QianjiProfile.matches(names.map { it.lowercase().replace(" ", "") }) ||
                names.any { it in setOf("日期", "交易时间", "交易日期", "记账日期", "入账日期", "日期时间", "记账时间") } &&
                names.any { it.contains("金额") || it.contains("发生额") || it == "支出" || it == "收入" }
        }
        val data = rows.drop(first.coerceAtLeast(0))
        val header = data.firstOrNull()?.cells?.map { it.trim().substringBefore('(').substringBefore('（') } ?: return data
        val debit = header.indexOfFirst { it in setOf("支出金额", "借方发生额", "借方金额", "支出") }
        val credit = header.indexOfFirst { it in setOf("收入金额", "贷方发生额", "贷方金额", "收入") }
        if (debit < 0 || credit < 0 || "金额" in header) return data
        return data.mapIndexed { i, row ->
            fun value(col: Int) = row.cells.getOrNull(col)?.trim().orEmpty().takeUnless {
                it.isBlank() || it == "-" || StatementImportEngine.parseYuanSignedToMinor(it) == 0L
            }
            val out = value(debit)
            val into = value(credit)
            val extra = when {
                i == 0 -> listOf("金额", "收支")
                out != null && into == null -> listOf(out, "支出")
                out == null && into != null -> listOf(into, "收入")
                else -> listOf("", "")
            }
            row.copy(cells = normalizeColumnCount(row.cells, header.size) + extra)
        }
    }

    private fun readXlsx(bytes: ByteArray): RawTabularSheet {
        val zipEntries = HashMap<String, ByteArray>()
        var unpacked = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalizedName = entry.name.trimStart('/').replace('\\', '/')
                    if (normalizedName == "xl/sharedStrings.xml" ||
                        normalizedName == "xl/workbook.xml" ||
                        normalizedName == "xl/_rels/workbook.xml.rels" ||
                        normalizedName.startsWith("xl/worksheets/")
                    ) {
                        val content = readBoundedBytes(zis, MAX_ZIP_ENTRY_BYTES)
                        unpacked += content.size
                        require(unpacked <= MAX_ZIP_ENTRY_BYTES * 2) { "工作簿解压后过大，请分批导入" }
                        zipEntries[normalizedName] = content
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = zipEntries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val relTargets = zipEntries["xl/_rels/workbook.xml.rels"]?.let(::parseWorkbookRels).orEmpty()
        val sheets = zipEntries["xl/workbook.xml"]?.let { parseSheetMetadata(it, relTargets) }.orEmpty()
        val firstSheetMeta = sheets.firstOrNull()
        // Workbook order, sheet file numbers and visible sheet names are independent.
        // Match the actual worksheet relationships, including a leading summary sheet.
        if (sheets.any { it.first == "支出" || it.first == "收入" }) {
            require(sheets.size <= 64 && sheets.map { it.second }.distinct().size == sheets.size) {
                "工作表过多或引用重复，请检查原始文件"
            }
            val named = linkedMapOf<String, List<Map<Int, String>>>()
            var rowCount = 0
            for ((name, path) in sheets) {
                val sheet = zipEntries[path] ?: error("找不到工作表「$name」")
                val rows = parseWorksheetRows(sheet, sharedStrings)
                rowCount += rows.size
                require(rowCount <= MAX_ROWS && name !in named) { "工作表重名或行数过多" }
                named[name] = rows.map { r -> r.cells.withIndex().associate { it.index to it.value } }
            }
            val split = "支出" in named && "收入" in named
            if (split || Xiaoxing.recognizes(named)) {
                require(!uses1904Calendar(zipEntries.getValue("xl/workbook.xml"))) { "暂不支持 1904 日期系统，请使用原始导出文件" }
                if (!Xiaoxing.recognizes(named)) return splitLedger(named)
                return Xiaoxing.normalize(named).copy(format = ImportFileFormat.XLSX, detectedEncoding = "UTF-8 (XLSX OOXML)")
            }
        }
        val sheetPath = firstSheetMeta?.second?.takeIf { it in zipEntries }
            ?: zipEntries.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .minOrNull()
            ?: error("XLSX 文件缺少工作表数据（xl/worksheets/sheet*.xml）")
        val sheetName = firstSheetMeta?.first ?: "Sheet1"

        val sheetBytes = zipEntries.getValue(sheetPath)
        val rawRows = statementRows(parseWorksheetRows(sheetBytes, sharedStrings))
        if (rawRows.isEmpty()) {
            return RawTabularSheet(
                format = ImportFileFormat.XLSX,
                detectedEncoding = "UTF-8 (XLSX OOXML)",
                sheetName = sheetName,
                headers = emptyList(),
                rows = emptyList()
            )
        }

        val headerRow = rawRows.first()
        val headers = trimTrailingEmpty(headerRow.cells).map { it.trim() }
        val colCount = headers.size.coerceAtLeast(1)
        val dataRows = rawRows.drop(1).mapNotNull { row ->
            val padded = normalizeColumnCount(row.cells, colCount)
            if (padded.all { it.isBlank() }) null else RawTabularRow(row.rowNumber, padded)
        }
        return RawTabularSheet(
            format = ImportFileFormat.XLSX,
            detectedEncoding = "UTF-8 (XLSX OOXML)",
            sheetName = sheetName,
            headers = headers,
            rows = dataRows
        )
    }

    /** Generic, named sheets stay in the review wizard. Non-cashflow tabs never become income. */
    private fun splitLedger(sheets: Map<String, List<Map<Int, String>>>): RawTabularSheet {
        val headers = listOf("日期", "收支", "金额", "一级分类", "二级分类", "备注", "商家", "账本", "币种", "来源工作表")
        val result = mutableListOf<RawTabularRow>()
        for ((name, data) in sheets) {
            if (data.isEmpty()) continue
            val supported = name == "支出" || name == "收入"
            val headerIndex = data.take(12).indexOfFirst { row -> row.values.any {
                it.trim().substringBefore('(').substringBefore('（') in setOf("金额", name + "金额", "交易金额")
            } }.coerceAtLeast(0)
            val names = data[headerIndex].entries.associate { it.value.trim().substringBefore('(').substringBefore('（') to it.key }
            for (row in data.drop(headerIndex + 1)) {
                if (row.values.all(String::isBlank)) continue
                fun value(vararg keys: String) = keys.firstNotNullOfOrNull { names[it]?.let(row::get) }.orEmpty().trim()
                val original = value("收支", "收支方向", "收/支", "类型")
                val direction = when {
                    !supported -> "跳过$name"
                    original.isNotEmpty() && original != name && original != name.take(1) -> "工作表与收支方向冲突"
                    else -> name
                }
                val cells = listOf(value(name + "日期", "日期", "交易时间", "时间", "日期时间"), direction,
                    value(name + "金额", "金额", "交易金额"), value(name + "大类", "一级分类", "分类", "类别"),
                    value(name + "小类", "二级分类", "子分类"), value("备注", "说明"), value("商家", "商户"),
                    value("账本"), value("币种"), name)
                result += RawTabularRow(result.size + 2, cells)
            }
        }
        return RawTabularSheet(ImportFileFormat.XLSX, "UTF-8 (XLSX OOXML)", "多工作表", headers, result, splitLedger = true)
    }

    private fun readCsv(bytes: ByteArray): RawTabularSheet {
        val (text, encodingName) = decodeCsvText(bytes)
        val parsed = statementRows(parseRfc4180Csv(text))
        if (parsed.isEmpty()) {
            return RawTabularSheet(
                format = ImportFileFormat.CSV,
                detectedEncoding = encodingName,
                sheetName = "CSV",
                headers = emptyList(),
                rows = emptyList()
            )
        }
        val headers = trimTrailingEmpty(parsed.first().cells).map { it.trim() }
        val colCount = headers.size.coerceAtLeast(1)
        val dataRows = parsed.drop(1).mapNotNull { row ->
            val padded = normalizeColumnCount(row.cells, colCount)
            if (padded.all { it.isBlank() }) null else RawTabularRow(row.rowNumber, padded)
        }
        return RawTabularSheet(
            format = ImportFileFormat.CSV,
            detectedEncoding = encodingName,
            sheetName = "CSV",
            headers = headers,
            rows = dataRows
        )
    }

    private fun decodeCsvText(bytes: ByteArray): Pair<String, String> {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8) to "UTF-8 BOM"
        }
        val utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val utf8Result = runCatching { utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
        if (utf8Result != null) {
            return utf8Result to "UTF-8"
        }
        val gbkCharset = runCatching { Charset.forName("GB18030") }.getOrElse { Charset.forName("GBK") }
        val gbkText = String(bytes, gbkCharset)
        return gbkText to gbkCharset.name()
    }

    private fun parseRfc4180Csv(text: String): List<RawTabularRow> {
        val result = ArrayList<RawTabularRow>()
        val currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var logicalRow = 1
        var rowStartLine = 1
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                        i++
                        continue
                    }
                } else {
                    if (ch == '\n') logicalRow++
                    field.append(ch)
                    i++
                    continue
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                        i++
                    }
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        i++
                    }
                    '\r', '\n' -> {
                        if (ch == '\r' && i + 1 < len && text[i + 1] == '\n') {
                            i++
                        }
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) {
                            result.add(RawTabularRow(rowStartLine, currentRow.toList()))
                            if (result.size >= MAX_ROWS) break
                        }
                        currentRow.clear()
                        logicalRow++
                        rowStartLine = logicalRow
                        i++
                    }
                    else -> {
                        field.append(ch)
                        i++
                    }
                }
            }
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() } && result.size < MAX_ROWS) {
                result.add(RawTabularRow(rowStartLine, currentRow.toList()))
            }
        }
        return result
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = ArrayList<String>()
        val parser = createXmlParser(xmlBytes)
        var inSi = false
        var inT = false
        var phoneticDepth = 0
        val siBuilder = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = localTag(parser)
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "si" -> {
                            inSi = true
                            phoneticDepth = 0
                            siBuilder.setLength(0)
                        }
                        "rPh" -> if (inSi) phoneticDepth++
                        "t" -> if (inSi && phoneticDepth == 0) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT && phoneticDepth == 0) {
                        siBuilder.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inT = false
                        "rPh" -> if (inSi && phoneticDepth > 0) phoneticDepth--
                        "si" -> {
                            if (inSi) {
                                list.add(siBuilder.toString())
                                inSi = false
                                phoneticDepth = 0
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        val parser = createXmlParser(xmlBytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localTag(parser) == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    val cleaned = target.trimStart('/').let {
                        if (it.startsWith("xl/")) it else "xl/$it"
                    }
                    map[id] = cleaned
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun uses1904Calendar(xml: ByteArray): Boolean {
        val parser = createXmlParser(xml)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && localTag(parser) == "workbookPr") {
                return parser.getAttributeValue(null, "date1904") in setOf("1", "true")
            }
        }
        return false
    }

    private fun parseSheetMetadata(
        xmlBytes: ByteArray,
        relTargets: Map<String, String>
    ): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val parser = createXmlParser(xmlBytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localTag(parser) == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet1"
                val relId = (0 until parser.attributeCount).firstNotNullOfOrNull { idx ->
                    val attrName = parser.getAttributeName(idx)
                    if (attrName == "id" || attrName.endsWith(":id")) parser.getAttributeValue(idx) else null
                }
                val target = relId?.let { relTargets[it] } ?: "xl/worksheets/sheet${result.size + 1}.xml"
                result += name.trim() to target
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<RawTabularRow> {
        val rows = ArrayList<RawTabularRow>()
        val parser = createXmlParser(xmlBytes)
        var currentRowNumber = 0
        var currentCells = ArrayList<String>()
        var nextAutoCol = 0
        var inCell = false
        var currentColIdx = 0
        var currentCellType: String? = null
        var inV = false
        var inIs = false
        var inT = false
        val vBuilder = StringBuilder()
        val isBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = localTag(parser)
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "row" -> {
                            currentRowNumber = parser.getAttributeValue(null, "r")?.toIntOrNull()
                                ?: (currentRowNumber + 1)
                            currentCells = ArrayList()
                            nextAutoCol = 0
                        }
                        "c" -> {
                            inCell = true
                            val ref = parser.getAttributeValue(null, "r")
                            currentColIdx = ref?.let(::columnRefToZeroBasedIndex) ?: nextAutoCol
                            nextAutoCol = currentColIdx + 1
                            currentCellType = parser.getAttributeValue(null, "t")
                            vBuilder.setLength(0)
                            isBuilder.setLength(0)
                        }
                        "v" -> if (inCell) inV = true
                        "is" -> if (inCell) inIs = true
                        "t" -> if (inCell && inIs) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && inV) {
                        vBuilder.append(parser.text.orEmpty())
                    } else if (inCell && inIs && inT) {
                        isBuilder.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "is" -> inIs = false
                        "c" -> {
                            if (inCell) {
                                val resolvedValue = when (currentCellType) {
                                    "s" -> {
                                        val idx = vBuilder.toString().trim().toIntOrNull()
                                        if (idx != null && idx in sharedStrings.indices) {
                                            sharedStrings[idx]
                                        } else {
                                            ""
                                        }
                                    }
                                    "inlineStr" -> isBuilder.toString()
                                    else -> vBuilder.toString()
                                }
                                while (currentCells.size <= currentColIdx) {
                                    currentCells.add("")
                                }
                                currentCells[currentColIdx] = resolvedValue
                                inCell = false
                            }
                        }
                        "row" -> {
                            if (currentCells.any { it.isNotBlank() } && rows.size < MAX_ROWS) {
                                rows.add(RawTabularRow(currentRowNumber, currentCells.toList()))
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToZeroBasedIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun createXmlParser(xmlBytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        val cleanBytes = if (
            xmlBytes.size >= 3 &&
            xmlBytes[0] == 0xEF.toByte() &&
            xmlBytes[1] == 0xBB.toByte() &&
            xmlBytes[2] == 0xBF.toByte()
        ) {
            xmlBytes.copyOfRange(3, xmlBytes.size)
        } else {
            xmlBytes
        }
        parser.setInput(ByteArrayInputStream(cleanBytes), null)
        return parser
    }

    private fun localTag(parser: XmlPullParser): String {
        val raw = parser.name.orEmpty()
        val colon = raw.indexOf(':')
        return if (colon >= 0) raw.substring(colon + 1) else raw
    }

    private fun readBoundedBytes(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = zis.read(buf)
            if (read <= 0) break
            total += read
            require(total <= maxBytes) { "文件解压体积超过安全上限" }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun trimTrailingEmpty(cells: List<String>): List<String> {
        var end = cells.size
        while (end > 0 && cells[end - 1].isBlank()) end--
        return cells.subList(0, end)
    }

    private fun normalizeColumnCount(cells: List<String>, targetSize: Int): List<String> {
        return List(targetSize) { idx -> cells.getOrElse(idx) { "" } }
    }
}
