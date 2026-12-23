package com.foldledger.app.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class DatabaseMigrationTest {

    // Compare every column that existed before the additive v18 migration.
    private fun legacyColumns(table: String, version: Int): String {
        if (table !in setOf("transactions", "pending_auto_records", "asset_accounts", "asset_transfers")) return "*"
        val entities = JSONObject(resolveSchemaFile(version).readText()).getJSONObject("database").getJSONArray("entities")
        val fields = (0 until entities.length()).map { entities.getJSONObject(it) }
            .single { it.getString("tableName") == table }.getJSONArray("fields")
        return (0 until fields.length()).joinToString { "`" + fields.getJSONObject(it).getString("columnName") + "`" }
    }

    private fun resolveSchemaFile(version: Int): File {
        val candidates = listOf(
            File("schemas/com.foldledger.app.core.database.FoldLedgerDatabase/$version.json"),
            File("app/schemas/com.foldledger.app.core.database.FoldLedgerDatabase/$version.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("找不到 Room schema 文件 v$version")
    }

    @Test
    fun migrate6To7_preservesEveryLegacyTableAndCreatesEmptyLifecycleTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration-v6-to-v7.db")
        context.deleteDatabase(dbFile.name)
        val schema = JSONObject(resolveSchemaFile(6).readText()).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.name).callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (index in 0 until entities.length()) {
                        val entity = entities.getJSONObject(index)
                        val name = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", name))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (i in 0 until indices.length()) db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", name))
                    }
                    db.execSQL("INSERT INTO categories VALUES(1,NULL,'EXPENSE','测试','shopping','default',0,0,0,123,123)")
                    db.execSQL("""INSERT INTO transactions (id,type,amount_minor,currency_code,occurred_at_epoch_ms,primary_category_id,
                        note,source,is_deleted,created_at_epoch_ms,updated_at_epoch_ms,external_ref,extra_metadata_json)
                        VALUES(71,'EXPENSE',9223372036854775806,'CNY',1700000000000,1,'合成账单','IMPORT',1,123,321,'original','{"source_app":"demo"}')""")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        fun snapshot(db: SupportSQLiteDatabase) = (0 until entities.length()).associate { index ->
            val table = entities.getJSONObject(index).getString("tableName")
            table to db.query("SELECT ${legacyColumns(table, 6)} FROM `$table` ORDER BY rowid").use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
            }
        }
        val original = snapshot(helper.writableDatabase)
        helper.close()
        assertTrue(resolveSchemaFile(7).exists())
        val migrated = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(
                FoldLedgerDatabase.MIGRATION_6_7, FoldLedgerDatabase.MIGRATION_7_8, FoldLedgerDatabase.MIGRATION_8_9,
                FoldLedgerDatabase.MIGRATION_9_10, FoldLedgerDatabase.MIGRATION_10_11, FoldLedgerDatabase.MIGRATION_11_12,
                FoldLedgerDatabase.MIGRATION_12_13,
                FoldLedgerDatabase.MIGRATION_13_14,
                FoldLedgerDatabase.MIGRATION_14_15,
                FoldLedgerDatabase.MIGRATION_15_16,
                FoldLedgerDatabase.MIGRATION_16_17,
                FoldLedgerDatabase.MIGRATION_17_18,
                FoldLedgerDatabase.MIGRATION_18_19, FoldLedgerDatabase.MIGRATION_19_20, FoldLedgerDatabase.MIGRATION_20_21, FoldLedgerDatabase.MIGRATION_21_22, FoldLedgerDatabase.MIGRATION_22_23
            ).allowMainThreadQueries().build()
        try {
            assertEquals(original, snapshot(migrated.openHelper.writableDatabase))
            assertTrue(migrated.lifecycleDao().items().isEmpty())
            assertTrue(migrated.lifecycleDao().links().isEmpty())
            assertTrue(migrated.lifecycleDao().photos().isEmpty())
            assertTrue(migrated.refundDao().links().isEmpty())
            assertNull(migrated.consumptionTimeDao().profile())
            assertTrue(migrated.subscriptionDao().usageNotes().isEmpty())
            assertTrue(migrated.priceDao().products().isEmpty())
            assertTrue(migrated.reviewDao().all().isEmpty())
            assertTrue(migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        } finally {
            migrated.close()
            context.deleteDatabase(dbFile.name)
        }
    }

    @Test
    fun migrate1To2_preservesAllTransactionsCategoriesBatchesAndNoteStats() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = context.getDatabasePath("migration-v1-to-v2-test.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val schemaV1 = JSONObject(resolveSchemaFile(1).readText())
        val schemaV2File = resolveSchemaFile(2)
        assertTrue("缺少导出 schema 2.json", schemaV2File.exists())
        val entitiesV1 = schemaV1.getJSONObject("database").getJSONArray("entities")

        // 使用 Room 官方导出的 1.json DDL 创建真实 SQLite v1 数据库并写入旧版数据
        val openHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entitiesV1.length()) {
                            val entity = entitiesV1.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                val indexSql = indices.getJSONObject(j)
                                    .getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(indexSql)
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val dbV1 = openHelper.writableDatabase
        dbV1.execSQL("PRAGMA foreign_keys=ON;")
        dbV1.execSQL(
            """
            INSERT INTO categories (id, parent_id, type, name, icon_key, color_token, sort_order, is_archived, is_system_default, created_at_epoch_ms, updated_at_epoch_ms)
            VALUES (1, NULL, 'EXPENSE', '餐饮', 'dining', 'default', 1, 0, 1, 1000, 1000)
            """.trimIndent()
        )
        dbV1.execSQL(
            """
            INSERT INTO import_batches (id, source_app, file_name, file_sha256, status, total_rows, imported_rows, skipped_duplicate_rows, failed_rows, created_at_epoch_ms)
            VALUES (10, 'legacy', 'test.csv', 'abc123', 'COMMITTED', 1, 1, 0, 0, 2000)
            """.trimIndent()
        )
        dbV1.execSQL(
            """
            INSERT INTO transactions (id, type, amount_minor, currency_code, occurred_at_epoch_ms, primary_category_id, sub_category_id, note, merchant, source, import_batch_id, dedup_fingerprint, external_ref, is_deleted, created_at_epoch_ms, updated_at_epoch_ms)
            VALUES (100, 'EXPENSE', 3850, 'CNY', 1700000000000, 1, NULL, '牛肉面', '面馆', 'MANUAL', 10, 'fp1', 'ref1', 0, 2000, 2000)
            """.trimIndent()
        )
        dbV1.execSQL(
            """
            INSERT INTO note_usage_stats (id, category_id, normalized_note, display_note, use_count, last_used_at_epoch_ms)
            VALUES (5, 1, '牛肉面', '牛肉面', 3, 2000)
            """.trimIndent()
        )
        dbV1.close()
        openHelper.close()

        // 通过 Room v4 + MIGRATION_1_2/MIGRATION_2_3/MIGRATION_3_4 打开，Room 会自动严格校验迁移后每张表结构与 4.json 一致
        val roomDb = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(
                FoldLedgerDatabase.MIGRATION_1_2,
                FoldLedgerDatabase.MIGRATION_2_3,
                FoldLedgerDatabase.MIGRATION_3_4,
                FoldLedgerDatabase.MIGRATION_4_5,
                FoldLedgerDatabase.MIGRATION_5_6,
                FoldLedgerDatabase.MIGRATION_6_7,
                FoldLedgerDatabase.MIGRATION_7_8,
                FoldLedgerDatabase.MIGRATION_8_9,
                FoldLedgerDatabase.MIGRATION_9_10,
                FoldLedgerDatabase.MIGRATION_10_11,
                FoldLedgerDatabase.MIGRATION_11_12,
                FoldLedgerDatabase.MIGRATION_12_13,
                FoldLedgerDatabase.MIGRATION_13_14,
                FoldLedgerDatabase.MIGRATION_14_15,
                FoldLedgerDatabase.MIGRATION_15_16,
                FoldLedgerDatabase.MIGRATION_16_17,
                FoldLedgerDatabase.MIGRATION_17_18,
                FoldLedgerDatabase.MIGRATION_18_19, FoldLedgerDatabase.MIGRATION_19_20, FoldLedgerDatabase.MIGRATION_20_21, FoldLedgerDatabase.MIGRATION_21_22, FoldLedgerDatabase.MIGRATION_22_23
            )
            .allowMainThreadQueries()
            .build()
        try {
            val txs = roomDb.transactionDao().getAllIncludingDeleted()
            assertEquals(1, txs.size)
            val tx = txs.single()
            assertEquals(3850L, tx.amountMinor)
            assertEquals(TransactionType.EXPENSE, tx.type)
            assertEquals(TransactionSource.MANUAL, tx.source)
            assertEquals("牛肉面", tx.note)
            assertTrue(tx.includeInTotals)
            assertTrue(tx.includeInBudget)
            assertNull(tx.extraMetadataJson)
            assertNull(tx.importedBaselineHash)

            val batches = roomDb.importBatchDao().getAllOnce()
            assertEquals(1, batches.size)
            assertEquals(ImportBatchStatus.COMMITTED, batches.single().status)
            assertNull(batches.single().rolledBackAtEpochMs)

            val categories = roomDb.categoryDao().getAllOnce()
            assertEquals(1, categories.size)
            assertEquals("餐饮", categories.single().name)

            val stats = roomDb.noteUsageStatDao().getAllOnce()
            assertEquals(1, stats.size)
            assertEquals(3, stats.single().useCount)
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun migrate3To4_preservesExistingSubscriptionsAndAddsBrandUsageTable() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = context.getDatabasePath("migration-v3-to-v4-test.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val schemaV3 = JSONObject(resolveSchemaFile(3).readText())
        val entitiesV3 = schemaV3.getJSONObject("database").getJSONArray("entities")

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entitiesV3.length()) {
                            val entity = entitiesV3.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                val indexSql = indices.getJSONObject(j)
                                    .getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(indexSql)
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val dbV3 = openHelper.writableDatabase
        dbV3.execSQL("PRAGMA foreign_keys=ON;")
        dbV3.execSQL(
            """
            INSERT INTO categories (id, parent_id, type, name, icon_key, color_token, sort_order, is_archived, is_system_default, created_at_epoch_ms, updated_at_epoch_ms)
            VALUES (1, NULL, 'EXPENSE', '软件', 'software', 'default', 1, 0, 1, 1000, 1000)
            """.trimIndent()
        )
        dbV3.execSQL(
            """
            INSERT INTO subscriptions (id, name, icon_key, theme_key, expected_minor, primary_category_id, sub_category_id, start_day, next_due_day, anchor_day, cycle, custom_days, auto_renew, reminder_days, reminder_minute, note, status, notification_key)
            VALUES (7, 'ChatGPT Plus', 'ai_agent', 'sand', 14500, 1, NULL, 19723, 19754, 1, 'MONTH', NULL, 1, '3,1,0', 540, '旧版订阅', 'ACTIVE', 'nk-7')
            """.trimIndent()
        )
        dbV3.execSQL(
            """
            INSERT INTO subscription_renewals (id, subscription_id, due_day, next_due_day, expected_minor, paid_minor, paid_day, transaction_id, skipped)
            VALUES (1, 7, 19723, 19754, 14500, 14500, 19723, NULL, 0)
            """.trimIndent()
        )
        dbV3.close()
        openHelper.close()

        val roomDb = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(
                FoldLedgerDatabase.MIGRATION_1_2,
                FoldLedgerDatabase.MIGRATION_2_3,
                FoldLedgerDatabase.MIGRATION_3_4,
                FoldLedgerDatabase.MIGRATION_4_5,
                FoldLedgerDatabase.MIGRATION_5_6,
                FoldLedgerDatabase.MIGRATION_6_7,
                FoldLedgerDatabase.MIGRATION_7_8,
                FoldLedgerDatabase.MIGRATION_8_9,
                FoldLedgerDatabase.MIGRATION_9_10,
                FoldLedgerDatabase.MIGRATION_10_11,
                FoldLedgerDatabase.MIGRATION_11_12,
                FoldLedgerDatabase.MIGRATION_12_13,
                FoldLedgerDatabase.MIGRATION_13_14,
                FoldLedgerDatabase.MIGRATION_14_15,
                FoldLedgerDatabase.MIGRATION_15_16,
                FoldLedgerDatabase.MIGRATION_16_17,
                FoldLedgerDatabase.MIGRATION_17_18,
                FoldLedgerDatabase.MIGRATION_18_19, FoldLedgerDatabase.MIGRATION_19_20, FoldLedgerDatabase.MIGRATION_20_21, FoldLedgerDatabase.MIGRATION_21_22, FoldLedgerDatabase.MIGRATION_22_23
            )
            .allowMainThreadQueries()
            .build()
        try {
            val subs = roomDb.subscriptionDao().subscriptions()
            assertEquals(1, subs.size)
            val sub = subs.single()
            assertEquals("ChatGPT Plus", sub.name)
            assertEquals(14500L, sub.expectedMinor)
            assertEquals("CAT3D", sub.iconSourceType)
            assertEquals("", sub.brandId)
            assertEquals("", sub.customImageId)

            val renewals = roomDb.subscriptionDao().renewals()
            assertEquals(1, renewals.size)
            assertEquals(14500L, renewals.single().paidMinor)

            assertTrue(roomDb.subscriptionDao().brandUsage().isEmpty())
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun migrate4To5_preservesExistingDataAndAddsCostInsightTables() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = context.getDatabasePath("migration-v4-to-v5-test.db")
        if (dbFile.exists()) dbFile.delete()
        dbFile.parentFile?.mkdirs()

        val schemaV4 = JSONObject(resolveSchemaFile(4).readText())
        val entitiesV4 = schemaV4.getJSONObject("database").getJSONArray("entities")

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entitiesV4.length()) {
                            val entity = entitiesV4.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                            db.execSQL(createSql)
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                val indexSql = indices.getJSONObject(j)
                                    .getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                                db.execSQL(indexSql)
                            }
                        }
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val dbV4 = openHelper.writableDatabase
        dbV4.execSQL("PRAGMA foreign_keys=ON;")
        dbV4.execSQL(
            """
            INSERT INTO categories (id, parent_id, type, name, icon_key, color_token, sort_order, is_archived, is_system_default, created_at_epoch_ms, updated_at_epoch_ms)
            VALUES (1, NULL, 'EXPENSE', '餐饮', 'dining', 'default', 1, 0, 1, 1000, 1000)
            """.trimIndent()
        )
        dbV4.execSQL(
            """
            INSERT INTO transactions (id, type, amount_minor, currency_code, occurred_at_epoch_ms, primary_category_id, sub_category_id, note, merchant, source, import_batch_id, dedup_fingerprint, external_ref, include_in_totals, include_in_budget, extra_metadata_json, imported_baseline_hash, is_deleted, created_at_epoch_ms, updated_at_epoch_ms)
            VALUES (11, 'EXPENSE', 4200, 'CNY', 1700000000000, 1, NULL, '午饭', NULL, 'MANUAL', NULL, NULL, NULL, 1, 1, NULL, NULL, 0, 1000, 1000)
            """.trimIndent()
        )
        dbV4.close()
        openHelper.close()

        val roomDb = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(
                FoldLedgerDatabase.MIGRATION_1_2,
                FoldLedgerDatabase.MIGRATION_2_3,
                FoldLedgerDatabase.MIGRATION_3_4,
                FoldLedgerDatabase.MIGRATION_4_5,
                FoldLedgerDatabase.MIGRATION_5_6,
                FoldLedgerDatabase.MIGRATION_6_7,
                FoldLedgerDatabase.MIGRATION_7_8,
                FoldLedgerDatabase.MIGRATION_8_9,
                FoldLedgerDatabase.MIGRATION_9_10,
                FoldLedgerDatabase.MIGRATION_10_11,
                FoldLedgerDatabase.MIGRATION_11_12,
                FoldLedgerDatabase.MIGRATION_12_13,
                FoldLedgerDatabase.MIGRATION_13_14,
                FoldLedgerDatabase.MIGRATION_14_15,
                FoldLedgerDatabase.MIGRATION_15_16,
                FoldLedgerDatabase.MIGRATION_16_17,
                FoldLedgerDatabase.MIGRATION_17_18,
                FoldLedgerDatabase.MIGRATION_18_19, FoldLedgerDatabase.MIGRATION_19_20, FoldLedgerDatabase.MIGRATION_20_21, FoldLedgerDatabase.MIGRATION_21_22, FoldLedgerDatabase.MIGRATION_22_23
            )
            .allowMainThreadQueries()
            .build()
        try {
            val txs = roomDb.transactionDao().getAllIncludingDeleted()
            assertEquals(1, txs.size)
            assertEquals(4200L, txs.single().amountMinor)

            val costDao = roomDb.costInsightDao()
            assertTrue(costDao.getCategoryCostProfilesOnce().isEmpty())
            assertTrue(costDao.getTransactionCostTagsOnce().isEmpty())

            costDao.upsertCategoryCostProfile(
                com.foldledger.app.core.database.entity.CategoryCostProfileEntity(
                    categoryId = 1L,
                    necessity = "ESSENTIAL",
                    defaultRecurring = false,
                    updatedAtEpochMs = 2000L
                )
            )
            costDao.upsertTransactionCostTag(
                com.foldledger.app.core.database.entity.TransactionCostTagEntity(
                    transactionId = 11L,
                    necessityOverride = "DISCRETIONARY",
                    natureOverride = null,
                    includeInLivingCost = null,
                    updatedAtEpochMs = 2000L
                )
            )
            assertEquals(1, costDao.getCategoryCostProfilesOnce().size)
            assertEquals(1, costDao.getTransactionCostTagsOnce().size)
        } finally {
            roomDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun migrate12To13_preservesAllV12DataAndCreatesBooksAssetsSchedulesTables() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = context.getDatabasePath("migration-v12-to-v13-test.db")
        context.deleteDatabase(dbFile.name)

        val schemaV12 = JSONObject(resolveSchemaFile(12).readText()).getJSONObject("database")
        val entitiesV12 = schemaV12.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.name)
                .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entitiesV12.length()) {
                            val entity = entitiesV12.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName))
                            }
                        }
                        db.execSQL(
                            """
                            INSERT INTO categories (id, parent_id, type, name, icon_key, color_token, sort_order, is_archived, is_system_default, created_at_epoch_ms, updated_at_epoch_ms)
                            VALUES (1, NULL, 'EXPENSE', '餐饮', 'dining', 'default', 1, 0, 1, 1000, 1000)
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO transactions (id, type, amount_minor, currency_code, occurred_at_epoch_ms, primary_category_id, sub_category_id, note, merchant, source, import_batch_id, dedup_fingerprint, external_ref, include_in_totals, include_in_budget, extra_metadata_json, imported_baseline_hash, is_deleted, created_at_epoch_ms, updated_at_epoch_ms)
                            VALUES (47, 'EXPENSE', 6890, 'CNY', 1735603200000, 1, NULL, 'v47 真实消费', '面馆', 'MANUAL', NULL, NULL, NULL, 1, 1, NULL, NULL, 0, 1000, 1000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        fun snapshot(db: SupportSQLiteDatabase) = (0 until entitiesV12.length()).associate { index ->
            val table = entitiesV12.getJSONObject(index).getString("tableName")
            table to db.query("SELECT ${legacyColumns(table, 12)} FROM `$table` ORDER BY rowid").use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
            }
        }
        val beforeSnapshot = snapshot(helper.writableDatabase)
        helper.close()

        assertTrue(resolveSchemaFile(13).exists())
        val migrated = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(*FoldLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(23, migrated.openHelper.readableDatabase.version)
            assertEquals(beforeSnapshot, snapshot(migrated.openHelper.writableDatabase))
            val tx = migrated.transactionDao().getById(47L)!!
            assertEquals(6890L, tx.amountMinor)
            assertEquals("v47 真实消费", tx.note)
            assertTrue(migrated.ledgerBookDao().getAllBooksOnce().isEmpty())
            assertTrue(migrated.assetAccountDao().getAllAccountsOnce().isEmpty())
            assertTrue(migrated.scheduledTransactionDao().getAllRulesOnce().isEmpty())
            assertTrue(migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        } finally {
            migrated.close()
            context.deleteDatabase(dbFile.name)
        }
    }

    @Test
    fun migrate13To14_preservesAllV13DataAndCreatesMoneyFlowTables() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dbFile = context.getDatabasePath("migration-v13-to-v14-test.db")
        context.deleteDatabase(dbFile.name)

        val schemaV13 = JSONObject(resolveSchemaFile(13).readText()).getJSONObject("database")
        val entitiesV13 = schemaV13.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.name)
                .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entitiesV13.length()) {
                            val entity = entitiesV13.getJSONObject(i)
                            val tableName = entity.getString("tableName")
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", tableName))
                            val indices = entity.optJSONArray("indices") ?: continue
                            for (j in 0 until indices.length()) {
                                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName))
                            }
                        }
                        db.execSQL(
                            """
                            INSERT INTO categories (id, parent_id, type, name, icon_key, color_token, sort_order, is_archived, is_system_default, created_at_epoch_ms, updated_at_epoch_ms)
                            VALUES (1, NULL, 'INCOME', '副业收入', 'finance', 'gold', 1, 0, 1, 1000, 1000)
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO transactions (id, type, amount_minor, currency_code, occurred_at_epoch_ms, primary_category_id, sub_category_id, note, merchant, source, import_batch_id, dedup_fingerprint, external_ref, include_in_totals, include_in_budget, extra_metadata_json, imported_baseline_hash, is_deleted, created_at_epoch_ms, updated_at_epoch_ms)
                            VALUES (54, 'INCOME', 120000, 'CNY', 1735603200000, 1, NULL, 'v53 历史收入', '客户A', 'MANUAL', NULL, NULL, NULL, 1, 1, NULL, NULL, 0, 1000, 1000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        fun snapshot(db: SupportSQLiteDatabase) = (0 until entitiesV13.length()).associate { index ->
            val table = entitiesV13.getJSONObject(index).getString("tableName")
            table to db.query("SELECT ${legacyColumns(table, 13)} FROM `$table` ORDER BY rowid").use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
            }
        }
        val beforeSnapshot = snapshot(helper.writableDatabase)
        helper.close()

        assertTrue(resolveSchemaFile(14).exists())
        val migrated = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(*FoldLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(23, migrated.openHelper.readableDatabase.version)
            assertEquals(beforeSnapshot, snapshot(migrated.openHelper.writableDatabase))
            val tx = migrated.transactionDao().getById(54L)!!
            assertEquals(120000L, tx.amountMinor)
            assertEquals("v53 历史收入", tx.note)
            assertTrue(migrated.moneyFlowDao().getAllContactsOnce().isEmpty())
            assertTrue(migrated.moneyFlowDao().getAllProjectsOnce().isEmpty())
            assertTrue(migrated.moneyFlowDao().getAllItemsOnce().isEmpty())
            assertTrue(migrated.moneyFlowDao().getAllSettlementsOnce().isEmpty())
            assertTrue(migrated.moneyFlowDao().getAllAllocationsOnce().isEmpty())
            assertTrue(migrated.moneyFlowDao().getAllTitleHistoryOnce().isEmpty())
            assertTrue(migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        } finally {
            migrated.close()
            context.deleteDatabase(dbFile.name)
        }
    }
    @Test
    fun migrate14To15_preservesExistingItemsAndPhotos() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration-v14-to-v15.db")
        context.deleteDatabase(dbFile.name)
        val schema = JSONObject(resolveSchemaFile(14).readText()).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.name).callback(object : SupportSQLiteOpenHelper.Callback(14) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (index in 0 until entities.length()) {
                        val entity = entities.getJSONObject(index)
                        val name = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", name))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (i in 0 until indices.length()) db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", name))
                    }
                    db.execSQL("INSERT INTO lifecycle_items VALUES('original','旧物品','other','shopping',19000,0,NULL,NULL,0,3)")
                    db.execSQL("INSERT INTO lifecycle_photos VALUES('original', X'112233')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        helper.writableDatabase
        helper.close()
        val migrated = Room.databaseBuilder(context, FoldLedgerDatabase::class.java, dbFile.name)
            .addMigrations(*FoldLedgerDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            val original = requireNotNull(migrated.lifecycleDao().item("original"))
            assertEquals("旧物品", original.name)
            assertEquals(3, original.milestoneFlags)
            assertNull(original.importCostMinor)
            assertNull(original.importSaleMinor)
            assertTrue(migrated.lifecycleDao().photos().single().image.contentEquals(byteArrayOf(17,34,51)))
            assertTrue(migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { !it.moveToFirst() })
        } finally {
            migrated.close()
            context.deleteDatabase(dbFile.name)
        }
    }
    @Test
    fun migrate16To18_keepsAllLegacyRowsAndStartsWithoutChat() = checkIconUpgrade(16)

    @Test
    fun migrate17To18_preservesEveryFieldAndDefaultsToCategory() = checkIconUpgrade(17)

    @Test
    fun migrate18To19_preservesAccountsBalancesAndBindings() = checkIconUpgrade(18)

    @Test fun migrate19To20_preservesLedgerAndDefaults() = checkIconUpgrade(19)

    @Test fun migrate20To21_preservesBillsAndAccountsAndSeedsClaims() = checkIconUpgrade(20)

    private fun checkIconUpgrade(version: Int) = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = context.getDatabasePath("migration-v$version-to-v18.db")
        context.deleteDatabase(dbFile.name)
        val schema = JSONObject(resolveSchemaFile(version).readText()).getJSONObject("database")
        val entities = schema.getJSONArray("entities")
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.name).callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (index in 0 until entities.length()) {
                        val entity = entities.getJSONObject(index)
                        val name = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", name))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (i in 0 until indices.length()) db.execSQL(indices.getJSONObject(i).getString("createSql").replace("\${TABLE_NAME}", name))
                    }
                    db.execSQL("INSERT INTO categories (id,type,name,icon_key,color_token,sort_order,is_archived,is_system_default,created_at_epoch_ms,updated_at_epoch_ms) VALUES(1,'EXPENSE','测试','shopping','default',0,0,0,123,123)")
                    db.execSQL("""INSERT INTO transactions (id,type,amount_minor,currency_code,occurred_at_epoch_ms,primary_category_id,
                        note,source,is_deleted,created_at_epoch_ms,updated_at_epoch_ms,external_ref,extra_metadata_json)
                        VALUES(71,'EXPENSE',9223372036854775806,'CNY',1700000000000,1,'合成账单','IMPORT',1,123,321,'original','{"source_app":"demo"}')""")
                    db.execSQL("""INSERT INTO transactions (id,type,amount_minor,currency_code,occurred_at_epoch_ms,primary_category_id,
                        note,source,is_deleted,created_at_epoch_ms,updated_at_epoch_ms)
                        VALUES(72,'EXPENSE',101,'CNY',1700000000001,1,'保留账单','MANUAL',0,123,321)""")
                    db.execSQL("INSERT INTO asset_accounts(id,name,kind,icon_key,color_token,initial_balance_minor,last_four,include_in_net_worth,is_default,sort_order,is_archived,note,created_at_epoch_ms,updated_at_epoch_ms) VALUES(7,'招商银行','BANK_CARD','cash','gold',12345,'4859',1,1,0,0,'备注',1,2),(8,'信用卡','CREDIT_CARD','credit_card','gold',-500,'',1,0,1,0,'',3,4)")
                    if (version >= 19) db.execSQL("UPDATE asset_accounts SET accountGroup='CREDIT' WHERE id=8")
                    db.execSQL("INSERT INTO transaction_assets VALUES(72,7)")
                    db.execSQL("INSERT INTO asset_transfers(from_asset_id,to_asset_id,amount_minor,fee_minor,occurred_at_epoch_ms,note,created_at_epoch_ms) VALUES(7,8,100,0,5,'还款',5)")
                    if (version >= 19) db.execSQL("UPDATE asset_transfers SET transferKind='CREDIT_REPAYMENT'")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        fun snapshot(db: SupportSQLiteDatabase) = (0 until entities.length()).associate { index ->
            val table = entities.getJSONObject(index).getString("tableName")
            table to db.query("SELECT ${legacyColumns(table, version)} FROM `$table` ORDER BY rowid").use { c ->
                buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
            }
        }
        val original = snapshot(helper.writableDatabase)
        helper.close()
        val migrated=Room.databaseBuilder(context,FoldLedgerDatabase::class.java,dbFile.name)
            .addMigrations(*FoldLedgerDatabase.ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            assertEquals(original,snapshot(migrated.openHelper.writableDatabase))
            assertEquals(23,migrated.openHelper.readableDatabase.version)
            assertEquals(listOf("餐饮","交通","设备","住宿","道具","场地","人员劳务","其它"), migrated.claimDao().categories().map { it.name })
            val assets = migrated.assetAccountDao()
            assertEquals("FUND", assets.getById(7)!!.accountGroup.name)
            assertEquals("CREDIT", assets.getById(8)!!.accountGroup.name)
            assertNull(assets.getById(7)!!.pocket)
            assertTrue(!assets.recent().single().isRecurringTransfer)
            assertEquals("CREDIT_REPAYMENT", assets.recent().single().transferKind.name)
            assertTrue(migrated.icons().all().isEmpty())
            val bills = migrated.transactionDao().getAllIncludingDeleted()
            assertEquals(2, bills.size)
            assertTrue(bills.all { it.customIconType == null && it.customIconValue == null && !it.iconLocked })
            assertEquals(101L,migrated.transactionDao().getById(72)!!.amountMinor)
            assertNull(migrated.chatStore().lastChange())
        } finally {
            migrated.close()
            context.deleteDatabase(dbFile.name)
        }
    }
}
