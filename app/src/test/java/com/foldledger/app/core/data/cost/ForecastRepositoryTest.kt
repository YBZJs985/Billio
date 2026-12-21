package com.foldledger.app.core.data.cost

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.foldledger.app.core.data.PreferencesRepository
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ForecastRepositoryTest {
    @Test fun includedImportedCreditsUseUnambiguousReferencesAndHistoricalRefundCap() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FoldLedgerDatabase::class.java).build()
        try {
            val income = database.categoryDao().insert(CategoryEntity(type = TransactionType.INCOME,
                name = "退款", iconKey = "refund", colorToken = "p01", createdAtEpochMs = 0, updatedAtEpochMs = 0))
            val expense = database.categoryDao().insert(CategoryEntity(type = TransactionType.EXPENSE,
                name = "餐饮", iconKey = "dining", colorToken = "p02", createdAtEpochMs = 0, updatedAtEpochMs = 0))
            fun transaction(date: String, amount: Long, ref: String, type: TransactionType,
                original: String? = null, book: String = "main", include: Boolean = true): TransactionEntity {
                val at = LocalDate.parse(date).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
                val metadata = """{"source_app":"通用表格","ledger_book":"$book"""" +
                    (original?.let { ""","refund_of_ref":"$it"""" } ?: "") + "}"
                return TransactionEntity(type = type, amountMinor = amount, occurredAtEpochMs = at,
                    primaryCategoryId = if (type == TransactionType.INCOME) income else expense, externalRef = ref,
                    extraMetadataJson = metadata, source = TransactionSource.IMPORT, includeInTotals = include,
                    createdAtEpochMs = at, updatedAtEpochMs = at)
            }
            database.transactionDao().insertAll(listOf(
                transaction("2020-07-20", 3000, "a", TransactionType.EXPENSE),
                transaction("2020-07-25", 2000, "already", TransactionType.INCOME, "a"),
                transaction("2020-12-02", 2500, "b", TransactionType.EXPENSE),
                transaction("2020-12-03", 2000, "refund", TransactionType.INCOME, "a"),
                transaction("2020-12-04", 2000, "unlinked", TransactionType.INCOME, "b", "other"),
                transaction("2020-12-05", 1000, "ignored", TransactionType.EXPENSE, include = false)
            ))
            val model = withTimeout(15_000) {
                ForecastRepository(database, PreferencesRepository(context)).observe(LocalDate.parse("2020-12-09"), ZoneOffset.UTC).first().result
            }
            assertEquals(1500L.exact(), model.current)
            assertEquals(expense, model.categories.single().category.primary)
        } finally {
            database.close()
        }
    }

    @Test fun gapRequiresEstablishedObservationsBeforeAndAfter() {
        val now = LocalDate.parse("2026-12-09")
        val category = ForecastCategory(1)
        val regular = (50L downTo 41L).map { offset ->
            ForecastExpense("earlier-$offset", now.minusDays(offset), 1800L, category)
        }
        val resumed = (7L downTo 1L).map { offset ->
            ForecastExpense("later-$offset", now.minusDays(offset), 1800L, category)
        }
        assertEquals(false, observedForecastGap(regular, now))
        assertEquals(true, observedForecastGap(regular + resumed, now))
    }
}
