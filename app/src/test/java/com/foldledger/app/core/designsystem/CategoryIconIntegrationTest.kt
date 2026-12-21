package com.foldledger.app.core.designsystem

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class CategoryIconIntegrationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        CategoryIconRegistry.clearCacheForTesting()
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun all61DefaultMappings_resolveToRealNonZeroDrawableResources() {
        val mappings = CategoryIconRegistry.allStandardMappings()
        assertEquals(61, mappings.size)

        val missing = mappings.filter { mapping ->
            val resolved = CategoryIconRegistry.resolve(
                context = context,
                iconKey = mapping.canonicalKey,
                categoryLabel = mapping.displayLabel
            )
            resolved.drawableResId == 0
        }

        assertTrue(
            "以下正式默认分类缺失 drawable 资源: ${missing.joinToString { it.resourceName }}",
            missing.isEmpty()
        )
    }

    @Test
    fun legacyAndChineseAliases_resolveToExpectedOfficialDrawables() {
        val dailyFromEssentials = CategoryIconRegistry.resolve(context, "essentials")
        assertEquals("ic_cat_daily", dailyFromEssentials.resourceName)
        assertTrue(dailyFromEssentials.drawableResId != 0)

        val studyFromLearning = CategoryIconRegistry.resolve(context, "learning")
        assertEquals("ic_cat_study", studyFromLearning.resourceName)
        assertTrue(studyFromLearning.drawableResId != 0)

        val pourOverFromCn = CategoryIconRegistry.resolve(context, null, categoryLabel = "手冲")
        assertEquals("ic_cat_pour_over", pourOverFromCn.resourceName)
        assertTrue(pourOverFromCn.drawableResId != 0)
    }

    @Test
    fun missingSubCategoryWithKnownParent_fallsBackToParentOfficialDrawable() {
        val resolved = CategoryIconRegistry.resolve(
            context = context,
            iconKey = "unknown_brunch_item",
            categoryLabel = "早午餐",
            parentIconKey = "dining"
        )
        assertEquals(0, resolved.drawableResId)
        assertTrue(resolved.fallbackParentResId != 0)
    }

    @Test
    fun unknownCustomCategoryWithoutParent_fallsBackToMonogramBadge() {
        val resolved = CategoryIconRegistry.resolve(
            context = context,
            iconKey = "my_custom_pet",
            categoryLabel = "猫猫"
        )
        assertEquals(0, resolved.drawableResId)
        assertEquals(0, resolved.fallbackParentResId)
        assertEquals(CategoryIconGlyph.CUSTOM_MONOGRAM, resolved.glyph)
        assertEquals("猫", resolved.monogramLabel)
    }

    @Test
    fun icons2_explicitKeyWinsAndRecentSelectionsAreOrdered() {
        val key = "xiaomi_18_fold_red"
        assertEquals("foldledger_icons/ext/$key.webp", CategoryIconRegistry.resolve(context, key, "数码").assetPath)
        assertEquals(key, CategoryIconCatalog.search(context, "西野红").single().iconKey)
        assertTrue(CategoryIconCatalog.search(context, "职业").any { it.iconKey == "photographer" })
        listOf(key, "coffee", key, "invalid_key").forEach { CategoryIconCatalog.recordSelection(context, it) }
        val recent = CategoryIconCatalog.search(context, "", CategoryIconCatalog.GROUP_RECENT)
        assertEquals(listOf(key, "coffee"), recent.take(2).map { it.iconKey })
        val brands = com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry(context)
        assertEquals("googleone", brands.search("google one").single().id)
        assertEquals(133, brands.brands.map { it.id }.distinct().size)
        assertEquals(133, brands.brands.map { it.localIconPath }.distinct().size)
        brands.brands.forEach { brand ->
            val path = requireNotNull(brand.localIconPath)
            assertTrue(path.startsWith("foldledger_icons/"))
            context.assets.open(path).use { assertTrue(it.read() != -1) }
        }
        assertEquals("openai", brands.findById("openai")?.id)
        assertEquals("claudecode", brands.search("Claude Code").single().id)
    }

    @Test
    fun iconCatalog_containsAll595SelectableIcons_excludes4Alternates_andOpensEveryExtensionAsset() {
        CategoryIconCatalog.clearCacheForTesting()
        val allIcons = CategoryIconCatalog.allIcons(context)
        assertEquals(595, allIcons.size)

        val defaults = allIcons.filter { it.isDefault }
        val extensions = allIcons.filter { !it.isDefault }
        assertEquals(61, defaults.size)
        assertEquals(534, extensions.size)
        assertEquals(595, allIcons.map { it.iconKey }.distinct().size)

        // 备选图标不得进入正式库，也不得替换默认图标
        assertTrue(allIcons.none { it.iconKey.contains("alt_") || it.assetPath?.contains("alternates") == true })

        // 验证 534 枚扩展资产文件均存在于 assets 且可成功打开
        extensions.forEach { entry ->
            val path = requireNotNull(entry.assetPath) { "扩展图标缺失 assetPath: ${entry.iconKey}" }
            context.assets.open(path).use { stream ->
                assertTrue("扩展图标为空字节: $path", stream.read() != -1)
            }
            val resolved = CategoryIconRegistry.resolve(context, entry.iconKey, entry.nameZh)
            assertEquals(0, resolved.drawableResId)
            assertEquals(path, resolved.assetPath)
        }

        // 中文/英文/别名关键词检索命中验证
        assertTrue(CategoryIconCatalog.search(context, "咖啡").any { it.iconKey == "coffee" })
        assertTrue(CategoryIconCatalog.search(context, "salary").any { it.iconKey == "salary" })
        assertTrue(CategoryIconCatalog.search(context, "零跑").any { it.iconKey == "a10" })
        assertTrue(CategoryIconCatalog.search(context, "相机").isNotEmpty())
        assertTrue(CategoryIconCatalog.groups(context).isNotEmpty())

        // 第二轮个人补充图标增量检索与资产解析验证
        for ((query, key) in mapOf("github COPILOT" to "ai_githubcopilot", "猫 布偶" to "ragdoll",
            "反重力" to "ai_antigravity", "宠物医院" to "vet")) {
            assertTrue(CategoryIconCatalog.search(context, query).any { it.iconKey == key })
        }
        assertEquals(10, CategoryIconCatalog.search(context, "", "dogs").size)
        assertEquals("foldledger_icons/ext/corgi.webp",
            CategoryIconRegistry.resolve(context, "corgi", "餐饮", "dog").assetPath)
        val round2Expected = mapOf(
            "高德顺风车" to "amap_rideshare",
            "滴滴顺风车" to "didi_rideshare",
            "哈啰顺风" to "hello_rideshare",
            "codex" to "codex_3d",
            "qoder" to "qoder_3d",
            "gemini" to "gemini_3d",
            "关键帧" to "keyframe_channel",
            "购车" to "a10_purchase"
        )
        round2Expected.forEach { (query, expectedKey) ->
            val hits = CategoryIconCatalog.search(context, query)
            assertTrue("检索 '$query' 未命中 '$expectedKey'", hits.any { it.iconKey == expectedKey })
            val resolved = CategoryIconRegistry.resolve(context, expectedKey, query)
            assertEquals("foldledger_icons/ext/$expectedKey.webp", resolved.assetPath)
        }
    }
}
