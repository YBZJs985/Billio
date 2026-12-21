package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType

enum class CategoryOriginTag {
    PERSONAL_TEMPLATE,
    SYSTEM_DEFAULT_EXTRA,
    CUSTOM_OR_UNKNOWN
}

data class CategoryOriginClassification(
    val tag: CategoryOriginTag,
    val label: String,
    val isTemplateMatch: Boolean
)

data class CategoryOperationPreview(
    val actionLabel: String,
    val affectedActiveTxCount: Int,
    val affectedSubCategoryCount: Int,
    val nameConflictSubNames: List<String> = emptyList(),
    val summaryNote: String
)

data class CategoryNameVerificationItem(
    val type: TransactionType,
    val primaryName: String,
    val currentTemplateName: String,
    val suggestedName: String?,
    val note: String
)

object CategoryOriginClassifier {

    private val templatePrimaryKeys: Set<Pair<TransactionType, String>> by lazy {
        PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate
            .map { it.type to normalizeKey(it.name) }
            .toHashSet()
    }

    private val templateSubKeys: Set<Triple<TransactionType, String, String>> by lazy {
        PersonalCategoryTemplateCatalog.xiaoheiPersonalTemplate.flatMap { primary ->
            val pKey = normalizeKey(primary.name)
            primary.subCategories.map { sub ->
                Triple(primary.type, pKey, normalizeKey(sub.name))
            }
        }.toHashSet()
    }

    fun classify(
        category: CategoryEntity,
        parentName: String?
    ): CategoryOriginClassification {
        val normName = normalizeKey(category.name)
        val isTemplateMatch = if (category.parentId == null) {
            (category.type to normName) in templatePrimaryKeys
        } else {
            val normParent = parentName?.let(::normalizeKey)
            normParent != null && Triple(category.type, normParent, normName) in templateSubKeys
        }
        return when {
            isTemplateMatch -> CategoryOriginClassification(
                tag = CategoryOriginTag.PERSONAL_TEMPLATE,
                label = "个人模板",
                isTemplateMatch = true
            )
            category.isSystemDefault -> CategoryOriginClassification(
                tag = CategoryOriginTag.SYSTEM_DEFAULT_EXTRA,
                label = "默认额外",
                isTemplateMatch = false
            )
            else -> CategoryOriginClassification(
                tag = CategoryOriginTag.CUSTOM_OR_UNKNOWN,
                label = "自定义/来源未明",
                isTemplateMatch = false
            )
        }
    }

    private fun normalizeKey(raw: String): String = raw.trim().lowercase()
}
