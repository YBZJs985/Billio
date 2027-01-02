package com.foldledger.app.core.data.autoaccounting

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.foldledger.app.MainActivity
import com.foldledger.app.R

/**
 * 针对 OPPO / OnePlus / realme (ColorOS 14/15) 等激进后台管控机型的保活默认策略。
 */
internal object KeepAliveDefaults {
    private val colorOsBrands = setOf("oppo", "oneplus", "realme")
    private val aggressiveOemBrands = colorOsBrands + setOf("honor", "huawei", "xiaomi", "redmi", "poco", "vivo", "iqoo", "meizu")

    fun isColorOsDevice(brand: String = Build.BRAND, manufacturer: String = Build.MANUFACTURER): Boolean {
        val key = "$brand $manufacturer".lowercase()
        return colorOsBrands.any { it in key }
    }

    /** 激进杀后台国产 ROM 默认启用低打扰前台守护通知，防止 ColorOS 墓碑/速冻直接清理无障碍进程。 */
    fun defaultKeepAliveNotification(brand: String = Build.BRAND, manufacturer: String = Build.MANUFACTURER): Boolean {
        val key = "$brand $manufacturer".lowercase()
        return aggressiveOemBrands.any { it in key }
    }
}

/**
 * 商户 App（抖音/小红书/淘宝/拼多多/美团等）窗口扫描节流状态机。
 *
 * 目标：避免用户长时间刷视频、逛信息流时每 750ms 跨进程抓一次 rootInActiveWindow，
 * 从而彻底消除 ColorOS 15 耗电风控与无障碍主线程超时查杀；同时确保从收银台返回、
 * 新窗口切换、弹出支付成功提示或确认窗等待补商户时立即扫描不漏单。
 */
internal class MerchantScanThrottler {
    private var activePkg: String = ""
    private var activeWindowId: Int = Int.MIN_VALUE
    private var activePage: String = ""
    private var windowEnteredAtMs: Long = 0L
    private var lastScanAtMs: Long = -SCAN_GAP_MS
    private var idleContentScans: Int = 0

    enum class Decision {
        SCAN,
        SKIP_THROTTLED,
        SKIP_IDLE_WINDOW,
        SKIP_NON_PAYMENT_PAGE
    }

    fun reset() {
        activePkg = ""
        activeWindowId = Int.MIN_VALUE
        activePage = ""
        windowEnteredAtMs = 0L
        lastScanAtMs = -SCAN_GAP_MS
        idleContentScans = 0
    }

    fun evaluate(
        pkg: String,
        windowId: Int,
        isWindowState: Boolean,
        className: String,
        eventTexts: List<CharSequence>,
        nowMs: Long,
        recording: Boolean,
        overlayMissingMerchant: Boolean,
        contentDescription: CharSequence? = null
    ): Decision {
        if (isWindowState) {
            val switched = pkg != activePkg || windowId != activeWindowId ||
                (className.isNotBlank() && className != activePage)
            activePkg = pkg
            activeWindowId = windowId
            if (className.isNotBlank()) activePage = className
            if (switched) {
                windowEnteredAtMs = nowMs
                idleContentScans = 0
            }
            if (isNonPaymentPage(activePage) && !recording && !overlayMissingMerchant) {
                return Decision.SKIP_NON_PAYMENT_PAGE
            }
            lastScanAtMs = nowMs
            return Decision.SCAN
        }

        // 窗口变化期间若尚未收到 STATE，先按当前窗口建立追踪窗口。
        if (pkg != activePkg || windowId != activeWindowId) {
            activePkg = pkg
            activeWindowId = windowId
            activePage = ""
            windowEnteredAtMs = nowMs
            idleContentScans = 0
        }

        val hasHint = hasPaymentTextHint(eventTexts, contentDescription)
        if (isNonPaymentPage(activePage) && !recording && !overlayMissingMerchant && !hasHint) {
            return Decision.SKIP_NON_PAYMENT_PAGE
        }

        if (nowMs - lastScanAtMs < SCAN_GAP_MS) {
            return Decision.SKIP_THROTTLED
        }

        if (recording || overlayMissingMerchant || hasHint) {
            lastScanAtMs = nowMs
            return Decision.SCAN
        }

        val inBurstWindow = nowMs - windowEnteredAtMs in 0L..ACTIVE_WINDOW_MS
        if (!inBurstWindow || idleContentScans >= MAX_IDLE_CONTENT_SCANS) {
            return Decision.SKIP_IDLE_WINDOW
        }

        lastScanAtMs = nowMs
        return Decision.SCAN
    }

    fun recordScanResult(matchedOrSuspected: Boolean, isWindowState: Boolean) {
        if (matchedOrSuspected) {
            idleContentScans = 0
        } else if (!isWindowState) {
            idleContentScans++
        }
    }

    companion object {
        const val SCAN_GAP_MS = 750L
        const val ACTIVE_WINDOW_MS = 8_000L
        const val MAX_IDLE_CONTENT_SCANS = 4

        private val nonPaymentPageRegex = Regex(
            "chat|conversation|splash|adactivity",
            RegexOption.IGNORE_CASE
        )

        private val quickHintTokens = listOf(
            "支付成功", "付款成功", "交易成功", "扣款成功", "支付完成", "付款完成",
            "交易完成", "已完成付款", "支付已完成", "订单已完成",
            "已支付", "已付款", "订单已支付", "商家已接单", "待商家接单",
            "商品备货中", "待取货", "骑手配送中", "已送达", "已扣款"
        )

        internal fun isNonPaymentPage(page: String): Boolean {
            if (page.isBlank()) return false
            val leaf = page.substringAfterLast('.')
            return nonPaymentPageRegex.containsMatchIn(leaf)
        }

        internal fun hasPaymentTextHint(texts: List<CharSequence>, contentDescription: CharSequence? = null): Boolean {
            fun matches(raw: CharSequence?): Boolean {
                if (raw == null || raw.length > 64) return false
                val text = raw.toString()
                return quickHintTokens.any { it in text }
            }
            return matches(contentDescription) || texts.any(::matches)
        }
    }
}

/**
 * 厂商防掉权系统设置直达 Intent 构造器（重点覆盖 OPPO Find X8s / ColorOS 14-15）。
 * 所有高版本厂商页面均有逐级降级，绝不因 SecurityException 或 ActivityNotFoundException 崩溃。
 */
internal object OemKeepAliveIntents {
    fun appDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    fun batteryOptimizationCandidates(context: Context, alreadyExempt: Boolean = false): List<Intent> = buildList {
        if (!alreadyExempt) {
            add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }
        add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        add(appDetails(context))
    }

    fun autoStartCandidates(
        context: Context,
        brand: String = Build.BRAND,
        manufacturer: String = Build.MANUFACTURER
    ): List<Intent> {
        val key = "$brand $manufacturer".lowercase()
        val raw = when {
            listOf("oppo", "oneplus", "realme").any { it in key } -> listOf(
                "com.oplus.safecenter" to "com.oplus.safecenter.startupapp.view.StartupAppListActivity",
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity"
            )
            listOf("honor", "huawei").any { it in key } -> listOf(
                "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
            )
            listOf("xiaomi", "redmi", "poco").any { it in key } -> listOf(
                "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
            listOf("vivo", "iqoo").any { it in key } -> listOf(
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            )
            else -> emptyList()
        }
        return raw.map { (pkg, cls) ->
            Intent().setComponent(ComponentName(pkg, cls))
        } + appDetails(context)
    }

    fun launchFirstAvailable(context: Context, candidates: List<Intent>): Boolean {
        for (intent in candidates) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}

/**
 * 自动记账常驻保活前台通知 & 异常断连防打扰提醒通知。
 */
internal object KeepAliveNotifications {
    const val KEEP_ALIVE_CHANNEL = "auto_accounting_keep_alive"
    const val KEEP_ALIVE_NOTIFICATION_ID = 615
    const val DISCONNECT_CHANNEL = "auto_accounting_health_alert"
    const val DISCONNECT_NOTIFICATION_ID = 616
    private const val PREFS_NAME = "auto_payment_keep_alive"
    private const val KEY_LAST_ALERT_AT = "last_disconnect_alert_ms"
    private const val KEY_DISCONNECT_ARMED = "disconnect_alert_armed"
    internal const val ALERT_COOLDOWN_MS = 6 * 60 * 60_000L

    fun buildKeepAliveNotification(context: Context): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(
                KEEP_ALIVE_CHANNEL,
                "自动记账后台守护",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持自动记账无障碍连接，减少 ColorOS 等系统清理后台导致掉权"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
        val openSettings = Intent(context, MainActivity::class.java)
            .setAction(PaymentAccessibilityService.OPEN_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            KEEP_ALIVE_NOTIFICATION_ID,
            openSettings,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, KEEP_ALIVE_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("自动记账运行中")
            .setContentText("保持后台连接，点按管理防掉权设置")
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .build()
    }

    /** 无障碍连接成功时调用：清除旧断连通知、重置冷却并武装下一轮单次掉线提醒。 */
    fun onAccessibilityConnected(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putBoolean(KEY_DISCONNECT_ARMED, true)
                .putLong(KEY_LAST_ALERT_AT, 0L)
                .apply()
            NotificationManagerCompat.from(context).cancel(DISCONNECT_NOTIFICATION_ID)
        }
    }

    /** 用户疑似主动关闭系统开关时撤防，避免改用纯通知模式后反复弹窗打扰。 */
    fun disarmDisconnectAlert(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putBoolean(KEY_DISCONNECT_ARMED, false).apply()
        }
    }

    fun isDisconnectAlertArmed(context: Context): Boolean = runCatching {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISCONNECT_ARMED, false)
    }.getOrDefault(false)

    fun cancelDisconnectAlert(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(DISCONNECT_NOTIFICATION_ID)
        }
    }

    @SuppressLint("NotificationPermission")
    fun maybeNotifyDisconnected(
        context: Context,
        reason: String,
        nowMs: Long = System.currentTimeMillis(),
        consumeArm: Boolean = true
    ): Boolean {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val last = prefs.getLong(KEY_LAST_ALERT_AT, 0L)
            if (last > 0L && nowMs - last in 0L until ALERT_COOLDOWN_MS) return false
            val notifications = NotificationManagerCompat.from(context)
            if (!notifications.areNotificationsEnabled() || (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            ) return false
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            manager.createNotificationChannel(
                NotificationChannel(
                    DISCONNECT_CHANNEL,
                    "无障碍掉线提醒",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "系统关闭或断开无障碍服务时及时提醒，避免漏记账"
                }
            )
            if (manager.getNotificationChannel(DISCONNECT_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
            val openSettings = Intent(context, MainActivity::class.java)
                .setAction(PaymentAccessibilityService.OPEN_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                context,
                DISCONNECT_NOTIFICATION_ID,
                openSettings,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, DISCONNECT_CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("自动记账无障碍已断开")
                .setContentText("$reason，点按重新开启并检查防掉权设置")
                .setStyle(NotificationCompat.BigTextStyle().bigText("$reason，点按打开自动记账重新开启并检查后台保活设置。"))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()
            notifications.notify(DISCONNECT_NOTIFICATION_ID, notification)
            val editor = prefs.edit().putLong(KEY_LAST_ALERT_AT, nowMs)
            if (consumeArm) editor.putBoolean(KEY_DISCONNECT_ARMED, false)
            editor.apply()
            true
        }.getOrDefault(false)
    }
}
