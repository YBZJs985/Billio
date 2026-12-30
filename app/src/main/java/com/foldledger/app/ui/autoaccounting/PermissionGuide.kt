package com.foldledger.app.ui.autoaccounting

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.R
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentSystemStatus
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.ui.components.*

internal data class DeviceGuide(val access: String, val startup: String, val headsUp: String = "悬浮通知")
internal fun deviceGuide(brand: String, maker: String): DeviceGuide {
    val key = "$brand $maker".lowercase()
    fun has(vararg names: String) = names.any { it in key }
    return when {
        has("xiaomi", "redmi", "poco") -> DeviceGuide("已下载的应用",
            "1. 设置 → 应用设置 → 授权管理 → 自启动管理，开启 %s。\n2. 应用信息 → 省电策略选「无限制」。\n3. 最近任务页长按卡片锁定，防一键清理杀掉无障碍。")
        has("honor") -> DeviceGuide("已安装的服务",
            "1. 设置 → 应用 → 应用启动管理 → %s，关闭「自动管理」，三项全开（允许自启动、允许关联启动、允许后台活动）。\n2. 电池优化设为「不允许」。\n3. 最近任务页下拉锁定卡片，防息屏后无障碍掉线。", "横幅通知")
        has("huawei") -> DeviceGuide("已安装的服务",
            "1. 设置 → 应用和服务 → 应用启动管理 → %s，关闭「自动管理」，三项全开（允许自启动、允许关联启动、允许后台活动）。\n2. 电池优化设为「不允许」。\n3. 最近任务页下拉锁定卡片。", "横幅通知")
        has("oppo", "oneplus", "realme") -> DeviceGuide("已下载的应用",
            "1. 应用信息 → 耗电管理 → %s，同时开启「允许完全后台行为」「允许应用自启动」「允许应用关联启动」。\n2. 设置 → 电池 → 更多设置，关闭「应用速冻」。\n3. 最近任务页点右上角锁定卡片，防清理后台导致无障碍自动关闭。", "横幅通知")
        has("vivo", "iqoo") -> DeviceGuide("已下载的应用",
            "1. 设置 → 应用与权限 → 权限管理 → 权限 → 自启动（及关联启动），开启 %s。\n2. 应用信息 → 电池 → 选择「允许后台高耗电」。\n3. 最近任务页下拉锁定卡片。")
        has("samsung") -> DeviceGuide("已安装的应用程序",
            "设置 → 电池 → 后台使用限制，将 %s 从深度休眠应用中移除并加入「从不自动休眠的应用」，并在应用信息 → 电池中选择「不受限制」。", "弹出式通知")
        has("meizu") -> DeviceGuide("已下载的应用", "手机管家 → 权限管理 → 后台管理，找到 %s，允许后台运行、自启动与关联启动，并在最近任务页锁定卡片。")
        else -> DeviceGuide("已下载的应用", "应用信息 → 电池，选择「不受限制 / 允许后台运行」；若有「自启动」开关一并开启，并在最近任务页锁定 %s 卡片。", "弹出通知")
    }
}

@Composable
internal fun PermissionGuide(open: Boolean, diagnostics: PaymentDiagnostics? = null, dismiss: () -> Unit) {
    FoldLedgerRetainedOverlay(Unit.takeIf { open }) { _, shown ->
        val ctx = LocalContext.current
        val app = ctx.getString(R.string.app_name)
        val guide = deviceGuide(Build.BRAND, Build.MANUFACTURER)
        var status by remember { mutableStateOf(PaymentSystemStatus.read(ctx)) }
        val diagState = diagnostics?.state?.collectAsStateWithLifecycle()?.value
        val serviceConnected = diagState?.connected ?: !status.serviceMalfunctioning
        val accessibilityDisconnected = status.authorized && (!serviceConnected || status.serviceMalfunctioning)
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) status = PaymentSystemStatus.read(ctx)
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        val batteryOpt = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        var failed by remember { mutableStateOf(false) }
        fun launch(intent: Intent, fallback: Intent? = null) {
            failed = runCatching { ctx.startActivity(intent) }.isFailure &&
                (fallback == null || runCatching { ctx.startActivity(fallback) }.isFailure)
        }
        FoldLedgerBottomSheet("自动记账权限与防掉权", subtitle = "${Build.BRAND} · Android ${Build.VERSION.RELEASE}",
            onDismiss = dismiss, open = shown, size = OverlaySize.FORM) {
            val access = ctx.getString(R.string.auto_payment_service_name)
            val listener = ctx.getString(R.string.payment_notice_service)
            if (!notificationOnlyBuild) GuideItem(
                label = "无障碍",
                statusText = when {
                    accessibilityDisconnected -> "已断开 · 请重启"
                    status.authorized -> "已开启"
                    else -> "未开启"
                },
                body = if (accessibilityDisconnected) {
                    "系统开关已开但无障碍服务已断连（常见于系统清理后台或升级后）。请进入无障碍 → ${guide.access} → $access → 先关闭开关再重新开启，并在下方完成防掉权设置。"
                } else {
                    "系统无障碍 → ${guide.access}（或「已安装的服务」）→ $access → 开启使用服务并确认（快捷键可不开）。"
                },
                action = if (accessibilityDisconnected) "前往重启无障碍" else "打开无障碍",
                initial = !status.authorized || accessibilityDisconnected
            ) { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (!notificationOnlyBuild) GuideItem(
                label = "电池优化（防掉权）",
                statusText = if (status.batteryExempt) "已不受限制" else "未设置",
                body = "系统省电与后台清理是无障碍频繁自动关闭的首要原因。请将 $app 设为「不优化 / 不允许 / 无限制」。",
                action = "打开电池优化设置",
                initial = status.authorized && !status.batteryExempt
            ) { launch(batteryOpt, fallback = info) }
            GuideItem(
                label = "自启动与防杀后台（${Build.BRAND}）",
                statusText = null,
                body = guide.startup.format(app),
                action = "打开应用信息",
                initial = accessibilityDisconnected
            ) { launch(info, fallback = Intent(Settings.ACTION_SETTINGS)) }
            GuideItem(
                label = "通知使用权",
                statusText = if (status.listenerAuthorized) "已开启" else "未开启",
                body = "进入「通知使用权」或「设备和应用通知」→ $listener（部分系统显示 $app）→ 允许读取通知。支付来源应用也需允许显示付款通知。",
                action = "打开通知使用权",
                initial = notificationOnlyBuild && !status.listenerAuthorized
            ) { launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            GuideItem(
                label = "通知栏与悬浮提醒",
                statusText = if (status.notifications && status.notificationChannelEnabled != false) "已开启" else "未开启",
                body = "$app → 允许通知 → 记账结果通知，按需开启通知栏、${guide.headsUp}及锁屏显示。",
                action = "打开通知设置"
            ) { launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
            if (Build.VERSION.SDK_INT >= 33) GuideItem(
                label = "开关灰色或提示受限",
                statusText = null,
                body = "应用信息 → 右上角 ⋮ → 允许受限设置，验证身份后返回无障碍页重新开启（部分系统需先点一次灰色开关才显示该菜单）。",
                action = "打开应用信息"
            ) { launch(info) }
            GuideItem(
                label = "安装后拒绝过权限",
                statusText = null,
                body = "应用信息 → 权限管理 → 已拒绝，允许所需权限；无障碍与通知使用权需分别在上方入口开启。",
                action = "打开应用信息"
            ) { launch(info) }
            if (failed) Text("当前系统不支持直达，请在设置中搜索对应权限名称。", color = Colors.WarmSecondaryInk)
        }
    }
}

@Composable
private fun GuideItem(label: String, statusText: String?, body: String, action: String,
                      initial: Boolean = false, click: () -> Unit) {
    var expanded by rememberSaveable(label, initial) { mutableStateOf(initial) }
    BillioFormSelectRow(label, statusText ?: if (expanded) "收起" else "查看",
        { expanded = !expanded })
    if (expanded) {
        Text(body, Modifier.fillMaxWidth().padding(horizontal = 4.dp), color = Colors.WarmSecondaryInk,
            fontSize = 14.sp, lineHeight = 21.sp)
        FoldLedgerSecondaryButton(action, click, Modifier.fillMaxWidth())
    }
}
