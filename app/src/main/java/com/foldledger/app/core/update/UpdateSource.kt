package com.foldledger.app.core.update

import com.foldledger.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import java.io.IOException
import java.net.URL

internal enum class UpdateChannel { PUBLIC_GITHUB, BETA_PGYER }

internal data class UpdateReleaseInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val downloadUrl: URL,
    val sizeBytes: Long?,
    val required: Boolean,
    val channel: UpdateChannel = UpdateChannel.PUBLIC_GITHUB,
    val releasePage: String? = null,
    val sha256: String? = null
)

internal typealias UpdateRelease = UpdateReleaseInfo

internal fun interface UpdateSource {
    suspend fun check(currentVersionCode: Long): UpdateRelease?
}

internal class InvalidBeta : IOException()
internal class MissingSource : IOException()
internal class MissingApk : IOException()

private suspend fun request(endpoint: String, body: JSONObject? = null) = JSONObject(requestText(endpoint, body))
private suspend fun requestText(endpoint: String, body: JSONObject? = null) = runInterruptible(Dispatchers.IO) {
    if (endpoint.isBlank()) throw MissingSource()
    withUpdateConnection(URL(endpoint)) { connection ->
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "Billio/" + BuildConfig.VERSION_NAME)
        if (body == null) {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
        } else {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val bytes = body.toString().toByteArray()
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val status = connection.responseCode
        if (body != null && status in listOf(401, 403)) throw InvalidBeta()
        if (body == null && status == 404) throw MissingApk()
        if (status != 200) throw IOException()
        val output = java.io.ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (output.size() + read > 1024 * 1024) throw IOException()
                output.write(buffer, 0, read)
            }
        }
        output.toString("UTF-8")
    }
}

internal class GitHubReleaseUpdateSource(private val repo: String) : UpdateSource {
    override suspend fun check(currentVersionCode: Long): UpdateRelease? {
        if (!Regex("""[\w-]+/[\w.-]+""").matches(repo)) throw MissingSource()
        val json = request("https://api.github.com/repos/$repo/releases/latest")
        val current = BuildConfig.VERSION_NAME.substringBefore("-")
        return parseGithub(json, currentVersionCode, current)?.withHistory(current) {
            org.json.JSONArray(requestText("https://api.github.com/repos/$repo/releases?per_page=50"))
        }
    }
}

private val buildMarker = Regex("""(?i)(?:^|[\s_(-])(?:b|build|versionCode)[:= #_-]*(\d+)\b""")
private val semver = Regex("""^v?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$""")
private fun versionParts(value: String) = semver.matchEntire(value)?.groupValues?.drop(1)
    ?.map { it.toInt() } ?: throw IOException()

internal fun parseGithub(json: JSONObject, current: Long, name: String): UpdateRelease? {
    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
    val tag = json.getString("tag_name").trim()
    val notes = json.optString("body").takeUnless { json.isNull("body") }.orEmpty()
    val assets = json.optJSONArray("assets") ?: throw MissingApk()
    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
        .filter {
            val file = it.optString("name").lowercase()
            file.endsWith(".apk") && listOf("debug","unsigned","preview","uilab","simulator","probe").none(file::contains)
        }.maxByOrNull { if ("universal" in it.getString("name").lowercase()) 1 else 0 } ?: throw MissingApk()
    val build = sequenceOf(apk.getString("name"), tag, notes).mapNotNull {
        buildMarker.find(it)?.groupValues?.get(1)?.toLong()
    }.firstOrNull()
    if (build != null) {
        if (build <= current) return null
    } else {
        val comparison = versionParts(tag).zip(versionParts(name.substringBefore("-")))
            .firstOrNull { (l, r) -> l != r } ?: return null
        if (comparison.first < comparison.second) return null
    }
    fun githubUrl(value: String) = URL(value).also {
        requireUpdateHttps(it)
        if (it.host != "github.com") throw IOException()
    }
    val page = json.optString("html_url").takeIf { it.isNotBlank() }?.let { githubUrl(it).toString() }
    return UpdateRelease(build ?: 0L, tag.removePrefix("v"), notes.trim().take(6000),
        githubUrl(apk.getString("browser_download_url")), apk.optLong("size").takeIf { it > 0 },
        false, releasePage = page, sha256 = apk.optString("digest").takeIf {
            it.matches(Regex("sha256:[0-9a-fA-F]{64}"))
        }?.substringAfter(':')?.lowercase())
}

internal class PgyerProxyUpdateSource(private val endpoint: String, private val password: String) : UpdateSource {
    override suspend fun check(currentVersionCode: Long): UpdateRelease? {
        val json = request(endpoint, JSONObject().put("password", password).put("currentVersionName", BuildConfig.VERSION_NAME)
            .put("currentVersionCode", currentVersionCode))
        return parseProxy(json, currentVersionCode)?.withHistory(BuildConfig.VERSION_NAME.substringBefore("-")) {
            json.optJSONArray("history") ?: org.json.JSONArray()
        }
    }
}

internal fun parseProxy(json: JSONObject, current: Long): UpdateRelease? {
    if (!json.optBoolean("ok")) throw IOException()
    if (!json.getBoolean("hasUpdate")) return null
    val code = json.getLong("versionCode")
    if (code <= 0) throw IOException()
    if (code <= current) return null
    return UpdateRelease(code, json.getString("versionName").take(80), json.optString("updateLog").take(6000),
        URL(json.getString("downloadUrl")).also(::requireUpdateHttps),
        json.optLong("fileSizeBytes").takeIf { it > 0 }, json.optBoolean("forceUpdate"), UpdateChannel.BETA_PGYER)
}
