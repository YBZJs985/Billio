package com.foldledger.app.core.data.autoaccounting

import android.Manifest
import android.annotation.SuppressLint
import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.asAndroidBitmap
import com.foldledger.app.core.designsystem.CategoryIconAssetLoader
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.MainActivity
import com.foldledger.app.R
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.autoaccounting.PaymentOverlayWindow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

open class PaymentAccessibilityService : AccessibilityService() {
    private val container get() = (application as FoldLedgerApplication).appContainer
    private val diagnostics get() = container.paymentDiagnostics
    private val overlay by lazy { PaymentOverlayWindow(this, diagnostics, container.autoAccounting) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gate = PaymentEventGate()
    private val rescan = TransferRescan()
    private val probe = TransferDetailProbe()
    private val inbox = ReceiptInbox()
    private var lastEventCheck: Pair<ReceiptVisit, String>? = null
    private var probeJob: Job? = null
    private var lastProbe: TransferDetailProbe.Target? = null
    private var enabled: Set<PaymentSource>? = null
    private var lastMode: AutoAccountingMode? = null
    private var incompleteVisit: Pair<ReceiptVisit, Long>? = null
    private var settingsWatch: Job? = null
    private var retry: Job? = null
    private var retryVisit: ReceiptVisit? = null
    private var displayWatch: Job? = null
    private var checkoutWatch: Job? = null
    private var liveOverlay: ReceiptVisit? = null
    private var liveOverlayMissingMerchant: Boolean = false
    private val queuedPresentationIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
    private data class CheckoutMerchantCache(val attempt: Long, val merchant: String, val at: Long)
    private var cachedCheckoutMerchant: CheckoutMerchantCache? = null
    private var lastCheckoutMerchantRead = 0L
    private var lastEventErrorLogged = 0L
    private var lastRefresh = -600L
    private var lastScan = -SCAN_GAP_MS
    private var lastEventLogged = 0L
    private var lastEventWindow: PaymentWindow? = null
    private var lastState: Triple<PaymentWindow, PaymentRoute, String>? = null
    private var lastScanLog: Pair<DiagnosticTrace, List<Pair<PaymentStep, String>>>? = null
    private var lastScanLogged = 0L
    private val sessionPrefix = UUID.randomUUID()
    private data class RecoverySource(val window: PaymentWindow, val node: AccessibilityNodeInfo, val at: Long)
    private var recoverySource: RecoverySource? = null
    private var ocrFallbackInstance: PaymentOcrFallback? = null
    private fun getOrCreateOcrFallback(): PaymentOcrFallback =
        ocrFallbackInstance ?: PaymentOcrFallback(this).also { ocrFallbackInstance = it }
    private var ocrAllowed = false
    private var ocrJob: Job? = null
    private var ocrVisit: ReceiptVisit? = null
    private var ocrTried: ReceiptVisit? = null
    private var keepAliveForeground = false
    private val merchantThrottler = MerchantScanThrottler()
    /** 最近一次由付款页面（而非通知）识别出的结果，用于让通知退居佐证。 */
    private data class ScreenReceipt(
        val at: Long,
        val source: PaymentSource,
        val amountMinor: Long,
        val kind: PaymentKind,
        val hasMerchant: Boolean = false
    )
    private var lastScreenReceipt: ScreenReceipt? = null

    private var screenOffRegistered = false
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reset()
            overlay.abort("屏幕已关闭")
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        KeepAliveNotifications.onAccessibilityConnected(this)
        diagnostics.serviceConnected(this)
        if (!diagnostics.state.value.listenerConnected) {
            PaymentNoticeListener.requestRebindIfAuthorized(this)
        }
        diagnosticIds(diagnostics.recording())
        if (!screenOffRegistered) {
            ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            screenOffRegistered = true
        }
        settingsWatch?.cancel()
        settingsWatch = scope.launch {
            try {
                combine(
                    container.preferencesRepository.enabledPaymentSources,
                    container.preferencesRepository.autoAccountingMode,
                    container.preferencesRepository.ocrFallbackEnabled,
                    container.preferencesRepository.keepAliveNotificationEnabled
                ) { options, selectedMode, ocr, keepAlive ->
                    ServicePrefsSnapshot(options, selectedMode, ocr, keepAlive)
                }.collect { (options, selectedMode, ocr, keepAlive) ->
                    ocrAllowed = ocr
                    if (!ocr) cancelOcr()
                    if (selectedMode == AutoAccountingMode.SILENT && lastMode != AutoAccountingMode.SILENT && overlay.showing) {
                        overlay.abort("切换到完全无感")
                    }
                    lastMode = selectedMode
                    val packages = buildList {
                        if (PaymentSource.WECHAT in options) add(PaymentSource.WECHAT.packageName)
                        if (PaymentSource.ALIPAY in options) add(PaymentSource.ALIPAY.packageName)
                        if (PaymentSource.MERCHANT_APP in options) addAll(MerchantReceipts.listeningPackages)
                    }
                    // 仅当实际启用了需要无障碍监听的支付来源（微信/支付宝/商户 App）时启动常驻守护通知。
                    syncKeepAliveForeground(packages.isNotEmpty() && keepAlive)
                    if (options != enabled) {
                        diagnostics.log(null, PaymentStep.SERVICE, "已载入支付应用开关：${options.joinToString { it.label }.ifEmpty { "无" }}")
                        if (enabled?.any { it !in options } == true) reset()
                        if (liveOverlay?.window?.source?.let { it !in options } == true) overlay.abort("支付应用开关已关闭")
                        val firstConnection = enabled == null
                        enabled = options
                        runCatching {
                            serviceInfo?.let { info ->
                                if (packages.isEmpty()) {
                                    // 关闭支付识别或仅监听通知渠道时，退订第三方 App 事件，消除无意义后台唤醒与耗电。
                                    info.packageNames = arrayOf(packageName)
                                    info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                                } else {
                                    info.packageNames = packages.toTypedArray()
                                    // 不订阅全系统广播的 TYPE_WINDOWS_CHANGED，消除 ColorOS 流体云/输入法/切后台高频唤醒。
                                    info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                                        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                                }
                                info.notificationTimeout = 120L
                                serviceInfo = info
                            }
                        }
                        if (firstConnection && options.isNotEmpty() &&
                            container.autoAccounting.queue.first().any { row -> options.any { it.packageName == row.sourcePackage } }) {
                            notifyPending(DiagnosticTrace(DiagnosticOrigin.SERVICE))
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                enabled = emptySet()
                syncKeepAliveForeground(false)
                reset()
                overlay.abort("读取支付设置失败")
                diagnostics.error(null, "订阅支付识别开关", error)
            }
        }
    }

    private data class ServicePrefsSnapshot(
        val options: Set<PaymentSource>,
        val mode: AutoAccountingMode,
        val ocr: Boolean,
        val keepAlive: Boolean
    )

    /**
     * 正式/调试变体的子类 SelectToSpeakService 已在 main/AndroidManifest.xml 声明
     * foregroundServiceType="specialUse" 与 PROPERTY_SPECIAL_USE_FGS_SUBTYPE；
     * 仅 uiLab 变体通过 tools:node="remove" 移除了该服务。
     */
    @SuppressLint("ForegroundServiceType")
    private fun syncKeepAliveForeground(active: Boolean) {
        if (active == keepAliveForeground) return
        if (active) {
            try {
                val notification = KeepAliveNotifications.buildKeepAliveNotification(this)
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else 0
                ServiceCompat.startForeground(this, KeepAliveNotifications.KEEP_ALIVE_NOTIFICATION_ID, notification, fgsType)
                keepAliveForeground = true
                diagnostics.keepAliveChanged(true)
                diagnostics.log(DiagnosticTrace(DiagnosticOrigin.SERVICE), PaymentStep.SERVICE, "已启动防掉权常驻守护通知")
            } catch (error: Throwable) {
                keepAliveForeground = false
                diagnostics.keepAliveChanged(false)
                diagnostics.log(DiagnosticTrace(DiagnosticOrigin.SERVICE), PaymentStep.SERVICE,
                    "常驻守护通知未启动（${error.javaClass.simpleName}），继续以常规无障碍运行")
            }
        } else {
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            keepAliveForeground = false
            diagnostics.keepAliveChanged(false)
        }
    }

    internal fun diagnosticIds(enabled: Boolean) {
        serviceInfo?.let { info ->
            val flag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            val flags = if (enabled) info.flags or flag else info.flags and flag.inv()
            if (info.flags != flags) { info.flags = flags; serviceInfo = info }
        }
    }

    private var merchantWindow: Pair<String, Int>? = null
    private var merchantVisit = ""
    private var merchantAttempt = 0L
    private val orderPage = Regex("orderconfirm|confirmorder|checkout|cashier|submitorder|orderpay", RegexOption.IGNORE_CASE)
    private val resultPage = Regex("(pay|trade|cashier|refund).*(result|success|fail|cancel|complete)|refundresult", RegexOption.IGNORE_CASE)
    private fun inspectMerchant(event: AccessibilityEvent, pkg: String) {
        if (PaymentSource.MERCHANT_APP !in enabled.orEmpty() ||
            !screenAvailable() || event.windowId < 0 || event.isPassword) return
        val now = SystemClock.elapsedRealtime()
        val state = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!state && event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        val platform = MerchantReceipts.platform(pkg) ?: return
        val capture = diagnostics.capture
        val recording = capture.accepts(platform)
        // 若当前弹窗已展示但尚未识别到商户，允许电商页继续补采一次以实时回填，不再截断。
        val diagnosticOnly = liveOverlay != null && !liveOverlayMissingMerchant
        if (diagnosticOnly && !recording) return
        val page = event.className?.toString().orEmpty()
        if (page.contains("chat", true) || page.contains("conversation", true)) return
        val scanDecision = merchantThrottler.evaluate(
            pkg = pkg,
            windowId = event.windowId,
            isWindowState = state,
            className = if (state) page else "",
            eventTexts = event.text,
            nowMs = now,
            recording = recording,
            overlayMissingMerchant = liveOverlayMissingMerchant,
            contentDescription = event.contentDescription
        )
        if (scanDecision != MerchantScanThrottler.Decision.SCAN) return
        val hint = recording && (state && resultPage.containsMatchIn(page.substringAfterLast('.')) ||
            event.text.any { it.length <= 64 && PaymentSnapshot.result.matches(it.toString().trim()) })
        val order = recording && state && orderPage.containsMatchIn(page.substringAfterLast('.'))
        if (order) {
            capture.event("ORDER", platform, page = page, window = event.windowId, original = PaymentSnapshot.event(event,false))
            merchantWindow = null
        }
        val root = runCatching { rootInActiveWindow }.getOrNull()
        if (root == null) {
            if (hint) capture.event("RESULT", platform, reason = "结果窗口已退出", page = page,
                window = event.windowId, trigger = true)
            return
        }
        try {
            val source = PaymentSource.MERCHANT_APP
            if (root.packageName?.toString() != pkg || root.windowId != event.windowId) return
            val success = PaymentNodeAdapter.hasMerchantPageAnchor(root, platform in ShoppingReceipt.packages, source)
            val suspected = hint || (recording && state && !order && !success &&
                !page.contains("chat",true) && PaymentNodeAdapter.hasDiagnosticOutcome(root,pkg))
            merchantThrottler.recordScanResult(success || suspected, state)
            if (order && !success) {
                val frame = PaymentSnapshot.collect(root,pkg)
                capture.event("ORDER_TREE",platform,reason=frame.reason,window=event.windowId,nodes=frame.nodes,limited=frame.limited)
            }
            if (!success && !suspected) {
                merchantWindow = null
                return
            }
            if (merchantWindow != (pkg to event.windowId)) {
                merchantWindow = pkg to event.windowId
                merchantVisit = UUID.randomUUID().toString()
                merchantAttempt = now
            }
            val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, merchantAttempt, platform)
            if (recording) {
                diagnostics.receivedEvent()
                capture.event(if (state) "STATE" else "CONTENT", platform, merchantAttempt,
                    if (success) "商户成功标记" else "疑似商户回执", page, event.windowId, trigger = true,
                    original = PaymentSnapshot.event(event,false))
            }
            if (diagnosticOnly) {
                val frame = PaymentSnapshot.collect(root,pkg)
                capture.event("RETURN",platform,merchantAttempt,"确认窗显示中，仅记录返回现场 · " + frame.reason,
                    window=event.windowId,nodes=frame.nodes,limited=frame.limited,
                    original=PaymentSnapshot.event(event,frame.nodes.isNotEmpty()))
                return
            }
            val result = if (success) PaymentNodeAdapter.read(root, source, expectedPackage = pkg)
                else PaymentNodeAdapter.ReadResult(null,0,"未命中现有回执锚点")
            if (recording) {
                val frame = PaymentSnapshot.collect(root,pkg)
                capture.event("TREE",platform,merchantAttempt,frame.reason + " · " + result.reason,
                    window=event.windowId,nodes=frame.nodes,trigger=true,limited=frame.limited,
                    original=PaymentSnapshot.event(event,frame.nodes.isNotEmpty()))
            }
            val signal = result.fields?.takeIf { success }?.let {
                MerchantReceipts.match(platform, it, System.currentTimeMillis(), merchantVisit)
            }
            if (signal == null) {
                diagnostics.log(trace, PaymentStep.RULE, if (result.fields == null) result.reason
                    else "商户回执未通过：" + MerchantReceipts.describe(result.fields))
                return
            }
            submit(signal, null, trace)
        } catch (_: Exception) {
            // 窗口切换或系统回收瞬态异常均安全吞掉，避免无障碍主线程崩溃导致系统停用开关。
        } finally { runCatching { root.releaseNode() } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        try {
            handleAccessibilityEvent(event)
        } catch (error: Exception) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastEventErrorLogged >= 10_000L) {
                lastEventErrorLogged = now
                diagnostics.error(null, "处理无障碍事件", error)
            }
        }
    }

    private fun handleAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (liveOverlay != null) checkOverlaySite()
            else if (gate.trackedSource(SystemClock.elapsedRealtime()) != null || lastProbe != null) checkCheckoutSite()
            return
        }
        val pkg = event.packageName?.toString() ?: return
        if (merchantWindow?.first != pkg) merchantWindow = null
        if (pkg in MerchantReceipts.listeningPackages) {
            inspectMerchant(event, pkg)
            return
        }
        // 离开商户 App（例如跳去微信/支付宝付款）时立即重置商户窗口节流，确保付完款返回原窗口能马上扫描。
        merchantThrottler.reset()
        val source = PaymentSource.fromPackage(pkg) ?: return
        val windowState = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!windowState && event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        val now = SystemClock.elapsedRealtime()
        val recording = diagnostics.capture.accepts(pkg) && !event.isPassword
        val feedbackRecording = diagnostics.isFeedbackRecordingFor(pkg) && !event.isPassword
        // 非支付窗口的内容滚动/聊天打字零 IPC 极速早退（无活跃会话时 VIEW 永不触发 feedbackRecording 日志）。
        if (!windowState && !gate.hasLiveSession(now) && liveOverlay == null &&
            cachedCheckoutMerchant == null && !recording) {
            return
        }
        val window = PaymentWindow(source, event.windowId)
        val className = event.className?.toString().orEmpty()
        val route = PaymentNodeAdapter.classify(source, windowState, className)
        val options = enabled
        val decision = if (options != null && source in options) gate.evaluate(window, route, now) else null
        // 放弃收银台、回到聊天/首页、切至付款码/转账/红包或会话切换时立即清掉收银台缓存，防跨单串单。
        if (cachedCheckoutMerchant != null && (
                now - cachedCheckoutMerchant!!.at > CHECKOUT_CACHE_TTL_MS ||
                    route in setOf(PaymentRoute.OTHER, PaymentRoute.CHAT, PaymentRoute.PAY_CODE, PaymentRoute.TRANSFER, PaymentRoute.RED_PACKET) ||
                    (decision?.attempt != null && decision.attempt != cachedCheckoutMerchant!!.attempt)
                )
        ) {
            cachedCheckoutMerchant = null
        }
        // 微信扫码/商户收银台轻量化缓存商户名，给后续结果页缺商户时兜底（仅内存暂存，不读密码/敏感节点）。
        if (source == PaymentSource.WECHAT && !event.isPassword && decision?.attempt != null &&
            route in setOf(PaymentRoute.MERCHANT, PaymentRoute.CHECKOUT) &&
            (windowState || now - lastCheckoutMerchantRead >= 400L) && screenAvailable()
        ) {
            lastCheckoutMerchantRead = now
            runCatching {
                val root = rootInActiveWindow ?: return@runCatching
                try {
                    if (root.packageName?.toString() == pkg && root.windowId == window.id) {
                        PaymentNodeAdapter.readCheckoutMerchant(root, pkg)?.let { found ->
                            cachedCheckoutMerchant = CheckoutMerchantCache(decision.attempt, found, now)
                        }
                    }
                } finally { root.releaseNode() }
            }
        }
        // 已适配页面在活动根缺失时会回看同包窗口根/事件来源。只在候选页路径暂存本次事件的
        // source，读取结束即转移所有权并释放；普通页面和非候选路径仍严格使用活动根/前台窗口根。
        if (decision?.visit?.standalone != null) rememberRecoverySource(event, window) else clearRecoverySource()
        if (decision?.visit?.outgoing != WechatOutgoing.TRANSFER || decision.visit.billFor != null) rescan.clear()
        if (decision != null && route in ENTRY_ROUTES) watchCheckout()
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, decision?.attempt, pkg)
        // A new provider class can precede parser support. Never grant an accounting visit here.
        val extraResult = recording && windowState && route in setOf(PaymentRoute.VIEW, PaymentRoute.OTHER) &&
            resultPage.containsMatchIn(className.substringAfterLast('.')) && !PaymentSnapshot.forbidden(className)
        val relevant = (recording || feedbackRecording) && decision != null && (extraResult ||
            route in setOf(PaymentRoute.CHECKOUT, PaymentRoute.RESULT, PaymentRoute.TRANSFER,
                PaymentRoute.RED_PACKET, PaymentRoute.MERCHANT, PaymentRoute.APP_RETURN) ||
                (decision.visit != null && route !in setOf(PaymentRoute.CHAT, PaymentRoute.BILL, PaymentRoute.TRANSFER_DETAIL))) && screenAvailable()
        if (relevant && recording) {
            diagnostics.receivedEvent()
            diagnostics.capture.event(if (windowState) "STATE" else "CONTENT", pkg, trace.attempt,
                route.name, className, window.id, trigger = extraResult || route == PaymentRoute.RESULT,
                original = PaymentSnapshot.event(event, false))
        }
        if (recording && relevant && windowState && route in setOf(PaymentRoute.CHECKOUT,PaymentRoute.MERCHANT) &&
            !PaymentSnapshot.forbidden(className)) {
            runCatching {
                val root = rootInActiveWindow ?: return@runCatching
                try {
                    if (root.packageName?.toString() == pkg && root.windowId == window.id) {
                        val frame = PaymentSnapshot.collect(root,pkg)
                        diagnostics.capture.event("ORDER_TREE",pkg,trace.attempt,frame.reason,window=window.id,
                            nodes=frame.nodes,limited=frame.limited)
                    }
                } finally { root.releaseNode() }
            }
        }
        if (recording && relevant && (extraResult || (route == PaymentRoute.RESULT && decision.visit == null))) {
            // Read-only sample of an orphaned result. Never bypass PaymentEventGate for accounting.
            runCatching {
                val root = rootInActiveWindow ?: return@runCatching
                try {
                    if (root.packageName?.toString() == pkg && root.windowId == window.id) {
                        val orphan = PaymentSnapshot.collect(root,pkg)
                        diagnostics.capture.event("ORPHAN", pkg, trace.attempt, "缺少现场入口 · " + orphan.reason,
                            window = window.id, nodes = orphan.nodes, trigger = true, limited = orphan.limited,
                            original = PaymentSnapshot.event(event,orphan.nodes.isNotEmpty()))
                    }
                } finally { root.releaseNode() }
            }
        }
        val state = if (relevant && windowState) Triple(window, route, if (recording) className else "") else null
        val capture = relevant && when {
            state != null -> state != lastState || now - lastEventLogged >= 4_000
            decision.visit != null -> lastEventWindow != window || now - lastEventLogged >= 1_500
            else -> lastEventWindow != window || now - lastEventLogged >= 12_000
        }
        if (capture) {
            if (!recording) diagnostics.receivedEvent()
            if (state != null) lastState = state
            lastEventWindow = window
            lastEventLogged = now
            val eventType = if (windowState) "窗口状态变化" else "窗口内容变化"
            diagnostics.log(trace, PaymentStep.EVENT, "${source.label} · $eventType" +
                if (recording) " · windowId=${window.id}" else "")
            diagnostics.log(trace, PaymentStep.RECOGNITION, "应用包名与订阅事件类型通过")
            val displayRoute = if (recording) " · " + PaymentNodeAdapter.routeForDiagnostics(source, windowState, className) else ""
            diagnostics.log(trace, PaymentStep.PAGE, "${decision.route.label}$displayRoute · ${decision.reason}")
        }
        if (liveOverlay != null && route != PaymentRoute.VIEW) checkOverlaySite()
        if (recording && decision != null && source == PaymentSource.WECHAT &&
            decision.attempt == null && decision.visit == null && liveOverlay == null
        ) {
            scheduleInspection(window, route, now)
        } else if (lastProbe != null) stopInspection()
        val visit = decision?.visit ?: return
        if (!gate.isCurrent(visit, now)) return
        if (!gate.isClaimed(visit)) scheduleOcrFallback(visit)
        if (gate.isClaimed(visit)) {
            // A provider can reuse a live result Activity. Only a labelled reference may
            // override a claim. Ordinary redraws cannot create a fresh session.
            if (!visit.noticeOnly && visit.billFor == null && screenAvailable() &&
                (windowState || now - lastScan >= SCAN_GAP_MS)) scan(visit, referenceOnly = true)
            return
        }
        if (visit.billFor == null && !visit.noticeOnly && screenAvailable() && visit.window.id >= 0) {
            try {
                val veto = ReceiptEvidenceParser.veto(event)
                val proof = if (veto) null else ReceiptEvidenceParser.event(event, visit, SystemClock.uptimeMillis())
                if (proof != null) inbox.offer(source, visit.attempt, now, proof, window)
                val outcome = when {
                    veto -> "失败、取消、敏感或超限事件，停止补充识别"
                    proof != null -> "事件包含完整回执，等待核对同一前台窗口"
                    event.text.isEmpty() && event.contentDescription.isNullOrEmpty() -> "事件未提供可用文本"
                    else -> "单次事件未匹配完整成功状态、唯一金额和完成标记"
                }
                if (veto) inbox.reject(visit.attempt)
                if ((recording || feedbackRecording) && lastEventCheck != (visit to outcome)) {
                    lastEventCheck = visit to outcome
                    diagnostics.log(trace, PaymentStep.RECOGNITION, outcome)
                }
            } catch (error: RuntimeException) {
                inbox.reject(visit.attempt)
                diagnostics.error(trace, "核对结果事件", error)
            }
        }
        val gap = if (visit.standalone == PaymentRoute.WECHAT_CONTAINER) CONTAINER_SCAN_GAP_MS else SCAN_GAP_MS
        val wait = gap - (now - lastScan)
        if (wait > 0) {
            if (visit.standalone != PaymentRoute.WECHAT_CONTAINER) scheduleRetry(visit, wait, followUp = true)
        } else {
            retry?.cancel()
            retry = null
            retryVisit = null
            if (!scan(visit) && visit.standalone != PaymentRoute.WECHAT_CONTAINER) {
                scheduleRetry(visit, gap, followUp = false)
            }
        }
    }

    internal fun acceptsSource(source: PaymentSource) = source in enabled.orEmpty() &&
        diagnostics.connectedService === this && screenAvailable()

    internal fun discardNotice() = inbox.discardNotice()

    internal fun receiveNotice(source: PaymentSource, age: Long, read: () -> NoticeFilter.Result) {
        val now = SystemClock.elapsedRealtime()
        val attempt = gate.noticeAttempt(source, now) ?: return
        if (!acceptsSource(source) || !diagnostics.state.value.listenerConnected ||
            age !in 0..8_000L || now - age < attempt) return
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, attempt)
        val checked = read()
        diagnostics.log(trace, PaymentStep.RECOGNITION, "支付通知 · ${checked.reason}")
        val evidence = checked.proof ?: return
        inbox.offer(source, attempt, now, evidence)
        val visit = gate.currentResult(now) ?: return
        if (!scan(visit)) scheduleRetry(visit, SCAN_GAP_MS, followUp = true)
    }

    internal fun receiveBankNotice(signal: ParsedPaymentSignal, reason: String, trace: DiagnosticTrace) {
        diagnostics.log(trace, PaymentStep.RECOGNITION, "银行卡通知 · $reason")
        receiveDirectNotice(signal, trace)
    }

    internal fun receiveDirectNotice(signal: ParsedPaymentSignal, trace: DiagnosticTrace) {
        container.paymentScope.launch {
            try {
                // An outgoing screen cannot corroborate an incoming packet, even for the same amount.
                if (signal.detectedType == TransactionType.INCOME) {
                    submit(signal,null,trace)
                    return@launch
                }
                val receivedAt = SystemClock.elapsedRealtime()
                val windowStart = receivedAt - SCREEN_NOTICE_WINDOW_MS
                if (screenCoversNotice(signal, windowStart)) {
                    diagnostics.log(trace, PaymentStep.RECOGNITION, "支付页已识别，通知作为佐证不重复入队")
                    return@launch
                }
                val directSource = PaymentSource.fromPackage(signal.sourcePackage)
                val channel = signal.viaPackage?.let(PaymentSource::fromPackage) ?: directSource
                val initialVisit = channel?.let(::currentScreenVisit)
                val foreground = try {
                    channel != null && topPaymentPackage() == channel.packageName
                } catch (_: RuntimeException) {
                    false
                }
                val deadline = receivedAt + when {
                    initialVisit != null -> NOTICE_PAGE_GRACE_MS
                    foreground -> NOTICE_FOREGROUND_GRACE_MS
                    else -> NOTICE_IDLE_GRACE_MS
                }
                if (initialVisit != null) {
                    diagnostics.log(trace, PaymentStep.RECOGNITION, "通知到达，优先核对当前支付页")
                    scan(initialVisit)
                }
                while (true) {
                    if (screenCoversNotice(signal, windowStart)) {
                        diagnostics.log(trace, PaymentStep.RECOGNITION, "支付页已识别，通知作为佐证不重复入队")
                        return@launch
                    }
                    val now = SystemClock.elapsedRealtime()
                    val visit = channel?.let { currentScreenVisit(it) }
                    if (visit != null && !gate.isClaimed(visit) && now - lastScan >= SCAN_GAP_MS) {
                        scan(visit)
                        if (screenCoversNotice(signal, windowStart)) {
                            diagnostics.log(trace, PaymentStep.RECOGNITION, "支付页已识别，通知作为佐证不重复入队")
                            return@launch
                        }
                    }
                    if (now >= deadline) break
                    delay(60)
                }
                if (screenCoversNotice(signal, windowStart)) {
                    diagnostics.log(trace, PaymentStep.RECOGNITION, "支付页已识别，通知作为佐证不重复入队")
                    return@launch
                }
                // 微信付款码或收银台通知若未带商户名，尝试从同次收银台缓存或当前前台微信结果页只读补全商户。
                val enrichedSignal = enrichWechatNoticeMerchant(signal)
                submit(enrichedSignal, null, trace)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                diagnostics.error(trace, "等待支付页后提交通知", error)
                submit(signal, null, trace)
            }
        }
    }

    private fun currentScreenVisit(source: PaymentSource): ReceiptVisit? {
        val now = SystemClock.elapsedRealtime()
        val visit = gate.currentResult(now) ?: return null
        return visit.takeIf {
            it.window.source == source && it.billFor == null && it.window.id >= 0 && !it.noticeOnly
        }
    }

    private fun enrichWechatNoticeMerchant(signal: ParsedPaymentSignal): ParsedPaymentSignal {
        if (signal.sourcePackage != PaymentSource.WECHAT.packageName ||
            !signal.merchant.isNullOrBlank() || signal.paymentKind() != PaymentKind.MERCHANT
        ) return signal
        val now = SystemClock.elapsedRealtime()
        val activeVisit = gate.currentResult(now)?.takeIf { it.window.source == PaymentSource.WECHAT }
        val expectedAttempt = activeVisit?.attempt ?: gate.noticeAttempt(PaymentSource.WECHAT, now)
        val cached = cachedCheckoutMerchant?.takeIf {
            now - it.at <= CHECKOUT_CACHE_TTL_MS && expectedAttempt != null && it.attempt == expectedAttempt
        }
        if (cached != null) {
            cachedCheckoutMerchant = null
            return signal.copy(merchant = cached.merchant)
        }
        if (activeVisit != null && screenAvailable()) {
            val fromPage = runCatching {
                val root = receiptRoot(activeVisit.window, {}, activeVisit.standalone != null) ?: return@runCatching null
                try {
                    if (root.packageName?.toString() != PaymentSource.WECHAT.packageName) return@runCatching null
                    val read = PaymentNodeAdapter.read(root, PaymentSource.WECHAT, allowWebView = activeVisit.native)
                    read.fields?.let { PaymentDirectRules.extractMerchant(it) }
                } finally { root.releaseNode() }
            }.getOrNull()
            if (!fromPage.isNullOrBlank()) return signal.copy(merchant = fromPage)
        }
        return signal
    }

    /**
     * 通知到达时，如果同一支付渠道刚刚由当前付款页识别过，通知只作为佐证。
     * 金额必须不冲突；若屏幕识别缺少商户而通知带有商户，则放行通知进入融合补全而非直接丢弃。
     */
    private fun screenCoversNotice(signal: ParsedPaymentSignal, since: Long): Boolean {
        val screen = lastScreenReceipt ?: return false
        if (screen.amountMinor <= 0L) return false
        val now = SystemClock.elapsedRealtime()
        if (screen.at !in since..now || now - screen.at > SCREEN_NOTICE_WINDOW_MS) return false
        val noticeSource = PaymentSource.fromPackage(signal.sourcePackage) ?: return false
        val channel = signal.viaPackage?.let(PaymentSource::fromPackage) ?: noticeSource
        if (screen.source != channel) return false
        if (signal.amountMinor > 0L && signal.amountMinor != screen.amountMinor) return false
        val noticeKind = PaymentKind.fromRule(signal.ruleId)
        if (noticeKind != PaymentKind.MERCHANT && screen.kind != noticeKind) return false
        if (!screen.hasMerchant && !signal.merchant.isNullOrBlank()) return false
        return true
    }

    private fun stopInspection() {
        probe.clear()
        lastProbe = null
        probeJob?.cancel()
        probeJob = null
    }

    // No live attempt: only inspect the structure of a user-opened transfer detail.
    // This path cannot call parse(), submit() or display an overlay.
    private fun scheduleInspection(window: PaymentWindow, route: PaymentRoute, now: Long) {
        // A content event for the next window can precede its activity event.
        // It cannot start or redirect an inspection.
        if (route == PaymentRoute.VIEW) return
        val target = probe.select(window, route, now, diagnostics.state.value.session)
        if (target == lastProbe) return
        probeJob?.cancel()
        lastProbe = target
        if (target == null) return
        val trace = DiagnosticTrace(DiagnosticOrigin.DETAIL_CHECK, target.started)
        diagnostics.log(trace, PaymentStep.PAGE, "${target.route.label} · 只核对字段是否可见，不入队、不弹窗")
        probeJob = scope.launch {
            var previous: String? = null
            for (interval in listOf(80L, 320L, 800L, 1500L)) {
                delay(interval)
                try {
                    if (!diagnostics.recording() || !probe.valid(target, SystemClock.elapsedRealtime(), diagnostics.state.value.session) ||
                        window.source !in enabled.orEmpty() || liveOverlay != null || !screenAvailable()) return@launch
                    val notes = mutableListOf<String>()
                    val root = if (isForegroundReceipt(window)) receiptRoot(window, { notes.add(it) })
                        else null.also { notes.add("目标窗口尚未位于前台") }
                    if (root != null) try {
                        val result = PaymentNodeAdapter.read(root, window.source, WechatOutgoing.TRANSFER,
                            transferBill = true, inspectOnly = true)
                        notes.add("访问 ${result.visited} 个节点 · ${result.reason}")
                    } finally {
                        root.releaseNode()
                    }
                    val detail = target.route.label + " · " + notes.joinToString(" · ")
                    if (detail != previous) diagnostics.log(trace, PaymentStep.NODES, detail)
                    previous = detail
                } catch (error: RuntimeException) {
                    diagnostics.error(trace, "详情只读检查", error)
                    return@launch
                }
            }
        }
    }

    private fun scheduleRetry(visit: ReceiptVisit, wait: Long, followUp: Boolean) {
        if (retry?.isActive == true && retryVisit == visit) return
        retry?.cancel()
        retryVisit = visit
        retry = scope.launch {
            delay(wait)
            if (scan(visit)) return@launch
            if (visit.native || visit.checkout) {
                val intervals = if (visit.outgoing == WechatOutgoing.TRANSFER && visit.billFor == null)
                    listOf(100L, 200L, 450L, 900L, 1_500L, 2_000L, 2_000L)
                else listOf(100L, 180L, 350L, 700L, 1_200L)
                for (interval in intervals) {
                    delay(interval)
                    if (!gate.isCurrent(visit, SystemClock.elapsedRealtime()) || gate.isClaimed(visit) || scan(visit)) break
                }
            } else if (followUp) {
                delay(SCAN_GAP_MS)
                scan(visit)
            }
        }
    }

    private fun scan(visit: ReceiptVisit, referenceOnly: Boolean = false): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!gate.isCurrent(visit, now) || (!referenceOnly && gate.isClaimed(visit))) return false
        lastScan = now
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, visit.attempt, visit.window.source.packageName)
        val recording = diagnostics.capture.accepts(visit.window.source.packageName)
        val notes = if (recording || diagnostics.isFeedbackRecordingFor(visit.window.source.packageName)) {
            mutableListOf<Pair<PaymentStep, String>>()
        } else null
        fun note(step: PaymentStep, message: String) {
            notes?.add(step to if (recording) message else FeedbackDiagnostics.safeDetail(step, message))
        }
        try {
            if (!screenAvailable()) {
                note(PaymentStep.NODES, "锁屏或屏幕不可交互，停止读取")
                reset()
                return false
            }
            val evidence = if (referenceOnly) null else inbox.takeFor(visit, now, diagnostics.state.value.listenerConnected)
            if (visit.noticeOnly && evidence == null) {
                note(PaymentStep.RULE, "无匹配的新支出通知，不读取页面内容")
                return false
            }
            if ((visit.native || evidence != null) && !isForegroundReceipt(visit.window)) {
                note(PaymentStep.NODES, "原生候选窗口未位于应用前台，停止读取")
                return false
            }
            val root = receiptRoot(visit.window, { note(PaymentStep.NODES, it) }, visit.standalone != null) ?: return false
            val fields = try {
                if (root.windowId != visit.window.id || root.packageName?.toString() != visit.window.source.packageName) {
                    note(PaymentStep.NODES, "活动根节点与付款结果窗口不一致")
                    return false
                }
                // An event or notice must be complete on its own. Never append fragments to an incomplete tree.
                if (visit.noticeOnly || (!root.isVisibleToUser && root.childCount == 0 && evidence != null)) {
                    val validated = evidence?.takeIf {
                        !it.notification || PaymentNoticeListener.authorized(this)
                    }?.signal(visit, sessionPrefix.toString(), System.currentTimeMillis())
                    if (validated == null) {
                        note(PaymentStep.RULE, "补充凭证的来源、方向或授权与当前付款不符")
                        return false
                    }
                    note(PaymentStep.SUCCESS, if (evidence.notification) "支付通知与现场窗口一致" else "结果事件与现场窗口一致")
                    note(PaymentStep.AMOUNT, "已核对唯一有效支出金额")
                    note(PaymentStep.RULE, "命中 ${validated.ruleId}")
                    submit(validated, visit, trace)
                    return true
                }
                if (recording && visit.billFor == null && (!visit.native || visit.outgoing != null ||
                    visit.merchantFlow || PaymentNodeAdapter.hasDiagnosticOutcome(root,visit.window.source.packageName) ||
                    PaymentNodeAdapter.hasDirectSuccessAnchor(root) || PaymentNodeAdapter.hasReturnToMerchantAnchor(root))) {
                    val frame = PaymentSnapshot.collect(root,visit.window.source.packageName)
                    diagnostics.capture.event("TREE",visit.window.source.packageName,visit.attempt,frame.reason,
                        window=visit.window.id,nodes=frame.nodes,trigger=true,visit=visit,limited=frame.limited)
                }
                if (visit.native && !visit.merchantFlow && visit.outgoing == null && !PaymentNodeAdapter.hasDirectOrReturnAnchor(root)) {
                    note(PaymentStep.NODES, "候选窗口没有可见的完整成功状态，跳过字段读取")
                    return false
                }
                // A WeChat mini-program or H5 payment result may live under a WebView node.
                // Only native, foreground, payment-gated windows may read those visible nodes;
                // the package check, sensitive-node guards and strict receipt parser still apply.
                val result = PaymentNodeAdapter.read(root, visit.window.source, visit.outgoing,
                    visit.billFor != null,
                    confirm = { rescan.stable(visit, now, it) },
                    allowWebView = visit.native)
                if (result.fields == null) rescan.clear()
                if (result.fields?.excluded == true) inbox.reject(visit.attempt)
                if (visit.detailRoute != null) note(PaymentStep.PAGE, "读取${visit.detailRoute.label}，校验同一转出")
                if (result.fields == null && gate.awaitingDetails(visit, now))
                    note(PaymentStep.RULE, "暂无可核对字段，保留转出现场；不会凭空窗口创建支出")
                note(PaymentStep.NODES, "访问 ${result.visited} 个节点 · ${result.reason}")
                if (result.refreshNeeded && now - lastRefresh >= 600L) {
                    lastRefresh = now
                    // Retry via the normal gate with a fresh root, never parse a partial subtree.
                    val refreshed = if (Build.VERSION.SDK_INT >= 33) clearCachedSubtree(root) else root.refresh()
                    note(PaymentStep.NODES, "空树或缺项，刷新缓存=$refreshed，等待下次复查")
                }
                val fields = result.fields ?: return false
                if (visit.native) {
                    note(PaymentStep.NODES, "验证返回=${visit.verifiedReturn}，完成按钮=${fields.nativeCompletion}，完成文字=${fields.completionLabel}，金额标签=${fields.amounts.size}，" +
                        "独立人民币金额=${fields.singleCurrency != null}，商户标签=${if (visit.outgoing == null) fields.merchants.size else 0}")
                }
                fields
            } finally {
                root.releaseNode()
            }
            if (referenceOnly && fields.paymentIds.isEmpty()) return false
            val signal = parse(visit.window.source, fields, if (notes == null) null else ::note, visit)
            if (referenceOnly && (signal?.reference == null || gate.hasReference(visit, signal.reference))) return false
            if (signal == null) {
                if (visit.outgoing == WechatOutgoing.TRANSFER && visit.billFor == null) {
                    if (fields.excluded) {
                        gate.cancelRecovery(visit, fields.exclusion == ReceiptExclusion.FAILURE)
                        note(PaymentStep.RULE, "命中排除条件，取消本次详情核对")
                    } else if (gate.awaitingDetails(visit, now) || (fields.nativeCompletion && fields.completionLabel &&
                        gate.rememberIncompleteTransfer(visit, now))) {
                        note(PaymentStep.RULE, "本次转出未匹配，限时等待转账详情核对")
                    }
                }
                return false
            }
            // Some result trees publish the success label before the amount and payee.
            if (signal.manualAmount && visit.native) {
                val first = incompleteVisit
                if (first == null || first.first != visit) {
                    incompleteVisit = visit to now
                    return false
                }
                if (now - first.second < 350L) return false
            }
            incompleteVisit = null
            rescan.clear()
            val cached = cachedCheckoutMerchant?.takeIf {
                now - it.at <= CHECKOUT_CACHE_TTL_MS && it.attempt == visit.attempt
            }
            val finalSignal = if (signal.merchant.isNullOrBlank() && signal.paymentKind() == PaymentKind.MERCHANT &&
                visit.window.source == PaymentSource.WECHAT && cached != null
            ) {
                cachedCheckoutMerchant = null
                signal.copy(merchant = cached.merchant)
            } else signal
            submit(finalSignal, visit, trace)
            return true
        } catch (error: RuntimeException) {
            diagnostics.error(trace, "读取或解析付款节点", error)
            return false
        } finally {
            if (!notes.isNullOrEmpty() && (lastScanLog != (trace to notes) || now - lastScanLogged >= 4_000)) {
                lastScanLog = trace to notes
                lastScanLogged = now
                notes.forEach { (step, detail) -> diagnostics.log(trace, step, detail) }
            }
        }
    }

    /**
     * 完全无感模式下，银行通知先到且商户为空时等待一小段时间，
     * 让电商/商户回执（带店铺名、商品名）通过 RecognitionEngine 融合进同一条待确认记录。
     * 超时后仍按银行通知入账（分类回退规则不变），不会丢失交易。
     */
    private suspend fun awaitBankEnrichment(id: Long) {
        val deadline = SystemClock.elapsedRealtime() + BANK_ENRICH_GRACE_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            val row = container.autoAccounting.pendingRow(id) ?: return
            if (row.merchant != null || row.suggestedNote.isNotBlank() || row.possibleId != null) return
            delay(120)
        }
    }

    private fun parse(
        source: PaymentSource, fields: ReceiptFields, log: ((PaymentStep, String) -> Unit)?,
        visit: ReceiptVisit? = null
    ) = ScreenPaymentParser.parse(source, fields, log, visit, sessionPrefix.toString(),
        System.currentTimeMillis(), SystemClock.elapsedRealtime())

    private fun submit(signal: ParsedPaymentSignal, visit: ReceiptVisit?, trace: DiagnosticTrace) {
        val evidence = if (visit == null) signal else signal.copy(
            sessionKey = "$sessionPrefix:${visit.attempt}", verifiedFlow = gate.verified(visit)
        )
        if (visit != null) gate.claim(visit, signal.reference)
        // 仅当屏幕端已读到有效金额时同步写入防重占位，防止通知并发抢跑；无金额屏幕不压制后续带金额通知。
        val pendingScreenReceipt = if (visit != null && !visit.noticeOnly && signal.amountMinor > 0L) {
            PaymentSource.fromPackage(signal.sourcePackage)?.let { src ->
                ScreenReceipt(
                    at = SystemClock.elapsedRealtime(),
                    source = src,
                    amountMinor = signal.amountMinor,
                    kind = signal.paymentKind(),
                    hasMerchant = !signal.merchant.isNullOrBlank()
                ).also { lastScreenReceipt = it }
            }
        } else null
        fun rollbackPendingScreenReceipt() {
            if (pendingScreenReceipt != null && lastScreenReceipt === pendingScreenReceipt) {
                lastScreenReceipt = null
            }
        }
        container.paymentScope.launch {
            var persisted = false
            try {
                val source = PaymentSource.fromPackage(signal.sourcePackage) ?: run {
                    rollbackPendingScreenReceipt()
                    return@launch
                }
                val prefs = container.preferencesRepository
                if (source !in prefs.enabledPaymentSources.first()) {
                    rollbackPendingScreenReceipt()
                    if (visit != null) gate.release(visit, signal.reference)
                    return@launch
                }
                val decision = container.autoAccounting.recognize(evidence)
                persisted = true
                diagnostics.capture.recognition(evidence, trace, decision)
                diagnostics.logFeedbackRule(trace, evidence.ruleId)
                diagnostics.log(trace, PaymentStep.DEDUP, decision.summary)
                val record = decision.row ?: run {
                    if (decision.reason == PaymentRecognitionEngine.Reason.INVALID) rollbackPendingScreenReceipt()
                    return@launch
                }
                val mode = prefs.autoAccountingMode.first()
                val category = container.autoAccounting.categoryLabel(record)
                // 结构化识别摘要：只含规则名、派生字段（商户/消费内容/渠道/金额/分类建议）与决策，不含页面原文。
                val facts = listOf(
                    "rule=" + evidence.ruleId,
                    "商户=" + (record.merchant ?: "未识别"),
                    "内容=" + (evidence.product ?: record.suggestedNote.substringBefore(" · ").ifBlank { "未识别" }),
                    "渠道=" + (record.paymentChannel ?: "未识别"),
                    "金额=***",
                    "分类=" + category,
                    "备注=" + record.suggestedNote.ifBlank { "无" },
                    "模式=" + mode.name,
                    "决策=" + decision.reason.name
                ).joinToString(";")
                diagnostics.log(trace, PaymentStep.QUEUE, "识别结果 facts[$facts]")
                // 若本次识别仅用于融合补全一条已在展示或排队展示中的确认窗记录，Room observeRow 会自动实时回填，
                // 绝不再次后台无感抢跑入账，也不重复入队二次弹出。
                if (decision.reason == PaymentRecognitionEngine.Reason.MATCH &&
                    (overlay.currentRecordId == record.id || record.id in queuedPresentationIds)
                ) {
                    if (!record.merchant.isNullOrBlank() || record.suggestedNote.isNotBlank()) {
                        liveOverlayMissingMerchant = false
                    }
                    diagnostics.log(trace, PaymentStep.ACTION, "已实时回填至当前确认窗")
                    return@launch
                }
                // 融合后的记录可能归在银行名下（电商回执先建行、银行通知补渠道）；只有记录仍属商户 App 时才只通知不落账。
                if (record.sourcePackage == PaymentSource.MERCHANT_APP.packageName) {
                    notifyPending(trace)
                    return@launch
                }
                val transitAutoSilent = TransitAutoDebit.shouldAutoSilent(record, mode)
                if (mode == AutoAccountingMode.SILENT || transitAutoSilent) {
                    // 银行卡通知先到：短暂等待电商/商户回执补全“消费内容”和分类，再统一无感入账。
                    if (mode == AutoAccountingMode.SILENT &&
                        record.sourcePackage == PaymentSource.BANK_CARD.packageName &&
                        record.merchant == null && record.possibleId == null && record.suggestedNote.isBlank()) {
                        awaitBankEnrichment(record.id)
                    }
                    val latest = container.autoAccounting.pendingRow(record.id) ?: return@launch
                    val missingMerchant = latest.merchant.isNullOrBlank() && latest.suggestedNote.isBlank()
                    if (missingMerchant && latest.amountMinor > 0L) {
                        // 实在抓不到商户名称时，不再静默盲写空商户账单，直接快速弹出确认窗（已自动填好金额）方便用户手动补商户。
                        diagnostics.log(trace, PaymentStep.ACTION, "未识别到商户名称，快速弹出确认窗补填商户")
                    } else {
                        val receipt = container.autoAccounting.confirmSilently(record.id)
                        if (receipt != null) {
                            diagnostics.log(
                                trace,
                                PaymentStep.ACTION,
                                if (transitAutoSilent && mode != AutoAccountingMode.SILENT) "交通扣款 · 无感记账已完成" else "独立交易 · 无感记账已完成"
                            )
                            val popupStyle = prefs.paymentPopupStyle.first()
                            val canUseWindow = diagnostics.connectedService === this@PaymentAccessibilityService &&
                                screenAvailable()
                            var displayed = if (popupStyle == PaymentPopupStyle.CARD && canUseWindow) {
                                overlay.showSummary(receipt, trace)
                            } else {
                                val status = postSavedNotification(this@PaymentAccessibilityService, receipt)
                                if (status == null) true
                                else {
                                    diagnostics.log(trace, PaymentStep.NOTIFICATION, "系统通知结果 · $status")
                                    canUseWindow && overlay.showSummary(receipt, trace)
                                }
                            }
                            if (!displayed && popupStyle == PaymentPopupStyle.CARD) {
                                displayed = postSavedNotification(this@PaymentAccessibilityService, receipt) == null
                            }
                            if (!displayed) {
                                diagnostics.log(trace, PaymentStep.NOTIFICATION, "无感结果未显示，可在账单中查看")
                            }
                            return@launch
                        }
                    }
                }
                // Persist first. Only presentation waits for its predecessor, including the exit frame.
                queuedPresentationIds.add(record.id)
                try {
                    container.autoAccounting.present(record.id) {
                        if (overlay.showing) overlay.awaitRemoval()
                        val next = container.autoAccounting.pendingRow(record.id) ?: return@present
                        if (diagnostics.connectedService !== this@PaymentAccessibilityService ||
                            source !in prefs.enabledPaymentSources.first() || !screenAvailable() ||
                            (visit != null && awaitReceiptWindow(visit, trace) != null)) {
                            notifyPending(trace)
                            return@present
                        }
                        if (!request(next, trace, mode == AutoAccountingMode.MANUAL_AMOUNT ||
                                next.amountMinor <= 0) { notifyPending(trace) }) {
                            notifyPending(trace)
                            return@present
                        }
                        liveOverlayMissingMerchant = next.merchant.isNullOrBlank() && next.suggestedNote.isBlank()
                        try {
                            if (visit != null) watchForeground(visit)
                            overlay.awaitRemoval()
                        } finally {
                            liveOverlayMissingMerchant = false
                        }
                    }
                } finally {
                    queuedPresentationIds.remove(record.id)
                }
            } catch (cancelled: CancellationException) {
                if (!persisted) rollbackPendingScreenReceipt()
                throw cancelled
            } catch (error: Exception) {
                if (!persisted) {
                    rollbackPendingScreenReceipt()
                    if (visit != null) gate.release(visit, signal.reference)
                }
                if (persisted) notifyPending(trace)
                diagnostics.log(trace, PaymentStep.QUEUE, if (persisted) "已保留待确认记录" else "入队失败 · 允许重试")
                diagnostics.error(trace, "待确认记录入队或弹窗调度", error)
            }
        }
    }

    private suspend fun awaitReceiptWindow(visit: ReceiptVisit, trace: DiagnosticTrace): String? {
        // WindowManager may publish the new application window after the active root.
        val delays = listOf(40L, 60L, 100L, 180L, 350L)
        for (attempt in 0..delays.size) {
            if (overlay.showing) return "已有确认窗"
            if (visit.window.source !in enabled.orEmpty()) return "支付识别已关闭"
            val issue = checkedOverlayIssue(visit, initial = true) ?: return null
            if (attempt == delays.size || issue != WINDOW_PENDING) return issue
            if (attempt == 0) diagnostics.log(trace, PaymentStep.REQUEST, "等待系统同步付款窗口")
            delay(delays[attempt])
        }
        return WINDOW_PENDING
    }

    internal fun runDiagnosticTest(trace: DiagnosticTrace, throughParser: Boolean) {
        val now = System.currentTimeMillis()
        val signal = if (!throughParser) {
            diagnostics.log(trace, PaymentStep.RECOGNITION, "直接进行窗口测试")
            ParsedPaymentSignal("popup-test", PaymentSource.WECHAT.packageName, TransactionType.EXPENSE,
                2600L, "测试商户", "test", now)
        } else {
            val source = PaymentSource.WECHAT
            val mark = SystemClock.elapsedRealtime()
            val sampleGate = PaymentEventGate()
            val window = PaymentWindow(source, 1)
            val checkout = "com.tencent.mm.plugin.wallet.TestCheckoutUI"
            val result = "com.tencent.mm.plugin.wallet.TestPayResultUI"
            diagnostics.log(trace, PaymentStep.EVENT, "本地合成微信收银台与付款结果事件")
            diagnostics.log(trace, PaymentStep.RECOGNITION, "使用正式页面门槛与收据解析器")
            sampleGate.evaluate(window, PaymentNodeAdapter.classify(source, true, checkout), mark)
            val visit = sampleGate.evaluate(window, PaymentNodeAdapter.classify(source, true, result), mark + 1).visit
            if (visit == null) {
                diagnostics.log(trace, PaymentStep.PAGE, "合成事件未进入付款结果页")
                return
            }
            diagnostics.log(trace, PaymentStep.PAGE, "已关联合成收银台和付款结果页")
            val time = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(now))
            parse(source, PaymentNodeAdapter.fromText(listOf(
                "支付成功", "实付金额：¥26.00", "商户：测试商户", "交易单号：SYNTHETIC-001", "支付时间：$time"
            )), { step, detail -> diagnostics.log(trace, step, detail) }) ?: return
        }
        if (throughParser) diagnostics.log(trace, PaymentStep.DEDUP, "测试记录仅在内存传递，跳过与正式账本的去重")
        val sample = PendingAutoRecordEntity(
            sourcePackage = signal.sourcePackage, ruleId = signal.ruleId, amountMinor = signal.amountMinor,
            detectedType = signal.detectedType, merchant = signal.merchant, dedupKey = signal.dedupKey,
            detectedAtEpochMs = now, updatedAtEpochMs = now
        )
        if (request(sample, trace) {}) watchForeground(null)
    }

    private fun request(
        record: PendingAutoRecordEntity,
        trace: DiagnosticTrace,
        forceAmountInput: Boolean = false,
        onAborted: () -> Unit
    ): Boolean {
        diagnostics.log(trace, PaymentStep.REQUEST, "请求 TYPE_ACCESSIBILITY_OVERLAY")
        val blocked = when {
            diagnostics.connectedService !== this -> "服务已断开"
            overlay.showing -> "已有确认窗"
            !screenAvailable() -> "锁屏或屏幕不可交互"
            else -> null
        }
        if (blocked != null) {
            diagnostics.log(trace, PaymentStep.REQUEST, "无法显示 · $blocked")
            return false
        }
        return overlay.show(record, trace, forceAmountInput, onAborted).also {
            if (!it) diagnostics.log(trace, PaymentStep.REQUEST, "系统窗口挂载失败")
        }
    }

    private fun watchForeground(visit: ReceiptVisit?) {
        liveOverlay = visit
        displayWatch?.cancel()
        displayWatch = scope.launch {
            val openedAt = SystemClock.elapsedRealtime()
            while (overlay.showing) {
                delay(350)
                if (!overlay.showing) break
                if (SystemClock.elapsedRealtime() - openedAt >= 180_000) overlay.abort("确认窗已打开三分钟")
                else if (visit != null) checkOverlaySite()
                else {
                    val foreground = try {
                        topPaymentPackage()
                    } catch (error: RuntimeException) {
                        diagnostics.error(null, "核对诊断测试前台", error)
                        null
                    }
                    if (!screenAvailable() || (foreground != null && foreground != packageName)) {
                        overlay.abort("已离开 Billio 测试页面")
                    }
                }
            }
            liveOverlay = null
        }
    }

    private fun watchCheckout() {
        if (checkoutWatch?.isActive == true) return
        checkoutWatch = scope.launch {
            while (gate.trackedSource(SystemClock.elapsedRealtime()) != null) {
                delay(600)
                if (liveOverlay == null) checkCheckoutSite()
            }
        }
    }

    private fun checkCheckoutSite() {
        val now = SystemClock.elapsedRealtime()
        val source = gate.trackedSource(now)
        if (source == null && lastProbe == null) return
        try {
            val foreground = topPaymentPackage()
            lastProbe?.let { target ->
                if (!diagnostics.recording() || !probe.valid(target, now, diagnostics.state.value.session) ||
                    foreground != PaymentSource.WECHAT.packageName || !screenAvailable()) stopInspection()
            }
            if (source == null) return
            if (!screenAvailable() || (foreground != null && foreground != source.packageName)) {
                reset()
                diagnostics.log(DiagnosticTrace(DiagnosticOrigin.LIVE), PaymentStep.PAGE,
                    "已离开付款应用或设备锁屏，清除现场付款资格")
            }
        } catch (error: RuntimeException) {
            stopInspection()
            diagnostics.error(DiagnosticTrace(DiagnosticOrigin.LIVE), "核对收银台前台状态", error)
        }
    }

    private fun topPaymentPackage(): String? {
        val visible = windows
        try {
            val root = visible.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.root ?: return null
            return try { root.packageName?.toString() } finally { root.releaseNode() }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) visible.forEach { it.recycle() }
        }
    }

    private fun checkOverlaySite() {
        val visit = liveOverlay ?: return
        if (!overlay.showing) {
            liveOverlay = null
            return
        }
        val issue = checkedOverlayIssue(visit, initial = false)
        if (issue != null) {
            liveOverlay = null
            overlay.abort(issue)
        }
    }

    private fun checkedOverlayIssue(visit: ReceiptVisit, initial: Boolean): String? = try {
        overlaySiteIssue(visit, initial)
    } catch (error: RuntimeException) {
        diagnostics.error(DiagnosticTrace(DiagnosticOrigin.LIVE, visit.attempt), "检查弹窗前台位置", error)
        "无法核实付款窗口位置"
    }

    private fun overlaySiteIssue(visit: ReceiptVisit, initial: Boolean): String? {
        if (!screenAvailable()) return "锁屏或屏幕不可交互"
        if (!gate.isStillResult(visit) || (initial && !gate.isCurrent(visit, SystemClock.elapsedRealtime()))) {
            return "已经离开现场付款结果页或现场时效已结束"
        }
        if (!isForegroundReceipt(visit.window)) return WINDOW_PENDING
        if (!initial) return null
        val root = receiptRoot(visit.window, note = {}) ?: return "显示前未找到匹配付款根节点"
        return try {
            if (root.windowId == visit.window.id && root.packageName?.toString() == visit.window.source.packageName) null
            else "显示前活动窗口已经变化"
        } finally {
            root.releaseNode()
        }
    }

    private fun receiptRoot(window: PaymentWindow, note: (String) -> Unit, recovery: Boolean = false): AccessibilityNodeInfo? =
        runCatching {
            ReceiptRoots.select(window, rootInActiveWindow, note, { withForeground(window) { it.root } },
                if (recovery) { { recoveryRoot(window) } } else null)
        }.getOrNull()

    private fun clearRecoverySource() {
        runCatching { recoverySource?.node?.releaseNode() }
        recoverySource = null
    }

    private fun rememberRecoverySource(event: AccessibilityEvent, window: PaymentWindow) {
        clearRecoverySource()
        val node = try {
            event.source
        } catch (_: RuntimeException) {
            null
        } ?: return
        val usable = try {
            ReceiptRoots.matches(node, window) && !node.isPassword && !node.isEditable &&
                (Build.VERSION.SDK_INT < 34 || !node.isAccessibilityDataSensitive) &&
                (node.childCount > 0 || !node.text.isNullOrEmpty() || !node.contentDescription.isNullOrEmpty())
        } catch (_: RuntimeException) {
            false
        }
        if (!usable) {
            runCatching { node.releaseNode() }
            return
        }
        recoverySource = RecoverySource(window, node, SystemClock.elapsedRealtime())
    }

    private fun recoveryRoot(window: PaymentWindow): AccessibilityNodeInfo? {
        val saved = recoverySource
        if (saved != null) {
            recoverySource = null
            if (saved.window == window && SystemClock.elapsedRealtime() - saved.at <= 2_000L &&
                ReceiptRoots.matches(saved.node, window)
            ) {
                return saved.node
            }
            saved.node.releaseNode()
        }
        // 第二阶段：同一 windowId 的可见窗口根（如覆盖层导致活动根不是目标窗口）。
        val visible = windows
        var found: AccessibilityNodeInfo? = null
        try {
            for (info in visible) {
                if (info.id != window.id) continue
                val root = info.root ?: continue
                if (found == null && ReceiptRoots.matches(root, window) && root.childCount > 0) found = root
                else root.releaseNode()
            }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) visible.forEach { it.recycle() }
        }
        return found
    }

    private fun cancelOcr() {
        ocrJob?.cancel()
        ocrJob = null
        ocrVisit = null
        ocrTried = null
    }

    private fun ocrEligible(visit: ReceiptVisit): Boolean =
        ocrAllowed && Build.VERSION.SDK_INT >= 30 && screenAvailable() && liveOverlay == null &&
            visit.window.source == PaymentSource.WECHAT &&
            (visit.standalone == PaymentRoute.WECHAT_CONTAINER || visit.standalone == PaymentRoute.WECHAT_WALLET) &&
            gate.isCurrent(visit, SystemClock.elapsedRealtime()) && !gate.isClaimed(visit) &&
            try {
                topPaymentPackage() == PaymentSource.WECHAT.packageName
            } catch (_: RuntimeException) {
                false
            }

    /**
     * 仅将 OCR 作为“无障碍读不到文字”的补位手段，不在可正常读取的页面重复截屏。
     * Billio 更保守：默认关闭；仅用户显式授权、仅微信已适配候选页、每个候选窗口只尝试一次。
     */
    private fun scheduleOcrFallback(visit: ReceiptVisit) {
        if (!ocrEligible(visit) || ocrVisit === visit || ocrTried === visit) return
        // 先确认活动根/备用根是否真读不到可用文字；敏感、密码或可编辑节点不会进入截屏补位。
        val root = receiptRoot(visit.window, {}, recovery = true) ?: run {
            diagnostics.log(DiagnosticTrace(DiagnosticOrigin.LIVE, visit.attempt, visit.window.source.packageName),
                PaymentStep.NODES, "无障碍活动根不可用，已适配候选页准备尝试本机 OCR 补救")
            launchOcr(visit)
            return
        }
        val readable = try {
            PaymentNodeAdapter.read(root, visit.window.source, allowWebView = visit.native).fields != null
        } catch (_: RuntimeException) {
            true
        } finally {
            root.releaseNode()
        }
        if (!readable) launchOcr(visit)
    }

    private fun launchOcr(visit: ReceiptVisit) {
        ocrJob?.cancel()
        ocrVisit = visit
        ocrTried = visit
        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, visit.attempt, visit.window.source.packageName)
        diagnostics.log(trace, PaymentStep.NODES, "无障碍文字不足，尝试本机 OCR 补救（已获用户授权，截图不保存）")
        ocrJob = scope.launch {
            try {
                delay(380L)
                if (!ocrEligible(visit)) return@launch
                val reading = withTimeoutOrNull(6_000L) { getOrCreateOcrFallback().capture() }
                    ?: OcrReading(reason = "截屏或本机文字识别超时")
                if (!ocrEligible(visit)) return@launch
                if (reading.lines.isEmpty()) {
                    diagnostics.log(trace, PaymentStep.NODES, "OCR 未读出可用文字 · ${reading.reason}")
                    return@launch
                }
                // 只有按坐标排好的文字行进入内存解析；不落库、不出现在诊断文本中。
                val fields = PaymentNodeAdapter.fromText(reading.lines)
                val signal = try {
                    ScreenPaymentParser.parse(visit.window.source, fields,
                        { step, message -> diagnostics.log(trace, step, "OCR 补救 · $message") },
                        visit, sessionPrefix.toString(), System.currentTimeMillis(), SystemClock.elapsedRealtime())
                } catch (error: RuntimeException) {
                    diagnostics.error(trace, "OCR 文本校对", error)
                    null
                }
                if (signal == null) {
                    diagnostics.log(trace, PaymentStep.RULE, "OCR 文本未通过强回执校验，不生成账单")
                    return@launch
                }
                if (!ocrEligible(visit)) return@launch
                val ocrSignal = signal.copy(ruleId = signal.ruleId + "-ocr")
                gate.claim(visit, ocrSignal.reference)
                submit(ocrSignal, visit, trace)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                diagnostics.error(trace, "OCR 补救", error)
            } finally {
                if (ocrVisit === visit) {
                    ocrVisit = null
                    ocrJob = null
                }
            }
        }
    }

    private fun isForegroundReceipt(window: PaymentWindow): Boolean = withForeground(window) { true } == true

    private fun <T> withForeground(window: PaymentWindow, read: (AccessibilityWindowInfo) -> T): T? {
        val visible = windows
        try {
            // The IME and our overlay do not replace the top application window.
            val topApp = visible.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            if (topApp == null || topApp.id != window.id ||
                (Build.VERSION.SDK_INT >= 30 && topApp.displayId != Display.DEFAULT_DISPLAY)) {
                return null
            }
            return read(topApp)
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) visible.forEach { it.recycle() }
        }
    }

    private fun screenAvailable(): Boolean {
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return false
        val power = getSystemService(PowerManager::class.java) ?: return false
        return !keyguard.isKeyguardLocked && power.isInteractive
    }

    override fun onInterrupt() {
        reset()
        overlay.abort("系统中断当前无障碍反馈")
        diagnostics.log(null, PaymentStep.SERVICE, "收到 onInterrupt，等待后续系统事件")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (diagnostics.recording() && newConfig.screenWidthDp > 0 && newConfig.screenHeightDp > 0) {
            val spec = calculateAdaptiveLayoutSpec(newConfig.screenWidthDp, newConfig.screenHeightDp)
            diagnostics.log(null, PaymentStep.LAYOUT, "服务配置已变化 · ${PaymentDiagnostics.layoutSummary(spec)}")
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        val hadAccessibilitySources = enabled.orEmpty().any {
            it in setOf(PaymentSource.WECHAT, PaymentSource.ALIPAY, PaymentSource.MERCHANT_APP)
        }
        val interactive = screenAvailable()
        disconnect("系统已解绑无障碍服务")
        if (hadAccessibilitySources) {
            val system = PaymentSystemStatus.read(this)
            if (system.settingEnabled || !interactive) {
                // 系统开关仍开着却被解绑，或息屏/锁屏期间被系统回收，均属于异常掉线，发送单次提醒。
                KeepAliveNotifications.maybeNotifyDisconnected(this, "系统已断开无障碍服务", consumeArm = true)
            } else {
                // 亮屏时开关变为关闭大概率是用户手动关闭，撤防以免后续改用纯通知时反复打扰。
                KeepAliveNotifications.disarmDisconnectAlert(this)
            }
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect("无障碍服务已销毁")
        if (screenOffRegistered) {
            runCatching { unregisterReceiver(screenOff) }
            screenOffRegistered = false
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun disconnect(reason: String) {
        settingsWatch?.cancel()
        displayWatch?.cancel()
        syncKeepAliveForeground(false)
        enabled = null
        reset()
        ocrFallbackInstance?.let { runCatching { it.close() } }
        ocrFallbackInstance = null
        overlay.abort(reason)
        diagnostics.serviceDisconnected(this, reason)
    }

    private fun reset() {
        stopInspection()
        cancelOcr()
        rescan.clear()
        merchantThrottler.reset()
        merchantWindow = null
        incompleteVisit = null
        cachedCheckoutMerchant = null
        liveOverlayMissingMerchant = false
        clearRecoverySource()
        gate.reset()
        inbox.reset()
        lastEventCheck = null
        checkoutWatch?.cancel()
        checkoutWatch = null
        retry?.cancel()
        retry = null
        retryVisit = null
    }

    @SuppressLint("NotificationPermission")
    private fun notifyPending(trace: DiagnosticTrace) {
        val status = postPendingNotification(this)
        diagnostics.journalNotice("备用通知 · ${status ?: "已提交待确认通知"}")
        when (status) {
            null -> diagnostics.log(trace, PaymentStep.NOTIFICATION, "已提交通知给系统，点击可打开待确认")
            else -> diagnostics.log(trace, PaymentStep.NOTIFICATION, status)
        }
    }

    companion object {
        private const val SCAN_GAP_MS = 120L
        private const val CONTAINER_SCAN_GAP_MS = 320L
        private const val CHECKOUT_CACHE_TTL_MS = 90_000L
        private const val NOTICE_PAGE_GRACE_MS = 650L
        private const val NOTICE_FOREGROUND_GRACE_MS = 450L
        private const val NOTICE_IDLE_GRACE_MS = 80L
        /** 完全无感：银行卡通知先到时，等待商户回执补全消费内容的最长时间；超时仍无商户则快速弹出确认窗。 */
        private const val BANK_ENRICH_GRACE_MS = 1_500L
        private const val SCREEN_NOTICE_WINDOW_MS = 3_000L
        private const val WINDOW_PENDING = "已离开付款应用窗口或系统无法核实位置"
        private val ENTRY_ROUTES = setOf(PaymentRoute.SCAN, PaymentRoute.VERIFY, PaymentRoute.CHECKOUT, PaymentRoute.MERCHANT,
            PaymentRoute.TRANSFER, PaymentRoute.RED_PACKET, PaymentRoute.PAY_CODE, PaymentRoute.APP_ENTRY,
            PaymentRoute.WECHAT_CONTAINER, PaymentRoute.WECHAT_WALLET, PaymentRoute.ALIPAY_MSP)
        internal const val OPEN_QUEUE = "com.foldledger.app.action.OPEN_AUTO_PAYMENTS"
        internal const val OPEN_SETTINGS = "com.foldledger.app.action.OPEN_AUTO_ACCOUNTING_SETTINGS"
        internal const val OPEN_EDIT_TRANSACTION = "com.foldledger.app.action.OPEN_EDIT_TRANSACTION"
        internal const val EDIT_TRANSACTION_ID = "com.foldledger.app.extra.EDIT_TRANSACTION_ID"
        internal const val NOTICE_CHANNEL = "auto_accounting_receipts"
        internal const val SAVED_HEADS_UP_CHANNEL = "auto_accounting_saved_heads_up"

        @SuppressLint("NotificationPermission")
        internal fun postPendingNotification(context: android.content.Context): String? {
            return try {
                val notifications = NotificationManagerCompat.from(context)
                if (!notifications.areNotificationsEnabled() || (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                ) {
                    return "未授权通知。可在 Billio 查看待确认账单"
                }
                val manager = context.getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel(NOTICE_CHANNEL, "自动记账", NotificationManager.IMPORTANCE_DEFAULT))
                if (manager.getNotificationChannel(NOTICE_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                    return "自动记账通知渠道已关闭，可手动查看待确认"
                }
                val intent = Intent(context, MainActivity::class.java).setAction(OPEN_QUEUE)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                val entry = PendingIntent.getActivity(context, 612, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                notifications.notify(612, NotificationCompat.Builder(context, NOTICE_CHANNEL)
                    .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("有待确认的账单").setContentIntent(entry)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build())
                null
            } catch (_: RuntimeException) {
                "提交通知失败，可在 Billio 查看待确认账单"
            }
        }

        @SuppressLint("NotificationPermission")
        internal suspend fun postSavedNotification(context: android.content.Context, receipt: AutoAccountingReceipt, preview: Boolean = false): String? {
            return try {
                val notifications = NotificationManagerCompat.from(context)
                if (!notifications.areNotificationsEnabled() || (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                ) return "已自动入账；通知未授权，可在账单中查看"
                val manager = context.getSystemService(NotificationManager::class.java)
                val channel = NotificationChannel(
                    SAVED_HEADS_UP_CHANNEL,
                    "自动记账悬浮提示",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "全自动无感记账完成后通过系统悬浮通知展示简洁结果"
                    setSound(null, null)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 12L)
                }
                manager.createNotificationChannel(channel)
                if (manager.getNotificationChannel(SAVED_HEADS_UP_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                    return "自动记账悬浮通知渠道已关闭"
                }
                val amount = (if (receipt.type == TransactionType.INCOME) "+" else "") + MoneyFormatter.formatDisplay(receipt.amountMinor)
                val icon = CategoryIconRegistry.resolve(context, receipt.iconKey, receipt.primaryName)
                val largeIcon = when {
                    icon.drawableResId != 0 -> CategoryIconAssetLoader.loadDrawable(context, icon.drawableResId, 96)
                    else -> icon.assetPath?.let { CategoryIconAssetLoader.load(context, it, 96) }
                }?.asAndroidBitmap()
                val intent = Intent(context, MainActivity::class.java).setAction(OPEN_EDIT_TRANSACTION)
                    .putExtra(EDIT_TRANSACTION_ID, receipt.transactionId)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                val entry = if (preview) null else PendingIntent.getActivity(context, 613, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val builder = NotificationCompat.Builder(context, SAVED_HEADS_UP_CHANNEL)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("$amount  已记账")
                    .setContentText(receipt.detail)
                    .setSubText(receipt.category)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setTimeoutAfter(6_000L)
                    .setContentIntent(entry)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                if (largeIcon != null) builder.setLargeIcon(largeIcon)
                notifications.notify(if (preview) 614 else 613, builder.build())
                null
            } catch (_: RuntimeException) {
                "已自动入账；结果通知提交失败，可在账单中查看"
            }
        }
    }
}

@Suppress("DEPRECATION")
internal fun AccessibilityNodeInfo.releaseNode() {
    if (Build.VERSION.SDK_INT < 33) recycle()
}
