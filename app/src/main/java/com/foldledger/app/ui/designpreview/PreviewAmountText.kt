package com.foldledger.app.ui.designpreview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow

/**
 * 金额缩号降阶排印：符号与小数位自动采用较小字号与等宽数字特性（tnum），
 * 构建独立产品的精致数字层级。
 */
@Composable
fun SplitAmountText(
    symbol: String,
    amountText: String,
    intStyle: TextStyle,
    decStyle: TextStyle,
    symbolStyle: TextStyle = decStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    softWrap: Boolean = false
) {
    val dotIndex = amountText.lastIndexOf('.')
    val intPart = if (dotIndex >= 0) amountText.substring(0, dotIndex) else amountText
    val decPart = if (dotIndex >= 0) amountText.substring(dotIndex) else ""

    val annotated = buildAnnotatedString {
        if (symbol.isNotEmpty()) {
            withStyle(symbolStyle.toSpanStyle().copy(fontFeatureSettings = "tnum")) {
                append(symbol)
            }
        }
        withStyle(intStyle.toSpanStyle().copy(fontFeatureSettings = "tnum")) {
            append(intPart)
        }
        if (decPart.isNotEmpty()) {
            withStyle(decStyle.toSpanStyle().copy(fontFeatureSettings = "tnum")) {
                append(decPart)
            }
        }
    }

    Text(
        text = annotated,
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = TextOverflow.Clip,
        modifier = modifier
    )
}
