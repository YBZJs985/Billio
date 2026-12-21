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

/**
 * Billio B 类业务功能双色矢量图标体系。
 * 统一 24dp 视口、1.65dp 主笔触与局部柔色实面层次，彻底摆脱「浅色方块底座 + 默认线性图标」套娃。
 */
internal enum class BillioFeatureGlyph {
    LEDGER_BOOKS,
    ASSET_ACCOUNTS,
    RUNWAY,
    SCHEDULED_ACCOUNTING,
    AUTO_ACCOUNTING,
    CATEGORY_MANAGEMENT,
    DATA_MANAGEMENT,
    REFUND,
    CONSUMPTION_TIME,
    PRICE_TRACKING,
    SUBSCRIPTIONS,
    LIFECYCLE,
    FORECAST,
    LIVING_COST,
    ANNUAL_REPORT,
    NOTIFICATIONS,
    APPEARANCE,
    FEEDBACK,
    PRIVACY,
    ABOUT,
    WECHAT_PAY,
    ALIPAY_PAY,
    DIAGNOSTIC_SCAN,
    PENDING_INBOX,
    PERMISSION_SHIELD,
    IMPORT_EXPORT,
    SPARKLE_INSIGHT,
    ALERT_NOTICE,
    MONEY_FLOW,
    BUDGET
}

@Composable
internal fun BillioFeatureIcon(
    glyph: BillioFeatureGlyph,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    primaryColor: Color = Colors.IconStrokePrimary
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.65f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val thinStroke = Stroke(width = 1.4f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            BillioFeatureGlyph.LEDGER_BOOKS -> drawLedgerBooks(s, primaryColor, stroke)
            BillioFeatureGlyph.RUNWAY -> drawRunway(s, primaryColor, stroke)
            BillioFeatureGlyph.ASSET_ACCOUNTS -> drawAssetAccounts(s, primaryColor, stroke)
            BillioFeatureGlyph.SCHEDULED_ACCOUNTING -> drawScheduledAccounting(s, primaryColor, stroke, thinStroke)
            BillioFeatureGlyph.AUTO_ACCOUNTING -> drawAutoAccounting(s, primaryColor, stroke)
            BillioFeatureGlyph.CATEGORY_MANAGEMENT -> drawCategoryManagement(s, primaryColor, stroke)
            BillioFeatureGlyph.DATA_MANAGEMENT -> drawDataManagement(s, primaryColor, stroke)
            BillioFeatureGlyph.REFUND -> drawRefund(s, primaryColor, stroke)
            BillioFeatureGlyph.CONSUMPTION_TIME -> drawConsumptionTime(s, primaryColor, stroke)
            BillioFeatureGlyph.PRICE_TRACKING -> drawPriceTracking(s, primaryColor, stroke)
            BillioFeatureGlyph.SUBSCRIPTIONS -> drawSubscriptions(s, primaryColor, stroke)
            BillioFeatureGlyph.LIFECYCLE -> drawLifecycle(s, primaryColor, stroke)
            BillioFeatureGlyph.FORECAST -> drawForecast(s, primaryColor, stroke)
            BillioFeatureGlyph.LIVING_COST -> drawLivingCost(s, primaryColor, stroke)
            BillioFeatureGlyph.ANNUAL_REPORT -> drawAnnualReport(s, primaryColor, stroke)
            BillioFeatureGlyph.NOTIFICATIONS -> drawNotifications(s, primaryColor, stroke)
            BillioFeatureGlyph.APPEARANCE -> drawAppearance(s, primaryColor, stroke)
            BillioFeatureGlyph.FEEDBACK -> drawFeedback(s, primaryColor, stroke)
            BillioFeatureGlyph.PRIVACY -> drawPrivacy(s, primaryColor, stroke)
            BillioFeatureGlyph.ABOUT -> drawAbout(s, primaryColor, stroke)
            BillioFeatureGlyph.WECHAT_PAY -> drawWechatPay(s, primaryColor, stroke)
            BillioFeatureGlyph.ALIPAY_PAY -> drawAlipayPay(s, primaryColor, stroke)
            BillioFeatureGlyph.DIAGNOSTIC_SCAN -> drawDiagnosticScan(s, primaryColor, stroke)
            BillioFeatureGlyph.PENDING_INBOX -> drawPendingInbox(s, primaryColor, stroke)
            BillioFeatureGlyph.PERMISSION_SHIELD -> drawPermissionShield(s, primaryColor, stroke)
            BillioFeatureGlyph.IMPORT_EXPORT -> drawImportExport(s, primaryColor, stroke)
            BillioFeatureGlyph.SPARKLE_INSIGHT -> drawSparkleInsight(s, primaryColor, stroke)
            BillioFeatureGlyph.ALERT_NOTICE -> drawAlertNotice(s, primaryColor, stroke)
            BillioFeatureGlyph.BUDGET -> {
                val center = Offset(12 * s, 12 * s)
                drawCircle(primaryColor, 9 * s, center, style = stroke)
                drawArc(primaryColor, 195f, 150f, false, Offset(6 * s, 6 * s), Size(12 * s, 12 * s), style = thinStroke)
                drawLine(primaryColor, Offset(12 * s, 14 * s), Offset(15 * s, 10 * s), stroke.width, StrokeCap.Round)
                drawCircle(primaryColor, 1.6f * s, Offset(12 * s, 14 * s))
            }
            BillioFeatureGlyph.MONEY_FLOW -> drawMoneyFlow(s, primaryColor, stroke)
        }
    }
}

private fun DrawScope.drawLedgerBooks(s: Float, ink: Color, stroke: Stroke) {
    // 书脊柔和暖金面层
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(4.5f * s, 3.5f * s),
        size = Size(4.3f * s, 17f * s),
        cornerRadius = CornerRadius(2.2f * s, 2.2f * s)
    )
    // 顶部书签丝带
    val bookmark = Path().apply {
        moveTo(14f * s, 3.5f * s)
        lineTo(14f * s, 9.5f * s)
        lineTo(16f * s, 8f * s)
        lineTo(18f * s, 9.5f * s)
        lineTo(18f * s, 3.5f * s)
        close()
    }
    drawPath(bookmark, Colors.IconToneGoldFill, style = Fill)
    // 精装账本主轮廓
    drawRoundRect(
        color = ink,
        topLeft = Offset(4.5f * s, 3.5f * s),
        size = Size(15f * s, 17f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s),
        style = stroke
    )
    drawLine(ink, Offset(8.8f * s, 3.5f * s), Offset(8.8f * s, 20.5f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(11.8f * s, 13.5f * s), Offset(16.6f * s, 13.5f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(11.8f * s, 16.5f * s), Offset(15.2f * s, 16.5f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawRunway(s: Float, ink: Color, stroke: Stroke) {
    drawRoundRect(ink, Offset(2.2f * s, 6f * s), Size(17.5f * s, 12f * s),
        CornerRadius(3f * s), style = stroke)
    drawLine(ink, Offset(22f * s, 10.4f * s), Offset(22f * s, 13.6f * s), stroke.width, StrokeCap.Round)
    repeat(3) { i ->
        val x = (5.8f + i * 4.2f) * s
        drawLine(Colors.AccentYellow, Offset(x, 9.6f * s), Offset(x, 14.4f * s), 2.55f * s, StrokeCap.Round)
    }
}

private fun DrawScope.drawAssetAccounts(s: Float, ink: Color, stroke: Stroke) {
    // 后层错位卡面柔蓝层次
    drawRoundRect(
        color = Colors.IconToneBlueFill,
        topLeft = Offset(5.2f * s, 4.2f * s),
        size = Size(15.5f * s, 10.5f * s),
        cornerRadius = CornerRadius(2.8f * s, 2.8f * s)
    )
    // 前层主卡廓
    drawRoundRect(
        color = Colors.SheetSurface,
        topLeft = Offset(3.2f * s, 8f * s),
        size = Size(16.5f * s, 11.8f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(3.2f * s, 8f * s),
        size = Size(16.5f * s, 11.8f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s),
        style = stroke
    )
    // 顶部露出的后卡边线
    val backArc = Path().apply {
        moveTo(6.2f * s, 8f * s)
        lineTo(6.2f * s, 6.4f * s)
        quadraticTo(6.2f * s, 4.5f * s, 8.2f * s, 4.5f * s)
        lineTo(18.5f * s, 4.5f * s)
        quadraticTo(20.5f * s, 4.5f * s, 20.5f * s, 6.5f * s)
        lineTo(20.5f * s, 11.5f * s)
    }
    drawPath(backArc, Colors.IconToneBlueInk, style = stroke)
    // 芯片与卡尾纹路
    drawRoundRect(
        color = Colors.IconToneBlueFill,
        topLeft = Offset(6.2f * s, 11.4f * s),
        size = Size(4.2f * s, 3.2f * s),
        cornerRadius = CornerRadius(0.9f * s, 0.9f * s)
    )
    drawCircle(Colors.IconToneBlueInk, radius = 1.25f * s, center = Offset(15.8f * s, 15.8f * s))
    drawLine(ink, Offset(6.4f * s, 16.5f * s), Offset(10.8f * s, 16.5f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawScheduledAccounting(s: Float, ink: Color, stroke: Stroke, thin: Stroke) {
    // 精致日历顶栏暖金面层（彻底替代双箭头+浅黄方块）
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(3.5f * s, 5f * s),
        size = Size(14.5f * s, 4.4f * s),
        cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
    )
    // 日历主体轮廓（右下角留给时钟表盘）
    val cal = Path().apply {
        moveTo(18f * s, 10.6f * s)
        lineTo(18f * s, 7.6f * s)
        quadraticTo(18f * s, 5f * s, 15.4f * s, 5f * s)
        lineTo(6.1f * s, 5f * s)
        quadraticTo(3.5f * s, 5f * s, 3.5f * s, 7.6f * s)
        lineTo(3.5f * s, 16.4f * s)
        quadraticTo(3.5f * s, 19f * s, 6.1f * s, 19f * s)
        lineTo(10.5f * s, 19f * s)
    }
    drawPath(cal, ink, style = stroke)
    // 装订环与日期点阵
    drawLine(ink, Offset(7.4f * s, 3.2f * s), Offset(7.4f * s, 6.4f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(14.1f * s, 3.2f * s), Offset(14.1f * s, 6.4f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(3.6f * s, 9.4f * s), Offset(17.9f * s, 9.4f * s), strokeWidth = thin.width, cap = StrokeCap.Round)
    drawCircle(ink, radius = 1.05f * s, center = Offset(7.4f * s, 13f * s))
    drawCircle(ink, radius = 1.05f * s, center = Offset(7.4f * s, 16f * s))
    // 右下角嵌入式时钟循环表盘（精准表达周期与执行时间）
    val clockCenter = Offset(16.4f * s, 16.2f * s)
    drawCircle(Colors.SheetSurface, radius = 5.4f * s, center = clockCenter)
    drawCircle(Colors.IconToneGoldFill, radius = 4.5f * s, center = clockCenter)
    drawCircle(ink, radius = 4.6f * s, center = clockCenter, style = stroke)
    drawLine(ink, clockCenter, Offset(16.4f * s, 13.7f * s), strokeWidth = thin.width, cap = StrokeCap.Round)
    drawLine(ink, clockCenter, Offset(18.5f * s, 16.8f * s), strokeWidth = thin.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawAutoAccounting(s: Float, ink: Color, stroke: Stroke) {
    // 支付小票底座与右上角翡翠绿闪电捕获标志（彻底纠正趋势箭头的错误语义）
    drawRoundRect(
        color = Colors.IconToneGreenFill,
        topLeft = Offset(12.2f * s, 3.2f * s),
        size = Size(8.5f * s, 8.5f * s),
        cornerRadius = CornerRadius(4.25f * s, 4.25f * s)
    )
    val receipt = Path().apply {
        moveTo(11f * s, 4.5f * s)
        lineTo(6.6f * s, 4.5f * s)
        quadraticTo(4.4f * s, 4.5f * s, 4.4f * s, 6.7f * s)
        lineTo(4.4f * s, 19.6f * s)
        lineTo(7.4f * s, 18.1f * s)
        lineTo(10.4f * s, 19.6f * s)
        lineTo(13.4f * s, 18.1f * s)
        lineTo(16.4f * s, 19.6f * s)
        lineTo(16.4f * s, 13.4f * s)
    }
    drawPath(receipt, ink, style = stroke)
    drawLine(ink, Offset(7.6f * s, 10.6f * s), Offset(11.6f * s, 10.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(7.6f * s, 14f * s), Offset(13.2f * s, 14f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    // 右上角闪电捕获折线
    val bolt = Path().apply {
        moveTo(17.1f * s, 4.3f * s)
        lineTo(14.5f * s, 8.1f * s)
        lineTo(16.8f * s, 8.1f * s)
        lineTo(15.6f * s, 11.4f * s)
        lineTo(19.1f * s, 7.2f * s)
        lineTo(16.7f * s, 7.2f * s)
        close()
    }
    drawPath(bolt, Colors.IconToneGreenInk, style = Fill)
}

private fun DrawScope.drawCategoryManagement(s: Float, ink: Color, stroke: Stroke) {
    val gap = 1.8f * s
    val cell = 6.8f * s
    val cr = CornerRadius(2.1f * s, 2.1f * s)
    // 左上、左下、右下为精致圆角轮廓；右上为柔珊瑚实心高亮块
    drawRoundRect(ink, Offset(4.2f * s, 4.2f * s), Size(cell, cell), cr, style = stroke)
    drawRoundRect(Colors.IconToneCoralFill, Offset(4.2f * s + cell + gap, 4.2f * s), Size(cell, cell), cr)
    drawRoundRect(Colors.IconToneCoralInk, Offset(4.2f * s + cell + gap, 4.2f * s), Size(cell, cell), cr, style = stroke)
    drawRoundRect(ink, Offset(4.2f * s, 4.2f * s + cell + gap), Size(cell, cell), cr, style = stroke)
    drawRoundRect(ink, Offset(4.2f * s + cell + gap, 4.2f * s + cell + gap), Size(cell, cell), cr, style = stroke)
}

private fun DrawScope.drawDataManagement(s: Float, ink: Color, stroke: Stroke) {
    // 顶部椭圆盖柔蓝面层
    drawOval(Colors.IconToneBlueFill, Offset(4.8f * s, 4.2f * s), Size(14.4f * s, 5.2f * s))
    drawOval(ink, Offset(4.8f * s, 4.2f * s), Size(14.4f * s, 5.2f * s), style = stroke)
    // 两侧柱身
    drawLine(ink, Offset(4.8f * s, 6.8f * s), Offset(4.8f * s, 17.2f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(19.2f * s, 6.8f * s), Offset(19.2f * s, 17.2f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    // 中层与底弧
    val mid = Path().apply {
        moveTo(4.8f * s, 12f * s)
        cubicTo(4.8f * s, 14.8f * s, 19.2f * s, 14.8f * s, 19.2f * s, 12f * s)
    }
    val bottom = Path().apply {
        moveTo(4.8f * s, 17.2f * s)
        cubicTo(4.8f * s, 20f * s, 19.2f * s, 20f * s, 19.2f * s, 17.2f * s)
    }
    drawPath(mid, ink, style = stroke)
    drawPath(bottom, ink, style = stroke)
}

private fun DrawScope.drawRefund(s: Float, ink: Color, stroke: Stroke) {
    // 内圆柔绿芯面
    drawCircle(Colors.IconToneGreenFill, radius = 5.4f * s, center = Offset(12.8f * s, 13f * s))
    // 清晰回流弧箭
    val arc = Path().apply {
        moveTo(6.2f * s, 9.2f * s)
        lineTo(14.2f * s, 9.2f * s)
        cubicTo(19.2f * s, 9.2f * s, 19.2f * s, 17.4f * s, 14.2f * s, 17.4f * s)
        lineTo(8.5f * s, 17.4f * s)
    }
    drawPath(arc, ink, style = stroke)
    val head = Path().apply {
        moveTo(9.4f * s, 6f * s)
        lineTo(5.8f * s, 9.2f * s)
        lineTo(9.4f * s, 12.4f * s)
    }
    drawPath(head, Colors.IconToneGreenInk, style = stroke)
}

private fun DrawScope.drawConsumptionTime(s: Float, ink: Color, stroke: Stroke) {
    // 精致沙漏：上半柔和流沙面层 + 清晰对称轮廓
    val topSand = Path().apply {
        moveTo(7.4f * s, 6.2f * s)
        lineTo(16.6f * s, 6.2f * s)
        lineTo(12f * s, 11.4f * s)
        close()
    }
    drawPath(topSand, Colors.IconToneBlueFill, style = Fill)
    val glass = Path().apply {
        moveTo(6.5f * s, 4.2f * s)
        lineTo(17.5f * s, 4.2f * s)
        moveTo(6.5f * s, 19.8f * s)
        lineTo(17.5f * s, 19.8f * s)
        moveTo(7.4f * s, 4.2f * s)
        cubicTo(7.4f * s, 9.2f * s, 11.6f * s, 10.6f * s, 11.6f * s, 12f * s)
        cubicTo(11.6f * s, 13.4f * s, 7.4f * s, 14.8f * s, 7.4f * s, 19.8f * s)
        moveTo(16.6f * s, 4.2f * s)
        cubicTo(16.6f * s, 9.2f * s, 12.4f * s, 10.6f * s, 12.4f * s, 12f * s)
        cubicTo(12.4f * s, 13.4f * s, 16.6f * s, 14.8f * s, 16.6f * s, 19.8f * s)
    }
    drawPath(glass, ink, style = stroke)
    drawCircle(Colors.IconToneBlueInk, radius = 1.2f * s, center = Offset(12f * s, 17.2f * s))
}

private fun DrawScope.drawPriceTracking(s: Float, ink: Color, stroke: Stroke) {
    // 后层叠加价签柔琥珀实面
    val backTag = Path().apply {
        moveTo(10.5f * s, 4.2f * s)
        lineTo(19.6f * s, 13.3f * s)
        lineTo(14.3f * s, 18.6f * s)
        lineTo(6.2f * s, 10.5f * s)
        lineTo(6.2f * s, 4.2f * s)
        close()
    }
    drawPath(backTag, Colors.IconToneAmberFill, style = Fill)
    // 前层精致价签主轮廓
    val frontTag = Path().apply {
        moveTo(4.2f * s, 5.2f * s)
        lineTo(10.8f * s, 5.2f * s)
        lineTo(18.6f * s, 13f * s)
        quadraticTo(19.6f * s, 14f * s, 18.6f * s, 15f * s)
        lineTo(14f * s, 19.6f * s)
        quadraticTo(13f * s, 20.6f * s, 12f * s, 19.6f * s)
        lineTo(4.2f * s, 11.8f * s)
        close()
    }
    drawPath(frontTag, ink, style = stroke)
    drawCircle(Colors.IconToneAmberInk, radius = 1.35f * s, center = Offset(8.3f * s, 9.1f * s))
}

private fun DrawScope.drawSubscriptions(s: Float, ink: Color, stroke: Stroke) {
    // 柔紫实面卡片内芯 + 顶部装订 + 底部循环圆点
    drawRoundRect(
        color = Colors.IconToneVioletFill,
        topLeft = Offset(4.2f * s, 6.2f * s),
        size = Size(15.6f * s, 4.4f * s),
        cornerRadius = CornerRadius(2.4f * s, 2.4f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(4.2f * s, 6.2f * s),
        size = Size(15.6f * s, 13.8f * s),
        cornerRadius = CornerRadius(3f * s, 3f * s),
        style = stroke
    )
    drawLine(ink, Offset(8.5f * s, 3.8f * s), Offset(8.5f * s, 7.2f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(15.5f * s, 3.8f * s), Offset(15.5f * s, 7.2f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawCircle(Colors.IconToneVioletInk, radius = 1.35f * s, center = Offset(8.8f * s, 14.8f * s))
    drawCircle(Colors.IconToneVioletInk, radius = 1.35f * s, center = Offset(12f * s, 14.8f * s))
    drawCircle(Colors.IconToneVioletInk, radius = 1.35f * s, center = Offset(15.2f * s, 14.8f * s))
}

private fun DrawScope.drawLifecycle(s: Float, ink: Color, stroke: Stroke) {
    // 等距立方体：顶面柔金面层 + 利落三棱轮廓
    val topFace = Path().apply {
        moveTo(12f * s, 3.6f * s)
        lineTo(19.5f * s, 7.8f * s)
        lineTo(12f * s, 12f * s)
        lineTo(4.5f * s, 7.8f * s)
        close()
    }
    drawPath(topFace, Colors.IconToneGoldFill, style = Fill)
    val hex = Path().apply {
        moveTo(12f * s, 3.6f * s)
        lineTo(19.5f * s, 7.8f * s)
        lineTo(19.5f * s, 16.2f * s)
        lineTo(12f * s, 20.4f * s)
        lineTo(4.5f * s, 16.2f * s)
        lineTo(4.5f * s, 7.8f * s)
        close()
    }
    drawPath(hex, ink, style = stroke)
    drawLine(ink, Offset(4.5f * s, 7.8f * s), Offset(12f * s, 12f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(19.5f * s, 7.8f * s), Offset(12f * s, 12f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(12f * s, 12f * s), Offset(12f * s, 20.4f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawForecast(s: Float, ink: Color, stroke: Stroke) {
    val area = Path().apply {
        moveTo(3.8f * s, 17.5f * s)
        lineTo(9.2f * s, 12.2f * s)
        lineTo(13.2f * s, 14.6f * s)
        lineTo(19.4f * s, 7.2f * s)
        lineTo(19.4f * s, 19.2f * s)
        lineTo(3.8f * s, 19.2f * s)
        close()
    }
    drawPath(area, Colors.IconToneGreenFill, style = Fill)
    val line = Path().apply {
        moveTo(3.8f * s, 17.5f * s)
        lineTo(9.2f * s, 12.2f * s)
        lineTo(13.2f * s, 14.6f * s)
        lineTo(19.2f * s, 7.4f * s)
    }
    drawPath(line, ink, style = stroke)
    drawCircle(Colors.IconToneGreenInk, radius = 2.1f * s, center = Offset(19.2f * s, 7.4f * s))
    drawLine(ink, Offset(3.8f * s, 19.4f * s), Offset(20.2f * s, 19.4f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawLivingCost(s: Float, ink: Color, stroke: Stroke) {
    // 双弧比例透视环：主环墨色 + 右上柔紫高亮扇段
    val arcSize = Size(15.2f * s, 15.2f * s)
    val topLeft = Offset(4.4f * s, 4.4f * s)
    drawCircle(Colors.IconToneVioletFill, radius = 4.2f * s, center = Offset(12f * s, 12f * s))
    drawArc(
        color = ink,
        startAngle = 35f,
        sweepAngle = 215f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = 2.2f * s, cap = StrokeCap.Round)
    )
    drawArc(
        color = Colors.IconToneVioletInk,
        startAngle = -85f,
        sweepAngle = 95f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = 2.6f * s, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawAnnualReport(s: Float, ink: Color, stroke: Stroke) {
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(11.6f * s, 10.2f * s),
        size = Size(5.2f * s, 7.2f * s),
        cornerRadius = CornerRadius(1.2f * s, 1.2f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(4.8f * s, 3.6f * s),
        size = Size(14.4f * s, 16.8f * s),
        cornerRadius = CornerRadius(2.8f * s, 2.8f * s),
        style = stroke
    )
    drawLine(ink, Offset(8.2f * s, 8f * s), Offset(13.6f * s, 8f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(8.6f * s, 16.8f * s), Offset(8.6f * s, 13.5f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
    drawLine(ink, Offset(12f * s, 16.8f * s), Offset(12f * s, 11.4f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
    drawLine(Colors.IconToneGoldInk, Offset(15.4f * s, 16.8f * s), Offset(15.4f * s, 12.6f * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
}

private fun DrawScope.drawNotifications(s: Float, ink: Color, stroke: Stroke) {
    drawCircle(Colors.IconToneGoldFill, radius = 3.2f * s, center = Offset(17.5f * s, 6.8f * s))
    val bell = Path().apply {
        moveTo(16.8f * s, 12f * s)
        lineTo(17.8f * s, 16.2f * s)
        lineTo(5.6f * s, 16.2f * s)
        lineTo(6.8f * s, 10.6f * s)
        cubicTo(6.8f * s, 6.8f * s, 9.1f * s, 4.8f * s, 11.7f * s, 4.8f * s)
        cubicTo(12.6f * s, 4.8f * s, 13.4f * s, 5f * s, 14f * s, 5.4f * s)
    }
    drawPath(bell, ink, style = stroke)
    drawArc(
        color = ink,
        startAngle = 20f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(9.5f * s, 16.8f * s),
        size = Size(4.4f * s, 3f * s),
        style = stroke
    )
    drawCircle(Colors.IconToneGoldInk, radius = 1.7f * s, center = Offset(17.5f * s, 6.8f * s))
}

private fun DrawScope.drawAppearance(s: Float, ink: Color, stroke: Stroke) {
    drawCircle(Colors.IconToneGoldFill, radius = 5.4f * s, center = Offset(14.8f * s, 13.8f * s))
    drawCircle(ink, radius = 5.4f * s, center = Offset(9.6f * s, 10.2f * s), style = stroke)
    drawCircle(Colors.IconToneGoldInk, radius = 5.4f * s, center = Offset(14.8f * s, 13.8f * s), style = stroke)
}

private fun DrawScope.drawFeedback(s: Float, ink: Color, stroke: Stroke) {
    drawCircle(Colors.IconToneGreenFill, radius = 4.2f * s, center = Offset(8.5f * s, 12f * s))
    drawCircle(ink, radius = 2.6f * s, center = Offset(8.5f * s, 12f * s), style = stroke)
    drawArc(
        color = ink,
        startAngle = -50f,
        sweepAngle = 100f,
        useCenter = false,
        topLeft = Offset(8.8f * s, 7.2f * s),
        size = Size(7.4f * s, 9.6f * s),
        style = stroke
    )
    drawArc(
        color = Colors.IconToneGreenInk,
        startAngle = -52f,
        sweepAngle = 104f,
        useCenter = false,
        topLeft = Offset(10.8f * s, 4.6f * s),
        size = Size(9.4f * s, 14.8f * s),
        style = stroke
    )
}

private fun DrawScope.drawPrivacy(s: Float, ink: Color, stroke: Stroke) {
    val core = Path().apply {
        moveTo(12f * s, 5.2f * s)
        lineTo(17.5f * s, 7.5f * s)
        lineTo(17.5f * s, 12.2f * s)
        cubicTo(17.5f * s, 15.8f * s, 14.9f * s, 18.2f * s, 12f * s, 19.6f * s)
        close()
    }
    drawPath(core, Colors.IconToneBlueFill, style = Fill)
    val shield = Path().apply {
        moveTo(12f * s, 3.8f * s)
        lineTo(18.6f * s, 6.5f * s)
        lineTo(18.6f * s, 12.2f * s)
        cubicTo(18.6f * s, 16.3f * s, 15.6f * s, 19f * s, 12f * s, 20.4f * s)
        cubicTo(8.4f * s, 19f * s, 5.4f * s, 16.3f * s, 5.4f * s, 12.2f * s)
        lineTo(5.4f * s, 6.5f * s)
        close()
    }
    drawPath(shield, ink, style = stroke)
    drawCircle(Colors.IconToneBlueInk, radius = 1.6f * s, center = Offset(12f * s, 11.4f * s))
    drawLine(Colors.IconToneBlueInk, Offset(12f * s, 12.8f * s), Offset(12f * s, 15.2f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawAbout(s: Float, ink: Color, stroke: Stroke) {
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(4.5f * s, 4.2f * s),
        size = Size(15f * s, 15.6f * s),
        cornerRadius = CornerRadius(4.2f * s, 4.2f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(4.5f * s, 4.2f * s),
        size = Size(15f * s, 15.6f * s),
        cornerRadius = CornerRadius(4.2f * s, 4.2f * s),
        style = stroke
    )
    drawLine(ink, Offset(8.6f * s, 4.2f * s), Offset(8.6f * s, 19.8f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawCircle(ink, radius = 1.25f * s, center = Offset(12.6f * s, 11.5f * s))
    drawCircle(ink, radius = 1.25f * s, center = Offset(16.2f * s, 11.5f * s))
}

private fun DrawScope.drawMoneyFlow(s: Float, ink: Color, stroke: Stroke) {
    // 左上暖金票据面层 + 右下薄荷币圆，双色表达个人借还与商业待收双向流转
    drawRoundRect(
        color = Colors.IconToneGoldFill,
        topLeft = Offset(3.5f * s, 4.2f * s),
        size = Size(13.2f * s, 9.4f * s),
        cornerRadius = CornerRadius(2.6f * s, 2.6f * s)
    )
    drawCircle(
        color = Colors.IconToneGreenFill,
        radius = 4.6f * s,
        center = Offset(16.2f * s, 15.6f * s)
    )
    drawRoundRect(
        color = ink,
        topLeft = Offset(3.5f * s, 4.2f * s),
        size = Size(13.2f * s, 9.4f * s),
        cornerRadius = CornerRadius(2.6f * s, 2.6f * s),
        style = stroke
    )
    // 上方右向流转箭头（借出 / 应收）
    drawLine(ink, Offset(6.5f * s, 8.9f * s), Offset(13.3f * s, 8.9f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(11.3f * s, 6.9f * s), Offset(13.5f * s, 8.9f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(ink, Offset(11.3f * s, 10.9f * s), Offset(13.5f * s, 8.9f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    // 右下回流双弧与左向归还箭头
    drawCircle(
        color = Colors.SheetSurface,
        radius = 4.6f * s,
        center = Offset(16.2f * s, 15.6f * s)
    )
    drawCircle(
        color = Colors.IconToneGreenFill,
        radius = 4.4f * s,
        center = Offset(16.2f * s, 15.6f * s)
    )
    drawCircle(
        color = ink,
        radius = 4.6f * s,
        center = Offset(16.2f * s, 15.6f * s),
        style = stroke
    )
    drawLine(Colors.IconToneGreenInk, Offset(18.2f * s, 15.6f * s), Offset(14.1f * s, 15.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(Colors.IconToneGreenInk, Offset(15.7f * s, 14.0f * s), Offset(14.0f * s, 15.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(Colors.IconToneGreenInk, Offset(15.7f * s, 17.2f * s), Offset(14.0f * s, 15.6f * s), strokeWidth = stroke.width, cap = StrokeCap.Round)
}
