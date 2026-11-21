package com.example.util

import java.text.DecimalFormat

object NumberFormatUtils {

    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    /**
     * Converts English or Arabic digits to Persian digits.
     */
    fun toPersianDigits(text: String): String {
        val sb = java.lang.StringBuilder()
        for (char in text) {
            when {
                char in '0'..'9' -> sb.append(persianDigits[char - '0'])
                char in '٠'..'٩' -> sb.append(persianDigits[char - '٠'])
                else -> sb.append(char)
            }
        }
        return sb.toString()
    }

    /**
     * Converts Persian or Arabic digits back to standard English digits.
     */
    fun toEnglishDigits(text: String): String {
        val sb = java.lang.StringBuilder()
        for (char in text) {
            when {
                char in '۰'..'۹' -> sb.append((char - '۰').digitToChar())
                char in '٠'..'٩' -> sb.append((char - '٠').digitToChar())
                else -> sb.append(char)
            }
        }
        return sb.toString()
    }

    /**
     * Formats a number with commas (e.g. 1500000 -> 1,500,000)
     */
    fun formatWithCommas(amount: Long, toPersian: Boolean = true): String {
        val formatter = DecimalFormat("#,###")
        val formatted = formatter.format(amount)
        return if (toPersian) toPersianDigits(formatted) else formatted
    }

    /**
     * Formats an amount with currency suffix (ریال / تومان).
     * All internal calculations in the app are strictly based on Rials (ریال).
     */
    fun formatCurrency(amountInRials: Long, isRial: Boolean = true): String {
        val displayAmount = if (isRial) amountInRials else amountInRials / 10L
        val unit = if (isRial) "ریال" else "تومان"
        return "${formatWithCommas(displayAmount)} $unit"
    }

    /**
     * Cleans an amount string from SMS (removes commas, spaces, currency words)
     */
    fun extractCleanNumber(text: String): Long? {
        val engText = toEnglishDigits(text)
        val cleaned = engText.replace(Regex("[^0-9]"), "")
        return cleaned.toLongOrNull()
    }
}
