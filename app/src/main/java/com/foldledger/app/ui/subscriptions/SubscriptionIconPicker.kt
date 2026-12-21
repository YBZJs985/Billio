package com.foldledger.app.ui.subscriptions

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore.CropTransform
import com.foldledger.app.core.database.entity.SubscriptionIconSource
import com.foldledger.app.core.designsystem.CategoryIconCatalog
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FLScrollEdgeTokens
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.core.designsystem.SubscriptionCropTokens
import com.foldledger.app.ui.components.FeedbackCue
import com.foldledger.app.ui.components.FoldLedgerInputField
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelActions
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.FoldLedgerSegmentedPill
import com.foldledger.app.ui.components.FoldLedgerStepMotion
import com.foldledger.app.ui.components.FoldLedgerTextAction
import com.foldledger.app.ui.components.FLScrollEdgeSides
import com.foldledger.app.ui.components.LocalFeedbackController
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.components.flHorizontalScrollEdgeEffect
import com.foldledger.app.ui.components.flScrollEdgeEffect
import com.foldledger.app.ui.components.foldInteractionLayer
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PickedSubscriptionIcon(
    val source: SubscriptionIconSource,
    val brandId: String,
    val iconKey: String,
    val customImageId: String
)

private data class CropBgOption(val key: String, val label: String, val color: Color, val argb: Int?)

private val cropBgOptions = listOf(
    CropBgOption("transparent", "透明", SubscriptionCropTokens.bgTransparent, null),
    CropBgOption("white", "纯白", SubscriptionCropTokens.bgWhite, SubscriptionCropTokens.argbWhite),
    CropBgOption("gray", "柔灰", SubscriptionCropTokens.bgSoftGray, SubscriptionCropTokens.argbSoftGray),
    CropBgOption("yellow", "暖黄", SubscriptionCropTokens.bgWarmYellow, SubscriptionCropTokens.argbWarmYellow),
    CropBgOption("blue", "浅蓝", SubscriptionCropTokens.bgSoftBlue, SubscriptionCropTokens.argbSoftBlue),
    CropBgOption("dark", "深炭", SubscriptionCropTokens.bgDarkSlate, SubscriptionCropTokens.argbDarkSlate)
)

/**
 * 订阅图标与图片选择器：支持内置品牌图标、3D 分类图标库与本地相册图片 1:1 圆角方形裁切。
 */
@Composable
internal fun SubscriptionIconPickerSheet(
    currentSource: SubscriptionIconSource,
    currentBrandId: String,
    currentIconKey: String,
    currentCustomImageId: String,
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    onPicked: (PickedSubscriptionIcon) -> Unit,
    onDismiss: () -> Unit,
    open: Boolean = true
) {
    val context = LocalContext.current
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable {
        mutableIntStateOf(
            when (currentSource) {
                SubscriptionIconSource.BRAND -> 0
                SubscriptionIconSource.CAT3D -> 1
                SubscriptionIconSource.CUSTOM_IMAGE -> 2
            }
        )
    }

    FoldLedgerModalContainer(
        onDismissRequest = onDismiss,
        size = OverlaySize.SUBSCRIPTION_EDITOR,
        open = open,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        FoldLedgerModalHeader("选择订阅图标", onClose = onDismiss)
        FoldLedgerSegmentedPill(
            liquid = true,
            options = listOf("品牌图标", "3D 图标库", "本地图片"),
            selectedIndex = tab,
            onSelect = {
                feedback?.perform(view, FeedbackCue.Tick)
                tab = it
            },
            modifier = Modifier.fillMaxWidth()
        )
        var savingCrop by remember { mutableStateOf(false) }
        var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
        var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
        var cropScale by rememberSaveable { mutableFloatStateOf(1f) }
        var cropOffsetX by rememberSaveable { mutableFloatStateOf(0f) }
        var cropOffsetY by rememberSaveable { mutableFloatStateOf(0f) }
        var cropPaddingFraction by rememberSaveable { mutableFloatStateOf(0.08f) }
        var cropBgKey by rememberSaveable { mutableStateOf("white") }

        LaunchedEffect(currentCustomImageId, cropUri) {
            val source = cropUri
            if (cropBitmap == null && source != null) {
                cropBitmap = withContext(Dispatchers.IO) { decodeLocalBitmap(context.contentResolver, Uri.parse(source)) }
            } else if (cropBitmap == null && currentCustomImageId.isNotBlank()) {
                cropBitmap = withContext(Dispatchers.IO) { customImageStore.loadBitmap(currentCustomImageId) }
            }
        }

        FoldLedgerStepMotion(tab, Modifier.weight(1f).fillMaxWidth()) { shownTab ->
            when (shownTab) {
                0 -> BrandIconTab(
                    brandRegistry = brandRegistry,
                    customImageStore = customImageStore,
                    currentBrandId = currentBrandId,
                    onSelect = { tpl ->
                        feedback?.perform(view, FeedbackCue.Tick)
                        onPicked(PickedSubscriptionIcon(SubscriptionIconSource.BRAND, tpl.id, currentIconKey, ""))
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                1 -> Category3dIconTab(
                    currentIconKey = currentIconKey,
                    onSelect = { key ->
                        feedback?.perform(view, FeedbackCue.Tick)
                        onPicked(PickedSubscriptionIcon(SubscriptionIconSource.CAT3D, "", key, ""))
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                else -> CustomPhotoCropTab(
                    sourceBitmap = cropBitmap,
                    onSourceBitmapChange = { bitmap, uri -> cropBitmap = bitmap; cropUri = uri.toString() },
                    scale = cropScale,
                    onScaleChange = { cropScale = it },
                    offsetX = cropOffsetX,
                    onOffsetXChange = { cropOffsetX = it },
                    offsetY = cropOffsetY,
                    onOffsetYChange = { cropOffsetY = it },
                    paddingFraction = cropPaddingFraction,
                    onPaddingChange = { cropPaddingFraction = it },
                    bgKey = cropBgKey,
                    onBgKeyChange = { cropBgKey = it },
                    saving = savingCrop,
                    onSaveCropped = { bitmap, transform ->
                        if (savingCrop) return@CustomPhotoCropTab
                        savingCrop = true
                        scope.launch {
                            val savedId = withContext(Dispatchers.IO) {
                                customImageStore.saveCroppedBitmap(bitmap, transform)
                            }
                            savingCrop = false
                            feedback?.perform(view, FeedbackCue.Saved)
                            onPicked(
                                PickedSubscriptionIcon(
                                    source = SubscriptionIconSource.CUSTOM_IMAGE,
                                    brandId = "",
                                    iconKey = currentIconKey,
                                    customImageId = savedId
                                )
                            )
                            onDismiss()
                        }
                    },
                    onResetDefault = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        onPicked(PickedSubscriptionIcon(SubscriptionIconSource.CAT3D, "", "membership", ""))
                        onDismiss()
                    },
                    contentResolver = context.contentResolver,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BrandIconTab(
    brandRegistry: SubscriptionBrandRegistry,
    customImageStore: SubscriptionCustomImageStore,
    currentBrandId: String,
    onSelect: (com.foldledger.app.core.data.subscriptions.SubscriptionBrandTemplate) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, brandRegistry) { brandRegistry.search(query) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerInputField(
            value = query,
            onValueChange = { query = it.take(40) },
            placeholder = "搜索品牌（中文/英文/别名）",
            leadingContent = { Icon(Icons.Rounded.Search, contentDescription = null, tint = FoldLedgerColors.InkMuted, modifier = Modifier.size(16.dp)) },
            textFieldModifier = Modifier.testTag("icon_picker_brand_search")
        )
        val brandGridScroll = rememberLazyListState()
        LaunchedEffect(query) { brandGridScroll.scrollToItem(0) }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .flScrollEdgeEffect(
                    listState = brandGridScroll,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
        ) {
            val cols = if (maxWidth >= 460.dp) 6 else 4
            val rows = remember(results, cols) { results.chunked(cols) }
            val tileShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
            LazyColumn(Modifier.fillMaxWidth(), state = brandGridScroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rows, key = { it.first().id }) { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { tpl ->
                            val selected = tpl.id == currentBrandId
                            val tileSource = remember(tpl.id) { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(tileShape)
                                    .background(if (selected) FoldLedgerColors.AccentYellowSoft else FoldLedgerColors.SoftRecessedBg)
                                    .then(
                                        if (selected) Modifier.border(
                                            BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.AccentYellowPressed),
                                            tileShape
                                        ) else Modifier
                                    )
                                    .foldInteractionLayer(tileSource)
                                    .clickable(tileSource, indication = null, role = Role.Button) { onSelect(tpl) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SubscriptionBadge(
                                    iconSourceType = SubscriptionIconSource.BRAND.name,
                                    brandId = tpl.id,
                                    customImageId = "",
                                    fallbackIconKey = "membership",
                                    label = tpl.name,
                                    brandRegistry = brandRegistry,
                                    customImageStore = customImageStore,
                                    size = 36.dp
                                )
                                Text(
                                    text = tpl.name,
                                    fontSize = 11.sp,
                                    color = FoldLedgerColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Category3dIconTab(
    currentIconKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    var query by rememberSaveable { mutableStateOf("") }
    var groupId by rememberSaveable { mutableStateOf(CategoryIconCatalog.GROUP_ALL) }
    val groups = remember(context) {
        listOf(com.foldledger.app.core.designsystem.IconGroupMeta(CategoryIconCatalog.GROUP_RECENT, "最近使用")) +
            CategoryIconCatalog.groups(context)
    }
    val entries = remember(context, query, groupId) {
        CategoryIconCatalog.search(context, query, if (query.isBlank()) groupId else CategoryIconCatalog.GROUP_ALL)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoldLedgerInputField(
            value = query,
            onValueChange = { query = it.take(40) },
            placeholder = "搜索 3D 分类图标（如 会员 / 音乐 / 游戏）",
            leadingContent = { Icon(Icons.Rounded.Search, contentDescription = null, tint = FoldLedgerColors.InkMuted, modifier = Modifier.size(16.dp)) },
            textFieldModifier = Modifier.testTag("icon_picker_3d_search")
        )
        if (query.isBlank()) {
            val groupRowState = rememberLazyListState()
            LazyRow(
                state = groupRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .flHorizontalScrollEdgeEffect(groupRowState),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = CategoryIconCatalog.GROUP_ALL) {
                    SubscriptionFilterChip("全部", null, groupId == CategoryIconCatalog.GROUP_ALL, {
                        feedback?.perform(view, FeedbackCue.Tick)
                        groupId = CategoryIconCatalog.GROUP_ALL
                    })
                }
                items(groups, key = { it.id }) { g ->
                    SubscriptionFilterChip(g.nameZh, null, groupId == g.id, {
                        feedback?.perform(view, FeedbackCue.Tick)
                        groupId = g.id
                    })
                }
            }
        }
        val categoryGridScroll = rememberLazyListState()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .flScrollEdgeEffect(
                    listState = categoryGridScroll,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
        ) {
            val cols = if (maxWidth >= 460.dp) 6 else 4
            val rows = remember(entries, cols) { entries.chunked(cols) }
            val tileShape = RoundedCornerShape(FoldLedgerWorkspaceTokens.InsetRadius)
            LazyColumn(Modifier.fillMaxWidth(), state = categoryGridScroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rows, key = { it.first().iconKey }) { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { entry ->
                            val selected = entry.iconKey == currentIconKey
                            val tileSource = remember(entry.iconKey) { MutableInteractionSource() }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(tileShape)
                                    .background(if (selected) FoldLedgerColors.AccentYellowSoft else FoldLedgerColors.SoftRecessedBg)
                                    .then(
                                        if (selected) Modifier.border(
                                            BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.AccentYellowPressed),
                                            tileShape
                                        ) else Modifier
                                    )
                                    .foldInteractionLayer(tileSource)
                                    .clickable(tileSource, indication = null, role = Role.Button) {
                                        CategoryIconCatalog.recordSelection(context, entry.iconKey)
                                        onSelect(entry.iconKey)
                                    }
                                    .testTag("icon_3d_${entry.iconKey}")
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                CategoryIconView(
                                    iconKey = entry.iconKey,
                                    slot = CategoryIconSlot.PRIMARY_GRID,
                                    categoryLabel = entry.nameZh,
                                    contentDescription = null,
                                    iconSizeOverride = 36.dp
                                )
                                Text(
                                    text = entry.nameZh,
                                    fontSize = 11.sp,
                                    color = FoldLedgerColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomPhotoCropTab(
    sourceBitmap: Bitmap?,
    onSourceBitmapChange: (Bitmap, Uri) -> Unit,
    scale: Float,
    onScaleChange: (Float) -> Unit,
    offsetX: Float,
    onOffsetXChange: (Float) -> Unit,
    offsetY: Float,
    onOffsetYChange: (Float) -> Unit,
    paddingFraction: Float,
    onPaddingChange: (Float) -> Unit,
    bgKey: String,
    onBgKeyChange: (String) -> Unit,
    saving: Boolean,
    contentResolver: ContentResolver,
    onSaveCropped: (Bitmap, CropTransform) -> Unit,
    onResetDefault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val feedback = LocalFeedbackController.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var loadError by remember { mutableStateOf<String?>(null) }

    val loadUri: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            scope.launch {
                loadError = null
                val decoded = withContext(Dispatchers.IO) { decodeLocalBitmap(contentResolver, uri) }
                if (decoded != null) {
                    onSourceBitmapChange(decoded, uri)
                    onScaleChange(1f)
                    onOffsetXChange(0f)
                    onOffsetYChange(0f)
                    onPaddingChange(0.08f)
                } else {
                    loadError = "无法读取所选图片，请换一张常见格式图片"
                }
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), loadUri)
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), loadUri)

    val selectedBg = cropBgOptions.firstOrNull { it.key == bgKey } ?: cropBgOptions[1]
    val transform = CropTransform(
        scale = scale,
        offsetXFraction = offsetX,
        offsetYFraction = offsetY,
        paddingFraction = paddingFraction,
        bgArgb = selectedBg.argb
    )
    val previewBitmap = remember(sourceBitmap, transform) {
        sourceBitmap?.let { SubscriptionCustomImageStore.renderCroppedSquare(it, transform, 192).asImageBitmap() }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val customCropScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .flScrollEdgeEffect(
                    scrollState = customCropScroll,
                    sides = FLScrollEdgeSides.BottomOnly,
                    fadeDistance = FLScrollEdgeTokens.Default.modalFadeDistance,
                    blurRadius = FLScrollEdgeTokens.Default.modalBlurRadius
                )
                .verticalScroll(customCropScroll),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val frameShape = RoundedCornerShape(FoldLedgerActionTokens.Radius)
            Box(
                modifier = Modifier
                    .size(164.dp)
                    .clip(frameShape)
                    .border(
                        BorderStroke(FoldLedgerWorkspaceTokens.BorderHairline, FoldLedgerColors.InputBorder),
                        frameShape
                    )
                    .pointerInput(sourceBitmap != null) {
                        if (sourceBitmap == null) return@pointerInput
                        detectTransformGestures { _, pan, zoom, _ ->
                            onScaleChange((scale * zoom).coerceIn(0.6f, 3.2f))
                            onOffsetXChange((offsetX + pan.x / size.width.toFloat()).coerceIn(-0.65f, 0.65f))
                            onOffsetYChange((offsetY + pan.y / size.height.toFloat()).coerceIn(-0.65f, 0.65f))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                CheckerboardCanvas(Modifier.fillMaxSize())
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap,
                        contentDescription = "自定义图标裁切预览",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "选择本地图片\n自动生成圆角方形",
                        fontSize = 12.sp,
                        color = FoldLedgerColors.InkSecondary
                    )
                }
            }

            if (loadError != null) {
                Text(loadError.orEmpty(), fontSize = 12.sp, color = FoldLedgerColors.DangerRed)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FoldLedgerSecondaryButton(
                    text = if (sourceBitmap == null) "从相册选择" else "更换图片",
                    onClick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f).testTag("pick_photo_gallery")
                )
                FoldLedgerSecondaryButton(
                    text = "从文件选择",
                    onClick = {
                        feedback?.perform(view, FeedbackCue.Tick)
                        docPicker.launch("image/*")
                    },
                    modifier = Modifier.weight(1f).testTag("pick_photo_file")
                )
            }

            if (sourceBitmap != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("缩放 ${(scale * 100).roundToInt()}%", fontSize = 12.sp, color = FoldLedgerColors.InkSecondary, modifier = Modifier.weight(1f))
                    SubscriptionFilterChip("缩小", null, false, { onScaleChange((scale - 0.2f).coerceIn(0.6f, 3.2f)) })
                    SubscriptionFilterChip("放大", null, false, { onScaleChange((scale + 0.2f).coerceIn(0.6f, 3.2f)) })
                    SubscriptionFilterChip("重置", null, false, {
                        onScaleChange(1f); onOffsetXChange(0f); onOffsetYChange(0f); onPaddingChange(0.08f)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("留白", fontSize = 12.sp, color = FoldLedgerColors.InkSecondary)
                    listOf(0f to "满铺", 0.08f to "标准", 0.16f to "宽松").forEach { (pad, label) ->
                        SubscriptionFilterChip(label, null, kotlin.math.abs(paddingFraction - pad) < 0.02f, {
                            feedback?.perform(view, FeedbackCue.Tick)
                            onPaddingChange(pad)
                        })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("底色", fontSize = 12.sp, color = FoldLedgerColors.InkSecondary)
                    cropBgOptions.forEach { opt ->
                        val chosen = bgKey == opt.key
                        val source = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(opt.color)
                                .border(
                                    BorderStroke(
                                        FoldLedgerWorkspaceTokens.BorderHairline,
                                        if (chosen) FoldLedgerColors.AccentYellowPressed else FoldLedgerColors.InputBorder
                                    ),
                                    CircleShape
                                )
                                .foldInteractionLayer(source)
                                .clickable(source, indication = null, role = Role.RadioButton) {
                                    feedback?.perform(view, FeedbackCue.Tick)
                                    onBgKeyChange(opt.key)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (opt.argb == null) {
                                Text("透", fontSize = 9.sp, color = FoldLedgerColors.InkSecondary)
                            }
                        }
                    }
                }
            }
        }

        FoldLedgerPanelActions {
            FoldLedgerTextAction("恢复默认图标", onResetDefault, enabled = !saving)
            FoldLedgerPrimaryButton(
                text = if (saving) "处理中…" else "使用此图标",
                onClick = { sourceBitmap?.let { onSaveCropped(it, transform) } },
                enabled = sourceBitmap != null && !saving,
                modifier = Modifier.weight(1f).testTag("confirm_custom_photo")
            )
        }
    }
}

@Composable
private fun CheckerboardCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val step = 12.dp.toPx()
        val cols = (size.width / step).toInt() + 1
        val rows = (size.height / step).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val color = if ((r + c) % 2 == 0) SubscriptionCropTokens.checkerLight else SubscriptionCropTokens.checkerDark
                drawRect(color, topLeft = Offset(c * step, r * step), size = Size(step, step))
            }
        }
    }
}

internal fun decodeLocalBitmap(resolver: ContentResolver, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val src = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val maxDim = max(info.size.width, info.size.height)
            if (maxDim > 768) {
                val ratio = 768f / maxDim.toFloat()
                decoder.setTargetSize(
                    max(1, (info.size.width * ratio).roundToInt()),
                    max(1, (info.size.height * ratio).roundToInt())
                )
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 768) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }
}.getOrNull()
