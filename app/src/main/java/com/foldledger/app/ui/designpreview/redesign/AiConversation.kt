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
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as W
import com.foldledger.app.core.di.AppContainer
import com.foldledger.app.ui.ai.AgentAvatar
import com.foldledger.app.ui.ai.AgentAvatarState
import com.foldledger.app.ui.ai.AgentAvatarStaticFrame
import com.foldledger.app.ui.ai.drawBloubStaticFrame
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.focus.onFocusChanged
import com.foldledger.app.core.designsystem.ChatMetrics
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.settings.AiPane
import com.foldledger.app.ui.ledger.BillSummary
import java.time.*
import java.math.BigDecimal
import kotlinx.coroutines.flow.*

@Composable
private fun Modifier.chatInsets(split: Boolean): Modifier {
    val density = LocalDensity.current
    val nav = WindowInsets.navigationBars.getBottom(density)
    val keyboard = WindowInsets.ime.getBottom(density)
    // In landscape the measured pane already excludes the navigation area.
    return padding(bottom = with(density) { (maxOf(nav, keyboard) - if (split) nav else 0).toDp() })
}

@Composable
private fun SmallAction(icon: PreviewIconKey, label: String, action: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(RedesignTokens.SheetSurface)
        .clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
        Icon(previewIcon(icon),label,Modifier.size(19.dp),tint = Ink.ink)
    }
}

@Composable
internal fun SetupPage(f: Flight, split: Boolean) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize().background(Ink.canvas).pointerInput(Unit) { detectTapGestures { keyboard?.hide() } }.chatInsets(split)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = if (split) 18.dp else 14.dp, vertical = if (split) 12.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (split) 10.dp else 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SmallAction(PreviewIconKey.CHEVRON_LEFT,"返回对话") { f.setup = false }
            Text("Billio AI 与模型配置", Modifier.padding(start = 12.dp), color = Ink.ink,
                fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        AiPane(compact = split)
    }
}

@Composable
internal fun BillSheet(tx: PreviewTransaction, modifier: Modifier, close: () -> Unit) {
    val activeFlight = LocalFlight.current
    val date = tx.occurredAtEpochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.orEmpty()
    val globalIncomeVisible = LocalGlobalIncomeVisible.current
    var revealed by remember(tx.id) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { revealed = false }
    val locked = tx.type == TransactionType.INCOME && !tx.isRefundCredit && !globalIncomeVisible && !revealed
    val fraction = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val reduced = LocalReduceMotion.current
    LaunchedEffect(leaving) {
        val target = if (leaving) 0f else 1f
        if (reduced) fraction.snapTo(target) else fraction.animateTo(target,FoldLedgerMotion.flight())
        if (leaving) close()
    }
    Box(modifier.clipToBounds().testTag("ai_bill_sheet").graphicsLayer { alpha = fraction.value }
        .background(Ink.ball.copy(alpha=.18f)).clickable(interactionSource = null, indication = null) { leaving = true },
        contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.graphicsLayer { translationY = size.height * (1f - fraction.value) }
            .fillMaxWidth().clip(W.SheetTopShape).background(RedesignTokens.SheetSurface)
            .clickable(interactionSource = null, indication = null) { }
            .chatInsets(false).verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("账单详情",Modifier.weight(1f),fontWeight = FontWeight.Bold,fontSize = 18.sp,color = Ink.ink)
                SmallAction(PreviewIconKey.CLOSE,"关闭详情") { leaving = true }
            }
            if (locked) Link("查看此笔收入") { revealed = true }
            else BillSummary(tx,date + " " + tx.timeText) { updated ->
                val flight = activeFlight ?: return@BillSummary
                flight.detail = updated
                flight.chat.filter = flight.chat.filter?.map { group ->
                    group.copy(items = group.items.map { if (it.id == updated.id) updated else it })
                }
                flight.chat.iconRevision++
            }
        }
    }
}

@Composable
internal fun FilterBar(rows: List<PreviewDayGroup>, clear: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clip(ChatMetrics.bill).background(RedesignTokens.AccentYellowSoft)
        .clickable(onClick = clear).padding(horizontal=12.dp, vertical=6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(previewIcon(PreviewIconKey.FILTER),null,Modifier.size(16.dp),tint = Ink.ink)
        Text("匹配 " + rows.sumOf { it.items.size } + " 笔",Modifier.padding(start=8.dp).weight(1f),color=Ink.ink,fontSize=13.sp)
        Text("清除筛选",fontSize=13.sp,color=Ink.ink,fontWeight=FontWeight.Bold)
    }
}

@Composable
internal fun Conversation(f: Flight, container: AppContainer, split: Boolean) {
    val vm = f.chat
    val ai = container.billioAi
    val device by container.localModels.selected.collectAsState()
    val engineStatus by container.localModels.status.collectAsState()
    DisposableEffect(container) { onDispose { container.localModels.away() } }
    val day by ai.days.collectAsState(ai.date())
    val history = remember(vm.historyLimit) { ai.timeline(vm.historyLimit) }
    val groups by history.collectAsState(null)
    val today = day.toString()
    val todayRows = groups?.get(today).orEmpty()
    val showStream = todayRows.isNotEmpty() || vm.viewingPast || vm.pending != null || vm.busy || f.responding
    val rows = if (vm.viewingPast) groups?.values?.flatten().orEmpty() else todayRows
    val latest = rows.firstOrNull { it.role.equals("assistant",true) }
    val latestWrites = remember(rows) {
        buildMap<Long,Long> {
            for (reply in rows) if (reply.event in setOf("create","update","undo")) {
                for (id in reply.transactionIds) putIfAbsent(id,reply.id)
            }
        }
    }
    val list = rememberLazyListState()
    val reduce = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime.getBottom(LocalDensity.current)
    val avatarSnap by vm.avatar.snapshot.collectAsState()
    val isDark = FoldLedgerColors.isDark
    var stageOrigin by remember { mutableStateOf(Offset.Zero) }
    var stageBounds by remember { mutableStateOf(Rect.Zero) }
    var thinkingAnchor by remember { mutableStateOf<Rect?>(null) }
    var liveAvatarReady by remember { mutableStateOf(false) }
    var cloud by remember { mutableStateOf(false) }
    val reminders by remember(ai) { ai.reminders() }.collectAsState(emptyMap())
    LaunchedEffect(vm.open, f.setup) {
        if (vm.open && !f.setup) {
            vm.onUserInteract()
            vm.avatar.resumeTimers()
        } else {
            vm.avatar.suspendTimers()
        }
    }
    LaunchedEffect(vm.busy, vm.pending) {
        if (!vm.busy && vm.pending == null) {
            thinkingAnchor = null
            f.thinkingAnchor = null
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.distinctUntilChanged().collect { scrolling ->
            if (scrolling) vm.onUserInteract()
        }
    }
    LaunchedEffect(f.setup) {
        if (!f.setup) cloud = withContext(Dispatchers.IO) {
            try { container.aiVault.read().key.isNotBlank() } catch (_: Clarify) { false }
        }
    }
    LaunchedEffect(day) {
        if (vm.day != today) {
            vm.day = today
            vm.viewingPast = false
            vm.filter = null
            vm.welcome = null
            vm.pending = null
            vm.historyLimit = 100
        }
    }
    LaunchedEffect(day,groups != null,showStream) {
        if (groups == null) return@LaunchedEffect
        if (!showStream && vm.welcome == null) {
            vm.welcome = try { ai.welcome() } catch (e: CancellationException) { throw e } catch (_: Exception) {
                Welcome("今天买了啥？",listOf("今天花了多少","本月花了多少"))
            }
        }
        withFrameNanos { }
        f.ready = true
    }
    // Keyed reverse lists preserve the old anchor when Room prepends a reply.
    // Follow the committed ID, including button edits completed before the next frame.
    LaunchedEffect(latest?.id, ime, vm.busy, vm.pending) {
        if (showStream) list.scrollToItem(0)
    }
    LaunchedEffect(latest?.id) {
        val tx = f.detail ?: return@LaunchedEffect
        if (latest != null && latest.event in setOf("update", "undo") && tx.id in latest.transactionIds) {
            val current = container.cardRows(listOf(tx.id)).firstOrNull()?.items?.firstOrNull()
            if (f.detail?.id == tx.id) f.detail = current
        }
    }
    fun submit(text: String, manual: Boolean = false) {
        if (text.isBlank() || vm.busy || !vm.open || f.progress.value < 1f) return
        val request=java.util.UUID.randomUUID().toString()
        val initial = !showStream && !reduce
        if (initial) {
            f.firstRequest=request
            f.origin = f.anchors[Stop.WELCOME]
            f.responding = f.origin != null
        }
        if (!manual) vm.draft = ""
        vm.run(container,text,request) { send(text,manualCloud = manual,request=request) }
        scope.launch { list.scrollToItem(0) }
    }
    LaunchedEffect(f.responding) {
        if (f.responding) {
            f.answer.snapTo(0f)
            // Once the welcome surface has faded, never resurrect its logo for a slow response.
            val ready=withTimeoutOrNull(350) {
                snapshotFlow { f.anchors[Stop.AVATAR] ?: f.thinkingAnchor }.first { it!=null }
            }
            if (ready!=null) f.answer.animateTo(1f,FoldLedgerMotion.flight())
            f.responding = false
            f.firstRequest=null
            f.origin=null
        }
    }
    fun setup() {
        keyboard?.hide()
        f.detail = null
        f.setup = true
    }
    fun past() {
        vm.viewingPast = true
        vm.historyLimit += 100
    }
    val frame = Modifier.chatInsets(split)
    Column(Modifier.fillMaxSize().then(frame).padding(horizontal = if (split) 19.dp else 14.dp)
        .testTag("ai_chat"), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = 8.dp, bottom = if (split) 0.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            SmallAction(if (split) PreviewIconKey.CLOSE else PreviewIconKey.CHEVRON_LEFT,"退出对话") { f.close() }
            if (groups.orEmpty().keys.any { it != today } && !vm.viewingPast)
                Text("下拉查看历史记录",Modifier.clickable { past() }.padding(8.dp),color=Ink.label,fontSize=12.sp)
            SmallAction(PreviewIconKey.SETTINGS,"模型配置",::setup)
        }
        Box(
            Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().clipToBounds()
                .onGloballyPositioned { coords ->
                    stageOrigin = coords.positionInRoot()
                    stageBounds = Rect(coords.positionInRoot(), coords.size.toSize())
                },
            contentAlignment = Alignment.Center,
        ) {
            val welcome = vm.welcome
            val welcomeAvatarSize = if (ime > 0 && split) {
                BloubAvatarTokens.welcomeAvatarSplitImeSize
            } else if (ime > 0) {
                BloubAvatarTokens.welcomeAvatarImeSize
            } else {
                BloubAvatarTokens.welcomeAvatarSize
            }
            val transition by animateFloatAsState(if (showStream) 1f else 0f, FoldLedgerMotion.flight(),label="welcome")
            if (welcome != null && (!showStream || transition < 1f)) {
                val canPull = groups.orEmpty().keys.any { it != today }
                Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .fillMaxHeight(if (split || ime > 0) 1f else .85f).pointerInput(canPull) {
                    var distance = 0f
                    detectVerticalDragGestures(onDragStart = { distance=0f; vm.onUserInteract() }, onDragEnd = {
                        if (canPull && distance > 48.dp.toPx()) past()
                    }) { _, dy -> distance += dy }
                }.graphicsLayer { alpha = 1f-transition; translationY = -size.height * .16f * transition },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (ime>0) 9.dp else 18.dp,Alignment.CenterVertically)) {
                    Canvas(Modifier.size(welcomeAvatarSize).flightAnchor(Stop.WELCOME)) {
                        if (!f.moving && (!f.responding || f.anchors[Stop.AVATAR]==null) && !liveAvatarReady) {
                            drawBloubStaticFrame(state = avatarSnap.state, isDark = isDark)
                        }
                    }
                    Text(welcome.greeting, color=Ink.ink, fontSize=19.sp, fontWeight=FontWeight.SemiBold,
                        maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
                    val fade by animateFloatAsState(if (vm.draft.isBlank()) 1f else 0f,FoldLedgerMotion.flight(),label="prompts")
                    Row(Modifier.graphicsLayer { alpha = fade },horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        welcome.prompts.take(2).forEach { prompt ->
                            // Allow a long prompt to use the space its shorter neighbour leaves free.
                            val share = prompt.length + 2f // horizontal padding is about two glyphs
                            Text(prompt,Modifier.weight(share,fill=false).clip(CircleShape)
                                .background(if (split) Ink.canvas else RedesignTokens.SheetSurface)
                                .border(1.dp,Ink.outline,CircleShape).clickable(enabled=vm.draft.isBlank() && !showStream) {
                                    vm.onUserInteract()
                                    submit(prompt)
                                }
                                .padding(horizontal=12.dp,vertical=9.dp),maxLines=1,overflow=TextOverflow.Ellipsis,
                                fontSize=13.sp,lineHeight=18.sp,color=Ink.secondary)
                        }
                    }
                }
            }
            if (showStream) {
                val edge = if (split) ChatMetrics.panelFade else ChatMetrics.fadeHeight
                LazyColumn(Modifier.fillMaxSize().graphicsLayer { alpha = if (f.responding) transition else 1f },
                    state=list,reverseLayout=true,verticalArrangement=Arrangement.spacedBy(14.dp,Alignment.Bottom),
                    contentPadding=PaddingValues(top=edge + 6.dp, bottom=if (split) edge + 4.dp else 8.dp)) {
                    if (vm.busy || vm.pending != null) {
                        item("progress") {
                            val proposal = vm.pending
                            Row(
                                Modifier.fillMaxWidth().padding(vertical=6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    Modifier.size(BloubAvatarTokens.chatAvatarSize)
                                        .onGloballyPositioned { coords ->
                                            val bounds = Rect(coords.positionInRoot(), coords.size.toSize())
                                            val clipped = coords.boundsInRoot()
                                            val resolved = if (clipped.isEmpty || clipped.height < bounds.height * .96f) null else bounds
                                            thinkingAnchor = resolved
                                            f.thinkingAnchor = resolved
                                        }
                                ) {
                                    if (!f.moving && !f.responding && !liveAvatarReady) {
                                        AgentAvatarStaticFrame(
                                            state = avatarSnap.state,
                                            size = BloubAvatarTokens.chatAvatarSize,
                                            themeDark = isDark,
                                        )
                                    }
                                }
                                Column(Modifier.weight(1f).padding(top = 6.dp)) {
                                    Text(proposal?.text ?: engineStatus.takeIf { device!=null && it.isNotEmpty() } ?: "处理中…",
                                        color=Ink.secondary,fontSize=14.sp)
                                    if (proposal != null) Row {
                                        Link("取消") { vm.cancelPendingProposal() }
                                        Link("确认入账") {
                                            vm.run(container, vm.proposalText, proposal.id, isConfirmation = true) {
                                                confirm(proposal.id)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val id=vm.pending?.id ?: vm.sendingId
                        if(id!=null && rows.none { it.requestId==id && it.role.equals("user",true) }) {
                            item("outgoing-$id") { UserBubble(vm.pending?.let { vm.proposalText } ?: vm.sending) }
                        }
                    }
                    itemsIndexed(rows,key={_,m -> m.id}) { index,m ->
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
                            if (rows.getOrNull(index+1)?.day != m.day) {
                                val date = LocalDate.parse(m.day)
                                val prefix = if (m.day==today) "今天 · " else if (date.year!=day.year) date.year.toString()+"年" else ""
                                Text(prefix+date.monthValue+"月"+date.dayOfMonth+"日",Modifier.padding(vertical=12.dp),
                                    color=Ink.label,fontSize=12.sp)
                            }
                            if (m.role.equals("user",true)) {
                                UserBubble(m.text)
                            } else if(m.role.equals("assistant",true)) {
                                val last = m.id==latest?.id && !vm.busy && vm.pending==null
                                val original = rows.getOrNull(index+1)?.takeIf { it.requestId==m.requestId }?.text
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Avatar(
                                        f = f,
                                        active = last && (!f.responding || f.firstRequest==m.requestId),
                                        state = if (last) avatarSnap.state else AgentAvatarState.IDLE,
                                        isDark = isDark,
                                        hideForLiveWebGl = last && liveAvatarReady,
                                    )
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                                        Reply(f,container,m,latest?.id,reminders,latestWrites,split)
                                        if (shouldShowCloudPrompt(device, last, m, original)) {
                                            CloudPrompt(cloud) {
                                                if (cloud) submit(original!!,true) else setup()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (groups.orEmpty().keys.any { it != today } && !vm.viewingPast ||
                        rows.size >= vm.historyLimit) item("older") { Link("查看更早的记录",::past) }
                }
                // Draw only above the scrolling content. The flying logo lives outside this layer.
                val paper = if (split) RedesignTokens.SheetSurface else Ink.canvas
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(edge)
                    .background(Brush.verticalGradient(
                        0f to paper, .24f to paper.copy(alpha=.97f), .55f to paper.copy(alpha=.68f),
                        1f to paper.copy(alpha=0f)
                    )))
                if (split) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(edge)
                    .background(Brush.verticalGradient(
                        0f to paper.copy(alpha=0f), .45f to paper.copy(alpha=.68f), .76f to paper.copy(alpha=.97f), 1f to paper
                    )))
            }

            // Strictly ONE WebGL AgentAvatar instance outside LazyColumn; repositions to active slot and never recreates.
            val density = LocalDensity.current
            val edgeDp = if (split) ChatMetrics.panelFade else ChatMetrics.fadeHeight
            val topEdgePx = if (showStream) with(density) { edgeDp.toPx() } else 0f
            val bottomEdgePx = if (showStream && split) with(density) { edgeDp.toPx() } else 0f
            val rawAnchor = when {
                !showStream -> f.anchors[Stop.WELCOME]
                vm.busy || vm.pending != null -> thinkingAnchor
                else -> f.anchors[Stop.AVATAR]
            }
            val inStage = rawAnchor != null && !stageBounds.isEmpty &&
                rawAnchor.top >= stageBounds.top + topEdgePx - 1f &&
                rawAnchor.bottom <= stageBounds.bottom - bottomEdgePx + 1f &&
                rawAnchor.left >= stageBounds.left - 1f &&
                rawAnchor.right <= stageBounds.right + 1f
            val liveVisible = vm.open && !f.setup && !f.moving && !f.responding && inStage
            val liveSize = if (!showStream) welcomeAvatarSize else BloubAvatarTokens.chatAvatarSize
            val offsetX = if (rawAnchor != null) (rawAnchor.left - stageOrigin.x).roundToInt() else 0
            val offsetY = if (rawAnchor != null) (rawAnchor.top - stageOrigin.y).roundToInt() else 0
            AgentAvatar(
                state = avatarSnap.state,
                size = liveSize,
                gesture = avatarSnap.gesture,
                gestureSeq = avatarSnap.gestureSeq,
                follow = avatarSnap.follow,
                paused = !liveVisible,
                themeDark = isDark,
                onRenderStatus = { status ->
                    liveAvatarReady = (status == com.foldledger.app.ui.ai.BloubRenderStatus.READY)
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(offsetX, offsetY) }
                    .alpha(if (liveVisible) 1f else 0f),
            )
        }
        if (vm.error.isNotBlank()) Text(vm.error,Modifier.clickable { vm.error="" }.padding(8.dp),color=RedesignTokens.DangerRed,fontSize=13.sp)
        ChatComposer(f,split) { submit(vm.draft.trim()) }
    }
}

@Composable
internal fun ChatComposer(f: Flight, split: Boolean, send: () -> Unit) {
    val vm = f.chat
    var focused by remember { mutableStateOf(false) }
    val outline by animateColorAsState(if (focused) Ink.label else Ink.outline,
        animationSpec = FoldLedgerMotion.flight(), label = "composer focus")
    val surface = if (split) Modifier.clip(CircleShape).background(Ink.canvas)
        .border(1.dp,outline,CircleShape) else Modifier.foldLedgerNavContainer()
    Row(Modifier.widthIn(max=640.dp).fillMaxWidth().padding(top=8.dp,bottom=if (split) 18.dp else 10.dp)
        .then(surface).heightIn(min=ChatMetrics.inputHeight(split)).testTag("ai_composer")
        .padding(start=16.dp,end=ChatMetrics.sendInset),
        verticalAlignment=Alignment.CenterVertically) {
        BasicTextField(vm.draft,{ vm.draft=it.take(1000); vm.onUserInteract() },Modifier.weight(1f).testTag("ai_input")
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) vm.onUserInteract() }.semantics { contentDescription="记账或查账" }
            .padding(end=8.dp,top=6.dp,bottom=6.dp),maxLines=3,
            textStyle=TextStyle(color=Ink.ink,fontSize=15.sp,lineHeight=21.sp),cursorBrush=SolidColor(Ink.ink),
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={ send() }),
            decorationBox={ field ->
                Box {
                    if(vm.draft.isEmpty()) Text("记账或查账",color=Ink.label,fontSize=15.sp,lineHeight=21.sp)
                    field()
                }
            })
        SendBall(f,split,send)
    }
}

@Composable
private fun Modifier.replySurface(split: Boolean): Modifier =
    if (split) clip(ChatMetrics.reply).background(Ink.canvas)
    else foldLedgerControlShadow(ChatMetrics.bubbleRadius,RedesignTokens.SheetSurface)

@Composable
private fun CardAction(text: String, action: () -> Unit) {
    Box(Modifier.clip(CircleShape).clickable(role=Role.Button,onClick=action)
        .padding(vertical=4.dp), contentAlignment=Alignment.Center) {
        Text(text,Modifier.border(1.dp,Ink.outline,CircleShape).padding(horizontal=12.dp,vertical=5.dp),
            color=Ink.secondary,fontSize=12.sp,lineHeight=16.sp,fontWeight=FontWeight.Medium)
    }
}

@Composable
private fun UserBubble(text:String) {
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd) {
        Text(text,Modifier.fillMaxWidth(.87f).wrapContentWidth(Alignment.End)
            .clip(ChatMetrics.user).background(Ink.ball).padding(horizontal=16.dp,vertical=10.dp),
            color=Ink.thumb,fontSize=15.sp,lineHeight=22.sp)
    }
}

@Composable
private fun Avatar(
    f: Flight,
    active: Boolean,
    state: AgentAvatarState,
    isDark: Boolean,
    hideForLiveWebGl: Boolean = false,
) {
    Canvas(Modifier.size(BloubAvatarTokens.chatAvatarSize).flightAnchor(Stop.AVATAR,active)) {
        if ((!active || (!f.moving && !f.responding)) && !hideForLiveWebGl) {
            drawBloubStaticFrame(state = state, isDark = isDark)
        }
    }
}

@Composable
private fun Link(label: String, action: () -> Unit) {
    Text(label,Modifier.clip(W.ControlShape).clickable(role=Role.Button,onClick=action).padding(10.dp),
        color=Ink.ink,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
}

private val cloudIcon by lazy {
    buildUniformVector("cloud") { brush,width ->
        strokePath(brush,width) {
            moveTo(7f,18f); curveTo(1f,18f,1f,10f,6f,9f)
            curveTo(8f,2f,18f,4f,18f,10f); curveTo(23.5f,10f,23f,18f,18f,18f); close()
        }
    }
}

internal fun shouldShowCloudPrompt(device: String?, last: Boolean, message: ChatMessage, original: String?): Boolean =
    device == null && last && message.unrecognized && message.source != "cloud" && original != null

@Composable
private fun CloudPrompt(available: Boolean, action: () -> Unit) {
    Row(Modifier.foldLedgerCard().border(1.dp,Ink.outline,W.CardShape).clip(W.CardShape)
        .clickable(onClick=action).padding(12.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        Icon(if (available) cloudIcon else previewIcon(PreviewIconKey.SETTINGS),null,Modifier.size(17.dp),tint=Ink.ink)
        Text(if (available) "切换到云端模型回复" else "配置 API，使用云端模型回复",fontSize=13.sp,color=Ink.ink)
    }
}

@Composable
internal fun ReplyHeading(message: ChatMessage, summary: String, removed: Boolean) {
    val hasBubble = !removed && message.source!="local" && message.cardSummary.isNotEmpty() && message.text != summary
    if (hasBubble) {
        Text(message.text, color=Ink.ink, fontSize=15.sp, lineHeight=22.sp)
    }
    Text(summary, color=Ink.ink, fontSize=15.sp, lineHeight=22.sp,
        fontWeight=if (hasBubble) FontWeight.SemiBold else null)
}

@Composable
private fun Reply(f: Flight, container: AppContainer, m: ChatMessage, revision: Long?, reminders: Map<Long,Boolean>, latestWrites: Map<Long,Long>, split: Boolean) {
    val vm = f.chat
    val scope = rememberCoroutineScope()
    // Old versions may have persisted raw protocol alongside an unrelated card.
    if (Dsml.contains(m.text) || Dsml.contains(m.cardSummary)) {
        Text(Dsml.clean(m.text),color=Ink.ink,fontSize=15.sp,lineHeight=22.sp)
        return
    }
    val ids = m.transactionIds
    val groups by produceState<List<PreviewDayGroup>?>(null,m.id,revision,m.ids,vm.iconRevision) {
        value = if (ids.isEmpty()) emptyList() else try { container.cardRows(ids) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { vm.error="账单明细暂时无法加载。"; null }
    }
    val rows = remember(groups,ids) {
        val byId=groups.orEmpty().flatMap { it.items }.associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }
    val editable = m.event=="create" || m.event=="update"
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.replySurface(split).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val removed = editable && groups!=null && rows.isEmpty()
        val summary = when {
            removed -> "这笔账单已撤销或删除"
            m.cardSummary.isNotEmpty() && (m.source!="local" || rows.size==ids.size) -> m.cardSummary
            m.source!="local" && m.event=="create" && '\n' in m.text -> m.text
            m.event == "create" && rows.size > 1 -> "已记录 " + rows.size + " 笔"
            m.event == "create" && rows.size == 1 -> "已记录" + if (rows.first().type == TransactionType.INCOME) "收入" else "支出"
            else -> m.text
        }
        ReplyHeading(m, summary, removed)
        if (m.event == "query" && ids.any { (latestWrites[it] ?: 0) > m.id })
            Text("查询后账单有变动，明细以当前记录为准",color=Ink.label,fontSize=12.sp)
        if (editable && groups!=null && !removed && ids.size>rows.size)
            Text("其中 " + (ids.size-rows.size) + " 笔已撤销或删除",color=Ink.label,fontSize=12.sp)
        val dates = remember(groups) { groups.orEmpty().flatMap { group -> group.items.map { it.id to group.dateLabel } }.toMap() }
        var shown by remember { mutableIntStateOf(20) }
        rows.take(if (expanded) shown else 3).forEach { tx ->
            key(tx.id) {
                val card = if (split) Modifier.clip(ChatMetrics.bill).background(RedesignTokens.SheetSurface)
                    .border(1.dp,Ink.billBorder,ChatMetrics.bill).padding(horizontal=10.dp,vertical=6.dp)
                else Modifier
                Column(Modifier.fillMaxWidth().then(card)) {
                    if (!split) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.line))
                    Row(Modifier.fillMaxWidth().clickable { vm.onUserInteract(); f.detail=tx }.padding(vertical=5.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        com.foldledger.app.ui.ledger.TransactionIconBadge(tx, 30.dp)
                        Column(Modifier.weight(1f)) {
                            Text(tx.note.ifBlank { tx.subCategory ?: tx.primaryCategory },maxLines=1,overflow=TextOverflow.Ellipsis,
                                color=Ink.ink,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                            val date=dates[tx.id].orEmpty()
                            Text(date+" "+tx.timeText,color=Ink.label,fontSize=11.sp)
                        }
                        Text(money(tx.netMinor ?: tx.amountMinor),color=Ink.ink,fontWeight=FontWeight.Bold,fontSize=15.sp)
                    }
                    if (editable && latestWrites[tx.id] != m.id) {
                        Text("已微调",color=Ink.label,fontSize=12.sp)
                    } else if (editable && m.editStamps.any { it.startsWith(tx.id.toString()+":") }) {
                        var editing by remember { mutableStateOf(false) }
                        var value by remember(tx.amountMinor) { mutableStateOf(BigDecimal.valueOf(tx.amountMinor,2).toPlainString()) }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
                            if (editing) {
                                BasicTextField(value,{ value=it.take(16) },Modifier.weight(1f).semantics { contentDescription="修改金额" },
                                    singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                                    textStyle=TextStyle(color=Ink.ink,fontSize=16.sp))
                                Link("确定") {
                                    val amount=Amounts.parse(value)
                                    if (amount==null) vm.error="请核对金额。"
                                    else {
                                        vm.run(container,"微调金额") { changeCard(m.requestId,tx.id,amount) }
                                        editing=false
                                    }
                                }
                                Link("取消") { editing=false }
                            } else {
                                Text(tx.subCategory ?: tx.primaryCategory,Modifier.weight(1f),color=Ink.label,fontSize=12.sp)
                                CardAction("微调") { vm.onUserInteract(); editing=true }
                                CardAction("撤销") { vm.onUserInteract(); vm.run(container,"撤销这笔") { changeCard(m.requestId,tx.id,null) } }
                            }
                        }
                        }
                }
            }
        }
        if (expanded && shown < rows.size) Link("加载更多明细") { shown += 20 }
        if (rows.size>3) Link(if (expanded) "收起" else "查看 "+rows.size+" 笔明细") { expanded=!expanded }
        m.subscriptionId?.let { id ->
            val enabled=reminders[id]
            if (enabled!=null) Link(if (enabled) "✓ 已开启到期前提醒" else "到期前提醒我") {
                scope.launch {
                    try { container.billioAi.reminder(id,!enabled) }
                    catch (_: Exception) { vm.error="提醒未更新，请核对订阅。" }
                }
            }
        }
    }
}
