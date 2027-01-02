package com.foldledger.app.ui.autoaccounting

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.data.autoaccounting.AutoAccountingMode
import com.foldledger.app.core.data.autoaccounting.DiagnosticEntry
import com.foldledger.app.core.data.autoaccounting.DiagnosticOrigin
import com.foldledger.app.core.data.autoaccounting.DiagnosticTrace
import com.foldledger.app.core.data.autoaccounting.FeedbackDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnosticState
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentSource
import com.foldledger.app.core.data.autoaccounting.PaymentStep
import com.foldledger.app.core.data.autoaccounting.PaymentSystemStatus
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerDangerDialog
import com.foldledger.app.ui.components.FoldLedgerConfirmDialog
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.resolveOverlayPresentation
import com.foldledger.app.ui.feedback.FeedbackReportDialog
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
internal fun AutoAccountingDiagnosticCenter(
    diagnostics: PaymentDiagnostics,
    enabled: Boolean,
    sources: Set<PaymentSource>,
    mode: AutoAccountingMode,
    spec: AdaptiveLayoutSpec,
    open: Boolean,
    onClose: () -> Unit,
    openPermission: () -> Unit,
    feedbackReport: String?,
    onFeedbackReportChange: (String?) -> Unit
) {
    var clearOpen by rememberSaveable { mutableStateOf(false) }
    var exportChoice by remember { mutableStateOf(false) }
    var warn by remember { mutableStateOf(false) }
    var purge by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val actionsScroll = rememberLazyListState()
    val timelineScroll = rememberLazyListState()
    val combinedScroll = rememberLazyListState()
    val preview = feedbackReport?.takeIf { open }
    if (preview == null) FoldLedgerModalContainer(onClose, presentationOverride = resolveOverlayPresentation(spec),
        size = if (spec.isDualPane) OverlaySize.PAYMENT_DIAGNOSTICS else OverlaySize.WORKSPACE, open = open) {
        val state by diagnostics.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var system by remember { mutableStateOf(PaymentSystemStatus.read(context)) }
        val stats by diagnostics.samples.collectAsStateWithLifecycle()
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) system = PaymentSystemStatus.read(context)
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(state.connected, state.listenerConnected) { system = PaymentSystemStatus.read(context) }
        fun share(zip: Boolean, full: Boolean = false) {
            if (busy) return
            busy = true
            feedback = null
            scope.launch {
                try { diagnostics.share(context, diagnostics.report(spec, enabled, sources), zip, full) }
                catch (error: Exception) { feedback = "无法导出，请检查本地空间或分享应用" }
                finally { busy = false }
            }
        }
        fun launchSettings(intent: Intent) {
            try {
                context.startActivity(intent)
            } catch (error: RuntimeException) {
                diagnostics.error(null, "打开系统设置", error)
                feedback = "系统设置入口不可用，请从手机设置打开"
            }
        }
        fun runTest(origin: DiagnosticOrigin, parser: Boolean) {
            val trace = DiagnosticTrace(origin, System.currentTimeMillis())
            diagnostics.log(trace, PaymentStep.SESSION, "已请求本地测试，测试数据不会入账")
            val service = diagnostics.connectedService
            if (service == null) {
                diagnostics.log(trace, PaymentStep.REQUEST, "服务未连接，无法请求系统窗口")
                feedback = "无障碍服务未连接。请在系统无障碍设置中启用 Billio 后重试"
            } else {
                feedback = null
                service.runDiagnosticTest(trace, parser)
            }
        }
        val actions: LazyListScope.() -> Unit = {
            item(key = "feedback_recording") {
                Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                    FoldLedgerSelectionRow("脱敏诊断记录", state.feedbackEnabled,
                        diagnostics::setFeedbackEnabled, horizontalPadding = 0.dp)
                    if (state.feedbackEnabled) {
                        FoldLedgerSelectionRow("保留扣款通知详情", state.noticeDetails,
                            diagnostics::setNoticeDetails, horizontalPadding = 0.dp)
                        FoldLedgerBody("已识别的扣款通知会隐藏金额，保留商户和卡尾号。关闭后清除这些详情。", secondary = true)
                    }
                    HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                }
            }
            item(key = "samples") {
                Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                    val active = state.session != 0L && (state.listenerConnected ||
                        (state.connected && sources.any { it != PaymentSource.BANK_CARD }))
                    DiagnosticHeading(if (com.foldledger.app.BuildConfig.BUILD_TYPE == "paymentLab") "模拟支付样本" else "支付原文样本")
                    StatusRow("采集状态",
                        when {
                            !state.consent -> "未授权"
                            !enabled || sources.isEmpty() -> "已暂停"
                            !active -> "等待服务连接"
                            else -> "自动采集"
                        })
                    if (state.consent || stats.total > 0) {
                        Text(stats.total.toString() + " 份  ·  " + stats.coverage.size + " 个平台",
                            fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Colors.InkPrimary)
                        FoldLedgerBody("成功 ${stats.success}    未识别 ${stats.failed}    疑似漏记 ${stats.missed}")
                        StatusRow("最近采集", PaymentDiagnostics.formatTime(stats.latest))
                        StatusRow("本地占用", ((stats.bytes + 1023) / 1024).toString() + " KB")
                    }
                    if (stats.error) FoldLedgerBody("部分样本读写失败，请检查本地空间")
                    if (stats.coverage.isNotEmpty()) {
                        PaymentSettingsLink(if (expanded) "收起平台明细" else "各平台样本数", null, { expanded = !expanded })
                        if (expanded) stats.coverage.forEach { (name, count) -> StatusRow(name, "$count 份") }
                    }
                    if (!state.consent) {
                        FoldLedgerBody("仅限已开启的支付来源。支付前 120 秒、后 30 秒的页面节点和支付通知原文可能包含商户、商品、金额和订单号。仅存本机，最多 90 天、24 MB，不自动上传。", secondary = true)
                        FoldLedgerSecondaryButton("允许本机保存支付原文", {
                            diagnostics.consent(true)
                            feedback = null
                        }, Modifier.fillMaxWidth())
                    } else {
                        FoldLedgerSecondaryButton("刚才有一笔漏记", {
                            feedback = if (diagnostics.capture.mark()) "已标记疑似漏记，未修改账单" else "请开启支付识别和支付来源"
                        }, Modifier.fillMaxWidth(), enabled = state.session != 0L)
                        PaymentSettingsLink("撤回原文采集授权", null, {
                            diagnostics.consent(false)
                            feedback = "已停止采集，已存样本可单独清除"
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                        FoldLedgerSecondaryButton("清除日志", { clearOpen = true }, Modifier.weight(1f), enabled = state.entries.isNotEmpty() && !busy)
                        FoldLedgerSecondaryButton("清除样本", { purge = true }, Modifier.weight(1f), enabled = !busy)
                    }
                    HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
                }
            }
            if (!notificationOnlyBuild) item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                    DiagnosticHeading("分层测试")
                    Row(horizontalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                        FoldLedgerSecondaryButton("弹窗测试", { runTest(DiagnosticOrigin.POPUP_TEST, false) }, Modifier.weight(1f))
                        FoldLedgerSecondaryButton("识别链路测试", { runTest(DiagnosticOrigin.PIPELINE_TEST, true) }, Modifier.weight(1f))
                    }

                }
            }
            item(key = "status") {
                DiagnosticServiceStatus(state, system, enabled, sources, openPermission,
                    { launchSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
                    { launchSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) })
            }
        }
        val timeline: LazyListScope.() -> Unit = {
            item(key = "timeline") {
                DiagnosticHeading("支付事件时间线")
                if (state.entries.isEmpty()) FoldLedgerBody("暂无支付事件或本地测试记录", secondary = true)
            }
            items(state.entries.asReversed(), key = { it.id }) { point -> TimelineEntry(point) }
        }

        FoldLedgerConfirmDialog(
            title = "导出全部样本",
            message = "脱敏版隐藏金额并移除原始样本和交易编号。完整版保留支付页面与通知原文。",
            confirmText = "脱敏诊断数据", cancelText = "返回",
            onConfirm = { exportChoice = false; share(true) }, onDismiss = { exportChoice = false },
            open = exportChoice && open,
            previewContent = {
                PaymentSettingsLink("完整诊断数据", null, { exportChoice = false; warn = true })
            }
        )
        FoldLedgerConfirmDialog(
            title = "分享完整诊断数据？",
            message = "未加密 ZIP 可能包含个人交易信息、订单号、商品及支付通知原文。请仅分享给可信任的接收方。",
            confirmText = "继续导出", onConfirm = { warn = false; share(true,true) },
            onDismiss = { warn = false }, open = warn && open
        )
        FoldLedgerModalHeader("自动记账诊断", onClose = onClose)
        FoldLedgerPrimaryButton("上报自动记账异常", {
            onFeedbackReportChange(FeedbackDiagnostics.report(
                spec, enabled, mode, sources, PaymentSystemStatus.read(context), diagnostics.state.value
            ))
        }, Modifier.widthIn(max = 360.dp).fillMaxWidth())
        feedback?.let { Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { FoldLedgerBody(it) } }
        if (spec.isDualPane) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(Workspace.ModalSectionGap)) {
                LazyColumn(Modifier.weight(1f), state = actionsScroll,
                    verticalArrangement = Arrangement.spacedBy(Workspace.ModalSectionGap), content = actions)
                LazyColumn(Modifier.weight(1f), state = timelineScroll,
                    verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap), content = timeline)
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = combinedScroll,
                verticalArrangement = Arrangement.spacedBy(Workspace.ModalSectionGap)) {
                actions()
                timeline()
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
            FoldLedgerSecondaryButton("分享 TXT 报告", { share(false) }, Modifier.weight(1f), enabled = !busy)
            FoldLedgerSecondaryButton(if (busy) "导出中…" else "导出全部 ZIP", { exportChoice = true },
                Modifier.weight(1.1f), enabled = !busy)
        }
    }
    if (preview != null) FeedbackReportDialog(preview) { onFeedbackReportChange(null) }
    FoldLedgerDangerDialog(
        title = "清除全部支付样本？", message = "永久删除本机样本、缓存与临时报告。保留时间线、采集授权和账单。",
        confirmText = "清除样本", onConfirm = {
            purge = false
            scope.launch {
                try { diagnostics.clearSamples(); feedback = "已清除支付样本" }
                catch (_: Exception) { feedback = "清除未完成，请重试" }
            }
        }, onDismiss = { purge = false }, open = purge && open
    )
    FoldLedgerDangerDialog(
        title = "清除诊断日志？", message = "删除本机的诊断时间线和临时报告，保留支付样本和采集授权。",
        confirmText = "清除日志", onConfirm = { diagnostics.clear(); clearOpen = false },
        onDismiss = { clearOpen = false }, open = clearOpen && open
    )
}

@Composable
private fun DiagnosticServiceStatus(
    state: PaymentDiagnosticState,
    system: PaymentSystemStatus,
    enabled: Boolean,
    sources: Set<PaymentSource>,
    openPermission: () -> Unit,
    openAppSettings: () -> Unit,
    openNotifications: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Workspace.CardGap)) {
        Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
            DiagnosticHeading("服务状态")
            StatusRow("支付识别", if (enabled) "开启" else "关闭")
            availablePaymentSources.forEach { source ->
                val on = source in sources
                StatusRow(source.label, if (on) "开启" else "关闭")
            }
            HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
            if (!notificationOnlyBuild) {
                StatusRow("无障碍权限", if (system.authorized) "已授权" else "未授权")
                StatusRow("服务连接", if (state.connected) "已连接" else "未连接")
                StatusRow("常驻守护", if (state.keepAliveActive) "运行中" else "未启动")
                StatusRow("最近连接", PaymentDiagnostics.formatTime(state.lastConnection))
                StatusRow("最近支付事件", PaymentDiagnostics.formatTime(state.lastEvent))
                StatusRow("无障碍弹窗", if (state.connected && !system.deviceLocked) "可测试" else "不可用")
            }
            StatusRow(
                "通知识别",
                when {
                    state.listenerConnected && system.listenerAuthorized -> "已连接"
                    system.listenerAuthorized -> "已授权"
                    else -> "未开"
                }
            )
            StatusRow(
                if (notificationOnlyBuild) "待确认提醒" else "备用通知",
                when {
                    !system.notifications -> "未开启"
                    system.notificationChannelEnabled == false -> "渠道关闭"
                    else -> "可用"
                }
            )
            if (notificationOnlyBuild) {
                if (!system.listenerAuthorized || !state.listenerConnected) {
                    PaymentSettingsLink("管理通知使用权", null, openPermission)
                }
            } else if (!system.authorized || !state.connected) {
                PaymentSettingsLink("打开无障碍设置", null, openPermission)
            }
            if (!system.notifications || system.notificationChannelEnabled == false) {
                PaymentSettingsLink("打开通知设置", null, openNotifications)
            }
        }
        HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
        Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
            DiagnosticHeading("系统后台")
            StatusRow(
                "后台限制",
                when (system.backgroundRestricted) {
                    true -> "已限制"
                    false -> "未限制"
                    null -> "未知"
                }
            )
            StatusRow("电池优化", if (system.batteryExempt) "已豁免" else "系统策略")
            StatusRow("省电模式", if (system.powerSave) "开启" else "关闭")
            PaymentSettingsLink("打开应用信息", null, openAppSettings)
        }
    }
}

@Composable
private fun DiagnosticHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp,
        color = Colors.InkPrimary)
}

@Composable
private fun StatusRow(label: String, status: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Colors.InkSecondary)
        Text(status, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Colors.InkPrimary)
    }
}

@Composable
private fun TimelineEntry(entry: DiagnosticEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 3.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(Colors.AccentYellow)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(entry.step.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkPrimary)
                Text(PaymentDiagnostics.formatTime(entry.at), fontSize = 11.sp, color = Colors.InkMuted)
            }
            FoldLedgerBody(entry.detail.lineSequence().first(), secondary = true)
            HorizontalDivider(color = Colors.SubtleDivider, thickness = Workspace.DividerThickness)
        }
    }
}
