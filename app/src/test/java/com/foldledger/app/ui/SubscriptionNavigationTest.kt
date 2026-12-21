package com.foldledger.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.foldledger.app.ui.designpreview.redesign.RedesignBottomNavBar
import com.foldledger.app.ui.subscriptions.SUBSCRIPTIONS_TAB
import org.junit.Assert.assertEquals
import com.foldledger.app.ui.ledger.INSIGHTS_TAB
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubscriptionNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allDestinationsAndIndependentAddRemainReachable() {
        var additions = 0
        var tab by mutableIntStateOf(0)
        compose.setContent {
            RedesignBottomNavBar(tab, { tab = it }, { additions++ }, withSubscriptions = true)
        }
        listOf(0, INSIGHTS_TAB, 1, 2, INSIGHTS_TAB).forEach { target ->
            compose.onNodeWithTag("redesign_nav_item_$target").performClick().assertIsSelected()
        }
        compose.onNodeWithTag("redesign_nav_item_$SUBSCRIPTIONS_TAB").assertDoesNotExist()
        // A deep link to a subscription still belongs to the Insights destination.
        compose.runOnIdle { tab = SUBSCRIPTIONS_TAB }
        compose.onNodeWithTag("redesign_nav_item_$INSIGHTS_TAB").assertIsSelected()
        compose.onNodeWithContentDescription("记一笔").performClick()
        compose.runOnIdle { assertEquals(1, additions) }
        compose.runOnIdle { assertEquals(SUBSCRIPTIONS_TAB, tab) }
        compose.onNodeWithTag("redesign_nav_item_$INSIGHTS_TAB").performClick()
        compose.runOnIdle { assertEquals(INSIGHTS_TAB, tab) }
    }
}
