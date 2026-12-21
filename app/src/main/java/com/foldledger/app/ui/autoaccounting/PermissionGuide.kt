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
import com.foldledger.app.R
import com.foldledger.app.core.data.autoaccounting.PaymentSystemStatus
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.ui.components.*

internal data class DeviceGuide(val access: String, val startup: String, val headsUp: String = "悬浮通知")
internal fun deviceGuide(brand: String, maker: String): DeviceGuide {
    val key = "$brand $maker".lowercase()
    fun has(vararg names: String) = names.any { it in key }
    return when {
        has("xiaomi", "redmi", "poco") -> DeviceGuide("已下载的应用",
            "设置 → 应用设置 → 授权管理 → 自启动管理，或搜索「后台自启动」。开启 %s。仍有漏记时，在应用信息的省电策略中选「无限制」。")
        has("honor") -> DeviceGuide("已安装的服务",
            "设置 → 应用 → 应用启动管理 → %s。关闭自动管理，按需允许自启动和后台活动。", "横幅通知")
        has("huawei") -> DeviceGuide("已安装的服务",
            "设置 → 应用和服务 → 应用启动管理 → %s。关闭自动管理，按需允许自启动和后台活动。", "横幅通知")
        has("oppo", "oneplus", "realme") -> DeviceGuide("已下载的应用",
            "设置 → 应用 → 自启动管理，找到 %s 并允许。若没有此项，搜索「应用耗电管理」，允许该应用后台运行。", "横幅通知")
        has("vivo", "iqoo") -> DeviceGuide("已下载的应用",
            "设置 → 应用与权限 → 权限管理 → 权限 → 自启动，开启 %s。也可在 i 管家中搜索「自启动」。")
        has("samsung") -> DeviceGuide("已安装的应用程序",
            "设置 → 电池 → 后台使用限制，将 %s 从深度休眠应用中移除。需要时添加到从不自动休眠的应用。", "弹出式通知")
        has("meizu") -> DeviceGuide("已下载的应用", "手机管家 → 权限管理 → 后台管理，找到 %s，按需允许后台运行或自启动。")
        else -> DeviceGuide("已下载的应用", "搜索「自启动」并选择 %s。没有此开关时，进入应用信息 → 电池，检查是否允许后台使用。", "弹出通知")
    }
}

@Composable
internal fun PermissionGuide(open: Boolean, dismiss: () -> Unit) {
    FoldLedgerRetainedOverlay(Unit.takeIf { open }) { _, shown ->
        val ctx = LocalContext.current
        val app = ctx.getString(R.string.app_name)
        val guide = deviceGuide(Build.BRAND, Build.MANUFACTURER)
        var status by remember { mutableStateOf(PaymentSystemStatus.read(ctx)) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) status = PaymentSystemStatus.read(ctx)
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        var failed by remember { mutableStateOf(false) }
        fun launch(intent: Intent) {
            failed = runCatching { ctx.startActivity(intent) }.isFailure
        }
        FoldLedgerBottomSheet("自动记账权限", subtitle = "${Build.BRAND} · Android ${Build.VERSION.RELEASE}",
            onDismiss = dismiss, open = shown, size = OverlaySize.FORM) {
            val access = ctx.getString(R.string.auto_payment_service_name)
            val listener = ctx.getString(R.string.payment_notice_service)
            if (!notificationOnlyBuild) GuideItem("无障碍", status.authorized,
                "系统无障碍 → ${guide.access}（也可能叫「已安装的服务」）→ $access → 开启使用服务并确认。请选择服务开关，快捷键可不开。无障碍可读取屏幕内容，仅在信任应用时授权。",
                "打开无障碍", !status.authorized) { launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            GuideItem("通知使用权", status.listenerAuthorized,
                "进入「通知使用权」或「设备和应用通知」→ $listener（部分系统显示 $app）→ 允许读取通知。此权限可读取通知内容，按需开启。支付来源应用也需允许显示付款通知。",
                "打开通知使用权", notificationOnlyBuild && !status.listenerAuthorized) {
                launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            GuideItem("通知栏与悬浮提醒", status.notifications && status.notificationChannelEnabled != false,
                "$app → 允许通知 → 记账结果通知，按需开启通知栏、${guide.headsUp}及锁屏显示。此项控制 Billio 发出的提醒。",
                "打开通知设置") {
                launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            if (Build.VERSION.SDK_INT >= 33) GuideItem("开关灰色或提示受限", null,
                "先核实安装来源。仅信任此应用时，长按 $app 图标 → 应用信息 → 右上角 ⋮ → 允许受限设置，验证身份后返回原权限页重新开启。部分系统需先点一次灰色开关才显示菜单。受单位管理或无此选项时，请遵循系统提示。",
                "打开应用信息") { launch(info) }
            GuideItem("安装后拒绝过权限", null,
                "应用信息 → 权限管理 → 已拒绝，选择确实需要的权限并允许。若通知被拒绝，返回应用信息 → 通知 → 允许通知。无障碍与通知使用权需分别在上方入口开启。",
                "打开应用信息") { launch(info) }
            GuideItem("自启动与后台运行", null, guide.startup.format(app) + " 系统版本不同，菜单名称可能略有差异。",
                "打开系统设置") { launch(Intent(Settings.ACTION_SETTINGS)) }
            if (failed) Text("当前系统不支持直达，请在设置中搜索对应权限名称。", color = Colors.WarmSecondaryInk)
        }
    }
}

@Composable
private fun GuideItem(label: String, granted: Boolean?, body: String, action: String,
                      initial: Boolean = false, click: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(initial) }
    BillioFormSelectRow(label, when (granted) { true -> "已开启"; false -> "未开启"; null -> if (expanded) "收起" else "查看" },
        { expanded = !expanded })
    if (expanded) {
        Text(body, Modifier.fillMaxWidth().padding(horizontal = 4.dp), color = Colors.WarmSecondaryInk,
            fontSize = 14.sp, lineHeight = 21.sp)
        FoldLedgerSecondaryButton(action, click, Modifier.fillMaxWidth())
    }
}
