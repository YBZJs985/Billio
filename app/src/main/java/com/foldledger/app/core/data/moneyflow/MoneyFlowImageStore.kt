package com.foldledger.app.core.data.moneyflow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 款项往来本地图片凭证与自定义头像存储器。
 * - 所有图片压缩至安全分辨率后以 WebP 持久化于应用私有目录 `filesDir/money_flow_images/`；
 * - 使用内容 SHA-256 前 16 位作为稳定 imageId（格式 `mf_<16hex>`），天然去重并支持完整备份还原。
 */
internal class MoneyFlowImageStore(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, DIR_NAME)
    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_ENTRIES) {}
    private val idPattern = Regex("^mf_[0-9a-f]{16}$")

    fun isValidId(imageId: String): Boolean = idPattern.matches(imageId)

    fun fileFor(imageId: String): File? =
        if (isValidId(imageId)) File(dir, "$imageId.webp") else null

    fun saveFromUri(uri: Uri, maxSidePx: Int = MAX_VOUCHER_SIDE_PX): String? {
        val raw = runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_RAW_UPLOAD_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return null
        return saveFromBytes(raw, maxSidePx)
    }

    fun saveFromBytes(rawBytes: ByteArray, maxSidePx: Int = MAX_VOUCHER_SIDE_PX): String? {
        if (rawBytes.isEmpty() || rawBytes.size > MAX_RAW_UPLOAD_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / (sample * 2) >= maxSidePx) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        return saveBitmap(decoded, maxSidePx)
    }

    fun saveBitmap(source: Bitmap, maxSidePx: Int = MAX_VOUCHER_SIDE_PX): String {
        val scaled = scaleDownIfNeeded(source, maxSidePx)
        val encoded = encodeWebp(scaled)
        val imageId = computeImageId(encoded)
        writeAtomic(imageId, encoded)
        cache.put(imageId, scaled)
        return imageId
    }

    fun saveRawWebpBytes(imageId: String, bytes: ByteArray): Boolean {
        if (!isValidId(imageId) || bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) return false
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

    fun pruneUnused(referencedIds: Set<String>): Int = synchronized(dir) {
        if (!dir.exists()) return 0
        var removed = 0
        for (file in dir.listFiles().orEmpty()) {
            if (!file.isFile || !file.name.endsWith(".webp")) continue
            val id = file.name.removeSuffix(".webp")
            if (id !in referencedIds && file.delete()) {
                cache.remove(id)
                removed++
            }
        }
        return removed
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
        private const val DIR_NAME = "money_flow_images"
        const val MAX_VOUCHER_SIDE_PX = 1280
        const val MAX_AVATAR_SIDE_PX = 256
        private const val MAX_CACHE_ENTRIES = 48
        const val MAX_IMAGE_BYTES = 1024 * 1024 // 1 MB compressed WebP cap
        private const val MAX_RAW_UPLOAD_BYTES = 16 * 1024 * 1024 // 16 MB input safety cap

        internal fun scaleDownIfNeeded(source: Bitmap, maxSidePx: Int): Bitmap {
            val w = source.width
            val h = source.height
            val longest = max(w, h)
            if (longest <= maxSidePx) return source
            val ratio = maxSidePx.toFloat() / longest.toFloat()
            val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(source, targetW, targetH, true)
        }

        internal fun encodeWebp(bitmap: Bitmap): ByteArray {
            val baos = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(format, 82, baos)
            return baos.toByteArray()
        }

        internal fun computeImageId(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = digest.take(8).joinToString("") { "%02x".format(it) }
            return "mf_$hex"
        }
    }
}
