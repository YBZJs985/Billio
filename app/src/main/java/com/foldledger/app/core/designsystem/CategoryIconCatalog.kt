package com.foldledger.app.core.designsystem

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

@Immutable
@Serializable
data class IconGroupMeta(
    val id: String,
    val nameZh: String
)

@Immutable
@Serializable
data class CategoryIconCatalogEntry(
    val iconKey: String,
    val nameZh: String,
    val group: String,
    val groupNameZh: String,
    val isDefault: Boolean,
    val assetPath: String? = null,
    val keywords: List<String> = emptyList()
)

@Serializable
internal data class CategoryIconIndexSummary(
    val totalAssetsInManifest: Int = 0,
    val defaultsCount: Int = 0,
    val extensionsCount: Int = 0,
    val excludedAlternatesCount: Int = 0,
    val totalSelectableCount: Int = 0
)

@Serializable
internal data class CategoryIconIndexPayload(
    val version: Int = 1,
    val summary: CategoryIconIndexSummary = CategoryIconIndexSummary(),
    val groups: List<IconGroupMeta> = emptyList(),
    val icons: List<CategoryIconCatalogEntry> = emptyList()
)

/**
 * 正式分类图标的运行时索引目录。
 * - 严格按稳定 iconKey 映射，不依赖文件或列表顺序；
 * - 备选（alternate）图标不纳入正式索引，也不替换默认图标。
 */
object CategoryIconCatalog {

    const val INDEX_ASSET_PATH = "foldledger_icons/icon_index.json"
    const val GROUP_ALL = "all"
    const val GROUP_DEFAULTS = "defaults"

    const val GROUP_RECENT = "recent"
    private const val RECENT_LIMIT = 24

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("category_icon_picker", Context.MODE_PRIVATE)

    @Synchronized
    fun recordSelection(context: Context, key: String) {
        val canonical = findByKey(context, key)?.iconKey ?: return
        val prefs = preferences(context)
        val history = prefs.getString(GROUP_RECENT, "").orEmpty().split(',').filter { it.isNotBlank() }
        val recent = (listOf(canonical) + history).distinct().take(RECENT_LIMIT)
        prefs.edit { putString(GROUP_RECENT, recent.joinToString(",")) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedPayload: CategoryIconIndexPayload? = null

    @Volatile
    private var cachedByKey: Map<String, CategoryIconCatalogEntry>? = null

    private fun ensureLoaded(context: Context): CategoryIconIndexPayload {
        cachedPayload?.let { return it }
        synchronized(this) {
            cachedPayload?.let { return it }
            val payload = context.assets.open(INDEX_ASSET_PATH).bufferedReader(Charsets.UTF_8).use { reader ->
                json.decodeFromString<CategoryIconIndexPayload>(reader.readText())
            }
            cachedByKey = payload.icons.associateBy { it.iconKey.lowercase(Locale.ROOT) }
            cachedPayload = payload
            return payload
        }
    }

    @Volatile private var itemPayload: CategoryIconIndexPayload? = null

    internal fun itemIcons(context: Context): CategoryIconIndexPayload = itemPayload ?: synchronized(this) {
        itemPayload ?: context.assets.open("item_icons/index.json").bufferedReader().use {
            json.decodeFromString<CategoryIconIndexPayload>(it.readText())
        }.also { itemPayload = it }
    }

    fun groups(context: Context): List<IconGroupMeta> = ensureLoaded(context).groups

    fun allIcons(context: Context): List<CategoryIconCatalogEntry> = ensureLoaded(context).icons

    fun preload(context: Context) {
        ensureLoaded(context.applicationContext)
    }

    fun findByKey(context: Context, rawKey: String?): CategoryIconCatalogEntry? {
        if (rawKey.isNullOrBlank()) return null
        if (rawKey.startsWith("obj_")) return itemIcons(context).icons.firstOrNull { it.iconKey == rawKey }
        ensureLoaded(context)
        val normalized = CategoryIconRegistry.normalizeIconKey(rawKey)
        return cachedByKey?.get(normalized) ?: cachedByKey?.get(rawKey.trim().lowercase(Locale.ROOT))
    }

    // Avoid indexing during startup. Build once on the first non-empty search.
    @Volatile private var searchIndex: Map<String, String>? = null

    private fun searchableText(all: List<CategoryIconCatalogEntry>): Map<String, String> =
        searchIndex ?: synchronized(this) {
            searchIndex ?: all.associate { entry ->
                entry.iconKey to (listOf(entry.iconKey, entry.nameZh, entry.groupNameZh) + entry.keywords)
                    .joinToString(" ").lowercase(Locale.ROOT)
            }.also { searchIndex = it }
        }

    fun search(
        context: Context,
        query: String,
        groupId: String = GROUP_ALL,
        includeItems: Boolean = false
    ): List<CategoryIconCatalogEntry> {
        val regular = ensureLoaded(context).icons
        val all = if (includeItems) itemIcons(context).icons + regular else regular
        val groupFiltered = when (groupId) {
            GROUP_ALL -> all
            GROUP_RECENT -> preferences(context).getString(GROUP_RECENT, "").orEmpty()
                .split(',').mapNotNull { key -> all.firstOrNull { it.iconKey == key } }
            GROUP_DEFAULTS -> all.filter { it.isDefault }
            else -> all.filter { it.group == groupId }
        }
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return groupFiltered

        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val index = searchableText(regular)
        return groupFiltered.filter { entry ->
            val text = index[entry.iconKey] ?: (listOf(entry.nameZh, entry.groupNameZh) + entry.keywords).joinToString(" ").lowercase(Locale.ROOT)
            tokens.all { it in text }
        }
    }

    /**
     * 根据用户输入的分类名称智能排序并优先推荐高度相关的 3D 图标（覆盖 595 枚全库资产）。
     */
    fun recommendForName(
        context: Context,
        rawName: String,
        limit: Int = 8
    ): List<CategoryIconCatalogEntry> {
        val query = rawName.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return emptyList()
        val all = ensureLoaded(context).icons
        val autoKey = com.foldledger.app.core.data.importer.CategoryAutoMatcher
            .suggestIconKey(rawName, fallback = "")
            .takeIf { it.isNotBlank() && it != "other" }
        val chars = query.filter { it.code > 0x2E80 }.toSet()

        val scored = all.mapNotNull { entry ->
            var score = 0
            val nameLower = entry.nameZh.lowercase(Locale.ROOT)
            val keyLower = entry.iconKey.lowercase(Locale.ROOT)
            val groupLower = entry.groupNameZh.lowercase(Locale.ROOT)
            val kwLower = entry.keywords.map { it.lowercase(Locale.ROOT) }

            if (autoKey != null && entry.iconKey.equals(autoKey, ignoreCase = true)) score += 130
            if (nameLower == query || keyLower == query) score += 120
            else if (nameLower.startsWith(query) || query.startsWith(nameLower)) score += 90
            else if (nameLower.contains(query)) score += 78

            if (kwLower.any { it == query }) score += 82
            else if (kwLower.any { it.contains(query) || (it.length >= 2 && query.contains(it)) }) score += 52

            if (groupLower.contains(query) || (groupLower.length >= 2 && query.contains(groupLower))) score += 28

            if (score == 0 && chars.isNotEmpty()) {
                val overlap = chars.count { ch -> nameLower.contains(ch) || kwLower.any { it.contains(ch) } }
                if (overlap > 0) score += overlap * 18
            }
            if (entry.isDefault && score > 0) score += 4
            if (score > 0) entry to score else null
        }

        return scored
            .sortedWith(compareByDescending<Pair<CategoryIconCatalogEntry, Int>> { it.second }.thenBy { !it.first.isDefault })
            .take(limit)
            .map { it.first }
    }

    internal fun clearCacheForTesting() {
        searchIndex = null
        cachedPayload = null
        cachedByKey = null
    }
}
