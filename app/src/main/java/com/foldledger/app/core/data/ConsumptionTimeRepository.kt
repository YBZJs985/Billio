package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.ReportRange
import com.foldledger.app.core.model.TransactionType
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal data class ConsumptionTimeBill(val source: TransactionEntity, val netMinor: Long?, val profile: ConsumptionTimeProfile?)

internal class ConsumptionTimeRepository(private val db: FoldLedgerDatabase) {
    private val dao = db.consumptionTimeDao()
    private val refunds = RefundRepository(db)
    private val statistics = StatisticsReportRepository(db)

    val profile = dao.observe()

    suspend fun save(profile: ConsumptionTimeProfile) {
        require(profile.isValid()) { "填写有效月收入、1–31 个工作日和 1–1440 分钟的每日工作时间" }
        dao.save(profile)
    }

    fun report(range: ReportRange, today: LocalDate, zone: ZoneId) = statistics.observe(range, today, zone)

    fun observeBill(id: Long) = db.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs", "consumption_time_profile").map {
        db.withTransaction {
            val row = db.transactionDao().getById(id)?.takeIf { !it.isDeleted && it.type == TransactionType.EXPENSE }
                ?: return@withTransaction null
            val net = if (row.includeInTotals && row.currencyCode == "CNY") refunds.read().netFor(row) else null
            ConsumptionTimeBill(row, net, dao.profile())
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)
}

internal fun ConsumptionTimeProfile.minutesFor(minor: Long): BigInteger {
    require(minor >= 0 && isValid())
    val income = monthlyIncomeMinor.toBigInteger()
    val workMinutes = (workDays * dailyMinutes).toBigInteger()
    return (minor.toBigInteger() * workMinutes + income / 2L.toBigInteger()) / income
}
