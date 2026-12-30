package com.foldledger.app.ui.update

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.update.DownloadRoute
import com.foldledger.app.core.update.UpdateRelease
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.net.URL

@RunWith(AndroidJUnit4::class)
@Config(sdk=[35])
class UpdateCardTest {
    @get:Rule val rule=createComposeRule()
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun narrowLargeFontKeepsLabelsAboveTrack() = verifyProgress(224, 1.6f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun regularProgressStaysOnOneLine() = verifyProgress(328, 1f)

    private fun verifyProgress(width: Int, scale: Float) {
        val release = UpdateRelease(82,"82","",URL("https://example.invalid"),128000000,false)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                Box(Modifier.width(width.dp)) {
                    DownloadProgress(UpdateState.Downloading(release,100,128000000,128000000,123400000))
                }
            }
        }
        val percent = rule.onNodeWithText("100%").assertIsDisplayed()
        val details = rule.onNodeWithText("128.0 / 128.0\u00a0MB · 123.4\u00a0MB/s").assertIsDisplayed()
        val track = rule.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
            .assertHeightIsEqualTo(8.dp).fetchSemanticsNode().boundsInRoot
        for (node in listOf(percent, details)) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            if (node === percent || scale == 1f) Assert.assertEquals(1, layout.lineCount)
            Assert.assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1))
            for (line in 0 until layout.lineCount) {
                Assert.assertFalse(layout.isLineEllipsized(line))
                Assert.assertTrue(layout.getLineRight(line) <= layout.size.width + 1f)
                Assert.assertTrue(layout.getLineBottom(line) <= layout.size.height + 1f)
            }
            Assert.assertTrue(node.fetchSemanticsNode().boundsInRoot.bottom < track.top)
        }
        val a = percent.fetchSemanticsNode().boundsInRoot
        val b = details.fetchSemanticsNode().boundsInRoot
        if (scale == 1f) Assert.assertTrue(a.right <= b.left && a.bottom > b.top)
        else Assert.assertTrue(a.bottom <= b.top)
    }

    @Test fun chooseDeliveryRoute() {
        val selected = mutableStateOf(DownloadRoute.AUTO)
        rule.setContent {
            UpgradeCard("0.1.98", 42986463, "优化更新下载", null, false, false, false,
                false, null, {}, {}, route = selected.value, onRoute = { selected.value = it }) {}
        }
        for (route in listOf(DownloadRoute.MIRROR, DownloadRoute.DIRECT, DownloadRoute.AUTO)) {
            rule.onNodeWithText(route.label).performScrollTo().performClick()
            rule.runOnIdle { Assert.assertEquals(route, selected.value) }
        }
    }

    @Test fun showsBackupDownloadAndCloudflareRouteLabel() {
        val release = UpdateRelease(115, "0.1.101", "优化更新下载", URL("https://example.invalid"), 43000000, false)
        val loading = mutableStateOf<UpdateState.Downloading?>(null)
        val selected = mutableStateOf(DownloadRoute.AUTO)
        rule.setContent {
            UpgradeCard("0.1.101", 43000000, "优化更新下载", loading.value, false, false, false,
                false, null, {}, {}, route = selected.value, onRoute = { selected.value = it },
                backupUrl = "https://wwx.lanzout.com/b0fixed", backupCode = "bill",
                mirrorLabel = "Cloudflare") {}
        }
        rule.onNodeWithText("Cloudflare").performScrollTo().performClick()
        rule.runOnIdle { Assert.assertEquals(DownloadRoute.MIRROR, selected.value) }
        rule.onNodeWithText("蓝奏云备用下载（密码 bill）").performScrollTo().assertIsDisplayed()
        loading.value = UpdateState.Downloading(release, 50, 21500000, 43000000, 4000000, DownloadRoute.MIRROR)
        rule.onNodeWithText("加速下载 · Cloudflare").assertIsDisplayed()
    }

    private fun exercise() {
        val release=UpdateRelease(81,"81",(1..24).joinToString("\n") { "优化第"+it+"项" },URL("https://example.invalid"),50000000,false)
        val step=mutableStateOf(0)
        rule.setContent {
            val stage=step.value
            UpgradeCard(release.versionName,release.sizeBytes,release.notes,
                if(stage==1) UpdateState.Downloading(release,64,32000000,50000000,1000000) else null,
                false,stage==2,stage==3,stage>=3,null,{step.value=2},{step.value=0}) {step.value++}
        }
        rule.onNodeWithText("立即更新").assertIsDisplayed()
        rule.onNodeWithText("优化 第24项").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("立即更新").performClick()
        rule.onNodeWithText("64%").assertIsDisplayed()
        rule.onNodeWithText("取消下载").performClick()
        rule.onNodeWithText("重试下载").performClick()
        rule.onNodeWithText("去开启并安装").performClick()
        rule.onNodeWithText("立即安装").assertIsDisplayed()
    }
    @Test @Config(qualifiers="w360dp-h780dp") fun cover()=exercise()
    @Test @Config(qualifiers="w1182dp-h836dp-land") fun wide()=exercise()
    @Test @Config(qualifiers="w836dp-h1182dp") fun tall()=exercise()

    @Test fun tieredDeliveryCardLabels() {
        val mode = mutableStateOf(com.foldledger.app.core.update.UpdateDeliveryMode.PGYER_WEB)
        rule.setContent {
            UpgradeCard(
                version = "0.1.103",
                size = 57062543,
                notes = "优化更新分发",
                loading = null,
                required = false,
                failed = false,
                permission = false,
                installed = false,
                error = null,
                onClose = {},
                onSkip = {},
                pageUrl = "https://www.pgyer.com/billiozhediejizhang",
                backupUrl = "https://wwbqm.lanzouv.com/b019whc70f",
                backupCode = "9cf3",
                deliveryMode = mode.value
            ) {}
        }
        rule.onNodeWithText("前往高速下载页").assertIsDisplayed()
        rule.onNodeWithText("蓝奏云备用下载（密码 9cf3）").assertIsDisplayed()

        mode.value = com.foldledger.app.core.update.UpdateDeliveryMode.LANZOU_BACKUP
        rule.onNodeWithText("蓝奏云高速下载（密码 9cf3）").assertIsDisplayed()
        rule.onNodeWithText("蓝奏云备用下载（密码 9cf3）").assertDoesNotExist()
    }
}
