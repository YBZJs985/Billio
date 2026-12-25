package com.foldledger.app.core.ai

import com.foldledger.app.core.ai.Slot.*

/** UTF-16 offsets in NaturalText.text. End is exclusive, as in substring(start,end). */
internal data class Span(val start:Int, val end:Int, val text:String, val slot:Slot? = null)
internal data class Tagged(val input:NaturalText,val spans:List<Span>,val chat:String?) {
    val tags = spans.filter { it.slot!=null }
    val residual = spans.filter { it.slot==null }
    val uncovered = residual.sumOf { it.end-it.start }
    val times = tags.filter { it.slot==TIME_FINE || it.slot==TIME_COARSE }
    val effectiveTime = times.firstOrNull { it.slot==TIME_FINE } ?: times.firstOrNull()
    val entities = tags.filter { it.slot in setOf(MERCHANT,CATEGORY,COUNTERPARTY,ITEM,SUBSCRIPTION) }
    fun has(slot:Slot) = tags.any { it.slot==slot }
    fun queryText():String {
        val fine = effectiveTime?.takeIf { it.slot==TIME_FINE } ?: return input.text
        return spans.joinToString("") {
            if (it.slot==TIME_COARSE && it!=fine) "" else it.text
        }
    }
}

internal object OrthogonalTagger {
    private val amount = Regex(Amounts.suffix.pattern.dropLast(1))
    private val fine = Regex("天|日|号|昨|今日|今儿|刚|过去|最近|近[0-9一二两三四五六七八九十]")
    private val punctuation = Regex("""[\s，,。!！?？、;；:：]+""")
    private val terms = buildMap {
        putAll(LedgerVocabulary.terms)
        fun add(slot:Slot, terms:String) = terms.split(" ").forEach { put(it,slot) }
        add(NOISE,"我 我的 请问 请问一下 麻烦 麻烦你 帮忙 帮我 给我 替我 告诉我 你 能不能 一下 咱们 咱 啊喂 呀 呢 啊 吗 吧 啦 哦 嘛 哈 的 了 过 在 那 是 有 还 现在 还有 个 上 里 钱 一笔 这个 一顿 你好 刚刚 早上 中午 晚上 下午 上午 夜里 自动 朋友")
        add(ACTION,"吃 吃了 吃过 喝 喝了 点 去 去了 去过 坐 坐过 打了 加了 打车 停车 加油 保养 交 充 看了 买 买了 买过 收到 收了 发了 付 收入 转了 还给 还了 还了我 还我 借 借给 借了 向 从 垫 垫付 帮 欠 未结 未结款 应收 结了 结款 退 退了 退款 aa 撤销 删除 删掉 改成 改为 改到 其实是 不是 上一笔 刚才那笔 卖了 出掉了 旧 把 请客 记 记一下 记账 记一笔 续费 订阅 会员 年卡 月卡 一个月 扣费 到期")
        add(QUERY_STAT,"啥 什么 哪笔 哪一笔 哪些 谁欠我 欠谁 谁 几笔 最近一次 查 查查 查一下 找一下 看看 统计 查看 总结 续费提醒 平均 多少 哪天 干嘛 花哪儿了 有没有")
        add(CATEGORY,"餐饮 正餐 饭 工资 收入 甲方 奖金 交通 饮品 购物 娱乐 医疗 红包 手续费 补贴 稿费")
        add(ITEM,"耳机 显卡 车 车子 车费 充电宝 油 手机 电脑 衣服")
    }
    private val maxSize = terms.keys.maxOf { it.length }
    private val common = listOf(QUERY_STAT to SpokenQueries.statToken, ACTION to SpokenQueries.actionToken,
        NOISE to SpokenQueries.noiseToken, NOISE to punctuation)
    private val genericItems = Regex(categories.joinToString("|") { "(?:"+it.first.pattern+")" })
    private val namedPlan = Regex("""[A-Za-z][A-Za-z+ ]{1,37}(?=会员|月卡|年卡|年费|包月)""")

    fun tag(input:NaturalText, lexicon:Lexicon=Lexicon.empty): Tagged {
        val text = input.text
        val chat = SmallTalk.reply(text)
        if (chat!=null) return Tagged(input,listOf(Span(0,text.length,text,CHITCHAT)),chat)
        val spans = mutableListOf<Span>()
        val asking = input.isQuestion || input.requested || SpokenQueries.looksLikeQuery(text) || input.followUp
        var i = 0
        var gap = 0
        while (i<text.length) {
            var size=0
            var slot:Slot?=null
            fun accept(value:String?, type:Slot) {
                if (value!=null && value.length>size) { size=value.length; slot=type }
            }
            val numeric = QueryDates.numericDay.matchAt(text,i)?.value
            if (numeric!=null && (asking || i==0 || !numeric.contains('.') || numeric.last() in "日号"))
                accept(numeric,TIME_FINE)
            QueryDates.token.matchAt(text,i)?.value?.let { accept(it,if(fine.containsMatchIn(it)) TIME_FINE else TIME_COARSE) }
            for ((type,regex) in common) accept(regex.matchAt(text,i)?.value,type)
            for (end in minOf(text.length,i+maxSize) downTo i+size+1) {
                val value=text.substring(i,end)
                val type=terms[value.lowercase()] ?: continue
                accept(value,type)
                break
            }
            lexicon.longestAt(text,i)?.let { (value,type) ->
                if (value.length==size && slot in setOf(CATEGORY,ITEM,MERCHANT)) slot=type
                accept(value,type)
            }
            accept(namedPlan.matchAt(text,i)?.value,SUBSCRIPTION)
            accept(genericItems.matchAt(text,i)?.value,ITEM)
            if (!asking) accept(paymentAccountTokenRegex.matchAt(text,i)?.value,NOISE)
            accept(amount.matchAt(text,i)?.value,AMOUNT)
            if (size==0) { i++; continue }
            if (gap<i) spans+=Span(gap,i,text.substring(gap,i))
            spans+=Span(i,i+size,text.substring(i,i+size),slot)
            i+=size
            gap=i
        }
        if (gap<i) spans+=Span(gap,i,text.substring(gap,i))
        return Tagged(input,spans,chat)
    }
}
