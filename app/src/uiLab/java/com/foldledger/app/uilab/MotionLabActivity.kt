package com.foldledger.app.uilab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerLightDesignTheme
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.foldLedgerSafeDrawing
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FeedbackSettingsCard
import com.foldledger.app.ui.components.FoldLedgerCard
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.FoldLedgerDestinationMotion
import com.foldledger.app.ui.components.FoldLedgerHeading
import com.foldledger.app.ui.components.FoldLedgerPickerField
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.LocalMotionPlayback
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.rememberFeedbackController
import com.foldledger.app.ui.components.rememberSystemReduceMotion
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.redesign.RedesignEntryWorkbench
import com.foldledger.app.ui.designpreview.redesign.RedesignNavigationItem
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.ui.subscriptions.SubscriptionEditor
import com.foldledger.app.ui.subscriptions.SubscriptionEditorSheet
import java.time.LocalDate

class MotionLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FoldLedgerLightDesignTheme { MotionLab(onBack = ::finish) } }
    }
}

@Composable
private fun MotionLab(onBack: () -> Unit) {
    val controller = rememberFeedbackController()
    val reduced = rememberSystemReduceMotion()
    val view = LocalView.current
    var speed by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var confirmation by rememberSaveable { mutableStateOf(false) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var time by rememberSaveable { mutableStateOf("09:00") }
    var edit by rememberSaveable { mutableStateOf(false) }
    var savedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    val gap = FoldLedgerWorkspaceTokens.CardGap
    val icons = listOf(PreviewIconKey.LEDGER, PreviewIconKey.CALENDAR, PreviewIconKey.SUBSCRIPTIONS, PreviewIconKey.SETTINGS)
    val labels = listOf("记账", "选择器", "订阅", "反馈")
    CompositionLocalProvider(
        LocalFeedbackController provides controller,
        LocalMotionPlayback provides if (speed == 1) 3 else 1,
        LocalReduceMotion provides reduced
    ) {
        Column(Modifier.fillMaxSize().background(FoldLedgerColors.CanvasBg)
            .foldLedgerSafeDrawing().padding(gap),
            verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FoldLedgerHeading("Motion Lab")
                FoldLedgerTextAction("返回 UI Lab", onBack)
            }
            FoldLedgerSegmentedPill(listOf("正常速度", "慢速 ×3"), speed, { speed = it }, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                labels.forEachIndexed { index, label ->
                    RedesignNavigationItem(index, label, icons[index], page == index, { page = index }, Modifier.weight(1f))
                }
            }
            FoldLedgerDestinationMotion(page, Modifier.weight(1f).fillMaxWidth()) { shownPage ->
                when (shownPage) {
                    0 -> RedesignEntryWorkbench(
                        initialDraft = PreviewSampleData.defaultDraft,
                        isDualPaneEmbedded = true,
                        onCloseClick = { page = 1 },
                        onDateTap = { page = 1 },
                        onNoteFieldClick = { page = 3 },
                        onConfirmClick = { draft ->
                            val amount = com.foldledger.app.core.model.MoneyFormatter.parseYuanToMinorOrNull(draft.amountDisplay)
                            if (amount != null && amount > 0L) {
                                savedLabel = "样例已确认 · ¥${draft.amountDisplay}"
                                controller.perform(view, FeedbackCue.Saved)
                            }
                        }
                    )
                    1 -> FoldLedgerCard {
                        FoldLedgerPickerField("日期", date, { date = it })
                        FoldLedgerPickerField("时间", time, { time = it }, time = true)
                    }
                    2 -> FoldLedgerCard {
                        FoldLedgerTextAction("新增订阅", { edit = true })
                        FoldLedgerRetainedOverlay(if (edit) sampleSubscription() else null) { sample, open ->
                            SubscriptionEditorSheet(
                            sample,
                            PreviewSampleData.expenseCategories, busy = false, issue = null,
                            onDismiss = { edit = false }, open = open,
                            onSave = { savedLabel = "样例已确认 · ${it.name}"; edit = false }
                            )
                        }
                    }
                    3 -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
                        FeedbackSettingsCard(controller)
                        FoldLedgerCard {
                            FoldLedgerTextAction("显示删除确认", { confirmation = true })
                            FoldLedgerConfirmDialog(
                                "删除样例账单", "可在样例反馈中撤销", "删除", destructive = true,
                                open = confirmation,
                                onDismiss = { confirmation = false },
                                onConfirm = { confirmation = false; savedLabel = "样例已删除" }
                            )
                            if (savedLabel == "样例已删除") {
                                FoldLedgerTextAction("撤销", { savedLabel = "样例已恢复"; controller.perform(view, FeedbackCue.Tick) })
                            }
                        }
                    }
                }
            }
            savedLabel?.let { FoldLedgerHeading(it) }
        }
    }
}

private fun sampleSubscription(): SubscriptionEditor {
    val today = LocalDate.now()
    return SubscriptionEditor(SubscriptionEntity(
        name = "", iconKey = "membership", themeKey = "sand", expectedMinor = 0,
        primaryCategoryId = PreviewSampleData.expenseCategories.first().id, subCategoryId = null,
        startDay = today.toEpochDay(), nextDueDay = today.plusMonths(1).toEpochDay(), anchorDay = today.dayOfMonth,
        cycle = "MONTH", customDays = null, autoRenew = true, reminderDays = "3,1",
        reminderMinute = 540, note = "", status = "ACTIVE"
    ))
}
