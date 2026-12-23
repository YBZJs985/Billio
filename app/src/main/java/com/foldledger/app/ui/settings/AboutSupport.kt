package com.foldledger.app.ui.settings

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.*
import com.foldledger.app.core.designsystem.SupportTokens as Support
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Style
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.R
import com.foldledger.app.core.update.LogoTaps
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Ink
import com.foldledger.app.ui.update.LocalAppUpdate
import kotlinx.coroutines.*



@Composable
internal fun AboutLogo() {
    val model = LocalAppUpdate.current
    val enabled = model?.beta?.collectAsStateWithLifecycle()?.value == true
    val taps = remember(enabled) { LogoTaps() }
    var open by remember(enabled) { mutableStateOf(false) }
    Image(painterResource(R.drawable.ic_app_logo), "Billio", Modifier.size(68.dp)
        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = model != null && !enabled) {
            if (taps.tap(SystemClock.elapsedRealtime())) {
                model?.resetError()
                open = true
            }
        })
    if (open && model != null) {
        var password by remember { mutableStateOf("") }
        val busy by model.busy.collectAsStateWithLifecycle()
        val error by model.validationError.collectAsStateWithLifecycle()
        FoldLedgerFormSheetOrDialog(
            title = "内测口令", confirmText = if (busy) "验证中…" else "验证",
            confirmEnabled = password.isNotBlank() && !busy,
            onConfirm = { model.switchChannel(password) }, onDismiss = { if (!busy) open = false }
        ) {
            BasicTextField(value = password, onValueChange = {
                password = it.take(128)
                model.resetError()
            }, enabled = !busy, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                textStyle = TextStyle(color = Ink.InkPrimary, fontSize = 16.sp),
                cursorBrush = SolidColor(Ink.InkPrimary),
                modifier = Modifier.fillMaxWidth().softGlass(Style.ControlShape).padding(16.dp),
                decorationBox = { field ->
                    Box {
                        if (password.isEmpty()) Text("输入口令", color = Ink.InkSecondary)
                        field()
                    }
                })
            error?.let { Text(it, color = com.foldledger.app.core.designsystem.FoldLedgerColors.WarmDangerInk, fontSize = 13.sp) }
        }
    }
}

@Composable
internal fun BetaRow() {
    val model = LocalAppUpdate.current ?: return
    val enabled by model.beta.collectAsStateWithLifecycle()
    AnimatedVisibility(enabled) {
        BillioActionRow("内测更新", { model.switchChannel(null) },
            subtitle = "当前优先从蒲公英内测通道获取更新",
            trailing = { BillioSwitch(enabled) }, showChevron = false)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SupportAuthor(compact: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(Support.reveal, easing = FoldLedgerMotion.StandardEasing), label = "support")
    val reveal = remember { BringIntoViewRequester() }
    val bottomBar = LocalFLBottomBarHeight.current
    val bottomInset = with(LocalDensity.current) { (bottomBar + 20.dp).toPx() }
    var contentHeight by remember { mutableIntStateOf(0) }
    SettingsCard(Modifier.padding(top = 12.dp).softGlass(Style.SettingsShape).animateContentSize(tween(Support.reveal, easing = FoldLedgerMotion.StandardEasing))) {
        BillioActionRow("支持一下作者", { expanded = !expanded },
            subtitle = "本地优先，无广告。谢谢你的喜欢",
            leading = { FoldLedgerIconBadge(previewIcon(PreviewIconKey.COFFEE)) },
            trailing = { Icon(previewIcon(PreviewIconKey.CHEVRON_DOWN), null,
                Modifier.size(16.dp).rotate(angle), tint = Ink.InkSecondary) },
            showChevron = false, showTopDivider = false)
        AnimatedVisibility(expanded, enter = fadeIn(tween(Support.fade, Support.fadeDelay)), exit = fadeOut(tween(Support.exit))) {
            val methods = listOf("微信", "支付宝")
            Column(Modifier.fillMaxWidth().bringIntoViewRequester(reveal).onSizeChanged { contentHeight = it.height },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (compact) {
                    FoldLedgerSegmentedPill(methods, selected, { selected = it }, Modifier.widthIn(max = 260.dp), liquid = true)
                    PaymentCode(selected, methods[selected])
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        methods.forEachIndexed { i, name -> PaymentCode(i, name, Modifier.weight(1f)) }
                    }
                }
            }
            LaunchedEffect(expanded, compact, contentHeight, bottomInset) {
                if (!expanded || contentHeight == 0) return@LaunchedEffect
                delay(360)
                // The floating navigation bar overlays the scroll viewport.
                val bottom = contentHeight.toFloat()
                reveal.bringIntoView(Rect(0f, bottom - 1f, 1f, bottom + bottomInset))
            }
        }
    }
}

@Composable
private fun PaymentCode(index: Int, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resource = if (index == 0) R.drawable.donate_qr_wechat else R.drawable.donate_qr_alipay
    var saving by remember { mutableStateOf(false) }
    fun save(uri: android.net.Uri? = null) {
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { saveCode(context, resource, name, uri) }.isSuccess }
            saving = false
            Toast.makeText(context, if (ok) "已保存，可在${name}扫一扫中选取" else "保存失败，请重试", Toast.LENGTH_SHORT).show()
        }
    }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) {
        if (it != null) save(it)
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(resource), "$name 收款码",
            Modifier.widthIn(max = 212.dp).fillMaxWidth().aspectRatio(1f)
                .border(Style.DividerThickness, com.foldledger.app.core.designsystem.FoldLedgerColors.WarmLine, Style.SettingsShape)
                .clip(Style.SettingsShape))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).background(if (index == 0) Support.wechat else Support.alipay,
                androidx.compose.foundation.shape.CircleShape))
            Text(name, color = Ink.InkPrimary, fontSize = 14.sp)
        }
        FoldLedgerSecondaryButton("保存收款码到相册", {
            if (Build.VERSION.SDK_INT >= 29) save() else legacy.launch("Billio-$name.png")
        }, Modifier.widthIn(max = 212.dp), enabled = !saving)
    }
}

private fun saveCode(context: Context, resource: Int, name: String, target: android.net.Uri?) {
    val resolver = context.contentResolver
    val uri = target ?: resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "Billio-$name-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Billio")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }) ?: error("No media destination")
    try {
        checkNotNull(resolver.openOutputStream(uri)).use { output ->
            context.resources.openRawResource(resource).use { it.copyTo(output) }
        }
        if (target == null) check(resolver.update(uri, ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }, null, null) == 1)
    } catch (e: Exception) {
        if (target == null) resolver.delete(uri, null, null)
        throw e
    }
}
