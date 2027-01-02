package com.foldledger.app.ui.autoaccounting

import com.foldledger.app.ui.designpreview.redesign.RedesignTokens
import com.foldledger.app.core.data.autoaccounting.*
import com.foldledger.app.core.database.entity.*
import androidx.compose.ui.window.Popup
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.core.data.PreferencesRepository
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.data.autoaccounting.AutoAccountingMode
import com.foldledger.app.core.data.autoaccounting.PaymentPopupStyle
import com.foldledger.app.core.data.autoaccounting.PaymentDiagnostics
import com.foldledger.app.core.data.autoaccounting.PaymentSystemStatus
import com.foldledger.app.core.data.autoaccounting.PaymentSource
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.components.BillioFeatureGlyph
import com.foldledger.app.ui.components.BillioFeatureIcon
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.SettingsCard
import com.foldledger.app.ui.components.FoldLedgerDisclosure
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSelectionKind
import com.foldledger.app.ui.components.FoldLedgerSelectionRow
import com.foldledger.app.ui.components.FoldLedgerStatusPill
import com.foldledger.app.ui.components.FoldLedgerTint
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.components.foldTactilePress
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.buildUniformVector
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.strokePath
import kotlinx.coroutines.launch

// These builds omit the accessibility service. Only show sources supported by PaymentNoticeListener.
internal val notificationOnlyBuild = com.foldledger.app.BuildConfig.BUILD_TYPE in setOf("uxPreview", "r2Probe")
internal val availablePaymentSources = PaymentSource.entries.filterNot {
    notificationOnlyBuild && it == PaymentSource.MERCHANT_APP
}

@Composable
internal fun AutoAccountingSettings(
    preferences: PreferencesRepository,
    pendingCount: Int,
    onOpenInbox: () -> Unit,
    diagnostics: PaymentDiagnostics,
    spec: AdaptiveLayoutSpec,
    modifier: Modifier = Modifier,
    onImport: () -> Unit,
    diagnosticOpen: Boolean,
    onDiagnosticChange: (Boolean) -> Unit,
    feedbackReport: String?,
    onFeedbackReportChange: (String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keepAliveDefault = remember { KeepAliveDefaults.defaultKeepAliveNotification() }
    val keepAliveEnabled by preferences.keepAliveNotificationEnabled.collectAsStateWithLifecycle(keepAliveDefault)
    var guideOpen by rememberSaveable { mutableStateOf(false) }
    PermissionGuide(
        open = guideOpen,
        diagnostics = diagnostics,
        keepAliveEnabled = keepAliveEnabled,
        onKeepAliveChange = { enabled -> scope.launch { preferences.setKeepAliveNotificationEnabled(enabled) } }
    ) { guideOpen = false }
    val noticeOnly = notificationOnlyBuild
    var systemStatus by remember(context) { mutableStateOf(PaymentSystemStatus.read(context)) }
    val authorized = if (noticeOnly) systemStatus.listenerAuthorized else systemStatus.authorized
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) systemStatus = PaymentSystemStatus.read(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        systemStatus = PaymentSystemStatus.read(context)
    }
    val openPermission: () -> Unit = {
        val target = if (noticeOnly) Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            else Settings.ACTION_ACCESSIBILITY_SETTINGS
        runCatching { permission.launch(Intent(target)) }.onFailure {
            android.widget.Toast.makeText(context, "请在系统设置中管理应用权限", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val master by preferences.isAutoAccountingEnabled.collectAsStateWithLifecycle(false)
    val sources by preferences.paymentSourceOptions.collectAsStateWithLifecycle(emptySet())
    val mode by preferences.autoAccountingMode.collectAsStateWithLifecycle(AutoAccountingMode.CONFIRM)
    val popupStyle by preferences.paymentPopupStyle.collectAsStateWithLifecycle(PaymentPopupStyle.SYSTEM)
    val ocrFallbackEnabled by preferences.ocrFallbackEnabled.collectAsStateWithLifecycle(false)
    val diagnosticState by diagnostics.state.collectAsStateWithLifecycle()
    LaunchedEffect(diagnosticState.connected, diagnosticState.listenerConnected) {
        systemStatus = PaymentSystemStatus.read(context)
    }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Workspace.ModalSectionGap)
        ) {
            SettingsCard {
                PaymentSettingsLink("待确认账单", BillioFeatureGlyph.PENDING_INBOX, onOpenInbox, count = pendingCount)
                PaymentSettingsDivider(Modifier.padding(start = 38.dp))
                PaymentSettingsLink("导入支付流水", BillioFeatureGlyph.DATA_MANAGEMENT, onImport)
                PaymentSettingsDivider(Modifier.padding(start = 38.dp))
                PaymentSettingsLink("权限与防掉权指南 · ${android.os.Build.BRAND}", BillioFeatureGlyph.PERMISSION_SHIELD, { guideOpen = true })
            }
            PaymentRecognitionCard(
                master = master,
                noticeOnly = noticeOnly,
                authorized = authorized,
                connected = if (noticeOnly) diagnosticState.listenerConnected else (diagnosticState.connected && !systemStatus.serviceMalfunctioning),
                hasSources = sources.any { it in availablePaymentSources },
                batteryExempt = systemStatus.batteryExempt,
                onToggle = { scope.launch { preferences.setAutoAccountingEnabled(it) } },
                onRequestPermission = { guideOpen = true }
            )
            PaymentModeCard(master, mode) { chosen ->
                scope.launch { preferences.setAutoAccountingMode(chosen) }
            }
            if (!noticeOnly && mode == AutoAccountingMode.SILENT) PaymentPopupCard(master, popupStyle) { chosen ->
                scope.launch { preferences.setPaymentPopupStyle(chosen) }
            }
            PaymentPreviews(spec, diagnostics)
            PaymentSourcesCard(master, sources) { source, enabled ->
                scope.launch { preferences.setPaymentSource(source, enabled) }
            }
            if (!noticeOnly) PaymentOcrFallbackCard(master, ocrFallbackEnabled) { enabled ->
                scope.launch { preferences.setOcrFallbackEnabled(enabled) }
            }
            PaymentSettingsTools(
                authorized = authorized && !noticeOnly,
                master = master,
                keepAliveEnabled = keepAliveEnabled,
                keepAliveActive = diagnosticState.keepAliveActive,
                onKeepAliveChange = { enabled -> scope.launch { preferences.setKeepAliveNotificationEnabled(enabled) } },
                onOpenPermission = openPermission,
                onOpenDiagnostics = { onDiagnosticChange(true) },
                listenerConnected = diagnosticState.listenerConnected
            )
        }
    }
    AutoAccountingDiagnosticCenter(
        diagnostics, master, sources.intersect(availablePaymentSources), mode, spec, diagnosticOpen, { onDiagnosticChange(false) }, openPermission,
        feedbackReport, onFeedbackReportChange
    )
}

@Composable
private fun PaymentRecognitionCard(
    master: Boolean,
    noticeOnly: Boolean,
    authorized: Boolean,
    connected: Boolean,
    hasSources: Boolean,
    batteryExempt: Boolean = true,
    onToggle: (Boolean) -> Unit,
    onRequestPermission: () -> Unit
) {
    val needsPermission = master && !authorized
    val disconnected = master && authorized && !connected
    val recognizing = master && authorized && connected && hasSources
    val status = when {
        !master -> "已关闭"
        needsPermission -> "待授权"
        disconnected -> "服务已断开 · 需重启权限"
        !hasSources -> "请选择支付应用"
        !noticeOnly && !batteryExempt -> "识别中 · 建议关闭电池优化"
        else -> "识别中"
    }
    SettingsCard {
        FoldLedgerSelectionRow("支付识别", master, onToggle, horizontalPadding = 0.dp) { title ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BillioFeatureIcon(BillioFeatureGlyph.AUTO_ACCOUNTING, size = 34.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Colors.InkPrimary)
                    Row(
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).background(
                            when {
                                recognizing && (noticeOnly || batteryExempt) -> Colors.IncomeGreen
                                needsPermission || disconnected || (recognizing && !batteryExempt) -> Colors.ConflictBorderAmber
                                else -> Colors.InkMuted
                            }, CircleShape
                        ))
                        Text(status, fontSize = 12.sp, color = Colors.InkSecondary)
                    }
                }
            }
        }
        FoldLedgerBody(
            when {
                noticeOnly && needsPermission -> "通知使用权允许读取设备通知。仅识别所选应用的支付信息。"
                noticeOnly && disconnected -> "通知监听已断连，请重新开启通知使用权。"
                noticeOnly -> "体验版仅识别所选应用的支付通知。"
                needsPermission -> "授权后才读取所选应用的付款结果。"
                disconnected -> "系统清理后台导致无障碍已断连，请先关闭再重新开启无障碍并设置防掉权。"
                !batteryExempt && master -> "已连接；关闭电池优化并开启后台自启动可避免无障碍掉线。"
                else -> "识别付款结果页与支付通知中的金额和商户。"
            },
            secondary = true
        )
        val needsBatteryGuide = !noticeOnly && master && authorized && connected && !batteryExempt
        FoldLedgerDisclosure(needsPermission || disconnected) {
            FoldLedgerPrimaryButton(
                when {
                    disconnected -> "前往修复与防掉权"
                    noticeOnly -> "管理通知使用权"
                    else -> "前往授权"
                },
                onRequestPermission, Modifier.fillMaxWidth()
            )
        }
        FoldLedgerDisclosure(needsBatteryGuide) {
            com.foldledger.app.ui.components.FoldLedgerSecondaryButton(
                "去关闭电池优化与防掉权",
                onRequestPermission,
                Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PaymentModeCard(
    master: Boolean,
    selected: AutoAccountingMode,
    onSelect: (AutoAccountingMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
        Text(
            "记账方式",
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Colors.InkSecondary
        )
        SettingsCard {
            AutoAccountingMode.entries.forEachIndexed { index, mode ->
                if (index > 0) PaymentSettingsDivider(Modifier.padding(start = 12.dp))
                FoldLedgerSelectionRow(
                    label = mode.label,
                    checked = selected == mode,
                    onCheckedChange = { if (it) onSelect(mode) },
                    enabled = master,
                    kind = FoldLedgerSelectionKind.Radio,
                    horizontalPadding = 0.dp
                ) { title ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                        val summary = if (!notificationOnlyBuild) mode.summary else when (mode) {
                            AutoAccountingMode.CONFIRM -> "识别后放入待确认账单，核对后入账"
                            AutoAccountingMode.MANUAL_AMOUNT -> "核对商户，手动填写或修改金额"
                            AutoAccountingMode.SILENT -> "直接入账并发出通知，信息不全时转为待确认"
                        }
                        FoldLedgerBody(summary, secondary = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentPopupCard(
    master: Boolean,
    selected: PaymentPopupStyle,
    onSelect: (PaymentPopupStyle) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
        Text(
            "记账结果弹窗",
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Colors.InkSecondary
        )
        SettingsCard {
            PaymentPopupStyle.entries.forEachIndexed { index, style ->
                if (index > 0) PaymentSettingsDivider(Modifier.padding(start = 12.dp))
                FoldLedgerSelectionRow(
                    label = style.label,
                    checked = selected == style,
                    onCheckedChange = { if (it) onSelect(style) },
                    enabled = master,
                    kind = FoldLedgerSelectionKind.Radio,
                    horizontalPadding = 0.dp
                ) { title ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                        FoldLedgerBody(style.summary, secondary = true)
                    }
                }
            }
            PaymentSettingsDivider(Modifier.padding(start = 4.dp, end = 4.dp))
            FoldLedgerBody(
                "仅影响自动入账后的提示。",
                Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                secondary = true
            )
        }
    }
}

@Composable
private fun PaymentSourcesCard(
    master: Boolean,
    sources: Set<PaymentSource>,
    onToggle: (PaymentSource, Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
        Text(
            "支付应用",
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Colors.InkSecondary
        )
        SettingsCard {
            availablePaymentSources.forEachIndexed { index, source ->
                if (index > 0) PaymentSettingsDivider(Modifier.padding(start = 38.dp))
                val chosen = source in sources
                FoldLedgerSelectionRow(
                    label = source.label,
                    checked = chosen,
                    onCheckedChange = { onToggle(source, it) },
                    enabled = master,
                    horizontalPadding = 0.dp
                ) { title ->
                    val glyph = when (source) {
                        PaymentSource.WECHAT -> BillioFeatureGlyph.WECHAT_PAY
                        PaymentSource.ALIPAY -> BillioFeatureGlyph.ALIPAY_PAY
                        PaymentSource.MERCHANT_APP -> BillioFeatureGlyph.PENDING_INBOX
                        PaymentSource.BANK_CARD, PaymentSource.CREDIT_NOTICE -> BillioFeatureGlyph.ASSET_ACCOUNTS
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        BillioFeatureIcon(glyph = glyph, size = 24.dp)
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentOcrFallbackCard(
    master: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val supported = android.os.Build.VERSION.SDK_INT >= 30
    Column(verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
        Text(
            "识别补救",
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Colors.InkSecondary
        )
        SettingsCard {
            FoldLedgerSelectionRow(
                label = "截图文字识别（本机 OCR）",
                checked = enabled,
                onCheckedChange = onToggle,
                enabled = master && supported,
                horizontalPadding = 0.dp
            ) { title ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BillioFeatureIcon(glyph = BillioFeatureGlyph.DIAGNOSTIC_SCAN, size = 24.dp)
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                }
            }
            PaymentSettingsDivider(Modifier.padding(start = 38.dp))
            FoldLedgerBody(
                if (!supported) "需要 Android 11 或更高版本。"
                else "仅在已适配的微信小程序、钱包或订单页面读不到无障碍文字时，由本机离线识别屏幕文字，结果仍须通过强回执校验。截图不保存、不上传；关闭时不截屏。",
                Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                secondary = true
            )
        }
    }
}

@Composable
private fun PaymentSettingsTools(
    authorized: Boolean,
    master: Boolean,
    keepAliveEnabled: Boolean,
    keepAliveActive: Boolean,
    onKeepAliveChange: (Boolean) -> Unit,
    onOpenPermission: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    listenerConnected: Boolean
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var noticeHelp by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    SettingsCard {
        if (!notificationOnlyBuild) {
            FoldLedgerSelectionRow(
                label = if (keepAliveActive) "防掉权常驻通知 · 运行中" else "防掉权常驻通知",
                checked = keepAliveEnabled,
                onCheckedChange = onKeepAliveChange,
                enabled = master,
                horizontalPadding = 0.dp
            ) { title ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BillioFeatureIcon(glyph = BillioFeatureGlyph.PERMISSION_SHIELD, size = 24.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
                        FoldLedgerBody("低打扰前台守护，减少 OPPO / ColorOS 等清理后台导致掉权。", secondary = true)
                    }
                }
            }
            PaymentSettingsDivider(Modifier.padding(start = 38.dp))
        }
        PaymentSettingsLink("自动记账诊断", BillioFeatureGlyph.DIAGNOSTIC_SCAN, onOpenDiagnostics)
        PaymentSettingsDivider(Modifier.padding(start = 38.dp))
        FoldLedgerSelectionRow(
            if (listenerConnected) "支付通知识别 · 已连接" else "支付通知识别", noticeHelp, { noticeHelp = it },
            kind = FoldLedgerSelectionKind.Disclosure, horizontalPadding = 0.dp
        ) { title ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BillioFeatureIcon(glyph = BillioFeatureGlyph.NOTIFICATIONS, size = 24.dp)
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
            }
        }
        FoldLedgerDisclosure(noticeHelp) {
            Column(Modifier.padding(horizontal = 10.dp)) {
                FoldLedgerBody(
                    "可识别微信、支付宝和银行卡付款，以及支付宝收款、银行卡入账和闲鱼卖出到账。闲鱼通知需勾选「购物、出行与生活服务」。转入和闲鱼款先核对再入账。",
                    secondary = true
                )
                PaymentSettingsLink(if (listenerConnected) "管理通知使用权" else "开启通知使用权", null, {
                    failed = runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }.isFailure
                })
                if (failed) FoldLedgerBody("请在系统设置搜索「通知使用权」并选择本应用。", secondary = true)
            }
        }
        PaymentSettingsDivider(Modifier.padding(start = 38.dp))
        FoldLedgerSelectionRow(
            "权限与后台运行", showHelp, { showHelp = it },
            kind = FoldLedgerSelectionKind.Disclosure, horizontalPadding = 0.dp
        ) { title ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BillioFeatureIcon(glyph = BillioFeatureGlyph.PERMISSION_SHIELD, size = 24.dp)
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
            }
        }
        FoldLedgerDisclosure(showHelp) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 5.dp),
                verticalArrangement = Arrangement.spacedBy(Workspace.ToolbarGap)) {
                if (authorized) {
                    PaymentSettingsLink("系统无障碍设置", null, onOpenPermission)
                }
                PaymentSettingsLink("悬浮通知与提示权限", null, {
                    val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        putExtra(Settings.EXTRA_CHANNEL_ID, com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService.SAVED_HEADS_UP_CHANNEL)
                    }
                    runCatching { context.startActivity(channelIntent) }.onFailure {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            })
                        }
                    }
                })

            }
        }
    }
}

@Composable
internal fun PaymentSettingsLink(
    title: String,
    glyph: BillioFeatureGlyph?,
    onClick: () -> Unit,
    count: Int = 0
) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .foldTactilePress(source)
            .clip(Workspace.ControlShape).foldInteractionLayer(source)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = if (glyph == null) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) { PaymentSettingsLabel(title, glyph) }
        if (count > 0) {
            FoldLedgerStatusPill("$count 笔", FoldLedgerTint.AMBER)
        }
        Icon(previewIcon(PreviewIconKey.CHEVRON_RIGHT), null, Modifier.size(16.dp), tint = Colors.WarmMutedInk)
    }
}

@Composable
private fun PaymentSettingsLabel(title: String, glyph: BillioFeatureGlyph?) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (glyph != null) BillioFeatureIcon(glyph = glyph, size = 24.dp)
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Colors.WarmInk)
    }
}

@Composable
private fun PaymentSettingsDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = Workspace.DividerThickness, color = Colors.WarmLine)
}

private val ReceiptScanIcon by lazy {
    buildUniformVector("payment-receipt-scan") { stroke, width ->
        strokePath(stroke, width) {
            moveTo(8f, 3.5f)
            horizontalLineTo(5f)
            quadTo(3.5f, 3.5f, 3.5f, 5f)
            verticalLineTo(8f)
            moveTo(16f, 3.5f)
            horizontalLineTo(19f)
            quadTo(20.5f, 3.5f, 20.5f, 5f)
            verticalLineTo(8f)
            moveTo(20.5f, 16f)
            verticalLineTo(19f)
            quadTo(20.5f, 20.5f, 19f, 20.5f)
            horizontalLineTo(16f)
            moveTo(8f, 20.5f)
            horizontalLineTo(5f)
            quadTo(3.5f, 20.5f, 3.5f, 19f)
            verticalLineTo(16f)
            moveTo(8.5f, 12.2f)
            lineTo(11f, 14.7f)
            lineTo(15.5f, 10.1f)
        }
    }
}

private val MessageIcon by lazy {
    buildUniformVector("payment-message") { stroke, width ->
        strokePath(stroke, width) {
            moveTo(7.8f, 18.2f)
            lineTo(4.2f, 20f)
            lineTo(5.1f, 16.1f)
            quadTo(3.5f, 14.4f, 3.5f, 12f)
            curveTo(3.5f, 8f, 7.3f, 4.8f, 12f, 4.8f)
            curveTo(16.7f, 4.8f, 20.5f, 8f, 20.5f, 12f)
            curveTo(20.5f, 16f, 16.7f, 19.2f, 12f, 19.2f)
            quadTo(9.6f, 19.2f, 7.8f, 18.2f)
            close()
            moveTo(8.5f, 12f)
            horizontalLineTo(15.5f)
        }
    }
}

@Composable
private fun PaymentPreviews(spec: AdaptiveLayoutSpec, diagnostics: PaymentDiagnostics) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val receipt = remember { AutoAccountingReceipt(0, 2600, "餐饮", "咖啡", "预览 · 街角咖啡", PaymentSource.WECHAT.packageName, "coffee") }
    var show by remember { mutableStateOf("") }
    SettingsCard {
        Text(if (notificationOnlyBuild) "确认与通知预览" else "弹窗预览", color = RedesignTokens.InkPrimary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        listOf("逐笔确认", "手动确认金额", "系统级弹窗", "Billio 卡片").forEach { label ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = RedesignTokens.InkPrimary)
                com.foldledger.app.ui.components.FoldLedgerTextAction("预览", {
                    if (label == "系统级弹窗") scope.launch {
                        val error = PaymentAccessibilityService.postSavedNotification(context, receipt, preview = true)
                        android.widget.Toast.makeText(context, if (error == null) "已发送预览，悬浮显示取决于系统设置" else "预览失败，请检查通知权限与记账结果通知渠道", android.widget.Toast.LENGTH_SHORT).show()
                    } else show = label
                })
            }
        }
    }
    if (show == "Billio 卡片") {
        LaunchedEffect(show) { kotlinx.coroutines.delay(5000); show = "" }
        val topCenter = remember {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: androidx.compose.ui.unit.IntRect,
                    windowSize: androidx.compose.ui.unit.IntSize,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                    popupContentSize: androidx.compose.ui.unit.IntSize
                ) = androidx.compose.ui.unit.IntOffset((windowSize.width - popupContentSize.width) / 2, 0)
            }
        }
        Popup(popupPositionProvider = topCenter, onDismissRequest = { show = "" },
            properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
            SavedReceiptBanner(receipt) { show = "" }
        }
    } else if (show.isNotEmpty()) {
        val repo = (context.applicationContext as com.foldledger.app.FoldLedgerApplication).appContainer.autoAccounting
        val cats by repo.expenseCategories.collectAsStateWithLifecycle(emptyList())
        val trace = remember { DiagnosticTrace(DiagnosticOrigin.POPUP_TEST, System.currentTimeMillis()) }
        val sample = remember {
            val now = System.currentTimeMillis()
            PendingAutoRecordEntity(sourcePackage = receipt.sourcePackage, ruleId = "preview", amountMinor = receipt.amountMinor,
                detectedType = com.foldledger.app.core.model.TransactionType.EXPENSE, merchant = receipt.note, dedupKey = "preview",
                detectedAtEpochMs = now, updatedAtEpochMs = now)
        }
        PaymentConfirmation(sample, cats, repo, spec, diagnostics, trace, test = true, forceAmountInput = show == "手动确认金额") { show = "" }
    }
}
