package com.foldledger.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow

@Composable
fun EdgeAwareVerticalScrollCard(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    bottomOuterMargin: Dp = 12.dp,
    innerHorizontalPadding: Dp = 16.dp,
    innerTopPadding: Dp = 16.dp,
    innerBottomPadding: Dp = 16.dp,
    bottomSafeAreaPadding: Dp = 0.dp,
    enableScrollEdge: Boolean = false,
    edgeSides: FLScrollEdgeSides = if (enableScrollEdge) FLScrollEdgeSides.BottomOnly else FLScrollEdgeSides.None,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomOuterMargin)
            .foldLedgerViewportSurface()
            .flScrollEdgeEffect(
                scrollState = scrollState,
                sides = edgeSides,
                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
            )
            .verticalScroll(scrollState)
            .padding(
                start = innerHorizontalPadding,
                end = innerHorizontalPadding,
                top = innerTopPadding,
                bottom = innerBottomPadding + bottomSafeAreaPadding
            ),
        content = content
    )
}

@Composable
fun EdgeAwareLazyListCard(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    bottomOuterMargin: Dp = 12.dp,
    innerHorizontalPadding: Dp = 14.dp,
    innerTopPadding: Dp = 12.dp,
    innerBottomPadding: Dp = 12.dp,
    bottomSafeAreaPadding: Dp = 0.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(0.dp),
    listTestTag: String? = null,
    enableScrollEdge: Boolean = false,
    edgeSides: FLScrollEdgeSides = if (enableScrollEdge) FLScrollEdgeSides.BottomOnly else FLScrollEdgeSides.None,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(bottom = bottomOuterMargin)
            .foldLedgerViewportSurface()
            .flScrollEdgeEffect(
                listState = listState,
                sides = edgeSides,
                fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
            )
            .then(if (listTestTag != null) Modifier.testTag(listTestTag) else Modifier),
        verticalArrangement = verticalArrangement,
        contentPadding = PaddingValues(
            start = innerHorizontalPadding,
            end = innerHorizontalPadding,
            top = innerTopPadding,
            bottom = innerBottomPadding + bottomSafeAreaPadding
        ),
        content = content
    )
}
