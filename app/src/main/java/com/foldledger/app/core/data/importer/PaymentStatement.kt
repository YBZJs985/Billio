package com.foldledger.app.core.data.importer

import com.foldledger.app.core.ai.inferExpense
import com.foldledger.app.core.data.autoaccounting.PaymentCategoryClassifier
import com.foldledger.app.core.data.autoaccounting.PaymentKind
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType

internal val paymentSources = setOf("微信支付", "支付宝", "银行流水")

/** Only use active categories of the right direction. Never create categories from raw bank text. */
internal class PaymentCategories(active: List<CategoryEntity>) {
    private val categories = active.filterNot { it.isArchived }
    private val names = categories.associate { it.id to it.name }
    private val byType = categories.groupBy { it.type }

    fun classify(type: TransactionType, raw: String, sub: String?, merchant: String?, product: String, kind: String): Pair<String,String?> {
        val all = byType[type].orEmpty()
        val text = listOfNotNull(product,merchant,kind).joinToString(" ")
        fun pair(path: String): Pair<String,String?>? {
            val primary = path.substringBefore('/')
            val child = path.substringAfter('/',"")
            val parent = all.singleOrNull { it.parentId==null && it.name==primary }
            if (parent!=null) return parent.name to all.singleOrNull { it.parentId==parent.id && it.name==child }?.name
            val leaf = all.singleOrNull { it.name==primary && it.parentId!=null } ?: return null
            return (names[leaf.parentId] ?: return null) to leaf.name
        }
        if (PaymentStatus.packet(kind)) {
            val paths = listOf("红包","人情/红包","人情往来/红包","礼金","其他/红包")
            return paths.firstNotNullOfOrNull { path -> pair(path)?.takeIf { it.second!=null || it.first!="其他" } }
                ?: (if (type==TransactionType.EXPENSE) pair("其他/礼物") else null) ?: ("其他" to null)
        }
        if (raw !in setOf("其他","其它","/","-","")) {
            val exact = pair(raw + (sub?.let { "/"+it } ?: ""))
            if (exact?.second!=null) return exact
        }
        if (type==TransactionType.INCOME) {
            val income = when {
                Regex("奖金|年终奖|绩效奖").containsMatchIn(text) -> "工资/奖金"
                Regex("津贴|补贴").containsMatchIn(text) -> "工资/补贴"
                Regex("工资|代发薪|薪酬|薪资|月薪").containsMatchIn(text) -> "工资"
                Regex("利息|结息").containsMatchIn(text) -> "理财/利息"
                "分红" in text -> "理财/分红"
                else -> raw
            }
            return pair(income) ?: ("其他" to null)
        }
        val direct = rules.firstOrNull { it.first.containsMatchIn(text) }?.second
        val inferred = direct ?: inferExpense(product) ?: inferExpense(merchant.orEmpty())
        val known = if (raw in setOf("其他","其它")) null else pair(raw)
        if (inferred!=null) pair(inferred)?.let {
            if (direct!=null || known==null || known.first==it.first) return it
        }
        if (known!=null) return known
        val match = PaymentCategoryClassifier.suggest(categories,merchant,PaymentKind.MERCHANT,text)
        val main = names[match.primaryId]
        if (main!=null) return main to names[match.childId]
        return standard[raw]?.let(::pair) ?: ("其他" to null)
    }

    private companion object {
        val standard = mapOf("餐饮美食" to "餐饮","交通出行" to "交通","服饰装扮" to "购物/服饰",
            "日用百货" to "日用","数码电器" to "购物/数码","医疗健康" to "医疗","文化休闲" to "娱乐",
            "教育培训" to "学习","家居家装" to "购物/家居","住房物业" to "居住","运动户外" to "购物",
            "充值缴费" to "日用","美容美发" to "日用","酒店旅游" to "娱乐","生活服务" to "日用")
        val rules = listOf(
            "停车|泊车|车位费" to "交通/停车","燃油|加油站|中国石化|中国石油" to "交通/加油",
            "地铁|轨道交通" to "交通/地铁","网约车|滴滴出行|打车" to "交通/打车",
            "铁路客票|12306|动车票" to "交通/高铁","高速通行费|公共交通|公交|共享单车" to "交通",
            "饿了么|美团外卖" to "餐饮/外卖","水电费|电力公司|国家电网|自来水|燃气" to "居住/水电",
            "物业费" to "居住/物业","药房|大药店" to "医疗/买药","外卖送餐" to "餐饮/外卖",
            "影院|影城" to "娱乐/电影","话费充值|通信费|移动通信|中国联通" to "日用",
            "餐厅|面食|餐馆|快餐|小吃|面庄|烤肉|烤鱼|冒菜|串串|饭庄|包子铺|米线|小厨|卤菜|酸辣粉" to "餐饮/正餐"
        ).map { Regex(it.first) to it.second }
    }
}

internal object PaymentStatus {
    private val success = setOf("成功","交易成功","支付成功","已支付","已完成","已收钱","已到账","已入账",
        "付款成功","收款成功","对方已收钱","已转账","已存入零钱","已收款","已结算","入账成功","交易完成")
    private val special = Regex("转账|转入|转出|转存|互转|提现|取现|取款|存现|现金存入|信用卡还|还款|还贷|还本|还钱|借款|借贷|还款|借给|代付|垫付|报销|群收款|AA收款|AA分摊|结清|项目款|应收|分期|不计收支|不计入|余额调整|零钱通|余额宝|理财购买|基金申购|基金赎回|冲正|撤销|退款|退回|退货|退费|返款|transfer|refund",RegexOption.IGNORE_CASE)
    private val cashPacket = Regex("(?:微信|支付宝|现金|普通|群|拼手气|专属|发放|收到|发出|收发)?红包(?:[（(]?(?:单发|普通|群发|拼手气|专属|单人|群红包|现金)[）)]?)?")
    fun packet(kind: String) = cashPacket.matches(kind)
    private val paid = setOf("支付成功","付款成功","对方已领取","已发出","已发送","发送成功","已支付","对方已收钱")
    private val received = setOf("已存入零钱","已存入余额","已入账","已到账","已收钱","收款成功","已收款")
    private val invalid = Regex("待领取|未领取|未收款|已过期|退还|退回|已退|退钱|退款|已失效|抵扣红包|消费红包|立减红包|优惠红包|营销红包|商家红包")
    fun packetDirection(state: String) = when (state) {
        in paid -> "支出"
        in received -> "收入"
        else -> ""
    }
    fun reason(state: String?, kind: String, detail: String): String? = when {
        "转账" in kind && state?.contains("等待")==true -> "转账等待确认收钱"
        "转账" in kind && state in success -> "转账已完成，用途不明，未计入普通收支"
        packet(kind) && state?.let { "退" in it || "过期" in it } == true -> "红包已退回或过期"
        invalid.containsMatchIn(kind + " " + detail) -> "待领取、已退还或非现金记录"
        packet(kind) && Regex("代金券|优惠券|红包抵扣").containsMatchIn(detail) -> "优惠红包不计入现金收支"
        packet(kind) && state !in paid && state !in received && state !in setOf("已领取","成功","交易成功","已完成","交易完成") -> "红包未完成或状态不明确"
        state?.let { "退款" in it || "退回" in it }==true || "退款" in kind -> "退款或已退订单，不计作普通收支"
        !packet(kind) && state!=null && state !in success -> "交易未完成或状态不明确"
        special.containsMatchIn(kind) || special.containsMatchIn(detail) -> "转账、往来或特殊资金流，未计入普通收支"
        else -> null
    }
}
