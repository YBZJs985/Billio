package com.foldledger.app.ui.forecast
import com.foldledger.app.ui.components.reserveHorizontalSwipe
import androidx.compose.runtime.saveable.rememberSaveable
import com.foldledger.app.ui.components.rememberPickerTick
import com.foldledger.app.ui.components.trendArea

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.data.cost.ForecastPoint
import com.foldledger.app.core.data.cost.ForecastResult
import com.foldledger.app.core.data.cost.exact
import com.foldledger.app.core.designsystem.BillioForecastTokens as F
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.LocalReduceMotion
import java.math.BigInteger
import kotlin.math.roundToInt

private data class ChartScale(val floor: BigInteger, val top: BigInteger, val ticks: List<BigInteger>) {
    fun fraction(value: BigInteger): Float = ((value - floor).toDouble() / (top - floor).toDouble()).toFloat()
}

private fun scaleFor(points: List<ForecastPoint>): ChartScale {
    val zero = BigInteger.ZERO
    val low = (points.minOfOrNull(ForecastPoint::low) ?: zero).min(zero)
    val high = (points.maxOfOrNull(ForecastPoint::high) ?: zero).max(100L.exact())
    val target = (high - low + 3L.exact()) / 4L.exact()
    val power = BigInteger.TEN.pow((target.toString().length - 1).coerceAtLeast(2))
    val step = listOf(1L, 2L, 3L, 5L, 10L).map { power * it.exact() }.first { it >= target }
    val floor = if (low.signum() < 0) (low - step + BigInteger.ONE) / step * step else zero
    val top = (high + step - BigInteger.ONE) / step * step
    return ChartScale(floor, top, generateSequence(floor) { it + step }.takeWhile { it <= top }.toList())
}

private fun tick(value: BigInteger): String {
    val yuan = value / 100L.exact()
    return when {
        yuan.abs() >= 10_000L.exact() -> {
            val thousands = yuan / 1000L.exact()
            val fraction = (thousands % 10L.exact()).abs()
            (if (thousands.signum() < 0) "−" else "") + (thousands.abs() / 10L.exact()) +
                (if (fraction.signum() == 0) "" else ".$fraction") + "万"
        }
        yuan.signum() != 0 && yuan % 1000L.exact() == BigInteger.ZERO -> "${yuan / 1000L.exact()}千"
        else -> yuan.toString()
    }
}

private data class RenderPoint(val day: Int, val value: Float, val low: Float, val high: Float, val step: Float) {
    fun mix(next: RenderPoint, fraction: Float): RenderPoint {
        fun interpolate(before: Float, after: Float) = before + (after - before) * fraction
        return next.copy(value = interpolate(value, next.value), low = interpolate(low, next.low),
            high = interpolate(high, next.high), step = interpolate(step, next.step))
    }
}

private fun ChartScale.render(point: ForecastPoint) = RenderPoint(point.day.dayOfMonth, fraction(point.value),
    fraction(point.low), fraction(point.high), (point.payment.toDouble() / (top - floor).toDouble()).toFloat())

private class ChartTransition(val scale: ChartScale, val actual: List<RenderPoint>, val future: List<RenderPoint>,
    val previousActual: Map<Int, RenderPoint>, val previousFuture: Map<Int, RenderPoint>, val entering: Boolean) {
    fun actualAt(fraction: Float) = if (entering || previousActual.isEmpty() || fraction >= 1f) actual
        else actual.map { (previousActual[it.day] ?: previousActual.values.last()).mix(it, fraction) }
    fun futureAt(fraction: Float) = if (entering || fraction >= 1f) future
        else future.map { (previousFuture[it.day] ?: previousFuture.values.lastOrNull() ?: actual.last()).mix(it, fraction) }
}

@Composable
internal fun ForecastChart(result: ForecastResult, selected: Int, onSelect: (Int) -> Unit, readout: String,
    modifier: Modifier = Modifier) {
    val count = result.month.lengthOfMonth()
    val lastSelectable = if (result.future.isEmpty()) result.asOf.dayOfMonth else count
    val reduced = LocalReduceMotion.current
    val targetScale = remember(result) { scaleFor(result.actual + result.future) }
    val target = remember(result) {
        ChartTransition(targetScale, result.actual.map(targetScale::render), result.future.map(targetScale::render),
            emptyMap(), emptyMap(), entering = true)
    }
    var scene by remember(result.month) { mutableStateOf(target) }
    var first by rememberSaveable(result.month) { mutableStateOf(true) }
    val motion = remember(result.month) { Animatable(if (reduced || !first) 1f else 0f) }
    LaunchedEffect(target, reduced) {
        val current = motion.value
        fun align(value: Float): Float {
            val previousScale = scene.scale
            val amount = previousScale.floor.toDouble() + (previousScale.top - previousScale.floor).toDouble() * value
            return ((amount - targetScale.floor.toDouble()) / (targetScale.top - targetScale.floor).toDouble()).toFloat()
        }
        fun remap(point: RenderPoint) = point.copy(value = align(point.value), low = align(point.low), high = align(point.high),
            step = align(point.step) - align(0f))
        if (reduced) {
            scene = target.copyWithoutEntry()
            motion.snapTo(1f)
        } else {
            val entering = first
            scene = if (entering) target else ChartTransition(targetScale, target.actual, target.future,
                scene.actualAt(current).associate { it.day to remap(it) }, scene.futureAt(current).associate { it.day to remap(it) }, false)
            motion.snapTo(0f)
            first = false
            motion.animateTo(1f, FoldLedgerMotion.settle(if (entering) FoldLedgerMotion.ForecastEnterMillis else FoldLedgerMotion.ForecastChangeMillis))
        }
        first = false
    }
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val picker by rememberUpdatedState(onSelect)
    val tick = rememberPickerTick()
    val daySelected by rememberUpdatedState(selected)
    val horizontalInset = 34.dp
    val endInset = 9.dp
    val style = TextStyle(color = F.Unit, fontSize = F.Axis, fontFeatureSettings = "tnum")
    Canvas(modifier
        .semantics {
            contentDescription = "累计消费曲线"
            stateDescription = readout
            progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 1f..lastSelectable.toFloat(), (lastSelectable - 2).coerceAtLeast(0))
            setProgress { onSelect(it.roundToInt().coerceIn(1, lastSelectable)); true }
        }
        .onKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
            val direction = when (it.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
            onSelect((selected + direction).coerceIn(1, lastSelectable))
            true
        }
        .focusable()
        .reserveHorizontalSwipe().pointerInput(count, lastSelectable) {
            fun pick(position: Float) {
                val span = (size.width - horizontalInset.toPx() - endInset.toPx()).coerceAtLeast(1f)
                val day = (1 + (position - horizontalInset.toPx()) / span * (count - 1)).roundToInt()
                picker(day.coerceIn(1, lastSelectable))
            }
            detectTapGestures { pick(it.x) }
        }
        .reserveHorizontalSwipe().pointerInput(count, lastSelectable) {
            var last = daySelected
            detectHorizontalDragGestures(onDragStart = { last = daySelected }) { change, _ ->
                val span = (size.width - horizontalInset.toPx() - endInset.toPx()).coerceAtLeast(1f)
                val day = (1 + (change.position.x - horizontalInset.toPx()) / span * (count - 1)).roundToInt()
                val next = day.coerceIn(1, lastSelectable)
                if (last != next) {
                    last = next
                    tick()
                    picker(next)
                }
            }
        }) {
        val left = horizontalInset.toPx()
        val right = size.width - endInset.toPx()
        val bottom = size.height - 21.dp.toPx()
        val top = 7.dp.toPx()
        if (right <= left || bottom <= top) return@Canvas
        fun x(day: Int) = left + (right - left) * (day - 1) / (count - 1)
        fun y(value: Float) = bottom - (bottom - top) * value
        val dashGrid = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
        for (axisValue in scene.scale.ticks) {
            val at = y(scene.scale.fraction(axisValue))
            drawLine(F.Grid, Offset(left, at), Offset(right, at), 1.dp.toPx(), pathEffect = dashGrid)
            val label = measurer.measure(tick(axisValue), style)
            drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, at - label.size.height / 2f))
        }
        for (day in listOf(1, 8, 15, 22, count)) {
            val label = measurer.measure("${day}日", style)
            drawText(label, topLeft = Offset((x(day) - label.size.width / 2f).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f)),
                bottom + 7.dp.toPx()))
        }
        val fraction = if (reduced) 1f else motion.value
        val actual = scene.actualAt(fraction)
        val future = scene.futureAt(fraction)
        val untilX = if (scene.entering) left + (right - left) * fraction else right
        val line = F.LineWidth.toPx()
        fun coordinates(points: List<RenderPoint>, value: (RenderPoint) -> Float, stepped: Boolean): List<Offset> =
            points.flatMap { point ->
                val to = Offset(x(point.day), y(value(point)))
                if (stepped && point.step > 0f) listOf(Offset(to.x, y(value(point) - point.step)), to) else listOf(to)
            }
        if (future.isNotEmpty()) {
            val cut = x(result.asOf.dayOfMonth)
            drawLine(F.Unit.copy(alpha = .56f), Offset(cut, top), Offset(cut, bottom), 1.dp.toPx(), pathEffect = dashGrid)
            val band = coordinates(future, RenderPoint::high, true) + coordinates(future, RenderPoint::low, true).asReversed()
            if (untilX > cut) clipRect(right = untilX + line) {
                drawPath(pathOf(band, closed = true), F.Band)
            }
        }
        val measured = coordinates(actual, RenderPoint::value, false)
        val projected = coordinates(future, RenderPoint::value, true)
        clipRect(right = untilX + line) {
            drawJoinedSeries(measured, projected, line, bottom)
        }
        val picked = if (selected <= result.asOf.dayOfMonth) actual.firstOrNull { it.day == selected }
            else future.firstOrNull { it.day == selected }
        if (picked != null && x(picked.day) <= untilX + line) {
            val dot = Offset(x(picked.day), y(picked.value))
            if (selected != result.asOf.dayOfMonth) drawLine(F.Unit.copy(alpha = .5f), Offset(dot.x, top), Offset(dot.x, bottom), 1.dp.toPx())
            drawCircle(F.MarkerSurface, 4.5.dp.toPx(), dot)
            drawCircle(if (selected <= result.asOf.dayOfMonth) F.Actual else F.Forecast, 4.5.dp.toPx(), dot, style = Stroke(2.dp.toPx()))
        }
    }
}

private fun ChartTransition.copyWithoutEntry() = ChartTransition(scale, actual, future, emptyMap(), emptyMap(), false)

private fun pathOf(points: List<Offset>, closed: Boolean = false): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points.first().x, points.first().y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
    if (closed) close()
}

private fun DrawScope.drawJoinedSeries(actual: List<Offset>, future: List<Offset>, width: Float, bottom: Float) {
    if (actual.isEmpty()) return
    // A single closed contour shares its gradient and baseline across the forecast boundary.
    trendArea(pathOf(actual + future), F.Actual, bottom, .28f)
    drawPath(pathOf(actual), F.Actual, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (future.isNotEmpty()) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        drawPath(pathOf(listOf(actual.last()) + future), F.Forecast,
            style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    }
    drawCircle(F.MarkerSurface, width * 1.5f, actual.last())
    drawCircle(F.Actual, width * 1.5f, actual.last(), style = Stroke(width * .75f))
}

@Composable
internal fun ForecastSparkline(result: ForecastResult, modifier: Modifier = Modifier) {
    val scale = remember(result) { scaleFor(result.actual + result.future) }
    Canvas(modifier) {
        val end = result.month.lengthOfMonth()
        fun at(point: ForecastPoint, amount: BigInteger = point.value) =
            Offset(3.dp.toPx() + (point.day.dayOfMonth - 1f) / (end - 1) * (size.width - 6.dp.toPx()),
                size.height - 3.dp.toPx() - scale.fraction(amount) * (size.height - 6.dp.toPx()))
        drawJoinedSeries(result.actual.map { at(it) }, result.future.flatMap {
            if (it.payment.signum() > 0) listOf(at(it, it.value - it.payment), at(it)) else listOf(at(it))
        }, 1.7.dp.toPx(), size.height)
    }
}
