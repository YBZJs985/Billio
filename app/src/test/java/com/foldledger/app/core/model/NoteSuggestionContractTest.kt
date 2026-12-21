package com.foldledger.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSuggestionContractTest {

    @Test
    fun subCategorySuggestions_takePrecedenceSortedByFrequency_thenFallbackToPrimaryWithDeduplication() {
        val sub = listOf(
            NoteSuggestionItem("冰美式", frequency = 5, fromSubCategory = true),
            NoteSuggestionItem("手冲咖啡", frequency = 12, fromSubCategory = true)
        )
        val primary = listOf(
            NoteSuggestionItem("手冲咖啡", frequency = 99, fromSubCategory = false),
            NoteSuggestionItem("  冰美式 ", frequency = 50, fromSubCategory = false),
            NoteSuggestionItem("工作午餐", frequency = 20, fromSubCategory = false),
            NoteSuggestionItem("晚餐聚餐", frequency = 30, fromSubCategory = false)
        )

        val resolved = NoteSuggestionResolver.resolve(sub, primary, limit = 6)

        assertEquals(listOf("手冲咖啡", "冰美式", "晚餐聚餐", "工作午餐"), resolved.map { it.text })
        assertTrue(resolved[0].fromSubCategory)
        assertTrue(resolved[1].fromSubCategory)
        assertFalse(resolved[2].fromSubCategory)
        assertFalse(resolved[3].fromSubCategory)
    }

    @Test
    fun noSubCategorySelected_fallsBackPurelyToPrimarySortedByFrequency() {
        val primary = listOf(
            NoteSuggestionItem("A", frequency = 2, fromSubCategory = false),
            NoteSuggestionItem("B", frequency = 10, fromSubCategory = false),
            NoteSuggestionItem("", frequency = 99, fromSubCategory = false)
        )

        val resolved = NoteSuggestionResolver.resolve(emptyList(), primary, limit = 2)

        assertEquals(listOf("B", "A"), resolved.map { it.text })
    }
}
