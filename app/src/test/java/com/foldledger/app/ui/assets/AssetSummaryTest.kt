package com.foldledger.app.ui.assets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.data.assets.*
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.ui.designpreview.redesign.*
import com.foldledger.app.core.data.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35], qualifiers="w425dp-h623dp-440dpi")
class AssetSummaryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun accountDayGridStartsAtOneAndSupportsMonthEndAndClear() {
        var picked: Int? = null
        rule.setContent { AccountDayGrid(31) { picked = it } }
        fun day(d: Int) = rule.onNodeWithContentDescription("每月${d}日")
        for (d in 1..31) day(d).assertIsDisplayed()
        val first = day(1).getUnclippedBoundsInRoot()
        assertEquals(first.top, day(7).getUnclippedBoundsInRoot().top)
        assertEquals(first.left, day(8).getUnclippedBoundsInRoot().left)
        assertTrue(day(8).getUnclippedBoundsInRoot().top > first.top)
        day(31).performClick()
        rule.runOnIdle { assertEquals(31, picked) }
        rule.onNodeWithText("未设置").performClick()
        rule.runOnIdle { assertNull(picked) }
    }

    @Test fun disablingHeroResetsSelectionAndIgnoresLateToggles() = runBlocking {
        val context = rule.activity.applicationContext
        val repo = PreferencesRepository(context)
        repo.customize { it.copy(allowNetWorthHero = true) }
        if (!repo.netWorthHero.first()) repo.toggleNetWorthHero()
        assertTrue(repo.netWorthHero.first())
        repo.customize { it.copy(allowNetWorthHero = false) }
        val reopened = PreferencesRepository(context)
        assertFalse(reopened.fusionLayout.first().allowNetWorthHero)
        assertFalse(reopened.netWorthHero.first())
        reopened.toggleNetWorthHero()
        assertFalse(reopened.netWorthHero.first())
        reopened.customize { it.copy(allowNetWorthHero = true) }
        assertFalse(reopened.netWorthHero.first())
    }

    @Test fun cropKeepsOffsetsWithinImageAndSupportsFineZoom() {
        assertEquals(1.05f, accountCrop(200,100,1.05f,0f,0f).scale, .001f)
        assertEquals(.5f, accountCrop(200,100,1f,1f,0f).offsetXFraction, .001f)
        assertEquals(0f, accountCrop(200,100,1f,0f,-1f).offsetYFraction, .001f)
        assertEquals(4f, accountCrop(100,100,8f,0f,0f).scale, .001f)
        assertEquals(.5f, accountCrop(100,100,.1f,0f,0f).scale, .001f)
    }

    @Test fun brandResolutionAndOfflineResources() {
        assertEquals(52, accountBrands.count { it.group == BrandGroup.BANK })
        assertEquals(accountBrands.size, accountBrands.distinctBy { it.key }.size)
        accountBrands.forEach { brand ->
            assertEquals(brand.key, resolveBrand(null, brand.title, AssetAccountKind.OTHER)?.key)
            val image = android.graphics.BitmapFactory.decodeResource(rule.activity.resources, brand.logo)
            assertTrue(brand.title, image != null && image.height >= 72 && image.width >= 72)
        }
        fun match(name: String, key: String? = null) = resolveBrand(key, name, AssetAccountKind.BANK_CARD)?.key
        assertEquals("cmb", match("招商银行 尾号4859"))
        assertEquals("ccb", match("建行信用卡"))
        assertEquals("huabei", match("支付宝花呗"))
        assertEquals("baitiao", match("白条"))
        assertEquals("douyin", match("抖音月付"))
        assertEquals("meituan", match("美团月付"))
        assertEquals("abc", match("我的工资卡", "abc"))
        assertNull(match("工作饭卡"))
        assertNull(match("建设银行", GENERIC_CARD))
    }

    @Test fun homePrivacyHintAndAccountNavigation() {
        val db = Room.inMemoryDatabaseBuilder(rule.activity,FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val repo = AssetAccountRepository(db)
        val today = LocalDate.of(2026,12,10)
        var opened = false
        val data = runBlocking {
            val id = repo.createAccount("建行",AssetAccountKind.BANK_CARD,100000)
            repo.saveAccount(AssetAccountEntity(name="白条",kind="CREDIT_CARD",initialBalanceMinor=-20000,
                billingDay=5,repaymentDay=13,autoRepayEnabled=true,autoRepaySourceAccountId=id,autoRepayMode=AutoRepayMode.FULL_BALANCE))
            repo.snapshot()
        }
        try {
            rule.setContent {
                val state by remember { repo.observePortfolio() }.collectAsState(initial=data)
                CompositionLocalProvider(LocalAssets provides AssetUi(state,repo,{},{})) {
                    Box(Modifier.width(350.dp).height(72.dp).clickable { opened = true }) { AssetSummary(today,true) { opened=true } }
                }
            }
            rule.onNodeWithText("¥800.00", useUnmergedTree = true).assertIsDisplayed().performTouchInput { click(center) }
            rule.waitForIdle()
            assertTrue(opened)
            opened = false
            rule.onNodeWithText("3天后扣款", useUnmergedTree=true).assertIsDisplayed()
            rule.onNodeWithText("白条", useUnmergedTree=true).assertIsDisplayed()
            rule.onNodeWithText("建行自动扣款", substring=true, useUnmergedTree=true).assertDoesNotExist()
            rule.onNodeWithTag("asset_privacy").performClick()
            rule.waitUntil(6000) { rule.onAllNodesWithContentDescription("已隐藏金额", useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(runBlocking { repo.snapshot().prefs.hidden })
            rule.onNodeWithText("¥800.00", useUnmergedTree=true).assertDoesNotExist()
            rule.onNodeWithText("今日免息 · 白条",substring=true).performClick()
            assertTrue(opened)
        } finally { db.close() }
    }

    @Test fun heroSwitchRoutesToAccountsAndDoesNotRevealIncomeOrMaskedAssets() {
        val db = Room.inMemoryDatabaseBuilder(rule.activity, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val repo = AssetAccountRepository(db)
        val today = LocalDate.now()
        val data = runBlocking {
            val source = repo.createAccount("建行", AssetAccountKind.BANK_CARD, 100000)
            repo.saveAccount(AssetAccountEntity(name = "京东白条", kind = "CREDIT_CARD", initialBalanceMinor = -20000,
                billingDay = 5, repaymentDay = today.dayOfMonth, autoRepayEnabled = true,
                autoRepaySourceAccountId = source, autoRepayMode = AutoRepayMode.FIXED_AMOUNT,
                autoRepayFixedAmountMinor = 12000))
            repo.snapshot()
        }
        try {
            val debit = data.nextDebit(today)!!
            assertEquals("今天扣款", debit.deductionLabel(today))
            assertEquals("明天扣款", debit.deductionLabel(today.minusDays(1)))
            assertEquals("白条", debit.homeName())
            assertEquals(12000L, debit.amount)
            assertNull(data.nextDebit(today.plusDays(1)))
            var managed = false
            rule.setContent {
                var assets by remember { mutableStateOf(false) }
                val state by remember { repo.observePortfolio() }.collectAsState(initial = data)
                CompositionLocalProvider(
                    LocalAssets provides AssetUi(state, repo, {}, {}),
                    LocalHomeHero provides HomeHero(assets, { assets = !assets }, { managed = true })
                ) {
                    RedesignMonthlyHero(100, 98765, 98665, compact = true, home = true)
                }
            }
            fun toggle() {
                rule.onNodeWithTag("switch_home_summary").performTouchInput { click(center) }
                rule.waitForIdle()
            }
            toggle()
            listOf("¥800.00", "¥1,000.00", "¥200.00", "¥120.00").forEach {
                rule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
            }
            rule.onNodeWithTag("hero_asset_privacy").performTouchInput { click(center) }
            rule.waitUntil(6000) { rule.onAllNodesWithContentDescription("已隐藏金额", useUnmergedTree = true).fetchSemanticsNodes().size == 4 }
            assertFalse(managed)
            rule.onNodeWithText("管理账户  ›", useUnmergedTree = true).performTouchInput { click(center) }
            assertTrue(managed)
            toggle()
            rule.onNodeWithText("本月支出", useUnmergedTree = true).assertIsDisplayed()
            rule.onNodeWithText("987.65", substring = true, useUnmergedTree = true).assertDoesNotExist()
            toggle()
            rule.onNodeWithText("¥800.00", useUnmergedTree = true).assertDoesNotExist()
        } finally { db.close() }
    }

    @Test fun heroShowsOnlyNearestPocketWhenCarouselOmitsAssets() {
        val db = Room.inMemoryDatabaseBuilder(rule.activity, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = AssetAccountRepository(db)
            val today = LocalDate.now()
            val data = runBlocking {
                repo.saveAccount(AssetAccountEntity(name = "保险荷包", accountGroup = AccountGroup.SAVINGS_POCKET,
                    initialBalanceMinor = 620500, pocket = PocketRule(payoutCycle = PayoutCycle.YEARLY,
                        payoutDayOfMonth = today.dayOfMonth, payoutMonth = today.monthValue)))
                repo.saveAccount(AssetAccountEntity(name = "旅行荷包", accountGroup = AccountGroup.SAVINGS_POCKET,
                    initialBalanceMinor = 30000, pocket = PocketRule(targetAmountMinor = 30000)))
                repo.snapshot()
            }
            rule.setContent {
                CompositionLocalProvider(LocalAssets provides AssetUi(data,repo,{},{}),
                    LocalHomeHero provides HomeHero(true, {}, {})) {
                    RedesignMonthlyHero(100, 98765, 98665, compact = true, home = true)
                }
            }
            rule.onNodeWithText("保险荷包 · 今天到期", substring = true, useUnmergedTree = true).assertIsDisplayed()
            rule.onNodeWithText("旅行荷包", substring = true, useUnmergedTree = true).assertDoesNotExist()
            assertFalse(data.accounts.first().pocketHint(data.copy(prefs = data.prefs.copy(hidden = true)), today).contains("6,205"))
        } finally { db.close() }
    }

    @Test fun ledgerTransferRequiresConfirmationAndReversesBothWalletsWithFee() {
        val db = Room.inMemoryDatabaseBuilder(rule.activity, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val repo = AssetAccountRepository(db)
        try {
            val data = runBlocking {
                val from = repo.createAccount("支付宝", AssetAccountKind.ALIPAY, 20000)
                val to = repo.createAccount("微信", AssetAccountKind.WECHAT, 3000)
                repo.recordTransfer(from, to, 5000, 25)
                repo.snapshot()
            }
            val row = data.recentTransfers.single()
            rule.setContent {
                val remove = rememberTransferRemoval(data, repo) {}
                TransferTimelineRow(row, data, requestRemoval = remove)
            }
            assertEquals("alipay", resolveBrand(null, "支付宝", AssetAccountKind.ALIPAY)?.key)
            assertEquals("wechat", resolveBrand(null, "微信", AssetAccountKind.WECHAT)?.key)
            rule.onNodeWithContentDescription("从支付宝转入微信").performClick()
            rule.onNodeWithText("删除这笔转账？").assertIsDisplayed()
            rule.onNodeWithText("取消").performClick()
            rule.waitForIdle()
            assertEquals(row, runBlocking { db.assetAccountDao().transferById(row.id) })
            rule.onNodeWithContentDescription("从支付宝转入微信").performTouchInput { longClick() }
            rule.onNodeWithText("删除转账").performClick()
            rule.waitUntil(6000) { runBlocking { db.assetAccountDao().transferById(row.id) == null } }
            val after = runBlocking { repo.snapshot() }.accounts.associate { it.account.id to it.currentBalanceMinor }
            assertEquals(20000L, after[row.fromAssetId])
            assertEquals(3000L, after[row.toAssetId])
        } finally { db.close() }
    }

    @Test fun editPreservesTransferAndRejectsStaleEdits() {
        val db = Room.inMemoryDatabaseBuilder(rule.activity, FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val repo = AssetAccountRepository(db)
        try {
            runBlocking {
                val from = repo.createAccount("支付宝", AssetAccountKind.ALIPAY, 20000)
                val to = repo.createAccount("微信", AssetAccountKind.WECHAT, 3000)
                repo.recordTransfer(from, to, 5000, 25)
                val row = repo.snapshot().recentTransfers.single()
                assertTrue(runCatching { repo.editTransferAmount(row, 0) }.isFailure)
                repo.editTransferAmount(row, 1234)
                assertTrue(runCatching { repo.editTransferAmount(row, 600) }.isFailure)
                val data = repo.snapshot()
                assertEquals(row.copy(amountMinor = 1234), data.recentTransfers.single())
                assertEquals(18741L, data.accounts.single { it.account.id == from }.currentBalanceMinor)
                assertEquals(4234L, data.accounts.single { it.account.id == to }.currentBalanceMinor)
                val prepaid = repo.saveAccount(AssetAccountEntity(name = "餐卡", kind = "OTHER",
                    initialBalanceMinor = 0, accountGroup = com.foldledger.app.core.database.entity.AccountGroup.PREPAID))
                val id = repo.recordTransfer(from, prepaid, 200, 0)
                val deposit = requireNotNull(db.assetAccountDao().transferById(id))
                repo.editTransferAmount(deposit, 300)
                val edited = deposit.copy(amountMinor = 300)
                assertEquals(edited, db.assetAccountDao().transferById(id))
                assertTrue(runCatching { repo.editTransferAmount(edited, Long.MAX_VALUE) }.isFailure)
                assertEquals(edited, db.assetAccountDao().transferById(id))
            }
        } finally { db.close() }
    }

    @Test fun protectedTransferRowsHaveNoDeleteAction() {
        val row = AssetTransferEntity(10, 1, 2, 1000, 0, 600)
        val data = AssetPortfolioSnapshot(emptyList(), 0, 0, 0, emptyList())
        rule.setContent {
            Column {
                TransferTimelineRow(row.copy(transferKind = TransferKind.CREDIT_REPAYMENT), data) { fail() }
                TransferTimelineRow(row.copy(originKey = "qianji:1:a"), data) { fail() }
            }
        }
        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test fun insightRequiresConfirmationThenSettlesOneInternalTransfer() {
        val db=Room.inMemoryDatabaseBuilder(rule.activity,FoldLedgerDatabase::class.java).allowMainThreadQueries().build()
        val repo=AssetAccountRepository(db)
        val today=LocalDate.now()
        val data=runBlocking {
            val id=repo.createAccount("建行",AssetAccountKind.BANK_CARD,100000)
            repo.saveAccount(AssetAccountEntity(name="白条",kind="CREDIT_CARD",initialBalanceMinor=-20000,
                billingDay=5,repaymentDay=today.dayOfMonth,autoRepaySourceAccountId=id))
            repo.snapshot()
        }
        try {
            rule.setContent {
                val state by remember { repo.observePortfolio() }.collectAsState(initial=data)
                CompositionLocalProvider(LocalAssets provides AssetUi(state,repo,{},{})) { AssetSummary(today,false) {} }
            }
            rule.onNodeWithText("已还").performClick()
            rule.waitForIdle()
            assertTrue(runBlocking { repo.snapshot().recentTransfers.isEmpty() })
            rule.onAllNodesWithText("确认已还").onLast().performClick()
            rule.waitUntil(6000) { runBlocking { repo.snapshot().recentTransfers.isNotEmpty() } }
            val result=runBlocking { repo.snapshot() }
            assertEquals(80000L,result.netWorthMinor)
            assertEquals(0L,result.creditDebt)
            assertEquals(TransferKind.CREDIT_REPAYMENT,result.recentTransfers.single().transferKind)
            assertTrue(runBlocking { db.transactionDao().getAllIncludingDeleted().isEmpty() })
        } finally { db.close() }
    }
}
