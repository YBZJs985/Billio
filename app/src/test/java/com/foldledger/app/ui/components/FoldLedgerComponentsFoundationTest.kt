package com.foldledger.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FoldLedgerComponentsFoundationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolveOverlayPresentation_mapsP0P1P2Correctly() {
        assertEquals(
            OverlayPresentation.COMPACT_BOTTOM_SHEET,
            resolveOverlayPresentation(412.dp, 915.dp)
        )
        assertEquals(
            OverlayPresentation.MEDIUM_DIALOG,
            resolveOverlayPresentation(608.dp, 860.dp)
        )
        assertEquals(
            OverlayPresentation.EXPANDED_DIALOG,
            resolveOverlayPresentation(860.dp, 608.dp)
        )

        val p0Spec = calculateAdaptiveLayoutSpec(412, 915, FoldingPosture.Flat, NavRailSide.RIGHT)
        val p1Spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat, NavRailSide.RIGHT)
        val p2Spec = calculateAdaptiveLayoutSpec(608, 860, FoldingPosture.Flat, NavRailSide.RIGHT)
        assertEquals(OverlayPresentation.COMPACT_BOTTOM_SHEET, resolveOverlayPresentation(p0Spec))
        assertEquals(OverlayPresentation.EXPANDED_DIALOG, resolveOverlayPresentation(p1Spec))
        assertEquals(OverlayPresentation.MEDIUM_DIALOG, resolveOverlayPresentation(p2Spec))
    }

    @Test
    fun monthPickerPositionsBelowOrAboveAnchorAndStaysInsideWindow() {
        val provider = MonthPickerPosition(gap = 6, margin = 8)
        val window = IntSize(400, 600)
        val popup = IntSize(264, 268)
        assertEquals(IntOffset(18, 92), provider.calculatePosition(
            IntRect(18, 38, 102, 86), window, LayoutDirection.Ltr, popup
        ))
        assertEquals(IntOffset(128, 198), provider.calculatePosition(
            IntRect(310, 472, 392, 520), window, LayoutDirection.Ltr, popup
        ))
        assertEquals(IntOffset(128, 92), provider.calculatePosition(
            IntRect(310, 38, 392, 86), window, LayoutDirection.Rtl, popup
        ))
        assertEquals(IntOffset.Zero, provider.calculatePosition(
            IntRect(0, 0, 72, 48), IntSize(200, 180), LayoutDirection.Ltr, IntSize(200, 180)
        ))
    }

    @Test
    fun confirmAndDangerDialogs_renderAndTriggerActions() {
        var confirmed by mutableStateOf(false)
        var dangerConfirmed by mutableStateOf(false)
        var showConfirm by mutableStateOf(true)
        var showDanger by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                if (showConfirm) {
                    FoldLedgerConfirmDialog(
                        title = "应用个人分类模板",
                        message = "将补齐个人收支模板",
                        confirmText = "确认导入",
                        onConfirm = {
                            confirmed = true
                            showConfirm = false
                            showDanger = true
                        },
                        onDismiss = { showConfirm = false },
                        previewContent = { Text("共 24 一级 + 75 二级") }
                    )
                }
                if (showDanger) {
                    FoldLedgerDangerDialog(
                        title = "删除分类",
                        message = "删除后历史账单将迁移到目标分类",
                        confirmText = "确认删除",
                        onConfirm = { dangerConfirmed = true },
                        onDismiss = { showDanger = false }
                    )
                }
            }
        }

        composeRule.onNodeWithText("应用个人分类模板").assertIsDisplayed()
        composeRule.onNodeWithText("共 24 一级 + 75 二级").assertIsDisplayed()
        composeRule.onNodeWithText("确认导入").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(confirmed)

        composeRule.onNodeWithText("删除分类").assertIsDisplayed()
        composeRule.onNodeWithText("确认删除").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(dangerConfirmed)
    }

    @Test
    fun formSelectionAndActionMenu_renderAndRespond() {
        var formSaved by mutableStateOf(false)
        var selectedOption by mutableStateOf("B")
        var menuClicked by mutableStateOf(false)
        var step by mutableIntStateOf(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                Box(modifier = Modifier.size(420.dp, 760.dp)) {
                    when (step) {
                        0 -> FoldLedgerFormSheetOrDialog(
                            title = "新建二级分类",
                            confirmText = "保存",
                            onConfirm = {
                                formSaved = true
                                step = 1
                            },
                            onDismiss = {}
                        ) {
                            FoldLedgerInputField(
                                value = "买菜",
                                onValueChange = {},
                                label = "分类名称"
                            )
                        }

                        1 -> FoldLedgerSelectionSheetOrDialog(
                            title = "选择目标分类",
                            options = listOf(
                                FoldLedgerSelectionOption("A", "餐饮"),
                                FoldLedgerSelectionOption("B", "购物", subtitle = "常用分类")
                            ),
                            selectedValue = selectedOption,
                            onSelect = {
                                selectedOption = it
                                step = 2
                            },
                            onDismiss = {}
                        )

                        else -> FoldLedgerActionMenu(
                            expanded = true,
                            onDismissRequest = {},
                            items = listOf(
                                FoldLedgerMenuItem(
                                    id = "edit",
                                    label = "编辑分类",
                                    icon = Icons.Rounded.Edit,
                                    onClick = { menuClicked = true }
                                )
                            )
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("新建二级分类").assertIsDisplayed()
        composeRule.onNodeWithText("保存").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(formSaved)

        composeRule.onNodeWithText("选择目标分类").assertIsDisplayed()
        composeRule.onNodeWithText("餐饮").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("A", selectedOption)

        composeRule.onNodeWithText("编辑分类").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(menuClicked)
    }

    @Test
    fun segmentedPill_selectsOptionWithReducedMotion() {
        var selectedTab by mutableIntStateOf(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                FoldLedgerSegmentedPill(
                    options = listOf("支出", "收入"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }
        }

        composeRule.onNodeWithText("收入").performClick()
        assertEquals(1, selectedTab)

    }
}
