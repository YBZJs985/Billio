package com.foldledger.app.core.reimbursement

import java.math.BigDecimal
import java.util.Locale

internal val states = linkedMapOf(PENDING to "待报销", SUBMITTED to "已提交", PAID to "已报销")
internal val receipts = linkedMapOf("NONE" to "未标", "HAS_RECEIPT" to "有票", "NO_RECEIPT" to "无票")
internal fun Long.decimal() = BigDecimal.valueOf(this, 2).toPlainString()
internal fun Long.yuan() = "¥" + String.format(Locale.CHINA, "%,.2f", BigDecimal.valueOf(this, 2))
internal fun String.minor() = takeIf { it.matches(Regex("""\d{1,12}(\.\d{1,2})?""")) }
    ?.toBigDecimal()?.movePointRight(2)?.longValueExact()
internal fun List<ClaimLine>.sumClaims() = map { it.amount }.totalMinor()
private fun String.clean() = replace(Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]+"), " ").trim()
private fun String.cell() = clean().let { if (it.firstOrNull() in listOf('=', '+', '-', '@', '"')) "'$it" else it }

internal fun claimExport(lines: List<ClaimLine>, project: ClaimProject?, subtotals: Boolean, status: Boolean,
    table: Boolean = false): String = buildString {
    val sorted = lines.sortedBy { it.bill.occurredAtEpochMs }
    val groups = sorted.groupBy { it.category.name }.toList().sortedByDescending { it.second.sumClaims() }
    val label = states[sorted.map { it.record.status }.distinct().singleOrNull()].orEmpty()
    if (table) appendLine("日期\t项目\t报销类别\t内容\t实付金额\t实报金额\t自费差额\t状态\t票据\t备注")
    else {
        append("【${project?.name?.clean() ?: "全部项目"} · 报销清单】")
        if (status) append(label)
        append(" ${sorted.size} 笔 · 合计 ${sorted.sumClaims().yuan()}")
        project?.target?.takeIf { it.isNotBlank() }?.let { append("（结算对象：${it.clean()}）") }
        appendLine()
        if (subtotals) appendLine(groups.joinToString(" · ", "▸ 分类小计：") { "${it.first.clean()} ${it.second.sumClaims().yuan()}" })
        appendLine()
    }
    sorted.forEach { line ->
        val row = line.record
        val name = line.project?.name ?: "无项目"
        val paid = row.status == PAID
        val state = if (status) states.getValue(row.status) else ""
        val receipt = receipts.getValue(row.receipt)
        if (table) {
            appendLine(listOf(line.date.toString(), name, line.category.name, line.title, line.cost.decimal(),
                if (paid) line.amount.decimal() else "", if (paid) line.own.decimal() else "",
                state, receipt, row.note.ifBlank { line.bill.note }).joinToString("\t") { it.cell() })
        } else {
            append(line.date.toString().takeLast(5).replace('-', '/'))
            if (project == null) append(" ${name.clean()}")
            append(" ${line.category.name.clean()} ${line.amount.yuan()} ${line.title.clean()}")
            if (row.receipt != "NONE") append(" [$receipt]")
            if (state != label && state.isNotBlank()) append(" [$state]")
            if (row.note.isNotBlank()) append("（备注：${row.note.clean()}）")
            appendLine()
        }
    }
}.trimEnd('\n')
