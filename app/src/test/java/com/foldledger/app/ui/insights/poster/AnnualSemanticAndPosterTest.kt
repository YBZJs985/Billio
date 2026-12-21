package com.foldledger.app.ui.insights.poster

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.data.annual.AnnualDecorStyle
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterDataBlock
import com.foldledger.app.core.data.annual.AnnualPosterTemplate
import com.foldledger.app.core.data.annual.AnnualPosterThemeMode
import com.foldledger.app.core.data.annual.AnnualSampleTier
import com.foldledger.app.core.data.annual.AnnualSemanticAnalyzer
import com.foldledger.app.core.data.annual.AnnualSemanticProfile
import com.foldledger.app.core.data.annual.AnnualTagEngine
import com.foldledger.app.core.data.subscriptions.RadarPayment
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.core.model.TransactionType
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import com.foldledger.app.ui.designpreview.PreviewScreenshotHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class AnnualSemanticAndPosterTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val start2026 = LocalDate.of(2026, 1, 1)
    private val end2026 = LocalDate.of(2026, 12, 14)

    private val categories = listOf(
        cat(1L, null, "餐饮美食", "dining"),
        cat(2L, 1L, "精品咖啡", "coffee"),
        cat(3L, 1L, "生鲜买菜", "vegetable"),
        cat(4L, null, "数码与AI", "digital"),
        cat(5L, 4L, "ChatGPT", "ai_chatgpt"),
        cat(6L, 4L, "Claude Code", "ai_claudecode"),
        cat(7L, null, "宠物生活", "ragdoll"),
        cat(8L, null, "交通旅行", "airplane"),
        cat(9L, 8L, "地铁通勤", "subway"),
        cat(10L, null, "文化娱乐", "game"),
        cat(11L, null, "居家品质", "shopping")
    ).associateBy { it.id }

    @Test
    fun refundAndTransferAccountingRulesAndSevenScenariosGenerateDistinctTagsAndPosters() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outDir = File("build/test-renders/annual-posters")
        outDir.mkdirs()

        // 1. 高消费 + 超长文本 + 转账排除(includeInTotals=false) + 全额退款剔除(amountMinor=0)
        val highTxs = buildList {
            // 大额重仓支出 + 超长备注压测
            add(tx(1, 38_860_088L, 2026, 10, 18, 15, 20, 11L, null, "2026双十一全球旗舰定制整屋家居与视听空间尾款超长备注绝不破版测试"))
            add(tx(2, 6_800_000L, 2026, 5, 2, 11, 10, 8L, null, "北海道全家机票与温泉度假酒店"))
            add(tx(3, 4_299_900L, 2026, 8, 15, 16, 45, 4L, null, "旗舰镜头与机身套装"))
            // 转账/理财划转（includeInTotals = false，必须被完全剔除！）
            add(tx(99, 99_000_000L, 2026, 6, 1, 10, 0, 11L, null, "银行卡互转不计入消费", includeInTotals = false))
            // 全额退款冲抵后净额为 0 的记录（必须被剔除！）
            add(tx(100, 0L, 2026, 7, 1, 10, 0, 4L, null, "已全额退货耳机"))
            for (i in 1..18) {
                add(tx(10L + i, 28_000L + i * 1_500L, 2026, (i % 12) + 1, (i % 25) + 1, 19, 30, 1L, null, "周末餐厅聚餐"))
            }
            for (i in 1..4) {
                add(tx(40L + i, 320_000L, 2026, i * 2, 12, 14, 0, 8L, null, "跨城高铁与酒店"))
            }
        }
        val highProfile = analyzeScenario(highTxs, refundMinor = 158_000L, refundCount = 4, trackedItems = 5)
        // 验证 99万转账未被计入净消费
        assertTrue(highProfile.totalNetExpenseMinor < 60_000_000L)
        val highTags = AnnualTagEngine.evaluate(highProfile)
        assertTrue(highTags.eligibleTags.any { it.id == "anchor_decider" })
        assertTrue(highTags.eligibleTags.any { it.id == "horizon_collector" })

        // 2. 极简低消费用户
        val lowTxs = (1..36).map { i ->
            tx(200L + i, 1_450L + (i % 5) * 300L, 2026, ((i - 1) % 12) + 1, (i * 2 % 27) + 1, 12, 15, 1L, 3L, "食堂与青菜水果")
        }
        val lowProfile = analyzeScenario(lowTxs)
        val lowTags = AnnualTagEngine.evaluate(lowProfile)
        assertTrue(lowTags.eligibleTags.any { it.id == "light_traveler" })
        assertTrue(lowTags.eligibleTags.any { it.id == "zero_spend_zen" })
        assertTrue(lowTags.eligibleTags.any { it.id == "micro_joy_weaver" })

        // 3. 数码与 AI 爱好者（最能展示 V52 新增 AI + 咖啡 3D 图标！）
        val techSubs = listOf(
            subEntity(1L, "ChatGPT Plus", "ai_chatgpt"),
            subEntity(2L, "Claude Code", "ai_claudecode"),
            subEntity(3L, "Cursor Pro", "ai_cursor"),
            subEntity(4L, "iCloud+", "membership")
        )
        val techRenewals = (1..10).map { i ->
            val sub = techSubs[i % techSubs.size]
            val due = start2026.plusDays(i * 25L).toEpochDay()
            RadarPayment(
                SubscriptionRenewalEntity(
                    id = i.toLong(),
                    subscriptionId = sub.id,
                    dueDay = due,
                    nextDueDay = due + 30L,
                    expectedMinor = 14_500L,
                    paidMinor = 14_500L,
                    paidDay = due,
                    transactionId = i.toLong()
                ),
                paid = 14_500L,
                net = 14_500L
            )
        }
        val techTxs = buildList {
            add(tx(301, 1_499_900L, 2026, 3, 12, 14, 20, 4L, null, "MacBook Pro M4 工作站"))
            add(tx(302, 399_900L, 2026, 9, 20, 23, 15, 4L, null, "4K 专业显示器"))
            add(tx(303, 28_800L, 2026, 4, 8, 23, 40, 4L, 5L, "OpenAI API Token 充值"))
            add(tx(304, 36_000L, 2026, 6, 19, 23, 10, 4L, 6L, "Claude Code Max 算力包"))
            for (i in 1..32) {
                val hr = if (i % 3 == 0) 23 else 10
                add(tx(310L + i, 2_200L, 2026, (i % 12) + 1, (i % 27) + 1, hr, 15, 1L, 2L, "冰美式手冲咖啡"))
            }
            for (i in 1..14) {
                add(tx(360L + i, 6_800L, 2026, (i % 12) + 1, (i * 2 % 27) + 1, 22, 50, 10L, null, "Steam 独立游戏与技术书"))
            }
        }
        val techProfile = analyzeScenario(
            techTxs,
            paidSubs = techRenewals,
            subsById = techSubs.associateBy { it.id },
            trackedItems = 4
        )
        val techTags = AnnualTagEngine.evaluate(techProfile)
        assertTrue(techTags.eligibleTags.any { it.id == "silicon_tamer" })
        assertTrue(techTags.eligibleTags.any { it.id == "gear_architect" })
        assertTrue(techTags.eligibleTags.any { it.id == "liquid_inspiration" })
        // 验证金额榜首(数码与AI)与频次榜首(餐饮美食)反差识别
        assertTrue(techProfile.amountVsFreqDiverged)

        // 4. 布偶猫宠物铲屎官（展示 V52 ragdoll + vegetables + camping 3D 图标！）
        val petTxs = buildList {
            for (m in 1..10) {
                add(tx(400L + m, 46_800L, 2026, m, 6, 20, 10, 7L, null, "布偶猫全价主食冻干与猫砂"))
                add(tx(420L + m, 19_800L, 2026, m, 18, 19, 40, 7L, null, "布偶猫罐头与驱虫护理"))
            }
            for (i in 1..22) {
                // 放在周六日
                val sat = LocalDate.of(2026, 1, 3).plusWeeks(i.toLong())
                add(tx(450L + i, 12_600L, sat.year, sat.monthValue, sat.dayOfMonth, 11, 30, 1L, 3L, "盒马鲜生买菜做饭"))
            }
        }
        val petProfile = analyzeScenario(petTxs)
        val petTags = AnnualTagEngine.evaluate(petProfile)
        assertTrue(petTags.eligibleTags.any { it.id == "fur_angel_investor" && it.iconKey == "ragdoll" })
        assertTrue(petTags.eligibleTags.any { it.id == "kitchen_poet" })
        assertTrue(petTags.eligibleTags.any { it.id == "weekend_glow" })

        // 5. 高频订阅用户
        val heavySubs = (1..6).map { subEntity(10L + it, "云服务$it", "ai_claude") }
        val heavyRenewals = (1..16).map { i ->
            val sub = heavySubs[i % heavySubs.size]
            val due = start2026.plusDays(i * 18L).toEpochDay()
            RadarPayment(
                SubscriptionRenewalEntity(
                    id = 100L + i,
                    subscriptionId = sub.id,
                    dueDay = due,
                    nextDueDay = due + 30L,
                    expectedMinor = 6_800L,
                    paidMinor = 6_800L,
                    paidDay = due,
                    transactionId = 100L + i
                ),
                paid = 6_800L,
                net = 6_800L
            )
        }
        val subTxs = (1..20).map { i ->
            tx(500L + i, 5_500L, 2026, (i % 12) + 1, (i % 26) + 1, 18, 30, 10L, null, "数字影音与阅读")
        }
        val subProfile = analyzeScenario(subTxs, paidSubs = heavyRenewals, subsById = heavySubs.associateBy { it.id }, refundMinor = 42_000L, refundCount = 3)
        val subTags = AnnualTagEngine.evaluate(subProfile)
        assertTrue(subTags.eligibleTags.any { it.id == "cloud_landlord" })
        assertTrue(subTags.eligibleTags.any { it.id == "refund_alchemist" })

        // 6. 账单极少用户（仅 3 笔）
        val sparseTxs = listOf(
            tx(601, 2_800L, 2026, 11, 2, 9, 30, 1L, 2L, "拿铁"),
            tx(602, 5_600L, 2026, 11, 5, 12, 30, 1L, null, "午饭"),
            tx(603, 12_900L, 2026, 12, 1, 20, 0, 10L, null, "新书")
        )
        val sparseProfile = analyzeScenario(sparseTxs)
        assertEquals(AnnualSampleTier.SPARSE, sparseProfile.sampleTier)
        val sparseTags = AnnualTagEngine.evaluate(sparseProfile)
        assertEquals("first_chapter", sparseTags.eligibleTags.first().id)

        // 7. 空账本用户（0 笔）
        val emptyProfile = analyzeScenario(emptyList())
        assertEquals(AnnualSampleTier.EMPTY, emptyProfile.sampleTier)
        val emptyTags = AnnualTagEngine.evaluate(emptyProfile)
        assertTrue(emptyTags.eligibleTags.isEmpty())

        // === 批量渲染三套模板 × 深浅色对照 + 各典型画像海报成品 ===
        val techMonthly = monthlyPointsFrom(techTxs)
        for (template in AnnualPosterTemplate.entries) {
            for (theme in listOf(AnnualPosterThemeMode.LIGHT, AnnualPosterThemeMode.DARK)) {
                val cfg = AnnualPosterConfig(
                    template = template,
                    themeMode = theme,
                    selectedTagIds = techTags.defaultSelectedIds,
                    enabledBlocks = AnnualPosterDataBlock.entries.toSet(),
                    hideSensitiveAmounts = false,
                    decorStyle = AnnualDecorStyle.LIVELY
                )
                val bmp = AnnualPosterRenderer.render(
                    context = context,
                    profile = techProfile,
                    monthlyPoints = techMonthly,
                    through = end2026,
                    eligibleTags = techTags.eligibleTags,
                    config = cfg,
                    currentAppIsDark = false
                )
                assertEquals(1080, bmp.width)
                assertTrue(bmp.height >= 1400)
                savePng(bmp, File(outDir, "template_${template.name.lowercase()}_${theme.name.lowercase()}.png"))
            }
        }

        // 渲染宠物用户（Stickers 浅/深）、高消费超长文本（Editorial）、极简低消费（Persona）、隐私脱敏模式、极少账单与空账本
        savePng(
            AnnualPosterRenderer.render(
                context, petProfile, monthlyPointsFrom(petTxs), end2026, petTags.eligibleTags,
                AnnualPosterConfig(
                    template = AnnualPosterTemplate.STICKERS,
                    themeMode = AnnualPosterThemeMode.LIGHT,
                    selectedTagIds = petTags.eligibleTags.take(5).map { it.id }
                ),
                false
            ),
            File(outDir, "scenario_pet_stickers_light.png")
        )
        savePng(
            AnnualPosterRenderer.render(
                context, highProfile, monthlyPointsFrom(highTxs), end2026, highTags.eligibleTags,
                AnnualPosterConfig(
                    template = AnnualPosterTemplate.EDITORIAL,
                    themeMode = AnnualPosterThemeMode.DARK,
                    selectedTagIds = highTags.defaultSelectedIds,
                    enabledBlocks = AnnualPosterDataBlock.entries.toSet()
                ),
                true
            ),
            File(outDir, "scenario_high_spend_long_text_dark.png")
        )
        savePng(
            AnnualPosterRenderer.render(
                context, lowProfile, monthlyPointsFrom(lowTxs), end2026, lowTags.eligibleTags,
                AnnualPosterConfig(
                    template = AnnualPosterTemplate.PERSONA,
                    themeMode = AnnualPosterThemeMode.LIGHT,
                    selectedTagIds = lowTags.defaultSelectedIds
                ),
                false
            ),
            File(outDir, "scenario_low_spend_persona_light.png")
        )
        savePng(
            AnnualPosterRenderer.render(
                context, techProfile, techMonthly, end2026, techTags.eligibleTags,
                AnnualPosterConfig(
                    template = AnnualPosterTemplate.EDITORIAL,
                    themeMode = AnnualPosterThemeMode.LIGHT,
                    selectedTagIds = techTags.defaultSelectedIds,
                    hideSensitiveAmounts = true
                ),
                true // 即使应用处于深色，强制选择 LIGHT 也必须输出浅色隐私海报！
            ),
            File(outDir, "scenario_privacy_hidden_editorial_light.png")
        )
        savePng(
            AnnualPosterRenderer.render(
                context, emptyProfile, emptyList(), end2026, emptyTags.eligibleTags,
                AnnualPosterConfig(template = AnnualPosterTemplate.EDITORIAL, themeMode = AnnualPosterThemeMode.DARK),
                true
            ),
            File(outDir, "scenario_empty_ledger_dark.png")
        )
        assertFalse(PosterTemplateEditorial.sanitizeQuoteForPrivacy("全年日均净支出 ¥32.00", true).contains("¥"))
    }

    private fun analyzeScenario(
        txs: List<TransactionEntity>,
        paidSubs: List<RadarPayment> = emptyList(),
        subsById: Map<Long, SubscriptionEntity> = emptyMap(),
        refundMinor: Long = 0L,
        refundCount: Int = 0,
        trackedItems: Int = 0
    ): AnnualSemanticProfile = AnnualSemanticAnalyzer.analyze(
        year = 2026,
        startDate = start2026,
        throughDate = end2026,
        zone = zone,
        netExpenseTransactions = txs,
        totalIncomeMinor = 24_000_000L,
        totalRefundMinor = refundMinor,
        refundTxCount = refundCount,
        categoriesById = categories,
        paidSubscriptions = paidSubs,
        subscriptionsById = subsById,
        trackedLifecycleItems = trackedItems
    )

    private fun monthlyPointsFrom(txs: List<TransactionEntity>): List<ReportPoint> {
        val valid = txs.filter { it.includeInTotals && !it.isDeleted && it.amountMinor > 0L }
        return (1..12).map { m ->
            val mStart = LocalDate.of(2026, m, 1)
            val mEnd = mStart.plusMonths(1)
            val sMs = mStart.atStartOfDay(zone).toInstant().toEpochMilli()
            val eMs = mEnd.atStartOfDay(zone).toInstant().toEpochMilli()
            val list = valid.filter { it.occurredAtEpochMs in sMs until eMs }
            val exp = list.fold(0L) { a, b -> a + b.amountMinor }
            ReportPoint(mStart, mEnd, expense = exp, income = 2_000_000L, expenseCount = list.size, incomeCount = 1)
        }
    }

    private fun savePng(bitmap: Bitmap, target: File) {
        FileOutputStream(target).use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        PreviewScreenshotHelper.verifyBitmapNotBlank(target)
    }

    private fun cat(id: Long, parentId: Long?, name: String, iconKey: String) = CategoryEntity(
        id = id,
        parentId = parentId,
        type = TransactionType.EXPENSE,
        name = name,
        iconKey = iconKey,
        colorToken = "gold",
        sortOrder = id.toInt(),
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L
    )

    private fun tx(
        id: Long,
        minor: Long,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        primaryId: Long,
        subId: Long?,
        note: String,
        includeInTotals: Boolean = true
    ): TransactionEntity {
        val ms = LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
        return TransactionEntity(
            id = id,
            type = TransactionType.EXPENSE,
            amountMinor = minor,
            occurredAtEpochMs = ms,
            primaryCategoryId = primaryId,
            subCategoryId = subId,
            note = note,
            includeInTotals = includeInTotals,
            createdAtEpochMs = ms,
            updatedAtEpochMs = ms
        )
    }

    private fun subEntity(id: Long, name: String, iconKey: String) = SubscriptionEntity(
        id = id,
        name = name,
        iconKey = iconKey,
        themeKey = "gold",
        expectedMinor = 14_500L,
        primaryCategoryId = 4L,
        subCategoryId = null,
        startDay = start2026.toEpochDay(),
        nextDueDay = end2026.toEpochDay(),
        anchorDay = 1,
        cycle = "MONTH",
        customDays = null,
        autoRenew = true,
        reminderDays = "1",
        reminderMinute = 540,
        note = "",
        status = "ACTIVE",
        iconSourceType = SubscriptionIconSource.CAT3D.name
    )
}
