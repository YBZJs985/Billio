package com.foldledger.app.core.data.autoaccounting

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

internal data class SampleStats(
    val total: Int = 0, val success: Int = 0, val failed: Int = 0, val missed: Int = 0,
    val bytes: Long = 0, val latest: Long = 0, val coverage: Map<String, Int> = emptyMap(),
    val error: Boolean = false
)

/** One serialized I/O lane for index rebuild, save, prune, purge and ZIP snapshots. */
internal class PaymentSampleStore(private val dir: File, private val limit: Int = 400,
    private val maxBytes: Long = 24L * 1024 * 1024) {
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val index = mutableMapOf<File, SampleHeader>()
    private val mutable = MutableStateFlow(SampleStats())
    val stats = mutable.asStateFlow()
    private var fault = false

    init {
        scope.launch {
            runCatching {
                dir.listFiles()?.forEach { file ->
                    if (file.extension == "tmp") file.delete()
                    if (file.extension == "sample") runCatching {
                        index[file] = file.bufferedReader().use { sampleJson.decodeFromString<SampleHeader>(it.readLine()) }
                    }.onFailure { fault = true }
                }
                prune()
            }.onFailure { fault = true }
            publish()
        }
    }

    private fun publish() {
        val rows = index.values
        mutable.value = SampleStats(rows.size, rows.count { it.status == "RECOGNIZED" },
            rows.count { it.status == "FAILED" }, rows.count { it.status == "MISSED" },
            index.keys.sumOf { it.length() }, rows.maxOfOrNull { it.time } ?: 0,
            rows.flatMap { it.platforms }.groupingBy { it }.eachCount().toSortedMap(), fault)
    }

    private val pending = linkedMapOf<String, PaymentSample>()
    fun save(snapshot: PaymentSample) {
        val id = snapshot.header.id
        synchronized(pending) {
            if (id in pending) {
                pending[id] = snapshot
                return
            }
            if (pending.size >= 20) {
                mutable.value = mutable.value.copy(error = true)
                return
            }
            pending[id] = snapshot
        }
        scope.launch {
            val sample = synchronized(pending) { pending.remove(id) } ?: return@launch
            val header = sample.header
            val file = File(dir, header.id + ".sample")
            val tmp = File(dir, header.id + ".tmp")
            runCatching {
                check(dir.isDirectory || dir.mkdirs())
                tmp.bufferedWriter().use {
                    it.appendLine(sampleJson.encodeToString(header))
                    it.appendLine(sampleJson.encodeToString(sample))
                }
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                index[file] = header
                prune()
            }.onFailure { fault = true; tmp.delete() }
            publish()
        }
    }

    private fun prune() {
        val cutoff = System.currentTimeMillis() - 90L * 86_400_000
        fun discard(file: File) {
            check(file.delete() || !file.exists())
            index.remove(file)
        }
        index.filterValues { it.time < cutoff }.keys.forEach(::discard)
        var bytes = index.keys.sumOf { it.length() }
        while (index.size > limit || bytes > maxBytes) {
            val counts = index.values.flatMap { it.platforms }.groupingBy { it }.eachCount()
            val scenes = index.values.groupingBy { it.scene }.eachCount()
            val victim = index.entries.minWithOrNull(compareBy<Map.Entry<File, SampleHeader>> {
                val h = it.value
                (if (h.platforms.any { name -> counts[name] == 1 }) 12 else 0) +
                    (if (scenes[h.scene] == 1) 5 else 0) +
                    (when (h.status) { "MISSED" -> 6; "FAILED" -> 3; else -> 0 })
            }.thenBy { it.value.time }) ?: break
            bytes -= victim.key.length()
            discard(victim.key)
        }
    }

    suspend fun clear() = withContext(io) {
        dir.listFiles()?.filter { it.extension in setOf("tmp","sample") }?.forEach { check(it.delete()) }
        index.clear()
        fault = false
        publish()
    }

    suspend fun export(file: File, report: String, full: Boolean = false) = withContext(io) {
        prune()
        publish()
        val rows = index.entries.sortedBy { it.value.time }
        val summary = stats.value
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun text(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            text("report.txt", buildString {
                appendLine(if (full) "完整诊断数据 · 包含个人交易信息" else "脱敏诊断数据")
                appendLine("Billio · " + sampleOrigin() + " · 规则 " + PAYMENT_RULES + " · 格式 " + SAMPLE_FORMAT)
                appendLine("现场样本 " + summary.total + "，识别成功 " + summary.success + "，未识别 " + summary.failed +
                    "，疑似漏记 " + summary.missed + "。取消、退款等正常拒绝也计入未识别。")
                appendLine("未收齐后窗 " + rows.count { !it.value.complete } + "，容量截断 " + rows.count { it.value.clipped })
                if (fault) appendLine("部分本地样本读写失败")
                appendLine(report)
            })
            text("coverage.tsv", "平台\t样本数\n" + (MerchantReceipts.apps.values + listOf("微信支付","支付宝","银行卡通知"))
                .distinct().joinToString("\n") { it + "\t" + (summary.coverage[it] ?: 0) })
            zip.putNextEntry(ZipEntry("samples.jsonl"))
            val issues = StringBuilder("样本\t平台\t状态\t场景\t最后线索\n")
            rows.forEach { (path, h) ->
                val line = path.bufferedReader().use { it.readLine(); requireNotNull(it.readLine()) }
                val sample = sampleJson.decodeFromString<PaymentSample>(line).forExport(full)
                zip.write((sampleJson.encodeToString(sample) + "\n").toByteArray())
                val clue = sample.events.lastOrNull { it.focus && it.reason.isNotBlank() &&
                    it.type in setOf("RULE","NODES","DECISION","ERROR","NOTICE","AMOUNT","SUCCESS","TREE","PAGE") }
                if (h.status != "RECOGNIZED" || h.clipped || !h.complete || sample.events.any {
                        it.focus && (it.type == "ERROR" || it.reason == "REVIEW") })
                    issues.appendLine(listOf(h.id,h.platforms.joinToString(),h.status,h.scene,
                        clue?.reason.orEmpty().lineSequence().first()).joinToString("\t"))
            }
            zip.closeEntry()
            text("anomalies.tsv", issues.toString())
        }
    }
}
