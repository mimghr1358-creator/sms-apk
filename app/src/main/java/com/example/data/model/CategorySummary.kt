package com.example.data.model

data class CategorySummary(
    val category: String,
    val totalAmount: Long,
    val count: Int,
    val percentage: Float = 0f,
    val colorHex: Long = 0xFF64748B
)

data class BankSummary(
    val bankName: String,
    val totalIncome: Long,
    val totalExpense: Long,
    val totalBalance: Long,
    val accountCount: Int,
    val transactionCount: Int
)

data class HourlyFinancialBucket(
    val label: String,
    val startHour: Int,
    val endHour: Int,
    val income: Long,
    val expense: Long,
    val count: Int
)

data class TodayFinancialSummary(
    val shamsiDate: String,
    val displayDate: String,
    val income: Long,
    val expense: Long,
    val transactionCount: Int,
    val hourlyBuckets: List<HourlyFinancialBucket>
) {
    val net: Long
        get() = income - expense
}

object TodayChartAggregator {

    private val slotSpecs = listOf(
        Triple("۰۰-۰۴", 0, 4),
        Triple("۰۴-۰۸", 4, 8),
        Triple("۰۸-۱۲", 8, 12),
        Triple("۱۲-۱۶", 12, 16),
        Triple("۱۶-۲۰", 16, 20),
        Triple("۲۰-۲۴", 20, 24)
    )

    fun isTransactionOnDate(
        tx: Transaction,
        targetShamsi: String,
        startOfDayMillis: Long,
        endOfDayMillis: Long
    ): Boolean {
        val cleanDate = com.example.util.NumberFormatUtils.toEnglishDigits(tx.shamsiDate).trim()
        if (cleanDate == targetShamsi) return true
        return tx.timestamp in startOfDayMillis..endOfDayMillis
    }

    fun extractHour(tx: Transaction): Int {
        val engTime = com.example.util.NumberFormatUtils.toEnglishDigits(tx.timeString).trim()
        val match = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)").find(engTime)
        if (match != null) {
            return match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 12
        }
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = tx.timestamp
        return cal.get(java.util.Calendar.HOUR_OF_DAY).coerceIn(0, 23)
    }

    fun buildTodaySummary(
        transactions: List<Transaction>,
        targetJalali: com.example.util.JalaliCalendar.JalaliDate = com.example.util.JalaliCalendar.now()
    ): TodayFinancialSummary {
        val targetShamsi = targetJalali.format()
        val startOfDay = com.example.util.JalaliCalendar.toTimestamp(
            targetJalali.year,
            targetJalali.month,
            targetJalali.day
        )
        val endOfDay = startOfDay + 86400000L - 1L

        val todayTxs = transactions.filter { isTransactionOnDate(it, targetShamsi, startOfDay, endOfDay) }
        val buckets = buildHourlyBuckets(todayTxs)
        return TodayFinancialSummary(
            shamsiDate = targetShamsi,
            displayDate = targetJalali.toDisplayString(),
            income = todayTxs.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
            expense = todayTxs.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) },
            transactionCount = todayTxs.size,
            hourlyBuckets = buckets
        )
    }

    fun buildHourlyBuckets(dayTransactions: List<Transaction>): List<HourlyFinancialBucket> {
        val incomes = LongArray(slotSpecs.size)
        val expenses = LongArray(slotSpecs.size)
        val counts = IntArray(slotSpecs.size)

        for (tx in dayTransactions) {
            val hour = extractHour(tx)
            val idx = (hour / 4).coerceIn(0, slotSpecs.lastIndex)
            val safeAmount = tx.amount.coerceAtLeast(0L)
            when {
                tx.isDeposit -> incomes[idx] += safeAmount
                tx.isWithdrawal -> expenses[idx] += safeAmount
            }
            counts[idx]++
        }

        return slotSpecs.mapIndexed { idx, (label, start, end) ->
            HourlyFinancialBucket(
                label = label,
                startHour = start,
                endHour = end,
                income = incomes[idx],
                expense = expenses[idx],
                count = counts[idx]
            )
        }
    }
}

enum class DateRangeFilter(val title: String) {
    TODAY("امروز"),
    THIS_WEEK("این هفته"),
    THIS_MONTH("این ماه"),
    THIS_YEAR("امسال"),
    ALL("همه"),
    CUSTOM("بازه دلخواه")
}
