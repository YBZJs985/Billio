package com.foldledger.app.ui.update
import com.foldledger.app.core.update.*
import java.net.URL

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.LocalLedgerRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.*
import javax.crypto.*
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class UpdateBehaviorTest {
    private val next = com.foldledger.app.BuildConfig.VERSION_CODE.toLong() + 1
    private val app get()=ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun idle()=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    @Test fun reenterDebounceSkipAndManual() {
        var calls=0
        var release=UpdateRelease(next,next.toString(),"优化",URL("https://example.invalid"),1234,false)
        val api=UpdateSource { calls++;release }
        val model=AppUpdateViewModel(app,api)
        fun enter(now:Long) { model.foreground(now);idle() }
        enter(0)
        assertTrue(model.state.value is UpdateState.Offer)
        enter(10000)
        assertEquals(1,calls)
        model.dismiss()
        enter(12000)
        assertEquals(2,calls)
        model.dismiss()
        enter(13000)
        model.leftForExternal()
        enter(20000)
        assertEquals(2,calls)
        enter(21000)
        model.skip()
        enter(30000)
        assertEquals(UpdateState.Idle,model.state.value)
        val restored=AppUpdateViewModel(app,api)
        restored.foreground(40000);idle()
        assertEquals(UpdateState.Idle,restored.state.value)
        restored.check();idle()
        assertTrue(restored.state.value is UpdateState.Offer)
        release=release.copy(versionCode=next+1)
        enter(42000)
        assertEquals(UpdateState.Offer(release),model.state.value)
    }
    @Test fun silentFailureAndManualCurrent() {
        val model=AppUpdateViewModel(app,UpdateSource { error("offline") })
        model.foreground(0);idle()
        assertEquals(UpdateState.Idle,model.state.value)
        val current=AppUpdateViewModel(app,UpdateSource { null })
        current.check();idle()
        assertTrue((current.state.value as UpdateState.Status).message.startsWith("当前已是最新版本 v"))
    }
    @Test fun permissionReturnAndForcedUpdate() {
        val model=AppUpdateViewModel(app,UpdateSource { null })
        val prefs=app.getSharedPreferences("billio_pending_update",Context.MODE_PRIVATE)
        val apk=UpdateFiles(app).apkFor(next)
        apk.parentFile!!.mkdirs()
        apk.writeBytes(byteArrayOf(0))
        prefs.edit().putLong("version",next).putBoolean("required",true).commit()
        val pm=org.robolectric.Shadows.shadowOf(app.packageManager)
        pm.setCanRequestPackageInstalls(false)
        model.permissionReturned()
        model.dismiss()
        assertTrue(model.state.value is UpdateState.Permission)
        pm.setCanRequestPackageInstalls(true)
        model.permissionReturned()
        assertTrue(model.state.value is UpdateState.Ready)
        assertTrue(model.resumeInstall)
        model.dismiss()
        assertTrue(model.state.value is UpdateState.Ready)
    }
}
