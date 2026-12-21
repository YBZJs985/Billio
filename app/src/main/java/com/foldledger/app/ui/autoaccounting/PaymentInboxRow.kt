package com.foldledger.app.ui.autoaccounting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.autoaccounting.PaymentDraft
import com.foldledger.app.core.data.autoaccounting.PaymentSource
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val detectionTime = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.ROOT)

internal data class InboxPayment(
    val title: String,
    val amount: String,
    val channel: String?,
    val time: String?,
    val source: PaymentSource?
) {
    val detail: String get() = listOfNotNull(channel, time).joinToString(" · ")
    val compactDetail: String get() = listOfNotNull(
        if (channel == "微信支付") "微信" else channel, time
    ).joinToString(" ")
}

internal fun PendingAutoRecordEntity.inboxPayment(zone: ZoneId): InboxPayment {
    val source = PaymentSource.fromPackage(sourcePackage)
    val income = detectedType == TransactionType.INCOME
    val title = PaymentDraft(this).note.trim().ifBlank {
        merchant?.trim()?.takeIf { it.isNotEmpty() } ?: if (income) "收入" else "支付支出"
    }
    val channel = when (source) {
        PaymentSource.MERCHANT_APP -> merchant?.trim()?.takeIf { it.isNotEmpty() } ?: "商家支付"
        PaymentSource.BANK_CARD -> paymentChannel ?: "银行卡"
        else -> source?.label
    }
    val amount = if (amountMinor <= 0L) "待补金额" else
        (if (income) "+" else "") + MoneyFormatter.formatDisplay(amountMinor)
    val time = detectedAtEpochMs.takeIf { it > 0L }?.let {
        detectionTime.format(Instant.ofEpochMilli(it).atZone(zone))
    }
    return InboxPayment(title, amount, channel?.takeUnless { it == title }, time, source)
}

@Composable
internal fun PaymentInboxRow(
    row: PendingAutoRecordEntity,
    displayIcon: com.foldledger.app.core.data.DisplayIcon?,
    category: com.foldledger.app.core.database.entity.CategoryEntity?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onIgnore: () -> Unit
) {
    val zone = ZoneId.systemDefault()
    val item = remember(row, zone) { row.inboxPayment(zone) }
    val (icon, tint) = when (item.source) {
        PaymentSource.WECHAT -> PreviewIconKey.WECHAT to FoldLedgerTint.WECHAT
        PaymentSource.ALIPAY -> PreviewIconKey.ALIPAY to FoldLedgerTint.ALIPAY
        PaymentSource.MERCHANT_APP -> PreviewIconKey.SHOPPING to FoldLedgerTint.GOLD
        else -> PreviewIconKey.BANK_CARD to FoldLedgerTint.SLATE
    }
    val interaction = remember { MutableInteractionSource() }
    val shape = FoldLedgerWorkspaceTokens.ControlShape
    val amountColor = when {
        row.amountMinor <= 0L -> FoldLedgerColors.TintAmberInk
        row.detectedType == TransactionType.INCOME -> FoldLedgerColors.IncomeGreen
        else -> RedesignTokens.InkPrimary
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 56.dp)
                .foldTactilePress(interaction, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE)
                .clip(shape).foldInteractionLayer(interaction, enabled, outline = shape)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button,
                    onClickLabel = "核对账单", onClick = onOpen)
                .padding(start = 2.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            com.foldledger.app.ui.ledger.TransactionIconBadge(displayIcon, 30.dp) {
                if (category != null) {
                    com.foldledger.app.ui.designpreview.redesign.CategoryIconView(category.iconKey,
                        com.foldledger.app.core.designsystem.CategoryIconSlot.LEDGER_LIST, category.name, iconSizeOverride = 30.dp)
                } else {
                    Icon(previewIcon(icon), null, tint = tint.colors().second, modifier = Modifier.size(20.dp))
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val priceStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum", color = amountColor)
                val measured = rememberTextMeasurer().measure(item.amount, priceStyle, softWrap = false)
                val stack = with(LocalDensity.current) {
                    measured.size.width.toDp() + 14.sp.toDp() * minOf(5, item.title.length) + 8.dp > maxWidth
                }
                val narrow = maxWidth < 172.dp * LocalDensity.current.fontScale
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(item.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp, color = RedesignTokens.InkPrimary,
                            maxLines = if (stack) 2 else 1, overflow = TextOverflow.Ellipsis)
                        if (!stack) Text(item.amount, style = priceStyle)
                    }
                    if (stack) Text(item.amount, style = priceStyle)
                    if (item.detail.isNotBlank()) {
                        val detail = if (narrow) item.compactDetail else item.detail
                        Text(detail, fontSize = 12.sp, lineHeight = 16.sp, color = RedesignTokens.InkSecondary)
                    }
                    if (row.possibleId != null) {
                        Text("疑似重复", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = FoldLedgerColors.TintAmberInk)
                    }
                }
            }
        }
        Spacer(Modifier.width(FoldLedgerWorkspaceTokens.DividerThickness).height(20.dp)
            .background(FoldLedgerColors.WarmLine))
        FoldLedgerTextAction("忽略", onClick = onIgnore, enabled = enabled, contentColor = RedesignTokens.InkSecondary,
            modifier = Modifier.semantics {
                contentDescription = "忽略 ${item.title} ${item.amount} ${item.detail}"
            })
    }
}
