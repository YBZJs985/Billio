package com.foldledger.app.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Immutable
internal data class FoldLedgerSurfaceStyle(
    val radius: Int = 20,
    val insetRadius: Int = 14,
    val padding: Int = 14,
    val gap: Int = 12,
    val elevation: Int = 2,
    val blur: Int = 8,
    val shadowAlpha: Float = .052f,
    val outlineAlpha: Float = .022f
)

@Immutable
internal data class FoldLedgerTypeStyle(
    val secondary: Color = FoldLedgerColors.InkSecondary,
    val focus: Color = FoldLedgerColors.WarmLineFocused,
    val bodySize: Int = 14,
    val bodyLineHeight: Int = 20,
    val amountSize: Int = 35,
    val fractionSize: Int = 18,
    val iconSize: Int = 32
)

@Immutable
internal data class FoldLedgerControlStyle(
    val radius: Int = 14,
    val minHeight: Int = 48,
    val focusWidth: Float = 1.25f,
    val filledField: Boolean = true,
    val menuRadius: Int = 18,
    val panelRadius: Int = 24,
    val panelShadow: Int = 16
)

@Immutable
internal data class FoldLedgerFeedbackStyle(
    val scale: Float = 1f,
    val alpha: Float = .105f,
    val pressMs: Int = 65,
    val releaseMs: Int = 115,
    val panelMs: Int = 135,
    val menuMs: Int = 105,
    val springRelease: Boolean = false,
    val damping: Float = .84f,
    val stiffness: Float = 560f,
    val timeMultiplier: Float = 1f
) {
    fun duration(ms: Int): Int = (ms * timeMultiplier).toInt()
}

/** Production defaults shared by the activity, Lab and isolated component previews. */
@Immutable
internal data class FoldLedgerAppearance(
    val surface: FoldLedgerSurfaceStyle? = FoldLedgerSurfaceStyle(),
    val type: FoldLedgerTypeStyle? = FoldLedgerTypeStyle(),
    val control: FoldLedgerControlStyle? = FoldLedgerControlStyle(),
    val feedback: FoldLedgerFeedbackStyle? = FoldLedgerFeedbackStyle()
)

internal val LocalFoldLedgerAppearance = compositionLocalOf { FoldLedgerAppearance() }

@Composable
internal fun FoldLedgerDesignTheme(
    darkTheme: Boolean = FoldLedgerColors.isDark,
    appearance: FoldLedgerAppearance = FoldLedgerAppearance(),
    content: @Composable () -> Unit
) {
    if (FoldLedgerColors.darkMode.value != darkTheme) {
        FoldLedgerColors.darkMode.value = darkTheme
    }
    val effectiveAppearance = remember(darkTheme, appearance) {
        val baseSurface = appearance.surface ?: FoldLedgerSurfaceStyle()
        val resolvedSurface = if (darkTheme) {
            baseSurface.copy(shadowAlpha = .24f, outlineAlpha = .10f)
        } else {
            baseSurface
        }
        val baseType = appearance.type ?: FoldLedgerTypeStyle()
        appearance.copy(
            surface = resolvedSurface,
            type = baseType.copy(
                secondary = FoldLedgerColors.InkSecondary,
                focus = FoldLedgerColors.WarmLineFocused
            )
        )
    }
    val control = effectiveAppearance.control ?: FoldLedgerControlStyle()
    val surface = effectiveAppearance.surface ?: FoldLedgerSurfaceStyle()
    val type = effectiveAppearance.type ?: FoldLedgerTypeStyle()
    val shapes = remember(control, surface) {
        Shapes(
            extraSmall = RoundedCornerShape(control.radius.dp), small = RoundedCornerShape(control.radius.dp),
            medium = RoundedCornerShape(surface.insetRadius.dp), large = RoundedCornerShape(surface.radius.dp),
            extraLarge = RoundedCornerShape(control.panelRadius.dp)
        )
    }
    val typography = remember(type) {
        val base = Typography()
        val body = base.bodyMedium.copy(fontSize = type.bodySize.sp, lineHeight = type.bodyLineHeight.sp,
            fontFeatureSettings = "tnum")
        base.copy(bodyLarge = body, bodyMedium = body,
            headlineLarge = base.headlineLarge.copy(fontSize = type.amountSize.sp, fontFeatureSettings = "tnum"))
    }
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = FoldLedgerColors.AccentYellow,
            onPrimary = FoldLedgerColors.OnAccentYellow,
            primaryContainer = FoldLedgerColors.AccentYellowSoft,
            onPrimaryContainer = FoldLedgerColors.InkPrimary,
            secondary = FoldLedgerColors.InkPrimary,
            onSecondary = FoldLedgerColors.CanvasBg,
            background = FoldLedgerColors.CanvasBg,
            onBackground = FoldLedgerColors.InkPrimary,
            surface = FoldLedgerColors.SheetSurface,
            onSurface = FoldLedgerColors.InkPrimary,
            surfaceVariant = FoldLedgerColors.SoftRecessedBg,
            onSurfaceVariant = FoldLedgerColors.InkSecondary,
            outline = FoldLedgerColors.InputBorder,
            outlineVariant = FoldLedgerColors.SubtleDivider,
            secondaryContainer = FoldLedgerColors.SoftRecessedBg,
            onSecondaryContainer = FoldLedgerColors.InkPrimary,
            tertiary = FoldLedgerColors.InkSecondary,
            onTertiary = FoldLedgerColors.CanvasBg,
            tertiaryContainer = FoldLedgerColors.SelectedRowBg,
            onTertiaryContainer = FoldLedgerColors.InkPrimary,
            inversePrimary = FoldLedgerColors.AccentYellow,
            inverseSurface = FoldLedgerColors.InkPrimary,
            inverseOnSurface = FoldLedgerColors.CanvasBg,
            surfaceTint = FoldLedgerColors.SheetSurface,
            surfaceBright = FoldLedgerColors.SoftRecessedBg,
            surfaceDim = FoldLedgerColors.CanvasBg,
            surfaceContainerLowest = FoldLedgerColors.CanvasBg,
            surfaceContainerLow = FoldLedgerColors.SheetSurface,
            surfaceContainer = FoldLedgerColors.SoftRecessedBg,
            surfaceContainerHigh = FoldLedgerColors.SelectedRowBg,
            surfaceContainerHighest = FoldLedgerColors.ImeKeyBg,
            onError = Color.White,
            errorContainer = Color(0xFF3A1D1B),
            onErrorContainer = Color(0xFFFCA5A5),
            scrim = Color.Black,
            error = FoldLedgerColors.DangerRed
        )
    } else {
        lightColorScheme(
            primary = FoldLedgerColors.AccentYellow,
            onPrimary = FoldLedgerColors.OnAccentYellow,
            primaryContainer = FoldLedgerColors.AccentYellowSoft,
            onPrimaryContainer = FoldLedgerColors.InkPrimary,
            secondary = FoldLedgerColors.InkPrimary,
            onSecondary = Color.White,
            background = FoldLedgerColors.CanvasBg,
            onBackground = FoldLedgerColors.InkPrimary,
            surface = FoldLedgerColors.SheetSurface,
            onSurface = FoldLedgerColors.InkPrimary,
            surfaceVariant = FoldLedgerColors.SoftRecessedBg,
            onSurfaceVariant = appearance.type?.secondary ?: FoldLedgerColors.InkSecondary,
            outline = appearance.type?.focus ?: Color(0xFF626973),
            outlineVariant = FoldLedgerColors.SubtleDivider,
            secondaryContainer = FoldLedgerColors.SoftRecessedBg,
            onSecondaryContainer = FoldLedgerColors.InkPrimary,
            tertiary = FoldLedgerColors.InkSecondary,
            onTertiary = FoldLedgerColors.SheetSurface,
            tertiaryContainer = FoldLedgerColors.SelectedRowBg,
            onTertiaryContainer = FoldLedgerColors.InkPrimary,
            inversePrimary = FoldLedgerColors.AccentYellow,
            inverseSurface = FoldLedgerColors.InkPrimary,
            inverseOnSurface = FoldLedgerColors.SheetSurface,
            surfaceTint = FoldLedgerColors.SheetSurface,
            surfaceBright = FoldLedgerColors.SheetSurface,
            surfaceDim = FoldLedgerColors.CanvasBg,
            surfaceContainerLowest = FoldLedgerColors.SheetSurface,
            surfaceContainerLow = FoldLedgerColors.SheetSurface,
            surfaceContainer = FoldLedgerColors.SoftRecessedBg,
            surfaceContainerHigh = FoldLedgerColors.SelectedRowBg,
            surfaceContainerHighest = FoldLedgerColors.ImeTrayBg,
            onError = FoldLedgerColors.SheetSurface,
            errorContainer = Color(0xFFFFE6E2),
            onErrorContainer = Color(0xFF73180F),
            scrim = Color.Black,
            error = FoldLedgerColors.DangerRed
        )
    }
    CompositionLocalProvider(
        LocalFoldLedgerAppearance provides effectiveAppearance,
        LocalTextSelectionColors provides TextSelectionColors(type.focus, FoldLedgerColors.AccentYellowSoft)
    ) {
        MaterialTheme(
            shapes = shapes,
            typography = typography,
            colorScheme = colorScheme,
            content = content
        )
    }
}

@Composable
internal fun FoldLedgerLightDesignTheme(
    appearance: FoldLedgerAppearance = FoldLedgerAppearance(),
    content: @Composable () -> Unit
) {
    FoldLedgerDesignTheme(darkTheme = FoldLedgerColors.isDark, appearance = appearance, content = content)
}
