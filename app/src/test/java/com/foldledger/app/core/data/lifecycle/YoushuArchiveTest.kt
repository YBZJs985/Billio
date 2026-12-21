package com.foldledger.app.core.data.lifecycle

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId

class YoushuArchiveTest {
    private val sample = """{"assets":[{"id":"42","name":"演示耳机","buy_date":"2025-01-01","price":123.45,"image_file_name":"demo.png"}]}"""

    @Test fun csvInventoryUsesYuanAndDeduplicatesBeforeCommit() {
        val csv = """物品名称,购入时间,购买价格（元）,分类,状态,出售日期,售价,币种
            |无线键盘,2025/1/3,"¥1,234.56",数码产品,持有中,,,CNY
            |无线键盘,2025/1/3,1234.56,,持有中,,,CNY
            |蓝牙耳机,2025年1月2日,256.80,,已售出,2025.2.1,120,CNY
            |外币,2025/1/1,999,,,,,USD
            |缺日期,,120,,,,,
            |不明日期,12,120,,,,,
            |不明售价,2025/1/3,999,,,,-1,
        """.trimMargin()
        val file = Files.createTempFile("items", ".ias").toFile()
        try {
            file.writeText("\uFEFF" + csv)
            val preview = YoushuArchive.preview(file, charArrayOf()) { error("unused") }
            assertEquals(2, preview.rows.size)
            assertEquals(1, preview.duplicates)
            assertEquals(4, preview.skipped)
            val keyboard = preview.rows.first().item
            assertEquals("keyboard", keyboard.category)
            assertEquals(123456L, keyboard.importCostMinor)
            val sold = preview.rows.last().item
            assertEquals(12000L, sold.importSaleMinor)
            assertEquals(LocalDate.of(2025, 2, 1).toEpochDay(), sold.endDay)
        } finally { file.delete() }
    }

    @Test fun rejectsLedgerOrAmbiguousCsvHeaders() {
        for (header in listOf("账单名称,日期,消费金额", "物品名称,购入日期,购入价,原价", "物品名称,购入日期,购入价（分）")) {
            assertTrue(runCatching { ItemSheet.preview((header + "\n测试,2025-01-01,123,456").encodeToByteArray()) }.isFailure)
        }
    }

    @Test fun searchesAndPreservesLegacyKeys() {
        assertEquals(98, ItemCategory.entries.map { it.key }.toSet().size)
        for (q in listOf("耳机", "蓝牙", "AirPods", "耳麦", "TWS")) assertEquals(ItemCategory.HEADPHONES, ItemCategory.search(q).first())
        assertEquals(ItemCategory.HEADPHONES, ItemCategory.search("", hint = "测试耳机+声卡").first())
        assertEquals(ItemCategory.DIGITAL, ItemCategory.search("数码产品").first())
        assertEquals(ItemCategory.KEYBOARD, ItemCategory.suggest("无线键盘", "数码产品"))
        assertEquals(ItemCategory.MOUSE, ItemCategory.suggest("蓝牙鼠标", ""))
        assertEquals(ItemCategory.SPEAKER, ItemCategory.suggest("蓝牙音箱", ""))
        assertEquals(ItemCategory.HEADPHONES, ItemCategory.suggest("蓝牙耳机", ""))
        assertEquals(ItemCategory.PHONE, ItemCategory.suggest("演示 18Fold", ""))
        for (key in listOf("camera","phone","computer","car","appliance","furniture","other")) assertEquals(key, ItemCategory.from(key).key)
    }

    @Test fun skipsInvalidDatesBadAmountsAndForeignCurrency() {
        val preview = YoushuArchive.parse("""{"assets":[
            {"id":1,"name":"测试","price":0,"buyDate":"2024-01-22"},
            {"name":"日期","price":99,"buyDate":"2024-02-31"},
            {"name":"货币","price":99,"buyDate":"2024-01-22","currency":"USD"},
            {"name":"精度","price":9.999,"buyDate":"2024-01-22"},
            {"name":"负值","price":-1,"buyDate":"2024-01-22"},
            {"id":1,"name":"测试","price":0,"buyDate":"2024-01-22"}
        ]}""")
        assertEquals(4, preview.skipped)
        assertEquals(1, preview.duplicates)
        assertTrue(preview.rows.single().item.zeroCost)
        assertTrue(YoushuArchive.parse(sample).rows.single().missingPhoto)
    }

    @Test fun importedSaleHasNoLedgerLinksAndReducesCost() {
        val row = YoushuArchive.parse("""[{"name":"测试","price":200,"buy_date":"2025-01-01","sell_date":"2025-01-10","sell_price":50}]""").rows.single()
        val record = LifecycleEngine(LocalDate.of(2025,1,12).toEpochDay(), ZoneId.systemDefault())
            .project(listOf(row.item), emptyList(), emptyList(), emptyList(), emptySet()).records.single()
        assertTrue(record.links.isEmpty())
        assertEquals(15000L, record.net.toLong())
        assertEquals(1500L, record.daily?.toLong())
    }

    @Test fun readsEncryptedArchiveOnlyWithItsPasswordAndBindsPhoto() {
        val dir = Files.createTempDirectory("objects-test").toFile()
        val file = dir.resolve("synthetic.ias")
        val password = "test-archive".toCharArray()
        try {
            ZipFile(file, password).use { zip ->
                fun add(name: String, bytes: ByteArray) {
                    val params = ZipParameters().apply {
                        fileNameInZip = name
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                    }
                    zip.addStream(bytes.inputStream(), params)
                }
                val repeated = """{"assets":[
                    {"id":1,"name":"测试一","price":1,"buyDate":"2024-01-22","image":"images/a/x.jpg"},
                    {"id":2,"name":"测试二","price":1,"buyDate":"2024-01-22","image":"b/x.jpg"},
                    {"id":3,"name":"测试三","price":1,"buyDate":"2024-01-22","image":"x.jpg"}]}"""
                val source = sample.replace("]}", "," + repeated.substringAfter("["))
                add("data.json", source.encodeToByteArray())
                add("images/a/x.jpg", byteArrayOf(1))
                add("images/b/x.jpg", byteArrayOf(2))
                add("images/demo.png", byteArrayOf(11,12))
            }
            assertTrue(runCatching { YoushuArchive.preview(file, charArrayOf()) { it } }.exceptionOrNull() is ArchiveLocked)
            assertTrue(runCatching { YoushuArchive.preview(file, "wrong".toCharArray()) { it } }.isFailure)
            val rows = YoushuArchive.preview(file, password) { it }.rows
            assertArrayEquals(byteArrayOf(1), rows[1].photo)
            assertArrayEquals(byteArrayOf(2), rows[2].photo)
            assertTrue(rows[3].missingPhoto)
            val result = rows.first()
            assertEquals(12345L, result.item.importCostMinor)
            assertEquals("headphones", result.item.category)
            assertArrayEquals(byteArrayOf(11,12), result.photo)
        } finally {
            file.delete()
            dir.delete()
        }
    }
}
