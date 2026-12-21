package com.foldledger.app.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.LocalAdaptiveLayoutSpec

private val M0NeutralDarkColors = darkColorScheme(
    primary = Color(0xFF9AC5D6),
    onPrimary = Color(0xFF0A2530),
    primaryContainer = Color(0xFF223C47),
    onPrimaryContainer = Color(0xFFD6E4EA),
    secondary = Color(0xFFB5C5CC),
    background = Color(0xFF121517),
    onBackground = Color(0xFFE2E6E8),
    surface = Color(0xFF1B1F22),
    onSurface = Color(0xFFE2E6E8),
    surfaceVariant = Color(0xFF282E32),
    onSurfaceVariant = Color(0xFFB8C1C5),
    outline = Color(0xFF424A4F)
)

/**
 * M0 中性占位主题，仅用于验证响应式骨架与无障碍对比度；正式轻拟态主题于 M1 实现。
 */
@Composable
fun FoldLedgerTheme(
    adaptiveSpec: AdaptiveLayoutSpec,
    darkTheme: Boolean = isSystemInDarkTheme(),
    tokens: FoldLedgerTokens = FoldLedgerTokens(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalFoldLedgerTokens provides tokens,
        LocalAdaptiveLayoutSpec provides adaptiveSpec
    ) {
        if (darkTheme) MaterialTheme(colorScheme = M0NeutralDarkColors, content = content)
        else FoldLedgerLightDesignTheme(content = content)
    }
}
