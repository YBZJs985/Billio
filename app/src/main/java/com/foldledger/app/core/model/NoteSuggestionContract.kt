package com.foldledger.app.core.model

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * 备注推荐条目契约：
 * - 优先按二级分类词频降序展示；
 * - 二级分类未选或词条不足时，按一级分类词频降序去重回退。
 */
@Immutable
data class NoteSuggestionItem(
    val text: String,
    val frequency: Int,
    val fromSubCategory: Boolean
)

object NoteSuggestionResolver {

    private val whitespaceRegex = Regex("\\s+")

    fun normalize(note: String): String =
        note.trim().lowercase(Locale.ROOT).replace(whitespaceRegex, " ")

    fun resolve(
        subCategorySuggestions: List<NoteSuggestionItem>,
        primaryCategorySuggestions: List<NoteSuggestionItem>,
        limit: Int = 8
    ): List<NoteSuggestionItem> {
        val safeLimit = limit.coerceAtLeast(0)
        if (safeLimit == 0) return emptyList()

        val seenNormalized = LinkedHashSet<String>()
        val result = ArrayList<NoteSuggestionItem>(safeLimit)

        fun appendSorted(items: List<NoteSuggestionItem>, fromSub: Boolean) {
            items
                .sortedByDescending { it.frequency }
                .forEach { item ->
                    if (result.size >= safeLimit) return
                    val display = item.text.trim()
                    if (display.isEmpty()) return@forEach
                    val normalized = normalize(display)
                    if (seenNormalized.add(normalized)) {
                        result.add(
                            item.copy(
                                text = display,
                                fromSubCategory = fromSub
                            )
                        )
                    }
                }
        }

        appendSorted(subCategorySuggestions, fromSub = true)
        appendSorted(primaryCategorySuggestions, fromSub = false)
        return result
    }
}
