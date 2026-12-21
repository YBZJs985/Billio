package com.foldledger.app.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.foldledger.app.R
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger

internal enum class FeedbackCue {
    Key,
    Tick,
    Saved
}

internal enum class KeySoundStyle(
    @RawRes val resId: Int,
    val label: String
) {
    CRISP(R.raw.fold_key, "清脆机械"),
    WOODEN(R.raw.fold_key_wood, "温润木鱼"),
    DROPLET(R.raw.fold_key_water, "灵动水滴"),
    SOFT_TAP(R.raw.fold_key_soft, "轻柔静音");

    companion object {
        fun fromNameOrDefault(name: String?): KeySoundStyle =
            entries.firstOrNull { it.name == name } ?: CRISP
    }
}

internal enum class SaveSoundStyle(
    @RawRes val resId: Int,
    val label: String
) {
    CHIME(R.raw.fold_saved, "清脆确认"),
    COIN(R.raw.fold_saved_coin, "金币落袋"),
    BELL(R.raw.fold_saved_bell, "双铃悦耳"),
    MARIMBA(R.raw.fold_saved_marimba, "暖阳木琴");

    companion object {
        fun fromNameOrDefault(name: String?): SaveSoundStyle =
            entries.firstOrNull { it.name == name } ?: CHIME
    }
}

internal class FeedbackController(private val context: Context) {
    private val preferences = context.getSharedPreferences("interaction_feedback", Context.MODE_PRIVATE)
    private val audio: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sampleIds = ConcurrentHashMap<Int, Int>()
    private val readyIds = CopyOnWriteArraySet<Int>()
    private val poolGeneration = AtomicInteger(0)
    private var readyVersion by mutableIntStateOf(0)
    private var pool: SoundPool? = null
    private var activeStream = 0
    private var lastTickAt = -100L
    private var lastKeyAt = -100L
    private var lastSaveAt = -300L
    private var pendingPreviewCue: FeedbackCue? = null
    private var pendingPreviewResId: Int? = null
    private var pendingPreviewView: WeakReference<View>? = null

    var keySoundEnabled by mutableStateOf(readInitialSoundPref("key_sound"))
        private set
    var saveSoundEnabled by mutableStateOf(readInitialSoundPref("save_sound"))
        private set
    var hapticEnabled by mutableStateOf(preferences.getBoolean("haptic", true))
        private set
    var keySoundStyle by mutableStateOf(
        KeySoundStyle.fromNameOrDefault(preferences.getString("key_sound_style", null))
    )
        private set
    var saveSoundStyle by mutableStateOf(
        SaveSoundStyle.fromNameOrDefault(preferences.getString("save_sound_style", null))
    )
        private set

    val soundEnabled: Boolean
        get() = keySoundEnabled || saveSoundEnabled

    private fun readInitialSoundPref(key: String): Boolean {
        return if (preferences.contains(key)) {
            preferences.getBoolean(key, false)
        } else {
            preferences.getBoolean("sound", false)
        }
    }

    fun setSound(enabled: Boolean) {
        keySoundEnabled = enabled
        saveSoundEnabled = enabled
        preferences.edit()
            .putBoolean("sound", enabled)
            .putBoolean("key_sound", enabled)
            .putBoolean("save_sound", enabled)
            .apply()
        syncAudioLifecycle()
    }

    fun setKeySound(enabled: Boolean) {
        keySoundEnabled = enabled
        preferences.edit()
            .putBoolean("key_sound", keySoundEnabled)
            .putBoolean("save_sound", saveSoundEnabled)
            .putBoolean("sound", keySoundEnabled || saveSoundEnabled)
            .apply()
        syncAudioLifecycle()
    }

    fun setSaveSound(enabled: Boolean) {
        saveSoundEnabled = enabled
        preferences.edit()
            .putBoolean("key_sound", keySoundEnabled)
            .putBoolean("save_sound", saveSoundEnabled)
            .putBoolean("sound", keySoundEnabled || saveSoundEnabled)
            .apply()
        syncAudioLifecycle()
    }

    fun setKeyStyle(style: KeySoundStyle) {
        if (keySoundStyle == style) return
        keySoundStyle = style
        preferences.edit().putString("key_sound_style", style.name).apply()
        preloadResourceIfActive(style.resId)
    }

    fun setSaveStyle(style: SaveSoundStyle) {
        if (saveSoundStyle == style) return
        saveSoundStyle = style
        preferences.edit().putString("save_sound_style", style.name).apply()
        preloadResourceIfActive(style.resId)
    }

    fun setHaptic(enabled: Boolean) {
        hapticEnabled = enabled
        preferences.edit().putBoolean("haptic", enabled).apply()
    }

    private fun syncAudioLifecycle() {
        if (soundEnabled) prepare() else pauseAudio()
    }

    private fun preloadResourceIfActive(@RawRes resId: Int) {
        val soundPool = pool ?: return
        if (!sampleIds.containsKey(resId)) {
            val sampleId = soundPool.load(context, resId, 1)
            if (sampleId != 0) sampleIds[resId] = sampleId
        }
    }

    fun resolveSoundResId(cue: FeedbackCue): Int? = when (cue) {
        FeedbackCue.Key -> keySoundStyle.resId
        FeedbackCue.Saved -> saveSoundStyle.resId
        FeedbackCue.Tick -> null
    }

    fun isCueSoundEnabled(cue: FeedbackCue): Boolean = when (cue) {
        FeedbackCue.Key -> keySoundEnabled
        FeedbackCue.Saved -> saveSoundEnabled
        FeedbackCue.Tick -> false
    }

    fun canPreview(cue: FeedbackCue): Boolean {
        @Suppress("UNUSED_VARIABLE")
        val observed = readyVersion
        return resolveSoundResId(cue) != null
    }

    fun systemSoundBlockReason(): String? {
        val manager = audio ?: return null
        if (manager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            return "当前设备处于静音或震动模式，操作音已自动静音"
        }
        val musicVolume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (musicVolume <= 0) {
            return "当前媒体音量为 0，请调高媒体音量后试听"
        }
        return null
    }

    fun prepare() {
        if (pool != null) return
        val generation = poolGeneration.incrementAndGet()
        val soundPool = SoundPool.Builder()
            .setMaxStreams(2)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        pool = soundPool
        soundPool.setOnLoadCompleteListener { source, id, status ->
            mainHandler.post {
                if (poolGeneration.get() != generation || source !== pool) return@post
                if (status != 0) {
                    val pendingRes = pendingPreviewResId
                    if (pendingRes != null && sampleIds[pendingRes] == id) {
                        pendingPreviewCue = null
                        pendingPreviewResId = null
                        pendingPreviewView = null
                    }
                    return@post
                }
                readyIds += id
                readyVersion++
                val pendingCue = pendingPreviewCue
                val pendingRes = pendingPreviewResId
                val pendingView = pendingPreviewView?.get()
                if (pendingCue != null && pendingRes != null && sampleIds[pendingRes] == id && pendingView != null) {
                    pendingPreviewCue = null
                    pendingPreviewResId = null
                    pendingPreviewView = null
                    if (pendingView.isAttachedToWindow) {
                        playSoundOnly(pendingCue, pendingRes, SystemClock.uptimeMillis())
                    }
                }
            }
        }
        preloadResourceIfActive(keySoundStyle.resId)
        preloadResourceIfActive(saveSoundStyle.resId)
    }

    fun perform(view: View, cue: FeedbackCue, preview: Boolean = false) {
        if (!view.isAttachedToWindow) return

        val now = SystemClock.uptimeMillis()
        if (cue == FeedbackCue.Tick && !preview) {
            if (now - lastTickAt < 45L) return
            lastTickAt = now
        }

        if (hapticEnabled) {
            val haptic = when (cue) {
                FeedbackCue.Key -> HapticFeedbackConstants.KEYBOARD_TAP
                FeedbackCue.Tick -> HapticFeedbackConstants.CLOCK_TICK
                FeedbackCue.Saved -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
            }
            Trace.beginSection("FoldLedger haptic ${cue.name}")
            try {
                view.performHapticFeedback(haptic)
            } finally {
                Trace.endSection()
            }
        }

        val resId = resolveSoundResId(cue) ?: return
        if (!preview && !isCueSoundEnabled(cue)) return
        if (systemSoundBlockReason() != null) return

        if (cue == FeedbackCue.Key && !preview && (now - lastKeyAt < 36L || now - lastSaveAt < 185L)) return

        if (pool == null) {
            prepare()
        }
        preloadResourceIfActive(resId)
        val sampleId = sampleIds[resId]
        if (sampleId == null || sampleId !in readyIds) {
            if (preview) {
                pendingPreviewCue = cue
                pendingPreviewResId = resId
                pendingPreviewView = WeakReference(view)
            }
            return
        }
        playSoundOnly(cue, resId, now)
    }

    private fun playSoundOnly(cue: FeedbackCue, @RawRes resId: Int, now: Long) {
        val soundPool = pool ?: return
        val sampleId = sampleIds[resId]?.takeIf { it in readyIds } ?: return
        if (systemSoundBlockReason() != null) return
        if (cue == FeedbackCue.Key) lastKeyAt = now else lastSaveAt = now
        if (cue == FeedbackCue.Saved) stopActiveStream()
        val volume = if (cue == FeedbackCue.Key) 0.72f else 0.95f
        Trace.beginSection("FoldLedger sound ${cue.name}")
        try {
            activeStream = soundPool.play(sampleId, volume, volume, 1, 0, 1f)
        } finally {
            Trace.endSection()
        }
    }

    private fun stopActiveStream() {
        if (activeStream != 0) pool?.stop(activeStream)
        activeStream = 0
    }

    fun pauseAudio() {
        stopActiveStream()
        pendingPreviewCue = null
        pendingPreviewResId = null
        pendingPreviewView = null
    }

    fun close() {
        poolGeneration.incrementAndGet()
        mainHandler.removeCallbacksAndMessages(null)
        pauseAudio()
        pool?.release()
        pool = null
        sampleIds.clear()
        readyIds.clear()
        readyVersion++
    }
}

internal val LocalFeedbackController = staticCompositionLocalOf<FeedbackController?> { null }

@Composable
internal fun rememberFeedbackController(): FeedbackController {
    val context = LocalContext.current.applicationContext
    val controller = remember(context) { FeedbackController(context) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(controller, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (controller.soundEnabled) controller.prepare()
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> controller.pauseAudio()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.close()
        }
    }
    return controller
}
