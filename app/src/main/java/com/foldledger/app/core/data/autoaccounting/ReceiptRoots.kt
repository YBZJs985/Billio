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

    /** 原有两段根选择：保持 4 参数调用与尾随 lambda 的前台根语义不变。 */
    fun select(
        target: PaymentWindow,
        active: AccessibilityNodeInfo?,
        note: (String) -> Unit,
        foregroundRoot: () -> AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? = selectInternal(target, active, note, foregroundRoot, null)

    /** 仅已适配候选页使用：在前台窗口根之后增加事件来源/同窗口根补偿。 */
    fun select(
        target: PaymentWindow,
        active: AccessibilityNodeInfo?,
        note: (String) -> Unit,
        foregroundRoot: () -> AccessibilityNodeInfo?,
        recoveryRoot: (() -> AccessibilityNodeInfo?)?
    ): AccessibilityNodeInfo? = selectInternal(target, active, note, foregroundRoot, recoveryRoot)

    private fun selectInternal(
        target: PaymentWindow,
        active: AccessibilityNodeInfo?,
        note: (String) -> Unit,
        foregroundRoot: () -> AccessibilityNodeInfo?,
        recoveryRoot: (() -> AccessibilityNodeInfo?)?
    ): AccessibilityNodeInfo? {
        var secondary: AccessibilityNodeInfo? = null
        var recovery: AccessibilityNodeInfo? = null
        var selected: AccessibilityNodeInfo? = null
        try {
            if (recoveryRoot == null) {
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
            }

            // 已适配候选页的回退读取路径：
            // 活动根 → 同一前台窗口根 → 事件来源/同一 windowId 的其他窗口根。
            // 仍然要求包名、windowId 一致，且任何一层出现密码/可编辑/敏感节点都立即停止。
            if (active != null && blocked(active)) {
                note("活动根为密码、可编辑或敏感节点，停止")
                return null
            }
            if (active != null && matches(active, target) && !empty(active)) {
                selected = active
                note("活动根与前台付款窗口一致")
                return active
            }
            val reason = when {
                active == null -> "活动根缺失"
                !matches(active, target) -> "活动根与付款窗口或来源不符"
                else -> "活动根不可见且无子项"
            }
            val other = foregroundRoot()
            secondary = other
            if (other != null && matches(other, target) && !blocked(other) && !empty(other)) {
                selected = other
                note("$reason，前台窗口根可见=${other.isVisibleToUser}，子项=${other.childCount}")
                return other
            }
            val third = recoveryRoot()
            recovery = third
            if (third != null && matches(third, target) && !blocked(third)) {
                selected = third
                note("$reason，改用事件来源或同窗口备用根补偿，可见=${third.isVisibleToUser}，子项=${third.childCount}")
                return third
            }
            if (third != null && matches(third, target) && blocked(third)) {
                note("$reason，备用根为密码、可编辑或敏感节点，停止")
                return null
            }
            if (active != null && matches(active, target)) {
                selected = active
                note("$reason，备用根不可用，返回活动根等待刷新")
                return active
            }
            if (other != null && matches(other, target) && !blocked(other)) {
                selected = other
                note("$reason，前台窗口根暂为空，等待刷新")
                return other
            }
            note("$reason，同窗口根与事件来源均无可用节点")
            return null
        } finally {
            if (active !== selected) active?.releaseNode()
            if (secondary !== active && secondary !== selected) secondary?.releaseNode()
            if (recovery !== active && recovery !== secondary && recovery !== selected) recovery?.releaseNode()
        }
    }
}
