package com.foldledger.app.ui.autoaccounting

import com.foldledger.app.ui.components.liquidPreview
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.data.AppThemeMode
import com.foldledger.app.core.designsystem.FoldLedgerDesignTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import com.foldledger.app.ui.components.LocalPaymentWindow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.foldledger.app.core.adaptive.FoldingPosture
import com.foldledger.app.core.adaptive.WindowPostureObserver
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.data.autoaccounting.AutoAccountingRepository
import com.foldledger.app.core.data.autoaccounting.AutoAccountingReceipt
import com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService
import com.foldledger.app.core.data.autoaccounting.DiagnosticOrigin
import com.foldledger.app.core.data.autoaccounting.DiagnosticTrace
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentStep
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.rememberFeedbackController
import com.foldledger.app.ui.components.rememberSystemReduceMotion
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.core.model.MoneyFormatter
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToInt

/** Hosts the existing payment modal in the connected service's Android accessibility window. */
internal class PaymentOverlayWindow(
    private val service: AccessibilityService,
    private val diagnostics: PaymentDiagnostics,
    private val repository: AutoAccountingRepository
) {
    private val manager get() = displayContext.getSystemService(WindowManager::class.java)

    private val displayContext: Context by lazy {
        if (Build.VERSION.SDK_INT >= 31) {
            val display = service.getSystemService(android.hardware.display.DisplayManager::class.java)
                .getDisplay(Display.DEFAULT_DISPLAY)
            service.createWindowContext(display, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
        } else service
    }

    private var current: Window? = null
    private var currentSummary: SummaryWindow? = null
    val showing: Boolean get() = current != null
    val currentRecordId: Long? get() = current?.recordId

    suspend fun awaitRemoval() { current?.removed?.await() }

    fun show(
        record: PendingAutoRecordEntity,
        trace: DiagnosticTrace,
        forceAmountInput: Boolean = false,
        onAborted: () -> Unit
    ): Boolean {
        if (showing) return false
        val window = try {
            Window(record, trace, forceAmountInput, onAborted)
        } catch (error: RuntimeException) {
            diagnostics.error(trace, "初始化无障碍窗口", error)
            return false
        }
        current = window
        return try {
            manager.addView(window.root, window.attributes())
            window.root.postDelayed(window.mountTimeout, 2_500)
            true
        } catch (error: RuntimeException) {
            diagnostics.error(trace, "挂载无障碍窗口", error)
            remove(window)
            false
        }
    }

    /** System-context changes remove a window immediately, including when its exit is running. */
    fun abort(reason: String) {
        current?.let { window ->
            diagnostics.log(window.trace, PaymentStep.ACTION, "系统撤下弹窗 · $reason")
            val needsFallback = window.open.value
            remove(window)
            if (needsFallback) window.onAborted()
        }
        currentSummary?.let { summary ->
            diagnostics.log(summary.trace, PaymentStep.ACTION, "系统撤下悬浮结果 · $reason")
            removeSummary(summary)
        }
    }

    private fun remove(window: Window) {
        if (current !== window) return
        current = null
        window.root.removeCallbacks(window.mountTimeout)
        window.root.removeCallbacks(window.exitTimeout)
        try {
            if (window.root.parent != null) manager.removeViewImmediate(window.root)
        } catch (error: RuntimeException) {
            diagnostics.error(window.trace, "移除无障碍窗口", error)
        } finally {
            window.destroy()
            window.removed.complete(Unit)
        }
    }

    fun showSummary(receipt: AutoAccountingReceipt, trace: DiagnosticTrace): Boolean {
        if (showing) return false
        currentSummary?.let(::removeSummary)
        val summary = try {
            SummaryWindow(receipt, trace)
        } catch (error: RuntimeException) {
            diagnostics.error(trace, "初始化无感记账悬浮条", error)
            return false
        }
        currentSummary = summary
        return try {
            manager.addView(summary.root, summary.attributes())
            summary.root.postDelayed(summary.dismiss, 6_000L)
            true
        } catch (error: RuntimeException) {
            diagnostics.error(trace, "挂载无感记账悬浮条", error)
            removeSummary(summary)
            false
        }
    }

    private fun removeSummary(summary: SummaryWindow) {
        if (currentSummary !== summary) return
        currentSummary = null
        summary.root.removeCallbacks(summary.dismiss)
        try {
            if (summary.root.parent != null) manager.removeViewImmediate(summary.root)
        } catch (error: RuntimeException) {
            diagnostics.error(summary.trace, "移除无感记账悬浮条", error)
        } finally {
            summary.destroy()
        }
    }

    /** 完全无感模式的短时结果条。只占自身大小，不遮挡或拦截其它区域的触摸。 */
    private inner class SummaryWindow(
        private val receipt: AutoAccountingReceipt,
        val trace: DiagnosticTrace
    ) : SavedStateRegistryOwner, LifecycleOwner {
        private val hostLifecycle = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = hostLifecycle
        private val saved = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = saved.savedStateRegistry
        val dismiss = Runnable { removeSummary(this) }
        val root = FrameLayout(displayContext)
        private val compose = ComposeView(displayContext)

        private fun openEditor() {
            val intent = Intent(service, com.foldledger.app.MainActivity::class.java)
                .setAction(PaymentAccessibilityService.OPEN_EDIT_TRANSACTION)
                .putExtra(PaymentAccessibilityService.EDIT_TRANSACTION_ID, receipt.transactionId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP)
            runCatching { service.startActivity(intent) }
                .onFailure { diagnostics.error(trace, "从悬浮结果打开账单编辑", it) }
            removeSummary(this)
        }

        init {
            saved.performAttach()
            saved.performRestore(null)
            hostLifecycle.currentState = Lifecycle.State.CREATED
            root.setViewTreeLifecycleOwner(this)
            root.setViewTreeSavedStateRegistryOwner(this)
            root.addView(compose, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    hostLifecycle.currentState = Lifecycle.State.RESUMED
                }

                override fun onViewDetachedFromWindow(view: View) {
                    if (currentSummary === this@SummaryWindow) view.post {
                        if (currentSummary === this@SummaryWindow) removeSummary(this@SummaryWindow)
                    }
                }
            })
            compose.setContent {
                val appPrefs = (service.application as? FoldLedgerApplication)?.appContainer?.preferencesRepository
                val themeMode by remember(appPrefs) {
                    appPrefs?.themeMode ?: flowOf(AppThemeMode.FOLLOW_SYSTEM)
                }.collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
                val dark = when (themeMode) {
                    AppThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.DARK -> true
                }
                FoldLedgerDesignTheme(darkTheme = dark) {
                    SavedReceiptBanner(receipt, ::openEditor)
                }
            }
        }

        @Suppress("DEPRECATION")
        fun attributes() = WindowManager.LayoutParams(
            minOf(
                (400 * displayContext.resources.displayMetrics.density).toInt(),
                (displayContext.resources.displayMetrics.widthPixels - (16 * displayContext.resources.displayMetrics.density).toInt()).coerceAtLeast(240)
            ),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            title = "Billio 自动记账结果"
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        fun destroy() {
            hostLifecycle.currentState = Lifecycle.State.DESTROYED
            compose.disposeComposition()
        }
    }

    private inner class Window(
        record: PendingAutoRecordEntity,
        val trace: DiagnosticTrace,
        val forceAmountInput: Boolean,
        val onAborted: () -> Unit
    ) : SavedStateRegistryOwner, LifecycleOwner {
        val recordId: Long = record.id
        private val hostLifecycle = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = hostLifecycle
        private val saved = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = saved.savedStateRegistry

        val removed = kotlinx.coroutines.CompletableDeferred<Unit>()
        val open = mutableStateOf(true)
        private var backAction: (() -> Unit)? = null
        private var firstFrameRequested = false
        private var frameVisible = false
        private val attachedBars = mutableStateOf(Insets.NONE)
        val mountTimeout = Runnable {
            if (current === this && !frameVisible) {
                diagnostics.log(trace, PaymentStep.VISIBLE, "等待首帧超时")
                abort("未显示")
            }
        }
        val exitTimeout = Runnable { remove(this) }
        val root = object : FrameLayout(displayContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && backAction != null) {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) backAction?.invoke()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        private val compose = ComposeView(displayContext)

        init {
            saved.performAttach()
            saved.performRestore(null)
            hostLifecycle.currentState = Lifecycle.State.CREATED
            root.setViewTreeLifecycleOwner(this)
            root.setViewTreeSavedStateRegistryOwner(this)
            ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
                attachedBars.value = insets.systemSafeArea()
                insets
            }
            if (Build.VERSION.SDK_INT >= 33) installBackCallback(root) { backAction?.invoke() }
            root.addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                    hostLifecycle.currentState = Lifecycle.State.RESUMED
                    diagnostics.log(trace, PaymentStep.ATTACHED, "TYPE_ACCESSIBILITY_OVERLAY 已挂载")
                }

                override fun onViewDetachedFromWindow(view: View) {
                    if (current === this@Window) android.os.Handler(service.mainLooper).post {
                        if (current === this@Window) abort("Android 已移除窗口")
                    }
                }
            })
            compose.setContent {
                val appPrefs = (service.application as? FoldLedgerApplication)?.appContainer?.preferencesRepository
                val themeMode by remember(appPrefs) {
                    appPrefs?.themeMode ?: flowOf(AppThemeMode.FOLLOW_SYSTEM)
                }.collectAsStateWithLifecycle(initialValue = AppThemeMode.FOLLOW_SYSTEM)
                val systemDark = isSystemInDarkTheme()
                val resolvedDark = when (themeMode) {
                    AppThemeMode.FOLLOW_SYSTEM -> systemDark
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.DARK -> true
                }
                FoldLedgerDesignTheme(darkTheme = resolvedDark) {
                    val feedback = rememberFeedbackController()
                    val reduceMotion = rememberSystemReduceMotion()
                    val density = LocalDensity.current
                    val layoutInfo = remember {
                        if (Build.VERSION.SDK_INT < 31) flowOf(null)
                        else WindowInfoTracker.getOrCreate(displayContext).windowLayoutInfo(displayContext)
                            .catch { diagnostics.error(trace, "读取弹窗折叠姿态", it) }
                    }.collectAsStateWithLifecycle(initialValue = null as WindowLayoutInfo?).value
                    val posture = layoutInfo?.let { WindowPostureObserver.mapWindowLayoutInfo(it, density.density) }
                        ?: FoldingPosture.Flat

                    CompositionLocalProvider(
                        LocalFeedbackController provides feedback,
                        LocalReduceMotion provides reduceMotion,
                        LocalPaymentWindow provides true
                    ) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val width = maxWidth.value.roundToInt()
                            val height = maxHeight.value.roundToInt()
                            val configuration = LocalConfiguration.current
                            val bars = attachedBars.value
                            val stableBars = remember(configuration, width, height, bars) {
                                if (Build.VERSION.SDK_INT >= 30) {
                                    val maximum = WindowInsetsCompat.toWindowInsetsCompat(manager.currentWindowMetrics.windowInsets)
                                    Insets.max(bars, maximum.systemSafeArea())
                                } else bars
                            }
                            val layout = calculateAdaptiveLayoutSpec(width, height, posture)
                            val hinge = layoutInfo?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull { it.isSeparating }
                            var panelWidth = width
                            var panelHeight = height
                            val panelRegion = if (hinge == null) PaddingValues(0.dp) else when (hinge.orientation) {
                                FoldingFeature.Orientation.VERTICAL -> {
                                    val left = (hinge.bounds.left / density.density).roundToInt().coerceIn(0, width)
                                    val right = (hinge.bounds.right / density.density).roundToInt().coerceIn(left, width)
                                    panelWidth = maxOf(left, width - right)
                                    if (left > width - right) PaddingValues(end = (width - left).dp)
                                    else PaddingValues(start = right.dp)
                                }
                                else -> {
                                    val top = (hinge.bounds.top / density.density).roundToInt().coerceIn(0, height)
                                    val bottom = (hinge.bounds.bottom / density.density).roundToInt().coerceIn(top, height)
                                    panelHeight = maxOf(top, height - bottom)
                                    if (top > height - bottom) PaddingValues(bottom = (height - top).dp)
                                    else PaddingValues(top = bottom.dp)
                                }
                            }
                            val spec = if (hinge == null) layout else
                                calculateAdaptiveLayoutSpec(panelWidth, panelHeight, FoldingPosture.Flat)
                            LaunchedEffect(layout, spec.layoutMode) {
                                diagnostics.log(trace, PaymentStep.LAYOUT, PaymentDiagnostics.layoutSummary(layout) +
                                    if (hinge == null) "" else "；确认窗位于单侧 ${panelWidth}×${panelHeight} dp")
                            }
                            val categories by repository.categoriesFor(record).collectAsStateWithLifecycle(emptyList())
                            val latest by remember(record.id) {
                                if (trace.origin == DiagnosticOrigin.LIVE) repository.observeRow(record.id)
                                else flowOf(record)
                            }.collectAsStateWithLifecycle(initialValue = record)
                            PaymentConfirmation(
                                latest ?: record, categories, repository, spec, diagnostics, trace,
                                test = trace.origin != DiagnosticOrigin.LIVE,
                                embedded = true, panelRegion = panelRegion,
                                fallbackSafeInsets = WindowInsets(stableBars.left, stableBars.top, stableBars.right, stableBars.bottom),
                                forceAmountInput = forceAmountInput,
                                open = open.value,
                                onBackRequest = { backAction = it }, onPanelLaidOut = ::awaitFrame,
                                onExitFinished = { remove(this@Window) }
                            ) {
                                open.value = false
                                root.postDelayed(exitTimeout, 1_000)
                            }
                        }
                    }
                }
            }
        }

        @Suppress("DEPRECATION") // Existing edge-to-edge Compose IME contract on older Android releases.
        fun attributes() = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "Billio 自动记账"
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }

        private fun awaitFrame() {
            if (firstFrameRequested || current !== this) return
            firstFrameRequested = true
            if (Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated) {
                root.viewTreeObserver.registerFrameCommitCallback { root.post { onFrame(committed = true) } }
            } else {
                val observer = root.viewTreeObserver
                observer.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
                    override fun onDraw() {
                        root.post {
                            if (observer.isAlive) observer.removeOnDrawListener(this)
                            onFrame(committed = false)
                        }
                    }
                })
            }
            root.postInvalidateOnAnimation()
        }

        private fun onFrame(committed: Boolean) {
            if (current !== this || frameVisible) return
            frameVisible = true
            root.removeCallbacks(mountTimeout)
            diagnostics.log(trace, PaymentStep.VISIBLE,
                if (committed) "确认窗首帧已提交" else "确认窗已执行首帧绘制（软件画布）")
        }

        fun destroy() {
            hostLifecycle.currentState = Lifecycle.State.DESTROYED
            compose.disposeComposition()
        }
    }

    private fun WindowInsetsCompat.systemSafeArea(): Insets =
        getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())

    @androidx.annotation.RequiresApi(33)
    private fun installBackCallback(root: FrameLayout, onBack: () -> Unit) {
        val callback = OnBackInvokedCallback(onBack)
        var dispatcher: OnBackInvokedDispatcher? = null
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                dispatcher = view.findOnBackInvokedDispatcher()
                dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            }

            override fun onViewDetachedFromWindow(view: View) {
                dispatcher?.unregisterOnBackInvokedCallback(callback)
                dispatcher = null
            }
        })
    }
}

@androidx.compose.runtime.Composable
internal fun SavedReceiptBanner(receipt: AutoAccountingReceipt, onEdit: () -> Unit) {
    val category = receipt.category
    val detail = receipt.detail
    val amount = (if (receipt.type == com.foldledger.app.core.model.TransactionType.INCOME) "+" else "") + MoneyFormatter.formatDisplay(receipt.amountMinor)
    FoldLedgerCard(
        modifier = Modifier.widthIn(max = 400.dp).padding(top = 48.dp, start = 12.dp, end = 12.dp, bottom = 10.dp)
            .then(if (liquidPreview) Modifier else Modifier.border(1.dp, FoldLedgerColors.InputBorder,
                com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens.CardShape)),
        floating = true,
        onClick = onEdit
    ) {
        Row(
            Modifier.semantics { contentDescription = if (receipt.transactionId == 0L) "预览 $amount，$category，点按关闭" else "已记账 $amount，$category，$detail，点按修改" },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.foldledger.app.ui.ledger.TransactionIconBadge(receipt.displayIcon, CategoryIconSlot.LEDGER_LIST.sizeDp) {
                CategoryIconView(receipt.iconKey, CategoryIconSlot.LEDGER_LIST, receipt.primaryName)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = detail,
                    color = RedesignTokens.InkPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (detail == category) "已记账" else "$category · 已记账",
                    color = FoldLedgerColors.IncomeGreen,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1
                )
            }
            Text(
                text = amount,
                color = RedesignTokens.InkPrimary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                maxLines = 1
            )
        }
    }
}
