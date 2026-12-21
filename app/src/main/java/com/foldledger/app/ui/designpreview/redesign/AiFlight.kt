package com.foldledger.app.ui.designpreview.redesign

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.designsystem.AiPalette as Ink
import com.foldledger.app.core.designsystem.ChatMetrics
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as W
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.PredictiveBackHandler
import kotlin.math.*

internal enum class Stop { HOME, WELCOME, AVATAR, ENTRY, SEND, LEFT, RIGHT }
internal val LocalFlight = compositionLocalOf<Flight?> { null }

internal class Flight(val chat: ChatSession, open: Boolean) {
    val anchors = mutableStateMapOf<Stop, Rect>()
    val progress = Animatable(if (open) 1f else 0f)
    val answer = Animatable(0f)
    var origin by mutableStateOf<Rect?>(null)
    var firstRequest by mutableStateOf<String?>(null)
    var responding by mutableStateOf(false)
    var detail by mutableStateOf<PreviewTransaction?>(null)
    var setup get() = chat.setup
        set(value) { chat.setup = value }
    var ready by mutableStateOf(false)
    var afterClose: (() -> Unit)? = null
    var homeRadius by mutableStateOf(W.HeroRadius)
    val mounted get() = chat.open || progress.value > 0f
    val moving get() = progress.value > 0f && progress.value < 1f
    val hideHome get() = progress.value > 0f && anchors[Stop.HOME] != null
    val target get() = anchors[Stop.AVATAR] ?: anchors[Stop.WELCOME]
    fun enter() {
        if (chat.open) return
        afterClose = null
        chat.historyLimit = 100
        chat.viewingPast = false
        chat.welcome = null
        chat.open = true
    }
    fun close() {
        detail = null
        chat.open = false
        chat.filter = null
    }
    fun then(action: () -> Unit) {
        if (mounted) {
            afterClose = action
            close()
        } else action()
    }
}

@Composable
internal fun Modifier.flightAnchor(stop: Stop, enabled: Boolean = true): Modifier {
    val flight = LocalFlight.current ?: return this
    if (!enabled) return this
    val owner = remember(stop) { arrayOfNulls<Rect>(1) }
    DisposableEffect(flight, stop) {
        onDispose {
            if (flight.anchors[stop] === owner[0]) flight.anchors.remove(stop)
        }
    }
    return onGloballyPositioned { coordinates ->
        val bounds = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
        val clipped = coordinates.boundsInRoot()
        if (clipped.isEmpty || ((stop == Stop.HOME || stop == Stop.AVATAR) && clipped.height < bounds.height * .96f)) {
            if (flight.anchors[stop] === owner[0]) flight.anchors.remove(stop)
        } else {
            flight.anchors[stop] = bounds
            owner[0] = flight.anchors[stop]
        }
    }
}

internal fun arc(a: Rect, b: Rect, progress: Float): Rect {
    if (progress <= 0f) return a
    if (progress >= 1f) return b
    val mid = androidx.compose.ui.geometry.lerp(a,b,progress)
    return mid.translate(0f, -(a.center-b.center).getDistance() * .32f * progress * (1-progress))
}

private fun DrawScope.at(rect: Rect, block: DrawScope.() -> Unit) {
    withTransform({
        translate(rect.left, rect.top)
        scale(rect.width / 240f, rect.height / 240f, Offset.Zero)
    }) {
        // drawFriend scales its 240-unit artwork against DrawScope.size.
        inset(0f, 0f, size.width-240f, size.height-240f, block)
    }
}

// A 24-unit optical master shared by both docks and the flying button.
// The back leaves stop short of the face so the gaps remain open at small scales.
private object BillioMark {
    val back = Path().apply {
        moveTo(1.2f,15.6f)
        lineTo(.78f,9.5f)
        cubicTo(.47f,5.2f,2.9f,3.5f,7.1f,2.25f)
        cubicTo(10.5f,1.24f,14.55f,.14f,16.62f,.95f)
    }
    val middle = Path().apply {
        moveTo(3.44f,18.3f)
        lineTo(3.16f,11.1f)
        cubicTo(3f,7.1f,5.1f,5.2f,9.04f,4.37f)
        cubicTo(12.6f,3.6f,17.55f,2.51f,19.28f,3.22f)
    }
    private val page = Path().apply {
        moveTo(5.34f,12.85f)
        cubicTo(5.2f,8.92f,7.21f,7.14f,10.65f,6.57f)
        lineTo(17.94f,5.46f)
        cubicTo(21.86f,4.87f,24.09f,6.88f,23.88f,10.68f)
        lineTo(23.35f,16.95f)
        cubicTo(23.06f,20.65f,21.57f,22.51f,17.94f,22.93f)
        lineTo(11.48f,23.74f)
        cubicTo(7.96f,24.17f,5.79f,22.39f,5.64f,18.91f)
        close()
    }
    // Keep the capsule at 2.36 units and lighten the overlapping strokes of the wink to 2.0.
    private val eyes = Path().apply {
        addRoundRect(RoundRect(Rect(10.34f,11.31f,12.7f,15.34f), CornerRadius(1.18f)))
        moveTo(18.14f,10.46f)
        cubicTo(19.22f,9.62f,20.46f,11.18f,19.39f,12.02f)
        lineTo(17.84f,13.20f)
        lineTo(19.42f,13.78f)
        cubicTo(20.70f,14.27f,19.98f,16.15f,18.70f,15.67f)
        lineTo(15.44f,14.40f)
        cubicTo(14.67f,14.10f,14.54f,13.18f,15.17f,12.66f)
        close()
    }
    val face = Path.combine(PathOperation.Difference, page, eyes)
}

private fun DrawScope.ball(fraction: Float) {
    drawCircle(Ink.ball)
    if (fraction < 1f) {
        val unit = 1.dp.toPx()
        withTransform({
            translate(center.x - 12f * unit, center.y - 12f * unit)
            scale(unit, unit, Offset.Zero)
        }) {
            val edge = Stroke(1.15f, cap = StrokeCap.Round)
            val opacity = 1f - fraction
            drawPath(BillioMark.back, Ink.thumb, opacity * .48f, style = edge)
            drawPath(BillioMark.middle, Ink.thumb, opacity * .78f, style = edge)
            drawPath(BillioMark.face, Ink.thumb, opacity)
        }
    }
    if (fraction > 0f) {
        val half = 9.dp.toPx()
        val head = center - Offset(0f, half)
        val arrow = Path().apply {
            moveTo(center.x, center.y + half)
            lineTo(head.x, head.y)
            moveTo(head.x - half * .8f, center.y - half * .18f)
            lineTo(head.x, head.y)
            lineTo(head.x + half * .8f, center.y - half * .18f)
        }
        drawPath(arrow, Ink.thumb, fraction, style = Stroke(1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun AiEntry(size: Dp) {
    val f = LocalFlight.current ?: return
    Canvas(Modifier.size(size).flightAnchor(Stop.ENTRY).testTag("ai_entry")
        .clip(CircleShape).semantics { contentDescription = "Billio AI" }
        .clickable(enabled = !f.chat.open, role = Role.Button) { f.enter() }) {
        if (f.progress.value == 0f) ball(0f)
    }
}

@Composable
internal fun SendBall(f: Flight, split: Boolean, send: () -> Unit) {
    Canvas(Modifier.size(ChatMetrics.sendDiameter(split)).flightAnchor(Stop.SEND).testTag("ai_send").clip(CircleShape)
        .semantics { contentDescription = "发送" }.clickable(role = Role.Button, onClick = send)) {
        if (f.progress.value == 1f) ball(1f)
    }
}

private fun DrawScope.overlay(f: Flight, root: Offset) = translate(-root.x,-root.y) {
    val p = f.progress.value
    val anchor = f.anchors
    val entry = anchor[Stop.ENTRY]
    val send = anchor[Stop.SEND]
    val end = if (f.responding && f.origin != null) {
        anchor[Stop.AVATAR]?.let { arc(f.origin!!,it,f.answer.value) }
    } else f.target
    val home = anchor[Stop.HOME]
    if (f.moving) {
        val start = home ?: entry
        if (start != null && end != null) {
            val pos = arc(start,end,p)
            val visible = if (home == null) p else 1f
            if (visible > 0f) at(Rect(pos.center, pos.width * visible / 2f)) {
                val extra = 120f * p
                val radius = f.homeRadius.toPx() * 240f / pos.width
                val mask = Path().apply {
                    addRoundRect(RoundRect(Rect(-extra,-extra,240f+extra,240f+extra),
                        bottomRight = CornerRadius(radius,radius)))
                }
                clipPath(mask) { drawFriend(home = if (home == null) 0f else 1f-p) }
            }
        }
        if (entry != null && send != null) {
            val pos = androidx.compose.ui.geometry.lerp(entry,send,p)
            inset(pos.left,pos.top,size.width-pos.right,size.height-pos.bottom) { ball(p) }
        }
    } else if (p == 1f && f.responding) {
        val from = f.origin ?: return@translate
        val to = anchor[Stop.AVATAR] ?: return@translate
        at(arc(from,to,f.answer.value)) { drawFriend(home = 0f) }
    }
}

@Composable
internal fun Modifier.chatPanel(): Modifier =
    foldLedgerControlShadow(ChatMetrics.panelRadius, RedesignTokens.SheetSurface)
        .border(1.dp, Ink.panelBorder, ChatMetrics.panel)

@Composable
internal fun AiHost(container: AppContainer, dual: Boolean, home: Boolean, entryActive: Boolean, content: @Composable () -> Unit) {
    val chat = viewModel<ChatSession>()
    val f = remember(chat) { Flight(chat,chat.open) }
    val split = dual && home
    val reduce = LocalReduceMotion.current
    var root by remember { mutableStateOf(Offset.Zero) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(chat.open, home, entryActive) {
        if (entryActive && chat.open) f.close()
        if (chat.open) {
            snapshotFlow { f.ready && f.anchors[Stop.SEND] != null }.first { it }
        } else if (f.progress.value > 0f) {
            keyboard?.hide()
            withFrameNanos { }
            withFrameNanos { }
        }
        val to = if (chat.open) 1f else 0f
        if (reduce) f.progress.snapTo(to) else f.progress.animateTo(to,FoldLedgerMotion.flight())
        if (to == 0f) {
            f.ready = false
            f.responding = false
            f.setup = false
            val resume = f.afterClose
            f.afterClose = null
            resume?.invoke()
        }
    }
    CompositionLocalProvider(LocalFlight provides f) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionInRoot() }
            .drawWithContent { drawContent(); if (f.mounted && !f.setup) overlay(f,root) }) {
            content()
            if (f.mounted) {
                val right = f.anchors[Stop.RIGHT]
                val left = f.anchors[Stop.LEFT]
                if (!split || right != null) {
                    val frame = if (split) Modifier.inPane(right!!,root) else Modifier.fillMaxSize()
                    val surface = if (split) Modifier.chatPanel() else Modifier.clipToBounds().background(Ink.canvas)
                    Box(frame.graphicsLayer { alpha = f.progress.value }.then(surface)
                        .testTag("ai_panel").pointerInput(Unit) { detectTapGestures { keyboard?.hide() } }) {
                        Conversation(f,container,split)
                        if (f.setup) SetupPage(f,split)
                    }
                    val tx = f.detail
                    if (tx != null && (!split || left != null)) key(tx.id) {
                        BillSheet(tx,if (split) Modifier.inPane(left!!,root) else Modifier.fillMaxSize()) { f.detail = null }
                    }
                }
                PredictiveBackHandler(enabled = chat.open && f.detail == null && !f.setup) { events ->
                    try {
                        events.collect { event ->
                            if (!reduce) f.progress.snapTo(1f - FoldLedgerMotion.flightCurve.transform(event.progress) * .98f)
                        }
                        f.close()
                    } catch (cancel: CancellationException) {
                        if (chat.open && currentCoroutineContext().isActive) f.progress.animateTo(1f,FoldLedgerMotion.flight())
                        else throw cancel
                    }
                }
                BackHandler(enabled = f.detail != null || f.setup) {
                    if (f.detail != null) f.detail = null else f.setup = false
                }
            }
        }
    }
}

private fun Modifier.inPane(rect: Rect, root: Offset) = layout { measurable, constraints ->
    val child = measurable.measure(Constraints.fixed(rect.width.roundToInt(),rect.height.roundToInt()))
    layout(constraints.maxWidth,constraints.maxHeight) {
        child.place((rect.left-root.x).roundToInt(),(rect.top-root.y).roundToInt())
    }
}
