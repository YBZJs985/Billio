package com.foldledger.app.core.model

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 以最小货币单位（如人民币“分”）保存金额，严禁使用 Float/Double 参与金额存储或计算。
 */
@JvmInline
value class Money(val amountMinor: Long) {
    operator fun plus(other: Money): Money = Money(amountMinor + other.amountMinor)
    operator fun minus(other: Money): Money = Money(amountMinor - other.amountMinor)
}

/**
 * 金额格式化与解析工具，所有转换基于整数 Long 或 BigDecimal，避免浮点误差。
 */
object MoneyFormatter {

    fun formatEdit(amountMinor: Long) = formatCny(amountMinor, includeSymbol = false)

    fun formatExchange(amountMinor: Long) = formatCny(amountMinor, includeSymbol = false)

    fun formatDisplay(amountMinor: Long, includeSymbol: Boolean = true): String {
        val raw = formatEdit(amountMinor)
        val dotIndex = raw.indexOf('.')
        val intPart = if (dotIndex >= 0) raw.substring(0, dotIndex) else raw
        val decPart = if (dotIndex >= 0) raw.substring(dotIndex) else ""
        val negative = intPart.startsWith("-")
        val digits = if (negative) intPart.substring(1) else intPart
        val grouped = buildString {
            for (i in digits.indices) {
                if (i > 0 && (digits.length - i) % 3 == 0) append(',')
                append(digits[i])
            }
        }
        return buildString {
            if (negative) append('-')
            if (includeSymbol) append('¥')
            append(grouped)
            append(decPart)
        }
    }

    private val hundred = BigDecimal(100)
    private val validAmountRegex = Regex("^\\d+(\\.\\d{1,2})?$")

    /**
     * 将分单位金额格式化为带货币符号的字符串，例如 1250 -> "¥12.50"。
     */
    fun formatCny(amountMinor: Long, includeSymbol: Boolean = true): String {
        val negative = amountMinor < 0
        val absMinor = if (amountMinor == Long.MIN_VALUE) {
            BigDecimal(amountMinor).abs()
        } else {
            BigDecimal(kotlin.math.abs(amountMinor))
        }
        val decimal = absMinor.divide(hundred, 2, RoundingMode.UNNECESSARY).toPlainString()
        val prefix = buildString {
            if (negative) append('-')
            if (includeSymbol) append('¥')
        }
        return "$prefix$decimal"
    }

    /**
     * 将用户输入的非负十进制元字符串安全转换为分（禁止科学计数法与超过 2 位小数），不合法返回 null。
     */
    fun parseYuanToMinorOrNull(rawInput: String): Long? {
        val trimmed = rawInput.trim()
        if (!validAmountRegex.matches(trimmed)) return null
        val decimal = trimmed.toBigDecimalOrNull() ?: return null
        return try {
            decimal.multiply(hundred).longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }
}
