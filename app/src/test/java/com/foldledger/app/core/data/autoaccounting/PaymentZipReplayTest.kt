package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.content.Context
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.model.TransactionType
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** ZIP only. Never use AppContainer, a file-backed database, or an installed package. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PaymentZipReplayTest {
    private val wallet = PaymentSource.WECHAT
    private fun source(pkg: String) = when {
        pkg == "lab.billio.wallet" -> wallet
        pkg in MerchantReceipts.apps -> PaymentSource.MERCHANT_APP
        BankNoticeParser.isBankNoticePackage(pkg) -> PaymentSource.BANK_CARD
        else -> PaymentSource.fromPackage(pkg)
    }

    private fun screen(e: SampleEvent, nodes: List<SafeNode>, now: Long): ParsedPaymentSignal? {
        val source = source(e.pkg) ?: return null
        val text = mutableListOf<String>()
        val groups = mutableListOf<Int>()
        var done = false
        val outgoing = e.outgoing?.let { WechatOutgoing.valueOf(it) }
        for (node in nodes) {
            val raw = node.original
            if (raw?.visible == false) continue
            val rows = if (raw == null) node.words else PaymentNodeAdapter.nodeLines(
                raw.text?.takeIf { it.length in 1..120 }?.trim()?.takeIf { it.isNotBlank() },
                raw.description?.takeIf { it.length in 1..48 }?.trim(),outgoing,text.lastOrNull())
            if (node.completion || (raw?.enabled == true && raw.clickable && "完成" in rows)) done = true
            text.addAll(rows)
            repeat(rows.size) { groups.add(node.parent) }
        }
        val fields = outgoing?.fields(text,done,groups) ?: PaymentNodeAdapter.fromText(text,done,groups)
        if (source == PaymentSource.MERCHANT_APP)
            return MerchantReceipts.match(e.pkg,fields,now,e.attempt.toString())
        val visit = ReceiptVisit(PaymentWindow(source,e.window ?: -1),e.attempt ?: 0,e.native,e.checkout,
            e.merchantFlow,e.returned,outgoing)
        return ScreenPaymentParser.parse(source,fields,null,visit,"replay",now,now)
    }

    private fun notice(e: SampleEvent, nodes: List<SafeNode>, now: Long): ParsedPaymentSignal? {
        val source = source(e.pkg) ?: return null
        val raw = e.original
        val title = raw?.title ?: nodes.firstOrNull { it.role == "title" }?.words?.joinToString("") ?: return null
        val body = raw?.body ?: raw?.bigText ?: raw?.summary ?: nodes.firstOrNull { it.role == "body" }?.words?.joinToString("") ?: return null
        if (source == PaymentSource.MERCHANT_APP) return null
        val posted = raw?.posted ?: now
        val n = Notification().apply {
            extras = Bundle().apply {
                putCharSequence(Notification.EXTRA_TITLE,title)
                putCharSequence(Notification.EXTRA_TEXT,body)
                raw?.bigText?.let { putCharSequence(Notification.EXTRA_BIG_TEXT,it) }
                raw?.summary?.let { putCharSequence(Notification.EXTRA_SUMMARY_TEXT,it) }
            }
            flags = raw?.flags ?: 0
            category = raw?.category
            this.`when` = raw?.created ?: (now - (e.delayMs ?: 0L))
        }
        if (source == PaymentSource.BANK_CARD) return BankNoticeParser.readNotification(e.pkg,n,posted,
            maxOf(now,posted),posted-1,true).second?.toSignal(e.seq,posted)
        val found = PaymentNoticeParser.read(source,n,posted,maxOf(now,posted),posted-1,true)
        if (found.amountMinor == null && !found.manualAmount) return null
        return ParsedPaymentSignal(source.name.lowercase() + "-notice-" + found.kind.ruleWord + "-v1",source.packageName,
            TransactionType.EXPENSE,found.amountMinor ?: 0,found.merchant,e.seq,now,manualAmount=found.manualAmount,
            reference=found.reference,product=found.product)
    }

    private data class DecisionInput(val time: Long, val prefix: String, val event: SampleEvent, val parsed: ParsedPaymentSignal?)
    private val inputs = linkedMapOf<String,DecisionInput>()
    private fun replay(sample: PaymentSample, write: (String) -> Unit) {
        val h = sample.header
        require(h.format == SAMPLE_FORMAT && sample.events.size <= PaymentCapture.LIMIT + 128 && h.id.matches(Regex("[a-zA-Z0-9-]{1,64}")))
        val signals = mutableMapOf<Pair<String,Long?>,ParsedPaymentSignal>()
        run {
            val cache = mutableMapOf<String,List<SafeNode>>()
            val decisions = sample.events.filter { it.type == "DECISION" }
            var frames = 0
            for (e in sample.events) {
                require(e.ms in -120000..30000)
                val now = h.time + e.ms
                val prefix = listOf(h.id,h.origin,h.status,e.ms,e.type,e.pkg).joinToString("\t")
                if (e.size != null) {
                    require(e.size in 0..512)
                    val old = cache[e.pkg].orEmpty()
                    val patches = e.nodes.associateBy { it.index }
                    val nodes = List(e.size) { i -> requireNotNull(patches[i+1] ?: old.getOrNull(i)) }
                    cache[e.pkg] = nodes
                    if (e.type == "ORDER_TREE") continue
                    val signal = if (e.type == "NOTICE") notice(e,nodes,now) else screen(e,nodes,now)
                    val amount = signal?.amountMinor
                    if (signal != null) signals[e.pkg to e.attempt] = signal
                    if (!e.focus && e.seq.isNotEmpty()) continue
                    val recorded = decisions.firstOrNull { it.pkg == e.pkg && it.attempt == e.attempt && it.ms >= e.ms }
                    val expect = recorded?.amount ?: e.amount
                    val comparison = when {
                        e.type == "RETURN" -> "CONTEXT"
                        e.type == "ORPHAN" -> "NO_GATE"
                        e.type == "NOTICE" && e.pkg in MerchantReceipts.apps -> "CONTEXT"
                        e.limited -> "INCOMPLETE"
                        expect != amount -> "DIFF"
                        recorded?.originalMerchant != null && recorded.originalMerchant != signal?.merchant -> "MERCHANT_DIFF"
                        recorded?.originalProduct != null && recorded.originalProduct != signal?.product -> "PRODUCT_DIFF"
                        amount == null -> "NO_MATCH"
                        signal != null && recorded?.rule != signal.ruleId -> "RULE_DIFF"
                        else -> "MATCH"
                    }
                    val result = listOf(expect,amount,comparison,signal?.ruleId,signal?.merchant != null,signal?.product != null)
                    write(prefix + "\t" + result.joinToString("\t"))
                    frames++
                }
                if (e.type != "DECISION") continue
                val candidate = signals[e.pkg to e.attempt]
                if (e.seq.isNotBlank() && (e.focus || inputs[e.seq] == null)) {
                    inputs[e.seq] = DecisionInput(now,prefix,e,candidate)
                }
            }
            if (frames == 0) write(listOf(h.id,h.origin,h.status,0,"NO_INPUT","","","","NO_INPUT","","","").joinToString("\t"))
        }
    }

    private suspend fun replayDecisions(write: (String) -> Unit) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx,FoldLedgerDatabase::class.java).build()
        val engine = PaymentRecognitionEngine(db,System::currentTimeMillis) { null to null }
        try {
            for ((now,prefix,e,parsed) in inputs.values.sortedBy { it.time }) {
                // The original identities are opaque equality tags. Amount, party, rule and direction
                // come from the re-parsed input. Never substitute a production decision on parse failure.
                val result = parsed?.let { engine.accept(it.copy(
                    dedupKey=e.identity ?: it.dedupKey,reference=e.reference,sessionKey=e.session,
                    verifiedFlow=e.verified,capturedAtEpochMs=now)).reason.name }
                val check = when {
                    result == null -> "NO_INPUT"
                    result != e.reason -> "DEDUP_DIFF"
                    else -> "MATCH"
                }
                write(prefix + "\t" + listOf(e.reason,result,check,parsed?.ruleId,"","").joinToString("\t"))
            }
        } finally { db.close() }
    }

    @Test fun replayArchive() = runBlocking {
        val input = System.getenv("BILLIO_SAMPLE_ZIP")
        val output = System.getenv("BILLIO_REPLAY_TSV")
        if (input.isNullOrEmpty() || output.isNullOrEmpty()) {
            // Ordinary CI exercises the same decoder and parser with a synthetic sample.
            val h = SampleHeader("ci",1800000000000,"TREE",listOf("京东"),"FAILED","测试",true,false,
                "test",PAYMENT_RULES,SAMPLE_FORMAT,"SIMULATOR")
            val nodes = listOf("支付成功","实付金额：¥12.80","商品名称：美式咖啡","查看订单")
                .mapIndexed { i, v -> SafeNode(i+1,0,"TextView",listOf(v)) }
            val event = SampleEvent(0,"TREE",MerchantReceipts.apps.keys.first(),nodes=nodes,size=nodes.size)
            val log = mutableListOf<String>()
            replay(PaymentSample(h,listOf(event,event.copy(ms=1,nodes=listOf(nodes[1].copy(words=listOf("实付金额：¥10.80"))))))){log.add(it)}
            check(log.size == 2 && "\t1280\t" in log[0] && "\t1080\t" in log[1])
            return@runBlocking
        }
        ZipFile(input).use { zip ->
            val data = requireNotNull(zip.getEntry("samples.jsonl"))
            require(data.size in 1L..(26L*1024*1024))
            File(output).bufferedWriter().use { out ->
                out.appendLine("id\torigin\tstatus\tms\ttype\tpkg\trecorded\treplayed\tcomparison\trule\tmerchant\tproduct")
                zip.getInputStream(data).bufferedReader().use { reader ->
                    var count = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        require(++count <= 400 && line.length <= 26 * 1024 * 1024)
                        replay(sampleJson.decodeFromString<PaymentSample>(line)) { out.appendLine(it) }
                    }
                }
                replayDecisions { out.appendLine(it) }
            }
        }
        Unit
    }
}
