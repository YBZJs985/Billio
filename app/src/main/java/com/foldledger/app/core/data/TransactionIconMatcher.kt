package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.MerchantIconRule
import kotlinx.serialization.Serializable
import java.text.Normalizer

@Serializable
data class DisplayIcon(val type: String, val value: String) {
    fun valid() = when (type) {
        "BRAND" -> value in BrandIconRegistry.byKey
        "LOCAL_IMAGE" -> filePattern.matches(value)
        else -> false
    }

    companion object {
        val filePattern = Regex("icon_[a-f0-9]{32}\\.webp")
        fun from(type: String?, value: String?) =
            if (type == null || value == null) null else DisplayIcon(type, value).takeIf { it.valid() }
    }
}

/** A non-null choice is explicit, including choosing to show the category. */
@Serializable
data class IconChoice(val icon: DisplayIcon?, val rememberKeyword: String? = null)

object TransactionIconMatcher {
    private val channel = Regex("""(?:微信支付|支付宝|财付通|云闪付|银行卡|(?:.{1,12}银行|工行|建行|招行|农行|中行|银行卡)(?:信用卡|储蓄卡|借记卡)?(?:尾号|\*+|[（(])?\d{0,4}[）)]?)""")
    fun isChannel(text: String?) = !text.isNullOrBlank() && channel.matches(text.filterNot(Char::isWhitespace))
    fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        .filter { it.isLetterOrDigit() }
    fun keywords(merchant: String?, remark: String) = listOfNotNull(merchant, remark)
        .map(String::trim).filter { !isChannel(it) && it != "自动记账" && normalize(it).isNotBlank() }
        .distinctBy(::normalize)

    fun match(merchant: String?, remark: String, rules: List<MerchantIconRule>, manual: IconChoice? = null): DisplayIcon? {
        if (manual != null) return manual.icon
        val fields = keywords(merchant, remark).map(::normalize)
        if (fields.isEmpty()) return null
        val user = rules.asSequence().filter { rule ->
            rule.keyword.isNotEmpty() && fields.any { rule.keyword in it }
        }.maxWithOrNull(compareBy<MerchantIconRule> { it.keyword in fields }
            .thenBy { it.keyword.length }.thenBy { it.updatedAt }.thenBy { it.id })
        if (user != null) return DisplayIcon.from(user.iconType, user.iconValue)
        return BrandIconRegistry.aliases.firstOrNull { (alias, _) -> fields.any { alias in it } }
            ?.second?.icon
    }

    // Caller holds the same Room transaction as the bill write.
    internal suspend fun resolve(db: FoldLedgerDatabase, merchant: String?, note: String, choice: IconChoice?, now: Long): DisplayIcon? {
        if (choice == null) return match(merchant, note, db.icons().all())
        val icon = choice.icon ?: return null
        require(icon.valid())
        val keyword = choice.rememberKeyword?.trim()
        if (keyword != null && keyword in keywords(merchant, note)) {
            db.icons().remember(MerchantIconRule(keyword = normalize(keyword), iconType = icon.type,
                iconValue = icon.value, updatedAt = now))
        }
        return icon
    }

    suspend fun change(db: FoldLedgerDatabase, id: Long, choice: IconChoice) = db.withTransaction {
        val row = requireNotNull(db.transactionDao().getById(id))
        val icon = resolve(db, row.merchant, row.note, choice, System.currentTimeMillis())
        check(db.icons().set(id, icon?.type, icon?.value, true) == 1)
    }

    suspend fun matchHistory(db: FoldLedgerDatabase): Int = db.withTransaction {
        val dao = db.icons()
        val rules = dao.all()
        var count = 0
        var cursor = Long.MIN_VALUE
        while (true) {
            val page = dao.candidates(cursor)
            if (page.isEmpty()) break
            for (bill in page) {
                val icon = match(bill.merchant, bill.note, rules) ?: continue
                count += dao.set(bill.id, icon.type, icon.value, false)
            }
            cursor = page.last().id
        }
        count
    }
}
