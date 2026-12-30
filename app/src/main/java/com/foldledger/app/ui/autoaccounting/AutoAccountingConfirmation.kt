package com.foldledger.app.ui.autoaccounting
import com.foldledger.app.ui.components.foldChoiceSurface

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.foldledger.app.ui.designpreview.previewIcon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.ui.designpreview.PreviewIconKey
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.R
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.adaptive.AppLayoutMode
import com.foldledger.app.core.adaptive.InputSessionMode
import com.foldledger.app.core.adaptive.calculateImeAdaptiveSpec
import com.foldledger.app.core.adaptive.rememberImeBottomDp
import com.foldledger.app.core.data.autoaccounting.AutoAccountingRepository
import com.foldledger.app.core.data.autoaccounting.DiagnosticOrigin
import com.foldledger.app.core.data.autoaccounting.DiagnosticTrace
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentDraft
import com.foldledger.app.core.data.autoaccounting.prefersDining
import com.foldledger.app.core.data.autoaccounting.diningDefault
import com.foldledger.app.core.data.autoaccounting.PaymentStep
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.foldledger.app.core.data.autoaccounting.PaymentClaim
import com.foldledger.app.core.model.TransactionType
import com.foldledger.app.ui.reimbursement.Pill
import com.foldledger.app.ui.reimbursement.Strip
import com.foldledger.app.ui.reimbursement.Label
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Keep reversible changes in memory across a fold. Never put payment snapshots in a saved-state Bundle.
private class InboxActions(
    private val repository: AutoAccountingRepository,
    private val diagnostics: PaymentDiagnostics
) : ViewModel() {
    private var undo by mutableStateOf<AutoAccountingRepository.IgnoredPayments?>(null)
    val canUndo: Boolean get() = undo != null
    var message by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    private fun runAction(action: suspend () -> String) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                message = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                diagnostics.error(DiagnosticTrace(DiagnosticOrigin.LIVE), "待确认列表操作", error)
                message = if (canUndo) "操作失败，仍可撤销上次忽略" else "操作失败，请重试"
            } finally {
                busy = false
            }
        }
    }

    fun ignore(snapshot: List<PendingAutoRecordEntity>) = runAction {
        val result = repository.ignoreFromInbox(snapshot)
        val count = result.rows.size
        if (count > 0) undo = result
        when (count) {
            0 -> if (canUndo) "账单已更新，仍可撤销上次忽略" else "账单已更新，请重新核对"
            snapshot.size -> "已忽略 $count 笔"
            else -> "已忽略 $count 笔，已跳过变更的账单"
        }
    }

    fun restore() {
        val change = undo ?: return
        runAction {
            val restored = repository.undoIgnore(change)
            undo = null
            if (restored == change.rows.size) "已恢复 $restored 笔"
            else "已恢复 $restored 笔，已跳过变更的账单"
        }
    }

    fun reset() {
        undo = null
        message = null
    }
}

@Composable
internal fun AutoAccountingInbox(
    rows: List<PendingAutoRecordEntity>,
    repository: AutoAccountingRepository,
    spec: AdaptiveLayoutSpec,
    diagnostics: PaymentDiagnostics,
    onClose: () -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var retained by remember { mutableStateOf<PendingAutoRecordEntity?>(null) }
    val actions = viewModel { InboxActions(repository, diagnostics) }
    val busy = actions.busy
    fun close() {
        if (actions.busy) return
        actions.reset()
        onClose()
    }
    val inboxScroll = rememberLazyListState()
    val current = rows.firstOrNull { it.id == selected } ?: retained?.takeIf { it.id == selected }
    SideEffect { retained = current }
    if (current != null) {
        val categories by repository.categoriesFor(current).collectAsStateWithLifecycle(emptyList())
        key(current.id) {
            PaymentConfirmation(current, categories, repository, spec, diagnostics,
                DiagnosticTrace(DiagnosticOrigin.LIVE)) { resolved ->
                selected = null
                if (resolved && rows.size == 1 && !actions.canUndo) close()
            }
        }
    } else {
        FoldLedgerModalContainer(
            onDismissRequest = ::close, presentationOverride = resolveOverlayPresentation(spec),
            size = OverlaySize.FORM
        ) {
            val rules = com.foldledger.app.ui.ledger.iconRules()
            val categories by repository.inboxCategories.collectAsStateWithLifecycle(emptyList())
            FoldLedgerModalHeader(title = "待确认账单", onClose = ::close)
            if (rows.isEmpty()) {
                FoldLedgerEmptyGraphic(
                    PreviewIconKey.CHECK_CIRCLE, "暂无待确认账单",
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    tint = FoldLedgerTint.GREEN
                )
            } else {
                LazyColumn(
                    Modifier.weight(1f, fill = false), state = inboxScroll,
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(rows, key = { _, row -> row.id }) { idx, row ->
                        PaymentInboxRow(
                            row = row,
                            displayIcon = com.foldledger.app.core.data.TransactionIconMatcher.match(row.merchant, row.suggestedNote, rules),
                            category = categories.firstOrNull { it.id == (row.suggestedSubCategoryId ?: row.suggestedPrimaryCategoryId) },
                            enabled = !busy,
                            onOpen = { selected = row.id },
                            onIgnore = { actions.ignore(listOf(row)) }
                        )
                        if (idx < rows.lastIndex) {
                            HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                        }
                    }
                }
            }
            actions.message?.let { status ->
                Row(
                    Modifier.fillMaxWidth().clip(FoldLedgerWorkspaceTokens.ControlShape)
                        .background(RedesignTokens.SoftRecessedBg)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        status, Modifier.weight(1f).padding(vertical = 10.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        color = RedesignTokens.InkPrimary, fontSize = 13.sp
                    )
                    if (actions.canUndo) {
                        FoldLedgerTextAction("撤销", enabled = !busy, onClick = actions::restore)
                    }
                }
            }
            if (rows.size > 1) {
                FoldLedgerSecondaryButton(
                    "全部忽略（${rows.size} 笔）", { actions.ignore(rows) }, Modifier.fillMaxWidth(), enabled = !busy
                )
            }
        }
    }
}

@Composable
internal fun PaymentConfirmation(
    record: PendingAutoRecordEntity,
    categories: List<CategoryEntity>,
    repository: AutoAccountingRepository,
    spec: AdaptiveLayoutSpec,
    diagnostics: PaymentDiagnostics,
    trace: DiagnosticTrace,
    test: Boolean = false,
    embedded: Boolean = false,
    panelRegion: PaddingValues = PaddingValues(0.dp),
    fallbackSafeInsets: WindowInsets? = null,
    forceAmountInput: Boolean = false,
    open: Boolean = true,
    onBackRequest: ((() -> Unit) -> Unit)? = null,
    onPanelLaidOut: (() -> Unit)? = null,
    onExitFinished: (() -> Unit)? = null,
    onClose: (Boolean) -> Unit
) {
    val review = record.possibleId != null
    var comparison by remember(record.id) { mutableStateOf<AutoAccountingRepository.Comparison?>(null) }
    LaunchedEffect(record.id) {
        if (review) {
            try { comparison = repository.comparison(record) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { diagnostics.error(trace, "读取上一笔支出", error) }
        }
    }
    val preferDining = rememberSaveable(record.id) { record.prefersDining() }
    val initial = PaymentDraft(record).let { if (preferDining) it.diningDefault(categories) else it }
    var note by rememberSaveable(record.id) { mutableStateOf(initial.note) }
    var noteEdited by rememberSaveable(record.id) { mutableStateOf(false) }
    var picked by rememberSaveable(record.id) { mutableStateOf(false) }
    var pickedPrimary by rememberSaveable(record.id) { mutableStateOf<Long?>(null) }
    var pickedChild by rememberSaveable(record.id) { mutableStateOf<Long?>(null) }
    val primary = if (picked) pickedPrimary else initial.primaryId
    val child = if (picked) pickedChild else initial.childId
    val amountEditable = forceAmountInput || record.amountMinor <= 0L
    var amountText by rememberSaveable(record.id) {
        mutableStateOf(record.amountMinor.takeIf { it > 0L }?.let(MoneyFormatter::formatEdit).orEmpty())
    }
    // 延迟补抓到的金额、商户或商品内容实时回填到已弹出的确认窗；用户手改/手删后绝不覆盖。
    var amountEdited by rememberSaveable(record.id) { mutableStateOf(false) }
    LaunchedEffect(record.id, record.amountMinor) {
        if (!amountEdited && amountText.isEmpty() && record.amountMinor > 0L) {
            amountText = MoneyFormatter.formatEdit(record.amountMinor)
        }
    }
    LaunchedEffect(record.id, record.merchant, record.suggestedNote, record.displayName) {
        if (!noteEdited && note.isBlank()) {
            val fresh = record.suggestedNote.ifEmpty {
                record.merchant?.takeUnless(com.foldledger.app.core.data.TransactionIconMatcher::isChannel).orEmpty()
            }
            if (fresh.isNotBlank()) note = fresh
        }
    }
    var failure by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val parsedAmount = MoneyFormatter.parseYuanToMinorOrNull(amountText)?.takeIf { it > 0L }
    val draft = PaymentDraft(note, primary, child, parsedAmount)
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val wide = spec.isDualPane
    val outer = spec.layoutMode == AppLayoutMode.COMPACT_PORTRAIT
    val validPrimary = categories.firstOrNull { it.id == primary && it.parentId == null }
    val validChild = categories.firstOrNull { it.id == child && it.parentId == validPrimary?.id && validPrimary != null }
    val pickScroll = rememberScrollState()
    val app = (view.context.applicationContext as? com.foldledger.app.FoldLedgerApplication)?.appContainer
    val optedIn = record.detectedType == TransactionType.EXPENSE && app != null &&
        app.preferencesRepository.claimEntryEnabled.collectAsStateWithLifecycle(false).value
    val choices = if (optedIn && app != null) remember(app) { app.claims.entryOptions() }
        .collectAsStateWithLifecycle<com.foldledger.app.core.reimbursement.ClaimSnapshot?>(null).value
        ?.takeIf { it.data.prefs.enabled } else null
    var claiming by rememberSaveable(record.id) { mutableStateOf(false) }
    var projectId by rememberSaveable(record.id) { mutableStateOf<Long?>(null) }
    var kindId by rememberSaveable(record.id) { mutableStateOf<Long?>(null) }
    var newProject by rememberSaveable(record.id) { mutableStateOf(false) }
    var projectName by rememberSaveable(record.id) { mutableStateOf("") }
    val claimKind = choices?.data?.categories?.find { it.id == kindId }
    val claimReady = !claiming || (choices != null && claimKind != null &&
        (if (newProject) projectName.isNotBlank() else projectId == null || choices.active.any { it.id == projectId }))
    val payment = if (!claiming) draft else {
        val parents = categories.filter { it.parentId == null && !it.isArchived && it.type == TransactionType.EXPENSE }
        val category = parents.find { it.name == claimKind?.name } ?: validPrimary ?:
            parents.find { it.name in listOf("其他", "其它", "其他支出") } ?: parents.firstOrNull()
        draft.copy(primaryId = category?.id, childId = validChild?.id?.takeIf { category?.id == primary })
    }

    val draftWrites = remember { Mutex() }
    val hasUserEdit = noteEdited || amountEdited || picked
    LaunchedEffect(draft, busy, categories.isEmpty(), hasUserEdit) {
        if (busy || test || !hasUserEdit || (preferDining && categories.isEmpty())) return@LaunchedEffect
        try { draftWrites.withLock { if (!busy) repository.save(record.id, draft) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            diagnostics.error(trace, "保存确认窗草稿", error)
            failure = "草稿保存失败，请重试"
        }
    }

    fun finish(confirm: Boolean?) {
        if (busy || !open) return
        if (confirm == true && parsedAmount == null) {
            failure = "请输入大于 0 的正确金额"
            return
        }
        if (confirm == true && !claimReady) return
        val claim = if (confirm == true && claiming) PaymentClaim(projectId.takeUnless { newProject },
            projectName.trim().takeIf { newProject }, requireNotNull(claimKind).id) else null
        busy = true
        focus.clearFocus()
        val action = when (confirm) {
            true -> if (review) "新的一笔" else "确认"
            false -> if (review) "同一笔，忽略" else "忽略"
            null -> "关闭"
        }
        diagnostics.log(trace, PaymentStep.ACTION, "用户选择$action")
        scope.launch {
            try {
                val done = test || draftWrites.withLock { when (confirm) {
                    true -> {
                        if (claim != null) require(app?.preferencesRepository?.claimEntryEnabled?.first() == true) {
                            "请先在洞察里开启报销"
                        }
                        repository.confirm(record.id, payment, asNew = review, claim = claim)
                    }
                    false -> repository.ignore(record.id)
                    null -> { if (hasUserEdit) repository.save(record.id, draft); true }
                } }
                if (done) {
                    if (confirm == true && !test) feedback?.perform(view, FeedbackCue.Saved)
                    diagnostics.log(trace, PaymentStep.ACTION,
                        if (test) "测试操作完成，未入账" else "$action：处理完成")
                    onClose(confirm != null)
                } else {
                    diagnostics.log(trace, PaymentStep.ACTION, "$action：分类或记录已变更")
                    failure = "分类或待确认记录已变更，请重新选择"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                diagnostics.error(trace, "$action 确认窗", error)
                failure = if (claim != null && error is IllegalArgumentException) error.message ?: "请检查项目和分类" else "暂时无法保存，请重试"
            } finally {
                busy = false
            }
        }
    }
    SideEffect { onBackRequest?.invoke { finish(null) } }

    val dialogWidth = when {
        wide -> 530.dp
        outer -> 368.dp
        else -> 470.dp
    }
    val actionGap = FoldLedgerWorkspaceTokens.ModalSectionGap
    FoldLedgerModalContainer(
        onDismissRequest = { finish(null) },
        modifier = Modifier.widthIn(max = dialogWidth).fillMaxWidth()
            .onGloballyPositioned { onPanelLaidOut?.invoke() },
        presentationOverride = resolveOverlayPresentation(spec),
        dismissOnClickOutside = false,
        size = OverlaySize.AUTO_PAYMENT,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (outer) 7.dp else 10.dp),
        open = open,
        embedded = embedded,
        panelRegion = panelRegion,
        fallbackSafeInsets = fallbackSafeInsets,
        onExitFinished = onExitFinished
    ) {
        val ime = calculateImeAdaptiveSpec(spec, InputSessionMode.AUTO_ACCOUNTING_TEXT_INPUT, rememberImeBottomDp())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Image(painterResource(R.drawable.ic_app_logo), contentDescription = null, Modifier.size(25.dp))
            val direction = if (record.detectedType == com.foldledger.app.core.model.TransactionType.INCOME) "收入" else "支出"
            Text(if (test) "确认支出 · 测试" else if (review) "疑似重复$direction" else if (claiming) "确认报销" else "确认$direction", color = RedesignTokens.InkPrimary,
                fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.weight(1f))
            FoldLedgerIconAction(Icons.Rounded.Close, "关闭确认窗", { finish(null) }, circular = true)
        }
        val compactIme = !wide && ime.isTightVerticalSpace
        val fields: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(if (outer) 5.dp else 8.dp)) {
                if (review) {
                    val prior = comparison
                    HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                    if (record.merchant == null || record.merchant != note) {
                        Text("本次 · ${record.merchant ?: "商户未知"}", color = RedesignTokens.InkPrimary,
                            fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (prior != null) {
                        val delta = if (prior.differenceMs < 1000) "不足 1 秒" else "${prior.differenceMs / 1000} 秒"
                        val amount = if (prior.amount > 0) MoneyFormatter.formatDisplay(prior.amount) else "金额待补"
                        val discountHint = if (prior.amount > record.amountMinor && record.amountMinor > 0L && prior.differenceMs <= 30_000L) {
                            " · 少付 ${MoneyFormatter.formatDisplay(prior.amount - record.amountMinor)} 疑似立减"
                        } else ""
                        val label = if ((record.possibleCount ?: 0) > 1) "${record.possibleCount} 笔相似" else "上一笔"
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$label · ${prior.state}$discountHint", Modifier.weight(1f),
                                color = RedesignTokens.InkSecondary, fontSize = 13.sp)
                            Text("相差 $delta", color = RedesignTokens.InkSecondary, fontSize = 13.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(prior.party ?: "商户未知", Modifier.weight(1f), color = RedesignTokens.InkPrimary,
                                fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(amount, fontSize = 16.sp, color = RedesignTokens.InkPrimary, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text("暂未读取上一笔，请关闭后重试", color = RedesignTokens.InkSecondary, fontSize = 13.sp)
                    }
                }
                if (claiming && choices != null) {
                    HorizontalDivider(color = FoldLedgerColors.WarmLine)
                    Label("报销项目", bold = true)
                    Strip {
                        Pill("＋ 新建", newProject) { newProject = !newProject; failure = null }
                        Pill("无项目", !newProject && projectId == null) { newProject = false; projectId = null; failure = null }
                        choices.active.sortedBy { it.id != projectId }.forEach { project ->
                            Pill(project.name, !newProject && projectId == project.id) {
                                newProject = false; projectId = project.id; failure = null
                            }
                        }
                    }
                    if (newProject) PaymentTextInput(projectName, { projectName = it.take(48); failure = null },
                        "项目名称", "填写新项目名称", Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            .background(RedesignTokens.SoftRecessedBg, FoldLedgerWorkspaceTokens.InsetShape).padding(10.dp))
                    Label("报销类别", bold = true)
                    ClaimCategories(choices.data.categories, kindId) { kindId = it; failure = null }
                    if (claimKind == null || (!newProject && projectId != null && !claimReady))
                        Label("项目或类别已变更，请重新选择")
                } else if (claiming) {
                    Label("请检查报销开关，或切回支出")
                } else if (!compactIme) {
                    val isRecommended = initial.primaryId != null && initial.primaryId == primary && initial.childId == child
                    HorizontalDivider(color = FoldLedgerColors.WarmLine, thickness = FoldLedgerWorkspaceTokens.DividerThickness)
                    if (isRecommended) Text("智能推荐", fontSize = 11.5.sp, color = RedesignTokens.InkSecondary)
                    PaymentCategoryGrid(categories, primary, child) { p, c ->
                        picked = true
                        pickedPrimary = p
                        pickedChild = c
                        feedback?.perform(view, FeedbackCue.Key)
                    }
                }
                failure?.let { Text(it, color = RedesignTokens.DangerRed, fontSize = 12.sp) }
                if (amountEditable && parsedAmount == null) {
                    Text("请输入大于 0 的正确金额", color = RedesignTokens.DangerRed, fontSize = 12.sp)
                }
            }
        }
        val summary: @Composable (Modifier) -> Unit = { modifier ->
            PaymentSummary(
                amountText, { next ->
                    amountEdited = true
                    amountText = next.filter { it.isDigit() || it == '.' }.take(12)
                },
                amountEditable, note, {
                    noteEdited = true
                    note = it.take(80)
                }, wide, outer, ime.isImeVisible, modifier,
                if (record.detectedType == com.foldledger.app.core.model.TransactionType.INCOME) "到账金额" else "实付金额",
                if (record.merchant.isNullOrBlank() && record.suggestedNote.isBlank()) "输入商户或备注" else "填写备注"
            )
        }
        if (wide) {
            Row(
                Modifier.weight(1f, false).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(actionGap)
            ) {
                summary(Modifier.width(152.dp))
                Column(Modifier.weight(1f).verticalScroll(pickScroll)) { fields() }
            }
        } else {
            Column(
                Modifier.weight(1f, false).fillMaxWidth().verticalScroll(pickScroll),
                verticalArrangement = Arrangement.spacedBy(if (outer) 5.dp else if (ime.isImeVisible) 7.dp else 13.dp)
            ) {
                summary(Modifier.fillMaxWidth())
                fields()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(actionGap), modifier = Modifier.fillMaxWidth()) {
            if (wide && !review && choices == null && !claiming) Spacer(Modifier.width(152.dp))
            FoldLedgerTextAction(if (review) "同一笔，忽略" else "忽略", { finish(false) }, Modifier.weight(1f), enabled = !busy && (!review || comparison != null))
            FoldLedgerPrimaryButton(if (test) "测试确认" else if (review) "新的一笔" else if (claiming) "确认报销" else "确认记账",
                { finish(true) }, Modifier.weight(if (review) 1f else if (choices == null && !claiming) 2.35f else 1.65f),
                enabled = !busy && claimReady && (!review || comparison != null) && (test ||
                    (parsedAmount != null && payment.primaryId != null && (claiming || validPrimary != null && (child == null || validChild != null)))))
            if (choices != null || claiming) FoldLedgerSecondaryButton(if (claiming) "切回支出" else "切换报销", {
                focus.clearFocus()
                failure = null
                if (!claiming && choices != null && kindId == null) {
                    projectId = choices.pinned?.id
                    kindId = choices.guess(validPrimary?.name).id
                }
                claiming = !claiming
                scope.launch { pickScroll.scrollTo(0) }
            }, Modifier.weight(if (review) 1f else 1.45f), enabled = !busy)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClaimCategories(rows: List<com.foldledger.app.core.reimbursement.ClaimCategory>,
    selected: Long?, choose: (Long) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row -> Pill(row.name, selected == row.id, icon = { com.foldledger.app.ui.reimbursement.ClaimCategoryIcon(row.name, 18.dp) }) { choose(row.id) } }
    }
}

@Composable
private fun PaymentSummary(
    amountText: String, onAmountChange: (String) -> Unit, amountEditable: Boolean,
    note: String, onNoteChange: (String) -> Unit,
    wide: Boolean, outer: Boolean, ime: Boolean, modifier: Modifier, amountLabel: String,
    notePlaceholder: String = "填写备注"
) {
    val focus = LocalFocusManager.current
    val noteEditor: @Composable (Modifier) -> Unit = { fieldModifier ->
        Row(
            fieldModifier
                .heightIn(min = if (outer) 48.dp else 38.dp)
                .padding(horizontal = if (outer) 0.dp else 12.dp, vertical = if (outer) 0.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (outer) {
                Icon(previewIcon(PreviewIconKey.EDIT), contentDescription = null,
                    tint = RedesignTokens.InkSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
            }
            PaymentTextInput(note, onNoteChange, "账单备注", notePlaceholder,
                Modifier.weight(1f).then(if (outer) Modifier.heightIn(min = 48.dp) else Modifier),
                align = if (outer || wide || ime) TextAlign.Start else TextAlign.Center)
            if (!outer) {
                Spacer(Modifier.width(5.dp))
                Icon(previewIcon(PreviewIconKey.EDIT), contentDescription = null,
                    tint = RedesignTokens.InkMuted, modifier = Modifier.size(14.dp))
            }
        }
    }
    val money: @Composable () -> Unit = {
        val size = when {
            outer && amountText.length > 12 -> 16.sp
            outer && amountText.length > 8 -> 20.sp
            outer && amountText.length > 6 -> 24.sp
            outer -> 30.sp
            wide && amountText.length > 8 -> 20.sp
            wide || ime -> 32.sp
            else -> 44.sp
        }
        if (amountEditable) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("¥", fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary,
                    fontSize = 16.sp, modifier = Modifier.padding(bottom = 3.dp, end = 2.dp))
                BasicTextField(
                    value = amountText,
                    onValueChange = onAmountChange,
                    modifier = Modifier.widthIn(min = 72.dp, max = if (outer) 146.dp else androidx.compose.ui.unit.Dp.Infinity).semantics { contentDescription = "金额" },
                    singleLine = true,
                    cursorBrush = SolidColor(RedesignTokens.InkPrimary),
                    textStyle = TextStyle(
                        color = RedesignTokens.InkPrimary, fontWeight = FontWeight.ExtraBold,
                        fontSize = size, fontFeatureSettings = "tnum"
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    decorationBox = { field ->
                        Box {
                            if (amountText.isEmpty()) Text("0.00", color = RedesignTokens.InkMuted, fontSize = size,
                                fontWeight = FontWeight.ExtraBold)
                            field()
                        }
                    }
                )
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("¥", fontWeight = FontWeight.Bold, color = RedesignTokens.InkPrimary,
                    fontSize = 16.sp, modifier = Modifier.padding(bottom = 3.dp, end = 2.dp))
                Text(amountText, color = RedesignTokens.InkPrimary, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    fontSize = size, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }
    }
    val label: @Composable () -> Unit = {
        Text(amountLabel, color = RedesignTokens.InkSecondary, fontSize = 12.sp)
    }
    if (outer) {
        // Keep the same input nodes during IME changes. A very wide amount gets its own line.
        Layout(content = {
            noteEditor(Modifier)
            Box(contentAlignment = Alignment.CenterEnd,
                modifier = Modifier.semantics { if (!amountEditable) contentDescription = amountLabel }) { money() }
        }, modifier = modifier) { items, bounds ->
            val loose = bounds.copy(minWidth = 0, minHeight = 0)
            val amount = items[1].measure(loose)
            val remaining = bounds.maxWidth - amount.width - 12.dp.roundToPx()
            val stacked = remaining < 112.dp.roundToPx()
            val leftWidth = if (stacked) bounds.maxWidth else remaining
            val editor = items[0].measure(loose.copy(minWidth = leftWidth, maxWidth = leftWidth))
            val height = if (stacked) editor.height + amount.height else maxOf(editor.height, amount.height)
            layout(bounds.maxWidth, height) {
                editor.placeRelative(0, if (stacked) 0 else (height - editor.height) / 2)
                amount.placeRelative(bounds.maxWidth - amount.width,
                    if (stacked) editor.height else (height - amount.height) / 2)
            }
        }
        return
    }
    if (wide) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            label()
            money()
            noteEditor(Modifier.fillMaxWidth())
        }
        return
    }

    // Reposition the same editor when the IME opens so it keeps focus and its input connection.
    Layout(
        content = {
            noteEditor(Modifier)
            money()
            label()
        },
        modifier = modifier
    ) { items, constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val moneyPlaceable = items[1].measure(loose)
        val labelPlaceable = items[2].measure(loose)
        if (ime) {
            val noteStart = (maxOf(moneyPlaceable.width, labelPlaceable.width) + 8.dp.roundToPx()).coerceAtMost(width)
            val noteWidth = width - noteStart
            val notePlaceable = items[0].measure(loose.copy(minWidth = noteWidth, maxWidth = noteWidth))
            val moneyHeight = labelPlaceable.height + moneyPlaceable.height
            val height = maxOf(moneyHeight, notePlaceable.height)
            layout(width, height) {
                labelPlaceable.placeRelative(0, (height - moneyHeight) / 2)
                moneyPlaceable.placeRelative(0, (height - moneyHeight) / 2 + labelPlaceable.height)
                notePlaceable.placeRelative(noteStart, (height - notePlaceable.height) / 2)
            }
        } else {
            val noteWidth = minOf(width, 210.dp.roundToPx())
            val notePlaceable = items[0].measure(loose.copy(minWidth = noteWidth, maxWidth = noteWidth))
            val gap = 4.dp.roundToPx()
            val moneyTop = notePlaceable.height + gap
            val labelTop = moneyTop + moneyPlaceable.height + gap
            layout(width, labelTop + labelPlaceable.height) {
                notePlaceable.placeRelative((width - noteWidth) / 2, 0)
                moneyPlaceable.placeRelative((width - moneyPlaceable.width) / 2, moneyTop)
                labelPlaceable.placeRelative((width - labelPlaceable.width) / 2, labelTop)
            }
        }
    }
}

@Composable
private fun PaymentTextInput(
    value: String, change: (String) -> Unit, label: String, placeholder: String, modifier: Modifier,
    align: TextAlign = TextAlign.Start
) {
    val focus = LocalFocusManager.current
    BasicTextField(
        value, change, modifier.semantics { contentDescription = label },
        singleLine = true, cursorBrush = SolidColor(RedesignTokens.InkPrimary),
        textStyle = TextStyle(color = RedesignTokens.InkPrimary, fontSize = 14.sp,
            fontWeight = FontWeight.Medium, textAlign = align),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        decorationBox = { field ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, Modifier.fillMaxWidth(), color = RedesignTokens.InkSecondary,
                    fontSize = 14.sp, textAlign = align, maxLines = 1)
                field()
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaymentCategoryGrid(
    categories: List<CategoryEntity>,
    primary: Long?,
    child: Long?,
    onSelect: (Long, Long?) -> Unit
) {
    val parents = categories.filter { it.parentId == null }
    val parent = parents.firstOrNull { it.id == primary }
    val children = if (parent == null) emptyList() else categories.filter { it.parentId == parent.id }
    val row = rememberLazyListState()
    LaunchedEffect(parent?.id, parents) {
        if (parent == null) return@LaunchedEffect
        val index = parents.indexOf(parent)
        if (row.layoutInfo.visibleItemsInfo.none { it.index == index && it.offset >= 0 &&
                it.offset + it.size <= row.layoutInfo.viewportEndOffset }) row.scrollToItem(index)
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(parents, key = { it.id }) { category ->
                PrimaryCategoryTile(category = category, selected = category.id == primary,
                    modifier = Modifier.width(68.dp), onClick = {
                        onSelect(category.id, child.takeIf { category.id == primary })
                    })
            }
        }
        if (parent != null && children.isNotEmpty()) key(parent.id) {
            val subRow = rememberLazyListState(children.indexOfFirst { it.id == child } + 1)
            LazyRow(Modifier.fillMaxWidth().clip(FoldLedgerWorkspaceTokens.InsetShape)
                .background(RedesignTokens.SoftRecessedBg), state = subRow,
                contentPadding = PaddingValues(7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                item { SecondaryCategoryChip(parent, child == null,
                    label = "仅选${parent.name}") { onSelect(parent.id, null) } }
                items(children, key = { it.id }) { sub ->
                    SecondaryCategoryChip(sub, child == sub.id) { onSelect(parent.id, sub.id) }
                }
            }
        }
    }
}

@Composable
private fun PrimaryCategoryTile(
    category: CategoryEntity,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val interaction = remember(category.id) { MutableInteractionSource() }
    Column(
        modifier = modifier
            .semantics { contentDescription = category.name }
            .foldTactilePress(interaction)
            .foldChoiceSurface(
                selected = selected,
                shape = FoldLedgerWorkspaceTokens.ControlShape,
                idle = FoldLedgerColors.SheetSurface,
                compact = true
            )
            .foldInteractionLayer(interaction, outline = FoldLedgerWorkspaceTokens.ControlShape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PaymentCategoryIcon(category, 28)
        Text(
            text = category.name,
            color = RedesignTokens.InkPrimary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SecondaryCategoryChip(
    category: CategoryEntity,
    selected: Boolean,
    label: String = category.name,
    onClick: () -> Unit
) {
    val interaction = remember(category.id) { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .semantics { contentDescription = label }
            .foldTactilePress(interaction)
            .then(if (liquidPreview) Modifier.neutralControl(FoldLedgerWorkspaceTokens.PillShape, selected)
                else Modifier.clip(FoldLedgerWorkspaceTokens.PillShape)
                .background(if (selected) FoldLedgerColors.SheetSurface else androidx.compose.ui.graphics.Color.Transparent)
                .border(
                    width = FoldLedgerWorkspaceTokens.DividerThickness,
                    color = if (selected) FoldLedgerColors.InputBorderSubtle else FoldLedgerColors.WarmLine,
                    shape = FoldLedgerWorkspaceTokens.PillShape
                ))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PaymentCategoryIcon(category, 18)
        Text(
            text = label,
            color = RedesignTokens.InkPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PaymentCategoryIcon(category: CategoryEntity, size: Int) {
    CategoryIconView(category.iconKey, CategoryIconSlot.PRIMARY_GRID, category.name,
        contentDescription = null, iconSizeOverride = size.dp)
}
