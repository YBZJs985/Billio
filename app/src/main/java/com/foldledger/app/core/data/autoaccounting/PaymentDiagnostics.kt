package com.foldledger.app.core.data.autoaccounting

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.FoldingPosture
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal enum class DiagnosticOrigin(val label: String) {
    LIVE("现场支付"), DETAIL_CHECK("详情只读检查"), POPUP_TEST("弹窗测试"), PIPELINE_TEST("识别链路测试"), SERVICE("服务")
}

class PaymentDiagnosticFileProvider : FileProvider()

internal enum class PaymentStep(val label: String) {
    SESSION("诊断会话"), SERVICE("服务连接"), EVENT("应用事件"), RECOGNITION("进入识别"),
    PAGE("支付页面"), NODES("读取节点"), SUCCESS("支付状态"), AMOUNT("支付金额"),
    RULE("识别规则"), DEDUP("去重"), QUEUE("待确认队列"), REQUEST("请求弹窗"),
    ATTACHED("窗口挂载"), VISIBLE("首帧提交"), LAYOUT("窗口布局"), ACTION("用户操作"),
    NOTICE_TEXT("扣款通知详情"), NOTIFICATION("备用通知"), ERROR("异常")
}

internal data class DiagnosticTrace(val origin: DiagnosticOrigin, val attempt: Long? = null, val pkg: String? = null)

internal data class DiagnosticEntry(
    val id: Long,
    val at: Long,
    val trace: DiagnosticTrace,
    val step: PaymentStep,
    val detail: String
)

internal data class PaymentDiagnosticState(
    val connected: Boolean = false,
    val listenerConnected: Boolean = false,
    val keepAliveActive: Boolean = false,
    val lastConnection: Long = 0,
    val lastEvent: Long = 0,
    val consent: Boolean = false, val session: Long = 0,
    val feedbackEnabled: Boolean = true,
    val noticeDetails: Boolean = false,
    val entries: List<DiagnosticEntry> = emptyList()
)

internal data class PaymentSystemStatus(
    val authorized: Boolean,
    val backgroundRestricted: Boolean?,
    val batteryExempt: Boolean,
    val powerSave: Boolean,
    val appOverlayGranted: Boolean,
    val notifications: Boolean,
    val notificationChannelEnabled: Boolean?,
    val listenerAuthorized: Boolean,
    val deviceLocked: Boolean,
    val settingEnabled: Boolean = authorized,
    val serviceMalfunctioning: Boolean = false
) {
    companion object {
        internal fun isComponentEnabledInSettings(rawServices: String?, enabledFlag: Int, component: ComponentName): Boolean {
            if (enabledFlag != 1 || rawServices.isNullOrBlank()) return false
            val full = component.flattenToString()
            val short = component.flattenToShortString()
            return rawServices.split(':').any { token ->
                val trimmed = token.trim()
                trimmed.equals(full, ignoreCase = true) || trimmed.equals(short, ignoreCase = true)
            }
        }

        fun read(context: Context): PaymentSystemStatus {
            val accessibility = context.getSystemService(AccessibilityManager::class.java)
            val component = ComponentName(context, com.google.android.accessibility.selecttospeak.SelectToSpeakService::class.java)
            val runningInManager = runCatching {
                accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any {
                        val service = it.resolveInfo.serviceInfo
                        ComponentName(service.packageName, service.name) == component
                    }
            }.getOrDefault(false)
            val settingEnabled = runCatching {
                val enabledFlag = Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
                val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                isComponentEnabledInSettings(raw, enabledFlag, component)
            }.getOrDefault(runningInManager)
            val authorized = runningInManager || settingEnabled
            val malfunctioning = settingEnabled && !runningInManager
            val power = context.getSystemService(PowerManager::class.java)
            val notifications = context.getSystemService(android.app.NotificationManager::class.java)
            val channel = notifications.getNotificationChannel(PaymentAccessibilityService.NOTICE_CHANNEL)
            return PaymentSystemStatus(
                authorized = authorized,
                listenerAuthorized = PaymentNoticeListener.authorized(context).also { granted ->
                    if (granted) {
                        val connected = (context.applicationContext as? com.foldledger.app.FoldLedgerApplication)
                            ?.appContainer?.paymentDiagnostics?.state?.value?.listenerConnected ?: true
                        if (!connected) PaymentNoticeListener.requestRebindIfAuthorized(context)
                    }
                },
                backgroundRestricted = if (Build.VERSION.SDK_INT >= 28) {
                    context.getSystemService(ActivityManager::class.java).isBackgroundRestricted
                } else null,
                batteryExempt = power.isIgnoringBatteryOptimizations(context.packageName),
                powerSave = power.isPowerSaveMode,
                appOverlayGranted = Settings.canDrawOverlays(context),
                notifications = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < 33 ||
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED),
                notificationChannelEnabled = channel?.let { it.importance != android.app.NotificationManager.IMPORTANCE_NONE },
                deviceLocked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
                settingEnabled = settingEnabled,
                serviceMalfunctioning = malfunctioning
            )
        }
    }
}

/** App-private, bounded journal. Call from the main thread with allowlisted, generated facts only. */
internal class PaymentDiagnostics(context: Context, sources: Flow<Set<PaymentSource>>? = null) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("auto_payment_diagnostics", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val journal = ArrayDeque(readJournal())
    private var sequence = journal.lastOrNull()?.id ?: 0L
    private var lastEvent = prefs.getLong("event", 0)
    private var lastEventPublished = 0L
    private var flush: Job? = null
    private val store = PaymentSampleStore(File(app.noBackupFilesDir, "payment-samples-v2"))
    val samples = store.stats
    val capture = PaymentCapture(scope, store::save)
    private var sourcesNow = emptySet<PaymentSource>()
    private var revision = 0L
    private var sharing = false
    private val mutable = MutableStateFlow(
        PaymentDiagnosticState(
            lastConnection = prefs.getLong("connected_at", 0),
            lastEvent = lastEvent,
            consent = prefs.getBoolean("payment_private_consent_v2", false),
            noticeDetails = prefs.getBoolean("masked_debit_details", false),
            feedbackEnabled = prefs.getBoolean("payment_feedback_enabled", true),
            entries = journal.toList()
        )
    )
    val state = mutable.asStateFlow()
    var connectedService: PaymentAccessibilityService? = null
        private set

    init {
        expireReports()
        if (sources != null) scope.launch { sources.distinctUntilChanged().collect { updateSources(it) } }
    }

    private var listener: PaymentNoticeListener? = null
    fun listenerChanged(service: PaymentNoticeListener, connected: Boolean) {
        if (!connected && listener !== service) return
        listener = if (connected) service else null
        mutable.value = mutable.value.copy(listenerConnected = connected)
        if (!connected) connectedService?.discardNotice()
        log(null, PaymentStep.SERVICE, if (connected) "支付通知已连接" else "支付通知已断开")
    }

    fun serviceConnected(service: PaymentAccessibilityService) {
        connectedService = service
        mutable.value = mutable.value.copy(connected = true, lastConnection = System.currentTimeMillis())
        log(DiagnosticTrace(DiagnosticOrigin.SERVICE), PaymentStep.SERVICE, "系统已回调 onServiceConnected")
        persist()
    }

    fun keepAliveChanged(active: Boolean) {
        if (mutable.value.keepAliveActive == active) return
        mutable.value = mutable.value.copy(keepAliveActive = active)
    }

    fun serviceDisconnected(service: PaymentAccessibilityService, reason: String) {
        if (connectedService !== service) return
        connectedService = null
        mutable.value = mutable.value.copy(connected = false, keepAliveActive = false)
        log(DiagnosticTrace(DiagnosticOrigin.SERVICE), PaymentStep.SERVICE, reason)
        persist()
    }

    fun receivedEvent() {
        lastEvent = System.currentTimeMillis()
        val now = SystemClock.elapsedRealtime()
        if (lastEventPublished == 0L || now - lastEventPublished >= 5_000) {
            lastEventPublished = now
            mutable.value = mutable.value.copy(lastEvent = lastEvent)
            schedulePersist()
        }
    }

    fun updateSources(sources: Set<PaymentSource>) {
        sourcesNow = sources
        val allowed = if (mutable.value.consent) sources else emptySet()
        if (allowed == capture.allowed) return
        capture.configure(allowed)
        connectedService?.diagnosticIds(allowed.isNotEmpty())
        mutable.value = mutable.value.copy(session = if (allowed.isEmpty()) 0L else ++revision)
        persist()
    }

    fun consent(grant: Boolean) {
        prefs.edit().putBoolean("payment_private_consent_v2", grant).apply()
        mutable.value = mutable.value.copy(consent = grant)
        updateSources(sourcesNow)
    }

    fun clear() {
        journal.clear()
        mutable.value = mutable.value.copy(entries = emptyList())
        discardExports()
        persist()
    }

    suspend fun clearSamples() {
        capture.reset()
        discardExports()
        store.clear()
    }

    private var exportVersion = 0
    private fun discardExports() {
        exportVersion++
        reportDirectory.listFiles()?.forEach(::discardReport)
    }

    fun recording() = mutable.value.session != 0L

    fun setFeedbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("payment_feedback_enabled", enabled).apply()
        mutable.value = mutable.value.copy(feedbackEnabled = enabled)
        if (!enabled) setNoticeDetails(false)
    }

    fun setNoticeDetails(enabled: Boolean) {
        prefs.edit().putBoolean("masked_debit_details", enabled).apply()
        if (!enabled) {
            journal.removeAll { it.step == PaymentStep.NOTICE_TEXT }
            discardExports()
            persist()
        }
        mutable.value = mutable.value.copy(noticeDetails = enabled, entries = journal.toList())
    }

    fun noticeDetail(trace: DiagnosticTrace, notification: android.app.Notification, matched: Boolean) {
        val pkg = trace.pkg ?: return
        if (!mutable.value.noticeDetails || !isFeedbackRecordingFor(pkg)) return
        val masked = NoticeDiagnostics.excerpt(notification, pkg, matched) ?: return
        append(trace, PaymentStep.NOTICE_TEXT, masked)
    }

    fun isFeedbackRecordingFor(pkg: String?) =
        mutable.value.feedbackEnabled && FeedbackDiagnostics.allows(sourcesNow, pkg)

    fun logFeedbackRule(trace: DiagnosticTrace, ruleId: String) {
        if (!isFeedbackRecordingFor(trace.pkg)) return
        FeedbackDiagnostics.publicRuleId(ruleId)?.let { log(trace, PaymentStep.RULE, "命中 $it") }
    }

    fun log(trace: DiagnosticTrace?, step: PaymentStep, detail: String) {
        val current = trace ?: DiagnosticTrace(DiagnosticOrigin.SERVICE)
        if (trace != null && trace.origin in TEST_ORIGINS) {
            append(trace, step, detail)
        } else if (recording() && (current.pkg == null || capture.accepts(current.pkg))) {
            if (current.origin == DiagnosticOrigin.LIVE || step == PaymentStep.LAYOUT) {
                capture.event(step.name, current.pkg.orEmpty(), current.attempt, detail.lineSequence().first())
            }
            append(current, step, detail)
        } else if (isFeedbackRecordingFor(current.pkg)) {
            append(current.copy(pkg = FeedbackDiagnostics.trustedPackage(current.pkg)), step,
                FeedbackDiagnostics.safeDetail(step, detail))
        }
    }


    fun journalNotice(detail: String) {
        log(null, PaymentStep.RECOGNITION, detail)
    }

    fun error(trace: DiagnosticTrace?, operation: String, failure: Throwable) {
        // Throwable messages and causes may contain node text, file names or transaction data.
        val frames = failure.stackTrace.take(10).joinToString("\n") {
            "  at ${it.className}.${it.methodName}:${it.lineNumber}"
        }
        log(trace, PaymentStep.ERROR, "$operation · ${failure.javaClass.name}\n$frames")
    }

    fun report(spec: AdaptiveLayoutSpec, enabled: Boolean, sources: Set<PaymentSource>): String {
        val system = PaymentSystemStatus.read(app)
        val recording = recording()
        val status = mutable.value
        persist()
        return buildString {
            appendLine("Billio 自动记账诊断")
            appendLine("导出时间 ${formatTime(System.currentTimeMillis())} (${ZoneId.systemDefault()})")
            appendLine("应用 ${BuildConfig.VERSION_NAME} / ${BuildConfig.VERSION_CODE} / ${BuildConfig.APPLICATION_ID}")
            appendLine("Git ${BuildConfig.GIT_COMMIT}")
            appendLine("设备 ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) / build ${Build.DISPLAY}")
            appendLine("Billio 窗口 ${layoutSummary(spec)}")
            appendLine("支付识别=$enabled；支付应用=${sources.joinToString { it.label }.ifEmpty { "无" }}")
            appendLine("无障碍已授权=${system.authorized}；系统开关=${system.settingEnabled}；故障态=${system.serviceMalfunctioning}；实际连接=${status.connected}；常驻守护通知=${status.keepAliveActive}；最近连接=${formatTime(status.lastConnection)}")
            appendLine("最近支付应用事件=${formatTime(lastEvent)}；详细记录进行中=$recording")
            appendLine("弹窗通道 TYPE_ACCESSIBILITY_OVERLAY；系统悬浮窗授权=${system.appOverlayGranted}（此通道不使用）")
            appendLine("支付通知使用权=${system.listenerAuthorized}；支付通知实际连接=${status.listenerConnected}")
            appendLine("通知=${system.notifications}；通知渠道=${system.notificationChannelEnabled ?: "尚未创建"}；设备锁定=${system.deviceLocked}")
            appendLine("系统限制后台=${system.backgroundRestricted ?: "系统未提供"}；电池优化白名单=${system.batteryExempt}；省电模式=${system.powerSave}；厂商自启动状态需手动检查")
            appendLine("时间线（按时间顺序，最多 $MAX_ENTRIES 条。测试不写入账本）")
            status.entries.forEach {
                val attempt = it.trace.attempt?.let { id -> " #$id" }.orEmpty()
                appendLine("${formatTime(it.at)} [${it.trace.origin.label}$attempt] ${it.step.label} · ${it.detail}")
            }
        }
    }

    suspend fun share(context: Context, report: String, zip: Boolean = false, full: Boolean = false) {
        if (sharing) return
        sharing = true
        try {
            val version = exportVersion
            if (zip) capture.checkpoint()
            shareFile(context, report, zip, version, full)
        } finally { sharing = false }
    }

    private suspend fun shareFile(context: Context, report: String, zip: Boolean, version: Int, full: Boolean) {
        check(reportDirectory.isDirectory || reportDirectory.mkdirs())
        val mode = if (!zip) "报告" else if (full) "完整交易诊断" else "脱敏交易诊断"
        val file = File(reportDirectory, "Billio-$mode-${UUID.randomUUID()}." + if (zip) "zip" else "txt")
        expireReports()
        reportDirectory.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }
            ?.drop(3)?.forEach(::discardReport)
        try {
            if (zip) store.export(file, report, full) else withContext(Dispatchers.IO) { file.writeText(report) }
            check(version == exportVersion)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
        scope.launch {
            delay(REPORT_TTL)
            runCatching { discardReport(file) }
        }
        val uri = reportUri(file)
        val intent = Intent(Intent.ACTION_SEND)
            .setType(if (zip) "application/zip" else "text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("Billio 诊断报告", uri) }
        context.startActivity(Intent.createChooser(intent, "分享诊断报告"))
    }

    private val reportDirectory get() = File(app.cacheDir, "payment-diagnostics")

    private fun expireReports() {
        val now = System.currentTimeMillis()
        reportDirectory.listFiles()?.filter { now - it.lastModified() !in 0 until REPORT_TTL }
            ?.forEach { runCatching { discardReport(it) } }
    }

    private fun reportUri(file: File) = FileProvider.getUriForFile(app, "${app.packageName}.payment-diagnostics", file)

    private fun discardReport(file: File) {
        if (!file.isFile) return
        app.revokeUriPermission(reportUri(file), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        file.delete()
    }

    private fun append(trace: DiagnosticTrace, step: PaymentStep, detail: String) {
        if (journal.size == MAX_ENTRIES) journal.removeFirst()
        journal.addLast(DiagnosticEntry(++sequence, System.currentTimeMillis(), trace, step, NoticeDiagnostics.maskFacts(detail).take(1_200)))
        mutable.value = mutable.value.copy(entries = journal.toList())
        schedulePersist()
    }

    private fun schedulePersist() {
        if (flush?.isActive == true) return
        flush = scope.launch {
            delay(700)
            persist()
        }
    }

    private fun persist() {
        val rows = JSONArray()
        journal.forEach {
            rows.put(JSONObject().put("id", it.id).put("at", it.at).put("origin", it.trace.origin.name)
                .put("attempt", it.trace.attempt ?: JSONObject.NULL)
                .put("pkg", FeedbackDiagnostics.trustedPackage(it.trace.pkg) ?: JSONObject.NULL)
                .put("step", it.step.name).put("detail", it.detail))
        }
        prefs.edit().putString("journal", rows.toString()).putLong("event", lastEvent)
            .putLong("connected_at", mutable.value.lastConnection).remove("expiry").remove("expiry_elapsed").apply()
    }

    private fun readJournal(): List<DiagnosticEntry> = runCatching {
        val rows = JSONArray(prefs.getString("journal", "[]"))
        (maxOf(0, rows.length() - MAX_ENTRIES) until rows.length()).map { index ->
            val item = rows.getJSONObject(index)
            DiagnosticEntry(item.getLong("id"), item.getLong("at"),
                DiagnosticTrace(DiagnosticOrigin.valueOf(item.getString("origin")),
                    if (item.isNull("attempt")) null else item.getLong("attempt"),
                    FeedbackDiagnostics.trustedPackage(item.optString("pkg"))),
                PaymentStep.valueOf(item.getString("step")), NoticeDiagnostics.maskFacts(item.getString("detail")))
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val REPORT_TTL = 30 * 60_000L
        private const val MAX_ENTRIES = 200
        private val TEST_ORIGINS = setOf(DiagnosticOrigin.POPUP_TEST, DiagnosticOrigin.PIPELINE_TEST)
        private val timestamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

        fun formatTime(at: Long): String =
            if (at == 0L) "尚无记录" else timestamp.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

        fun layoutSummary(spec: AdaptiveLayoutSpec): String {
            val posture = when (val fold = spec.posture) {
                FoldingPosture.Flat -> "平展或系统未提供铰链"
                is FoldingPosture.BookHalfOpened -> "竖向铰链，分隔=${fold.isSeparating}"
                is FoldingPosture.TabletopHalfOpened -> "横向铰链，分隔=${fold.isSeparating}"
            }
            return "${spec.windowWidthDp}×${spec.windowHeightDp} dp / ${spec.layoutMode.name} / $posture"
        }
    }
}
