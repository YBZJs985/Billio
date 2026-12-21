package com.foldledger.app.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "merchant_icon_rules", indices = [Index(value = ["keyword"], unique = true)])
data class MerchantIconRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val keyword: String,
    @ColumnInfo(name = "icon_type") val iconType: String,
    @ColumnInfo(name = "icon_value") val iconValue: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

data class IconCandidate(val id: Long, val merchant: String?, val note: String)

@Dao
interface MerchantIconDao {
    @Query("SELECT * FROM merchant_icon_rules ORDER BY updated_at DESC, id DESC")
    fun observe(): Flow<List<MerchantIconRule>>

    @Query("SELECT * FROM merchant_icon_rules ORDER BY updated_at DESC, id DESC")
    suspend fun all(): List<MerchantIconRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun remember(rule: MerchantIconRule)

    @Query("DELETE FROM merchant_icon_rules WHERE id=:id")
    suspend fun forget(id: Long)

    @Query("DELETE FROM merchant_icon_rules")
    suspend fun clear()

    @Query("""SELECT EXISTS(SELECT 1 FROM transactions WHERE custom_icon_type='LOCAL_IMAGE' AND custom_icon_value=:name)
              OR EXISTS(SELECT 1 FROM merchant_icon_rules WHERE icon_type='LOCAL_IMAGE' AND icon_value=:name)
              OR EXISTS(SELECT 1 FROM asset_accounts WHERE brandIconKey=:name)""")
    suspend fun referenced(name: String): Boolean

    @Query("""SELECT id,merchant,note FROM transactions WHERE id>:after AND is_deleted=0 AND icon_locked=0
              AND custom_icon_type IS NULL ORDER BY id LIMIT 300""")
    suspend fun candidates(after: Long): List<IconCandidate>

    @Query("""UPDATE transactions SET custom_icon_type=:type,custom_icon_value=:value,icon_locked=:locked
              WHERE id=:id AND is_deleted=0""")
    suspend fun set(id: Long, type: String?, value: String?, locked: Boolean): Int
}
