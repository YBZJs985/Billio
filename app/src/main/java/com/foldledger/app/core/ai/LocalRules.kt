package com.foldledger.app.core.ai

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.database.entity.MoneyFlowItemKind.*
import com.foldledger.app.core.model.TransactionType.*
import java.time.LocalDate

internal object LocalRules {
    private val hours = linkedMapOf("早上" to 8, "早餐" to 8, "早饭" to 8, "上午" to 10,
        "中午" to 12, "午餐" to 12, "午饭" to 12, "下午茶" to 15, "下午" to 15,
        "晚上" to 19, "晚餐" to 19, "晚饭" to 19, "夜宵" to 22)
    private val relativeDay = Regex("^(?:大前天|前天|昨天|今天)")
    private val span = "大前天|前天|昨天|今天|" + hours.keys.joinToString("|")
    private val separators = Regex("[，,；;\\n]+|(?<=[0-9元块角毛分钱])\\s+(?=[^\\d\\s元块角毛分])|(?<=[0-9元块角毛分钱])(?=$span)")
    private val unsafe = Regex("如果|假如|要是|预计|到底|是给|大约|大致|左右|不到|将来|以后|不想|想要|需不需要|未买|没吃|没喝|没去|不买|不花|不算|不对|不确定|应该|希望|明早|明晚|上个星期|上星期|今年|去年|月底|下次|每次|每天|还是|或者|也许|大概|可能|好像|算不算|打算|准备|计划|预算|预计|想买|没买|没花|别记|不要|不记|多记|忘了|未付|待付|花过|几笔|比较|加起来|上限|均价|还没|没还|没借|未还|未借|已取消|已撤销|取消了|别算|没给|别人给|售价|要花|可能|为啥|为什么|明天|后天|下个?月|下周|上周|上个?月|去年|上次|之前|每[天周月年]|[0-9]月|[0-9]号|外币|美元|美金|港币|日元|欧元|[+\\-*/=￥$]|[?？吗呢]|[0-9],[0-9]{3}(?![0-9])")
    private val reserved = Regex("转[账给了入出]|收款|收了(?!(?:微信|支付宝|现金)?红包)|借(?!记卡)|欠|还款|偿还|归还|垫付|垫资|垫钱|代垫|(?:帮|给|替)[\\p{IsHan}a-zA-Z]{1,12}垫|垫了|代付|应收|结款|结了|甲方|项目款|退|返|报销|AA|分摊|分期|贷款|出售|出掉|卖了|卖掉|卖出|卖给|转卖|续费|订阅|会员|年卡|月卡|还了|找零|(?<!支付宝|微信)余额", RegexOption.IGNORE_CASE)
    private val name = "([\\p{IsHan}a-zA-Z·]{1,24})"
    private val debts = listOf(
        Triple(Regex("(?:我)?借给了?$name"), LENT_OUT, false),
        Triple(Regex("(?:我)?(?:给|帮|替)$name(?:垫付|垫了|代付)了?"), LENT_OUT, false),
        Triple(Regex("(?:我)?(?:向|跟|找|从)${name}借(?:了|入了?)?"), BORROWED_IN, false),
        Triple(Regex("$name(?:还了我|还我了?|还给我了?|还了)"), LENT_OUT, true),
        Triple(Regex("我还(?:给了?|了)$name"), BORROWED_IN, true),
        Triple(Regex("(?:甲方)?"+name+"(?:结了|结清了|结款了?|付了项目款)"), RECEIVABLE, true)
    )
    private val cycles = linkedMapOf("一个月" to SubscriptionCycle.MONTH,"1个月" to SubscriptionCycle.MONTH,
        "包月" to SubscriptionCycle.MONTH,"月卡" to SubscriptionCycle.MONTH,"月费" to SubscriptionCycle.MONTH,
        "年卡" to SubscriptionCycle.YEAR,"包年" to SubscriptionCycle.YEAR,"一年" to SubscriptionCycle.YEAR,
        "年费" to SubscriptionCycle.YEAR,"季卡" to SubscriptionCycle.QUARTER,"周卡" to SubscriptionCycle.WEEK)

    // Deliberately narrower than offline parsing. Never resolve a query or a chat here.
    fun quickAction(input: NaturalText, today: LocalDate): Intent? {
        if (input.isQuestion || input.requested || input.followUp || input.text.length > 280) return null
        if (input.compact in undoCommands) return Edit(undo = true)
        if (input.text.none(Char::isDigit) || unsafe.containsMatchIn(input.text) ||
            Regex("""\d\s+[\d元块角毛分]""").containsMatchIn(input.text)) return null
        val text = input.text.replaceFirst(postingPrefix, "")
        val pieces = text.split(separators)
        if (pieces.size !in 1..12) return null
        var inherited = today
        return Record(pieces.map { part ->
            val s = part.replace(" ", "")
            val amount = Amounts.suffix.find(s) ?: return null
            if (!amount.value.first().isDigit()) return null
            if (relativeDay.containsMatchIn(s)) inherited = day(s, today)
            val entry = ordinary(s, inherited) ?: return null
            if (entry.account != null) return null
            // Match the entire subject. A query mentioning a known shop and a number is not a bill.
            if (entry.type == EXPENSE && !LedgerVocabulary.known(entry.note) &&
                categories.none { it.first.matches(entry.note) }) return null
            entry
        })
    }

    private val postingPrefix = Regex("^(?:麻烦|请)?(?:你)?(?:帮我|给我|替我)?(?:记一下|记一笔|记录一下|记下|记个账|记个|记账|记笔|记上|记录一笔)[，,：: ]*")
    private val undoCommands = setOf("撤销","撤销上一笔","撤销刚才那笔","刚才那笔删掉","刚才那笔撤销","刚才那笔删掉/撤销","删掉上一笔","删除上一笔","上一笔删掉","上一笔撤销")

    fun parse(raw: String, today: LocalDate = LocalDate.now(), previous: Lookup? = null,
              lexicon:Lexicon=Lexicon.empty, model:()->TinyIntentClassifier?={ null }): Intent {
        if (raw.isBlank() || raw.length>280) return UnrecognizedResult(raw,"一次说一小段就好，告诉我想记哪笔，或查什么？")
        return DecisionTable.resolve(OrthogonalTagger.tag(NaturalText(raw),lexicon),today,previous,lexicon,model)
    }

    internal fun posting(input:NaturalText, today:LocalDate): Intent {
        fun miss(reason:String) = UnrecognizedResult(input.rawText,reason)
        val text = input.text.replaceFirst(postingPrefix,"")
            .replace(Regex("(?:啊喂|呀|啊|吧|啦|嘛|哦|呗|哈)+$"),"")
        val compact = text.replace(Regex("\\s+"),"")
        if (text.isEmpty()) return miss("还没听清要记什么。")
        if (Regex("\\d\\s+\\d|\\d[~～至到]\\d|[0-9]+[年月日号点时](?!个月)|[0-9]{13,}").containsMatchIn(text))
            return miss("数字之间的关系我没看懂，请把时间、用途和实付金额分开说。")
        if (unsafe.containsMatchIn(text) || Regex("查询|查查|统计|最多|最贵|再记|改成|撤销|删除").containsMatchIn(text))
            return miss("这句话里的时间或条件我还拿不准，能再说具体一点吗？")
        if (input.wantsPosting && !Regex("[十百千万]|[零一二两三四五六七八九][元块毛角]").containsMatchIn(compact) && Amounts.suffix.find(compact)==null && !Regex("订阅|会员|续费|年卡|月卡").containsMatchIn(compact))
            return miss("这笔花了多少钱？")
        val day = day(compact,today)
        if (Regex("[0-9元块毛角]\\s+(?:向|借|还|帮|我|小|昨天|前天)").containsMatchIn(text) && reserved.containsMatchIn(compact))
            return miss("往来和普通账单请分开说，我好逐笔核对。")
        if (Regex("[0-9]+(?:\\.[0-9]+)?[万千百亿kKwW]").containsMatchIn(compact)) return miss("请把金额写成完整的元数，避免单位弄错。")
        val body = compact.replaceFirst(Regex("^(?:你好[，,]?)?(?:大前天|前天|昨天|今天)?"),"")
        val client = body.replaceFirst(Regex("^(?:甲方|应收)"),"")
        val due = Regex("(?:未结款?|待结款?|待收款?|项目款未结)$").find(client)
        val before = due?.let { client.take(it.range.first) } ?: body
        val amount = Amounts.suffix.find(before)
        if (amount != null) {
            val prefix = before.take(amount.range.first)
            if (Regex("未结|待结|待收").containsMatchIn(body) && due==null)
                return miss("这笔待收款对应哪家甲方，金额是多少？")
            val cents = Amounts.parse(amount.value) ?: return miss("金额要大于零，最多精确到分。")
            if (due != null && Regex(name).matches(prefix) && validName(prefix)) return Debt(prefix,cents,RECEIVABLE,day,false)
            for ((pattern,kind,settle) in debts) {
                val person = pattern.matchEntire(prefix)?.groupValues?.get(1) ?: continue
                if (!validName(person)) return miss("往来对象是哪一位？")
                return Debt(person,cents,kind,day,settle,prefix.contains("垫") || prefix.contains("代付"))
            }
            Regex("(?:闲鱼|咸鱼)?(?:把)?(?:旧)?(.{1,18}?)(?:出掉了?|(?<!外)卖掉了?|(?<!外)卖了)").matchEntire(prefix)?.let {
                val item = it.groupValues[1]
                if (!reserved.containsMatchIn(item) && !Regex("别人|对方|朋友|商家|如果|假如|打算|公司|未|没|不|想|准备|[，,；;]").containsMatchIn(item) && !item.any(Char::isDigit))
                    return Record(listOf(Entry(item+" · 二手出售",cents,"其他/二手",day,type=INCOME,sale=item)))
            }
        }
        if (Regex("订阅|续费|会员|月卡|年卡|季卡|包年|包月|周卡").containsMatchIn(body)) {
            val cycle = cycles.keys.singleOrNull { body.contains(it) } ?: return miss("订阅是按月还是按年？再带上这次的实付金额吧。")
            val title = (amount?.let { body.take(it.range.first) } ?: body)
                .replaceFirst(Regex("^(?:买了?|续费了?|订阅了?|开通了?)"),"").replace(cycle,"").removeSuffix("会员")
            if (!Regex("[\\p{IsHan}a-zA-Z][\\p{IsHan}a-zA-Z0-9+]{0,38}").matches(title) || reserved.containsMatchIn(title) ||
                title.any(Char::isDigit) || Regex("未|没|不|打算|打折|取消|朋友|想|准备").containsMatchIn(title)) return miss("这笔订阅叫什么名字？")
            val cost = amount?.let { Amounts.parse(it.value) } ?: return miss(title+"（"+cycles.getValue(cycle).label+"）这次实付多少？")
            val display = if (title.equals("ChatGPTPlus",true)) "ChatGPT Plus" else title
            return Record(listOf(Entry(display,cost,"娱乐/会员",day,cycle=cycles.getValue(cycle))))
        }
        val rebate = Regex("(.+?)[,，]?(朋友AA转了我|朋友AA转我|AA收回|AA返还|退了|退款了?|退回了?)(.+)",RegexOption.IGNORE_CASE).matchEntire(body)
        if (rebate != null) {
            val (first,marker,returned) = rebate.destructured
            val original = ordinary(first,day)?.takeIf { it.type == EXPENSE } ?: return miss("退款或 AA 对应的原支出是哪笔？")
            val credit = Amounts.parse(returned)?.takeIf { it <= original.cents } ?: return miss("返款是多少？不能超过原支出。")
            return Record(listOf(original.copy(offset=credit,aa=marker.contains("AA",true))))
        }
        if (reserved.containsMatchIn(body)) return miss("「"+body.take(16)+"」是个人借还、甲方结款，还是退款？请带上对象、方向和金额。")
        var inherited = today
        val pieces = text.split(separators)
        if (pieces.size > 12 || pieces.any { it.isBlank() }) return miss("请把每笔的用途和金额放在一起，最多连记 12 笔。")
        val entries = pieces.map { part ->
            val s = part.replace(Regex("\\s+"),"")
            // Relative dates always refer to the sending day. Only undated entries inherit.
            if (relativeDay.containsMatchIn(s)) inherited = day(s,today)
            ordinary(s,inherited) ?: return miss("没认出「"+part.take(16)+"」的用途，是要记账还是查记录？")
        }
        return Record(entries)
    }

    internal fun correction(s: String, today: LocalDate): Edit? {
        if (s in undoCommands) return Edit(undo=true)
        Regex("(.{1,25})其实是(.+?)不是(.+)").matchEntire(s)?.let {
            val (target,new,old) = it.destructured
            return Edit(cents=Amounts.parse(new) ?: return null, match=target, previous=Amounts.parse(old) ?: return null)
        }
        val body=s.removePrefix("刚才那笔").removePrefix("上一笔")
        if (body in setOf("改到昨天","改到前天","改到今天")) return Edit(day=day(body.removePrefix("改到"),today))
        if (body!=s || body.startsWith("分类")) {
            val value=Regex("(?:分类)?改(?:成|为)(.+)").matchEntire(body)?.groupValues?.get(1) ?: return null
            return Amounts.parse(value)?.let { Edit(cents=it) } ?: Edit(category=value)
        }
        return null
    }

    private fun validName(s: String) = s !in setOf("我","他","她","对方","别人","朋友","谁","人","给我","我们") &&
        !Regex("借|欠|还|垫|和|或者|甲方|支付|给|今天|昨天|转账|转了|朋友们|对方|可能|没有|需要|应该|退款|不|没|未|我|往来|别人|账单").containsMatchIn(s)
    private fun day(s: String,today: LocalDate) = today.minusDays(when {
        s.startsWith("大前天") -> 3L; s.startsWith("前天") -> 2L; s.startsWith("昨天") -> 1L; else -> 0L
    })
    private fun ordinary(s: String,day: LocalDate): Entry? {
        val (trailingAccount, cleanedInput) = stripTrailingAccountHint(s)
        val leading = Regex("^(今天|昨天|大前天|前天)?(早上|中午|晚上|下午)?(?:我)?((?:(?:用|通过|刷|走|从)?(?:$paymentAccountBody)(?:的)?)?)(?:花了|付了|支付了|用了|刷了)${Amounts.suffix.pattern.dropLast(1)}(?:买了?|去吃了?|吃了?|喝了?|坐了?|点了?)?([a-zA-Z一-龥]{2,16})$").matchEntire(cleanedInput)
        if (leading!=null) {
            val (date,time,accountPrefix,value,item)=leading.destructured
            if (Amounts.parse(value)==null || inferExpense(item)==null || item.contains("花了")) return null
            val rebuiltPrefix = accountPrefix.takeIf { it.isNotEmpty() }?.let {
                if (Regex("^(?:用|通过|刷|走|从)").containsMatchIn(it)) it else "用$it"
            }.orEmpty()
            return ordinary(date+time+rebuiltPrefix+item+value,day)?.let {
                if (it.account == null && trailingAccount != null) it.copy(account = trailingAccount) else it
            }
        }
        val token = Amounts.suffix.find(cleanedInput) ?: return null
        val cents = Amounts.parse(token.value) ?: return null
        var label = cleanedInput.take(token.range.first).replaceFirst(relativeDay,"")
        val time = hours.keys.firstOrNull { label.startsWith(it) }
        if (time != null && label.length > time.length) label = label.drop(time.length)
        if (label.isBlank()) label = time ?: return null
        label = label.replaceFirst(Regex("^我在|^我去|^我(?=吃|买|喝|坐|点|付|打|花|用|刷|通过|从|走|$paymentAccountBody)"),"")
        val (leadingAccount, strippedLabel) = stripLeadingAccountHint(label)
        val accountHint = leadingAccount ?: trailingAccount
        label = strippedLabel
        if ("红包" in label) {
            val packet = Regex("^(?:我)?(收到(?:了)?|领了|抢了|收了|发了|发出了?|发送了)(微信|支付宝|现金)?红包$").matchEntire(label) ?: return null
            val kind = if (packet.groupValues[1].startsWith("发")) EXPENSE else INCOME
            val packetChannel = packet.groupValues[2].ifEmpty { accountHint.orEmpty().takeIf { it in setOf("微信", "支付宝", "现金") }.orEmpty() }
            return Entry(packetChannel+"红包",cents,"其他",day,hours[time],kind,account=accountHint ?: packet.groupValues[2].takeIf { it.isNotEmpty() })
        }
        if (Regex("报价|标价|单价|有没有|有没有|打算|预算|如果|可能|估计|省了|值了|贵了|最低|至少|最多|准备|好像|能不能|想问|是不是|需要|请问|再来|比较|差不多|上个月|几顿|几次|总价|还是|凑单|立减|预计|满减|支付失败").containsMatchIn(label)) return null
        if (label.length>30 || label.any(Char::isDigit) || Regex("[.,，;；。]|[零一二两三四五六七八九十百千]+[块元毛角]|[和或及又再]|昨天|前天|[比差省]|少花|多花|几杯|不到|没有|未|想|要|去过|刚才那笔|给了|花掉了多少|没|不|别|朋友|准备|送|各|总共|加上|请问|一共还|已经记|记过|省下|限额|价格|值不值|差价|上限|便宜|别人|应付|欠费|预付|折后|比价|一共两|两笔|多笔").containsMatchIn(label) || reserved.containsMatchIn(label)) return null
        val income = Regex("^(?:我)?(?:收到|收入|入账|发了)?(工资|奖金|补贴|利息|分红|稿费|兼职)(?:到账|收入|入账|发了)?$").matchEntire(label)
        if (income != null) {
            val n = income.groupValues[1]
            val cat = when(n) { "工资" -> "工资"; "奖金","补贴" -> "工资/"+n; "利息","分红" -> "理财/"+n; else -> "其他" }
            return Entry(n,cents,cat,day,hours[time],INCOME,account=accountHint)
        }
        if (Regex("收|赚|入账|工资|奖金|利息|给我|得了|送我|涨|便宜|折扣|优惠|原价").containsMatchIn(label)) return null
        val note = label.replaceFirst(Regex("^(?:我)?(?:还)?(?:买了(?:个|张|把|件|双|杯|瓶|盒|份|支|条|只)?|买|支付了?|付款|付了|扣款|刷了?|花了?|支出|消费了?|请客吃|吃了?|喝了?)"),"")
            .replace(Regex("(?:一共|总计|合计|实际)?(?:花费了?|花掉了?|花了?|支付了?|付了?|消费了?|支出|一共|实付)$"),"").ifBlank { time ?: label }
        if (Regex("[一二两三四五六七八九十]$").containsMatchIn(label) && token.value.first().isDigit()) return null
        if (Regex("借(?!记卡)|还款|还了|还给|还我|还清|归还|偿还|结款|结了|结清|转账|转给|转入|转出|转了|转款|存入|取出|提取|换汇|到账|代买|卖了|卖掉|卖出|卖给|转卖|赊|礼金|起步价|折扣|打折|优惠|买入|基金|股票|投资|理财|仅剩|只剩|剩下|贵了|便宜了|能买|该买|值得|划算").containsMatchIn(label)) return null
        val category = inferExpense(label) ?: (if (label.length<=12 && Regex("[a-zA-Z\\p{IsHan}]+").matches(label)) inferExpense(time.orEmpty()) else null)
            ?: if (Regex("^(?:我)?(?:还)?(?:买了?|支出|花了|支付了).+").matches(label)) "其他" else return null
        return Entry(note,cents,category,day,hours[time],car=carWords.containsMatchIn(note),account=accountHint)
    }

}
