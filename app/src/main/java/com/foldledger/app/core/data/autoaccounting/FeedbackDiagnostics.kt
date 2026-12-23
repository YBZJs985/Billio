package com.foldledger.app.core.data.autoaccounting

import android.os.Build
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import java.text.Normalizer
import java.util.Locale

/**
 * Summarize generated fields and decisions. Opt-in NOTICE_TEXT entries are amount-masked
 * before journaling and shown in the user preview. Never include raw payment samples.
 */
internal object FeedbackDiagnostics {
    private const val MASK = "***"
    private const val MAX_LENGTH = 4_000
    private const val MAX_RECORDS = 8
    private val safeDevice = Regex("[^\\p{L}\\p{M}\\p{Nd} ._+()-]")
    private val longNumber = Regex("(?:[0-9][ .()-]?){7,}")

    private val sensitiveFields = linkedMapOf(
        "银行卡号或尾号" to listOf("卡号", "尾号", "银行卡", "账户号", "账号", "cardnumber", "cardtail", "last4", "iban"),
        "账户余额" to listOf("余额", "额度", "可用额", "balance"),
        "手机号" to listOf("手机", "电话", "联系方式", "phone", "mobile"),
        "姓名" to listOf("姓名", "联系人", "收款人", "付款人", "收件人", "户名", "fullname", "payer", "payee"),
        "完整订单号" to listOf("订单号", "订单编号", "交易单号", "交易号", "支付单号", "交易编号", "商户单号", "orderid", "orderno", "tradeid")
    )

    private val hints = PaymentRoute.entries.map { it.label } + listOf(
        "应用包名与订阅事件类型通过", "本地合成微信收银台与付款结果事件", "已关联合成收银台和付款结果页",
        "服务未连接", "窗口状态变化", "窗口内容变化", "支付通知", "银行卡通知", "支付成功", "付款成功", "交易成功",
        "支付失败", "未支付", "付款取消", "退款", "收款", "转账", "红包", "历史订单", "订单详情",
        "币种后置", "标准金额", "已匹配银行卡支出动账", "没有支出关键词", "非支出或交易未完成",
        "存在多个消费金额", "缺少有效金额", "银行通知正文长度不在有效范围", "忽略旧银行通知或重复更新",
        "跳过汇总、常驻或隐私隐藏通知", "亲情卡标题不匹配", "亲情卡非扣款或交易未完成", "亲情卡多条通知不合并",
        "亲情卡缺少已消费依据", "亲情卡本人扣款", "亲情卡需核对付款人", "亲情卡", "通知正文缺失或属于会话",
        "标题不是支付服务通知", "缺少付款或转出成功语义", "支付页已识别", "不重复入队", "通知出现多个金额",
        "锁屏", "空树或缺项", "根节点", "缺少金额", "读到唯一金额", "缺少有效订单标识",
        "无匹配的新支出通知", "缺少明确的转账或红包成功状态", "缺少可核对的商户",
        "测试数据不会入账", "同一交易", "疑似重复", "重复事件", "已完成", "待确认"
    )
    private val results = listOf(
        "入队失败" to "入队失败，可重试",
        "无感记账已完成" to "无感记账已完成",
        "已保留待确认记录" to "已保留待确认记录",
        "待确认支出已保存" to "待确认支出已保存",
        "不重复入队" to "未重复入队",
        "服务未连接" to "服务未连接",
        "支付失败" to "支付失败",
        "未入队" to "未入队",
        "已提交待确认通知" to "已提交待确认通知",
        "已请求本地测试" to "已请求本地测试",
        "测试数据不会入账" to "本地测试未入账"
    )
    private val knownRules = buildSet {
        addAll(listOf(
            AlipayFamily.PAYER, AlipayFamily.REVIEW, AlipayFamily.SCREEN, IncomeNotice.SALE,
            IncomeNotice.COLLECTION, IncomeNotice.BANK, IncomeNotice.SALARY, IncomeNotice.INTEREST, IncomeNotice.WALLET,
            "wechat-transfer-detail-v1", "wechat-transfer-pending-v1", "wechat-transfer-out-v1",
            "wechat-red-packet-out-v1", "screen-transfer-out-v1", "merchant-app-receipt",
            "bank-notice-thirdparty-v1", "bank-notice-direct-v1", "bank-notice-thirdparty-v1-sms", "bank-notice-direct-v1-sms"
        ))
        PaymentSource.entries.forEach { source ->
            val prefix = source.name.lowercase(Locale.ROOT)
            add("merchant-receipt-$prefix-v1")
            add("merchant-receipt-$prefix-native-v2")
            PaymentKind.entries.forEach { kind ->
                add("$prefix-screen-manual-${kind.ruleWord}-v1")
                add("$prefix-screen-${kind.ruleWord}-out-v1")
                add("$prefix-notice-${kind.ruleWord}-v1")
            }
        }
    }
    private val ruleToken = Regex("(?<![A-Za-z0-9_-])[a-z][a-z0-9_-]{6,60}(?![A-Za-z0-9_-])")

    // 结构化“识别摘要”：只保留下列自有派生字段，不含页面原文、卡号、单号或联系人。
    private val factsPattern = Regex("""facts\[([^\]\n]{1,700})\]""")
    private val factsAllowed = setOf("rule", "商户", "内容", "渠道", "金额", "分类", "备注", "模式", "决策")
    private val factsUnsafe = Regex("""[^\p{L}\p{M}\p{N} ._\-·|/()（）&]+""")
    private val longDigitsInline = Regex("""\d{7,}""")

    private fun factsPairs(raw: String): List<String> = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        .replace('\n', ' ').split(';').mapNotNull { piece ->
            val key = piece.substringBefore('=').trim()
            val value = piece.substringAfter('=', "").trim()
            if (key !in factsAllowed || value.isEmpty()) return@mapNotNull null
            if (key == "金额") return@mapNotNull "金额=$MASK"
            val clean = if (key == "rule") value else NoticeDiagnostics.mask(value)
            val safe = factsUnsafe.replace(clean, "").take(36)
                .let { if (longDigitsInline.containsMatchIn(it)) longDigitsInline.replace(it, MASK) else it }
            if (safe.isBlank()) null else "$key=$safe"
        }.take(9)

    fun trustedPackage(value: String?): String? = value?.takeIf {
        PaymentSource.fromPackage(it) != null || it in MerchantReceipts.listeningPackages ||
            BankNoticeParser.isBankNoticePackage(it) || it == BuildConfig.APPLICATION_ID
    }

    fun allows(sources: Set<PaymentSource>, value: String?): Boolean = when {
        sources.isEmpty() -> false
        value == null -> true
        value in MerchantReceipts.listeningPackages -> PaymentSource.MERCHANT_APP in sources
        BankNoticeParser.isBankNoticePackage(value) -> PaymentSource.BANK_CARD in sources
        else -> PaymentSource.fromPackage(value) in sources
    }

    private fun fixedRule(text: String): String? = ruleToken.findAll(text)
        .map { it.value }.firstOrNull { it in knownRules }

    fun publicRuleId(value: String): String? = value.takeIf { it in knownRules }

    private fun fixedDedup(text: String): String? = PaymentRecognitionEngine.Reason.entries
        .firstOrNull { it.label in text }?.label
        ?: "测试跳过去重".takeIf { it in text || "跳过与正式账本的去重" in text }

    private fun fixedResult(text: String): String? = results.firstOrNull { (token, label) ->
        token in text || label in text
    }?.second

    fun safeDetail(step: PaymentStep, raw: String): String {
        val normalized = Normalizer.normalize(raw.take(2_400), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .filterNot { Character.getType(it) == Character.FORMAT.toInt() }
        val compact = normalized.filterNot(Char::isWhitespace)
        val facts = factsPattern.find(normalized)?.groupValues?.get(1)?.let(::factsPairs)
            ?.takeIf { it.isNotEmpty() }?.joinToString(";")?.let { "facts[$it]" }
        return buildList {
            if (step == PaymentStep.RULE) fixedRule(normalized)?.let(::add)
            if (step == PaymentStep.DEDUP) fixedDedup(normalized)?.let(::add)
            facts?.let(::add)
            fixedResult(normalized)?.let(::add)
            addAll(hints.filter { it in normalized }.take(3))
            sensitiveFields.forEach { (field, keys) ->
                if (keys.any { it in compact }) add("$field=$MASK")
            }
            add("原文=$MASK")
        }.distinct().joinToString(" · ")
    }

    fun environment(spec: AdaptiveLayoutSpec): String = buildString {
        appendLine("【环境摘要】")
        appendLine("版本：${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）")
        appendLine("机型：${deviceField(Build.MANUFACTURER)} ${deviceField(Build.MODEL)}")
        appendLine("系统：Android ${deviceField(Build.VERSION.RELEASE)}（API ${Build.VERSION.SDK_INT}）")
        append("屏态：${screenMode(spec.layoutMode)} · ${spec.windowWidthDp}×${spec.windowHeightDp} dp")
    }

    fun report(
        spec: AdaptiveLayoutSpec,
        enabled: Boolean,
        mode: AutoAccountingMode,
        sources: Set<PaymentSource>,
        system: PaymentSystemStatus,
        state: PaymentDiagnosticState
    ): String = buildString {
        appendLine(environment(spec))
        appendLine("包名：${BuildConfig.APPLICATION_ID}")
        appendLine()
        appendLine("【自动记账配置】")
        appendLine("支付识别：${if (enabled) "开启" else "关闭"} · 记账模式：${mode.label}")
        appendLine("无障碍：${authorization(system.authorized)} · 服务：${connection(state.connected)}")
        appendLine("通知使用权：${authorization(system.listenerAuthorized)} · 监听：${connection(state.listenerConnected)}")
        appendLine("应用通知：${if (system.notifications) "开启" else "关闭"}")
        appendLine("已选择的第三方应用规则：${sources.sortedBy { it.ordinal }.joinToString("、") { it.label }.ifEmpty { "无" }}")
        appendLine()
        appendLine("【最近诊断轨迹】")
        // One recognition attempt can generate several journal steps. Do not expose attempt IDs.
        val records = state.entries.asReversed().groupBy {
            it.trace.attempt?.let { id -> Triple(it.trace.origin, it.trace.pkg, id) } ?: it.id
        }.values.take(MAX_RECORDS)
        if (records.isEmpty()) appendLine("暂无记录。遇到异常后可在此重新预览。")
        records.forEachIndexed { index, track ->
            val last = track.first()
            val first = track.last()
            val source = trustedPackage(last.trace.pkg) ?: if (last.trace.pkg == null) "未记录" else MASK
            val steps = track.asReversed().map { it.step.label }.distinct().take(8).joinToString(" → ")
            val summary = track.filterNot { it.step == PaymentStep.NOTICE_TEXT }
            val rule = summary.firstNotNullOfOrNull { it.detail.takeIf { _ -> it.step == PaymentStep.RULE }?.let(::fixedRule) }
            val dedup = summary.firstNotNullOfOrNull { it.detail.takeIf { _ -> it.step == PaymentStep.DEDUP }?.let(::fixedDedup) }
            val outcome = summary.firstNotNullOfOrNull { fixedResult(it.detail) } ?: "最近阶段：${last.step.label}"
            val excerpt = track.firstOrNull { it.step == PaymentStep.NOTICE_TEXT }?.detail?.takeIf {
                state.noticeDetails && state.feedbackEnabled
            }
            val snapshots = summary.flatMap { safeDetail(it.step, it.detail).split(" · ") }.distinct().filter {
                it != "原文=$MASK" && !it.startsWith("facts[")
            }
            val snapshot = (snapshots.take(9) + "原文=$MASK").joinToString(" · ")
            val facts = summary.asReversed().firstNotNullOfOrNull { entry ->
                factsPattern.find(entry.detail)?.groupValues?.get(1)?.let(::factsPairs)?.takeIf { it.isNotEmpty() }
            }?.joinToString(" · ")
            val trigger = when {
                last.trace.origin != DiagnosticOrigin.LIVE -> last.trace.origin.label
                rule?.startsWith("bank-notice-") == true || "银行卡通知" in snapshots -> "银行卡通知"
                rule?.contains("-notice-") == true || "支付通知" in snapshots -> "支付通知"
                "窗口状态变化" in snapshots || "窗口内容变化" in snapshots -> "无障碍窗口事件"
                else -> last.trace.origin.label
            }
            val record = "${index + 1}. ${PaymentDiagnostics.formatTime(first.at)}｜$trigger\n" +
                "来源包：$source\n阶段：$steps\n关键快照：$snapshot\n" +
                (if (excerpt != null) "扣款通知（金额已隐藏）：$excerpt\n" else "") +
                (if (facts != null) "识别摘要：$facts\n" else "") +
                "命中规则：${rule ?: "未记录"}｜去重：${dedup ?: "未记录"}｜结果：$outcome\n"
            if (length + record.length > MAX_LENGTH) return@forEachIndexed
            append(record)
        }
    }.trimEnd()

    private fun deviceField(value: String): String =
        longNumber.replace(safeDevice.replace(Normalizer.normalize(value.take(64), Normalizer.Form.NFKC), ""), MASK)
            .trim().ifEmpty { "未知" }

    private fun authorization(value: Boolean) = if (value) "已授权" else "未授权"
    private fun connection(value: Boolean) = if (value) "已连接" else "未连接"
    private fun screenMode(mode: AppLayoutMode) = when (mode) {
        AppLayoutMode.COMPACT_PORTRAIT -> "P0 外屏竖屏"
        AppLayoutMode.COMPACT_LANDSCAPE -> "紧凑横屏"
        AppLayoutMode.EXPANDED_DUAL_PANE -> "P1 内屏横屏"
        AppLayoutMode.MEDIUM_PORTRAIT -> "P2 内屏竖屏"
    }
}
