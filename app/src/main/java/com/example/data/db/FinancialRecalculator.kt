package com.example.data.db

import android.content.Context
import com.example.data.model.BankCard
import com.example.data.model.BankSmsTemplate
import com.example.data.model.CategoryRule
import com.example.data.model.Transaction
import com.example.data.parser.BankSmsParser
import com.example.data.sms.SmsImportManager
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

data class RecalculationReport(
    val checkedCount: Int,
    val repairedCount: Int,
    val removedDuplicatesCount: Int,
    val updatedCardsCount: Int,
    val totalIncomeRials: Long,
    val totalExpenseRials: Long,
    val removedOtpCount: Int = 0,
    val detectedTransfersCount: Int = 0
)

data class TransactionReconciliationPlan(
    val keptTransactions: List<Transaction>,
    val updatedTransactions: List<Transaction>,
    val duplicateIdsToDelete: List<Long>,
    val invalidOtpIdsToDelete: List<Long> = emptyList(),
    val detectedTransfersCount: Int = 0
)

/**
 * Pure & database-backed engine that repairs, deduplicates, and recalculates
 * all transactions and account balances strictly in Rials (ریال).
 */
object FinancialRecalculator {

    /**
     * Pure reconciliation helper (unit-testable):
     * 1. Re-parses SMS-backed transactions with the latest Rial-based parser to fix misparsed amounts,
     *    legacy Toman truncation, or wrong deposit/withdrawal types.
     * 2. Normalizes manual transactions (positive amount, canonical type, trimmed bank name).
     * 3. Removes exact duplicate transactions that would otherwise double-count expenses or income.
     */
    fun reconcileTransactionsInRials(
        transactions: List<Transaction>,
        rules: List<CategoryRule> = emptyList(),
        templates: List<BankSmsTemplate> = emptyList()
    ): TransactionReconciliationPlan {
        // Process oldest first (lowest ID) so the earliest canonical record is preserved when deduplicating
        val ordered = transactions.sortedBy { it.id }
        val kept = mutableListOf<Transaction>()
        val updated = mutableListOf<Transaction>()
        val duplicateIds = mutableListOf<Long>()
        val invalidOtpIds = mutableListOf<Long>()

        val seenRawSms = HashSet<String>()
        val seenCompositeKeys = HashSet<String>()

        for (tx in ordered) {
            if (tx.rawSms.isNotBlank() && BankSmsParser.isIgnoredNonTransactionSms(tx.rawSms)) {
                invalidOtpIds.add(tx.id)
                continue
            }

            val repaired = repairSingleTransaction(tx, rules, templates)

            val rawKey = NumberFormatUtils.toEnglishDigits(repaired.rawSms).trim()
                .replace(Regex("\\s+"), " ")
            val compositeKey = buildCompositeKey(repaired)

            val isDuplicate = (rawKey.isNotBlank() && !seenRawSms.add(rawKey)) ||
                !seenCompositeKeys.add(compositeKey)

            if (isDuplicate) {
                duplicateIds.add(tx.id)
                continue
            }

            if (repaired != tx) {
                updated.add(repaired)
            }
            kept.add(repaired)
        }

        // Detect simultaneous inter-account transfers across distinct accounts (with source-bank fee tolerance)
        val transferResult = InternalTransferDetector.detectAndMarkTransfers(kept)
        val originalById = ordered.associateBy { it.id }
        val finalKept = transferResult.transactions
        val finalUpdated = finalKept.filter { item ->
            val orig = originalById[item.id]
            orig != null && orig != item
        }

        return TransactionReconciliationPlan(
            keptTransactions = finalKept,
            updatedTransactions = finalUpdated,
            duplicateIdsToDelete = duplicateIds,
            invalidOtpIdsToDelete = invalidOtpIds,
            detectedTransfersCount = transferResult.detectedPairsCount
        )
    }

    private fun repairSingleTransaction(
        tx: Transaction,
        rules: List<CategoryRule>,
        templates: List<BankSmsTemplate>
    ): Transaction {
        val normalizedBank = tx.bankName.trim().ifBlank { "نامشخص" }
        val normalizedCard = NumberFormatUtils.toEnglishDigits(tx.cardNumber).trim().ifBlank { "کارت اصلی" }
        val normalizedDate = JalaliCalendar.normalizeShamsiDate(tx.shamsiDate) ?: tx.shamsiDate.trim()
        val normalizedType = when {
            tx.isTransfer -> "TRANSFER"
            tx.isDeposit -> "DEPOSIT"
            else -> "WITHDRAWAL"
        }

        if (tx.rawSms.isNotBlank()) {
            val hasExplicitDate = BankSmsParser.hasExplicitDate(tx.rawSms)
            val currentShamsiYear = JalaliCalendar.now().year
            val existingShamsiYear = if (tx.timestamp > 0L) {
                JalaliCalendar.fromTimestamp(tx.timestamp).year
            } else {
                currentShamsiYear
            }
            val safeFallbackTs = if (tx.timestamp <= 0L || existingShamsiYear > currentShamsiYear) {
                System.currentTimeMillis()
            } else {
                tx.timestamp
            }

            val parsed = BankSmsParser.parse(
                smsText = tx.rawSms,
                customRules = rules,
                templates = templates,
                fallbackTimestampMillis = safeFallbackTs
            )
            if (parsed.isValid && parsed.amountRials > 0L) {
                val fixedBank = if (normalizedBank == "نامشخص" && parsed.bankName != "نامشخص") {
                    parsed.bankName
                } else {
                    normalizedBank
                }
                val fixedCard = if ((normalizedCard == "کارت اصلی" || normalizedCard == "----") && parsed.cardNumber != "کارت اصلی") {
                    parsed.cardNumber
                } else {
                    normalizedCard
                }
                val fixedType = if (tx.isTransfer) "TRANSFER" else parsed.type
                val fixedCategory = when {
                    fixedType == "TRANSFER" -> "انتقال"
                    fixedType == "DEPOSIT" && (tx.category == "هزینه" || tx.category == "خرید") -> "درآمد"
                    fixedType == "WITHDRAWAL" && tx.category == "درآمد" -> "هزینه"
                    else -> tx.category
                }
                val fixedShamsiDate = if (hasExplicitDate) parsed.shamsiDate else normalizedDate
                val fixedTimeString = if (hasExplicitDate && parsed.timeString.isNotBlank()) {
                    parsed.timeString
                } else {
                    tx.timeString
                }
                val fixedTimestamp = if (hasExplicitDate && parsed.timestamp > 0L) {
                    parsed.timestamp
                } else {
                    tx.timestamp
                }

                return tx.copy(
                    bankName = fixedBank,
                    cardNumber = fixedCard,
                    type = fixedType,
                    amount = parsed.amountRials.coerceAtLeast(0L),
                    balance = parsed.balanceRials ?: tx.balance?.coerceAtLeast(0L),
                    category = fixedCategory,
                    shamsiDate = fixedShamsiDate,
                    timeString = fixedTimeString,
                    timestamp = fixedTimestamp
                )
            }
        }

        return tx.copy(
            bankName = normalizedBank,
            cardNumber = normalizedCard,
            type = normalizedType,
            amount = tx.amount.coerceAtLeast(0L),
            balance = tx.balance?.coerceAtLeast(0L),
            shamsiDate = normalizedDate
        )
    }

    private fun buildCompositeKey(tx: Transaction): String {
        val card = NumberFormatUtils.toEnglishDigits(tx.cardNumber).trim()
        val date = NumberFormatUtils.toEnglishDigits(tx.shamsiDate).trim()
        val time = NumberFormatUtils.toEnglishDigits(tx.timeString).trim()
        val type = when {
            tx.isTransfer -> "TRANSFER"
            tx.isDeposit -> "DEPOSIT"
            else -> "WITHDRAWAL"
        }
        return "${tx.bankName.trim()}|$card|$type|${tx.amount}|${tx.balance ?: -1L}|$date|$time"
    }

    /**
     * Pure card balance synchronization helper (strictly in Rials).
     */
    fun syncCardsFromTransactions(
        cards: List<BankCard>,
        transactions: List<Transaction>
    ): List<BankCard> {
        val updatedCards = mutableListOf<BankCard>()
        for (card in cards) {
            val cleanCardNum = NumberFormatUtils.toEnglishDigits(card.cardNumber).trim()
            val latestBalance = transactions
                .filter { tx ->
                    val txCard = NumberFormatUtils.toEnglishDigits(tx.cardNumber).trim()
                    tx.balance != null && (
                        txCard == cleanCardNum ||
                            (cleanCardNum.length == 4 && txCard.length > 4 && txCard.endsWith(cleanCardNum) && tx.bankName.trim() == card.bankName.trim())
                        )
                }
                .maxByOrNull { it.timestamp }
                ?.balance

            if (latestBalance != null && latestBalance != card.currentBalance) {
                updatedCards.add(card.copy(currentBalance = latestBalance.coerceAtLeast(0L)))
            }
        }
        return updatedCards
    }

    /**
     * Executes full Rial recalculation, deduplication, and card-balance refresh on Room DB.
     */
    suspend fun recalculateDatabaseInRials(db: AppDatabase): RecalculationReport {
        val txDao = db.transactionDao()
        val cardDao = db.bankCardDao()
        val rules = db.categoryRuleDao().getAllRulesSync()
        val templates = db.bankSmsTemplateDao().getAllTemplatesSync()

        val allTxs = txDao.getAllTransactionsSync()
        val plan = reconcileTransactionsInRials(allTxs, rules, templates)

        plan.invalidOtpIdsToDelete.forEach { otpId ->
            txDao.deleteById(otpId)
        }
        plan.duplicateIdsToDelete.forEach { dupId ->
            txDao.deleteById(dupId)
        }
        plan.updatedTransactions.forEach { updatedTx ->
            txDao.update(updatedTx)
        }

        val allCards = cardDao.getAllCardsSync().toMutableList()
        val existingCardNumbers = allCards.map { NumberFormatUtils.toEnglishDigits(it.cardNumber).trim() }.toMutableSet()

        // Ensure every distinct bank account with positive balance (> 0) has a card entry; never add zero-balance accounts
        var createdCardsCount = 0
        plan.keptTransactions
            .filter { tx ->
                val cleanCard = NumberFormatUtils.toEnglishDigits(tx.cardNumber).trim()
                cleanCard.isNotBlank() && cleanCard != "----" && cleanCard != "کارت اصلی"
            }
            .groupBy { NumberFormatUtils.toEnglishDigits(it.cardNumber).trim() }
            .forEach { (cleanCard, txsForCard) ->
                if (cleanCard !in existingCardNumbers) {
                    val latestTx = txsForCard.maxByOrNull { it.timestamp } ?: txsForCard.last()
                    val latestBalance = (txsForCard.filter { it.balance != null }.maxByOrNull { it.timestamp }?.balance ?: 0L).coerceAtLeast(0L)
                    if (latestBalance > 0L) {
                        val newCard = BankCard(
                            bankName = latestTx.bankName.trim().ifBlank { "نامشخص" },
                            cardNumber = cleanCard,
                            cardTitle = "حساب ${latestTx.bankName.trim().ifBlank { "بانکی" }}",
                            colorHex = SmsImportManager.colorHexForBank(latestTx.bankName),
                            currentBalance = latestBalance
                        )
                        cardDao.insert(newCard)
                        allCards.add(newCard)
                        existingCardNumbers.add(cleanCard)
                        createdCardsCount++
                    }
                }
            }

        val cardsToUpdate = syncCardsFromTransactions(allCards, plan.keptTransactions)
        cardsToUpdate.forEach { updatedCard ->
            if (updatedCard.currentBalance <= 0L) {
                cardDao.delete(updatedCard)
            } else {
                cardDao.update(updatedCard)
            }
        }

        // Remove any existing cards/accounts whose balance is zero or less
        val remainingCards = cardDao.getAllCardsSync()
        remainingCards.filter { it.currentBalance <= 0L }.forEach { zeroCard ->
            cardDao.delete(zeroCard)
        }

        val totalIncome = plan.keptTransactions
            .filter { it.isDeposit }
            .sumOf { it.amount.coerceAtLeast(0L) }
        val totalExpense = plan.keptTransactions
            .filter { it.isWithdrawal }
            .sumOf { it.amount.coerceAtLeast(0L) }

        return RecalculationReport(
            checkedCount = allTxs.size,
            repairedCount = plan.updatedTransactions.size,
            removedDuplicatesCount = plan.duplicateIdsToDelete.size,
            updatedCardsCount = cardsToUpdate.size + createdCardsCount,
            totalIncomeRials = totalIncome,
            totalExpenseRials = totalExpense,
            removedOtpCount = plan.invalidOtpIdsToDelete.size,
            detectedTransfersCount = plan.detectedTransfersCount
        )
    }

    private const val REPAIR_PREFS_NAME = "financial_repair_prefs"
    private const val KEY_AUTO_REPAIR_V4 = "bank_refah_date_otp_notice_zero_card_transfer_repair_v4"

    /**
     * Runs a one-time automatic repair after app upgrade to fix previously misparsed
     * Bank Refah dates, truncated card-prefixed amounts, remove non-transaction OTP/notice SMS,
     * purge zero-balance bank cards/accounts, and classify simultaneous inter-account transfers.
     */
    suspend fun runOneTimeAutoRepairIfNeeded(context: Context, db: AppDatabase): Boolean {
        val prefs = context.getSharedPreferences(REPAIR_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_AUTO_REPAIR_V4, false)) {
            return false
        }
        recalculateDatabaseInRials(db)
        prefs.edit().putBoolean(KEY_AUTO_REPAIR_V4, true).apply()
        return true
    }
}
