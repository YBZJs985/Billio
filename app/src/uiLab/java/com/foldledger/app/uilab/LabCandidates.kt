package com.foldledger.app.uilab

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.foldledger.app.core.designsystem.FoldLedgerAppearance
import com.foldledger.app.core.designsystem.FoldLedgerActionTokens
import com.foldledger.app.core.designsystem.FoldLedgerControlStyle
import com.foldledger.app.core.designsystem.FoldLedgerFeedbackStyle
import com.foldledger.app.core.designsystem.FoldLedgerSurfaceStyle
import com.foldledger.app.core.designsystem.FoldLedgerTypeStyle
import kotlin.math.roundToInt
import org.json.JSONObject

internal enum class LabGroup(val label: String, val options: List<String>, val fixture: String) {
    SHAPE("圆角与描边", listOf("克制棱角", "连续圆角"), "嵌套卡片"),
    SPACE("间距与阴影", listOf("轻描边", "低扩散"), "密度与可见边界"),
    TYPE("文字、金额与图标", listOf("清晰紧凑", "舒展易读"), "金额与中英混排"),
    ACTION("按钮与选择", listOf("紧凑平面", "舒展平面"), "动作与状态"),
    FORM("字段、菜单与弹层", listOf("凹面表单", "清晰轮廓"), "系统 IME 与表单"),
    MOTION("按压与选态", listOf("底色确认", "微缩回弹"), "点按、拖离、连续切换")
}

internal data class LabParameter(val id: String, val label: String, val value: Float, val range: ClosedFloatingPointRange<Float>)

internal fun appearanceFor(group: LabGroup, option: Int, edits: Map<String, Float>, multiplier: Float): FoldLedgerAppearance {
    if (option == 0) return FoldLedgerAppearance()
    val second = option == 2
    fun value(id: String, default: Float) = edits[id] ?: default
    fun integer(id: String, default: Int) = value(id, default.toFloat()).roundToInt()
    return when (group) {
        LabGroup.SHAPE -> FoldLedgerAppearance(surface = FoldLedgerSurfaceStyle(
            radius = integer("radius", if (second) 26 else 20),
            insetRadius = integer("insetRadius", if (second) 16 else 12),
            outlineAlpha = value("outlineAlpha", if (second) .035f else .08f)
        ))
        LabGroup.SPACE -> FoldLedgerAppearance(surface = FoldLedgerSurfaceStyle(
            padding = integer("padding", if (second) 18 else 14),
            gap = integer("gap", if (second) 16 else 12),
            elevation = if (second) 2 else 0,
            blur = integer("blur", if (second) 6 else 0),
            shadowAlpha = value("shadowAlpha", if (second) .055f else 0f),
            outlineAlpha = if (second) 0f else .075f
        ))
        LabGroup.TYPE -> FoldLedgerAppearance(type = FoldLedgerTypeStyle(
            secondary = if (second) Color(0xFF545C67) else Color(0xFF5B626E),
            focus = if (second) Color(0xFF715A00) else Color(0xFF4E515B),
            bodySize = integer("bodySize", if (second) 16 else 14),
            bodyLineHeight = integer("bodyLineHeight", if (second) 24 else 20),
            amountSize = integer("amountSize", if (second) 36 else 32),
            fractionSize = if (second) 21 else 19,
            iconSize = integer("iconSize", if (second) 38 else 32)
        ))
        LabGroup.ACTION -> FoldLedgerAppearance(control = FoldLedgerControlStyle(
            radius = integer("radius", if (second) 16 else 12),
            minHeight = integer("minHeight", if (second) 52 else 48)
        ))
        LabGroup.FORM -> FoldLedgerAppearance(
            control = FoldLedgerControlStyle(
                radius = integer("radius", if (second) 12 else 16),
                focusWidth = value("focusWidth", if (second) 1.75f else 1.5f),
                filledField = !second,
                menuRadius = integer("menuRadius", if (second) 14 else 18),
                panelRadius = integer("panelRadius", if (second) 22 else 26),
                panelShadow = integer("panelShadow", if (second) 12 else 16)
            ),
            type = FoldLedgerTypeStyle(secondary = Color(0xFF5B626E), focus = Color(0xFF715A00))
        )
        LabGroup.MOTION -> FoldLedgerAppearance(feedback = FoldLedgerFeedbackStyle(
            scale = value("scale", if (second) .978f else 1f),
            alpha = value("alpha", if (second) .075f else .105f),
            pressMs = integer("pressMs", if (second) 65 else 45),
            releaseMs = integer("releaseMs", if (second) 155 else 115),
            panelMs = integer("panelMs", if (second) 165 else 135),
            menuMs = integer("menuMs", if (second) 135 else 105),
            springRelease = second && value("springRelease", 1f) >= .5f,
            damping = value("damping", .84f),
            stiffness = value("stiffness", 560f),
            timeMultiplier = multiplier
        ))
    }
}

internal fun parametersFor(group: LabGroup, option: Int, edits: Map<String, Float>): List<LabParameter> {
    if (option == 0) return emptyList()
    val spec = appearanceFor(group, option, edits, 1f)
    fun setting(id: String, label: String, value: Number, range: ClosedFloatingPointRange<Float>) =
        LabParameter(id, label, value.toFloat(), range)
    return when (group) {
        LabGroup.SHAPE -> spec.surface!!.run { listOf(
            setting("radius", "主卡圆角 · dp", radius, 16f..30f),
            setting("insetRadius", "内嵌圆角 · dp", insetRadius, 8f..20f),
            setting("outlineAlpha", "描边透明度", outlineAlpha, 0f..0.14f)
        ) }
        LabGroup.SPACE -> spec.surface!!.run { listOf(
            setting("padding", "卡片内距 · dp", padding, 12f..22f),
            setting("gap", "卡片间距 · dp", gap, 10f..22f),
            setting("blur", "阴影扩散 · dp", blur, 0f..14f),
            setting("shadowAlpha", "阴影透明度", shadowAlpha, 0f..0.12f)
        ) }
        LabGroup.TYPE -> spec.type!!.run { listOf(
            setting("bodySize", "正文 · sp", bodySize, 13f..18f),
            setting("bodyLineHeight", "行高 · sp", bodyLineHeight, 18f..26f),
            setting("amountSize", "金额 · sp", amountSize, 26f..42f),
            setting("iconSize", "图标 · dp", iconSize, 28f..42f)
        ) }
        LabGroup.ACTION -> spec.control!!.run { listOf(
            setting("radius", "按钮圆角 · dp", radius, 10f..22f),
            setting("minHeight", "控件最小高度 · dp", minHeight, 48f..58f)
        ) }
        LabGroup.FORM -> spec.control!!.run { listOf(
            setting("radius", "字段圆角 · dp", radius, 10f..20f),
            setting("focusWidth", "焦点描边 · dp", focusWidth, 1.25f..2.5f),
            setting("menuRadius", "菜单圆角 · dp", menuRadius, 12f..24f),
            setting("panelRadius", "面板圆角 · dp", panelRadius, 18f..30f),
            setting("panelShadow", "面板阴影扩散 · dp", panelShadow, 8f..24f)
        ) }
        LabGroup.MOTION -> spec.feedback!!.run { listOf(
            setting("scale", "按压缩放", scale, .955f..1f),
            setting("alpha", "按下透明度", alpha, .045f..0.16f),
            setting("pressMs", "按下 · ms", pressMs, 30f..110f),
            setting("releaseMs", "释放 · ms（缓动）", releaseMs, 80f..220f),
            setting("panelMs", "弹层 · ms", panelMs, 100f..230f),
            setting("menuMs", "菜单 · ms", menuMs, 80f..190f),
            setting("springRelease", "释放曲线 · 缓动 → 弹簧", if (springRelease) 1 else 0, 0f..1f),
            setting("damping", "弹簧阻尼", damping, .75f..1f),
            setting("stiffness", "弹簧刚度", stiffness, 400f..720f)
        ) }
    }
}

internal fun tokenRecord(group: LabGroup, option: Int, edits: Map<String, Float>): JSONObject {
    val appearance = appearanceFor(group, option, edits, 1f)
    return JSONObject().apply {
        if (option == 0) put("source", "R3 production")
        parametersFor(group, option, edits).forEach { put(it.id, it.value.toDouble()) }
        appearance.surface?.let { put("elevation", it.elevation); put("outlineAlpha", it.outlineAlpha.toDouble()) }
        appearance.type?.let {
            put("secondary_argb", it.secondary.toArgb())
            put("focus_argb", it.focus.toArgb())
            put("fractionSize", it.fractionSize)
        }
        appearance.control?.let { put("filledField", it.filledField) }
        if (group == LabGroup.ACTION || group == LabGroup.MOTION) {
            put("primary_fill_argb", FoldLedgerActionTokens.Primary.fill.toArgb())
            put("primary_pressed_argb", FoldLedgerActionTokens.Primary.pressed.toArgb())
        }
    }
}
