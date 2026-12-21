package com.foldledger.app.core.ai

import com.foldledger.app.core.model.MoneyFormatter
import kotlin.random.Random

internal object SmallTalk {
    private val replies = listOf(
        "纳尼|啊|啊这|啥玩意|不会吧|真的假的|离谱|卧槽|我去|什么鬼|好家伙|绝了" to
            listOf("咋啦，哪笔账看着吓一跳？","怎么了，刚才哪笔没认对吗？","我在，要一起核对一下吗？","哪一笔让你意外了？"),
        "好贵|太贵了|破产了?|花超了|剁手了?|心疼|笑死了?|无语|崩溃|太难了" to
            listOf("先缓缓，想看哪笔我帮你找。","要看看最近哪笔花得最多吗？","听着有点心疼。"),
        "好饿|饿了|我饿了" to listOf("先吃点东西吧。","热腾腾的面怎么样？","先填饱肚子，账等会儿记。"),
        "好的|好吧|行|OK|嗯|哦|哈哈哈?|拜拜" to listOf("好，回头见。","好呀。","收到，随时找我。"),
        "喂|oi|诶|欸|哈喽|哈啰|你好|嗨|在吗|在不在|hello|hi" to listOf("在呢。","嗨，我在。","嗯，听着呢。"),
        "谢谢你?|好用|真棒|太棒了|牛|666|厉害|辛苦了" to listOf("不客气。","帮上忙就好。","这句收到啦。","一起算清楚了。"),
        "好穷|吃土了?|花太多了?|没钱了|我好穷" to listOf("要一起看看最近的大头吗？","有点心疼钱包了。","想翻哪一笔？我陪你找找。","先喘口气，账随时能看。"),
        "你是谁|你叫什么|你会干嘛|你能做什么" to listOf("我是 Billio，能记也能查。","Billio，在这里帮你翻账。","我是 Billio，你的记账搭子。"),
        "早安|早上好|早" to listOf("早，今天开张了吗？","早呀，早餐吃了什么？","早上好，慢慢来。"),
        "晚安|睡了|我要睡了" to listOf("晚安，明天见。","好梦，账本先合上啦。","晚安，剩下的明天聊。"),
        "今天吃什么|晚上吃啥|推荐个吃的|今天吃啥|中午吃什么|晚饭吃什么" to listOf("来碗热汤面？","番茄炒蛋盖饭怎么样？","要不试试附近那家饺子馆？","今天投小馄饨一票。")
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }
    fun reply(text: String): String? {
        val plain = text.replace(Regex("[，,。！？!?、.\\s]"),"")
        return replies.firstOrNull { it.first.matches(plain) || it.first.matches(plain.trimEnd('呀','啊','呢','哦','啦')) }?.second?.random()
    }
}

internal data class Signals(val zero: Boolean, val frequent: Pair<String,Int>?, val debt: Pair<String,Long>?,
    val clients: Boolean, val upcoming: Int, val large: Long?)
internal data class Welcome(val greeting: String, val prompts: List<String>)

internal class WelcomeDeck(private val random: Random = Random.Default) {
    private val slots = listOf(
        listOf("还没睡，又刷到什么好东西了？","这么晚还在花钱？","夜深了，还有一笔？","是夜宵，还是刚想起的账？"),
        listOf("早呀，今天第一笔是什么？","清晨好，早餐想记一下吗？","早，刚出门吗？","新的一天，从哪笔开始？"),
        listOf("上午好，刚忙完吗？","早上的账还记得吗？","今天的咖啡到手了？","上午这几笔，想看看吗？"),
        listOf("午饭吃了啥？","午休啦，顺便记一笔？","今天午餐去哪儿了？","中午好，有笔账想找？"),
        listOf("下午好，今天喝点什么？","是下午茶的账吗？","歇会儿，翻翻今天的账？","下午这笔交给我？"),
        listOf("今晚吃了什么？","晚饭后记两笔？","晚上好，今天过得怎样？","下班路上买了啥？"),
        listOf("今天还有哪笔没记？","夜宵安排上了？","晚上好，翻翻今天的账？","睡前想查点什么？")
    )
    private val general = listOf("今天买了啥？","记一笔，还是翻翻旧账？","刚刚又花钱了？","说吧，哪笔账交给我？","有笔账想找？直接问我。","今天的流水，想从哪儿看起？")
    private val recent = ArrayDeque<String>()

    @Synchronized fun draw(hour: Int, s: Signals): Welcome {
        val choices = mutableListOf<String>()
        val prompts = linkedSetOf<String>()
        fun offer(weight: Int, vararg lines: String) { repeat(weight) { choices.addAll(lines) } }
        offer(2,*slots[listOf(5,9,11,14,18,21,24).indexOfFirst { hour < it }].toTypedArray())
        offer(1,*general.toTypedArray())
        if (s.zero) offer(3,"今天目前零消费。","今天还没破费。","今天的支出栏还是空的。")
        s.frequent?.let { (shop,n) ->
            offer(3,"今天又去${shop}报到了吗？","近 30 天在${shop}记了 ${n} 笔。","又是${shop}吗？")
            prompts += "今年${shop}统计"
        }
        s.debt?.let { (person,amount) ->
            offer(3,"${person}还欠你 ${MoneyFormatter.formatDisplay(amount)}，要看看吗？","想看看和${person}的往来吗？")
            prompts += "还有谁欠我钱"
        }
        if (s.clients) prompts += "还有谁没结款"
        if (s.upcoming > 0) {
            offer(4,"下周有 ${s.upcoming} 笔订阅要扣费，要提前瞄一眼吗？","下周的 ${s.upcoming} 笔自动续费，想看看吗？")
            prompts += "下周有哪些订阅要扣费"
        }
        s.large?.let {
            offer(2,"最近有笔 ${MoneyFormatter.formatDisplay(it)} 的支出，想翻出来吗？","要看看最近最大的一笔吗？")
            prompts += "查查最近大额消费"
        }
        val line = choices.filterNot { it in recent }.random(random)
        recent.addLast(line)
        if (recent.size > 6) recent.removeFirst()
        val picks = prompts.shuffled(random) + listOf("今天花了多少","本周花了多少","本月花了多少","上个月单笔花得最多的是啥").shuffled(random)
        return Welcome(line,picks.take(2))
    }
}
