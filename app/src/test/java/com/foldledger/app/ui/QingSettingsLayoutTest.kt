package com.foldledger.app.ui

import com.foldledger.app.ui.designpreview.redesign.usesEntryOverlay
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.designsystem.FoldLedgerTheme
import com.foldledger.app.ui.designpreview.redesign.entryRowHeightPx
import com.foldledger.app.ui.settings.AiPane
import com.foldledger.app.ui.settings.AiSettingsMode
import com.foldledger.app.ui.settings.activeAiMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = FoldLedgerApplication::class)
class QingSettingsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun modesExposeOnlyTheirOwnControlsEvenWhenThereAreNoModels() {
        compose.setContent {
            FoldLedgerTheme(adaptiveSpec = calculateAdaptiveLayoutSpec(390, 780), darkTheme = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) { AiPane() }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("ai_mode").fetchSemanticsNodes().isNotEmpty() }
        fun verify(local: Boolean, device: Boolean, cloud: Boolean) {
            fun expect(node: SemanticsNodeInteraction, visible: Boolean) {
                if (visible) node.assertExists() else node.assertDoesNotExist()
            }
            expect(compose.onNodeWithTag("ai_samples"), local)
            expect(compose.onNodeWithTag("ai_rules"), local)
            expect(compose.onNodeWithText("端侧模型包"), device)
            expect(compose.onNodeWithText("已保存的云端模型"), cloud)
            expect(compose.onNodeWithText("自动使用云端模型"), cloud)
        }
        verify(true, false, false)
        compose.onNodeWithText("端侧离线模型").performClick()
        verify(false, true, false)
        compose.onNodeWithText("云端 API").performClick()
        verify(false, false, true)
        compose.onNodeWithText("仅本地规则").performClick()
        verify(true, false, false)
    }

    @Test fun initialModeUsesTheActualSelection() {
        assertEquals(AiSettingsMode.RULES, activeAiMode(null, false))
        assertEquals(AiSettingsMode.DEVICE, activeAiMode("device", false))
        assertEquals(AiSettingsMode.CLOUD, activeAiMode(null, true))
    }

    @Test fun entryScrimMatchesTheWorkspace() {
        val phone = calculateAdaptiveLayoutSpec(390, 780)
        val upright = calculateAdaptiveLayoutSpec(700, 990)
        val wide = calculateAdaptiveLayoutSpec(990, 700)
        assertTrue(usesEntryOverlay(phone, 0, false))
        assertFalse(usesEntryOverlay(upright, 0, false))
        assertTrue(usesEntryOverlay(upright, 0, true))
        assertTrue(usesEntryOverlay(upright, 2, false))
        assertTrue(wide.isDualPane)
    }

    @Test fun twoCompleteRowsFitWithoutFractionalRoundingOverflow() {
        for (gap in listOf(4, 7, 11, 21)) for (available in 120..700) {
            val height = entryRowHeightPx(available, gap, 201)
            assertTrue(height * 2 + gap <= available)
            assertTrue(height == 201 || available - gap - height * 2 in 0..1)
        }
    }
}
