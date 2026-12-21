package com.foldledger.app.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.room.withTransaction
import com.foldledger.app.core.data.subscriptions.SubscriptionCustomImageStore
import com.foldledger.app.core.database.FoldLedgerDatabase
import java.io.File
import java.security.MessageDigest

/** Only decoded and recropped pixels enter this directory. Never persist a picker URI. */
internal class LocalBillIcons(context: Context) {
    private val directory = File(context.filesDir, "custom_icons")
    private val cache = LruCache<String, Bitmap>(24)

    fun list(): List<String> = directory.listFiles().orEmpty()
        .filter { it.isFile && DisplayIcon.filePattern.matches(it.name) }
        .sortedByDescending { it.lastModified() }.map { it.name }

    @Synchronized fun save(source: Bitmap): String {
        val square = SubscriptionCustomImageStore.renderCroppedSquare(source,
            SubscriptionCustomImageStore.CropTransform(paddingFraction = 0f), 192)
        val bytes = SubscriptionCustomImageStore.encodeWebp(square)
        require(bytes.isNotEmpty())
        return write(bytes)
    }

    companion object {
        internal fun nameFor(bytes: ByteArray): String {
            val key = MessageDigest.getInstance("SHA-256").digest(bytes).take(16).joinToString("") { "%02x".format(it) }
            return "icon_" + key + ".webp"
        }

        fun valid(name: String, bytes: ByteArray): Boolean {
            if (bytes.size !in 1..524288 || name != nameFor(bytes)) return false
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            return bounds.outMimeType == "image/webp" && bounds.outWidth == 192 && bounds.outHeight == 192
        }
    }

    fun restore(name: String, bytes: ByteArray) {
        require(valid(name, bytes))
        write(bytes)
    }

    @Synchronized private fun write(bytes: ByteArray): String {
        val name = nameFor(bytes)
        directory.mkdirs()
        val file = File(directory, name)
        if (file.exists() && file.readBytes().contentEquals(bytes)) return name
        val temp = File.createTempFile("new", ".tmp", directory)
        try {
            temp.writeBytes(bytes)
            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
        cache.remove(name)
        return name
    }

    @Synchronized fun encoded(name: String): ByteArray? {
        if (!DisplayIcon.filePattern.matches(name)) return null
        val file = File(directory, name)
        if (file.length() !in 1L..524288L) return null
        return runCatching { file.readBytes() }.getOrNull()?.takeIf { valid(name, it) }
    }

    @Synchronized fun load(name: String): Bitmap? {
        if (!DisplayIcon.filePattern.matches(name)) return null
        val file = File(directory, name)
        if (!file.isFile) return null
        cache.get(name)?.let { return it }
        val bytes = encoded(name) ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(name, it) }
    }

    suspend fun deleteUnused(db: FoldLedgerDatabase, name: String): Boolean = db.withTransaction {
        if (!DisplayIcon.filePattern.matches(name) || db.icons().referenced(name)) return@withTransaction false
        synchronized(this@LocalBillIcons) {
            cache.remove(name)
            File(directory, name).delete()
        }
    }
}
