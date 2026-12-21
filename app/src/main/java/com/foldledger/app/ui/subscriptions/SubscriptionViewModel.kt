package com.foldledger.app.ui.subscriptions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.subscriptions.RenewalRequest
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCycle
import com.foldledger.app.core.data.subscriptions.SubscriptionRepository
import com.foldledger.app.core.data.subscriptions.SubscriptionStatus
import com.foldledger.app.core.data.subscriptions.cycleType
import com.foldledger.app.core.data.subscriptions.dueDate
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.ui.components.FeedbackCue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal const val SUBSCRIPTIONS_TAB = 3

internal data class SubscriptionEditor(
    val original: SubscriptionEntity,
    val suggestedPayment: TransactionEntity? = null,
    val sessionId: String = java.util.UUID.randomUUID().toString()
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class SubscriptionViewModel(
    private val repository: SubscriptionRepository,
    val brandRegistry: SubscriptionBrandRegistry,
    val customImageStore: SubscriptionCustomImageStore,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val selected = saved.getStateFlow<Long?>("subscription_selection", null)
    val selectedId = selected
    private val currentDate = MutableStateFlow(LocalDate.now())
    val day = currentDate.asStateFlow()
    val subscriptions = repository.subscriptions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val brandUsage = repository.brandUsage.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val costs = currentDate.flatMapLatest { repository.costs(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val history = selected.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.history(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val feedbackEvents = MutableSharedFlow<FeedbackCue>(extraBufferCapacity = 4)
    val feedbackCue = feedbackEvents.asSharedFlow()

    private val editor = MutableStateFlow<SubscriptionEditor?>(null)
    val editing = editor.asStateFlow()
    private val draftStash = MutableStateFlow<SubscriptionEntity?>(null)
    val stashedDraft = draftStash.asStateFlow()
    private val saving = MutableStateFlow(false)
    val busy = saving.asStateFlow()
    private val error = MutableStateFlow<String?>(null)
    val issue = error.asStateFlow()

    fun refreshDay() { currentDate.value = LocalDate.now() }

    fun select(id: Long?) {
        saved["subscription_selection"] = id
        clearError()
    }

    suspend fun openNotification(key: String) { select(repository.idForNotificationKey(key)) }

    fun new(primaryId: Long?) {
        clearError()
        editor.value = SubscriptionEditor(blank(primaryId))
    }

    fun edit(row: SubscriptionEntity) {
        clearError()
        editor.value = SubscriptionEditor(row)
    }

    fun fromBill(id: Long) = execute {
        val bill = requireNotNull(repository.fromTransaction(id)) { "此账单无法创建订阅" }
        val date = Instant.ofEpochMilli(bill.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val name = bill.merchant?.takeIf { it.isNotBlank() } ?: bill.note
        editor.value = SubscriptionEditor(
            blank(bill.primaryCategoryId).copy(
                name = name.take(80),
                expectedMinor = bill.amountMinor,
                subCategoryId = bill.subCategoryId,
                startDay = date.toEpochDay(),
                nextDueDay = date.plusMonths(1).toEpochDay(),
                anchorDay = date.dayOfMonth,
                note = bill.note.take(500)
            ), bill
        )
    }

    fun stashDraft(entity: SubscriptionEntity) {
        draftStash.value = entity
    }

    fun clearStashedDraft() {
        draftStash.value = null
    }

    fun dismissEditor() {
        if (saving.value) return
        editor.value = null
        clearError()
    }

    private fun protectedImageIds(extra: Set<String> = emptySet()): Set<String> = buildSet {
        addAll(extra)
        draftStash.value?.customImageId?.takeIf { it.isNotBlank() }?.let(::add)
        editor.value?.original?.customImageId?.takeIf { it.isNotBlank() }?.let(::add)
    }

    fun save(row: SubscriptionEntity, keepImageIds: Set<String> = emptySet()) {
        val draft = editor.value ?: return
        val protected = protectedImageIds(keepImageIds)
        execute {
            val id = repository.save(
                value = row,
                previousDueDay = draft.original.nextDueDay,
                firstPaymentId = draft.suggestedPayment?.id,
                keepImageIds = protected
            )
            if (row.id == 0L) draftStash.value = null
            editor.value = null
            select(id)
            feedbackEvents.tryEmit(FeedbackCue.Saved)
        }
    }

    fun toggleBrandPin(brandId: String) {
        viewModelScope.launch {
            runCatching { repository.toggleBrandPin(brandId) }
        }
    }

    suspend fun suggestedAmountMinor(brandId: String): Long? =
        repository.suggestedAmountMinorForBrand(brandId)

    fun updateStatus(row: SubscriptionEntity, target: SubscriptionStatus, done: () -> Unit = {}) = execute {
        repository.save(
            value = row.copy(status = target.name),
            previousDueDay = row.nextDueDay,
            keepImageIds = protectedImageIds()
        )
        feedbackEvents.tryEmit(FeedbackCue.Tick)
        done()
    }

    fun renew(request: RenewalRequest, done: () -> Unit) = execute {
        repository.renew(request)
        feedbackEvents.tryEmit(FeedbackCue.Saved)
        done()
    }

    fun skip(row: SubscriptionEntity, done: () -> Unit) = execute {
        repository.skip(row.id, row.dueDate)
        feedbackEvents.tryEmit(FeedbackCue.Tick)
        done()
    }

    fun delete(row: SubscriptionEntity, done: () -> Unit) = execute {
        repository.delete(row.id, keepImageIds = protectedImageIds())
        select(null)
        feedbackEvents.tryEmit(FeedbackCue.Tick)
        done()
    }

    fun linkable(query: String) = repository.linkableTransactions(query)
    fun clearError() { error.value = null }

    private fun execute(block: suspend () -> Unit) {
        if (saving.value) return
        saving.value = true
        clearError()
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error.value = failure.message ?: "无法完成订阅操作"
            } finally {
                saving.value = false
            }
        }
    }

    private fun blank(primaryId: Long?): SubscriptionEntity {
        val start = currentDate.value
        return SubscriptionEntity(name = "", iconKey = "membership", themeKey = "sand",
            expectedMinor = 0, primaryCategoryId = primaryId, subCategoryId = null,
            startDay = start.toEpochDay(), nextDueDay = start.plusMonths(1).toEpochDay(), anchorDay = start.dayOfMonth,
            cycle = SubscriptionCycle.MONTH.name, customDays = null, autoRenew = false,
            reminderDays = "3,1", reminderMinute = 9 * 60, note = "", status = SubscriptionStatus.ACTIVE.name)
    }
}
