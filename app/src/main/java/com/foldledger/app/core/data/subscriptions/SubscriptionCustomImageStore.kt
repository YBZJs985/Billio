package com.foldledger.app.core.data.subscriptions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * 订阅自定义图片本地持久化存储、裁切压缩与缓存管理器。
 * 所有图片统一以 192×192 WebP 存放在应用私有 filesDir/subscription_icons 下，
 * 以内容 SHA-256 前 16 位作为稳定 imageId，天然去重并通过引用计数防误删。
 */
internal class SubscriptionCustomImageStore(context: Context) {

    data class CropTransform(
        val scale: Float = 1f,
        val offsetXFraction: Float = 0f,
        val offsetYFraction: Float = 0f,
        val paddingFraction: Float = 0.08f,
        val bgArgb: Int? = null
    )

    private val dir = File(context.applicationContext.filesDir, DIR_NAME)
    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_ENTRIES) {}
    private val idPattern = Regex("^img_[0-9a-f]{16}$")

    fun isValidId(imageId: String): Boolean = idPattern.matches(imageId)

    fun fileFor(imageId: String): File? =
        if (isValidId(imageId)) File(dir, "$imageId.webp") else null

    fun saveCroppedBitmap(source: Bitmap, crop: CropTransform = CropTransform()): String {
        val output = renderCroppedSquare(source, crop, TARGET_SIZE_PX)
        val bytes = encodeWebp(output)
        val imageId = computeImageId(bytes)
        writeAtomic(imageId, bytes)
        cache.put(imageId, output)
        return imageId
    }

    fun saveRawWebpBytes(imageId: String, bytes: ByteArray): Boolean {
        if (!isValidId(imageId) || bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024) return false
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        writeAtomic(imageId, bytes)
        cache.put(imageId, decoded)
        return true
    }

    fun loadBitmap(imageId: String): Bitmap? {
        if (!isValidId(imageId)) return null
        cache.get(imageId)?.let { return it }
        val file = fileFor(imageId) ?: return null
        if (!file.exists()) return null
        val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        cache.put(imageId, decoded)
        return decoded
    }

    fun readEncodedBytes(imageId: String): ByteArray? {
        val file = fileFor(imageId) ?: return null
        if (!file.exists()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return bytes.takeIf { it.isNotEmpty() && it.size <= MAX_IMAGE_BYTES }
    }

    /** 仅删除不再被任何有效订阅或待撤销记录引用的本地图片文件。 */
    fun pruneUnused(referencedIds: Set<String>): Int = synchronized(dir) {
        if (!dir.exists()) return 0
        var removed = 0
        val files = dir.listFiles().orEmpty()
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(".webp")) continue
            val id = file.name.removeSuffix(".webp")
            if (id !in referencedIds && file.delete()) {
                cache.remove(id)
                removed++
            }
        }
        return removed
    }

    fun listStoredIds(): Set<String> {
        if (!dir.exists()) return emptySet()
        return dir.listFiles().orEmpty()
            .asSequence()
            .filter { it.isFile && it.name.endsWith(".webp") }
            .map { it.name.removeSuffix(".webp") }
            .filter { isValidId(it) }
            .toSet()
    }

    private fun writeAtomic(imageId: String, bytes: ByteArray) = synchronized(dir) {
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, "$imageId.webp")
        val tmp = File(dir, "$imageId.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    companion object {
        private const val DIR_NAME = "subscription_icons"
        private const val TARGET_SIZE_PX = 192
        private const val MAX_CACHE_ENTRIES = 64
        const val MAX_IMAGE_BYTES = 512 * 1024

        internal fun renderCroppedSquare(source: Bitmap, crop: CropTransform, sizePx: Int): Bitmap {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            drawCroppedSquare(Canvas(out), source, crop, sizePx)
            return out
        }

        internal fun drawCroppedSquare(canvas: Canvas, source: Bitmap, crop: CropTransform, sizePx: Int) {
            crop.bgArgb?.let { canvas.drawColor(it) }

            val pad = crop.paddingFraction.coerceIn(0f, 0.35f) * sizePx
            val box = (sizePx - pad * 2f).coerceAtLeast(1f)
            val iw = max(1, source.width).toFloat()
            val ih = max(1, source.height).toFloat()
            val baseScale = if (pad > 0f) min(box / iw, box / ih) else max(box / iw, box / ih)
            val zoom = crop.scale.coerceIn(0.5f, 4f)
            val drawW = iw * baseScale * zoom
            val drawH = ih * baseScale * zoom
            val dx = (sizePx - drawW) / 2f + crop.offsetXFraction.coerceIn(-1f, 1f) * sizePx
            val dy = (sizePx - drawH) / 2f + crop.offsetYFraction.coerceIn(-1f, 1f) * sizePx

            val dst = android.graphics.RectF(dx, dy, dx + drawW, dy + drawH)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, null, dst, paint)
        }

        internal fun encodeWebp(bitmap: Bitmap): ByteArray {
            val baos = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(format, 86, baos)
            return baos.toByteArray()
        }

        private fun computeImageId(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = digest.take(8).joinToString("") { "%02x".format(it) }
            return "img_$hex"
        }
    }
}
