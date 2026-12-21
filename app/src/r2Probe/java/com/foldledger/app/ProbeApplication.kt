package com.foldledger.app

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager.LayoutParams
import kotlinx.coroutines.*
import java.io.File

/** Test APK only. No global settings. Loss of adb expires the foreground window override. */
class ProbeApplication : FoldLedgerApplication(), Application.ActivityLifecycleCallbacks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitor: Job? = null
    private val collector by lazy { Handler(HandlerThread("r2-frames").apply { start() }.looper) }
    private var owner: Activity? = null
    private val frames = Window.OnFrameMetricsAvailableListener { _, m, missed ->
        val line = listOf(FrameMetrics.INTENDED_VSYNC_TIMESTAMP, FrameMetrics.TOTAL_DURATION,
            FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION,
            FrameMetrics.COMMAND_ISSUE_DURATION, FrameMetrics.SWAP_BUFFERS_DURATION)
            .joinToString(",") { m.getMetric(it).toString() }
        File(filesDir, "frames.csv").appendText("$line,$missed\n")
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityResumed(a: Activity) {
        if (a !is MainActivity) return
        owner = a
        val window = a.window
        window.addOnFrameMetricsAvailableListener(frames, collector)
        val keyguard = getSystemService(KeyguardManager::class.java)
        monitor = scope.launch {
            var last: Float? = null
            while (isActive) {
                val lease = withContext(Dispatchers.IO) {
                    runCatching {
                        val (end, dim) = File(filesDir, "ui-lease").readText().trim().split(" ")
                        dim.toFloat().takeIf { it > 0f && it <= .10f &&
                            (end.toLong() - SystemClock.elapsedRealtime()) in 1L..8000L }
                    }.getOrNull()
                }
                val value = lease.takeUnless { keyguard.isKeyguardLocked || keyguard.isDeviceLocked }
                if (last != value) {
                    applyWindow(window, value)
                    last = value
                }
                delay(500)
            }
        }
    }

    private fun applyWindow(w: Window, dim: Float?) {
        if (dim == null) w.clearFlags(LayoutParams.FLAG_KEEP_SCREEN_ON)
        else w.addFlags(LayoutParams.FLAG_KEEP_SCREEN_ON)
        w.attributes = w.attributes.apply { screenBrightness = dim ?: LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    override fun onActivityPaused(a: Activity) {
        if (a !== owner) return
        monitor?.cancel()
        a.window.removeOnFrameMetricsAvailableListener(frames)
        applyWindow(a.window, null)
        owner = null
    }
    override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
    override fun onActivityStarted(a: Activity) = Unit
    override fun onActivityStopped(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(a: Activity) = Unit
}
