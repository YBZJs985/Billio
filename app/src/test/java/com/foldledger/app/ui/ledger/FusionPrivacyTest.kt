package com.foldledger.app.ui.ledger

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.redesign.*
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FusionPrivacyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun hiddenIncomeIsAbsentFromAmountDayBalanceNoteAndAccessibility() {
        val reveal = mutableStateOf(false)
        val income = PreviewSampleData.dayGroups.first().items.first().copy(type = TransactionType.INCOME,
            amountMinor = 123456L, note = "private bonus", isRefundCredit = false)
        val day = PreviewSampleData.dayGroups.first().copy(dayIncomeMinor = 123456L, dayExpenseMinor = 100L)
        compose.setContent {
            CompositionLocalProvider(LocalIncomeReveal provides reveal) {
                Column {
                    RedesignMonthlyHero(100L, 123456L, 123356L, compact = true)
                    RedesignDayGroupPill(day)
                    RedesignTransactionRow(income)
                }
            }
        }
        fun masked() {
            listOf("1,234.56", "1,233.56", "private bonus").forEach {
                compose.onAllNodesWithText(it, substring = true, useUnmergedTree = true).assertCountEquals(0)
                compose.onAllNodesWithContentDescription(it, substring = true, useUnmergedTree = true).assertCountEquals(0)
            }
        }
        masked()
        val hiddenHeroHeight = compose.onNodeWithTag("redesign_monthly_hero").getUnclippedBoundsInRoot().height
        compose.onNodeWithContentDescription("显示收入").performClick()
        compose.waitForIdle()
        val revealedHeroHeight = compose.onNodeWithTag("redesign_monthly_hero").getUnclippedBoundsInRoot().height
        assertEquals(hiddenHeroHeight, revealedHeroHeight)
        compose.onNodeWithText("+1,234.56", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("隐藏收入").performClick()
        compose.waitForIdle()
        masked()
        val rehiddenHeroHeight = compose.onNodeWithTag("redesign_monthly_hero").getUnclippedBoundsInRoot().height
        assertEquals(hiddenHeroHeight, rehiddenHeroHeight)
    }

    @Test fun billDetailSkipsPrivacyGateWhenGlobalEyeIsOpen() {
        val income = PreviewSampleData.dayGroups.first().items.first().copy(
            id = 77L,
            type = TransactionType.INCOME,
            amountMinor = 88800L,
            note = "月度薪资",
            isRefundCredit = false
        )
        val globalVisible = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalGlobalIncomeVisible provides globalVisible.value) {
                LedgerTransactionActionDialog(
                    transaction = income,
                    onIconChanged = {},
                    embedded = true,
                    onEdit = {},
                    onDelete = {},
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("账单详情").assertIsDisplayed()
        compose.onNodeWithText("收入已隐藏").assertDoesNotExist()
        compose.onNodeWithText("查看此笔收入").assertDoesNotExist()

        globalVisible.value = false
        compose.waitForIdle()
        compose.onNodeWithText("收入已隐藏").assertIsDisplayed()
        compose.onNodeWithText("查看此笔收入").assertIsDisplayed()
        compose.onNodeWithText("查看此笔收入").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("账单详情").assertIsDisplayed()
    }
}
