package com.foldledger.app.ui.moneyflow

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.moneyflow.AllocationDraft
import com.foldledger.app.core.data.moneyflow.MoneyFlowContactSummary
import com.foldledger.app.core.data.moneyflow.MoneyFlowDeleteImpact
import com.foldledger.app.core.data.moneyflow.MoneyFlowEngine
import com.foldledger.app.core.data.moneyflow.MoneyFlowImageStore
import com.foldledger.app.core.data.moneyflow.MoneyFlowItemSummary
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.ui.components.BillioFormFieldRow
import com.foldledger.app.ui.components.BillioFormSelectRow
import com.foldledger.app.ui.components.BillioHeroAmountInput
import com.foldledger.app.ui.components.BillioSectionLabel
import com.foldledger.app.ui.components.FoldLedgerBottomSheet
import com.foldledger.app.ui.components.FoldLedgerDangerButton
import com.foldledger.app.ui.components.FoldLedgerDatePicker
import com.foldledger.app.ui.components.FoldLedgerEntryDateTimePicker
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionKind
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.tintFromToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

private val AVATAR_TOKENS = listOf("gold", "green", "blue", "coral", "violet", "slate")

private fun parseAmountMinorOrNull(raw: String): Long? =
    MoneyFormatter.parseYuanToMinorOrNull(raw.trim())?.takeIf { it > 0L }

private fun formatMinorToEditable(minor: Long): String {
    val yuan = minor / 100L
    val cents = minor % 100L
    return if (cents == 0L) yuan.toString() else "$yuan.${cents.toString().padStart(2, '0')}"
}

/**
 * 新建 / 编辑人物或甲方档案弹层。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoneyFlowContactEditorSheet(
    open: Boolean,
    editing: MoneyFlowContactEntity?,
    initialKind: MoneyFlowContactKind = MoneyFlowContactKind.PERSON,
    imageStore: MoneyFlowImageStore?,
    onDismiss: () -> Unit,
    onSave: (name: String, nickname: String, kind: MoneyFlowContactKind, avatarToken: String, avatarImageId: String, note: String) -> Unit
) {
    var name by rememberSaveable(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var nickname by rememberSaveable(editing?.id) { mutableStateOf(editing?.nickname.orEmpty()) }
    var kind by rememberSaveable(editing?.id) { mutableStateOf(editing?.kindType ?: initialKind) }
    var avatarToken by rememberSaveable(editing?.id) { mutableStateOf(editing?.avatarToken ?: "gold") }
    var avatarImageId by rememberSaveable(editing?.id) { mutableStateOf(editing?.avatarImageId.orEmpty()) }
    var note by rememberSaveable(editing?.id) { mutableStateOf(editing?.note.orEmpty()) }
    var submitting by remember(editing?.id, open) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && imageStore != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    imageStore.saveFromUri(uri, MoneyFlowImageStore.MAX_AVATAR_SIDE_PX)
                }
                if (saved != null) avatarImageId = saved
            }
        }
    }

    FoldLedgerBottomSheet(
        title = if (editing == null) "新建往来对象" else "编辑档案",
        onDismiss = onDismiss,
        size = OverlaySize.FORM,
        open = open,
        footerContent = {
            FoldLedgerPrimaryButton(
                text = if (editing == null) "创建档案" else "保存修改",
                enabled = !submitting && name.trim().isNotEmpty(),
                onClick = {
                    if (submitting) return@FoldLedgerPrimaryButton
                    submitting = true
                    onSave(name.trim(), nickname.trim(), kind, avatarToken, avatarImageId, note.trim())
                },
                modifier = Modifier.fillMaxWidth().testTag("save_contact_btn")
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MoneyFlowAvatar(
                    name = name.ifBlank { if (kind == MoneyFlowContactKind.CLIENT) "甲" else "友" },
                    kind = kind,
                    avatarToken = avatarToken,
                    avatarImageId = avatarImageId,
                    imageStore = imageStore,
                    size = 54.dp
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AVATAR_TOKENS.forEach { token ->
                            val (bg, fg) = tintFromToken(token).colors()
                            val selected = token == avatarToken && avatarImageId.isBlank()
                            val tokenSource = remember(token) { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .then(
                                        if (selected) Modifier.border(BorderStroke(Workspace.SelectedBorderWidth, fg), CircleShape)
                                        else Modifier
                                    )
                                    .clickable(tokenSource, null, role = Role.RadioButton) {
                                        avatarToken = token
                                        avatarImageId = ""
                                    }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactOutlineAction(text = "选择图片头像", onClick = { avatarPicker.launch("image/*") })
                        if (avatarImageId.isNotBlank()) {
                            CompactOutlineAction(text = "恢复文字头像", onClick = { avatarImageId = "" })
                        }
                    }
                }
            }

            BillioSectionLabel("对象身份")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyFlowContactKind.entries.forEach { option ->
                    SelectableChoicePill(
                        label = option.label,
                        selected = kind == option,
                        onClick = { kind = option },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            BillioFormFieldRow(
                label = if (kind == MoneyFlowContactKind.CLIENT) "甲方 / 公司名" else "姓名",
                value = name,
                onValueChange = { name = it.take(32) },
                placeholder = if (kind == MoneyFlowContactKind.CLIENT) "例如：某某科技" else "例如：小王（支持同名独立管理）",
                fieldTestTag = "contact_name_input"
            )
            BillioFormFieldRow(
                label = if (kind == MoneyFlowContactKind.CLIENT) "对接人 / 简称" else "昵称 / 关系",
                value = nickname,
                onValueChange = { nickname = it.take(32) },
                placeholder = "选填，便于快速搜索"
            )
            BillioFormFieldRow(
                label = "备注",
                value = note,
                onValueChange = { note = it.take(240) },
                placeholder = "选填，如开票信息、联系方式等",
                showBottomDivider = false
            )
        }
    }
}

/**
 * 新建 / 编辑商业合作项目弹层。
 */
@Composable
internal fun MoneyFlowProjectEditorSheet(
    open: Boolean,
    contactName: String,
    editing: MoneyFlowProjectEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, note: String) -> Unit
) {
    var name by rememberSaveable(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var note by rememberSaveable(editing?.id) { mutableStateOf(editing?.note.orEmpty()) }
    var submitting by remember(editing?.id, open) { mutableStateOf(false) }
    FoldLedgerBottomSheet(
        title = if (editing == null) "新建合作项目" else "编辑项目",
        subtitle = "归属付款方：$contactName",
        onDismiss = onDismiss,
        size = OverlaySize.FORM,
        open = open,
        footerContent = {
            FoldLedgerPrimaryButton(
                text = if (editing == null) "创建项目" else "保存修改",
                enabled = !submitting && name.trim().isNotEmpty(),
                onClick = {
                    if (submitting) return@FoldLedgerPrimaryButton
                    submitting = true
                    onSave(name.trim(), note.trim())
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BillioFormFieldRow(
                label = "项目名称",
                value = name,
                onValueChange = { name = it.take(40) },
                placeholder = "例如：产品测评项目 / 品牌宣传片"
            )
            BillioFormFieldRow(
                label = "项目备注",
                value = note,
                onValueChange = { note = it.take(200) },
                placeholder = "选填，合同号或排期说明",
                showBottomDivider = false
            )
        }
    }
}

/**
 * 统一新增 / 编辑往来款项弹层（覆盖个人借出/借入/垫付代付 + 商业/个人待收款项）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoneyFlowItemEditorSheet(
    open: Boolean,
    editing: MoneyFlowItemSummary?,
    initialKind: MoneyFlowItemKind,
    initialContactId: Long?,
    contacts: List<MoneyFlowContactSummary>,
    recentTitles: List<String>,
    incomeCategories: List<CategoryEntity>,
    assets: List<AssetAccountEntity>,
    books: List<LedgerBookEntity>,
    imageStore: MoneyFlowImageStore?,
    onCreateInlineContact: (name: String, kind: MoneyFlowContactKind, onCreated: (Long) -> Unit) -> Unit,
    onCreateInlineProject: (contactId: Long, name: String, onCreated: (Long) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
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
        requestKey: String
    ) -> Unit
) {
    val requestKey = remember(editing?.item?.id, open) { UUID.randomUUID().toString() }
    var kind by rememberSaveable(editing?.item?.id, initialKind) {
        mutableStateOf(editing?.item?.kindType ?: initialKind)
    }
    var subType by rememberSaveable(editing?.item?.id, initialKind) {
        mutableStateOf(
            editing?.item?.subType
                ?: if (initialKind == MoneyFlowItemKind.RECEIVABLE) MoneyFlowSubType.COMMERCIAL else MoneyFlowSubType.LOAN
        )
    }
    var selectedContactId by rememberSaveable(editing?.item?.id, initialContactId) {
        mutableStateOf(editing?.item?.contactId ?: initialContactId ?: contacts.firstOrNull()?.contact?.id)
    }
    var selectedProjectId by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.projectId) }
    var title by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.title.orEmpty()) }
    var amountText by rememberSaveable(editing?.item?.id) {
        mutableStateOf(editing?.item?.principalMinor?.let(::formatMinorToEditable).orEmpty())
    }
    var occurredAtMs by rememberSaveable(editing?.item?.id) {
        mutableLongStateOf(editing?.item?.occurredAtEpochMs ?: System.currentTimeMillis())
    }
    var dueDay by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.dueDay) }
    var reminderEnabled by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.reminderEnabled ?: false) }
    var reminderDays by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.reminderDays ?: "1,0") }
    var autoRecordIncome by rememberSaveable(editing?.item?.id, initialKind) {
        mutableStateOf(
            editing?.item?.autoRecordIncome
                ?: (initialKind == MoneyFlowItemKind.RECEIVABLE)
        )
    }
    var incomePrimaryId by rememberSaveable(editing?.item?.id) {
        mutableStateOf(
            editing?.item?.incomePrimaryCategoryId
                ?: incomeCategories.firstOrNull { it.parentId == null && (it.name.contains("副业") || it.name.contains("兼职")) }?.id
                ?: incomeCategories.firstOrNull { it.parentId == null }?.id
        )
    }
    var defaultAssetId by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.defaultAssetId) }
    val defaultLedgerId = remember(books, editing) {
        editing?.item?.defaultLedgerId ?: books.firstOrNull { it.isDefault }?.id
    }
    var note by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.note.orEmpty()) }
    var voucherImageId by rememberSaveable(editing?.item?.id) { mutableStateOf(editing?.item?.voucherImageId.orEmpty()) }

    var inlineNewContactName by rememberSaveable { mutableStateOf("") }
    var showInlineNewContact by rememberSaveable { mutableStateOf(contacts.isEmpty()) }
    var inlineNewProjectName by rememberSaveable { mutableStateOf("") }
    var showInlineNewProject by rememberSaveable { mutableStateOf(false) }
    var showDateTimePicker by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var showAssetSheet by remember { mutableStateOf(false) }
    var submitting by remember(editing?.item?.id, open) { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val voucherPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && imageStore != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { imageStore.saveFromUri(uri) }
                if (saved != null) voucherImageId = saved
            }
        }
    }

    val selectedContact = contacts.firstOrNull { it.contact.id == selectedContactId }
    val selectedProject = selectedContact?.projects?.firstOrNull { it.id == selectedProjectId }
    val parsedAmount = parseAmountMinorOrNull(amountText)
    val confirmation = MoneyFlowEngine.buildCreationConfirmationSentence(
        contactName = selectedContact?.contact?.name ?: inlineNewContactName,
        kind = kind,
        subType = subType,
        amountMinor = parsedAmount,
        title = title,
        projectName = selectedProject?.name,
        autoRecordIncome = autoRecordIncome
    )
    val canSubmit = parsedAmount != null && (selectedContactId != null || inlineNewContactName.trim().isNotEmpty())

    FoldLedgerBottomSheet(
        title = if (editing == null) "记一笔款项往来" else "编辑款项记录",
        onDismiss = onDismiss,
        size = OverlaySize.FORM,
        open = open,
        footerContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FirstPersonConfirmationBanner(sentence = confirmation, kind = kind)
                FoldLedgerPrimaryButton(
                    text = if (editing == null) "确认保存" else "保存修改",
                    enabled = !submitting && canSubmit,
                    onClick = {
                        if (submitting) return@FoldLedgerPrimaryButton
                        val amount = parsedAmount ?: return@FoldLedgerPrimaryButton
                        submitting = true
                        val preservedSubCat = if (incomePrimaryId == editing?.item?.incomePrimaryCategoryId) {
                            editing?.item?.incomeSubCategoryId
                        } else null
                        val preservedMinute = editing?.item?.reminderMinute ?: (9 * 60)
                        val finalize: (Long) -> Unit = { cid ->
                            onSave(
                                cid,
                                kind,
                                subType,
                                amount,
                                occurredAtMs,
                                if (kind == MoneyFlowItemKind.RECEIVABLE) selectedProjectId else null,
                                title.trim(),
                                dueDay,
                                reminderEnabled && dueDay != null,
                                reminderDays,
                                preservedMinute,
                                kind == MoneyFlowItemKind.RECEIVABLE && autoRecordIncome,
                                incomePrimaryId,
                                preservedSubCat,
                                defaultAssetId,
                                defaultLedgerId,
                                note.trim(),
                                voucherImageId,
                                requestKey
                            )
                        }
                        val existingCid = selectedContactId
                        if (existingCid != null) {
                            finalize(existingCid)
                        } else if (inlineNewContactName.trim().isNotEmpty()) {
                            val newKind = if (kind == MoneyFlowItemKind.RECEIVABLE) MoneyFlowContactKind.CLIENT else MoneyFlowContactKind.PERSON
                            onCreateInlineContact(inlineNewContactName.trim(), newKind) { createdId ->
                                selectedContactId = createdId
                                finalize(createdId)
                            }
                        } else {
                            submitting = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("save_item_btn")
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 第一视角明确资金方向（编辑态锁定方向，防历史分配错乱）
            if (editing == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        MoneyFlowItemKind.LENT_OUT to "我借给别人",
                        MoneyFlowItemKind.BORROWED_IN to "别人借给我",
                        MoneyFlowItemKind.RECEIVABLE to "待收款项"
                    ).forEach { (option, label) ->
                        SelectableChoicePill(
                            label = label,
                            selected = kind == option,
                            onClick = {
                                kind = option
                                if (option == MoneyFlowItemKind.RECEIVABLE) {
                                    if (subType !in MoneyFlowSubType.receivableSubTypes) {
                                        subType = MoneyFlowSubType.COMMERCIAL
                                    }
                                    autoRecordIncome = subType.defaultAutoIncome
                                } else {
                                    if (subType !in MoneyFlowSubType.personalSubTypes) {
                                        subType = MoneyFlowSubType.LOAN
                                    }
                                    autoRecordIncome = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "create_kind_${option.name.lowercase()}"
                        )
                    }
                }
            }

            // 大数字金额输入
            BillioHeroAmountInput(
                amountText = amountText,
                onAmountChange = { amountText = it },
                placeholder = "0.00",
                amountTestTag = "item_amount_input"
            )

            // 往来对象选择 + 支持直接内联新建人物/甲方
            if (editing == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BillioSectionLabel(if (kind == MoneyFlowItemKind.RECEIVABLE) "付款方 / 甲方" else "往来人物")
                    CompactOutlineAction(
                        text = if (showInlineNewContact && contacts.isNotEmpty()) "选择已有" else "+ 新建对象",
                        onClick = { showInlineNewContact = !showInlineNewContact }
                    )
                }
                if (showInlineNewContact || contacts.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BillioFormFieldRow(
                            label = if (kind == MoneyFlowItemKind.RECEIVABLE) "新甲方名称" else "新人物姓名",
                            value = inlineNewContactName,
                            onValueChange = {
                                inlineNewContactName = it.take(32)
                                selectedContactId = null
                            },
                            placeholder = if (kind == MoneyFlowItemKind.RECEIVABLE) "如：某某科技" else "如：小王",
                            modifier = Modifier.weight(1f),
                            fieldTestTag = "inline_new_contact_input"
                        )
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        contacts.forEach { c ->
                            SelectableChoicePill(
                                label = c.contact.name,
                                selected = selectedContactId == c.contact.id,
                                onClick = {
                                    selectedContactId = c.contact.id
                                    selectedProjectId = null
                                }
                            )
                        }
                    }
                }
            }

            // 场景类型（普通借款 / 聚餐垫付 / 代购代付 vs 商业项目款 / 劳务稿费 / 报销款 / 代垫返还）
            BillioSectionLabel(if (kind == MoneyFlowItemKind.RECEIVABLE) "款项性质" else "往来类型")
            val subOptions = if (kind == MoneyFlowItemKind.RECEIVABLE) {
                MoneyFlowSubType.receivableSubTypes
            } else {
                MoneyFlowSubType.personalSubTypes
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                subOptions.forEach { st ->
                    SelectableChoicePill(
                        label = st.label,
                        selected = subType == st,
                        onClick = {
                            subType = st
                            if (kind == MoneyFlowItemKind.RECEIVABLE) {
                                autoRecordIncome = st.defaultAutoIncome
                                if (title.isBlank() && st == MoneyFlowSubType.REIMBURSEMENT) {
                                    title = "报销款"
                                }
                            }
                        }
                    )
                }
            }

            // 待收款项专属：可选项目 + 自定义款项名称 + 预设/历史名称记忆
            if (kind == MoneyFlowItemKind.RECEIVABLE) {
                if (selectedContact != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BillioSectionLabel("所属项目（选填）")
                        CompactOutlineAction(
                            text = if (showInlineNewProject) "取消新建" else "+ 新建项目",
                            onClick = { showInlineNewProject = !showInlineNewProject }
                        )
                    }
                    if (showInlineNewProject) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BillioFormFieldRow(
                                label = "项目名",
                                value = inlineNewProjectName,
                                onValueChange = { inlineNewProjectName = it.take(40) },
                                placeholder = "例如：产品测评项目",
                                modifier = Modifier.weight(1f)
                            )
                            CompactPrimaryPill(
                                text = "添加",
                                onClick = {
                                    val clean = inlineNewProjectName.trim()
                                    if (clean.isNotEmpty()) {
                                        onCreateInlineProject(selectedContact.contact.id, clean) { pid ->
                                            selectedProjectId = pid
                                            inlineNewProjectName = ""
                                            showInlineNewProject = false
                                        }
                                    }
                                }
                            )
                        }
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SelectableChoicePill(
                                label = "不归属项目",
                                selected = selectedProjectId == null,
                                onClick = { selectedProjectId = null }
                            )
                            selectedContact.projects.forEach { proj ->
                                SelectableChoicePill(
                                    label = proj.name,
                                    selected = selectedProjectId == proj.id,
                                    onClick = { selectedProjectId = proj.id }
                                )
                            }
                        }
                    }
                }

                BillioFormFieldRow(
                    label = "款项名称",
                    value = title,
                    onValueChange = { title = it.take(40) },
                    placeholder = "可自由输入或点下方常用词（如尾款、稿费）"
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    recentTitles.take(12).forEach { preset ->
                        SelectableChoicePill(
                            label = preset,
                            selected = title == preset,
                            onClick = {
                                title = preset
                                if (preset == "报销款") {
                                    subType = MoneyFlowSubType.REIMBURSEMENT
                                    autoRecordIncome = false
                                }
                            }
                        )
                    }
                }

                // 到账入账方式 + 收入分类 + 资产账户
                FoldLedgerSelectionRow(
                    label = "到账后自动计入收入账单",
                    checked = autoRecordIncome,
                    onCheckedChange = { autoRecordIncome = it },
                    kind = FoldLedgerSelectionKind.Switch
                )
                if (autoRecordIncome) {
                    val catName = incomeCategories.firstOrNull { it.id == incomePrimaryId }?.name ?: "默认收入分类"
                    BillioFormSelectRow(
                        label = "预设收入分类",
                        value = catName,
                        onClick = { showCategorySheet = true }
                    )
                }
                if (assets.isNotEmpty()) {
                    val assetName = assets.firstOrNull { it.id == defaultAssetId }?.name ?: "暂不指定"
                    BillioFormSelectRow(
                        label = "预设收款账户",
                        value = assetName,
                        onClick = { showAssetSheet = true }
                    )
                }
            } else {
                BillioFormFieldRow(
                    label = "事由 / 标题",
                    value = title,
                    onValueChange = { title = it.take(40) },
                    placeholder = "选填，如周末聚餐垫付、代购球鞋"
                )
            }

            if (kind != MoneyFlowItemKind.RECEIVABLE && assets.isNotEmpty()) {
                BillioFormSelectRow(
                    label = if (kind == MoneyFlowItemKind.LENT_OUT) "转出资金账户" else "收款资金账户",
                    value = assets.firstOrNull { it.id == defaultAssetId }?.name ?: "暂不指定",
                    onClick = { showAssetSheet = true }
                )
            }

            // 发生时间 & 约定归还/付款日期 & 到期提醒
            BillioFormSelectRow(
                label = "发生时间",
                value = formatEpochDateTime(occurredAtMs),
                onClick = { showDateTimePicker = true }
            )
            BillioFormSelectRow(
                label = if (kind == MoneyFlowItemKind.RECEIVABLE) "约定付款日期" else "约定归还日期",
                value = dueDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "未设置（选填）",
                mutedValue = dueDay == null,
                onClick = { showDueDatePicker = true }
            )
            if (dueDay != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FoldLedgerSelectionRow(
                        label = "到期本地提醒",
                        checked = reminderEnabled,
                        onCheckedChange = { reminderEnabled = it },
                        kind = FoldLedgerSelectionKind.Switch,
                        modifier = Modifier.weight(1f)
                    )
                    CompactOutlineAction(text = "清除日期", onClick = { dueDay = null; reminderEnabled = false })
                }
                if (reminderEnabled) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("0" to "仅当天", "1,0" to "提前1天+当天", "3,1,0" to "提前3天/1天/当天").forEach { (wire, label) ->
                            SelectableChoicePill(
                                label = label,
                                selected = reminderDays == wire,
                                onClick = { reminderDays = wire }
                            )
                        }
                    }
                }
            }

            BillioFormFieldRow(
                label = "详细备注",
                value = note,
                onValueChange = { note = it.take(300) },
                placeholder = "选填，记录转账方式、约定细节等"
            )

            // 图片凭证
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("图片凭证（选填）", fontSize = 13.5.sp, color = Colors.WarmSecondaryInk, fontWeight = FontWeight.Medium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (voucherImageId.isNotBlank()) {
                        MoneyFlowVoucherThumbnail(
                            imageId = voucherImageId,
                            imageStore = imageStore,
                            onClick = {}
                        )
                        CompactOutlineAction(text = "移除", onClick = { voucherImageId = "" })
                    }
                    CompactOutlineAction(
                        text = if (voucherImageId.isBlank()) "添加凭证" else "更换",
                        onClick = { voucherPicker.launch("image/*") }
                    )
                }
            }
        }
    }

    if (showDateTimePicker) {
        val currentLdt = Instant.ofEpochMilli(occurredAtMs).atZone(ZoneId.systemDefault()).toLocalDateTime()
        FoldLedgerEntryDateTimePicker(
            title = "选择发生日期与时间",
            initialDateTime = currentLdt,
            onPick = { picked: LocalDateTime ->
                occurredAtMs = picked.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                showDateTimePicker = false
            },
            onDismiss = { showDateTimePicker = false }
        )
    }
    if (showDueDatePicker) {
        FoldLedgerDatePicker(
            title = if (kind == MoneyFlowItemKind.RECEIVABLE) "选择约定付款日期" else "选择约定归还日期",
            initial = dueDay?.let(LocalDate::ofEpochDay) ?: LocalDate.now().plusDays(14),
            onPick = { picked ->
                dueDay = picked.toEpochDay()
                reminderEnabled = true
                showDueDatePicker = false
            },
            onDismiss = { showDueDatePicker = false }
        )
    }
    if (showCategorySheet) {
        SimpleChoiceSheet(
            title = "选择预设收入分类",
            options = incomeCategories.filter { it.parentId == null }.map { it.id to it.name },
            selectedId = incomePrimaryId,
            onSelect = { incomePrimaryId = it; showCategorySheet = false },
            onDismiss = { showCategorySheet = false }
        )
    }
    if (showAssetSheet) {
        SimpleChoiceSheet(
            title = "选择预设收款账户",
            options = listOf<Pair<Long?, String>>(null to "暂不指定") + assets.map { it.id to it.name },
            selectedId = defaultAssetId,
            onSelect = { defaultAssetId = it; showAssetSheet = false },
            onDismiss = { showAssetSheet = false }
        )
    }
}

/**
 * 分批归还 / 一次性结清 / 确认收款 / 欠款免除 / 余款核销统一弹层（同时支持编辑既有记录）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoneyFlowSettleSheet(
    open: Boolean,
    contactSummary: MoneyFlowContactSummary,
    direction: MoneyFlowItemKind,
    initialEventType: SettlementEventType,
    preselectedItemId: Long?,
    editingSettlement: MoneyFlowSettlementEntity?,
    incomeCategories: List<CategoryEntity>,
    assets: List<AssetAccountEntity>,
    books: List<LedgerBookEntity>,
    imageStore: MoneyFlowImageStore?,
    onDismiss: () -> Unit,
    onSave: (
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
        requestKey: String
    ) -> Unit
) {
    val requestKey = remember(editingSettlement?.id, open) { UUID.randomUUID().toString() }
    val openItems = remember(contactSummary, direction, editingSettlement) {
        contactSummary.items
            .filter { item ->
                item.item.kindType == direction && !item.item.isCancelled && (
                    item.remainingMinor > 0L ||
                        (editingSettlement != null && item.allocations.any { it.settlement.id == editingSettlement.id })
                    )
            }
            .sortedWith(compareBy<MoneyFlowItemSummary> { it.item.occurredAtEpochMs }.thenBy { it.item.id })
    }
    // 编辑既有记录时，将本条记录原本占用的分配额度加回可用额度上限
    val effectiveRemainingById = remember(openItems, editingSettlement) {
        openItems.associate { summary ->
            val released = if (editingSettlement != null) {
                summary.allocations.filter { it.settlement.id == editingSettlement.id }.sumOf { it.allocation.amountMinor }
            } else 0L
            summary.item.id to (summary.remainingMinor + released)
        }
    }

    val existingEditingAllocs = remember(editingSettlement?.id, openItems) {
        if (editingSettlement == null) emptyList()
        else openItems.mapNotNull { summary ->
            val amt = summary.allocations
                .filter { it.settlement.id == editingSettlement.id }
                .sumOf { it.allocation.amountMinor }
            if (amt > 0L) summary.item.id to amt else null
        }
    }

    var eventType by rememberSaveable(editingSettlement?.id, initialEventType) {
        mutableStateOf(editingSettlement?.eventKind ?: initialEventType)
    }
    var targetSingleItemId by rememberSaveable(editingSettlement?.id, preselectedItemId) {
        mutableStateOf(
            when {
                existingEditingAllocs.size == 1 -> existingEditingAllocs.first().first
                existingEditingAllocs.size > 1 -> null
                preselectedItemId != null -> preselectedItemId
                openItems.size == 1 -> openItems.first().item.id
                else -> null
            }
        )
    }
    var useCustomSplit by rememberSaveable(editingSettlement?.id) {
        mutableStateOf(existingEditingAllocs.size > 1)
    }
    val openItemIds = remember(openItems) { openItems.map { it.item.id } }
    val customSplitMap = remember(editingSettlement?.id, openItemIds) {
        val byItemId = existingEditingAllocs.toMap()
        mutableStateMapOf<Long, String>().apply {
            openItemIds.forEach { id ->
                put(id, byItemId[id]?.let(::formatMinorToEditable).orEmpty())
            }
        }
    }
    var submitting by remember(editingSettlement?.id, open) { mutableStateOf(false) }

    val maxAllowedMinor = remember(targetSingleItemId, effectiveRemainingById) {
        val single = targetSingleItemId
        if (single != null) effectiveRemainingById[single] ?: 0L
        else effectiveRemainingById.values.sum()
    }

    var amountText by rememberSaveable(editingSettlement?.id, preselectedItemId) {
        mutableStateOf(
            editingSettlement?.amountMinor?.let(::formatMinorToEditable)
                ?: preselectedItemId?.let { effectiveRemainingById[it] }?.takeIf { it > 0L }?.let(::formatMinorToEditable)
                ?: ""
        )
    }
    var occurredAtMs by rememberSaveable(editingSettlement?.id) {
        mutableLongStateOf(editingSettlement?.occurredAtEpochMs ?: System.currentTimeMillis())
    }
    val preselectedItem = openItems.firstOrNull { it.item.id == (targetSingleItemId ?: preselectedItemId) } ?: openItems.firstOrNull()
    var recordAsIncome by rememberSaveable(editingSettlement?.id, preselectedItem?.item?.id) {
        mutableStateOf(
            editingSettlement?.recordAsIncome
                ?: (direction == MoneyFlowItemKind.RECEIVABLE && eventType == SettlementEventType.RECEIPT && (preselectedItem?.item?.autoRecordIncome ?: true))
        )
    }
    var incomePrimaryId by rememberSaveable(editingSettlement?.id, preselectedItem?.item?.id) {
        mutableStateOf(
            editingSettlement?.incomePrimaryCategoryId
                ?: preselectedItem?.item?.incomePrimaryCategoryId
                ?: incomeCategories.firstOrNull { it.parentId == null }?.id
        )
    }
    var assetId by rememberSaveable(editingSettlement?.id, preselectedItem?.item?.id) {
        mutableStateOf(editingSettlement?.assetId ?: preselectedItem?.item?.defaultAssetId)
    }
    val ledgerId = remember(books, editingSettlement, preselectedItem) {
        editingSettlement?.ledgerId ?: preselectedItem?.item?.defaultLedgerId ?: books.firstOrNull { it.isDefault }?.id
    }
    var note by rememberSaveable(editingSettlement?.id) { mutableStateOf(editingSettlement?.note.orEmpty()) }
    var voucherImageId by rememberSaveable(editingSettlement?.id) { mutableStateOf(editingSettlement?.voucherImageId.orEmpty()) }
    var showDateTimePicker by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var showAssetSheet by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val voucherPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && imageStore != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { imageStore.saveFromUri(uri) }
                if (saved != null) voucherImageId = saved
            }
        }
    }

    val parsedAmount = if (useCustomSplit) {
        val sum = openItems.sumOf { parseAmountMinorOrNull(customSplitMap[it.item.id].orEmpty()) ?: 0L }
        sum.takeIf { it > 0L }
    } else {
        parseAmountMinorOrNull(amountText)
    }

    val overLimitError = remember(parsedAmount, maxAllowedMinor, useCustomSplit, customSplitMap.toMap()) {
        if (useCustomSplit) {
            val malformed = openItems.firstOrNull { item ->
                val raw = customSplitMap[item.item.id].orEmpty()
                raw.isNotBlank() && parseAmountMinorOrNull(raw) == null
            }
            if (malformed != null) {
                "「${malformed.item.title.ifBlank { malformed.item.subType.label }}」请输入有效正数金额（最多两位小数）"
            } else {
                val bad = openItems.firstOrNull { item ->
                    val v = parseAmountMinorOrNull(customSplitMap[item.item.id].orEmpty()) ?: 0L
                    v > (effectiveRemainingById[item.item.id] ?: 0L)
                }
                bad?.let { "「${it.item.title.ifBlank { it.item.subType.label }}」分配金额超过剩余未结额度" }
            }
        } else if (parsedAmount != null && parsedAmount > maxAllowedMinor) {
            "不能超过当前未结清余额（最多 ${MoneyFormatter.formatDisplay(maxAllowedMinor)}）"
        } else null
    }

    // 计算实时分配预览
    val previewAllocations: List<AllocationDraft> = remember(parsedAmount, targetSingleItemId, useCustomSplit, customSplitMap.toMap(), openItems, effectiveRemainingById) {
        val targetTotal = parsedAmount ?: return@remember emptyList()
        if (targetTotal <= 0L || overLimitError != null) return@remember emptyList()
        if (useCustomSplit) {
            openItems.mapNotNull { item ->
                val v = parseAmountMinorOrNull(customSplitMap[item.item.id].orEmpty()) ?: 0L
                if (v > 0L) AllocationDraft(item.item.id, v) else null
            }
        } else {
            val single = targetSingleItemId
            if (single != null) {
                listOf(AllocationDraft(single, targetTotal))
            } else {
                var left = targetTotal
                val list = mutableListOf<AllocationDraft>()
                for (item in openItems) {
                    if (left <= 0L) break
                    val avail = effectiveRemainingById[item.item.id] ?: 0L
                    val take = minOf(left, avail)
                    if (take > 0L) {
                        list += AllocationDraft(item.item.id, take)
                        left -= take
                    }
                }
                list
            }
        }
    }

    val remainingAfter = parsedAmount?.let { (maxAllowedMinor - it).coerceAtLeast(0L) }
    val confirmation = MoneyFlowEngine.buildSettlementConfirmationSentence(
        contactName = contactSummary.contact.name,
        direction = direction,
        eventType = eventType,
        amountMinor = parsedAmount,
        remainingAfterMinor = remainingAfter,
        recordAsIncome = direction == MoneyFlowItemKind.RECEIVABLE && eventType == SettlementEventType.RECEIPT && recordAsIncome
    )
    val canSubmit = parsedAmount != null && parsedAmount > 0L && overLimitError == null && previewAllocations.isNotEmpty()

    FoldLedgerBottomSheet(
        title = when {
            editingSettlement != null -> "编辑归还 / 收款记录"
            eventType == SettlementEventType.WAIVER -> direction.waiverActionLabel
            eventType == SettlementEventType.WRITE_OFF -> "核销待收余款"
            else -> direction.settlementActionLabel
        },
        subtitle = "对象：${contactSummary.contact.name} · 当前可结 ${MoneyFormatter.formatDisplay(maxAllowedMinor)}",
        onDismiss = onDismiss,
        size = OverlaySize.FORM,
        open = open,
        footerContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (overLimitError != null) {
                    Text(overLimitError, fontSize = 12.sp, color = Colors.DangerRed, fontWeight = FontWeight.Medium)
                } else {
                    FirstPersonConfirmationBanner(sentence = confirmation, kind = direction)
                }
                FoldLedgerPrimaryButton(
                    text = if (editingSettlement == null) "确认记录" else "保存并同步重算",
                    enabled = !submitting && canSubmit,
                    onClick = {
                        if (submitting) return@FoldLedgerPrimaryButton
                        val amt = parsedAmount ?: return@FoldLedgerPrimaryButton
                        submitting = true
                        val customList = if (targetSingleItemId != null || useCustomSplit) previewAllocations else null
                        val preservedSubCat = if (incomePrimaryId == editingSettlement?.incomePrimaryCategoryId) {
                            editingSettlement?.incomeSubCategoryId
                        } else if (incomePrimaryId == preselectedItem?.item?.incomePrimaryCategoryId) {
                            preselectedItem?.item?.incomeSubCategoryId
                        } else null
                        onSave(
                            eventType,
                            amt,
                            occurredAtMs,
                            customList,
                            direction == MoneyFlowItemKind.RECEIVABLE && eventType == SettlementEventType.RECEIPT && recordAsIncome,
                            incomePrimaryId,
                            preservedSubCat,
                            assetId,
                            ledgerId,
                            note.trim(),
                            voucherImageId,
                            requestKey
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("confirm_settle_btn")
                )
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // 新建态允许在「归还/收款」与「免除/核销」间切换
            if (editingSettlement == null) {
                val paidEvent = if (direction == MoneyFlowItemKind.RECEIVABLE) SettlementEventType.RECEIPT else SettlementEventType.REPAYMENT
                val waiveEvent = if (direction == MoneyFlowItemKind.RECEIVABLE) SettlementEventType.WRITE_OFF else SettlementEventType.WAIVER
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChoicePill(
                        label = direction.settlementActionLabel,
                        selected = eventType == paidEvent,
                        onClick = {
                            eventType = paidEvent
                            if (direction == MoneyFlowItemKind.RECEIVABLE) {
                                recordAsIncome = preselectedItem?.item?.autoRecordIncome ?: true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SelectableChoicePill(
                        label = direction.waiverActionLabel,
                        selected = eventType == waiveEvent,
                        onClick = {
                            eventType = waiveEvent
                            recordAsIncome = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (!useCustomSplit) {
                BillioHeroAmountInput(
                    amountText = amountText,
                    onAmountChange = { amountText = it },
                    placeholder = "0.00",
                    amountTestTag = "settle_amount_input"
                )
                // 一键快捷填充：全部结清 / 一半
                if (maxAllowedMinor > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactOutlineAction(
                            text = "全部结清 (${formatCompactMoney(maxAllowedMinor)})",
                            onClick = { amountText = formatMinorToEditable(maxAllowedMinor) }
                        )
                        if (maxAllowedMinor >= 200L) {
                            Spacer(Modifier.size(8.dp))
                            CompactOutlineAction(
                                text = "一半 (${formatCompactMoney(maxAllowedMinor / 2L)})",
                                onClick = { amountText = formatMinorToEditable(maxAllowedMinor / 2L) }
                            )
                        }
                    }
                }
            }

            // 多笔借款/款项分配策略（默认 FIFO，支持指定单笔或自定义分笔）
            if (openItems.size > 1) {
                BillioSectionLabel("多笔款项分配方式")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SelectableChoicePill(
                        label = "最早优先自动分配",
                        selected = !useCustomSplit && targetSingleItemId == null,
                        onClick = { useCustomSplit = false; targetSingleItemId = null }
                    )
                    SelectableChoicePill(
                        label = "自定义分笔金额",
                        selected = useCustomSplit,
                        onClick = { useCustomSplit = true; targetSingleItemId = null }
                    )
                    openItems.forEach { item ->
                        val title = item.item.title.ifBlank { item.item.subType.label }
                        SelectableChoicePill(
                            label = "指定：$title",
                            selected = !useCustomSplit && targetSingleItemId == item.item.id,
                            onClick = {
                                useCustomSplit = false
                                targetSingleItemId = item.item.id
                            }
                        )
                    }
                }

                if (useCustomSplit) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(Workspace.ControlShape)
                            .background(Colors.SoftRecessedBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        openItems.forEach { item ->
                            val avail = effectiveRemainingById[item.item.id] ?: 0L
                            val title = item.item.title.ifBlank { item.item.subType.label }
                            BillioFormFieldRow(
                                label = "$title (剩 ${formatCompactMoney(avail)})",
                                value = customSplitMap[item.item.id].orEmpty(),
                                onValueChange = { customSplitMap[item.item.id] = it },
                                placeholder = "0.00",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                showBottomDivider = item != openItems.last()
                            )
                        }
                    }
                } else if (previewAllocations.size > 1) {
                    val itemMap = openItems.associateBy { it.item.id }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(Workspace.ControlShape)
                            .background(Colors.SoftRecessedBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("本次自动分配明细（按最早发生优先）：", fontSize = 11.5.sp, color = Colors.InkSecondary, fontWeight = FontWeight.Medium)
                        previewAllocations.forEach { alloc ->
                            val target = itemMap[alloc.itemId]
                            val label = target?.item?.title?.ifBlank { target.item.subType.label } ?: "款项"
                            Text(
                                text = "· $label：分配 ${MoneyFormatter.formatDisplay(alloc.amountMinor)}",
                                fontSize = 12.sp,
                                color = Colors.InkPrimary
                            )
                        }
                    }
                }
            }

            // 待收款项确认到账时提供收入记账联动选项
            if (direction == MoneyFlowItemKind.RECEIVABLE && eventType == SettlementEventType.RECEIPT) {
                FoldLedgerSelectionRow(
                    label = "同步生成一笔收入账单",
                    checked = recordAsIncome,
                    onCheckedChange = { recordAsIncome = it },
                    kind = FoldLedgerSelectionKind.Switch
                )
                if (recordAsIncome) {
                    val catName = incomeCategories.firstOrNull { it.id == incomePrimaryId }?.name ?: "默认收入分类"
                    BillioFormSelectRow(
                        label = "收入分类",
                        value = catName,
                        onClick = { showCategorySheet = true }
                    )
                }
            }
            if (eventType.countsAsPaid && assets.isNotEmpty()) {
                BillioFormSelectRow(
                    label = if (direction == MoneyFlowItemKind.BORROWED_IN) "还款资金账户" else "收款资金账户",
                    value = assets.firstOrNull { it.id == assetId }?.name ?: "未指定账户",
                    onClick = { showAssetSheet = true }
                )
            }

            BillioFormSelectRow(
                label = "发生时间（支持补录历史）",
                value = formatEpochDateTime(occurredAtMs),
                onClick = { showDateTimePicker = true }
            )
            BillioFormFieldRow(
                label = "备注",
                value = note,
                onValueChange = { note = it.take(300) },
                placeholder = "选填，如微信转账、银行卡尾号等"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("转账 / 回单凭证（选填）", fontSize = 13.5.sp, color = Colors.WarmSecondaryInk, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (voucherImageId.isNotBlank()) {
                        MoneyFlowVoucherThumbnail(voucherImageId, imageStore, onClick = {})
                        CompactOutlineAction(text = "移除", onClick = { voucherImageId = "" })
                    }
                    CompactOutlineAction(
                        text = if (voucherImageId.isBlank()) "添加凭证" else "更换",
                        onClick = { voucherPicker.launch("image/*") }
                    )
                }
            }
        }
    }

    if (showDateTimePicker) {
        val ldt = Instant.ofEpochMilli(occurredAtMs).atZone(ZoneId.systemDefault()).toLocalDateTime()
        FoldLedgerEntryDateTimePicker(
            title = "选择归还 / 收款时间",
            initialDateTime = ldt,
            onPick = { picked ->
                occurredAtMs = picked.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                showDateTimePicker = false
            },
            onDismiss = { showDateTimePicker = false }
        )
    }
    if (showCategorySheet) {
        SimpleChoiceSheet(
            title = "选择收入分类",
            options = incomeCategories.filter { it.parentId == null }.map { it.id to it.name },
            selectedId = incomePrimaryId,
            onSelect = { incomePrimaryId = it; showCategorySheet = false },
            onDismiss = { showCategorySheet = false }
        )
    }
    if (showAssetSheet) {
        SimpleChoiceSheet(
            title = "选择入账资产账户",
            options = listOf<Pair<Long?, String>>(null to "暂不指定") + assets.map { it.id to it.name },
            selectedId = assetId,
            onSelect = { assetId = it; showAssetSheet = false },
            onDismiss = { showAssetSheet = false }
        )
    }
}

/**
 * 商业待收款项调额 / 取消弹层（甲方少付或项目取消时安全留痕，绝不虚构实际收入）。
 */
@Composable
internal fun MoneyFlowReceivableAdjustSheet(
    open: Boolean,
    summary: MoneyFlowItemSummary,
    onDismiss: () -> Unit,
    onAdjustAmount: (newPrincipalMinor: Long, note: String) -> Unit,
    onToggleCancelled: (cancelled: Boolean, reasonNote: String) -> Unit
) {
    val item = summary.item
    val minAllowed = summary.paidMinor + summary.waivedMinor
    var newAmountText by rememberSaveable(item.id) { mutableStateOf(formatMinorToEditable(item.principalMinor)) }
    var reason by rememberSaveable(item.id) { mutableStateOf("") }
    val parsed = parseAmountMinorOrNull(newAmountText)
    val invalid = parsed == null || parsed < minAllowed

    FoldLedgerBottomSheet(
        title = "调整应收金额 / 取消款项",
        subtitle = "${summary.contactName} · ${item.title.ifBlank { item.subType.label }}",
        onDismiss = onDismiss,
        size = OverlaySize.FORM,
        open = open,
        footerContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!item.isCancelled) {
                    FoldLedgerPrimaryButton(
                        text = "保存调整后的应收金额",
                        enabled = !invalid && parsed != item.principalMinor,
                        onClick = {
                            val next = parsed ?: return@FoldLedgerPrimaryButton
                            val audit = listOf(
                                item.note.trim(),
                                reason.trim().ifEmpty { "应收调整：${formatCompactMoney(item.principalMinor)} → ${formatCompactMoney(next)}" }
                            ).filter { it.isNotEmpty() }.joinToString(" · ")
                            onAdjustAmount(next, audit)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    FoldLedgerSecondaryButton(
                        text = "将此笔标记为「已取消」",
                        onClick = { onToggleCancelled(true, reason.trim().ifEmpty { "款项已取消" }) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    FoldLedgerPrimaryButton(
                        text = "恢复该笔待收款项",
                        onClick = { onToggleCancelled(false, reason.trim()) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "若甲方最终少付部分费用，可调低应收金额或使用「核销余款」，系统保留原约定金额记录且绝不虚构实际收入。",
                fontSize = 12.5.sp,
                color = Colors.InkSecondary
            )
            if (!item.isCancelled) {
                BillioHeroAmountInput(
                    amountText = newAmountText,
                    onAmountChange = { newAmountText = it },
                    placeholder = "0.00"
                )
                if (minAllowed > 0L) {
                    Text(
                        text = "已收与已核销合计 ${MoneyFormatter.formatDisplay(minAllowed)}，新应收金额不得低于此数",
                        fontSize = 11.5.sp,
                        color = if (invalid) Colors.DangerRed else Colors.InkMuted
                    )
                }
            }
            BillioFormFieldRow(
                label = "操作原因",
                value = reason,
                onValueChange = { reason = it.take(120) },
                placeholder = "选填，如甲方尾款折让 / 档期取消",
                showBottomDivider = false
            )
        }
    }
}

/**
 * 涉及历史债务或关联收入账单的显式影响提示确认框。
 */
@Composable
internal fun MoneyFlowDeleteImpactDialog(
    impact: MoneyFlowDeleteImpact?,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (alsoDeleteLinkedIncomeBills: Boolean) -> Unit
) {
    val active = impact ?: return
    var syncDeleteBills by rememberSaveable(active.targetLabel, active.linkedIncomeBillCount) { mutableStateOf(true) }
    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.CONFIRMATION,
        open = true
    ) {
        FoldLedgerModalHeader(title = title, subtitle = active.targetLabel, onClose = onDismiss)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val summaryLines = buildList {
                if (active.itemCount > 0) add("· 将删除 ${active.itemCount} 笔借款 / 待收款项")
                if (active.settlementCount > 0) add("· 将清理或重算 ${active.settlementCount} 笔归还 / 到账 / 免除记录")
                if (active.linkedIncomeBillCount > 0) {
                    add("· 涉及 ${active.linkedIncomeBillCount} 笔自动生成的收入账单（合计 ${MoneyFormatter.formatDisplay(active.linkedIncomeTotalMinor)}）")
                }
            }
            if (summaryLines.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Workspace.ControlShape)
                        .background(Colors.DangerSurfaceSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    summaryLines.forEach { line ->
                        Text(line, fontSize = 12.5.sp, color = Colors.DangerRed, fontWeight = FontWeight.Medium)
                    }
                }
            } else {
                Text("删除后无法撤销，请确认继续。", fontSize = 13.sp, color = Colors.InkSecondary)
            }
            if (active.linkedIncomeBillCount > 0) {
                FoldLedgerSelectionRow(
                    label = "同步撤销已生成的关联收入账单",
                    checked = syncDeleteBills,
                    onCheckedChange = { syncDeleteBills = it },
                    kind = FoldLedgerSelectionKind.Checkbox
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FoldLedgerSecondaryButton("取消", onDismiss, modifier = Modifier.weight(1f))
            FoldLedgerDangerButton("确认删除", { onConfirm(syncDeleteBills) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun SelectableChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val source = remember(label) { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(Workspace.PillShape)
            .background(if (selected) Colors.InkPrimary else Colors.WarmSoftSurface)
            .clickable(source, null, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Colors.SheetSurface else Colors.InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SimpleChoiceSheet(
    title: String,
    options: List<Pair<Long?, String>>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    FoldLedgerBottomSheet(
        title = title,
        onDismiss = onDismiss,
        size = OverlaySize.SELECTION,
        open = true
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEachIndexed { idx, (id, label) ->
                val active = id == selectedId
                val source = remember(id, label) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(Workspace.ControlShape)
                        .background(if (active) Colors.MoneyFlowReceivableSoft else Colors.SheetSurface)
                        .clickable(source, null, role = Role.RadioButton) { onSelect(id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = Colors.InkPrimary
                    )
                    if (active) {
                        Text("已选", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Colors.MoneyFlowReceivableInk)
                    }
                }
                if (idx < options.lastIndex) {
                    HorizontalDivider(color = Colors.WarmLine, thickness = Workspace.DividerThickness)
                }
            }
        }
    }
}
