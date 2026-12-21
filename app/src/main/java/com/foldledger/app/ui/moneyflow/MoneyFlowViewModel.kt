package com.foldledger.app.ui.moneyflow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.foldledger.app.core.data.moneyflow.AllocationDraft
import com.foldledger.app.core.data.moneyflow.MoneyFlowDeleteImpact
import com.foldledger.app.core.data.moneyflow.MoneyFlowFilter
import com.foldledger.app.core.data.moneyflow.MoneyFlowOverviewSnapshot
import com.foldledger.app.core.data.moneyflow.MoneyFlowRepository
import com.foldledger.app.core.data.moneyflow.MoneyFlowScope
import com.foldledger.app.core.data.moneyflow.MoneyFlowSort
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.ui.components.FeedbackCue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
internal class MoneyFlowViewModel(
    private val repository: MoneyFlowRepository
) : ViewModel() {

    private val todayFlow = MutableStateFlow(LocalDate.now())

    val snapshot: StateFlow<MoneyFlowOverviewSnapshot?> = todayFlow
        .flatMapLatest { day -> repository.observeOverview { day } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private val _scope = MutableStateFlow(MoneyFlowScope.ALL)
    val scope: StateFlow<MoneyFlowScope> = _scope.asStateFlow()

    private val _filter = MutableStateFlow(MoneyFlowFilter.ALL)
    val filter: StateFlow<MoneyFlowFilter> = _filter.asStateFlow()

    private val _sort = MutableStateFlow(MoneyFlowSort.AMOUNT_DESC)
    val sort: StateFlow<MoneyFlowSort> = _sort.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedContactId = MutableStateFlow<Long?>(null)
    val selectedContactId: StateFlow<Long?> = _selectedContactId.asStateFlow()

    private val _notice = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val notice = _notice.asSharedFlow()

    private val _feedbackCue = MutableSharedFlow<FeedbackCue>(extraBufferCapacity = 8)
    val feedbackCue = _feedbackCue.asSharedFlow()

    fun refreshDay() {
        val now = LocalDate.now()
        if (todayFlow.value != now) todayFlow.value = now
    }

    fun selectScope(value: MoneyFlowScope) {
        _scope.value = value
        // 切换模块作用域时自动重置冲突筛选
        if (value == MoneyFlowScope.PERSONAL && _filter.value == MoneyFlowFilter.RECEIVABLE) {
            _filter.value = MoneyFlowFilter.ALL
        } else if (value == MoneyFlowScope.COMMERCIAL && (_filter.value == MoneyFlowFilter.LENT_OUT || _filter.value == MoneyFlowFilter.BORROWED_IN)) {
            _filter.value = MoneyFlowFilter.ALL
        }
    }

    fun selectFilter(value: MoneyFlowFilter) {
        _filter.value = value
    }

    fun selectSort(value: MoneyFlowSort) {
        _sort.value = value
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectContact(contactId: Long?) {
        _selectedContactId.value = contactId
    }

    fun openNotificationTarget(notificationKey: String) {
        viewModelScope.launch {
            val snap = repository.getSnapshotOnce(todayFlow.value)
            val targetItem = snap.allItems.firstOrNull { it.item.notificationKey == notificationKey }
            if (targetItem != null) {
                _selectedContactId.value = targetItem.item.contactId
                _scope.value = MoneyFlowScope.ALL
                _filter.value = MoneyFlowFilter.ALL
            }
        }
    }

    fun saveContact(
        editingId: Long?,
        name: String,
        nickname: String,
        kind: MoneyFlowContactKind,
        avatarToken: String,
        avatarImageId: String,
        note: String,
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                if (editingId == null) {
                    repository.createContact(name, nickname, kind, avatarToken, avatarImageId, note)
                } else {
                    repository.updateContact(editingId, name, nickname, kind, avatarToken, avatarImageId, note)
                    editingId
                }
            }.onSuccess { id ->
                _feedbackCue.tryEmit(FeedbackCue.Saved)
                _notice.tryEmit(if (editingId == null) "已新建往来档案「${name.trim()}」" else "已更新档案信息")
                onSaved(id)
            }.onFailure { err ->
                _notice.tryEmit(err.message ?: "保存人物失败")
            }
        }
    }

    fun loadContactDeleteImpact(contactId: Long, onLoaded: (MoneyFlowDeleteImpact) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.inspectContactDeleteImpact(contactId) }
                .onSuccess(onLoaded)
                .onFailure { _notice.tryEmit(it.message ?: "读取删除影响失败") }
        }
    }

    fun deleteContact(contactId: Long, alsoDeleteLinkedIncomeBills: Boolean) {
        viewModelScope.launch {
            runCatching { repository.deleteContact(contactId, alsoDeleteLinkedIncomeBills) }
                .onSuccess {
                    if (_selectedContactId.value == contactId) _selectedContactId.value = null
                    _feedbackCue.tryEmit(FeedbackCue.Tick)
                    _notice.tryEmit("已删除人物及其往来记录")
                }
                .onFailure { _notice.tryEmit(it.message ?: "删除人物失败") }
        }
    }

    fun saveProject(
        contactId: Long,
        editingProjectId: Long?,
        name: String,
        note: String,
        onSaved: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                if (editingProjectId == null) {
                    repository.createProject(contactId, name, note)
                } else {
                    repository.updateProject(editingProjectId, name, note)
                    editingProjectId
                }
            }.onSuccess { id ->
                _feedbackCue.tryEmit(FeedbackCue.Saved)
                _notice.tryEmit(if (editingProjectId == null) "已新建项目「${name.trim()}」" else "已更新项目名称")
                onSaved(id)
            }.onFailure { _notice.tryEmit(it.message ?: "保存项目失败") }
        }
    }

    fun saveItem(
        editingItemId: Long?,
        contactId: Long,
        kind: MoneyFlowItemKind,
        subType: MoneyFlowSubType,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        projectId: Long?,
        title: String,
        dueDay: Long?,
        reminderEnabled: Boolean,
        reminderDays: String,
        reminderMinute: Int,
        autoRecordIncome: Boolean,
        incomePrimaryCategoryId: Long?,
        incomeSubCategoryId: Long?,
        defaultAssetId: Long?,
        defaultLedgerId: Long?,
        note: String,
        voucherImageId: String,
        requestKey: String?,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                if (editingItemId == null) {
                    repository.createItem(
                        contactId = contactId,
                        kind = kind,
                        subType = subType,
                        amountMinor = amountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        projectId = projectId,
                        title = title,
                        dueDay = dueDay,
                        reminderEnabled = reminderEnabled,
                        reminderDays = reminderDays,
                        reminderMinute = reminderMinute,
                        autoRecordIncome = autoRecordIncome,
                        incomePrimaryCategoryId = incomePrimaryCategoryId,
                        incomeSubCategoryId = incomeSubCategoryId,
                        defaultAssetId = defaultAssetId,
                        defaultLedgerId = defaultLedgerId,
                        note = note,
                        voucherImageId = voucherImageId,
                        requestKey = requestKey
                    )
                } else {
                    repository.updateItem(
                        itemId = editingItemId,
                        subType = subType,
                        principalMinor = amountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        projectId = projectId,
                        title = title,
                        dueDay = dueDay,
                        reminderEnabled = reminderEnabled,
                        reminderDays = reminderDays,
                        reminderMinute = reminderMinute,
                        autoRecordIncome = autoRecordIncome,
                        incomePrimaryCategoryId = incomePrimaryCategoryId,
                        incomeSubCategoryId = incomeSubCategoryId,
                        defaultAssetId = defaultAssetId,
                        defaultLedgerId = defaultLedgerId,
                        note = note,
                        voucherImageId = voucherImageId
                    )
                }
            }.onSuccess {
                _selectedContactId.value = contactId
                _feedbackCue.tryEmit(FeedbackCue.Saved)
                _notice.tryEmit(if (editingItemId == null) "已记录往来款项" else "已更新款项记录")
                onSaved()
            }.onFailure { _notice.tryEmit(it.message ?: "保存款项失败") }
        }
    }

    fun setItemCancelled(itemId: Long, cancelled: Boolean, reasonNote: String? = null) {
        viewModelScope.launch {
            runCatching { repository.setItemCancelled(itemId, cancelled, reasonNote) }
                .onSuccess {
                    _feedbackCue.tryEmit(FeedbackCue.Tick)
                    _notice.tryEmit(if (cancelled) "已将款项标记为取消" else "已恢复款项状态")
                }
                .onFailure { _notice.tryEmit(it.message ?: "更新状态失败") }
        }
    }

    fun toggleItemReminder(itemId: Long, dueDay: Long?, enabled: Boolean, reminderDays: String, reminderMinute: Int) {
        viewModelScope.launch {
            runCatching { repository.updateItemReminder(itemId, dueDay, enabled, reminderDays, reminderMinute) }
                .onSuccess {
                    _feedbackCue.tryEmit(FeedbackCue.Tick)
                    _notice.tryEmit(if (enabled && dueDay != null) "已开启到期提醒" else "已关闭该笔提醒")
                }
                .onFailure { _notice.tryEmit(it.message ?: "更新提醒失败") }
        }
    }

    fun loadItemDeleteImpact(itemId: Long, onLoaded: (MoneyFlowDeleteImpact) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.inspectItemDeleteImpact(itemId) }
                .onSuccess(onLoaded)
                .onFailure { _notice.tryEmit(it.message ?: "读取删除影响失败") }
        }
    }

    fun deleteItem(itemId: Long, alsoSyncLinkedIncomeBills: Boolean) {
        viewModelScope.launch {
            runCatching { repository.deleteItem(itemId, alsoSyncLinkedIncomeBills) }
                .onSuccess {
                    _feedbackCue.tryEmit(FeedbackCue.Tick)
                    _notice.tryEmit("已删除款项并重算余额")
                }
                .onFailure { _notice.tryEmit(it.message ?: "删除款项失败") }
        }
    }

    fun saveSettlement(
        editingSettlementId: Long?,
        contactId: Long,
        direction: MoneyFlowItemKind,
        eventType: SettlementEventType,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        customAllocations: List<AllocationDraft>?,
        recordAsIncome: Boolean,
        incomePrimaryCategoryId: Long?,
        incomeSubCategoryId: Long?,
        assetId: Long?,
        ledgerId: Long?,
        note: String,
        voucherImageId: String,
        requestKey: String?,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            runCatching {
                if (editingSettlementId == null) {
                    repository.recordSettlement(
                        contactId = contactId,
                        direction = direction,
                        eventType = eventType,
                        amountMinor = amountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        customAllocations = customAllocations,
                        recordAsIncome = recordAsIncome,
                        incomePrimaryCategoryId = incomePrimaryCategoryId,
                        incomeSubCategoryId = incomeSubCategoryId,
                        assetId = assetId,
                        ledgerId = ledgerId,
                        note = note,
                        voucherImageId = voucherImageId,
                        requestKey = requestKey
                    )
                } else {
                    repository.updateSettlement(
                        settlementId = editingSettlementId,
                        amountMinor = amountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        customAllocations = customAllocations,
                        recordAsIncome = recordAsIncome,
                        incomePrimaryCategoryId = incomePrimaryCategoryId,
                        incomeSubCategoryId = incomeSubCategoryId,
                        assetId = assetId,
                        ledgerId = ledgerId,
                        note = note,
                        voucherImageId = voucherImageId
                    )
                }
            }.onSuccess {
                _feedbackCue.tryEmit(FeedbackCue.Saved)
                val msg = when {
                    editingSettlementId != null -> "已更新记录并同步重算"
                    eventType == SettlementEventType.WAIVER -> "已记录欠款免除"
                    eventType == SettlementEventType.WRITE_OFF -> "已记录余款核销"
                    eventType == SettlementEventType.RECEIPT && recordAsIncome -> "已确认到账并自动生成收入账单"
                    eventType == SettlementEventType.RECEIPT -> "已确认到账（未计入收入）"
                    else -> "已记录归还并更新余额"
                }
                _notice.tryEmit(msg)
                onSaved()
            }.onFailure { _notice.tryEmit(it.message ?: "记录失败，请检查金额") }
        }
    }

    fun deleteSettlement(settlementId: Long, alsoDeleteLinkedIncomeBill: Boolean) {
        viewModelScope.launch {
            runCatching { repository.deleteSettlement(settlementId, alsoDeleteLinkedIncomeBill) }
                .onSuccess {
                    _feedbackCue.tryEmit(FeedbackCue.Tick)
                    _notice.tryEmit(
                        if (alsoDeleteLinkedIncomeBill) "已删除记录并同步撤销关联账单"
                        else "已删除记录并重算余额"
                    )
                }
                .onFailure { _notice.tryEmit(it.message ?: "删除记录失败") }
        }
    }
}
