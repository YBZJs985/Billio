package com.foldledger.app.core.data.autoaccounting

/**
 * 无感记账完成后的结果展示方式。
 *
 * SYSTEM 使用 Android 系统通知（悬浮通知），样式由系统统一渲染；
 * CARD 保留 Billio 自绘悬浮卡片，便于后续扩展自定义样式。
 */
enum class PaymentPopupStyle(val label: String, val summary: String) {
    SYSTEM("系统级弹窗", "使用系统悬浮通知展示记账结果，风格由系统统一"),
    CARD("Billio 卡片", "使用应用自绘悬浮卡片，保留后续自定义样式");

    companion object {
        fun fromWire(raw: String?): PaymentPopupStyle =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}
