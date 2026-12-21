package com.foldledger.app.ui.designpreview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.robolectric.Shadows
import java.io.File
import java.io.FileOutputStream

object PreviewScreenshotHelper {

    fun resolveProjectRoot(): File {
        val current = File(System.getProperty("user.dir") ?: ".")
        return if (File(current, "settings.gradle.kts").exists()) {
            current
        } else {
            current.parentFile ?: current
        }
    }

    private val runDirectory by lazy { File(resolveProjectRoot(), "app/build/test-renders/${java.util.UUID.randomUUID()}") }

    fun resolveOutputDir(subDir: String = "design-review/M1.1"): File {
        val outputRoot = System.getenv("FOLDLEDGER_RENDER_OUTPUT_ROOT")?.let(::File) ?: runDirectory
        val dir = File(outputRoot, subDir)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun loadLocalPreviewFonts(): PreviewFontSet {
        val sansFiles = listOf(
            Pair("""C:\Windows\Fonts\Noto Sans SC (TrueType).otf""", FontWeight.Normal),
            Pair("""C:\Windows\Fonts\Noto Sans SC Medium (TrueType).otf""", FontWeight.Medium),
            Pair("""C:\Windows\Fonts\Noto Sans SC Bold (TrueType).otf""", FontWeight.Bold)
        ).mapNotNull { (path, weight) ->
            val file = File(path)
            if (file.exists() && file.canRead()) Font(file = file, weight = weight) else null
        }

        val sansFamily = if (sansFiles.isNotEmpty()) FontFamily(sansFiles) else FontFamily.SansSerif

        val serifRegular = File("""C:\Windows\Fonts\NotoSerifSC-VF.ttf""")
        val serifHeavy = File("""C:\Windows\Fonts\Source Han Serif SC Heavy (TrueType).ttf""")
        val serifFonts = buildList {
            if (serifRegular.exists() && serifRegular.canRead()) {
                add(Font(file = serifRegular, weight = FontWeight.Normal))
                add(Font(file = serifRegular, weight = FontWeight.SemiBold))
            }
            if (serifHeavy.exists() && serifHeavy.canRead()) {
                add(Font(file = serifHeavy, weight = FontWeight.Bold))
            }
        }
        val serifFamily = if (serifFonts.isNotEmpty()) FontFamily(serifFonts) else sansFamily

        val interRegular = File(System.getenv("BILLIO_INTER_FONT") ?: "fonts/Inter-Regular.ttf")
        val numericFonts = buildList {
            if (interRegular.exists() && interRegular.canRead()) {
                add(Font(file = interRegular, weight = FontWeight.Normal))
                add(Font(file = interRegular, weight = FontWeight.Medium))
                add(Font(file = interRegular, weight = FontWeight.SemiBold))
            }
            addAll(sansFiles)
        }
        val numericFamily = if (numericFonts.isNotEmpty()) FontFamily(numericFonts) else sansFamily

        return PreviewFontSet(
            sans = sansFamily,
            serif = serifFamily,
            numeric = numericFamily
        )
    }

    fun captureActivityContentScreenshot(
        composeRule: ComposeContentTestRule,
        activity: ComponentActivity,
        outputFileName: String,
        targetDir: File = resolveOutputDir()
    ): File {
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        var capturedBitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val contentView = activity.findViewById<View>(android.R.id.content)
                ?.takeIf { it.width > 0 && it.height > 0 }
                ?: activity.window.decorView

            require(contentView.width > 0 && contentView.height > 0) {
                "Target view has zero bounds: ${contentView.width}x${contentView.height}"
            }

            contentView.invalidate()
            val bitmap = Bitmap.createBitmap(
                contentView.width,
                contentView.height,
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            contentView.draw(canvas)
            capturedBitmap = bitmap
        }

        val bitmap = requireNotNull(capturedBitmap) { "Failed to draw bitmap from activity view" }
        if (!targetDir.exists()) targetDir.mkdirs()
        val outFile = File(targetDir, outputFileName)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        println("[PreviewScreenshot] Saved ${outFile.absolutePath} (${bitmap.width}x${bitmap.height})")
        return outFile
    }

    fun captureAllWindowsScreenshot(
        composeRule: ComposeContentTestRule,
        activity: ComponentActivity,
        outputFileName: String,
        targetDir: File = resolveOutputDir()
    ): File {
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        var capturedBitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val contentView = activity.findViewById<View>(android.R.id.content)
                ?.takeIf { it.width > 0 && it.height > 0 }
                ?: activity.window.decorView
            require(contentView.width > 0 && contentView.height > 0) {
                "Target view has zero bounds: ${contentView.width}x${contentView.height}"
            }
            val bitmap = Bitmap.createBitmap(contentView.width, contentView.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            contentView.draw(canvas)

            val activityDecor = activity.window.decorView
            val rootViews = runCatching {
                val wmgClass = Class.forName("android.view.WindowManagerGlobal")
                val wmg = wmgClass.getMethod("getInstance").invoke(null)
                val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
                @Suppress("UNCHECKED_CAST")
                (viewsField.get(wmg) as? List<View>).orEmpty()
            }.getOrDefault(emptyList())

            val baseLoc = IntArray(2)
            contentView.getLocationOnScreen(baseLoc)
            for (windowView in rootViews) {
                if (windowView === activityDecor || windowView.width <= 0 || windowView.height <= 0) continue
                val winLoc = IntArray(2)
                windowView.getLocationOnScreen(winLoc)
                canvas.save()
                canvas.translate((winLoc[0] - baseLoc[0]).toFloat(), (winLoc[1] - baseLoc[1]).toFloat())
                windowView.draw(canvas)
                canvas.restore()
            }
            capturedBitmap = bitmap
        }

        val bitmap = requireNotNull(capturedBitmap) { "Failed to composite windows bitmap" }
        if (!targetDir.exists()) targetDir.mkdirs()
        val outFile = File(targetDir, outputFileName)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        println("[PreviewScreenshot] Saved ${outFile.absolutePath} (${bitmap.width}x${bitmap.height})")
        return outFile
    }

    fun verifyBitmapNotBlank(file: File): Pair<Int, Int> {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            ?: error("Failed to decode PNG: ${file.absolutePath}")
        var minLuminance = 255
        var maxLuminance = 0
        val stepX = (bitmap.width / 32).coerceAtLeast(1)
        val stepY = (bitmap.height / 32).coerceAtLeast(1)
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val lum = (r * 30 + g * 59 + b * 11) / 100
                if (lum < minLuminance) minLuminance = lum
                if (lum > maxLuminance) maxLuminance = lum
            }
        }
        require(maxLuminance - minLuminance > 15) {
            "Rendered image appears blank or uniform: minLum=$minLuminance maxLum=$maxLuminance"
        }
        return bitmap.width to bitmap.height
    }
}
