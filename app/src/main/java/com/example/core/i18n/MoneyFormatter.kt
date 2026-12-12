package com.example.core.i18n

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object MoneyFormatter {

    private val banglaDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

    fun toBanglaDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') sb.append(banglaDigits[ch - '0']) else sb.append(ch)
        }
        return sb.toString()
    }

    fun normalizeDigitsToAscii(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = banglaDigits.indexOf(ch)
            if (idx >= 0) sb.append(('0' + idx)) else sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * Parses a user-entered Taka string (supports ASCII or Bangla digits, e.g. "1250.50" or "১২৫০.৫০")
     * directly into exact integer paisa (Long) without floating-point arithmetic.
     */
    fun parseTakaToPaisa(raw: String): Long? {
        val cleaned = normalizeDigitsToAscii(raw)
            .replace(",", "")
            .replace("৳", "")
            .trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("-")) return null
        val parts = cleaned.split('.')
        if (parts.size > 2) return null
        val wholeStr = parts[0].ifEmpty { "0" }
        val whole = wholeStr.toLongOrNull() ?: return null
        val fracPaisa = if (parts.size == 2) {
            val fracRaw = parts[1]
            if (fracRaw.any { !it.isDigit() }) return null
            when (fracRaw.length) {
                0 -> 0L
                1 -> (fracRaw.toLong()) * 10L
                else -> fracRaw.substring(0, 2).toLong()
            }
        } else 0L
        return whole * 100L + fracPaisa
    }

    fun formatPaisa(paisa: Long, lang: AppLanguage = AppLanguage.BN, includeSign: Boolean = false): String {
        val sign = when {
            paisa < 0 -> "-"
            includeSign && paisa > 0 -> "+"
            else -> ""
        }
        val absVal = abs(paisa)
        val taka = absVal / 100L
        val remPaisa = absVal % 100L
        val nf = NumberFormat.getIntegerInstance(Locale("en", "IN"))
        val wholeFormatted = nf.format(taka)
        val raw = if (remPaisa == 0L) {
            "${sign}৳ $wholeFormatted"
        } else {
            val dec = remPaisa.toString().padStart(2, '0')
            "${sign}৳ $wholeFormatted.$dec"
        }
        return if (lang == AppLanguage.BN) toBanglaDigits(raw) else raw
    }

    fun formatPaisaEditable(paisa: Long): String {
        val absVal = abs(paisa)
        val taka = absVal / 100L
        val rem = absVal % 100L
        return if (rem == 0L) taka.toString() else "$taka.${rem.toString().padStart(2, '0')}"
    }

    fun formatDate(epochMs: Long, lang: AppLanguage = AppLanguage.BN): String {
        val locale = if (lang == AppLanguage.BN) Locale("bn", "BD") else Locale.ENGLISH
        val fmt = SimpleDateFormat("dd MMM yyyy", locale)
        val formatted = fmt.format(Date(epochMs))
        return if (lang == AppLanguage.BN) toBanglaDigits(formatted) else formatted
    }

    fun formatDateTime(epochMs: Long, lang: AppLanguage = AppLanguage.BN): String {
        val locale = if (lang == AppLanguage.BN) Locale("bn", "BD") else Locale.ENGLISH
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", locale)
        val formatted = fmt.format(Date(epochMs))
        return if (lang == AppLanguage.BN) toBanglaDigits(formatted) else formatted
    }

    fun normalizeBdPhone(raw: String): String {
        val ascii = normalizeDigitsToAscii(raw).filter { it.isDigit() || it == '+' }
        return when {
            ascii.startsWith("+880") && ascii.length >= 13 -> "0" + ascii.removePrefix("+880")
            ascii.startsWith("880") && ascii.length >= 12 -> "0" + ascii.removePrefix("880")
            else -> ascii
        }
    }
}
