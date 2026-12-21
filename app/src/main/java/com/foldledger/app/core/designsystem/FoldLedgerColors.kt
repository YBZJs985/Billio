package com.foldledger.app.core.designsystem

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * Billio 全局语义色板（同时驱动精致浅色纸感与高层次曜石深色模式）。
 * 深色模式并非简单反色：通过三层暗面海拔、微亮细腻描边、柔化低饱和语义底与首页纯黑卡专属层次确保高对比与质感。
 */
object FoldLedgerColors {
    internal val usesGlass = when (com.foldledger.app.BuildConfig.BUILD_TYPE) {
        "release", "uxPreview", "performance" -> true
        else -> false
    }

    internal val friendInk = Color(0xff653004)
    internal val friendLight = Color.White.copy(alpha = .38f)
    internal val friendLayers = listOf(
        listOf(Color(0xfffff1ba), Color(0xffffbc12), Color(0xfffa9904)),
        listOf(Color.White, Color(0xffffe2a0), Color(0xffffb817)),
        listOf(Color(0xffffed50), Color(0xffffd301), Color(0xffffb900))
    )

    internal val darkMode = mutableStateOf(false)
    val isDark: Boolean get() = darkMode.value

    // 首页黑色卡片专属 Token：深色模式下依然保持纯邃黑耀石不反转，并用微亮描边与画布拉开边界
    val HeroCardBg get() = if (isDark) Color(0xFF090B0E) else Color(0xFF15171C)
    val HeroCardBorder get() = if (isDark) Color(0x2EFFFFFF) else Color.Transparent
    val HeroCardInk = Color(0xFFFFFFFF)
    val HeroCardSecondary = Color(0xC2FFFFFF)
    val HeroCardTrack = Color(0x38FFFFFF)

    // The page and its ordinary sections share one plane. Only overlays and active controls need a fill.
    val CanvasBg get() = when {
        isDark -> Color(0xFF12151A)
        usesGlass -> GlassPalette.paper
        else -> Color.White
    }
    val SheetSurface get() = if (isDark) Color(0xFF1A1D24) else CanvasBg
    val SoftRecessedBg get() = if (isDark) Color(0xFF232730) else Color(0xFFF2F3F6)
    val SegmentedTrackBg get() = if (isDark) Color(0xFF12151B) else Color(0xFFF2F3F6)
    val SegmentedThumbBg get() = if (isDark) Color(0xFF2D3340) else Color(0xFFFFFFFF)
    val StatsChartColors get() = listOf(
        if (isDark) Color(0xFFCBD5E1) else Color(0xFF334155),
        Color(0xFFF5C518),
        Color(0xFF5B8FF9),
        Color(0xFF5AD8A6),
        Color(0xFF94A3B8),
        Color(0xFF8C7AE6)
    )
    val PillSurface get() = if (isDark) Color(0xFF20242D) else Color(0xFFFFFFFF)
    val SelectedRowBg get() = if (isDark) Color(0xFF262B36) else Color(0xFFF5F6F9)
    val SubtleDivider get() = if (isDark) Color(0xFF2C3139) else Color(0xFFE8EAED)
    val InputBorder get() = if (isDark) Color(0xFF424959) else Color(0xFFD5DAE3)
    val InputBorderSubtle get() = if (isDark) Color(0xFF313745) else Color(0xFFE3E7EF)
    val ClearButtonBg get() = if (isDark) Color(0xFF2E3440) else Color(0xFFE5E8EE)
    val ToastSurface get() = if (isDark) Color(0xFF2B303C) else Color(0xFF1F242D)
    val ShadowInk get() = if (isDark) Color(0xFF000000) else Color(0xFF0E131D)
    val DangerSurfaceSoft get() = if (isDark) Color(0xFF331D1B) else Color(0xFFFFF0EE)
    val WarmAccentSoft get() = if (isDark) Color(0xFF2F2815) else Color(0xFFFFF4D8)
    val ConflictBorderAmber get() = if (isDark) Color(0xFFF0B429) else Color(0xFFE0A422)
    val IncomeGreenSoft get() = if (isDark) Color(0xFF132D22) else Color(0xFFE7F6EE)
    val TrendInk get() = when (FoldLedgerActionTokens.accent.value) {
        com.foldledger.app.core.data.FusionAccent.CLASSIC_GOLD -> if (isDark) Color(0xFFF5C820) else Color(0xFFD9A400)
        com.foldledger.app.core.data.FusionAccent.CORAL_OBSIDIAN -> if (isDark) Color(0xFFFF906E) else Color(0xFFBE492A)
        com.foldledger.app.core.data.FusionAccent.NORDIC_EMERALD -> if (isDark) Color(0xFF4CE0B5) else Color(0xFF03745B)
    }
    val ChartTailMuted get() = if (isDark) Color(0xFF8C94A4) else Color(0xFF777E8A)
    val ChartGridLine get() = if (isDark) Color(0xFF282D37) else Color(0xFFEAEDF3)
    val ChartZeroDot get() = if (isDark) Color(0xFF3D4452) else Color(0xFFD5DAE3)
    val ChartSelectionHalo get() = if (isDark) Color(0xFF252A35) else Color(0xFFF3F5F8)

    // 文字与核心语义
    val InkPrimary get() = if (isDark) Color(0xFFF2F4F8) else Color(0xFF15171C)
    val InkSecondary get() = if (isDark) Color(0xFFA6AEBC) else Color(0xFF525964)
    val InkMuted get() = if (isDark) Color(0xFF7C8494) else Color(0xFF686F7A)
    val IncomeGreen get() = if (isDark) Color(0xFF34D399) else Color(0xFF08794F)
    val DangerRed get() = FoldLedgerActionTokens.Danger.fill

    val AccentYellow get() = FoldLedgerActionTokens.Primary.fill
    val AccentYellowPressed get() = FoldLedgerActionTokens.Primary.pressed
    val AccentYellowSoft get() = FoldLedgerActionTokens.Primary.disabled
    val OnAccentYellow get() = FoldLedgerActionTokens.OnPrimary

    val DueLabelSurface get() = SheetSurface.copy(alpha = if (isDark) .84f else .72f)
    val ImeTrayBg get() = if (isDark) Color(0xFF14171D) else Color(0xFFE7E9EE)
    val ImeKeyBg get() = if (isDark) Color(0xFF242934) else Color(0xFFF9FAFC)

    val BreakdownColors get() = listOf(
        AccentYellow,
        if (isDark) Color(0xFFCBD5E1) else Color(0xFF232730),
        if (isDark) Color(0xFF60A5FA) else Color(0xFF4C8DF6),
        if (isDark) Color(0xFF34D399) else Color(0xFF18A972),
        if (isDark) Color(0xFFFB926E) else Color(0xFFE77E58)
    )

    // M6.1 生活成本消费结构与洞察语义色
    val CostFixedInk get() = InkPrimary
    val CostEssentialYellow get() = AccentYellow
    val CostDiscretionaryBlue get() = if (isDark) Color(0xFF60A5FA) else Color(0xFF4C8DF6)
    val CostDiscretionarySoft get() = if (isDark) Color(0xFF18263D) else Color(0xFFEEF4FF)
    val CostDiscretionaryText get() = if (isDark) Color(0xFF93C5FD) else Color(0xFF2457B2)
    val CostUnclassifiedGray get() = if (isDark) Color(0xFF6F7889) else Color(0xFFA0A8B8)
    val CostWarnAmber get() = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val CostPrelimBg get() = if (isDark) Color(0xFF2F2713) else Color(0xFFFFF5D6)
    val CostPrelimText get() = if (isDark) Color(0xFFFDE047) else Color(0xFF715A00)

    // V48 精致子界面语义柔色与品牌轻底色
    val TintGoldSoft get() = if (isDark) Color(0xFF2D2614) else Color(0xFFFFF5D4)
    val TintGoldInk get() = if (isDark) Color(0xFFFACC15) else Color(0xFF8A6200)
    val TintBlueSoft get() = if (isDark) Color(0xFF17253B) else Color(0xFFEDF4FF)
    val TintBlueInk get() = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val TintGreenSoft get() = if (isDark) Color(0xFF132C22) else Color(0xFFE7F7F0)
    val TintGreenInk get() = if (isDark) Color(0xFF34D399) else Color(0xFF0A7B4F)
    val TintCoralSoft get() = if (isDark) Color(0xFF331D18) else Color(0xFFFFEFEA)
    val TintCoralInk get() = if (isDark) Color(0xFFFB7185) else Color(0xFFCF4B2E)
    val TintVioletSoft get() = if (isDark) Color(0xFF241E3A) else Color(0xFFF2EEFF)
    val TintVioletInk get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF5B45C8)
    val TintSlateSoft get() = if (isDark) Color(0xFF252A34) else Color(0xFFF0F2F6)
    val TintSlateInk get() = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475060)
    val TintAmberSoft get() = if (isDark) Color(0xFF302412) else Color(0xFFFFF4DC)
    val TintAmberInk get() = if (isDark) Color(0xFFFBBF24) else Color(0xFF9A5B00)
    val TintAmberBorder get() = if (isDark) Color(0xFF5C4318) else Color(0xFFFFE3A3)

    val WeChatGreen get() = if (isDark) Color(0xFF22C55E) else Color(0xFF07C160)
    val WeChatGreenSoft get() = if (isDark) Color(0xFF122C1D) else Color(0xFFE6F9EE)
    val AlipayBlue get() = if (isDark) Color(0xFF3B82F6) else Color(0xFF1677FF)
    val AlipayBlueSoft get() = if (isDark) Color(0xFF15253D) else Color(0xFFE9F3FF)

    val CardBorderLight get() = if (isDark) Color(0xFF2D323E) else Color(0xFFECEFF4)
    val SubtleRowSurface get() = if (isDark) Color(0xFF21252E) else Color(0xFFF8F9FB)

    // V49 Billio 现代极简纸感 / 暗岩灰全局色板
    val WarmLine get() = if (isDark) Color(0xFF2C313C) else Color(0xFFEDEDE8)
    val WarmLineFocused get() = if (isDark) Color(0xFFD8DEE9) else Color(0xFF5A5D54)
    val WarmSoftSurface get() = if (isDark) Color(0xFF222630) else Color(0xFFF6F6F2)
    val WarmHoverSurface get() = if (isDark) Color(0xFF252A35) else Color(0xFFFAFAFA)
    val WarmSelectedWash get() = if (isDark) Color(0xFF2E2716) else Color(0xFFFFF6D5)
    val WarmSelectedChip get() = if (isDark) Color(0xFF383019) else Color(0xFFFFF1BB)
    val WarmSelectedBorder get() = if (isDark) Color(0xFFF2C93B) else Color(0xFFE5BE32)
    val WarmHandle get() = if (isDark) Color(0xFF4B5263) else Color(0xFFD8D9D3)
    val WarmRadioBorder get() = if (isDark) Color(0xFF586073) else Color(0xFFD1D2CB)
    val WarmMutedInk get() = if (isDark) Color(0xFF9CA6B6) else Color(0xFF686D75)
    val WarmSecondaryInk get() = if (isDark) Color(0xFFA9B1C0) else Color(0xFF676A62)
    val WarmInk get() = if (isDark) Color(0xFFF1F3F7) else Color(0xFF222321)
    val WarmDangerInk get() = if (isDark) Color(0xFFF87171) else Color(0xFFC24B40)
    val ScrimOverlay get() = if (isDark) Color(0x8C000000) else Color(0x4011131A)
    val ModalShadowInk get() = if (isDark) Color(0x66000000) else Color(0x1F0E131D)

    // V49 B类业务功能双色矢量图标语义色（深色下亮银白主笔触 + 沉稳低明度柔填色，清晰锐利）
    val IconStrokePrimary get() = if (isDark) Color(0xFFE6EAF2) else Color(0xFF242622)
    val IconToneGoldFill get() = if (isDark) Color(0xFF5E4A14) else Color(0xFFFFDC62)
    val IconToneGoldInk get() = if (isDark) Color(0xFFFACC15) else Color(0xFF6E5306)
    val IconToneBlueFill get() = if (isDark) Color(0xFF1F3B66) else Color(0xFFCFE2FF)
    val IconToneBlueInk get() = if (isDark) Color(0xFF60A5FA) else Color(0xFF1F54B8)
    val IconToneGreenFill get() = if (isDark) Color(0xFF174534) else Color(0xFFC9EEDB)
    val IconToneGreenInk get() = if (isDark) Color(0xFF34D399) else Color(0xFF126E47)
    val IconToneCoralFill get() = if (isDark) Color(0xFF59271C) else Color(0xFFFFD8CC)
    val IconToneCoralInk get() = if (isDark) Color(0xFFFB7185) else Color(0xFFB54128)
    val IconToneVioletFill get() = if (isDark) Color(0xFF35285C) else Color(0xFFDFD7FF)
    val IconToneVioletInk get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF4F3BB5)
    val IconToneAmberFill get() = if (isDark) Color(0xFF543C12) else Color(0xFFFFE5AF)
    val IconToneAmberInk get() = if (isDark) Color(0xFFFBBF24) else Color(0xFF8C5306)
    val IconToneSlateFill get() = if (isDark) Color(0xFF323846) else Color(0xFFE3E5DF)
    val IconToneSlateInk get() = if (isDark) Color(0xFFCBD5E1) else Color(0xFF434740)

    fun semanticTint(token: String): Pair<Color, Color> = when (token.lowercase()) {
        "gold", "amber", "yellow" -> TintGoldSoft to TintGoldInk
        "blue", "alipay" -> TintBlueSoft to TintBlueInk
        "green", "emerald", "wechat" -> TintGreenSoft to TintGreenInk
        "coral", "red", "rose" -> TintCoralSoft to TintCoralInk
        "violet", "purple", "indigo" -> TintVioletSoft to TintVioletInk
        else -> TintSlateSoft to TintSlateInk
    }

    fun semanticSolid(token: String): Color = when (token.lowercase()) {
        "gold", "amber", "yellow" -> AccentYellow
        "blue", "alipay" -> AlipayBlue
        "green", "emerald", "wechat" -> WeChatGreen
        "coral", "red", "rose" -> TintCoralInk
        "violet", "purple", "indigo" -> TintVioletInk
        else -> TintSlateInk
    }

    // V53 年度报告页面深色模式专属 Token（防止黑卡反白与黄卡白字失真）
    val AnnualCoverBg get() = if (isDark) Color(0xFF0A0C10) else Color(0xFF15171C)
    val AnnualCoverElevated get() = if (isDark) Color(0xFF141821) else Color(0xFF20242D)
    val AnnualCoverBorder get() = if (isDark) Color(0xFF262C3A) else Color(0xFF252932)
    val AnnualCoverPrimaryInk = Color(0xFFF8F9FC)
    val AnnualCoverSecondaryInk = Color(0xFFB5BDCB)
    val AnnualCoverMutedInk = Color(0xFF7D8697)
    val AnnualYellowCardBg get() = if (isDark) Color(0xFF1B1912) else AccentYellow
    val AnnualYellowCardAccent get() = if (isDark) AccentYellow else Color(0xFF15171C)
    val AnnualYellowCardInk get() = if (isDark) Color(0xFFF6F4EC) else Color(0xFF15171C)
    val AnnualYellowCardSecondary get() = if (isDark) Color(0xFFC2BCAA) else Color(0xFF453B12)
    val AnnualYellowCardTileBg get() = if (isDark) Color(0xFF262318) else Color(0xFFFFE15A)

    // V54/V56 款项往来（个人借还 + 商业待收）专属语义色板（浅色模式采用黑/绿/蓝/红高质感配色，杜绝暗黄）
    val MoneyFlowLentInk get() = if (isDark) Color(0xFF34D399) else Color(0xFF0E8358)
    val MoneyFlowLentSoft get() = if (isDark) Color(0xFF132C22) else Color(0xFFEAF7F1)
    val MoneyFlowBorrowedInk get() = if (isDark) Color(0xFFFB7185) else Color(0xFFD93F36)
    val MoneyFlowBorrowedSoft get() = if (isDark) Color(0xFF331D18) else Color(0xFFFDEDEC)
    val MoneyFlowReceivableInk get() = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val MoneyFlowReceivableSoft get() = if (isDark) Color(0xFF17253B) else Color(0xFFEEF4FF)
    val MoneyFlowWaivedInk get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF5B45C8)
    val MoneyFlowWaivedSoft get() = if (isDark) Color(0xFF241E3A) else Color(0xFFF2EEFF)
    val MoneyFlowHeroLent = Color(0xFF4ADE80)
    val MoneyFlowHeroReceivable = Color(0xFF60A5FA)
    val MoneyFlowHeroBorrowed = Color(0xFFFB7185)
    val MoneyFlowHeroChipBg = Color(0x1FFFFFFF)
    val MoneyFlowHeroChipActiveBg = Color(0xFFFFFFFF)
    val MoneyFlowHeroChipActiveInk = Color(0xFF15171C)
    val MoneyFlowHeroDivider = Color(0x24FFFFFF)

    // V56 款项往来卡片右下角柔和径向晕影（借鉴订阅卡片质感）
    val MoneyFlowGlowLentCenter get() = if (isDark) Color(0x2B34D399) else Color(0x1A10B981)
    val MoneyFlowGlowLentMid get() = if (isDark) Color(0x1234D399) else Color(0x0B10B981)
    val MoneyFlowGlowLentEdge = Color(0x0010B981)

    val MoneyFlowGlowReceivableCenter get() = if (isDark) Color(0x2E60A5FA) else Color(0x1C2563EB)
    val MoneyFlowGlowReceivableMid get() = if (isDark) Color(0x1460A5FA) else Color(0x0B2563EB)
    val MoneyFlowGlowReceivableEdge = Color(0x002563EB)

    val MoneyFlowGlowBorrowedCenter get() = if (isDark) Color(0x2EFB7185) else Color(0x1CE5484D)
    val MoneyFlowGlowBorrowedMid get() = if (isDark) Color(0x14FB7185) else Color(0x0CE5484D)
    val MoneyFlowGlowBorrowedEdge = Color(0x00E5484D)

    // V56 支付品牌真实图标与虚拟银行卡色板（纯色 + 几何色块/线条风格）
    val BrandWeChatGreen = Color(0xFF07C160)
    val BrandAlipayBlue = Color(0xFF1677FF)
    val BrandWhite = Color(0xFFFFFFFF)
    val BrandWhiteSoft = Color(0xCCFFFFFF)
    val BrandWhiteHairline = Color(0x33FFFFFF)
    val BrandWhiteBlock = Color(0x1AFFFFFF)
    val BrandChipGold = Color(0xFFEBD28B)
    val BankCardNavy = Color(0xFF1E3A5F)
    val BankCardCrimson = Color(0xFFC23333)
    val BankCardEmerald = Color(0xFF0E7A5F)
    val BankCardIndigo = Color(0xFF284387)
    val BankCardObsidian = Color(0xFF202530)
    val BankCardViolet = Color(0xFF4F3B9B)
    val BankCardWarmSlate = Color(0xFF3A4252)
}

/**
 * V53 年度报告海报独立视觉色板（浅色编辑纸感 vs 深色黑曜石印刷感，独立于当前系统深色开关）。
 */
internal data class AnnualPosterPalette(
    val isDark: Boolean,
    val canvasBg: Int,
    val canvasSecondaryBg: Int,
    val cardSurface: Int,
    val cardElevated: Int,
    val cardBorder: Int,
    val gridLine: Int,
    val dotPattern: Int,
    val primaryInk: Int,
    val secondaryInk: Int,
    val mutedInk: Int,
    val accentGold: Int,
    val accentGoldSoft: Int,
    val onAccentGold: Int,
    val emeraldInk: Int,
    val coralInk: Int,
    val skyInk: Int,
    val violetInk: Int,
    val heroBannerBg: Int,
    val heroBannerInk: Int,
    val stickerBorder: Int,
    val stickerShadow: Int
)

internal data class AnnualStickerPalette(
    val fill: Int,
    val stroke: Int,
    val titleInk: Int,
    val subtitleInk: Int,
    val badgeBg: Int
)

internal object AnnualPosterPalettes {
    val Light = AnnualPosterPalette(
        isDark = false,
        canvasBg = 0xFFF5F4EF.toInt(),
        canvasSecondaryBg = 0xFFECEBE4.toInt(),
        cardSurface = 0xFFFFFFFF.toInt(),
        cardElevated = 0xFFF8F8F5.toInt(),
        cardBorder = 0xFFE3E2DA.toInt(),
        gridLine = 0xFFE6E5DD.toInt(),
        dotPattern = 0xFFD9D8CE.toInt(),
        primaryInk = 0xFF14161B.toInt(),
        secondaryInk = 0xFF525864.toInt(),
        mutedInk = 0xFF858B97.toInt(),
        accentGold = 0xFFFFD21E.toInt(),
        accentGoldSoft = 0xFFFFF4C2.toInt(),
        onAccentGold = 0xFF15171C.toInt(),
        emeraldInk = 0xFF0C8558.toInt(),
        coralInk = 0xFFD95338.toInt(),
        skyInk = 0xFF2B6CB0.toInt(),
        violetInk = 0xFF5B45C8.toInt(),
        heroBannerBg = 0xFF15171C.toInt(),
        heroBannerInk = 0xFFF9FAFC.toInt(),
        stickerBorder = 0xFFFFFFFF.toInt(),
        stickerShadow = 0x1F0E131D
    )

    val Dark = AnnualPosterPalette(
        isDark = true,
        canvasBg = 0xFF090B0F.toInt(),
        canvasSecondaryBg = 0xFF10131A.toInt(),
        cardSurface = 0xFF141821.toInt(),
        cardElevated = 0xFF1C212D.toInt(),
        cardBorder = 0xFF282F3E.toInt(),
        gridLine = 0xFF232937.toInt(),
        dotPattern = 0xFF222836.toInt(),
        primaryInk = 0xFFF3F5F9.toInt(),
        secondaryInk = 0xFFA6B0C0.toInt(),
        mutedInk = 0xFF6E7789.toInt(),
        accentGold = 0xFFFFD21E.toInt(),
        accentGoldSoft = 0xFF2D2612.toInt(),
        onAccentGold = 0xFF14161B.toInt(),
        emeraldInk = 0xFF34D399.toInt(),
        coralInk = 0xFFFB7185.toInt(),
        skyInk = 0xFF60A5FA.toInt(),
        violetInk = 0xFFA78BFA.toInt(),
        heroBannerBg = 0xFF191E2A.toInt(),
        heroBannerInk = 0xFFF5F7FB.toInt(),
        stickerBorder = 0xFF2A3142.toInt(),
        stickerShadow = 0x66000000
    )

    fun forMode(dark: Boolean): AnnualPosterPalette = if (dark) Dark else Light

    fun stickerTone(key: String, dark: Boolean): AnnualStickerPalette = when (key) {
        "GOLD" -> if (dark) {
            AnnualStickerPalette(0xFF2C2410.toInt(), 0xFFFACC15.toInt(), 0xFFFFE57F.toInt(), 0xFFD6B95C.toInt(), 0xFF3D3215.toInt())
        } else {
            AnnualStickerPalette(0xFFFFE46B.toInt(), 0xFF15171C.toInt(), 0xFF15171C.toInt(), 0xFF4A3D08.toInt(), 0xFFFFF3B8.toInt())
        }
        "OBSIDIAN" -> if (dark) {
            AnnualStickerPalette(0xFF1F2533.toInt(), 0xFF525E75.toInt(), 0xFFF3F5F9.toInt(), 0xFF9AA5B8.toInt(), 0xFF2B3345.toInt())
        } else {
            AnnualStickerPalette(0xFF161920.toInt(), 0xFF161920.toInt(), 0xFFFFD21E.toInt(), 0xFFB8C0CE.toInt(), 0xFF262B36.toInt())
        }
        "MINT" -> if (dark) {
            AnnualStickerPalette(0xFF122B22.toInt(), 0xFF34D399.toInt(), 0xFFA7F3D0.toInt(), 0xFF6EE7B7.toInt(), 0xFF193B2F.toInt())
        } else {
            AnnualStickerPalette(0xFFDDF7EC.toInt(), 0xFF126E47.toInt(), 0xFF0C4A30.toInt(), 0xFF237A54.toInt(), 0xFFFFFFFF.toInt())
        }
        "SKY" -> if (dark) {
            AnnualStickerPalette(0xFF14253B.toInt(), 0xFF60A5FA.toInt(), 0xFFBFDBFE.toInt(), 0xFF7DD3FC.toInt(), 0xFF1D3452.toInt())
        } else {
            AnnualStickerPalette(0xFFE3F0FF.toInt(), 0xFF1E50A2.toInt(), 0xFF13346E.toInt(), 0xFF2F63B8.toInt(), 0xFFFFFFFF.toInt())
        }
        "CORAL" -> if (dark) {
            AnnualStickerPalette(0xFF321B18.toInt(), 0xFFFB7185.toInt(), 0xFFFECDD3.toInt(), 0xFFFDA4AF.toInt(), 0xFF452420.toInt())
        } else {
            AnnualStickerPalette(0xFFFFE6DF.toInt(), 0xFFB8432A.toInt(), 0xFF6E2010.toInt(), 0xFFB8432A.toInt(), 0xFFFFFFFF.toInt())
        }
        "VIOLET" -> if (dark) {
            AnnualStickerPalette(0xFF231C38.toInt(), 0xFFA78BFA.toInt(), 0xFFDDD6FE.toInt(), 0xFFC4B5FD.toInt(), 0xFF31274F.toInt())
        } else {
            AnnualStickerPalette(0xFFEEE9FF.toInt(), 0xFF4F3BB5.toInt(), 0xFF2B1D70.toInt(), 0xFF5B45C8.toInt(), 0xFFFFFFFF.toInt())
        }
        else -> if (dark) {
            AnnualStickerPalette(0xFF1E222B.toInt(), 0xFF434C5E.toInt(), 0xFFE5E9F0.toInt(), 0xFF9AA3B2.toInt(), 0xFF282E3A.toInt())
        } else {
            AnnualStickerPalette(0xFFFFFFFF.toInt(), 0xFF15171C.toInt(), 0xFF15171C.toInt(), 0xFF5B626E.toInt(), 0xFFF2F3F6.toInt())
        }
    }
}
