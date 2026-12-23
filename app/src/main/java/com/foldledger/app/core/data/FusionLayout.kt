package com.foldledger.app.core.data

import com.foldledger.app.core.data.cost.FeatureCard

enum class AppThemeMode(val label: String) {
    FOLLOW_SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色");

    companion object {
        fun fromWire(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FOLLOW_SYSTEM
    }
}

enum class BillRowDensity(val label: String) {
    COMPACT("窄"),
    STANDARD("标准"),
    WIDE("宽");

    companion object {
        fun fromWireOrNull(raw: String?): BillRowDensity? =
            raw?.takeIf { it.isNotBlank() && !it.equals("AUTO", ignoreCase = true) }?.let { token ->
                entries.firstOrNull { it.name.equals(token, ignoreCase = true) }
            }

        /** 折叠屏设备或展开态默认采用「窄」高密度，常规直板机自动默认「标准」。 */
        fun defaultForDevice(isFoldableHardware: Boolean, isExpandedOrMediumForm: Boolean): BillRowDensity =
            if (isFoldableHardware || isExpandedOrMediumForm) COMPACT else STANDARD
    }
}

internal enum class FusionAccent(val label: String) {
    CLASSIC_GOLD("明黄"), CORAL_OBSIDIAN("珊瑚"), NORDIC_EMERALD("薄荷")
}

// Stable wire keys keep Astra’s home selection and Gemini’s individual choices.
internal data class FusionLayout(
    val order: List<FeatureCard> = defaultOrder,
    val hidden: Set<FeatureCard> = emptySet(),
    val pinned: FeatureCard? = null,
    val accent: FusionAccent = FusionAccent.CLASSIC_GOLD,
    val themeMode: AppThemeMode = AppThemeMode.FOLLOW_SYSTEM,
    val billRowDensity: BillRowDensity? = null,
    val allowNetWorthHero: Boolean = true
) {
    val visible get() = order.filterNot { it == FeatureCard.PRICE || it in hidden || it == FeatureCard.SUBSCRIPTIONS || it == FeatureCard.REFUNDS }
    // Only project the home slots. Keep the user's actual order, pin and visibility intact.
    fun homeCards(netWorthHero: Boolean) = visible.filterNot { netWorthHero && it == FeatureCard.ASSETS }

    fun move(card: FeatureCard, by: Int): FusionLayout {
        val index = order.indexOf(card)
        if (index < 0 || index + by !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(index + by, removeAt(index)) })
    }

    fun toggle(card: FeatureCard) = if (card in hidden) copy(hidden = hidden - card)
        else copy(hidden = hidden + card, pinned = pinned?.takeUnless { it == card })

    fun pin(card: FeatureCard) = copy(hidden = hidden - card, pinned = card.takeUnless { it == pinned })

    companion object {
        // 独立订阅雷达已整合进订阅管理；退款到账已并入对应账单，不再作为独立洞察卡展示
        val defaultOrder = run {
            listOf(FeatureCard.FORECAST, FeatureCard.BUDGET, FeatureCard.ASSETS, FeatureCard.SAVINGS, FeatureCard.MONEY_FLOW, FeatureCard.RUNWAY, FeatureCard.PLANS,
                FeatureCard.COST, FeatureCard.TIME, FeatureCard.LIFECYCLE, FeatureCard.ANNUAL)
        }
        private val retiredRadarTokens = setOf("RADAR", "subscriptions", "SUBSCRIPTIONS", "REFUNDS", "refunds")

        private fun card(token: String?, forHidden: Boolean = false): FeatureCard? {
            val trimmed = token?.trim().orEmpty()
            if (trimmed == "REFUNDS" || trimmed == "refunds") return null
            if (forHidden && trimmed in retiredRadarTokens) return null
            return when (trimmed) {
                "SUBSCRIPTIONS", "RADAR", "subscriptions" -> FeatureCard.PLANS
                "TIME_VALUE" -> FeatureCard.TIME
                "PRICE_TRACK", "PRICE", "price" -> null
                "LIVING_COST" -> FeatureCard.COST
                else -> FeatureCard.entries.firstOrNull {
                    it != FeatureCard.SUBSCRIPTIONS && it != FeatureCard.REFUNDS && (it.key == trimmed || it.name == trimmed)
                }
            }
        }

        fun decode(
            order: String?,
            hidden: String?,
            pin: String?,
            accent: String?,
            themeMode: String? = null,
            billRowDensity: String? = null
        ): FusionLayout {
            val sorted = (order.orEmpty().split(',').mapNotNull { card(it) } + defaultOrder).distinct()
            val excluded = hidden.orEmpty().split(',').mapNotNull { card(it, forHidden = true) }.toSet()
            return FusionLayout(
                sorted,
                excluded,
                card(pin)?.takeUnless { it in excluded },
                FusionAccent.entries.firstOrNull { it.name == accent } ?: FusionAccent.CLASSIC_GOLD,
                AppThemeMode.fromWire(themeMode),
                BillRowDensity.fromWireOrNull(billRowDensity)
            )
        }
    }
}
