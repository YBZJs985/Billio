package com.foldledger.app.core.data.autoaccounting

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

/** Owns both candidates, transferring only the selected root to the caller. */
internal object ReceiptRoots {
    fun matches(root: AccessibilityNodeInfo, target: PaymentWindow): Boolean =
        root.windowId == target.id && root.packageName?.toString() == target.source.packageName

    private fun blocked(root: AccessibilityNodeInfo): Boolean =
        root.isPassword || root.isEditable || (Build.VERSION.SDK_INT >= 34 && root.isAccessibilityDataSensitive)

    private fun empty(root: AccessibilityNodeInfo) = !root.isVisibleToUser && root.childCount == 0

    fun select(
        target: PaymentWindow,
        active: AccessibilityNodeInfo?,
        note: (String) -> Unit,
        foregroundRoot: () -> AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        var secondary: AccessibilityNodeInfo? = null
        var selected: AccessibilityNodeInfo? = null
        try {
            if (active != null && !matches(active, target)) {
                note("活动根与付款窗口或来源不符，停止")
                return null
            }
            if (active != null && blocked(active)) {
                note("活动根为密码、可编辑或敏感节点，停止")
                return null
            }
            if (active != null && !empty(active)) {
                selected = active
                note("活动根与前台付款窗口一致")
                return active
            }
            val reason = if (active == null) "活动根缺失" else "活动根不可见且无子项"
            val other = foregroundRoot()
            secondary = other
            if (other == null) {
                note("$reason，同一前台窗口无可用根")
                selected = active
                return active
            }
            if (!matches(other, target) || blocked(other)) {
                note("$reason，窗口根来源不符或受保护，停止")
                return null
            }
            selected = other
            note("$reason，前台窗口根可见=${other.isVisibleToUser}，子项=${other.childCount}")
            return other
        } finally {
            if (active !== selected) active?.releaseNode()
            if (secondary !== active && secondary !== selected) secondary?.releaseNode()
        }
    }
}
