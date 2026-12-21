package com.foldledger.app.core.data.cost

import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.data.subscriptions.statusType
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.ScheduleFrequency
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate

internal data class ResolvedRunwayPayments(val payments: List<RunwayPayment>, val missing: List<FixedGroup>)

internal fun resolveRunwayPayments(today: LocalDate, config: RunwaySettings, groups: List<FixedGroup>,
    subscriptions: List<SubscriptionEntity>, schedule: List<RunwaySchedule>): ResolvedRunwayPayments {
    val byKey = config.fixed.associateBy { it.key }
    val subscriptionIds = subscriptions.map(SubscriptionEntity::id).toSet()
    val missing = groups.filter { group ->
        val plan = byKey[group.key]
        plan == null || (plan.subscriptionId != null && plan.subscriptionId !in subscriptionIds)
    }
    val byGroup = groups.associateBy(FixedGroup::key)
    val fixed = config.fixed.mapNotNull { plan ->
        val payment = plan.payment ?: return@mapNotNull null
        val due = LocalDate.ofEpochDay(payment.day)
        RunwaySchedule("fixed:" + plan.key, plan.title, payment.amount, due, PaymentKind.FIXED,
            byGroup[plan.key]?.iconKey, plan.cycle, plan.anchorDay ?: due.dayOfMonth, plan.customDays)
    }
    val single = config.planned?.let {
        RunwaySchedule("once", "计划大额支出", it.amount, LocalDate.ofEpochDay(it.day), PaymentKind.ONE_OFF)
    }
    return ResolvedRunwayPayments(RunwayEngine.payments(today, schedule + fixed + listOfNotNull(single)), missing)
}

internal fun subscriptionSchedules(
    subscriptions: List<SubscriptionEntity>, renewals: List<SubscriptionRenewalEntity>
): List<RunwaySchedule> {
    val bySubscription = renewals.groupBy(SubscriptionRenewalEntity::subscriptionId)
    return subscriptions.filter { it.statusType.scheduled && it.expectedMinor > 0 }.map { subscription ->
        val handled = bySubscription[subscription.id].orEmpty().filter { it.skipped || it.paidDay != null }
            .map { LocalDate.ofEpochDay(it.dueDay) }.toSet()
        RunwaySchedule("sub:" + subscription.id, subscription.name, subscription.expectedMinor,
            subscription.dueDate, PaymentKind.SUBSCRIPTION, subscription.iconKey, subscription.cycleType,
            subscription.anchorDay, subscription.customDays, handled)
    }
}

/**
 * 将已启用的支出类定时记账规则直接映射为生活续航与消费预测的固定付款计划。
 */
internal fun scheduledRuleSchedules(
    rules: List<ScheduledTransactionEntity>,
    categories: Map<Long, CategoryEntity>
): List<RunwaySchedule> = rules
    .filter { it.isEnabled && it.type == TransactionType.EXPENSE && it.amountMinor > 0L }
    .map { rule ->
        val due = LocalDate.ofEpochDay(rule.nextRunDay)
        val interval = rule.intervalValue.coerceAtLeast(1)
        val (cycle, customDays) = when (rule.frequencyType) {
            ScheduleFrequency.MONTHLY -> when (interval) {
                1 -> SubscriptionCycle.MONTH to null
                3 -> SubscriptionCycle.QUARTER to null
                6 -> SubscriptionCycle.HALF_YEAR to null
                12 -> SubscriptionCycle.YEAR to null
                else -> SubscriptionCycle.CUSTOM to (interval * 30)
            }
            ScheduleFrequency.YEARLY -> if (interval == 1) SubscriptionCycle.YEAR to null else SubscriptionCycle.CUSTOM to (interval * 365)
            ScheduleFrequency.WEEKLY -> if (interval == 1) SubscriptionCycle.WEEK to null else SubscriptionCycle.CUSTOM to (interval * 7)
            ScheduleFrequency.DAILY -> SubscriptionCycle.CUSTOM to interval
            ScheduleFrequency.CUSTOM_DAYS -> SubscriptionCycle.CUSTOM to interval
        }
        val category = categories[rule.subCategoryId] ?: categories[rule.primaryCategoryId]
        val safeAnchor = (rule.dayOfMonth ?: due.dayOfMonth).coerceIn(1, 31)
        RunwaySchedule(
            "sched:" + rule.id,
            rule.title.ifBlank { category?.name ?: "定时支出" },
            rule.amountMinor,
            due,
            PaymentKind.FIXED,
            category?.iconKey,
            cycle,
            safeAnchor,
            customDays
        )
    }

internal fun List<TransactionEntity>.runwayFixedGroups(categories: Map<Long, CategoryEntity>): List<FixedGroup> =
    map { row ->
        val category = categories[row.subCategoryId] ?: categories[row.primaryCategoryId]
        val identity = (row.merchant?.trim()?.takeIf(String::isNotEmpty) ?: row.note.trim()).take(350)
        val label = identity.ifBlank { category?.name ?: "固定支出" }.take(100)
        FixedGroup("${row.primaryCategoryId}/${row.subCategoryId}/$identity", label, category?.iconKey, row.amountMinor)
    }.distinctBy(FixedGroup::key)
