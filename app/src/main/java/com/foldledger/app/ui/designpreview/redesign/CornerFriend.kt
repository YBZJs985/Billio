package com.foldledger.app.ui.designpreview.redesign

import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.components.FoldLedgerMotion
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.foldledger.app.ui.components.LocalMonthPickerSelection
import com.foldledger.app.ui.components.LocalReduceMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun Modifier.monthSwipe(): Modifier {
    val month = LocalMonthPickerSelection.current ?: return this
    return pointerInput(month.selectedMonth) {
        var distance = 0f
        detectHorizontalDragGestures(onDragStart = { distance = 0f }, onDragEnd = {
            if (abs(distance) >= 38.dp.toPx()) {
                val target = month.selectedMonth.shift(if (distance < 0) 1 else -1)
                if (target.year in 1900..9999) month.onSelectMonth(target)
            }
        }) { change, dx -> change.consume(); distance += dx }
    }
}

@Composable
internal fun CornerFriend(compact: Boolean, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduced = LocalReduceMotion.current
    val squeeze by animateFloatAsState(if (pressed && !reduced) 1f else 0f,
        if (pressed) FoldLedgerMotion.settle<Float>(420) else FoldLedgerMotion.snappySpring<Float>(), label = "soft hold")
    val mood = remember { Animatable(0f) }
    val motion = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val blink = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var last by remember { mutableLongStateOf(0) }
    var hits by remember { mutableIntStateOf(0) }
    var response by remember { mutableStateOf<Job?>(null) }
    val flight = LocalFlight.current
    Canvas(modifier.size(if (compact) 74.dp else 82.dp)
        .flightAnchor(Stop.HOME)
        .testTag("hero_corner_mascot_logo")
        .clickable(source, indication = null, role = Role.Button, onClickLabel = "碰一碰 Billio") {
            val now = android.os.SystemClock.uptimeMillis()
            hits = if (now - last < 600) hits + 1 else 1
            last = now
            val n = hits
            val hide = n >= 9
            if (hide) hits = 0
            response?.cancel()
            response = scope.launch {

                launch {
                    blink.animateTo(1f, FoldLedgerMotion.settle(84))
                    blink.animateTo(0f, FoldLedgerMotion.settle(165))
                }
                if (reduced) return@launch
                launch {
                    mood.animateTo(if (n >= 5) -1f else if (n > 1) 1f else .45f, FoldLedgerMotion.settle(135))
                    kotlinx.coroutines.delay(if (hide) 380 else 160)
                    mood.animateTo(0f, FoldLedgerMotion.settle(460))
                }
                val direction = if (n % 2 == 0) 1f else -1f
                motion.animateTo(when {
                    hide -> Offset(105f, 130f)
                    n >= 5 -> Offset(16f * direction, 13f)
                    n >= 2 -> Offset(23f * direction, -22f)
                    else -> Offset(-12f, -12f)
                }, FoldLedgerMotion.settle(165))
                if (hide) {
                    kotlinx.coroutines.delay(280)
                    motion.animateTo(Offset(10f, 38f), FoldLedgerMotion.settle(280))
                    kotlinx.coroutines.delay(260)
                } else if (n in 2..4) motion.animateTo(Offset(-direction * 9f, -4f), FoldLedgerMotion.settle(130))
                motion.animateTo(Offset.Zero, FoldLedgerMotion.emphasizedSpring())
            }
        }) {
        if (flight?.hideHome != true) drawFriend(motion.value, mood.value, blink.value, squeeze)
    }
}

internal const val homeTilt = -13f

internal fun DrawScope.drawFriend(shift: Offset = Offset.Zero, feel: Float = 0f, shut: Float = 0f,
                                  squeeze: Float = 0f, home: Float = 1f) {
        val brown = FoldLedgerColors.friendInk
        val pivot = Offset(120f, 232f)
        withTransform({
            scale(size.width / 240f, size.height / 240f, Offset.Zero)
            translate(44f * home + shift.x, 56f * home + shift.y - 10f * (1f - home))
            rotate(homeTilt * home + shift.x.coerceIn(-22f, 22f) * .24f, Offset(120f, 120f))
            scale(1f + .09f * squeeze, 1f - .22f * squeeze, pivot)
        }) {
            fun sheet(x: Float, y: Float, hue: List<Color>) {
                val shape = Path().apply {
                    moveTo(x, y + 56)
                    cubicTo(x, y + 20, x + 20, y + 6, x + 54, y)
                    lineTo(x + 148, y - 12)
                    cubicTo(x + 181, y - 16, x + 192, y + 3, x + 188, y + 37)
                    lineTo(x + 177, y + 126)
                    quadraticTo(x + 172, y + 160, x + 130, y + 164)
                    lineTo(x + 40, y + 175)
                    quadraticTo(x, y + 177, x, y + 136)
                    close()
                }
                drawPath(shape, Brush.linearGradient(hue, Offset(x, y), Offset(x + 152, y + 154)))
                drawPath(shape, FoldLedgerColors.friendLight, style = Stroke(2f))
            }
            sheet(18f, 33f, FoldLedgerColors.friendLayers[0])
            sheet(28f, 51f, FoldLedgerColors.friendLayers[1])
            sheet(37f, 72f, FoldLedgerColors.friendLayers[2])
            fun curve(x: Float, y: Float, dx: Float, dy: Float, bow: Float, w: Float) {
                val line = Path().apply {
                    moveTo(x - dx, y - dy)
                    quadraticTo(x + dy * bow, y + dx * bow, x + dx, y + dy)
                }
                drawPath(line, brown, style = Stroke(w, cap = StrokeCap.Round))
            }
            val happy = feel.coerceAtLeast(0f)
            val annoyed = (-feel).coerceAtLeast(0f)
            val closed = maxOf(shut, happy * .82f, annoyed * .65f)
            curve(102f, 139f, closed * 10f, (1f - closed) * 12f, -happy, 17f - closed * 8f)
            val wink = 1f - maxOf(annoyed, happy * .87f)
            val eye = Path().apply {
                moveTo(174f, 132f - 10f * wink)
                quadraticTo(142f - 5f * wink, 132f - happy * 14f, 150f + 24f * wink, 132f + 10f * wink)
            }
            drawPath(eye, brown, style = Stroke(10f, cap = StrokeCap.Round))
            if (annoyed > .01f) {
                curve(103f, 118f, 10f, 6f, 0f, 5f * annoyed)
                curve(162f, 112f, 10f, -6f, 0f, 5f * annoyed)
            }
            if (abs(feel) > .01f) curve(131f, 163f, 13f * abs(feel), -1f, feel * 1.3f, 6f * abs(feel))
        }
}
