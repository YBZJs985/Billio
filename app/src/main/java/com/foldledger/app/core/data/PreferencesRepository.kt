package com.foldledger.app.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.foldledger.app.core.adaptive.NavRailSide
import com.foldledger.app.core.data.autoaccounting.AutoAccountingMode
import com.foldledger.app.core.data.autoaccounting.PaymentSource
import com.foldledger.app.core.data.autoaccounting.PaymentPopupStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import com.foldledger.app.core.data.cost.FeatureCard
import com.foldledger.app.core.data.cost.RunwaySettings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fold_ledger_settings"
)

interface UserPreferencesStore {
    val isAutoAccountingEnabled: Flow<Boolean>
    val navRailSide: Flow<NavRailSide>
    val livingCostIncludeOneOff: Flow<Boolean> get() = flowOf(false)
    val budget: Flow<MonthlyBudget> get() = flowOf(MonthlyBudget())
    suspend fun saveBudget(budget: MonthlyBudget) = Unit
    suspend fun saveMonthStartDay(firstDay: Int) = Unit
    val runwaySettings: Flow<RunwaySettings> get() = flowOf(RunwaySettings())
    val activeLedgerId: Flow<Long> get() = flowOf(0L)
    val claimEntryEnabled: Flow<Boolean> get() = flowOf(false)
    val starterAssetsSeeded: Flow<Boolean> get() = flowOf(false)
    val netWorthHero: Flow<Boolean> get() = flowOf(false)
    val incomeVisible: Flow<Boolean?> get() = flowOf(null)
    val heroBarsExpanded: Flow<Boolean> get() = flowOf(true)
    val themeMode: Flow<AppThemeMode> get() = flowOf(AppThemeMode.FOLLOW_SYSTEM)
    suspend fun replaceRunwaySettings(settings: RunwaySettings) = Unit
    suspend fun setAutoAccountingEnabled(enabled: Boolean)
    suspend fun setNavRailSide(side: NavRailSide)
    suspend fun setLivingCostIncludeOneOff(include: Boolean) = Unit
    suspend fun setActiveLedgerId(ledgerId: Long) = Unit
    suspend fun markStarterAssetsSeeded() = Unit
    suspend fun toggleNetWorthHero() = Unit
    suspend fun setIncomeVisible(visible: Boolean) = Unit
    suspend fun setHeroBarsExpanded(expanded: Boolean) = Unit
    suspend fun setThemeMode(mode: AppThemeMode) = Unit
}

/**
 * 轻量本地偏好设置仓储（侧边导航栏位置、自动记账开关、生活成本大额策略等非敏感本地配置）。
 */
class PreferencesRepository(private val context: Context) : UserPreferencesStore {

    private object Keys {
        val ORDER = stringPreferencesKey("reimagine_widget_order")
        val HIDDEN = stringPreferencesKey("reimagine_widget_hidden")
        val PIN = stringPreferencesKey("reimagine_home_pinned_widget")
        val ACCENT = stringPreferencesKey("reimagine_accent_preset")
        val HOME_FEATURE = stringPreferencesKey("home_feature_m62")
        val BUDGET = longPreferencesKey("monthly_budget_minor")
        val BUDGET_DAY = longPreferencesKey("monthly_budget_start")
        val RUNWAY = stringPreferencesKey("runway_settings_m62")
        val AUTO_ACCOUNTING_ENABLED = booleanPreferencesKey("auto_accounting_enabled")
        val AUTO_ACCOUNTING_MODE = stringPreferencesKey("auto_accounting_mode")
        val AUTO_ACCOUNTING_POPUP_STYLE = stringPreferencesKey("auto_accounting_popup_style")
        val AUTO_ACCOUNTING_OCR_FALLBACK = booleanPreferencesKey("auto_accounting_ocr_fallback")
        val AUTO_ACCOUNTING_KEEP_ALIVE_NOTIFICATION = booleanPreferencesKey("auto_accounting_keep_alive_notification")
        val NAV_RAIL_SIDE = stringPreferencesKey("nav_rail_side")
        val LIVING_COST_INCLUDE_ONE_OFF = booleanPreferencesKey("living_cost_include_one_off")
        val ACTIVE_LEDGER_ID = longPreferencesKey("active_ledger_book_id")
        val CLAIM_ENTRY = booleanPreferencesKey("claim_entry_enabled")
        val STARTER_ASSETS_SEEDED = booleanPreferencesKey("starter_assets_seeded")
        val ALLOW_NET_WORTH_HERO = booleanPreferencesKey("home_allow_net_worth_hero")
        val NET_WORTH_HERO = booleanPreferencesKey("home_net_worth_hero")
        val INCOME_VISIBLE = booleanPreferencesKey("income_visible_global")
        val HERO_BARS_EXPANDED = booleanPreferencesKey("home_hero_bars_expanded")
        val THEME_MODE = stringPreferencesKey("app_theme_mode")
        val BILL_ROW_DENSITY = stringPreferencesKey("bill_row_density")
    }

    private val safeDataFlow: Flow<Preferences> = context.settingsDataStore.data.catch { cause ->
        if (cause is IOException) {
            emit(emptyPreferences())
        } else {
            throw cause
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private fun decodeRunway(raw: String?): RunwaySettings = raw?.let {
        runCatching { json.decodeFromString<RunwaySettings>(it) }.getOrNull()?.takeIf(RunwaySettings::isValid)
    } ?: RunwaySettings()

    private fun layout(p: Preferences) = FusionLayout.decode(
        p[Keys.ORDER], p[Keys.HIDDEN], p[Keys.PIN], p[Keys.ACCENT], p[Keys.THEME_MODE], p[Keys.BILL_ROW_DENSITY]
    ).copy(allowNetWorthHero = p[Keys.ALLOW_NET_WORTH_HERO] ?: true)
    override val budget = safeDataFlow.map {
        MonthlyBudget((it[Keys.BUDGET] ?: 0L).coerceAtLeast(0L),
            (it[Keys.BUDGET_DAY] ?: 1L).coerceIn(1L, 31L).toInt())
    }.distinctUntilChanged()

    override suspend fun saveBudget(budget: MonthlyBudget) {
        context.settingsDataStore.edit {
            it[Keys.BUDGET] = budget.amount
            it[Keys.BUDGET_DAY] = budget.firstDay.toLong()
        }
    }

    override suspend fun saveMonthStartDay(firstDay: Int) {
        val clamped = com.foldledger.app.core.model.BillingMonthCycle.clampFirstDay(firstDay)
        context.settingsDataStore.edit {
            it[Keys.BUDGET_DAY] = clamped.toLong()
        }
    }

    internal val fusionLayout = safeDataFlow.map(::layout).distinctUntilChanged()

    internal suspend fun customize(change: (FusionLayout) -> FusionLayout) {
        context.settingsDataStore.edit { p ->
            val next = change(layout(p))
            p[Keys.ORDER] = next.order.joinToString(",") { it.key }
            p[Keys.HIDDEN] = next.hidden.joinToString(",") { it.key }
            p[Keys.PIN] = next.pinned?.key ?: "NONE"
            p[Keys.ACCENT] = next.accent.name
            p[Keys.THEME_MODE] = next.themeMode.name
            p[Keys.ALLOW_NET_WORTH_HERO] = next.allowNetWorthHero
            if (!next.allowNetWorthHero) p[Keys.NET_WORTH_HERO] = false
            p[Keys.BILL_ROW_DENSITY] = next.billRowDensity?.name ?: "AUTO"
        }
    }

    internal val homeFeature = safeDataFlow.map { FeatureCard.fromKey(it[Keys.HOME_FEATURE]) }.distinctUntilChanged()
    override val runwaySettings = safeDataFlow.map { decodeRunway(it[Keys.RUNWAY]) }.distinctUntilChanged()

    internal suspend fun setHomeFeature(feature: FeatureCard) {
        context.settingsDataStore.edit { it[Keys.HOME_FEATURE] = feature.key }
    }

    internal suspend fun updateRunwaySettings(change: (RunwaySettings) -> RunwaySettings) {
        context.settingsDataStore.edit { prefs ->
            val settings = change(decodeRunway(prefs[Keys.RUNWAY]))
            require(settings.isValid())
            prefs[Keys.RUNWAY] = json.encodeToString(RunwaySettings.serializer(), settings)
        }
    }

    override suspend fun replaceRunwaySettings(settings: RunwaySettings) = updateRunwaySettings { settings }

    override val isAutoAccountingEnabled: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.AUTO_ACCOUNTING_ENABLED] ?: false
    }

    private fun paymentKey(source: PaymentSource) =
        booleanPreferencesKey("auto_accounting_${source.name.lowercase()}")

    internal val paymentSourceOptions: Flow<Set<PaymentSource>> = safeDataFlow.map { prefs ->
        PaymentSource.entries.filterTo(mutableSetOf()) { prefs[paymentKey(it)] == true }
    }

    internal val enabledPaymentSources: Flow<Set<PaymentSource>> = safeDataFlow.map { prefs ->
        if (prefs[Keys.AUTO_ACCOUNTING_ENABLED] != true) emptySet()
        else PaymentSource.entries.filterTo(mutableSetOf()) { prefs[paymentKey(it)] == true }
    }

    internal suspend fun setPaymentSource(source: PaymentSource, enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[paymentKey(source)] = enabled }
    }

    val autoAccountingMode: Flow<AutoAccountingMode> = safeDataFlow.map { prefs ->
        AutoAccountingMode.fromWire(prefs[Keys.AUTO_ACCOUNTING_MODE])
    }.distinctUntilChanged()

    suspend fun setAutoAccountingMode(mode: AutoAccountingMode) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_ACCOUNTING_MODE] = mode.name }
    }

    /** 截图 OCR 补救默认关闭；只有用户在设置页显式开启后才会截屏。 */
    val ocrFallbackEnabled: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.AUTO_ACCOUNTING_OCR_FALLBACK] ?: false
    }.distinctUntilChanged()

    suspend fun setOcrFallbackEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_ACCOUNTING_OCR_FALLBACK] = enabled }
    }

    /** 防掉权常驻保活通知：OPPO/一加/真我/荣耀等激进杀后台机型默认开启，用户可随时切换。 */
    val keepAliveNotificationEnabled: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.AUTO_ACCOUNTING_KEEP_ALIVE_NOTIFICATION]
            ?: com.foldledger.app.core.data.autoaccounting.KeepAliveDefaults.defaultKeepAliveNotification()
    }.distinctUntilChanged()

    suspend fun setKeepAliveNotificationEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_ACCOUNTING_KEEP_ALIVE_NOTIFICATION] = enabled }
    }

    val paymentPopupStyle: Flow<PaymentPopupStyle> = safeDataFlow.map { prefs ->
        PaymentPopupStyle.fromWire(prefs[Keys.AUTO_ACCOUNTING_POPUP_STYLE])
    }.distinctUntilChanged()

    suspend fun setPaymentPopupStyle(style: PaymentPopupStyle) {
        context.settingsDataStore.edit { prefs -> prefs[Keys.AUTO_ACCOUNTING_POPUP_STYLE] = style.name }
    }

    override val navRailSide: Flow<NavRailSide> = safeDataFlow.map { prefs ->
        val raw = prefs[Keys.NAV_RAIL_SIDE] ?: NavRailSide.RIGHT.name
        runCatching { NavRailSide.valueOf(raw) }.getOrDefault(NavRailSide.RIGHT)
    }

    override val livingCostIncludeOneOff: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.LIVING_COST_INCLUDE_ONE_OFF] ?: false
    }

    override val activeLedgerId: Flow<Long> = safeDataFlow.map { prefs ->
        prefs[Keys.ACTIVE_LEDGER_ID] ?: 0L
    }.distinctUntilChanged()

    override val starterAssetsSeeded: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.STARTER_ASSETS_SEEDED] ?: false
    }.distinctUntilChanged()

    override val netWorthHero = safeDataFlow.map { it[Keys.NET_WORTH_HERO] ?: false }.distinctUntilChanged()

    override val incomeVisible: Flow<Boolean?> = safeDataFlow.map { it[Keys.INCOME_VISIBLE] }.distinctUntilChanged()

    override suspend fun setIncomeVisible(visible: Boolean) {
        context.settingsDataStore.edit { it[Keys.INCOME_VISIBLE] = visible }
    }

    override suspend fun toggleNetWorthHero() {
        context.settingsDataStore.edit {
            if (it[Keys.ALLOW_NET_WORTH_HERO] != false) it[Keys.NET_WORTH_HERO] = it[Keys.NET_WORTH_HERO] != true
        }
    }

    override val claimEntryEnabled = safeDataFlow.map { it[Keys.CLAIM_ENTRY] == true }.distinctUntilChanged()

    suspend fun setClaimEntryEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.CLAIM_ENTRY] = enabled }
    }

    override val heroBarsExpanded: Flow<Boolean> = safeDataFlow.map { prefs ->
        prefs[Keys.HERO_BARS_EXPANDED] ?: true
    }.distinctUntilChanged()

    override val themeMode: Flow<AppThemeMode> = safeDataFlow.map { prefs ->
        AppThemeMode.fromWire(prefs[Keys.THEME_MODE])
    }.distinctUntilChanged()

    override suspend fun setAutoAccountingEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_ACCOUNTING_ENABLED] = enabled
        }
    }

    override suspend fun setNavRailSide(side: NavRailSide) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.NAV_RAIL_SIDE] = side.name
        }
    }

    override suspend fun setLivingCostIncludeOneOff(include: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LIVING_COST_INCLUDE_ONE_OFF] = include
        }
    }

    override suspend fun setActiveLedgerId(ledgerId: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_LEDGER_ID] = ledgerId
        }
    }

    override suspend fun markStarterAssetsSeeded() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.STARTER_ASSETS_SEEDED] = true
        }
    }

    override suspend fun setHeroBarsExpanded(expanded: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.HERO_BARS_EXPANDED] = expanded
        }
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }
}
