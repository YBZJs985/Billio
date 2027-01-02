package com.foldledger.app.core.data.autoaccounting

import android.app.NotificationManager
import com.foldledger.app.core.data.assets.pocketReceipt
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.foldledger.app.FoldLedgerApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// Product-specific notifications are opt-in, never routed into the expense parser.
internal val creditIssuers = mapOf(
    "com.jingdong.app.mall" to "白条",
    "com.jd.jrapp" to "白条",
    "com.ss.android.ugc.aweme" to "抖音月付",
    "com.sankuai.meituan" to "美团月付"
)

/** Receives new posts only. No history query, cancellation, or notification interaction. */
class PaymentNoticeListener : NotificationListenerService() {
    private val container get() = (application as FoldLedgerApplication).appContainer
    private val diagnostics get() = container.paymentDiagnostics
    private var connectedAt = 0L
    private val scope get() = container.paymentScope

    override fun onListenerConnected() {
        super.onListenerConnected()
        connectedAt = System.currentTimeMillis()
        diagnostics.listenerChanged(this, true)
    }

    override fun onListenerDisconnected() {
        disconnect()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        connectedAt = 0
        diagnostics.listenerChanged(this, false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        val source = PaymentSource.fromPackage(pkg)
        val issuer = creditIssuers[pkg]
        val bank = BankNoticeParser.isBankNoticePackage(pkg)
        val transit = TransitAutoDebit.isTransitNoticePackage(pkg)
        if (com.foldledger.app.BuildConfig.BUILD_TYPE == "paymentLab" && pkg != "lab.billio.wallet") return
        if (source != PaymentSource.WECHAT && source != PaymentSource.ALIPAY && !bank && !transit && issuer == null && pkg !in ShoppingReceipt.packages && pkg != IncomeNotice.FISH) {
            if (pkg in MerchantReceipts.apps && diagnostics.capture.accepts(pkg) && connectedAt != 0L &&
                sbn.user == Process.myUserHandle() && authorized(this) && sbn.postTime >= connectedAt &&
                (Build.VERSION.SDK_INT < 29 || isTrustedDelegatedSender(pkg, sbn.opPkg))) {
                captureNotice(sbn, "商户支付通知，仅诊断", false, null)
            }
            return
        }
        if (connectedAt == 0L || sbn.user != Process.myUserHandle()) {
            if (bank && diagnostics.capture.accepts(pkg)) diagnostics.journalNotice("银行卡通知 · 跳过：监听未就绪")
            return
        }
        // 厂商系统推送代发时 pkg 仍是目标应用、opPkg 为系统推送服务包名；对所有已监听来源放行系统推送通道。
        val delegated = Build.VERSION.SDK_INT >= 29 && !isTrustedDelegatedSender(pkg, sbn.opPkg)
        if (delegated) {
            if (bank && diagnostics.capture.accepts(pkg)) diagnostics.journalNotice("银行卡通知 · 跳过：来源包不一致")
            return
        }
        val n = sbn.notification
        if (pkg == ShoppingReceipt.PDD && Build.VERSION.SDK_INT >= 29 && n.shortcutId != null) return
        if (PaymentNoticeParser.isNew(n, sbn.postTime, System.currentTimeMillis(), connectedAt, true) &&
            n.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 && authorized(this)) {
            if (transit) {
                handleTransitNotice(pkg, sbn)
                return
            }
            val title = n.extras?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
            if (pkg == IncomeNotice.FISH || bank || source == PaymentSource.ALIPAY) {
                val income = if ((Build.VERSION.SDK_INT < 29 || n.shortcutId == null) &&
                    n.extras?.containsKey(android.app.Notification.EXTRA_TEXT_LINES) != true &&
                    n.category in setOf(null, android.app.Notification.CATEGORY_STATUS, android.app.Notification.CATEGORY_EVENT,
                        android.app.Notification.CATEGORY_REMINDER, android.app.Notification.CATEGORY_MESSAGE)) {
                    PaymentNoticeParser.visibleBody(n)?.let { visible ->
                        IncomeNotice.parse(pkg, title, visible,
                            sbn.key + ":" + (n.`when`.takeIf { it > 0L } ?: sbn.postTime), sbn.postTime)
                    }
                } else null
                if (income != null) {
                    scope.launch {
                        val origin = PaymentSource.fromPackage(income.sourcePackage) ?: return@launch
                        if (origin !in container.preferencesRepository.enabledPaymentSources.first()) return@launch
                        val trace = DiagnosticTrace(DiagnosticOrigin.LIVE)
                        val service = diagnostics.connectedService
                        if (service != null) service.receiveDirectNotice(income, trace)
                        else deliverWithoutAccessibility(income, trace)
                    }
                    return
                }
                if (pkg == IncomeNotice.FISH) return
            }
            if (pkg in ShoppingReceipt.packages && (Build.VERSION.SDK_INT < 29 || n.shortcutId == null)) {
                val visible = PaymentNoticeParser.visibleBody(n)
                if (visible != null && title.length <= 24) {
                    scope.launch {
                        try {
                            if (PaymentSource.MERCHANT_APP !in container.preferencesRepository.enabledPaymentSources.first()) return@launch
                            val signal = ShoppingReceipt.notice(pkg, title.trim(), visible, "${sbn.key}:${n.`when`}", sbn.postTime)
                                ?: return@launch
                            val trace = captureNotice(sbn, "商户扣款回执", false, signal.amountMinor)
                            deliverWithoutAccessibility(signal, trace)
                        } catch (error: RuntimeException) {
                            diagnostics.error(null, "核对商户通知", error)
                        }
                    }
                }
                if (issuer == null) return
            }
            val trusted = when {
                bank && BankNoticeParser.isSms(pkg) -> title.matches(Regex("""(?:\+?86)?95[35]\d{2}"""))
                issuer != null -> title in setOf("京东白条", "白条", "抖音月付", "美团月付", "还款成功", "京东金融", "京东", "抖音", "美团") || title.startsWith(issuer) || title.startsWith("京东白条")
                bank -> true
                source == PaymentSource.WECHAT -> title.replace(Regex("""^[\[【(（]\d+条[\]】)）]\s*"""), "") in
                    setOf("微信支付", "微信支付凭证", "微信支付助手", "微信支付通知")
                else -> PaymentNoticeParser.isTrustedAlipayTitle(title)
            }
            val body = if (trusted) PaymentNoticeParser.visibleBody(n) else null
            if (body != null && (bank || source == PaymentSource.ALIPAY) && issuer == null) {
                scope.launch {
                    val channel = if (bank) PaymentSource.BANK_CARD else PaymentSource.ALIPAY
                    if (channel !in container.preferencesRepository.enabledPaymentSources.first()) return@launch
                    val handledByPocket = try {
                        container.assetAccounts.pocketReceipt("$title $body", sbn.postTime)
                    } catch (error: RuntimeException) {
                        diagnostics.error(null, "核对专款通知", error)
                        false
                    }
                    if (!handledByPocket) {
                        routeNotice(sbn, pkg, source, issuer, bank, title, body)
                    }
                }
                return
            }
            routeNotice(sbn, pkg, source, issuer, bank, title, body)
            return
        }
        if (pkg != ShoppingReceipt.PDD && pkg != IncomeNotice.FISH && !transit) routeNotice(sbn, pkg, source, issuer, bank, "", null)
    }

    private fun handleTransitNotice(pkg: String, sbn: StatusBarNotification) {
        var trace = DiagnosticTrace(DiagnosticOrigin.LIVE)
        scope.launch {
            try {
                if (!authorized(this@PaymentNoticeListener)) return@launch
                val enabled = container.preferencesRepository.enabledPaymentSources.first()
                val effectiveSource = TransitAutoDebit.resolveEffectiveSource(enabled) ?: return@launch
                val now = System.currentTimeMillis()
                val created = sbn.notification.`when`
                trace = captureNotice(sbn, "交通扣款候选", true, null)
                val (reason, evidence) = TransitAutoDebit.readNotification(pkg, sbn.notification, sbn.postTime, now, connectedAt, true)
                diagnostics.noticeDetail(trace, sbn.notification, evidence != null)
                if (diagnostics.capture.accepts(pkg) || evidence != null) {
                    diagnostics.log(trace, PaymentStep.RULE, "交通扣款通知 · " +
                        if (evidence == null) "未入队 · $reason"
                        else "$reason facts[商户=${evidence.merchant};渠道=${evidence.paymentChannel};金额=***]")
                }
                if (evidence == null) return@launch
                val signal = evidence.toSignal(effectiveSource, "${sbn.key}:$created:${sbn.postTime}", sbn.postTime)
                val service = diagnostics.connectedService
                if (service != null) service.receiveDirectNotice(signal, trace)
                else deliverWithoutAccessibility(signal, trace)
            } catch (error: RuntimeException) {
                diagnostics.error(trace, "核对交通扣款通知", error)
            }
        }
    }

    private fun routeNotice(sbn: StatusBarNotification, pkg: String, source: PaymentSource?, issuer: String?,
                            bank: Boolean, title: String, body: String?) {
        val n = sbn.notification
        if (body != null) {
            if (issuer != null && issuer !in title + body) return
            if (Regex("还款(?:已)?成功|成功还款").containsMatchIn(title + body)) {
                scope.launch {
                    val channel = when { issuer != null -> PaymentSource.CREDIT_NOTICE; bank -> PaymentSource.BANK_CARD; else -> source }
                    if (channel == null || channel !in container.preferencesRepository.enabledPaymentSources.first()) return@launch
                    val key = "receipt:" + PaymentReceiptRules.identityKey(channel, "${sbn.key}:${n.`when`}")
                    runCatching { container.assetAccounts.recognizeRepayment("$title $body", key, sbn.postTime) }
                        .onFailure { diagnostics.error(null, "核对还款通知", it) }
                }
                return
            }
        }
        if (issuer != null) return
        if (source == PaymentSource.WECHAT || source == PaymentSource.ALIPAY) {
            handleDirectNotice(source, sbn)
            return
        }

        // 独立银行卡 / 动账短信通知识别通道（直刷银行卡或锁屏扣款无需依赖无障碍前台支付会话）
        if (!authorized(this)) {
            if (diagnostics.capture.accepts(pkg)) diagnostics.journalNotice("银行卡通知 · 跳过：未授权通知使用权")
            return
        }
        try {
            val now = System.currentTimeMillis()
            val created = sbn.notification.`when`
            val trace = captureNotice(sbn,"银行支付候选",true,null)
            val (reason, evidence) = BankNoticeParser.readNotification(pkg, sbn.notification, sbn.postTime, now, connectedAt, true)
            diagnostics.noticeDetail(trace, sbn.notification, evidence != null)
            if ((diagnostics.capture.accepts(pkg) || diagnostics.isFeedbackRecordingFor(pkg)) &&
                (!BankNoticeParser.isSms(pkg) || evidence != null))
                diagnostics.log(trace, PaymentStep.RULE, "银行卡通知 · " + if (evidence == null) "未入队 · $reason"
                    else "$reason facts[渠道=" + evidence.displayMerchant() + ";金额=***]")
            if (evidence == null) {
                if (diagnostics.capture.accepts(pkg) && !BankNoticeParser.isSms(pkg)) diagnostics.journalNotice("银行卡通知 · 未入队：$reason")
                return
            }

            val signal = evidence.toSignal("${sbn.key}:$created:${sbn.postTime}", sbn.postTime)
            val service = diagnostics.connectedService
            if (service != null) {
                service.receiveBankNotice(signal, reason, trace)
            } else {
                diagnostics.journalNotice("银行卡通知 · 已匹配，无障碍服务未连接，转备用通知")
                scope.launch { deliverWithoutAccessibility(signal, trace) }
            }
        } catch (error: RuntimeException) {
            diagnostics.journalNotice("银行卡通知 · 处理异常：${error.javaClass.simpleName}")
            diagnostics.error(null, "核对银行卡通知", error)
        }
    }

    private fun captureNotice(sbn: StatusBarNotification, reason: String, bank: Boolean, amount: Long?): DiagnosticTrace {
        val pkg = sbn.packageName
        val fallback = DiagnosticTrace(DiagnosticOrigin.LIVE, android.os.SystemClock.elapsedRealtimeNanos(), pkg)
        if (!diagnostics.capture.accepts(pkg)) return fallback
        val n = sbn.notification
        if (n.flags and (android.app.Notification.FLAG_GROUP_SUMMARY or android.app.Notification.FLAG_ONGOING_EVENT or
                android.app.Notification.FLAG_FOREGROUND_SERVICE) != 0) return fallback
        val original = PaymentSnapshot.notice(n,pkg,sbn.postTime) ?: return fallback
        val nodes = PaymentPrivacy.notice(n, bank, amount != null, trusted = true)
        if (nodes.isNotEmpty()) {
            val trace = DiagnosticTrace(DiagnosticOrigin.LIVE, android.os.SystemClock.elapsedRealtime(), pkg)
            diagnostics.receivedEvent()
            diagnostics.capture.event("NOTICE", pkg, trace.attempt, reason, nodes = nodes, amount = amount,
                delayMs = if (n.`when` > 0) sbn.postTime - n.`when` else null, trigger = true,
                key = PaymentPrivacy.alias(sbn.key + n.`when` + sbn.postTime), original = original)
            return trace
        }
        return fallback
    }

    private fun handleDirectNotice(source: PaymentSource, sbn: StatusBarNotification) {
        var trace = DiagnosticTrace(DiagnosticOrigin.LIVE)
        scope.launch {
            try {
                if (!authorized(this@PaymentNoticeListener)) return@launch
                if (source !in container.preferencesRepository.enabledPaymentSources.first()) return@launch
                val now = System.currentTimeMillis()
                val created = sbn.notification.`when`
                trace = captureNotice(sbn,"支付服务候选",false,null)
                val checked = PaymentNoticeParser.read(source, sbn.notification, sbn.postTime, now, connectedAt, true)
                val accepted = checked.amountMinor != null || checked.manualAmount
                diagnostics.noticeDetail(trace, sbn.notification, checked.amountMinor != null && !checked.packetIncome)
                val rawTitle = sbn.notification.extras
                    ?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
                if (diagnostics.capture.accepts(sbn.packageName) || accepted || checked.reason.startsWith("亲情卡") ||
                    (source == PaymentSource.ALIPAY && (PaymentNoticeParser.isTrustedAlipayTitle(rawTitle) ||
                        PaymentNoticeParser.isAcceptedTitle(source, rawTitle))))
                    diagnostics.log(trace, PaymentStep.RECOGNITION, "支付通知 · " +
                        (if (accepted) "" else "未入队 · ") + checked.reason)
                val amount = checked.amountMinor
                if (amount == null && !checked.manualAmount) return@launch

                val signal = ParsedPaymentSignal(
                    ruleId = checked.familyRule ?: if (checked.packetIncome) source.packetRule() else "${source.name.lowercase()}-notice-${checked.kind.ruleWord}-v1",
                    sourcePackage = source.packageName,
                    detectedType = if (checked.packetIncome) com.foldledger.app.core.model.TransactionType.INCOME
                        else com.foldledger.app.core.model.TransactionType.EXPENSE,
                    amountMinor = amount ?: 0L,
                    merchant = checked.merchant,
                    product = checked.product,
                    paymentChannel = when (checked.familyRule) {
                        AlipayFamily.REVIEW -> "亲情卡"
                        AlipayFamily.PAYER -> PaymentNoticeParser.visibleBody(sbn.notification)
                            ?.let { com.foldledger.app.core.data.assets.paymentChannel(it) } ?: "亲情卡"
                        else -> PaymentNoticeParser.visibleBody(sbn.notification)?.let { com.foldledger.app.core.data.assets.paymentChannel(it) }
                    },
                    dedupKey = PaymentReceiptRules.identityKey(source, "notice:${sbn.key}:$created:${sbn.postTime}"),
                    reference = checked.reference,
                    capturedAtEpochMs = sbn.postTime,
                    manualAmount = checked.manualAmount
                )
                val service = diagnostics.connectedService
                if (service != null) service.receiveDirectNotice(signal, trace)
                else deliverWithoutAccessibility(signal, trace)
            } catch (error: RuntimeException) {
                diagnostics.error(trace, "核对支付通知", error)
            }
        }
    }

    private suspend fun deliverWithoutAccessibility(signal: ParsedPaymentSignal, trace: DiagnosticTrace) {
        try {
            val source = PaymentSource.fromPackage(signal.sourcePackage) ?: return
            if (source !in container.preferencesRepository.enabledPaymentSources.first()) return
            val decision = container.autoAccounting.recognize(signal)
            diagnostics.capture.recognition(signal, trace, decision)
            diagnostics.logFeedbackRule(trace, signal.ruleId)
            diagnostics.log(trace, PaymentStep.DEDUP, decision.summary)
            val record = decision.row ?: return
            val mode = container.preferencesRepository.autoAccountingMode.first()
            val autoSilent = mode == AutoAccountingMode.SILENT || TransitAutoDebit.shouldAutoSilent(record, mode)
            if (source != PaymentSource.MERCHANT_APP && autoSilent) {
                val missingMerchant = record.merchant.isNullOrBlank() && record.suggestedNote.isBlank() && record.amountMinor > 0L
                if (missingMerchant) {
                    diagnostics.log(trace, PaymentStep.ACTION, "未识别到商户名称，保留待确认并转备用通知")
                    diagnostics.journalNotice("支付通知 · 商户未知，转待确认补填商户")
                } else {
                    val receipt = container.autoAccounting.confirmSilently(record.id)
                    if (receipt != null) {
                        val silentTag = if (mode != AutoAccountingMode.SILENT) "交通自动无感记账已完成" else "无无障碍服务，无感记账已完成"
                        diagnostics.log(trace, PaymentStep.ACTION, silentTag)
                        diagnostics.journalNotice("支付通知 · $silentTag")
                        PaymentAccessibilityService.postSavedNotification(this, receipt)
                        maybeAlertAccessibilityDisconnected(source)
                        return
                    }
                    diagnostics.log(trace, PaymentStep.ACTION, "需核对交易、金额或分类，转备用通知")
                    diagnostics.journalNotice("支付通知 · 无感记账未完成（需核对交易、金额或分类），转备用通知")
                }
            }
            diagnostics.log(trace, PaymentStep.QUEUE, "待确认账单已保存，等待无障碍弹窗")
            val status = PaymentAccessibilityService.postPendingNotification(this)
            diagnostics.journalNotice("支付通知 · 待确认已保存；备用通知：${status ?: "已提交"}")
            maybeAlertAccessibilityDisconnected(source)
        } catch (error: RuntimeException) {
            diagnostics.journalNotice("通知入队或保存失败 · 检查待确认账单")
            PaymentAccessibilityService.postPendingNotification(this)
            diagnostics.error(trace, "无障碍服务断开时处理支付通知", error)
        }
    }

    private fun maybeAlertAccessibilityDisconnected(source: PaymentSource) {
        if (diagnostics.connectedService != null) return
        if (source !in setOf(PaymentSource.WECHAT, PaymentSource.ALIPAY, PaymentSource.MERCHANT_APP)) return
        if (com.foldledger.app.BuildConfig.BUILD_TYPE in setOf("uxPreview", "r2Probe")) return
        val system = PaymentSystemStatus.read(this)
        // 仅当系统开关仍开着但服务断连（故障态），或本轮曾正常连接无障碍且尚未消费掉线提醒时才提示，
        // 绝不持续骚扰手动关闭无障碍改用纯通知的用户。
        if (!system.settingEnabled && !KeepAliveNotifications.isDisconnectAlertArmed(this)) return
        KeepAliveNotifications.maybeNotifyDisconnected(
            this,
            "本次消费已通过通知兜底记录，但无障碍服务已断开",
            consumeArm = !system.settingEnabled
        )
    }

    companion object {
        private const val XIAOMI_PUSH_PACKAGE = "com.xiaomi.xmsf"
        private val SYSTEM_PUSH_PACKAGES = setOf(
            XIAOMI_PUSH_PACKAGE,
            "com.huawei.android.pushagent",
            "com.huawei.hwid",
            "com.hihonor.pushagent",
            "com.hihonor.android.pushagent",
            "com.heytap.mcs",
            "com.heytap.push",
            "com.coloros.mcs",
            "com.oplus.mcs",
            "com.oplus.push",
            "com.oplus.notificationmanager",
            "com.vivo.pushservice",
            "com.meizu.cloud",
            "com.meizu.ups.push.android",
            "com.sec.spp.push"
        )

        private val lastRebindAttemptMs = java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE)

        internal fun isTrustedDelegatedSender(pkg: String, opPkg: String?): Boolean =
            opPkg == null || opPkg == pkg || opPkg in SYSTEM_PUSH_PACKAGES

        internal fun requestRebindIfAuthorized(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !authorized(context)) return false
            val now = android.os.SystemClock.elapsedRealtime()
            val prev = lastRebindAttemptMs.get()
            if (prev != Long.MIN_VALUE && now - prev in 0L..15_000L) return false
            if (!lastRebindAttemptMs.compareAndSet(prev, now)) return false
            return runCatching {
                requestRebind(ComponentName(context.applicationContext, PaymentNoticeListener::class.java))
                true
            }.getOrDefault(false)
        }

        internal fun authorized(context: Context): Boolean = if (Build.VERSION.SDK_INT >= 27) {
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(ComponentName(context, PaymentNoticeListener::class.java))
        } else context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    }
}

internal object NoticeFilter {
    data class Result(val reason: String, val proof: ReceiptEvidence? = null)

    fun read(source: PaymentSource, n: android.app.Notification, posted: Long, now: Long, connectedAt: Long, newPost: Boolean): Result {
        if (!newPost || posted < connectedAt || now - posted !in 0L..8_000L ||
            n.`when` !in (posted - 10_000)..(posted + 1_000)) return Result("忽略旧通知或重复更新")
        if (n.flags and (android.app.Notification.FLAG_GROUP_SUMMARY or android.app.Notification.FLAG_ONGOING_EVENT or
                    android.app.Notification.FLAG_FOREGROUND_SERVICE) != 0 || n.visibility == android.app.Notification.VISIBILITY_SECRET ||
            n.category !in setOf(null, android.app.Notification.CATEGORY_STATUS, android.app.Notification.CATEGORY_EVENT,
                android.app.Notification.CATEGORY_REMINDER) || n.shortcutId != null) return Result("跳过会话、汇总或非支付类型")
        val extras = n.extras ?: return Result("通知没有可用字段")
        if (extras.containsKey(android.app.Notification.EXTRA_MESSAGES) || extras.containsKey(android.app.Notification.EXTRA_TEXT_LINES) ||
            extras.containsKey(android.app.Notification.EXTRA_CONVERSATION_TITLE) || extras.containsKey(android.app.Notification.EXTRA_REMOTE_INPUT_HISTORY) ||
            extras.containsKey(android.app.Notification.EXTRA_BIG_TEXT) || n.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true)
            return Result("跳过会话、多段或可回复通知")
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.takeIf { it.length <= 20 }?.toString()
            ?: return Result("没有支付标题")
        if (!ReceiptEvidenceParser.acceptsTitle(source, title)) return Result("标题不属于支付通知")
        val text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.takeIf { it.length in 4..120 }?.toString()
            ?: return Result("金额正文缺失或被隐藏")
        val proof = ReceiptEvidenceParser.notice(source, title, text)
            ?: return Result("未匹配单一已付支出回执")
        return Result("已匹配新支出回执，核对结果窗口", proof)
    }
}
