package com.foldledger.app.core.data.subscriptions

import android.content.Context
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class SubscriptionBrandGroup(
    val id: String,
    val label: String
)

@Serializable
internal data class SubscriptionBrandTemplate(
    val id: String,
    val name: String,
    val en: String = "",
    val aliases: List<String> = emptyList(),
    val group: String,
    val cat: String = "other",
    val cycle: String = "MONTH",
    val color: String = "#5B626E",
    val glyph: String = "",
    val license: String = "monogram_placeholder",
    val approvedAssetPath: String? = null,
    val localIconPath: String? = null
)

@Serializable
private data class BrandRegistryPayload(
    val groups: List<SubscriptionBrandGroup> = emptyList(),
    val popular: List<String> = emptyList(),
    val brands: List<SubscriptionBrandTemplate> = emptyList()
)

/** Offline templates. Local icon provenance is tracked separately from trademark permissions. */
internal class SubscriptionBrandRegistry(context: Context) {

    private val payload: BrandRegistryPayload by lazy {
        val json = Json { ignoreUnknownKeys = true }
        val text = context.applicationContext.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
        json.decodeFromString<BrandRegistryPayload>(text)
    }

    private val byId: Map<String, SubscriptionBrandTemplate> by lazy {
        payload.brands.associateBy { it.id }
    }

    val groups: List<SubscriptionBrandGroup> get() = payload.groups
    val brands: List<SubscriptionBrandTemplate> get() = payload.brands
    val popularBrands: List<SubscriptionBrandTemplate> by lazy {
        payload.popular.mapNotNull { byId[it] }
    }

    fun findById(id: String): SubscriptionBrandTemplate? = byId[id]

    fun search(query: String, groupId: String? = null): List<SubscriptionBrandTemplate> {
        val q = query.trim().lowercase()
        return payload.brands.filter { item ->
            val groupOk = groupId.isNullOrBlank() || groupId == "all" || item.group == groupId
            if (!groupOk) return@filter false
            if (q.isEmpty()) return@filter true
            item.name.lowercase().contains(q) ||
                item.en.lowercase().contains(q) ||
                item.id.lowercase().contains(q) ||
                item.aliases.any { it.lowercase().contains(q) }
        }
    }

    fun sortFrequent(usage: List<SubscriptionBrandUsageEntity>, limit: Int = 12): List<SubscriptionBrandTemplate> {
        return usage
            .asSequence()
            .filter { it.pinned || it.useCount > 0 }
            .sortedWith(
                compareByDescending<SubscriptionBrandUsageEntity> { it.pinned }
                    .thenByDescending { it.useCount }
                    .thenByDescending { it.lastUsedEpochMs }
                    .thenBy { it.brandId }
            )
            .mapNotNull { byId[it.brandId] }
            .take(limit)
            .toList()
    }

    companion object {
        const val ASSET_PATH = "foldledger_subscriptions/brand_registry.json"
    }
}
