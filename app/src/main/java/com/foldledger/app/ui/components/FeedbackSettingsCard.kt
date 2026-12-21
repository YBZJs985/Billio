package com.foldledger.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens

@Composable
internal fun FeedbackSettingsCard(controller: FeedbackController) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    LaunchedEffect(expanded) { if (expanded) controller.prepare() }
    FoldLedgerCard {
        FoldLedgerSelectionRow("声音与触感", expanded, { expanded = it }, kind = FoldLedgerSelectionKind.Disclosure)
        FoldLedgerDisclosure(expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.ToolbarGap)) {
                FoldLedgerSelectionRow("键盘按键音", controller.keySoundEnabled, controller::setKeySound)
                FoldLedgerSelectionRow("记账成功音效", controller.saveSoundEnabled, controller::setSaveSound)
                FoldLedgerSelectionRow("触觉反馈", controller.hapticEnabled, controller::setHaptic)
                controller.systemSoundBlockReason()?.let { reason ->
                    FoldLedgerBody(reason, secondary = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(FoldLedgerWorkspaceTokens.CardGap)) {
                    FoldLedgerSecondaryButton(
                        "试听按键",
                        { controller.perform(view, FeedbackCue.Key, preview = true) },
                        Modifier.weight(1f),
                        enabled = controller.canPreview(FeedbackCue.Key)
                    )
                    FoldLedgerSecondaryButton(
                        "试听保存",
                        { controller.perform(view, FeedbackCue.Saved, preview = true) },
                        Modifier.weight(1f),
                        enabled = controller.canPreview(FeedbackCue.Saved)
                    )
                }
            }
        }
    }
}
