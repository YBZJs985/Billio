package com.foldledger.app.ui.insights

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.foldledger.app.R
import com.foldledger.app.core.data.AnnualReport
import com.foldledger.app.core.data.annual.AnnualPosterConfig
import com.foldledger.app.core.data.annual.AnnualPosterThemeMode
import com.foldledger.app.core.designsystem.AnnualPosterPalettes
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.ReportPoint
import com.foldledger.app.ui.insights.poster.AnnualPosterRenderer
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class AnnualReportFileProvider : FileProvider()

internal data class AnnualShareData(
    val year: Int,
    val billCount: Int,
    val paidPeriods: Int,
    val trackedItems: Int,
    val priceGroups: Int,
    val netExpense: Long?,
    val normalIncome: Long?,
    val actualDaily: Long?,
    val workTime: String?,
    val subscriptionPaid: Long?,
    val monthlyPoints: List<ReportPoint> = emptyList()
)

internal fun AnnualReport.shareData() = AnnualShareData(year, history.visibleBills, history.subscriptions.size,
    items.sampledItems, comparablePrices.size,
    ledger.totals.expense.takeIf { history.visibleBills > 0 }, ledger.totals.income.takeIf { history.visibleBills > 0 },
    costs.actualDailyMinor.takeIf { it > 0L && history.visibleBills > 0 },
    workMinutes?.takeIf { history.visibleBills > 0 }?.let(::workTimeLabel),
    paidSubscriptionMinor.takeIf { history.subscriptions.isNotEmpty() },
    ledger.points.takeIf { history.visibleBills > 0 }.orEmpty())

internal data class ReportImageSection(val title: String, val lines: List<String>)

internal fun annualImageSections(data: AnnualShareData, hide: Boolean): List<ReportImageSection> {
    val ledger = if (hide) listOf("${data.billCount} 笔计入账本") else listOfNotNull(
        data.netExpense?.let { "净消费 ${MoneyFormatter.formatDisplay(it)}" },
        data.normalIncome?.let { "正常收入 ${MoneyFormatter.formatDisplay(it)}" }
    )
    val living = if (hide) emptyList() else listOfNotNull(
        data.actualDaily?.let { "实际日均 ${MoneyFormatter.formatDisplay(it)}" },
        data.workTime?.let { "对应工作时间 $it" }
    )
    val subscriptions = listOf("${data.paidPeriods} 个实付期次 · ${data.trackedItems} 项物品记录") +
        listOfNotNull(data.subscriptionPaid?.takeUnless { hide }?.let { "续费实付 ${MoneyFormatter.formatDisplay(it)}" })
    return buildList {
        if (data.billCount > 0) add(ReportImageSection("年度收支", ledger))
        if (living.isNotEmpty()) add(ReportImageSection("日常成本与工作时间", living))
        if (data.paidPeriods > 0 || data.trackedItems > 0) add(ReportImageSection("持续付款与物品", subscriptions))
    }
}

internal fun renderAnnualImage(context: Context, data: AnnualShareData, hide: Boolean): Bitmap {
    val sections = annualImageSections(data, hide)
    val width = 900
    val chartPoints = if (hide) emptyList() else data.monthlyPoints
    val chartHeight = if (chartPoints.isEmpty()) 0 else 218
    val height = if (hide) 1240 else (620 + chartHeight + sections.size * 184).coerceAtLeast(1100)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val strong = Typeface.create("sans-serif", Typeface.BOLD)
    val regular = Typeface.create("sans-serif", Typeface.NORMAL)

    fun text(value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        paint.color = color
        paint.typeface = if (bold) strong else regular
        paint.textSize = size
        val widthLimit = (width - x - 44f).coerceAtMost(752f)
        val measured = paint.measureText(value)
        if (measured > widthLimit) paint.textSize = size * widthLimit / measured
        canvas.drawText(value, x, y, paint)
    }

    // 固定使用浅色专版高对比墨色，彻底杜绝深色模式下动态读取 FoldLedgerColors 导致亮黄底写白字
    val light = AnnualPosterPalettes.Light
    val ink = light.primaryInk
    val muted = light.secondaryInk
    val yellow = light.accentGold
    val paper = light.cardSurface
    fun art(resource: Int, left: Float, top: Float, side: Float) {
        val asset = BitmapFactory.decodeResource(context.resources, resource) ?: return
        canvas.drawBitmap(asset, null, RectF(left, top, left + side, top + side), Paint(Paint.FILTER_BITMAP_FLAG))
        asset.recycle()
    }
    canvas.drawColor(yellow)
    text("Billio", 52f, 82f, 52f, ink, true)
    text("年度消费报告", 610f, 79f, 38f, ink, true)
    text(data.year.toString(), 35f, 302f, 210f, ink, true)
    canvas.save()
    canvas.rotate(12f, 717f, 250f)
    art(R.drawable.ic_app_logo, 580f, 108f, 276f)
    canvas.restore()
    paint.color = ink
    canvas.drawRoundRect(RectF(0f, 370f, 900f, height - 80f), 54f, 54f, paint)
    if (hide) {
        val counts = listOf(
            Triple(data.billCount, "笔账单", R.drawable.ic_cat_book),
            Triple(data.trackedItems, "项物品记录", R.drawable.ic_cat_digital),
            Triple(data.paidPeriods, "个实付期次", R.drawable.ic_cat_coffee),
        ).filter { it.first > 0 }
        counts.forEachIndexed { i, (count, unit, asset) ->
            val band = 760f / counts.size
            val cy = 385f + (i + .5f) * band
            val side = (band * .91f).coerceAtMost(330f)
            val odd = i % 2 == 1
            val x = if (odd) 410f else 64f
            if (i > 0) {
                paint.color = muted
                canvas.drawRect(64f, cy - band / 2, 836f, cy - band / 2 + 2f, paint)
            }
            art(asset, if (odd) 65f else 835f - side, cy - side / 2, side)
            text(count.toString(), x, cy + 12f, minOf(106f, 600f / count.toString().length), yellow, true)
            text(unit, x + 3f, cy + 60f, 34f, paper, true)
        }
        text("BILLIO    /    ${data.year}", 58f, height - 27f, 26f, ink, true)
        return bitmap
    }
    if (data.billCount > 0) {
        text("${data.billCount} 笔记录", 60f, 473f, 68f, yellow, true)
    } else text("年度回顾", 60f, 473f, 68f, yellow, true)
    art(R.drawable.ic_cat_coffee, 670f, 344f, 182f)
    canvas.save()
    canvas.translate(0f, 190f)
    if (chartPoints.isNotEmpty()) {
        paint.color = paper
        canvas.drawRoundRect(RectF(56f, 335f, 844f, 535f), 28f, 28f, paint)
        text("每月收支 · 净消费（黄）/ 正常收入（灰）", 82f, 377f, 25f, muted, true)
        val high = chartPoints.maxOf { maxOf(it.expense, it.income) }.coerceAtLeast(1L)
        chartPoints.forEachIndexed { index, point ->
            val x = 93f + index * 62f
            paint.color = yellow
            val expenseHeight = (83 * (point.expense.toDouble() / high)).coerceAtLeast(0.0).toFloat()
            canvas.drawRoundRect(RectF(x, 490f - expenseHeight, x + 12f, 490f), 3f, 3f, paint)
            paint.color = muted
            val incomeHeight = (83 * (point.income.toDouble() / high)).coerceAtLeast(0.0).toFloat()
            canvas.drawRoundRect(RectF(x + 16f, 490f - incomeHeight, x + 28f, 490f), 3f, 3f, paint)
            text(point.start.monthValue.toString(), x + 3f, 514f, 17f, muted)
        }
    }
    sections.forEachIndexed { index, section ->
        val top = 345f + chartHeight + index * 184f
        paint.color = muted
        canvas.drawRect(60f, top, 840f, top + 2f, paint)
        text("0${index+1}    /    ${section.title}", 60f, top + 48f, 27f, yellow, true)
        section.lines.forEachIndexed { row, line ->
            text(line, 60f, top + 106f + row * 45f, if (row == 0) 42f else 33f, paper, row == 0)
        }
    }
    canvas.restore()
    if (sections.isEmpty()) text("暂无可用的报告数据", 58f, 610f, 32f, paper)
    text("BILLIO    /    ${data.year}", 58f, height - 27f, 26f, ink, true)
    return bitmap
}

internal fun prepareAnnualShare(context: Context, bitmap: Bitmap, year: Int): Intent {
    val directory = File(context.cacheDir, "annual-reports")
    check(directory.isDirectory || directory.mkdirs())
    val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(12)
    directory.listFiles()?.filter { it.isFile && it.extension == "png" }?.sortedByDescending { it.lastModified() }
        ?.forEachIndexed { index, image -> if (index >= 5 || image.lastModified() < cutoff) image.delete() }
    val target = File(directory, "Billio-$year-${UUID.randomUUID()}.png")
    try {
        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.annual-report", target)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("Billio 年度消费报告", uri) }
        return Intent.createChooser(send, "分享年度报告")
    } catch (failure: Exception) {
        target.delete()
        throw failure
    }
}
