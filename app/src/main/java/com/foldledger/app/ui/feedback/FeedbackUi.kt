package com.foldledger.app.ui.feedback

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.foldledger.app.core.adaptive.AdaptiveLayoutSpec
import com.foldledger.app.core.data.autoaccounting.FeedbackDiagnostics
import com.foldledger.app.ui.components.BillioActionRow
import com.foldledger.app.ui.components.FoldLedgerIconBadge
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import com.foldledger.app.ui.components.FoldLedgerBody
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.FoldLedgerModalHeader
import com.foldledger.app.ui.components.FoldLedgerPanelBody
import com.foldledger.app.ui.components.FoldLedgerPrimaryButton
import com.foldledger.app.ui.components.FoldLedgerSecondaryButton
import com.foldledger.app.ui.components.OverlayPlacement
import com.foldledger.app.ui.components.OverlaySize

private val form = Uri.parse("https://hikeyframe.feishu.cn/share/base/form/shrcnVca4KVdnLBVBNqBt9MC39e")
private const val basicsCopied = "已复制基础环境信息，打开表单后可直接粘贴"
private const val diagnosticsCopied = "已复制脱敏诊断文本"
private const val clipboardFailure = "无法复制到剪贴板，请重试"

private fun copyFeedback(context: Context, text: String): Boolean = try {
    val clip = ClipData.newPlainText("Billio", text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(clip)
    true
} catch (_: RuntimeException) {
    false
}

private fun openForm(context: Context): Boolean = try {
    val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        .addCategory(Intent.CATEGORY_BROWSABLE)
    // Resolve with a generic web URI. The launched browser receives only the fixed form URI.
    context.startActivity(Intent(Intent.ACTION_VIEW, form)
        .addCategory(Intent.CATEGORY_BROWSABLE).apply { selector = browser })
    true
} catch (_: RuntimeException) {
    false
}

private fun toast(context: Context, text: String) =
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

@Composable
internal fun BasicFeedbackAction(spec: AdaptiveLayoutSpec) {
    val context = LocalContext.current
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    fun copy(): Boolean {
        val ok = copyFeedback(context, FeedbackDiagnostics.environment(spec))
        status = if (ok) null else clipboardFailure
        return ok
    }
    BillioActionRow(
        title = "意见反馈",
        leading = { FoldLedgerIconBadge(previewIcon(PreviewIconKey.EDIT)) },
        onClick = {
            if (copy()) {
                toast(context, basicsCopied)
                if (!openForm(context)) status = "无法打开浏览器。基础环境信息已复制。"
            }
        }
    )
    status?.let { FeedbackStatus(it) }
}

@Composable
internal fun FeedbackReportDialog(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var status by rememberSaveable(report) { mutableStateOf<String?>(null) }
    fun copy(): Boolean {
        val ok = copyFeedback(context, report)
        status = if (ok) diagnosticsCopied else clipboardFailure
        return ok
    }
    FoldLedgerModalContainer(
        onDismissRequest = onClose,
        dismissOnClickOutside = false,
        placement = OverlayPlacement.CENTER,
        size = OverlaySize.FORM
    ) {
        FoldLedgerPanelBody(
            header = { FoldLedgerModalHeader("脱敏诊断预览", onClose = onClose) },
            content = { FoldLedgerBody(report, secondary = true) },
            actions = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    status?.let { FeedbackStatus(it) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FoldLedgerSecondaryButton("仅复制诊断文本", { copy() }, Modifier.weight(1f))
                        FoldLedgerPrimaryButton("复制并前往提交", {
                            if (copy()) {
                                if (openForm(context)) {
                                    toast(context, diagnosticsCopied)
                                    onClose()
                                } else status = "无法打开浏览器。脱敏诊断文本已复制。"
                            }
                        }, Modifier.weight(1f))
                    }
                }
            }
        )
    }
}

@Composable
private fun FeedbackStatus(message: String) {
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        FoldLedgerBody(message, secondary = true)
    }
}
