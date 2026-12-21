package com.foldledger.app.ui.ledger

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.foldledger.app.FoldLedgerApplication
import com.foldledger.app.core.data.*
import com.foldledger.app.core.designsystem.CategoryIconSlot
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens
import com.foldledger.app.ui.components.FoldLedgerModalContainer
import com.foldledger.app.ui.components.OverlaySize
import com.foldledger.app.ui.designpreview.PreviewCategory
import com.foldledger.app.ui.designpreview.PreviewEntryDraft
import com.foldledger.app.ui.designpreview.PreviewTransaction
import com.foldledger.app.ui.designpreview.redesign.CategoryIconView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun iconContainer() = (LocalContext.current.applicationContext as? FoldLedgerApplication)?.appContainer

@Composable
internal fun TransactionIconBadge(icon: DisplayIcon?, size: Dp, fallback: @Composable () -> Unit) {
    val shape = Modifier.size(size).clip(FoldLedgerWorkspaceTokens.BadgeShape)
    val brand = if (icon?.type == "BRAND") BrandIconRegistry.byKey[icon.value] else null
    when {
        brand != null -> Image(painterResource(brand.drawable), brand.name, shape)
        icon?.type == "LOCAL_IMAGE" -> key(icon.value) {
            val store = iconContainer()?.billIcons
            val bitmap by produceState<android.graphics.Bitmap?>(null, store, icon.value) {
                value = withContext(Dispatchers.IO) { store?.load(icon.value) }
            }
            val image = bitmap
            if (image != null) Image(image.asImageBitmap(), "自定义图片", shape) else fallback()
        }
        else -> fallback()
    }
}

@Composable
internal fun TransactionIconBadge(transaction: PreviewTransaction, size: Dp, slot: CategoryIconSlot = CategoryIconSlot.LEDGER_LIST) {
    val parent = transaction.iconKeyOverride ?: transaction.icon.name.lowercase()
    TransactionIconBadge(transaction.displayIcon, size) {
        CategoryIconView(transaction.subCategoryIconKey ?: transaction.subCategory ?: parent,
            slot, transaction.subCategory ?: transaction.primaryCategory, parent, iconSizeOverride = size)
    }
}

@Composable
internal fun iconRules(): List<com.foldledger.app.core.database.MerchantIconRule> {
    val db = iconContainer()?.database ?: return emptyList()
    return remember(db) { db.icons().observe() }.collectAsStateWithLifecycle(emptyList()).value
}

@Composable
internal fun draftIcon(draft: PreviewEntryDraft): DisplayIcon? {
    val rules = iconRules()
    return remember(draft, rules) {
        when {
            draft.iconChoice != null -> draft.iconChoice.icon
            draft.originalLocked || draft.originalNote == draft.noteText.trim() -> draft.originalIcon
            else -> TransactionIconMatcher.match(draft.merchant, draft.noteText, rules)
        }
    }
}

@Composable
internal fun DraftBadge(draft: PreviewEntryDraft, category: PreviewCategory,
                       update: ((PreviewEntryDraft) -> Unit)? = null, openInPane: (() -> Unit)? = null) {
    val icon = draftIcon(draft)
    val parent = category.iconKeyOverride ?: category.icon.name.lowercase()
    val name = draft.selectedSubCategory
    val size = if (update == null) CategoryIconSlot.COMPACT_CONTEXT.sizeDp else 34.dp
    var open by rememberSaveable(draft.editingTransactionId) { mutableStateOf(false) }
    Box(if (update == null) Modifier else Modifier.changeBadge { if (openInPane != null) openInPane() else open = true }, contentAlignment = Alignment.Center) {
        TransactionIconBadge(icon, size) {
            CategoryIconView(name?.let { category.subCategoryIconKeys[it] ?: it } ?: parent,
                CategoryIconSlot.COMPACT_CONTEXT, name ?: category.name, parent, iconSizeOverride = size)
        }
    }
    if (open && update != null) {
        DraftIconPicker(draft, false, update) { open = false }
    }
}

@Composable
internal fun DraftIconPicker(draft: PreviewEntryDraft, embedded: Boolean,
                             update: (PreviewEntryDraft) -> Unit, close: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = embedded, onBack = close)
    FoldLedgerModalContainer(onDismissRequest = close, size = OverlaySize.FORM, embedded = embedded) {
        IconPicker(draftIcon(draft), draft.merchant, draft.noteText, draft.iconChoice?.rememberKeyword,
            close = close) {
            update(draft.copy(iconChoice = it))
            close()
        }
    }
}

internal fun Modifier.changeBadge(open: () -> Unit) = size(48.dp)
    .clip(FoldLedgerWorkspaceTokens.ControlShape)
    .semantics { contentDescription = "自定义展示图标" }
    .clickable(role = Role.Button, onClick = open)
