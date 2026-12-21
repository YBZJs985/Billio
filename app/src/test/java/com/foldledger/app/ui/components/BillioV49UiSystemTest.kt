package com.foldledger.app.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.runway.resolveNextUpcomingSubscription
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class BillioV49UiSystemTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun upcomingSubscriptionSortsEarliestAndFormatsCountdown() {
        val today = LocalDate.of(2026, 12, 14)
        val subs = listOf(
            sampleSub(1L, "远期云盘", today.plusDays(12), "ACTIVE"),
            sampleSub(2L, "暂停服务", today.plusDays(1), "PAUSED"),
            sampleSub(3L, "ChatGPT Plus", today.plusDays(3), "ACTIVE")
        )
        val next = resolveNextUpcomingSubscription(subs, today)
        assertNotNull(next)
        assertEquals("ChatGPT Plus", next!!.first.name)
        assertEquals("3 天后续费", next.second)

        val dueToday = resolveNextUpcomingSubscription(listOf(sampleSub(4L, "iCloud+", today, "ACTIVE")), today)
        assertEquals("今天续费", dueToday?.second)

        assertNull(resolveNextUpcomingSubscription(listOf(sampleSub(5L, "已停用", today, "PAUSED")), today))
    }

    @Test
    fun wheelTimePickerUses24HourWithoutSecondsAndCancelPreservesOriginal() {
        var current by mutableStateOf(LocalTime.of(9, 15))
        var open by mutableStateOf(true)
        compose.setContent {
            if (open) {
                BillioWheelTimePickerDialog(
                    title = "选择执行时间",
                    initial = current,
                    onConfirm = { picked ->
                        current = picked
                        open = false
                    },
                    onDismiss = { open = false }
                )
            }
        }
        compose.onNodeWithTag("billio_wheel_time_picker").assertIsDisplayed()
        compose.onNodeWithText("09:15").assertIsDisplayed()
        // 确认不展示秒数格式
        compose.onAllNodesWithText("09:15:00", substring = true).assertCountEquals(0)
        // 取消不修改原有时间
        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertEquals(LocalTime.of(9, 15), current)
    }

    @Test
    fun categoryPickerSwitchesPrimaryAndKeepsOptionalSubCategory() {
        val primaries = listOf(
            sampleCategory(1L, "餐饮", "food", null, 0),
            sampleCategory(2L, "交通", "transport", null, 1)
        )
        val subs = mapOf(
            1L to listOf(sampleCategory(11L, "外卖", "takeout", 1L, 0)),
            2L to listOf(sampleCategory(21L, "地铁", "subway", 2L, 0))
        )
        var pickedPrimary by mutableStateOf(1L)
        var pickedSub by mutableStateOf<Long?>(11L)

        compose.setContent {
            BillioCategoryPickerContent(
                primaries = primaries,
                subCategoriesByParent = subs,
                selectedPrimaryId = pickedPrimary,
                selectedSubId = pickedSub,
                onSelect = { p, s ->
                    pickedPrimary = p
                    pickedSub = s
                }
            )
        }
        compose.onNodeWithText("外卖").assertIsDisplayed()
        compose.onNodeWithTag("billio_sub_cat_none").performClick()
        compose.waitForIdle()
        assertEquals(1L, pickedPrimary)
        assertNull(pickedSub)

        compose.onNodeWithTag("billio_primary_cat_2").performClick()
        compose.waitForIdle()
        assertEquals(2L, pickedPrimary)
        assertNull(pickedSub)
        compose.onNodeWithText("地铁").assertIsDisplayed()
    }

    @Test
    fun wheelTimePickerClickSelectsBoundariesAndConfirms() {
        var current by mutableStateOf(LocalTime.of(22, 58))
        var open by mutableStateOf(true)
        compose.setContent {
            if (open) {
                BillioWheelTimePickerDialog(
                    title = "选择执行时间",
                    initial = current,
                    onConfirm = { picked ->
                        current = picked
                        open = false
                    },
                    onDismiss = { open = false }
                )
            }
        }
        compose.onNodeWithTag("wheel_小时_23").performClick()
        compose.onNodeWithTag("wheel_分钟_59").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("23:59").assertIsDisplayed()
        compose.onNodeWithText("确定").performClick()
        compose.waitForIdle()
        assertEquals(LocalTime.of(23, 59), current)

        // 重开切换到 00:00 边界，确认 draft 与 initial 完整同步并可回写 00:00
        current = LocalTime.of(0, 1)
        open = true
        compose.waitForIdle()
        compose.onNodeWithTag("wheel_小时_00").assertIsDisplayed()
        compose.onNodeWithTag("wheel_分钟_00").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("确定").performClick()
        compose.waitForIdle()
        assertEquals(LocalTime.of(0, 0), current)
    }

    @Test
    fun categoryPickerSearchSubCategoryAutoSwitchesParent() {
        val primaries = listOf(
            sampleCategory(1L, "餐饮", "food", null, 0),
            sampleCategory(2L, "交通", "transport", null, 1)
        )
        val subs = mapOf(
            1L to listOf(sampleCategory(11L, "外卖", "takeout", 1L, 0)),
            2L to listOf(sampleCategory(21L, "地铁", "subway", 2L, 0))
        )
        var pickedPrimary by mutableStateOf(1L)
        var pickedSub by mutableStateOf<Long?>(11L)

        compose.setContent {
            BillioCategoryPickerContent(
                primaries = primaries,
                subCategoriesByParent = subs,
                selectedPrimaryId = pickedPrimary,
                selectedSubId = pickedSub,
                onSelect = { p, s ->
                    pickedPrimary = p
                    pickedSub = s
                }
            )
        }
        compose.onNodeWithTag("billio_category_search_input").performTextInput("地铁")
        compose.waitForIdle()
        compose.onNodeWithText("交通").assertIsDisplayed()
        compose.onNodeWithTag("billio_sub_cat_21").assertIsDisplayed()
        compose.onAllNodesWithText("餐饮").assertCountEquals(0)
        compose.onNodeWithTag("billio_sub_cat_21").performClick()
        compose.waitForIdle()
        assertEquals(2L, pickedPrimary)
        assertEquals(21L, pickedSub)
    }

    @Test
    fun nestedContainerGeometryMaintainsConcentricRadiiAndEditorialMoneySplitsCleanly() {
        val ws = com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
        assertEquals(ws.NestedOuterRadius, ws.NestedInnerRadius + ws.NestedContainerInset)
        assertEquals(ws.SubPaneOuterRadius, ws.SubPaneInnerRadius + ws.SubPaneInset)

        val parts = splitEditorialMinor(8_454_861L)
        assertEquals("", parts.sign)
        assertEquals("84,548", parts.intPart)
        assertEquals(".61", parts.decPart)

        val neg = splitEditorialMinor(-10_800L)
        assertEquals("-", neg.sign)
        assertEquals("108", neg.intPart)
        assertEquals(".00", neg.decPart)
    }

    @Test
    fun dailyBarVisualCompressionAndMonthPickerFormattingWorkAccurately() {
        // 单日大额 5000 元与日常 25 元（0.5%）对比：日常柱高仍保持可读高度而非贴地消失
        val small = com.foldledger.app.ui.designpreview.redesign.dailyBarVisualFraction(2_500L, 500_000L)
        val peak = com.foldledger.app.ui.designpreview.redesign.dailyBarVisualFraction(500_000L, 500_000L)
        val zero = com.foldledger.app.ui.designpreview.redesign.dailyBarVisualFraction(0L, 500_000L)
        assertEquals(1f, peak, 0.001f)
        assertEquals(0f, zero, 0.001f)
        org.junit.Assert.assertTrue("Small day bar should remain readable, was $small", small >= 0.09f && small < 0.25f)

        // 月份选择弹窗 10 万以内精确显示整数（如 -6571 / +10230），10 万起柔和简写
        assertEquals("6571", formatMonthPickerAmount(657_100L))
        assertEquals("10230", formatMonthPickerAmount(1_023_000L))
        assertEquals("12.5万", formatMonthPickerAmount(12_500_000L))
        assertEquals("<1", formatMonthPickerAmount(50L))
    }

    private fun sampleCategory(id: Long, name: String, iconKey: String, parentId: Long?, sortOrder: Int) = CategoryEntity(
        id = id,
        name = name,
        iconKey = iconKey,
        colorToken = "gold",
        type = TransactionType.EXPENSE,
        parentId = parentId,
        sortOrder = sortOrder,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun sampleSub(id: Long, name: String, due: LocalDate, status: String) = SubscriptionEntity(
        id = id,
        name = name,
        iconKey = "membership",
        themeKey = "gold",
        expectedMinor = 2000L,
        primaryCategoryId = null,
        subCategoryId = null,
        startDay = due.minusMonths(1).toEpochDay(),
        nextDueDay = due.toEpochDay(),
        anchorDay = due.dayOfMonth,
        cycle = "MONTH",
        customDays = null,
        autoRenew = true,
        reminderDays = "1,3",
        reminderMinute = 540,
        note = "",
        status = status
    )
}
