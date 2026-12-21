package com.foldledger.app.core.designsystem

import androidx.compose.ui.graphics.Color

internal data class SubscriptionTheme(val key: String, val label: String, val color: Color)

private val subscriptionThemesLight = listOf(
    SubscriptionTheme("sand", "暖沙", Color(0xFFFFF2CF)),
    SubscriptionTheme("blue", "浅蓝", Color(0xFFE6F0FF)),
    SubscriptionTheme("mint", "青绿", Color(0xFFE2F5EB)),
    SubscriptionTheme("lilac", "浅紫", Color(0xFFF0E9FB)),
    SubscriptionTheme("rose", "珊瑚", Color(0xFFFBE6E4)),
    SubscriptionTheme("gray", "雾灰", Color(0xFFECF0F3))
)

private val subscriptionThemesDark = listOf(
    SubscriptionTheme("sand", "暖沙", Color(0xFF332B19)),
    SubscriptionTheme("blue", "浅蓝", Color(0xFF1A283F)),
    SubscriptionTheme("mint", "青绿", Color(0xFF163024)),
    SubscriptionTheme("lilac", "浅紫", Color(0xFF27203B)),
    SubscriptionTheme("rose", "珊瑚", Color(0xFF361E1D)),
    SubscriptionTheme("gray", "雾灰", Color(0xFF252A33))
)

internal val subscriptionThemes: List<SubscriptionTheme>
    get() = if (FoldLedgerColors.isDark) subscriptionThemesDark else subscriptionThemesLight

/** 方案 B 局部柔和晕影中心/中段色彩 Token，浅/深色自适应对比度。 */
internal object SubscriptionStatusGlowTokens {
    val overdueCenter get() = if (FoldLedgerColors.isDark) Color(0x2EF87171) else Color(0x1DE5484D)
    val overdueMid get() = if (FoldLedgerColors.isDark) Color(0x14F87171) else Color(0x0CE5484D)
    val overdueEdge = Color(0x00E5484D)

    val dueTodayCenter get() = if (FoldLedgerColors.isDark) Color(0x2EFACC15) else Color(0x21F8C410)
    val dueTodayMid get() = if (FoldLedgerColors.isDark) Color(0x14FACC15) else Color(0x0EF8C410)
    val dueTodayEdge = Color(0x00F8C410)

    val dueSoonCenter get() = if (FoldLedgerColors.isDark) Color(0x2EFB923C) else Color(0x1CE8833A)
    val dueSoonMid get() = if (FoldLedgerColors.isDark) Color(0x14FB923C) else Color(0x0CE8833A)
    val dueSoonEdge = Color(0x00E8833A)

    val chipNeutralInk get() = if (FoldLedgerColors.isDark) Color(0xFFA8B1C2) else Color(0xFF5B626E)
    val chipNeutralSurface get() = if (FoldLedgerColors.isDark) Color(0xFF252A34) else Color(0xFFF6F7F9)
}

internal object SubscriptionStatusTokens {
    val overdueSurface get() = if (FoldLedgerColors.isDark) Color(0xFF381E20) else Color(0xFFFDEDEE)
    val overdueInk get() = if (FoldLedgerColors.isDark) Color(0xFFF87171) else Color(0xFFE5484D)

    val dueTodaySurface get() = if (FoldLedgerColors.isDark) Color(0xFF332A14) else Color(0xFFFFF6D1)
    val dueTodayInk get() = if (FoldLedgerColors.isDark) Color(0xFFFACC15) else Color(0xFF6B5200)

    val dueSoonSurface get() = if (FoldLedgerColors.isDark) Color(0xFF362417) else Color(0xFFFDF1E8)
    val dueSoonInk get() = if (FoldLedgerColors.isDark) Color(0xFFFB923C) else Color(0xFFE8833A)

    val normalSurface get() = if (FoldLedgerColors.isDark) Color(0xFF252A34) else Color(0xFFF6F7F9)
    val normalInk get() = if (FoldLedgerColors.isDark) Color(0xFFA8B1C2) else Color(0xFF5B626E)

    val idleSurface get() = if (FoldLedgerColors.isDark) Color(0xFF212630) else Color(0xFFEFF1F4)
    val idleInk get() = if (FoldLedgerColors.isDark) Color(0xFF7D8696) else Color(0xFF8E95A1)

    val pausedCardSurface get() = if (FoldLedgerColors.isDark) Color(0xFF171A20) else Color(0xFFFBFBFC)

    val okBadgeSurface get() = if (FoldLedgerColors.isDark) Color(0xFF142E23) else Color(0xFFE9F6F0)
    val okBadgeInk get() = if (FoldLedgerColors.isDark) Color(0xFF34D399) else Color(0xFF2E9E6B)

    val autoTagSurface get() = if (FoldLedgerColors.isDark) Color(0xFF252A34) else Color(0xFFF6F7F9)
    val autoTagInk get() = if (FoldLedgerColors.isDark) Color(0xFFA8B1C2) else Color(0xFF5B626E)

    val axisTodayDot = Color(0xFFFFD21E)
    val axisSoonDot = Color(0xFFE8833A)
    val axisLaterDot get() = if (FoldLedgerColors.isDark) Color(0xFF5C6575) else Color(0xFFB4BAC3)
    val progressTrack get() = if (FoldLedgerColors.isDark) Color(0xFF2A2F3B) else Color(0xFFEFF1F4)
}

internal object SubscriptionCropTokens {
    val transparentBg: Color? = null
    val checkerLight get() = if (FoldLedgerColors.isDark) Color(0xFF222732) else Color(0xFFF3F4F6)
    val checkerDark get() = if (FoldLedgerColors.isDark) Color(0xFF181C24) else Color(0xFFE5E7EB)
    val bgTransparent = Color.Transparent
    val bgWhite = Color.White
    val bgSoftGray = Color(0xFFF4F6F9)
    val bgWarmYellow = Color(0xFFFFF8DF)
    val bgSoftBlue = Color(0xFFEAF2FF)
    val bgDarkSlate = Color(0xFF1F2329)

    val argbWhite = 0xFFFFFFFF.toInt()
    val argbSoftGray = 0xFFF4F6F9.toInt()
    val argbWarmYellow = 0xFFFFF8DF.toInt()
    val argbSoftBlue = 0xFFEAF2FF.toInt()
    val argbDarkSlate = 0xFF1F2329.toInt()
}

internal fun brandBadgeSurface(accent: Color): Color = accent.copy(alpha = if (FoldLedgerColors.isDark) 0.22f else 0.11f)

internal fun brandAccentColor(hex: String): Color {
    val cleaned = hex.trim().removePrefix("#")
    val parsed = cleaned.toLongOrNull(16) ?: return Color(0xFF5B626E)
    val argb = when (cleaned.length) {
        6 -> 0xFF000000L or parsed
        8 -> parsed
        else -> 0xFF5B626EL
    }
    return Color(argb)
}
