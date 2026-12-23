package com.foldledger.app.core.reimbursement

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import kotlinx.serialization.Serializable

internal const val PENDING = "PENDING"
internal const val SUBMITTED = "SUBMITTED"
internal const val PAID = "REIMBURSED"
internal val defaultClaimCategories = listOf("餐饮", "交通", "设备", "住宿", "道具", "场地", "人员劳务", "其它")
    .mapIndexed { i, name -> ClaimCategory(i + 1L, name, i, name == "其它") }

@Serializable
@Entity(tableName = "claim_prefs")
internal data class ClaimPrefs(
    @PrimaryKey val id: Long = 1,
    val enabled: Boolean = true,
    val personal: Boolean = false,
    val netWorth: Boolean = false
)

@Serializable
@Entity(tableName = "claim_projects")
internal data class ClaimProject(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val archived: Boolean = false,
    val budget: Long? = null,
    val target: String = "",
    val note: String = "",
    val pinned: Boolean = false,
    val sortOrder: Int = 0,
    val created: Long = 0,
    val updated: Long = 0
)

@Serializable
@Entity(tableName = "claim_categories")
internal data class ClaimCategory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val fallback: Boolean = false
)

@Serializable
@Entity(tableName = "claim_batches",
    foreignKeys = [
        ForeignKey(ClaimProject::class, ["id"], ["projectId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(AssetAccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT)
    ], indices = [Index("projectId"), Index("accountId")])
internal data class ClaimBatch(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long? = null,
    val accountId: Long? = null,
    val total: Long,
    val settledAt: Long,
    val note: String = ""
)

@Serializable
@Entity(tableName = "claims",
    foreignKeys = [
        ForeignKey(TransactionEntity::class, ["id"], ["transactionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ClaimProject::class, ["id"], ["projectId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(ClaimCategory::class, ["id"], ["categoryId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(ClaimBatch::class, ["id"], ["batchId"], onDelete = ForeignKey.RESTRICT)
    ], indices = [Index("transactionId", unique = true), Index("projectId"), Index("categoryId"), Index("batchId")])
internal data class Claim(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val projectId: Long? = null,
    val categoryId: Long,
    val status: String = PENDING,
    val receipt: String = "NONE",
    val files: String = "[]",
    val note: String = "",
    val actual: Long? = null,
    val batchId: Long? = null,
    val submittedAt: Long? = null,
    val paidAt: Long? = null,
    val updated: Long = 0
)

@Dao
internal interface ClaimDao {
    @Query("SELECT * FROM claim_prefs") suspend fun prefs(): List<ClaimPrefs>
    @Upsert suspend fun save(row: ClaimPrefs): Long
    @Query("DELETE FROM claim_prefs") suspend fun clearPrefs()
    @Query("SELECT * FROM claim_projects ORDER BY pinned DESC, sortOrder, created DESC, id DESC") suspend fun projects(): List<ClaimProject>
    @Upsert suspend fun save(row: ClaimProject): Long
    @Query("DELETE FROM claim_projects") suspend fun clearProjects()
    @Delete suspend fun remove(row: ClaimProject)
    @Query("SELECT * FROM claim_categories ORDER BY sortOrder, id") suspend fun categories(): List<ClaimCategory>
    @Upsert suspend fun save(row: ClaimCategory): Long
    @Query("DELETE FROM claim_categories") suspend fun clearCategories()
    @Delete suspend fun remove(row: ClaimCategory)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seed(rows: List<ClaimCategory>)
    @Query("SELECT * FROM claim_batches ORDER BY settledAt DESC, id DESC") suspend fun batches(): List<ClaimBatch>
    @Upsert suspend fun save(row: ClaimBatch): Long
    @Query("DELETE FROM claim_batches") suspend fun clearBatches()
    @Delete suspend fun remove(row: ClaimBatch)
    @Query("SELECT * FROM claims ORDER BY id DESC") suspend fun claims(): List<Claim>
    @Upsert suspend fun save(row: Claim): Long
    @Query("DELETE FROM claims") suspend fun clearClaims()
    @Delete suspend fun remove(row: Claim)
    @Query("SELECT * FROM claims WHERE transactionId=:bill") suspend fun find(bill: Long): Claim?
    @Query("SELECT * FROM claims WHERE batchId=:batch") suspend fun members(batch: Long): List<Claim>
    @Query("SELECT * FROM claim_batches WHERE id=:id") suspend fun batch(id: Long): ClaimBatch?
    @Query("SELECT t.id, t.amount_minor AS amount, t.occurred_at_epoch_ms AS time, c.actual FROM claims c JOIN transactions t ON t.id=c.transactionId WHERE t.is_deleted=0")
    suspend fun costs(): List<ClaimCost>
    @Query("""SELECT t.* FROM transactions t LEFT JOIN categories p ON p.id=t.primary_category_id
        WHERE t.is_deleted=0 AND t.type='EXPENSE' AND t.currency_code='CNY' AND t.amount_minor>0
          AND NOT EXISTS (SELECT 1 FROM claims r WHERE r.transactionId=t.id)
          AND (instr(t.note,:word)>0 OR instr(t.merchant,:word)>0 OR instr(p.name,:word)>0 OR :word='')
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT :limit""")
    suspend fun candidates(word: String, limit: Int): List<TransactionEntity>
}

internal data class ClaimCost(val id: Long, val amount: Long, val time: Long, val actual: Long?)

// Cover bulk import rollback and cascades that bypass the interactive bill editor.
internal fun installClaimGuards(db: SupportSQLiteDatabase) {
    db.execSQL("""CREATE TRIGGER IF NOT EXISTS claim_bill_removed AFTER UPDATE OF is_deleted,type ON transactions
        WHEN NEW.is_deleted=1 OR NEW.type!='EXPENSE'
        BEGIN DELETE FROM claims WHERE transactionId=NEW.id; END""")
    db.execSQL("""CREATE TRIGGER IF NOT EXISTS claim_member_removed AFTER DELETE ON claims WHEN OLD.batchId IS NOT NULL
        BEGIN
        DELETE FROM claim_batches WHERE id=OLD.batchId AND NOT EXISTS(SELECT 1 FROM claims WHERE batchId=OLD.batchId);
        UPDATE claim_batches SET total=(SELECT SUM(actual) FROM claims WHERE batchId=OLD.batchId),
            projectId=(SELECT CASE WHEN COUNT(DISTINCT COALESCE(projectId,0))=1 THEN MAX(projectId) END
                FROM claims WHERE batchId=OLD.batchId) WHERE id=OLD.batchId;
        END""")
}

internal fun seedClaims(db: SupportSQLiteDatabase) {
    installClaimGuards(db)
    db.execSQL("INSERT OR IGNORE INTO claim_prefs VALUES(1,1,0,0)")
    defaultClaimCategories.forEach {
        db.execSQL("INSERT OR IGNORE INTO claim_categories(id,name,sortOrder,fallback) VALUES(?,?,?,?)",
            arrayOf<Any>(it.id, it.name, it.sortOrder, if (it.fallback) 1 else 0))
    }
}

internal fun migrateClaims(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE claim_prefs (id INTEGER PRIMARY KEY NOT NULL, enabled INTEGER NOT NULL, personal INTEGER NOT NULL, netWorth INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE claim_projects (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, archived INTEGER NOT NULL, budget INTEGER, target TEXT NOT NULL, note TEXT NOT NULL, pinned INTEGER NOT NULL, sortOrder INTEGER NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE claim_categories (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, sortOrder INTEGER NOT NULL, fallback INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE claim_batches (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER, accountId INTEGER, total INTEGER NOT NULL, settledAt INTEGER NOT NULL, note TEXT NOT NULL, FOREIGN KEY(projectId) REFERENCES claim_projects(id) ON DELETE SET NULL, FOREIGN KEY(accountId) REFERENCES asset_accounts(id) ON DELETE RESTRICT)")
    db.execSQL("CREATE INDEX index_claim_batches_projectId ON claim_batches(projectId)")
    db.execSQL("CREATE INDEX index_claim_batches_accountId ON claim_batches(accountId)")
    db.execSQL("CREATE TABLE claims (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, transactionId INTEGER NOT NULL, projectId INTEGER, categoryId INTEGER NOT NULL, status TEXT NOT NULL, receipt TEXT NOT NULL, files TEXT NOT NULL, note TEXT NOT NULL, actual INTEGER, batchId INTEGER, submittedAt INTEGER, paidAt INTEGER, updated INTEGER NOT NULL, FOREIGN KEY(transactionId) REFERENCES transactions(id) ON DELETE CASCADE, FOREIGN KEY(projectId) REFERENCES claim_projects(id) ON DELETE SET NULL, FOREIGN KEY(categoryId) REFERENCES claim_categories(id) ON DELETE RESTRICT, FOREIGN KEY(batchId) REFERENCES claim_batches(id) ON DELETE RESTRICT)")
    db.execSQL("CREATE UNIQUE INDEX index_claims_transactionId ON claims(transactionId)")
    db.execSQL("CREATE INDEX index_claims_projectId ON claims(projectId)")
    db.execSQL("CREATE INDEX index_claims_categoryId ON claims(categoryId)")
    db.execSQL("CREATE INDEX index_claims_batchId ON claims(batchId)")
    seedClaims(db)
}
