package com.foldledger.app.core.designsystem
import com.foldledger.app.core.data.FusionAccent

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * M0 基础设计系统 Token 契约。
 * 正式色彩体系、轻拟态高光/阴影参数、圆角曲线与字体排印将在 M1 阶段完善。
 */
@Immutable
data class FoldLedgerSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val minTouchTarget: Dp = 48.dp
)

@Immutable
data class FoldLedgerRadius(
    val sm: Dp = 10.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val pill: Dp = 999.dp
)

@Immutable
data class FoldLedgerElevation(
    val level0: Dp = 0.dp,
    val level1: Dp = 2.dp,
    val level2: Dp = 6.dp
)

@Immutable
data class FoldLedgerTokens(
    val spacing: FoldLedgerSpacing = FoldLedgerSpacing(),
    val radius: FoldLedgerRadius = FoldLedgerRadius(),
    val elevation: FoldLedgerElevation = FoldLedgerElevation()
)

val LocalFoldLedgerTokens = staticCompositionLocalOf { FoldLedgerTokens() }

@Immutable
internal data class FoldLedgerActionColors(val fill: Color, val pressed: Color, val disabled: Color)

internal object FoldLedgerActionTokens {
    // Shared with non-composable draw modifiers. Read at use time, never cache an action palette.
    val accent = androidx.compose.runtime.mutableStateOf(FusionAccent.CLASSIC_GOLD)
    private val goldLight = FoldLedgerActionColors(Color(0xFFFFD21E), Color(0xFFF3C30A), Color(0xFFFFF8DE))
    private val goldDark = FoldLedgerActionColors(Color(0xFFF5C820), Color(0xFFE0B412), Color(0xFF2E2716))
    private val coralLight = FoldLedgerActionColors(Color(0xFFFF916F), Color(0xFFFF7951), Color(0xFFFFEAE2))
    private val coralDark = FoldLedgerActionColors(Color(0xFFFF8C69), Color(0xFFE8734F), Color(0xFF33201B))
    private val mintLight = FoldLedgerActionColors(Color(0xFF62DFB8), Color(0xFF3BC298), Color(0xFFDDF8EF))
    private val mintDark = FoldLedgerActionColors(Color(0xFF4BD9AD), Color(0xFF32BC92), Color(0xFF152E27))
    fun colors(value: FusionAccent) = when (value) {
        FusionAccent.CLASSIC_GOLD -> if (FoldLedgerColors.isDark) goldDark else goldLight
        FusionAccent.CORAL_OBSIDIAN -> if (FoldLedgerColors.isDark) coralDark else coralLight
        FusionAccent.NORDIC_EMERALD -> if (FoldLedgerColors.isDark) mintDark else mintLight
    }
    private fun paperFor(value: FusionAccent) = when (value) {
        FusionAccent.CLASSIC_GOLD -> Color(0xFFF5F4F0)
        FusionAccent.CORAL_OBSIDIAN -> Color(0xFFF6F3F0)
        FusionAccent.NORDIC_EMERALD -> Color(0xFFF1F5F2)
    }
    private data class PaletteFrame(val action: FoldLedgerActionColors, val paper: Color)
    private val blend = androidx.compose.runtime.mutableStateOf<PaletteFrame?>(null)
    val Primary get() = blend.value?.action ?: colors(accent.value)
    val paper get() = blend.value?.paper ?: paperFor(accent.value)

    suspend fun changeAccent(next: FusionAccent, instant: Boolean, motion: androidx.compose.animation.core.AnimationSpec<Float>) {
        val from = PaletteFrame(Primary, paper)
        val to = PaletteFrame(colors(next), paperFor(next))
        val animate = !instant && from != to
        // Preserve the displayed frame until the next animation starts, including rapid retargets.
        blend.value = if (animate) from else null
        accent.value = next
        if (!animate) return
        androidx.compose.animation.core.animate(0f, 1f, animationSpec = motion) { t, _ ->
            fun mix(a: Color, b: Color) = androidx.compose.ui.graphics.lerp(a, b, t)
            blend.value = PaletteFrame(
                FoldLedgerActionColors(
                    mix(from.action.fill, to.action.fill),
                    mix(from.action.pressed, to.action.pressed),
                    mix(from.action.disabled, to.action.disabled)
                ),
                mix(from.paper, to.paper)
            )
        }
        blend.value = null
    }
    val OnPrimary = Color(0xFF15171C)
    private val dangerLight = FoldLedgerActionColors(Color(0xFFC24B40), Color(0xFFA73A30), Color(0xFFF3D4D0))
    private val dangerDark = FoldLedgerActionColors(Color(0xFFEF645A), Color(0xFFD94D43), Color(0xFF3A1E1C))
    val Danger get() = if (FoldLedgerColors.isDark) dangerDark else dangerLight
    private val keypadLight = FoldLedgerActionColors(Color(0xFFF7F8FA), Color(0xFFE7E9EE), Color(0xFFF7F8FA))
    private val keypadDark = FoldLedgerActionColors(Color(0xFF232833), Color(0xFF303746), Color(0xFF232833))
    val Keypad get() = if (FoldLedgerColors.isDark) keypadDark else keypadLight
    private val keypadOpLight = FoldLedgerActionColors(Color(0xFFF2F3F6), Color(0xFFE3E6EC), Color(0xFFF2F3F6))
    private val keypadOpDark = FoldLedgerActionColors(Color(0xFF1E222C), Color(0xFF2B313F), Color(0xFF1E222C))
    val KeypadOperator get() = if (FoldLedgerColors.isDark) keypadOpDark else keypadOpLight
    val Radius = 14.dp
    const val PressHoldMs = 36L
    const val ReleaseMs = 115
}

// Workspace geometry shared by ledger, statistics, management and their subpages.
object FoldLedgerWorkspaceTokens {
    private val surface = FoldLedgerSurfaceStyle()
    val PageInset = 16.dp
    val SectionInset = 4.dp
    val VerticalInset = 12.dp
    val CardGap = surface.gap.dp
    val CardPadding = surface.padding.dp
    val CardRadius = surface.radius.dp
    val InsetRadius = surface.insetRadius.dp
    val SettingsRadius = 20.dp
    val SettingsShape = RoundedCornerShape(SettingsRadius)
    val ChoiceRadius = 14.dp
    val ChoiceShape = RoundedCornerShape(ChoiceRadius)
    val ActionRadius = 16.dp
    val ActionShape = RoundedCornerShape(ActionRadius)
    val FloatingRadius = 28.dp
    val FloatingShape = RoundedCornerShape(FloatingRadius)
    val Hairline = .5.dp
    val ControlRadius = 12.dp
    val PillRadius = 999.dp
    val RowIcon = 32.dp
    val RowInset = SectionInset
    val RowMin = 50.dp
    val RowGroupRadius = 16.dp
    val HeroRadius = 16.dp
    val DockGlyph = 18.dp
    val NavContainerRadius = 26.dp
    val CardShape = RoundedCornerShape(CardRadius)
    val InsetShape = RoundedCornerShape(InsetRadius)
    val ControlShape = RoundedCornerShape(ControlRadius)
    val PillShape = RoundedCornerShape(PillRadius)
    val NavContainerShape = RoundedCornerShape(NavContainerRadius)
    private val BadgeRadius = 11.dp
    val BadgeShape = RoundedCornerShape(BadgeRadius)
    private val TileRadius = 15.dp
    val TileShape = RoundedCornerShape(TileRadius)
    val BorderHairline = 1.dp
    val DividerThickness = 0.8.dp
    val ModalSectionGap = 12.dp
    val FieldInnerGap = 8.dp
    val ClearIconVisualSize = 20.dp
    val IconActionVisualSize = 36.dp
    val CompactIconActionVisualSize = 32.dp
    val BarCornerRadius = 6.dp
    val ChartHeight = 132.dp
    val MiniChartHeight = 84.dp
    val CompactActionHeight = 34.dp
    val SheetTopRadius = 26.dp
    val SheetTopShape = RoundedCornerShape(topStart = SheetTopRadius, topEnd = SheetTopRadius)
    val CardElevation = surface.elevation.dp
    val CardShadowBlur = surface.blur.dp
    val ToolbarGap = 6.dp
    val ToolbarHeight = 38.dp

    // V49 全局组件统一几何 Token（杜绝业务页字面量 RoundedCornerShape / BorderStroke）
    private val ChipRadius = 10.dp
    val ChipShape = RoundedCornerShape(ChipRadius)
    private val CategoryCellRadius = 13.dp
    val CategoryCellShape = RoundedCornerShape(CategoryCellRadius)
    private val DialogCardRadius = 24.dp
    val DialogCardShape = RoundedCornerShape(DialogCardRadius)
    private val WheelBandRadius = 12.dp
    val WheelBandShape = RoundedCornerShape(WheelBandRadius)
    private val SearchBarRadius = 11.dp
    val SearchBarShape = RoundedCornerShape(SearchBarRadius)
    val HandleWidth = 32.dp
    val HandleHeight = 3.5.dp
    val RadioSize = 18.dp
    val RadioBorderWidth = 1.5.dp
    val FocusBorderWidth = 1.25.dp
    val WheelItemHeight = 44.dp
    val WheelVisibleItems = 5
    val StickyFadeHeight = 14.dp
    val FormRowMinHeight = 50.dp

    // V49 同心嵌套容器几何 Token（严格左、右、下等距 + 光学同心圆角 Outer = Inner + Inset）
    val NestedContainerInset = 10.dp
    val NestedInnerRadius = 14.dp
    val NestedOuterRadius = 24.dp
    val NestedInnerShape = RoundedCornerShape(NestedInnerRadius)
    val NestedOuterShape = RoundedCornerShape(NestedOuterRadius)
    val SubPaneInset = 12.dp
    val SubPaneInnerRadius = 14.dp
    val SubPaneOuterRadius = 26.dp
    val SubPaneInnerShape = RoundedCornerShape(SubPaneInnerRadius)
    val SubPaneOuterShape = RoundedCornerShape(SubPaneOuterRadius)

    // V50 快记二级层级轻容器、选中描边与紧凑备注胶囊几何 Token
    val SelectedBorderWidth = 1.25.dp
    val SelectionInset = 3.dp
    val SelectionCompactInset = 2.dp
    private val CategoryLensInnerRadius = 11.dp
    val CategoryLensInnerShape = RoundedCornerShape(CategoryLensInnerRadius)
    private val RunwaySwitchInnerRadius = 10.dp
    val RunwaySwitchInnerShape = RoundedCornerShape(RunwaySwitchInnerRadius)
    private val SubStripRadius = 14.dp
    val SubStripShape = RoundedCornerShape(SubStripRadius)
    val NoteChipMinHeight = 28.dp
}

/**
 * 全局沉浸式滚动边缘（渐进式模糊消隐 + 背景融合）设计 Token。
 * 统一维护渐隐距离、模糊半径、融合色与动态激活条件。
 */
@Immutable
data class FLScrollEdgeSpec(
    val fadeDistance: Dp = 18.dp,
    val bottomNavFadeDistance: Dp = 24.dp,
    val bottomNavIntrusion: Dp = 52.dp,
    val topChromeFadeDistance: Dp = 20.dp,
    val topChromeIntrusion: Dp = 16.dp,
    val edgeViewportIntrusion: Dp = 12.dp,
    val modalFadeDistance: Dp = 16.dp,
    val horizontalFadeDistance: Dp = 14.dp,
    val blurRadius: Dp = 4.dp,
    val modalBlurRadius: Dp = 3.dp,
    val bottomNavExtraClearance: Dp = 0.dp,
    val canvasBlendColor: Color = FoldLedgerColors.CanvasBg,
    val surfaceBlendColor: Color = FoldLedgerColors.SheetSurface,
    val insetBlendColor: Color = FoldLedgerColors.SoftRecessedBg
)

object FLScrollEdgeTokens {
    val Default: FLScrollEdgeSpec
        get() = FLScrollEdgeSpec(
            canvasBlendColor = FoldLedgerColors.CanvasBg,
            surfaceBlendColor = FoldLedgerColors.SheetSurface,
            insetBlendColor = FoldLedgerColors.SoftRecessedBg
        )
}

internal object BillioFeatureTokens {
    val Runway get() = if (FoldLedgerColors.isDark) Color(0xFF3D2A20) else Color(0xFFFFDDC8)
    val Subscription get() = FLRadarVisual.Indigo
    val Income get() = if (FoldLedgerColors.isDark) Color(0xFF34D399) else Color(0xFF087F5B)
    val Historical get() = if (FoldLedgerColors.isDark) Color(0xFF818CF8) else Color(0xFF5046D5)
    val Track get() = if (FoldLedgerColors.isDark) Color(0xFF2B303C) else Color(0xFFE5E7EB)
    val TrackFill get() = if (FoldLedgerColors.isDark) Color(0xFFE87C56) else Color(0xFFB55334)
    val CardHeight = 72.dp
    val CardGap = 10.dp
    val CardOverflow = 48.dp
    val EdgeFade = 9.dp
    val TimelineDot = 5.dp
    fun glyphShape(size: Dp): RoundedCornerShape {
        val radius = size / 3
        return RoundedCornerShape(radius)
    }
}

// M6.3 Refined. These roles are used only by forecast surfaces and its feature card.
internal object BillioForecastTokens {
    val Ink get() = FoldLedgerColors.InkPrimary
    val Secondary get() = FoldLedgerColors.InkSecondary
    val Unit get() = FoldLedgerColors.InkMuted
    val Grid get() = FoldLedgerColors.ChartGridLine
    val MarkerSurface get() = FoldLedgerColors.SheetSurface
    private val BadgeRadius = 9.dp
    val BadgeShape = RoundedCornerShape(BadgeRadius)
    private val PressRadius = 10.dp
    val PressShape = RoundedCornerShape(PressRadius)
    private val DotRadius = 3.dp
    val DotShape = RoundedCornerShape(DotRadius)
    val ComparisonSurface get() = FoldLedgerColors.SoftRecessedBg
    val Lower get() = if (FoldLedgerColors.isDark) Color(0xFF6EE7B7) else Color(0xFF416259)
    val Actual get() = FoldLedgerColors.TrendInk
    val Forecast get() = if (FoldLedgerColors.isDark) Color(0xFFF5C820) else Color(0xFF9A6F00)
    val Band get() = Color(0xFFFFD21E).copy(alpha = if (FoldLedgerColors.isDark) .18f else .23f)
    val TrendBadge get() = if (FoldLedgerColors.isDark) Color(0xFF2F2815) else Color(0xFFFFF3C6)
    val Pace get() = if (FoldLedgerColors.isDark) Color(0xFF34D399) else Color(0xFF188567)
    val PaceBadge get() = if (FoldLedgerColors.isDark) Color(0xFF132D22) else Color(0xFFE2F5EE)
    val PaceTrack get() = if (FoldLedgerColors.isDark) Color(0xFF24332D) else Color(0xFFE8EEEB)
    val PaceHigh get() = if (FoldLedgerColors.isDark) Color(0xFFFBBF24) else Color(0xFFAF7816)
    val Remaining get() = if (FoldLedgerColors.isDark) Color(0xFFA78BFA) else Color(0xFF7059CA)
    val RemainingBadge get() = if (FoldLedgerColors.isDark) Color(0xFF251E3C) else Color(0xFFEDE9FA)
    val Fixed get() = if (FoldLedgerColors.isDark) Color(0xFFCBD5E1) else Color(0xFF42484A)
    val Subscription get() = if (FoldLedgerColors.isDark) Color(0xFF6EE7B7) else Color(0xFF548177)
    val Once get() = if (FoldLedgerColors.isDark) Color(0xFFFB926E) else Color(0xFFAD684D)

    val HeroCompact = 44.sp
    val HeroExpanded = 54.sp
    val TileCompact = 26.sp
    val TileExpanded = 29.sp
    val Title = 22.sp
    val Small = 11.sp
    val Axis = 11.sp
    val Surface get() = FoldLedgerSurfaceStyle(
        radius = 24,
        elevation = 2,
        blur = 10,
        shadowAlpha = if (FoldLedgerColors.isDark) .22f else .045f,
        outlineAlpha = if (FoldLedgerColors.isDark) .09f else 0f
    )
    val CardInset = 16.dp
    val CardGap = 9.dp
    val ChartCompact = 105.dp
    val ChartPortrait = 174.dp
    val ChartLandscape = 190.dp
    val LineWidth = 2.6.dp
    val MeterHeight = 5.dp
    val RingStroke = 4.dp
    val RingSize = 30.dp
}


internal object FLTimeVisual {
    val Content = Color.White
    val Blueprint = Color(0xFF192E52)
    val Clock get() = if (FoldLedgerColors.isDark) Color(0xFF60A5FA) else Color(0xFF2254D3)
    val Tick = Color(0xFF91B2FF)
    val Inactive get() = if (FoldLedgerColors.isDark) Color(0xFF8FA2C2) else Color(0xFF5C7193)
}

internal object FLRadarVisual {
    val Indigo get() = if (FoldLedgerColors.isDark) Color(0xFF818CF8) else Color(0xFF394C98)
    val Date get() = if (FoldLedgerColors.isDark) Color(0xFF253257) else Color(0xFFDDE7FF)
    val Marker get() = BillioFeatureTokens.Runway
    val Paper get() = FoldLedgerColors.SheetSurface
}

internal object ChatMetrics {
    val panelRadius = 28.dp
    val panel = RoundedCornerShape(panelRadius)
    val bubbleRadius = 20.dp
    val reply = RoundedCornerShape(bubbleRadius)
    private val tail = 6.dp
    val user = RoundedCornerShape(bubbleRadius, bubbleRadius, tail, bubbleRadius)
    private val insetRadius = 14.dp
    val bill = RoundedCornerShape(insetRadius)
    val fadeHeight = 22.dp
    val panelFade = 18.dp
    val sendInset = 6.dp
    fun inputHeight(split: Boolean) = if (split) 48.dp else 52.dp
    fun sendDiameter(split: Boolean) = inputHeight(split) - sendInset * 2
}

internal object AiPalette {
    val workspace get() = if (FoldLedgerColors.isDark) FoldLedgerColors.CanvasBg else Color(0xFFF5F6F7)
    val panelBorder get() = if (FoldLedgerColors.isDark) FoldLedgerColors.CardBorderLight else Color(0xFFEAECEF)
    val billBorder get() = if (FoldLedgerColors.isDark) FoldLedgerColors.InputBorderSubtle else Color(0xFFECEEF2)
    val secondary get() = if (FoldLedgerColors.isDark) FoldLedgerColors.InkSecondary else Color(0xFF525866)
    val thumb = Color.White
    val ball = Color(0xFF15171A)
    val canvas get() = FoldLedgerColors.CanvasBg
    val ink get() = if (FoldLedgerColors.isDark) FoldLedgerColors.InkPrimary else Color(0xFF15171A)
    val label get() = if (FoldLedgerColors.isDark) FoldLedgerColors.InkSecondary else Color(0xFF8A8F99)
    val line get() = if (FoldLedgerColors.isDark) FoldLedgerColors.SubtleDivider else Color(0xFFF0F1F3)
    val outline get() = if (FoldLedgerColors.isDark) FoldLedgerColors.InputBorder else Color(0xFFE5E7EB)
    val track get() = if (FoldLedgerColors.isDark) FoldLedgerColors.SegmentedTrackBg else Color(0xFFEEF0F3)
    val yellow = Color(0xFFFFD21E)
}

internal object UpgradeTokens {
    val paper=Color.White
    val ink=Color(0xFF15171A)
    val body=Color(0xFF3A3F47)
    val muted=Color(0xFF6B7280)
    val light=Color(0xFF8A8F99)
    val tint=Color(0xFFFFF6CC)
    val yellow=Color(0xFFFFD21E)
    val rule=Color(0xFFF0F1F3)
    val versionLine=Color(0xFFEBECEF)
    val shield=Color(0xFF9CA3AF)
    val track=Color(0xFFF1F2F4)
    val red=Color(0xFFD04545)
    val cardRadius=28.dp
    val card=RoundedCornerShape(cardRadius)
    val actionRadius=16.dp
    val button=RoundedCornerShape(actionRadius)
    const val duration=280
    val ease=androidx.compose.animation.core.EaseOutExpo
}

/** One accent for every reflection. Preserve neutral surfaces behind amounts and charts. */
internal object GlassPalette {
    private val dark get() = FoldLedgerColors.isDark
    val accent get() = FoldLedgerActionTokens.Primary.fill
    val light = Color.White
    val graphite = Color(0xFF08090B)
    private fun tint(base: Color, strength: Float) = accent.copy(alpha = strength).compositeOver(base)
    val frost get() = if (dark) tint(Color(0xFF292A2D), .09f) else tint(light, .20f)
    val pearl get() = if (dark) tint(Color(0xFF222327), .026f) else tint(light, .035f)
    val edge get() = tint(if (dark) Color(0xFFBDBDBD) else Color(0xFF888888), .26f)
    val reflection get() = if (dark) tint(Color(0xFF2D2E31), .065f) else tint(light, .16f)
    val smoke get() = tint(Color(0xFF15161A), .022f)
    // Keep broad surfaces nearly colourless. Only the active lens uses the full accent.
    val paper get() = FoldLedgerActionTokens.paper
    val mist get() = tint(if (dark) Color(0xFF292C31) else light, if (dark) .015f else .018f)
    val controlShadow get() = if (dark) Color.Black.copy(alpha = .30f) else Color(0xFF544735).copy(alpha = .155f)
    val penumbra get() = if (dark) Color.Black.copy(alpha = .10f) else Color(0xFF544735).copy(alpha = .046f)
    val highlight get() = light.copy(alpha = if (dark) .16f else .68f)
    val selectionFrame get() = if (dark) Color(0xFF4A5162) else light
    val selectionRimLight get() = if (dark) light.copy(alpha = .24f) else Color(0xFFE7E4DC)
    val selectionFill get() = if (dark) accent.copy(alpha = .26f).compositeOver(Color(0xFF1F222A)) else accent.copy(alpha = .88f)
    val panel get() = if (dark) Color(0xFF212226) else light
    val modalSurface get() = if (dark) Color(0xFF1A1D24) else Color(0xFFF6F6F3)
    val modalScrim get() = if (dark) Color(0x88000000) else Color(0x3D11141C)
    val modalAlertScrim get() = if (dark) Color(0x99000000) else Color(0x4C11141C)
    val chip get() = if (dark) Color(0xFF313135) else Color(0xFFF5F4F0)
    val hairline get() = if (dark) light.copy(alpha = .12f) else Color(0xFFE9E6DF)
    val switchTrack get() = if (dark) Color(0xFF5B5955) else Color(0xFFE4E1DA)
    val choice get() = tint(panel, if (dark) .24f else .68f)
    val navMist get() = accent.copy(alpha = if (dark) .29f else .64f)
    val selectionWash get() = accent.copy(alpha = if (dark) .18f else .16f)
    val warningWash get() = accent.copy(alpha = if (dark) .11f else .09f)
    val selectedMist get() = accent.copy(alpha = if (dark) .31f else .84f)
    val touch get() = accent.copy(alpha = if (dark) .32f else .38f)
    val haze get() = tint(Color(0xFF767676), .15f)
}

internal object SupportTokens {
    val wechat = Color(0xFF07C160)
    val alipay = Color(0xFF1677FF)
    const val reveal = 320
    const val fadeDelay = 40
    const val fade = 250
    const val exit = 120
}


internal object BloubAvatarTokens {
    val bodyLight = Color(0xFFFFD21E)
    val bodyDark = Color(0xFFF5C518)
    val eyesInk = Color(0xFF15171A)
    val stickerPaperLight = Color(0xFFFFFFFF)
    val stickerPaperDark = Color(0xFFEBECEF)
    val stickerRimLight = Color(0x1A15171A)
    val stickerRimDark = Color(0x38000000)
    val stickerFoldShadow = Color(0x2B15171A)
    val stickerHighlight = Color(0x52FFFFFF)
    val chatAvatarSize = 48.dp
    val welcomeAvatarSize = 104.dp
    val welcomeAvatarImeSize = 68.dp
    val welcomeAvatarSplitImeSize = 52.dp
    val actionIconSize = 26.dp
    fun body(isDark: Boolean): Color = if (isDark) bodyDark else bodyLight
    fun paper(isDark: Boolean): Color = if (isDark) stickerPaperDark else stickerPaperLight
    fun rim(isDark: Boolean): Color = if (isDark) stickerRimDark else stickerRimLight
}
