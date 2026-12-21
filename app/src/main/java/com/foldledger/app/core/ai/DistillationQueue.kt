package com.foldledger.app.core.ai

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Closed alphabet. Never persist the input, guessed noun, response or arbitrary token text. */
internal object PatternMask {
    private val literals = ("吃 吃了 喝 买 买了 花 花了 消费 支出 收入 记 记账 借给 借了 还了 欠 未结 结了 订阅 续费 退 退了 退款 " +
        "撤销 删除 改成 垫付 查 查询 啥 什么 几次 多少 多少钱 明细 平均 最贵 哪天 统计 谁欠我").split(" ").toSet()
    private val allowed = literals + setOf("<DATE>","<NUM>","<PERSON>","<MERCHANT>","<ITEM>","<CATEGORY>",
        "<SUB>","<CHAT>","<TEXT>","<ACTION>","<STAT>")
    fun valid(pattern:String) = pattern.length in 1..3200 && pattern.split(' ').all { it in allowed }
    fun render(tagged:Tagged):String {
        val tokens = mutableListOf<String>()
        for (span in tagged.spans) {
            val token=when(span.slot) {
                Slot.NOISE -> continue
                Slot.TIME_FINE,Slot.TIME_COARSE -> "<DATE>"
                Slot.AMOUNT -> "<NUM>"
                Slot.MERCHANT -> "<MERCHANT>"
                Slot.COUNTERPARTY -> "<PERSON>"
                Slot.CATEGORY -> "<CATEGORY>"
                Slot.ITEM -> "<ITEM>"
                Slot.SUBSCRIPTION -> "<SUB>"
                Slot.CHITCHAT -> "<CHAT>"
                Slot.ACTION -> span.text.takeIf(literals::contains) ?: "<ACTION>"
                Slot.QUERY_STAT -> span.text.takeIf(literals::contains) ?: "<STAT>"
                null -> if (span.text.any(Char::isDigit)) "<NUM>" else "<TEXT>"
            }
            if (token!="<TEXT>" || tokens.lastOrNull()!=token) tokens.add(token)
        }
        return tokens.joinToString(" ").ifEmpty { "<TEXT>" }
    }
}

@Serializable internal data class OfflineSample(val normalizedPattern:String, val source:String,
    val label:IntentClass, val timestamp:Long, val reviewed:Boolean=false) {
    init {
        require(PatternMask.valid(normalizedPattern))
        require(source=="local_unknown" || source=="cloud_rescued")
    }
    fun line() = Json.encodeToString(this)
}

@Serializable internal data class SampleState(val enabled:Boolean=true,val rows:List<OfflineSample> = emptyList()) {
    fun preview() = rows.joinToString("\n") { it.line() }
}

/** The store lives in noBackupFilesDir. All access is serialized and dispatched off the UI thread. */
internal class DistillationQueue(private val file:File) {
    @Synchronized fun read(): SampleState = if (!file.exists()) SampleState()
        else Json.decodeFromString<SampleState>(file.readText())

    private fun save(state:SampleState):SampleState {
        // Same-directory atomic replacement, as in PaymentSampleStore. A failed rename must be observable.
        val tmp=File(file.parentFile,file.name+".tmp")
        try {
            tmp.outputStream().use {
                it.write(Json.encodeToString(state).encodeToByteArray())
                it.fd.sync()
            }
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
        return state
    }
    @Synchronized fun enabled(value:Boolean)=save(read().copy(enabled=value))
    @Synchronized fun clear()=save(read().copy(rows=emptyList()))
    @Synchronized fun review(index:Int, expected:OfflineSample, label:IntentClass):SampleState {
        val state=read()
        check(state.rows.getOrNull(index)==expected)
        val next=state.rows.toMutableList()
        next[index]=expected.copy(label=label,reviewed=true)
        return save(state.copy(rows=next))
    }
    @Synchronized fun add(tagged:Tagged, label:IntentClass, now:Long) {
        val state=read()
        if (!state.enabled) return
        val sample=OfflineSample(PatternMask.render(tagged),
            if (label==IntentClass.UNKNOWN) "local_unknown" else "cloud_rescued",label,now)
        save(state.copy(rows=(state.rows.takeLast(199)+sample)))
    }
}
