package com.foldledger.app.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.LedgerRepository
import com.foldledger.app.core.data.UserPreferencesStore
import com.foldledger.app.core.model.QuickEntryDraft
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class MainShellUiState(
    val selectedDestination: AppDestination = AppDestination.LEDGER,
    val draft: QuickEntryDraft = QuickEntryDraft(),
    val activeTransactionCount: Int = 0,
    val navRailSide: NavRailSide = NavRailSide.RIGHT
)

/**
 * 主壳层共享 ViewModel。
 * 使用 SavedStateHandle 持久化未提交记账草稿与当前标签页，
 * 确保折叠屏展开/折叠、旋转或进程重建时输入不丢失。
 */
class MainShellViewModel(
    private val savedStateHandle: SavedStateHandle,
    ledgerRepository: LedgerRepository,
    private val preferencesStore: UserPreferencesStore? = null
) : ViewModel() {

    private val destinationFlow = MutableStateFlow(restoreDestination())
    private val draftFlow = MutableStateFlow(restoreDraft())
    private val localNavRailSideFlow = MutableStateFlow(NavRailSide.RIGHT)

    private val navRailSideFlow = preferencesStore?.navRailSide ?: localNavRailSideFlow

    val uiState: StateFlow<MainShellUiState> = combine(
        destinationFlow,
        draftFlow,
        ledgerRepository.observeActiveTransactionCount(),
        navRailSideFlow
    ) { destination, draft, txCount, navRailSide ->
        MainShellUiState(
            selectedDestination = destination,
            draft = draft,
            activeTransactionCount = txCount,
            navRailSide = navRailSide
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainShellUiState(
            selectedDestination = destinationFlow.value,
            draft = draftFlow.value,
            navRailSide = NavRailSide.RIGHT
        )
    )

    fun selectDestination(destination: AppDestination) {
        destinationFlow.value = destination
        savedStateHandle[KEY_DESTINATION] = destination.name
        if (draftFlow.value.isPanelExpanded) {
            updateDraft { it.copy(isPanelExpanded = false) }
        }
    }

    fun setPanelExpanded(expanded: Boolean) {
        updateDraft { it.copy(isPanelExpanded = expanded) }
    }

    fun updateDraftType(type: TransactionType) {
        updateDraft { it.copy(type = type, primaryCategoryId = null, subCategoryId = null) }
    }

    fun updateDraftAmount(amountInput: String) {
        updateDraft { it.copy(amountInput = amountInput) }
    }

    fun updateDraftNote(note: String) {
        updateDraft { it.copy(note = note) }
    }

    fun clearDraft() {
        updateDraft { QuickEntryDraft(isPanelExpanded = it.isPanelExpanded) }
    }

    fun setNavRailSide(side: NavRailSide) {
        localNavRailSideFlow.value = side
        if (preferencesStore != null) {
            viewModelScope.launch {
                preferencesStore.setNavRailSide(side)
            }
        }
    }

    private inline fun updateDraft(transform: (QuickEntryDraft) -> QuickEntryDraft) {
        val next = transform(draftFlow.value)
        draftFlow.value = next
        savedStateHandle[KEY_DRAFT_JSON] = draftJson.encodeToString(next)
    }

    private fun restoreDestination(): AppDestination {
        val raw = savedStateHandle.get<String>(KEY_DESTINATION) ?: return AppDestination.LEDGER
        return runCatching { AppDestination.valueOf(raw) }.getOrDefault(AppDestination.LEDGER)
    }

    private fun restoreDraft(): QuickEntryDraft {
        val raw = savedStateHandle.get<String>(KEY_DRAFT_JSON) ?: return QuickEntryDraft()
        return runCatching { draftJson.decodeFromString<QuickEntryDraft>(raw) }
            .getOrDefault(QuickEntryDraft())
    }

    companion object {
        private const val KEY_DESTINATION = "main_shell_destination"
        private const val KEY_DRAFT_JSON = "main_shell_draft_json"
        private val draftJson = Json { ignoreUnknownKeys = true }

        fun provideFactory(
            ledgerRepository: LedgerRepository,
            preferencesStore: UserPreferencesStore? = null
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val savedStateHandle = extras.createSavedStateHandle()
                    return MainShellViewModel(savedStateHandle, ledgerRepository, preferencesStore) as T
                }
            }
        }
    }
}
