package com.foldledger.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.designsystem.AiPalette as Palette
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.*
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Colors
import java.util.Locale

private fun mb(bytes:Long)=String.format(Locale.ROOT,"%.1f MB",bytes/1_000_000.0)

@Composable
internal fun ModelPanel(manager:LocalModelManager,expanded:Boolean,toggle:()->Unit,busy:Boolean,
                        activate:(ModelSpec)->Unit) {
    val context=LocalContext.current
    val states by manager.states.collectAsState()
    val selected by manager.selected.collectAsState()
    var pending by remember { mutableStateOf<ModelSpec?>(null) }
    var deleting by remember { mutableStateOf<ModelSpec?>(null) }
    var metered by remember { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf("") }
    var mirror by remember { mutableStateOf("") }
    var showMirror by remember { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val spec=modelCatalog.firstOrNull { it.id==importing }
        if(uri!=null && spec!=null) manager.import(spec,uri)
    }
    LaunchedEffect(expanded) { if(expanded) manager.refresh() }
    Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal=18.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(onClick=toggle),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(previewIcon(PreviewIconKey.SHIELD),null,Modifier.size(18.dp),tint=Palette.ink)
            Text("端侧模型包",Modifier.weight(1f),fontWeight=FontWeight.SemiBold,fontSize=15.sp,color=Palette.ink)
            Text(if(expanded) "收起" else (modelCatalog.find { it.id==selected }?.label ?: "展开")+"  ›",
                color=Palette.secondary,fontSize=13.sp)
        }
        if(expanded) {
            val transferring=states.values.any { it.busy }
            if(!manager.available) Text(manager.unavailableReason,color=Palette.secondary,fontSize=13.sp)
            for(m in modelCatalog) key(m.id) {
                DividerLine()
                val state=states[m.id] ?: ModelState()
                val current=m.id==selected
                val enabled=!busy && !transferring && states.containsKey(m.id)
                Column(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(m.label,Modifier.weight(1f),fontSize=16.sp,fontWeight=FontWeight.Bold,color=Palette.ink)
                        if(state.ready) Box(Modifier.size(7.dp).background(if(current) Palette.yellow else Colors.IncomeGreen,CircleShape))
                        Text(if(!state.ready) mb(m.size) else if(current) "当前模型" else "就绪",fontSize=13.sp,color=Palette.secondary)
                    }
                    Text(if(state.ready) "占用 "+mb(state.used)+" · 含缓存 "+mb(state.cache) else m.hint,
                        fontSize=13.sp,color=Palette.secondary)
                    if(state.message.isNotEmpty()) Text(state.message,fontSize=13.sp,color=Palette.secondary)
                    if(!state.ready && (state.busy || state.bytes>0)) {
                        Box(Modifier.fillMaxWidth().height(3.dp).background(Palette.line)) {
                            Box(Modifier.fillMaxWidth((state.bytes.toFloat()/m.size).coerceIn(0f,1f)).fillMaxHeight().background(Palette.yellow))
                        }
                        Text(mb(state.bytes)+" / "+mb(m.size)+(if(state.busy) " · "+mb(state.speed)+"/s" else " · 已暂停"),
                            fontSize=12.sp,color=Palette.label)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        when {
                            state.busy -> {
                                if(!state.importing) Action("暂停",Modifier.weight(1f),false,true) { manager.pause() }
                                Action("取消",Modifier.weight(1f),false,true) { deleting=m }
                            }
                            state.ready -> {
                                if(!current) Action("设为当前",Modifier.weight(1f),true,enabled && manager.available) { activate(m) }
                                Action("删除模型",Modifier.weight(1f),false,enabled) { deleting=m }
                            }
                            else -> {
                                Action(if(state.bytes>0) "继续下载" else if(state.message.isNotBlank()) "重试" else "下载",
                                    Modifier.weight(1f),true,enabled && manager.available) {
                                    metered=unmeteredWifi(context)==null
                                    pending=m
                                }
                                if(state.bytes>0) Action("取消下载",Modifier.weight(1f),false,enabled) { deleting=m }
                                else Action("导入本地文件",Modifier.weight(1f),false,enabled && manager.available) {
                                    importing=m.id
                                    picker.launch(arrayOf("*/*"))
                                }
                            }
                        }
                    }
                }
            }
            DividerLine()
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable { showMirror=!showMirror },
                verticalAlignment=Alignment.CenterVertically) {
                Text("自定义镜像 / 直链",Modifier.weight(1f),color=Palette.ink,fontSize=14.sp)
                Text(if(showMirror) "收起" else "展开  ›",fontSize=13.sp,color=Palette.label)
            }
            if(showMirror) {
                Parameter(true,"HTTPS 直链",mirror,"留空自动切换下载源",!transferring,KeyboardType.Uri,
                    onChange={ mirror=it.trim() })
                Text("镜像需与对应模型的 INT4 文件一致。也可用 adb push 将文件放进 /sdcard/Download/，再从下载目录导入。",
                    fontSize=12.sp,lineHeight=18.sp,color=Palette.label)
                modelCatalog.forEach { Text(it.filename,color=Palette.secondary,fontSize=11.sp) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    pending?.let { m ->
        val remaining=mb(m.size-(states[m.id]?.bytes ?: 0))
        FoldLedgerConfirmDialog(
            title=if(metered) "当前可能使用移动流量" else "通过 Wi-Fi 下载？",
            message=m.label+" 还需下载 "+remaining+"，建议预留 "+mb(2*m.size)+"。切到后台会暂停。",
            confirmText=if(metered) "仍要下载" else "下载",onDismiss={ pending=null },
            onConfirm={
                if(!metered && unmeteredWifi(context)==null) metered=true
                else { pending=null; manager.download(m,mirror,metered) }
            })
    }
    deleting?.let { m ->
        val info=states[m.id] ?: ModelState()
        FoldLedgerDangerDialog(
            title=if(info.ready) "删除 "+m.label+"？" else "取消传输并清除文件？",
            message="将清除文件和编译缓存，释放 "+mb(info.used)+"。"+
                if(m.id==selected) "当前生成会停止，切回仅本地规则。" else "不影响账单和会话。",
            confirmText="确认删除",onDismiss={ deleting=null },onConfirm={ deleting=null; manager.remove(m) })
    }
}
