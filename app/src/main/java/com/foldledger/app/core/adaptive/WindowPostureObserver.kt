package com.foldledger.app.core.adaptive

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/**
 * 观察折叠屏铰链与半折姿态，转换为跨层可用的 FoldingPosture。
 */
object WindowPostureObserver {

    fun observePosture(activity: Activity, density: Float): Flow<FoldingPosture> {
        return WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .map { layoutInfo -> mapWindowLayoutInfo(layoutInfo, density) }
            .catch { emit(FoldingPosture.Flat) }
    }

    fun mapWindowLayoutInfo(layoutInfo: WindowLayoutInfo, density: Float): FoldingPosture {
        val foldingFeature = layoutInfo.displayFeatures
            .filterIsInstance<FoldingFeature>()
            .firstOrNull()
            ?: return FoldingPosture.Flat

        if (foldingFeature.state != FoldingFeature.State.HALF_OPENED && !foldingFeature.isSeparating) {
            return FoldingPosture.Flat
        }

        val safeDensity = density.coerceAtLeast(1f)
        val bounds = foldingFeature.bounds
        return when (foldingFeature.orientation) {
            FoldingFeature.Orientation.VERTICAL -> {
                val widthDp = (bounds.width() / safeDensity).roundToInt()
                FoldingPosture.BookHalfOpened(
                    hingeWidthDp = widthDp,
                    leftDp = (bounds.left / safeDensity).roundToInt(),
                    isSeparating = foldingFeature.isSeparating
                )
            }
            FoldingFeature.Orientation.HORIZONTAL -> {
                val heightDp = (bounds.height() / safeDensity).roundToInt()
                FoldingPosture.TabletopHalfOpened(
                    hingeHeightDp = heightDp,
                    isSeparating = foldingFeature.isSeparating
                )
            }
            else -> FoldingPosture.Flat
        }
    }
}

@Composable
fun rememberFoldingPosture(activity: Activity?): FoldingPosture {
    if (activity == null) return FoldingPosture.Flat
    val density = LocalDensity.current.density
    val postureFlow = remember(activity, density) {
        WindowPostureObserver.observePosture(activity, density)
    }
    val posture by postureFlow.collectAsStateWithLifecycle(initialValue = FoldingPosture.Flat)
    return posture
}
