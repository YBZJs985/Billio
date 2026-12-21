package com.foldledger.app.core.data.importer

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.model.TransactionType
import java.util.Locale

object CategoryAutoMatcher {

    private data class AliasRule(
        val type: TransactionType,
        val targetPrimaryName: String,
        val targetSubName: String?,
        val fallbackIconKey: String
    )

    private val aliasRules: Map<String, AliasRule> = mapOf(
        "饮料" to AliasRule(TransactionType.EXPENSE, "饮品", "饮品", "drink"),
        "奶茶" to AliasRule(TransactionType.EXPENSE, "饮品", "茶饮", "tea"),
        "买菜" to AliasRule(TransactionType.EXPENSE, "餐饮", "买菜", "grocery"),
        "聚餐" to AliasRule(TransactionType.EXPENSE, "餐饮", "正餐", "meal"),
        "快餐" to AliasRule(TransactionType.EXPENSE, "餐饮", "正餐", "meal"),
        "甜点" to AliasRule(TransactionType.EXPENSE, "餐饮", "零食", "snack"),
        "水电煤" to AliasRule(TransactionType.EXPENSE, "居住", "水电", "utilities"),
        "生活缴费" to AliasRule(TransactionType.EXPENSE, "居住", "水电", "utilities"),
        "买药" to AliasRule(TransactionType.EXPENSE, "医疗", "买药", "pharmacy"),
        "门诊" to AliasRule(TransactionType.EXPENSE, "医疗", "门诊", "clinic"),
        "理发" to AliasRule(TransactionType.EXPENSE, "日用", "洗护", "toiletries"),
        "洗护" to AliasRule(TransactionType.EXPENSE, "日用", "洗护", "toiletries"),
        "电影" to AliasRule(TransactionType.EXPENSE, "娱乐", "电影", "movie"),
        "游戏" to AliasRule(TransactionType.EXPENSE, "娱乐", "游戏", "game"),
        "学习办公" to AliasRule(TransactionType.EXPENSE, "学习", null, "study"),
        "充电" to AliasRule(TransactionType.EXPENSE, "交通", "加油", "a10_charging"),
        "洗车" to AliasRule(TransactionType.EXPENSE, "交通", null, "a10_wash"),
        "汽车" to AliasRule(TransactionType.EXPENSE, "交通", null, "a10"),
        "车车" to AliasRule(TransactionType.EXPENSE, "交通", null, "a10_accessories"),
        "车价" to AliasRule(TransactionType.EXPENSE, "交通", null, "a10_loan"),
        "保费" to AliasRule(TransactionType.EXPENSE, "交通", null, "a10_insurance"),
        "保养" to AliasRule(TransactionType.EXPENSE, "汽车", "保养", "a10_service"),
        "旅行" to AliasRule(TransactionType.EXPENSE, "娱乐", null, "travel"),
        "家人" to AliasRule(TransactionType.EXPENSE, "其他", "人情", "gift"),
        "生日礼物" to AliasRule(TransactionType.EXPENSE, "其他", "人情", "gift"),
        "红包" to AliasRule(TransactionType.INCOME, "工资", "奖金", "bonus"),
        "兼职" to AliasRule(TransactionType.INCOME, "工资", "补贴", "allowance"),
        "分红" to AliasRule(TransactionType.INCOME, "理财", null, "dividend"),
        "二手出售" to AliasRule(TransactionType.INCOME, "其他", "二手", "secondhand"),
        "退款" to AliasRule(TransactionType.INCOME, "其他", "退款", "refund"),
        "其他收入" to AliasRule(TransactionType.INCOME, "其他", null, "other"),
        "其他支出" to AliasRule(TransactionType.EXPENSE, "其他", null, "other")
    )

    private val iconSuggestionKeywords: Map<String, String> = mapOf(
        "顺风车" to "taxi",
        "打车" to "taxi",
        "停车" to "parking",
        "房租" to "rent",
        "快递" to "parcel",
        "数码" to "digital",
        "服饰" to "apparel",
        "水果" to "fruit",
        "零食" to "snack",
        "运动" to "sports",
        "通讯" to "communication",
        "话费" to "communication",
        "彩票" to "lottery",
        "借出" to "borrow",
        "经营" to "commission_income",
        "Codex" to "developer_tool",
        "Qoder" to "automation_service",
        "Gemini" to "model_subscription",
        "关键帧" to "production",
        "家庭支出" to "family_support"
    )

    private data class MatchOutcome(
        val decision: CategoryMappingDecision,
        val confidence: MappingConfidence,
        val reason: String,
        val ambiguousCandidates: List<CategoryMappingDecision.MapToExisting> = emptyList()
    )

    fun buildCategoryMappingGroups(
        candidates: List<ParsedRecordCandidate>,
        existingCategories: List<CategoryEntity>
    ): List<CategoryMappingGroup> {
        val active = existingCategories.filter { !it.isArchived }
        val grouped = candidates.groupBy {
            CategoryMappingKey(
                type = it.type,
                rawPrimaryCategory = it.rawPrimaryCategory.trim().ifEmpty { "其他" },
                rawSubCategory = it.rawSubCategory?.trim()?.takeIf { s -> s.isNotEmpty() }
            )
        }

        return grouped.entries
            .sortedWith(compareByDescending<Map.Entry<CategoryMappingKey, List<ParsedRecordCandidate>>> { it.value.size }
                .thenBy { it.key.type.name }
                .thenBy { it.key.rawPrimaryCategory })
            .map { (key, rows) ->
                val outcome = recommend(key, active)
                CategoryMappingGroup(
                    key = key,
                    rowCount = rows.size,
                    totalAmountMinor = rows.sumOf { it.amountMinor },
                    recommendedDecision = outcome.decision,
                    confidence = outcome.confidence,
                    suggestionReason = outcome.reason,
                    ambiguousCandidates = outcome.ambiguousCandidates
                )
            }
    }

    private fun recommend(
        key: CategoryMappingKey,
        activeCategories: List<CategoryEntity>
    ): MatchOutcome {
        val sameType = activeCategories.filter { it.type == key.type }
        val primaries = sameType.filter { it.parentId == null }
        val subs = sameType.filter { it.parentId != null }

        val rawPrimaryNorm = normalizeName(key.rawPrimaryCategory)
        val rawSub = key.rawSubCategory
        val rawSubNorm = rawSub?.let(::normalizeName)

        if (rawSubNorm != null) {
            val matchedPrimary = primaries.firstOrNull { normalizeName(it.name) == rawPrimaryNorm }
            if (matchedPrimary != null) {
                val matchedSub = subs.firstOrNull {
                    it.parentId == matchedPrimary.id && normalizeName(it.name) == rawSubNorm
                }
                if (matchedSub != null) {
                    return MatchOutcome(
                        CategoryMappingDecision.MapToExisting(matchedPrimary.id, matchedSub.id),
                        MappingConfidence.EXACT,
                        "精确匹配已有二级分类「${matchedPrimary.name} · ${matchedSub.name}」"
                    )
                }
                return MatchOutcome(
                    CategoryMappingDecision.CreateNewSub(
                        parentPrimaryId = matchedPrimary.id,
                        parentPrimaryName = matchedPrimary.name,
                        name = rawSub!!,
                        iconKey = suggestIconKey(rawSub, matchedPrimary.iconKey)
                    ),
                    MappingConfidence.ALIAS_SUGGESTION,
                    "匹配一级「${matchedPrimary.name}」，建议新建二级「$rawSub」"
                )
            }
            return MatchOutcome(
                CategoryMappingDecision.CreateNew(key.rawPrimaryCategory, rawSub),
                MappingConfidence.NEEDS_USER_CHOICE,
                "待确认：可新建「${key.rawPrimaryCategory} · $rawSub」或映射至现有分类"
            )
        }

        // 同时排查同收支类型下的同名一级分类与同名二级分类：例如存在一级「汽车」与二级「交通·汽车」时触发同名冲突确认
        val matchingPrimaries = primaries.filter { normalizeName(it.name) == rawPrimaryNorm }
        val matchingSubs = subs.filter { normalizeName(it.name) == rawPrimaryNorm }
        val conflictCandidates = ArrayList<Pair<CategoryMappingDecision.MapToExisting, String>>()
        for (p in matchingPrimaries) {
            conflictCandidates.add(
                CategoryMappingDecision.MapToExisting(p.id, null) to "一级「${p.name}」"
            )
        }
        for (s in matchingSubs) {
            val parent = primaries.firstOrNull { it.id == s.parentId }
            if (parent != null) {
                conflictCandidates.add(
                    CategoryMappingDecision.MapToExisting(parent.id, s.id) to "二级「${parent.name}·${s.name}」"
                )
            }
        }

        if (conflictCandidates.size > 1) {
            val candidateLabels = conflictCandidates.joinToString(" / ") { it.second }
            return MatchOutcome(
                decision = conflictCandidates.first().first,
                confidence = MappingConfidence.AMBIGUOUS_CONFLICT,
                reason = "存在同名多义冲突（$candidateLabels），请确认归属或逐笔调整",
                ambiguousCandidates = conflictCandidates.map { it.first }
            )
        }

        if (matchingPrimaries.size == 1 && matchingSubs.isEmpty()) {
            val exactPrimary = matchingPrimaries.single()
            return MatchOutcome(
                CategoryMappingDecision.MapToExisting(exactPrimary.id, null),
                MappingConfidence.EXACT,
                "精确匹配现有一级分类「${exactPrimary.name}」"
            )
        }

        if (matchingSubs.size == 1 && matchingPrimaries.isEmpty()) {
            val sub = matchingSubs.single()
            val parent = primaries.firstOrNull { it.id == sub.parentId }
            if (parent != null) {
                return MatchOutcome(
                    CategoryMappingDecision.MapToExisting(parent.id, sub.id),
                    MappingConfidence.EXACT,
                    "匹配已有二级分类「${parent.name} · ${sub.name}」"
                )
            }
        }

        val alias = aliasRules[key.rawPrimaryCategory]
        if (alias != null && alias.type == key.type) {
            val aliasPrimary = primaries.firstOrNull { normalizeName(it.name) == normalizeName(alias.targetPrimaryName) }
            if (aliasPrimary != null) {
                val aliasSub = alias.targetSubName?.let { subName ->
                    subs.firstOrNull { it.parentId == aliasPrimary.id && normalizeName(it.name) == normalizeName(subName) }
                }
                val targetLabel = if (aliasSub != null) "${aliasPrimary.name} · ${aliasSub.name}" else aliasPrimary.name
                return MatchOutcome(
                    CategoryMappingDecision.MapToExisting(aliasPrimary.id, aliasSub?.id),
                    MappingConfidence.ALIAS_SUGGESTION,
                    "推荐映射至「$targetLabel」（待您确认，可自由修改）"
                )
            }
        }

        val suggestedIcon = suggestIconKey(key.rawPrimaryCategory, "other")
        return MatchOutcome(
            CategoryMappingDecision.CreateNewPrimary(
                name = key.rawPrimaryCategory,
                iconKey = suggestedIcon
            ),
            MappingConfidence.NEEDS_USER_CHOICE,
            "未匹配现有分类，可新建一级分类「${key.rawPrimaryCategory}」或映射至现有分类"
        )
    }

    fun suggestIconKey(categoryName: String, fallback: String): String {
        aliasRules[categoryName]?.fallbackIconKey?.let { return it }
        for ((kw, icon) in iconSuggestionKeywords) {
            if (categoryName.contains(kw, ignoreCase = true)) return icon
        }
        val normalized = CategoryIconRegistry.normalizeIconKey(categoryName, categoryName)
        return if (normalized != "custom" && CategoryIconRegistry.mappingFor(normalized) != null) {
            normalized
        } else {
            fallback
        }
    }

    private fun normalizeName(raw: String): String = raw.trim().lowercase(Locale.ROOT)
}
