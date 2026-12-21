package com.foldledger.app.ui.designpreview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 统一几何风格自绘矢量图标库（24×24dp，1.75f 等宽描边，圆角端点）。
 * 严禁混用风格不一的 Material Icons。
 */
fun previewIcon(key: PreviewIconKey): ImageVector = PreviewIconRegistry.get(key)

internal fun buildUniformVector(
    name: String,
    strokeWidth: Float = 1.75f,
    block: ImageVector.Builder.(stroke: SolidColor, strokeWidth: Float) -> Unit
): ImageVector {
    val stroke = SolidColor(Color.Black)
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        block(stroke, strokeWidth)
    }.build()
}

internal fun ImageVector.Builder.strokePath(
    stroke: SolidColor,
    strokeWidth: Float = 1.75f,
    pathData: PathBuilder.() -> Unit
) {
    path(
        fill = null,
        stroke = stroke,
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = pathData
    )
}

internal fun ImageVector.Builder.accentDot(
    stroke: SolidColor,
    cx: Float,
    cy: Float,
    r: Float = 1.1f
) {
    path(
        fill = stroke,
        fillAlpha = 0.16f,
        stroke = null
    ) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
        close()
    }
}

private object PreviewIconRegistry {
    private val cache: Map<PreviewIconKey, ImageVector> by lazy {
        PreviewIconKey.entries.associateWith { createIcon(it) }
    }

    fun get(key: PreviewIconKey): ImageVector = cache.getValue(key)

    private fun createIcon(key: PreviewIconKey): ImageVector = when (key) {
        PreviewIconKey.GRID -> buildUniformVector("grid") { s, w ->
            for (x in listOf(3f, 14f)) for (y in listOf(3f, 14f)) strokePath(s, w) {
                moveTo(x + 2, y); lineTo(x + 5, y); quadTo(x + 7, y, x + 7, y + 2)
                lineTo(x + 7, y + 5); quadTo(x + 7, y + 7, x + 5, y + 7)
                lineTo(x + 2, y + 7); quadTo(x, y + 7, x, y + 5)
                lineTo(x, y + 2); quadTo(x, y, x + 2, y); close()
            }
        }
        PreviewIconKey.SOUND -> buildUniformVector("speaker") { s, w ->
            strokePath(s, w) {
                moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 5f); lineTo(12f, 19f)
                lineTo(7f, 15f); lineTo(3f, 15f); close()
                moveTo(16f, 9f); quadTo(19f, 12f, 16f, 15f)
                moveTo(18.5f, 6f); quadTo(24f, 12f, 18.5f, 18f)
            }
        }
        PreviewIconKey.BELL -> buildUniformVector("bell") { s, w ->
            strokePath(s, w) {
                moveTo(4f, 17f); quadTo(6f, 14f, 6f, 10f)
                curveTo(6f, 1f, 18f, 1f, 18f, 10f); quadTo(18f, 14f, 20f, 17f); close()
                moveTo(10f, 20f); quadTo(12f, 22f, 14f, 20f)
                moveTo(12f, 2.5f); lineTo(12f, 3.5f)
            }
        }
        PreviewIconKey.DATA -> buildUniformVector("database") { s, w ->
            strokePath(s, w) {
                moveTo(4f, 6f); curveTo(4f, 2f, 20f, 2f, 20f, 6f)
                curveTo(20f, 10f, 4f, 10f, 4f, 6f); lineTo(4f, 18f)
                curveTo(4f, 22f, 20f, 22f, 20f, 18f); lineTo(20f, 6f)
                moveTo(4f, 12f); curveTo(4f, 16f, 20f, 16f, 20f, 12f)
            }
        }
        PreviewIconKey.SHIELD -> buildUniformVector("shield") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 2.5f); lineTo(20f, 6f); quadTo(21f, 17f, 12f, 21.5f)
                quadTo(3f, 17f, 4f, 6f); close()
                moveTo(9f, 12f); lineTo(11f, 14f); lineTo(15.5f, 9.5f)
            }
        }
        PreviewIconKey.INFO -> buildUniformVector("info") { s, w ->
            strokePath(s, w) {
                moveTo(3f, 12f); arcTo(9f, 9f, 0f, true, true, 21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 3f, 12f)
                moveTo(12f, 8f); lineTo(12f, 8.2f); moveTo(12f, 11.5f); lineTo(12f, 16f)
            }
        }
        PreviewIconKey.APPEARANCE -> buildUniformVector("palette") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 21f); curveTo(0f, 21f, 0f, 3f, 12f, 3f)
                curveTo(23f, 3f, 24f, 16f, 17f, 15f)
                curveTo(10f, 14f, 18f, 21f, 12f, 21f); close()
                moveTo(7f, 12f); lineTo(7f, 12.3f); moveTo(10f, 8f); lineTo(10f, 8.3f)
                moveTo(15f, 8f); lineTo(15f, 8.3f)
            }
        }
        PreviewIconKey.LEDGER -> buildUniformVector("ledger") { s, w ->
            strokePath(s, w) {
                moveTo(5.5f, 4f); lineTo(18.5f, 4f)
                quadTo(20f, 4f, 20f, 5.5f); lineTo(20f, 18.5f)
                quadTo(20f, 20f, 18.5f, 20f); lineTo(5.5f, 20f)
                quadTo(4f, 20f, 4f, 18.5f); lineTo(4f, 5.5f)
                quadTo(4f, 4f, 5.5f, 4f); close()
            }
            strokePath(s, w) {
                moveTo(8f, 9f); lineTo(16f, 9f)
                moveTo(8f, 13f); lineTo(14f, 13f)
                moveTo(8f, 16.5f); lineTo(11.5f, 16.5f)
            }
        }
        PreviewIconKey.INSIGHTS -> buildUniformVector("insights") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 12f, 21f)
                arcTo(9f, 9f, 0f, true, true, 12f, 3f)
                close()
                moveTo(16.3f, 7.7f)
                lineTo(13.7f, 13.7f)
                lineTo(7.7f, 16.3f)
                lineTo(10.3f, 10.3f)
                close()
            }
        }
        PreviewIconKey.STATS -> buildUniformVector("stats") { s, w ->
            strokePath(s, w) {
                moveTo(4f, 19.5f); lineTo(20f, 19.5f)
                moveTo(6.5f, 19.5f); lineTo(6.5f, 13f)
                moveTo(12f, 19.5f); lineTo(12f, 7f)
                moveTo(17.5f, 19.5f); lineTo(17.5f, 10.5f)
            }
            accentDot(s, 12f, 5f, 1.4f)
        }
        PreviewIconKey.SUBSCRIPTIONS -> buildUniformVector("subscriptions") { stroke, width ->
            strokePath(stroke, width) {
                moveTo(6f, 7f)
                quadTo(12f, 1.5f, 18f, 7f)
                lineTo(20f, 9f)
                moveTo(20f, 5f)
                lineTo(20f, 9f)
                lineTo(16f, 9f)
                moveTo(18f, 17f)
                quadTo(12f, 22.5f, 6f, 17f)
                lineTo(4f, 15f)
                moveTo(4f, 19f)
                lineTo(4f, 15f)
                lineTo(8f, 15f)
            }
        }
        PreviewIconKey.SETTINGS -> buildUniformVector("settings") { s, w ->
            strokePath(s, w) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }
            strokePath(s, w) {
                moveTo(9f, 5f); lineTo(9f, 9f)
                moveTo(15.5f, 10f); lineTo(15.5f, 14f)
                moveTo(10.5f, 15f); lineTo(10.5f, 19f)
            }
        }
        PreviewIconKey.ADD -> buildUniformVector("add") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
        PreviewIconKey.CALENDAR -> buildUniformVector("calendar") { s, w ->
            strokePath(s, w) {
                moveTo(5.5f, 5.5f); lineTo(18.5f, 5.5f)
                quadTo(20f, 5.5f, 20f, 7f); lineTo(20f, 18.5f)
                quadTo(20f, 20f, 18.5f, 20f); lineTo(5.5f, 20f)
                quadTo(4f, 20f, 4f, 18.5f); lineTo(4f, 7f)
                quadTo(4f, 5.5f, 5.5f, 5.5f); close()
                moveTo(8f, 3.5f); lineTo(8f, 7f)
                moveTo(16f, 3.5f); lineTo(16f, 7f)
                moveTo(4f, 10f); lineTo(20f, 10f)
            }
        }
        PreviewIconKey.NOTE -> buildUniformVector("note") { s, w ->
            strokePath(s, w) {
                moveTo(15.5f, 4.5f); lineTo(19.5f, 8.5f)
                lineTo(9.5f, 18.5f); lineTo(4.5f, 19.5f)
                lineTo(5.5f, 14.5f); close()
                moveTo(13.5f, 6.5f); lineTo(17.5f, 10.5f)
            }
        }
        PreviewIconKey.SEARCH -> buildUniformVector("search") { s, w ->
            strokePath(s, w) {
                moveTo(16f, 10.5f)
                arcTo(5.5f, 5.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 5f, 10.5f)
                arcTo(5.5f, 5.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 16f, 10.5f)
                moveTo(14.8f, 14.8f); lineTo(19.5f, 19.5f)
            }
        }
        PreviewIconKey.BACKSPACE -> buildUniformVector("backspace") { s, w ->
            strokePath(s, w) {
                moveTo(9f, 6.5f); lineTo(19f, 6.5f)
                quadTo(20.5f, 6.5f, 20.5f, 8f); lineTo(20.5f, 16f)
                quadTo(20.5f, 17.5f, 19f, 17.5f); lineTo(9f, 17.5f)
                lineTo(3.5f, 12f); close()
                moveTo(12f, 9.8f); lineTo(16.4f, 14.2f)
                moveTo(16.4f, 9.8f); lineTo(12f, 14.2f)
            }
        }
        PreviewIconKey.CHECK -> buildUniformVector("check") { s, w ->
            strokePath(s, w) {
                moveTo(5f, 12.5f); lineTo(9.8f, 17.2f); lineTo(19f, 7.2f)
            }
        }
        PreviewIconKey.CHEVRON_LEFT -> buildUniformVector("chevron_left") { s, w ->
            strokePath(s, w) { moveTo(14.5f, 6.5f); lineTo(9f, 12f); lineTo(14.5f, 17.5f) }
        }
        PreviewIconKey.CHEVRON_RIGHT -> buildUniformVector("chevron_right") { s, w ->
            strokePath(s, w) { moveTo(9.5f, 6.5f); lineTo(15f, 12f); lineTo(9.5f, 17.5f) }
        }
        PreviewIconKey.CHEVRON_DOWN -> buildUniformVector("chevron_down") { s, w ->
            strokePath(s, w) { moveTo(6.5f, 9.5f); lineTo(12f, 15f); lineTo(17.5f, 9.5f) }
        }
        PreviewIconKey.CLOSE -> buildUniformVector("close") { s, w ->
            strokePath(s, w) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
        PreviewIconKey.KEYBOARD_HIDE -> buildUniformVector("keyboard_hide") { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 5.5f); lineTo(19.5f, 5.5f)
                quadTo(20.5f, 5.5f, 20.5f, 6.5f); lineTo(20.5f, 13.5f)
                quadTo(20.5f, 14.5f, 19.5f, 14.5f); lineTo(4.5f, 14.5f)
                quadTo(3.5f, 14.5f, 3.5f, 13.5f); lineTo(3.5f, 6.5f)
                quadTo(3.5f, 5.5f, 4.5f, 5.5f); close()
                moveTo(8f, 11.5f); lineTo(16f, 11.5f)
                moveTo(9f, 17.5f); lineTo(12f, 20f); lineTo(15f, 17.5f)
            }
        }
        PreviewIconKey.BOOK -> buildUniformVector("book") { s, w ->
            strokePath(s, w) {
                moveTo(5.5f, 4f); lineTo(17.5f, 4f)
                quadTo(19.5f, 4f, 19.5f, 6f); lineTo(19.5f, 18.5f)
                quadTo(19.5f, 20f, 18f, 20f); lineTo(6.5f, 20f)
                quadTo(4.5f, 20f, 4.5f, 18f); lineTo(4.5f, 6f)
                quadTo(4.5f, 4f, 5.5f, 4f); close()
                moveTo(8.5f, 4f); lineTo(8.5f, 20f)
                moveTo(12f, 9f); lineTo(16f, 9f)
                moveTo(12f, 12.8f); lineTo(15f, 12.8f)
            }
        }
        PreviewIconKey.WALLET -> buildUniformVector("wallet") { s, w ->
            strokePath(s, w) {
                moveTo(5f, 6.5f); lineTo(18f, 6.5f)
                quadTo(20f, 6.5f, 20f, 8.5f); lineTo(20f, 17.5f)
                quadTo(20f, 19.5f, 18f, 19.5f); lineTo(5.5f, 19.5f)
                quadTo(3.5f, 19.5f, 3.5f, 17.5f); lineTo(3.5f, 8.5f)
                quadTo(3.5f, 6.5f, 5f, 6.5f); close()
                moveTo(15.5f, 11.5f); lineTo(20f, 11.5f); lineTo(20f, 15.5f); lineTo(15.5f, 15.5f)
                quadTo(14f, 15.5f, 14f, 13.5f); quadTo(14f, 11.5f, 15.5f, 11.5f); close()
                moveTo(6.5f, 6.5f); lineTo(15.5f, 4f); lineTo(17f, 6.5f)
            }
        }
        PreviewIconKey.BANK_CARD -> buildUniformVector("bank_card") { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 6f); lineTo(19.5f, 6f)
                quadTo(21f, 6f, 21f, 7.5f); lineTo(21f, 16.5f)
                quadTo(21f, 18f, 19.5f, 18f); lineTo(4.5f, 18f)
                quadTo(3f, 18f, 3f, 16.5f); lineTo(3f, 7.5f)
                quadTo(3f, 6f, 4.5f, 6f); close()
                moveTo(3f, 10f); lineTo(21f, 10f)
                moveTo(6.5f, 14.5f); lineTo(10.5f, 14.5f)
            }
        }
        PreviewIconKey.CLOCK -> buildUniformVector("clock") { s, w ->
            strokePath(s, w) {
                moveTo(3.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                moveTo(12f, 7.5f); lineTo(12f, 12f); lineTo(15.2f, 14f)
            }
        }
        PreviewIconKey.REPEAT_CLOCK -> buildUniformVector("repeat_clock") { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 11.5f)
                arcTo(7.5f, 7.5f, 0f, true, true, 12f, 19.5f)
                moveTo(4.5f, 7.5f); lineTo(4.5f, 11.5f); lineTo(8.5f, 11.5f)
                moveTo(12f, 8.2f); lineTo(12f, 12f); lineTo(15f, 13.8f)
            }
        }
        PreviewIconKey.REFUND -> buildUniformVector("refund") { s, w ->
            strokePath(s, w) {
                moveTo(8.5f, 7.5f); lineTo(4.5f, 11f); lineTo(8.5f, 14.5f)
                moveTo(5f, 11f); lineTo(14.5f, 11f)
                quadTo(19.5f, 11f, 19.5f, 15f)
                quadTo(19.5f, 18.5f, 15f, 18.5f); lineTo(10.5f, 18.5f)
            }
        }
        PreviewIconKey.PRICE_TAG -> buildUniformVector("price_tag") { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 4.5f); lineTo(11.5f, 4.5f); lineTo(19.5f, 12.5f)
                quadTo(20.5f, 13.5f, 19.5f, 14.5f); lineTo(14.5f, 19.5f)
                quadTo(13.5f, 20.5f, 12.5f, 19.5f); lineTo(4.5f, 11.5f); close()
            }
            accentDot(s, 8.5f, 8.5f, 1.4f)
        }
        PreviewIconKey.CUBE -> buildUniformVector("cube") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 3.5f); lineTo(19.5f, 7.5f); lineTo(19.5f, 16.5f)
                lineTo(12f, 20.5f); lineTo(4.5f, 16.5f); lineTo(4.5f, 7.5f); close()
                moveTo(4.5f, 7.5f); lineTo(12f, 11.5f); lineTo(19.5f, 7.5f)
                moveTo(12f, 11.5f); lineTo(12f, 20.5f)
            }
        }
        PreviewIconKey.TRANSFER -> buildUniformVector("transfer") { s, w ->
            strokePath(s, w) {
                moveTo(5f, 8.5f); lineTo(19f, 8.5f)
                moveTo(15.5f, 5f); lineTo(19f, 8.5f); lineTo(15.5f, 12f)
                moveTo(19f, 15.5f); lineTo(5f, 15.5f)
                moveTo(8.5f, 12f); lineTo(5f, 15.5f); lineTo(8.5f, 19f)
            }
        }
        PreviewIconKey.EYE_OFF -> buildUniformVector("eye_off") { s, w ->
            strokePath(s, w) {
                // 优雅合眼弧线 + 三根细致下垂睫毛
                moveTo(3.5f, 10.5f)
                curveTo(7.2f, 15.8f, 16.8f, 15.8f, 20.5f, 10.5f)
                moveTo(12f, 14.6f); lineTo(12f, 18.2f)
                moveTo(7.4f, 13.6f); lineTo(5.4f, 16.8f)
                moveTo(16.6f, 13.6f); lineTo(18.6f, 16.8f)
            }
        }
        PreviewIconKey.LOCK -> buildUniformVector("lock") { s, w ->
            strokePath(s, w) {
                moveTo(6.5f, 10.5f); lineTo(17.5f, 10.5f)
                quadTo(19f, 10.5f, 19f, 12f); lineTo(19f, 18.5f)
                quadTo(19f, 20f, 17.5f, 20f); lineTo(6.5f, 20f)
                quadTo(5f, 20f, 5f, 18.5f); lineTo(5f, 12f)
                quadTo(5f, 10.5f, 6.5f, 10.5f); close()
                moveTo(8.5f, 10.5f); lineTo(8.5f, 7.5f)
                arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 7.5f); lineTo(15.5f, 10.5f)
                moveTo(12f, 14f); lineTo(12f, 16.5f)
            }
        }
        PreviewIconKey.TRASH -> buildUniformVector("trash") { s, w ->
            strokePath(s, w) {
                moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
                moveTo(9.5f, 6.5f); lineTo(10f, 4.2f); lineTo(14f, 4.2f); lineTo(14.5f, 6.5f)
                moveTo(6.5f, 6.5f); lineTo(7.4f, 18.5f)
                quadTo(7.5f, 20f, 9f, 20f); lineTo(15f, 20f)
                quadTo(16.5f, 20f, 16.6f, 18.5f); lineTo(17.5f, 6.5f)
                moveTo(10.2f, 10.5f); lineTo(10.2f, 16f)
                moveTo(13.8f, 10.5f); lineTo(13.8f, 16f)
            }
        }
        PreviewIconKey.EDIT -> buildUniformVector("edit") { s, w ->
            strokePath(s, w) {
                moveTo(14.5f, 5f); lineTo(19f, 9.5f); lineTo(9.5f, 19f)
                lineTo(5f, 19.5f); lineTo(5.5f, 15f); close()
                moveTo(12.5f, 7f); lineTo(17f, 11.5f)
            }
        }
        PreviewIconKey.PIN -> buildUniformVector("pin") { s, w ->
            strokePath(s, w) {
                moveTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(14.5f, 10f)
                lineTo(17.5f, 13f); lineTo(6.5f, 13f); lineTo(9.5f, 10f); close()
                moveTo(12f, 13f); lineTo(12f, 20f)
            }
        }
        PreviewIconKey.FILTER -> buildUniformVector("filter") { s, w ->
            strokePath(s, w) {
                moveTo(4f, 5.5f); lineTo(20f, 5.5f); lineTo(14f, 12.5f)
                lineTo(14f, 18.5f); lineTo(10f, 16.5f); lineTo(10f, 12.5f); close()
            }
        }
        PreviewIconKey.SPARKLE -> buildUniformVector("sparkle") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 3.5f); quadTo(12.5f, 11.5f, 20.5f, 12f)
                quadTo(12.5f, 12.5f, 12f, 20.5f)
                quadTo(11.5f, 12.5f, 3.5f, 12f)
                quadTo(11.5f, 11.5f, 12f, 3.5f); close()
            }
        }
        PreviewIconKey.CHECK_CIRCLE -> buildUniformVector("check_circle") { s, w ->
            strokePath(s, w) {
                moveTo(3.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                moveTo(8.5f, 12.2f); lineTo(11f, 14.7f); lineTo(15.8f, 9.6f)
            }
        }
        PreviewIconKey.ALERT -> buildUniformVector("alert") { s, w ->
            strokePath(s, w) {
                moveTo(3.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                moveTo(12f, 8f); lineTo(12f, 12.6f)
                moveTo(12f, 15.8f); lineTo(12f, 16f)
            }
        }
        PreviewIconKey.ARROW_UP -> buildUniformVector("arrow_up") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 18.5f); lineTo(12f, 5.5f)
                moveTo(7.5f, 10f); lineTo(12f, 5.5f); lineTo(16.5f, 10f)
            }
        }
        PreviewIconKey.ARROW_DOWN -> buildUniformVector("arrow_down") { s, w ->
            strokePath(s, w) {
                moveTo(12f, 5.5f); lineTo(12f, 18.5f)
                moveTo(7.5f, 14f); lineTo(12f, 18.5f); lineTo(16.5f, 14f)
            }
        }
        PreviewIconKey.WECHAT -> buildUniformVector("wechat") { s, w ->
            strokePath(s, w) {
                moveTo(7.8f, 18.2f); lineTo(4.2f, 20f); lineTo(5.1f, 16.1f)
                quadTo(3.5f, 14.4f, 3.5f, 12f)
                curveTo(3.5f, 8f, 7.3f, 4.8f, 12f, 4.8f)
                curveTo(16.7f, 4.8f, 20.5f, 8f, 20.5f, 12f)
                curveTo(20.5f, 16f, 16.7f, 19.2f, 12f, 19.2f)
                quadTo(9.6f, 19.2f, 7.8f, 18.2f); close()
                moveTo(9f, 11.2f); lineTo(9.2f, 11.2f)
                moveTo(14.8f, 11.2f); lineTo(15f, 11.2f)
            }
        }
        PreviewIconKey.ALIPAY -> buildUniformVector("alipay") { s, w ->
            strokePath(s, w) {
                moveTo(5.5f, 4.5f); lineTo(18.5f, 4.5f)
                quadTo(20f, 4.5f, 20f, 6f); lineTo(20f, 18f)
                quadTo(20f, 19.5f, 18.5f, 19.5f); lineTo(5.5f, 19.5f)
                quadTo(4f, 19.5f, 4f, 18f); lineTo(4f, 6f)
                quadTo(4f, 4.5f, 5.5f, 4.5f); close()
                moveTo(7.5f, 9f); lineTo(16.5f, 9f)
                moveTo(12f, 7f); lineTo(12f, 12.2f)
                moveTo(8f, 12.2f); lineTo(15.5f, 12.2f)
                quadTo(14f, 15.8f, 8.2f, 16.5f)
                moveTo(11f, 13.8f); lineTo(16.8f, 16.5f)
            }
        }
        else -> createCategoryPreviewIcon(key)
    }
}
