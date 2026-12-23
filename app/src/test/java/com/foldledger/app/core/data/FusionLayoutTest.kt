package com.foldledger.app.core.data

import com.foldledger.app.core.data.cost.FeatureCard
import org.junit.Assert.*
import org.junit.Test

class FusionLayoutTest {
    @Test fun homeSummaryOnlySuppressesTheAssetSlotWhileActive() {
        val asset = FeatureCard.ASSETS
        val layout = FusionLayout().move(asset, -2).pin(asset).toggle(FeatureCard.COST)
        assertEquals(layout.visible.drop(1), layout.homeCards(true))
        assertEquals(layout.visible, layout.homeCards(false))
        assertEquals(asset, layout.pinned)
        assertFalse(asset in layout.toggle(asset).homeCards(false))
        assertTrue(layout.copy(hidden = layout.order.toSet() - asset).homeCards(true).isEmpty())
    }

    @Test fun upgradingAddsOneBudgetWithoutChangingPreviousChoices() {
        val old = FusionLayout.defaultOrder.filterNot { it == FeatureCard.BUDGET }.reversed()
        val upgraded = FusionLayout.decode(old.joinToString(",") { it.key }, "cost", "annual", null)
        assertEquals(old + FeatureCard.BUDGET, upgraded.order)
        assertEquals(FeatureCard.ANNUAL, upgraded.pinned)
        assertFalse(FeatureCard.COST in upgraded.visible)
        assertEquals(FeatureCard.BUDGET, FeatureCard.fromKey("budget"))
        val pinned = upgraded.pin(FeatureCard.BUDGET)
        assertEquals(FeatureCard.BUDGET, pinned.pinned)
        assertFalse(FeatureCard.BUDGET in pinned.toggle(FeatureCard.BUDGET).visible)
    }

    @Test fun freshAndCorruptPreferencesKeepEveryEntryAndBrand() {
        val state = FusionLayout.decode("unknown,price,price", "?,", "old", "blue")
        assertEquals(FusionLayout.defaultOrder.toSet(), state.visible.toSet())
        assertEquals(FusionLayout.defaultOrder.size, state.visible.size)
        assertFalse(FeatureCard.PRICE in state.order)
        assertEquals(FusionAccent.CLASSIC_GOLD, state.accent)
        assertNull(state.pinned)
    }

    @Test fun legacyRadarAndSubscriptionKeysConsolidateIntoPlans() {
        val result = FusionLayout.decode("RADAR,PRICE_TRACK,SUBSCRIPTIONS,TIME_VALUE", "LIVING_COST", "SUBSCRIPTIONS", "NORDIC_EMERALD")
        assertEquals(listOf(FeatureCard.PLANS, FeatureCard.TIME), result.visible.take(2))
        assertFalse(FeatureCard.SUBSCRIPTIONS in result.visible)
        assertFalse(FeatureCard.COST in result.visible)
        assertEquals(FeatureCard.PLANS, result.pinned)
        assertEquals(FusionAccent.NORDIC_EMERALD, result.accent)
        assertEquals(result, FusionLayout.decode(result.order.joinToString(",") { it.key }, "cost", "plans", result.accent.name))
    }

    @Test fun savingsJoinsOldLayoutsOnceAndCanBePinnedOrHidden() {
        val old = FusionLayout.defaultOrder.filterNot { it == FeatureCard.SAVINGS }.reversed()
        val layout = FusionLayout.decode(old.joinToString(",") { it.key }, "cost", "annual", null)
        assertEquals(old + FeatureCard.SAVINGS, layout.order)
        assertEquals(FeatureCard.SAVINGS, FeatureCard.fromKey("savings"))
        assertTrue(FeatureCard.SAVINGS in layout.homeCards(true))
        val pinned = layout.pin(FeatureCard.SAVINGS)
        assertEquals(FeatureCard.SAVINGS, pinned.pinned)
        assertFalse(FeatureCard.SAVINGS in pinned.toggle(FeatureCard.SAVINGS).homeCards(false))
    }

    @Test fun pinHideReorderAndEmptyRecovery() {
        val first = FusionLayout().pin(FeatureCard.FORECAST)
        assertEquals(first, first.move(FeatureCard.FORECAST, -1))
        val down = first.move(FeatureCard.FORECAST, 1)
        assertEquals(FeatureCard.FORECAST, down.order[1])
        val empty = down.order.fold(down) { state, card -> state.toggle(card) }
        assertNull(empty.pinned)
        assertTrue(empty.visible.isEmpty())
        val recovered = empty.pin(FeatureCard.PLANS)
        assertEquals(listOf(FeatureCard.PLANS), recovered.visible)
        assertNull(recovered.pin(FeatureCard.PLANS).pinned)
    }

    @Test fun legacyHiddenSubscriptionsDoesNotHidePlansAndResolvesToPlans() {
        val result = FusionLayout.decode(order = "", hidden = "subscriptions,RADAR", pin = "", accent = "")
        assertTrue(FeatureCard.PLANS in result.visible)
        assertFalse(FeatureCard.SUBSCRIPTIONS in result.visible)
        assertEquals(FeatureCard.PLANS, FeatureCard.fromKey("subscriptions"))
        assertEquals(FeatureCard.PLANS, FeatureCard.fromKey("RADAR"))
    }
}
