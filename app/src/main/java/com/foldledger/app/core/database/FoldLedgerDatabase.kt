package com.foldledger.app.core.database

import android.content.Context
import com.foldledger.app.core.reimbursement.*
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.foldledger.app.core.database.dao.AssetAccountDao
import com.foldledger.app.core.database.dao.CategoryDao
import com.foldledger.app.core.database.dao.ConsumptionTimeDao
import com.foldledger.app.core.database.dao.ConsumptionReviewDao
import com.foldledger.app.core.database.dao.CostInsightDao
import com.foldledger.app.core.database.dao.ImportBatchDao
import com.foldledger.app.core.database.dao.LedgerBookDao
import com.foldledger.app.core.database.dao.LifecycleDao
import com.foldledger.app.core.database.dao.MoneyFlowDao
import com.foldledger.app.core.database.dao.NoteUsageStatDao
import com.foldledger.app.core.database.dao.PendingAutoRecordDao
import com.foldledger.app.core.database.dao.PriceTrackingDao
import com.foldledger.app.core.database.dao.RefundDao
import com.foldledger.app.core.database.dao.ScheduledTransactionDao
import com.foldledger.app.core.database.dao.SubscriptionDao
import com.foldledger.app.core.database.dao.TransactionDao
import com.foldledger.app.core.database.entity.AssetAccountEntity
import com.foldledger.app.core.database.entity.AssetTransferEntity
import com.foldledger.app.core.database.entity.CategoryCostProfileEntity
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.database.entity.ConsumptionTimeProfile
import com.foldledger.app.core.database.entity.ConsumptionReview
import com.foldledger.app.core.database.entity.ImportBatchEntity
import com.foldledger.app.core.database.entity.LedgerBookCategoryEntity
import com.foldledger.app.core.database.entity.LedgerBookEntity
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.LifecyclePhotoEntity
import com.foldledger.app.core.database.entity.MoneyFlowAllocationEntity
import com.foldledger.app.core.database.entity.MoneyFlowContactEntity
import com.foldledger.app.core.database.entity.MoneyFlowItemEntity
import com.foldledger.app.core.database.entity.MoneyFlowProjectEntity
import com.foldledger.app.core.database.entity.MoneyFlowSettlementEntity
import com.foldledger.app.core.database.entity.MoneyFlowTitleHistoryEntity
import com.foldledger.app.core.database.entity.NoteUsageStatEntity
import com.foldledger.app.core.database.entity.PendingAutoRecordEntity
import com.foldledger.app.core.database.entity.PriceObservation
import com.foldledger.app.core.database.entity.PriceProduct
import com.foldledger.app.core.database.entity.RefundLinkEntity
import com.foldledger.app.core.database.entity.ScheduledRunEntity
import com.foldledger.app.core.database.entity.ScheduledTransactionEntity
import com.foldledger.app.core.database.entity.SubscriptionBrandUsageEntity
import com.foldledger.app.core.database.entity.SubscriptionEntity
import com.foldledger.app.core.database.entity.SubscriptionRenewalEntity
import com.foldledger.app.core.database.entity.SubscriptionUsageNote
import com.foldledger.app.core.database.entity.TransactionAssetEntity
import com.foldledger.app.core.database.entity.TransactionCostTagEntity
import com.foldledger.app.core.database.entity.TransactionEntity
import com.foldledger.app.core.database.entity.TransactionLedgerEntity

/**
 * FoldLedger 主数据库。
 * 严禁使用 fallbackToDestructiveMigration()，所有版本升级必须通过显式 Migration 保证用户账单不丢失。
 */
@Database(
    entities = [
        com.foldledger.app.core.database.entity.SavingEntry::class,
        ClaimPrefs::class, ClaimProject::class, ClaimCategory::class, ClaimBatch::class, Claim::class,
        CategoryEntity::class,
        TransactionEntity::class,
        MerchantIconRule::class,
        NoteUsageStatEntity::class,
        ImportBatchEntity::class,
        PendingAutoRecordEntity::class,
        SubscriptionEntity::class,
        SubscriptionRenewalEntity::class,
        SubscriptionBrandUsageEntity::class,
        CategoryCostProfileEntity::class,
        TransactionCostTagEntity::class,
        LifecycleItemEntity::class,
        LifecycleLinkEntity::class,
        LifecyclePhotoEntity::class,
        RefundLinkEntity::class,
        ConsumptionTimeProfile::class,
        SubscriptionUsageNote::class,
        PriceProduct::class,
        PriceObservation::class,
        ConsumptionReview::class,
        LedgerBookEntity::class,
        LedgerBookCategoryEntity::class,
        TransactionLedgerEntity::class,
        com.foldledger.app.core.database.entity.AssetPreferences::class,
        AssetAccountEntity::class,
        TransactionAssetEntity::class,
        AssetTransferEntity::class,
        ScheduledTransactionEntity::class,
        ScheduledRunEntity::class,
        MoneyFlowContactEntity::class,
        MoneyFlowProjectEntity::class,
        MoneyFlowItemEntity::class,
        MoneyFlowSettlementEntity::class,
        MoneyFlowAllocationEntity::class,
        MoneyFlowTitleHistoryEntity::class,
        com.foldledger.app.core.ai.ChatMessage::class
    ],
    version = 23,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FoldLedgerDatabase : RoomDatabase() {

    internal abstract fun claimDao(): ClaimDao
    abstract fun chatStore(): com.foldledger.app.core.ai.ChatStore
    abstract fun categoryDao(): CategoryDao
    abstract fun icons(): MerchantIconDao
    abstract fun transactionDao(): TransactionDao
    abstract fun noteUsageStatDao(): NoteUsageStatDao
    abstract fun importBatchDao(): ImportBatchDao
    abstract fun pendingAutoRecordDao(): PendingAutoRecordDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun costInsightDao(): CostInsightDao
    abstract fun lifecycleDao(): LifecycleDao
    abstract fun refundDao(): RefundDao
    abstract fun consumptionTimeDao(): ConsumptionTimeDao
    abstract fun priceDao(): PriceTrackingDao
    abstract fun reviewDao(): ConsumptionReviewDao
    abstract fun ledgerBookDao(): LedgerBookDao
    abstract fun assetAccountDao(): AssetAccountDao
    abstract fun scheduledTransactionDao(): ScheduledTransactionDao
    abstract fun moneyFlowDao(): MoneyFlowDao

    companion object {
        const val DATABASE_NAME = "fold_ledger.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN include_in_totals INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE transactions ADD COLUMN include_in_budget INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE transactions ADD COLUMN extra_metadata_json TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN imported_baseline_hash TEXT")
                db.execSQL("ALTER TABLE import_batches ADD COLUMN rolled_back_at_epoch_ms INTEGER")
                db.execSQL("ALTER TABLE import_batches ADD COLUMN notes TEXT")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS subscriptions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL,
                        icon_key TEXT NOT NULL, theme_key TEXT NOT NULL, expected_minor INTEGER NOT NULL,
                        primary_category_id INTEGER, sub_category_id INTEGER, start_day INTEGER NOT NULL,
                        next_due_day INTEGER NOT NULL, anchor_day INTEGER NOT NULL, cycle TEXT NOT NULL,
                        custom_days INTEGER, auto_renew INTEGER NOT NULL, reminder_days TEXT NOT NULL,
                        reminder_minute INTEGER NOT NULL, note TEXT NOT NULL, status TEXT NOT NULL,
                        notification_key TEXT NOT NULL,
                        FOREIGN KEY(primary_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(sub_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscriptions_primary_category_id ON subscriptions(primary_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscriptions_sub_category_id ON subscriptions(sub_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscriptions_next_due_day ON subscriptions(next_due_day)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_subscriptions_notification_key ON subscriptions(notification_key)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS subscription_renewals (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, subscription_id INTEGER NOT NULL,
                        due_day INTEGER NOT NULL, next_due_day INTEGER NOT NULL, expected_minor INTEGER NOT NULL,
                        paid_minor INTEGER, paid_day INTEGER, transaction_id INTEGER, skipped INTEGER NOT NULL,
                        FOREIGN KEY(subscription_id) REFERENCES subscriptions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_subscription_renewals_subscription_id_due_day ON subscription_renewals(subscription_id, due_day)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_subscription_renewals_transaction_id ON subscription_renewals(transaction_id)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN icon_source_type TEXT NOT NULL DEFAULT 'CAT3D'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN brand_id TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN custom_image_id TEXT NOT NULL DEFAULT ''")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS subscription_brand_usage (
                        brand_id TEXT NOT NULL,
                        use_count INTEGER NOT NULL DEFAULT 0,
                        last_used_epoch_ms INTEGER NOT NULL DEFAULT 0,
                        pinned INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(brand_id)
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS category_cost_profiles (
                        category_id INTEGER NOT NULL,
                        necessity TEXT NOT NULL DEFAULT 'UNCLASSIFIED',
                        default_recurring INTEGER NOT NULL DEFAULT 0,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        PRIMARY KEY(category_id),
                        FOREIGN KEY(category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS transaction_cost_tags (
                        transaction_id INTEGER NOT NULL,
                        necessity_override TEXT,
                        nature_override TEXT,
                        include_in_living_cost INTEGER,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        PRIMARY KEY(transaction_id),
                        FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN display_name TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS lifecycle_items (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, category TEXT NOT NULL, icon TEXT NOT NULL,
                    acquired_day INTEGER NOT NULL, zero_cost INTEGER NOT NULL, end_kind TEXT, end_day INTEGER,
                    no_proceeds INTEGER NOT NULL, milestone_flags INTEGER NOT NULL)""".trimIndent())
                db.execSQL("""CREATE TABLE IF NOT EXISTS lifecycle_links (
                    id TEXT NOT NULL PRIMARY KEY, item_id TEXT NOT NULL, bill_id INTEGER NOT NULL,
                    bill_created_at INTEGER NOT NULL, kind TEXT NOT NULL, amount_minor INTEGER NOT NULL,
                    FOREIGN KEY(item_id) REFERENCES lifecycle_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)""".trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_lifecycle_links_item_id_bill_id ON lifecycle_links(item_id, bill_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lifecycle_links_bill_id ON lifecycle_links(bill_id)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS lifecycle_photos (item_id TEXT NOT NULL PRIMARY KEY,
                    image BLOB NOT NULL, FOREIGN KEY(item_id) REFERENCES lifecycle_items(id) ON UPDATE NO ACTION ON DELETE CASCADE)""".trimIndent())
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS refund_links (
                        refund_id INTEGER NOT NULL, original_id INTEGER, created_credit INTEGER NOT NULL, request_key TEXT,
                        PRIMARY KEY(refund_id),
                        FOREIGN KEY(refund_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(original_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE SET NULL)
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_refund_links_original_id ON refund_links(original_id)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_refund_links_request_key ON refund_links(request_key)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS consumption_time_profile (
                        id INTEGER NOT NULL, monthly_income_minor INTEGER NOT NULL, work_days INTEGER NOT NULL,
                        daily_minutes INTEGER NOT NULL, PRIMARY KEY(id))
                """.trimIndent())
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS subscription_usage_notes (
                        subscription_id INTEGER NOT NULL, observed_count INTEGER, observed_days INTEGER, explicit_low INTEGER NOT NULL,
                        PRIMARY KEY(subscription_id),
                        FOREIGN KEY(subscription_id) REFERENCES subscriptions(id) ON UPDATE NO ACTION ON DELETE CASCADE)
                """.trimIndent())
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS price_products (
                        id TEXT NOT NULL, name TEXT NOT NULL, specification TEXT NOT NULL, dimension TEXT NOT NULL, PRIMARY KEY(id))
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS price_observations (
                        bill_id INTEGER NOT NULL, product_id TEXT NOT NULL, amount_minor INTEGER NOT NULL, quantity_milli INTEGER NOT NULL,
                        PRIMARY KEY(bill_id),
                        FOREIGN KEY(bill_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(product_id) REFERENCES price_products(id) ON UPDATE NO ACTION ON DELETE CASCADE)
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_price_observations_product_id ON price_observations(product_id)")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS consumption_reviews (
                        bill_id INTEGER NOT NULL, mood TEXT NOT NULL, reason TEXT NOT NULL, updated_epoch_ms INTEGER NOT NULL,
                        PRIMARY KEY(bill_id),
                        FOREIGN KEY(bill_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE)
                """.trimIndent())
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS ledger_books (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        icon_key TEXT NOT NULL,
                        color_token TEXT NOT NULL,
                        use_all_categories INTEGER NOT NULL,
                        default_asset_id INTEGER,
                        is_default INTEGER NOT NULL,
                        sort_order INTEGER NOT NULL,
                        is_archived INTEGER NOT NULL,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ledger_books_is_archived_sort_order ON ledger_books(is_archived, sort_order)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ledger_books_is_default ON ledger_books(is_default)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS ledger_book_categories (
                        ledger_id INTEGER NOT NULL,
                        category_id INTEGER NOT NULL,
                        PRIMARY KEY(ledger_id, category_id),
                        FOREIGN KEY(ledger_id) REFERENCES ledger_books(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ledger_book_categories_ledger_id ON ledger_book_categories(ledger_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ledger_book_categories_category_id ON ledger_book_categories(category_id)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS transaction_ledgers (
                        transaction_id INTEGER NOT NULL,
                        ledger_id INTEGER NOT NULL,
                        PRIMARY KEY(transaction_id),
                        FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(ledger_id) REFERENCES ledger_books(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transaction_ledgers_ledger_id ON transaction_ledgers(ledger_id)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS asset_accounts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        icon_key TEXT NOT NULL,
                        color_token TEXT NOT NULL,
                        initial_balance_minor INTEGER NOT NULL,
                        credit_limit_minor INTEGER,
                        billing_day INTEGER,
                        repayment_day INTEGER,
                        last_four TEXT NOT NULL,
                        include_in_net_worth INTEGER NOT NULL,
                        is_default INTEGER NOT NULL,
                        sort_order INTEGER NOT NULL,
                        is_archived INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_accounts_is_archived_sort_order ON asset_accounts(is_archived, sort_order)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_accounts_kind ON asset_accounts(kind)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS transaction_assets (
                        transaction_id INTEGER NOT NULL,
                        asset_id INTEGER NOT NULL,
                        PRIMARY KEY(transaction_id),
                        FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(asset_id) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_transaction_assets_asset_id ON transaction_assets(asset_id)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS asset_transfers (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        from_asset_id INTEGER NOT NULL,
                        to_asset_id INTEGER NOT NULL,
                        amount_minor INTEGER NOT NULL,
                        fee_minor INTEGER NOT NULL,
                        occurred_at_epoch_ms INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        created_at_epoch_ms INTEGER NOT NULL,
                        FOREIGN KEY(from_asset_id) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(to_asset_id) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_transfers_from_asset_id ON asset_transfers(from_asset_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_transfers_to_asset_id ON asset_transfers(to_asset_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_transfers_occurred_at_epoch_ms ON asset_transfers(occurred_at_epoch_ms)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS scheduled_transactions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        type TEXT NOT NULL,
                        amount_minor INTEGER NOT NULL,
                        primary_category_id INTEGER NOT NULL,
                        sub_category_id INTEGER,
                        ledger_id INTEGER,
                        asset_id INTEGER,
                        note TEXT NOT NULL,
                        frequency TEXT NOT NULL,
                        interval_value INTEGER NOT NULL,
                        day_of_month INTEGER,
                        day_of_week INTEGER,
                        month_of_year INTEGER,
                        execution_minute INTEGER NOT NULL,
                        next_run_day INTEGER NOT NULL,
                        auto_post INTEGER NOT NULL,
                        is_enabled INTEGER NOT NULL,
                        last_run_day INTEGER,
                        last_transaction_id INTEGER,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        FOREIGN KEY(primary_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(sub_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(ledger_id) REFERENCES ledger_books(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(asset_id) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_transactions_is_enabled_next_run_day ON scheduled_transactions(is_enabled, next_run_day)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_transactions_primary_category_id ON scheduled_transactions(primary_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_transactions_sub_category_id ON scheduled_transactions(sub_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_transactions_ledger_id ON scheduled_transactions(ledger_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_transactions_asset_id ON scheduled_transactions(asset_id)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS scheduled_runs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        rule_id INTEGER NOT NULL,
                        scheduled_day INTEGER NOT NULL,
                        transaction_id INTEGER,
                        executed_at_epoch_ms INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        FOREIGN KEY(rule_id) REFERENCES scheduled_transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_scheduled_runs_rule_id_scheduled_day ON scheduled_runs(rule_id, scheduled_day)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_runs_transaction_id ON scheduled_runs(transaction_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_scheduled_runs_status ON scheduled_runs(status)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_contacts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        nickname TEXT NOT NULL,
                        contact_kind TEXT NOT NULL,
                        avatar_token TEXT NOT NULL,
                        avatar_image_id TEXT NOT NULL,
                        note TEXT NOT NULL,
                        is_archived INTEGER NOT NULL,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_contacts_is_archived_updated_at_epoch_ms ON money_flow_contacts(is_archived, updated_at_epoch_ms)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_contacts_contact_kind ON money_flow_contacts(contact_kind)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_projects (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        contact_id INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        note TEXT NOT NULL,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        FOREIGN KEY(contact_id) REFERENCES money_flow_contacts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_projects_contact_id_updated_at_epoch_ms ON money_flow_projects(contact_id, updated_at_epoch_ms)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        contact_id INTEGER NOT NULL,
                        project_id INTEGER,
                        kind TEXT NOT NULL,
                        record_sub_type TEXT NOT NULL,
                        title TEXT NOT NULL,
                        principal_minor INTEGER NOT NULL,
                        initial_principal_minor INTEGER NOT NULL,
                        occurred_at_epoch_ms INTEGER NOT NULL,
                        due_day INTEGER,
                        reminder_enabled INTEGER NOT NULL,
                        reminder_days TEXT NOT NULL,
                        reminder_minute INTEGER NOT NULL,
                        notification_key TEXT NOT NULL,
                        auto_record_income INTEGER NOT NULL,
                        income_primary_category_id INTEGER,
                        income_sub_category_id INTEGER,
                        default_asset_id INTEGER,
                        default_ledger_id INTEGER,
                        is_cancelled INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        voucher_image_id TEXT NOT NULL,
                        request_key TEXT,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        FOREIGN KEY(contact_id) REFERENCES money_flow_contacts(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(project_id) REFERENCES money_flow_projects(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(income_primary_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(income_sub_category_id) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(default_asset_id) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(default_ledger_id) REFERENCES ledger_books(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_contact_id_kind_occurred_at_epoch_ms ON money_flow_items(contact_id, kind, occurred_at_epoch_ms)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_project_id ON money_flow_items(project_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_due_day ON money_flow_items(due_day)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_income_primary_category_id ON money_flow_items(income_primary_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_income_sub_category_id ON money_flow_items(income_sub_category_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_default_asset_id ON money_flow_items(default_asset_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_items_default_ledger_id ON money_flow_items(default_ledger_id)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_money_flow_items_notification_key ON money_flow_items(notification_key)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_money_flow_items_request_key ON money_flow_items(request_key)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_settlements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        contact_id INTEGER NOT NULL,
                        direction TEXT NOT NULL,
                        event_type TEXT NOT NULL,
                        amount_minor INTEGER NOT NULL,
                        occurred_at_epoch_ms INTEGER NOT NULL,
                        record_as_income INTEGER NOT NULL,
                        linked_transaction_id INTEGER,
                        income_primary_category_id INTEGER,
                        income_sub_category_id INTEGER,
                        asset_id INTEGER,
                        ledger_id INTEGER,
                        note TEXT NOT NULL,
                        voucher_image_id TEXT NOT NULL,
                        request_key TEXT,
                        created_at_epoch_ms INTEGER NOT NULL,
                        updated_at_epoch_ms INTEGER NOT NULL,
                        FOREIGN KEY(contact_id) REFERENCES money_flow_contacts(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(linked_transaction_id) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_settlements_contact_id_direction_occurred_at_epoch_ms ON money_flow_settlements(contact_id, direction, occurred_at_epoch_ms)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_money_flow_settlements_linked_transaction_id ON money_flow_settlements(linked_transaction_id)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_money_flow_settlements_request_key ON money_flow_settlements(request_key)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_allocations (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        settlement_id INTEGER NOT NULL,
                        item_id INTEGER NOT NULL,
                        amount_minor INTEGER NOT NULL,
                        FOREIGN KEY(settlement_id) REFERENCES money_flow_settlements(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(item_id) REFERENCES money_flow_items(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_money_flow_allocations_settlement_id_item_id ON money_flow_allocations(settlement_id, item_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_allocations_item_id ON money_flow_allocations(item_id)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS money_flow_title_history (
                        title TEXT NOT NULL,
                        use_count INTEGER NOT NULL,
                        last_used_at_epoch_ms INTEGER NOT NULL,
                        PRIMARY KEY(title)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_money_flow_title_history_last_used_at_epoch_ms ON money_flow_title_history(last_used_at_epoch_ms)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lifecycle_items ADD COLUMN import_cost_minor INTEGER")
                db.execSQL("ALTER TABLE lifecycle_items ADD COLUMN import_sale_minor INTEGER")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN trade_key TEXT")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN session_key TEXT")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN account_key TEXT")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN via_package TEXT")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN original_minor INTEGER")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN possible_id INTEGER")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN possible_count INTEGER")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN linked_id INTEGER")
                db.execSQL("CREATE UNIQUE INDEX index_pending_auto_records_trade_key ON pending_auto_records(trade_key)")
                db.execSQL("CREATE INDEX index_pending_auto_records_session_key ON pending_auto_records(session_key)")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE ai_messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, requestId TEXT NOT NULL,
                    role TEXT NOT NULL, text TEXT NOT NULL, day TEXT NOT NULL, timestamp INTEGER NOT NULL,
                    source TEXT NOT NULL, unrecognized INTEGER NOT NULL, ids TEXT NOT NULL,
                    event TEXT NOT NULL, snapshots TEXT NOT NULL, subscriptionId INTEGER)""")
                db.execSQL("CREATE INDEX index_ai_messages_day ON ai_messages(day)")
                db.execSQL("CREATE UNIQUE INDEX index_ai_messages_requestId_role ON ai_messages(requestId, role)")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN custom_icon_type TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN custom_icon_value TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN icon_locked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE pending_auto_records ADD COLUMN payment_channel TEXT")
                db.execSQL("""CREATE TABLE merchant_icon_rules (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, keyword TEXT NOT NULL,
                    icon_type TEXT NOT NULL, icon_value TEXT NOT NULL, updated_at INTEGER NOT NULL)""")
                db.execSQL("CREATE UNIQUE INDEX index_merchant_icon_rules_keyword ON merchant_icon_rules(keyword)")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE asset_preferences (id INTEGER NOT NULL PRIMARY KEY, hidden INTEGER NOT NULL, includeClaims INTEGER NOT NULL, includeInstallments INTEGER NOT NULL)")
                listOf(
                    "accountGroup TEXT NOT NULL DEFAULT 'FUND'", "brandIconKey TEXT", "autoMatchKeywords TEXT",
                    "installmentRemainingMinor INTEGER NOT NULL DEFAULT 0", "autoRepayEnabled INTEGER NOT NULL DEFAULT 0",
                    "autoRepaySourceAccountId INTEGER", "autoRepayMode TEXT NOT NULL DEFAULT 'REMINDER_ONLY'",
                    "autoRepayFixedAmountMinor INTEGER", "remindDaysBefore INTEGER NOT NULL DEFAULT 3",
                    "lastSettledCycleKey TEXT", "lastExecutedCycleKey TEXT", "lastReminderKey TEXT"
                ).forEach { db.execSQL("ALTER TABLE asset_accounts ADD COLUMN $it") }
                db.execSQL("UPDATE asset_accounts SET accountGroup='CREDIT' WHERE kind='CREDIT_CARD'")
                db.execSQL("ALTER TABLE asset_transfers ADD COLUMN transferKind TEXT NOT NULL DEFAULT 'TRANSFER'")
                db.execSQL("ALTER TABLE asset_transfers ADD COLUMN cycleKey TEXT")
                db.execSQL("ALTER TABLE asset_transfers ADD COLUMN originKey TEXT")
                db.execSQL("UPDATE asset_transfers SET transferKind='CREDIT_REPAYMENT' WHERE to_asset_id IN (SELECT id FROM asset_accounts WHERE accountGroup='CREDIT')")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE asset_accounts ADD COLUMN pocket TEXT")
                db.execSQL("ALTER TABLE asset_transfers ADD COLUMN isRecurringTransfer INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) = migrateClaims(db)
        }

        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE saving_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, jarId INTEGER NOT NULL, amount INTEGER NOT NULL, atMs INTEGER NOT NULL, note TEXT NOT NULL, day TEXT NOT NULL, automatic INTEGER, FOREIGN KEY(jarId) REFERENCES asset_accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                db.execSQL("CREATE UNIQUE INDEX index_saving_entries_jarId_day_amount_automatic ON saving_entries(jarId,day,amount,automatic)")
                db.execSQL("CREATE INDEX index_saving_entries_atMs ON saving_entries(atMs)")
            }
        }

        // Releases 108 and 109 forced every independent jar into net worth.
        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val codec = com.foldledger.app.core.database.entity.PocketCodec()
                val independent = mutableListOf<Long>()
                db.query("SELECT id, pocket FROM asset_accounts WHERE pocket IS NOT NULL").use { rows ->
                    while (rows.moveToNext()) {
                        if (codec.decode(rows.getString(1))?.standalone == true) independent.add(rows.getLong(0))
                    }
                }
                independent.forEach { id ->
                    db.execSQL("UPDATE asset_accounts SET include_in_net_worth=0 WHERE id=?", arrayOf(id))
                }
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23
        )

        fun create(context: Context): FoldLedgerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FoldLedgerDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*ALL_MIGRATIONS)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(ForeignKeyEnableCallback)
                .build()
        }
    }

    internal object ForeignKeyEnableCallback : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) = seedClaims(db)
        override fun onOpen(db: SupportSQLiteDatabase) {
            super.onOpen(db)
            installClaimGuards(db)
            db.execSQL("PRAGMA foreign_keys=ON;")
        }
    }
}
