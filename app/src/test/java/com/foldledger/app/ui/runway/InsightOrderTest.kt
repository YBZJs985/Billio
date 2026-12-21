package com.foldledger.app.ui.runway

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.FusionLayout
import com.foldledger.app.core.data.cost.FeatureCard
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w425dp-h760dp-440dpi")
class InsightOrderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(FusionLayout(pinned = FeatureCard.ASSETS, hidden = setOf(FeatureCard.COST)))
    private var writes = 0

    private fun show() {
        rule.setContent {
            Box(Modifier.width(365.dp).height(650.dp)) {
                InsightOrderList(FusionControls(state, { change -> writes++; state = change(state) }))
            }
        }
    }

    @Test fun dragPersistsOnceAndRetainsPinAndHidden() {
        assertNotEquals(featureCardGlyph(FeatureCard.RUNWAY), featureCardGlyph(FeatureCard.ASSETS))
        show()
        val original = state
        val handle = rule.onNodeWithTag("insight_drag_assets")
        handle.performTouchInput { swipe(center, center + Offset(0f, height * 2.5f), 450) }
        rule.waitForIdle()
        assertEquals(original.move(FeatureCard.ASSETS, 2), state)
        assertEquals(1, writes)
        handle.performTouchInput { swipe(center, center - Offset(0f, height * 2.5f), 400) }
        rule.waitForIdle()
        assertEquals(original, state)
        assertEquals(2, writes)
    }

    @Test fun canceledGestureDoesNotSave() {
        show()
        val original = state
        rule.onNodeWithTag("insight_drag_assets").performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 2.5f))
            cancel()
        }
        rule.waitForIdle()
        assertEquals(original, state)
        assertEquals(0, writes)
    }
}
