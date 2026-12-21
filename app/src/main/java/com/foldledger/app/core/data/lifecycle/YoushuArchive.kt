package com.foldledger.app.core.data.lifecycle

import com.foldledger.app.core.database.entity.LifecycleItemEntity
import kotlinx.serialization.json.*
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal data class ImportedObject(val item: LifecycleItemEntity, val photo: ByteArray?, val missingPhoto: Boolean)
internal data class ItemPreview(val rows: List<ImportedObject>, val skipped: Int, val duplicates: Int) {
    fun excludeExisting(existing: List<LifecycleItemEntity>): ItemPreview {
        val ids = existing.mapTo(hashSetOf()) { it.id }
        fun identity(row: LifecycleItemEntity) = row.name.lowercase().filterNot(Char::isWhitespace) to row.acquiredDay
        val names = existing.mapTo(hashSetOf(), ::identity)
        val fresh = rows.filter { ids.add(it.item.id) && names.add(identity(it.item)) }
        return copy(rows = fresh, duplicates = duplicates + rows.size - fresh.size)
    }
}

internal class ArchiveLocked : Exception()

internal object YoushuArchive {
    const val MAX_FILE = 32 * 1024 * 1024
    private const val MAX_JSON = 4 * 1024 * 1024
    private const val MAX_PHOTO = 8 * 1024 * 1024
    private const val LIMIT = 2000

    private fun InputStream.bounded(max: Int) = use {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = it.read(buf)
            if (n < 0) break
            require(out.size() + n <= max) { "备份内容过大" }
            out.write(buf, 0, n)
        }
        out.toByteArray()
    }

    fun preview(file: File, password: CharArray, compress: (ByteArray) -> ByteArray): ItemPreview {
        require(file.length() in 1..MAX_FILE.toLong()) { "请选择 32 MB 以内的有数备份" }
        val zip = file.inputStream().use { it.read() == 'P'.code && it.read() == 'K'.code }
        if (!zip) {
            val bytes = file.inputStream().bounded(MAX_JSON)
            val text = bytes.decodeToString().removePrefix("\uFEFF").trimStart()
            return if (text.startsWith("{") || text.startsWith("[")) parse(text)
            else ItemSheet.preview(bytes)
        }
        return ZipFile(file, password).use { archive ->
            val headers = archive.fileHeaders
            require(headers.size <= LIMIT * 3 && headers.none { it.uncompressedSize !in 0..MAX_FILE.toLong() } &&
                headers.sumOf { it.uncompressedSize } <= 64L * 1024 * 1024) { "备份内容过大" }
            if (headers.any { it.fileName == "xl/workbook.xml" } && headers.none { it.fileName == "data.json" }) {
                require(headers.none { it.isEncrypted } && headers.sumOf { it.uncompressedSize } <= 16L * 1024 * 1024) {
                    "请使用未加密的精简物品表格"
                }
                return ItemSheet.preview(file.readBytes())
            }
            val header = requireNotNull(headers.singleOrNull { it.fileName == "data.json" }) { "请选择有数备份或物品清单" }
            if (password.isEmpty() && headers.any { it.isEncrypted }) throw ArchiveLocked()
            val data = archive.getInputStream(header).bounded(MAX_JSON).decodeToString()
            val images = headers.filter { it.fileName.startsWith("images/") && !it.isDirectory }
                .filter { it.fileName.split('/').none { part -> part == ".." || part == "." || part.isEmpty() } }
            val paths = images.groupBy { it.fileName }
            val names = images.groupBy { it.fileName.substringAfterLast('/') }
            var total = 0L
            parse(data) { name ->
                // Only read matching archive entries. Never resolve supplied paths on disk.
                val candidates = when {
                    '/' !in name -> names[name]
                    name.startsWith("images/") -> paths[name]
                    else -> paths["images/$name"]
                }
                candidates?.singleOrNull()?.let { photo ->
                    val bytes = archive.getInputStream(photo).bounded(MAX_PHOTO)
                    total += bytes.size
                    require(total <= 64L * 1024 * 1024) { "照片总量过大" }
                    try { compress(bytes) } catch (_: IllegalArgumentException) { null }
                }
            }
        }
    }

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull {
        (get(it) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
    }
    private fun JsonObject.array(vararg keys: String) = keys.firstNotNullOfOrNull { get(it) as? JsonArray }

    private fun day(value: String): Long {
        val epoch = value.toLongOrNull()
        val date = if (epoch == null) LocalDate.parse(value.take(10).replace('/', '-')) else {
            val millis = when {
                epoch > 100_000_000_000_000L -> epoch / 1000
                epoch > 10_000_000_000L -> epoch
                else -> Math.multiplyExact(epoch, 1000)
            }
            Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        }
        require(date.year >= 1900 && !date.isAfter(LocalDate.now()))
        return date.toEpochDay()
    }

    private fun money(value: String): Long {
        require(value.matches(Regex("[0-9]{1,15}([.][0-9]{1,8})?")))
        return value.toBigDecimal().movePointRight(2).longValueExact()
    }

    private fun item(row: JsonObject, labels: Map<String, String>): LifecycleItemEntity {
        require(row.str("deleted", "is_deleted", "isDeleted") !in listOf("1", "true"))
        require(row.str("currency", "currency_code", "currencyCode")?.uppercase() in listOf(null, "CNY", "RMB", "¥", "￥"))
        val name = requireNotNull(row.str("name", "asset_name", "assetName", "title"))
        require(name.length <= 60)
        val acquired = day(requireNotNull(row.str("buy_date", "buyDate", "purchase_date", "purchaseDate", "acquiredDate")))
        val price = money(requireNotNull(row.str("price", "buy_price", "buyPrice", "purchase_price", "purchasePrice")))
        val label = labels[row.str("category_id", "categoryId")] ?: row.str("category", "category_name", "categoryName").orEmpty()
        val category = ItemCategory.suggest(name, label)
        val saleDate = row.str("sell_date", "sellDate", "sold_date", "soldDate")
        val retireDate = row.str("retirement_date", "retirementDate", "retire_date", "retireDate")
        val status = row.str("status", "state")?.lowercase()
        val kind = when {
            status in listOf("gift", "gifted", "赠送", "已赠送") -> ItemEnd.GIFT
            saleDate != null || status in listOf("sold", "sale", "已出售") -> ItemEnd.SALE
            retireDate != null || status in listOf("retired", "scrap", "已报废") -> ItemEnd.SCRAP
            status in listOf(null, "0", "active", "using", "in_use", "normal", "持有中", "使用中") -> null
            else -> error("status")
        }
        val endDate = row.str("end_date", "endDate")
        val saleText = row.str("sell_price", "sellPrice", "sold_price", "soldPrice")
        require(kind != null || endDate == null)
        require(kind == ItemEnd.SALE || saleText == null || money(saleText) == 0L)
        val end = kind?.let { day(requireNotNull(saleDate ?: retireDate ?: endDate)) }
        require(end == null || end >= acquired)
        val sale = if (kind == ItemEnd.SALE) saleText?.let(::money) else null
        val id = row.str("uuid", "id", "asset_id", "assetId") ?: "$name/$acquired"
        return LifecycleItemEntity("ias-" + UUID.nameUUIDFromBytes(id.encodeToByteArray()), name, category.key,
            category.icon, acquired, price == 0L, kind?.key, end, sale == 0L, importCostMinor = price, importSaleMinor = sale)
    }

    fun parse(source: String, photo: (String) -> ByteArray? = { null }): ItemPreview {
        val root = Json.parseToJsonElement(source.removePrefix("\uFEFF"))
        val obj = (root as? JsonObject)?.let { it["data"] as? JsonObject ?: it } ?: JsonObject(emptyMap())
        val assets = requireNotNull(root as? JsonArray ?: obj.array("assets", "asset", "items", "asset_list", "assetList", "data")) {
            "未识别有数物品列表，请检查导出格式"
        }
        require(assets.size in 1..LIMIT) { "支持一次预览 1 至 2000 件物品" }
        val labels = obj.array("categories", "categoryList").orEmpty().filterIsInstance<JsonObject>().associate {
            it.str("id", "uuid").orEmpty() to it.str("name", "title").orEmpty()
        }
        fun imageName(r: JsonObject) = r.str("image_file_name", "imageFileName", "file_name", "fileName", "image", "path")
        val images = obj.array("asset_images", "assetImages").orEmpty().filterIsInstance<JsonObject>().associate {
            it.str("asset_id", "assetId").orEmpty() to imageName(it)
        }
        var size = 0L
        val rows = assets.mapNotNull { elem ->
            val row = elem as? JsonObject ?: return@mapNotNull null
            val item = try { item(row, labels) } catch (_: Exception) { return@mapNotNull null }
            val image = imageName(row) ?: images[row.str("id", "uuid")] ?:
                row.array("images")?.firstOrNull()?.let { if (it is JsonObject) imageName(it) else (it as? JsonPrimitive)?.contentOrNull }
            val bytes = image?.let(photo)
            size += bytes?.size ?: 0
            require(size <= LIFECYCLE_PHOTO_TOTAL_LIMIT) { "照片超出 16 MB 容量" }
            ImportedObject(item, bytes, image != null && bytes == null)
        }
        require(rows.isNotEmpty()) { "没有可导入的人民币物品，请检查导出字段、日期和金额" }
        return ItemPreview(rows, assets.size - rows.size, 0).excludeExisting(emptyList())
    }
}
