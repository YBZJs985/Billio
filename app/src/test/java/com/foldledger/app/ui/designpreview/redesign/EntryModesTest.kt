package com.foldledger.app.ui.designpreview.redesign

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EntryModesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun claimOptInKeepsTransferThirdAndAllowsReturnToExpense() {
        var enabled by mutableStateOf(false)
        var mode by mutableStateOf("支出")
        rule.setContent {
            RedesignTypeSegmentedPill(
                selectedType = TransactionType.EXPENSE, onSelectType = { mode = it.name },
                transfer = mode == "转账", onTransfer = { mode = "转账" },
                claim = mode == "报销", onClaim = if (enabled) ({ mode = "报销" }) else null
            )
        }
        rule.onNodeWithText("报销").assertDoesNotExist()
        rule.runOnIdle { enabled = true }
        listOf("报销", "转账", "报销", "支出").forEach { name ->
            rule.onNodeWithText(name).performClick()
            rule.runOnIdle { assertEquals(if (name == "支出") "EXPENSE" else name, mode) }
        }
        rule.runOnIdle { enabled = false }
        rule.onNodeWithText("报销").assertDoesNotExist()
        rule.onNodeWithText("转账").assertExists()
    }
}
