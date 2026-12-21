package com.foldledger.app.core.data.lifecycle

import com.foldledger.app.ui.data.ClearPart
import com.foldledger.app.ui.data.clearSelected
import com.foldledger.app.ui.calendar.summarizeDays
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.ImportedRefunds
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.dao.LifecycleBill
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LifecycleRepositoryTest {
    private lateinit var db: FoldLedgerDatabase
    private lateinit var repository: LifecycleRepository
    private val day = LocalDate.of(2025, 1, 15)
    private val zone = ZoneId.systemDefault()
    private fun at(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun entry(id: String, zero: Boolean = false) = LifecycleItemEntity(id, "物品 $id", "camera", "photo_camera", day.toEpochDay(), zero)
    private fun transaction(id: Long, amount: Long, type: TransactionType = TransactionType.EXPENSE, date: LocalDate = day,
        ref: String? = null, refund: String? = null, source: String = "store", book: String = "main"): TransactionEntity {
        val json = """{"source_app":"$source","ledger_book":"$book"${refund?.let { ",\"refund_of_ref\":\"$it\"" }.orEmpty()}}"""
        return TransactionEntity(id = id, type = type, amountMinor = amount, occurredAtEpochMs = at(date),
            primaryCategoryId = if (type == TransactionType.INCOME) 2 else 1, note = "$id", externalRef = ref,
            extraMetadataJson = json, source = if (ref != null || refund != null) TransactionSource.IMPORT else TransactionSource.MANUAL,
            createdAtEpochMs = id * 1000, updatedAtEpochMs = id * 1000)
    }

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        repository = LifecycleRepository(db)
    }
    @Test fun calendarSkipsFutureAndDuplicateDays() {
        val now = LocalDate.of(2026, 1, 2)
        val dates = listOf(-1L,-2,-3,-3,-8,1).map(now::plusDays)
        assertEquals(3, summarizeDays(dates, now).current)
        assertEquals(3, summarizeDays(dates, now).longest)
        assertEquals(4, summarizeDays(dates, now).days.size)
        assertEquals(0, summarizeDays(dates, now.plusDays(4)).current)
        assertEquals(0, summarizeDays(emptyList(), now).longest)
    }

    @Test fun deletionScopesAreIndependent() = runTest {
        categories()
        db.transactionDao().insertAll(listOf(transaction(1, 400), transaction(2, 200), transaction(3, 300, date = day.plusDays(1)).copy(isDeleted = true)))
        db.lifecycleDao().saveItem(entry("a"))
        assertEquals(1, db.transactionDao().observeBookingDates().first().size)
        clearSelected(db, setOf(ClearPart.PRICE, ClearPart.REVIEW))
        assertEquals(400L, db.transactionDao().getById(1)?.amountMinor)
        clearSelected(db, setOf(ClearPart.BILLS))
        assertTrue(db.transactionDao().observeBookingDates().first().isEmpty())
        assertNull(db.transactionDao().getById(3))
        assertNotNull(db.lifecycleDao().item("a"))
        clearSelected(db, ClearPart.entries.toSet() - ClearPart.RUNWAY)
        assertNull(db.lifecycleDao().item("a"))
    }

    @After fun close() { db.close() }

    private suspend fun categories() {
        db.categoryDao().insertAll(TransactionType.entries.mapIndexed { index, type ->
            CategoryEntity(id = (index + 1).toLong(), type = type, name = type.name, iconKey = "shopping", colorToken = "default",
                createdAtEpochMs = 1, updatedAtEpochMs = 1)
        })
    }

    @Test fun splitRefundsAreCappedInTotalAndTieBreakByStableLinkOrder() {
        val original = transaction(1, 10000, ref = "order")
        val source = LifecycleBill(original, "器材", "photo_camera")
        val a = LifecycleLinkEntity("a", "left", 1, 1000, "purchase", 6000)
        val b = LifecycleLinkEntity("b", "right", 1, 1000, "purchase", 2000)
        val refunds = listOf(transaction(2, 3000, TransactionType.INCOME, day.plusMonths(1), refund = "order"),
            transaction(3, 7400, TransactionType.INCOME, day.plusMonths(2), refund = "order"),
            transaction(4, 100, TransactionType.INCOME, day.plusMonths(2), refund = "order", book = "other"))
        val credits = ImportedRefunds.match(refunds, listOf(original))
        assertEquals(listOf(2L, 3L), credits.map { it.first.id })
        assertTrue(ImportedRefunds.match(refunds, listOf(original, original.copy(id = 10))).isEmpty())
        val result = LifecycleEngine(day.plusMonths(3).toEpochDay(), zone).project(listOf(entry("left"), entry("right")),
            listOf(a, b), listOf(source), credits, emptySet()).records
        assertEquals(listOf(6000L, 2000L), result.map { it.refunds.toLong() })
        assertEquals(listOf(-1800L, -4200L), result[0].events.filter { it.label == "退款" }.map { it.amount })
        assertTrue(result.all { it.complete && LifecycleIssue.REFUND_CAP in it.issues })
        assertEquals(listOf(1L, 0L, 0L), distributeRefund(1, listOf(1, 1, 1)))
        assertEquals(-3L, roundedDaily((-5).toBigInteger(), 2).toLong())
        assertEquals(Long.MAX_VALUE, distributeRefund(Long.MAX_VALUE, listOf(Long.MAX_VALUE - 1, 1)).sum())
    }

    @Test fun exactlyOneDayForZeroCostPurchaseAndAnActualSaleCanProduceNegativeCost() {
        val acq = entry("gift", zero = true).copy(endKind = ItemEnd.SALE.key, endDay = day.toEpochDay())
        val payment = transaction(2, 60000, TransactionType.INCOME, day.plusDays(2))
        val result = LifecycleEngine(day.plusDays(12).toEpochDay(), zone).project(listOf(acq),
            listOf(LifecycleLinkEntity("sale", acq.id, 2, 2000, "sale", 60000)), listOf(LifecycleBill(payment, "闲置", "shopping")), emptyList(), emptySet()).records.single()
        assertEquals(1L, result.days)
        assertEquals(-60000L, result.net.toLong())
        assertEquals(-60000L, result.daily?.toLong())
        assertEquals(day.plusDays(2).toEpochDay(), result.events.last().day)
    }

    @Test fun concurrentClaimsAndRetriesNeverDuplicateOrMoveMoney() = runTest {
        categories()
        db.transactionDao().insert(transaction(10, 10000))
        val bill = requireNotNull(repository.bill(10))
        val one = LifecycleAllocation("one", bill, ItemCost.PURCHASE, 6500)
        repository.saveItem(entry("first"), false, one, LifecyclePhotoChange.Keep)
        repository.saveItem(entry("first"), false, one, LifecyclePhotoChange.Keep)
        val two = LifecycleAllocation("two", bill, ItemCost.PURCHASE, 3501)
        assertTrue(runCatching { repository.saveItem(entry("second"), false, two, LifecyclePhotoChange.Keep) }.isFailure)
        assertNull(db.lifecycleDao().item("second"))
        repository.saveItem(entry("second"), false, two.copy(amount = 3500), LifecyclePhotoChange.Keep)
        assertEquals(1, db.transactionDao().getAllIncludingDeleted().size)
        assertEquals(0L, repository.available(bill))
        val current = db.lifecycleDao().linksForItem("first").single()
        repository.unlink(current)
        assertEquals(6500L, repository.available(bill))
        repository.restoreLink(current)
        assertEquals(2, db.lifecycleDao().links().size)
    }

    @Test fun accountEditsSoftDeletionAndAmountChangesAreProjectedWithoutRewritingLinks() = runTest {
        categories()
        val tx = transaction(10, 10000)
        db.transactionDao().insert(tx)
        repository.saveItem(entry("first"), false, LifecycleAllocation("one", requireNotNull(repository.bill(10)), ItemCost.PURCHASE, 9000), LifecyclePhotoChange.Keep)
        suspend fun confirmed() = repository.observe(day.plusDays(3), zone).first().records.single()
        db.transactionDao().update(tx.copy(note = "相机月供说明"))
        assertEquals(9000L, confirmed().gross.toLong())
        db.transactionDao().update(tx.copy(amountMinor = 8500))
        assertTrue(LifecycleIssue.AMOUNT in confirmed().issues)
        db.transactionDao().update(tx.copy(isDeleted = true))
        assertTrue(LifecycleIssue.BILL_MISSING in confirmed().issues)
        db.transactionDao().update(tx)
        assertEquals(9000L, confirmed().gross.toLong())
        assertEquals(9000L, db.lifecycleDao().links().single().amountMinor)
    }

    @Test fun settlementRollbackDoesNotRemoveExistingSourcesWhenDatesConflict() = runTest {
        categories()
        db.transactionDao().insert(transaction(10, 5000))
        db.transactionDao().insert(transaction(20, 2000, TransactionType.INCOME, day.plusDays(4)))
        val item = entry("first")
        repository.saveItem(item, false, LifecycleAllocation("buy", requireNotNull(repository.bill(10)), ItemCost.PURCHASE, 5000), LifecyclePhotoChange.Keep)
        repository.end(item.id, ItemEnd.SALE, day.plusDays(1).toEpochDay(), false,
            LifecycleAllocation("sale", requireNotNull(repository.bill(20)), ItemCost.SALE, 2000), false)
        assertTrue(runCatching { repository.end(item.id, ItemEnd.SALE, day.plusDays(5).toEpochDay(), false, null, false) }.isFailure)
        assertEquals(day.plusDays(1).toEpochDay(), db.lifecycleDao().item(item.id)?.endDay)
        assertEquals(2, db.lifecycleDao().linksForItem(item.id).size)
        repository.reopen(item.id)
        assertEquals(2, db.transactionDao().getAllIncludingDeleted().size)
        assertNull(db.lifecycleDao().item(item.id)?.endDay)
        assertEquals(1, db.lifecycleDao().linksForItem(item.id).size)
    }

    @Test fun investmentMilestoneFiresOnEditingAndSurvivesRemovingAndRestoringTheAllocation() = runTest {
        categories()
        db.transactionDao().insert(transaction(10, 1_050_000))
        val purchase = LifecycleAllocation("buy", requireNotNull(repository.bill(10)), ItemCost.PURCHASE, 990_000)
        repository.saveItem(entry("first"), false, purchase, LifecyclePhotoChange.Keep)
        assertEquals("累计投入已达 ¥10,000", repository.link("first", purchase.copy(amount = 1_010_000), true))
        repository.unlink(db.lifecycleDao().linksForItem("first").single())
        assertNull(repository.link("first", purchase.copy(amount = 1_010_000), false))
    }

    @Test fun recommendationsAreOptionalRecentEligiblePurchasesAndIgnoreExistingAllocations() = runTest {
        categories()
        db.categoryDao().insertAll(listOf(
            CategoryEntity(id = 3, type = TransactionType.EXPENSE, name = "外出用餐", iconKey = "dining",
                colorToken = "default", createdAtEpochMs = 1, updatedAtEpochMs = 1),
            CategoryEntity(id = 4, parentId = 1, type = TransactionType.EXPENSE, name = "咖啡", iconKey = "coffee",
                colorToken = "default", createdAtEpochMs = 1, updatedAtEpochMs = 1)
        ))
        db.transactionDao().insertAll(listOf(
            transaction(1, 100_000), transaction(2, 100_000), transaction(3, 10_000), transaction(4, 18_000),
            transaction(5, 9_999), transaction(6, 24_000).copy(primaryCategoryId = 3),
            transaction(7, 30_000).copy(subCategoryId = 4), transaction(8, 40_000).copy(isDeleted = true),
            transaction(9, 50_000, TransactionType.INCOME), transaction(10, 60_000).copy(includeInTotals = false),
            transaction(11, 70_000, date = LocalDate.of(2200, 1, 1)), transaction(12, 25_000).copy(note = "车贷月供")
        ))
        suspend fun suggestions() = repository.observePurchaseRecommendations().first().map { it.transaction.id }
        assertEquals(listOf(4L, 3L, 2L), suggestions())
        assertTrue(db.lifecycleDao().items().isEmpty())
        repository.saveItem(entry("camera"), false,
            LifecycleAllocation("split", requireNotNull(repository.bill(4)), ItemCost.PURCHASE, 12_000), LifecyclePhotoChange.Keep)
        assertEquals(listOf(3L, 2L, 1L), suggestions())
        assertEquals(12, db.transactionDao().getAllIncludingDeleted().size)
    }

    @Test fun importDoesNotBookOrOverwriteAndPurchaseLinkReplacesCost() = runTest {
        val preview = YoushuArchive.parse("""{"assets":[{"id":1,"name":"合成耳机","price":"123.40","buy_date":"2025-01-15","image":"a.png"}]}""") { byteArrayOf(3,4) }
        assertEquals(1, repository.importItems(preview))
        assertTrue(repository.preview(preview).rows.isEmpty())
        assertTrue(runCatching { repository.importItems(preview) }.isFailure)
        val id = preview.rows.single().item.id
        assertEquals(1, db.lifecycleDao().photos().size)
        assertTrue(db.openHelper.readableDatabase.query("SELECT 1 FROM transactions").use { !it.moveToFirst() })
        assertEquals(12340L, repository.observe(day, zone).first().records.single().gross.toLong())
        categories()
        db.transactionDao().insert(transaction(10, 10000))
        repository.link(id, LifecycleAllocation("link", requireNotNull(repository.bill(10)), ItemCost.PURCHASE, 10000), false)
        assertEquals(10000L, repository.observe(day, zone).first().records.single().gross.toLong())
        repository.unlink(db.lifecycleDao().links().single())
        assertEquals(12340L, repository.observe(day, zone).first().records.single().gross.toLong())
    }

    @Test fun removingImportedSaleClearsItAndReopeningDoesNotReviveIt() = runTest {
        val preview = YoushuArchive.parse("""[{"name":"测试","price":20,"buy_date":"2025-01-01","sell_date":"2025-01-10","sell_price":12}]""")
        repository.importItems(preview)
        val item = preview.rows.single().item
        repository.end(item.id, ItemEnd.SALE, day.toEpochDay(), false, null, true)
        val updated = repository.observe(day, zone).first().records.single()
        assertTrue(LifecycleIssue.SALE_MISSING in updated.issues)
        assertNull(updated.item.importSaleMinor)
        repository.reopen(item.id)
        val active = repository.observe(day, zone).first().records.single()
        assertTrue(active.complete && active.active)
        assertEquals(2000L, active.net.toLong())
    }

    @Test fun xlsxInventoryWithExcelSerialDateEntersTheSamePreview() {
        val file = java.nio.file.Files.createTempFile("preview", ".ias").toFile()
        try {
            java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
                fun add(name: String, xml: String) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name))
                    zip.write(xml.encodeToByteArray())
                    zip.closeEntry()
                }
                add("xl/workbook.xml", """<workbook><sheets><sheet name="物品" sheetId="1"/></sheets></workbook>""")
                add("xl/worksheets/sheet1.xml", """<worksheet><sheetData>
                    <row r="1"><c t="inlineStr"><is><t>物品名称</t></is></c><c t="inlineStr"><is><t>购入日期</t></is></c><c t="inlineStr"><is><t>购入价</t></is></c></row>
                    <row r="2"><c t="inlineStr"><is><t>无线键盘</t></is></c><c><v>45658</v></c><c><v>128.88</v></c></row>
                </sheetData></worksheet>""")
            }
            val item = YoushuArchive.preview(file, charArrayOf()) { it }.rows.single().item
            assertEquals("keyboard", item.category)
            assertEquals(12888L, item.importCostMinor)
            assertEquals(LocalDate.of(2025, 1, 1).toEpochDay(), item.acquiredDay)
        } finally { file.delete() }
    }

    @Test fun previewsPrioritizePhotosEvenWhenTwoItemsShareTheSameIcon() {
        val items = listOf("a", "b", "c", "d").map { entry(it, true) }
        val rows = LifecycleEngine(day.toEpochDay(), zone).project(items, emptyList(), emptyList(), emptyList(), setOf("b","d")).records
        assertEquals(listOf("b","d","a"), thumbnailRows(rows, 3).map { it.item.id })
        assertEquals(listOf("b","d"), thumbnailRows(rows, 2).map { it.item.id })
        assertEquals(listOf("c", "a"), com.foldledger.app.ui.lifecycle.homeThumbnailRows(rows, 2, listOf("c","a")).map { it.item.id })
        assertEquals(listOf("a", "b"), com.foldledger.app.ui.lifecycle.homeThumbnailRows(rows, 2, listOf("gone","a")).map { it.item.id })
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun transparentImageKeepsAlphaThroughImportAndBackupValidation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val icon = com.foldledger.app.core.designsystem.CategoryIconCatalog.itemIcons(context).icons.first { it.nameZh == "头戴耳机" }
        val image = context.assets.open(requireNotNull(icon.assetPath)).use { it.readBytes() }
        val compressed = com.foldledger.app.ui.lifecycle.compressImportPhoto(image)
        val data = java.util.Base64.getEncoder().encodeToString(compressed)
        val backup = com.foldledger.app.core.data.backup.LifecycleBackup(items = listOf(entry("id")),
            photos = listOf(com.foldledger.app.core.data.backup.BackupCustomImageRecord("id", data)))
        val saved = backup.validate().single().image
        val decoded = android.graphics.BitmapFactory.decodeByteArray(saved, 0, saved.size)
        assertTrue(decoded.hasAlpha())
        assertEquals(0, android.graphics.Color.alpha(decoded.getPixel(0,0)))
        decoded.recycle()
    }

    @Test fun allLocalItemIconsResolveWithoutChangingGeneralPicker() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = com.foldledger.app.core.designsystem.CategoryIconCatalog
        val items = catalog.itemIcons(context)
        assertEquals(13, items.groups.size)
        assertEquals(357, items.icons.map { it.iconKey }.distinct().size)
        assertEquals(357, items.icons.map { it.assetPath }.distinct().size)
        items.icons.forEach { icon ->
            assertEquals(icon, catalog.findByKey(context, icon.iconKey))
            context.assets.open(requireNotNull(icon.assetPath)).use { assertEquals(137, it.read()) }
        }
        assertTrue(catalog.search(context, "").none { it.iconKey.startsWith("obj_") })
        assertTrue(catalog.search(context, "airpods", includeItems = true).any { it.nameZh == "耳机" })
        ItemCategory.entries.forEach { assertNotNull(it.icon, catalog.findByKey(context, it.icon)) }
    }
}
