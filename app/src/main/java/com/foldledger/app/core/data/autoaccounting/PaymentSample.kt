package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import com.foldledger.app.BuildConfig
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val SAMPLE_FORMAT = 2
internal const val PAYMENT_RULES = "fusion-68.2"
internal val sampleJson = Json { encodeDefaults = false }

@Serializable
internal data class SafeNode(
    val index: Int, val parent: Int, val role: String, val words: List<String> = emptyList(),
    val completion: Boolean = false, val original: OriginalNode? = null
)

@Serializable
internal data class SampleEvent(
    val ms: Long, val type: String, val pkg: String = "", val page: String = "",
    val window: Int? = null, val attempt: Long? = null, val reason: String = "",
    val nodes: List<SafeNode> = emptyList(), val size: Int? = null,
    val amount: Long? = null, val merchant: String? = null, val product: String? = null,
    val rule: String? = null, val identity: String? = null, val reference: String? = null,
    val session: String? = null, val verified: Boolean = false, val via: String? = null,
    val native: Boolean = false, val checkout: Boolean = false, val merchantFlow: Boolean = false,
    val returned: Boolean = false, val outgoing: String? = null, val repeat: Int = 1,
    val delayMs: Long? = null, val seq: String = "", val focus: Boolean = false,
    val original: OriginalEvent? = null, val originalMerchant: String? = null,
    val originalProduct: String? = null, val limited: Boolean = false
)

@Serializable
internal data class SampleHeader(
    val id: String, val time: Long, val trigger: String, val platforms: List<String>,
    val status: String, val scene: String, val complete: Boolean, val clipped: Boolean,
    val apk: String, val rules: String, val format: Int, val origin: String, val disclosure: String = "PRIVATE"
)

@Serializable
internal data class PaymentSample(val header: SampleHeader, val events: List<SampleEvent>)

internal fun platformName(pkg: String) = MerchantReceipts.apps[pkg] ?:
    PaymentSource.fromPackage(pkg)?.label ?: if (BankNoticeParser.isBankNoticePackage(pkg)) "银行卡通知" else null

/** Positive vocabulary used for the redacted export. */
internal object PaymentPrivacy {
    private val salt = UUID.randomUUID().toString()
    fun alias(value: String?): String? = value?.takeIf { it.isNotBlank() }?.let {
        val bytes = MessageDigest.getInstance("SHA-256").digest((salt + it).toByteArray())
        "X" + bytes.take(9).joinToString("") { byte -> (byte.toInt() and 255).toString(16).padStart(2, '0') }
    }

    private val brands = MerchantReceipts.apps.values.toSet() + setOf("微信支付","支付宝","微信转账","支付宝转账",
        "微信红包","支付宝红包","瑞幸咖啡","星巴克","滴滴出行","银行卡","云闪付")
    private val goods = setOf("蓝牙耳机","美式咖啡","咖啡","外卖","地铁","车票","电影票","话费","会员","打车","快递")
    fun party(value: String?) = value?.let { if (it in brands) it else "商户" + alias(it) }
    fun product(value: String?) = value?.let { if (it in goods) it else "商品" + alias(it) }

    private val sensitive = Regex("验证码|校验码|动态码|密码|口令|安全码|付款码|收款码|支付凭证|身份证|提货码|取件码|密钥|登录|OTP", RegexOption.IGNORE_CASE)
    val outcomes = setOf("支付成功","付款成功","交易成功","已支付","已付款","付款完成","支付完成","支付失败","付款失败",
        "交易失败","支付取消","取消支付","付款取消","已取消","交易关闭","退款成功","已退款","退款中","部分退款","全额退款",
        "转账成功","转账完成","已转出","已转账","转账已发出","红包已发出","红包已发送","红包发送成功","支付处理中")
    private val literals = outcomes + setOf("交易详情","我的账单","处理中","交易处理中","付款中","历史账单","未完成","待付款",
        "付款处理中","申请退款","退款说明","退款","身份验证","收款","已退回","已撤销","收款到账","交易记录","等待支付","确认订单","提交订单","去支付","确认支付","收银台","微信支付","支付宝","支付中","待支付",
        "未支付","完成","返回商家","返回首页","查看订单","支付详情","订单详情","历史订单","账单详情","收款成功","待对方确认收款","¥","￥")
    private val amounts = setOf("实付金额","付款金额","支付金额","实际支付","实付","转账金额","红包金额","红包总额","总金额","原价",
        "优惠","优惠金额","立减","折扣","节省","退款金额","已退金额","订单金额","金额","应付金额","实际付款","实际支付金额")
    private val merchants = setOf("商户","商家","商户名称","商家名称","收款方","收款人","转账给","付款给")
    private val products = setOf("商品","商品说明","商品名称","商品信息","服务名称","订单内容","付款说明","交易内容","购买项目","项目名称")
    private val ids = setOf("订单号","订单编号","交易号","交易单号","支付单号","支付订单号")
    private val labels = amounts + merchants + products + ids
    private val cash = Regex("""[¥￥]?\s*(?:\d{1,5}|\d{1,2},\d{3})(?:\.\d{1,2})?元?""")
    private val classPattern = Regex("""[A-Za-z_$][A-Za-z_$.]{1,145}(?:\d{1,2})?""")
    fun page(pkg: String, value: String): String =
        value.takeIf { classPattern.matches(it) && (it.startsWith("$pkg.") ||
            it.startsWith("com.alipay.mobile.") || it.startsWith("com.alipay.android.app.") ||
            it.startsWith("android.") || it.startsWith("androidx.") || it.startsWith("lab.billio.")) &&
            !Regex("password|verify|fingerprint|auth|login", RegexOption.IGNORE_CASE).containsMatchIn(it)
        }.orEmpty()

    class Tree {
        private var previous = ""
        private val nodes = mutableListOf<SafeNode>()
        private var unsafe = false
        fun add(index: Int, parent: Int, role: CharSequence?, tokens: List<String>, clickable: Boolean, original: OriginalNode? = null) {
            if (unsafe) return
            val words = tokens.take(5).map { raw ->
                if (sensitive.containsMatchIn(raw)) unsafe = true
                val key = raw.substringBefore('：').substringBefore(':').trim()
                val text = when {
                    raw in literals || raw in labels -> raw
                    key in labels -> key + "：" + field(key, raw.drop(key.length).trimStart(' ', '：', ':'))
                    cash.matches(raw) && (raw.startsWith("¥") || raw.startsWith("￥") || raw.endsWith("元") ||
                        previous in amounts || previous in setOf("¥","￥")) -> raw
                    previous in labels -> field(previous, raw)
                    raw in brands -> raw
                    else -> "·"
                }
                previous = text
                text
            }
            val name = role?.toString()?.substringAfterLast('.')
            nodes += SafeNode(index, parent, when (name) {
                "Button","TextView","WebView","ImageView","LinearLayout","FrameLayout" -> name
                else -> "View"
            }, words, clickable && "完成" in words, original)
        }
        fun finish() = if (unsafe) emptyList() else nodes.toList()
        private fun field(key: String, value: String): String = when (key) {
            in amounts -> value.takeIf(cash::matches)
            in merchants -> party(value)
            in products -> product(value)
            in ids -> if (value.matches(Regex("[A-Za-z0-9_-]{6,80}"))) alias(value) else null
            else -> null
        } ?: "·"
    }

    private val phrases = (outcomes + setOf("支出","扣款成功","扣款","消费","支付宝","微信支付","已向","人民币","交易提醒",
        "微信支付助手","支付通知","退货","退回","收入","收款成功","到账","待支付","未支付","银行卡","储蓄卡","信用卡","优惠券",
        "已撤销","实际支付","商户","商家","商品名称","商品说明","付款给","交易金额","自动续费提醒") + amounts + brands)
        .sortedByDescending { it.length }
    private val lex = Regex(phrases.joinToString("|") { Regex.escape(it) } +
        """|(?:[¥￥]\s*\d{1,5}(?:\.\d{1,2})?(?![\d.])|(?<![\d.])\d{1,5}(?:\.\d{1,2})?元)|[：:，。；]""")
    fun notice(n: Notification, bank: Boolean, matched: Boolean, trusted: Boolean = false): List<SafeNode> {
        val extras = n.extras ?: return emptyList()
        if (n.visibility == Notification.VISIBILITY_SECRET || extras.containsKey(Notification.EXTRA_MESSAGES) ||
            extras.containsKey(Notification.EXTRA_CONVERSATION_TITLE) || extras.containsKey(Notification.EXTRA_REMOTE_INPUT_HISTORY) ||
            extras.containsKey(Notification.EXTRA_TEXT_LINES) || n.shortcutId != null || n.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true)
            return emptyList()
        fun part(key: String) = extras.getCharSequence(key)?.takeIf { it.length <= 360 }?.toString().orEmpty()
        val title = part(Notification.EXTRA_TITLE)
        if (n.category !in setOf(null, Notification.CATEGORY_STATUS, Notification.CATEGORY_EVENT, Notification.CATEGORY_REMINDER) &&
            (n.category !in setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_SOCIAL) ||
                title !in setOf("微信支付","微信支付凭证","微信支付助手","微信支付通知","支付宝","支付宝支付","付款成功","支付成功","支出提醒","交易提醒","账单提醒")))
            return emptyList()
        val body = part(Notification.EXTRA_BIG_TEXT).ifBlank { part(Notification.EXTRA_TEXT) }.ifBlank { part(Notification.EXTRA_SUMMARY_TEXT) }
        if (sensitive.containsMatchIn(body) || sensitive.containsMatchIn(title.replace("微信支付凭证","微信支付"))) return emptyList()
        if (!trusted && !matched && outcomes.none { it in body || it in title } && !Regex("扣款|消费|支出").containsMatchIn(body)) return emptyList()
        if (!trusted && !bank && !matched && !Regex("微信支付|支付宝|付款成功|支付成功|交易提醒|账单提醒|支出提醒|支付通知|支付失败|退款").containsMatchIn(title + body.take(8))) return emptyList()
        return listOf(title, body).mapIndexed { i, text ->
            SafeNode(i + 1, 0, if (i == 0) "title" else "body", lex.findAll(text).take(48).map { it.value }.toList())
        }
    }
}

internal fun sampleOrigin() = if (BuildConfig.BUILD_TYPE == "paymentLab") "SIMULATOR" else "LIVE"

internal fun PaymentSample.forExport(full: Boolean): PaymentSample {
    val meta = header.copy(disclosure = if (full) "FULL" else "REDACTED")
    if (full) return copy(header = meta)
    return PaymentSample(meta,events.map { event ->
        event.copy(amount = null, reason = NoticeDiagnostics.maskFacts(event.reason),
            original = null,originalMerchant = null,originalProduct = null,
            nodes = event.nodes.map { node ->
                node.copy(original = null, words = node.words.map(NoticeDiagnostics::mask))
            })
    })
}
