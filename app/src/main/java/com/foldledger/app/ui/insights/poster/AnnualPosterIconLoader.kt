package com.foldledger.app.ui.insights.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.foldledger.app.core.data.subscriptions.SubscriptionBrandRegistry
import com.foldledger.app.core.designsystem.AnnualPosterPalette
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import java.io.File

internal data class PosterTypefaces(
    val regular: Typeface,
    val medium: Typeface,
    val bold: Typeface,
    val numericBold: Typeface
)

internal object AnnualPosterFontProvider {
    @Volatile
    private var cached: PosterTypefaces? = null

    fun load(): PosterTypefaces {
        cached?.let { return it }
        // 真机直接使用系统内置 CJK/Sans；JVM Robolectric 测试环境若存在本机思源黑体/Inter 则自动加载以保证高清中文原型渲染
        val winRegular = File("""C:\Windows\Fonts\Noto Sans SC (TrueType).otf""")
        val winMedium = File("""C:\Windows\Fonts\Noto Sans SC Medium (TrueType).otf""")
        val winBold = File("""C:\Windows\Fonts\Noto Sans SC Bold (TrueType).otf""")
        val interBold = File(System.getenv("BILLIO_INTER_FONT") ?: "fonts/Inter-Regular.ttf")

        val reg = runCatching {
            if (winRegular.exists()) Typeface.createFromFile(winRegular) else Typeface.create("sans-serif", Typeface.NORMAL)
        }.getOrElse { Typeface.DEFAULT }

        val med = runCatching {
            if (winMedium.exists()) Typeface.createFromFile(winMedium) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }.getOrElse { reg }

        val bld = runCatching {
            if (winBold.exists()) Typeface.createFromFile(winBold) else Typeface.create("sans-serif", Typeface.BOLD)
        }.getOrElse { Typeface.DEFAULT_BOLD }

        val numBld = runCatching {
            if (winBold.exists()) bld
            else if (interBold.exists()) Typeface.create(Typeface.createFromFile(interBold), Typeface.BOLD)
            else bld
        }.getOrElse { bld }

        return PosterTypefaces(reg, med, bld, numBld).also { cached = it }
    }
}

internal class AnnualPosterIconLoader(private val context: Context) {
    private val brandRegistry by lazy { SubscriptionBrandRegistry(context) }
    private val bitmapCache = HashMap<String, Bitmap?>()

    fun loadIcon(iconSpec: String, fallbackLabel: String? = null): Bitmap? {
        val key = iconSpec.trim().ifEmpty { "shopping" }
        if (bitmapCache.containsKey(key)) return bitmapCache[key]

        val decoded = runCatching {
            if (key.startsWith("brand:")) {
                val brandId = key.removePrefix("brand:")
                val template = brandRegistry.findById(brandId)
                val assetPath = template?.localIconPath ?: template?.approvedAssetPath
                if (!assetPath.isNullOrBlank()) {
                    decodeAsset(assetPath)
                } else {
                    decodeCategory("membership", fallbackLabel)
                }
            } else {
                decodeCategory(key, fallbackLabel)
            }
        }.getOrNull()

        bitmapCache[key] = decoded
        return decoded
    }

    fun drawIconOrBadge(
        canvas: Canvas,
        iconSpec: String,
        label: String,
        rect: RectF,
        palette: AnnualPosterPalette,
        typefaces: PosterTypefaces
    ) {
        val bmp = loadIcon(iconSpec, label)
        if (bmp != null && !bmp.isRecycled) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, rect, paint)
            return
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = palette.accentGoldSoft
        canvas.drawRoundRect(rect, rect.width() * 0.32f, rect.height() * 0.32f, paint)
        paint.color = palette.primaryInk
        paint.typeface = typefaces.bold
        paint.textSize = rect.height() * 0.44f
        paint.textAlign = Paint.Align.CENTER
        val glyph = label.trim().take(1).ifEmpty { "B" }
        val fm = paint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(glyph, rect.centerX(), baseline, paint)
    }

    fun clear() {
        bitmapCache.values.forEach { bmp ->
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
        }
        bitmapCache.clear()
    }

    private fun decodeCategory(iconKey: String, label: String?): Bitmap? {
        val resolved = CategoryIconRegistry.resolve(
            context = context,
            iconKey = iconKey,
            categoryLabel = label ?: iconKey
        )
        if (resolved.drawableResId != 0) {
            BitmapFactory.decodeResource(context.resources, resolved.drawableResId)?.let { return it }
        }
        if (!resolved.assetPath.isNullOrBlank()) {
            decodeAsset(resolved.assetPath)?.let { return it }
        }
        // 直接尝试扩展目录 assets/foldledger_icons/ext/<key>.webp
        val directExt = "foldledger_icons/ext/${iconKey.removePrefix("ic_cat_")}.webp"
        decodeAsset(directExt)?.let { return it }

        if (resolved.fallbackParentResId != 0) {
            BitmapFactory.decodeResource(context.resources, resolved.fallbackParentResId)?.let { return it }
        }
        if (!resolved.fallbackParentAssetPath.isNullOrBlank()) {
            decodeAsset(resolved.fallbackParentAssetPath)?.let { return it }
        }
        return null
    }

    private fun decodeAsset(rawPath: String): Bitmap? {
        val clean = rawPath.removePrefix("assets/").trimStart('/')
        return runCatching {
            context.assets.open(clean).use { stream -> BitmapFactory.decodeStream(stream) }
        }.getOrNull()
    }
}
