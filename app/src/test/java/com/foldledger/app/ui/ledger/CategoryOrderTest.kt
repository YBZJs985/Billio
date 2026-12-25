package com.foldledger.app.ui.ledger

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.CategoryDeleteImpact
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewIconKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w425dp-h760dp-440dpi")
class CategoryOrderTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleCategories(count: Int = 5): List<PreviewCategory> =
        (1L..count.toLong()).map { id ->
            val sub = "子项$id"
            PreviewCategory(
                id = id,
                name = "分类$id",
                icon = PreviewIconKey.DINING,
                subCategories = if (id == 1L) listOf(sub) else emptyList(),
                iconKeyOverride = "dining",
                subCategoryIds = if (id == 1L) mapOf(sub to (100L + id)) else emptyMap(),
                subCategoryIconKeys = if (id == 1L) mapOf(sub to "dining") else emptyMap()
            )
        }

    @Test
    fun dragPersistsOnceAndRoundTrips() {
        var state by mutableStateOf(sampleCategories(5))
        var writes = 0
        rule.setContent {
            Box(Modifier.width(365.dp).height(650.dp)) {
                CategoryPrimaryOrderList(
                    categories = state,
                    onReorder = { ids ->
                        writes++
                        val byId = state.associateBy { it.id }
                        state = ids.mapNotNull { byId[it] }
                    }
                )
            }
        }
        val handle = rule.onNodeWithTag("category_drag_handle_1")
        handle.performTouchInput { swipe(center, center + Offset(0f, height * 2.5f), 450) }
        rule.waitForIdle()
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L), state.map { it.id })
        assertEquals(1, writes)

        handle.performTouchInput { swipe(center, center - Offset(0f, height * 2.5f), 400) }
        rule.waitForIdle()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), state.map { it.id })
        assertEquals(2, writes)
    }

    @Test
    fun canceledDragDoesNotWrite() {
        var state by mutableStateOf(sampleCategories(5))
        var writes = 0
        rule.setContent {
            Box(Modifier.width(365.dp).height(650.dp)) {
                CategoryPrimaryOrderList(
                    categories = state,
                    onReorder = { ids ->
                        writes++
                        val byId = state.associateBy { it.id }
                        state = ids.mapNotNull { byId[it] }
                    }
                )
            }
        }
        rule.onNodeWithTag("category_drag_handle_1").performTouchInput {
            down(center)
            moveBy(Offset(0f, height * 2.5f))
            cancel()
        }
        rule.waitForIdle()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), state.map { it.id })
        assertEquals(0, writes)
    }

    @Test
    fun externalParentScrollCoordinatesReorderAccurately() {
        var state by mutableStateOf(sampleCategories(6))
        var writes = 0
        rule.setContent {
            val scroll = rememberScrollState()
            val parentScroll = remember(scroll) { CategoryParentScroll(scroll) }
            Box(
                Modifier
                    .size(380.dp, 620.dp)
                    .onGloballyPositioned { coords ->
                        parentScroll.viewportTopInRoot = coords.positionInRoot().y
                        parentScroll.viewportHeightPx = coords.size.height.toFloat()
                    }
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(Modifier.height(120.dp))
                    CompositionLocalProvider(LocalCategoryParentScroll provides parentScroll) {
                        CategoryPrimaryOrderList(
                            categories = state,
                            useExternalScroll = true,
                            onReorder = { ids ->
                                writes++
                                val byId = state.associateBy { it.id }
                                state = ids.mapNotNull { byId[it] }
                            }
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("category_drag_handle_1").performTouchInput {
            swipe(center, center + Offset(0f, height * 2.5f), 450)
        }
        rule.waitForIdle()
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L, 6L), state.map { it.id })
        assertEquals(1, writes)
    }

    @Test
    fun accessibilityActionMovesOnceAndOptimisticOrderHandlesBackToBackDrags() {
        val initial = sampleCategories(4)
        var lastSaved: List<Long> = emptyList()
        var writes = 0
        rule.setContent {
            Box(Modifier.width(365.dp).height(500.dp)) {
                // 故意不更新 categories，模拟异步 Room 回流延迟，验证连续操作基于乐观顺序累积
                CategoryPrimaryOrderList(
                    categories = initial,
                    onReorder = { ids ->
                        writes++
                        lastSaved = ids
                    }
                )
            }
        }
        val moveDown = rule.onNodeWithTag("category_drag_handle_1")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            ?.first { it.label == "下移" }
        checkNotNull(moveDown)
        rule.runOnIdle { moveDown.action() }
        rule.waitForIdle()
        assertEquals(listOf(2L, 1L, 3L, 4L), lastSaved)
        assertEquals(1, writes)

        val moveDownAgain = rule.onNodeWithTag("category_drag_handle_1")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.CustomActions)
            ?.first { it.label == "下移" }
        checkNotNull(moveDownAgain)
        rule.runOnIdle { moveDownAgain.action() }
        rule.waitForIdle()
        assertEquals(listOf(2L, 3L, 1L, 4L), lastSaved)
        assertEquals(2, writes)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w860dp-h608dp-440dpi")
    fun dualPaneSortModeUsesUnifiedOrderListAndSelection() {
        var state by mutableStateOf(sampleCategories(5))
        var writes = 0
        val p1Spec = calculateAdaptiveLayoutSpec(860, 608, FoldingPosture.Flat, NavRailSide.RIGHT)
        rule.setContent {
            Box(Modifier.size(860.dp, 608.dp)) {
                CategoryManagementSection(
                    expenseCategories = state,
                    incomeCategories = emptyList(),
                    onCreateCategory = { _, _, _, _ -> },
                    onUpdateCategory = { _, _, _ -> },
                    onReorderCategories = { ids ->
                        writes++
                        val byId = state.associateBy { it.id }
                        state = ids.mapNotNull { byId[it] }
                    },
                    onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                    onDeleteCategory = { _, _, _ -> },
                    initialSortMode = true,
                    spec = p1Spec,
                    fillViewportHeight = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        rule.onNodeWithTag("category_dual_primary_1").assertIsDisplayed()
        val stateDesc = rule.onNodeWithTag("category_drag_handle_1")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.StateDescription)
        assertEquals("第1项，共5项", stateDesc)

        rule.onNodeWithTag("category_drag_handle_1").performTouchInput {
            swipe(center, center + Offset(0f, height * 2.4f), 450)
        }
        rule.waitForIdle()
        assertEquals(listOf(2L, 3L, 1L, 4L, 5L), state.map { it.id })
        assertEquals(1, writes)
    }

    @Test
    fun singlePaneSortModeOpensAndReturnsFromSubSort() {
        val categories = sampleCategories(4)
        rule.setContent {
            Box(Modifier.size(390.dp, 700.dp)) {
                CategoryManagementSection(
                    expenseCategories = categories,
                    incomeCategories = emptyList(),
                    onCreateCategory = { _, _, _, _ -> },
                    onUpdateCategory = { _, _, _ -> },
                    onReorderCategories = {},
                    onQueryDeleteImpact = { CategoryDeleteImpact(0, 0, 0) },
                    onDeleteCategory = { _, _, _ -> },
                    initialSortMode = true,
                    fillViewportHeight = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        rule.onNodeWithText("分类1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("category_sub_sort_back").assertIsDisplayed()
        rule.onNodeWithText("子项1").assertIsDisplayed()

        rule.onNodeWithTag("category_sub_sort_back").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("category_drag_handle_1").assertIsDisplayed()
    }

    @Test
    fun externalParentScrollWorksWhenAlreadyScrolled() {
        var state by mutableStateOf(sampleCategories(14))
        var writes = 0
        var scrollStateRef: androidx.compose.foundation.ScrollState? = null
        rule.setContent {
            val scroll = rememberScrollState()
            scrollStateRef = scroll
            val parentScroll = remember(scroll) { CategoryParentScroll(scroll) }
            Box(
                Modifier
                    .size(380.dp, 500.dp)
                    .onGloballyPositioned { coords ->
                        parentScroll.viewportTopInRoot = coords.positionInRoot().y
                        parentScroll.viewportHeightPx = coords.size.height.toFloat()
                    }
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(Modifier.height(140.dp))
                    CompositionLocalProvider(LocalCategoryParentScroll provides parentScroll) {
                        CategoryPrimaryOrderList(
                            categories = state,
                            useExternalScroll = true,
                            onReorder = { ids ->
                                writes++
                                val byId = state.associateBy { it.id }
                                state = ids.mapNotNull { byId[it] }
                            }
                        )
                    }
                }
            }
        }
        rule.runOnIdle {
            checkNotNull(scrollStateRef)
        }
        // 先把外层滚下去，验证非零 scroll.value 下拖拽坐标依然精确。
        rule.onNodeWithTag("category_primary_card_8").performTouchInput {
            swipe(center, center - Offset(0f, 320f), 200)
        }
        rule.waitForIdle()
        val scrolled = scrollStateRef!!.value
        org.junit.Assert.assertTrue("expected non-zero scroll", scrolled > 0)

        rule.onNodeWithTag("category_drag_handle_8").performTouchInput {
            swipe(center, center + Offset(0f, height * 2.4f), 450)
        }
        rule.waitForIdle()
        val newIndex = state.indexOfFirst { it.id == 8L }
        assertEquals(9, newIndex)
        assertEquals(1, writes)
    }
}
