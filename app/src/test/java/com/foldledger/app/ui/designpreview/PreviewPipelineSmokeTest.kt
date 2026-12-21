package com.foldledger.app.ui.designpreview

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w389dp-h571dp-480dpi")
class PreviewPipelineSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun renderSmokeCheck_rendersChineseFontsIconsAndTactileSurfaces() {
        val fontSet = PreviewScreenshotHelper.loadLocalPreviewFonts()

        composeRule.setContent {
            CompositionLocalProvider(LocalPreviewFontSet provides fontSet) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF3EFE8))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Billio 折叠记账 · 记账视觉管线验证",
                        style = TextStyle(
                            fontFamily = fontSet.sans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color(0xFF1F1C18)
                        )
                    )
                    Text(
                        text = "十二月支出 · 衬线字体对照：手冲咖啡与生活账目",
                        style = TextStyle(
                            fontFamily = fontSet.serif,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            color = Color(0xFF5A5248)
                        )
                    )
                    Text(
                        text = "¥${PreviewSampleData.formatAmount(PreviewSampleData.MONTHLY_EXPENSE_MINOR)}",
                        style = TextStyle(
                            fontFamily = fontSet.numeric,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 28.sp,
                            fontFeatureSettings = "tnum",
                            color = Color(0xFF1F1C18)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tactileRaised(
                                    cornerRadius = 16.dp,
                                    backgroundColor = Color(0xFFF7F4EE)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "轻拟态凸起",
                                style = TextStyle(fontFamily = fontSet.sans, fontSize = 12.sp, color = Color(0xFF2B2620))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tactileRecessed(
                                    cornerRadius = 16.dp,
                                    backgroundColor = Color(0xFFEBE5DB)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "轻拟态凹槽",
                                style = TextStyle(fontFamily = fontSet.sans, fontSize = 12.sp, color = Color(0xFF2B2620))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .precisionSurface(
                                    cornerRadius = 12.dp,
                                    backgroundColor = Color(0xFFF6F8FA)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "冷调微倒角",
                                style = TextStyle(fontFamily = fontSet.sans, fontSize = 12.sp, color = Color(0xFF18202A))
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .editorialCardSurface(
                                cornerRadius = 16.dp,
                                backgroundColor = Color(0xFFFAF8F3)
                            )
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PreviewIconKey.entries.forEach { key ->
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .tactileRaised(
                                        cornerRadius = 10.dp,
                                        backgroundColor = Color(0xFFF5F1EA),
                                        elevationDp = 2.dp,
                                        blurRadiusDp = 4.dp
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = previewIcon(key),
                                    contentDescription = key.name,
                                    tint = Color(0xFF2C2722),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val tempDir = java.nio.file.Files.createTempDirectory("foldledger_smoke").toFile()
        val outFile = PreviewScreenshotHelper.captureActivityContentScreenshot(
            composeRule = composeRule,
            activity = composeRule.activity,
            outputFileName = "_smoke_render_check.png",
            targetDir = tempDir
        )
        assertTrue("Screenshot file missing", outFile.exists())
        val (w, h) = PreviewScreenshotHelper.verifyBitmapNotBlank(outFile)
        assertTrue("Expected width >= 1000, actual $w", w >= 1000)
        assertTrue("Expected height >= 1500, actual $h", h >= 1500)
        outFile.delete()
        tempDir.deleteRecursively()
    }
}
