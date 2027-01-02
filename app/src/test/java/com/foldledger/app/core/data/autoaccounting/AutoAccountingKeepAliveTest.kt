package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.ui.autoaccounting.deviceGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoAccountingKeepAliveTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun keepAliveDefaultsEnableOnOppoFindX8sAndAggressiveOems() {
        assertTrue(KeepAliveDefaults.isColorOsDevice("OPPO", "OPPO"))
        assertTrue(KeepAliveDefaults.isColorOsDevice("OnePlus", "OnePlus"))
        assertTrue(KeepAliveDefaults.isColorOsDevice("realme", "realme"))
        assertFalse(KeepAliveDefaults.isColorOsDevice("HONOR", "HONOR"))

        assertTrue(KeepAliveDefaults.defaultKeepAliveNotification("OPPO", "OPPO"))
        assertTrue(KeepAliveDefaults.defaultKeepAliveNotification("HONOR", "HONOR"))
        assertTrue(KeepAliveDefaults.defaultKeepAliveNotification("Xiaomi", "Xiaomi"))
        assertFalse(KeepAliveDefaults.defaultKeepAliveNotification("google", "Google"))
    }

    @Test
    fun merchantScanThrottlerSleepsOnIdleFeedAndWakesOnStateOrPaymentText() {
        val throttler = MerchantScanThrottler()
        val douyin = "com.ss.android.ugc.aweme"

        // 1. 明确的聊天/开屏非交易页直接跳过，不抓 rootInActiveWindow；直播间允许活跃期扫描以支持直播下单回流
        assertEquals(
            MerchantScanThrottler.Decision.SKIP_NON_PAYMENT_PAGE,
            throttler.evaluate(
                pkg = douyin, windowId = 10, isWindowState = true,
                className = "com.ss.android.ugc.aweme.im.ChatActivity",
                eventTexts = emptyList(), nowMs = 1_000L, recording = false, overlayMissingMerchant = false
            )
        )
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = douyin, windowId = 11, isWindowState = true,
                className = "com.ss.android.ugc.aweme.live.LivePlayActivity",
                eventTexts = emptyList(), nowMs = 1_500L, recording = false, overlayMissingMerchant = false
            )
        )

        // 2. 普通商户页在刚进入的活跃窗口内允许有界扫描，无锚点后 750ms 内防抖、超过上限进入零 IPC 休眠
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = true,
                className = "com.taobao.tao.TBMainActivity",
                eventTexts = emptyList(), nowMs = 2_000L, recording = false, overlayMissingMerchant = false
            )
        )
        throttler.recordScanResult(matchedOrSuspected = false, isWindowState = true)

        assertEquals(
            MerchantScanThrottler.Decision.SKIP_THROTTLED,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                className = "androidx.recyclerview.widget.RecyclerView",
                eventTexts = emptyList(), nowMs = 2_300L, recording = false, overlayMissingMerchant = false
            )
        )

        var now = 3_000L
        repeat(MerchantScanThrottler.MAX_IDLE_CONTENT_SCANS) {
            assertEquals(
                MerchantScanThrottler.Decision.SCAN,
                throttler.evaluate(
                    pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                    className = "android.widget.FrameLayout",
                    eventTexts = emptyList(), nowMs = now, recording = false, overlayMissingMerchant = false
                )
            )
            throttler.recordScanResult(matchedOrSuspected = false, isWindowState = false)
            now += 1_000L
        }

        // 达到无锚点次数上限后进入休眠
        assertEquals(
            MerchantScanThrottler.Decision.SKIP_IDLE_WINDOW,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                className = "android.widget.FrameLayout",
                eventTexts = emptyList(), nowMs = now, recording = false, overlayMissingMerchant = false
            )
        )

        // 3. 原地单页文本或 contentDescription 出现扩展状态词（如“扣款成功”/“商家已接单”）立刻打破休眠恢复扫描
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                className = "android.widget.TextView",
                eventTexts = emptyList(), nowMs = now + 1_000L, recording = false, overlayMissingMerchant = false,
                contentDescription = "扣款成功"
            )
        )

        // 4. 确认窗正在等补商户时也允许放行
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                className = "android.widget.FrameLayout",
                eventTexts = emptyList(), nowMs = now + 2_000L, recording = false, overlayMissingMerchant = true
            )
        )

        // 5. 跨应用跳去微信/支付宝付款后回到同一 windowId 与 Activity：reset 后必须重新开启 8 秒活跃扫描期
        throttler.reset()
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = true,
                className = "com.taobao.tao.TBMainActivity",
                eventTexts = emptyList(), nowMs = now + 3_000L, recording = false, overlayMissingMerchant = false
            )
        )
        throttler.recordScanResult(matchedOrSuspected = false, isWindowState = true)
        assertEquals(
            MerchantScanThrottler.Decision.SCAN,
            throttler.evaluate(
                pkg = "com.taobao.taobao", windowId = 20, isWindowState = false,
                className = "android.widget.FrameLayout",
                eventTexts = emptyList(), nowMs = now + 3_900L, recording = false, overlayMissingMerchant = false
            )
        )
    }

    @Test
    fun disconnectAlertArmDisarmAndReconnectResetWork() {
        KeepAliveNotifications.onAccessibilityConnected(context)
        assertTrue(KeepAliveNotifications.isDisconnectAlertArmed(context))

        KeepAliveNotifications.disarmDisconnectAlert(context)
        assertFalse(KeepAliveNotifications.isDisconnectAlertArmed(context))

        // 重连后重新武装，确保后续再次被系统杀掉时能重新触发提醒
        KeepAliveNotifications.onAccessibilityConnected(context)
        assertTrue(KeepAliveNotifications.isDisconnectAlertArmed(context))
    }

    @Test
    fun eventGateHasLiveSessionAllowsIdleContentFastReturnWithoutBreakingAlipay() {
        val gate = PaymentEventGate()
        assertFalse(gate.hasLiveSession(1_000L))

        val alipayMsp = PaymentWindow(PaymentSource.ALIPAY, 88)
        gate.evaluate(alipayMsp, PaymentRoute.ALIPAY_MSP, 2_000L)
        assertTrue(gate.hasLiveSession(2_500L))

        gate.evaluate(alipayMsp, PaymentRoute.OTHER, 3_000L)
        assertFalse(gate.hasLiveSession(3_500L))
    }

    @Test
    fun oemKeepAliveIntentsAndColorOs15GuideCoverFindX8s() {
        val notExempt = OemKeepAliveIntents.batteryOptimizationCandidates(context, alreadyExempt = false)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, notExempt.first().action)
        assertEquals("package:${context.packageName}", notExempt.first().data.toString())

        val exempt = OemKeepAliveIntents.batteryOptimizationCandidates(context, alreadyExempt = true)
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, exempt.first().action)

        val oppoAutoStart = OemKeepAliveIntents.autoStartCandidates(context, brand = "OPPO", manufacturer = "OPPO")
        assertTrue(oppoAutoStart.any { it.component?.packageName == "com.oplus.safecenter" })
        assertTrue(oppoAutoStart.any { it.component?.packageName == "com.coloros.safecenter" })
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, oppoAutoStart.last().action)

        val guide = deviceGuide("OPPO", "OPPO").startup
        assertTrue(guide.contains("允许受限设置"))
        assertTrue(guide.contains("允许完全后台行为"))
        assertTrue(guide.contains("未使用时暂停应用活动"))
        assertTrue(guide.contains("应用速冻"))
        assertTrue(guide.contains("锁定"))
    }

    @Test
    fun keepAliveNotificationHasOngoingSilentFlagsAndOpenSettingsIntent() {
        val notification = KeepAliveNotifications.buildKeepAliveNotification(context)
        assertNotNull(notification.contentIntent)
        assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(Notification.CATEGORY_SERVICE, notification.category)
    }
}
