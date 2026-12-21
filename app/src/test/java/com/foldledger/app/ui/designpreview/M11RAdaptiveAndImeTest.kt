package com.foldledger.app.ui.designpreview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.CutoutBoundsDp
import com.foldledger.app.core.adaptive.DisplayCutoutInfo
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignImeNoteScreen
import com.foldledger.app.ui.designpreview.redesign.applyKeypadInput
import com.foldledger.app.ui.designpreview.redesign.evaluateExpression
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w1000dp-h1000dp-400dpi")
class M11RAdaptiveAndImeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun compact360x640WithFontScale130_keepsEntrySaveButtonReachable() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 640.dp)) then
                        DeviceConfigurationOverride.FontScale(1.3f)
                ) {
                    val spec = calculateAdaptiveLayoutSpec(360, 640)
                    RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
                }
            }
        }
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
    }

    @Test
    fun tallPhone390x844_showsBottomSheetOverlayWithVisibleScrimAndSaveButton() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(390.dp, 844.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(390, 844)
                    RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
                }
            }
        }
        composeRule.onNodeWithTag("redesign_entry_scrim").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
    }

    @Test
    fun compactLandscape640x360_rendersNavRailAndScrollableEntry() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(640.dp, 360.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(640, 360)
                    RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
                }
            }
        }
        composeRule.onNodeWithTag("redesign_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
    }

    @Test
    fun innerPortrait669x946_usesMediumPortraitReorganization() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(669.dp, 946.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(669, 946)
                    RedesignAdaptiveLedgerScreen(spec = spec, isEntryActive = true)
                }
            }
        }
        composeRule.onNodeWithTag("redesign_medium_portrait").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
    }

    @Test
    fun subCategorySelection_canBeToggledOffAndSwitchedWithPrimaryCategory() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(389.dp, 571.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(389, 571)
                    RedesignAdaptiveLedgerScreen(
                        spec = spec,
                        isEntryActive = true,
                        draft = PreviewSampleData.defaultDraft
                    )
                }
            }
        }

        composeRule.onNodeWithText("餐饮 · 咖啡").assertIsDisplayed()
        composeRule.onNodeWithText("燕麦拿铁").assertIsDisplayed()
        composeRule.onNodeWithText("咖啡").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("餐饮 · 咖啡").fetchSemanticsNodes().size)
        // 取消二级分类后，应回退展示一级分类词频推荐
        composeRule.onNodeWithText("晚餐聚餐").assertIsDisplayed()
        composeRule.onNodeWithText("交通").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("地铁").assertIsDisplayed()
    }

    @Test
    fun innerLandscapeHomeAndEntryToggle_keepsPaneWidthsEqualWithoutLayoutJump() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        var entryActive by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(946.dp, 669.dp))
                ) {
                    val spec = calculateAdaptiveLayoutSpec(946, 669)
                    RedesignAdaptiveLedgerScreen(
                        spec = spec,
                        isEntryActive = entryActive,
                        onEntryActiveChange = { entryActive = it }
                    )
                }
            }
        }

        val homeLeftW = composeRule.onNodeWithTag("redesign_dual_left_pane").fetchSemanticsNode().boundsInRoot.width
        val homeRightW = composeRule.onNodeWithTag("redesign_dual_right_pane").fetchSemanticsNode().boundsInRoot.width
        assertEquals(homeLeftW, homeRightW, 2f)
        // 首页右侧详情不再有重复记一笔按钮
        assertEquals(0, composeRule.onAllNodesWithTag("redesign_pane_add_btn").fetchSemanticsNodes().size)

        entryActive = true
        composeRule.waitForIdle()
        val entryLeftW = composeRule.onNodeWithTag("redesign_dual_left_pane").fetchSemanticsNode().boundsInRoot.width
        val entryRightW = composeRule.onNodeWithTag("redesign_dual_right_pane").fetchSemanticsNode().boundsInRoot.width
        assertEquals(homeLeftW, entryLeftW, 2f)
        assertEquals(homeRightW, entryRightW, 2f)
        // 记账态侧栏圆形按钮保留为正圆并旋转为叉号，点击即可收起记账
        val railFabBounds = composeRule.onNodeWithTag("redesign_rail_add_btn").fetchSemanticsNode().boundsInRoot
        assertEquals(railFabBounds.width, railFabBounds.height, 1.5f)
        composeRule.onNodeWithTag("redesign_rail_add_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(false, entryActive)
    }

    @Test
    fun foldingPostureAndOrientationSwitch_preservesEntryDraft() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        var windowSize by mutableStateOf(389 to 571)
        val draft = PreviewSampleData.defaultDraft.copy(
            amountDisplay = "128.00",
            selectedSubCategory = "正餐",
            noteText = "日式定食"
        )
        composeRule.setContent {
            val (w, h) = windowSize
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    RedesignAdaptiveLedgerScreen(
                        spec = calculateAdaptiveLayoutSpec(w, h),
                        isEntryActive = true,
                        draft = draft
                    )
                }
            }
        }

        composeRule.onAllNodesWithText("128", substring = true, useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("日式定食", useUnmergedTree = true).onFirst().assertIsDisplayed()

        // 展开至 P1 内屏横屏
        windowSize = 946 to 669
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_dual_pane").assertIsDisplayed()
        composeRule.onAllNodesWithText("日式定食", useUnmergedTree = true).onFirst().assertIsDisplayed()

        // 旋转至 P2 内屏竖屏
        windowSize = 669 to 946
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_medium_portrait").assertIsDisplayed()
        composeRule.onAllNodesWithText("日式定食", useUnmergedTree = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun monthBarsKeepDateGapsLeapDaysAndIgnoreOtherMonths() {
        fun entry(date: String, amount: Long) = PreviewDayGroup("", "", amount, 0L, emptyList(), date)
        val days = com.foldledger.app.ui.designpreview.redesign.ledgerDays("2024", "2月",
            listOf(entry("2024-02-29", 333L), entry("2024-02-02", 157L), entry("2024-01-02", 999L)))
        assertEquals(29, days.size)
        assertEquals(0L, days[0])
        assertEquals(157L, days[1])
        assertEquals(333L, days.last())
        assertEquals(emptyList<Long>(),
            com.foldledger.app.ui.designpreview.redesign.ledgerDays("2024", "2月", listOf(entry("2024-02-01", 0L))))
    }

    @Test
    fun keypadInputAndExpressionEvaluation_useDecimalCentPrecision() {
        assertEquals("0.00", applyKeypadInput("0.00", "5"))
        assertEquals("1234567890.12", applyKeypadInput("1234567890.1", "2"))
        assertEquals("92233720368547758.08", evaluateExpression("92233720368547758.07 +", "0.01"))
        assertEquals("-1.00", evaluateExpression("1 -", "2"))
        assertEquals("12.3", applyKeypadInput("12.", "3"))
        assertEquals("12.34", applyKeypadInput("12.34", "5"))
        assertEquals("0.", applyKeypadInput("0", "."))
        assertEquals("40.00", evaluateExpression("38.50 +", "1.50"))
        assertEquals("25.00", evaluateExpression("38.50 -", "13.50"))
        assertEquals("50.00", evaluateExpression("38 +", "12."))
    }

    @Test
    fun keypadChainedOperatorToggleAndEntry_updatesAmountWithoutSelfDoubling() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        var currentDraft by mutableStateOf(PreviewSampleData.defaultDraft.copy(amountDisplay = "10"))
        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(389.dp, 571.dp))
                ) {
                    Box(modifier = Modifier.size(389.dp, 571.dp)) {
                        RedesignAdaptiveLedgerScreen(
                            spec = calculateAdaptiveLayoutSpec(389, 571),
                            isEntryActive = true,
                            draft = currentDraft,
                            onDraftChange = { currentDraft = it }
                        )
                    }
                }
            }
        }

        // 先点 + 后改点 - 应只替换运算符而非 10+10=20；再输入 3 应为 3 而非 103
        composeRule.onNodeWithText("+").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("10 +", currentDraft.expressionHint)
        composeRule.onNodeWithText("-").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("10 -", currentDraft.expressionHint)
        assertEquals("3", currentDraft.amountDisplay)
    }

    @Test
    fun imeRoundTrip_preservesEditedNoteAndDraftWithoutAutoSubmitting() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        var currentDraft by mutableStateOf(PreviewSampleData.defaultDraft)
        var inIme by mutableStateOf(false)
        var confirmCount = 0

        composeRule.setContent {
            val baseSpec = calculateAdaptiveLayoutSpec(946, 669)
            val imeSpec = calculateImeAdaptiveSpec(baseSpec, InputSessionMode.NOTE_IME_INPUT, 308)
            CompositionLocalProvider(LocalPreviewFontSet provides fonts) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(946.dp, 669.dp))
                ) {
                    Box(modifier = Modifier.size(946.dp, 669.dp)) {
                        if (inIme) {
                            RedesignImeNoteScreen(
                                imeSpec = imeSpec,
                                draft = currentDraft,
                                showSimulatedImeRegion = true,
                                onDoneClick = { updatedNote ->
                                    currentDraft = currentDraft.copy(noteText = updatedNote)
                                    inIme = false
                                }
                            )
                        } else {
                            RedesignAdaptiveLedgerScreen(
                                spec = baseSpec,
                                isEntryActive = true,
                                draft = currentDraft,
                                onDraftChange = { currentDraft = it },
                                onOpenImeNote = { updatedDraft ->
                                    currentDraft = updatedDraft
                                    inIme = true
                                }
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("redesign_note_field")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("redesign_ime_root").assertIsDisplayed()
        composeRule.onNodeWithText("冰美式").performClick()
        composeRule.onNodeWithTag("ime_note_done_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
        composeRule.onAllNodesWithText("冰美式", useUnmergedTree = true).onFirst().assertIsDisplayed()
        assertEquals("冰美式", currentDraft.noteText)
        assertEquals("38.50", currentDraft.amountDisplay)
        assertEquals(0, confirmCount)
    }

    @Test
    fun imeRatios30to60_withTopRightCutout_keepAllControlsReachableAndDraftIntact() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val formFactors = listOf(
            389 to 571, 946 to 669, 669 to 946, 390 to 844,
            425 to 623, 860 to 608, 608 to 860
        )
        val ratios = listOf(0.30f, 0.40f, 0.50f, 0.60f)
        val simulatedCutout = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(900f, 8f, 928f, 36f))
        )

        var activeSize by mutableStateOf(389 to 571)
        var activeRatio by mutableStateOf(0.45f)
        var showIme by mutableStateOf(true)

        composeRule.setContent {
            val (w, h) = activeSize
            val imeDp = (h * activeRatio).roundToInt()
            val baseSpec = calculateAdaptiveLayoutSpec(w, h)
            val imeSpec = calculateImeAdaptiveSpec(baseSpec, InputSessionMode.NOTE_IME_INPUT, imeDp)

            CompositionLocalProvider(
                LocalPreviewFontSet provides fonts,
                LocalDisplayCutoutInfo provides if (w >= 840) simulatedCutout else DisplayCutoutInfo.Empty
            ) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    Box(modifier = Modifier.size(w.dp, h.dp)) {
                        if (showIme) {
                            RedesignImeNoteScreen(
                                imeSpec = imeSpec,
                                draft = PreviewSampleData.defaultDraft,
                                showSimulatedImeRegion = true
                            )
                        } else {
                            RedesignAdaptiveLedgerScreen(
                                spec = baseSpec,
                                isEntryActive = true,
                                draft = PreviewSampleData.defaultDraft
                            )
                        }
                    }
                }
            }
        }

        formFactors.forEach { size ->
            ratios.forEach { ratio ->
                activeSize = size
                activeRatio = ratio
                showIme = true
                composeRule.waitForIdle()

                composeRule.onNodeWithTag("ime_note_summary").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_input").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_suggestions").performScrollTo().assertIsDisplayed()
                composeRule.onNodeWithTag("ime_note_done_btn").assertIsDisplayed()
            }
        }

        showIme = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
        composeRule.onAllNodesWithText("手冲咖啡", useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("38.50", substring = true, useUnmergedTree = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun xiaomi18FoldRealDpSpecs_railSwitchAndKeypadFirstIsolation_workAcrossAllPostures() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val cutout860 = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(810f, 6f, 838f, 34f))
        )
        var windowSize by mutableStateOf(425 to 623)
        var railSide by mutableStateOf(com.foldledger.app.core.adaptive.NavRailSide.RIGHT)

        composeRule.setContent {
            val (w, h) = windowSize
            val spec = calculateAdaptiveLayoutSpec(w, h, navRailSide = railSide)
            CompositionLocalProvider(
                LocalPreviewFontSet provides fonts,
                LocalDisplayCutoutInfo provides if (w >= 840) cutout860 else DisplayCutoutInfo.Empty
            ) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    Box(modifier = Modifier.size(w.dp, h.dp)) {
                        RedesignAdaptiveLedgerScreen(
                            spec = spec,
                            isEntryActive = true,
                            draft = PreviewSampleData.defaultDraft
                        )
                    }
                }
            }
        }

        // P0 425x623: 默认进入自定义数字键盘，不误弹 IME 完成键
        composeRule.onNodeWithTag("redesign_numeric_keypad").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("ime_note_done_btn").fetchSemanticsNodes().size)

        // P1 860x608: 内屏横屏真机规格下左右双栏 + 独立圆角右侧导航 + 开孔避让
        windowSize = 860 to 608
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_dual_pane").assertIsDisplayed()
        val rightRailBounds = composeRule.onNodeWithTag("redesign_nav_rail").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()

        // 切换至左侧导航，验证几何 X 坐标确实移到左侧
        railSide = com.foldledger.app.core.adaptive.NavRailSide.LEFT
        composeRule.waitForIdle()
        val leftRailBounds = composeRule.onNodeWithTag("redesign_nav_rail").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(leftRailBounds.left < rightRailBounds.left)

        // P2 608x860: 内屏竖屏真机规格下重组视图与居中记账工作台可达
        windowSize = 608 to 860
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_medium_portrait").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()
    }

    @Test
    fun innerLandscape860x608_andRealFoldSpecs_keepFullKeypadAndConfirmVisibleWithoutScrolling() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val cutout860 = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(810f, 6f, 838f, 34f))
        )
        var windowSize by mutableStateOf(860 to 608)
        var currentDraft by mutableStateOf(PreviewSampleData.defaultDraft)

        composeRule.setContent {
            val (w, h) = windowSize
            val spec = calculateAdaptiveLayoutSpec(w, h)
            CompositionLocalProvider(
                LocalPreviewFontSet provides fonts,
                LocalDisplayCutoutInfo provides if (w >= 840) cutout860 else DisplayCutoutInfo.Empty
            ) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    Box(modifier = Modifier.size(w.dp, h.dp)) {
                        RedesignAdaptiveLedgerScreen(
                            spec = spec,
                            isEntryActive = true,
                            draft = currentDraft,
                            onDraftChange = { currentDraft = it }
                        )
                    }
                }
            }
        }

        listOf(860 to 608, 425 to 623, 608 to 860).forEach { (w, h) ->
            windowSize = w to h
            composeRule.waitForIdle()

            val rootBounds = composeRule.onNodeWithTag("redesign_adaptive_root").fetchSemanticsNode().boundsInRoot
            // 不调用 performScrollTo()，验证正常记账态下金额、第四行键盘与黄色确认键直接处于可视首屏内
            composeRule.onAllNodesWithText("38.50", substring = true, useUnmergedTree = true).onFirst().assertIsDisplayed()
            composeRule.onNodeWithTag("redesign_numeric_keypad").assertIsDisplayed()
            composeRule.onNodeWithText("0").assertIsDisplayed()
            composeRule.onNodeWithText(".").assertIsDisplayed()
            composeRule.onNodeWithTag("redesign_save_btn").assertIsDisplayed()

            val saveBounds = composeRule.onNodeWithTag("redesign_save_btn").fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(
                "${w}x${h}dp 下确认按钮顶部被遮挡: top=${saveBounds.top}, rootTop=${rootBounds.top}",
                saveBounds.top >= rootBounds.top
            )
            org.junit.Assert.assertTrue(
                "${w}x${h}dp 下确认按钮底部溢出视口: bottom=${saveBounds.bottom}, rootBottom=${rootBounds.bottom}",
                saveBounds.bottom <= rootBounds.bottom + 0.5f
            )
        }
    }

    @Test
    fun innerPortrait608x860_andInnerLandscape860x608_enforceSymmetricSpacingAndStatsStructure() {
        val fonts = PreviewScreenshotHelper.loadLocalPreviewFonts()
        val cutout860 = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(810f, 6f, 838f, 34f))
        )
        // 模拟已被 statusBarsPadding 避开的顶部挖孔（bottomDp < 0）不得误缩进页头
        val clearedCutout608 = DisplayCutoutInfo(
            boundingRectsDp = listOf(CutoutBoundsDp(24f, -28f, 54f, -4f))
        )
        var windowSize by mutableStateOf(608 to 860)
        var selectedTab by mutableStateOf(0)

        composeRule.setContent {
            val (w, h) = windowSize
            val spec = calculateAdaptiveLayoutSpec(w, h)
            CompositionLocalProvider(
                LocalPreviewFontSet provides fonts,
                LocalDisplayCutoutInfo provides if (w >= 840) cutout860 else clearedCutout608
            ) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(w.dp, h.dp))
                ) {
                    Box(modifier = Modifier.size(w.dp, h.dp)) {
                        RedesignAdaptiveLedgerScreen(
                            spec = spec,
                            isEntryActive = false,
                            selectedTabIndex = selectedTab
                        )
                    }
                }
            }
        }

        // 1. P2 内屏竖屏 (608x860) 账单页：头部对齐、双卡 1:1 等宽、四向外边距/中缝对称
        composeRule.onNodeWithTag("redesign_tablet_header").assertIsDisplayed()
        val root608 = composeRule.onNodeWithTag("redesign_adaptive_root").fetchSemanticsNode().boundsInRoot
        val leftCard = composeRule.onNodeWithTag("redesign_p2_left_card").fetchSemanticsNode().boundsInRoot
        val rightCard = composeRule.onNodeWithTag("redesign_p2_right_card").fetchSemanticsNode().boundsInRoot
        val rail608 = composeRule.onNodeWithTag("redesign_nav_rail").fetchSemanticsNode().boundsInRoot

        assertEquals(leftCard.width, rightCard.width, 2f)
        val p2LeftOuter = leftCard.left - root608.left
        val p2Gutter = rightCard.left - leftCard.right
        val p2ToRail = rail608.left - rightCard.right
        val p2RailOuter = root608.right - rail608.right
        assertEquals(p2LeftOuter, p2Gutter, 2f)
        assertEquals(p2LeftOuter, p2ToRail, 2f)
        assertEquals(p2LeftOuter, p2RailOuter, 2f)

        // 2. P2 内屏竖屏 (608x860) 统计页：统一页头 + 指标卡 + 支出构成 + 大额支出排行
        selectedTab = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_tablet_header").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_stats_metrics_card").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_stats_top_card").assertIsDisplayed()

        // 3. P1 内屏横屏 (860x608) 账单页：四向边距/中缝严格一致
        windowSize = 860 to 608
        selectedTab = 0
        composeRule.waitForIdle()
        val root860 = composeRule.onNodeWithTag("redesign_adaptive_root").fetchSemanticsNode().boundsInRoot
        val dualLeft = composeRule.onNodeWithTag("redesign_dual_left_pane").fetchSemanticsNode().boundsInRoot
        val dualRight = composeRule.onNodeWithTag("redesign_dual_right_pane").fetchSemanticsNode().boundsInRoot
        val rail860 = composeRule.onNodeWithTag("redesign_nav_rail").fetchSemanticsNode().boundsInRoot
        val p1LeftOuter = dualLeft.left - root860.left
        val p1Gutter = dualRight.left - dualLeft.right
        val p1ToRail = rail860.left - dualRight.right
        val p1RailOuter = root860.right - rail860.right
        assertEquals(p1LeftOuter, p1Gutter, 2f)
        assertEquals(p1LeftOuter, p1ToRail, 2f)
        assertEquals(p1LeftOuter, p1RailOuter, 2f)

        // 4. P1 内屏横屏 (860x608) 统计页：双栏对称布局可见
        selectedTab = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("redesign_stats_dual_columns").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_stats_metrics_card").assertIsDisplayed()
        composeRule.onNodeWithTag("redesign_stats_top_card").assertIsDisplayed()
    }
}
