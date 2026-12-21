package com.foldledger.app.core.data.annual

import com.foldledger.app.core.model.MoneyFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal object AnnualTagEngine {

    fun evaluate(profile: AnnualSemanticProfile): AnnualTagEvaluation {
        if (profile.sampleTier == AnnualSampleTier.EMPTY) {
            return AnnualTagEvaluation(emptyList(), emptyList())
        }

        val candidates = mutableListOf<AnnualPersonaTag>()

        // 微样本专属诚实标签（1..11 笔有效账单，不强行做性格或集中度推断）
        if (profile.sampleTier == AnnualSampleTier.SPARSE) {
            if (profile.expenseTxCount > 0) {
                candidates += AnnualPersonaTag(
                    id = "first_chapter",
                    title = "新篇起笔者",
                    badgeCode = "CHAPTER ONE",
                    group = AnnualTagGroup.TEMPORAL,
                    iconKey = profile.topByAmount.firstOrNull()?.iconKey ?: "book",
                    tone = AnnualStickerTone.GOLD,
                    priority = 95,
                    confidence = 92,
                    reasonTitle = "真实开启年度账本记录",
                    reasonDetail = "今年共记下 ${profile.expenseTxCount} 笔有效支出，每一本值得翻阅的生活长卷都始于最初的几行数字。",
                    metricBadge = "${profile.expenseTxCount} RECORDS"
                )
            }
            if (profile.aiToolCount >= 2) addSiliconTamer(profile, candidates)
            if (profile.petAffinity.txCount >= 2) addTreatGiver(profile, candidates)
            if (profile.subscriptionPaidCount >= 3) addCloudLandlord(profile, candidates)
            addCuratedPersonalityPalette(profile, candidates)
            val sortedSparse = candidates.distinctBy { it.id }.sortedWith(
                compareByDescending<AnnualPersonaTag> { it.priority }.thenByDescending { it.confidence }
            )
            return AnnualTagEvaluation(
                eligibleTags = sortedSparse,
                defaultSelectedIds = sortedSparse.take(3).map { it.id }
            )
        }

        // === 1. 饮食与风味组 (FLAVOR) ===
        val coffeeRatio = profile.coffeeTeaCount.toFloat() / profile.expenseTxCount.coerceAtLeast(1)
        if (profile.coffeeTeaCount >= 20 || (profile.coffeeTeaCount >= 10 && coffeeRatio >= 0.18f)) {
            val interval = String.format(Locale.US, "%.1f", profile.elapsedDays.toFloat() / profile.coffeeTeaCount)
            candidates += AnnualPersonaTag(
                id = "liquid_inspiration",
                title = "液体灵感家",
                badgeCode = "LIQUID MUSE",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "coffee",
                tone = AnnualStickerTone.GOLD,
                priority = 90,
                confidence = (72 + (profile.coffeeTeaCount / 2)).coerceAtMost(98),
                reasonTitle = "高频咖啡与茶饮风味补给",
                reasonDetail = "全年记录了 ${profile.coffeeTeaCount} 笔咖啡与茶饮，平均每 $interval 天就有一杯风味仪式。",
                metricBadge = "${profile.coffeeTeaCount} CUPS"
            )
        }
        val groceryInDining = if (profile.diningTotalCount > 0) {
            profile.homeGroceryCount.toFloat() / profile.diningTotalCount
        } else 0f
        if (profile.homeGroceryCount >= 15 && groceryInDining >= 0.34f) {
            val pct = (groceryInDining * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "kitchen_poet",
                title = "烟火主理人",
                badgeCode = "HOME BISTRO",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "vegetable",
                tone = AnnualStickerTone.MINT,
                priority = 86,
                confidence = (70 + pct / 3).coerceAtMost(96),
                reasonTitle = "持续投入生鲜食材与自家餐桌",
                reasonDetail = "生鲜与买菜记录达 ${profile.homeGroceryCount} 笔，在饮食消费频次中撑起了 $pct% 的自家烟火气。",
                metricBadge = "${profile.homeGroceryCount} GROCERY"
            )
        }
        if (profile.lateNightDiningCount >= 8) {
            candidates += AnnualPersonaTag(
                id = "midnight_diner",
                title = "深夜胃口收留所",
                badgeCode = "NIGHT BITES",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "late_night",
                tone = AnnualStickerTone.CORAL,
                priority = 83,
                confidence = (68 + profile.lateNightDiningCount * 2).coerceAtMost(95),
                reasonTitle = "夜间 22 点后的热食慰藉",
                reasonDetail = "全年有 ${profile.lateNightDiningCount} 笔饮食发生在 22:00 之后，夜色里总有热气腾腾的落脚处。",
                metricBadge = "${profile.lateNightDiningCount} NIGHTS"
            )
        }
        val diningSlice = profile.topByAmount.firstOrNull {
            AnnualDomainRules.isDining(it.iconKey, it.name, null, "", null)
        }
        if (diningSlice != null && diningSlice.amountShare >= 0.32f && profile.diningTotalCount >= 28) {
            val pct = (diningSlice.amountShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "flavor_explorer",
                title = "风味巡游者",
                badgeCode = "TASTE ROVER",
                group = AnnualTagGroup.FLAVOR,
                iconKey = diningSlice.iconKey,
                tone = AnnualStickerTone.CORAL,
                priority = 78,
                confidence = (66 + pct / 2).coerceAtMost(93),
                reasonTitle = "饮食占据年度核心生活权重",
                reasonDetail = "全年用 ${profile.diningTotalCount} 顿好饭犒劳味蕾，饮食开支占年度净消费的 $pct%。",
                metricBadge = "$pct% FLAVOR"
            )
        }

        // === 2. 科技、AI 与数字生活组 (DIGITAL) ===
        if (profile.aiToolCount >= 3) {
            addSiliconTamer(profile, candidates)
        }
        if (profile.techAffinity.amountShare >= 0.22f && profile.techAffinity.txCount >= 3) {
            val pct = (profile.techAffinity.amountShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "gear_architect",
                title = "装备策展人",
                badgeCode = "GEAR CURATOR",
                group = AnnualTagGroup.DIGITAL,
                iconKey = profile.techAffinity.representativeIconKey,
                tone = AnnualStickerTone.OBSIDIAN,
                priority = 89,
                confidence = (72 + pct / 2).coerceAtMost(97),
                reasonTitle = "数码与生产力硬件显著投入",
                reasonDetail = "科技与硬件相关投入共 ${profile.techAffinity.txCount} 笔，占全年净消费的 $pct%，好工具自己会说话。",
                metricBadge = "$pct% TECH"
            )
        }
        if (profile.subscriptionPaidCount >= 6 || profile.distinctSubscriptionCount >= 4) {
            addCloudLandlord(profile, candidates)
        }

        // === 3. 宠物陪伴组 (PET) ===
        if (profile.petAffinity.txCount >= 6 && (profile.petAffinity.activeMonths >= 2 || profile.petAffinity.amountShare >= 0.08f)) {
            candidates += AnnualPersonaTag(
                id = "fur_angel_investor",
                title = "毛孩子天使投资",
                badgeCode = "PAW PATRON",
                group = AnnualTagGroup.PET,
                iconKey = profile.petAffinity.representativeIconKey,
                tone = AnnualStickerTone.GOLD,
                priority = 96,
                confidence = (78 + profile.petAffinity.txCount).coerceAtMost(99),
                reasonTitle = "跨月份持续的宠物照料投入",
                reasonDetail = "全年为毛孩子记下 ${profile.petAffinity.txCount} 笔开销，横跨 ${profile.petAffinity.activeMonths} 个月的柔软陪伴。",
                metricBadge = "${profile.petAffinity.txCount} PAW CARE"
            )
        } else if (profile.petAffinity.txCount in 3..5) {
            addTreatGiver(profile, candidates)
        }

        // === 4. 出行与空间轨迹组 (MOBILITY) ===
        if (profile.travelCount >= 4 || (profile.travelCount >= 2 && profile.travelShare >= 0.14f)) {
            candidates += AnnualPersonaTag(
                id = "horizon_collector",
                title = "地平线收集者",
                badgeCode = "HORIZON SEEKER",
                group = AnnualTagGroup.MOBILITY,
                iconKey = "airplane",
                tone = AnnualStickerTone.SKY,
                priority = 88,
                confidence = (72 + profile.travelCount * 3).coerceAtMost(96),
                reasonTitle = "机酒与远途探索印记鲜明",
                reasonDetail = "全年记录了 ${profile.travelCount} 笔机酒与远行支出，把寻常日子折叠进了几段看世界的旅途。",
                metricBadge = "${profile.travelCount} VOYAGES"
            )
        }
        if (profile.commuteCount >= 30) {
            candidates += AnnualPersonaTag(
                id = "urban_metronome",
                title = "城市节拍器",
                badgeCode = "CITY PULSE",
                group = AnnualTagGroup.MOBILITY,
                iconKey = "subway",
                tone = AnnualStickerTone.SKY,
                priority = 76,
                confidence = (68 + profile.commuteCount / 4).coerceAtMost(92),
                reasonTitle = "高规律性的城市日常通勤",
                reasonDetail = "全年累计 ${profile.commuteCount} 次市内出行记录，在城市脉络里踩出了稳定的生活鼓点。",
                metricBadge = "${profile.commuteCount} TRIPS"
            )
        }

        // === 5. 时间光谱与消费节律组 (TEMPORAL) ===
        val quietRatio = profile.quietDays.toFloat() / profile.elapsedDays.coerceAtLeast(1)
        if (profile.elapsedDays >= 60 && quietRatio >= 0.56f) {
            candidates += AnnualPersonaTag(
                id = "zero_spend_zen",
                title = "留白生活家",
                badgeCode = "QUIET DAYS",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "tea",
                tone = AnnualStickerTone.MINT,
                priority = 84,
                confidence = (70 + (quietRatio * 25).roundToInt()).coerceAtMost(95),
                reasonTitle = "超过半数日子保持零消费留白",
                reasonDetail = "在统计期 ${profile.elapsedDays} 天里，有 ${profile.quietDays} 天未产生任何支出记录，不被物欲填满的日子同样清朗。",
                metricBadge = "${profile.quietDays} QUIET DAYS"
            )
        }
        if (profile.activeDays >= 110 || (profile.elapsedDays >= 60 && profile.activeDays.toFloat() / profile.elapsedDays >= 0.58f)) {
            candidates += AnnualPersonaTag(
                id = "daily_chronicler",
                title = "生活编年史家",
                badgeCode = "LIFE ARCHIVIST",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "book",
                tone = AnnualStickerTone.GOLD,
                priority = 82,
                confidence = (72 + profile.activeDays / 12).coerceAtMost(96),
                reasonTitle = "高密度持续记录生活点滴",
                reasonDetail = "全年在 ${profile.activeDays} 个日子里留下了账单刻度，最长连续记账 ${profile.longestStreakDays} 天。",
                metricBadge = "${profile.activeDays} ACTIVE DAYS"
            )
        }
        val lateShare = profile.timeSlotShares[AnnualTimeSlot.LATE_NIGHT] ?: 0f
        if (profile.timedTxCount >= 12 && lateShare >= 0.22f) {
            val pct = (lateShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "moonlight_voyager",
                title = "夜航船长",
                badgeCode = "NIGHT VOYAGER",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "late_night",
                tone = AnnualStickerTone.VIOLET,
                priority = 85,
                confidence = (68 + pct).coerceAtMost(95),
                reasonTitle = "夜间 22:30 后消费活跃度显著",
                reasonDetail = "在含精确时间的账单中，有 $pct% 诞生于 22:30 之后，灵感与生活常在夜间苏醒。",
                metricBadge = "$pct% AFTER 22:30"
            )
        }
        if (profile.weekendAmountShare >= 0.43f) {
            val pct = (profile.weekendAmountShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "weekend_glow",
                title = "周末充电桩",
                badgeCode = "WEEKEND GLOW",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "camping",
                tone = AnnualStickerTone.CORAL,
                priority = 80,
                confidence = (66 + (pct - 28)).coerceAtMost(94),
                reasonTitle = "消费重心显著向周末汇聚",
                reasonDetail = "全年 $pct% 的消费在周六与周日释放，工作日克制运转，休息日认真生活。",
                metricBadge = "$pct% WEEKEND"
            )
        }

        // === 6. 金额结构与消费哲学组 (STRUCTURE) ===
        if (profile.expenseTxCount >= 15 && profile.top3TxShare >= 0.45f) {
            val pct = (profile.top3TxShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "anchor_decider",
                title = "重仓主义者",
                badgeCode = "BIG ANCHOR",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = profile.topByAmount.firstOrNull()?.iconKey ?: "shopping",
                tone = AnnualStickerTone.OBSIDIAN,
                priority = 87,
                confidence = (70 + pct / 3).coerceAtMost(96),
                reasonTitle = "少数关键决策主导年度总预算",
                reasonDetail = "全年最核心的 3 笔支出占去了 $pct% 的净消费，平日克制，重要决定从不含糊。",
                metricBadge = "TOP3 · $pct%"
            )
        }
        if (profile.expenseTxCount >= 20 && profile.microTxCountRatio >= 0.68f) {
            val pct = (profile.microTxCountRatio * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "micro_joy_weaver",
                title = "小确幸织造机",
                badgeCode = "MICRO JOYS",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = "pastry",
                tone = AnnualStickerTone.GOLD,
                priority = 83,
                confidence = (68 + pct / 4).coerceAtMost(95),
                reasonTitle = "高频微额日常构建生活质感",
                reasonDetail = "全年 $pct% 的账单单笔不超过 35 元，比起昂贵的奇观，你更擅长在日常里收集具体的小快乐。",
                metricBadge = "$pct% MICRO"
            )
        }
        if (profile.elapsedDays >= 30 && profile.dailyAverageMinor in 1L..4_500L) {
            candidates += AnnualPersonaTag(
                id = "light_traveler",
                title = "低功耗漫游者",
                badgeCode = "LIGHT PACE",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = "bicycle",
                tone = AnnualStickerTone.MINT,
                priority = 86,
                confidence = 88,
                reasonTitle = "极简清爽的日常物质消耗",
                reasonDetail = "统计期内日均净消费仅 ${MoneyFormatter.formatDisplay(profile.dailyAverageMinor)}，轻装简行，自在从容。",
                metricBadge = "MINIMALIST"
            )
        }
        val top1 = profile.topByAmount.firstOrNull()
        if (top1 != null && top1.amountShare >= 0.50f && profile.expenseTxCount >= 15) {
            val pct = (top1.amountShare * 100).roundToInt()
            candidates += AnnualPersonaTag(
                id = "deep_focus",
                title = "单点深耕派",
                badgeCode = "DEEP FOCUS",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = top1.iconKey,
                tone = AnnualStickerTone.VIOLET,
                priority = 79,
                confidence = (68 + pct / 3).coerceAtMost(94),
                reasonTitle = "单一领域占据过半年度预算",
                reasonDetail = "仅「${top1.name}」一项便占去全年 $pct% 的净消费，钱花在哪里，生活的重心就在哪里。",
                metricBadge = "$pct% FOCUS"
            )
        } else if (profile.distinctPrimaryCategories >= 6 && profile.top1Share <= 0.30f) {
            candidates += AnnualPersonaTag(
                id = "omni_curator",
                title = "生活多面手",
                badgeCode = "OMNI CURATOR",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = "hobby_craft",
                tone = AnnualStickerTone.SKY,
                priority = 77,
                confidence = (68 + profile.distinctPrimaryCategories * 2).coerceAtMost(92),
                reasonTitle = "均衡覆盖多元生活维度",
                reasonDetail = "支出均匀跨越了 ${profile.distinctPrimaryCategories} 个一级分类且无单一垄断，生活光谱饱满立体。",
                metricBadge = "${profile.distinctPrimaryCategories} DOMAINS"
            )
        }

        // === 7. 悦己兴趣与理性持有组 (CRAFT) ===
        if (profile.hobbyAffinity.txCount >= 10 || profile.hobbyAffinity.amountShare >= 0.14f) {
            candidates += AnnualPersonaTag(
                id = "soul_patron",
                title = "精神角落赞助商",
                badgeCode = "SOUL PATRON",
                group = AnnualTagGroup.CRAFT,
                iconKey = profile.hobbyAffinity.representativeIconKey,
                tone = AnnualStickerTone.VIOLET,
                priority = 85,
                confidence = (70 + profile.hobbyAffinity.txCount).coerceAtMost(95),
                reasonTitle = "持续为阅读、影音、游戏或运动买单",
                reasonDetail = "全年为兴趣与精神食粮投入 ${profile.hobbyAffinity.txCount} 笔，在忙碌之外守住了自己的精神自留地。",
                metricBadge = "${profile.hobbyAffinity.txCount} PASSIONS"
            )
        }
        if (profile.refundTxCount >= 3 || profile.totalRefundMinor >= 30_000L) {
            candidates += AnnualPersonaTag(
                id = "refund_alchemist",
                title = "回血炼金术士",
                badgeCode = "RECOVERY PRO",
                group = AnnualTagGroup.CRAFT,
                iconKey = "refund",
                tone = AnnualStickerTone.MINT,
                priority = 78,
                confidence = (70 + profile.refundTxCount * 3).coerceAtMost(93),
                reasonTitle = "理性退换与预算回血有道",
                reasonDetail = "全年累计 ${profile.refundTxCount} 笔有效退款冲抵原支出，进退有度、不花冤枉钱。",
                metricBadge = "${profile.refundTxCount} REFUNDS"
            )
        }
        if (profile.trackedLifecycleItems >= 3) {
            candidates += AnnualPersonaTag(
                id = "long_term_keeper",
                title = "长期主义持有者",
                badgeCode = "LONG KEEPER",
                group = AnnualTagGroup.CRAFT,
                iconKey = "watch",
                tone = AnnualStickerTone.OBSIDIAN,
                priority = 81,
                confidence = (74 + profile.trackedLifecycleItems * 3).coerceAtMost(95),
                reasonTitle = "持续追踪核心物品服役周期",
                reasonDetail = "认真记录着 ${profile.trackedLifecycleItems} 件长期持有物品的使用与成本，买得精一点，陪得久一点。",
                metricBadge = "${profile.trackedLifecycleItems} ASSETS"
            )
        }

        // 补充更多细分节律与生活态度标签，让性格标签库更加丰富可选
        addExtendedPersonaTags(profile, candidates, top1)
        addCuratedPersonalityPalette(profile, candidates)

        // 兜底保障：若常规均衡账本未命中特殊阈值，授予一枚诚实的均衡标签
        if (candidates.isEmpty()) {
            candidates += AnnualPersonaTag(
                id = "steady_navigator",
                title = "稳健掌舵人",
                badgeCode = "STEADY PILOT",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = top1?.iconKey ?: "book",
                tone = AnnualStickerTone.GOLD,
                priority = 75,
                confidence = 85,
                reasonTitle = "收支节奏平稳有序",
                reasonDetail = "全年在 ${profile.activeDays} 个活跃日里记下 ${profile.expenseTxCount} 笔消费，保持着不疾不徐的生活步调。",
                metricBadge = "${profile.activeDays} DAYS"
            )
        }

        val sorted = candidates.distinctBy { it.id }.sortedWith(
            compareByDescending<AnnualPersonaTag> { it.priority }
                .thenByDescending { it.confidence }
                .thenBy { it.id }
        )

        // 默认优选：先按互斥组每组最多取 1 枚，凑齐最多 4 枚；若不足 3 枚则从剩余高分标签补齐
        val defaultIds = mutableListOf<String>()
        val usedGroups = mutableSetOf<AnnualTagGroup>()
        for (tag in sorted) {
            if (defaultIds.size >= 4) break
            if (usedGroups.add(tag.group)) {
                defaultIds += tag.id
            }
        }
        if (defaultIds.size < 3) {
            for (tag in sorted) {
                if (defaultIds.size >= 3) break
                if (tag.id !in defaultIds) defaultIds += tag.id
            }
        }

        return AnnualTagEvaluation(
            eligibleTags = sorted,
            defaultSelectedIds = defaultIds
        )
    }

    private fun addSiliconTamer(profile: AnnualSemanticProfile, out: MutableList<AnnualPersonaTag>) {
        out += AnnualPersonaTag(
            id = "silicon_tamer",
            title = "硅基驯兽师",
            badgeCode = "SILICON TAMER",
            group = AnnualTagGroup.DIGITAL,
            iconKey = profile.aiRepresentativeIconKey,
            tone = AnnualStickerTone.VIOLET,
            priority = 94,
            confidence = (76 + profile.aiToolCount * 3).coerceAtMost(99),
            reasonTitle = "高频拥抱 AI 与智能生产力工具",
            reasonDetail = "全年累计为 AI 服务与智能开发工具买单 ${profile.aiToolCount} 次，把前沿算力融进了日常工作流。",
            metricBadge = "${profile.aiToolCount} AI TOOLS"
        )
    }

    private fun addCloudLandlord(profile: AnnualSemanticProfile, out: MutableList<AnnualPersonaTag>) {
        out += AnnualPersonaTag(
            id = "cloud_landlord",
            title = "云端契约家",
            badgeCode = "CLOUD PATRON",
            group = AnnualTagGroup.DIGITAL,
            iconKey = profile.subscriptionRepresentativeIcon,
            tone = AnnualStickerTone.SKY,
            priority = 88,
            confidence = (72 + profile.subscriptionPaidCount * 2).coerceAtMost(97),
            reasonTitle = "规律维护多项数字订阅服务",
            reasonDetail = "全年完成 ${profile.subscriptionPaidCount} 期订阅实付续费（涵盖 ${profile.distinctSubscriptionCount} 项服务），在云端维持着井然秩序。",
            metricBadge = "${profile.subscriptionPaidCount} RENEWALS"
        )
    }

    private fun addExtendedPersonaTags(
        profile: AnnualSemanticProfile,
        out: MutableList<AnnualPersonaTag>,
        top1: AnnualCategorySlice?
    ) {
        val morningShare = profile.timeSlotShares[AnnualTimeSlot.MORNING] ?: 0f
        if (morningShare >= 0.16f) {
            val pct = (morningShare * 100).roundToInt()
            out += AnnualPersonaTag(
                id = "morning_catcher",
                title = "早起捕光者",
                badgeCode = "MORNING GLOW",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "coffee",
                tone = AnnualStickerTone.GOLD,
                priority = 74,
                confidence = (66 + pct).coerceAtMost(92),
                reasonTitle = "偏爱在晨光里开启消费节奏",
                reasonDetail = "晨间时段贡献了 $pct% 的消费足迹，把一天的活力写在清晨。",
                metricBadge = "$pct% MORNING"
            )
        }
        val eveningShare = profile.timeSlotShares[AnnualTimeSlot.EVENING] ?: 0f
        if (eveningShare >= 0.25f) {
            val pct = (eveningShare * 100).roundToInt()
            out += AnnualPersonaTag(
                id = "dusk_unwinder",
                title = "暮色松弛家",
                badgeCode = "DUSK CHILL",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "tea",
                tone = AnnualStickerTone.CORAL,
                priority = 73,
                confidence = (65 + pct / 2).coerceAtMost(91),
                reasonTitle = "傍晚到晚间是核心松弛主场",
                reasonDetail = "傍晚 18:00–22:29 汇聚了 $pct% 的生活消费，下班后的烟火气最抚人心。",
                metricBadge = "$pct% EVENING"
            )
        }
        if (profile.longestStreakDays >= 7) {
            out += AnnualPersonaTag(
                id = "streak_keeper",
                title = "秩序节奏师",
                badgeCode = "RHYTHM PRO",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "book",
                tone = AnnualStickerTone.MINT,
                priority = 72,
                confidence = (68 + profile.longestStreakDays).coerceAtMost(94),
                reasonTitle = "坚持连续记录生活账目",
                reasonDetail = "最长连续记账达到 ${profile.longestStreakDays} 天，稳定秩序感拉满。",
                metricBadge = "${profile.longestStreakDays} STREAK"
            )
        }
        if (profile.coffeeTeaCount >= 4) {
            out += AnnualPersonaTag(
                id = "dopamine_collector",
                title = "多巴胺收集师",
                badgeCode = "SWEET SPARK",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "pastry",
                tone = AnnualStickerTone.CORAL,
                priority = 71,
                confidence = 82,
                reasonTitle = "用风味饮品与甜意点亮日常",
                reasonDetail = "今年共记录 ${profile.coffeeTeaCount} 次咖啡茶饮时刻，随时给生活续满电。",
                metricBadge = "${profile.coffeeTeaCount} TREATS"
            )
        }
        if (profile.diningTotalCount >= 10) {
            out += AnnualPersonaTag(
                id = "warm_foodie",
                title = "好好吃饭派",
                badgeCode = "GOOD MEALS",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "dining",
                tone = AnnualStickerTone.GOLD,
                priority = 70,
                confidence = 80,
                reasonTitle = "认真对待每一顿烟火日常",
                reasonDetail = "全年累计 ${profile.diningTotalCount} 笔饮食记录，再忙也不敷衍自己的胃。",
                metricBadge = "${profile.diningTotalCount} MEALS"
            )
        }
        if (profile.maxSingleTxMinor >= 100_000L) {
            out += AnnualPersonaTag(
                id = "self_rewarder",
                title = "悦己发电站",
                badgeCode = "SELF TREAT",
                group = AnnualTagGroup.CRAFT,
                iconKey = top1?.iconKey ?: "shopping",
                tone = AnnualStickerTone.VIOLET,
                priority = 69,
                confidence = 81,
                reasonTitle = "敢为热爱与重要时刻爽快买单",
                reasonDetail = "在关键节点果断投入，把预算花在真正让自己闪闪发光的事物上。",
                metricBadge = "HIGHLIGHT"
            )
        }
        if (profile.commuteCount >= 8 || profile.travelCount >= 1) {
            out += AnnualPersonaTag(
                id = "roaming_spirit",
                title = "在路上玩家",
                badgeCode = "ON THE MOVE",
                group = AnnualTagGroup.MOBILITY,
                iconKey = "airplane",
                tone = AnnualStickerTone.SKY,
                priority = 68,
                confidence = 78,
                reasonTitle = "脚步丈量城市与远方",
                reasonDetail = "持续的出行与探索足迹，让这一年的空间版图格外生动。",
                metricBadge = "EXPLORER"
            )
        }
        if (profile.techAffinity.txCount >= 1 || profile.subscriptionPaidCount >= 1) {
            out += AnnualPersonaTag(
                id = "digital_native",
                title = "数字生活家",
                badgeCode = "DIGITAL LIFE",
                group = AnnualTagGroup.DIGITAL,
                iconKey = "digital",
                tone = AnnualStickerTone.OBSIDIAN,
                priority = 67,
                confidence = 78,
                reasonTitle = "善用数字工具提升日常质感",
                reasonDetail = "效率工具与数字服务让你的生活与工作流始终在线。",
                metricBadge = "DIGITAL"
            )
        }
    }

    private fun addCuratedPersonalityPalette(
        profile: AnnualSemanticProfile,
        out: MutableList<AnnualPersonaTag>
    ) {
        val curated = listOf(
            AnnualPersonaTag(
                id = "clear_headed",
                title = "人间清醒派",
                badgeCode = "CLEAR MIND",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = "tea",
                tone = AnnualStickerTone.MINT,
                priority = 64,
                confidence = 76,
                reasonTitle = "消费克制且内心有尺",
                reasonDetail = "清楚自己真正需要什么，每一笔支出都理性自洽。",
                metricBadge = "RATIONAL"
            ),
            AnnualPersonaTag(
                id = "experience_player",
                title = "体验派玩家",
                badgeCode = "EXPERIENCE",
                group = AnnualTagGroup.CRAFT,
                iconKey = "camping",
                tone = AnnualStickerTone.SKY,
                priority = 63,
                confidence = 75,
                reasonTitle = "比起囤物更看重真实体验",
                reasonDetail = "愿意为好风景、好味道和难忘的瞬间买单，记忆比物品更保值。",
                metricBadge = "MOMENTS"
            ),
            AnnualPersonaTag(
                id = "aesthetic_lover",
                title = "生活美学控",
                badgeCode = "AESTHETIC",
                group = AnnualTagGroup.CRAFT,
                iconKey = "hobby_craft",
                tone = AnnualStickerTone.VIOLET,
                priority = 62,
                confidence = 74,
                reasonTitle = "偏爱有质感与设计感的好物",
                reasonDetail = "对日常器物与环境氛围有自己的审美标准，把平凡过成画报。",
                metricBadge = "TASTE"
            ),
            AnnualPersonaTag(
                id = "chill_minimalist",
                title = "松弛极简主义",
                badgeCode = "EASY FLOW",
                group = AnnualTagGroup.STRUCTURE,
                iconKey = "bicycle",
                tone = AnnualStickerTone.MINT,
                priority = 61,
                confidence = 73,
                reasonTitle = "少即是多，轻盈生活",
                reasonDetail = "拒绝冗余消耗，在克制与留白里留住最舒服的生活浓度。",
                metricBadge = "MINIMAL"
            ),
            AnnualPersonaTag(
                id = "warm_enthusiast",
                title = "热忱生活家",
                badgeCode = "WARM HEART",
                group = AnnualTagGroup.FLAVOR,
                iconKey = "dining",
                tone = AnnualStickerTone.CORAL,
                priority = 60,
                confidence = 72,
                reasonTitle = "对人间烟火保持好奇与热爱",
                reasonDetail = "无论独处还是相聚，总能把普通日子过出热腾腾的仪式感。",
                metricBadge = "PASSION"
            ),
            AnnualPersonaTag(
                id = "free_wanderer",
                title = "随性自在派",
                badgeCode = "FREE FLOW",
                group = AnnualTagGroup.MOBILITY,
                iconKey = "coffee",
                tone = AnnualStickerTone.GOLD,
                priority = 59,
                confidence = 71,
                reasonTitle = "不被条框束缚的消费心境",
                reasonDetail = "跟着心意与当下的兴致走，自在惬意就是最好的年度注脚。",
                metricBadge = "FREE"
            ),
            AnnualPersonaTag(
                id = "detail_archivist",
                title = "细节记录控",
                badgeCode = "DETAIL PRO",
                group = AnnualTagGroup.TEMPORAL,
                iconKey = "book",
                tone = AnnualStickerTone.OBSIDIAN,
                priority = 58,
                confidence = 70,
                reasonTitle = "用账单为时间留下刻度",
                reasonDetail = "全年留下 ${profile.expenseTxCount} 笔生活注脚，翻开账本就是一部私人年鉴。",
                metricBadge = "${profile.expenseTxCount} NOTES"
            )
        )
        val existingIds = out.mapTo(mutableSetOf()) { it.id }
        curated.forEach { tag ->
            if (tag.id !in existingIds) out += tag
        }
    }

    private fun addTreatGiver(profile: AnnualSemanticProfile, out: MutableList<AnnualPersonaTag>) {
        out += AnnualPersonaTag(
            id = "treat_bearer",
            title = "罐头派发员",
            badgeCode = "TREAT BEARER",
            group = AnnualTagGroup.PET,
            iconKey = profile.petAffinity.representativeIconKey,
            tone = AnnualStickerTone.CORAL,
            priority = 81,
            confidence = 80,
            reasonTitle = "温柔的萌宠投喂印记",
            reasonDetail = "账本中记录了 ${profile.petAffinity.txCount} 笔宠物相关支出，每一次投喂都是双倍治愈。",
            metricBadge = "${profile.petAffinity.txCount} TREATS"
        )
    }
}
