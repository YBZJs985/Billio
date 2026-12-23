package com.foldledger.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace

/** 报销和往来共用三列；先为金额留出宽度，长标题在中间列省略。 */
@Composable
internal fun LedgerRecordRow(
    title: String,
    selected: Boolean,
    clickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
    details: @Composable ColumnScope.() -> Unit,
    trailing: @Composable ColumnScope.() -> Unit
) {
    Row(
        modifier.fillMaxWidth().clip(Workspace.CardShape)
            .background(if (selected) Colors.WarmSelectedWash else Colors.PillSurface)
            .clickable(onClickLabel = clickLabel, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Colors.InkPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            details()
        }
        Column(Modifier.widthIn(max = 130.dp), horizontalAlignment = Alignment.End, content = trailing)
    }
}

@Composable
internal fun LedgerRecordAmount(text: String) {
    Text(text, fontSize = 16.sp, lineHeight = 21.sp, color = Colors.WarmInk, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun LedgerRecordStatus(text: String, color: Color, modifier: Modifier = Modifier, dot: Color = color) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Spacer(Modifier.size(7.dp).background(dot, Workspace.PillShape))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
