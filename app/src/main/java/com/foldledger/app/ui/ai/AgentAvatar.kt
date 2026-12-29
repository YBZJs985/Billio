package com.foldledger.app.ui.ai

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.components.LocalReduceMotion
import kotlinx.coroutines.delay
import org.json.JSONObject

enum class BloubRenderStatus {
    LOADING,
    READY,
    LOST,
    UNAVAILABLE,
    ERROR;

    companion object {
        fun fromWire(value: String): BloubRenderStatus = when (value.lowercase()) {
            "ready" -> READY
            "lost" -> LOST
            "unavailable" -> UNAVAILABLE
            else -> ERROR
        }
    }
}

private const val BLOUB_ASSET_URL = "file:///android_asset/bloub/index.html"
private const val BLOUB_BRIDGE_NAME = "BillioBloubBridge"
private const val BLOUB_LOG_TAG = "BillioBloub"
private const val READY_FALLBACK_TIMEOUT_MS = 8_000L

/**
 * Single-instance Bloub 3.0 avatar component for Billio conversational bookkeeping.
 *
 * - Keeps one WebView + one `mountAvatar` handle alive and mutates only `state`/options via JSBridge.
 * - Automatically destroys WebGL resources immediately on unmount or fallback degradation.
 * - Pauses playback when host lifecycle pauses/stops, when [paused] is true, or under reduced-motion
 *   (showing the state's representative frame).
 * - Falls back seamlessly to [AgentAvatarStaticFrame] whenever WebGL 2 is unavailable, not yet ready,
 *   context-lost, or reports a material/render error.
 * - Passes finger touch events through to Compose so list scrolling / pull-to-history / IME dismiss never break,
 *   while still forwarding mouse/stylus hover for Bloub `follow=true`.
 * - Denies all browser permission requests (zero microphone / audio usage).
 */
@Composable
internal fun AgentAvatar(
    state: AgentAvatarState,
    size: Dp,
    modifier: Modifier = Modifier,
    gesture: AgentAvatarGesture? = null,
    gestureSeq: Long = 0L,
    follow: Boolean = state == AgentAvatarState.IDLE,
    paused: Boolean = false,
    themeDark: Boolean = FoldLedgerColors.isDark,
    enableWebGl: Boolean = true,
    onRenderStatus: ((BloubRenderStatus) -> Unit)? = null,
) {
    val inspection = LocalInspectionMode.current
    val reducedMotion = LocalReduceMotion.current
    var lifecyclePaused by remember { mutableStateOf(false) }
    var renderStatus by remember {
        mutableStateOf(if (enableWebGl && !inspection) BloubRenderStatus.LOADING else BloubRenderStatus.UNAVAILABLE)
    }
    var bootReady by remember { mutableStateOf(false) }
    var hostFailed by remember { mutableStateOf(!enableWebGl || inspection) }
    var lastHandledGestureSeq by remember { mutableLongStateOf(gestureSeq) }
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val effectivePaused = paused || lifecyclePaused || reducedMotion
    val effectiveFollow = follow && state == AgentAvatarState.IDLE && !effectivePaused
    val sizeCssPx = size.value.toInt().coerceAtLeast(24)

    fun updateRenderStatus(next: BloubRenderStatus) {
        if (renderStatus != next) {
            Log.d(BLOUB_LOG_TAG, "renderStatus $renderStatus -> $next")
            renderStatus = next
            onRenderStatus?.invoke(next)
        }
    }

    fun releaseWebView() {
        val view = webViewRef[0]
        webViewRef[0] = null
        if (view != null) {
            runCatching {
                view.evaluateJavascript("window.BillioBloub&&window.BillioBloub.destroy();", null)
                view.removeJavascriptInterface(BLOUB_BRIDGE_NAME)
                view.stopLoading()
                view.loadUrl("about:blank")
                view.destroy()
            }
        }
    }

    fun failToFallback(status: BloubRenderStatus) {
        if (hostFailed) return
        hostFailed = true
        bootReady = false
        updateRenderStatus(status)
        releaseWebView()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        lifecyclePaused = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        lifecyclePaused = true
        webViewRef[0]?.onPause()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        lifecyclePaused = false
        webViewRef[0]?.onResume()
    }

    // Timeout guard: if WebGL 2 fails to report ready (e.g. headless/test/restricted GPU),
    // release WebView immediately and stay on the static vector fallback.
    LaunchedEffect(enableWebGl, inspection, renderStatus, hostFailed) {
        if (!enableWebGl || inspection || renderStatus == BloubRenderStatus.READY || hostFailed) return@LaunchedEffect
        delay(READY_FALLBACK_TIMEOUT_MS)
        if (!hostFailed && renderStatus == BloubRenderStatus.LOADING) {
            failToFallback(BloubRenderStatus.UNAVAILABLE)
        }
    }

    // Sync state / theme / size / pause / follow to the existing AvatarHandle without recreating.
    LaunchedEffect(bootReady, state, themeDark, sizeCssPx, effectivePaused, effectiveFollow, hostFailed) {
        val view = webViewRef[0] ?: return@LaunchedEffect
        if (!bootReady || hostFailed) return@LaunchedEffect
        val payload = JSONObject().apply {
            put("state", state.wireName)
            put("theme", if (themeDark) "dark" else "light")
            put("size", sizeCssPx)
            put("paused", effectivePaused)
            put("follow", effectiveFollow)
        }.toString()
        view.evaluateJavascript(
            "window.BillioBloub&&window.BillioBloub.apply(${JSONObject.quote(payload)});",
            null,
        )
    }

    // Trigger one-shot gesture (e.g. wink on bookkeeping success) via AvatarHandle.play().
    LaunchedEffect(bootReady, gestureSeq, gesture, effectivePaused, state, hostFailed) {
        if (gestureSeq <= lastHandledGestureSeq) return@LaunchedEffect
        if (hostFailed || gesture == null || effectivePaused || state == AgentAvatarState.SLEEP) {
            lastHandledGestureSeq = gestureSeq
            return@LaunchedEffect
        }
        if (!bootReady) return@LaunchedEffect
        val view = webViewRef[0] ?: return@LaunchedEffect
        lastHandledGestureSeq = gestureSeq
        view.evaluateJavascript(
            "window.BillioBloub&&window.BillioBloub.play(${JSONObject.quote(gesture.wireName)});",
            null,
        )
    }

    val hostActive = enableWebGl && !inspection && !hostFailed
    val showWebGlLayer = hostActive && renderStatus == BloubRenderStatus.READY

    Box(
        modifier = modifier
            .size(size)
            .testTag("agent_avatar_${state.wireName}")
            .semantics { contentDescription = "记账助手" },
        contentAlignment = Alignment.Center,
    ) {
        // Always present beneath WebView for instant first frame and seamless fallback on error/unavailable.
        AgentAvatarStaticFrame(
            state = state,
            size = size,
            themeDark = themeDark,
            modifier = Modifier.alpha(if (showWebGlLayer) 0f else 1f),
        )

        if (hostActive) {
            DisposableEffect(Unit) {
                onDispose { releaseWebView() }
            }
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("agent_avatar_webgl"),
                factory = { context ->
                    runCatching {
                        createBloubWebView(
                            context = context,
                            mainHandler = mainHandler,
                            onBootReady = {
                                if (!hostFailed) {
                                    Log.d(BLOUB_LOG_TAG, "bootReady")
                                    bootReady = true
                                }
                            },
                            onStatus = { status ->
                                if (hostFailed) return@createBloubWebView
                                if (status == BloubRenderStatus.UNAVAILABLE || status == BloubRenderStatus.ERROR) {
                                    failToFallback(status)
                                } else {
                                    updateRenderStatus(status)
                                }
                            },
                            onHardFailure = {
                                failToFallback(BloubRenderStatus.UNAVAILABLE)
                            },
                        ).also { view ->
                            webViewRef[0] = view
                        }
                    }.getOrElse {
                        Log.w(BLOUB_LOG_TAG, "WebView init failed, using static fallback", it)
                        mainHandler.post { failToFallback(BloubRenderStatus.UNAVAILABLE) }
                        android.view.View(context)
                    }
                },
                update = { view ->
                    // Keep WebView VISIBLE during LOADING/READY so Chromium schedules rAF & IntersectionObserver
                    // (transparent background already reveals the static fallback underneath with zero flash).
                    val keepVisible = hostActive && (renderStatus == BloubRenderStatus.LOADING || showWebGlLayer)
                    view.visibility = if (keepVisible) {
                        android.view.View.VISIBLE
                    } else {
                        android.view.View.INVISIBLE
                    }
                    if (view is BloubHostWebView) {
                        view.allowPointerFollow = showWebGlLayer && effectiveFollow
                    }
                },
            )
        }
    }
}

private class BloubJsBridge(
    private val mainHandler: Handler,
    private val onBoot: () -> Unit,
    private val onStatusChange: (BloubRenderStatus) -> Unit,
) {
    @JavascriptInterface
    fun onBootReady() {
        mainHandler.post { onBoot() }
    }

    @JavascriptInterface
    fun onRenderStatus(status: String, @Suppress("UNUSED_PARAMETER") cause: String) {
        val parsed = BloubRenderStatus.fromWire(status)
        mainHandler.post { onStatusChange(parsed) }
    }

    @JavascriptInterface
    fun onMaterialError(@Suppress("UNUSED_PARAMETER") detail: String) {
        mainHandler.post { onStatusChange(BloubRenderStatus.ERROR) }
    }
}

private class BloubHostWebView(context: android.content.Context) : WebView(context) {
    @Volatile
    var allowPointerFollow: Boolean = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (!allowPointerFollow || event == null) return false
        // Bloub pointer tracking ignores touch input; never steal finger scrolling/pull gestures from Compose.
        val toolType = if (event.pointerCount > 0) event.getToolType(0) else MotionEvent.TOOL_TYPE_FINGER
        if (toolType == MotionEvent.TOOL_TYPE_FINGER) return false
        return super.onTouchEvent(event)
    }

    override fun onHoverEvent(event: MotionEvent?): Boolean {
        if (!allowPointerFollow) return false
        return super.onHoverEvent(event)
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createBloubWebView(
    context: android.content.Context,
    mainHandler: Handler,
    onBootReady: () -> Unit,
    onStatus: (BloubRenderStatus) -> Unit,
    onHardFailure: () -> Unit,
): WebView {
    val webView = BloubHostWebView(context)
    webView.layoutParams = android.view.ViewGroup.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
    )
    webView.setBackgroundColor(AndroidColor.TRANSPARENT)
    webView.overScrollMode = WebView.OVER_SCROLL_NEVER
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false
    webView.isFocusable = false
    webView.isFocusableInTouchMode = false

    val settings = webView.settings
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = false
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mediaPlaybackRequiresUserGesture = true
    settings.cacheMode = WebSettings.LOAD_NO_CACHE

    val bridge = BloubJsBridge(
        mainHandler = mainHandler,
        onBoot = onBootReady,
        onStatusChange = onStatus,
    )
    webView.addJavascriptInterface(bridge, BLOUB_BRIDGE_NAME)

    webView.webChromeClient = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest?) {
            // Strictly deny any audio/video/microphone permission requests.
            request?.deny()
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            if (consoleMessage != null) {
                Log.d(
                    BLOUB_LOG_TAG,
                    "js[${consoleMessage.messageLevel()}] ${consoleMessage.message()} (${consoleMessage.lineNumber()})",
                )
            }
            return true
        }
    }

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val uri = request?.url?.toString().orEmpty()
            return uri != BLOUB_ASSET_URL
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) {
                mainHandler.post { onHardFailure() }
            }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            mainHandler.post { onHardFailure() }
            return true
        }
    }

    runCatching {
        webView.loadUrl(BLOUB_ASSET_URL)
    }.onFailure {
        mainHandler.post { onHardFailure() }
    }
    return webView
}
