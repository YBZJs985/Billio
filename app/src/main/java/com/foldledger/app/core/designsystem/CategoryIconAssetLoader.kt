package com.foldledger.app.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import android.content.res.Resources
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 分类图标按需异步解码器与 LRU 内存缓存：
 * - 避免在打开选择器时一次性解码 全部大图导致主线程卡顿或内存飙升；
 * - 按目标槽位像素尺寸降采样并缓存，滚动回看零重复解码。
 */
object CategoryIconAssetLoader {

    private const val CACHE_BYTES = 12 * 1024 * 1024

    private val bitmapCache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val decodeLocks = Array(16) { Mutex() }

    fun getCached(sourceKey: String, targetPx: Int): ImageBitmap? =
        bitmapCache.get(cacheKey(sourceKey, bucketPx(targetPx)))

    fun drawableKey(context: Context, drawableId: Int): String = "${context.packageName}:res:$drawableId"

    suspend fun load(context: Context, assetPath: String, targetPx: Int): ImageBitmap? =
        loadBitmap(assetPath, targetPx) { context.assets.open(assetPath) }

    suspend fun loadDrawable(context: Context, drawableId: Int, targetPx: Int): ImageBitmap? =
        loadBitmap(drawableKey(context, drawableId), targetPx) { context.resources.openRawResource(drawableId) }

    private suspend fun loadBitmap(
        sourceKey: String,
        targetPx: Int,
        open: () -> InputStream
    ): ImageBitmap? {
        val bucket = bucketPx(targetPx)
        val key = cacheKey(sourceKey, bucket)
        bitmapCache.get(key)?.let { return it }
        val lock = decodeLocks[(key.hashCode() and Int.MAX_VALUE) % decodeLocks.size]
        return lock.withLock {
            bitmapCache.get(key)?.let { return@withLock it }
            val decoded = withContext(Dispatchers.IO) { decodeSampled(open, bucket) } ?: return@withLock null
            decoded.asImageBitmap().also { bitmapCache.put(key, it) }
        }
    }

    private fun decodeSampled(open: () -> InputStream, targetPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open().use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetPx, targetPx)
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            open().use { BitmapFactory.decodeStream(it, null, options) }
        } catch (_: IOException) {
            null
        } catch (_: Resources.NotFoundException) {
            null
        } catch (_: OutOfMemoryError) {
            bitmapCache.evictAll()
            null
        }
    }

    private fun calculateInSampleSize(
        outWidth: Int,
        outHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (outHeight > reqHeight || outWidth > reqWidth) {
            val halfHeight = outHeight / 2
            val halfWidth = outWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun bucketPx(rawPx: Int): Int = when {
        rawPx <= 64 -> 64
        rawPx <= 128 -> 128
        else -> 256
    }

    private fun cacheKey(assetPath: String, bucketPx: Int): String = "$assetPath@$bucketPx"

    fun trimCache(hidden: Boolean) {
        if (hidden) bitmapCache.trimToSize(CACHE_BYTES / 4) else bitmapCache.evictAll()
    }

    internal fun clearCacheForTesting() {
        bitmapCache.evictAll()
    }
}
