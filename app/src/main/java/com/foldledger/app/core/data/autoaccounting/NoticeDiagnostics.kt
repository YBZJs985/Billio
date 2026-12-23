package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.os.Build
import java.text.Normalizer

/** Local, opt-in excerpts. Never process conversational, authentication or unrelated SMS content. */
internal object NoticeDiagnostics {
    private val sensitive = Regex("验证码|动态码|校验码|安全码|口令|密码|验证身份|登录|认证码|取件码|短信码|https?://|OTP", RegexOption.IGNORE_CASE)
    private val debit = Regex("消费|付款|扣款|已支付|支付成功|支出|代付|亲情卡|亲密付")
    private val digits = Regex("""尾号\s*\d{4}(?![\d.]|,\d|元|人民币)|\d{1,2}月\d{1,2}日|\d{1,2}:\d{2}(?::\d{2})?|\[\d+条\]|\d+(?:[,.]\d+)*""")
    private val legacy = Regex("""金额=[^;\]\n]*""")

    fun mask(value: String): String {
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFKC)
            .replace(Regex("""[\p{Cc}\p{Cf}]"""), " ")
        return digits.replace(normalized) { if (it.value.any { c -> c in "尾月:条" }) it.value else "***" }
    }

    fun maskFacts(value: String): String {
        if ("facts[" !in value) return value
        val fields = value.substringAfter("facts[").substringBefore(']')
        val safe = fields.split(';').joinToString(";") {
            if (it.startsWith("rule=")) it else mask(legacy.replace(it, "金额=***"))
        }
        val suffix = value.substringAfter("facts[").substringAfter(']', "")
        return value.substringBefore("facts[") + "facts[$safe]" + mask(suffix)
    }

    fun excerpt(n: Notification, pkg: String, matched: Boolean): String? {
        if (!matched) return null
        if (Build.VERSION.SDK_INT >= 29 && n.shortcutId != null || n.extras?.containsKey(Notification.EXTRA_TEXT_LINES) == true ||
            n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_ONGOING_EVENT) != 0) return null
        val body = PaymentNoticeParser.visibleBody(n) ?: return null
        val head = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return null
        if (head.length !in 1..36) return null
        val text = "$head · $body"
        if (!debit.containsMatchIn(text) || sensitive.containsMatchIn(text.filterNot(Char::isWhitespace))) return null
        when {
            BankNoticeParser.isSms(pkg) -> if (!head.matches(Regex("""(?:\+?86)?955\d\d|招商银行信用卡|招行信用卡|招商银行"""))) return null
            BankNoticeParser.isBankNoticePackage(pkg) -> Unit
            pkg == PaymentSource.ALIPAY.packageName -> if (!AlipayFamily.trusted(head)) return null
            else -> return null
        }
        return mask(text).take(240)
    }
}
