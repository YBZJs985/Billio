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
        return parseGithub(json, 105, "0.1.98", r2Base = "", backupDefault = "")!!
    }

    @Test fun onlyAuthenticatedPublicAssetsCanBeMirrored() {
        val release = publicApk()
        assertEquals("gh-proxy.com", release.mirrorUrl()?.host)
        assertEquals("GH-Proxy", release.mirrorSourceLabel())
        assertNull(release.copy(channel = UpdateChannel.BETA_PGYER).mirrorUrl())
        assertNull(release.copy(sha256 = null).mirrorUrl())
        assertNull(release.copy(downloadUrl = java.net.URL("${release.downloadUrl}?token=private")).mirrorUrl())
        assertEquals(106L, release.versionCode)
    }

    @Test fun r2AndLanzouLinksWorkWithDigestAndNotesFiltering() {
        val body = """
            - 优化对话记账分类与账户识别
            - 修复含卡字消费被误拦截
            国内加速：https://pub-1234abcd.r2.dev/Billio-v0.1.101-b115.apk
            蓝奏云备用下载：https://wwx.lanzout.com/b0abc123 密码：bill
        """.trimIndent()
        val json = github("v0.1.101", "Billio-v0.1.101-b115.apk").put("body", body)
        json.getJSONArray("assets").getJSONObject(2).put("digest", "sha256:" + "b".repeat(64))

        val withDigest = parseGithub(json, 114, "0.1.100", r2Base = "", backupDefault = "")!!
        assertEquals("https://pub-1234abcd.r2.dev/Billio-v0.1.101-b115.apk", withDigest.mirrorUrl()?.toExternalForm())
        assertEquals("Cloudflare", withDigest.mirrorSourceLabel())
        assertEquals("https://wwx.lanzout.com/b0abc123", withDigest.backupUrl)
        assertEquals("bill", withDigest.backupCode)

        // Release notes filter strips download URLs and password lines without dropping real feature lines
        val filtered = historyNotes("0.1.100", "0.1.101", body + "\n- 密码锁支持自定义时长\n访问密码：bill")
        assertFalse(filtered, filtered.contains("r2.dev") || filtered.contains("lanzou") || filtered.contains("访问密码"))
        assertTrue(filtered, filtered.contains("优化对话记账分类与账户识别") && filtered.contains("密码锁支持自定义时长"))

        // Configured base URL & fixed backup folder fallback when body does not contain links
        val plain = github("v0.1.101", "Billio-v0.1.101-b115.apk").put("body", "优化对话记账")
        plain.getJSONArray("assets").getJSONObject(2).put("digest", "sha256:" + "c".repeat(64))
        val fromConfig = parseGithub(plain, 114, "0.1.100",
            r2Base = "https://pub-demo.r2.dev/", backupDefault = "https://wwx.lanzoui.com/b0fixed|1234")!!
        assertEquals("https://pub-demo.r2.dev/Billio-v0.1.101-b115.apk", fromConfig.mirrorUrl()?.toExternalForm())
        assertEquals("https://wwx.lanzoui.com/b0fixed", fromConfig.backupUrl)
        assertEquals("1234", fromConfig.backupCode)

        // Without GitHub SHA-256 digest, R2 mirror must remain disabled for integrity
        val noDigest = github("v0.1.101", "Billio-v0.1.101-b115.apk").put("body", body)
        val parsedNoDigest = parseGithub(noDigest, 114, "0.1.100", r2Base = "https://pub-demo.r2.dev")!!
        assertNull(parsedNoDigest.r2Url)
        assertNull(parsedNoDigest.mirrorUrl())
        assertEquals("https://wwx.lanzout.com/b0abc123", parsedNoDigest.backupUrl)

        // Cloudflare Pages / custom CF acceleration & Lanzou rotating domain support
        val cfBody = """
            - 新增银行缩写扣款支持
            - 下载速度优化
            Cloudflare加速：https://billio-release-cdn.pages.dev/Billio-v0.1.101-b115.apk
            蓝奏云备用下载：https://wwx.lanzv.com/b0xyz789 提取码：**abcd**
        """.trimIndent()
        val cfJson = github("v0.1.101", "Billio-v0.1.101-b115.apk").put("body", cfBody)
        cfJson.getJSONArray("assets").getJSONObject(2).put("digest", "sha256:" + "d".repeat(64))
        val parsedCf = parseGithub(cfJson, 114, "0.1.100", r2Base = "", backupDefault = "")!!
        assertEquals("https://billio-release-cdn.pages.dev/Billio-v0.1.101-b115.apk", parsedCf.mirrorUrl()?.toExternalForm())
        assertEquals("Cloudflare", parsedCf.mirrorSourceLabel())
        assertEquals("https://wwx.lanzv.com/b0xyz789", parsedCf.backupUrl)
        assertEquals("abcd", parsedCf.backupCode)
        val filteredCf = historyNotes("0.1.100", "0.1.101", cfBody)
        assertFalse(filteredCf, filteredCf.contains("pages.dev") || filteredCf.contains("lanzv"))
        assertTrue(filteredCf, filteredCf.contains("新增银行缩写扣款支持") && filteredCf.contains("下载速度优化"))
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

    @Test fun publicGatewayCheckAndClaimEnforceThreeTiers() = runBlocking {
        val checkJson = JSONObject("""
            {
              "ok": true,
              "hasUpdate": true,
              "versionCode": 120,
              "versionName": "0.1.103",
              "updateLog": "新增杭州市民卡自动记账",
              "fileSizeBytes": 57062543,
              "forceUpdate": false,
              "deliveryMode": "api_direct",
              "pgyerWebUrl": "https://www.pgyer.com/billiozhediejizhang",
              "backupUrl": "https://wwbqm.lanzouv.com/b019whc70f",
              "backupCode": "9cf3"
            }
        """.trimIndent())
        val direct = parsePublicGatewayCheck(checkJson, 119, "https://billio-updates.pages.dev/public-claim")!!
        assertEquals(UpdateChannel.PUBLIC_GATEWAY, direct.channel)
        assertEquals(UpdateDeliveryMode.IN_APP_DIRECT, direct.deliveryMode)
        assertNull(direct.mirrorUrl())
        assertEquals("https://billio-updates.pages.dev/public-claim", direct.claimUrl)
        assertEquals("https://www.pgyer.com/billiozhediejizhang", direct.webDownloadUrl)
        assertEquals("https://wwbqm.lanzouv.com/b019whc70f", direct.backupUrl)
        assertEquals("9cf3", direct.backupCode)

        val webMode = parsePublicGatewayCheck(
            JSONObject(checkJson.toString()).put("deliveryMode", "pgyer_web"),
            119,
            "https://billio-updates.pages.dev/public-claim"
        )!!
        assertEquals(UpdateDeliveryMode.PGYER_WEB, webMode.deliveryMode)

        val backupMode = parsePublicGatewayCheck(
            JSONObject(checkJson.toString()).put("deliveryMode", "lanzou_backup"),
            119,
            "https://billio-updates.pages.dev/public-claim"
        )!!
        assertEquals(UpdateDeliveryMode.LANZOU_BACKUP, backupMode.deliveryMode)

        // Claim tier 1 -> InAppDirect
        val claimDirect = parsePublicClaim(
            JSONObject("""{"ok":true,"hasUpdate":true,"mode":"api_direct","versionCode":120,"versionName":"0.1.103","downloadUrl":"https://www.pgyer.com/app/installUpdate/11111111111111111111111111111111?sig=abc","fileSizeBytes":57062543}"""),
            direct,
            119
        ) as PublicClaimResult.InAppDirect
        assertEquals("https://www.pgyer.com/app/installUpdate/11111111111111111111111111111111?sig=abc", claimDirect.release.downloadUrl.toExternalForm())

        // Claim tier 2 -> pgyer_web
        val claimWeb = parsePublicClaim(
            JSONObject("""{"ok":true,"hasUpdate":true,"mode":"pgyer_web","webUrl":"https://www.pgyer.com/billiozhediejizhang"}"""),
            direct,
            119
        ) as PublicClaimResult.ExternalWeb
        assertFalse(claimWeb.isBackup)
        assertEquals("https://www.pgyer.com/billiozhediejizhang", claimWeb.url)

        // Claim tier 3 -> lanzou_backup
        val claimBackup = parsePublicClaim(
            JSONObject("""{"ok":true,"hasUpdate":true,"mode":"lanzou_backup","backupUrl":"https://wwbqm.lanzouv.com/b019whc70f","backupCode":"9cf3"}"""),
            direct,
            119
        ) as PublicClaimResult.ExternalWeb
        assertTrue(claimBackup.isBackup)
        assertEquals("9cf3", claimBackup.clipboardCode)

        // Empty gateway base URL falls back immediately to GitHub source
        var fallbackCalls = 0
        val fallbackOnly = PublicGatewayUpdateSource("", UpdateSource { fallbackCalls++; publicApk() })
        assertEquals(106L, fallbackOnly.check(105)!!.versionCode)
        assertEquals(1, fallbackCalls)
    }
}
