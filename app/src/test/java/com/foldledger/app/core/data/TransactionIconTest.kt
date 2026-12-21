package com.foldledger.app.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.ai.BillioAi
import com.foldledger.app.core.data.autoaccounting.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.MerchantIconRule
import com.foldledger.app.core.model.LedgerDataMapper
import com.foldledger.app.core.model.TransactionType.EXPENSE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class TransactionIconTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
    private val ledger = LocalLedgerRepository(db)
    private val dao = db.transactionDao()
    private val matcher = TransactionIconMatcher
    private val now = 1797472800000L
    private var dining = 0L
    private var lunch = 0L

    @Before fun seed() = runBlocking {
        ledger.ensureDefaultCategoriesSeeded()
        dining = db.categoryDao().getAllOnce().single { it.parentId == null && it.name == "餐饮" }.id
        lunch = ledger.createCategory(EXPENSE, dining, "午餐", "meal")
    }
    @After fun close() = db.close()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allMarksRenderDistinctlyAtListSize() {
        val marks = mutableSetOf<List<Int>>()
        for (brand in BrandIconRegistry.brands) {
            val drawable = requireNotNull(context.getDrawable(brand.drawable))
            val image = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 40, 40)
            drawable.draw(android.graphics.Canvas(image))
            val pixels = IntArray(1600)
            image.getPixels(pixels, 0, 40, 0, 0, 40, 40)
            val dominant = pixels.toList().groupingBy { it }.eachCount().values.max()
            assertTrue(brand.name, dominant < pixels.size * .96)
            assertTrue(brand.name, marks.add(pixels.toList()))
            image.recycle()
        }
    }

    @Test fun everyDrawableLoadsAndAllAliasesMatchEitherField() {
        assertEquals(41, BrandIconRegistry.byKey.size)
        for (brand in BrandIconRegistry.brands) {
            assertNotNull(context.getDrawable(brand.drawable))
            for (alias in brand.keywords) {
                assertEquals(alias, brand.icon, matcher.match(alias, "", emptyList()))
                assertEquals(alias, brand.icon, matcher.match("银行卡", "中午" + alias.lowercase() + "19块", emptyList()))
            }
        }
        assertEquals("burgerking", matcher.match(null, "Burger King", emptyList())?.value)
        assertEquals("kfc", matcher.match("ＫＰｒｏ", "", emptyList())?.value)
        assertTrue(matcher.keywords("招商银行 尾号4859", "楼下").single() == "楼下")
        assertNull(DisplayIcon.from("LOCAL_IMAGE", "../icon_x.webp"))
        assertNull(DisplayIcon.from("BRAND", "missing"))
    }

    @Test fun explicitChoiceThenExactRuleThenLongestThenBrand() {
        val rules = listOf(MerchantIconRule(keyword = "永利", iconType = "BRAND", iconValue = "kfc", updatedAt = 2),
            MerchantIconRule(keyword = "永利来", iconType = "BRAND", iconValue = "luckin", updatedAt = 1))
        assertEquals("luckin", matcher.match("麦当劳", "永利来分店", rules)?.value)
        assertEquals("kfc", matcher.match("永利", "永利来分店", rules)?.value)
        assertNull(matcher.match("永利", "麦当劳", rules, IconChoice(null)))
        assertEquals("cotti", matcher.match("永利", "麦当劳", rules, IconChoice(DisplayIcon("BRAND", "cotti")))?.value)
    }

    @Test fun manualSearchDetailAndCategoryTotalsStayAligned() = runBlocking {
        val id = ledger.recordTransaction(EXPENSE, 2800, dining, lunch, "麦当劳双吉", now)
        val categories = db.categoryDao().getAllOnce().associateBy { it.id }
        val rows = dao.observeSearch("麦当劳").first()
        assertEquals(dao.observeRecent().first(), rows)
        val tx = LedgerDataMapper.mapTransactionsToDayGroups(rows, categories).single().items.single()
        assertEquals("麦当劳", BrandIconRegistry.byKey[tx.displayIcon?.value]?.name)
        assertEquals("餐饮", tx.primaryCategory)
        assertEquals("午餐", tx.subCategory)
        val before = requireNotNull(dao.getById(id))
        matcher.change(db, id, IconChoice(DisplayIcon("BRAND", "kfc")))
        assertEquals(before.copy(customIconValue = "kfc", iconLocked = true), dao.getById(id))
        ledger.recordTransaction(EXPENSE, 1900, dining, lunch, "瑞幸", now)
        val total = dao.observePrimaryCategoryTotals(EXPENSE, 0L, now + 1).first().single()
        assertEquals(dining, total.primaryCategoryId)
        assertEquals(4700L, total.totalMinor)
        assertEquals(2, total.txCount)
        val sub = dao.observeSubCategoryTotals(EXPENSE, dining, 0L, now + 1).first().single()
        assertEquals(lunch, sub.subCategoryId)
        assertEquals(4700L, sub.totalMinor)
        assertEquals(2, sub.txCount)
    }

    @Test fun historyIsOptInAndResetIsDurable() = runBlocking {
        val id = ledger.recordTransaction(EXPENSE, 100, dining, lunch, "旧账", now)
        val row = requireNotNull(dao.getById(id))
        dao.update(row.copy(merchant = "招商银行 尾号4859", note = "如意馄饨"))
        assertNull(dao.getById(id)?.customIconType)
        assertEquals(1, matcher.matchHistory(db))
        assertEquals("ruyi", dao.getById(id)?.customIconValue)
        matcher.change(db, id, IconChoice(null))
        ledger.updateTransaction(id, EXPENSE, 100, dining, lunch, "KPro", now)
        assertEquals(0, matcher.matchHistory(db))
        assertNull(dao.getById(id)?.customIconValue)
        assertTrue(dao.getById(id)!!.iconLocked)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun localImageSquareDedupReferencesReuseAndReset() = runBlocking {
        val store = LocalBillIcons(context)
        val image = Bitmap.createBitmap(480, 240, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.RED)
        android.graphics.Canvas(image).drawRect(120f, 0f, 360f, 240f, android.graphics.Paint().apply { color = Color.BLUE })
        val name = store.save(image)
        assertEquals(name, store.save(image))
        assertEquals(listOf(name), store.list())
        val result = requireNotNull(store.load(name))
        assertEquals(192, result.width)
        assertEquals(192, result.height)
        assertTrue(Color.blue(result.getPixel(10, 10)) > 220)
        assertNull(store.load("icon_" + "0".repeat(32) + ".webp"))
        val choice = IconChoice(DisplayIcon("LOCAL_IMAGE", name), "永利来")
        val id = ledger.recordTransaction(EXPENSE, 100, dining, lunch, "永利来", now, iconChoice = choice)
        val next = ledger.recordTransaction(EXPENSE, 250, dining, lunch, "永利来晚餐", now)
        assertEquals(name, dao.getById(next)?.customIconValue)
        matcher.change(db, next, IconChoice(null))
        assertNull(dao.getById(next)?.customIconType)
        assertFalse(store.deleteUnused(db, name))
        db.icons().forget(db.icons().all().single().id)
        ledger.softDeleteTransaction(id)
        assertFalse(store.deleteUnused(db, name))
        ledger.restoreTransaction(id)
        matcher.change(db, id, IconChoice(null))
        assertFalse(db.icons().referenced(name))
        assertTrue(store.list().contains(name))
        assertTrue("Failed deleting unreferenced WebP", store.deleteUnused(db, name))
        assertNull(store.load(name))
    }

    @Test fun paymentMerchantProductAndAiUseTheSameMatcher() = runBlocking {
        val repo = AutoAccountingRepository(db, ledger)
        val signal = ParsedPaymentSignal("alipay-v1", PaymentSource.ALIPAY.packageName, EXPENSE,
            2800, "麦当劳餐厅", "one", now)
        val pending = requireNotNull(repo.enqueue(signal))
        val receipt = requireNotNull(repo.confirmSilently(pending.id))
        assertEquals("mcdonalds", receipt.displayIcon?.value)
        assertEquals(dining, dao.getById(receipt.transactionId)?.primaryCategoryId)
        val other = requireNotNull(repo.enqueue(signal.copy(merchant = "本地商店", product = "瑞幸咖啡", amountMinor = 2600, dedupKey = "two")))
        assertEquals("luckin", repo.confirmSilently(other.id)?.displayIcon?.value)
        val ai = BillioAi(db, clock = { now })
        val response = ai.send("中午瑞幸19块")
        val reply = requireNotNull(response.reply ?: response.proposal?.let { ai.confirm(it.id).reply })
        val bill = requireNotNull(dao.getById(reply.transactionIds.single()))
        assertEquals("luckin", bill.customIconValue)
        assertEquals(1900L, bill.amountMinor)
        assertEquals("饮品", db.categoryDao().getById(bill.primaryCategoryId)?.name)
        assertEquals("咖啡", db.categoryDao().getById(requireNotNull(bill.subCategoryId))?.name)
    }
}
