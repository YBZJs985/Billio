package com.foldledger.app.ui.designpreview.redesign

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.CategoryIconAssetLoader
import com.foldledger.app.core.designsystem.CategoryIconGlyph
import com.foldledger.app.core.designsystem.CategoryIconRegistry
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.LocalPreviewFontSet
import kotlin.math.roundToInt

/**
 * 统一分类图标渲染器：
 * - 优先加载 `res/drawable/ic_cat_*.webp`（61 枚官方默认 3D 图标，异步加载）；
 * - 其次按需异步加载 `assets/foldledger_icons/ext/<iconKey>.webp`（255 枚扩展 3D 图标，LRU 缓存不卡顿）；
 * - 缺失资产或自定义分类时，依次回退父分类或渲染低干扰单字徽章 / 极简占位图形。
 */
@Composable
fun CategoryIconView(
    iconKey: String?,
    slot: CategoryIconSlot,
    categoryLabel: String? = null,
    parentIconKey: String? = null,
    contentDescription: String? = categoryLabel,
    modifier: Modifier = Modifier,
    iconSizeOverride: Dp? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val effectiveSizeDp = iconSizeOverride ?: slot.sizeDp
    val targetPx = remember(effectiveSizeDp, density.density) {
        (effectiveSizeDp.value * density.density * 1.5f).roundToInt().coerceAtLeast(64)
    }
    val resolved = remember(context.packageName, iconKey, categoryLabel, parentIconKey) {
        CategoryIconRegistry.resolve(
            context = context,
            iconKey = iconKey,
            categoryLabel = categoryLabel,
            parentIconKey = parentIconKey
        )
    }

    val drawableId = resolved.drawableResId.takeIf { it != 0 } ?: resolved.fallbackParentResId
    val assetPath = resolved.assetPath ?: resolved.fallbackParentAssetPath
    val sourceKey = when {
        resolved.drawableResId != 0 -> CategoryIconAssetLoader.drawableKey(context, drawableId)
        resolved.assetPath != null -> assetPath
        drawableId != 0 -> CategoryIconAssetLoader.drawableKey(context, drawableId)
        else -> assetPath
    }

    if (sourceKey != null) {
        var bitmap by remember(sourceKey, targetPx) {
            mutableStateOf(CategoryIconAssetLoader.getCached(sourceKey, targetPx))
        }
        LaunchedEffect(sourceKey, targetPx) {
            if (bitmap == null) {
                bitmap = if (assetPath != null && sourceKey == assetPath) {
                    CategoryIconAssetLoader.load(context, assetPath, targetPx)
                        ?: drawableId.takeIf { it != 0 }?.let { CategoryIconAssetLoader.loadDrawable(context, it, targetPx) }
                } else CategoryIconAssetLoader.loadDrawable(context, drawableId, targetPx)
            }
        }
        val ready = bitmap
        if (ready == null) {
            MinimalCategoryPlaceholderCanvas(resolved.glyph, slot, modifier.size(effectiveSizeDp))
        } else {
            Image(
                bitmap = ready,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = modifier.size(effectiveSizeDp)
            )
        }
    } else if (resolved.glyph == CategoryIconGlyph.CUSTOM_MONOGRAM) {
        val fonts = LocalPreviewFontSet.current
        val fontSize = when (slot) {
            CategoryIconSlot.PRIMARY_GRID -> 15.sp
            CategoryIconSlot.LEDGER_LIST -> 14.sp
            CategoryIconSlot.SUB_CATEGORY -> 11.sp
            CategoryIconSlot.COMPACT_CONTEXT -> 9.sp
        }
        Box(
            modifier = modifier
                .size(effectiveSizeDp)
                .background(com.foldledger.app.core.designsystem.FoldLedgerColors.SoftRecessedBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = resolved.monogramLabel,
                style = TextStyle(
                    fontFamily = fonts.sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = fontSize,
                    color = RedesignTokens.InkPrimary
                )
            )
        }
    } else {
        MinimalCategoryPlaceholderCanvas(
            glyph = resolved.glyph,
            slot = slot,
            modifier = modifier.size(effectiveSizeDp)
        )
    }
}

@Composable
private fun MinimalCategoryPlaceholderCanvas(
    glyph: CategoryIconGlyph,
    slot: CategoryIconSlot,
    modifier: Modifier = Modifier
) {
    val palette = glyphTone(glyph)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokeW = (w * 0.068f).coerceIn(1.3f, 2.8f)

        // 柔和低干扰单圆衬底，仅做轻量色彩区分，绝不使用生硬方框与重阴影
        drawCircle(
            color = palette.softBg,
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f)
        )

        drawPlaceholderGlyph(
            glyph = glyph,
            ink = palette.ink,
            accent = palette.accent,
            w = w,
            h = h,
            strokeW = strokeW
        )
    }
}

private data class PlaceholderTone(
    val softBg: Color,
    val ink: Color,
    val accent: Color
)

private fun glyphTone(glyph: CategoryIconGlyph): PlaceholderTone {
    val c = com.foldledger.app.core.designsystem.FoldLedgerColors
    return when (glyph) {
        CategoryIconGlyph.DINING,
        CategoryIconGlyph.TAKEOUT,
        CategoryIconGlyph.SNACK,
        CategoryIconGlyph.GROCERY -> PlaceholderTone(c.TintAmberSoft, c.IconStrokePrimary, c.TintAmberInk)
        CategoryIconGlyph.COFFEE,
        CategoryIconGlyph.DRINK -> PlaceholderTone(c.TintGoldSoft, c.IconStrokePrimary, c.TintGoldInk)
        CategoryIconGlyph.TRANSPORT,
        CategoryIconGlyph.SUBWAY,
        CategoryIconGlyph.TAXI -> PlaceholderTone(c.TintBlueSoft, c.IconStrokePrimary, c.TintBlueInk)
        CategoryIconGlyph.SHOPPING,
        CategoryIconGlyph.APPAREL,
        CategoryIconGlyph.DIGITAL,
        CategoryIconGlyph.BEAUTY -> PlaceholderTone(c.TintCoralSoft, c.IconStrokePrimary, c.TintCoralInk)
        CategoryIconGlyph.DAILY,
        CategoryIconGlyph.HOME,
        CategoryIconGlyph.UTILITIES -> PlaceholderTone(c.TintGreenSoft, c.IconStrokePrimary, c.TintGreenInk)
        CategoryIconGlyph.ENTERTAINMENT,
        CategoryIconGlyph.MOVIE,
        CategoryIconGlyph.SPORTS -> PlaceholderTone(c.TintVioletSoft, c.IconStrokePrimary, c.TintVioletInk)
        CategoryIconGlyph.MEDICAL -> PlaceholderTone(c.DangerSurfaceSoft, c.IconStrokePrimary, c.TintCoralInk)
        CategoryIconGlyph.STUDY,
        CategoryIconGlyph.COMMUNICATION -> PlaceholderTone(c.TintBlueSoft, c.IconStrokePrimary, c.TintBlueInk)
        CategoryIconGlyph.SALARY,
        CategoryIconGlyph.FINANCE -> PlaceholderTone(c.TintGreenSoft, c.IconStrokePrimary, c.TintGreenInk)
        CategoryIconGlyph.GIFT,
        CategoryIconGlyph.OTHER,
        CategoryIconGlyph.CUSTOM_MONOGRAM -> PlaceholderTone(c.TintSlateSoft, c.IconStrokePrimary, c.TintSlateInk)
    }
}

private fun DrawScope.drawPlaceholderGlyph(
    glyph: CategoryIconGlyph,
    ink: Color,
    accent: Color,
    w: Float,
    h: Float,
    strokeW: Float
) {
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (glyph) {
        CategoryIconGlyph.DINING -> {
            // 碗 + 筷（呼应 NOD 餐饮视觉语义）
            drawArc(
                color = accent,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(w * 0.25f, h * 0.34f),
                size = Size(w * 0.50f, h * 0.42f),
                style = Fill
            )
            drawArc(
                color = ink,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.25f, h * 0.34f),
                size = Size(w * 0.50f, h * 0.42f),
                style = stroke
            )
            drawLine(ink, Offset(w * 0.23f, h * 0.55f), Offset(w * 0.77f, h * 0.55f), strokeW)
            drawLine(ink, Offset(w * 0.58f, h * 0.45f), Offset(w * 0.72f, h * 0.26f), strokeW)
            drawLine(ink, Offset(w * 0.49f, h * 0.45f), Offset(w * 0.61f, h * 0.24f), strokeW)
        }
        CategoryIconGlyph.TAKEOUT -> {
            // 外卖纸袋
            drawRoundRect(
                color = accent.copy(alpha = 0.26f),
                topLeft = Offset(w * 0.29f, h * 0.33f),
                size = Size(w * 0.42f, h * 0.43f),
                cornerRadius = CornerRadius(w * 0.07f, w * 0.07f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.29f, h * 0.33f),
                size = Size(w * 0.42f, h * 0.43f),
                cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                style = stroke
            )
            drawLine(ink, Offset(w * 0.29f, h * 0.43f), Offset(w * 0.71f, h * 0.43f), strokeW)
            drawArc(
                color = ink,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.39f, h * 0.22f),
                size = Size(w * 0.22f, h * 0.20f),
                style = stroke
            )
        }
        CategoryIconGlyph.SNACK -> {
            // 曲奇零食
            drawCircle(accent.copy(alpha = 0.30f), w * 0.25f, Offset(w * 0.50f, h * 0.50f))
            drawCircle(ink, w * 0.25f, Offset(w * 0.50f, h * 0.50f), style = stroke)
            drawCircle(ink, w * 0.038f, Offset(w * 0.42f, h * 0.43f))
            drawCircle(ink, w * 0.038f, Offset(w * 0.57f, h * 0.46f))
            drawCircle(ink, w * 0.038f, Offset(w * 0.47f, h * 0.58f))
        }
        CategoryIconGlyph.GROCERY -> {
            // 蔬果叶片
            drawCircle(accent.copy(alpha = 0.26f), w * 0.22f, Offset(w * 0.50f, h * 0.55f))
            drawCircle(ink, w * 0.22f, Offset(w * 0.50f, h * 0.55f), style = stroke)
            drawLine(ink, Offset(w * 0.50f, h * 0.33f), Offset(w * 0.56f, h * 0.23f), strokeW)
            drawLine(ink, Offset(w * 0.50f, h * 0.31f), Offset(w * 0.42f, h * 0.25f), strokeW)
        }
        CategoryIconGlyph.COFFEE,
        CategoryIconGlyph.DRINK -> {
            drawRoundRect(
                color = accent.copy(alpha = 0.30f),
                topLeft = Offset(w * 0.28f, h * 0.40f),
                size = Size(w * 0.36f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.28f, h * 0.40f),
                size = Size(w * 0.36f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = stroke
            )
            drawArc(
                color = ink,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.56f, h * 0.46f),
                size = Size(w * 0.16f, h * 0.18f),
                style = stroke
            )
            drawLine(ink, Offset(w * 0.39f, h * 0.26f), Offset(w * 0.39f, h * 0.32f), strokeW)
            drawLine(ink, Offset(w * 0.51f, h * 0.24f), Offset(w * 0.51f, h * 0.32f), strokeW)
        }
        CategoryIconGlyph.TRANSPORT,
        CategoryIconGlyph.SUBWAY,
        CategoryIconGlyph.TAXI -> {
            drawRoundRect(
                color = accent.copy(alpha = 0.28f),
                topLeft = Offset(w * 0.26f, h * 0.32f),
                size = Size(w * 0.48f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.26f, h * 0.32f),
                size = Size(w * 0.48f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = stroke
            )
            drawLine(ink, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.72f, h * 0.50f), strokeW)
            drawCircle(accent, w * 0.045f, Offset(w * 0.37f, h * 0.59f))
            drawCircle(accent, w * 0.045f, Offset(w * 0.63f, h * 0.59f))
            drawLine(ink, Offset(w * 0.35f, h * 0.69f), Offset(w * 0.30f, h * 0.77f), strokeW)
            drawLine(ink, Offset(w * 0.65f, h * 0.69f), Offset(w * 0.70f, h * 0.77f), strokeW)
        }
        CategoryIconGlyph.SHOPPING,
        CategoryIconGlyph.APPAREL,
        CategoryIconGlyph.DIGITAL,
        CategoryIconGlyph.BEAUTY -> {
            drawRoundRect(
                color = accent.copy(alpha = 0.26f),
                topLeft = Offset(w * 0.27f, h * 0.38f),
                size = Size(w * 0.46f, h * 0.37f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.27f, h * 0.38f),
                size = Size(w * 0.46f, h * 0.37f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = stroke
            )
            drawArc(
                color = ink,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.38f, h * 0.24f),
                size = Size(w * 0.24f, h * 0.26f),
                style = stroke
            )
        }
        CategoryIconGlyph.HOME,
        CategoryIconGlyph.UTILITIES -> {
            val roof = Path().apply {
                moveTo(w * 0.24f, h * 0.48f)
                lineTo(w * 0.50f, h * 0.26f)
                lineTo(w * 0.76f, h * 0.48f)
            }
            drawPath(roof, ink, style = stroke)
            drawRoundRect(
                color = accent.copy(alpha = 0.24f),
                topLeft = Offset(w * 0.31f, h * 0.45f),
                size = Size(w * 0.38f, h * 0.30f),
                cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.31f, h * 0.45f),
                size = Size(w * 0.38f, h * 0.30f),
                cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
                style = stroke
            )
        }
        CategoryIconGlyph.MEDICAL -> {
            drawRoundRect(
                color = accent.copy(alpha = 0.24f),
                topLeft = Offset(w * 0.26f, h * 0.30f),
                size = Size(w * 0.48f, h * 0.42f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.26f, h * 0.30f),
                size = Size(w * 0.48f, h * 0.42f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = stroke
            )
            drawLine(accent, Offset(w * 0.50f, h * 0.40f), Offset(w * 0.50f, h * 0.62f), strokeW * 1.15f)
            drawLine(accent, Offset(w * 0.39f, h * 0.51f), Offset(w * 0.61f, h * 0.51f), strokeW * 1.15f)
        }
        CategoryIconGlyph.SALARY,
        CategoryIconGlyph.FINANCE -> {
            drawCircle(accent.copy(alpha = 0.26f), w * 0.24f, Offset(w * 0.5f, h * 0.5f))
            drawCircle(ink, w * 0.24f, Offset(w * 0.5f, h * 0.5f), style = stroke)
            drawLine(ink, Offset(w * 0.41f, h * 0.41f), Offset(w * 0.50f, h * 0.50f), strokeW)
            drawLine(ink, Offset(w * 0.59f, h * 0.41f), Offset(w * 0.50f, h * 0.50f), strokeW)
            drawLine(ink, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.63f), strokeW)
            drawLine(ink, Offset(w * 0.42f, h * 0.54f), Offset(w * 0.58f, h * 0.54f), strokeW)
        }
        CategoryIconGlyph.ENTERTAINMENT,
        CategoryIconGlyph.MOVIE,
        CategoryIconGlyph.SPORTS -> {
            val star = Path().apply {
                moveTo(w * 0.50f, h * 0.25f)
                lineTo(w * 0.57f, h * 0.41f)
                lineTo(w * 0.74f, h * 0.43f)
                lineTo(w * 0.61f, h * 0.55f)
                lineTo(w * 0.65f, h * 0.72f)
                lineTo(w * 0.50f, h * 0.63f)
                lineTo(w * 0.35f, h * 0.72f)
                lineTo(w * 0.39f, h * 0.55f)
                lineTo(w * 0.26f, h * 0.43f)
                lineTo(w * 0.43f, h * 0.41f)
                close()
            }
            drawPath(star, accent.copy(alpha = 0.32f), style = Fill)
            drawPath(star, ink, style = stroke)
        }
        CategoryIconGlyph.STUDY,
        CategoryIconGlyph.COMMUNICATION -> {
            drawRoundRect(
                color = accent.copy(alpha = 0.25f),
                topLeft = Offset(w * 0.26f, h * 0.30f),
                size = Size(w * 0.48f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(w * 0.26f, h * 0.30f),
                size = Size(w * 0.48f, h * 0.40f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = stroke
            )
            drawLine(ink, Offset(w * 0.50f, h * 0.31f), Offset(w * 0.50f, h * 0.69f), strokeW)
        }
        CategoryIconGlyph.DAILY -> {
            val box = Path().apply {
                moveTo(w * 0.27f, h * 0.38f)
                lineTo(w * 0.50f, h * 0.26f)
                lineTo(w * 0.73f, h * 0.38f)
                lineTo(w * 0.73f, h * 0.64f)
                lineTo(w * 0.50f, h * 0.75f)
                lineTo(w * 0.27f, h * 0.64f)
                close()
            }
            drawPath(box, accent.copy(alpha = 0.24f), style = Fill)
            drawPath(box, ink, style = stroke)
            drawLine(ink, Offset(w * 0.27f, h * 0.38f), Offset(w * 0.50f, h * 0.49f), strokeW)
            drawLine(ink, Offset(w * 0.73f, h * 0.38f), Offset(w * 0.50f, h * 0.49f), strokeW)
            drawLine(ink, Offset(w * 0.50f, h * 0.49f), Offset(w * 0.50f, h * 0.75f), strokeW)
        }
        CategoryIconGlyph.GIFT,
        CategoryIconGlyph.OTHER,
        CategoryIconGlyph.CUSTOM_MONOGRAM -> {
            drawCircle(ink, w * 0.045f, Offset(w * 0.34f, h * 0.50f))
            drawCircle(accent, w * 0.052f, Offset(w * 0.50f, h * 0.50f))
            drawCircle(ink, w * 0.045f, Offset(w * 0.66f, h * 0.50f))
        }
    }
}
