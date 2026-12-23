package com.foldledger.app.core.data.assets

import com.foldledger.app.core.database.entity.AccountGroup
import com.foldledger.app.core.model.MoneyFormatter
import java.time.Instant
import java.time.ZoneId

private val generic = Regex("小荷包|攒钱转入|专款荷包")
private val unsafe = Regex("未扣款|未转入|未存入|不成功|取出|失败|待处理|撤销|退回|退款|转出荷包|从.{0,10}荷包|荷包转出|提现|验证码|密码|优惠|未成功|提醒您|如已|美元|港元|积分|即将|预计|将于|计划|邀请|待付款|待转入|待扣|未支付|未完成|待支付|已取消|处理中|将扣款|预约|申请中|转出到|收入|收款成功|转入失败")
private val value = Regex("""(?:[¥￥]|人民币)\s*(\d+(?:\.\d{1,2})?)(?![\d.,])|(?<![\d.,])(\d+(?:\.\d{1,2})?)\s*元""")

// A matched but ambiguous receipt is consumed as well. It must never reach the expense queue.
internal suspend fun AssetAccountRepository.pocketReceipt(text: String, at: Long, verifiedAmount: Long? = null): Boolean = atomic {
    if (text.isBlank()) return@atomic false
    val marker = generic.containsMatchIn(text)
    val movement = Regex("转入|划转|存入|转账成功|转账给|转至").containsMatchIn(text)
    if (verifiedAmount != null && !movement && !marker) return@atomic false
    val all = activeForMatching()
    val pockets = all.filter { it.pocket != null }
    val named = pockets.filter { a ->
        (a.name in text && (movement || marker)) || a.autoMatchKeywords.orEmpty().split(',', '，').any {
            it.trim().length >= 2 && it.trim() in text && !generic.matches(it.trim())
        }
    }
    if (named.isEmpty() && !marker) return@atomic false
    if (unsafe.containsMatchIn(text.replace("攒钱计划转入成功", "转入成功").replace("自动攒钱计划已存入", "已存入"))) return@atomic true
    if (marker && !movement && !Regex("自动扣款成功|已扣款|扣款成功").containsMatchIn(text)) return@atomic true
    if (!movement && !Regex("扣款|支出|消费|支付成功|付款成功|已支付").containsMatchIn(text))
        return@atomic marker
    val body = text.substringBefore("余额").substringBefore("可用额度")
    val amount = verifiedAmount ?: value.findAll(body).singleOrNull()?.groupValues?.let {
        MoneyFormatter.parseYuanToMinorOrNull(it[1].ifBlank { it[2] })
    }
    if (amount == null || amount <= 0) return@atomic marker || movement
    if (!marker && !movement && named.none { it.pocket?.autoDepositAmountMinor == amount }) return@atomic false
    val tail = Regex("""(?:尾号|尾数|[*＊])\s*(\d{4})""").find(text)?.groupValues?.get(1)
    val target = named.ifEmpty { pockets }.singleOrNull { a ->
        val r = requireNotNull(a.pocket)
        val bank = all.singleOrNull { it.id == r.autoDepositSourceAccountId && it.accountGroup == AccountGroup.FUND }
        r.matchReceipts && r.autoDepositAmountMinor == amount && (r.standalone || bank != null && bank.includeInNetWorth &&
            (tail == null || bank.lastFour.isBlank() || bank.lastFour == tail))
    } ?: return@atomic true
    val rule = requireNotNull(target.pocket)
    if (rule.standalone && !Regex("成功|已转入|已存入|已扣款|已划转|已支付|已支出|已完成").containsMatchIn(text)) return@atomic true
    this.pockets.move(target.id, amount, rule.depositNote.ifBlank { "小荷包转入回执" }, at,
        Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate(), automatic = true)
    true
}
