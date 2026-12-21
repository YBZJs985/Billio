package com.foldledger.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.ledger.INSIGHTS_TAB

/**
 * 底部导航与侧边导航专用 B 类双色描边小图标：
 * 未选中时呈柔和克制的单色描边；选中时绽放深墨主笔触 + 局部柔和主题色实面，与管理页图标完全统一。
 */
@Composable
internal fun BillioNavIcon(
    tabIndex: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp
) {
    val strokeColor = if (selected) Colors.IconStrokePrimary else Colors.WarmSecondaryInk
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.7f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (tabIndex) {
            0 -> drawNavLedger(s, strokeColor, stroke, selected)
            INSIGHTS_TAB -> drawNavInsights(s, strokeColor, stroke, selected)
            1 -> drawNavStats(s, strokeColor, stroke, selected)
            else -> drawNavManage(s, strokeColor, stroke, selected)
        }
    }
}

private fun DrawScope.drawNavLedger(s: Float, ink: Color, stroke: Stroke, active: Boolean) {
    if (active) {
        drawRoundRect(
            color = Colors.IconToneGoldFill,
            topLeft = Offset(4.8f * s, 3.8f * s),
            size = Size(14.4f * s, 5.2f * s),
            cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
        )
    }
    drawRoundRect(
        color = ink,
        topLeft = Offset(4.8f * s, 3.8f * s),
        size = Size(14.4f * s, 16.4f * s),
        cornerRadius = CornerRadius(3.2f * s, 3.2f * s),
        style = stroke
    )
    drawLine(ink, Offset(8.4f * s, 9.5f * s), Offset(15.6f * s, 9.5f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(8.4f * s, 13.4f * s), Offset(15.6f * s, 13.4f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(8.4f * s, 16.8f * s), Offset(13.2f * s, 16.8f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawNavInsights(s: Float, ink: Color, stroke: Stroke, active: Boolean) {
    val diamond = Path().apply {
        moveTo(15.6f * s, 8.4f * s)
        lineTo(13.4f * s, 13.4f * s)
        lineTo(8.4f * s, 15.6f * s)
        lineTo(10.6f * s, 10.6f * s)
        close()
    }
    if (active) {
        drawCircle(Colors.IconToneGoldFill.copy(alpha = 0.55f), radius = 8.4f * s, center = Offset(12f * s, 12f * s))
        drawPath(diamond, Colors.SheetSurface, style = Fill)
    }
    drawCircle(ink, radius = 8.6f * s, center = Offset(12f * s, 12f * s), style = stroke)
    drawPath(diamond, ink, style = stroke)
    drawCircle(if (active) Colors.IconToneGoldInk else ink, radius = 1.15f * s, center = Offset(12f * s, 12f * s))
}

private fun DrawScope.drawNavStats(s: Float, ink: Color, stroke: Stroke, active: Boolean) {
    if (active) {
        drawRoundRect(
            color = Colors.IconToneGoldFill,
            topLeft = Offset(10.2f * s, 5f * s),
            size = Size(3.6f * s, 14.5f * s),
            cornerRadius = CornerRadius(1.4f * s, 1.4f * s)
        )
    }
    drawLine(ink, Offset(4f * s, 19.6f * s), Offset(20f * s, 19.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawRoundRect(ink, Offset(5.4f * s, 12.2f * s), Size(3.2f * s, 7.4f * s), CornerRadius(1.2f * s, 1.2f * s), style = stroke)
    drawRoundRect(ink, Offset(10.4f * s, 5.2f * s), Size(3.2f * s, 14.4f * s), CornerRadius(1.2f * s, 1.2f * s), style = stroke)
    drawRoundRect(ink, Offset(15.4f * s, 9.2f * s), Size(3.2f * s, 10.4f * s), CornerRadius(1.2f * s, 1.2f * s), style = stroke)
}

private fun DrawScope.drawNavManage(s: Float, ink: Color, stroke: Stroke, active: Boolean) {
    val gap = 2.4f * s
    val cell = 6.6f * s
    val left = 4.2f * s
    val top = 4.2f * s
    val r = CornerRadius(2.2f * s, 2.2f * s)
    if (active) {
        drawRoundRect(Colors.IconToneGoldFill, Offset(left + cell + gap, top), Size(cell, cell), r)
    }
    drawRoundRect(ink, Offset(left, top), Size(cell, cell), r, style = stroke)
    drawRoundRect(ink, Offset(left + cell + gap, top), Size(cell, cell), r, style = stroke)
    drawRoundRect(ink, Offset(left, top + cell + gap), Size(cell, cell), r, style = stroke)
    drawRoundRect(ink, Offset(left + cell + gap, top + cell + gap), Size(cell, cell), r, style = stroke)
}

/** 真实微信品牌图标：官方微信绿圆角方底 + 经典白色双聊天气泡与气泡尖尾。 */
internal fun DrawScope.drawWechatPay(s: Float, @Suppress("UNUSED_PARAMETER") ink: Color, @Suppress("UNUSED_PARAMETER") stroke: Stroke) {
    // 微信绿圆角底板
    drawRoundRect(
        color = Colors.BrandWeChatGreen,
        topLeft = Offset(2f * s, 2f * s),
        size = Size(20f * s, 20f * s),
        cornerRadius = CornerRadius(5.2f * s, 5.2f * s)
    )
    // 左上大气泡（含左下小尖尾）
    drawOval(
        color = Colors.BrandWhite,
        topLeft = Offset(4.4f * s, 5.4f * s),
        size = Size(10.8f * s, 8.6f * s)
    )
    val leftTail = Path().apply {
        moveTo(6.6f * s, 12.8f * s)
        lineTo(5.2f * s, 15.2f * s)
        lineTo(8.8f * s, 13.7f * s)
        close()
    }
    drawPath(leftTail, Colors.BrandWhite)
    drawCircle(Colors.BrandWeChatGreen, radius = 0.85f * s, center = Offset(8.0f * s, 9.2f * s))
    drawCircle(Colors.BrandWeChatGreen, radius = 0.85f * s, center = Offset(11.6f * s, 9.2f * s))

    // 右下小气泡（绿色描边隔层 + 白色本体 + 右下小尖尾）
    drawOval(
        color = Colors.BrandWeChatGreen,
        topLeft = Offset(10.0f * s, 10.0f * s),
        size = Size(10.2f * s, 8.2f * s)
    )
    drawOval(
        color = Colors.BrandWhite,
        topLeft = Offset(10.8f * s, 10.7f * s),
        size = Size(8.7f * s, 6.9f * s)
    )
    val rightTail = Path().apply {
        moveTo(17.6f * s, 16.4f * s)
        lineTo(19.0f * s, 18.6f * s)
        lineTo(15.8f * s, 17.3f * s)
        close()
    }
    drawPath(rightTail, Colors.BrandWhite)
    drawCircle(Colors.BrandWeChatGreen, radius = 0.72f * s, center = Offset(13.8f * s, 13.8f * s))
    drawCircle(Colors.BrandWeChatGreen, radius = 0.72f * s, center = Offset(16.6f * s, 13.8f * s))
}

/** 真实支付宝品牌图标：官方蚂蚁蓝圆角方底 + 经典白色「支」字标志。 */
internal fun DrawScope.drawAlipayPay(s: Float, @Suppress("UNUSED_PARAMETER") ink: Color, @Suppress("UNUSED_PARAMETER") stroke: Stroke) {
    // 支付宝蓝圆角底板
    drawRoundRect(
        color = Colors.BrandAlipayBlue,
        topLeft = Offset(2f * s, 2f * s),
        size = Size(20f * s, 20f * s),
        cornerRadius = CornerRadius(5.2f * s, 5.2f * s)
    )
    val whiteStroke = Stroke(width = 1.95f * s, cap = StrokeCap.Round)
    // 顶部竖 + 上横
    drawLine(Colors.BrandWhite, Offset(12.0f * s, 5.4f * s), Offset(12.0f * s, 8.6f * s), strokeWidth = 2.0f * s, cap = StrokeCap.Round)
    drawLine(Colors.BrandWhite, Offset(6.8f * s, 8.5f * s), Offset(17.2f * s, 8.5f * s), strokeWidth = 1.9f * s, cap = StrokeCap.Round)
    // 中横 + 竖弯撇（构成「支」核心识别结构）
    drawLine(Colors.BrandWhite, Offset(8.0f * s, 11.4f * s), Offset(16.0f * s, 11.4f * s), strokeWidth = 1.85f * s, cap = StrokeCap.Round)
    val leftSweep = Path().apply {
        moveTo(14.8f * s, 11.6f * s)
        cubicTo(13.8f * s, 15.6f * s, 10.6f * s, 17.6f * s, 6.6f * s, 17.8f * s)
        cubicTo(5.6f * s, 17.8f * s, 5.2f * s, 16.0f * s, 6.6f * s, 14.8f * s)
        cubicTo(8.4f * s, 13.5f * s, 11.2f * s, 14.2f * s, 19.2f * s, 18.0f * s)
    }
    drawPath(leftSweep, Colors.BrandWhite, style = whiteStroke)
}

internal fun DrawScope.drawDiagnosticScan(s: Float, ink: Color, stroke: Stroke) {
    drawCircle(Colors.IconToneVioletFill, radius = 5.4f * s, center = Offset(12f * s, 12f * s))
    val corners = Path().apply {
        moveTo(8f * s, 4f * s); lineTo(5.6f * s, 4f * s); quadraticTo(4f * s, 4f * s, 4f * s, 5.6f * s); lineTo(4f * s, 8f * s)
        moveTo(16f * s, 4f * s); lineTo(18.4f * s, 4f * s); quadraticTo(20f * s, 4f * s, 20f * s, 5.6f * s); lineTo(20f * s, 8f * s)
        moveTo(20f * s, 16f * s); lineTo(20f * s, 18.4f * s); quadraticTo(20f * s, 20f * s, 18.4f * s, 20f * s); lineTo(16f * s, 20f * s)
        moveTo(8f * s, 20f * s); lineTo(5.6f * s, 20f * s); quadraticTo(4f * s, 20f * s, 4f * s, 18.4f * s); lineTo(4f * s, 16f * s)
    }
    drawPath(corners, ink, style = stroke)
    val pulse = Path().apply {
        moveTo(7.2f * s, 12.2f * s)
        lineTo(9.8f * s, 12.2f * s)
        lineTo(11.3f * s, 9f * s)
        lineTo(13.2f * s, 15f * s)
        lineTo(14.8f * s, 12.2f * s)
        lineTo(16.8f * s, 12.2f * s)
    }
    drawPath(pulse, Colors.IconToneVioletInk, style = stroke)
}

internal fun DrawScope.drawPendingInbox(s: Float, ink: Color, stroke: Stroke) {
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(4.4f * s, 13f * s),
        size = Size(15.2f * s, 6.2f * s),
        cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
    )
    val tray = Path().apply {
        moveTo(4.2f * s, 13.2f * s)
        lineTo(6.2f * s, 5.8f * s)
        quadraticTo(6.6f * s, 4.6f * s, 7.9f * s, 4.6f * s)
        lineTo(16.1f * s, 4.6f * s)
        quadraticTo(17.4f * s, 4.6f * s, 17.8f * s, 5.8f * s)
        lineTo(19.8f * s, 13.2f * s)
        lineTo(19.8f * s, 17.6f * s)
        quadraticTo(19.8f * s, 19.4f * s, 18f * s, 19.4f * s)
        lineTo(6f * s, 19.4f * s)
        quadraticTo(4.2f * s, 19.4f * s, 4.2f * s, 17.6f * s)
        close()
    }
    drawPath(tray, ink, style = stroke)
    val lip = Path().apply {
        moveTo(4.5f * s, 13.2f * s)
        lineTo(9.2f * s, 13.2f * s)
        lineTo(10.4f * s, 15.2f * s)
        lineTo(13.6f * s, 15.2f * s)
        lineTo(14.8f * s, 13.2f * s)
        lineTo(19.5f * s, 13.2f * s)
    }
    drawPath(lip, ink, style = stroke)
}

internal fun DrawScope.drawPermissionShield(s: Float, ink: Color, stroke: Stroke) {
    val halfFill = Path().apply {
        moveTo(12f * s, 4.6f * s)
        lineTo(18f * s, 7f * s)
        lineTo(18f * s, 12.2f * s)
        cubicTo(18f * s, 15.8f * s, 15.2f * s, 18.4f * s, 12f * s, 19.8f * s)
        close()
    }
    drawPath(halfFill, Colors.IconToneSlateFill, style = Fill)
    val shield = Path().apply {
        moveTo(12f * s, 3.8f * s)
        lineTo(18.6f * s, 6.4f * s)
        lineTo(18.6f * s, 12.2f * s)
        cubicTo(18.6f * s, 16.2f * s, 15.6f * s, 18.9f * s, 12f * s, 20.3f * s)
        cubicTo(8.4f * s, 18.9f * s, 5.4f * s, 16.2f * s, 5.4f * s, 12.2f * s)
        lineTo(5.4f * s, 6.4f * s)
        close()
    }
    drawPath(shield, ink, style = stroke)
    val check = Path().apply {
        moveTo(9.1f * s, 12.2f * s)
        lineTo(11.2f * s, 14.3f * s)
        lineTo(15.2f * s, 10.1f * s)
    }
    drawPath(check, Colors.IconToneSlateInk, style = stroke)
}

internal fun DrawScope.drawImportExport(s: Float, ink: Color, stroke: Stroke) {
    drawRoundRect(
        color = Colors.IconToneBlueFill,
        topLeft = Offset(5.2f * s, 4f * s),
        size = Size(13.6f * s, 6f * s),
        cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(5.2f * s, 4f * s),
        size = Size(13.6f * s, 16f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s),
        style = stroke
    )
    drawLine(Colors.IconToneBlueInk, Offset(12f * s, 16.4f * s), Offset(12f * s, 9.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    val arrow = Path().apply {
        moveTo(9.2f * s, 12.2f * s)
        lineTo(12f * s, 9.4f * s)
        lineTo(14.8f * s, 12.2f * s)
    }
    drawPath(arrow, Colors.IconToneBlueInk, style = stroke)
}

internal fun DrawScope.drawSparkleInsight(s: Float, ink: Color, stroke: Stroke) {
    val star = Path().apply {
        moveTo(12f * s, 3.6f * s)
        quadraticTo(12.8f * s, 10.8f * s, 20.4f * s, 12f * s)
        quadraticTo(12.8f * s, 13.2f * s, 12f * s, 20.4f * s)
        quadraticTo(11.2f * s, 13.2f * s, 3.6f * s, 12f * s)
        quadraticTo(11.2f * s, 10.8f * s, 12f * s, 3.6f * s)
        close()
    }
    drawPath(star, Colors.IconToneVioletFill, style = Fill)
    drawPath(star, ink, style = stroke)
}

internal fun DrawScope.drawAlertNotice(s: Float, ink: Color, stroke: Stroke) {
    drawCircle(Colors.IconToneAmberFill, radius = 8.4f * s, center = Offset(12f * s, 12f * s))
    drawCircle(ink, radius = 8.6f * s, center = Offset(12f * s, 12f * s), style = stroke)
    drawLine(Colors.IconToneAmberInk, Offset(12f * s, 8.2f * s), Offset(12f * s, 13f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawCircle(Colors.IconToneAmberInk, radius = 1.1f * s, center = Offset(12f * s, 16f * s))
}

internal fun mapPreviewIconToFeatureGlyph(
    iconKey: PreviewIconKey,
    tint: FoldLedgerTint
): BillioFeatureGlyph = when (iconKey) {
    PreviewIconKey.WECHAT -> BillioFeatureGlyph.WECHAT_PAY
    PreviewIconKey.ALIPAY -> BillioFeatureGlyph.ALIPAY_PAY
    PreviewIconKey.BELL -> BillioFeatureGlyph.NOTIFICATIONS
    PreviewIconKey.SETTINGS, PreviewIconKey.SHIELD -> BillioFeatureGlyph.PERMISSION_SHIELD
    PreviewIconKey.DATA -> BillioFeatureGlyph.DATA_MANAGEMENT
    PreviewIconKey.LEDGER -> BillioFeatureGlyph.PENDING_INBOX
    PreviewIconKey.BOOK -> BillioFeatureGlyph.LEDGER_BOOKS
    PreviewIconKey.WALLET, PreviewIconKey.FINANCE -> BillioFeatureGlyph.ASSET_ACCOUNTS
    PreviewIconKey.CLOCK -> BillioFeatureGlyph.CONSUMPTION_TIME
    PreviewIconKey.SPARKLE -> BillioFeatureGlyph.SPARKLE_INSIGHT
    PreviewIconKey.ALERT -> BillioFeatureGlyph.ALERT_NOTICE
    PreviewIconKey.GRID -> BillioFeatureGlyph.CATEGORY_MANAGEMENT
    PreviewIconKey.SUBSCRIPTIONS -> BillioFeatureGlyph.SUBSCRIPTIONS
    PreviewIconKey.PRICE_TAG -> BillioFeatureGlyph.PRICE_TRACKING
    PreviewIconKey.CALENDAR -> BillioFeatureGlyph.SCHEDULED_ACCOUNTING
    PreviewIconKey.INFO -> BillioFeatureGlyph.ABOUT
    PreviewIconKey.APPEARANCE -> BillioFeatureGlyph.APPEARANCE
    PreviewIconKey.SOUND -> BillioFeatureGlyph.FEEDBACK
    PreviewIconKey.STATS, PreviewIconKey.INSIGHTS -> BillioFeatureGlyph.FORECAST
    PreviewIconKey.CHECK_CIRCLE -> when (tint) {
        FoldLedgerTint.GREEN -> BillioFeatureGlyph.PERMISSION_SHIELD
        else -> BillioFeatureGlyph.IMPORT_EXPORT
    }
    else -> when (tint) {
        FoldLedgerTint.WECHAT -> BillioFeatureGlyph.WECHAT_PAY
        FoldLedgerTint.ALIPAY -> BillioFeatureGlyph.ALIPAY_PAY
        FoldLedgerTint.VIOLET -> BillioFeatureGlyph.DIAGNOSTIC_SCAN
        FoldLedgerTint.AMBER, FoldLedgerTint.DANGER -> BillioFeatureGlyph.ALERT_NOTICE
        FoldLedgerTint.BLUE -> BillioFeatureGlyph.IMPORT_EXPORT
        FoldLedgerTint.GOLD -> BillioFeatureGlyph.PENDING_INBOX
        else -> BillioFeatureGlyph.AUTO_ACCOUNTING
    }
}
