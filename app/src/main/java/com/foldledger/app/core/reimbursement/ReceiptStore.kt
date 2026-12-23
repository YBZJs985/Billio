package com.foldledger.app.core.reimbursement

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Base64
import java.util.UUID

class ReceiptProvider : FileProvider()

internal class ReceiptStore(context: Context) {
    private val dir = File(context.filesDir, "reimbursement_receipts")
    private val resolver = context.contentResolver
    private fun file(name: String) = File(dir, name).takeIf {
        Regex("[a-f0-9-]{36}\\.jpg").matches(name) && it.isFile
    }

    private fun save(write: (File) -> Unit): String {
        dir.mkdirs()
        val dest = File(dir, "${UUID.randomUUID()}.jpg")
        try {
            write(dest)
            return dest.name
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
    }

    fun add(uri: Uri): String {
        require(uri.scheme == "content")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取图片" }
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > 2560)
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
        }
        val image = requireNotNull(resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) })
        return try {
            save { f -> f.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) } }
        } finally { image.recycle() }
    }

    fun thumb(name: String) = file(name)?.let {
        BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 8 })
    }
    fun discard(names: List<String>) = names.forEach { file(it)?.delete() }
    fun share(context: Context, names: List<String>) {
        val uris = ArrayList(names.distinct().mapNotNull { file(it) }.map {
            FileProvider.getUriForFile(context, "${context.packageName}.receipts", it)
        })
        require(uris.isNotEmpty()) { "没有可分享的凭证" }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/jpeg")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "分享凭证"))
    }
    fun pack(data: ClaimBackup): ClaimBackup {
        val images = data.claims.flatMap { it.paths() }.distinct().mapNotNull { name ->
            file(name)?.let { name to Base64.getEncoder().encodeToString(it.readBytes()) }
        }.toMap()
        return data.copy(images = images)
    }
    fun unpack(data: ClaimBackup): ClaimBackup {
        val mapped = data.claims.flatMap { it.paths() }.distinct().mapNotNull { name ->
            val encoded = data.images[name] ?: return@mapNotNull null
            val bytes = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() ?: return@mapNotNull null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outMimeType != "image/jpeg" || bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) null
            else name to save { it.writeBytes(bytes) }
        }.toMap()
        return data.copy(images = emptyMap(), claims = data.claims.map { claim ->
            claim.copy(files = Json.encodeToString(claim.paths().mapNotNull { mapped[it] }))
        })
    }
}
