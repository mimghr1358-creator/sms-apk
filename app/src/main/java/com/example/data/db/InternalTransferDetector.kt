package com.example.data.db

import com.example.data.model.Transaction
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils
import kotlin.math.abs

data class DetectedTransferPair(
    val withdrawalIndex: Int,
    val depositIndex: Int,
    val feeRials: Long,
    val timeDiffMillis: Long
)

data class TransferDetectionResult(
    val transactions: List<Transaction>,
    val updatedTransactions: List<Transaction>,
    val detectedPairsCount: Int
)

/**
 * Detects simultaneous inter-account transfers between two distinct user bank accounts.
 *
 * When the user transfers money from Account A to Account B at roughly the same time:
 * - Source account (A) receives a WITHDRAWAL SMS whose amount equals the transferred amount PLUS
 *   the bank transfer fee (کارمزد) — or equal to it if zero-fee.
 * - Destination account (B) receives a DEPOSIT SMS with the transferred amount.
 *
 * Both transactions are reclassified as type = "TRANSFER" and category = "انتقال" so they are
 * excluded from both Income (درآمد) and Expense (هزینه) calculations while preserving exact
 * per-account balances and preventing duplicate re-imports.
 */
object InternalTransferDetector {

    /** Maximum allowed time difference between source withdrawal and destination deposit (10 minutes). */
    const val MAX_TIME_DIFF_MILLIS: Long = 10L * 60L * 1000L

    /** Absolute upper cap for bank transfer fee (کارمزد) in Rials (500,000 Rials = 50,000 Tomans). */
    const val MAX_FEE_CAP_RIALS: Long = 500_000L

    /** Minimum fee allowance for small card-to-card transfers (15,000 Rials covers standard 7,200+ Rials fees). */
    const val MIN_FEE_ALLOWANCE_RIALS: Long = 15_000L

    private val nonTransferMerchantKeywords = listOf(
        "فروشگاه", "سوپرمارکت", "قبض", "خرید شارژ", "بسته اینترنت",
        "اسنپ", "تپسی", "دیجیکالا", "دیجی کالا", "پایانه فروش", "پوز", "pos"
    )

    /**
     * Computes maximum allowed source-bank transfer fee (کارمزد) in Rials for a given deposit amount.
     * Supports Iranian card-to-card, Pol, Paya, and Satna fee schedules.
     */
    fun maxAllowedFeeRials(depositAmountRials: Long): Long {
        if (depositAmountRials <= 0L) return 0L
        val proportional = (depositAmountRials * 0.015).toLong() // 1.5%
        val baseAllowance = maxOf(MIN_FEE_ALLOWANCE_RIALS, proportional).coerceAtMost(MAX_FEE_CAP_RIALS)
        // Safety cap for very small deposits so unrelated tiny transactions never pair falsely
        val safetyCap = (depositAmountRials * 0.15).toLong()
        return minOf(baseAllowance, safetyCap)
    }

    /**
     * Checks whether two transactions belong to two distinct bank accounts/cards.
     */
    fun areDistinctAccounts(a: Transaction, b: Transaction): Boolean {
        val bankA = a.bankName.trim()
        val bankB = b.bankName.trim()
        val cardA = normalizeAccountKey(a.cardNumber)
        val cardB = normalizeAccountKey(b.cardNumber)

        val hasRealCardA = cardA.isNotBlank() && cardA != "----" && cardA != "کارت اصلی"
        val hasRealCardB = cardB.isNotBlank() && cardB != "----" && cardB != "کارت اصلی"

        if (hasRealCardA && hasRealCardB) {
            if (cardA == cardB) return false
            // Same bank with 4-digit suffix matching full account/card number => same account
            if (bankA == bankB && (
                (cardA.length == 4 && cardB.length > 4 && cardB.endsWith(cardA)) ||
                (cardB.length == 4 && cardA.length > 4 && cardA.endsWith(cardB))
                )
            ) {
                return false
            }
            return true
        }

        // Fallback when one SMS didn't carry a card/account number: distinct known bank names
        return bankA.isNotBlank() && bankB.isNotBlank() &&
            bankA != "نامشخص" && bankB != "نامشخص" &&
            bankA != bankB
    }

    private fun normalizeAccountKey(cardNumber: String): String {
        return NumberFormatUtils.toEnglishDigits(cardNumber).trim()
    }

    private fun effectiveTimestampMillis(tx: Transaction): Long {
        val parsedFromDate = JalaliCalendar.parseShamsiToTimestamp(tx.shamsiDate, tx.timeString)
        return when {
            parsedFromDate != null && parsedFromDate > 0L -> parsedFromDate
            tx.timestamp > 0L -> tx.timestamp
            else -> 0L
        }
    }

    private fun isLikelyNonTransferMerchantPurchase(tx: Transaction): Boolean {
        val combined = "${tx.rawSms} ${tx.description}".lowercase()
        val hasExplicitTransferHint = combined.contains("انتقال") ||
            combined.contains("کارت به کارت") ||
            combined.contains("پایا") ||
            combined.contains("ساتنا") ||
            combined.contains("پل")
        if (hasExplicitTransferHint) return false
        return nonTransferMerchantKeywords.any { combined.contains(it) }
    }

    /**
     * Pure, deterministic 1-to-1 detector that pairs simultaneous withdrawals and deposits
     * across distinct accounts (accounting for source-bank fees) and marks both legs as TRANSFER.
     */
    fun detectAndMarkTransfers(transactions: List<Transaction>): TransferDetectionResult {
        if (transactions.size < 2) {
            return TransferDetectionResult(
                transactions = transactions,
                updatedTransactions = emptyList(),
                detectedPairsCount = 0
            )
        }

        val withdrawalIndices = transactions.indices.filter { idx ->
            val tx = transactions[idx]
            tx.isWithdrawal && tx.amount > 0L && !isLikelyNonTransferMerchantPurchase(tx)
        }
        val depositIndices = transactions.indices.filter { idx ->
            val tx = transactions[idx]
            tx.isDeposit && tx.amount > 0L
        }

        if (withdrawalIndices.isEmpty() || depositIndices.isEmpty()) {
            return TransferDetectionResult(
                transactions = transactions,
                updatedTransactions = emptyList(),
                detectedPairsCount = 0
            )
        }

        val effectiveTimes = LongArray(transactions.size) { idx ->
            effectiveTimestampMillis(transactions[idx])
        }

        // Gather all valid candidate pairs
        val candidates = mutableListOf<DetectedTransferPair>()
        for (wIdx in withdrawalIndices) {
            val wTx = transactions[wIdx]
            val wTime = effectiveTimes[wIdx]
            if (wTime <= 0L) continue

            for (dIdx in depositIndices) {
                val dTx = transactions[dIdx]
                val dTime = effectiveTimes[dIdx]
                if (dTime <= 0L) continue

                val timeDiff = abs(wTime - dTime)
                if (timeDiff > MAX_TIME_DIFF_MILLIS) continue

                if (!areDistinctAccounts(wTx, dTx)) continue

                // Source withdrawal must be >= destination deposit by 0..maxAllowedFee
                val fee = wTx.amount - dTx.amount
                if (fee < 0L) continue
                if (fee > maxAllowedFeeRials(dTx.amount)) continue

                candidates.add(
                    DetectedTransferPair(
                        withdrawalIndex = wIdx,
                        depositIndex = dIdx,
                        feeRials = fee,
                        timeDiffMillis = timeDiff
                    )
                )
            }
        }

        if (candidates.isEmpty()) {
            return TransferDetectionResult(
                transactions = transactions,
                updatedTransactions = emptyList(),
                detectedPairsCount = 0
            )
        }

        // Greedy 1-to-1 matching prioritizing closest timestamp, then smallest fee difference
        val sortedCandidates = candidates.sortedWith(
            compareBy<DetectedTransferPair> { it.timeDiffMillis }
                .thenBy { it.feeRials }
        )

        val usedWithdrawals = HashSet<Int>()
        val usedDeposits = HashSet<Int>()
        val resultList = transactions.toMutableList()
        val updatedList = mutableListOf<Transaction>()
        var pairCount = 0

        for (pair in sortedCandidates) {
            if (pair.withdrawalIndex in usedWithdrawals || pair.depositIndex in usedDeposits) continue
            usedWithdrawals.add(pair.withdrawalIndex)
            usedDeposits.add(pair.depositIndex)
            pairCount++

            val wTx = resultList[pair.withdrawalIndex]
            val dTx = resultList[pair.depositIndex]

            val destLabel = formatAccountShortLabel(dTx.bankName, dTx.cardNumber)
            val srcLabel = formatAccountShortLabel(wTx.bankName, wTx.cardNumber)

            val feeNote = if (pair.feeRials > 0L) {
                " • کارمزد ${NumberFormatUtils.formatWithCommas(pair.feeRials)} ریال"
            } else {
                ""
            }

            val updatedWithdrawal = wTx.copy(
                type = "TRANSFER",
                category = "انتقال",
                description = "انتقال به $destLabel$feeNote"
            )
            val updatedDeposit = dTx.copy(
                type = "TRANSFER",
                category = "انتقال",
                description = "انتقال از $srcLabel"
            )

            resultList[pair.withdrawalIndex] = updatedWithdrawal
            resultList[pair.depositIndex] = updatedDeposit
            updatedList.add(updatedWithdrawal)
            updatedList.add(updatedDeposit)
        }

        return TransferDetectionResult(
            transactions = resultList,
            updatedTransactions = updatedList,
            detectedPairsCount = pairCount
        )
    }

    private fun formatAccountShortLabel(bankName: String, cardNumber: String): String {
        val cleanBank = bankName.trim().ifBlank { "حساب دیگر" }
        val cleanCard = NumberFormatUtils.toEnglishDigits(cardNumber).trim()
        return if (cleanCard.isNotBlank() && cleanCard != "----" && cleanCard != "کارت اصلی") {
            "$cleanBank (${NumberFormatUtils.toPersianDigits(cleanCard)})"
        } else {
            cleanBank
        }
    }

    /**
     * Scans the Room database for any newly paired simultaneous inter-account transfers
     * and persists their TRANSFER classification.
     */
    suspend fun detectAndMarkTransfersInDb(db: AppDatabase): Int {
        val txDao = db.transactionDao()
        val allTxs = txDao.getAllTransactionsSync()
        val result = detectAndMarkTransfers(allTxs)
        result.updatedTransactions.forEach { updated ->
            txDao.update(updated)
        }
        return result.detectedPairsCount
    }
}
