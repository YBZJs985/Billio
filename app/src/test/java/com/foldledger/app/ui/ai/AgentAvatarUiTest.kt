package com.foldledger.app.ui.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.ui.designpreview.redesign.ChatSession
import com.foldledger.app.ui.designpreview.redesign.Conversation
import com.foldledger.app.ui.designpreview.redesign.Flight
import com.foldledger.app.ui.designpreview.redesign.LocalFlight
import com.foldledger.app.ui.settings.AboutDetailPane
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w375dp-h812dp")
class AgentAvatarUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun lightFallbackRendersWithoutWebGlAt375dp() = verifyConversationAt375dp(dark = false)

    @Test
    fun darkFallbackRendersWithoutWebGlAt375dp() = verifyConversationAt375dp(dark = true)

    private fun verifyConversationAt375dp(dark: Boolean) {
        val container = AppContainer(ApplicationProvider.getApplicationContext())
        kotlinx.coroutines.runBlocking {
            container.ledgerRepository.ensureDefaultCategoriesSeeded()
        }
        val flight = Flight(ChatSession().apply { open = true }, open = true)
        rule.setContent {
            FoldLedgerDesignTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalFlight provides flight) {
                        Conversation(flight, container, split = false)
                    }
                }
            }
        }
        rule.waitUntil(5_000L) { flight.ready }
        val avatarNode = rule.onNodeWithTag("agent_avatar_idle").assertIsDisplayed()
        val avatarBounds = avatarNode.fetchSemanticsNode().boundsInRoot
        val composerBounds = rule.onNodeWithTag("ai_composer").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val maxPx = with(rule.density) { 375.dp.toPx() }
        assertTrue("avatar must stay within 375dp width", avatarBounds.left >= 0f && avatarBounds.right <= maxPx + 1f)
        assertTrue("composer must stay within 375dp width", composerBounds.left >= 0f && composerBounds.right <= maxPx + 1f)

        // End-to-end text bookkeeping under non-WebGL fallback environment
        rule.onNodeWithTag("ai_input").performTextInput("午饭 25 元")
        rule.onNodeWithTag("ai_send").performClick()
        rule.waitUntil(10_000L) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            !flight.chat.busy && flight.chat.avatar.snapshot.value.state != AgentAvatarState.THINK
        }
        assertTrue(
            "expected no chat error, got: ${flight.chat.error}",
            flight.chat.error.isBlank(),
        )
        rule.onNodeWithText("午饭 25 元").assertIsDisplayed()
    }

    @Test
    fun explicitNoWebGlFallbackUsesStaticFrameOnly() {
        var reportedStatus: BloubRenderStatus? = null
        rule.setContent {
            FoldLedgerDesignTheme(darkTheme = false) {
                AgentAvatar(
                    state = AgentAvatarState.THINK,
                    size = 48.dp,
                    enableWebGl = false,
                    onRenderStatus = { reportedStatus = it },
                )
            }
        }
        rule.onNodeWithTag("agent_avatar_think").assertIsDisplayed()
        rule.onNodeWithTag("agent_avatar_static_think").assertIsDisplayed()
        assertFalse(reportedStatus == BloubRenderStatus.READY)
    }

    @Test
    fun offlineBloubAssetExistsAndManifestHasNoMicrophonePermission() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val html = context.assets.open("bloub/index.html").bufferedReader().use { it.readText() }
        assertTrue(html.contains("BillioBloub"))
        assertTrue(html.contains("Copyright (c) 2026 Jérémy Perret, MeowSora"))
        assertTrue("offline bundle must stay lightweight", html.toByteArray().size < 160_000)

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS,
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(perms.contains(android.Manifest.permission.RECORD_AUDIO))
    }

    @Test
    fun aboutPaneShowsBloubMitLicenseNotice() {
        val spec = calculateAdaptiveLayoutSpec(windowWidthDp = 375, windowHeightDp = 812)
        rule.setContent {
            FoldLedgerDesignTheme(darkTheme = false) {
                AboutDetailPane(spec = spec)
            }
        }
        rule.onNodeWithText("开源组件").performClick()
        rule.onNodeWithText("Bloub 3.0 · MIT License").assertIsDisplayed()
        rule.onNodeWithText("Copyright (c) 2026 Jérémy Perret, MeowSora", substring = true).assertIsDisplayed()
    }
}
