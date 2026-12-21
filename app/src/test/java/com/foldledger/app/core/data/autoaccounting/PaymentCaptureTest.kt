package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentCaptureTest {
    private val pkg = MerchantReceipts.apps.keys.first()
    private val all = PaymentSource.entries.toSet()
    private fun tree(vararg words: String) = PaymentPrivacy.Tree().also { tree ->
        words.forEachIndexed { i, word -> tree.add(i + 1, 0, "TextView", listOf(word), false) }
    }.finish()

    @Test fun fullAndRedactedNeverMix() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val store = PaymentSampleStore(File(dir,"private"))
        val time = System.currentTimeMillis()
        val h = SampleHeader("private",time,"TREE",listOf("淘宝"),"FAILED","支付完成",true,false,
            "test",PAYMENT_RULES,SAMPLE_FORMAT,"SIMULATOR")
        val order = "订单编号：1234567890123456789"
        val product = "测试商品长文本".repeat(60)
        val tree = PaymentPrivacy.Tree()
        tree.add(1,0,"TextView",listOf(order),false,OriginalNode(order,viewId="id/transaction"))
        tree.add(2,1,"TextView",listOf("商品名称："+product),false,OriginalNode(product))
        store.save(PaymentSample(h,listOf(SampleEvent(0,"TREE",pkg,nodes=tree.finish(),size=2,originalMerchant="星湖门店",
            original=OriginalEvent(body="付款成功，星湖门店订单#A23562456")))))
        for (full in listOf(true,false)) {
            val file = File(dir,"out.zip")
            store.export(file,"测试",full)
            ZipFile(file).use { zip ->
                val text = zip.getInputStream(zip.getEntry("samples.jsonl")).bufferedReader().use { it.readText() }
                listOf(order,product,"id/transaction","星湖门店","A23562456").forEach { assertEquals(full,text.contains(it)) }
                val sample = sampleJson.decodeFromString<PaymentSample>(text.trim())
                assertEquals(if (full) "FULL" else "REDACTED",sample.header.disclosure)
                assertEquals(1,sample.events.first().nodes.last().parent)
            }
        }
    }

    @Test fun rawEvidenceGuard() {
        val order = "交易单号：1234567890123456789"
        assertEquals(order,PaymentSnapshot.clean(order))
        assertEquals("1234567890123456789",PaymentSnapshot.clean("1234567890123456789","交易单号"))
        for (secret in listOf("6222 0212 3456 7890","138-0013-8000","密码123456","验证码：788612","交易密钥：hello","校验码","api_key=demo","密码键盘","聊天记录","地址：个人地址","账号：6222020111111111111"))
            assertNull(secret,PaymentSnapshot.clean(secret))
        val n = Notification().apply {
            extras = Bundle().apply {
                putCharSequence(Notification.EXTRA_TITLE,"微信支付")
                putCharSequence(Notification.EXTRA_TEXT,"支付完成，$order")
            }
        }
        assertEquals("支付完成，$order",PaymentSnapshot.notice(n,PaymentSource.WECHAT.packageName,1)?.body)
        n.extras.putCharSequence(Notification.EXTRA_TITLE,"好友聊天")
        assertNull(PaymentSnapshot.notice(n,PaymentSource.WECHAT.packageName,1))
        n.extras.putCharSequence(Notification.EXTRA_TITLE,"微信支付")
        n.extras.putCharSequence(Notification.EXTRA_TEXT,"支付完成 验证码123456")
        assertNull(PaymentSnapshot.notice(n,PaymentSource.WECHAT.packageName,1))
    }

    @Test fun rejectStatesWithoutBlockingActionLabels() {
        val ok = listOf("支付成功","实付金额：12.80","商品名称：可随时取消","退款说明","完成")
        fun match(tokens:List<String>) = MerchantReceipts.match(pkg,PaymentNodeAdapter.fromText(tokens),1L,"test")
        assertNotNull(match(ok))
        for (state in listOf("支付取消","付款失败","全额退款","部分退款","交易失败","支付处理中")) assertNull(match(ok+state))
        assertEquals("·",tree("支付成功后查看").single().words.single())
        assertEquals("交易详情",tree("交易详情").single().words.single())
        val chat = Notification().apply {
            category = Notification.CATEGORY_MESSAGE
            extras = Bundle().apply {
                putCharSequence(Notification.EXTRA_TITLE,"付款攻略")
                putCharSequence(Notification.EXTRA_TEXT,"支付成功，¥18.00")
            }
        }
        assertTrue(PaymentPrivacy.notice(chat,false,false).isEmpty())
    }

    @Test fun projectionIsBeforeBuffer() {
        val nodes = tree("支付成功","优惠：¥2.80","实付金额：¥12.80","收货地址：测试大街一号","商户：张三",
            "商品名称：个人定制礼物","订单号：abc123456789","完整账号：6222021234567890","13800138000","聊天内容","完成")
        val text = sampleJson.encodeToString(nodes)
        listOf("测试大街","张三","定制礼物","abc123","622202","138001","聊天内容").forEach { assertFalse(text.contains(it)) }
        assertTrue(text.contains("12.80") && text.contains("优惠"))
        assertTrue(tree("支付成功","付款密码：991231").isEmpty())
        val n = Notification().apply {
            extras = Bundle().apply { putCharSequence(Notification.EXTRA_TITLE, "微信支付")
                putCharSequence(Notification.EXTRA_TEXT, "支付成功，验证码 123456，实付金额：31.00元") }
        }
        assertTrue(PaymentPrivacy.notice(n,false,false).isEmpty())
        n.extras.putCharSequence(Notification.EXTRA_TEXT, "支付成功，实付金额：31.00元，地址和卡号 123456789")
        val projected = PaymentPrivacy.notice(n,false,true).toString()
        assertFalse(projected.contains("地址") || projected.contains("123456"))
        assertTrue(projected.contains("31.00"))
    }

    @Test fun windowsDeltaMissAndRevocation() = runTest {
        var ms = 1L
        val saved = mutableListOf<PaymentSample>()
        val capture = PaymentCapture(backgroundScope, { saved += it }, { ms })
        capture.event("STATE",pkg,trigger=true)
        capture.configure(all)
        capture.event("STATE","unrelated.app",trigger=true)
        assertTrue(saved.isEmpty())
        capture.event("old",pkg)
        ms += 1
        capture.event("ORDER",pkg)
        ms += 120000
        capture.event("TREE",pkg,ms,nodes=tree("支付成功","实付金额：12.80"),trigger=true)
        ms += 100
        repeat(10) { capture.event("TREE",pkg,120002,nodes=tree("支付成功","实付金额：13.80")) }
        capture.mark()
        ms += 29900
        capture.event("EXIT",pkg)
        ms++
        capture.event("LATE",pkg)
        val s = saved.last()
        assertTrue(s.header.complete)
        assertEquals("MISSED",s.header.status)
        assertEquals(-120000L,s.events.first().ms)
        assertEquals(30000L,s.events.last().ms)
        assertEquals(1,s.events.last { it.type == "TREE" }.nodes.size)
        assertEquals(10,s.events.last { it.type == "TREE" }.repeat)
        capture.event("STATE",pkg,ms,trigger=true)
        val count = saved.size
        capture.configure(emptySet())
        capture.finish(ms+31000)
        assertEquals(count,saved.size)
        assertFalse(capture.mark())
    }

    @Test fun sameAmountSeparateVisitsAndAssociation() = runTest {
        var ms = 500L
        val saved = mutableMapOf<String,PaymentSample>()
        val c = PaymentCapture(backgroundScope,{saved[it.header.id]=it},{ms})
        c.configure(all)
        repeat(2) {
            c.event("ORDER",pkg)
            c.event("TREE",pkg,ms,amount=1280,trigger=true)
            ms+=1000
            c.event("NOTICE",PaymentSource.WECHAT.packageName,ms,amount=1280,trigger=true)
            ms+=11000
        }
        c.finish(ms+31000)
        assertEquals(4,saved.size)
        assertTrue(saved.values.any { it.events.map { e -> e.pkg }.distinct().size == 2 })
        assertTrue(saved.values.all { it.header.platforms.size == 1 && it.header.complete })
    }

    @Test fun archiveBoundRetentionAndZip() = runBlocking {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val store = PaymentSampleStore(File(dir,"private"),3)
        val time = System.currentTimeMillis()
        repeat(6) {
            val h = SampleHeader("id$it",time+it,"TREE",listOf(if (it==1) "淘宝" else "京东"),
                if (it==0) "FAILED" else "RECOGNIZED","普通",true,false,"test",PAYMENT_RULES,SAMPLE_FORMAT,"SIMULATOR")
            store.save(PaymentSample(h,listOf(SampleEvent(0,"TREE"))))
        }
        val file = File(dir,"out.zip")
        store.export(file,"测试时间线")
        ZipFile(file).use { zip ->
            fun read(n:String) = zip.getInputStream(zip.getEntry(n)).bufferedReader().use { it.readText() }
            assertTrue(read("report.txt").contains("测试时间线"))
            assertTrue(read("coverage.tsv").contains("淘宝\t1"))
            assertTrue(read("anomalies.tsv").contains("id0"))
            assertEquals(3,read("samples.jsonl").trim().lines().size)
        }
        store.clear()
        assertEquals(0,store.stats.value.total)
        assertEquals(0L,store.stats.value.bytes)
    }

    @Test fun boundedBurst() = runTest {
        var ms = 0L
        var sample: PaymentSample? = null
        val c = PaymentCapture(backgroundScope,{sample=it},{ms})
        c.configure(all)
        val rows = Array(40) { when(it) { 0 -> "支付成功"; 1 -> "实付金额：¥12.30"; else -> "不可见个人内容" } }
        fun run(record:Boolean):Long {
            val start = System.nanoTime()
            PaymentNodeAdapter.fromText(rows.toList())
            if(record) c.event("TREE",pkg,++ms,nodes=tree(*rows))
            return System.nanoTime()-start
        }
        repeat(250) { run(true) }
        val base = LongArray(1200)
        val capture = LongArray(1200)
        for (i in base.indices) { base[i]=run(false); capture[i]=run(true) }
        c.mark()
        assertTrue(sample!!.header.clipped)
        assertEquals(minOf(PaymentCapture.LIMIT,PaymentCapture.MAX_NODES / rows.size + 1),sample!!.events.size)
        val result = listOf(base,capture).map { val v=it.sorted(); listOf(v[600],v[1140],v[1188]) }
        println("BILLIO_PERF_NS_40_NODES_P50_95_99=$result DELTA_BYTES=" +
            sampleJson.encodeToString(sample!!).toByteArray().size)
    }
}
