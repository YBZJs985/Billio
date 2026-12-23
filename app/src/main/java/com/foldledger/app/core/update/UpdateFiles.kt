package com.foldledger.app.core.update

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

private const val MAX_APK_BYTES = 256L * 1024 * 1024
private const val MAX_REDIRECTS = 5
private const val PART_LIFETIME_MS = 24L * 60 * 60 * 1000
private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
private val UPDATE_APK_NAME = Regex("billio-(\\d+)\\.apk")

internal data class CachedUpdate(val versionCode: Long, val versionName: String, val file: File, val required: Boolean)

internal fun requireUpdateHttps(url: URL) {
    if (url.protocol != "https" || url.host.isBlank() || url.userInfo != null) {
        throw IOException("Insecure update URL")
    }
}

internal inline fun <T> withUpdateConnection(url: URL, block: (HttpsURLConnection) -> T): T {
    requireUpdateHttps(url)
    val connection = url.openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 20_000
        connection.useCaches = false
        connection.setRequestProperty("Accept-Encoding", "identity")
        return block(connection)
    } finally {
        connection.disconnect()
    }
}

internal class UpdateFiles(private val context: Context) {
    private val folder get() = File(context.cacheDir, "updates")
    private val manager get() = context.packageManager

    suspend fun download(release: UpdateRelease, route: DownloadRoute, onRoute: (DownloadRoute) -> Unit,
        onProgress: (Int?, Long, Long?, Long) -> Unit): CachedUpdate = withContext(Dispatchers.IO) {
        release.fetchByRoute(route) { active, start ->
            onRoute(active)
            downloadFrom(release, start, onProgress)
        }
    }

    private suspend fun downloadFrom(release: UpdateRelease, start: URL,
        onProgress: (Int?, Long, Long?, Long) -> Unit): CachedUpdate = kotlinx.coroutines.coroutineScope {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Unable to create update folder")
        val partial = File.createTempFile("billio-part-", ".apk", folder)
        try {
            var url = start
            val digest = MessageDigest.getInstance("SHA-256")
            for (hop in 0..MAX_REDIRECTS) {
                ensureActive()
                val redirect = withUpdateConnection(url) { connection ->
                    when (connection.responseCode) {
                        301, 302, 303, 307, 308 -> URL(url, connection.getHeaderField("Location")
                            ?: throw IOException("Missing download redirect"))
                        HttpURLConnection.HTTP_OK -> {
                            val contentLength = connection.contentLengthLong.takeIf { it > 0 }
                            val expected = release.sizeBytes ?: contentLength
                            if (contentLength != null && expected != contentLength) throw IOException("Unexpected APK size")
                            if (expected != null && expected > MAX_APK_BYTES) throw IOException("APK too large")
                            var count = 0L
                            var last = android.os.SystemClock.elapsedRealtime()
                            var sampled = 0L
                            connection.inputStream.use { input ->
                                partial.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        ensureActive()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        count += read
                                        if (count > (expected ?: MAX_APK_BYTES)) throw IOException("APK too large")
                                        digest.update(buffer, 0, read)
                                        output.write(buffer, 0, read)
                                        val percent = expected?.let { (count * 100 / it).toInt().coerceIn(0, 99) }
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - last >= 200 || count == expected) {
                                            onProgress(percent,count,expected,(count-sampled)*1000/(now-last).coerceAtLeast(1))
                                            last = now
                                            sampled = count
                                        }
                                    }
                                }
                            }
                            if (count == 0L || (expected != null && expected != count)) {
                                throw IOException("Incomplete APK")
                            }
                            null
                        }
                        else -> throw IOException("Unable to download APK")
                    }
                }
                if (redirect != null) {
                    url = redirect
                    continue
                }
                ensureActive()
                digest.checkApk(release.sha256)
                val verifiedCode = verify(partial, release.versionCode, release.versionName)
                ensureActive()
                val completed = apkFor(verifiedCode)
                if (!partial.renameTo(completed)) throw IOException("Unable to save APK")
                onProgress(100,completed.length(),completed.length(),0)
                return@coroutineScope CachedUpdate(verifiedCode, release.versionName, completed, release.required)
            }
            throw IOException("Too many APK redirects")
        } finally {
            partial.delete()
        }
    }

    fun apkFor(version: Long): File = File(folder, "billio-$version.apk")

    fun verify(file: File, targetVersion: Long, targetName: String? = null): Long {
        val installed = manager.getPackageInfo(context.packageName, signatureFlags)
        val downloaded = manager.getPackageArchiveInfo(file.absolutePath, signatureFlags)
            ?: throw IOException("Unreadable APK")
        val downloadedVersion = PackageInfoCompat.getLongVersionCode(downloaded)
        if (downloaded.packageName != context.packageName || (if (targetVersion == 0L) downloaded.versionName != targetName else downloadedVersion != targetVersion) ||
            downloadedVersion <= PackageInfoCompat.getLongVersionCode(installed)) {
            throw IOException("Unexpected APK identity")
        }
        val knownSigners = signerDigests(installed)
        if (knownSigners.isEmpty() || knownSigners != signerDigests(downloaded)) throw IOException("Unexpected APK signer")
        return downloadedVersion
    }

    fun installIntent(apk: CachedUpdate): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk.file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("Billio APK", uri) }
    }

    fun cleanObsolete(installedVersion: Long) {
        val cutoff = System.currentTimeMillis() - PART_LIFETIME_MS
        folder.listFiles()?.forEach { file ->
            val version = UPDATE_APK_NAME.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
            if ((version != null && version <= installedVersion) ||
                (file.name.startsWith("billio-part-") && file.lastModified() < cutoff)) {
                file.delete()
            }
        }
    }

    @Suppress("DEPRECATION")
    private val signatureFlags: Int
        get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<List<Byte>> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toList()
        }.toSet()
    }
}

class UpdateReplacementReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        @Suppress("DEPRECATION")
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        UpdateFiles(context).cleanObsolete(PackageInfoCompat.getLongVersionCode(installed))
    }
}

class UpdateApkProvider : FileProvider()
