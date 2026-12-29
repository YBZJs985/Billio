package com.foldledger.app.ui.settings
import com.foldledger.app.ui.components.focusBackdrop

import com.foldledger.app.core.designsystem.GlassPalette
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.ai.*
import com.foldledger.app.core.designsystem.AiPalette as Palette
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.settingsSurface
import com.foldledger.app.ui.components.BillioSwitch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import com.foldledger.app.ui.designpreview.*
import com.foldledger.app.ui.designpreview.redesign.RedesignTokens as Colors
import kotlinx.coroutines.*

private val eye by lazy {
    buildUniformVector("show_key") { stroke, width ->
        strokePath(stroke, width) {
            moveTo(2f, 12f)
            curveTo(7f, 3f, 17f, 3f, 22f, 12f)
            curveTo(17f, 21f, 7f, 21f, 2f, 12f)
            close()
            moveTo(15f, 12f)
            curveTo(15f, 16f, 9f, 16f, 9f, 12f)
            curveTo(9f, 8f, 15f, 8f, 15f, 12f)
        }
    }
}

private class ProfileEdit(val source:CloudModelProfile?,val copy:Boolean=false) {
    val initial=when {
        source==null -> CloudModelProfile()
        copy -> source.copy(id=java.util.UUID.randomUUID().toString(),displayName=source.displayName+" 副本")
        else -> source
    }
}

internal enum class AiSettingsMode(val label: String) {
    RULES("仅本地规则"), DEVICE("端侧离线模型"), CLOUD("云端 API")
}

internal fun activeAiMode(device: String?, auto: Boolean) = when {
    device != null -> AiSettingsMode.DEVICE
    auto -> AiSettingsMode.CLOUD
    else -> AiSettingsMode.RULES
}

@Composable
internal fun AiPane(modifier: Modifier = Modifier, compact: Boolean = false) {
    val container = (LocalContext.current.applicationContext as FoldLedgerApplication).appContainer
    val vault = container.aiVault
    val manager = container.localModels
    val device by manager.selected.collectAsState()
    var focused by rememberSaveable { mutableStateOf<AiSettingsMode?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(manager) { manager.refresh() }
    val lastRequest by container.billioAi.lastRequest.collectAsState()
    var list by remember { mutableStateOf(ProfileList()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProfileEdit?>(null) }
    var menu by remember { mutableStateOf<CloudModelProfile?>(null) }
    var deleting by remember { mutableStateOf<CloudModelProfile?>(null) }
    val scope=rememberCoroutineScope()
    LaunchedEffect(vault) {
        try { list=withContext(Dispatchers.IO) { vault.profiles() } }
        catch(e:Clarify) { status=e.reason }
        finally { loaded = true }
    }
    fun perform(message:String, task:suspend ()->ProfileList) {
        if(busy) return
        busy=true
        scope.launch {
            try {
                list=withContext(Dispatchers.IO) { task() }
                status=message
            } catch(e:Clarify) { status=e.reason }
            finally { busy=false }
        }
    }
    fun choose(model:ModelSpec?,cloud:Boolean) {
        if(cloud && list.active==null) { status="请先添加云端配置。"; return }
        val previous=modelCatalog.find { it.id==device }
        perform("") {
            manager.select(model)
            try { vault.automatic(cloud) }
            catch(e:Clarify) { manager.select(previous); throw e }
        }
    }
    fun activate(p:CloudModelProfile) = perform("已切换到「"+p.displayName+"」") { vault.select(p.id) }

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 504.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!loaded) return@Column
            val mode = focused ?: activeAiMode(device, list.auto)
            BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                val narrow = maxWidth < with(androidx.compose.ui.platform.LocalDensity.current) { 270.sp.toDp() }
                FoldLedgerSegmentedPill(
                    if (narrow) listOf("本地规则", "端侧模型", "云端 API") else AiSettingsMode.entries.map { it.label },
                    mode.ordinal, { index ->
                        if (!busy) {
                            val next = AiSettingsMode.entries[index]
                            focused = next
                            when (next) {
                                AiSettingsMode.RULES -> {
                                    focused = null
                                    if (device != null || list.auto) choose(null, false)
                                }
                                AiSettingsMode.DEVICE -> expanded = true
                                AiSettingsMode.CLOUD -> Unit // Browsing the vault never enables paid requests.
                            }
                        }
                    }, Modifier.fillMaxWidth().testTag("ai_mode"), height = 44.dp,
                    selectedWeight = FontWeight.Bold, liquid = true
                )
            }
            when (mode) {
                AiSettingsMode.RULES -> {
                    Column(Modifier.fillMaxWidth().settingsSurface().padding(18.dp).testTag("ai_rules"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("本地规则 · 离线运行", color = Palette.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("支持闪电记账、撤销和常规查账。全程在本机处理，不消耗流量。",
                            color = Palette.secondary, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                    Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal = 18.dp).testTag("ai_samples")) {
                        SampleDiagnostics(container.offlineSamples)
                    }
                    Text("需要自然对话时，可切换至端侧模型或云端 API。", color = Palette.secondary, fontSize = 12.sp)
                }
                AiSettingsMode.DEVICE -> {
                    ModelPanel(manager, expanded, { expanded = !expanded }, busy) { choose(it, false) }
                    Text(when {
                        device != null -> "端侧对话在本机完成，不上传账本，不消耗 API 费用。"
                        list.auto -> "当前使用云端模型。将已就绪的端侧模型设为当前后，对话将在本机处理。"
                        else -> "当前使用本地规则。将已就绪的模型设为当前后，可离线对话。"
                    }, color = Palette.secondary, fontSize = 13.sp, lineHeight = 19.sp)
                }
                AiSettingsMode.CLOUD -> {
                    Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal=18.dp)) {
                        Text("已保存的云端模型",Modifier.padding(vertical=16.dp),color=Palette.ink,fontSize=16.sp,fontWeight=FontWeight.Bold)
                        if(list.rows.isEmpty()) Text("暂未保存云端模型",Modifier.padding(bottom=16.dp),color=Palette.label,fontSize=14.sp)
                        list.rows.forEach { p ->
                            DividerLine()
                            Row(Modifier.fillMaxWidth().clickable(enabled=!busy){ activate(p) }.padding(vertical=12.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                val selected=list.activeProfileId==p.id
                                Box(Modifier.size(22.dp).background(if(selected) Palette.yellow else Colors.SheetSurface,CircleShape)
                                    .border(1.dp,if(selected) Palette.yellow else Palette.outline,CircleShape)
                                    .semantics { this.selected=selected },contentAlignment=Alignment.Center) {
                                    if(selected) Icon(previewIcon(PreviewIconKey.CHECK),"当前使用",Modifier.size(16.dp),tint=Palette.ball)
                                }
                                Column(Modifier.weight(1f).padding(start=12.dp)) {
                                    Text(p.displayName,color=Palette.ink,fontWeight=FontWeight.Bold,fontSize=15.sp,maxLines=1,
                                        overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(p.modelName+" · "+p.host,Modifier.padding(top=4.dp),color=Palette.secondary,fontSize=12.sp,maxLines=2,
                                        overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                Text("···",Modifier.size(44.dp).clickable(enabled=!busy){ menu=p }
                                    .semantics { contentDescription=p.displayName+"更多操作" }.wrapContentSize(),
                                    color=Palette.ink,fontWeight=FontWeight.Bold,fontSize=22.sp)
                            }
                        }
                        DividerLine()
                        Action("＋ 添加新配置", Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            primary = false, enabled = !busy) { editing = ProfileEdit(null) }
                    }
                    Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal=18.dp)) {
                        ModeToggle("自动使用云端模型", list.auto, !busy && list.active != null) { choose(null,it) }
                        if (!list.auto) Text("当前使用" + if (device == null) "本地规则" else "端侧离线模型",
                            Modifier.padding(bottom = 12.dp), color = Palette.secondary, fontSize = 13.sp)
                    }
                    Column(Modifier.fillMaxWidth().settingsSurface().padding(horizontal = 18.dp)) {
                        list.active?.let {
                            Text("当前云端配置  "+it.displayName+" · "+it.modelName,Modifier.padding(top=12.dp),
                                color=Palette.ink,fontSize=13.sp)
                        }
                        Text("云端模式下，明确的数字记账和撤销在本机处理。云端接收当句、上次云端查询条件和工具汇总，每次查询最多附 30 笔命中明细（日期、分类、商户、手机型号、金额和净额）。",
                            Modifier.padding(vertical = 12.dp), color = Palette.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                        if (lastRequest.isNotEmpty()) {
                            DividerLine()
                            Text("最近一次请求", Modifier.padding(top = 12.dp), color = Palette.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(lastRequest, Modifier.padding(top = 4.dp, bottom = 12.dp), color = Palette.secondary, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    }
                    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(previewIcon(PreviewIconKey.SHIELD), null, Modifier.padding(top = 1.dp).size(15.dp), tint = Palette.label)
                        Text("完整账本留在本机。云端调用可能计费，关闭后可离线使用。",
                            color = Palette.label, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
    if(status.isNotEmpty()) {
        LaunchedEffect(status) { delay(2000);status="" }
        androidx.compose.ui.window.Popup(alignment=Alignment.BottomCenter) {
            Text(status,Modifier.padding(bottom=50.dp).background(Palette.ball,CircleShape).padding(horizontal=18.dp,vertical=10.dp),
                color=Palette.thumb,fontSize=13.sp)
        }
    }
    menu?.let { p ->
        androidx.compose.ui.window.Dialog(onDismissRequest={menu=null}) {
            Column(Modifier.widthIn(max=320.dp).fillMaxWidth().settingsSurface().padding(horizontal=20.dp)) {
                listOf("设为当前","编辑","复制一份","删除").forEachIndexed { index,title ->
                    if(index!=0) DividerLine()
                    Text(title,Modifier.fillMaxWidth().clickable {
                        menu=null
                        when(index) {
                            0 -> activate(p)
                            1 -> editing=ProfileEdit(p)
                            2 -> editing=ProfileEdit(p,true)
                            else -> deleting=p
                        }
                    }.padding(vertical=16.dp),fontSize=16.sp,color=if(index==3) Colors.DangerRed else Palette.ink)
                }
            }
        }
    }
    editing?.let { edit ->
        ProfileEditor(edit,vault,deleting!=null,{editing=null},{deleting=it}) { list=it;editing=null;status="配置已加密保存" }
    }
    deleting?.let { p ->
        val next=list.rows.firstOrNull { it.id!=p.id }
        val detail=if(list.activeProfileId!=p.id) "" else if(next!=null) "将切换到「"+next.displayName+"」。"
            else if(device==null) "将使用本地规则。" else "端侧模型继续使用。"
        com.foldledger.app.ui.components.FoldLedgerDangerDialog(title="删除「"+p.displayName+"」？",
            message="此配置和密钥将从本机移除。"+detail,confirmText="确认删除",onDismiss={deleting=null},onConfirm={
                deleting=null
                editing=null
                perform("已删除配置") { vault.delete(p.id) }
            })
    }
}

@Composable
private fun ModeToggle(label:String,value:Boolean,enabled:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).toggleable(value,enabled,Role.Switch,change),
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),color=Palette.ink,fontSize=14.sp)
        BillioSwitch(value, enabled = enabled)
    }
}

@Composable
private fun ProfileEditor(edit:ProfileEdit,vault:AiVault,dimmed:Boolean,close:()->Unit,delete:(CloudModelProfile)->Unit,saved:(ProfileList)->Unit) {
    var p by remember(edit) { mutableStateOf(edit.initial) }
    var key by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    val existing=edit.source?.takeUnless { edit.copy }
    val reuse=edit.source?.takeIf { it.baseUrl.trimEnd('/')==p.baseUrl.trimEnd('/') }
    fun submit(test:Boolean) {
        if(busy) return
        busy=true
        visible=false
        feedback=""
        scope.launch {
            try {
                if(test) {
                    val ms=withContext(Dispatchers.IO) { ToolGateway().test(vault.draft(p,key,reuse?.id)) }
                    feedback="连接成功 · $ms ms"
                } else saved(withContext(Dispatchers.IO) { vault.saveProfile(p,key,reuse?.id) })
            } catch(e:Clarify) { feedback=e.reason }
            finally { busy=false }
        }
    }
    LaunchedEffect(p,key) { feedback="" }
    androidx.compose.ui.window.Dialog(onDismissRequest={if(!busy) close()},
        properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,
            securePolicy=androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        Box(Modifier.padding(12.dp).widthIn(max=460.dp).fillMaxWidth().focusBackdrop(dimmed).settingsSurface()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(existing!=null) "编辑配置" else "添加新配置",Modifier.weight(1f),fontWeight=FontWeight.Bold,color=Palette.ink,fontSize=18.sp)
                    FieldIcon(previewIcon(PreviewIconKey.CLOSE),"关闭",!busy,close)
                }
                FoldLedgerSegmentedPill(ProviderPreset.entries.map { it.title },p.providerPreset.ordinal,{ i ->
                    val preset=ProviderPreset.entries[i]
                    if(!busy && preset!=p.providerPreset) {
                        visible=false
                        key=""
                        p=p.copy(providerPreset=preset,baseUrl=preset.url,modelName=preset.model,disableThinking=true)
                    }
                },Modifier.fillMaxWidth(),height=44.dp,selectedWeight=FontWeight.Bold)
                Parameter(true,"配置名称",p.displayName,"留空自动命名",!busy,KeyboardType.Text,onChange={ p=p.copy(displayName=it.take(64)) })
                DividerLine()
                Parameter(true,"Base URL",p.baseUrl,"https://…/v1",!busy,KeyboardType.Uri,onChange={
                    if(it.trim().trimEnd('/')!=p.baseUrl.trimEnd('/')) { key="";visible=false }
                    p=p.copy(baseUrl=it.trim())
                })
                DividerLine()
                Parameter(true,"API Key",key,if(reuse!=null) "留空保留原密钥" else "输入密钥",!busy,KeyboardType.Password,masked=!visible,
                    onChange={key=it.trim();if(key.isEmpty()) visible=false}) {
                    FieldIcon(if(visible) previewIcon(PreviewIconKey.EYE_OFF) else eye,if(visible) "隐藏密钥" else "显示密钥",!busy && key.isNotEmpty()) {visible=!visible}
                }
                DividerLine()
                Parameter(true,"模型名称",p.modelName,"输入模型名称",!busy,KeyboardType.Ascii,onChange={p=p.copy(modelName=it.trim())}) { focused ->
                    if(focused && p.modelName.isNotEmpty()) FieldIcon(previewIcon(PreviewIconKey.CLOSE),"清除模型名称",!busy) {p=p.copy(modelName="")}
                }
                DividerLine()
                ModeToggle("关闭思考模式（更快更省）",p.disableThinking,!busy) {p=p.copy(disableThinking=it)}
                if(feedback.isNotEmpty()) Text(feedback,Modifier.padding(vertical=8.dp),color=Palette.secondary,fontSize=13.sp)
                Row(Modifier.padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Action("测试连接",Modifier.weight(1f),false,!busy) {submit(true)}
                    Action("保存配置",Modifier.weight(1f),true,!busy) {submit(false)}
                }
                if(existing!=null) Row(Modifier.align(Alignment.CenterHorizontally).clickable(enabled=!busy) {delete(existing)}
                    .padding(top=20.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(previewIcon(PreviewIconKey.TRASH),null,Modifier.size(16.dp),tint=Palette.label)
                    Text("删除此配置",Modifier.padding(start=6.dp),color=Palette.secondary,fontSize=13.sp)
                }
            }
        }
    }
}

@Composable
internal fun Parameter(
    compact: Boolean, label: String, value: String, hint: String, enabled: Boolean, type: KeyboardType,
    readOnly: Boolean = false, masked: Boolean = false, onChange: (String) -> Unit,
    trailing: @Composable (Boolean) -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 62.dp else 78.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = if (compact) 8.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)) {
            Text(label, fontSize = 12.sp, lineHeight = 16.sp, color = Palette.label)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
                enabled = enabled, readOnly = readOnly, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
                visualTransformation = if (masked || type==KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(color = Palette.ink, fontSize = 16.sp, lineHeight = 23.sp),
                cursorBrush = SolidColor(Palette.ink),
                decorationBox = { input ->
                    Box {
                        if (value.isEmpty()) Text(hint, fontSize = 15.sp, color = Palette.label)
                        if(type==KeyboardType.Password && !masked) Text(value,color=Palette.ink,fontSize=16.sp)
                        Box(Modifier.graphicsLayer { if(type==KeyboardType.Password && !masked) alpha=0f }) { input() }
                    }
                }
            )
        }
        trailing(focused)
    }
}

@Composable
internal fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(com.foldledger.app.core.designsystem.GlassPalette.hairline))
}

@Composable
private fun FieldIcon(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(21.dp), tint = Palette.label)
    }
}

@Composable
internal fun Action(text: String, modifier: Modifier, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    if (primary) {
        FoldLedgerPrimaryButton(text, onClick, modifier, enabled, height = 46.dp, cornerRadius = 14.dp)
        return
    }
    val shape = Workspace.ChoiceShape
    Box(modifier.heightIn(min = 46.dp).clip(shape)
        .background(GlassPalette.chip)
        .border(Workspace.Hairline, GlassPalette.hairline, shape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) Palette.ink else Palette.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
internal fun SampleDiagnostics(queue:DistillationQueue) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var state by remember(queue) { mutableStateOf<SampleState?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }
    var clearing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    suspend fun refresh(action:()->SampleState) {
        busy=true
        try {
            state=withContext(Dispatchers.IO) { action() }
            selected=-1
            feedback=""
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { feedback="样本读取或保存失败，请重新打开。" }
        finally { busy=false }
    }
    LaunchedEffect(queue) { refresh(queue::read) }
    val preview=state
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable {
        expanded=!expanded
        if (expanded) scope.launch { refresh(queue::read) }
    },verticalAlignment=Alignment.CenterVertically) {
        Text("离线样本诊断与导出",Modifier.weight(1f),color=Palette.ink,fontSize=14.sp)
        Text(if (expanded) "收起" else (preview?.rows?.size?.toString() ?: "—")+" 条  ›",
            color=Palette.secondary,fontSize=13.sp)
    }
    if (expanded && preview!=null) {
        DividerLine()
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(preview.enabled,enabled=!busy,role=Role.Switch) {
            scope.launch { refresh { queue.enabled(it) } }
        },verticalAlignment=Alignment.CenterVertically) {
            Text("记录脱敏样本", Modifier.weight(1f),color=Palette.ink,fontSize=14.sp)
            BillioSwitch(preview.enabled, enabled = !busy)
        }
        Text("JSONL 预览 · "+preview.rows.size+" / 200",color=Palette.secondary,fontSize=12.sp)
        if (preview.rows.isNotEmpty()) {
            Text("点选样本可校正意图",color=Palette.label,fontSize=12.sp)
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max=220.dp)) {
                items(preview.rows.size) { index ->
                    val row=preview.rows[index]
                    DividerLine()
                    Text(row.line(),Modifier.fillMaxWidth().clickable { selected=if (selected==index) -1 else index }
                        .padding(vertical=10.dp),color=Palette.ink,fontSize=12.sp,lineHeight=17.sp)
                    if (selected==index) {
                        val labels=listOf("记账","查账","往来或订阅","闲聊","未知")
                        for (label in IntentClass.entries) {
                            Text(labels[label.ordinal]+if (row.label==label) " ✓" else "",
                                Modifier.fillMaxWidth().clickable(enabled=!busy) {
                                    scope.launch { refresh { queue.review(index,row,label) } }
                                }.padding(vertical=14.dp),color=Palette.ink,fontSize=14.sp)
                        }
                    }
                }
            }
            DividerLine()
            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Action("复制 JSONL",Modifier.weight(1f),false,!busy) {
                    feedback=try {
                        val clip=android.content.ClipData.newPlainText("Billio",preview.preview())
                        clip.description.extras=android.os.PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE",true)
                        }
                        context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                        "已复制脱敏样本"
                    } catch(_:RuntimeException) { "复制失败，请重试。" }
                }
                Action("清空",Modifier.weight(1f),false,!busy) { clearing=true }
            }
        } else Spacer(Modifier.height(12.dp))
    }
    if (feedback.isNotEmpty()) Text(feedback,Modifier.padding(bottom=10.dp).semantics { liveRegion=LiveRegionMode.Polite },
        color=Palette.secondary,fontSize=12.sp)
    if (clearing) com.foldledger.app.ui.components.FoldLedgerDangerDialog(
        title="清空离线样本？",message="本机保存的脱敏样本将永久删除，不影响账单和聊天记录。",
        confirmText="确认清空",onDismiss={ clearing=false },onConfirm={
            clearing=false
            scope.launch { refresh(queue::clear) }
        })
}
