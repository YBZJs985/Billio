package com.foldledger.app.ui.reimbursement

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as C
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Shape
import com.foldledger.app.core.reimbursement.ClaimProject
import com.foldledger.app.core.reimbursement.receipts
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft

private enum class Field { PROJECT, CREATE, NOTE, CATEGORY, CHILD }
private enum class ClaimChoice { KIND, RECEIPT }

@Composable
internal fun ClaimCategoryIcon(name: String, size: Dp = 24.dp) {
    val key = when (name) {
        "设备" -> "digital"
        "住宿" -> "home"
        "道具" -> "shopping"
        "场地" -> "movie"
        "人员劳务" -> "salary"
        "其它" -> "other"
        else -> null
    }
    CategoryIconView(key, CategoryIconSlot.SUB_CATEGORY, name, contentDescription = null, iconSizeOverride = size)
}

@Composable
private fun BillCategoryIcon(row: PreviewCategory, child: String? = null) {
    CategoryIconView(child?.let { row.subCategoryIconKeys[it] ?: it } ?: row.iconKeyOverride,
        CategoryIconSlot.SUB_CATEGORY, child ?: row.name, row.iconKeyOverride, null, iconSizeOverride = 24.dp)
}

@Composable
internal fun ReceiptIcon(value: String, size: Dp = 21.dp) {
    val ink = C.InkSecondary
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val paper = Path().apply {
            moveTo(4*u, 4*u)
            quadraticTo(4*u, 2*u, 6*u, 2*u)
            lineTo(18*u, 2*u)
            quadraticTo(20*u, 2*u, 20*u, 4*u)
            lineTo(20*u, 21*u)
            lineTo(16*u, 19*u)
            lineTo(12*u, 21*u)
            lineTo(8*u, 19*u)
            lineTo(4*u, 21*u)
            close()
        }
        drawPath(paper, ink, style = Stroke(1.7f*u, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(ink, Offset(x*u, y*u), Offset(a*u, b*u), 1.8f*u, StrokeCap.Round)
        when (value) {
            "HAS_RECEIPT" -> { line(8, 11, 11, 14); line(11, 14, 16, 8) }
            "NO_RECEIPT" -> { line(9, 8, 15, 14); line(9, 14, 15, 8) }
            else -> { line(8, 9, 16, 9); line(8, 13, 13, 13) }
        }
    }
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(19.dp), tint = C.InkMuted)

@Composable
internal fun EntryField(title: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(),
    placeholder: Boolean = false, icon: (@Composable () -> Unit)? = null, action: () -> Unit) {
    Row(modifier.heightIn(min = 50.dp).clickable(role = Role.Button, onClickLabel = title, onClick = action)
        .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(title, size = 14)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically) {
            icon?.invoke()
            Text(value, color = if (placeholder) C.InkMuted else C.InkPrimary, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        }
        Arrow()
    }
}

@Composable
internal fun ClaimFields(category: Long, receipt: String, select: (Long) -> Unit, mark: (String) -> Unit) {
    val rows = LocalClaims.current.data.categories
    val kind = rows.find { it.id == category }
    var field by rememberSaveable { mutableStateOf<ClaimChoice?>(null) }
    val close = { field = null }
    EntryField("报销类别", kind?.name ?: "请选择", icon = { kind?.let { ClaimCategoryIcon(it.name) } }) { field = ClaimChoice.KIND }
    Rule()
    EntryField("票据状态", receipts[receipt] ?: "未标", icon = { ReceiptIcon(receipt) }) { field = ClaimChoice.RECEIPT }
    when (field) {
        ClaimChoice.KIND -> FoldLedgerSelectionSheetOrDialog("报销类别",
            rows.map { row -> FoldLedgerSelectionOption(row.id, row.name) { ClaimCategoryIcon(row.name) } }, category,
            { select(it); close() }, close)
        ClaimChoice.RECEIPT -> FoldLedgerSelectionSheetOrDialog("票据状态",
            receipts.map { (id, label) -> FoldLedgerSelectionOption(id, label) { ReceiptIcon(id) } }, receipt,
            { mark(it); close() }, close)
        null -> Unit
    }
}

@Composable
internal fun EntryClaim(draft: PreviewEntryDraft, categories: List<PreviewCategory>, selected: PreviewCategory,
    update: (PreviewEntryDraft) -> Unit, modifier: Modifier) {
    val snapshot = LocalClaims.current
    val project = snapshot.active.find { it.id == draft.claimProject }
    val kind = snapshot.data.categories.find { it.id == draft.claimCategory } ?: snapshot.guess(selected.name)
    var field by rememberSaveable { mutableStateOf<Field?>(null) }
    var parent by rememberSaveable { mutableStateOf<Long?>(null) }
    val close = { field = null }
    fun category(row: PreviewCategory, child: String? = null) {
        update(draft.copy(selectedPrimaryId = row.id, selectedSubCategory = child,
            selectedSubCategoryId = child?.let { row.subCategoryIds[it] }))
        close()
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().clip(Shape.CardShape).background(C.SoftRecessedBg)
            .clickable(role = Role.Button, onClickLabel = "选择报销项目") { field = Field.PROJECT }
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).background(C.AccentYellow, Shape.PillShape), contentAlignment = Alignment.Center) {
                BillioFeatureIcon(BillioFeatureGlyph.LEDGER_BOOKS, size = 23.dp, primaryColor = C.OnAccentYellow)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label("报销项目", size = 12)
                Text(project?.name ?: "无项目", color = C.InkPrimary, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Label("选择", size = 14)
            Arrow()
        }
        Column(Modifier.fillMaxWidth().clip(Shape.CardShape).background(C.PillSurface)) {
            ClaimFields(kind.id, draft.claimReceipt, { update(draft.copy(claimCategory = it)) },
                { update(draft.copy(claimReceipt = it)) })
            Rule()
            EntryField("账单分类", listOfNotNull(selected.name, draft.selectedSubCategory).joinToString(" · "),
                icon = { BillCategoryIcon(selected, draft.selectedSubCategory) }) { field = Field.CATEGORY }
            Rule()
            EntryField("报销备注", draft.claimNote.ifBlank { project?.note.orEmpty().ifBlank { "选填" } },
                placeholder = draft.claimNote.isBlank() && project?.note.isNullOrBlank()) { field = Field.NOTE }
        }
    }
    when (field) {
        Field.PROJECT -> FoldLedgerSelectionSheetOrDialog("报销项目",
            listOf(FoldLedgerSelectionOption(0L, "无项目")) + snapshot.active.map {
                FoldLedgerSelectionOption(it.id, it.name, it.target.ifBlank { null })
            }, project?.id ?: 0L, { id -> update(draft.copy(claimProject = id.takeIf { it != 0L })); close() },
            close, footerContent = {
                FoldLedgerPrimaryButton("新建项目", { field = Field.CREATE }, Modifier.fillMaxWidth())
            })
        Field.CREATE -> ProjectForm(ClaimProject(name = ""), close) { update(draft.copy(claimProject = it)) }
        Field.CATEGORY -> FoldLedgerSelectionSheetOrDialog("账单分类",
            categories.map { row -> FoldLedgerSelectionOption(row.id, row.name) { BillCategoryIcon(row) } }, selected.id, { id ->
                val row = categories.first { it.id == id }
                if (row.subCategories.isEmpty()) category(row)
                else { parent = id; field = Field.CHILD }
            }, close)
        Field.CHILD -> categories.find { it.id == parent }?.let { row ->
            FoldLedgerSelectionSheetOrDialog(row.name,
                listOf(FoldLedgerSelectionOption("", row.name) { BillCategoryIcon(row) }) +
                    row.subCategories.map { name -> FoldLedgerSelectionOption(name, name) { BillCategoryIcon(row, name) } },
                if (row.id == selected.id) draft.selectedSubCategory.orEmpty() else null,
                { category(row, it.ifBlank { null }) }, close, onBack = { field = Field.CATEGORY })
        }
        Field.NOTE -> {
            var note by rememberSaveable { mutableStateOf(draft.claimNote) }
            ClaimForm("报销备注", onConfirm = { update(draft.copy(claimNote = note)); close() }, onDismiss = close) {
                FoldLedgerInputField(note, { note = it }, placeholder = project?.note.orEmpty().ifBlank { "选填" })
            }
        }
        null -> Unit
    }
}
