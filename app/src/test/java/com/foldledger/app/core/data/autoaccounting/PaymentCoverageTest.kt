package com.foldledger.app.core.data.autoaccounting

import com.foldledger.app.core.data.importer.*
import com.foldledger.app.core.database.dao.DedupTxProjection
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType
import org.junit.Assert.*
import org.junit.Test

class PaymentCoverageTest {
    private val expense = TransactionType.EXPENSE
    private val categories = listOf("购物/数码","娱乐/演出","交通/打车","餐饮/外卖","日用/快递",
        "生活缴费/话费","学习/软件","居住/住宿","医疗/买药","饮品/咖啡","交通/高铁","购物/服饰")
        .flatMap { it.split("/") }.distinct().mapIndexed { i, name ->
            val parent = mapOf("数码" to "购物","演出" to "娱乐","打车" to "交通","外卖" to "餐饮",
                "快递" to "日用","话费" to "生活缴费","软件" to "学习","住宿" to "居住","买药" to "医疗",
                "咖啡" to "饮品","高铁" to "交通","服饰" to "购物")[name]
            CategoryEntity(i+1L, parent?.let { listOf("购物","数码","娱乐","演出","交通","打车","餐饮","外卖","日用","快递",
                "生活缴费","话费","学习","软件","居住","住宿","医疗","买药","饮品","咖啡").indexOf(it)+1L },
                expense,name,"other","gray",createdAtEpochMs=0,updatedAtEpochMs=0)
        }

    @Test fun serviceOutranksMarketplace() {
        for ((content, child) in mapOf("淘宝耳机" to "数码","抖音运动鞋" to "服饰","美团药房" to "买药",
            "京东外卖" to "外卖","中国电信话费" to "话费","中国联通" to "话费","中国移动" to "话费",
            "荣耀云空间" to "软件","iCloud+" to "软件","闲鱼顺丰" to "快递","携程高铁" to "高铁",
            "飞猪全季酒店" to "住宿","华住会" to "住宿","大麦演唱会" to "演出","哈啰顺风车" to "打车",
            "滴滴" to "打车","美团瑞幸咖啡" to "咖啡","拼多多手机壳" to "数码","去哪儿酒店" to "住宿")) {
            val choice = PaymentCategoryClassifier.suggest(categories, null, PaymentKind.MERCHANT, content)
            val expected = categories.first { it.name == child }
            assertEquals(content, CategoryChoice(expected.parentId, expected.id), choice)
        }
    }

    @Test fun syntheticSuccessAndNegativeCasesForEveryPackage() {
        val lines = listOf("支付成功","实付金额：¥12.80","商品名称：蓝牙耳机","查看订单")
        fun parse(pkg:String, tokens:List<String>, visit:String="a") =
            MerchantReceipts.match(pkg,PaymentNodeAdapter.fromText(tokens),100000L,visit)
        assertTrue(MerchantReceipts.apps.size >= 30)
        for ((pkg, brand) in MerchantReceipts.apps) {
            val paid = requireNotNull(parse(pkg,lines))
            assertEquals(1280L,paid.amountMinor)
            assertEquals(brand,paid.merchant)
            assertEquals("蓝牙耳机",paid.product)
            assertEquals(paid.dedupKey,parse(pkg,lines)?.dedupKey)
            assertNotEquals(paid.dedupKey,parse(pkg,lines,"b")?.dedupKey)
            val identified = lines + "订单号：A202612160001"
            assertEquals(parse(pkg,identified)?.dedupKey,parse(pkg,identified,"b")?.dedupKey)
            for (bad in listOf("退款中","支付失败","待付款","订单详情","支付密码","实付金额：¥16.00")) {
                assertNull(bad,parse(pkg,lines+bad))
            }
            assertNull(parse(pkg,lines.drop(1)))
        }
        assertNull(parse("unknown",lines))
        assertNull(MerchantReceipts.product(listOf("商品名称：验证码123456")))
    }

    private fun read(text:String, db:List<DedupTxProjection> = emptyList()) =
        StatementImportEngine.parseAndAnalyzeFromProjections(text.toByteArray(),"test.csv",db,categories,emptySet())

    @Test fun wechatMetadataProductStatusAndDuplicates() {
        val first = "2026-12-16 09:01:00,商户消费,京东,蓝牙耳机,支出,¥18.50,支付成功,A001,/"
        val text = "微信支付账单明细\n合成数据\n交易时间,交易类型,交易对方,商品,收/支,金额(元),当前状态,交易单号,备注\n" +
            listOf(first, first, first.replace("支付成功","已退款"),first.replace("支付成功","交易关闭")).joinToString("\n")
        val analysis = read(text)
        assertEquals(2,analysis.candidates.size)
        val row = analysis.candidates.first()
        assertEquals("数码",row.rawSubCategory)
        assertEquals("蓝牙耳机 · 京东",row.note)
        assertEquals(DuplicateAction.KEEP,row.defaultAction)
        assertEquals(DuplicateAction.SKIP,analysis.candidates.last().defaultAction)
        val prior = DedupTxProjection(expense,1850,row.occurredAtEpochMs+65000,"银行卡",null,null)
        assertEquals(DuplicateAction.SKIP,read(text,listOf(prior)).candidates.first().defaultAction)
    }

    @Test fun packetStatusAndDirectionAreIndependentAndRepeatable() {
        val text = """交易时间,交易类型,交易对方,商品,收／支,金额(元),当前状态,交易单号
            2026-12-16 09:01:00,微信红包（单发）,甲,/,支出,8.88,支付成功,A1
            2026-12-16 09:02:00,微信红包,乙,/,收入,8.88,已存入零钱,A2
            2026-12-16 09:03:00,微信红包,乙,/,支出,8.88,已存入零钱,A3
            2026-12-16 09:04:00,微信红包,乙,/,收入,8.88,已退回,A4
            2026-12-16 09:05:00,转账,乙,/,支出,8.88,对方已收钱,A5
            2026-12-16 09:06:00,转账,乙,/,支出,8.88,等待对方确认收钱,A6
            2026-12-16 09:07:00,微信红包,乙,/,支出,8.88,待领取,A7
            2026-12-16 09:08:00,优惠红包,乙,/,收入,8.88,交易成功,A8"""
        val result=read(text)
        assertEquals(listOf(expense,TransactionType.INCOME),result.candidates.map { it.type })
        assertTrue(result.candidates.all { "红包" in it.note })
        assertEquals(6,result.issues.size)
        val retry=StatementImportEngine.parseAndAnalyzeFromProjections(text.toByteArray(),"again.csv",emptyList(),
            categories,setOf(result.fileSha256),deletedRefs=setOf("A2"))
        assertEquals(listOf(DuplicateAction.KEEP,DuplicateAction.SKIP),retry.candidates.map { it.defaultAction })
    }

    @Test fun bankDirectionAndMissingReference() {
        val bank = read("交易日期,交易类型,交易金额\n2026-12-12,支出,39.5")
        assertEquals(expense,bank.candidates.single().type)
        assertTrue(read("交易日期,交易金额,摘要\n2026-12-12,39.5,购物").candidates.isEmpty())
        val head = "交易时间,交易类型,交易对方,商品,收/支,金额(元),当前状态,交易单号\n"
        val line = "2026-12-16 09:01:00,商户消费,甲,餐费,支出,18.50,支付成功,"
        for (refs in listOf(listOf("","A","B"),listOf("A","","B"))) {
            val rows=read(head+refs.joinToString("\n") { line+it }).candidates
            assertEquals(setOf("A","B"),rows.filter { it.defaultAction==DuplicateAction.KEEP }.map { it.externalRef }.toSet())
        }
    }

    @Test fun excelBinaryTailsAreNotFractionalCentPayments() {
        assertEquals(888L,StatementImportEngine.parseYuanSignedToMinor("8.880000000000001",true))
        assertEquals(-888L,StatementImportEngine.parseYuanSignedToMinor("-8.879999999999999",true))
        assertNull(StatementImportEngine.parseYuanSignedToMinor("8.880000000000001"))
        for (s in listOf("8.881","8.885","8.8799","8.8800001","1E10000000"))
            assertNull(s,StatementImportEngine.parseYuanSignedToMinor(s,true))
    }

    @Test fun alipayAndBank() {
        val ali = read("交易时间,交易分类,交易对方,商品说明,收/支,金额,交易状态,交易订单号\n2026-12-16 09:05:10,购物,美团,药房买药,支出,19.20,交易成功,TX001")
        assertEquals("买药",ali.candidates.single().rawSubCategory)
        val bank = read("银行流水\n交易日期,交易时间,借方发生额,贷方发生额,对方户名,摘要\n20261216,120002,23.00,0,顺丰,快递\n20261216,120010,23.00,0,顺丰,寄件\n20261216,121000,0,10.00,合成公司,工资")
        assertEquals(3,bank.candidates.size)
        assertEquals("快递",bank.candidates.first().rawSubCategory)
        assertEquals(DuplicateAction.SKIP,bank.candidates[1].defaultAction)
        assertEquals(TransactionType.INCOME,bank.candidates.last().type)
    }
}
