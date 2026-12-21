package com.foldledger.app.debugpreview

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.LocalDisplayCutoutInfo
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.adaptive.calculateAdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.core.adaptive.rememberDisplayCutoutInfo
import com.foldledger.app.core.adaptive.rememberFoldingPosture
import com.foldledger.app.core.adaptive.rememberImeBottomDp
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.designpreview.PreviewDayGroup
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewSampleData
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.redesign.RedesignAdaptiveLedgerScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignImeNoteScreen
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.ui.designpreview.redesign.normalizeAmountInput
import com.foldledger.app.ui.designpreview.redesign.softFloatingShadow
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * 仅存在于 debug 构建的真机交互预览入口，不污染正式 MainActivity、Room 数据库与 release 包。
 * 全部新增记录仅保存在内存临时列表，并在确认时显式提示与持久化账本的隔离边界。
 */
class M11DesignPreviewActivity : ComponentActivity() {

    private val draftJson = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            val posture = rememberFoldingPosture(this)
            val liveImeDp = rememberImeBottomDp()
            val rawCutoutInfo = rememberDisplayCutoutInfo()
            val density = LocalDensity.current.density.coerceAtLeast(1f)

            var containerOriginXDp by remember { mutableFloatStateOf(0f) }
            var containerOriginYDp by remember { mutableFloatStateOf(0f) }

            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            var isEntryActive by rememberSaveable { mutableStateOf(false) }
            var isImeNoteMode by rememberSaveable { mutableStateOf(false) }
            var navRailSideName by rememberSaveable { mutableStateOf(NavRailSide.RIGHT.name) }
            var draftSerialized by rememberSaveable {
                mutableStateOf(draftJson.encodeToString(PreviewSampleData.defaultDraft))
            }
            var previewGroupsSerialized by rememberSaveable {
                mutableStateOf(draftJson.encodeToString(PreviewSampleData.dayGroups))
            }
            var monthlyExpenseMinor by rememberSaveable { mutableLongStateOf(PreviewSampleData.MONTHLY_EXPENSE_MINOR) }
            var monthlyIncomeMinor by rememberSaveable { mutableLongStateOf(PreviewSampleData.MONTHLY_INCOME_MINOR) }
            var nextTxId by rememberSaveable { mutableLongStateOf(1000L) }
            var showDatePickerSheet by rememberSaveable { mutableStateOf(false) }
            var feedbackBanner by remember { mutableStateOf<String?>(null) }

            val currentDraft = remember(draftSerialized) {
                runCatching { draftJson.decodeFromString<PreviewEntryDraft>(draftSerialized) }
                    .getOrDefault(PreviewSampleData.defaultDraft)
            }
            val previewDayGroups = remember(previewGroupsSerialized) {
                runCatching { draftJson.decodeFromString<List<PreviewDayGroup>>(previewGroupsSerialized) }
                    .getOrDefault(PreviewSampleData.dayGroups)
            }
            fun saveDraft(next: PreviewEntryDraft) {
                draftSerialized = draftJson.encodeToString(next)
            }
            fun saveDayGroups(next: List<PreviewDayGroup>) {
                previewGroupsSerialized = draftJson.encodeToString(next)
            }

            val navRailSide = runCatching { NavRailSide.valueOf(navRailSideName) }.getOrDefault(NavRailSide.RIGHT)
            val localCutoutInfo = remember(rawCutoutInfo, containerOriginXDp, containerOriginYDp) {
                rawCutoutInfo.offsetToLocalContainer(-containerOriginXDp, -containerOriginYDp)
            }

            LaunchedEffect(feedbackBanner) {
                if (feedbackBanner != null) {
                    delay(2600L)
                    feedbackBanner = null
                }
            }

            BackHandler(enabled = showDatePickerSheet || isImeNoteMode || isEntryActive) {
                when {
                    showDatePickerSheet -> showDatePickerSheet = false
                    isImeNoteMode -> isImeNoteMode = false
                    isEntryActive -> isEntryActive = false
                }
            }

            // 外层仅消费状态栏安全区，底部导航栏/记账底板/IME各自在纯白背景之上单点避让手势条，避免灰色断层或重复扣减
            CompositionLocalProvider(LocalDisplayCutoutInfo provides localCutoutInfo) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(RedesignTokens.CanvasBg)
                        .statusBarsPadding()
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coords ->
                                val pos = coords.positionInWindow()
                                containerOriginXDp = pos.x / density
                                containerOriginYDp = pos.y / density
                            }
                    ) {
                        val baseSpec = calculateAdaptiveLayoutSpec(
                            windowWidthDp = maxWidth.value.roundToInt(),
                            windowHeightDp = maxHeight.value.roundToInt(),
                            posture = posture,
                            navRailSide = navRailSide
                        )

                        if (isImeNoteMode) {
                            val effectiveImeDp = if (liveImeDp > 48) {
                                liveImeDp
                            } else {
                                (baseSpec.windowHeightDp * 0.42f).roundToInt()
                            }
                            val imeSpec = calculateImeAdaptiveSpec(
                                baseLayoutSpec = baseSpec,
                                inputMode = InputSessionMode.NOTE_IME_INPUT,
                                imeBottomDp = effectiveImeDp
                            )
                            RedesignImeNoteScreen(
                                imeSpec = imeSpec,
                                draft = currentDraft,
                                showSimulatedImeRegion = false,
                                onNoteChange = { updatedNote ->
                                    saveDraft(currentDraft.copy(noteText = updatedNote))
                                },
                                onBackToKeypad = { updatedNote ->
                                    saveDraft(currentDraft.copy(noteText = updatedNote))
                                    isImeNoteMode = false
                                },
                                onDoneClick = { updatedNote ->
                                    saveDraft(currentDraft.copy(noteText = updatedNote))
                                    isImeNoteMode = false
                                }
                            )
                        } else {
                            RedesignAdaptiveLedgerScreen(
                                spec = baseSpec,
                                isEntryActive = isEntryActive,
                                draft = currentDraft,
                                dayGroups = previewDayGroups,
                                monthlyExpenseMinor = monthlyExpenseMinor,
                                monthlyIncomeMinor = monthlyIncomeMinor,
                                selectedTabIndex = selectedTab,
                                onSelectTab = { selectedTab = it },
                                onDraftChange = ::saveDraft,
                                onEntryActiveChange = { active -> isEntryActive = active },
                                onDateFieldClick = { updatedDraft ->
                                    saveDraft(updatedDraft)
                                    showDatePickerSheet = true
                                },
                                onOpenImeNote = { updatedDraft ->
                                    saveDraft(updatedDraft)
                                    isImeNoteMode = true
                                },
                                onConfirmEntry = { submittedDraft ->
                                    val cleanAmount = normalizeAmountInput(submittedDraft.amountDisplay)
                                    val amountMinor = MoneyFormatter.parseYuanToMinorOrNull(cleanAmount)
                                    if (amountMinor == null || amountMinor <= 0L) {
                                        feedbackBanner = "预览提示：请输入有效金额后再保存"
                                    } else {
                                        val categories = if (submittedDraft.type == TransactionType.EXPENSE) {
                                            PreviewSampleData.expenseCategories
                                        } else {
                                            PreviewSampleData.incomeCategories
                                        }
                                        val cat = categories.firstOrNull { it.id == submittedDraft.selectedPrimaryId }
                                            ?: categories.first()
                                        val timeNow = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                                        val newTx = PreviewTransaction(
                                            id = nextTxId++,
                                            type = submittedDraft.type,
                                            primaryCategory = cat.name,
                                            subCategory = submittedDraft.selectedSubCategory,
                                            icon = cat.icon,
                                            note = submittedDraft.noteText,
                                            timeText = timeNow,
                                            amountMinor = amountMinor
                                        )
                                        saveDayGroups(
                                            appendPreviewTransaction(
                                                groups = previewDayGroups,
                                                dateLabel = submittedDraft.dateLabel,
                                                tx = newTx
                                            )
                                        )
                                        if (submittedDraft.type == TransactionType.EXPENSE) {
                                            monthlyExpenseMinor += amountMinor
                                        } else {
                                            monthlyIncomeMinor += amountMinor
                                        }
                                        saveDraft(
                                            submittedDraft.copy(
                                                amountDisplay = "0",
                                                expressionHint = null,
                                                noteText = ""
                                            )
                                        )
                                        if (!baseSpec.isDualPane) {
                                            isEntryActive = false
                                        }
                                        feedbackBanner = "预览模式 · 已加入临时列表（未写入正式账本）"
                                    }
                                },
                                onNavRailSideChange = { side -> navRailSideName = side.name },
                                onResetPreviewData = {
                                    saveDayGroups(PreviewSampleData.dayGroups)
                                    monthlyExpenseMinor = PreviewSampleData.MONTHLY_EXPENSE_MINOR
                                    monthlyIncomeMinor = PreviewSampleData.MONTHLY_INCOME_MINOR
                                    saveDraft(PreviewSampleData.defaultDraft)
                                    feedbackBanner = "预览模式 · 已重置演示数据"
                                }
                            )
                        }
                    }

                    if (showDatePickerSheet) {
                        PreviewDatePickerOverlay(
                            currentDateLabel = currentDraft.dateLabel,
                            onSelectDate = { chosen ->
                                saveDraft(currentDraft.copy(dateLabel = chosen))
                                showDatePickerSheet = false
                            },
                            onDismiss = { showDatePickerSheet = false }
                        )
                    }

                    feedbackBanner?.let { message ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp, start = 20.dp, end = 20.dp)
                                .softFloatingShadow(
                                    cornerRadius = 999.dp,
                                    backgroundColor = RedesignTokens.InkPrimary,
                                    elevationDp = 3.dp,
                                    blurDp = 8.dp
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = message,
                                style = TextStyle(
                                    color = Color.White,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun PreviewDatePickerOverlay(
    currentDateLabel: String,
    onSelectDate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        "今天 12/03" to "12月3日 周四",
        "昨天 12/02" to "12月2日 周三",
        "前天 12/01" to "12月1日 周二",
        "11月30日" to "11月30日 周一"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x45141619))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(RedesignTokens.SheetSurface)
                .navigationBarsPadding()
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "选择记账日期（预览）",
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = RedesignTokens.InkPrimary
                )
            )
            options.forEach { (draftLabel, detailLabel) ->
                val selected = draftLabel == currentDateLabel
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) RedesignTokens.AccentYellowSoft else RedesignTokens.SoftRecessedBg)
                        .clickable { onSelectDate(draftLabel) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = draftLabel,
                        style = TextStyle(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = RedesignTokens.InkPrimary
                        )
                    )
                    Text(
                        text = detailLabel,
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = RedesignTokens.InkSecondary
                        )
                    )
                }
            }
        }
    }
}

private fun appendPreviewTransaction(
    groups: List<PreviewDayGroup>,
    dateLabel: String,
    tx: PreviewTransaction
): List<PreviewDayGroup> {
    val targetDayName = when {
        dateLabel.contains("12/03") -> "12月3日" to "周四"
        dateLabel.contains("12/02") -> "12月2日" to "周三"
        dateLabel.contains("12/01") -> "12月1日" to "周二"
        else -> dateLabel to "周一"
    }
    val idx = groups.indexOfFirst { it.dateLabel == targetDayName.first }
    return if (idx >= 0) {
        groups.mapIndexed { i, group ->
            if (i != idx) {
                group
            } else {
                group.copy(
                    dayExpenseMinor = if (tx.type == TransactionType.EXPENSE) group.dayExpenseMinor + tx.amountMinor else group.dayExpenseMinor,
                    dayIncomeMinor = if (tx.type == TransactionType.INCOME) group.dayIncomeMinor + tx.amountMinor else group.dayIncomeMinor,
                    items = listOf(tx) + group.items
                )
            }
        }
    } else {
        listOf(
            PreviewDayGroup(
                dateLabel = targetDayName.first,
                weekdayLabel = targetDayName.second,
                dayExpenseMinor = if (tx.type == TransactionType.EXPENSE) tx.amountMinor else 0L,
                dayIncomeMinor = if (tx.type == TransactionType.INCOME) tx.amountMinor else 0L,
                items = listOf(tx)
            )
        ) + groups
    }
}
