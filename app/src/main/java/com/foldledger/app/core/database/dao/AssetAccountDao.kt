package com.foldledger.app.core.database.dao

import com.foldledger.app.core.database.entity.AssetPreferences
import com.foldledger.app.core.database.entity.TransactionEntity
import androidx.room.ColumnInfo
import com.foldledger.app.core.database.entity.SavingEntry
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import kotlinx.coroutines.flow.Flow

data class AssetTxFlowProjection(
    @ColumnInfo(name = "asset_id") val assetId: Long,
    @ColumnInfo(name = "expense_minor") val expenseMinor: Long,
    @ColumnInfo(name = "income_minor") val incomeMinor: Long,
    @ColumnInfo(name = "tx_count") val txCount: Int
)

data class AssetTransferFlowProjection(
    @ColumnInfo(name = "asset_id") val assetId: Long,
    @ColumnInfo(name = "delta_minor") val deltaMinor: Long
)

@Dao
interface AssetAccountDao {
    @Insert suspend fun saveEntry(row: SavingEntry): Long
    @Insert suspend fun restoreEntries(rows: List<SavingEntry>)
    @Query("SELECT * FROM saving_entries ORDER BY id") suspend fun entries(): List<SavingEntry>
    @Query("DELETE FROM saving_entries") suspend fun clearEntries()
    @Query("SELECT * FROM saving_entries WHERE jarId=:id ORDER BY atMs DESC, id DESC LIMIT :limit")
    fun jarHistory(id: Long, limit: Int): Flow<List<SavingEntry>>
    @Query("SELECT * FROM saving_entries WHERE atMs >= :start AND atMs < :end ORDER BY atMs DESC, id DESC")
    fun monthSavings(start: Long, end: Long): Flow<List<SavingEntry>>
    @Query("DELETE FROM saving_entries WHERE jarId=:id") suspend fun deleteJarEntries(id: Long)
    @Query("SELECT * FROM saving_entries WHERE id=:id") suspend fun saving(id: Long): SavingEntry?
    @Update suspend fun updateSaving(row: SavingEntry): Int
    @Query("DELETE FROM saving_entries WHERE id=:id") suspend fun deleteSaving(id: Long): Int
    @Query("SELECT EXISTS(SELECT 1 FROM saving_entries WHERE jarId=:id AND automatic=1 AND day=:day AND amount=:amount) OR EXISTS(SELECT 1 FROM asset_transfers WHERE to_asset_id=:id AND isRecurringTransfer=1 AND cycleKey=:day AND amount_minor=:amount)")
    suspend fun posted(id: Long, day: String, amount: Long): Boolean


    @Query("SELECT * FROM asset_accounts WHERE is_archived = 0 ORDER BY sort_order ASC, id ASC")
    fun observeActiveAccounts(): Flow<List<AssetAccountEntity>>

    @Query("SELECT * FROM asset_accounts ORDER BY is_archived ASC, sort_order ASC, id ASC")
    fun observeAllAccounts(): Flow<List<AssetAccountEntity>>

    @Query("SELECT * FROM asset_accounts ORDER BY sort_order ASC, id ASC")
    suspend fun getAllAccountsOnce(): List<AssetAccountEntity>

    @Query("SELECT * FROM asset_accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AssetAccountEntity?

    @Query("SELECT COUNT(*) FROM asset_accounts")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccount(account: AssetAccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccounts(accounts: List<AssetAccountEntity>)

    @Update
    suspend fun updateAccount(account: AssetAccountEntity)

    @Query("UPDATE asset_accounts SET is_default = CASE WHEN id = :accountId THEN 1 ELSE 0 END, updated_at_epoch_ms = :now")
    suspend fun setDefaultAccount(accountId: Long, now: Long)

    @Query("UPDATE asset_accounts SET is_archived = :archived, updated_at_epoch_ms = :now WHERE id = :accountId")
    suspend fun setArchived(accountId: Long, archived: Boolean, now: Long)

    @Query("DELETE FROM asset_accounts WHERE id = :accountId")
    suspend fun deleteAccount(accountId: Long)

    @Query("SELECT * FROM transaction_assets")
    fun observeAllTransactionAssets(): Flow<List<TransactionAssetEntity>>

    @Query("SELECT * FROM transaction_assets")
    suspend fun getAllTransactionAssetsOnce(): List<TransactionAssetEntity>

    @Query("SELECT asset_id FROM transaction_assets WHERE transaction_id = :transactionId LIMIT 1")
    suspend fun getAssetIdForTransaction(transactionId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun bindTransactionAsset(binding: TransactionAssetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun bindTransactionAssets(bindings: List<TransactionAssetEntity>)

    @Query("DELETE FROM transaction_assets WHERE transaction_id = :transactionId")
    suspend fun unbindTransactionAsset(transactionId: Long)

    @Query(
        """
        SELECT ta.asset_id AS asset_id,
               COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amount_minor ELSE 0 END), 0) AS expense_minor,
               COALESCE(SUM(CASE WHEN t.type = 'INCOME' THEN t.amount_minor ELSE 0 END), 0) AS income_minor,
               COUNT(*) AS tx_count
        FROM transaction_assets ta
        INNER JOIN transactions t ON t.id = ta.transaction_id
        WHERE t.is_deleted = 0
        GROUP BY ta.asset_id
        """
    )
    suspend fun flows(): List<AssetTxFlowProjection>

    @Query("""
        SELECT asset_id, SUM(delta) AS delta_minor FROM (
            SELECT from_asset_id AS asset_id, -amount_minor-fee_minor AS delta FROM asset_transfers
            UNION ALL SELECT to_asset_id, amount_minor FROM asset_transfers
            UNION ALL SELECT jarId, amount FROM saving_entries
        ) GROUP BY asset_id
    """)
    suspend fun deltas(): List<AssetTransferFlowProjection>

    @Query("SELECT * FROM asset_preferences WHERE id=1")
    suspend fun preferences(): AssetPreferences?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePreferences(value: AssetPreferences)

    @Query("SELECT * FROM asset_transfers WHERE isRecurringTransfer=0 ORDER BY occurred_at_epoch_ms DESC, id DESC LIMIT 30")
    suspend fun recent(): List<AssetTransferEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM asset_transfers WHERE to_asset_id=:card AND amount_minor=:amount AND transferKind='CREDIT_REPAYMENT' AND occurred_at_epoch_ms BETWEEN :start AND :end)")
    suspend fun sameRepayment(card: Long, amount: Long, start: Long, end: Long): Boolean

    @Query("SELECT * FROM asset_transfers WHERE originKey=:key LIMIT 1")
    suspend fun byOrigin(key: String): AssetTransferEntity?

    @Query("SELECT id FROM asset_transfers WHERE to_asset_id=:pocket AND from_asset_id=:source AND cycleKey=:day AND amount_minor=:amount LIMIT 1")
    suspend fun depositId(pocket: Long, source: Long, day: String, amount: Long): Long?

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE external_ref=:key)")
    suspend fun payoutExists(key: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM transactions t JOIN transaction_assets a ON a.transaction_id=t.id WHERE a.asset_id=:id AND t.external_ref LIKE 'pocket:%' AND t.is_deleted=0 AND t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end)")
    suspend fun paidToday(id: Long, start: Long, end: Long): Boolean

    @Query("SELECT t.* FROM transactions t JOIN transaction_assets a ON a.transaction_id=t.id WHERE a.asset_id=:id AND t.is_deleted=0 ORDER BY t.occurred_at_epoch_ms DESC,t.id DESC LIMIT :limit")
    fun bills(id: Long, limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM asset_transfers WHERE from_asset_id=:id OR to_asset_id=:id ORDER BY occurred_at_epoch_ms DESC,id DESC LIMIT :limit")
    fun transfers(id: Long, limit: Int): Flow<List<AssetTransferEntity>>

    @Query("SELECT * FROM asset_transfers WHERE originKey LIKE 'due:%' OR originKey LIKE 'notice:%' ORDER BY id DESC LIMIT 50")
    fun executions(): Flow<List<AssetTransferEntity>>

    @Query(
        """
        SELECT ta.asset_id AS asset_id,
               COALESCE(SUM(CASE WHEN t.type = 'EXPENSE' THEN t.amount_minor ELSE 0 END), 0) AS expense_minor,
               COALESCE(SUM(CASE WHEN t.type = 'INCOME' THEN t.amount_minor ELSE 0 END), 0) AS income_minor,
               COUNT(*) AS tx_count
        FROM transaction_assets ta
        INNER JOIN transactions t ON t.id = ta.transaction_id
        WHERE t.is_deleted = 0
        GROUP BY ta.asset_id
        """
    )
    fun observeAssetTransactionFlows(): Flow<List<AssetTxFlowProjection>>

    @Query("SELECT * FROM asset_transfers ORDER BY occurred_at_epoch_ms DESC, id DESC LIMIT :limit")
    fun observeRecentTransfers(limit: Int = 50): Flow<List<AssetTransferEntity>>

    @Query("SELECT * FROM asset_transfers ORDER BY occurred_at_epoch_ms DESC, id DESC")
    suspend fun getAllTransfersOnce(): List<AssetTransferEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransfer(transfer: AssetTransferEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfers(transfers: List<AssetTransferEntity>)

    @Query("SELECT originKey FROM asset_transfers WHERE originKey LIKE 'qianji:%'")
    suspend fun qianjiOrigins(): List<String>

    @Query("SELECT COUNT(*) FROM asset_transfers WHERE originKey LIKE :prefix || '%'")
    suspend fun countImportedFlows(prefix: String): Int

    @Query("DELETE FROM asset_transfers WHERE originKey LIKE :prefix || '%'")
    suspend fun rollbackImportedFlows(prefix: String): Int

    @Query("SELECT * FROM asset_transfers WHERE id = :transferId")
    suspend fun transferById(transferId: Long): AssetTransferEntity?

    @Query("""SELECT * FROM asset_transfers
        WHERE occurred_at_epoch_ms >= :start AND occurred_at_epoch_ms < :end
        ORDER BY occurred_at_epoch_ms DESC, id DESC""")
    fun monthTransfers(start: Long, end: Long): Flow<List<AssetTransferEntity>>

    @Update suspend fun updateTransfer(row: AssetTransferEntity): Int

    @Query("DELETE FROM asset_transfers WHERE id = :transferId")
    suspend fun deleteTransfer(transferId: Long)

    @Query("DELETE FROM asset_transfers")
    suspend fun deleteAllTransfers()

    @Query("DELETE FROM transaction_assets")
    suspend fun deleteAllTransactionAssets()

    @Query("DELETE FROM asset_accounts")
    suspend fun deleteAllAccounts()
}
