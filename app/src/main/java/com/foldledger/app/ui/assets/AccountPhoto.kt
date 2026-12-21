package com.foldledger.app.ui.assets

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.data.LocalBillIcons
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore.CropTransform
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Space
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.ledger.iconContainer
import com.foldledger.app.ui.subscriptions.decodeLocalBitmap
import kotlinx.coroutines.*
import kotlin.math.roundToInt

private suspend fun loadPhoto(store: LocalBillIcons?, file: String, bytes: ByteArray?) =
    withContext(Dispatchers.IO) {
        if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        else store?.load(file)
    }

@Composable
internal fun AccountPhotoMark(file: String, pending: ByteArray?, size: Dp, fallback: @Composable () -> Unit) {
    val store = iconContainer()?.billIcons
    key(file, pending) {
        val image by produceState<Bitmap?>(null, store) { value = loadPhoto(store, file, pending) }
        val bitmap = image
        if (bitmap != null) Image(bitmap.asImageBitmap(), null,
            Modifier.size(size).clip(Space.ChipShape).background(Colors.BrandWhite).testTag("account_photo"))
        else fallback()
    }
}

@Composable
internal fun AccountPhotoButton(file: String?, pending: ByteArray?, done: (String, ByteArray) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val store = iconContainer()?.billIcons
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri?.scheme == "content") source = uri.toString()
    }
    FoldLedgerTextAction("自定义图片", {
        if (file == null) pick.launch("image/*") else source = file
    }, Modifier.clip(CircleShape).background(Colors.WarmSoftSurface).testTag("pick_account_image"))
    FoldLedgerRetainedOverlay(source) { ref, open ->
        key(ref) {
            var image by remember { mutableStateOf<Bitmap?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(ref) {
                image = if (ref == file) loadPhoto(store, ref, pending)
                    else withContext(Dispatchers.IO) { decodeLocalBitmap(resolver, Uri.parse(ref)) }
                failed = image == null
            }
            AccountCropSheet(open, image, failed, { source = null }, { pick.launch("image/*") }) { bytes ->
                done(LocalBillIcons.nameFor(bytes), bytes)
                source = null
            }
        }
    }
}

internal fun accountCrop(width: Int, height: Int, scale: Float, dx: Float, dy: Float): CropTransform {
    val zoom = scale.coerceIn(.5f, 4f)
    val short = minOf(width, height).coerceAtLeast(1)
    fun clamp(n: Int, shift: Float): Float {
        val edge = ((zoom * n / short - 1f) / 2f).coerceIn(0f, 1f)
        return shift.coerceIn(-edge, edge)
    }
    return CropTransform(zoom, clamp(width, dx), clamp(height, dy), paddingFraction = 0f)
}

@Composable
private fun AccountCropSheet(open: Boolean, image: Bitmap?, failed: Boolean, close: () -> Unit,
    choose: () -> Unit, confirm: (ByteArray) -> Unit) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var x by rememberSaveable { mutableFloatStateOf(0f) }
    var y by rememberSaveable { mutableFloatStateOf(0f) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val stillOpen by rememberUpdatedState(open)
    fun adjust(scale: Float, dx: Float = 0f, dy: Float = 0f) {
        if (image == null || saving) return
        val ratio = scale.coerceIn(.5f, 4f) / zoom
        val next = accountCrop(image.width, image.height, scale, x * ratio + dx, y * ratio + dy)
        zoom = next.scale
        x = next.offsetXFraction
        y = next.offsetYFraction
    }
    FoldLedgerBottomSheet("调整图片", onDismiss = close, open = open, size = OverlaySize.FORM,
        footerContent = {
            BillioStickyFooter {
                FoldLedgerSecondaryButton("取消", close)
                FoldLedgerPrimaryButton("使用图片", {
                    if (image == null || saving) return@FoldLedgerPrimaryButton
                    val crop = accountCrop(image.width, image.height, zoom, x, y)
                    saving = true
                    scope.launch {
                        try {
                            // Keep only the tiny, metadata-free draft until the user saves the account.
                            val bytes = withContext(Dispatchers.Default) {
                                val square = SubscriptionCustomImageStore.renderCroppedSquare(image, crop, 192)
                                SubscriptionCustomImageStore.encodeWebp(square).also { check(it.isNotEmpty()) }
                            }
                            if (stillOpen) confirm(bytes)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = true
                        } finally { saving = false }
                    }
                }, Modifier.weight(1f), enabled = image != null && !saving)
            }
        }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (image != null) {
                Canvas(Modifier.size(180.dp).clip(Space.FloatingShape).background(Colors.BrandWhite)
                    .testTag("account_crop").semantics { contentDescription = "拖动定位，双指缩放" }
                    .pointerInput(image) {
                        detectTransformGestures { center, pan, factor, _ ->
                            val ratio = (zoom * factor).coerceIn(.5f, 4f) / zoom
                            val side = size.width.coerceAtLeast(1)
                            adjust(zoom * factor, pan.x / side + (center.x / side - .5f) * (1 - ratio),
                                pan.y / side + (center.y / side - .5f) * (1 - ratio))
                        }
                    }) {
                    SubscriptionCustomImageStore.drawCroppedSquare(drawContext.canvas.nativeCanvas,
                        image, accountCrop(image.width, image.height, zoom, x, y), size.width.roundToInt())
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FoldLedgerTextAction("缩小", { adjust(zoom - .05f) }, enabled = zoom > .5f)
                    Text("${(zoom * 100).roundToInt()}%", fontSize = 14.sp, color = Colors.WarmInk)
                    FoldLedgerTextAction("放大", { adjust(zoom + .05f) }, enabled = zoom < 4f)
                }
            } else if (failed) Text("无法读取图片，请重新选择", color = Colors.WarmDangerInk)
            if (error) Text("无法处理图片，请重新选择", color = Colors.WarmDangerInk)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FoldLedgerTextAction("重选图片", choose, enabled = !saving)
                FoldLedgerTextAction("重置", { zoom = 1f; x = 0f; y = 0f }, enabled = !saving && image != null)
            }
        }
    }
}
