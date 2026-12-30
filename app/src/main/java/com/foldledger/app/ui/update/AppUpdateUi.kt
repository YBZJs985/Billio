package com.foldledger.app.ui.update

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.*
import androidx.compose.ui.platform.LocalView
import com.foldledger.app.core.designsystem.UpgradeTokens as U
import com.foldledger.app.core.update.*
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.ui.components.BillioActionRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge

internal val LocalAppUpdate = staticCompositionLocalOf<AppUpdateViewModel?> { null }

@Composable
internal fun AppUpdateHost(model: AppUpdateViewModel, content: @Composable () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val externalRequest by model.externalDownload.collectAsStateWithLifecycle()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.permissionReturned()
    }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.installerReturned()
    }
    LaunchedEffect(state) {
        if(model.resumeInstall) (state as? UpdateState.Ready)?.let { model.prepareInstaller(it.apk,installer::launch) }
    }
    LaunchedEffect(externalRequest) {
        val req = externalRequest ?: return@LaunchedEffect
        // Consume immediately before leaving Activity so configuration/fold transitions cannot trigger a second browser launch.
        model.consumeExternalDownload()
        if (!req.clipboardCode.isNullOrBlank()) {
            runCatching {
                hostContext.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("billio-backup-code", req.clipboardCode))
                android.widget.Toast.makeText(
                    hostContext,
                    "已复制蓝奏云密码 ${req.clipboardCode}",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        model.leftForExternal()
        if (runCatching { uriHandler.openUri(req.url) }.isFailure) {
            runCatching {
                android.widget.Toast.makeText(
                    hostContext,
                    "无法打开浏览器，请检查系统浏览器设置",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    CompositionLocalProvider(LocalAppUpdate provides model, content = content)
    val page=state
    val cached=when(page) {
        is UpdateState.Ready -> page.apk
        is UpdateState.Permission -> page.apk
        is UpdateState.InstallRetry -> page.apk
        else -> null
    }
    val release=when(page) {
        is UpdateState.Offer -> page.release
        is UpdateState.Downloading -> page.release
        else -> null
    }
    if(release!=null || cached!=null) {
        val required=release?.required ?: cached!!.required
        val loading=page as? UpdateState.Downloading
        val failed=(page as? UpdateState.Offer)?.failed==true
        val permission=page is UpdateState.Permission
        var route by androidx.compose.runtime.saveable.rememberSaveable(release?.versionCode) { mutableStateOf(DownloadRoute.AUTO) }
        UpgradeCard(release?.versionName ?: cached!!.versionName,release?.sizeBytes ?: cached?.file?.length(),
            release?.notes.orEmpty(),loading,required,failed,permission,cached!=null,
            (page as? UpdateState.InstallRetry)?.message,
            onClose={ if(loading!=null) model.cancelDownload() else model.dismiss() },
            onSkip=model::skip, pageUrl=release?.releasePage,
            backupUrl=release?.backupUrl, backupCode=release?.backupCode,
            mirrorLabel=release?.mirrorSourceLabel() ?: "GH-Proxy",
            deliveryMode=release?.deliveryMode ?: UpdateDeliveryMode.IN_APP_DIRECT,
            onExternalLink=model::leftForExternal,
            beta=release?.channel == UpdateChannel.BETA_PGYER,
            route=route.takeIf { release?.mirrorUrl()!=null }, onRoute={ route=it }) {
            when(page) {
                is UpdateState.Offer -> model.download(page.release, route)
                is UpdateState.Permission -> model.openPermission(page.apk,settings::launch)
                is UpdateState.Ready -> model.prepareInstaller(page.apk,installer::launch)
                is UpdateState.InstallRetry -> model.retryInstall(page.apk)
                else -> Unit
            }
        }
    }
    if(page is UpdateState.Status) {
        val opacity=remember(page){ Animatable(1f) }
        LaunchedEffect(page) {
            kotlinx.coroutines.delay(1800)
            opacity.animateTo(0f,tween(U.duration))
            model.clearStatus(page)
        }
        Popup(alignment=Alignment.BottomCenter) {
            Box(Modifier.padding(bottom=60.dp).graphicsLayer { alpha=opacity.value }
                .background(U.ink,CircleShape).padding(horizontal=18.dp,vertical=11.dp)) {
                Text(page.message,Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=U.paper,fontSize=14.sp)
            }
        }
    }
}

@Composable
internal fun CheckAppUpdateRow() {
    val model=LocalAppUpdate.current ?: return
    val state by model.state.collectAsStateWithLifecycle()
    BillioActionRow(
        title = if (state is UpdateState.Checking) "正在检查更新" else "检查更新",
        onClick = { model.check() },
        enabled = state == UpdateState.Idle || state is UpdateState.Status,
        leading = { FoldLedgerIconBadge(previewIcon(PreviewIconKey.ARROW_UP)) },
        showTopDivider = false
    )
}

private fun mb(n:Long)=String.format(Locale.ROOT,"%.1f",n/1_000_000.0)

@Composable
internal fun UpgradeCard(version:String,size:Long?,notes:String,loading:UpdateState.Downloading?,
    required:Boolean,failed:Boolean,permission:Boolean,installed:Boolean,error:String?,
    onClose:()->Unit,onSkip:()->Unit,pageUrl:String?=null,beta:Boolean=false,
    route:DownloadRoute?=null,onRoute:(DownloadRoute)->Unit={},
    backupUrl:String?=null,backupCode:String?=null,mirrorLabel:String="GH-Proxy",
    deliveryMode:UpdateDeliveryMode=UpdateDeliveryMode.IN_APP_DIRECT,
    onExternalLink:()->Unit={},onPrimary:()->Unit) {
    Dialog(onDismissRequest=onClose,properties=DialogProperties(!required,!required,usePlatformDefaultWidth=false)) {
        val view=LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(.38f) }
        val enter=remember { Animatable(0f) }
        LaunchedEffect(Unit) { enter.animateTo(1f,tween(U.duration,easing=U.ease)) }
        BoxWithConstraints(Modifier.padding(horizontal=24.dp,vertical=12.dp)) {
            val width=if(maxWidth<480.dp) maxWidth else 376.dp
            val height=maxHeight
            Column(Modifier.width(width).graphicsLayer {
                alpha=enter.value
                scaleX=.94f+.06f*enter.value
                scaleY=scaleX
                shape=U.card
                shadowElevation=4.dp.toPx()
            }.background(U.paper,U.card).verticalScroll(rememberScrollState()).padding(24.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(U.tint,CircleShape),contentAlignment=Alignment.Center) {
                        Canvas(Modifier.size(20.dp)) {
                            fun line(x:Float,y:Float,endX:Float,endY:Float)=drawLine(U.ink,
                                Offset(x*this.size.width/24f,y*this.size.height/24f),Offset(endX*this.size.width/24f,endY*this.size.height/24f),
                                1.75.dp.toPx(),StrokeCap.Round)
                            line(12f,17f,12f,4f)
                            line(5f,11f,12f,4f)
                            line(12f,4f,19f,11f)
                            line(5f,21f,19f,21f)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if(!required && !installed && loading==null) Box(
                        Modifier.heightIn(min=44.dp).clickable(onClick=onSkip),contentAlignment=Alignment.Center
                    ) { Text("跳过此版本",color=U.light,fontSize=12.sp) }
                }
                val patch = version == com.foldledger.app.BuildConfig.VERSION_NAME
                Text(if (patch) "发现补丁更新" else "发现新版本",Modifier.padding(top=14.dp),color=U.ink,fontSize=20.sp,fontWeight=FontWeight.Bold)
                Row(Modifier.padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("v$version" + if (beta) " · 内测" else "",Modifier.background(U.tint,CircleShape).padding(horizontal=10.dp,vertical=3.dp),
                        fontSize=13.sp,fontWeight=FontWeight.Bold,color=U.ink)
                    Text((if (patch) "  补丁" else "  当前 v"+com.foldledger.app.BuildConfig.VERSION_NAME)+(size?.let { " · "+mb(it)+" MB" } ?: ""),
                        fontSize=13.sp,color=U.light)
                }
                Box(Modifier.padding(vertical=12.dp).fillMaxWidth().height(.5.dp).background(U.versionLine))
                if(!installed) {
                    val scroll=rememberScrollState()
                    val fade by animateFloatAsState(if(loading==null) 1f else .58f,tween(U.duration),label="notes")
                    Box(Modifier.fillMaxWidth().graphicsLayer { alpha=fade }) {
                        Column(Modifier.heightIn(max=(height-(if (route==null) 310.dp else 366.dp)).coerceIn(80.dp,300.dp)).verticalScroll(scroll),
                            verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            notes.lineSequence().map { it.trim().trimStart('•','-','·',' ') }.filter { it.isNotBlank() }.forEach { item ->
                                Row {
                                    Box(Modifier.padding(top=7.dp,end=8.dp).size(4.dp).background(U.yellow,CircleShape))
                                    Text(buildAnnotatedString {
                                        if(listOf("新增","优化","修复").any(item::startsWith)) {
                                            withStyle(SpanStyle(fontWeight=FontWeight.SemiBold)) { append(item.take(2)) }
                                            append(" ")
                                            append(item.drop(2).trimStart())
                                        } else append(item)
                                    },color=U.body,fontSize=13.sp,lineHeight=18.sp)
                                }
                            }
                        }
                        for(top in listOf(true,false)) if(if(top) scroll.canScrollBackward else scroll.canScrollForward) {
                            val transparent=U.paper.copy(alpha=0f)
                            val fadeBrush=if(top) Brush.verticalGradient(listOf(U.paper,transparent))
                                else Brush.verticalGradient(0f to transparent,.94f to U.paper,1f to U.paper)
                            Box(Modifier.align(if(top) Alignment.TopCenter else Alignment.BottomCenter)
                                .fillMaxWidth().height(if(top) 22.dp else 30.dp).background(fadeBrush))
                        }
                    }
                }
                if (route != null && !installed) {
                    if (loading == null) {
                        val routeLabels = DownloadRoute.entries.map { option ->
                            if (option == DownloadRoute.MIRROR && mirrorLabel == "Cloudflare") "Cloudflare" else option.label
                        }
                        com.foldledger.app.ui.components.FoldLedgerSegmentedPill(
                            routeLabels, route.ordinal,
                            { onRoute(DownloadRoute.entries[it]) }, Modifier.padding(top=12.dp).fillMaxWidth())
                    } else {
                        val line = when (loading.route) {
                            DownloadRoute.AUTO -> "正在选择下载线路"
                            DownloadRoute.MIRROR -> "加速下载 · $mirrorLabel"
                            DownloadRoute.DIRECT -> "GitHub 直连"
                        }
                        Text(line, Modifier.padding(top=12.dp), color=U.light, fontSize=12.sp)
                    }
                }
                if(permission) Text("允许安装未知应用后即可继续",Modifier.fillMaxWidth().border(1.dp,U.rule,U.button).padding(12.dp),
                    color=U.body,fontSize=14.sp)
                if(failed || error!=null) Text("●  "+(error ?: "下载中断，请检查网络后重试"),Modifier.padding(top=if(failed) 20.dp else 8.dp),color=U.red,fontSize=13.sp)
                Spacer(Modifier.height(20.dp))
                val actionFade=remember { Animatable(1f) }
                LaunchedEffect(loading!=null) {
                    if(loading!=null) {
                        actionFade.snapTo(0f)
                        actionFade.animateTo(1f,tween(U.duration,easing=U.ease))
                    }
                }
                if(loading!=null) {
                    DownloadProgress(loading, Modifier.graphicsLayer {
                        alpha=actionFade.value
                        compositingStrategy=CompositingStrategy.ModulateAlpha
                    })
                } else Box(Modifier.fillMaxWidth().height(48.dp).clip(U.button).background(U.yellow).clickable(onClick=onPrimary),contentAlignment=Alignment.Center) {
                    val primaryLabel = when {
                        failed -> "重试下载"
                        permission -> "去开启并安装"
                        installed -> "立即安装"
                        deliveryMode == UpdateDeliveryMode.PGYER_WEB -> "前往高速下载页"
                        deliveryMode == UpdateDeliveryMode.LANZOU_BACKUP ->
                            if (backupCode.isNullOrBlank()) "蓝奏云高速下载" else "蓝奏云高速下载（密码 $backupCode）"
                        else -> "立即更新"
                    }
                    Text(primaryLabel, color=U.ink,fontWeight=FontWeight.Bold,fontSize=16.sp)
                }
                if (backupUrl != null && !installed && loading == null && !(deliveryMode == UpdateDeliveryMode.LANZOU_BACKUP && !failed)) {
                    val handler = androidx.compose.ui.platform.LocalUriHandler.current
                    val context = androidx.compose.ui.platform.LocalContext.current
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(U.button)
                            .border(1.dp, U.rule, U.button)
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                if (!backupCode.isNullOrBlank()) {
                                    runCatching {
                                        context.getSystemService(android.content.ClipboardManager::class.java)
                                            ?.setPrimaryClip(android.content.ClipData.newPlainText("billio-backup-code", backupCode))
                                        android.widget.Toast.makeText(
                                            context,
                                            "已复制蓝奏云密码 $backupCode",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                onExternalLink()
                                if (runCatching { handler.openUri(backupUrl) }.isFailure) {
                                    runCatching {
                                        android.widget.Toast.makeText(
                                            context,
                                            "无法打开浏览器，请检查系统浏览器设置",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val label = if (backupCode.isNullOrBlank()) "蓝奏云备用下载" else "蓝奏云备用下载（密码 $backupCode）"
                        Text(label, color = U.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (failed && pageUrl != null) {
                    val handler = androidx.compose.ui.platform.LocalUriHandler.current
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val pageLabel = if (pageUrl.contains("pgyer.com", ignoreCase = true)) "前往蒲公英网页下载" else "浏览器打开 Release"
                    Text(pageLabel, Modifier.clickable {
                        onExternalLink()
                        if (runCatching { handler.openUri(pageUrl) }.isFailure) {
                            runCatching {
                                android.widget.Toast.makeText(
                                    context,
                                    "无法打开浏览器，请检查系统浏览器设置",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }.padding(12.dp), color=U.ink, fontSize=14.sp)
                }
                if(!required || loading!=null) Box(Modifier.fillMaxWidth().height(40.dp).clickable(onClick=onClose),contentAlignment=Alignment.Center) {
                    Text(if(loading!=null) "取消下载" else if(failed || permission) "取消" else "稍后再说",color=U.muted,fontSize=14.sp)
                }
                Row(Modifier.align(Alignment.CenterHorizontally).padding(top=6.dp),
                    horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(previewIcon(PreviewIconKey.SHIELD),null,Modifier.size(12.dp),tint=U.shield)
                    Text("升级将保留全部本地账本数据",fontSize=11.5.sp,color=U.light)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadProgress(loading: UpdateState.Downloading, modifier: Modifier = Modifier) {
    val percent = loading.progress?.coerceIn(0, 100)
    val fraction by animateFloatAsState((percent ?: 0) / 100f, tween(U.duration), label = "download")
    val amount = mb(loading.bytes) + (loading.total?.let { " / " + mb(it) } ?: "") + "\u00a0MB"
    Column(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(percent?.let { "$it%" } ?: "—", Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                fontFamily = FontFamily.Monospace, color = U.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(amount + " · " + mb(loading.speed) + "\u00a0MB/s", Modifier.align(Alignment.CenterVertically),
                fontSize = 12.sp, color = U.muted)
        }
        Spacer(Modifier.height(9.dp))
        Canvas(Modifier.fillMaxWidth().height(8.dp).progressSemantics(fraction)) {
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(U.track, cornerRadius = radius)
            if (fraction > 0f) drawRoundRect(U.yellow, size = Size(size.width * fraction, size.height), cornerRadius = radius)
        }
    }
}
