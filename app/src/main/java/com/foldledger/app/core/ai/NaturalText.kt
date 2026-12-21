package com.foldledger.app.core.ai

import java.time.LocalDate

/** Keep the original text and interrogative signal even after removing punctuation.
 * Keep pronouns and separators in the posting grammar: 我还了 and 还了我 differ. */
internal class NaturalText(val rawText: String) {
    val text = rawText.map {
        when (it) {
            in '！'..'～' -> it - 0xfee0
            '　' -> ' '
            else -> it
        }
    }.joinToString("").trim().replace(Regex("[\\t ]+")," ").trimEnd('。','!',' ',',')
    val compact = text.replace(Regex("[\\s,。!?:、]+"),"")
    val isQuestion = questions.containsMatchIn(text)
    val core = compact.replace(ending,"")
    val requested = requests.containsMatchIn(core.replaceFirst(courtesy,""))
    val subject = core.replaceFirst(courtesy,"").replaceFirst(requests,"").removePrefix("我")
    val followUp = compact.endsWith("呢") || core.startsWith("那")
    val shortReaction = compact.length<=4 && !Regex("吃啥|吃什么|你是谁|干嘛|推荐").containsMatchIn(compact)
    val canAskAmount get() = !isQuestion && !requested && !followUp && subject.length>=2 &&
        !uncertain.containsMatchIn(subject) && !subject.any(Char::isDigit) && subject.length<=22
    val wantsPosting get() = canAskAmount && (posting.containsMatchIn(subject) || LedgerVocabulary.known(subject))
    companion object {
        private val questions = Regex("啥|什么|哪|几|多少|谁|咋|怎么|多久|有没有|是不是|是否|吗|[?？]|干嘛|为何|能否|可不可以|能不能|了么")
        private val ending = Regex("(?:啊喂|呀|啊|呢|吧|啦|嘛|哦|呗|哈)+$")
        private val courtesy = Regex("^(?:咱们|咱|我|麻烦你?|请问一下|请问|请你?|帮我|给我|替我|告诉我|想知道)+")
        private val requests = Regex("^(?:查一下|查下|查查|找一下|找下|找找|看一下|看下|看看|问一下|问下|算一下|统计一下|总结下|总结一下|查询|查|列出|统计)+")
        private val posting = Regex("买了|花了|付了|充值|转账|借给|借了|还了|未结|结了|AA|退了|退款|报销|工资|收入|卖掉|出掉|吃了|喝了|打了个?车|垫了|垫付|记一笔",RegexOption.IGNORE_CASE)
        private val uncertain = Regex("可能|不确定|好像|如果|没有|没买|没吃|没付|不要|打算|明天|想买|查|看看|统计|总结|推荐")
    }
}

internal fun followUp(input: NaturalText, today: LocalDate, previous: Lookup?): Lookup? {
    val q = previous ?: return null
    val word = input.subject.removePrefix("那")
    val (left,period) = QueryDates.extract(if(word=="全部") "全部记录" else word,today) ?: return null
    if (left.isEmpty() && period.label.isNotEmpty() && (period.start<=today || q.kind==QueryKind.SUBS)) {
        if (q.kind in setOf(QueryKind.LENT, QueryKind.BORROWED, QueryKind.CLIENTS)) return null
        return q.copy(start=period.start,end=if(q.kind==QueryKind.SUBS) period.end else minOf(today.plusDays(1),period.end),scope=period.label)
    }
    if (q.mode==StatMode.COUNTERPARTY_OR_SUB) return null
    val mode = when(word) {
        "一共多少钱","多少钱","一共多少","总计" -> StatMode.SUM
        "平均多少","平均多少钱","均价" -> StatMode.AVG
        "最贵的是哪笔","哪笔最贵","最贵的" -> StatMode.MAX
        "最近一次","上次" -> StatMode.LAST
        "有哪些明细","明细","查看明细" -> StatMode.LIST
        else -> null
    }
    if (mode!=null) return q.copy(mode=mode,kind=when {
        q.kind==QueryKind.INCOME -> QueryKind.INCOME
        mode==StatMode.MAX -> QueryKind.MAX
        mode==StatMode.LAST -> QueryKind.FIND
        else -> QueryKind.SPEND
    })
    if (input.followUp && !input.isQuestion && !input.requested && period.label.isEmpty() &&
        Regex("[\\p{IsHan}A-Za-z]{2,18}").matches(word) &&
        !Regex("撤销|记账|改成|买了|花了|删除|不确定|刚才|欠|借|还|上次|账单|查询|怎么|如果|不了").containsMatchIn(word)) {
        return q.copy(term=LedgerVocabulary.canonical(word))
    }
    return null
}
