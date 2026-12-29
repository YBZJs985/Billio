package com.foldledger.app.ui.ledger
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.*
import com.foldledger.app.core.designsystem.FoldLedgerColors as Ink
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as W
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.subscriptions.decodeLocalBitmap
import kotlinx.coroutines.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.IconPicker(
    current: DisplayIcon?, merchant: String?, note: String, remembered: String? = null,
    showHeader: Boolean = true, close: () -> Unit, apply: suspend (IconChoice) -> Unit
) {
    val app = iconContainer() ?: return
    val store = app.billIcons
    val resolver = LocalContext.current.contentResolver
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val keywords = remember(merchant, note) { TransactionIconMatcher.keywords(merchant, note) }
    var rememberFor by rememberSaveable { mutableStateOf(remembered?.takeIf { it in keywords }) }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(current?.type) }
    var value by rememberSaveable { mutableStateOf(current?.value) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf(emptyList<String>()) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val chosen = DisplayIcon.from(type, value)
    val grid = rememberLazyGridState()
    fun select(icon: DisplayIcon?) {
        type = icon?.type
        value = icon?.value
        if (icon == null) { rememberFor = null }
        error = null
        focus.clearFocus()
    }
    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "操作失败，请重试或更换图片" }
            finally { busy = false }
        }
    }
    LaunchedEffect(store) { files = withContext(Dispatchers.IO) { store.list() } }
    LaunchedEffect(query) { grid.scrollToItem(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) perform {
            val name = withContext(Dispatchers.IO) {
                store.save(requireNotNull(decodeLocalBitmap(resolver, uri)))
            }
            files = withContext(Dispatchers.IO) { store.list() }
            query = ""
            select(DisplayIcon("LOCAL_IMAGE", name))
        }
    }
    val groups = remember(query) {
        val filter = TransactionIconMatcher.normalize(query)
        BrandIconRegistry.brands.filter { it.matches(filter) }.groupBy { it.group }
    }
    if (showHeader) FoldLedgerModalHeader("自定义展示图标", onClose = { if (!busy) close() })
    LazyVerticalGrid(GridCells.Adaptive(66.dp), state = grid,
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item("search", span = { GridItemSpan(maxLineSpan) }) {
            FoldLedgerInputField(query, { query = it }, placeholder = "搜索品牌、简称或分组")
        }
        item("actions", span = { GridItemSpan(maxLineSpan) }) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FoldLedgerTextAction("恢复跟随分类", {
                    perform { apply(IconChoice(null)) }
                }, enabled = !busy)
                FoldLedgerTextAction("＋ 从相册选图", {
                    runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .onFailure { error = "无法打开相册" }
                }, enabled = !busy)
            }
        }
        if (files.isNotEmpty() && query.isBlank()) {
            item("local", span = { GridItemSpan(maxLineSpan) }) { Heading("已添加的自定义图标") }
            items(files, key = { it }) { file ->
                val icon = DisplayIcon("LOCAL_IMAGE", file)
                Tile(icon, null, chosen == icon, { select(icon) }, { deleting = file })
            }
        }
        if (groups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Heading("没有匹配的品牌") }
        groups.forEach { (group, brands) ->
            item(group, span = { GridItemSpan(maxLineSpan) }) { Heading(group) }
            items(brands, key = { it.key }) { brand ->
                Tile(brand.icon, brand.name, chosen == brand.icon, { select(brand.icon) })
            }
        }
    }
    error?.let { Heading(it) }
    val target = deleting
    if (target != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TransactionIconBadge(DisplayIcon("LOCAL_IMAGE", target), 32.dp) {}
            Text("删除此图标？", Modifier.weight(1f), color = Ink.WarmInk, fontSize = 13.sp)
            FoldLedgerTextAction("取消", { deleting = null })
            FoldLedgerTextAction("删除", {
                perform {
                    deleting = null
                    if (current?.value == target || !store.deleteUnused(app.database, target)) {
                        error = "图标仍被账单、草稿或规则使用"
                    } else {
                        files = files - target
                        if (value == target) select(null)
                    }
                }
            }, danger = true)
        }
    } else {
        if (keywords.isNotEmpty()) {
            var keyword by rememberSaveable { mutableStateOf(rememberFor ?: keywords.first()) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(W.ControlShape)
                    .toggleable(rememberFor != null, role = Role.Checkbox) { rememberFor = if (it) keyword else null },
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).clip(W.ControlShape)
                        .background(if (rememberFor != null) Ink.AccentYellow else Ink.WarmSoftSurface)
                        .border(1.dp, if (rememberFor != null) Ink.AccentYellow else Ink.WarmMutedInk, W.ControlShape),
                        contentAlignment = Alignment.Center) {
                        if (rememberFor != null) Text("✓", color = Ink.OnAccentYellow, fontSize = 13.sp)
                    }
                    Text("以后「" + keyword + "」自动使用此图标", Modifier.padding(start = 7.dp),
                        fontSize = 13.sp, color = Ink.WarmInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (keywords.size > 1) FoldLedgerTextAction(if (keyword == keywords.first()) "用备注" else "用商户", {
                    keyword = if (keyword == keywords.first()) keywords.last() else keywords.first()
                    if (rememberFor != null) rememberFor = keyword
                })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (chosen != null) TransactionIconBadge(chosen, 36.dp) { Heading("图片缺失") }
            FoldLedgerPrimaryButton("完成", {
                perform { apply(IconChoice(chosen, rememberFor)) }
            }, Modifier.weight(1f), enabled = chosen != null && !busy)
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(vertical = 5.dp), color = Ink.WarmMutedInk, fontWeight = FontWeight.Medium, fontSize = 13.sp)
}

@Composable
private fun Tile(icon: DisplayIcon, name: String?, active: Boolean, choose: () -> Unit, remove: (() -> Unit)? = null) {
    Column(Modifier.padding(horizontal = 2.dp)
        .foldConcentricSelection(
            selected = active,
            shape = W.ControlShape,
            idle = androidx.compose.ui.graphics.Color.Transparent,
            compact = true
        )
        .semantics { selected = active }
        .combinedClickable(role = Role.Button, onClick = choose, onLongClick = remove,
            onLongClickLabel = if (remove == null) null else "删除未引用图标")
        .padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TransactionIconBadge(icon, 38.dp) { Spacer(Modifier.size(38.dp)) }
        if (name != null) Text(name, color = Ink.WarmInk, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MerchantIconManagement() {
    val db = iconContainer()?.database ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    FoldLedgerToolbarAction(text = "图标与商户规则", onClick = { open = true })
    if (!open) return
    val rules = iconRules()
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    fun action(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try { feedback = block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { feedback = "操作失败，请重试" }
            finally { busy = false }
        }
    }
    FoldLedgerModalContainer({ if (!busy) open = false }, size = OverlaySize.FORM) {
        FoldLedgerModalHeader("图标与商户规则", onClose = { if (!busy) open = false })
        if (rules.isEmpty()) Heading("暂无商户规则")
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(rules, key = { it.id }) { rule ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransactionIconBadge(DisplayIcon.from(rule.iconType, rule.iconValue), 32.dp) { Heading("图标缺失") }
                    Text(rule.keyword, Modifier.weight(1f), color = Ink.WarmInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (deleting == rule.id) {
                        FoldLedgerTextAction("取消", { deleting = null })
                        FoldLedgerTextAction("确认删除", {
                            action { db.icons().forget(rule.id); "已删除规则，原账单图标保留" }
                        }, danger = true)
                    } else FoldLedgerTextAction("删除", { deleting = rule.id }, danger = true)
                }
            }
        }
        if (feedback.isNotEmpty()) Heading(feedback)
        if (confirm) {
            Heading("仅为尚未设置图标的账单补充匹配，已恢复跟随分类的账单将跳过。")
            FoldLedgerTextAction("取消", { confirm = false })
        }
        FoldLedgerPrimaryButton(if (confirm) "确认匹配" else "匹配历史账单", {
            if (!confirm) confirm = true else {
                confirm = false
                action { "已匹配 " + TransactionIconMatcher.matchHistory(db) + " 笔账单" }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy)
    }
}
