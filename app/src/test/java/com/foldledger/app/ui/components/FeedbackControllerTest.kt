package com.foldledger.app.ui.components

import android.content.Context
import android.media.AudioManager
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FeedbackControllerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("interaction_feedback", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun defaultsAndIndependentSoundToggles_persistAndMigrateLegacyKey() {
        val controller = FeedbackController(context)
        assertFalse(controller.keySoundEnabled)
        assertFalse(controller.saveSoundEnabled)
        assertFalse(controller.soundEnabled)
        assertTrue(controller.hapticEnabled)

        controller.setKeySound(true)
        assertTrue(controller.keySoundEnabled)
        assertFalse(controller.saveSoundEnabled)
        assertTrue(controller.soundEnabled)
        assertTrue(controller.isCueSoundEnabled(FeedbackCue.Key))
        assertFalse(controller.isCueSoundEnabled(FeedbackCue.Saved))

        val reloaded = FeedbackController(context)
        assertTrue(reloaded.keySoundEnabled)
        assertFalse(reloaded.saveSoundEnabled)

        // 旧版单开关迁移兼容
        context.getSharedPreferences("interaction_feedback", Context.MODE_PRIVATE)
            .edit().clear().putBoolean("sound", true).commit()
        val migrated = FeedbackController(context)
        assertTrue(migrated.keySoundEnabled)
        assertTrue(migrated.saveSoundEnabled)
        migrated.close()
        reloaded.close()
        controller.close()
    }

    @Test
    fun systemSoundBlockReason_respectsRingerModeAndMediaVolume() {
        val audio = context.getSystemService(AudioManager::class.java)
        val controller = FeedbackController(context)

        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        assertNull(controller.systemSoundBlockReason())

        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertNotNull(controller.systemSoundBlockReason())

        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        assertNotNull(controller.systemSoundBlockReason())

        val view = View(context)
        // 未挂载时不应抛异常
        controller.perform(view, FeedbackCue.Saved, preview = true)
        assertEquals(false, controller.isCueSoundEnabled(FeedbackCue.Tick))
        controller.close()
    }

    @Test
    fun soundStylePresets_persistAndSwitchAcrossKeyAndSaveCues() {
        val controller = FeedbackController(context)
        assertEquals(KeySoundStyle.CRISP, controller.keySoundStyle)
        assertEquals(SaveSoundStyle.CHIME, controller.saveSoundStyle)
        assertEquals(4, KeySoundStyle.entries.size)
        assertEquals(4, SaveSoundStyle.entries.size)

        controller.setKeyStyle(KeySoundStyle.WOODEN)
        controller.setSaveStyle(SaveSoundStyle.COIN)
        assertEquals(KeySoundStyle.WOODEN, controller.keySoundStyle)
        assertEquals(SaveSoundStyle.COIN, controller.saveSoundStyle)

        val reloaded = FeedbackController(context)
        assertEquals(KeySoundStyle.WOODEN, reloaded.keySoundStyle)
        assertEquals(SaveSoundStyle.COIN, reloaded.saveSoundStyle)
        assertTrue(reloaded.canPreview(FeedbackCue.Key))
        assertTrue(reloaded.canPreview(FeedbackCue.Saved))

        reloaded.close()
        controller.close()
    }
}
