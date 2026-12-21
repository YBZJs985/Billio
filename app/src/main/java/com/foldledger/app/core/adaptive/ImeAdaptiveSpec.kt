package com.foldledger.app.core.adaptive

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 明确区分系统输入法与自定义数字键盘的交互状态，驱动布局平滑重组。
 */
enum class InputSessionMode {
    BROWSING,
    QUICK_ENTRY_KEYPAD,
    NOTE_IME_INPUT,
    GENERAL_TEXT_INPUT,
    AUTO_ACCOUNTING_TEXT_INPUT
}

/**
 * 系统输入法（IME）实时感知与可用空间推导契约。
 * - 不硬编码输入法高度或比例；始终基于实时 WindowInsets.ime 与窗口净高度动态计算。
 * - 保留 baseLayoutSpec，防止大屏/内屏横屏在软键盘弹出后被错误降级为普通直板手机布局。
 */
@Immutable
data class ImeAdaptiveSpec(
    val baseLayoutSpec: AdaptiveLayoutSpec,
    val inputMode: InputSessionMode,
    val imeBottomDp: Int,
    val availableHeightDp: Int,
    val isImeVisible: Boolean,
    val isTightVerticalSpace: Boolean,
    val isUltraTightVerticalSpace: Boolean,
    val shouldHideCustomKeypad: Boolean,
    val shouldCollapseCategoryPicker: Boolean,
    val shouldTemporarilyHideChrome: Boolean,
    val shouldUseHorizontalImeSplit: Boolean,
    val maxNoteChipRows: Int
)

val LocalImeAdaptiveSpec = staticCompositionLocalOf<ImeAdaptiveSpec?> { null }

/**
 * 纯函数推导当前输入状态与 IME 占用下的布局重构决策。
 */
fun calculateImeAdaptiveSpec(
    baseLayoutSpec: AdaptiveLayoutSpec,
    inputMode: InputSessionMode,
    imeBottomDp: Int
): ImeAdaptiveSpec {
    val safeImeDp = imeBottomDp.coerceAtLeast(0)
    val availableHeightDp = (baseLayoutSpec.windowHeightDp - safeImeDp).coerceAtLeast(1)
    val isImeVisible = safeImeDp > 48
    val isTightVerticalSpace = isImeVisible && availableHeightDp < 360
    val isUltraTightVerticalSpace = isImeVisible && availableHeightDp < 260

    val isTextInputMode = inputMode == InputSessionMode.NOTE_IME_INPUT ||
        inputMode == InputSessionMode.GENERAL_TEXT_INPUT ||
        inputMode == InputSessionMode.AUTO_ACCOUNTING_TEXT_INPUT

    val shouldHideCustomKeypad = inputMode == InputSessionMode.NOTE_IME_INPUT && isImeVisible
    val shouldCollapseCategoryPicker = inputMode == InputSessionMode.NOTE_IME_INPUT && isImeVisible

    val shouldUseHorizontalImeSplit = (inputMode == InputSessionMode.NOTE_IME_INPUT || isImeVisible) &&
        isTextInputMode &&
        baseLayoutSpec.windowWidthDp >= 720

    val shouldTemporarilyHideChrome = isImeVisible && isTextInputMode && (
        isTightVerticalSpace ||
            baseLayoutSpec.isDualPane ||
            baseLayoutSpec.layoutMode == AppLayoutMode.COMPACT_PORTRAIT ||
            baseLayoutSpec.layoutMode == AppLayoutMode.COMPACT_LANDSCAPE
        )

    val maxNoteChipRows = when {
        !isImeVisible -> 2
        shouldUseHorizontalImeSplit && availableHeightDp >= 240 -> 3
        isUltraTightVerticalSpace -> 1
        else -> 2
    }

    return ImeAdaptiveSpec(
        baseLayoutSpec = baseLayoutSpec,
        inputMode = inputMode,
        imeBottomDp = safeImeDp,
        availableHeightDp = availableHeightDp,
        isImeVisible = isImeVisible,
        isTightVerticalSpace = isTightVerticalSpace,
        isUltraTightVerticalSpace = isUltraTightVerticalSpace,
        shouldHideCustomKeypad = shouldHideCustomKeypad,
        shouldCollapseCategoryPicker = shouldCollapseCategoryPicker,
        shouldTemporarilyHideChrome = shouldTemporarilyHideChrome,
        shouldUseHorizontalImeSplit = shouldUseHorizontalImeSplit,
        maxNoteChipRows = maxNoteChipRows
    )
}

/**
 * 读取实时系统输入法底部占用高度（dp），不消费 WindowInsets，避免与外层 imePadding 重复叠加。
 */
@Composable
fun rememberImeBottomDp(): Int {
    val density = LocalDensity.current
    val bottomPx = WindowInsets.ime.getBottom(density)
    return with(density) { bottomPx.toDp().value.roundToInt() }.coerceAtLeast(0)
}
