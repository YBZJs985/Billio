package com.foldledger.app.core.update

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class UpdateSourceTest {
    @Test fun missedReleasesAreCompactDescendingAndExclusive() {
        val notes = historyNotes("0.1.95", "0.1.98", "新增项目报销。长篇细节\n- 优化自动记账\n- 优化自动记账")
        assertEquals(listOf("新增项目报销", "优化自动记账", "v0.1.97 · 优化应用更新与内测切换",
            "v0.1.96 · 新增专款荷包与到期核销，优化权限指引"), notes.lines())
        assertEquals("更新", historyNotes("0.1.97", "0.1.98", "更新"))
        assertEquals("更新", historyNotes("0.1.98", "0.1.98", "更新"))
        val releases = org.json.JSONArray("""[{"tag_name":"v0.1.99","body":"- 新增提醒"},
            {"tag_name":"v0.1.100","body":"不显示","prerelease":true},
            {"tag_name":"v0.1.101","body":"优化明细"},
            {"tag_name":"v0.1.102","body":"不显示","draft":true}]""")
        assertEquals("最新\nv0.1.101 · 优化明细\nv0.1.99 · 新增提醒",
            historyNotes("0.1.98", "0.1.103", "最新", releases))
        assertEquals(notes, historyNotes("0.1.95", "0.1.98", notes))
    }

    private fun github(tag: String = "v0.1.97", file: String = "Billio.apk") = JSONObject("""
        {"tag_name":"$tag","body":"改进","html_url":"https://github.com/a/b/releases/tag/$tag",
        "assets":[{"name":"debug.apk"},{"name":"unsigned.apk"},
        {"name":"$file","size":123,"browser_download_url":"https://github.com/a/b/releases/download/v/app.apk"}]}
    """)
    private fun publicApk(): UpdateRelease {
        val json = github("v0.1.98", "Billio-v0.1.98-b106.apk")
        json.getJSONArray("assets").getJSONObject(2).put("digest", "sha256:" + "a".repeat(64))
        return parseGithub(json, 105, "0.1.98")!!
    }

    @Test fun onlyAuthenticatedPublicAssetsCanBeMirrored() {
        val release = publicApk()
        assertEquals("gh-proxy.com", release.mirrorUrl()?.host)
        assertNull(release.copy(channel = UpdateChannel.BETA_PGYER).mirrorUrl())
        assertNull(release.copy(sha256 = null).mirrorUrl())
        assertNull(release.copy(downloadUrl = java.net.URL("${release.downloadUrl}?token=private")).mirrorUrl())
        assertEquals(106L, release.versionCode)
    }

    @Test fun fastMirrorFallsBackOnDigestMismatch() = runBlocking {
        val seen = mutableListOf<DownloadRoute>()
        val result = publicApk().fetchByRoute(DownloadRoute.AUTO, { it.host == "gh-proxy.com" }) { route, _ ->
            seen += route
            if (route == DownloadRoute.MIRROR) java.security.MessageDigest.getInstance("SHA-256").checkApk(publicApk().sha256)
            route
        }
        assertEquals(DownloadRoute.DIRECT, result)
        assertEquals(listOf(DownloadRoute.MIRROR, DownloadRoute.DIRECT), seen)
    }

    @Test fun directFailureTriesMirrorAndExplicitChoiceDoesNotProbe() = runBlocking {
        val release = publicApk()
        assertEquals(DownloadRoute.MIRROR, release.fetchByRoute(DownloadRoute.AUTO, { it.host == "github.com" }) { route, _ ->
            if (route == DownloadRoute.DIRECT) throw IOException()
            route
        })
        for (choice in listOf(DownloadRoute.MIRROR, DownloadRoute.DIRECT)) {
            assertEquals(choice, release.fetchByRoute(choice, { error("unexpected probe") }) { route, _ -> route })
        }
        val beta = release.copy(channel = UpdateChannel.BETA_PGYER)
        assertEquals(beta.downloadUrl, beta.fetchByRoute(DownloadRoute.AUTO, { error("beta probe") }) { _, url -> url })
    }

    @Test fun cancelDoesNotRetry() = runBlocking {
        var attempts = 0
        try {
            publicApk().fetchByRoute<Unit>(DownloadRoute.AUTO, { true }) { _, _ ->
                attempts++
                throw kotlinx.coroutines.CancellationException()
            }
            fail()
        } catch (_: kotlinx.coroutines.CancellationException) { assertEquals(1, attempts) }
    }

    @Test fun preferBuild() {
        val json = github("v0.1.97-b16")
        assertEquals(16L, parseGithub(json, 15, "0.1.97")!!.versionCode)
        assertNull(parseGithub(json, 16, "0.1.90"))
        assertEquals(17L, parseGithub(github(file="Billio-v0.1.97-b17.apk"), 16, "0.1.97")!!.versionCode)
        assertEquals(18L, parseGithub(github().put("body","versionCode: 18"), 17, "0.1.97")!!.versionCode)
    }
    @Test fun strictVersion() {
        assertEquals("改进", parseGithub(github(), 99, "0.1.9")!!.notes)
        assertNull(parseGithub(github(), 1, "0.1.97"))
        assertNull(parseGithub(github(), 1, "0.2.0"))
        assertNull(parseGithub(github().put("prerelease",true), 1, "0.1.3"))
        assertThrows(IOException::class.java) { parseGithub(github("v0.1.99-beta"), 1, "0.1.97") }
    }
    @Test fun missingOrUnsafe() {
        assertThrows(MissingApk::class.java) { parseGithub(github(file="notes.txt"), 1, "0.1.96") }
        assertThrows(IOException::class.java) {
            parseGithub(github().apply { getJSONArray("assets").getJSONObject(2)
                .put("browser_download_url","http://github.com/file") }, 1, "0.1.96")
        }
    }
    @Test fun betaResponse() {
        val json = JSONObject("""{"ok":true,"hasUpdate":true,"versionCode":99,"versionName":"0.1.97",
          "downloadUrl":"https://www.pgyer.com/file?sig=test","forceUpdate":true,"fileSizeBytes":123}""")
        val info = parseProxy(json, 98)!!
        assertEquals(UpdateChannel.BETA_PGYER,info.channel)
        assertTrue(info.required)
        assertEquals(123L,info.sizeBytes)
        assertNull(parseProxy(json,99))
        assertNull(parseProxy(json,100))
        assertThrows(IOException::class.java) { parseProxy(json.put("downloadUrl","http://example.com"),98) }
        assertNull(parseProxy(json.put("hasUpdate",false),98))
        assertThrows(IOException::class.java) { parseProxy(json.put("ok",false),98) }
    }
    @Test fun exactlyTen() {
        val taps = LogoTaps()
        repeat(9) { assertFalse(taps.tap(it.toLong())) }
        repeat(9) { assertFalse(taps.tap(2010L + it)) }
        assertTrue(taps.tap(4018))
        assertFalse(taps.tap(4019))
    }
    @Test fun routeAndRevoke() = runBlocking {
        val vault = object : BetaVault {
            var data: String? = null
            var blocked = false
            override fun read() = data
            override fun save(value: String?) { if (blocked) throw IOException(); data = value }
        }
        var publicCalls = 0
        var revoked = false
        fun repository() = UpdateRepository(vault, UpdateSource { publicCalls++; null }) { password ->
            UpdateSource { if (revoked || password != "sample") throw InvalidBeta(); null }
        }
        val repo = repository()
        repo.check(98)
        assertEquals(1, publicCalls)
        assertTrue(runCatching { repo.unlock("invalid",98) }.exceptionOrNull() is InvalidBeta)
        assertNull(vault.data)
        repo.unlock("sample",98)
        assertTrue(repo.beta.value)
        val next = repository()
        next.check(98)
        assertTrue(next.beta.value)
        assertEquals(1,publicCalls)
        vault.blocked = true
        assertTrue(runCatching { next.disable() }.isFailure)
        assertTrue(next.beta.value)
        vault.blocked = false
        next.disable()
        assertNull(vault.data)
        assertFalse(next.beta.value)
        next.check(98)
        assertEquals(2,publicCalls)
        next.unlock("sample",98)
        revoked = true
        assertTrue(runCatching { next.check(98) }.exceptionOrNull() is InvalidBeta)
        assertFalse(next.beta.value)
        assertNull(vault.data)
        next.check(98)
        assertEquals(3,publicCalls)
    }
}
