package com.foldledger.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class FLScrollEdgeEffectTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [35])
    fun verticalScrollState_rendersAcrossAllEdgesAndReachesBottom() {
        lateinit var scrollState: ScrollState
        var footerClicks by mutableIntStateOf(0)

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 320.dp))
            ) {
                scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(FoldLedgerColors.CanvasBg)
                        .flScrollEdgeEffect(scrollState = scrollState, sides = FLScrollEdgeSides.Vertical)
                        .verticalScroll(scrollState)
                ) {
                    repeat(20) { idx ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clickable { if (idx == 19) footerClicks++ }
                                .testTag("vs_item_$idx")
                        ) {
                            Text("Row $idx")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertTrue(scrollState.canScrollForward)

        runBlocking {
            scrollState.scrollTo(scrollState.maxValue / 2)
        }
        composeRule.waitForIdle()
        assertTrue(scrollState.canScrollBackward)
        assertTrue(scrollState.canScrollForward)

        runBlocking {
            scrollState.scrollTo(scrollState.maxValue)
        }
        composeRule.waitForIdle()
        assertTrue(!scrollState.canScrollForward)
        composeRule.onNodeWithTag("vs_item_19").assertIsDisplayed().performClick()
        assertEquals(1, footerClicks)
    }

    @Test
    @Config(sdk = [35])
    fun lazyColumnWithBottomNavOcclusion_clearsLastItemForClick() {
        var lastClicked by mutableIntStateOf(0)

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 420.dp))
            ) {
                val listState = rememberLazyListState()
                val navHeight = 76.dp
                CompositionLocalProvider(LocalFLBottomBarHeight provides navHeight) {
                    val bottomBarHeight = LocalFLBottomBarHeight.current
                    Box(modifier = Modifier.fillMaxSize().background(FoldLedgerColors.CanvasBg)) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .flScrollEdgeEffect(
                                    listState = listState,
                                    sides = FLScrollEdgeSides.Vertical,
                                    fadeDistance = FLScrollEdgeTokens.Default.bottomNavFadeDistance,
                                    bottomOccludedPadding = bottomBarHeight
                                )
                                .testTag("lazy_occluded"),
                            contentPadding = PaddingValues(bottom = 12.dp + bottomBarHeight),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(24, key = { it }) { idx ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .clickable { if (idx == 23) lastClicked++ }
                                        .testTag("lazy_item_$idx")
                                ) {
                                    Text("Item $idx")
                                }
                            }
                        }
                        FLBottomNavEdgeBackdrop(
                            totalHeight = bottomBarHeight + FLScrollEdgeTokens.Default.bottomNavExtraClearance,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(navHeight)
                                .testTag("floating_nav")
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("floating_nav").assertIsDisplayed()
        composeRule.onNodeWithTag("lazy_occluded").performScrollToIndex(23)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lazy_item_23").assertIsDisplayed().performClick()
        assertEquals(1, lastClicked)
    }

    @Test
    @Config(sdk = [35])
    fun lazyGridAndHorizontalScrollers_renderWithoutErrors() {
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 360.dp))
            ) {
                val chipScroll = rememberScrollState()
                val lazyRowState = rememberLazyListState()
                val gridState = rememberLazyGridState()
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .flHorizontalScrollEdgeEffect(chipScroll)
                            .horizontalScroll(chipScroll)
                    ) {
                        repeat(12) { idx ->
                            Box(modifier = Modifier.width(80.dp).height(32.dp)) {
                                Text("Chip $idx")
                            }
                        }
                    }
                    LazyRow(
                        state = lazyRowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .flHorizontalScrollEdgeEffect(lazyRowState)
                    ) {
                        items(14) { idx ->
                            Box(modifier = Modifier.size(width = 72.dp, height = 32.dp)) {
                                Text("RowChip $idx")
                            }
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .flScrollEdgeEffect(gridState)
                            .testTag("grid_edge")
                    ) {
                        items(20) { idx ->
                            Box(modifier = Modifier.height(64.dp)) {
                                Text("Cell $idx")
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("grid_edge").performScrollToIndex(18)
        composeRule.waitForIdle()
    }

    @Test
    @Config(sdk = [35])
    fun fallbackAlphaFade_rendersCleanlyWithoutBlurApi() {
        assertFalse(shouldUseLocalScrollBlur(enableBlur = true, blurPx = 12f, hasRenderNodes = true, sdkInt = 29, isHardwareAccelerated = true))
        assertFalse(shouldUseLocalScrollBlur(enableBlur = true, blurPx = 12f, hasRenderNodes = true, sdkInt = 35, isHardwareAccelerated = false))
        assertFalse(shouldUseLocalScrollBlur(enableBlur = false, blurPx = 12f, hasRenderNodes = true, sdkInt = 35, isHardwareAccelerated = true))
        assertTrue(shouldUseLocalScrollBlur(enableBlur = true, blurPx = 12f, hasRenderNodes = true, sdkInt = 31, isHardwareAccelerated = true))

        lateinit var scrollState: ScrollState

        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 280.dp))
            ) {
                scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(FoldLedgerColors.CanvasBg)
                        .flScrollEdgeEffect(
                            scrollState = scrollState,
                            sides = FLScrollEdgeSides.Vertical,
                            enableBlur = false
                        )
                        .verticalScroll(scrollState)
                ) {
                    repeat(15) { idx ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("api29_item_$idx")
                        ) {
                            Text("Legacy $idx")
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        runBlocking { scrollState.scrollTo(120) }
        composeRule.waitForIdle()
        assertTrue(scrollState.value > 0)
    }

    @Test
    @Config(sdk = [35])
    fun bottomIntrusionAndNoneSidesContract_workAsExpected() {
        val navIntrusion = FLScrollEdgeTokens.Default.bottomNavIntrusion
        val edgeIntrusion = FLScrollEdgeTokens.Default.edgeViewportIntrusion
        assertEquals(84.dp - navIntrusion, flEffectiveBottomEdgeOcclusion(bottomOverlay = 84.dp, hasFloatingBottomChrome = true))
        assertEquals(0.dp, flEffectiveBottomEdgeOcclusion(bottomOverlay = 12.dp, hasFloatingBottomChrome = true))
        assertEquals(24.dp - edgeIntrusion, flEffectiveBottomEdgeOcclusion(bottomOverlay = 24.dp, hasFloatingBottomChrome = false))
        assertEquals(0.dp, flEffectiveBottomEdgeOcclusion(bottomOverlay = 8.dp, hasFloatingBottomChrome = false))
        assertFalse(FLScrollEdgeSides.None.any)
        assertTrue(FLScrollEdgeSides.BottomOnly.bottom)
        assertFalse(FLScrollEdgeSides.BottomOnly.top)

        lateinit var listState: LazyListState
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 320.dp))
            ) {
                listState = rememberLazyListState()
                CompositionLocalProvider(LocalFLHasBottomNavChrome provides true) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(listState = listState, sides = FLScrollEdgeSides.None)
                            .testTag("none_sides_list")
                    ) {
                        items(16, key = { it }) { idx ->
                            Box(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                                Text("Card $idx")
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("none_sides_list").performScrollToIndex(15)
        composeRule.waitForIdle()
        assertTrue(listState.canScrollBackward)
    }

    @Test
    @Config(sdk = [35])
    fun topIntrusionAndTopChromeBackdrop_renderAndClampSafely() {
        assertEquals(48.dp, flEffectiveTopEdgeOcclusion(64.dp))
        assertEquals(0.dp, flEffectiveTopEdgeOcclusion(8.dp))
        assertEquals(0.dp, flEffectiveTopEdgeOcclusion(0.dp))

        lateinit var listState: LazyListState
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 360.dp))
            ) {
                listState = rememberLazyListState()
                val topHeight = 56.dp
                Box(modifier = Modifier.fillMaxSize().background(FoldLedgerColors.CanvasBg)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .flScrollEdgeEffect(
                                listState = listState,
                                sides = FLScrollEdgeSides.Vertical,
                                fadeDistance = FLScrollEdgeTokens.Default.topChromeFadeDistance,
                                topOccludedPadding = flEffectiveTopEdgeOcclusion(topHeight)
                            )
                            .testTag("top_occluded_list"),
                        contentPadding = PaddingValues(top = topHeight, bottom = 12.dp)
                    ) {
                        items(18, key = { it }) { idx ->
                            Box(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                Text("TopCard $idx")
                            }
                        }
                    }
                    FLTopChromeEdgeBackdrop(
                        totalHeight = topHeight,
                        modifier = Modifier.align(Alignment.TopCenter).testTag("top_backdrop")
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_backdrop").assertIsDisplayed()
        composeRule.onNodeWithTag("top_occluded_list").performScrollToIndex(8)
        composeRule.waitForIdle()
        assertTrue(listState.canScrollBackward)
    }
}
