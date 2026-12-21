package com.foldledger.app.uilab

import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal val SampleMonth = YearMonth.of(2026, 8)
internal val SampleDay = SampleMonth.atDay(13)
internal val SampleZone = ZoneId.of("Asia/Shanghai")

internal enum class CompositionFixture(val label: String) {
    LONG_TAIL("常用与长尾"), EMPTY("零额"), SINGLE("单类"), EQUAL("近等份"), EXTREME("大额")
}

internal val SampleCategories = listOf(
    category(1, "餐饮", "dining"), category(2, "交通", "transport"),
    category(3, "软件订阅", "codex_3d"), category(4, "购物", "shopping"),
    category(5, "日用", "daily"), category(6, "影音娱乐", "movie"),
    category(7, "医疗与健康保障", "medical"), category(8, "学习与 Design Systems 参考书", "book"),
    category(9, "咖啡", "coffee", 1), category(10, "午餐", "meal", 1),
    category(11, "全职收入", "salary", type = TransactionType.INCOME)
).associateBy { it.id }

private fun category(id: Long, name: String, icon: String, parent: Long? = null,
    type: TransactionType = TransactionType.EXPENSE) = CategoryEntity(
    id = id, parentId = parent, type = type, name = name, iconKey = icon,
    colorToken = "default", createdAtEpochMs = 0L, updatedAtEpochMs = 0L
)

internal fun sampleBill(
    id: Long, cents: Long, category: Long = 1, sub: Long? = null, day: LocalDate = SampleDay,
    counted: Boolean = true, note: String = "样例账单", type: TransactionType = TransactionType.EXPENSE
): TransactionEntity {
    val time = day.atTime(12, 0).atZone(SampleZone).toInstant().toEpochMilli()
    return TransactionEntity(id = id, type = type, amountMinor = cents, occurredAtEpochMs = time,
        primaryCategoryId = category, subCategoryId = sub, note = note, includeInTotals = counted,
        createdAtEpochMs = time, updatedAtEpochMs = time)
}

internal val SampleBills = buildList {
    repeat(84) { index -> add(sampleBill(index + 1L, 410 + index * 17L, sub = when (index % 3) {
        0 -> 9L
        1 -> 10L
        else -> null
    }, day = SampleMonth.atDay(index % 22 + 1), note = if (index % 5 == 0) "工作日午餐" else "日常消费")) }
    add(sampleBill(101, 48000, 2))
    add(sampleBill(102, 27900, 3))
    add(sampleBill(103, 13200, 4))
    add(sampleBill(104, 6800, 5))
    add(sampleBill(105, 1850, 6))
    add(sampleBill(106, 910, 7))
    add(sampleBill(107, 7, 8))
    add(sampleBill(108, 70500, 6, counted = false, note = "不计入收支"))
    add(sampleBill(109, 1585000, 11, type = TransactionType.INCOME))
    add(sampleBill(110, 92000, 1, day = SampleDay.minusMonths(1)))
}

internal fun billsFor(fixture: CompositionFixture): List<TransactionEntity> = when (fixture) {
    CompositionFixture.LONG_TAIL -> SampleBills
    CompositionFixture.EMPTY -> listOf(sampleBill(1, 0), sampleBill(2, 1000, counted = false))
    CompositionFixture.SINGLE -> listOf(sampleBill(1, 15400, sub = 9))
    CompositionFixture.EQUAL -> listOf(sampleBill(1, 100000, sub = 9), sampleBill(2, 100100, 2))
    CompositionFixture.EXTREME -> listOf(sampleBill(1, Long.MAX_VALUE - 3400, sub = 9),
        sampleBill(2, 1200, 3), sampleBill(3, 7, 8))
}
