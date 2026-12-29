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
import com.foldledger.app.core.designsystem.BloubAvatarTokens
import com.foldledger.app.core.designsystem.ChatMetrics
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as W
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.ui.ai.AgentAvatarState
import com.foldledger.app.ui.ai.drawBloubCompactIcon
import com.foldledger.app.ui.ai.drawBloubStaticFrame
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
    var thinkingAnchor by mutableStateOf<Rect?>(null)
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
        if (clipped.isEmpty || ((stop == Stop.HOME || stop == Stop.AVATAR || stop == Stop.WELCOME) && clipped.height < bounds.height * .96f)) {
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

private fun DrawScope.ball(
    fraction: Float,
    state: AgentAvatarState = AgentAvatarState.IDLE,
    isDark: Boolean = FoldLedgerColors.isDark,
) {
    drawCircle(Ink.ball)
    val iconPx = minOf(BloubAvatarTokens.actionIconSize.toPx(), minOf(size.width, size.height) * 0.68f)
    val left = (size.width - iconPx) / 2f
    val top = (size.height - iconPx) / 2f
    inset(left, top, size.width - left - iconPx, size.height - top - iconPx) {
        drawBloubCompactIcon(
            isDark = isDark,
            state = state,
            sendIndicator = fraction >= 0.5f,
        )
    }
}

@Composable
internal fun AiEntry(size: Dp) {
    val f = LocalFlight.current ?: return
    val isDark = FoldLedgerColors.isDark
    Canvas(Modifier.size(size).flightAnchor(Stop.ENTRY).testTag("ai_entry")
        .clip(CircleShape).semantics { contentDescription = "Billio AI" }
        .clickable(enabled = !f.chat.open, role = Role.Button) {
            f.chat.onUserInteract()
            f.enter()
        }) {
        if (f.progress.value == 0f) ball(0f, AgentAvatarState.IDLE, isDark)
    }
}

@Composable
internal fun SendBall(f: Flight, split: Boolean, send: () -> Unit) {
    val avatarState by f.chat.avatar.snapshot.collectAsState()
    val isDark = FoldLedgerColors.isDark
    Canvas(Modifier.size(ChatMetrics.sendDiameter(split)).flightAnchor(Stop.SEND).testTag("ai_send").clip(CircleShape)
        .semantics { contentDescription = "发送" }.clickable(role = Role.Button, onClick = send)) {
        if (f.progress.value == 1f) ball(1f, avatarState.state, isDark)
    }
}

private fun DrawScope.overlay(f: Flight, root: Offset) = translate(-root.x,-root.y) {
    val p = f.progress.value
    val anchor = f.anchors
    val entry = anchor[Stop.ENTRY]
    val send = anchor[Stop.SEND]
    val end = if (f.responding && f.origin != null) {
        (anchor[Stop.AVATAR] ?: f.thinkingAnchor)?.let { arc(f.origin!!, it, f.answer.value) }
    } else f.target
    val home = anchor[Stop.HOME]
    val state = f.chat.avatar.snapshot.value.state
    val isDark = FoldLedgerColors.isDark
    if (f.moving) {
        val start = home ?: entry
        if (start != null && end != null) {
            val pos = arc(start,end,p)
            val visible = if (home == null) 0.55f + 0.45f * p else 1f
            if (visible > 0f) at(Rect(pos.center, pos.width * visible / 2f)) {
                val extra = 120f * p
                val radius = f.homeRadius.toPx() * 240f / pos.width
                val mask = Path().apply {
                    addRoundRect(RoundRect(Rect(-extra,-extra,240f+extra,240f+extra),
                        bottomRight = CornerRadius(radius,radius)))
                }
                clipPath(mask) { drawBloubStaticFrame(state = state, isDark = isDark) }
            }
        }
        if (entry != null && send != null) {
            val pos = androidx.compose.ui.geometry.lerp(entry,send,p)
            inset(pos.left,pos.top,size.width-pos.right,size.height-pos.bottom) { ball(p, state, isDark) }
        }
    } else if (p == 1f && f.responding) {
        val from = f.origin ?: return@translate
        val to = anchor[Stop.AVATAR] ?: f.thinkingAnchor ?: return@translate
        at(arc(from,to,f.answer.value)) { drawBloubStaticFrame(state = state, isDark = isDark) }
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
