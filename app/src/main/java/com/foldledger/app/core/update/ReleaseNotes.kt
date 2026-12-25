package com.foldledger.app.core.update

import org.json.JSONArray
import kotlinx.coroutines.CancellationException

private data class ReleaseNumber(val major: Int, val minor: Int, val patch: Int) : Comparable<ReleaseNumber> {
    override fun compareTo(other: ReleaseNumber) = compareValuesBy(this, other,
        ReleaseNumber::major, ReleaseNumber::minor, ReleaseNumber::patch)
    override fun toString() = "$major.$minor.$patch"
}

private fun version(value: String): ReleaseNumber? {
    val parts = value.trim().removePrefix("v").split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
    return if (parts.size == 3) ReleaseNumber(parts[0],parts[1],parts[2]) else null
}

private val highlights = mapOf(
    "0.1.96" to "新增专款荷包与到期核销，优化权限指引",
    "0.1.97" to "优化应用更新与内测切换",
    "0.1.98" to "新增桌面小组件、转账与项目报销，优化自动记账"
)

internal fun needsHistory(current: String, latest: String): Boolean {
    val a = version(current) ?: return false
    val b = version(latest) ?: return false
    return b > a && (b.major != a.major || b.minor != a.minor || b.patch - a.patch > 1)
}

private fun shortNotes(raw: String): List<String> = raw.lineSequence()
    .map { it.trim().trimStart('•','-','·','*',' ','#').replace("**","") }
    .filter { it.isNotBlank() && !it.contains("://") &&
        !Regex("""(?i)^(?:(?:sha256|sha|apk|build|versionCode|下载|安装说明|更新日志|更新内容|蓝奏云|备用下载|国内加速|cloudflare\s*加速|cf\s*加速)(?:[：:\s]|$)|v?\d+\.\d+\.\d+$)""").containsMatchIn(it) &&
        !Regex("""^(?:访问|网盘|备用|提取)?(?:密码|提取码)(?:[：:\s]|$)""").containsMatchIn(it) }
    .map { it.substringBefore("。").trim().let { line -> if (line.length > 48) line.take(47) + "…" else line } }
    .filter { it.isNotBlank() }.distinct().toList()

internal fun historyNotes(current: String, latest: String, notes: String, releases: JSONArray = JSONArray()): String {
    val from = version(current)
    val to = version(latest)
    val top = shortNotes(notes)
    val output = top.toMutableList()
    val history = highlights.toMutableMap()
    if (from != null && to != null && needsHistory(current, latest)) {
        for (index in 0 until releases.length()) {
            val release = releases.optJSONObject(index) ?: continue
            if (release.optBoolean("draft") || release.optBoolean("prerelease") || release.isNull("body")) continue
            val tag = version(release.optString("tag_name")) ?: continue
            val summary = shortNotes(release.optString("body")).take(2).joinToString("，").take(45)
            if (summary.isNotBlank()) history.putIfAbsent(tag.toString(), summary)
        }
        history.mapNotNull { (tag, summary) -> version(tag)?.let { it to summary } }
            .filter { (v, _) -> v > from && v < to }.sortedByDescending { it.first }
            .forEach { (v, summary) ->
                if (summary !in top && "v$v · " !in notes) output.add("v$v · $summary")
            }
    }
    return output.joinToString("\n").ifBlank { notes.trim().take(300) }
}

internal suspend fun UpdateRelease.withHistory(current: String, load: suspend () -> JSONArray): UpdateRelease {
    val past = if (needsHistory(current, versionName)) try { load() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { JSONArray() }
    else JSONArray()
    return copy(notes = historyNotes(current, versionName, notes, past))
}
