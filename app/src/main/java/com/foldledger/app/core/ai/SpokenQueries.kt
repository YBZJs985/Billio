package com.foldledger.app.core.ai

import java.time.LocalDate

/** Read-only grammar. Unsupported comparisons and multiple conditions never become writes. */
internal object SpokenQueries {
    private val polite = Regex("^(?:咱们|咱|你好|哈喽|请问一下|请问|麻烦你?|请你?|可以|能不能|能否|可不可以|帮忙|帮我|给我|替我|我想知道|我想了解|我想问下|我想问问|我想问一下|告诉我|让我)+")
    private val request = Regex("^(?:总结一下|总结下|找下|问一下|问下|想知道|看一下|看看|看下|查一下|查一查|查查|查下|查询|统计一下|统计下|统计|算一算|算一下|算算|算下|数一数|数数|查|翻翻|找一下|找找|列出|列一下)+")
    private val punctuation = Regex("[，,。！!？?：:、\\s]")
    private val suffix = Regex("(?:啊喂|哈|呢|啊|呀|吧|嘛|吗|啦|哦|呗|来着|好不好|可以吗|行吗)+$")
    private val compound = Regex("不确定|是否退|附近|冬天|如果|假如|要是|比如|举例|除了|除去|排除|不含|不算|扣除|只看|对比|相比|分别|各自|还是|或者|以及|而且|同时|相比|比上|和|与|预算|明细之外|没花|不想|应该|可能|大约|大概|预计|打算|准备|每个月|每周|每天|日均|同比|环比|超过|不少于|低于|高于|以上|以下|账本|账户|银行卡|记一笔|撤销|删掉|删除|改成|修改|退款|退了|报销|AA|分摊|[;；]",RegexOption.IGNORE_CASE)
    private val count = Regex("(?:多少|几)(?:笔账|笔钱|个(?=红包)|笔|次|顿|单|回|趟|杯|餐|场|件|天)|次数|笔数|频率")
    private val moneyAsk = Regex("多少钱|多少块钱?|多少元|多少|几块钱?|几多钱?|几钱|多钱|花费如何|总金额|总额|合计金额|总价")
    private val spend = Regex("花费了?|花掉了?|花出去(?:了)?|花过|花了?|用掉了?|用了|付出了?|支付了?|实付了?|付了|消费了?|支出了?|开销|开支|费用|净支出|消费额|耗费了?")
    private val income = Regex("挣了?|赚了?|赚到|赚到手|收入了?|进账了?|入账了?|到账了?|收到了?|到手了?")
    private val total = Regex("一共|总共|合起来|加起来|总计|合计|累计|到底|前后|总共计|总的|加一块|总花费|总支出")
    private val detail = Regex("按日趋势|每日趋势|账单|记录|明细|清单|统计|消费情况")
    private val extreme = Regex("最便宜|单笔花得最多|单笔花的最多|花得最多|花的最多|花钱最多|花最多|最贵|最大一笔|最大支出|最大的一笔|最大单笔|金额最大|最高的一笔|大额消费|最多|最大|最高")
    private val recent = Regex("第一次|首次|上一次|最近一次|最后一次|上回|上次|上笔|最近一笔|最后一笔")
    private val whenAsk = Regex("什么时候|啥时候|哪天|哪一天|几号|何时|哪个月|几月几号|时间是|日期是")
    private val priceAsk = Regex("买(?:的|了)多少钱?|多少钱买的?|买入价|购入价|入手价|买时多少钱|当时多少钱")
    private val verb = Regex("^(?:有没有|有|一共|我|在|去过|去了|去|吃过|吃了|吃|喝过|喝了|喝|点过|点了|点|订过|订了|订|叫了|叫过|坐了|坐过|乘坐了?|搭了|乘了|骑了|骑过|买过|买了|购买了?|买|用了|给|交了|交过|缴了|充了|看了|看过|做了|打卡了?|光顾了?|去了几趟|逛了|下了单|下单了|去了趟|过|到|关于|是|的|把|为|给|在)+")
    private val tail = Regex("(?:的|了|是|吗|有|过|我|去|光顾|打卡|吃|喝|点|买|坐|下单|合共|来着|上面|方面|这一块|上|里|用于|在|金额|哪一笔|一笔|哪笔|什么|啥|哪一单|哪单|哪次|哪个|多少次)++$")
    private val forbiddenTerm = Regex("的|我|几|多少|昨天|今天|去年|下次|上周|下周|星期|礼拜|月初|月底|时间|小时|早上|中午|晚上|下午|上午|夜里|上旬|下旬|刚才|之前|最近|期间|以来|明年|未来|今年|每|哪|什么|怎么|为何|这样|这个|那个|能否|是否|不会|不要|没|不|欠|借|还款|甲方|应收|结款|转账|余额|存款|贷款|利率|便宜|大于|小于|剩余|剩下|分期|订阅|续费|几次|平均|最多|最少|总共|大额|所有人|别人|朋友|他|她|数量|单价|高达|多了|少了")
    private val incomeTerm = Regex("工资|薪水|薪资|月薪|奖金|补贴|分红|利息|稿费|兼职|提成|薪酬|年终奖")
    private val termShape = Regex("[\\p{IsHan}A-Za-z·+]{1,26}")
    private val hint = Regex("几[次笔顿杯回趟单餐场件]|多少|几块钱|多钱|多贵|几号|什么时候|啥时候|哪天|何时|哪[个笔些一]|有没有|有没|是不是|多少钱|几月|多久|查[查看下询]|帮我查|查一下|统计|算算|列出|明细|几天|最贵|最大|总额|上次|上回|笔数|次数|花过|买过|去过|吃过|喝过|花了么|\\?|？")
    // Reuse slot vocabularies instead of duplicating sentence variants in the router.
    internal val statToken by lazy { Regex(listOf(count,moneyAsk,detail,extreme,recent,whenAsk,priceAsk,average,listing)
        .joinToString("|") { "(?:"+it.pattern+")" }+"|"+request.pattern.removePrefix("^")) }
    internal val actionToken = Regex(spend.pattern+"|"+income.pattern)
    internal val noiseToken = Regex(total.pattern+"|"+polite.pattern.removePrefix("^"))
    fun looksLikeQuery(text: String) = hint.containsMatchIn(text) || request.containsMatchIn(text.replace(punctuation,"").replaceFirst(polite,""))

    private fun balances(s: String): Pair<QueryKind,String>? {
        val clean = s.removePrefix("现在").removePrefix("目前").removePrefix("还有")
        val clients = Regex("(?:甲方|客户|项目款|应收款?)(?:还有|有|还|的)?(?:欠我|剩)?(?:多少|几笔)?(?:钱|未结款?|没结款?|待收款?|应收款?|尾款|项目款)?(?:没结清|没结款?|未结款?|没付|有多少|还没结|多少钱?)?")
        if ((clients.matches(clean) && clean !in setOf("客户","甲方")) ||
            clean in setOf("谁没结款","多少未结款","哪些甲方没结款","哪些甲方还没结款","哪些项目没结款"))
            return QueryKind.CLIENTS to ""
        val namedClient = Regex("(?:甲方|客户)(.{1,18}?)(?:还欠我|还有|欠我|有)多少钱?(?:未结款?|没结款?)?").matchEntire(clean)
        if (namedClient!=null) return QueryKind.CLIENTS to namedClient.groupValues[1]
        if (Regex("(?:有)?(?:谁|哪些人|谁还|谁还在)(?:还)?欠(?:着)?我(?:的钱|钱|多少钱)?|谁还没还我钱?|借出去的钱还有多少|别人还?欠我多少钱?|谁没还钱|我借出去多少钱?没收回").matches(clean))
            return QueryKind.LENT to ""
        if (Regex("我还?欠(?:谁|哪些人|别人|人家)(?:的钱|钱|多少钱?)?|我还?欠多少钱?|我还?有多少(?:借款|欠款)没还|我欠的钱有多少").matches(clean))
            return QueryKind.BORROWED to ""
        Regex("([\\p{IsHan}a-zA-Z·]{1,18}?)还?欠我多少钱?").matchEntire(clean)?.let {
            return QueryKind.LENT to it.groupValues[1]
        }
        Regex("我还?欠([\\p{IsHan}a-zA-Z·]{1,18}?)多少钱?").matchEntire(clean)?.let {
            return QueryKind.BORROWED to it.groupValues[1]
        }
        return null
    }

    fun parse(input: String,today: LocalDate): Lookup? {
        if (input.length>110 || compound.containsMatchIn(input)) return null
        val plain = input.replace(punctuation,"").replace(suffix,"").replaceFirst(polite,"")
            .replaceFirst(Regex("^我(?=查|找|看|问|统计|算|想知道)"),"")
        val asked = request.containsMatchIn(plain) || Regex("告诉我|想知道|想了解").containsMatchIn(input)
        val sentence = plain.replaceFirst(request,"")
        if (sentence.isBlank() || Regex("记下|记个|记账|记笔|记上|记入|记到").containsMatchIn(sentence)) return null
        if (sentence in setOf("甲方","未结","未结款","应收")) return Lookup(QueryKind.CLIENTS,LocalDate.of(1900,1,1),today.plusDays(1))
        balances(sentence)?.let { (kind,name) ->
            if (QueryDates.extract(sentence,today)?.second?.label != "") return null
            return Lookup(kind,LocalDate.of(1900,1,1),today.plusDays(1),name)
        }
        val (body,period) = QueryDates.extract(sentence,today) ?: return null
        val s = body.removePrefix("我").removePrefix("的").replaceFirst(polite,"").replaceFirst(request,"")
        if (s in setOf("续费","到期","订阅","订阅到期","有哪些订阅","哪些订阅到期")) {
            return if (period.label.isEmpty()) Lookup(QueryKind.SUBS,today,today.plusDays(30))
                else Lookup(QueryKind.SUBS,period.start,period.end)
        }
        if (s.contains("订阅") || s.contains("会员")) {
            val subs = Regex("(?:有|还有|会有)?(?:哪些|什么|几笔|几个|多少笔|多少个)?(?:会员|订阅)(?:服务|项目)?(?:有哪些|有几笔|有多少|有没有|即将|要|会|快|将)?(?:自动)?(扣费|续费|扣款|到期)?(?:的|了|有哪些|有几笔|有几个)?").matchEntire(s)
            if (subs!=null && (asked || period.label.isNotEmpty() || s.length>2)) {
                val start = if (period.label=="") today else period.start
                val end = if (period.label=="") today.plusDays(30) else period.end
                return Lookup(QueryKind.SUBS,start,end,if (subs.groupValues[1] in setOf("扣费","扣款","续费")) "扣费" else "")
            }
        }
        if (period.start>today || s.isEmpty()) return null
        val scope = period.label.ifEmpty { "全部记录" }
        val end = minOf(period.end,today.plusDays(1))
        val fuzzy = "两三百的" in s
        if (fuzzy && !whenAsk.containsMatchIn(s)) return null
        val packet = "红包" in s
        if (packet && !Regex("收到|收了|抢了|领了|领取了|收入|发了|发出|发送了|支出|花了").containsMatchIn(s)) return null
        val phrase = (if (packet) s.replace(Regex("收了|抢了|领了|领取了"),"收到")
            .replace(Regex("发出了?|发送了|发了"),"支出") else s).replace("两三百的","").replace("几月几号","哪天")
        if (phrase.any(Char::isDigit)) return null
        val mode = statistic(phrase,asked)
        val earning = income.containsMatchIn(phrase) || incomeTerm.containsMatchIn(phrase)
        val cost = spend.containsMatchIn(phrase)
        val hasAction = action.containsMatchIn(phrase)
        val counts = count.findAll(phrase).toList()
        if (counts.size>1 || counts.any { it.value.endsWith("天") }) return null
        if (mode==null && !(period.label.isNotEmpty() && phrase in listOf("支出","收入","消费","开销","开支"))) return null
        if (earning && (cost || mode in extrema || mode in positions)) return null
        if ("平均" in phrase && (extreme.containsMatchIn(phrase) || "每次" in phrase || "每人" in phrase)) return null
        val word = noun(phrase)
        if (word.isNotEmpty() && (!termShape.matches(word) || forbiddenTerm.containsMatchIn(word))) return null
        if (Regex("金库|账户|钱包|余额宝|储蓄卡|信用卡|银行卡|预算|账本|不确定|冬天|附近|朋友|能做|推荐|转给|干什么").containsMatchIn(word) ||
            word in setOf("钱吗","这","那","一下","一下子","随便","事","他","东西","那笔","情况","价格","一下吧")) return null
        val term = LedgerVocabulary.canonical(word)
        val explicit = detail.containsMatchIn(phrase) || moneyAsk.containsMatchIn(phrase) ||
            counts.isNotEmpty() || "有没有" in phrase || "统计" in plain
        if (term.isEmpty() && !hasAction && !cost && !earning && !explicit && mode !in extrema && mode!=StatMode.AVG) return null
        if (!hasAction && !cost && !earning && !explicit && !asked && mode==StatMode.LIST) return null
        if (mode in positions && term.isEmpty() && !cost && !hasAction) return null
        if (asked && !explicit && !hasAction && !earning && !cost && mode==StatMode.LIST &&
            !Regex("查|统计|找|明细|看看|看下|问下|问一下|想知道|总结|告诉我").containsMatchIn(input)) return null
        val kind = when {
            mode in extrema -> QueryKind.MAX
            mode in positions -> QueryKind.FIND
            earning -> QueryKind.INCOME
            else -> QueryKind.SPEND
        }
        return Lookup(kind,period.start,end,term,if (fuzzy) 20000L else 0L,if (fuzzy) 39999L else Long.MAX_VALUE,
            scope,mode ?: StatMode.SUM)
    }

    private val extrema = setOf(StatMode.MAX,StatMode.MIN,StatMode.MAX_DAY)
    private val positions = setOf(StatMode.FIRST,StatMode.LAST)
    private val action = Regex("吃|喝|干饭|买|花|干嘛|干啥|下馆子|打车|停车|加油|开车|坐车|消费|出行|支出|账单|开销")
    private val listing = Regex("有什么|有哪些|哪些|什么|啥|干嘛|哪去了|哪儿去了|有没有")
    private val average = Regex("平均每笔|每笔平均|平均|每笔|均价|一[顿杯](?=多少)")
    private fun statistic(s:String,requested:Boolean): StatMode? = when {
        "按日趋势" in s || "每日趋势" in s -> StatMode.DAILY
        ("哪天" in s || "哪一天" in s) && "最多" in s -> StatMode.MAX_DAY
        "最便宜" in s -> StatMode.MIN
        extreme.containsMatchIn(s) -> StatMode.MAX
        "第一次" in s || "首次" in s -> StatMode.FIRST
        recent.containsMatchIn(s) || whenAsk.containsMatchIn(s) || priceAsk.containsMatchIn(s) -> StatMode.LAST
        average.containsMatchIn(s) -> StatMode.AVG
        count.containsMatchIn(s) -> StatMode.COUNT_AND_SUM
        moneyAsk.containsMatchIn(s) || "总计" in s || "合计" in s -> StatMode.SUM
        requested || detail.containsMatchIn(s) || listing.containsMatchIn(s) -> StatMode.LIST
        else -> null
    }

    // Remove statistic and grammar slots before deciding whether a noun overrides the action.
    private fun noun(phrase:String):String {
        var word = phrase.replace(extreme,"").replace(recent,"").replace(whenAsk,"").replace(priceAsk,"")
            .replace(average,"").replace(count,"").replace(moneyAsk,"").replace(total,"").replace(detail,"")
            .replace(Regex("早上|上午|中午|晚上|下午|夜里|请客(?=吃)|每次|单笔|有哪一笔|哪一笔|哪笔|哪次|一顿饭|干啥了|干嘛了|买过|买了"),"")
            .replace(listing,"").replace(spend,"").replace(income,"")
            .replace("在我","在").replace("我的","").replace("都是","")
            .replace("车子做保养","保养车")
            .replace("打了车","打车").replace("打过车","打车").replace("叫了车","打车")
            .replace("停了车","停车").replace("加了油","加油").replace("加过油","加油")
            .replace("下了外卖","外卖").replace("下单了外卖","外卖")
            .replace("吃了饭","吃饭").replace("吃过饭","吃饭")
            .replace(tail,"")
        word = word.replaceFirst(verb,"").replace(tail,"")
        if (word.endsWith("吃饭") && word.length>2) word=word.dropLast(2)
        if (word in setOf("钱","账","总","总共","所有","全部","合计","总的","消费","账目")) word=""
        if (word.isEmpty()) return when {
            Regex("吃|干饭|一顿饭|下馆子").containsMatchIn(phrase) -> "饭"
            "喝" in phrase -> "饮品"
            else -> ""
        }
        return word
    }
}
