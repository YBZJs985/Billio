package com.foldledger.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.foldledger.app.core.designsystem.FoldLedgerColors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens

@Composable
internal fun Modifier.foldChoiceSurface(
    selected: Boolean,
    shape: Shape = FoldLedgerWorkspaceTokens.PillShape,
    idle: Color = FoldLedgerColors.WarmSoftSurface
): Modifier {
    if (liquidPreview) {
        if (idle == Color.Transparent) return clip(shape).then(if (selected) Modifier.glassSelection(compact = true) else Modifier)
        return neutralControl(shape, selected)
    }
    return clip(shape)
        .background(if (selected) FoldLedgerColors.WarmSelectedWash else idle)
        .then(
            if (selected) Modifier.border(
                FoldLedgerWorkspaceTokens.SelectedBorderWidth,
                FoldLedgerColors.WarmSelectedBorder,
                shape
            ) else Modifier
        )
}
