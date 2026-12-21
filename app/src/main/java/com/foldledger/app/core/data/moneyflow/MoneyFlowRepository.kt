package com.foldledger.app.core.data.moneyflow

import androidx.room.withTransaction
import com.foldledger.app.core.data.subscriptions.parseReminderDays
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactKind
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemKind
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowSubType
import com.foldledger.app.core.database.entity.MoneyFlowTitleHistoryEntity
import com.foldledger.app.core.database.entity.SettlementEventType
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * 「款项往来」离线仓储：
 * - 完整管理人物/甲方档案、合作项目、单笔借还/待收款项与独立归还/到账/免除/核销记录；
 * - 严格保持个人借还与未到账款项与普通收支账单隔离；
 * - 商业/个人待收款项在用户主动确认到账且开启「计入收入」时，在同事务中原子生成关联收入账单并支持同步编辑与撤销；
 * - 实现 MoneyFlowAssetLedgerBridge，为未来资产管理模块预留规范的债权/债务头寸与本金流转接口。
 */
class MoneyFlowRepository(
    private val database: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneIdProvider: () -> ZoneId = ZoneId::systemDefault
) : MoneyFlowAssetLedgerBridge {

    private val dao = database.moneyFlowDao()
    private val transactionDao = database.transactionDao()
    private val categoryDao = database.categoryDao()
    private val assetAccountDao = database.assetAccountDao()
    private val ledgerBookDao = database.ledgerBookDao()

    fun observeOverview(todayProvider: () -> LocalDate = { Instant.ofEpochMilli(clock()).atZone(zoneIdProvider()).toLocalDate() }): Flow<MoneyFlowOverviewSnapshot> {
        val coreFlow = combine(
            dao.observeAllContacts(),
            dao.observeAllProjects(),
            dao.observeAllItems(),
            dao.observeAllSettlements(),
            dao.observeAllAllocations()
        ) { contacts, projects, items, settlements, allocations ->
            RawMoneyFlowState(contacts, projects, items, settlements, allocations)
        }
        return combine(coreFlow, dao.observeTitleHistory()) { raw, titles ->
            MoneyFlowEngine.buildSnapshot(
                today = todayProvider(),
                contacts = raw.contacts,
                projects = raw.projects,
                items = raw.items,
                settlements = raw.settlements,
                allocations = raw.allocations,
                titleHistory = titles
            )
        }.distinctUntilChanged()
    }

    suspend fun getSnapshotOnce(
        today: LocalDate = Instant.ofEpochMilli(clock()).atZone(zoneIdProvider()).toLocalDate()
    ): MoneyFlowOverviewSnapshot = database.withTransaction {
        MoneyFlowEngine.buildSnapshot(
            today = today,
            contacts = dao.getAllContactsOnce(),
            projects = dao.getAllProjectsOnce(),
            items = dao.getAllItemsOnce(),
            settlements = dao.getAllSettlementsOnce(),
            allocations = dao.getAllAllocationsOnce(),
            titleHistory = dao.getAllTitleHistoryOnce()
        )
    }

    // --- Asset Bridge Implementation (for future Asset Management linkage) ---

    override fun observeAssetPosition(): Flow<MoneyFlowAssetPosition> =
        observeOverview().map { snapshot ->
            MoneyFlowAssetPosition(
                personalReceivableMinor = snapshot.totalLentOutRemainingMinor,
                commercialReceivableMinor = snapshot.totalReceivableRemainingMinor,
                personalPayableMinor = snapshot.totalBorrowedInRemainingMinor,
                activePersonalCreditorCount = snapshot.lentOutPeopleCount,
                activePersonalDebtorCount = snapshot.borrowedInPeopleCount,
                activeCommercialPayerCount = snapshot.receivablePayerCount,
                asOfEpochMs = clock()
            )
        }.distinctUntilChanged()

    override fun observePrincipalFlowEvents(): Flow<List<MoneyFlowAssetFlowEvent>> =
        combine(dao.observeAllItems(), dao.observeAllSettlements(), ::principalEvents)

    internal suspend fun principalEventsOnce() = principalEvents(dao.getAllItemsOnce(), dao.getAllSettlementsOnce())

    private fun principalEvents(items: List<MoneyFlowItemEntity>, settlements: List<MoneyFlowSettlementEntity>) =
            buildList {
                items.filter { !it.isCancelled && it.kindType != MoneyFlowItemKind.RECEIVABLE }.forEach { item ->
                    val flowKind = if (item.kindType == MoneyFlowItemKind.LENT_OUT) {
                        MoneyFlowAssetFlowKind.PRINCIPAL_LENT_OUT
                    } else {
                        MoneyFlowAssetFlowKind.PRINCIPAL_BORROWED_IN
                    }
                    add(
                        MoneyFlowAssetFlowEvent(
                            eventKey = "item:${item.id}",
                            flowKind = flowKind,
                            assetAccountId = item.defaultAssetId,
                            amountMinor = item.principalMinor,
                            occurredAtEpochMs = item.occurredAtEpochMs,
                            contactId = item.contactId,
                            linkedIncomeTransactionId = null,
                            isPrincipalMovement = true
                        )
                    )
                }
                settlements.filter { it.eventKind.countsAsPaid }.forEach { s ->
                    val flowKind = when {
                        s.directionType == MoneyFlowItemKind.LENT_OUT -> MoneyFlowAssetFlowKind.PRINCIPAL_REPAID_TO_ME
                        s.directionType == MoneyFlowItemKind.BORROWED_IN -> MoneyFlowAssetFlowKind.PRINCIPAL_REPAID_BY_ME
                        !s.recordAsIncome -> MoneyFlowAssetFlowKind.COMMERCIAL_RECEIPT_NON_INCOME
                        else -> null
                    }
                    if (flowKind != null) {
                        add(
                            MoneyFlowAssetFlowEvent(
                                eventKey = "settlement:${s.id}",
                                flowKind = flowKind,
                                assetAccountId = s.assetId,
                                amountMinor = s.amountMinor,
                                occurredAtEpochMs = s.occurredAtEpochMs,
                                contactId = s.contactId,
                                linkedIncomeTransactionId = s.linkedTransactionId,
                                isPrincipalMovement = true
                            )
                        )
                    }
                }
            }.sortedByDescending { it.occurredAtEpochMs }

    // --- Contacts ---

    suspend fun createContact(
        name: String,
        nickname: String = "",
        kind: MoneyFlowContactKind = MoneyFlowContactKind.PERSON,
        avatarToken: String = "gold",
        avatarImageId: String = "",
        note: String = ""
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 32) { "名称需在 1–32 字以内" }
        val now = clock()
        return database.withTransaction {
            dao.insertContact(
                MoneyFlowContactEntity(
                    name = cleanName,
                    nickname = nickname.trim().take(32),
                    contactKind = kind.name,
                    avatarToken = avatarToken.ifBlank { "gold" },
                    avatarImageId = avatarImageId.trim(),
                    note = note.trim().take(240),
                    isArchived = false,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun updateContact(
        contactId: Long,
        name: String,
        nickname: String = "",
        kind: MoneyFlowContactKind,
        avatarToken: String,
        avatarImageId: String = "",
        note: String = ""
    ) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 32) { "名称需在 1–32 字以内" }
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getContactById(contactId)) { "往来对象不存在" }
            dao.updateContact(
                existing.copy(
                    name = cleanName,
                    nickname = nickname.trim().take(32),
                    contactKind = kind.name,
                    avatarToken = avatarToken.ifBlank { existing.avatarToken },
                    avatarImageId = avatarImageId.trim(),
                    note = note.trim().take(240),
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun inspectContactDeleteImpact(contactId: Long): MoneyFlowDeleteImpact = database.withTransaction {
        val contact = requireNotNull(dao.getContactById(contactId)) { "往来对象不存在" }
        val items = dao.getItemsByContact(contactId)
        val settlements = dao.getSettlementsByContact(contactId)
        val linkedTxs = settlements.mapNotNull { it.linkedTransactionId }
            .let { ids -> if (ids.isEmpty()) emptyList() else transactionDao.getByIds(ids).filter { !it.isDeleted } }
        MoneyFlowDeleteImpact(
            targetLabel = contact.name,
            itemCount = items.size,
            settlementCount = settlements.size,
            linkedIncomeBillCount = linkedTxs.size,
            linkedIncomeTotalMinor = linkedTxs.sumOf { it.amountMinor }
        )
    }

    suspend fun deleteContact(contactId: Long, alsoDeleteLinkedIncomeBills: Boolean = true) {
        val now = clock()
        database.withTransaction {
            val settlements = dao.getSettlementsByContact(contactId)
            val linkedIds = settlements.mapNotNull { it.linkedTransactionId }
            if (alsoDeleteLinkedIncomeBills && linkedIds.isNotEmpty()) {
                transactionDao.softDeleteByIds(linkedIds, now)
            }
            dao.deleteContactById(contactId)
        }
    }

    // --- Projects ---

    suspend fun createProject(contactId: Long, name: String, note: String = ""): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 40) { "项目名称需在 1–40 字以内" }
        val now = clock()
        return database.withTransaction {
            val contact = requireNotNull(dao.getContactById(contactId)) { "付款方不存在" }
            val id = dao.insertProject(
                MoneyFlowProjectEntity(
                    contactId = contactId,
                    name = cleanName,
                    note = note.trim().take(200),
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            dao.updateContact(contact.copy(isArchived = false, updatedAtEpochMs = now))
            id
        }
    }

    suspend fun updateProject(projectId: Long, name: String, note: String = "") {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 40) { "项目名称需在 1–40 字以内" }
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getProjectById(projectId)) { "项目不存在" }
            dao.updateProject(existing.copy(name = cleanName, note = note.trim().take(200), updatedAtEpochMs = now))
        }
    }

    suspend fun deleteProject(projectId: Long) {
        database.withTransaction {
            dao.deleteProjectById(projectId)
        }
    }

    // --- Items (Loans / Advances / Receivables) ---

    suspend fun createItem(
        contactId: Long,
        kind: MoneyFlowItemKind,
        subType: MoneyFlowSubType,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        projectId: Long? = null,
        title: String = "",
        dueDay: Long? = null,
        reminderEnabled: Boolean = false,
        reminderDays: String = "1,0",
        reminderMinute: Int = 9 * 60,
        autoRecordIncome: Boolean = (kind == MoneyFlowItemKind.RECEIVABLE && subType.defaultAutoIncome),
        incomePrimaryCategoryId: Long? = null,
        incomeSubCategoryId: Long? = null,
        defaultAssetId: Long? = null,
        defaultLedgerId: Long? = null,
        note: String = "",
        voucherImageId: String = "",
        requestKey: String? = null
    ): Long {
        require(amountMinor > 0L) { "金额必须大于 0" }
        val normalizedReminderDays = normalizeReminderDays(reminderDays)
        val clampedMinute = reminderMinute.coerceIn(0, 23 * 60 + 59)
        val cleanTitle = title.trim().take(40)
        val effectiveAutoIncome = kind == MoneyFlowItemKind.RECEIVABLE && autoRecordIncome
        val now = clock()
        return database.withTransaction {
            if (!requestKey.isNullOrBlank()) {
                dao.getItemByRequestKey(requestKey)?.let { return@withTransaction it.id }
            }
            val contact = requireNotNull(dao.getContactById(contactId)) { "往来对象不存在" }
            val resolvedProjectId = projectId?.takeIf { pid ->
                dao.getProjectById(pid)?.contactId == contactId
            }
            val id = dao.insertItem(
                MoneyFlowItemEntity(
                    contactId = contactId,
                    projectId = resolvedProjectId,
                    kind = kind.name,
                    recordSubType = subType.name,
                    title = cleanTitle,
                    principalMinor = amountMinor,
                    initialPrincipalMinor = amountMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    dueDay = dueDay,
                    reminderEnabled = reminderEnabled && dueDay != null,
                    reminderDays = normalizedReminderDays,
                    reminderMinute = clampedMinute,
                    notificationKey = UUID.randomUUID().toString(),
                    autoRecordIncome = effectiveAutoIncome,
                    incomePrimaryCategoryId = incomePrimaryCategoryId,
                    incomeSubCategoryId = incomeSubCategoryId,
                    defaultAssetId = defaultAssetId,
                    defaultLedgerId = defaultLedgerId,
                    isCancelled = false,
                    note = note.trim().take(300),
                    voucherImageId = voucherImageId.trim(),
                    requestKey = requestKey?.takeIf { it.isNotBlank() },
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            // 如果此前该人物已结清归档，再次产生往来时自动重新激活复用原档案
            dao.updateContact(contact.copy(isArchived = false, updatedAtEpochMs = now))
            if (kind == MoneyFlowItemKind.RECEIVABLE && cleanTitle.isNotEmpty()) {
                recordTitleUsage(cleanTitle, now)
            }
            id
        }
    }

    suspend fun updateItem(
        itemId: Long,
        subType: MoneyFlowSubType,
        principalMinor: Long,
        occurredAtEpochMs: Long,
        projectId: Long? = null,
        title: String = "",
        dueDay: Long? = null,
        reminderEnabled: Boolean = false,
        reminderDays: String = "1,0",
        reminderMinute: Int = 9 * 60,
        autoRecordIncome: Boolean = false,
        incomePrimaryCategoryId: Long? = null,
        incomeSubCategoryId: Long? = null,
        defaultAssetId: Long? = null,
        defaultLedgerId: Long? = null,
        note: String = "",
        voucherImageId: String = ""
    ) {
        require(principalMinor > 0L) { "金额必须大于 0" }
        val normalizedReminderDays = normalizeReminderDays(reminderDays)
        val clampedMinute = reminderMinute.coerceIn(0, 23 * 60 + 59)
        val cleanTitle = title.trim().take(40)
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getItemById(itemId)) { "往来记录不存在" }
            val allocatedTotal = dao.getAllocationsByItem(itemId).sumOf { it.amountMinor }
            require(principalMinor >= allocatedTotal) {
                "调整后的金额不能低于已归还/已免除累计金额（${MoneyFormatter.formatDisplay(allocatedTotal)}）"
            }
            val resolvedProjectId = projectId?.takeIf { pid ->
                dao.getProjectById(pid)?.contactId == existing.contactId
            }
            val effectiveAutoIncome = existing.kindType == MoneyFlowItemKind.RECEIVABLE && autoRecordIncome
            dao.updateItem(
                existing.copy(
                    projectId = resolvedProjectId,
                    recordSubType = subType.name,
                    title = cleanTitle,
                    principalMinor = principalMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    dueDay = dueDay,
                    reminderEnabled = reminderEnabled && dueDay != null,
                    reminderDays = normalizedReminderDays,
                    reminderMinute = clampedMinute,
                    autoRecordIncome = effectiveAutoIncome,
                    incomePrimaryCategoryId = incomePrimaryCategoryId,
                    incomeSubCategoryId = incomeSubCategoryId,
                    defaultAssetId = defaultAssetId,
                    defaultLedgerId = defaultLedgerId,
                    note = note.trim().take(300),
                    voucherImageId = voucherImageId.trim(),
                    updatedAtEpochMs = now
                )
            )
            dao.getContactById(existing.contactId)?.let { contact ->
                dao.updateContact(contact.copy(updatedAtEpochMs = now))
            }
            if (existing.kindType == MoneyFlowItemKind.RECEIVABLE && cleanTitle.isNotEmpty()) {
                recordTitleUsage(cleanTitle, now)
            }
        }
    }

    /**
     * 更新单笔款项的提醒开关与日期，已结清时自动关闭提醒。
     */
    suspend fun updateItemReminder(
        itemId: Long,
        dueDay: Long?,
        reminderEnabled: Boolean,
        reminderDays: String = "1,0",
        reminderMinute: Int = 9 * 60
    ) {
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getItemById(itemId)) { "往来记录不存在" }
            dao.updateItem(
                existing.copy(
                    dueDay = dueDay,
                    reminderEnabled = reminderEnabled && dueDay != null,
                    reminderDays = normalizeReminderDays(reminderDays),
                    reminderMinute = reminderMinute.coerceIn(0, 23 * 60 + 59),
                    updatedAtEpochMs = now
                )
            )
        }
    }

    /**
     * 取消或恢复一笔待收款项（保留原始操作历史，绝不虚构收入）。
     */
    suspend fun setItemCancelled(itemId: Long, cancelled: Boolean, reasonNote: String? = null) {
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getItemById(itemId)) { "往来记录不存在" }
            val nextNote = if (!reasonNote.isNullOrBlank()) {
                listOf(existing.note.trim(), reasonNote.trim()).filter { it.isNotEmpty() }.joinToString(" · ").take(300)
            } else {
                existing.note
            }
            dao.updateItem(
                existing.copy(
                    isCancelled = cancelled,
                    reminderEnabled = if (cancelled) false else existing.reminderEnabled,
                    note = nextNote,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun inspectItemDeleteImpact(itemId: Long): MoneyFlowDeleteImpact = database.withTransaction {
        val item = requireNotNull(dao.getItemById(itemId)) { "往来记录不存在" }
        val allocations = dao.getAllocationsByItem(itemId)
        val affectedSettlementIds = allocations.map { it.settlementId }.distinct()
        val affectedSettlements = affectedSettlementIds.mapNotNull { dao.getSettlementById(it) }
        val linkedTxs = affectedSettlements.mapNotNull { it.linkedTransactionId }
            .let { ids -> if (ids.isEmpty()) emptyList() else transactionDao.getByIds(ids).filter { !it.isDeleted } }
        val label = item.title.ifBlank { item.subType.label }
        MoneyFlowDeleteImpact(
            targetLabel = label,
            itemCount = 1,
            settlementCount = affectedSettlements.size,
            linkedIncomeBillCount = linkedTxs.size,
            linkedIncomeTotalMinor = linkedTxs.sumOf { it.amountMinor }
        )
    }

    /**
     * 删除一笔借款/待收记录，并同步收缩或清理受影响的归还/收款分配及关联收入账单。
     */
    suspend fun deleteItem(itemId: Long, alsoSyncLinkedIncomeBills: Boolean = true) {
        val now = clock()
        database.withTransaction {
            val item = dao.getItemById(itemId) ?: return@withTransaction
            val itemAllocations = dao.getAllocationsByItem(itemId)
            val affectedSettlementIds = itemAllocations.map { it.settlementId }.distinct()
            dao.deleteItemById(itemId)
            // 清理或重新核算受影响的结算事件
            for (sid in affectedSettlementIds) {
                val settlement = dao.getSettlementById(sid) ?: continue
                val remainingAllocs = dao.getAllocationsBySettlement(sid)
                if (remainingAllocs.isEmpty()) {
                    val linkedId = settlement.linkedTransactionId
                    dao.deleteSettlementById(sid)
                    if (alsoSyncLinkedIncomeBills && linkedId != null) {
                        transactionDao.softDelete(linkedId, now)
                    }
                } else {
                    val newTotal = remainingAllocs.sumOf { it.amountMinor }
                    dao.updateSettlement(settlement.copy(amountMinor = newTotal, updatedAtEpochMs = now))
                    val linkedId = settlement.linkedTransactionId
                    if (alsoSyncLinkedIncomeBills && linkedId != null) {
                        transactionDao.getById(linkedId)?.let { tx ->
                            if (!tx.isDeleted) {
                                transactionDao.update(tx.copy(amountMinor = newTotal, updatedAtEpochMs = now))
                            }
                        }
                    }
                }
            }
            dao.getContactById(item.contactId)?.let { contact ->
                dao.updateContact(contact.copy(updatedAtEpochMs = now))
            }
        }
    }

    // --- Settlements (Partial / Full Repayment, Waiver, Receipt + Income Sync, Write-off) ---

    suspend fun recordSettlement(
        contactId: Long,
        direction: MoneyFlowItemKind,
        eventType: SettlementEventType,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        customAllocations: List<AllocationDraft>? = null,
        recordAsIncome: Boolean = (direction == MoneyFlowItemKind.RECEIVABLE && eventType == SettlementEventType.RECEIPT),
        incomePrimaryCategoryId: Long? = null,
        incomeSubCategoryId: Long? = null,
        assetId: Long? = null,
        ledgerId: Long? = null,
        note: String = "",
        voucherImageId: String = "",
        requestKey: String? = null
    ): Long {
        require(amountMinor > 0L) { "金额必须大于 0" }
        val effectiveRecordAsIncome = direction == MoneyFlowItemKind.RECEIVABLE &&
            eventType == SettlementEventType.RECEIPT && recordAsIncome
        val now = clock()
        return database.withTransaction {
            if (!requestKey.isNullOrBlank()) {
                dao.getSettlementByRequestKey(requestKey)?.let { return@withTransaction it.id }
            }
            val contact = requireNotNull(dao.getContactById(contactId)) { "往来对象不存在" }
            val snapshot = buildSnapshotInTransaction()
            val contactSummary = requireNotNull(snapshot.contacts.firstOrNull { it.contact.id == contactId }) {
                "往来对象不存在"
            }
            val openItems = contactSummary.items.filter {
                it.item.kindType == direction && !it.status.isClosed && it.remainingMinor > 0L
            }
            require(openItems.isNotEmpty()) { "该方向下已无未结清款项" }

            val allocations = if (customAllocations == null) {
                MoneyFlowEngine.computeFifoAllocations(openItems, amountMinor)
            } else {
                MoneyFlowEngine.validateAllocations(openItems.associateBy { it.item.id }, customAllocations, amountMinor)
                customAllocations
            }

            var linkedTxId: Long? = null
            var resolvedPrimaryCatId = incomePrimaryCategoryId
            var resolvedSubCatId = incomeSubCategoryId
            if (effectiveRecordAsIncome) {
                val (primaryId, subId) = resolveIncomeCategory(incomePrimaryCategoryId, incomeSubCategoryId)
                resolvedPrimaryCatId = primaryId
                resolvedSubCatId = subId
                val builtNote = buildIncomeBillNote(
                    contactName = contact.name,
                    allocations = allocations,
                    itemsById = openItems.associateBy { it.item.id },
                    userNote = note
                )
                linkedTxId = transactionDao.insert(
                    TransactionEntity(
                        type = TransactionType.INCOME,
                        amountMinor = amountMinor,
                        occurredAtEpochMs = occurredAtEpochMs,
                        primaryCategoryId = primaryId,
                        subCategoryId = subId,
                        note = builtNote,
                        merchant = contact.name,
                        source = TransactionSource.MANUAL,
                        includeInTotals = true,
                        includeInBudget = true,
                        extraMetadataJson = """{"source_module":"money_flow_receivable"}""",
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now
                    )
                )
                bindTransactionExtras(linkedTxId, assetId, ledgerId)
            }

            val settlementId = dao.insertSettlement(
                MoneyFlowSettlementEntity(
                    contactId = contactId,
                    direction = direction.name,
                    eventType = eventType.name,
                    amountMinor = amountMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    recordAsIncome = effectiveRecordAsIncome,
                    linkedTransactionId = linkedTxId,
                    incomePrimaryCategoryId = resolvedPrimaryCatId,
                    incomeSubCategoryId = resolvedSubCatId,
                    assetId = assetId,
                    ledgerId = ledgerId,
                    note = note.trim().take(300),
                    voucherImageId = voucherImageId.trim(),
                    requestKey = requestKey?.takeIf { it.isNotBlank() },
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            dao.insertAllocations(
                allocations.map { draft ->
                    MoneyFlowAllocationEntity(
                        settlementId = settlementId,
                        itemId = draft.itemId,
                        amountMinor = draft.amountMinor
                    )
                }
            )

            // 自动关闭已全部结清款项的提醒开关
            val itemById = openItems.associateBy { it.item.id }
            for (draft in allocations) {
                val target = itemById[draft.itemId] ?: continue
                if (draft.amountMinor >= target.remainingMinor && target.item.reminderEnabled) {
                    dao.updateItem(target.item.copy(reminderEnabled = false, updatedAtEpochMs = now))
                }
            }
            dao.updateContact(contact.copy(updatedAtEpochMs = now))
            settlementId
        }
    }

    /**
     * 编辑既有归还/收款/免除/核销记录，并同步校验余额上限与关联收入账单。
     */
    suspend fun updateSettlement(
        settlementId: Long,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        customAllocations: List<AllocationDraft>? = null,
        recordAsIncome: Boolean,
        incomePrimaryCategoryId: Long? = null,
        incomeSubCategoryId: Long? = null,
        assetId: Long? = null,
        ledgerId: Long? = null,
        note: String = "",
        voucherImageId: String = ""
    ) {
        require(amountMinor > 0L) { "金额必须大于 0" }
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getSettlementById(settlementId)) { "该笔记录不存在" }
            val contact = requireNotNull(dao.getContactById(existing.contactId)) { "往来对象不存在" }
            val direction = existing.directionType
            val effectiveRecordAsIncome = direction == MoneyFlowItemKind.RECEIVABLE &&
                existing.eventKind == SettlementEventType.RECEIPT && recordAsIncome

            // 暂时释放旧分配以准确核算每个款项的可用余额上限
            val oldAllocations = dao.getAllocationsBySettlement(settlementId)
            dao.deleteAllocationsBySettlement(settlementId)

            val snapshot = buildSnapshotInTransaction()
            val contactSummary = requireNotNull(snapshot.contacts.firstOrNull { it.contact.id == existing.contactId }) {
                "往来对象不存在"
            }
            val openItems = contactSummary.items.filter {
                it.item.kindType == direction && !it.status.isClosed && it.remainingMinor > 0L
            }
            val openMap = openItems.associateBy { it.item.id }
            val newAllocations = if (customAllocations != null) {
                MoneyFlowEngine.validateAllocations(openMap, customAllocations, amountMinor)
                customAllocations
            } else if (oldAllocations.size == 1 && openMap[oldAllocations.first().itemId]?.let { it.remainingMinor >= amountMinor } == true) {
                listOf(AllocationDraft(oldAllocations.first().itemId, amountMinor))
            } else {
                MoneyFlowEngine.computeFifoAllocations(openItems, amountMinor)
            }

            var linkedTxId = existing.linkedTransactionId
            var resolvedPrimaryCatId = incomePrimaryCategoryId
            var resolvedSubCatId = incomeSubCategoryId
            val builtNote = buildIncomeBillNote(contact.name, newAllocations, openMap, note)

            if (effectiveRecordAsIncome) {
                val (primaryId, subId) = resolveIncomeCategory(incomePrimaryCategoryId, incomeSubCategoryId)
                resolvedPrimaryCatId = primaryId
                resolvedSubCatId = subId
                val existingTx = linkedTxId?.let { transactionDao.getById(it) }
                if (existingTx != null && !existingTx.isDeleted) {
                    transactionDao.update(
                        existingTx.copy(
                            amountMinor = amountMinor,
                            occurredAtEpochMs = occurredAtEpochMs,
                            primaryCategoryId = primaryId,
                            subCategoryId = subId,
                            note = builtNote,
                            merchant = contact.name,
                            updatedAtEpochMs = now
                        )
                    )
                    bindTransactionExtras(existingTx.id, assetId, ledgerId)
                } else {
                    linkedTxId = transactionDao.insert(
                        TransactionEntity(
                            type = TransactionType.INCOME,
                            amountMinor = amountMinor,
                            occurredAtEpochMs = occurredAtEpochMs,
                            primaryCategoryId = primaryId,
                            subCategoryId = subId,
                            note = builtNote,
                            merchant = contact.name,
                            source = TransactionSource.MANUAL,
                            includeInTotals = true,
                            includeInBudget = true,
                            extraMetadataJson = """{"source_module":"money_flow_receivable"}""",
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )
                    bindTransactionExtras(linkedTxId, assetId, ledgerId)
                }
            } else if (linkedTxId != null) {
                // 用户改为不计入收入时同步软删关联收入账单，防止虚增收入
                transactionDao.softDelete(linkedTxId, now)
                linkedTxId = null
            }

            dao.updateSettlement(
                existing.copy(
                    amountMinor = amountMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    recordAsIncome = effectiveRecordAsIncome,
                    linkedTransactionId = linkedTxId,
                    incomePrimaryCategoryId = resolvedPrimaryCatId,
                    incomeSubCategoryId = resolvedSubCatId,
                    assetId = assetId,
                    ledgerId = ledgerId,
                    note = note.trim().take(300),
                    voucherImageId = voucherImageId.trim(),
                    updatedAtEpochMs = now
                )
            )
            dao.insertAllocations(
                newAllocations.map { draft ->
                    MoneyFlowAllocationEntity(
                        settlementId = settlementId,
                        itemId = draft.itemId,
                        amountMinor = draft.amountMinor
                    )
                }
            )
            dao.updateContact(contact.copy(updatedAtEpochMs = now))
        }
    }

    suspend fun deleteSettlement(settlementId: Long, alsoDeleteLinkedIncomeBill: Boolean = true) {
        val now = clock()
        database.withTransaction {
            val existing = dao.getSettlementById(settlementId) ?: return@withTransaction
            val linkedTxId = existing.linkedTransactionId
            dao.deleteSettlementById(settlementId)
            if (alsoDeleteLinkedIncomeBill && linkedTxId != null) {
                transactionDao.softDelete(linkedTxId, now)
            }
            dao.getContactById(existing.contactId)?.let { contact ->
                dao.updateContact(contact.copy(updatedAtEpochMs = now))
            }
        }
    }

    // --- Helpers ---

    private suspend fun buildSnapshotInTransaction(): MoneyFlowOverviewSnapshot {
        val today = Instant.ofEpochMilli(clock()).atZone(zoneIdProvider()).toLocalDate()
        return MoneyFlowEngine.buildSnapshot(
            today = today,
            contacts = dao.getAllContactsOnce(),
            projects = dao.getAllProjectsOnce(),
            items = dao.getAllItemsOnce(),
            settlements = dao.getAllSettlementsOnce(),
            allocations = dao.getAllAllocationsOnce(),
            titleHistory = dao.getAllTitleHistoryOnce()
        )
    }

    private suspend fun resolveIncomeCategory(
        requestedPrimaryId: Long?,
        requestedSubId: Long?
    ): Pair<Long, Long?> {
        val allCategories = categoryDao.getAllOnce()
        val incomePrimaries = allCategories.filter { !it.isArchived && it.type == TransactionType.INCOME && it.parentId == null }
        val primary = requestedPrimaryId?.let { id -> incomePrimaries.firstOrNull { it.id == id } }
            ?: incomePrimaries.firstOrNull { it.name.contains("副业") || it.name.contains("兼职") || it.name.contains("项目") }
            ?: incomePrimaries.firstOrNull()
            ?: allCategories.firstOrNull { it.type == TransactionType.INCOME && it.parentId == null }
            ?: error("请先在分类管理中保留至少一个收入一级分类")
        val sub = requestedSubId?.let { id ->
            allCategories.firstOrNull { it.id == id && it.parentId == primary.id && it.type == TransactionType.INCOME }
        }
        return primary.id to sub?.id
    }

    private suspend fun bindTransactionExtras(transactionId: Long, assetId: Long?, ledgerId: Long?) {
        if (assetId != null && assetAccountDao.getById(assetId) != null) {
            assetAccountDao.bindTransactionAsset(TransactionAssetEntity(transactionId, assetId))
        } else {
            assetAccountDao.unbindTransactionAsset(transactionId)
        }
        val resolvedLedgerId = ledgerId?.takeIf { ledgerBookDao.getBookById(it) != null }
            ?: ledgerBookDao.getDefaultBook()?.id
        if (resolvedLedgerId != null) {
            ledgerBookDao.bindTransactionLedger(TransactionLedgerEntity(transactionId, resolvedLedgerId))
        }
    }

    private suspend fun recordTitleUsage(title: String, now: Long) {
        val prev = dao.getTitleHistory(title)
        dao.upsertTitleHistory(
            MoneyFlowTitleHistoryEntity(
                title = title,
                useCount = (prev?.useCount ?: 0) + 1,
                lastUsedAtEpochMs = now
            )
        )
    }

    private fun buildIncomeBillNote(
        contactName: String,
        allocations: List<AllocationDraft>,
        itemsById: Map<Long, MoneyFlowItemSummary>,
        userNote: String
    ): String {
        val titles = allocations.mapNotNull { draft ->
            itemsById[draft.itemId]?.let { summary ->
                val proj = summary.projectName?.takeIf { it.isNotBlank() }
                val label = summary.item.title.ifBlank { summary.item.subType.label }
                if (proj != null) "$proj·$label" else label
            }
        }.distinct()
        val prefix = if (titles.isNotEmpty()) "$contactName · ${titles.joinToString("/")}" else "$contactName 收款"
        return listOf(prefix, userNote.trim()).filter { it.isNotEmpty() }.joinToString(" - ").take(120)
    }

    private fun normalizeReminderDays(raw: String): String {
        val parsed = parseReminderDays(raw).orEmpty()
        return if (parsed.isEmpty()) "1,0" else parsed.joinToString(",")
    }

    private data class RawMoneyFlowState(
        val contacts: List<MoneyFlowContactEntity>,
        val projects: List<MoneyFlowProjectEntity>,
        val items: List<MoneyFlowItemEntity>,
        val settlements: List<MoneyFlowSettlementEntity>,
        val allocations: List<MoneyFlowAllocationEntity>
    )
}
