package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * High-precision Gregorian to Jalali (Solar Hijri / Shamsi) calendar converter.
 */
object JalaliCalendar {

    data class JalaliDate(
        val year: Int,
        val month: Int,
        val day: Int
    ) {
        val monthName: String
            get() = monthNames.getOrElse(month - 1) { "" }

        fun format(separator: String = "/"): String {
            val m = if (month < 10) "0$month" else "$month"
            val d = if (day < 10) "0$day" else "$day"
            return "$year$separator$m$separator$d"
        }

        fun toDisplayString(): String {
            return "$day $monthName $year"
        }
    }

    data class ShamsiYearMonth(
        val year: Int,
        val month: Int
    ) : Comparable<ShamsiYearMonth> {
        val monthName: String
            get() = getMonthName(month)

        val key: String
            get() = String.format(Locale.US, "%04d/%02d", year, month)

        val displayTitle: String
            get() = "$monthName ${NumberFormatUtils.toPersianDigits(year.toString())}"

        override fun compareTo(other: ShamsiYearMonth): Int {
            return (year * 100 + month).compareTo(other.year * 100 + other.month)
        }

        fun matches(shamsiDate: String, timestampMillis: Long): Boolean {
            val normalized = normalizeShamsiDate(shamsiDate)
            if (normalized != null) {
                return normalized.startsWith("$key/")
            }
            if (timestampMillis > 0L) {
                val j = fromTimestamp(timestampMillis)
                return j.year == year && j.month == month
            }
            return false
        }
    }

    fun currentYearMonth(): ShamsiYearMonth {
        val today = now()
        return ShamsiYearMonth(today.year, today.month)
    }

    fun extractYearMonth(shamsiDate: String, timestampMillis: Long): ShamsiYearMonth? {
        val normalized = normalizeShamsiDate(shamsiDate)
        if (normalized != null) {
            val parts = normalized.split("/")
            val y = parts.getOrNull(0)?.toIntOrNull()
            val m = parts.getOrNull(1)?.toIntOrNull()
            if (y != null && m != null && m in 1..12) {
                return ShamsiYearMonth(y, m)
            }
        }
        if (timestampMillis > 0L) {
            val j = fromTimestamp(timestampMillis)
            return ShamsiYearMonth(j.year, j.month)
        }
        return null
    }

    private val monthNames = listOf(
        "فروردین", "اردیبهشت", "خرداد",
        "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر",
        "دی", "بهمن", "اسفند"
    )

    fun getMonthName(month: Int): String {
        return monthNames.getOrElse(month - 1) { "" }
    }

    fun getAllMonthNames(): List<String> = monthNames

    /**
     * Converts a timestamp in epoch milliseconds to Jalali date
     */
    fun fromTimestamp(timestamp: Long): JalaliDate {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        return fromGregorian(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun fromDate(date: Date): JalaliDate {
        val calendar = Calendar.getInstance()
        calendar.time = date
        return fromGregorian(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun now(): JalaliDate {
        return fromTimestamp(System.currentTimeMillis())
    }

    fun formatTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    /**
     * Algorithm converting Gregorian (gYear, gMonth, gDay) to Jalali
     */
    fun fromGregorian(gYear: Int, gMonth: Int, gDay: Int): JalaliDate {
        val gDaysInMonth = intArrayOf(0, 31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        val jDaysInMonth = intArrayOf(0, 31, 31, 31, 31, 31, 31, 30, 30, 30, 30, 30, 29)

        var gy = gYear - 1600
        var gm = gMonth - 1
        var gd = gDay - 1

        var gDayNo = 365 * gy + (gy + 3) / 4 - (gy + 99) / 100 + (gy + 399) / 400

        for (i in 0 until gm) {
            gDayNo += gDaysInMonth[i + 1]
        }
        if (gm > 1 && ((gy % 4 == 0 && gy % 100 != 0) || (gy % 400 == 0))) {
            // leap year check
            gDayNo++
        }
        gDayNo += gd

        var jDayNo = gDayNo - 79

        val jNp = jDayNo / 12053
        jDayNo %= 12053

        var jy = 979 + 33 * jNp + 4 * (jDayNo / 1461)
        jDayNo %= 1461

        if (jDayNo >= 366) {
            jy += (jDayNo - 1) / 365
            jDayNo = (jDayNo - 1) % 365
        }

        var jm = 0
        var jd = 0
        for (i in 0 until 11) {
            if (jDayNo < jDaysInMonth[i + 1]) {
                jm = i + 1
                jd = jDayNo + 1
                break
            }
            jDayNo -= jDaysInMonth[i + 1]
        }
        if (jm == 0) {
            jm = 12
            jd = jDayNo + 1
        }

        return JalaliDate(jy, jm, jd)
    }

    /**
     * Converts Jalali date back to epoch millis (at start of day 00:00:00)
     */
    fun toTimestamp(jYear: Int, jMonth: Int, jDay: Int): Long {
        val gDate = toGregorian(jYear, jMonth, jDay)
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.YEAR, gDate[0])
        calendar.set(Calendar.MONTH, gDate[1] - 1)
        calendar.set(Calendar.DAY_OF_MONTH, gDate[2])
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    /**
     * Normalizes a Shamsi date string (supports YYYY/M/D, YY/M/D, and Persian digits) to YYYY/MM/DD.
     */
    fun normalizeShamsiDate(input: String): String? {
        val eng = NumberFormatUtils.toEnglishDigits(input).trim()
        val match = Regex("^(\\d{2,4})[/-](\\d{1,2})[/-](\\d{1,2})$").find(eng) ?: return null
        val rawYear = match.groupValues[1].toIntOrNull() ?: return null
        val year = when {
            rawYear in 1300..1500 -> rawYear
            rawYear in 80..99 -> 1300 + rawYear
            rawYear in 0..79 -> 1400 + rawYear
            else -> return null
        }
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        val maxDay = when {
            month <= 6 -> 31
            month <= 11 -> 30
            else -> 30
        }
        if (day !in 1..maxDay) return null
        return String.format(Locale.US, "%04d/%02d/%02d", year, month, day)
    }

    /**
     * Parses a Shamsi date string (YYYY/MM/DD or YY/MM/DD) and optional HH:mm time into epoch millis.
     */
    fun parseShamsiToTimestamp(shamsiDate: String, timeString: String = "12:00"): Long? {
        val normalized = normalizeShamsiDate(shamsiDate) ?: return null
        val parts = normalized.split("/")
        val year = parts[0].toInt()
        val month = parts[1].toInt()
        val day = parts[2].toInt()

        val engTime = NumberFormatUtils.toEnglishDigits(timeString).trim()
        val timeMatch = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").find(engTime)
        val hour = timeMatch?.groupValues?.get(1)?.toIntOrNull() ?: 12
        val minute = timeMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0

        return try {
            toTimestamp(year, month, day) + (hour * 3600000L) + (minute * 60000L)
        } catch (e: Exception) {
            null
        }
    }

    private fun toGregorian(jYear: Int, jMonth: Int, jDay: Int): IntArray {
        var jy = jYear - 979
        var jm = jMonth - 1
        var jd = jDay - 1

        var jDayNo = 365 * jy + (jy / 33) * 8 + ((jy % 33 + 3) / 4)
        for (i in 0 until jm) {
            jDayNo += if (i < 6) 31 else 30
        }
        jDayNo += jd

        var gDayNo = jDayNo + 79

        var gy = 1600 + 400 * (gDayNo / 146097)
        gDayNo %= 146097

        var leap = true
        if (gDayNo >= 36525) {
            gDayNo--
            gy += 100 * (gDayNo / 36524)
            gDayNo %= 36524

            if (gDayNo >= 365) {
                gDayNo++
            } else {
                leap = false
            }
        }

        gy += 4 * (gDayNo / 1461)
        gDayNo %= 1461

        if (gDayNo >= 366) {
            leap = false
            gDayNo--
            gy += gDayNo / 365
            gDayNo %= 365
        }

        val gDaysInMonth = intArrayOf(0, 31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        var gm = 0
        var gd = 0
        for (i in 0 until 12) {
            if (gDayNo < gDaysInMonth[i + 1]) {
                gm = i + 1
                gd = gDayNo + 1
                break
            }
            gDayNo -= gDaysInMonth[i + 1]
        }
        return intArrayOf(gy, gm, gd)
    }
}
