package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.model.TransactionType

/**
 * 购物/生活服务类 App 的支付回执识别（本应用自研规则，不依赖对方的类名或正则表）。
 *
 * 两类页面：
 *  1) 支付成功页：出现“支付成功/付款成功/交易成功”之一 + 唯一实付金额 + 订单号或完成入口；
 *  2) 已支付订单页（如京东秒送/外卖的订单详情）：出现“已支付/商家已接单/待商家接单…”等已支付状态，
 *     并且同时具备订单号、唯一实付金额、店铺或商品名——三者缺一不可，避免把历史订单列表误当新消费。
 * 店铺/商品名会作为“消费内容”写入备注建议（例如“袁记云饺(万象城店) · 京东”），
 * 后续由分类器据此给出一级/二级分类建议。
 */
internal object MerchantReceipts {
    val apps = mapOf(
        "com.jingdong.app.mall" to "京东", "com.taobao.taobao" to "淘宝",
        "com.tmall.wireless" to "天猫", "com.xunmeng.pinduoduo" to "拼多多",
        "com.sankuai.meituan" to "美团", "com.sankuai.meituan.takeoutnew" to "美团外卖",
        "me.ele" to "饿了么", "com.ss.android.ugc.aweme" to "抖音",
        "com.wudaokou.hippo" to "盒马", "com.taobao.idlefish" to "闲鱼",
        "com.sdu.didi.psnger" to "滴滴", "com.jingyao.easybike" to "哈啰",
        "com.sf.activity" to "顺丰速运", "com.greenpoint.android.mc10086.activity" to "中国移动",
        "com.ct.client" to "中国电信", "com.sinovatech.unicom.ui" to "中国联通",
        "cn.damai" to "大麦票务", "com.htinns" to "华住会", "ctrip.android.view" to "携程",
        "com.taobao.trip" to "飞猪", "com.Qunar" to "去哪儿旅行",
        "com.tongcheng.android" to "同程旅行", "com.dianping.v1" to "大众点评",
        "com.smile.gifmaker" to "快手", "com.xingin.xhs" to "小红书",
        "com.xiaomi.cloudservice" to "小米云服务", "com.huawei.hidisk" to "华为云空间",
        "com.bbk.cloud" to "vivo云服务", "com.heytap.cloud" to "OPPO云服务",
        "com.hihonor.hidisk" to "荣耀云空间", "com.samsung.android.scloud" to "三星云服务"
    )
    // Test APKs have their own namespace. Only the isolated lab variant listens for them.
    private val lab = com.foldledger.app.BuildConfig.BUILD_TYPE == "paymentLab"
    val listeningPackages = if (lab) apps.keys.indices.map { "lab.billio.p" + it }.toSet() else apps.keys
    fun platform(pkg: String): String? = if (lab) listeningPackages.indexOf(pkg).takeIf { it >= 0 }?.let { apps.keys.elementAt(it) }
        else pkg.takeIf { it in apps }

    /** 严格支付成功页的状态词（PaymentSource.MERCHANT_APP.success）。 */
    private val successPageStates = PaymentSource.MERCHANT_APP.success

    /** 支付成功页或已支付订单页可能出现的结果状态。 */
    internal val paidStates: Set<String> = successPageStates + setOf(
        "已支付", "已付款", "支付完成", "付款完成", "交易完成", "已完成付款", "支付已完成", "订单已完成",
        "订单已支付", "已扣款", "商家已接单", "待商家接单", "商品备货中", "待取货", "骑手配送中", "已送达"
    )

    private val products = setOf(
        "商品", "商品说明", "商品名称", "商品信息", "服务名称", "订单内容", "付款说明", "交易内容", "购买项目", "项目名称",
        "店铺", "店铺名称", "店铺名", "门店", "门店名称", "商家", "商家名称", "商户", "商户名称", "收款方"
    )
    private val storeKeys = setOf("店铺", "店铺名称", "店铺名", "门店", "门店名称", "商家", "商家名称", "商户", "商户名称", "收款方")
    private val genericNames = setOf(
        "商家", "店铺", "商户", "门店", "商品", "店铺名称", "商家名称", "门店名称", "商户名称", "店铺名", "商家名",
        "京东", "京东商城", "京东支付", "京东秒送", "淘宝", "天猫", "拼多多", "美团", "美团外卖", "抖音", "饿了么",
        "完成", "支付成功", "付款成功", "返回商家", "返回首页", "查看订单", "查看店铺", "进店", "进店逛逛", "联系商家",
        "商家自配", "商家配送", "查看订单详情", "进入订单", "查看商家", "商品详情", "订单详情"
    )
    // 历史/订单列表页、失败/取消/退款状态、售后与聊天等不产生新消费。
    private val rejected = Regex("退款中|已退款|全额退款|部分退款|退款成功|撤销|待付款|支付失败|已取消|支付取消|付款取消|取消支付|付款失败|交易失败|未支付|已退回|支付处理中|交易关闭|待支付|聊天记录|订单列表|全部订单|历史订单|我的订单|交易记录|支付密码|验证码|收款成功|转账|申请售后|售后中|申请退款")
    private val sensitive = Regex("""\d{7,}|地址|手机号码|联系人|收件人|卡号|密码|验证码|https?://|@""")
    private val ids = setOf("订单号", "订单编号", "交易单号", "交易号", "支付单号", "支付订单号", "商户单号", "商家订单号")
    private val completion = setOf("完成", "查看订单", "返回首页", "返回商家", "查看订单详情", "进入订单", "查看商家")
    private val amountPattern = Regex("""(?:实付金额|实付款|实付|实际支付|付款金额|支付金额|支付|付款|合计|总计|订单金额|需支付)\s*[:：]?\s*[¥￥]?\s*((?:0|[1-9][0-9]*|[1-9][0-9]{0,2}(?:,[0-9]{3})+)(?:\.\d{1,2})?)(?![0-9.])""")
    private val branchShape = Regex("""[（(].{1,20}店[)）]$""")

    private fun values(lines: List<String>, keys: Set<String>) = lines.mapIndexedNotNull { i, raw ->
        val line = raw.trim()
        val key = line.substringBefore('：').substringBefore(':').trim()
        if (key !in keys) null
        else if (key == line) lines.getOrNull(i + 1)?.trim()?.takeIf(String::isNotEmpty)
        else line.drop(key.length).trimStart(' ', '：', ':').takeIf(String::isNotEmpty)
    }.distinct()

    /** 只接受看起来像“店名/商品名”的短文本，过滤状态词、标签、金额和隐私字段。 */
    private fun validName(value: String?): String? {
        val v = value?.trim() ?: return null
        if (v.length !in 2..28) return null
        if (v in genericNames || v in paidStates || v in successPageStates || v in completion || v in products || v in ids) return null
        if (!v.any(Char::isLetter)) return null
        if (sensitive.containsMatchIn(v)) return null
        if (listOf("支付", "付款", "实付", "优惠", "合计", "订单", "配送", "送达", "骑手", "¥", "￥", "元", "备注").any { it in v }) return null
        return v
    }

    /** 带标签的商品/店铺字段（保守版本，也供 PaymentNodeAdapter 收集描述行时使用）。 */
    fun product(lines: List<String>): String? =
        values(lines, products).mapNotNull(::validName).firstOrNull()

    /**
     * 消费内容：先看明确的店铺/商家标签，再看“进店/联系商家”等入口旁的店名，
     * 最后接受带门店括号或“店”字结尾的独立店名（外卖/到店订单常见形态），最后才是商品字段。
     */
    fun storeName(lines: List<String>): String? {
        values(lines, storeKeys).mapNotNull(::validName).firstOrNull()?.let { return it }
        val cues = setOf("进店", "进店逛逛", "查看店铺", "联系商家", "店铺", "商家", "查看商家")
        for ((i, line) in lines.withIndex()) {
            if (line.trim() !in cues) continue
            listOfNotNull(lines.getOrNull(i - 1), lines.getOrNull(i + 1)).forEach { candidate -> validName(candidate)?.let { return it } }
        }
        lines.mapNotNull { raw ->
            val v = validName(raw) ?: return@mapNotNull null
            if (branchShape.containsMatchIn(v) || (v.endsWith("店") && v.length in 3..24)) v else null
        }.firstOrNull()?.let { return it }
        return product(lines)
    }

    /**
     * 实付金额必须唯一：优先带标签的金额（字段或“实付¥26.80/实付款：26.80”这类内联写法），
     * 其次紧邻成功提示的币符金额，再其次同组唯一币符金额；出现两个不同的实付数字则拒绝。
     */
    fun amount(fields: ReceiptFields): Long? {
        val labelled = fields.amounts.mapNotNull { PaymentReceiptRules.parseMinor(it.trim()) }
        val inline = fields.visibleTokens.flatMap { line ->
            amountPattern.findAll(line).mapNotNull { PaymentReceiptRules.parseMinor(it.groupValues[1]) }.toList()
        }
        val all = (labelled + inline).filter { it > 0L }.distinct()
        if (all.size == 1) return all.single()
        if (all.isNotEmpty()) return null
        return fields.adjacentCurrencyAmount?.let { PaymentReceiptRules.parseMinor(it.trim()) }?.takeIf { it > 0L }
            ?: fields.singleCurrency?.let { PaymentReceiptRules.parseMinor(it.trim()) }?.takeIf { it > 0L }
    }

    fun match(pkg: String, fields: ReceiptFields, time: Long, visitId: String): ParsedPaymentSignal? {
        val brand = apps[pkg] ?: return null
        val source = PaymentSource.MERCHANT_APP
        val shopping = pkg in ShoppingReceipt.packages
        val tokens = fields.visibleTokens.flatMap {
            val line = it.trim()
            if (shopping) ShoppingReceipt.splitResult(line) ?: listOf(line) else listOf(line)
        }
        // HISTORY 说明页面标题/标签像“订单详情/账单详情”。这类页面只有在同时具备订单号、已支付状态、
        // 店铺/商品与唯一实付金额时才按“已支付订单页”接受；否则一律拒绝（既有负例：成功文案+订单详情 不记账）。
        val historyLike = fields.excluded && fields.exclusion == ReceiptExclusion.HISTORY
        if (fields.excluded && !historyLike) return null
        if (tokens.any(rejected::containsMatchIn)) return null
        val successTokens = tokens.count { it in successPageStates || (shopping && it in ShoppingReceipt.states) }
        if (shopping && tokens.any { Regex("待扣款|扣款失败|扣款中|待还款|还款成功|即将扣款|未付款|未扣款|预计扣款|退款完成|退款处理中").containsMatchIn(it) }) return null
        if (successTokens > 1) return null
        val paidTokens = tokens.count { it in paidStates }
        val detail = storeName(tokens)
        val id = values(tokens, ids).singleOrNull()?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,64}")) && it.any(Char::isDigit) }
        val amount = amount(fields.copy(visibleTokens = tokens)) ?: return null
        val strictSuccess = !historyLike && successTokens == 1 && !fields.multipleCurrencyNodes
        // 订单页：必须有订单号 + 已支付状态 + 店铺/商品，防止历史列表或详情页重复记账。
        val paidOrder = paidTokens >= 1 && id != null && detail != null
        if (!strictSuccess && !paidOrder) return null
        if (id == null && tokens.none { it in completion || (shopping && it in setOf("查看订单详情页", "查看拼单详情", "返回拼多多", "返回京东", "查看详情")) }) return null
        val reference = id?.let { PaymentReceiptRules.identityKey(source, "$pkg:$it") }
        val key = reference ?: PaymentReceiptRules.identityKey(source, "$pkg:$amount:$detail:${visitId}")
        return ParsedPaymentSignal("merchant-app-receipt", source.packageName, TransactionType.EXPENSE,
            amount, brand, key, time, reference = reference, product = detail)
    }

    /** 仅含固定词与计数的失败摘要，用于诊断“商户回执未通过”的具体卡点（不含页面原文）。 */
    fun describe(fields: ReceiptFields): String {
        val tokens = fields.visibleTokens.map { it.trim() }
        return buildString {
            append("状态词=").append(tokens.count { it in successPageStates })
            append("，已支付状态=").append(tokens.count { it in paidStates })
            append("，带标签金额=").append(fields.amounts.size)
            append("，内联实付=").append(tokens.count { amountPattern.containsMatchIn(it) })
            append("，店铺商品=").append(if (storeName(tokens) != null) "有" else "无")
            append("，单号=").append(if (values(tokens, ids).isNotEmpty()) "有" else "无")
            append("，完成入口=").append(if (tokens.any { it in completion }) "有" else "无")
        }
    }
}
