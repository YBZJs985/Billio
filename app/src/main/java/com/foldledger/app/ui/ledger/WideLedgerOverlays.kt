package com.foldledger.app.ui.ledger

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.redesign.RedesignEntryWorkbench
import com.foldledger.app.ui.designpreview.redesign.RedesignSpacing

/** Match the ledger's equal panes up to the middle of the gutter. Only panels consume insets. */
@Composable
internal fun WideLedgerOverlays(
    spec: AdaptiveLayoutSpec,
    entry: Boolean,
    draft: PreviewEntryDraft,
    expenses: List<PreviewCategory>,
    incomes: List<PreviewCategory>,
    notes: List<String>?,
    update: (PreviewEntryDraft) -> Unit,
    close: () -> Unit,
    date: (PreviewEntryDraft) -> Unit,
    note: (PreviewEntryDraft) -> Unit,
    confirm: (PreviewEntryDraft) -> Unit,
    detail: @Composable () -> Unit
) {
    var picker by rememberSaveable(entry, draft.editingTransactionId) { mutableStateOf(false) }
    val rail = RedesignSpacing.NavRailWidth + RedesignSpacing.OuterHorizontal
    val leftRail = spec.navRailSide == NavRailSide.LEFT
    val reduced = LocalReduceMotion.current
    val dismiss = { if (picker) picker = false else close() }
    AnimatedVisibility(entry, enter = FoldLedgerMotion.scrimEnter(reduced), exit = FoldLedgerMotion.scrimExit(reduced)) {
        Box(Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, null, onClick = dismiss)
            .testTag("redesign_entry_scrim"))
    }
    Box(Modifier.fillMaxSize().padding(start = if (leftRail) rail else 0.dp, end = if (leftRail) 0.dp else rail)) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(.5f).fillMaxHeight()) {
            if (entry && picker) DraftIconPicker(draft, true, update) { picker = false }
            else detail()
        }
        FoldLedgerCornerBlurReveal(entry, TransformOrigin(if (leftRail) 0f else 1f, 1f),
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(.5f).fillMaxHeight()
                .foldLedgerSafeDrawing().padding(start = maxOf(12.dp, spec.hingeGapDp.dp / 2),
                    end = 12.dp, top = 12.dp, bottom = 12.dp)) {
            RedesignEntryWorkbench(initialDraft = draft, isDualPaneEmbedded = true,
                expenseCategories = expenses, incomeCategories = incomes, noteSuggestionsOverride = notes,
                onDraftChange = update, onCloseClick = dismiss, onDateTap = date,
                onNoteFieldClick = note, onConfirmClick = confirm, openIconPicker = { picker = true })
        }
    }
}
