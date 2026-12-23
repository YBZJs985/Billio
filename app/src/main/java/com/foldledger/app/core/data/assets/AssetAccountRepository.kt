package com.foldledger.app.core.data.assets

import androidx.room.withTransaction
import com.foldledger.app.core.data.sumMinorOf
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.AssetAccountKind
import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import kotlinx.coroutines.flow.Flow
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.data.moneyflow.*
import java.time.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Credit settlements carry cycle state. Imported records belong to their rollback batch.
internal val AssetTransferEntity.canDeleteIndividually: Boolean
    get() = transferKind == TransferKind.TRANSFER && originKey?.startsWith("qianji:") != true

internal val AssetTransferEntity.canEditAmount: Boolean
    get() = canDeleteIndividually && originKey == null && (!isRecurringTransfer || cycleKey != null)

data class JarBalanceEdit(val expected: Long, val target: Long)

data class AssetAccountOverview(
    val account: AssetAccountEntity,
    val currentBalanceMinor: Long,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val txCount: Int
) {
    val isCreditCard: Boolean get() = account.accountGroup == AccountGroup.CREDIT
    val creditDebtMinor: Long get() = if (isCreditCard) (-currentBalanceMinor).coerceAtLeast(0L) else 0L
    val availableCreditMinor: Long?
        get() = account.creditLimitMinor?.let { limit ->
            (limit + currentBalanceMinor - account.installmentRemainingMinor).coerceAtLeast(0L)
        }
}

data class AssetPortfolioSnapshot(
    val accounts: List<AssetAccountOverview>,
    val totalAssetsMinor: Long,
    val totalLiabilitiesMinor: Long,
    val netWorthMinor: Long,
    val recentTransfers: List<AssetTransferEntity>,
    val prefs: AssetPreferences = AssetPreferences(),
    val installments: Long = 0,
    val claims: Long = 0,
    val payables: Long = 0,
    val pendingClaims: Long = 0
) {
    val freeFundsMinor get() = groupBalance(AccountGroup.FUND)
    val reservedMinor get() = groupBalance(AccountGroup.SAVINGS_POCKET)
    private fun groupBalance(group: AccountGroup) = accounts.filter {
        !it.account.isArchived && it.account.accountGroup == group
    }.sumMinorOf { it.currentBalanceMinor }
    val creditDebt get() = accounts.filter { it.account.includeInNetWorth && !it.account.isArchived }.sumMinorOf { it.creditDebtMinor }
}

class AssetAccountRepository(
    private val database: FoldLedgerDatabase,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val dao = database.assetAccountDao()
    internal suspend fun activeForMatching() = dao.getAllAccountsOnce().filterNot { it.isArchived }
    internal val pocketCategories = database.categoryDao().observeAllActive()
    internal val pockets get() = Pockets(database, clock)
    private val seedMutex = Mutex()

    suspend fun ensureStarterAccountsSeeded(alreadySeededOnce: Boolean, markSeeded: suspend () -> Unit) {
        if (alreadySeededOnce || dao.countAll() > 0) return
        seedMutex.withLock {
            if (dao.countAll() > 0) {
                markSeeded()
                return
            }
            val now = clock()
            database.withTransaction {
                if (dao.countAll() > 0) return@withTransaction
                dao.insertAccounts(
                    listOf(
                        AssetAccountEntity(
                            name = "微信",
                            kind = AssetAccountKind.WECHAT.name,
                            iconKey = AssetAccountKind.WECHAT.defaultIconKey,
                            colorToken = AssetAccountKind.WECHAT.defaultColorToken,
                            initialBalanceMinor = 0L,
                            isDefault = true,
                            sortOrder = 0,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        ),
                        AssetAccountEntity(
                            name = "支付宝",
                            kind = AssetAccountKind.ALIPAY.name,
                            iconKey = AssetAccountKind.ALIPAY.defaultIconKey,
                            colorToken = AssetAccountKind.ALIPAY.defaultColorToken,
                            initialBalanceMinor = 0L,
                            isDefault = false,
                            sortOrder = 1,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        ),
                        AssetAccountEntity(
                            name = "银行卡",
                            kind = AssetAccountKind.BANK_CARD.name,
                            iconKey = AssetAccountKind.BANK_CARD.defaultIconKey,
                            colorToken = AssetAccountKind.BANK_CARD.defaultColorToken,
                            initialBalanceMinor = 0L,
                            isDefault = false,
                            sortOrder = 2,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )
                )
            }
            markSeeded()
        }
    }

    fun observeActiveAccounts(): Flow<List<AssetAccountEntity>> =
        dao.observeActiveAccounts().distinctUntilChanged()

    fun observeTransactionAssetMap(): Flow<Map<Long, Long>> =
        dao.observeAllTransactionAssets()
            .map { rows -> rows.associate { it.transactionId to it.assetId } }
            .distinctUntilChanged()

    fun observePortfolio(includeArchived: Boolean = false): Flow<AssetPortfolioSnapshot> =
        database.invalidationTracker.createFlow(
            "saving_entries", "claim_batches", "claim_prefs", "claims", "asset_accounts", "asset_preferences", "transactions", "transaction_assets", "asset_transfers",
            "money_flow_items", "money_flow_settlements", "money_flow_allocations", "money_flow_contacts"
        ).map { snapshot(includeArchived) }.distinctUntilChanged()

    suspend fun <T> atomic(action: suspend () -> T) = database.withTransaction { action() }

    fun jarHistory(id: Long, limit: Int) = dao.jarHistory(id, limit)
    fun bills(id: Long, limit: Int) = dao.bills(id, limit)
    fun transfers(id: Long, limit: Int) = dao.transfers(id, limit)
    fun executions() = dao.executions()

    suspend fun preferences(change: (AssetPreferences) -> AssetPreferences) = atomic {
        dao.savePreferences(change(dao.preferences() ?: AssetPreferences()))
    }

    // One consistent read for the dashboard, the scheduler and AI, including all transfer history.
    suspend fun snapshot(includeArchived: Boolean = false): AssetPortfolioSnapshot = atomic {
        val prefs = dao.preferences() ?: AssetPreferences()
        val movement = MoneyFlowRepository(database, clock)
        val positions = if (prefs.includeClaims) movement.getSnapshotOnce() else null
        val principal = movement.principalEventsOnce().groupBy { it.assetAccountId }
        val flows = dao.flows().associateBy { it.assetId }
        val reimbursement = database.claimDao()
        val receipts = reimbursement.batches().groupBy { it.accountId }
        val pending = if (reimbursement.prefs().firstOrNull()?.netWorth == true)
            reimbursement.costs().filter { it.actual == null }.sumMinorOf { it.amount } else 0L
        val transfers = dao.deltas().associateBy { it.assetId }
        val rows = dao.getAllAccountsOnce().filter { includeArchived || !it.isArchived }.map { a ->
            val flow = flows[a.id]
            val income = flow?.incomeMinor ?: 0L
            val expense = flow?.expenseMinor ?: 0L
            val cash = principal[a.id].orEmpty().sumMinorOf {
                when (it.flowKind) {
                    MoneyFlowAssetFlowKind.PRINCIPAL_LENT_OUT,
                    MoneyFlowAssetFlowKind.PRINCIPAL_REPAID_BY_ME -> -it.amountMinor
                    else -> it.amountMinor
                }
            }
            val balance = Math.addExact(Math.addExact(a.initialBalanceMinor, income - expense),
                Math.addExact(transfers[a.id]?.deltaMinor ?: 0L, Math.addExact(cash, receipts[a.id].orEmpty().sumMinorOf { it.total })))
            AssetAccountOverview(a, balance, expense, income, flow?.txCount ?: 0)
        }
        val counted = rows.filter { !it.account.isArchived && it.account.includeInNetWorth }
        val installments = counted.filter { it.isCreditCard }.sumMinorOf { it.account.installmentRemainingMinor }
        val claims = positions?.let { it.totalLentOutRemainingMinor + it.totalReceivableRemainingMinor } ?: 0L
        val payables = positions?.totalBorrowedInRemainingMinor ?: 0L
        val assets = counted.sumMinorOf { it.currentBalanceMinor.coerceAtLeast(0L) } + claims + pending
        val liabilities = counted.sumMinorOf { -it.currentBalanceMinor.coerceAtMost(0L) } + payables +
            if (prefs.includeInstallments) installments else 0L
        AssetPortfolioSnapshot(rows, assets, liabilities, assets - liabilities, dao.recent(), prefs, installments, claims, payables, pending)
    }

    suspend fun saveAccount(input: AssetAccountEntity, balanceEdit: JarBalanceEdit? = null): Long = atomic {
        val value = preparePocket(input)
        if (balanceEdit != null) require(value.pocket != null && value.id != 0L) { "存钱罐已变更" }
        require(value.includeInNetWorth || dao.getAllAccountsOnce().none {
            it.pocket?.autoDepositSourceAccountId == value.id
        }) { "请先更换存钱罐的扣款账户" }
        val before = if (value.id == 0L) null else requireNotNull(dao.getById(value.id)) { "账户已变更" }
        require(value.name.isNotBlank() && value.name.length <= 24) { "请填写账户名称（最多 24 字）" }
        require(value.billingDay?.let { it in 1..31 } != false && value.repaymentDay?.let { it in 1..31 } != false)
        require(value.installmentRemainingMinor >= 0 && value.remindDaysBefore in listOf(1,3,5))
        require(before == null || before.accountGroup == value.accountGroup) { "不能更改已有账户分组" }
        if (value.autoRepayEnabled) {
            require(value.accountGroup == AccountGroup.CREDIT && value.repaymentDay != null) { "请选择还款日" }
            val source = value.autoRepaySourceAccountId?.let { dao.getById(it) }
            require(source != null && !source.isArchived && source.accountGroup == AccountGroup.FUND) { "请选择扣款资金账户" }
            require(value.autoRepayMode != AutoRepayMode.FIXED_AMOUNT || (value.autoRepayFixedAmountMinor ?: 0L) > 0L) { "请填写定额金额" }
        }
        val now = clock()
        if (before == null) {
            val all = dao.getAllAccountsOnce()
            dao.insertAccount(value.copy(createdAtEpochMs = now, updatedAtEpochMs = now,
                sortOrder = (all.maxOfOrNull { it.sortOrder } ?: -1) + 1, isDefault = all.isEmpty() && value.pocket == null))
        } else {
            // Reconcile the displayed total once. Keep postings (and the paired account) untouched.
            val opening = if (balanceEdit != null) {
                val current = snapshot().accounts.single { it.account.id == value.id }.currentBalanceMinor
                require(current == balanceEdit.expected) { "存钱罐余额已变化，请重新打开核对" }
                require(balanceEdit.target in 0L..99999999999L) { "请输入有效的当前余额" }
                Math.addExact(before.initialBalanceMinor, Math.subtractExact(balanceEdit.target, current))
            } else before.initialBalanceMinor
            dao.updateAccount(value.copy(initialBalanceMinor = opening, isDefault = before.isDefault,
                lastSettledCycleKey = before.lastSettledCycleKey, lastExecutedCycleKey = before.lastExecutedCycleKey,
                lastReminderKey = before.lastReminderKey, updatedAtEpochMs = now))
            value.id
        }
    }

    private suspend fun preparePocket(input: AssetAccountEntity): AssetAccountEntity {
        if (input.accountGroup != AccountGroup.SAVINGS_POCKET) {
            require(input.pocket == null)
            return input
        }
        var rule = input.pocket ?: PocketRule()
        // Template selection is provisional until the user saves. Resolve it inside this transaction.
        val template = when (rule.payoutCategoryId) {
            -1L -> "车贷"
            -2L -> "保费"
            else -> null
        }
        if (template != null) {
            val cats = database.categoryDao()
            suspend fun ensure(name: String, parent: Long?, icon: String): Long {
                val type = com.foldledger.app.core.model.TransactionType.EXPENSE
                return cats.getAllActiveOnce().firstOrNull { it.name == name && it.parentId == parent && it.type == type }?.id
                    ?: cats.insert(CategoryEntity(parentId = parent, type = type, name = name, iconKey = icon,
                        colorToken = "gold", createdAtEpochMs = clock(), updatedAtEpochMs = clock()))
            }
            val car = ensure("汽车", null, "a10_purchase")
            rule = rule.copy(payoutCategoryId = car, payoutSubCategoryId = ensure(template, car,
                if (template == "车贷") "a10_purchase" else "a10_insurance"))
        }
        val old = dao.getById(input.id)?.pocket
        val source = rule.autoDepositSourceAccountId?.let { dao.getById(it) }
        require(rule.valid(source) && (rule.standalone || input.includeInNetWorth) && (old != null || input.initialBalanceMinor >= 0)) {
            "请核对金额、支取规则及计入净资产的扣款账户"
        }
        val today = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate()
        var configured = rule.copy(correctedDays = old?.correctedDays ?: rule.correctedDays).start(old, today)
        val due = configured.nextPayout
        if (due != null && dao.payoutExists("pocket:${input.id}:$due")) {
            configured = configured.copy(nextPayout = configured.dueOnOrAfter(LocalDate.ofEpochDay(due + 1))?.toEpochDay())
        }
        return input.copy(pocket = configured)
    }

    suspend fun createAccount(
        name: String,
        kind: AssetAccountKind,
        initialBalanceMinor: Long,
        creditLimitMinor: Long? = null,
        billingDay: Int? = null,
        repaymentDay: Int? = null,
        lastFour: String = "",
        includeInNetWorth: Boolean = true,
        colorToken: String = kind.defaultColorToken,
        iconKey: String = kind.defaultIconKey,
        note: String = ""
    ): Long {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 24) { "账户名称需在 1–24 字以内" }
        val cleanTail = lastFour.filter { it.isDigit() }.takeLast(4)
        val now = clock()
        return database.withTransaction {
            val existing = dao.getAllAccountsOnce()
            val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            dao.insertAccount(
                AssetAccountEntity(
                    name = cleanName,
                    kind = kind.name,
                    iconKey = iconKey.ifBlank { kind.defaultIconKey },
                    colorToken = colorToken.ifBlank { kind.defaultColorToken },
                    initialBalanceMinor = initialBalanceMinor,
                    creditLimitMinor = creditLimitMinor?.takeIf { it > 0L },
                    billingDay = billingDay?.takeIf { it in 1..31 },
                    repaymentDay = repaymentDay?.takeIf { it in 1..31 },
                    lastFour = cleanTail,
                    includeInNetWorth = includeInNetWorth,
                    isDefault = existing.isEmpty(),
                    sortOrder = nextOrder,
                    note = note.trim().take(200),
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun updateAccount(
        accountId: Long,
        name: String,
        kind: AssetAccountKind,
        creditLimitMinor: Long? = null,
        billingDay: Int? = null,
        repaymentDay: Int? = null,
        lastFour: String = "",
        includeInNetWorth: Boolean = true,
        colorToken: String = kind.defaultColorToken,
        iconKey: String = kind.defaultIconKey,
        note: String = ""
    ) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty() && cleanName.length <= 24) { "账户名称需在 1–24 字以内" }
        val cleanTail = lastFour.filter { it.isDigit() }.takeLast(4)
        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getById(accountId)) { "账户不存在" }
            dao.updateAccount(
                existing.copy(
                    name = cleanName,
                    kind = kind.name,
                    iconKey = iconKey.ifBlank { existing.iconKey },
                    colorToken = colorToken.ifBlank { existing.colorToken },
                    creditLimitMinor = creditLimitMinor?.takeIf { it > 0L },
                    billingDay = billingDay?.takeIf { it in 1..31 },
                    repaymentDay = repaymentDay?.takeIf { it in 1..31 },
                    lastFour = cleanTail,
                    includeInNetWorth = includeInNetWorth,
                    note = note.trim().take(200),
                    updatedAtEpochMs = now
                )
            )
        }
    }

    /**
     * 校准当前账户余额：保持历史流水不变，自动反推并修正期初余额。
     */
    suspend fun calibrateBalance(accountId: Long, targetCurrentBalanceMinor: Long, currentComputedBalanceMinor: Long) {

        val now = clock()
        database.withTransaction {
            val existing = requireNotNull(dao.getById(accountId)) { "账户不存在" }
            val current = snapshot().accounts.single { it.account.id == accountId }.currentBalanceMinor
            if (existing.pocket != null) require(targetCurrentBalanceMinor in 0L..99999999999L) { "请输入有效的当前余额" }
            require(current == currentComputedBalanceMinor) { "余额已变化，请重新核对" }
            val delta = Math.subtractExact(targetCurrentBalanceMinor, current)
            dao.updateAccount(
                existing.copy(
                    initialBalanceMinor = Math.addExact(existing.initialBalanceMinor, delta),
                    updatedAtEpochMs = now
                )
            )
        }
    }

    suspend fun setDefaultAccount(accountId: Long) {
        val now = clock()
        database.withTransaction {
            require(requireNotNull(dao.getById(accountId)).pocket == null) { "存钱罐不能作为日常默认账户" }
            dao.setDefaultAccount(accountId, now)
        }
    }

    suspend fun deleteAccount(accountId: Long) {
        database.withTransaction {
            require(dao.getAllAccountsOnce().none { it.pocket?.autoDepositSourceAccountId == accountId }) { "请先更换存钱罐的扣款账户" }
            require(dao.getAllAccountsOnce().none { it.autoRepaySourceAccountId == accountId && it.autoRepayEnabled }) { "请先更换信用账户的扣款账户" }
            val target = requireNotNull(dao.getById(accountId)) { "账户已删除" }
            require(dao.getAllTransfersOnce().none { it.fromAssetId == accountId || it.toAssetId == accountId }) {
                if (target.pocket != null) "还有关联账户的转账，请先在转账记录中撤回，避免改变对方余额"
                else "该账户有转账记录，删除会改变对方余额"
            }
            require(database.claimDao().batches().none { it.accountId == accountId }) { "该账户有报销回款，请先撤销对应核销" }
            if (target.pocket != null) dao.deleteJarEntries(accountId)
            dao.deleteAccount(accountId)
        }
    }

    suspend fun recordTransfer(
        fromAssetId: Long,
        toAssetId: Long,
        amountMinor: Long,
        feeMinor: Long = 0L,
        occurredAtEpochMs: Long = clock(),
        note: String = "",
        origin: String? = null,
        recurring: Boolean = false,
        onDuplicate: (() -> Unit)? = null,
        today: LocalDate = Instant.ofEpochMilli(occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    ): Long {
        require(fromAssetId != toAssetId) { "转出与转入账户不能相同" }
        require(amountMinor > 0L) { "转账金额必须大于 0" }
        require(feeMinor >= 0L) { "手续费不能为负数" }
        val now = clock()
        return database.withTransaction {
            if (origin != null) dao.byOrigin(origin)?.let { return@withTransaction it.id }
            val from = requireNotNull(dao.getById(fromAssetId)) { "转出账户不存在" }
            val to = requireNotNull(dao.getById(toAssetId)) { "转入账户不存在" }
            val repay = to.accountGroup == AccountGroup.CREDIT
            require(!from.isArchived && !to.isArchived && from.accountGroup != AccountGroup.CREDIT) { "请选择有效的转出账户" }
            val pocket = to.accountGroup == AccountGroup.SAVINGS_POCKET
            if (pocket) {
                require(from.accountGroup == AccountGroup.FUND && from.includeInNetWorth && feeMinor == 0L) {
                    "请从计入净资产的资金账户转入，手续费单独记账"
                }
                dao.depositId(to.id, from.id, today.toString(), amountMinor)?.let {
                    onDuplicate?.invoke()
                    return@withTransaction it
                }
            }
            val cycle = to.repaymentDay?.let { cycleOf(nextDue(today, it)) }
            if (repay) {
                require(from.accountGroup == AccountGroup.FUND && feeMinor == 0L) { "请用资金账户还款，手续费单独记账" }
                val debt = snapshot().accounts.single { it.account.id == to.id }.creditDebtMinor
                require(amountMinor <= debt) { "金额超过当前待还，请重新核对" }
                val automatic = origin?.startsWith("due:") == true
                val paidInstallment = to.autoRepayEnabled && to.autoRepayMode == AutoRepayMode.FIXED_AMOUNT &&
                    amountMinor >= (to.autoRepayFixedAmountMinor ?: Long.MAX_VALUE)
                if (automatic) require(cycle != null && !to.processed(cycle))
                dao.updateAccount(to.copy(
                    lastSettledCycleKey = if (debt == amountMinor) cycle else to.lastSettledCycleKey,
                    lastExecutedCycleKey = if (automatic || paidInstallment) cycle else to.lastExecutedCycleKey,
                    updatedAtEpochMs = now))
            }
            dao.insertTransfer(
                AssetTransferEntity(
                    transferKind = if (repay) TransferKind.CREDIT_REPAYMENT else TransferKind.TRANSFER,
                    cycleKey = if (pocket) today.toString() else if (repay) cycle else null,
                    isRecurringTransfer = pocket && recurring,
                    originKey = origin,
                    fromAssetId = fromAssetId,
                    toAssetId = toAssetId,
                    amountMinor = amountMinor,
                    feeMinor = feeMinor,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note.trim().take(200),
                    createdAtEpochMs = now
                )
            )
        }
    }

    suspend fun editTransferAmount(expected: AssetTransferEntity, amount: Long, note: String = expected.note) = database.withTransaction {
        require(expected.canEditAmount && dao.transferById(expected.id) == expected) { "记录已变化，请重新核对" }
        require(amount > 0 && amount <= Long.MAX_VALUE - expected.feeMinor) { "请输入有效金额" }
        val from = requireNotNull(dao.getById(expected.fromAssetId))
        val to = requireNotNull(dao.getById(expected.toAssetId))
        require(!from.isArchived && !to.isArchived && from.accountGroup != AccountGroup.CREDIT &&
            (if (to.pocket != null) expected.cycleKey != null && amount <= 99999999999L
             else expected.cycleKey == null && to.accountGroup in setOf(AccountGroup.FUND, AccountGroup.PREPAID))) { "账户状态已变化" }
        if (to.pocket != null) {
            val day = requireNotNull(expected.cycleKey)
            val same = dao.depositId(to.id, from.id, day, amount)
            require(same == null || same == expected.id) { "当天已有同额转入，请核对" }
            if (expected.isRecurringTransfer) pockets.suppress(to, day)
        }
        check(dao.updateTransfer(expected.copy(amountMinor = amount, note = note.trim().take(200))) == 1)
        // Validate aggregate sums inside this transaction so overflow rolls the edit back.
        val balances = snapshot().accounts
        if (to.pocket != null && amount > expected.amountMinor) {
            require(balances.single { it.account.id == from.id }.currentBalanceMinor >= 0) {
                "转出账户余额不足，请核对账户余额或存入金额"
            }
        }
        require(to.pocket == null || balances.single { it.account.id == to.id }.currentBalanceMinor >= 0) {
            "修改后余额不足，请核对已取出或支付的金额"
        }
        require(from.accountGroup != AccountGroup.SAVINGS_POCKET ||
            balances.single { it.account.id == from.id }.currentBalanceMinor >= 0) { "存钱罐余额不足" }
    }

    suspend fun deleteTransfer(expected: AssetTransferEntity) = database.withTransaction {
        val current = requireNotNull(dao.transferById(expected.id)) { "这笔转账已不存在" }
        require(current == expected && current.canDeleteIndividually) { "记录已变化，请重新核对" }
        val target = requireNotNull(dao.getById(current.toAssetId))
        if (target.accountGroup == AccountGroup.SAVINGS_POCKET) {
            val balance = snapshot(includeArchived = true).accounts.single { it.account.id == target.id }.currentBalanceMinor
            require(balance >= current.amountMinor) { "存钱罐余额不足，无法撤回这笔转入" }
            if (current.isRecurringTransfer) pockets.suppress(target, requireNotNull(current.cycleKey))
        }
        dao.deleteTransfer(current.id)
    }

    suspend fun bindTransaction(transactionId: Long, assetId: Long?) {
        database.withTransaction {
            if (assetId == null) {
                dao.unbindTransactionAsset(transactionId)
            } else {
                require(dao.getById(assetId)?.isArchived == false) { "账户已变更，请重新选择" }
                dao.bindTransactionAsset(TransactionAssetEntity(transactionId, assetId))
            }
        }
    }

    suspend fun getAssetIdForTransaction(transactionId: Long): Long? =
        dao.getAssetIdForTransaction(transactionId)

    internal suspend fun recognizeRepayment(text: String, key: String, at: Long): Boolean = atomic {
        val amount = repaymentAmount(text) ?: return@atomic false
        if (dao.byOrigin(key) != null) return@atomic true
        val snapshot = snapshot()
        val accounts = snapshot.accounts.map { it.account }
        val parts = text.split(Regex("扣款账户|付款方式|扣款卡|还款账户|支付方式"), limit = 2)
        val card = matchingAccounts(accounts.filter { it.accountGroup == AccountGroup.CREDIT }, parts.first())
            .singleOrNull() ?: return@atomic false
        val funds = accounts.filter { it.accountGroup == AccountGroup.FUND }
        // A wallet notification title alone is never evidence that its balance funded repayment.
        val sourceText = parts.getOrNull(1) ?: text.removePrefix("支付宝 ").removePrefix("微信支付 ")
            .replace("支付宝花呗", "花呗").replace("微信分付", "分付")
        val candidates = matchingAccounts(funds, sourceText)
        if (candidates.size > 1) return@atomic false
        val source = if (parts.size == 1 && candidates.isEmpty() && !Regex("尾号|银行|储蓄卡|借记卡").containsMatchIn(text)) funds.find { it.id == card.autoRepaySourceAccountId }
            else candidates.singleOrNull()
        if (source == null || snapshot.accounts.single { it.account.id == card.id }.creditDebtMinor < amount) return@atomic false
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        if (card.repaymentDay != null && card.processed(cycleOf(nextDue(day,card.repaymentDay)))) return@atomic false
        if (dao.sameRepayment(card.id, amount, at - 300000L, at + 300000L)) return@atomic true
        recordTransfer(source.id, card.id, amount, occurredAtEpochMs = at, note = "还款成功通知", origin = key)
        true
    }

    suspend fun findMatchingAssetForPackage(sourcePackage: String): Long? {
        val kind = when {
            sourcePackage.contains("tencent.mm", ignoreCase = true) -> AssetAccountKind.WECHAT
            sourcePackage.contains("Alipay", ignoreCase = true) -> AssetAccountKind.ALIPAY
            else -> return null
        }
        return dao.getAllAccountsOnce()
            .firstOrNull { it.canMatchPayments() && it.kindType == kind }
            ?.id
    }
}
