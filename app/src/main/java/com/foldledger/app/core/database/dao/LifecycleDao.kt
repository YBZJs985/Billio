package com.foldledger.app.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.LifecyclePhotoEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.flow.Flow

data class LifecycleBill(
    @Embedded val transaction: TransactionEntity,
    val categoryName: String,
    val categoryIcon: String
) {
    val title: String get() = transaction.note.takeIf(String::isNotBlank)
        ?: transaction.merchant?.takeIf(String::isNotBlank) ?: categoryName

    val isPrincipalPayment: Boolean get() = categoryIcon in setOf("a10_loan", "mortgage") ||
        categoryName.contains("车贷") || categoryName.contains("房贷") || categoryName.contains("月供") ||
        title.contains("车贷") || title.contains("房贷") || title.contains("月供") || title.contains("还贷本金")
}

@Dao
interface LifecycleDao {
    @Query("SELECT * FROM lifecycle_items ORDER BY acquired_day DESC, id")
    suspend fun items(): List<LifecycleItemEntity>

    @Query("SELECT * FROM lifecycle_items WHERE id = :id")
    suspend fun item(id: String): LifecycleItemEntity?

    @Query("SELECT * FROM lifecycle_links ORDER BY id")
    suspend fun links(): List<LifecycleLinkEntity>

    @Query("SELECT * FROM lifecycle_links WHERE item_id = :itemId ORDER BY id")
    suspend fun linksForItem(itemId: String): List<LifecycleLinkEntity>

    @Query("SELECT * FROM lifecycle_links WHERE bill_id = :billId ORDER BY id")
    suspend fun linksForBill(billId: Long): List<LifecycleLinkEntity>

    @Query("SELECT * FROM lifecycle_photos WHERE item_id = :itemId")
    fun observePhoto(itemId: String): Flow<LifecyclePhotoEntity?>

    @Query("""SELECT p.* FROM lifecycle_photos p JOIN lifecycle_links l ON p.item_id = l.item_id
        WHERE l.bill_id = :bill AND l.bill_created_at = :created AND l.kind = 'purchase'
        AND l.amount_minor = :amount AND (SELECT COUNT(*) FROM lifecycle_links WHERE bill_id = :bill) = 1""")
    fun purchasePhoto(bill: Long, created: Long, amount: Long): Flow<LifecyclePhotoEntity?>

    @Query("SELECT item_id FROM lifecycle_photos ORDER BY item_id")
    suspend fun photoIds(): List<String>

    @Query("SELECT * FROM lifecycle_photos ORDER BY item_id")
    suspend fun photos(): List<LifecyclePhotoEntity>

    @Query("SELECT COALESCE(SUM(LENGTH(image)), 0) FROM lifecycle_photos WHERE item_id != :itemId")
    suspend fun otherPhotoBytes(itemId: String): Long

    @Upsert suspend fun saveItem(item: LifecycleItemEntity)
    @Upsert suspend fun saveLink(link: LifecycleLinkEntity)
    @Upsert suspend fun savePhoto(photo: LifecyclePhotoEntity)
    @Insert suspend fun insertItems(items: List<LifecycleItemEntity>)
    @Insert suspend fun insertLinks(links: List<LifecycleLinkEntity>)
    @Insert suspend fun insertPhotos(photos: List<LifecyclePhotoEntity>)

    @Query("DELETE FROM lifecycle_links WHERE id = :id AND item_id = :itemId")
    suspend fun deleteLink(itemId: String, id: String): Int

    @Query("DELETE FROM lifecycle_links WHERE item_id = :itemId AND kind = 'sale'")
    suspend fun deleteSales(itemId: String)

    @Query("DELETE FROM lifecycle_photos WHERE item_id = :itemId")
    suspend fun deletePhoto(itemId: String)

    @Query("DELETE FROM lifecycle_items")
    suspend fun deleteItems()

    @Query("""SELECT t.*, COALESCE(sub.name, cat.name, '未分类') AS categoryName,
        COALESCE(sub.icon_key, cat.icon_key, 'shopping') AS categoryIcon
        FROM transactions t LEFT JOIN categories sub ON sub.id = t.sub_category_id
        LEFT JOIN categories cat ON cat.id = t.primary_category_id WHERE t.id IN (:ids)""")
    suspend fun bills(ids: List<Long>): List<LifecycleBill>

    @Query("""SELECT t.*, COALESCE(sub.name, cat.name, '未分类') AS categoryName,
        COALESCE(sub.icon_key, cat.icon_key, 'shopping') AS categoryIcon
        FROM transactions t LEFT JOIN categories sub ON sub.id = t.sub_category_id
        LEFT JOIN categories cat ON cat.id = t.primary_category_id
        WHERE t.is_deleted = 0 AND t.type = 'EXPENSE' AND t.currency_code = 'CNY' AND t.include_in_totals = 1
        AND t.amount_minor >= :minimum AND t.occurred_at_epoch_ms <= :asOf
        AND COALESCE(cat.icon_key, '') NOT IN (:diningIcons) AND COALESCE(sub.icon_key, '') NOT IN (:diningIcons)
        AND COALESCE(trim(cat.name), '') NOT IN ('餐饮', '饮食', '餐饮美食', '美食餐饮')
        AND COALESCE(trim(sub.name), '') NOT IN ('餐饮', '饮食', '餐饮美食', '美食餐饮')
        AND NOT EXISTS (SELECT 1 FROM lifecycle_links l WHERE l.bill_id = t.id AND l.bill_created_at = t.created_at_epoch_ms)
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT 12""")
    suspend fun purchaseRecommendations(minimum: Long, asOf: Long, diningIcons: List<String>): List<LifecycleBill>

    @Query("""SELECT t.*, COALESCE(sub.name, cat.name, '未分类') AS categoryName,
        COALESCE(sub.icon_key, cat.icon_key, 'shopping') AS categoryIcon
        FROM transactions t LEFT JOIN categories sub ON sub.id = t.sub_category_id
        LEFT JOIN categories cat ON cat.id = t.primary_category_id
        WHERE t.is_deleted = 0 AND t.type = :type AND t.currency_code = 'CNY' AND t.amount_minor > 0
        AND t.occurred_at_epoch_ms >= :start AND t.occurred_at_epoch_ms < :end
        AND (t.occurred_at_epoch_ms < :cursorTime OR (t.occurred_at_epoch_ms = :cursorTime AND t.id < :cursorId))
        AND (:term = '' OR instr(lower(t.note), lower(:term)) > 0 OR instr(lower(t.merchant), lower(:term)) > 0
            OR instr(lower(cat.name), lower(:term)) > 0 OR instr(lower(sub.name), lower(:term)) > 0)
        ORDER BY t.occurred_at_epoch_ms DESC, t.id DESC LIMIT 40""")
    suspend fun search(type: TransactionType, start: Long, end: Long, term: String, cursorTime: Long, cursorId: Long): List<LifecycleBill>
}
