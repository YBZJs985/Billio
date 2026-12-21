package com.foldledger.app.core.data.autoaccounting

import android.os.SystemClock
import com.foldledger.app.BuildConfig
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread ownership. Open windows share immutable frames with the bounded history. */
internal class PaymentCapture(
    private val scope: CoroutineScope,
    private val save: (PaymentSample) -> Unit,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis
) {
    private val runId = UUID.randomUUID().toString().take(12)
    private var serial = 0L
    private var expiry: Job? = null
    private val ring = ArrayDeque<SampleEvent>()
    private var cachedNodes = 0
    private val active = mutableListOf<Window>()
    private val recent = linkedMapOf<String, Long>()
    private var dropped = Long.MIN_VALUE
    private var timer: Job? = null
    var allowed = emptySet<PaymentSource>()
        private set
    private data class Window(
        val start: Long, val time: Long, val trigger: String, val events: MutableList<SampleEvent>,
        val id: String = UUID.randomUUID().toString(), val attempts: MutableSet<Pair<String,Long>> = mutableSetOf(),
        val packages: MutableSet<String> = mutableSetOf(), var status: String = "FAILED",
        var clipped: Boolean = false, val token: String?, var lastSaved: Long = -1L
    )

    fun configure(sources: Set<PaymentSource>) {
        if (allowed == sources) return
        reset()
        allowed = sources
    }
    fun reset() {
        expiry?.cancel()
        timer?.cancel()
        timer = null
        active.clear()
        ring.clear()
        cachedNodes = 0
        recent.clear()
        dropped = Long.MIN_VALUE
    }

    fun accepts(pkg: String) = when {
        pkg in MerchantReceipts.apps -> PaymentSource.MERCHANT_APP in allowed
        BankNoticeParser.isBankNoticePackage(pkg) -> PaymentSource.BANK_CARD in allowed
        else -> PaymentSource.fromPackage(pkg) in allowed
    }

    fun event(type: String, pkg: String = "", attempt: Long? = null, reason: String = "",
        page: String = "", window: Int? = null, nodes: List<SafeNode> = emptyList(),
        trigger: Boolean = false, visit: ReceiptVisit? = null, delayMs: Long? = null,
        amount: Long? = null, key: String? = null, original: OriginalEvent? = null,
        limited: Boolean = false) {
        if (allowed.isEmpty() || (pkg.isNotEmpty() && !accepts(pkg))) return
        append(SampleEvent(elapsed(), type, pkg, PaymentPrivacy.page(pkg, page), window, attempt, reason.take(190),
            nodes, if (nodes.isEmpty()) null else nodes.size, amount = amount?.takeIf { it in 0..9_999_999 },
            native = visit?.native == true, checkout = visit?.checkout == true, merchantFlow = visit?.merchantFlow == true,
            returned = visit?.verifiedReturn == true, outgoing = visit?.outgoing?.name, delayMs = delayMs, original = original, limited = limited),
            trigger, key)
    }

    fun recognition(signal: ParsedPaymentSignal, trace: DiagnosticTrace, decision: PaymentRecognitionEngine.Decision) {
        if (trace.origin != DiagnosticOrigin.LIVE || allowed.isEmpty()) return
        val pkg = trace.pkg ?: signal.sourcePackage
        if (!accepts(pkg)) return
        val e = SampleEvent(elapsed(), "DECISION", pkg, attempt = trace.attempt,
            reason = decision.reason.name, amount = signal.amountMinor.takeIf { it in 0..9_999_999 }, rule = signal.ruleId,
            merchant = PaymentPrivacy.party(signal.merchant), product = PaymentPrivacy.product(signal.product),
            originalMerchant = PaymentSnapshot.clean(signal.merchant), originalProduct = PaymentSnapshot.clean(signal.product),
            identity = PaymentPrivacy.alias(signal.dedupKey), reference = PaymentPrivacy.alias(signal.reference),
            session = PaymentPrivacy.alias(signal.sessionKey), via = signal.viaPackage, verified = signal.verifiedFlow)
        append(e, true, e.identity)
    }

    private fun evict(): SampleEvent {
        val event = ring.removeFirst()
        cachedNodes -= event.nodes.size
        return event
    }

    private fun append(input: SampleEvent, trigger: Boolean, key: String?) {
        val e = input.copy(seq = runId + "-" + ++serial)
        val now = e.ms
        finish(now)
        while (ring.isNotEmpty() && now - ring.first().ms > BEFORE) evict()
        val last = ring.lastOrNull()
        if (last != null && now - last.ms < 1500 && last.copy(ms = now, repeat = 1, seq = e.seq) == e) {
            val merged = last.copy(repeat = last.repeat + 1)
            ring[ring.lastIndex] = merged
            active.forEach { if (it.events.lastOrNull() === last) it.events[it.events.lastIndex] = merged }
            return
        }
        while (ring.size == LIMIT || cachedNodes + e.nodes.size > MAX_NODES) dropped = evict().ms
        cachedNodes += e.nodes.size
        ring.addLast(e)
        if (expiry?.isActive != true) expiry = scope.launch {
            while (ring.isNotEmpty()) {
                delay((ring.first().ms + BEFORE + 1 - elapsed()).coerceAtLeast(1))
                val cut = elapsed() - BEFORE
                while (ring.isNotEmpty() && ring.first().ms < cut) evict()
            }
        }
        active.forEach {
            if (it.events.size < LIMIT + 128) it.events.add(e)
            else {
                it.clipped = true
                if (e.type in setOf("DECISION","NOTICE","ERROR","RULE","MISSED","TREE")) {
                    val index = it.events.indexOfFirst { prior -> prior.type !in setOf("DECISION","NOTICE","ERROR","MISSED") && prior.ms != it.start }
                    if (index >= 0) { it.events.removeAt(index); it.events.add(e) }
                }
            }
        }
        if (!trigger) return
        val missed = e.type == "MISSED"
        val token = key ?: e.attempt?.let { e.pkg + ":" + it } ?: e.window?.let { e.pkg + ":" + it }
        val repeated = token != null && recent[token]?.let { now - it < BEFORE } == true
        if (token != null) {
            recent[token] = now
            if (recent.size > 128) recent.remove(recent.keys.first())
        }
        // A nearby payment from another app is context, never proof of identity.
        val match = active.lastOrNull { w ->
            (missed && w.status != "RECOGNIZED") ||
                (e.attempt != null && (e.pkg to e.attempt) in w.attempts) ||
                (token != null && token == w.token)
        }
        if (match == null && repeated) return
        val w = match ?: Window(now, wall(), e.type, ring.toMutableList(), clipped = dropped >= now - BEFORE, token = token).also {
            if (active.size >= 16) archive(active.removeAt(0), false)
            active += it
            schedule()
        }
        e.attempt?.let { w.attempts += e.pkg to it }
        if (e.pkg.isNotEmpty()) w.packages += e.pkg
        val previous = w.status
        if (missed) w.status = "MISSED"
        else if (w.status != "MISSED" && e.type == "DECISION" && e.reason != "INVALID" && (e.amount ?: 0) > 0)
            w.status = "RECOGNIZED"
        if (w.lastSaved < 0 || w.status != previous || now - w.lastSaved >= 1500) archive(w, false)
    }

    fun mark(): Boolean {
        if (allowed.isEmpty()) return false
        event("MISSED", trigger = true)
        return true
    }

    private fun schedule() {
        if (timer?.isActive == true) return
        timer = scope.launch {
            while (active.isNotEmpty()) {
                delay((active.first().start + AFTER + 1 - elapsed()).coerceAtLeast(1))
                finish(elapsed())
            }
        }
    }
    fun finish(now: Long) {
        while (active.isNotEmpty() && now - active.first().start > AFTER) archive(active.removeAt(0), true)
    }
    fun checkpoint() {
        finish(elapsed())
        active.forEach { archive(it, false) }
    }
    private fun archive(w: Window, complete: Boolean) {
        w.lastSaved = elapsed()
        fun focused(e: SampleEvent) = (e.attempt != null && (e.pkg to e.attempt) in w.attempts) ||
            (e.ms == w.start && e.type == w.trigger) || (w.status == "MISSED" && e.type == "MISSED" && e.ms >= w.start)
        val context = w.events.filter(::focused)
        val names = (w.packages + context.map { it.pkg }).mapNotNull(::platformName).distinct()
        val scene = context.asSequence().flatMap { it.nodes.asSequence() }.flatMap { it.words.asSequence() }
            .firstOrNull { it in PaymentPrivacy.outcomes } ?: context.firstNotNullOfOrNull { it.rule } ?: w.trigger
        if (w.events.any { it.limited }) w.clipped = true
        val header = SampleHeader(w.id, w.time, w.trigger, names, w.status, scene, complete && !w.clipped, w.clipped,
            BuildConfig.VERSION_NAME + "/" + BuildConfig.VERSION_CODE, PAYMENT_RULES, SAMPLE_FORMAT, sampleOrigin())
        // Deltas are relative to this package's last frame in this sample only.
        val previous = mutableMapOf<String, List<SafeNode>>()
        val events = w.events.map { e ->
            val base = if (e.size == null) null else previous.put(e.pkg, e.nodes)
            val changed = if (base == null) e.nodes else e.nodes.filterIndexed { i, node -> base.getOrNull(i) != node }
            e.copy(ms = e.ms - w.start, focus = focused(e), nodes = changed, attempt = e.attempt?.minus(w.start))
        }
        save(PaymentSample(header, events))
    }
    companion object {
        const val BEFORE = 120_000L
        const val AFTER = 30_000L
        const val LIMIT = 640
        const val MAX_NODES = 16_000
    }
}
