package com.foldledger.app.core.data.autoaccounting

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.serialization.Serializable

/** Only created for a scoped, visible payment surface. Private payload is stripped for public sharing. */
@Serializable
internal data class OriginalNode(
    val text: String? = null, val description: String? = null, val viewId: String? = null,
    val className: String? = null, val packageName: String? = null, val bounds: String? = null,
    val children: Int = 0, val position: Int = 0, val visible: Boolean = true, val enabled: Boolean = true,
    val clickable: Boolean = false, val focusable: Boolean = false, val focused: Boolean = false,
    val checkable: Boolean = false, val checked: Boolean = false, val selected: Boolean = false,
    val scrollable: Boolean = false, val hint: String? = null, val state: String? = null,
    val blocked: Boolean = false
)

@Serializable
internal data class OriginalEvent(
    val className: String? = null, val eventType: Int? = null, val eventTime: Long? = null,
    val changes: Int? = null, val text: List<String> = emptyList(), val description: String? = null,
    val posted: Long? = null, val created: Long? = null, val category: String? = null,
    val flags: Int? = null, val title: String? = null, val body: String? = null,
    val bigText: String? = null, val summary: String? = null, val channel: String? = null
)

internal object PaymentSnapshot {
    private val secret = Regex(
        """密码|验证码|校验码|动态码|认证码|授权码|安全码|取件码|提货码|口令|密钥|私钥|支付令牌|付款码|收款码|二维码|条形码|付款凭证|登录|身份验证|指纹验证|短信验证|密码键盘|password|passcode|verification.?code|auth.?code|secret|token|private.?key|api.?key|cvv|cvc|otp|pin(?:code|pad)|pay.?code|https?://""",
        RegexOption.IGNORE_CASE)
    private val personal = Regex("""收货地址|配送地址|详细地址|联系地址|地址[：:]|收件人|联系人|身份证|手机号码|手机号|完整账号|银行账号|银行卡号|卡号[：:]|收货人|联系电话|(?<!\d)1[3-9]\d{9}(?!\d)|(?<!\d)\d{15,19}(?!\d)""")
    private val identifier = Regex("订单号|订单编号|交易号|交易编号|交易单号|支付单号|支付订单号|商户单号|流水号|订单流水|转账单号|退款单号|order.?id|trade.?no",RegexOption.IGNORE_CASE)
    private val privateLabel = Regex("地址|收件人|联系人|手机号|银行账号|卡号|身份证|账号|收货人|联系电话|收货信息|配送信息|card.?no|phone|address|account.?number",RegexOption.IGNORE_CASE)
    private val conversation = Regex("聊天记录|群聊|聊天详情|回复消息|输入消息|发送消息|聊天窗口|客服对话|消息列表|chattingui|conversation|chat_message|chatlist|chatroom|chat.?bubble|message.?list|im_chat",RegexOption.IGNORE_CASE)
    val result = Regex("支付成功|交易完成|付款成功|扣款成功|交易成功|已支付|已付款|支付完成|已完成付款|支付失败|付款失败|交易失败|付款取消|取消支付|支付取消|已取消|交易关闭|退款|支付处理中|支付结果|付款结果|支付未完成|返回商家|支付异常|支付超时|支付状态|支付已完成|付款完成|已扣款|扣款失败|支付未成功|支付已取消")
    val order = Regex("确认订单|核对订单|提交订单|去支付|收银台|选择支付方式|确认支付")
    private val paymentNotice = Regex("支付|付款|扣款|交易成功|交易失败|消费|支出|退款|已转出|转账成功|红包已发出|订单已完成")
    private val financial = Regex("""金额|实付|应付|优惠|立减|商户|商品|收款方|[¥￥]|[0-9]元|扣款|支出|交易时间|交易编号|订单编号|订单号|转账|红包""")
    private val grouped = Regex("""(?<!\d)\d{2,6}(?:[ \u00a0-]+\d{2,6}){2,5}(?!\d)""")
    private val auth = Regex("验证码|口令|密码|PIN码|短信验证|指纹验证|一次性代码|动态码|支付密钥|校验码|passcode|password|otp|cvv|cvc",RegexOption.IGNORE_CASE)
    private val bankSender = Regex("""(?:\+?86)?955\d{2}""")
    private val completeNumber = Regex("""(?<!\d)(?:1[3-9]\d{9}|[456]\d{15,18})(?!\d)""")
    private val positive = Regex("""支出|消费|已向|已转账|转账成功|发出红包|交易提醒|完成支付|交易金额|购买成功|已扣款|扣款成功""")
    fun forbidden(value: String?) = value != null && (secret.containsMatchIn(value) || conversation.containsMatchIn(value))
    fun clean(value: String?, label: String = ""): String? {
        if (value == null || forbidden(value)) return null
        if (grouped.findAll(value).any { match -> match.value.count(Char::isDigit) in 11..19 }) return null
        if (privateLabel.containsMatchIn(value) && !identifier.containsMatchIn(value)) return null
        if (!personal.containsMatchIn(value)) return value
        val rest = value.replace(Regex("""(?:订单号|订单编号|交易号|交易编号|交易单号|支付单号|支付订单号|商户单号|流水号|转账单号|退款单号)[：:\s]*[A-Za-z0-9_-]+"""),"")
        return value.takeIf { !personal.containsMatchIn(rest) ||
            (identifier.containsMatchIn(label) && !completeNumber.matches(value) && value.matches(Regex("[A-Za-z0-9_-]+"))) }
    }

    fun event(event: AccessibilityEvent, textAllowed: Boolean): OriginalEvent? {
        if (event.isPassword) return null
        val page = event.className?.toString()
        if (forbidden(page)) return null
        val words = if (textAllowed) event.text.map { it.toString() } else emptyList()
        if (words.any(::forbidden) || words.any { privateLabel.containsMatchIn(it) } || words.sumOf { it.length.toLong() } > 65536) return null
        return OriginalEvent(page,event.eventType,event.eventTime,event.contentChangeTypes,
            words.mapNotNull { clean(it) }, if (textAllowed) clean(event.contentDescription?.toString()) else null)
    }

    fun notice(n: android.app.Notification, pkg: String, posted: Long): OriginalEvent? {
        val extras = n.extras ?: return null
        if (n.visibility == android.app.Notification.VISIBILITY_SECRET || n.shortcutId != null ||
            extras.containsKey(android.app.Notification.EXTRA_MESSAGES) ||
            extras.containsKey(android.app.Notification.EXTRA_CONVERSATION_TITLE) ||
            extras.containsKey(android.app.Notification.EXTRA_REMOTE_INPUT_HISTORY) ||
            n.actions?.any { !it.remoteInputs.isNullOrEmpty() } == true) return null
        fun value(key:String) = extras.getCharSequence(key)?.toString()
        val title = value(android.app.Notification.EXTRA_TITLE)
        val body = value(android.app.Notification.EXTRA_TEXT)
        val big = value(android.app.Notification.EXTRA_BIG_TEXT)
        val summary = value(android.app.Notification.EXTRA_SUMMARY_TEXT)
        val parts = listOfNotNull(title,body,big,summary)
        if (parts.sumOf { it.length.toLong() } > 65536 || parts.any(::forbidden) || parts.none(paymentNotice::containsMatchIn)) return null
        if (BankNoticeParser.isSms(pkg) && !bankSender.matches(title.orEmpty())) return null
        if (parts.none(result::containsMatchIn) && !(parts.any(financial::containsMatchIn) &&
                parts.any(positive::containsMatchIn))) return null
        if (pkg in MerchantReceipts.apps && parts.none(financial::containsMatchIn)) return null
        if (pkg == PaymentSource.WECHAT.packageName &&
            title !in setOf("微信支付","微信支付凭证","微信支付助手","微信支付通知","微信收款助手","交易提醒","支付成功","付款成功","微信支付服务")) return null
        if (pkg == PaymentSource.ALIPAY.packageName && title?.let {
            Regex("支付宝|付款|支出|交易提醒|账单提醒|支付成功|退款|扣款|支付通知").containsMatchIn(it) } != true) return null
        return OriginalEvent(posted=posted,created=n.`when`,category=n.category,flags=n.flags,title=clean(title),
            body=clean(body),bigText=clean(big),summary=clean(summary),channel=clean(n.channelId))
    }

    data class Frame(val nodes: List<SafeNode>, val reason: String, val limited: Boolean = false)
    /** Independent traversal for incomplete, WebView and unsupported results. No parser or ledger calls. */
    fun collect(root: AccessibilityNodeInfo, pkg: String): Frame {
        val tree = PaymentPrivacy.Tree()
        var count = 0
        var chars = 0L
        var previous = ""
        var previousParent = -1
        var payment = false
        var supporting = false
        val checkoutLabels = mutableSetOf<String>()
        var hardResult = false
        var protectNext = false
        var limited = false
        var blocks = 0
        var stop = false
        fun visit(n: AccessibilityNodeInfo, parent: Int, position: Int, depth: Int, click: Boolean) {
            if (stop || limited) return
            if (count >= 512 || depth > 64) { limited = true; return }
            if (n.packageName?.toString() != pkg) { stop = true; return }
            val index = ++count
            val shown = n.isVisibleToUser
            val id = n.viewIdResourceName
            val cls = n.className?.toString()
            if (n.isPassword || n.isEditable || conversation.containsMatchIn(id.orEmpty()) || conversation.containsMatchIn(cls.orEmpty())) {
                stop = true; return
            }
            val protected = (Build.VERSION.SDK_INT >= 34 && n.isAccessibilityDataSensitive) ||
                forbidden(id) || forbidden(cls) || n.isEditable || privateLabel.containsMatchIn(id.orEmpty())
            val hidden = !shown || protected
            val text = if (hidden) null else n.text?.toString()
            val desc = if (hidden) null else n.contentDescription?.toString()
            val hint = if (hidden) null else n.hintText?.toString()
            val state = if (hidden || Build.VERSION.SDK_INT < 30) null else n.stateDescription?.toString()
            val fields = listOfNotNull(text,desc,hint,state)
            if (fields.any { conversation.containsMatchIn(it) || auth.containsMatchIn(it) }) { stop = true; return }
            val label = (if (previousParent == parent) previous else "") + " " + id.orEmpty()
            val mask = protected || protectNext || fields.any(::forbidden)
            if (fields.isNotEmpty()) protectNext = fields.any { privateLabel.containsMatchIn(it) &&
                it.trim().trimEnd('：',':').length <= 8 }
            if (!mask) for (word in listOfNotNull(text,desc)) {
                val token = word.trim()
                if (result.matches(token) || order.matches(token) || token in PaymentPrivacy.outcomes) payment = true
                if (order.matches(token)) checkoutLabels.add(token)
                if (financial.containsMatchIn(token) || identifier.containsMatchIn(token)) supporting = true
                if (token.length <= 64 && (result.containsMatchIn(token) || order.containsMatchIn(token)) &&
                    token !in setOf("退款","已取消","交易关闭")) hardResult = true
            }
            val primary = if (mask) null else clean(text,label)
            val description = if (mask) null else clean(desc,label)
            val blocked = mask || primary != text || description != desc
            if (blocked) blocks++
            chars += (primary?.length ?: 0) + (description?.length ?: 0) + (hint?.length ?: 0) + (state?.length ?: 0)
            if (chars > 131072) { limited = true; return }
            val original = OriginalNode(primary, description, id.takeUnless { protected }, cls, pkg, Rect().also(n::getBoundsInScreen).flattenToString(),
                n.childCount,position,shown,n.isEnabled,n.isClickable,n.isFocusable,n.isFocused,n.isCheckable,n.isChecked,
                n.isSelected,n.isScrollable,if (blocked) null else clean(hint),if (blocked) null else clean(state),blocked)
            val tokens = PaymentNodeAdapter.nodeLines(primary?.trim(), description?.trim(), previous = previous)
            tree.add(index,parent,cls,tokens,n.isEnabled && (click || n.isClickable),original)
            if (tokens.isNotEmpty()) { previous = tokens.last(); previousParent = parent }
            if (protected) return
            for (i in 0 until n.childCount.coerceAtMost(512)) {
                if (stop || limited) break
                val child = n.getChild(i)
                if (child == null) { blocks++; continue }
                try { visit(child,index,i,depth+1,n.isClickable) } finally { child.releaseNode() }
            }
            if (n.childCount > 512) limited = true
        }
        return try {
            visit(root,0,0,0,false)
            if (stop) Frame(emptyList(),"敏感、聊天或混合来源，已排除")
            else if (!(payment || hardResult) || (!supporting && checkoutLabels.size < 2)) Frame(emptyList(),"缺少支付结构，仅保留事件")
            else Frame(tree.finish(),"节点 $count，过滤或缺失 $blocks" + if (limited) "，达到快照容量" else "",limited)
        } catch (_: RuntimeException) { Frame(emptyList(),"窗口变化，快照不可读") }
    }
}
