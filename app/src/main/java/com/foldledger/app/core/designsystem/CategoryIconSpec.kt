package com.foldledger.app.core.designsystem

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 分类图标在不同场景下的视觉尺寸规范（点击热区需独立满足 >= 48.dp，不得直接等同图标尺寸）。
 */
enum class CategoryIconSlot(val sizeDp: Dp) {
    LEDGER_LIST(36.dp),
    PRIMARY_GRID(40.dp),
    SUB_CATEGORY(24.dp),
    COMPACT_CONTEXT(18.dp)
}

/**
 * 分类图标占位语义族群，用于在正式 3D PNG/WebP 资产导入前渲染低干扰极简占位图形，
 * 同时作为未知/自定义分类的统一回退标识。
 */
enum class CategoryIconGlyph {
    DINING,
    COFFEE,
    DRINK,
    TAKEOUT,
    SNACK,
    GROCERY,
    TRANSPORT,
    SUBWAY,
    TAXI,
    SHOPPING,
    APPAREL,
    DIGITAL,
    BEAUTY,
    DAILY,
    HOME,
    UTILITIES,
    ENTERTAINMENT,
    MOVIE,
    MEDICAL,
    STUDY,
    SALARY,
    FINANCE,
    GIFT,
    COMMUNICATION,
    SPORTS,
    OTHER,
    CUSTOM_MONOGRAM
}

@Immutable
data class CategoryIconMapping(
    val canonicalKey: String,
    val resourceName: String,
    val displayLabel: String,
    val glyph: CategoryIconGlyph,
    val fallbackParentKey: String? = null
)

@Immutable
data class ResolvedCategoryIcon(
    val canonicalKey: String,
    val resourceName: String,
    val drawableResId: Int,
    val fallbackParentResId: Int,
    val assetPath: String? = null,
    val fallbackParentAssetPath: String? = null,
    val glyph: CategoryIconGlyph,
    val monogramLabel: String
)

/**
 * 独立、可扩展的分类图标资源映射中心。
 * - 统一命名：`ic_cat_<key>`（支持透明 PNG / WebP 直接放入 res/drawable-*）。
 * - 热替换零改动：当资源存在时直接渲染原生 Drawable，缺失时自动回退父分类资源或低干扰占位图形。
 * - 自定义分类支持：未登记的 iconKey 会提取首字作为低干扰徽章回退，不破坏布局尺寸。
 */
object CategoryIconRegistry {

    const val RESOURCE_PREFIX = "ic_cat_"

    private val entries: List<CategoryIconMapping> = listOf(
        // 一级支出分类
        CategoryIconMapping("dining", "${RESOURCE_PREFIX}dining", "餐饮", CategoryIconGlyph.DINING),
        CategoryIconMapping("transport", "${RESOURCE_PREFIX}transport", "交通", CategoryIconGlyph.TRANSPORT),
        CategoryIconMapping("shopping", "${RESOURCE_PREFIX}shopping", "购物", CategoryIconGlyph.SHOPPING),
        CategoryIconMapping("daily", "${RESOURCE_PREFIX}daily", "日用", CategoryIconGlyph.DAILY),
        CategoryIconMapping("home", "${RESOURCE_PREFIX}home", "居住", CategoryIconGlyph.HOME),
        CategoryIconMapping("entertainment", "${RESOURCE_PREFIX}entertainment", "娱乐", CategoryIconGlyph.ENTERTAINMENT),
        CategoryIconMapping("medical", "${RESOURCE_PREFIX}medical", "医疗", CategoryIconGlyph.MEDICAL),
        CategoryIconMapping("study", "${RESOURCE_PREFIX}study", "学习", CategoryIconGlyph.STUDY),
        CategoryIconMapping("coffee", "${RESOURCE_PREFIX}coffee", "饮品/咖啡", CategoryIconGlyph.COFFEE),
        CategoryIconMapping("other", "${RESOURCE_PREFIX}other", "其他", CategoryIconGlyph.OTHER),
        // 常见扩展一级分类
        CategoryIconMapping("vegetable", "${RESOURCE_PREFIX}vegetable", "蔬菜", CategoryIconGlyph.GROCERY, "dining"),
        CategoryIconMapping("fruit", "${RESOURCE_PREFIX}fruit", "水果", CategoryIconGlyph.GROCERY, "dining"),
        CategoryIconMapping("snack", "${RESOURCE_PREFIX}snack", "零食", CategoryIconGlyph.SNACK, "dining"),
        CategoryIconMapping("sports", "${RESOURCE_PREFIX}sports", "运动", CategoryIconGlyph.SPORTS),
        CategoryIconMapping("gift", "${RESOURCE_PREFIX}gift", "礼物", CategoryIconGlyph.GIFT, "other"),
        CategoryIconMapping("communication", "${RESOURCE_PREFIX}communication", "通讯", CategoryIconGlyph.COMMUNICATION),
        CategoryIconMapping("apparel", "${RESOURCE_PREFIX}apparel", "服饰", CategoryIconGlyph.APPAREL, "shopping"),
        CategoryIconMapping("beauty", "${RESOURCE_PREFIX}beauty", "美容", CategoryIconGlyph.BEAUTY, "shopping"),
        // 一级收入分类
        CategoryIconMapping("salary", "${RESOURCE_PREFIX}salary", "工资", CategoryIconGlyph.SALARY),
        CategoryIconMapping("finance", "${RESOURCE_PREFIX}finance", "理财", CategoryIconGlyph.FINANCE),
        // 高频二级分类
        CategoryIconMapping("takeout", "${RESOURCE_PREFIX}takeout", "外卖", CategoryIconGlyph.TAKEOUT, "dining"),
        CategoryIconMapping("meal", "${RESOURCE_PREFIX}meal", "正餐", CategoryIconGlyph.DINING, "dining"),
        CategoryIconMapping("drink", "${RESOURCE_PREFIX}drink", "饮品", CategoryIconGlyph.DRINK, "coffee"),
        CategoryIconMapping("grocery", "${RESOURCE_PREFIX}grocery", "买菜", CategoryIconGlyph.GROCERY, "dining"),
        CategoryIconMapping("subway", "${RESOURCE_PREFIX}subway", "地铁", CategoryIconGlyph.SUBWAY, "transport"),
        CategoryIconMapping("taxi", "${RESOURCE_PREFIX}taxi", "打车", CategoryIconGlyph.TAXI, "transport"),
        CategoryIconMapping("parking", "${RESOURCE_PREFIX}parking", "停车", CategoryIconGlyph.TRANSPORT, "transport"),
        CategoryIconMapping("fuel", "${RESOURCE_PREFIX}fuel", "加油", CategoryIconGlyph.TRANSPORT, "transport"),
        CategoryIconMapping("train", "${RESOURCE_PREFIX}train", "高铁", CategoryIconGlyph.TRANSPORT, "transport"),
        CategoryIconMapping("digital", "${RESOURCE_PREFIX}digital", "数码", CategoryIconGlyph.DIGITAL, "shopping"),
        CategoryIconMapping("furniture", "${RESOURCE_PREFIX}furniture", "家居", CategoryIconGlyph.HOME, "shopping"),
        CategoryIconMapping("supermarket", "${RESOURCE_PREFIX}supermarket", "超市", CategoryIconGlyph.DAILY, "daily"),
        CategoryIconMapping("toiletries", "${RESOURCE_PREFIX}toiletries", "洗护", CategoryIconGlyph.DAILY, "daily"),
        CategoryIconMapping("cleaning", "${RESOURCE_PREFIX}cleaning", "清洁", CategoryIconGlyph.DAILY, "daily"),
        CategoryIconMapping("parcel", "${RESOURCE_PREFIX}parcel", "快递", CategoryIconGlyph.DAILY, "daily"),
        CategoryIconMapping("rent", "${RESOURCE_PREFIX}rent", "房租", CategoryIconGlyph.HOME, "home"),
        CategoryIconMapping("utilities", "${RESOURCE_PREFIX}utilities", "水电", CategoryIconGlyph.UTILITIES, "home"),
        CategoryIconMapping("property", "${RESOURCE_PREFIX}property", "物业", CategoryIconGlyph.HOME, "home"),
        CategoryIconMapping("broadband", "${RESOURCE_PREFIX}broadband", "宽带", CategoryIconGlyph.COMMUNICATION, "home"),
        CategoryIconMapping("movie", "${RESOURCE_PREFIX}movie", "电影", CategoryIconGlyph.MOVIE, "entertainment"),
        CategoryIconMapping("concert", "${RESOURCE_PREFIX}concert", "演出", CategoryIconGlyph.ENTERTAINMENT, "entertainment"),
        CategoryIconMapping("membership", "${RESOURCE_PREFIX}membership", "会员", CategoryIconGlyph.ENTERTAINMENT, "entertainment"),
        CategoryIconMapping("game", "${RESOURCE_PREFIX}game", "游戏", CategoryIconGlyph.ENTERTAINMENT, "entertainment"),
        CategoryIconMapping("pharmacy", "${RESOURCE_PREFIX}pharmacy", "买药", CategoryIconGlyph.MEDICAL, "medical"),
        CategoryIconMapping("clinic", "${RESOURCE_PREFIX}clinic", "门诊", CategoryIconGlyph.MEDICAL, "medical"),
        CategoryIconMapping("checkup", "${RESOURCE_PREFIX}checkup", "体检", CategoryIconGlyph.MEDICAL, "medical"),
        CategoryIconMapping("book", "${RESOURCE_PREFIX}book", "书籍", CategoryIconGlyph.STUDY, "study"),
        CategoryIconMapping("course", "${RESOURCE_PREFIX}course", "课程", CategoryIconGlyph.STUDY, "study"),
        CategoryIconMapping("software", "${RESOURCE_PREFIX}software", "软件", CategoryIconGlyph.DIGITAL, "study"),
        CategoryIconMapping("latte", "${RESOURCE_PREFIX}latte", "拿铁", CategoryIconGlyph.COFFEE, "coffee"),
        CategoryIconMapping("pour_over", "${RESOURCE_PREFIX}pour_over", "手冲", CategoryIconGlyph.COFFEE, "coffee"),
        CategoryIconMapping("tea", "${RESOURCE_PREFIX}tea", "茶饮", CategoryIconGlyph.DRINK, "coffee"),
        CategoryIconMapping("sparkling", "${RESOURCE_PREFIX}sparkling", "气泡水", CategoryIconGlyph.DRINK, "coffee"),
        CategoryIconMapping("bonus", "${RESOURCE_PREFIX}bonus", "奖金", CategoryIconGlyph.SALARY, "salary"),
        CategoryIconMapping("allowance", "${RESOURCE_PREFIX}allowance", "补贴", CategoryIconGlyph.SALARY, "salary"),
        CategoryIconMapping("fund", "${RESOURCE_PREFIX}fund", "基金", CategoryIconGlyph.FINANCE, "finance"),
        CategoryIconMapping("interest", "${RESOURCE_PREFIX}interest", "利息", CategoryIconGlyph.FINANCE, "finance"),
        CategoryIconMapping("dividend", "${RESOURCE_PREFIX}dividend", "分红", CategoryIconGlyph.FINANCE, "finance"),
        CategoryIconMapping("reimburse", "${RESOURCE_PREFIX}reimburse", "报销", CategoryIconGlyph.SALARY, "other"),
        CategoryIconMapping("refund", "${RESOURCE_PREFIX}refund", "退款", CategoryIconGlyph.OTHER, "other"),
        CategoryIconMapping("secondhand", "${RESOURCE_PREFIX}secondhand", "二手", CategoryIconGlyph.SHOPPING, "other")
    )

    private val byKey: Map<String, CategoryIconMapping> = entries.associateBy { it.canonicalKey }

    private val aliasToKey: Map<String, String> = mapOf(
        "餐饮" to "dining",
        "咖啡" to "coffee",
        "饮品" to "drink",
        "外卖" to "takeout",
        "正餐" to "meal",
        "零食" to "snack",
        "买菜" to "grocery",
        "蔬菜" to "vegetable",
        "水果" to "fruit",
        "交通" to "transport",
        "地铁" to "subway",
        "打车" to "taxi",
        "停车" to "parking",
        "加油" to "fuel",
        "高铁" to "train",
        "购物" to "shopping",
        "服饰" to "apparel",
        "数码" to "digital",
        "家居" to "furniture",
        "护肤" to "beauty",
        "美容" to "beauty",
        "日用" to "daily",
        "超市" to "supermarket",
        "洗护" to "toiletries",
        "清洁" to "cleaning",
        "快递" to "parcel",
        "居住" to "home",
        "房租" to "rent",
        "水电" to "utilities",
        "物业" to "property",
        "宽带" to "broadband",
        "娱乐" to "entertainment",
        "电影" to "movie",
        "演出" to "concert",
        "会员" to "membership",
        "游戏" to "game",
        "医疗" to "medical",
        "买药" to "pharmacy",
        "门诊" to "clinic",
        "体检" to "checkup",
        "学习" to "study",
        "书籍" to "book",
        "课程" to "course",
        "软件" to "software",
        "拿铁" to "latte",
        "手冲" to "pour_over",
        "茶饮" to "tea",
        "气泡水" to "sparkling",
        "工资" to "salary",
        "月薪" to "salary",
        "奖金" to "bonus",
        "补贴" to "allowance",
        "理财" to "finance",
        "基金" to "fund",
        "利息" to "interest",
        "分红" to "dividend",
        "报销" to "reimburse",
        "退款" to "refund",
        "二手" to "secondhand",
        "礼物" to "gift",
        "通讯" to "communication",
        "运动" to "sports",
        "其他" to "other",
        "人情" to "gift",
        "维修" to "other",
        "临时" to "other",
        "essentials" to "daily",
        "learning" to "study"
    )

    private val drawableIdCache = ConcurrentHashMap<String, Int>()

    fun allStandardMappings(): List<CategoryIconMapping> = entries

    fun normalizeIconKey(rawKey: String?, categoryLabel: String? = null): String {
        val trimmed = rawKey?.trim().orEmpty()
        val stripped = if (trimmed.startsWith(RESOURCE_PREFIX, ignoreCase = true)) {
            trimmed.substring(RESOURCE_PREFIX.length)
        } else {
            trimmed
        }
        val lower = stripped.lowercase(Locale.ROOT)
        if (lower in byKey) return lower
        aliasToKey[trimmed]?.let { return it }
        aliasToKey[categoryLabel?.trim().orEmpty()]?.let { return it }
        return if (lower.isNotEmpty()) {
            lower.replace(Regex("[^a-z0-9_]+"), "_").trim('_').ifEmpty { "custom" }
        } else {
            "custom"
        }
    }

    fun toResourceName(iconKey: String?, categoryLabel: String? = null): String {
        val canonical = normalizeIconKey(iconKey, categoryLabel)
        return "$RESOURCE_PREFIX$canonical"
    }

    fun mappingFor(iconKey: String?, categoryLabel: String? = null): CategoryIconMapping? {
        val canonical = normalizeIconKey(iconKey, categoryLabel)
        return byKey[canonical]
    }

    fun resolve(
        context: Context,
        iconKey: String?,
        categoryLabel: String? = null,
        parentIconKey: String? = null
    ): ResolvedCategoryIcon {
        // A custom category may share its label with a default while using a different explicit icon.
        val explicit = normalizeIconKey(iconKey)
        val canonical = if (explicit in byKey || CategoryIconCatalog.findByKey(context, explicit) != null) {
            explicit
        } else normalizeIconKey(iconKey, categoryLabel)
        val mapping = byKey[canonical]
        val resName = mapping?.resourceName ?: "$RESOURCE_PREFIX$canonical"
        val resId = lookupDrawableResId(context, resName)
        val catalogEntry = if (resId == 0) CategoryIconCatalog.findByKey(context, canonical) else null
        val assetPath = if (resId == 0) catalogEntry?.assetPath else null

        val fallbackParentKey = mapping?.fallbackParentKey ?: parentIconKey?.let { normalizeIconKey(it) }
        val fallbackParentResId = if (resId == 0 && assetPath == null && !fallbackParentKey.isNullOrBlank()) {
            lookupDrawableResId(context, "$RESOURCE_PREFIX$fallbackParentKey")
        } else {
            0
        }
        val fallbackParentAssetPath = if (
            resId == 0 &&
            assetPath == null &&
            fallbackParentResId == 0 &&
            !fallbackParentKey.isNullOrBlank()
        ) {
            CategoryIconCatalog.findByKey(context, fallbackParentKey)?.assetPath
        } else {
            null
        }

        val fallbackGlyph = mapping?.glyph
            ?: fallbackParentKey?.let { byKey[it]?.glyph }
            ?: CategoryIconGlyph.CUSTOM_MONOGRAM

        val monogram = categoryLabel?.trim()?.take(1)?.uppercase(Locale.ROOT).orEmpty().ifEmpty {
            canonical.take(1).uppercase(Locale.ROOT).ifEmpty { "类" }
        }

        return ResolvedCategoryIcon(
            canonicalKey = canonical,
            resourceName = resName,
            drawableResId = resId,
            fallbackParentResId = fallbackParentResId,
            assetPath = assetPath,
            fallbackParentAssetPath = fallbackParentAssetPath,
            glyph = fallbackGlyph,
            monogramLabel = monogram
        )
    }

    @SuppressLint("DiscouragedApi")
    private fun lookupDrawableResId(context: Context, resourceName: String): Int {
        if (resourceName == "${RESOURCE_PREFIX}custom") return 0
        val cacheKey = "${context.packageName}:$resourceName"
        return drawableIdCache.getOrPut(cacheKey) {
            context.resources.getIdentifier(resourceName, "drawable", context.packageName)
        }
    }

    fun clearCacheForTesting() {
        drawableIdCache.clear()
    }
}
