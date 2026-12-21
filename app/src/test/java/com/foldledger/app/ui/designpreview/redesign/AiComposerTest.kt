package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import com.foldledger.app.core.ai.ChatMessage
import com.foldledger.app.core.ai.cardSummary
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w393dp-h820dp")
class AiComposerTest {
    @get:Rule val rule = createComposeRule()

    @Test fun cloudBubbleAndLocalCardHaveSeparateTextNodes() {
        val exact="2026年12月3日共 1 笔，净支出 ¥12.34"
        val bubble="那天就一笔，停车花了十来块。"
        val m=ChatMessage(requestId="fixture",role="assistant",text=bubble,day="2026-12-17",
            timestamp=0,source="cloud",event="query",ids="1",snapshots="\n"+exact)
        rule.setContent { Column { ReplyHeading(m,m.cardSummary,false) } }
        rule.onNodeWithText(bubble).assertIsDisplayed()
        rule.onNodeWithText(exact).assertIsDisplayed()
    }

    @Test fun lightFirstUserAndReload() = verifyRoles(false)
    @Test fun darkFirstUserAndReload() = verifyRoles(true)

    private fun verifyRoles(dark:Boolean) {
        val container=com.foldledger.app.core.di.AppContainer(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val flight=Flight(ChatSession().apply {
            open=true
            busy=true
            sending="第一条"
            sendingId="first"
        },true)
        val day=container.billioAi.date().toString()
        rule.setContent {
            com.foldledger.app.core.designsystem.FoldLedgerDesignTheme(darkTheme=dark) {
                CompositionLocalProvider(LocalFlight provides flight) { Conversation(flight,container,false) }
            }
        }
        val center=rule.onNodeWithTag("ai_composer").fetchSemanticsNode().boundsInRoot.center.x
        fun right() {
            val bounds=rule.onNodeWithText("第一条").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(bounds.center.x>center)
        }
        right()
        rule.runOnIdle { org.junit.Assert.assertNull(flight.anchors[Stop.AVATAR]) }
        kotlinx.coroutines.runBlocking {
            val store=container.database.chatStore()
            val m=ChatMessage(requestId="first",role="USER",text="第一条",day=day,timestamp=1,source="local")
            store.append(m)
            store.append(m.copy(role="assistant",text="回复"))
        }
        rule.runOnIdle { flight.chat.busy=false }
        rule.waitUntil(5000) { flight.anchors[Stop.AVATAR]!=null }
        right()
        val reply=rule.onNodeWithText("回复").fetchSemanticsNode().boundsInRoot
        rule.runOnIdle {
            val avatar=requireNotNull(flight.anchors[Stop.AVATAR])
            org.junit.Assert.assertTrue(avatar.right<reply.left && avatar.top<=reply.center.y && avatar.bottom>=reply.top)
        }
    }

    @Test fun tallReplyAvatarScrollsWithMessage() = verifyAvatarScroll(false)
    @Test fun splitReplyAvatarScrollsWithMessage() = verifyAvatarScroll(true)

    private fun verifyAvatarScroll(split: Boolean) {
        val container = com.foldledger.app.core.di.AppContainer(
            androidx.test.core.app.ApplicationProvider.getApplicationContext()
        )
        val flight = Flight(ChatSession().apply { open = true }, true)
        val reply = (1..60).joinToString("\n") { "第 $it 行" }
        kotlinx.coroutines.runBlocking {
            container.database.chatStore().append(ChatMessage(requestId="long", role="assistant",
                text=reply, day=container.billioAi.date().toString(), timestamp=1, source="local"))
        }
        rule.setContent {
            CompositionLocalProvider(LocalFlight provides flight) {
                Conversation(flight, container, split)
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(reply).fetchSemanticsNodes().isNotEmpty() }
        val list = rule.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(0)
        rule.runOnIdle { org.junit.Assert.assertNull("offscreen avatar", flight.target) }
        list.performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.runOnIdle { org.junit.Assert.assertNotNull("visible avatar", flight.target) }
        list.performTouchInput { swipeUp() }
        rule.waitForIdle()
        rule.runOnIdle { org.junit.Assert.assertNull("no floating logo", flight.target) }
    }

    @Test fun coverButtonUsesMeasuredBounds() = verifyComposer(false, 52, 40)
    @Test fun splitButtonUsesMeasuredBounds() = verifyComposer(true, 48, 36)

    private fun verifyComposer(split: Boolean, height: Int, diameter: Int) {
        val flight = Flight(ChatSession(), true)
        var sends = 0
        rule.setContent {
            CompositionLocalProvider(LocalFlight provides flight) {
                ChatComposer(flight, split) { sends++ }
            }
        }
        val row = rule.onNodeWithTag("ai_composer").assertHeightIsEqualTo(height.dp)
        val send = rule.onNodeWithTag("ai_send").assertWidthIsEqualTo(diameter.dp)
            .assertHeightIsEqualTo(diameter.dp)
        val button = send.fetchSemanticsNode().boundsInRoot
        val frame = row.fetchSemanticsNode().boundsInRoot
        rule.runOnIdle {
            assertEquals(button, flight.anchors[Stop.SEND])
            assertEquals(frame.center.y, button.center.y, .51f)
            assertEquals(with(rule.density) { 6.dp.toPx() }, frame.right - button.right, .51f)
        }
        rule.onNodeWithTag("ai_input").performTextInput("今天花了多少")
        send.performClick()
        rule.runOnIdle { assertEquals(1, sends) }
    }
}
