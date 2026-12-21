package com.foldledger.app.core.designsystem

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CategoryIconSpecTest {

    @Test
    fun standardIconKeys_normalizeToIcCatNamingConvention() {
        assertEquals("ic_cat_dining", CategoryIconRegistry.toResourceName("dining"))
        assertEquals("ic_cat_dining", CategoryIconRegistry.toResourceName("ic_cat_dining"))
        assertEquals("ic_cat_coffee", CategoryIconRegistry.toResourceName(null, "咖啡"))
        assertEquals("ic_cat_takeout", CategoryIconRegistry.toResourceName(null, "外卖"))
        assertEquals("ic_cat_salary", CategoryIconRegistry.toResourceName("SALARY"))
    }

    @Test
    fun slotSizes_matchDesignSpecification() {
        assertEquals(36f, CategoryIconSlot.LEDGER_LIST.sizeDp.value, 0.01f)
        assertEquals(40f, CategoryIconSlot.PRIMARY_GRID.sizeDp.value, 0.01f)
        assertEquals(24f, CategoryIconSlot.SUB_CATEGORY.sizeDp.value, 0.01f)
        assertEquals(18f, CategoryIconSlot.COMPACT_CONTEXT.sizeDp.value, 0.01f)
    }

    @Test
    fun missingOrCustomCategory_resolvesSafePlaceholderAndMonogramFallback() {
        CategoryIconRegistry.clearCacheForTesting()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val standard = CategoryIconRegistry.resolve(context, iconKey = "dining", categoryLabel = "餐饮")
        assertEquals("ic_cat_dining", standard.resourceName)
        assertEquals(CategoryIconGlyph.DINING, standard.glyph)

        val custom = CategoryIconRegistry.resolve(context, iconKey = "pet_supplies", categoryLabel = "宠物")
        assertEquals("ic_cat_pet_supplies", custom.resourceName)
        assertEquals(CategoryIconGlyph.CUSTOM_MONOGRAM, custom.glyph)
        assertEquals("宠", custom.monogramLabel)
        assertEquals(0, custom.drawableResId)

        val customWithParent = CategoryIconRegistry.resolve(
            context,
            iconKey = "cat_food",
            categoryLabel = "猫粮",
            parentIconKey = "shopping"
        )
        assertNotEquals(CategoryIconGlyph.CUSTOM_MONOGRAM, customWithParent.glyph)
        assertEquals(CategoryIconGlyph.SHOPPING, customWithParent.glyph)
    }
}
