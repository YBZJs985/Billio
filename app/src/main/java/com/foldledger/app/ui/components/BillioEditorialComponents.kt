package com.foldledger.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal data class EditorialMoneyParts(
    val sign: String,
    val intPart: String,
    val decPart: String
)

internal fun splitEditorialMinor(minor: Long): EditorialMoneyParts =
    splitEditorialBigMinor(BigInteger.valueOf(minor))

internal fun splitEditorialBigMinor(minor: BigInteger): EditorialMoneyParts {
    val neg = minor.signum() < 0
    val absVal = minor.abs()
    val hundred = BigInteger.valueOf(100L)
    val (yuan, cents) = absVal.divideAndRemainder(hundred)
    val symbols = DecimalFormatSymbols(Locale.US)
    val intStr = DecimalFormat("#,##0", symbols).format(yuan)
    val decStr = ".${cents.toInt().toString().padStart(2, '0')}"
    return EditorialMoneyParts(
        sign = if (neg) "-" else "",
        intPart = intStr,
        decPart = decStr
    )
}

/**
 * 编辑式大数字金额组件：整数位高权重、币种与小数位精致收敛、等宽数字对齐，支持按功能保留专属语义主题色。
 */
@Composable
internal fun BillioEditorialMoney(
    amountMinor: Long,
    modifier: Modifier = Modifier,
    color: Color = Colors.WarmInk,
    decimalColor: Color = color.copy(alpha = 0.88f),
    integerSize: TextUnit = 38.sp,
    decimalSize: TextUnit = 21.sp,
    symbolSize: TextUnit = 22.sp,
    prefix: String = "",
    unitSuffix: String? = null,
    unitColor: Color = Colors.WarmMutedInk,
    unitSize: TextUnit = 13.sp,
    showDecimals: Boolean = true
) {
    BillioEditorialBigMoney(
        amountMinor = BigInteger.valueOf(amountMinor),
        modifier = modifier,
        color = color,
        decimalColor = decimalColor,
        integerSize = integerSize,
        decimalSize = decimalSize,
        symbolSize = symbolSize,
        prefix = prefix,
        unitSuffix = unitSuffix,
        unitColor = unitColor,
        unitSize = unitSize,
        showDecimals = showDecimals
    )
}

@Composable
internal fun BillioEditorialBigMoney(
    amountMinor: BigInteger,
    modifier: Modifier = Modifier,
    color: Color = Colors.WarmInk,
    decimalColor: Color = color.copy(alpha = 0.88f),
    integerSize: TextUnit = 38.sp,
    decimalSize: TextUnit = 21.sp,
    symbolSize: TextUnit = 22.sp,
    prefix: String = "",
    unitSuffix: String? = null,
    unitColor: Color = Colors.WarmMutedInk,
    unitSize: TextUnit = 13.sp,
    showDecimals: Boolean = true
) {
    val parts = remember(amountMinor) { splitEditorialBigMinor(amountMinor) }
    val annotated = remember(parts, color, decimalColor, integerSize, decimalSize, symbolSize, prefix, unitSuffix, unitColor, unitSize, showDecimals) {
        buildAnnotatedString {
            if (prefix.isNotEmpty()) {
                withStyle(SpanStyle(fontSize = symbolSize, fontWeight = FontWeight.SemiBold, color = color)) {
                    append(prefix)
                }
            }
            withStyle(SpanStyle(fontSize = symbolSize, fontWeight = FontWeight.Bold, color = color, fontFeatureSettings = "tnum")) {
                append("${parts.sign}¥")
            }
            withStyle(SpanStyle(fontSize = integerSize, fontWeight = FontWeight.ExtraBold, color = color, fontFeatureSettings = "tnum")) {
                append(parts.intPart)
            }
            if (showDecimals) {
                withStyle(SpanStyle(fontSize = decimalSize, fontWeight = FontWeight.Bold, color = decimalColor, fontFeatureSettings = "tnum")) {
                    append(parts.decPart)
                }
            }
            if (!unitSuffix.isNullOrEmpty()) {
                withStyle(SpanStyle(fontSize = unitSize, fontWeight = FontWeight.Medium, color = unitColor)) {
                    append(" $unitSuffix")
                }
            }
        }
    }
    Text(
        text = annotated,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * 低频口径/计算明细二级入口行：左侧主题色 info 图标 + 标签，右侧辅助数据与微箭头，默认以极细暖灰线轻隔。
 */
@Composable
internal fun BillioEditorialMetaRow(
    label: String,
    trailingText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = Colors.WarmSecondaryInk,
    showTopDivider: Boolean = true
) {
    val source = remember { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
        }
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .clip(Workspace.ControlShape)
                .foldInteractionLayer(source, outline = Workspace.ControlShape)
                .clickable(source, indication = null, role = Role.Button, onClick = onClick)
                .padding(top = 10.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.INFO),
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Colors.WarmInk,
                    maxLines = 1
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (trailingText.isNotEmpty()) {
                    Text(
                        text = trailingText,
                        style = TextStyle(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Colors.WarmMutedInk,
                            fontFeatureSettings = "tnum"
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                    contentDescription = null,
                    tint = Colors.WarmMutedInk,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * 极简无框信息明细行（用于订阅详情及分析页配置分组：单色线性图标 + 左侧标题 + 右侧等宽数值）。
 */
@Composable
internal fun BillioEditorialKeyValueRow(
    label: String,
    value: String,
    iconKey: PreviewIconKey,
    modifier: Modifier = Modifier,
    showBottomDivider: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .then(
                    if (onClick != null) {
                        Modifier
                            .clip(Workspace.ControlShape)
                            .foldInteractionLayer(source, outline = Workspace.ControlShape)
                            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
                    } else Modifier
                )
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = previewIcon(iconKey),
                contentDescription = null,
                tint = Colors.WarmMutedInk,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = Colors.WarmSecondaryInk,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = TextStyle(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Colors.WarmInk,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (onClick != null) {
                Icon(
                    imageVector = previewIcon(PreviewIconKey.CHEVRON_RIGHT),
                    contentDescription = null,
                    tint = Colors.WarmMutedInk,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
        }
    }
}

/**
 * 精致轻边框/暖底胶囊控件（用于分析页周期切换、大额开关与对比变化徽章）。
 */
@Composable
internal fun BillioEditorialCapsule(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    secondaryText: String? = null,
    trailingIcon: PreviewIconKey? = null,
    onClick: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .then(if (onClick != null) Modifier.foldTactilePress(source, targetScale = FoldLedgerMotion.TACTILE_PRESS_SCALE) else Modifier)
            .clip(Workspace.PillShape)
            .then(if (liquidPreview && onClick != null) Modifier.neutralControl(Workspace.PillShape)
                else Modifier.background(backgroundColor))
            .then(if (!liquidPreview && borderColor != null) Modifier.border(Workspace.BorderHairline, borderColor, Workspace.PillShape) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier
                        .foldInteractionLayer(source, outline = Workspace.PillShape)
                        .clickable(source, indication = null, role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (!secondaryText.isNullOrEmpty()) {
            Text(
                text = secondaryText,
                style = TextStyle(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Colors.WarmMutedInk,
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = previewIcon(trailingIcon),
                contentDescription = null,
                tint = Colors.WarmSecondaryInk,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
