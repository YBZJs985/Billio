package com.foldledger.app.core.data

import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteAndIconRecommenderTest {

    private val sampleCategories = listOf(
        PreviewCategory(
            id = 1L,
            name = "餐饮",
            icon = PreviewIconKey.DINING,
            iconKeyOverride = "food",
            subCategories = listOf("咖啡", "正餐", "外卖", "水果"),
            subCategoryIds = mapOf("咖啡" to 101L, "正餐" to 102L, "外卖" to 103L, "水果" to 104L),
            subCategoryIconKeys = mapOf("咖啡" to "coffee", "正餐" to "food", "外卖" to "takeout", "水果" to "fruit")
        ),
        PreviewCategory(
            id = 2L,
            name = "交通",
            icon = PreviewIconKey.TRANSPORT,
            iconKeyOverride = "transport",
            subCategories = listOf("地铁", "打车", "加油"),
            subCategoryIds = mapOf("地铁" to 201L, "打车" to 202L, "加油" to 203L),
            subCategoryIconKeys = mapOf("地铁" to "subway", "打车" to "taxi", "加油" to "fuel")
        ),
        PreviewCategory(
            id = 3L,
            name = "宠物",
            icon = PreviewIconKey.OTHER,
            iconKeyOverride = "pet",
            subCategories = listOf("猫粮", "医疗"),
            subCategoryIds = mapOf("猫粮" to 301L, "医疗" to 302L),
            subCategoryIconKeys = mapOf("猫粮" to "pet_food", "医疗" to "medical")
        ),
        PreviewCategory(
            id = 4L,
            name = "数码",
            icon = PreviewIconKey.SHOPPING,
            iconKeyOverride = "digital",
            subCategories = listOf("软件订阅", "外设"),
            subCategoryIds = mapOf("软件订阅" to 401L, "外设" to 402L),
            subCategoryIconKeys = mapOf("软件订阅" to "software", "外设" to "keyboard")
        )
    )

    @Test
    fun noteCategoryRecommender_recommendsPrimaryAndSubCategoriesFromNote() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val coffee = NoteCategoryRecommender.recommend(context, "瑞幸冰拿铁", sampleCategories)
        assertTrue(coffee.isNotEmpty())
        assertEquals(1L, coffee.first().primaryId)
        assertEquals("咖啡", coffee.first().subCategoryName)

        val pet = NoteCategoryRecommender.recommend(context, "布偶猫冻干猫粮", sampleCategories)
        assertTrue(pet.isNotEmpty())
        assertEquals(3L, pet.first().primaryId)
        assertEquals("猫粮", pet.first().subCategoryName)

        val taxi = NoteCategoryRecommender.recommend(context, "高德打车回家", sampleCategories)
        assertTrue(taxi.isNotEmpty())
        assertEquals(2L, taxi.first().primaryId)
        assertEquals("打车", taxi.first().subCategoryName)
    }

    @Test
    fun noteCategoryRecommender_prioritizesHistoricalUserNoteStats() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val stats = listOf(
            NoteUsageStatEntity(
                categoryId = 402L,
                normalizedNote = "老王小店",
                displayNote = "老王小店",
                useCount = 12,
                lastUsedAtEpochMs = System.currentTimeMillis()
            )
        )
        val recs = NoteCategoryRecommender.recommend(context, "老王小店", sampleCategories, historicalStats = stats)
        assertTrue(recs.isNotEmpty())
        assertEquals(4L, recs.first().primaryId)
        assertEquals("外设", recs.first().subCategoryName)
    }

    @Test
    fun categoryIconCatalog_recommendsMatchingIconsForCategoryNames() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val coffeeIcons = CategoryIconCatalog.recommendForName(context, "精品咖啡", limit = 6)
        assertTrue(coffeeIcons.isNotEmpty())
        assertTrue(coffeeIcons.any { it.iconKey.contains("coffee") || it.nameZh.contains("咖啡") })

        val petIcons = CategoryIconCatalog.recommendForName(context, "布偶猫", limit = 6)
        assertTrue(petIcons.isNotEmpty())
        assertTrue(petIcons.any { it.iconKey.contains("cat") || it.iconKey.contains("pet") || it.nameZh.contains("猫") })

        val gymIcons = CategoryIconCatalog.recommendForName(context, "健身房", limit = 6)
        assertTrue(gymIcons.isNotEmpty())
        assertTrue(gymIcons.any { it.iconKey.contains("fitness") || it.iconKey.contains("sport") || it.nameZh.contains("健身") })
    }
}
