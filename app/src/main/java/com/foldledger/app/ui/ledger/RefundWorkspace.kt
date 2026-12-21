package com.foldledger.app.ui.ledger

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.RefundCreditPage
import com.foldledger.app.core.data.RefundRepository
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.FLFormRow
import com.foldledger.app.ui.components.FoldLedgerAmount
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerDangerButton
import com.foldledger.app.ui.components.FoldLedgerDatePicker
import com.foldledger.app.ui.components.FoldLedgerDetailRow
import com.foldledger.app.ui.components.FoldLedgerEmptyGraphic
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerMetricTile
import com.foldledger.app.ui.components.FoldLedgerMotion
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerRetainedOverlay
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectField
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.FoldLedgerVisualBar
import com.foldledger.app.ui.components.LocalReduceMotion
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalBillRefundAction = staticCompositionLocalOf<((Long) -> Unit)?> { null }
internal val LocalLedgerRefundCash = staticCompositionLocalOf { 0L }
internal val LocalMonthNetExpense = staticCompositionLocalOf<Long?> { null }

@Composable
internal fun RefundWorkspace(
    billId: Long,
    repository: RefundRepository,
    open: Boolean,
    wide: Boolean,
    onDismiss: () -> Unit,
    onShowOriginal: (Long) -> Unit,
    onSaved: (String) -> Unit
) {
    val history by remember(billId, repository) { repository.observe(billId) }.collectAsStateWithLifecycle(null)
    val original = history?.original
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    var editor by rememberSaveable(billId) { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable(billId) { mutableStateOf<Long?>(null) }
    var amount by rememberSaveable(billId) { mutableStateOf("") }
    var note by rememberSaveable(billId) { mutableStateOf("") }
    var day by rememberSaveable(billId) { mutableStateOf(LocalDate.now().toEpochDay()) }
    var datePicker by rememberSaveable(billId) { mutableStateOf(false) }
    var key by rememberSaveable(billId) { mutableStateOf("") }
    var term by rememberSaveable(billId) { mutableStateOf("") }
    var cursorTime by rememberSaveable(billId) { mutableStateOf<Long?>(null) }
    var cursorId by rememberSaveable(billId) { mutableStateOf<Long?>(null) }
    var page by remember { mutableStateOf<RefundCreditPage?>(null) }
    var error by rememberSaveable(billId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val selected = history?.refunds?.firstOrNull { it.credit.id == selectedId }
    var isCreated by remember(selectedId) { mutableStateOf<Boolean?>(null) }
    val textAmount = MoneyFormatter.parseYuanToMinorOrNull(amount)
    val available = history?.available ?: 0L

    LaunchedEffect(editor, original?.id, term, cursorTime, cursorId) {
        if (editor == "bind" && original != null) {
            page = null
            val cursor = cursorTime?.let { it to (cursorId ?: Long.MAX_VALUE) }
            page = repository.search(original.id, term, cursor)
        }
    }
    LaunchedEffect(selectedId) { isCreated = selectedId?.let { repository.createdCredit(it) } }

    fun dismiss() {
        if (busy) return
        error = null
        when (editor) {
            "edit", "revoke" -> editor = "detail"
            null -> onDismiss()
            else -> editor = null
        }
    }

    fun mutate(message: String, operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
                editor = null
                onSaved(message)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "保存失败，请重试"
            } finally {
                busy = false
            }
        }
    }

    FoldLedgerBottomSheet(
        title = when (editor) {
            "record" -> "记录退款"
            "bind" -> "关联已有入账"
            "detail" -> "退款详情"
            "edit" -> "修改退款"
            "revoke" -> if (isCreated == true) "撤销退款？" else "解除关联？"
            else -> "退款"
        },
        size = if (editor in listOf("record", "edit") && wide) OverlaySize.WORKSPACE else OverlaySize.FORM,
        onDismiss = ::dismiss,
        open = open,
        footerContent = when (editor) {
            "record", "edit" -> ({
                FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("返回", ::dismiss, enabled = !busy)
                    FoldLedgerPrimaryButton("保存退款", {
                        val minor = textAmount ?: return@FoldLedgerPrimaryButton
                        val source = original ?: return@FoldLedgerPrimaryButton
                        val refund = selected
                        mutate("退款已保存") {
                            if (editor == "record") repository.record(source.id, minor, LocalDate.ofEpochDay(day), note, key)
                            else requireNotNull(refund).let { repository.edit(it.credit.id, minor, LocalDate.ofEpochDay(day), note) }
                        }
                    }, Modifier.weight(1f), enabled = !busy && textAmount != null && textAmount > 0L)
                }
            })
            "revoke" -> ({
                FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("返回", ::dismiss, enabled = !busy)
                    FoldLedgerDangerButton(if (isCreated == true) "撤销退款" else "解除关联", {
                        val id = selectedId ?: return@FoldLedgerDangerButton
                        mutate(if (isCreated == true) "退款已撤销" else "已解除关联") { repository.revoke(id) }
                    }, Modifier.weight(1f), enabled = !busy && selectedId != null && isCreated != null)
                }
            })
            null -> if (original != null && available > 0L) ({
                FoldLedgerPanelActions {
                    FoldLedgerSecondaryButton("关联入账", {
                        term = ""; cursorTime = null; cursorId = null; editor = "bind"
                    })
                    FoldLedgerPrimaryButton("记录退款", {
                        key = UUID.randomUUID().toString()
                        amount = ""; note = ""; day = LocalDate.now().toEpochDay(); editor = "record"
                    }, Modifier.weight(1f))
                }
            }) else null
            else -> null
        }
    ) {
        AnimatedContent(
            targetState = editor,
            transitionSpec = {
                if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                else fadeIn(FoldLedgerMotion.settle(FoldLedgerMotion.MICRO_MS)) togetherWith
                    fadeOut(FoldLedgerMotion.depart(FoldLedgerMotion.PANEL_EXIT_MS))
            },
            label = "refund_mode_switch"
        ) { mode ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (mode) {
                    "record", "edit" -> {
                        val editCapacity = available + (if (mode == "edit") selected?.applied ?: 0L else 0L)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FoldLedgerStatusPill(
                                text = "可退 ${MoneyFormatter.formatDisplay(editCapacity)}",
                                tint = FoldLedgerTint.GREEN,
                                iconKey = PreviewIconKey.REFUND
                            )
                            if (editCapacity > 0L) {
                                val fullSrc = remember { MutableInteractionSource() }
                                Row(
                                    modifier = Modifier
                                        .foldTactilePress(fullSrc, enabled = !busy)
                                        .clip(Workspace.PillShape)
                                        .background(Colors.AccentYellowSoft)
                                        .border(Workspace.BorderHairline, Colors.AccentYellow, Workspace.PillShape)
                                        .foldInteractionLayer(fullSrc, !busy, outline = Workspace.PillShape)
                                        .clickable(fullSrc, indication = null, enabled = !busy, role = Role.Button) {
                                            amount = MoneyFormatter.formatEdit(editCapacity)
                                            error = null
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("填入全额", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkPrimary)
                                }
                            }
                        }
                        val amountField: @Composable () -> Unit = {
                            FoldLedgerInputField(
                                value = amount,
                                onValueChange = { amount = it; error = null },
                                label = "退款金额",
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = textAmount != null && textAmount > editCapacity
                            )
                        }
                        val dateField: @Composable () -> Unit = {
                            FoldLedgerSelectField("日期", LocalDate.ofEpochDay(day).toString(), { datePicker = true }, enabled = !busy)
                        }
                        FLFormRow(amountField, dateField)
                        FoldLedgerInputField(note, { note = it.take(500) }, label = "备注（可选）", enabled = !busy)
                    }
                    "bind" -> {
                        FoldLedgerInputField(term, { term = it; cursorTime = null; cursorId = null }, label = "搜索已有入账", enabled = !busy)
                        val rows = page?.rows.orEmpty()
                        if (page != null && rows.isEmpty()) {
                            FoldLedgerEmptyGraphic(PreviewIconKey.SEARCH, "没有可关联的入账", tint = FoldLedgerTint.SLATE)
                        } else if (rows.isNotEmpty()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                rows.forEachIndexed { idx, credit ->
                                    FoldLedgerDetailRow(
                                        title = credit.note.ifBlank { "入账记录" },
                                        value = "+${MoneyFormatter.formatDisplay(credit.amountMinor)}",
                                        subtitle = refundDay(credit.occurredAtEpochMs).toString(),
                                        iconKey = PreviewIconKey.ARROW_DOWN,
                                        tint = FoldLedgerTint.GREEN,
                                        valueTint = Colors.IncomeGreen,
                                        onClick = if (!busy) ({
                                            mutate("已关联退款") { repository.bind(requireNotNull(original).id, credit.id) }
                                        }) else null
                                    )
                                    if (idx < rows.lastIndex) {
                                        HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (cursorTime != null) {
                                FoldLedgerSecondaryButton("第一页", { cursorTime = null; cursorId = null }, Modifier.weight(1f), enabled = !busy)
                            }
                            page?.next?.let { cursor ->
                                FoldLedgerSecondaryButton("下一页", { cursorTime = cursor.first; cursorId = cursor.second }, Modifier.weight(1f), enabled = !busy)
                            }
                        }
                    }
                    "detail" -> selected?.let { refund ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FoldLedgerStatusPill("已退款", FoldLedgerTint.GREEN, iconKey = PreviewIconKey.REFUND)
                                Text(refundDay(refund.credit.occurredAtEpochMs).toString(), fontSize = 12.sp, color = Colors.InkSecondary)
                            }
                            FoldLedgerAmount(refund.credit.amountMinor, display = true, color = Colors.IncomeGreen)
                            if (refund.credit.note.isNotBlank()) {
                                Text(refund.credit.note, fontSize = 13.sp, color = Colors.InkSecondary)
                            }
                        }
                        HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            FoldLedgerDetailRow(
                                title = "修改退款",
                                subtitle = "金额、日期或备注",
                                iconKey = PreviewIconKey.EDIT,
                                tint = FoldLedgerTint.BLUE,
                                onClick = {
                                    amount = MoneyFormatter.formatEdit(refund.credit.amountMinor)
                                    note = refund.credit.note
                                    day = refundDay(refund.credit.occurredAtEpochMs).toEpochDay()
                                    editor = "edit"
                                }
                            )
                            if (isCreated != null) {
                                HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                                FoldLedgerDetailRow(
                                    title = if (isCreated == true) "撤销退款" else "解除关联",
                                    subtitle = "自动恢复原账单净消费",
                                    iconKey = PreviewIconKey.TRASH,
                                    tint = FoldLedgerTint.CORAL,
                                    onClick = { editor = "revoke" }
                                )
                            }
                        }
                    }
                    "revoke" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FoldLedgerIconBadge(PreviewIconKey.ALERT, FoldLedgerTint.CORAL, size = 36.dp, iconSize = 18.dp)
                            Text(
                                text = if (isCreated == true) "撤销后将移除此笔退款，原账单净消费自动恢复。"
                                else "解除后将保留原入账记录，原账单净消费自动恢复。",
                                fontSize = 13.sp,
                                color = Colors.InkPrimary,
                                lineHeight = 19.sp
                            )
                        }
                    }
                    else -> {
                        when {
                            history == null -> FoldLedgerBody("读取中…", secondary = true)
                            original == null -> FoldLedgerEmptyGraphic(PreviewIconKey.REFUND, "未关联原支出", tint = FoldLedgerTint.SLATE)
                            else -> {
                                val refunded = (original.amountMinor - available).coerceAtLeast(0L)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FoldLedgerIconBadge(PreviewIconKey.REFUND, FoldLedgerTint.GREEN, size = 30.dp, iconSize = 15.dp)
                                            Text("净消费", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkSecondary)
                                        }
                                        if (original.note.isNotBlank()) {
                                            Text(
                                                text = original.note,
                                                fontSize = 12.sp,
                                                color = Colors.InkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (available.toString().length < 12) FoldLedgerAmount(available, display = true)
                                    else FoldLedgerBody(MoneyFormatter.formatDisplay(available))
                                    if (original.amountMinor > 0L) {
                                        FoldLedgerVisualBar(
                                            segments = listOf(
                                                refunded.toFloat() to Colors.IncomeGreen,
                                                available.toFloat() to Colors.InkPrimary
                                            ),
                                            height = 6.dp,
                                            animationKey = refunded to available
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text("原扣款", fontSize = 12.sp, color = Colors.InkMuted)
                                            Text(
                                                text = MoneyFormatter.formatDisplay(original.amountMinor),
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Colors.InkPrimary
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text("已退款", fontSize = 12.sp, color = Colors.InkMuted)
                                            Text(
                                                text = MoneyFormatter.formatDisplay(refunded),
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Colors.IncomeGreen
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)

                                if (history?.credit != null) {
                                    FoldLedgerDetailRow(
                                        title = "查看原支出",
                                        subtitle = original.note.ifBlank { refundDay(original.occurredAtEpochMs).toString() },
                                        iconKey = PreviewIconKey.LEDGER,
                                        tint = FoldLedgerTint.GOLD,
                                        onClick = { onShowOriginal(original.id) }
                                    )
                                    HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                                }

                                val refunds = history?.refunds.orEmpty()
                                if (refunds.isEmpty()) {
                                    FoldLedgerEmptyGraphic(
                                        iconKey = PreviewIconKey.REFUND,
                                        title = "暂无退款记录",
                                        tint = FoldLedgerTint.GREEN
                                    )
                                } else {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        refunds.forEachIndexed { idx, refund ->
                                            FoldLedgerDetailRow(
                                                title = "+${MoneyFormatter.formatDisplay(refund.credit.amountMinor)}",
                                                subtitle = listOfNotNull(
                                                    refundDay(refund.credit.occurredAtEpochMs).toString(),
                                                    refund.credit.note.takeIf { it.isNotBlank() }
                                                ).joinToString(" · "),
                                                iconKey = PreviewIconKey.REFUND,
                                                tint = FoldLedgerTint.GREEN,
                                                onClick = {
                                                    selectedId = refund.credit.id
                                                    editor = "detail"
                                                }
                                            )
                                            if (idx < refunds.lastIndex) {
                                                HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        error?.let { msg ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(Workspace.ControlShape)
                    .background(Colors.DangerSurfaceSoft)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(previewIcon(PreviewIconKey.ALERT), null, tint = Colors.DangerRed, modifier = Modifier.size(15.dp))
                Text(msg, fontSize = 12.5.sp, color = Colors.DangerRed)
            }
        }
    }
    FoldLedgerRetainedOverlay(Unit.takeIf { datePicker }) { _, pickerOpen ->
        FoldLedgerDatePicker("退款日期", LocalDate.ofEpochDay(day), onPick = { day = it.toEpochDay(); datePicker = false },
            onDismiss = { datePicker = false }, open = pickerOpen)
    }
}

private fun refundDay(instant: Long) = Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault()).toLocalDate()
