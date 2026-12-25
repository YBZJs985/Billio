package com.foldledger.app.core.update

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.IOException
import java.net.URL
import java.security.MessageDigest

internal enum class DownloadRoute(val label: String) {
    AUTO("自动"), MIRROR("加速"), DIRECT("GitHub")
}

// Only public, unsigned release URLs with a digest from the original GitHub API.
internal fun UpdateRelease.mirrorUrl(): URL? {
    if (channel != UpdateChannel.PUBLIC_GITHUB || sha256 == null) return null
    r2Url?.let { return it }
    val url = downloadUrl.toExternalForm()
    if (!Regex("https://github[.]com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases/download/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+[.]apk").matches(url)) return null
    return URL("https://gh-proxy.com/$url")
}

internal fun UpdateRelease.mirrorSourceLabel(): String = if (r2Url != null) "Cloudflare" else "GH-Proxy"

internal fun MessageDigest.checkApk(expected: String?) {
    if (expected == null) return
    val actual = digest().joinToString("") { "%02x".format(it) }
    if (actual != expected) throw IOException("APK digest mismatch")
}

private suspend fun probe(start: URL): Boolean {
    var url = start
    repeat(6) {
        currentCoroutineContext().ensureActive()
        val redirect = withUpdateConnection(url) { connection ->
            connection.connectTimeout = 2500
            connection.readTimeout = 2500
            connection.setRequestProperty("Range", "bytes=0-65535")
            when (connection.responseCode) {
                301,302,303,307,308 -> URL(url, connection.getHeaderField("Location") ?: return false)
                200,206 -> {
                    connection.inputStream.use { input ->
                        val buf = ByteArray(65536)
                        var n = 0
                        while (n < buf.size) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buf, n, buf.size - n)
                            if (read <= 0) return false
                            n += read
                        }
                        return buf[0] == 0x50.toByte() && buf[1] == 0x4b.toByte()
                    }
                }
                else -> return false
            }
        }
        url = redirect
    }
    return false
}

internal suspend fun <T> UpdateRelease.fetchByRoute(
    choice: DownloadRoute,
    test: suspend (URL) -> Boolean = ::probe,
    fetch: suspend (DownloadRoute, URL) -> T
): T = coroutineScope {
    val mirror = mirrorUrl()
    if (mirror == null || choice == DownloadRoute.DIRECT) return@coroutineScope fetch(DownloadRoute.DIRECT, downloadUrl)
    if (choice == DownloadRoute.MIRROR) return@coroutineScope fetch(choice, mirror)
    val candidates = listOf(DownloadRoute.DIRECT to downloadUrl, DownloadRoute.MIRROR to mirror)
    val results = Channel<Pair<Int, Boolean>>(2)
    val jobs = candidates.mapIndexed { index, (_, url) ->
        launch(Dispatchers.IO) {
            val ok = try { test(url) } catch (_: IOException) { false }
            results.trySend(index to ok)
        }
    }
    // With two routes a failed probe immediately selects the other one.
    val first = withTimeoutOrNull(3500L) {
        val (index, ok) = results.receive()
        if (ok) index else 1 - index
    } ?: 0
    jobs.forEach { it.cancel() }
    suspend fun attempt(index: Int): T {
        currentCoroutineContext().ensureActive()
        return fetch(candidates[index].first, candidates[index].second)
    }
    try { attempt(first) } catch (_: IOException) { attempt(1 - first) }
}
