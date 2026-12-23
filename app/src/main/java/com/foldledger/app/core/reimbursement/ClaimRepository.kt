package com.foldledger.app.core.reimbursement

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigInteger
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant

internal fun Iterable<Long>.totalMinor() = fold(0L, Math::addExact)
internal fun Claim.paths() = runCatching { Json.decodeFromString<List<String>>(files) }
    .getOrDefault(emptyList()).filter { Regex("[a-f0-9-]{36}\\.jpg").matches(it) }.distinct()

internal data class ClaimLine(val record: Claim, val bill: TransactionEntity, val project: ClaimProject?,
    val category: ClaimCategory, val batch: ClaimBatch?) {
    val id get() = record.transactionId
    val cost get() = bill.amountMinor
    val amount get() = record.actual ?: cost
    val own get() = (cost - amount).coerceAtLeast(0)
    val title get() = bill.note.ifBlank { bill.merchant.orEmpty().ifBlank { category.name } }
    val date: LocalDate get() = Instant.ofEpochMilli(bill.occurredAtEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
    fun overdue(today: LocalDate) = record.status == PENDING && date.isBefore(today.minusDays(30))
}

@Serializable
internal data class ClaimBackup(
    val prefs: ClaimPrefs = ClaimPrefs(),
    val projects: List<ClaimProject> = emptyList(),
    val categories: List<ClaimCategory> = defaultClaimCategories,
    val claims: List<Claim> = emptyList(),
    val batches: List<ClaimBatch> = emptyList(),
    val images: Map<String,String> = emptyMap()
)

internal data class ClaimSnapshot(val data: ClaimBackup = ClaimBackup(), val lines: List<ClaimLine> = emptyList(),
    val funds: List<AssetAccountEntity> = emptyList(), val names: Map<Long,String> = emptyMap()) {
    val byId = lines.associateBy { it.id }
    val active get() = data.projects.filterNot { it.archived }
    val settledIds by lazy {
        lines.groupBy { it.record.projectId }.filterValues { group -> group.all { it.record.status == PAID } }
            .keys.filterNotNull().toSet()
    }
    val ongoingCount get() = active.count { it.id !in settledIds }
    val pinned get() = active.firstOrNull { it.pinned }
    fun guess(name: String?) = data.categories.firstOrNull { it.name == name } ?: data.categories.single { it.fallback }
}

internal class ClaimRepository(val db: FoldLedgerDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.claimDao()
    private suspend fun prefs() = dao.prefs().firstOrNull() ?: ClaimPrefs()
    suspend fun settings(change: (ClaimPrefs) -> ClaimPrefs) = db.withTransaction {
        dao.save(change(prefs()).copy(id = 1))
    }
    private suspend fun categories(): List<ClaimCategory> {
        val rows = dao.categories()
        if (rows.isNotEmpty()) return rows
        dao.seed(defaultClaimCategories)
        return dao.categories()
    }
    // A payment overlay needs pickers only, never the user's transaction history.
    fun entryOptions() = db.invalidationTracker.createFlow("claim_prefs", "claim_projects", "claim_categories")
        .map {
            db.withTransaction {
                ClaimSnapshot(ClaimBackup(prefs(), dao.projects(), categories()))
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun backup() = db.withTransaction {
        ClaimBackup(prefs(), dao.projects(), categories(), dao.claims(), dao.batches())
    }
    suspend fun snapshot() = db.withTransaction {
        val data = backup()
        val bills = data.claims.map { it.transactionId }.chunked(400).flatMap { db.transactionDao().getByIds(it) }.associateBy { it.id }
        val projects = data.projects.associateBy { it.id }
        val cats = data.categories.associateBy { it.id }
        val batches = data.batches.associateBy { it.id }
        val lines = data.claims.mapNotNull { item ->
            val tx = bills[item.transactionId]?.takeUnless { it.isDeleted } ?: return@mapNotNull null
            ClaimLine(item, tx, projects[item.projectId], cats.getValue(item.categoryId), batches[item.batchId])
        }.sortedByDescending { it.bill.occurredAtEpochMs }
        ClaimSnapshot(data, lines, db.assetAccountDao().getAllAccountsOnce().filter { it.isFund() },
            db.categoryDao().getAllOnce().associate { it.id to it.name })
    }
    fun observe() = db.invalidationTracker.createFlow("claims","claim_projects","claim_prefs","claim_categories",
        "claim_batches","transactions","asset_accounts","categories").map { snapshot() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun project(row: ClaimProject): Long = db.withTransaction {
        val all = dao.projects()
        require(row.name.isNotBlank() && all.none { it.id != row.id && it.name == row.name.trim() }) { "请输入不重复的项目名" }
        require(row.budget == null || row.budget > 0) { "请输入有效预算" }
        require(row.id == 0L || all.any { it.id == row.id && it.updated == row.updated }) { "项目已变更" }
        val pin = row.pinned && !row.archived
        val now = clock()
        if (pin) all.filter { it.pinned && it.id != row.id }.forEach { dao.save(it.copy(pinned = false, updated = now)) }
        val id = dao.save(row.copy(name = row.name.trim(), pinned = pin, updated = now,
            created = if (row.id == 0L) now else row.created))
        if (row.id == 0L) id else row.id
    }
    suspend fun removeProject(project: ClaimProject, cancel: Boolean) = db.withTransaction {
        require(project in dao.projects()) { "项目已变更" }
        val members = dao.claims().filter { it.projectId == project.id }
        members.forEach {
            if (cancel) dao.remove(it) else dao.save(it.copy(projectId = null, updated = clock()))
        }
        members.mapNotNull { it.batchId }.distinct().forEach { refresh(it) }
        dao.remove(project)
    }
    suspend fun category(name: String, original: ClaimCategory? = null) = db.withTransaction {
        val all = categories()
        require(name.isNotBlank() && all.none { it.name == name.trim() && it.id != original?.id }) { "请输入不重复的类别名" }
        require(original == null || original in all && !original.fallback) { "类别已变更或为保留类别" }
        dao.save(original?.copy(name = name.trim()) ?: ClaimCategory(name = name.trim(), sortOrder = all.maxOf { it.sortOrder } + 1))
    }
    suspend fun reorder(rows: List<ClaimCategory>) = db.withTransaction {
        require(rows.distinctBy { it.id }.size == rows.size && rows.toSet() == categories().toSet()) { "类别已变更" }
        rows.forEachIndexed { i, row -> dao.save(row.copy(sortOrder = i)) }
    }
    suspend fun removeCategory(row: ClaimCategory) = db.withTransaction {
        val all = categories()
        require(!row.fallback && row in all) { "无法删除此类别" }
        val other = all.single { it.fallback }.id
        dao.claims().filter { it.categoryId == row.id }.forEach { dao.save(it.copy(categoryId = other, updated = clock())) }
        dao.remove(row)
    }
    private fun AssetAccountEntity.isFund() = accountGroup == AccountGroup.FUND && !isArchived
    private suspend fun bill(id: Long) = requireNotNull(db.transactionDao().getById(id)?.takeIf {
        !it.isDeleted && it.type == TransactionType.EXPENSE && it.currencyCode == "CNY" && it.amountMinor > 0
    }) { "仅可报销有效人民币支出" }

    suspend fun mark(ids: List<Long>, project: Long?, category: Long? = null, receipt: String = "NONE",
        note: String = "") = db.withTransaction {
        require(ids.isNotEmpty() && prefs().enabled) { "请启用项目报销并选择账单" }
        val cats = categories()
        val target = project?.let { id -> requireNotNull(dao.projects().find { it.id == id && !it.archived }) { "项目已变更" } }
        require(receipt in listOf("NONE","HAS_RECEIPT","NO_RECEIPT") && (category == null || cats.any { it.id == category }))
        val names = db.categoryDao().getAllOnce().associate { it.id to it.name }
        ids.distinct().forEach { id ->
            val tx = bill(id)
            require(dao.find(id) == null) { "账单已转为报销" }
            val cat = category ?: (cats.find { it.name == names[tx.primaryCategoryId] }
                ?: cats.find { it.name == names[tx.subCategoryId] } ?: cats.single { it.fallback }).id
            dao.save(Claim(transactionId = id, projectId = project, categoryId = cat,
                receipt = receipt, note = note.ifBlank { target?.note.orEmpty() }, updated = clock()))
        }
    }
    suspend fun edit(original: Claim, project: Long?, category: Long, receipt: String, note: String, files: List<String>,
        actual: Long? = original.actual, allowExtra: Boolean = false) = db.withTransaction {
        require(dao.find(original.transactionId) == original) { "报销记录已更新，请重新打开" }
        require(project == null || project == original.projectId || dao.projects().any { it.id == project && !it.archived })
        require(categories().any { it.id == category } && receipt in listOf("NONE","HAS_RECEIPT","NO_RECEIPT"))
        require((original.status == PAID) == (actual != null))
        if (actual != null) require(actual >= 0 && (allowExtra || actual <= bill(original.transactionId).amountMinor)) { "实报超过实付，请确认" }
        val item = original.copy(projectId = project, categoryId = category, receipt = receipt, note = note,
            files = Json.encodeToString(files), actual = actual, updated = clock())
        require(files == item.paths())
        dao.save(item)
        item.batchId?.let { refresh(it) }
        item
    }

    private suspend fun refresh(id: Long) {
        val batch = dao.batch(id) ?: return
        val members = dao.members(id)
        if (members.isEmpty()) dao.remove(batch)
        else dao.save(batch.copy(total = members.map { checkNotNull(it.actual) }.totalMinor(),
            projectId = members.map { it.projectId }.distinct().singleOrNull()))
    }

    suspend fun change(rows: List<Claim>, status: String?) = db.withTransaction {
        require(status == null || status in setOf(PENDING,SUBMITTED))
        val now = clock()
        rows.forEach { row ->
            require(dao.find(row.transactionId) == row) { "报销记录已变更，请刷新" }
            if (status == null) dao.remove(row)
            else dao.save(row.copy(status = status, actual = null, batchId = null, paidAt = null,
                submittedAt = if (status == SUBMITTED) row.submittedAt ?: now else null, updated = now))
        }
        rows.mapNotNull { it.batchId }.distinct().forEach { refresh(it) }
    }
    suspend fun undoBatch(batch: ClaimBatch) = db.withTransaction {
        require(dao.batch(batch.id) == batch) { "批次已变化" }
        val rows = dao.members(batch.id)
        rows.groupBy { it.submittedAt == null }.forEach { (pending, group) -> change(group, if (pending) PENDING else SUBMITTED) }
    }
    suspend fun settle(lines: List<ClaimLine>, account: Long?, amounts: List<Long> = lines.map { it.cost },
        note: String = "", allowExtra: Boolean = false): Long = db.withTransaction {
        require(lines.isNotEmpty() && lines.size == amounts.size && lines.distinctBy { it.id }.size == lines.size)
        require(account == null || db.assetAccountDao().getById(account)?.isFund() == true) { "请选择可用资金账户" }
        lines.forEachIndexed { i, line ->
            require(line.record.status != PAID && dao.find(line.id) == line.record && bill(line.id).amountMinor == line.cost) { "账单已变更，请重新核对" }
            require(amounts[i] >= 0 && (amounts[i] <= line.cost || allowExtra)) { "实报超过实付，请确认" }
        }
        val now = clock()
        val id = dao.save(ClaimBatch(projectId = lines.map { it.record.projectId }.distinct().singleOrNull(),
            accountId = account, total = amounts.totalMinor(), settledAt = now, note = note))
        lines.forEachIndexed { i, line ->
            dao.save(line.record.copy(status = PAID, actual = amounts[i], batchId = id, paidAt = now, updated = now))
        }
        id
    }
    suspend fun billChanged(tx: TransactionEntity, remove: Boolean) {
        val row = dao.find(tx.id) ?: return
        if (remove || row.status == PAID) change(listOf(row), if (remove) null else SUBMITTED)
    }

    suspend fun clear() {
        dao.clearClaims()
        dao.clearBatches()
        dao.clearProjects()
        dao.clearCategories()
        dao.clearPrefs()
    }
    suspend fun restore(data: ClaimBackup) = db.withTransaction {
        validateClaims(data, data.claims.map { bill(it.transactionId).id }.toSet(),
            db.assetAccountDao().getAllAccountsOnce().filter { it.accountGroup == AccountGroup.FUND }.map { it.id }.toSet())
        clear()
        dao.save(data.prefs)
        data.projects.forEach { dao.save(it) }
        data.categories.forEach { dao.save(it) }
        data.batches.forEach { dao.save(it) }
        data.claims.forEach { dao.save(it.copy(files = Json.encodeToString(it.paths()))) }
    }
}

// Proportional allocation in integer cents, distributing remaining cents by largest remainder.
internal fun allocate(total: Long, costs: List<Long>): List<Long> {
    require(total >= 0 && costs.isNotEmpty() && costs.all { it > 0 })
    val sum = costs.map { it.toBigInteger() }.fold(BigInteger.ZERO, BigInteger::add)
    val shares = costs.map { (it.toBigInteger() * total.toBigInteger()).divideAndRemainder(sum) }
    val floors = shares.map { it[0].longValueExact() }.toMutableList()
    val left = (total - floors.totalMinor()).toInt()
    shares.indices.sortedByDescending { shares[it][1] }.take(left).forEach { floors[it]++ }
    return floors
}

internal fun validateClaims(data: ClaimBackup, expenses: Set<Long>, fundIds: Set<Long>) {
    listOf(data.projects.map { it.id }, data.claims.map { it.id }, data.categories.map { it.id },
        data.batches.map { it.id }).forEach { ids -> require(ids.all { it > 0 } && ids.distinct().size == ids.size) }
    require(data.prefs.id == 1L && data.projects.count { it.pinned } <= 1 && data.projects.none { it.archived && it.pinned })
    require(data.categories.single { it.fallback }.name == "其它")
    require(data.claims.distinctBy { it.transactionId }.size == data.claims.size)
    val cats = data.categories.map { it.id }.toSet()
    val projects = data.projects.map { it.id }.toSet()
    require(data.projects.all { it.name.isNotBlank() && (it.budget == null || it.budget > 0) })
    require(data.categories.all { it.name.isNotBlank() })
    val batches = data.batches.associateBy { it.id }
    val byBatch = data.claims.groupBy { it.batchId }
    data.batches.forEach { b ->
        val members = byBatch[b.id].orEmpty()
        require(members.isNotEmpty() && members.map { requireNotNull(it.actual) }.totalMinor() == b.total)
        require(b.projectId == null || b.projectId in projects)
        require(b.accountId == null || b.accountId in fundIds)
    }
    data.claims.forEach {
        require(it.transactionId in expenses && it.categoryId in cats && (it.projectId == null || it.projectId in projects))
        require(it.receipt in receipts.keys)
        require(it.status in setOf(PAID, PENDING, SUBMITTED) && (it.status == PAID) == (it.actual != null) &&
            (it.status == PAID) == (it.batchId != null) && (it.actual ?: 0) >= 0)
        require(it.batchId == null || it.batchId in batches)
    }
}
