package com.foldledger.app.core.data.autoaccounting

/** 识别完成后的三种处理方式。 */
enum class AutoAccountingMode(val label: String, val summary: String) {
    CONFIRM("逐笔确认", "识别金额和类别，弹窗确认后入账"),
    MANUAL_AMOUNT("手动确认金额", "保留商户识别，弹窗手动填写或修改金额"),
    SILENT("完全无感", "直接入账，按所选样式显示可点击的记账结果");

    companion object {
        fun fromWire(raw: String?): AutoAccountingMode =
            entries.firstOrNull { it.name == raw } ?: CONFIRM
    }
}
