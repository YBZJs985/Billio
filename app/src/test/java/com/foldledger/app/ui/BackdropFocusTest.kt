package com.foldledger.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.ui.components.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BackdropFocusTest {
    @get:Rule val compose = createComposeRule()

    @Test fun disposingOneOfTwoDialogsDoesNotClearTheBackground() {
        val owner = DialogFocus()
        val first = mutableStateOf(true)
        val second = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalDialogFocus provides owner) {
                RequestDialogFocus(first.value)
                if (second.value) RequestDialogFocus(true)
            }
        }
        compose.runOnIdle { assertTrue(owner.active); first.value = false }
        compose.runOnIdle { assertTrue(owner.active); second.value = false }
        compose.runOnIdle { assertFalse(owner.active); first.value = true }
        compose.runOnIdle { assertTrue(owner.active) }
    }

    @Test fun focusStartsGentlyAndEndsWithoutAJump() {
        assertEquals(0f, focusRadiusFraction(0f))
        assertEquals(1f, focusRadiusFraction(1f))
        assertTrue(focusRadiusFraction(16f / FoldLedgerMotion.FocusInMs) < .01f)
        assertTrue(focusRadiusFraction(16f / FoldLedgerMotion.FocusOutMs) < .01f)
        for (i in 1..100) {
            assertTrue(focusRadiusFraction(i / 100f) >= focusRadiusFraction((i - 1) / 100f))
        }
    }

    @Test fun leftPaneFeatherStopsBeforeInsights() {
        assertEquals(1f, featherWeight(-1f))
        assertEquals(.5f, featherWeight(.5f))
        assertEquals(0f, featherWeight(1f))
        assertEquals(0f, featherWeight(1.1f))
        assertTrue(featherWeight(.95f) < .01f)
    }
}
