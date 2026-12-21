package com.foldledger.app.ui.designpreview

import androidx.compose.ui.graphics.vector.ImageVector

internal fun createCategoryPreviewIcon(key: PreviewIconKey): ImageVector = when (key) {
    PreviewIconKey.DINING -> buildUniformVector("dining") { s, w ->
        strokePath(s, w) {
            moveTo(6.5f, 4.5f); lineTo(6.5f, 10f)
            quadTo(6.5f, 12.2f, 8.5f, 12.2f); quadTo(10.5f, 12.2f, 10.5f, 10f)
            lineTo(10.5f, 4.5f)
            moveTo(8.5f, 4.5f); lineTo(8.5f, 19.5f)
            moveTo(16.5f, 4.5f); lineTo(16.5f, 19.5f)
            moveTo(16.5f, 4.5f); quadTo(19f, 6.5f, 19f, 11.5f); lineTo(16.5f, 11.5f)
        }
        accentDot(s, 14f, 17f, 1.2f)
    }
    PreviewIconKey.COFFEE -> buildUniformVector("coffee") { s, w ->
        strokePath(s, w) {
            moveTo(5f, 9f); lineTo(16f, 9f); lineTo(16f, 14.5f)
            quadTo(16f, 18.5f, 10.5f, 18.5f); quadTo(5f, 18.5f, 5f, 14.5f); close()
            moveTo(16f, 10.5f); lineTo(18f, 10.5f)
            quadTo(19.8f, 10.5f, 19.8f, 12.5f); quadTo(19.8f, 14.5f, 18f, 14.5f); lineTo(16f, 14.5f)
            moveTo(8.5f, 4.8f); lineTo(8.5f, 6.6f)
            moveTo(12.5f, 4.8f); lineTo(12.5f, 6.6f)
        }
        accentDot(s, 10.5f, 13.5f, 1.8f)
    }
    PreviewIconKey.TRANSPORT -> buildUniformVector("transport") { s, w ->
        strokePath(s, w) {
            moveTo(6.5f, 5f); lineTo(17.5f, 5f)
            quadTo(19f, 5f, 19f, 6.5f); lineTo(19f, 14.5f)
            quadTo(19f, 16f, 17.5f, 16f); lineTo(6.5f, 16f)
            quadTo(5f, 16f, 5f, 14.5f); lineTo(5f, 6.5f)
            quadTo(5f, 5f, 6.5f, 5f); close()
            moveTo(5f, 11f); lineTo(19f, 11f)
            moveTo(8f, 16f); lineTo(6.5f, 19.5f)
            moveTo(16f, 16f); lineTo(17.5f, 19.5f)
        }
        accentDot(s, 8.2f, 13.5f, 1.1f)
        accentDot(s, 15.8f, 13.5f, 1.1f)
    }
    PreviewIconKey.SHOPPING -> buildUniformVector("shopping") { s, w ->
        strokePath(s, w) {
            moveTo(6f, 8.5f); lineTo(18f, 8.5f); lineTo(19f, 19.5f)
            lineTo(5f, 19.5f); close()
            moveTo(9f, 8.5f); lineTo(9f, 7f)
            quadTo(9f, 4.5f, 12f, 4.5f); quadTo(15f, 4.5f, 15f, 7f); lineTo(15f, 8.5f)
        }
        accentDot(s, 12f, 14f, 1.8f)
    }
    PreviewIconKey.DAILY -> buildUniformVector("daily") { s, w ->
        strokePath(s, w) {
            moveTo(5f, 8f); lineTo(12f, 4.5f); lineTo(19f, 8f); lineTo(19f, 16.5f)
            lineTo(12f, 20f); lineTo(5f, 16.5f); close()
            moveTo(5f, 8f); lineTo(12f, 11.5f); lineTo(19f, 8f)
            moveTo(12f, 11.5f); lineTo(12f, 20f)
        }
    }
    PreviewIconKey.ENTERTAINMENT -> buildUniformVector("entertainment") { s, w ->
        strokePath(s, w) {
            moveTo(12f, 4.5f); lineTo(14.1f, 9.2f); lineTo(19.2f, 9.7f)
            lineTo(15.3f, 13.2f); lineTo(16.4f, 18.4f); lineTo(12f, 15.8f)
            lineTo(7.6f, 18.4f); lineTo(8.7f, 13.2f); lineTo(4.8f, 9.7f)
            lineTo(9.9f, 9.2f); close()
        }
    }
    PreviewIconKey.HOME -> buildUniformVector("home") { s, w ->
        strokePath(s, w) {
            moveTo(4.5f, 10.5f); lineTo(12f, 4.5f); lineTo(19.5f, 10.5f)
            moveTo(6.5f, 9f); lineTo(6.5f, 19f); lineTo(17.5f, 19f); lineTo(17.5f, 9f)
            moveTo(10.2f, 19f); lineTo(10.2f, 14f); lineTo(13.8f, 14f); lineTo(13.8f, 19f)
        }
    }
    PreviewIconKey.MEDICAL -> buildUniformVector("medical") { s, w ->
        strokePath(s, w) {
            moveTo(5.5f, 5.5f); lineTo(18.5f, 5.5f)
            quadTo(20f, 5.5f, 20f, 7f); lineTo(20f, 17.5f)
            quadTo(20f, 19f, 18.5f, 19f); lineTo(5.5f, 19f)
            quadTo(4f, 19f, 4f, 17.5f); lineTo(4f, 7f)
            quadTo(4f, 5.5f, 5.5f, 5.5f); close()
            moveTo(12f, 9f); lineTo(12f, 15.5f)
            moveTo(8.8f, 12.2f); lineTo(15.2f, 12.2f)
        }
    }
    PreviewIconKey.STUDY -> buildUniformVector("study") { s, w ->
        strokePath(s, w) {
            moveTo(4.5f, 6f); quadTo(8.5f, 4.5f, 12f, 6.5f)
            quadTo(15.5f, 4.5f, 19.5f, 6f); lineTo(19.5f, 18f)
            quadTo(15.5f, 16.5f, 12f, 18.5f); quadTo(8.5f, 16.5f, 4.5f, 18f); close()
            moveTo(12f, 6.5f); lineTo(12f, 18.5f)
        }
    }
    PreviewIconKey.OTHER -> buildUniformVector("other") { s, w ->
        strokePath(s, w) {
            moveTo(6.5f, 12f); arcTo(1.2f, 1.2f, 0f, true, true, 4.1f, 12f)
            arcTo(1.2f, 1.2f, 0f, true, true, 6.5f, 12f)
            moveTo(13.2f, 12f); arcTo(1.2f, 1.2f, 0f, true, true, 10.8f, 12f)
            arcTo(1.2f, 1.2f, 0f, true, true, 13.2f, 12f)
            moveTo(19.9f, 12f); arcTo(1.2f, 1.2f, 0f, true, true, 17.5f, 12f)
            arcTo(1.2f, 1.2f, 0f, true, true, 19.9f, 12f)
        }
    }
    PreviewIconKey.SALARY -> buildUniformVector("salary") { s, w ->
        strokePath(s, w) {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            quadTo(20.5f, 7f, 20.5f, 8f); lineTo(20.5f, 16.5f)
            quadTo(20.5f, 17.5f, 19.5f, 17.5f); lineTo(4.5f, 17.5f)
            quadTo(3.5f, 17.5f, 3.5f, 16.5f); lineTo(3.5f, 8f)
            quadTo(3.5f, 7f, 4.5f, 7f); close()
            moveTo(15f, 12.2f); lineTo(20.5f, 12.2f)
        }
        accentDot(s, 14.5f, 12.2f, 1.4f)
    }
    PreviewIconKey.FINANCE -> buildUniformVector("finance") { s, w ->
        strokePath(s, w) {
            moveTo(4.5f, 16.5f); lineTo(9.5f, 11.5f); lineTo(13f, 14.5f); lineTo(19.5f, 7.5f)
            moveTo(15.5f, 7.5f); lineTo(19.5f, 7.5f); lineTo(19.5f, 11.5f)
        }
    }
    else -> buildUniformVector("fallback") { s, w ->
        strokePath(s, w) { moveTo(6f, 12f); lineTo(18f, 12f) }
    }
}
