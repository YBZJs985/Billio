package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.core.data.assets.ranking
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.assets.*
import com.foldledger.app.ui.components.BillioPrivacyAmount
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import kotlinx.coroutines.launch

internal class HomeHero(val netWorth: Boolean, val toggle: () -> Unit, val manage: () -> Unit)
internal val LocalHomeHero = compositionLocalOf<HomeHero?> { null }

@Composable
internal fun HeroContent(
    control: HomeHero?, modifier: Modifier, compact: Boolean, narrow: Boolean, embedded: Boolean,
    expense: @Composable ColumnScope.() -> Unit
) {
    val ui = if (control == null) null else LocalAssets.current
    if (control == null || ui == null) {
        Column(Modifier.fillMaxWidth().then(modifier), content = expense)
        return
    }
    val reduced = LocalReduceMotion.current
    // A single mounted face prevents ghost digits and duplicate accessibility actions.
    var face by remember { mutableStateOf(control.netWorth) }
    val opacity = remember { Animatable(1f) }
    LaunchedEffect(control.netWorth, reduced) {
        if (reduced) {
            face = control.netWorth
            opacity.snapTo(1f)
        } else {
            if (face != control.netWorth) {
                opacity.animateTo(.32f, FoldLedgerMotion.depart(52))
                face = control.netWorth
            }
            if (opacity.value < 1f) opacity.animateTo(1f, FoldLedgerMotion.settle(100))
        }
    }
    Box(Modifier.fillMaxWidth().graphicsLayer { alpha = opacity.value }) {
        if (face) {
            Column(Modifier.fillMaxWidth().testTag("net_worth_hero").then(modifier)) {
                NetWorthContent(control, ui, compact, narrow, embedded)
            }
        } else Column(Modifier.fillMaxWidth().then(modifier), content = expense)
    }
}

@Composable
internal fun HeroTitle(assets: Boolean, toggle: () -> Unit) {
    val target = if (assets) "本月支出" else "净资产"
    val taps = remember { MutableInteractionSource() }
    Row(Modifier.testTag("switch_home_summary").foldTactilePress(taps)
        .clickable(taps, null, role = Role.Button, onClickLabel = "切换到$target", onClick = toggle)
        .heightIn(min = 20.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (assets) "净资产" else "本月支出", fontFamily = LocalPreviewFontSet.current.sans,
            color = RedesignTokens.HeroCardSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Box(Modifier.size(28.dp, 18.dp).clip(CircleShape)
            .background(RedesignTokens.HeroCardInk.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Icon(previewIcon(PreviewIconKey.TRANSFER), "切换到$target", Modifier.size(16.dp),
                tint = RedesignTokens.AccentYellow)
        }
    }
}

@Composable
private fun NetWorthContent(control: HomeHero, ui: AssetUi, compact: Boolean, narrow: Boolean, embedded: Boolean) {
    val data = ui.data
    val today = accountDate()
    val best = data.ranking(today).firstOrNull()
    val debit = data.nextDebit(today)
    val secondary = RedesignTokens.HeroCardSecondary
    val primary = RedesignTokens.HeroCardInk
    val scope = rememberCoroutineScope()
    val accountLink = Modifier.clickable(remember { MutableInteractionSource() }, null,
        role = Role.Button, onClickLabel = "管理账户", onClick = control.manage)
    val pocket = data.pocketAttention(today).firstOrNull()
    val footer = best != null || debit != null || pocket != null
    val digits = MoneyFormatter.formatDisplay(data.netWorthMinor).length * LocalDensity.current.fontScale
    val size = when {
        narrow -> if (digits > 11) 19 else 29
        digits > 17 -> 20
        digits > 12 -> 28
        compact -> 36
        else -> 40
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        HeroTitle(true, control.toggle)
        Text("管理账户  ›", accountLink, color = secondary, fontSize = 12.sp, maxLines = 1)
    }
    data.HeroAmount(data.netWorthMinor, size, primary, accountLink)
    Row(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 5.dp, end = if (footer) 0.dp else 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val globalReveal = LocalGlobalIncomeReveal.current ?: LocalIncomeReveal.current
        val eyeShown = globalReveal?.value ?: !data.prefs.hidden
        PrivacyEye(eyeShown, secondary, "资产", "hero_asset_privacy", onDark = true) {
            val nextVisible = !eyeShown
            globalReveal?.value = nextVisible
            scope.launch { ui.repo.preferences { it.copy(hidden = !nextVisible) } }
        }
        Text("总资产", fontSize = 12.sp, color = secondary, maxLines = 1)
        data.HeroAmount(data.totalAssetsMinor, 12, secondary, Modifier.weight(1f, false))
        Text("总负债", fontSize = 12.sp, color = secondary, maxLines = 1)
        data.HeroAmount(data.totalLiabilitiesMinor, 12, secondary, Modifier.weight(1f, false))
    }
    if (footer) {
        Column(Modifier.fillMaxWidth().padding(end = if (embedded) 42.dp else 54.dp)
            .heightIn(min = if (embedded) 48.dp else 44.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            if (pocket != null) {
                Text(pocket.pocketHint(data, today), Modifier.fillMaxWidth().clickable(onClick = control.manage),
                    color = RedesignTokens.AccentYellow, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (best != null && (pocket == null || debit == null)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("今日免息  ", color = secondary, fontSize = 11.sp)
                    Text(best.first.name, Modifier.weight(1f, false), color = RedesignTokens.AccentYellow,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("  ${best.second.days}天", color = RedesignTokens.AccentYellow, fontSize = 12.sp)
                }
            }
            if (debit != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(debit.deductionLabel(today) + "  ", fontSize = 11.sp, color = secondary)
                    Text(debit.card.name, Modifier.weight(1f, false), fontSize = 12.sp, color = primary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    data.HeroAmount(debit.amount, 12, primary)
                }
            }
        }
    }
}

@Composable
private fun AssetPortfolioSnapshot.HeroAmount(value: Long, size: Int, ink: Color, modifier: Modifier = Modifier) {
    BillioPrivacyAmount(!prefs.hidden, MoneyFormatter.formatDisplay(value), "****", color = ink,
        fontSize = size.sp, fontWeight = if (size > 12) FontWeight.SemiBold else FontWeight.Medium, modifier = modifier)
}
