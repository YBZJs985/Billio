package com.foldledger.app.core.update

import com.foldledger.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.json.JSONObject
import java.io.IOException
import java.net.URL

internal enum class UpdateChannel { PUBLIC_GITHUB, PUBLIC_GATEWAY, BETA_PGYER }

internal enum class UpdateDeliveryMode { IN_APP_DIRECT, PGYER_WEB, LANZOU_BACKUP }

internal sealed interface PublicClaimResult {
    data object NoUpdate : PublicClaimResult
    data class InAppDirect(val release: UpdateRelease) : PublicClaimResult
    data class ExternalWeb(val url: String, val clipboardCode: String? = null, val isBackup: Boolean = false) : PublicClaimResult
}

internal data class UpdateReleaseInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val downloadUrl: URL,
    val sizeBytes: Long?,
    val required: Boolean,
    val channel: UpdateChannel = UpdateChannel.PUBLIC_GITHUB,
    val releasePage: String? = null,
    val sha256: String? = null,
    val r2Url: URL? = null,
    val backupUrl: String? = null,
    val backupCode: String? = null,
    val deliveryMode: UpdateDeliveryMode = UpdateDeliveryMode.IN_APP_DIRECT,
    val claimUrl: String? = null,
    val webDownloadUrl: String? = null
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

private val r2ApkLink = Regex("""https://[A-Za-z0-9.-]+\.(?:r2|pages|workers)\.dev/[A-Za-z0-9_./-]+\.apk""")
private val labeledCloudflareLink = Regex("""(?i)(?:cloudflare|cf|国内)\s*加速(?:下载)?[：:\s]*(https://[A-Za-z0-9.-]+/[A-Za-z0-9_./-]+\.apk)""")
private val lanzouLink = Regex("""https://[A-Za-z0-9-]+\.(?:lanzou[a-z]{0,2}|lanz[a-z])\.com/[A-Za-z0-9_/-]+""")
private val labeledBackupLink = Regex("""(?:蓝奏云(?:备用下载)?|备用下载)[：:\s]*(https://[A-Za-z0-9.-]+/[A-Za-z0-9_./-]+)""")
private val backupPassword = Regex("""(?:提取码|访问密码|密码)[：:\s*`"'【\[]*([A-Za-z0-9]{4,8})""")
private val safeApkFileName = Regex("""[A-Za-z0-9_.-]+\.apk""")

internal fun parseR2Url(
    notes: String,
    assetFileName: String,
    configuredBase: String = BuildConfig.R2_DOWNLOAD_BASE_URL
): URL? {
    val explicit = labeledCloudflareLink.find(notes)?.groupValues?.get(1) ?: r2ApkLink.find(notes)?.value
    explicit?.let { found ->
        return runCatching { URL(found).also(::requireUpdateHttps) }.getOrNull()
    }
    val base = configuredBase.trim().trimEnd('/')
    if (base.isEmpty() || !safeApkFileName.matches(assetFileName)) return null
    return runCatching {
        val baseUrl = URL(base).also(::requireUpdateHttps)
        if (baseUrl.query != null || baseUrl.ref != null) return null
        URL("$base/$assetFileName").also(::requireUpdateHttps)
    }.getOrNull()
}

internal fun parseBackupDownload(
    notes: String,
    configuredUrl: String = BuildConfig.BACKUP_DOWNLOAD_URL
): Pair<String, String?>? {
    val match = lanzouLink.find(notes) ?: labeledBackupLink.find(notes)
    match?.let { found ->
        val rawUrl = if (found.groupValues.size > 1 && found.groupValues[1].isNotEmpty()) found.groupValues[1] else found.value
        val valid = runCatching { URL(rawUrl).also(::requireUpdateHttps).toExternalForm() }.getOrNull()
            ?: return@let
        val tail = notes.substring(found.range.last + 1, minOf(notes.length, found.range.last + 48))
        val code = backupPassword.find(tail)?.groupValues?.get(1)
        return valid to code
    }
    val raw = configuredUrl.trim()
    if (raw.isEmpty()) return null
    val parts = raw.split('|', limit = 2)
    val urlText = parts[0].trim()
    val valid = runCatching { URL(urlText).also(::requireUpdateHttps).toExternalForm() }.getOrNull() ?: return null
    val code = parts.getOrNull(1)?.trim()?.takeIf { it.matches(Regex("[A-Za-z0-9]{4,8}")) }
    return valid to code
}

internal fun parseGithub(
    json: JSONObject,
    current: Long,
    name: String,
    r2Base: String = BuildConfig.R2_DOWNLOAD_BASE_URL,
    backupDefault: String = BuildConfig.BACKUP_DOWNLOAD_URL
): UpdateRelease? {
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
    val digest = apk.optString("digest").takeIf {
        it.matches(Regex("sha256:[0-9a-fA-F]{64}"))
    }?.substringAfter(':')?.lowercase()
    val r2 = if (digest != null) parseR2Url(notes, apk.getString("name"), r2Base) else null
    val backup = parseBackupDownload(notes, backupDefault)
    return UpdateRelease(build ?: 0L, tag.removePrefix("v"), notes.trim().take(6000),
        githubUrl(apk.getString("browser_download_url")), apk.optLong("size").takeIf { it > 0 },
        false, releasePage = page, sha256 = digest, r2Url = r2,
        backupUrl = backup?.first, backupCode = backup?.second)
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

internal class PublicGatewayUpdateSource(
    private val gatewayBaseUrl: String,
    private val fallback: UpdateSource
) : UpdateSource {
    override suspend fun check(currentVersionCode: Long): UpdateRelease? {
        val base = gatewayBaseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return fallback.check(currentVersionCode)
        return try {
            val json = request(
                "$base/public-check",
                JSONObject()
                    .put("currentVersionName", BuildConfig.VERSION_NAME)
                    .put("currentVersionCode", currentVersionCode)
            )
            parsePublicGatewayCheck(json, currentVersionCode, "$base/public-claim")
                ?.withHistory(BuildConfig.VERSION_NAME.substringBefore("-")) {
                    json.optJSONArray("history") ?: org.json.JSONArray()
                }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            fallback.check(currentVersionCode)
        }
    }
}

private fun parseSafeHttpsUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    return runCatching { URL(value).also(::requireUpdateHttps).toExternalForm() }.getOrNull()
}

private fun parseSafeBackupCode(raw: String?): String? =
    raw?.trim()?.takeIf { it.matches(Regex("[A-Za-z0-9]{4,8}")) }

internal fun parsePublicGatewayCheck(
    json: JSONObject,
    current: Long,
    claimUrl: String,
    backupDefault: String = BuildConfig.BACKUP_DOWNLOAD_URL
): UpdateRelease? {
    if (!json.optBoolean("ok")) throw IOException()
    if (!json.getBoolean("hasUpdate")) return null
    val code = json.getLong("versionCode")
    if (code <= 0) throw IOException()
    if (code <= current) return null
    val webUrl = parseSafeHttpsUrl(json.optString("pgyerWebUrl")) ?: throw IOException()
    val claim = parseSafeHttpsUrl(claimUrl) ?: throw IOException()
    val fallbackBackup = parseBackupDownload("", backupDefault)
    val backupUrl = parseSafeHttpsUrl(json.optString("backupUrl")) ?: fallbackBackup?.first
    val backupCode = parseSafeBackupCode(json.optString("backupCode"))
        ?: if (backupUrl == fallbackBackup?.first) fallbackBackup?.second else null
    val mode = when (json.optString("deliveryMode")) {
        "api_direct" -> UpdateDeliveryMode.IN_APP_DIRECT
        "lanzou_backup" -> if (backupUrl != null) UpdateDeliveryMode.LANZOU_BACKUP else UpdateDeliveryMode.PGYER_WEB
        else -> UpdateDeliveryMode.PGYER_WEB
    }
    return UpdateRelease(
        versionCode = code,
        versionName = json.getString("versionName").take(80),
        notes = json.optString("updateLog").take(6000),
        downloadUrl = URL(webUrl),
        sizeBytes = json.optLong("fileSizeBytes").takeIf { it > 0 },
        required = json.optBoolean("forceUpdate"),
        channel = UpdateChannel.PUBLIC_GATEWAY,
        releasePage = webUrl,
        backupUrl = backupUrl,
        backupCode = backupCode,
        deliveryMode = mode,
        claimUrl = claim,
        webDownloadUrl = webUrl
    )
}

internal fun parsePublicClaim(json: JSONObject, base: UpdateRelease, current: Long): PublicClaimResult {
    if (!json.optBoolean("ok")) throw IOException()
    if (!json.optBoolean("hasUpdate", true)) return PublicClaimResult.NoUpdate
    val webUrl = parseSafeHttpsUrl(json.optString("webUrl"))
        ?: parseSafeHttpsUrl(json.optString("pgyerWebUrl"))
        ?: base.webDownloadUrl
    val backupUrl = parseSafeHttpsUrl(json.optString("backupUrl")) ?: base.backupUrl
    val backupCode = parseSafeBackupCode(json.optString("backupCode"))
        ?: if (backupUrl == base.backupUrl) base.backupCode else null
    return when (json.optString("mode")) {
        "api_direct" -> {
            val code = json.optLong("versionCode", base.versionCode)
            if (code <= current) return PublicClaimResult.NoUpdate
            val direct = URL(json.getString("downloadUrl")).also(::requireUpdateHttps)
            val versionName = json.optString("versionName").takeIf { it.isNotBlank() }?.take(80) ?: base.versionName
            val sizeBytes = json.optLong("fileSizeBytes").takeIf { it > 0 } ?: base.sizeBytes
            PublicClaimResult.InAppDirect(
                base.copy(
                    versionCode = code,
                    versionName = versionName,
                    downloadUrl = direct,
                    sizeBytes = sizeBytes,
                    required = json.optBoolean("forceUpdate", base.required),
                    releasePage = webUrl ?: base.releasePage,
                    backupUrl = backupUrl,
                    backupCode = backupCode,
                    deliveryMode = UpdateDeliveryMode.IN_APP_DIRECT,
                    webDownloadUrl = webUrl
                )
            )
        }
        "pgyer_web" -> {
            val target = webUrl ?: throw IOException()
            PublicClaimResult.ExternalWeb(target, clipboardCode = null, isBackup = false)
        }
        "lanzou_backup" -> {
            val target = backupUrl ?: webUrl ?: throw IOException()
            val isBackup = target == backupUrl
            PublicClaimResult.ExternalWeb(target, clipboardCode = if (isBackup) backupCode else null, isBackup = isBackup)
        }
        else -> throw IOException()
    }
}

internal suspend fun claimPublicDownload(
    release: UpdateRelease,
    currentVersionCode: Long,
    currentVersionName: String = BuildConfig.VERSION_NAME
): PublicClaimResult {
    val endpoint = release.claimUrl ?: throw IOException("Missing claim endpoint")
    val json = request(
        endpoint,
        JSONObject()
            .put("currentVersionCode", currentVersionCode)
            .put("currentVersionName", currentVersionName)
            .put("targetVersionCode", release.versionCode)
    )
    return parsePublicClaim(json, release, currentVersionCode)
}
