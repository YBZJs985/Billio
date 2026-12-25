package com.foldledger.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.room.withTransaction
import com.foldledger.app.core.data.assets.AssetPortfolioSnapshot
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.MainActivity
import com.foldledger.app.R
import com.foldledger.app.core.data.statsBucketQuery
import com.foldledger.app.core.model.MoneyFormatter
import com.foldledger.app.core.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import com.foldledger.app.core.data.BudgetPeriod
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ShortWidget : BillioWidget()
class SquareWidget : BillioWidget()
class WideWidget : BillioWidget()
class PanelWidget : BillioWidget()

private val providers = mapOf(
    ShortWidget::class.java to Shape.SHORT, SquareWidget::class.java to Shape.SQUARE,
    WideWidget::class.java to Shape.WIDE, PanelWidget::class.java to Shape.PANEL
)
internal fun Context.styles() = getSharedPreferences("desktop_widgets", Context.MODE_PRIVATE)
internal fun Context.widgetShape(id: Int): Shape? {
    val component = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider ?: return null
    return providers.entries.firstOrNull { ComponentName(this, it.key) == component }?.value
}

abstract class BillioWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context)

    override fun onDeleted(context: Context, ids: IntArray) {
        val edit = context.styles().edit()
        ids.forEach { edit.remove(it.toString()) }
        edit.apply()
    }

    override fun onRestored(context: Context, old: IntArray, new: IntArray) {
        // Restored desktops always require a new opt-in for amounts.
        val prefs = context.styles()
        val saved = old.map { Style.decode(prefs.getString(it.toString(), null)).copy(hidden = true) }
        val edit = prefs.edit()
        old.forEach { edit.remove(it.toString()) }
        new.forEachIndexed { i, id -> edit.putString(id.toString(), saved.getOrNull(i)?.encode()) }
        edit.apply()
    }
}

class WidgetClock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = refresh(context)
}

private fun BroadcastReceiver.refresh(context: Context) {
    val pending = goAsync()
    WidgetUpdates.launch(context) { pending?.finish() }
}

internal data class FrequentBill(
    val transaction: com.foldledger.app.core.database.entity.TransactionEntity,
    val category: String, val book: Long, val asset: Long?
)

internal suspend fun frequentBill(db: com.foldledger.app.core.database.FoldLedgerDatabase): FrequentBill? =
    db.withTransaction {
        val books = db.ledgerBookDao()
        val default = books.getDefaultBook()?.id ?: return@withTransaction null
        val now = System.currentTimeMillis()
        val id = db.transactionDao().frequentManualBill(now - 60L * 86_400_000L, now, default)
            ?: return@withTransaction null
        val bill = db.transactionDao().getById(id) ?: return@withTransaction null
        val category = db.categoryDao().getById(bill.subCategoryId ?: bill.primaryCategoryId) ?: return@withTransaction null
        FrequentBill(bill, category.name, books.getLedgerIdForTransaction(id) ?: default,
            db.assetAccountDao().getAssetIdForTransaction(id))
    }

internal suspend fun readTotals(container: com.foldledger.app.core.di.AppContainer, period: Period,
    today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Totals? {
    val startDay = if (period == Period.MONTH) {
        runCatching { container.preferencesRepository.budget.first().firstDay }.getOrDefault(1)
    } else 1
    val bounds = period.bounds(today, zone, startDay)
    val range = bounds.first to minOf(bounds.second, System.currentTimeMillis() + 1L)
    return runCatching {
        container.database.withTransaction {
            val snapshot = container.refunds.read()
            val marked = snapshot.overrides(range.first, range.second, includeExpenses = false) + snapshot.personal(range.first, range.second)
            val rows = container.database.transactionDao().readStatsBuckets(
                statsBucketQuery(listOf(range), countedOnly = true, refundOverrides = marked)
            ).map { it.toTotal() }
            fun sum(type: TransactionType) = rows.filter { it.type == type }.fold(0L) { n, row ->
                Math.addExact(n, row.totalMinor)
            }
            Totals(sum(TransactionType.EXPENSE), sum(TransactionType.INCOME), rows.sumOf { it.txCount.toLong() },
                rows.filter { it.type == TransactionType.EXPENSE }.sumOf { it.txCount.toLong() },
                java.time.temporal.ChronoUnit.DAYS.between(
                    java.time.Instant.ofEpochMilli(range.first).atZone(zone).toLocalDate(), today) + 1L)
        }
    }.getOrNull()
}

internal object WidgetUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var observer: Job? = null

    fun observe(app: FoldLedgerApplication) = launch(app) {}

    fun launch(context: Context, done: () -> Unit) {
        val app = context.applicationContext as FoldLedgerApplication
        scope.launch {
            try { update(app) } catch (e: Exception) {
                if (e is CancellationException) throw e
                android.util.Log.w("BillioWidget", "Widget update unavailable: " + e.javaClass.simpleName)
            } finally { done() }
        }
    }

    suspend fun update(app: FoldLedgerApplication) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val manager = AppWidgetManager.getInstance(app)
            val ids = providers.flatMap { (provider, shape) ->
                manager.getAppWidgetIds(ComponentName(app, provider)).map { it to shape }
            }
            if (ids.isEmpty()) {
                observer?.cancel()
                observer = null
                return@withLock
            }
            val container = app.appContainer
            if (observer?.isActive != true) {
                observer = scope.launch {
                    launch {
                        container.preferencesRepository.budget.drop(1).collect { WidgetUpdates.launch(app) {} }
                    }
                    container.database.invalidationTracker.createFlow("transactions", "refund_links", "claims", "claim_prefs", "categories", "ledger_books",
                        "ledger_book_categories", "transaction_ledgers", "transaction_assets", "asset_accounts", "pending_auto_records", "asset_transfers", "saving_entries", "asset_preferences",
                        "money_flow_items", "money_flow_settlements", "money_flow_allocations", emitInitialState = false)
                        .collect { launch(app) {} }
                }
            }
            val pending = runCatching { container.database.pendingAutoRecordDao().pendingCount() }.getOrDefault(0)
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val cache = mutableMapOf<Period, Totals?>()
            var suggested: FrequentBill? = null
            var checked = false
            var portfolio: AssetPortfolioSnapshot? = null
            var checkedAssets = false
            var checkedBudget = false
            var budget: BudgetPeriod? = null
            for ((id, fallback) in ids) {
                val style = Style.decode(app.styles().getString(id.toString(), null), fallback)
                val opts = manager.getAppWidgetOptions(id)
                val sizes = sizes(opts, fallback)
                val metrics = listOf(style.first, style.second).take(sizes.values.maxOf(style::slots))
                if (!checked && (Metric.REPEAT in metrics || style.showActions && Quick.COMMON in listOf(style.left, style.right))) {
                    suggested = runCatching { frequentBill(container.database) }.getOrNull()
                    checked = true
                }
                metrics.forEachIndexed { index, metric ->
                    val period = if (index == 0) style.period else style.period2
                    if (metric.periodBased && (!style.hidden || metric.publicCount) && period !in cache) {
                        cache[period] = readTotals(container, period, today, zone)
                    }
                }
                if (!checkedBudget && !style.hidden && metrics.any { it.needsBudget }) {
                    budget = runCatching {
                        container.preferencesRepository.budget.first().observe(container.database, today, zone).first()
                    }.getOrNull()
                    checkedBudget = true
                }
                if (!checkedAssets && metrics.any { it.needsAssets }) {
                    checkedAssets = true
                    portfolio = runCatching { container.assetAccounts.snapshot() }.getOrNull()
                }
                fun views(shape: Shape) = render(app, id, shape, style, cache[style.period], suggested, pending,
                    secondTotals = cache[style.period2], portfolio = portfolio, budget = budget)
                val remote = if (Build.VERSION.SDK_INT >= 31 && sizes.size > 1) {
                    RemoteViews(sizes.mapValues { views(it.value) })
                } else views(sizes.values.first())
                try { manager.updateAppWidget(id, remote) } catch (_: IllegalArgumentException) {
                    manager.updateAppWidget(id, views(fallback))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun sizes(options: Bundle, fallback: Shape): Map<SizeF, Shape> {
        if (Build.VERSION.SDK_INT >= 31) {
            val exact = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                .orEmpty().filter { it.width > 0 && it.height > 0 }.distinct().take(16)
            if (exact.isNotEmpty()) {
                return exact.map { shapeFor(it.width.toInt(), it.height.toInt()) }.distinct().associateBy {
                    val (width, height) = it.breakpoint()
                    SizeF(width.toFloat(), height.toFloat())
                }
            }
        }
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: fallback.width
        val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 } ?: fallback.height
        return mapOf(SizeF(w.toFloat(), h.toFloat()) to shapeFor(w, h))
    }
}

internal fun render(context: Context, id: Int, shape: Shape, style: Style, totals: Totals?, suggested: FrequentBill? = null, pending: Int = 0, preview: Boolean = false,
    secondTotals: Totals? = totals, portfolio: AssetPortfolioSnapshot? = null, budget: BudgetPeriod? = null): RemoteViews {
    val slots = style.slots(shape)
    val info = !style.showActions
    val layout = if (info) when (shape) {
        Shape.SHORT, Shape.WIDE, Shape.PANEL -> R.layout.widget_info_row
        else -> R.layout.widget_info_column
    } else when (shape) {
        Shape.SHORT -> R.layout.widget_short
        Shape.WIDE -> R.layout.widget_wide
        Shape.SQUARE -> R.layout.widget_square
        Shape.PANEL -> R.layout.widget_panel
        Shape.TALL -> R.layout.widget_tall
        Shape.COLUMN -> R.layout.widget_column
        Shape.RAIL -> R.layout.widget_rail
    }
    val dark = style.palette == Palette.NIGHT || (style.palette == Palette.SYSTEM &&
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
    val gold = style.palette == Palette.GOLD
    val fg = if (dark) android.graphics.Color.WHITE else 0xff15171c.toInt()
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    return RemoteViews(context.packageName, layout).apply {
        setInt(R.id.widget_root, "setBackgroundResource", when {
            dark -> R.drawable.widget_night
            gold -> R.drawable.widget_gold
            else -> R.drawable.widget_paper
        })
        val mini = shape == Shape.SHORT || shape == Shape.TALL || shape == Shape.RAIL
        if (info || shape == Shape.PANEL || shape == Shape.SQUARE || shape == Shape.COLUMN) {
            setInt(R.id.widget_settings, "setColorFilter", if (dark) 0xffb9b9bb.toInt() else 0xff797972.toInt())
        }
        if (info) {
            val visibility = if (slots == 2) android.view.View.VISIBLE else android.view.View.GONE
            setViewVisibility(R.id.widget_stat2, visibility)
            setViewVisibility(R.id.widget_divider, visibility)
        } else if (shape == Shape.PANEL) {
            setTextColor(R.id.widget_brand, fg)
        }
        if (slots == 2) {
            setInt(R.id.widget_divider, "setBackgroundColor", if (dark) 0x26ffffff else 0x19000000)
        }
        val badge = pendingLabel(pending, style.showPending, shape)
        setViewVisibility(R.id.widget_pending, if (badge != null) android.view.View.VISIBLE else android.view.View.GONE)
        if (badge != null) {
            setTextViewText(R.id.widget_badge, badge)
            if (!info && shape in setOf(Shape.SHORT, Shape.WIDE, Shape.RAIL)) setTextColor(R.id.widget_pending_title, fg)
            setInt(R.id.widget_badge, "setBackgroundResource", when {
                dark -> R.drawable.widget_badge_dark
                gold -> R.drawable.widget_badge_gold
                else -> R.drawable.widget_badge
            })
            setTextColor(R.id.widget_badge, if (dark) 0xffffd56b.toInt() else 0xff814504.toInt())
            setContentDescription(R.id.widget_pending, "$pending 笔待确认账单")
            val queue = Intent(context, MainActivity::class.java)
                .setAction(com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService.OPEN_QUEUE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!preview) setOnClickPendingIntent(R.id.widget_pending, PendingIntent.getActivity(context, id, queue, flags))
        }
        val settings = Intent(context, WidgetSettingsActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!preview) setOnClickPendingIntent(R.id.widget_settings, PendingIntent.getActivity(context, id, settings, flags))
        fun button(view: Int, quick: Quick) {
            val action = quick.action
            val label = quick.label
            val first = view == R.id.widget_expense
            val expense = quick == Quick.OUT || (quick != Quick.IN && first && style.secondary != Quick.OUT) ||
                (quick != Quick.IN && !first && style.primary == Quick.IN)
            val title = if (first) R.id.widget_expense_title else R.id.widget_income_title
            val arrow = if (first) R.id.widget_expense_arrow else R.id.widget_income_arrow
            setTextViewText(title, label)
            val size = when (shape) {
                Shape.TALL, Shape.RAIL, Shape.SHORT -> 10f
                Shape.SQUARE, Shape.COLUMN, Shape.WIDE -> 12f
                else -> 14f
            }
            setTextViewTextSize(title, TypedValue.COMPLEX_UNIT_DIP, size)
            setContentDescription(view, if (quick == Quick.OUT || quick == Quick.IN) "记" + label else label)
            setImageViewResource(arrow, quick.icon)
            setInt(if (mini) arrow else view, "setBackgroundResource", when {
                gold && expense -> R.drawable.widget_ink
                expense -> R.drawable.widget_expense
                dark -> R.drawable.widget_mint
                else -> R.drawable.widget_income
            })
            val ink = when {
                expense && gold -> android.graphics.Color.WHITE
                expense -> 0xff211e11.toInt()
                dark -> 0xffb6efda.toInt()
                else -> 0xff116047.toInt()
            }
            setInt(arrow, "setColorFilter", ink)
            setTextColor(title, if (mini) fg else ink)
            val intent = Intent(context, MainActivity::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (quick == Quick.COMMON) intent.putExtra("bill", suggested?.transaction?.id ?: -1L)
            if (!preview) setOnClickPendingIntent(view, PendingIntent.getActivity(context, id, intent, flags))
        }
        if (!info) {
            button(R.id.widget_expense, style.primary)
            button(R.id.widget_income, style.secondary)
        }
        fun stat(label: Int, value: Int, container: Int, metric: Metric) {
            val repeat = metric == Metric.REPEAT
            val first = container == R.id.widget_stat1
            val period = if (first) style.period else style.period2
            val data = if (first) totals else secondTotals
            val accountId = if (first) style.account else style.account2
            val account = portfolio?.accounts?.firstOrNull { it.account.id == accountId }
            val masked = style.hidden || (metric.needsAssets && portfolio?.prefs?.hidden == true)
            val budgetValue = if (metric.needsBudget) budgetStat(metric, budget, masked) else null
            val title = when {
                budgetValue != null -> budgetValue.first
                repeat -> "常记" + (suggested?.let { " · " + it.category } ?: "")
                metric == Metric.ACCOUNT -> if (masked) "账户余额" else account?.account?.name ?: "指定账户"
                metric.periodBased -> period.label + metric.label
                else -> metric.label
            }
            val text = when {
                budgetValue != null -> budgetValue.second
                repeat && suggested == null -> "暂无推荐"
                masked && !metric.publicCount -> "••••"
                repeat -> MoneyFormatter.formatDisplay(requireNotNull(suggested).transaction.amountMinor)
                metric == Metric.PENDING -> pending.toString() + " 笔"
                metric.needsAssets -> {
                    val amount = when (metric) {
                        Metric.ACCOUNT -> account?.currentBalanceMinor
                        Metric.WORTH -> portfolio?.netWorthMinor
                        Metric.ASSETS -> portfolio?.totalAssetsMinor
                        Metric.DEBT -> portfolio?.totalLiabilitiesMinor
                        Metric.CREDIT -> portfolio?.creditDebt
                        Metric.FUNDS -> portfolio?.freeFundsMinor
                        Metric.POCKET -> portfolio?.reservedMinor
                        else -> null
                    }
                    amount?.let { MoneyFormatter.formatDisplay(it) } ?: "—"
                }
                else -> data?.display(metric, false) ?: "—"
            }
            val compact = shape == Shape.WIDE || shape == Shape.RAIL || shape == Shape.SHORT || shape == Shape.TALL
            setTextViewTextSize(label, TypedValue.COMPLEX_UNIT_DIP, if (compact) 10f else 12f)
            setTextViewText(label, title)
            setTextViewText(value, text)
            setTextColor(label, if (dark) 0xffc6c9ce.toInt() else 0xff4c4d51.toInt())
            setTextColor(value, fg)
            setContentDescription(container, title + if (text == "••••") "已隐藏" else text)
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (repeat && suggested != null) {
                intent.action = REPEAT
                intent.putExtra("bill", suggested.transaction.id)
            } else intent.action = when {
                metric == Metric.PENDING -> Quick.QUEUE.action
                metric.needsBudget -> Quick.BUDGET.action
                metric.needsAssets -> Quick.ASSETS.action
                metric == Metric.SPEND && period == Period.DAY -> TODAY
                repeat -> Quick.OUT.action
                else -> Quick.STATS.action
            }
            if (!preview) setOnClickPendingIntent(container, PendingIntent.getActivity(context, id, intent, flags))
        }
        if (slots > 0) stat(R.id.widget_label1, R.id.widget_value1, R.id.widget_stat1, style.first)
        if (slots > 1) stat(R.id.widget_label2, R.id.widget_value2, R.id.widget_stat2, style.second)
    }
}
