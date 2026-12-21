package com.foldledger.app.core.data

import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class ImportedRefundReference(val externalRef: String, val source: String, val ledger: String)

internal object ImportedRefunds {
    fun originalReference(row: TransactionEntity): ImportedRefundReference? =
        reference(row, row.externalRef, TransactionType.EXPENSE)

    fun refundReference(row: TransactionEntity): ImportedRefundReference? =
        reference(row, row.metadata()?.text("refund_of_ref"), TransactionType.INCOME)

    fun hasRefundMarker(row: TransactionEntity): Boolean = hasRefundMarkerJson(row.extraMetadataJson)

    fun hasRefundMarkerJson(raw: String?): Boolean = parseMetadata(raw)?.text("refund_of_ref") != null

    fun match(refunds: List<TransactionEntity>, originals: List<TransactionEntity>): List<Pair<TransactionEntity, TransactionEntity>> {
        val byReference = originals.mapNotNull { row -> originalReference(row)?.let { it to row } }
            .groupBy({ it.first }, { it.second })
        return refunds.mapNotNull { refund ->
            val reference = refundReference(refund) ?: return@mapNotNull null
            val original = byReference[reference]?.singleOrNull()?.takeIf {
                it.occurredAtEpochMs <= refund.occurredAtEpochMs && refund.externalRef != reference.externalRef
            } ?: return@mapNotNull null
            refund to original
        }
    }

    private fun reference(row: TransactionEntity, externalRef: String?, type: TransactionType): ImportedRefundReference? {
        if (externalRef.isNullOrBlank() || row.type != type || row.isDeleted || !row.includeInTotals || row.currencyCode != "CNY" ||
            row.amountMinor <= 0L || row.source != TransactionSource.IMPORT) return null
        val metadata = row.metadata() ?: return null
        return ImportedRefundReference(externalRef, metadata.text("source_app") ?: return null, metadata.text("ledger_book").orEmpty())
    }

    private fun TransactionEntity.metadata(): JsonObject? = parseMetadata(extraMetadataJson)

    private fun parseMetadata(json: String?): JsonObject? = json?.let { raw ->
        runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
}
