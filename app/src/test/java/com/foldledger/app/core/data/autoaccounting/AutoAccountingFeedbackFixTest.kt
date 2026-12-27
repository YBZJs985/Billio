package com.foldledger.app.core.data.autoaccounting

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AutoAccountingFeedbackFixTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wx = PaymentSource.WECHAT
    private val alipay = PaymentSource.ALIPAY
    private val now = 1_800_000_000_000L

    private fun notice(
        title: String,
        body: String,
        shortcutId: String? = null,
        category: String? = Notification.CATEGORY_MESSAGE,
        withReply: Boolean = false,
        groupConversation: Boolean = false,
        conversationTitle: String? = null
    ): Notification {
        val extras = Bundle().apply {
            if (groupConversation) putBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, true)
            if (conversationTitle != null) putCharSequence(Notification.EXTRA_CONVERSATION_TITLE, conversationTitle)
        }
        val builder = Notification.Builder(context, "test")
            .setContentTitle(title)
            .setContentText(body)
            .setWhen(now)
            .setCategory(category)
            .addExtras(extras)
        if (shortcutId != null) builder.setShortcutId(shortcutId)
        if (withReply) {
            val pending = PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
            val action = Notification.Action.Builder(null, "回复", pending)
                .addRemoteInput(RemoteInput.Builder("reply").build())
                .build()
            builder.addAction(action)
        }
        return builder.build()
    }

    @Test
    fun wechatServiceNoticeWithShortcutIdAndCountPrefix_isAccepted_whileChatsAndGroupsAreRejected() {
        val service = PaymentNoticeParser.read(
            wx,
            notice("[2条]微信支付", "微信支付凭证：已支付¥38.50", shortcutId = "gh_wxpay_service"),
            now, now, now - 1_000L, true
        )
        assertEquals(3850L, service.amountMinor)
        assertEquals(PaymentKind.MERCHANT, service.kind)

        // 普通好友聊天、带“微信支付”字样的群名或标记为群聊的通知，即便无回复按钮也必须全部拦截
        val chat = PaymentNoticeParser.read(
            wx,
            notice("张三", "已支付¥38.50", shortcutId = "chat_zhangsan"),
            now, now, now - 1_000L, true
        )
        assertNull(chat.amountMinor)
        assertFalse(chat.manualAmount)

        val lookalikeGroup = PaymentNoticeParser.read(
            wx,
            notice("微信支付交流群", "已支付¥38.50", shortcutId = "group_wxpay"),
            now, now, now - 1_000L, true
        )
        assertNull(lookalikeGroup.amountMinor)
        assertFalse(lookalikeGroup.manualAmount)

        val groupFlagged = PaymentNoticeParser.read(
            wx,
            notice("微信支付", "已支付¥38.50", shortcutId = "group_wxpay", groupConversation = true),
            now, now, now - 1_000L, true
        )
        assertNull(groupFlagged.amountMinor)
        assertFalse(groupFlagged.manualAmount)

        val replyable = PaymentNoticeParser.read(
            wx,
            notice("微信支付", "已支付¥38.50", shortcutId = "gh_wxpay_service", withReply = true),
            now, now, now - 1_000L, true
        )
        assertNull(replyable.amountMinor)
        assertFalse(replyable.manualAmount)
    }

    @Test
    fun wechatRedPacketExpenseNotice_isRecognized_whilePromoAndMerchantCouponStayMerchant() {
        val packet = PaymentNoticeParser.read(
            wx,
            notice("微信支付", "支付成功，收款方：微信红包，付款金额20.00元", shortcutId = "gh_wxpay"),
            now, now, now - 1_000L, true
        )
        assertEquals(2000L, packet.amountMinor)
        assertEquals(PaymentKind.RED_PACKET, packet.kind)
        assertEquals("微信红包", packet.merchant)

        val promo = PaymentNoticeParser.read(
            wx,
            notice("微信支付", "支付成功，使用商家红包立减2.00元，实付¥18.00"),
            now, now, now - 1_000L, true
        )
        assertEquals(1800L, promo.amountMinor)
        assertEquals(PaymentKind.MERCHANT, promo.kind)

        val merchantWithPacketDiscount = PaymentNoticeParser.read(
            wx,
            notice("微信支付", "支付成功，收款方：某咖啡店，使用微信红包2.00元，实付¥18.00"),
            now, now, now - 1_000L, true
        )
        assertEquals(1800L, merchantWithPacketDiscount.amountMinor)
        assertEquals(PaymentKind.MERCHANT, merchantWithPacketDiscount.kind)
    }

    @Test
    fun alipayFamilyNoticeWithCountPrefix_isStillAccepted() {
        val res = PaymentNoticeParser.read(
            alipay,
            notice("[2条]交易提醒", "对方使用你的亲情卡在楼下超市消费了12.30元"),
            now, now, now - 1_000L, true
        )
        assertEquals(1230L, res.amountMinor)
        assertNotNull(res.familyRule)
    }

    @Test
    fun wechatRedPacketActivitiesAndVerifyTransition_preserveOutgoingContext() {
        assertEquals(
            PaymentRoute.RED_PACKET,
            PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyExclusiveSendUI")
        )
        assertEquals(
            PaymentRoute.RED_PACKET,
            PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyGroupPrepareUI")
        )
        assertEquals(
            PaymentRoute.OTHER,
            PaymentNodeAdapter.classify(wx, true, "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyDetailUI")
        )

        val gate = PaymentEventGate()
        val sendWindow = PaymentWindow(wx, 10)
        val verifyWindow = PaymentWindow(wx, 11)
        val resultWindow = PaymentWindow(wx, 12)
        gate.evaluate(sendWindow, PaymentRoute.RED_PACKET, 100L)
        gate.evaluate(verifyWindow, PaymentRoute.VERIFY, 150L)
        val visit = requireNotNull(gate.evaluate(resultWindow, PaymentRoute.FRAGMENT, 200L).visit)
        assertEquals(WechatOutgoing.RED_PACKET, visit.outgoing)
    }

    @Test
    fun oppoPushChannelsAreTrusted_andUnknownSenderIsRejected() {
        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("cmb.pb", "com.oplus.mcs"))
        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("com.tencent.mm", "com.oplus.push"))
        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("com.eg.android.AlipayGphone", "com.heytap.push"))
        assertFalse(PaymentNoticeListener.isTrustedDelegatedSender("com.tencent.mm", "com.unknown.spoof"))
    }

    @Test
    fun nodeAdapterToleratesFewNullChildrenForHighConfidenceReceipt_andRejectsExcessiveOrWeakOnes() {
        fun fakeNode(value: String?, kids: List<AccessibilityNodeInfo?> = emptyList()): AccessibilityNodeInfo =
            object : AccessibilityNodeInfo() {
                override fun getPackageName(): CharSequence = wx.packageName
                override fun getClassName(): CharSequence = if (kids.isEmpty()) "android.widget.TextView" else "android.widget.LinearLayout"
                override fun isVisibleToUser(): Boolean = true
                override fun isEnabled(): Boolean = true
                override fun isPassword(): Boolean = false
                override fun isEditable(): Boolean = false
                override fun isClickable(): Boolean = value == "完成"
                override fun getText(): CharSequence? = value
                override fun getContentDescription(): CharSequence? = null
                override fun getChildCount(): Int = kids.size
                override fun getChild(index: Int): AccessibilityNodeInfo? = kids[index]
            }

        val okRoot = fakeNode(
            null,
            listOf(
                fakeNode("支付成功"),
                fakeNode("实付金额：¥12.50"),
                fakeNode("商户：楼下便利店"),
                null,
                null
            )
        )
        val ok = PaymentNodeAdapter.read(okRoot, wx)
        assertNotNull("高置信度带标签金额且仅缺失极少子节点时允许通过并提示刷新", ok.fields)
        assertTrue(ok.refreshNeeded)

        val brokenRoot = fakeNode(
            null,
            listOf(fakeNode("支付成功"), fakeNode("实付金额：¥12.50"), null, null, null, null)
        )
        val rejected = PaymentNodeAdapter.read(brokenRoot, wx)
        assertNull("缺失子节点超过 3 个仍应拒绝", rejected.fields)
        assertTrue(rejected.refreshNeeded)
    }

    @Test
    fun alipayRealWorldNoticesWithShortcutBalanceCouponAndClockSkew_areAccepted_whileRemindersAndPromosRejected() {
        val cases = listOf(
            Triple("支付宝通知", "你有一笔18.50元的消费，点此查看详情。", 1850L),
            Triple("花呗消费提醒", "花呗消费25.00元，剩余可用额度4975.00元", 2500L),
            Triple("扣款提醒", "已通过花呗自动扣款19.90元，点此查看详情。", 1990L),
            Triple("[2条]交易提醒", "你已通过支付宝向楼下便利店付款15.00元", 1500L),
            Triple("支付助手", "付款成功¥18.00，已使用优惠券抵扣2.00元", 1800L),
            Triple("消费通知", "在瑞幸咖啡消费19.90元，当前余额1200.00元", 1990L),
            Triple("支付宝", "余额宝支出12.80元，账户余额888.00元", 1280L)
        )
        for ((title, body, expected) in cases) {
            val n = notice(title, body, shortcutId = "alipay_svc", category = Notification.CATEGORY_MESSAGE)
            val res = PaymentNoticeParser.read(alipay, n, now, now, now - 1_000L, true)
            assertEquals("应识别支付宝真实通知：$title / $body -> ${res.reason}", expected, res.amountMinor)
        }

        // 服务端推送时间微超前 3 秒应容忍；超前 30 秒仍拒收
        val slightAhead = Notification.Builder(context, "test")
            .setContentTitle("交易提醒")
            .setContentText("你有一笔12.00元的支出")
            .setWhen(now + 3_000L)
            .build()
        assertEquals(1200L, PaymentNoticeParser.read(alipay, slightAhead, now, now, now - 1_000L, true).amountMinor)

        val farFuture = Notification.Builder(context, "test")
            .setContentTitle("交易提醒")
            .setContentText("你有一笔12.00元的支出")
            .setWhen(now + 30_000L)
            .build()
        assertNull(PaymentNoticeParser.read(alipay, farFuture, now, now, now - 1_000L, true).amountMinor)

        // 预约扣款提醒、纯优惠券/营销广告、退还、取消转账、账单详情与名称含支付宝的群聊必须严格拦截
        val blocked = listOf(
            notice("扣款提醒", "将于明日自动扣款19.90元，请确保余额充足"),
            notice("扣款通知", "提醒您明日将从尾号1234扣款19.90元"),
            notice("扣款提醒", "您的会员次日自动扣款25.00元"),
            notice("支付宝通知", "自动扣款提醒：即将扣款29.00元"),
            notice("花呗", "消费50元即可抽奖"),
            notice("花呗", "花呗消费享最高立减20元"),
            notice("支付宝", "支付1元立享月卡"),
            notice("支付宝", "领取优惠券20元，消费满100元可用"),
            notice("支付宝", "消费100.00元已原路退回"),
            notice("支付宝", "取消转账给张三50.00元"),
            notice("支付宝", "账单详情 ¥19.80"),
            notice("支付宝交流群", "已支付¥19.80", shortcutId = "group_ali", category = Notification.CATEGORY_MESSAGE)
        )
        for (n in blocked) {
            val res = PaymentNoticeParser.read(alipay, n, now, now, now - 1_000L, true)
            assertNull("应拦截非真实扣款通知：${res.reason}", res.amountMinor)
            assertFalse(res.manualAmount)
        }

        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("com.eg.android.AlipayGphone", "com.hihonor.android.pushagent"))
        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("com.eg.android.AlipayGphone", "com.huawei.hwid"))
        assertTrue(PaymentNoticeListener.isTrustedDelegatedSender("com.eg.android.AlipayGphone", "com.sec.spp.push"))
    }
}
