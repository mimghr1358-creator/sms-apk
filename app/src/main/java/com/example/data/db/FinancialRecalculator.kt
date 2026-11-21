package com.example.data.db

import com.example.data.model.BankCard
import com.example.data.model.BankSmsTemplate
import com.example.data.model.CategoryRule
import com.example.data.model.Transaction
import com.example.data.parser.BankSmsParser
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

data class RecalculationReport(
    val checkedCount: Int,
    val repairedCount: Int,
    val removedDuplicatesCount: Int,
    val updatedCardsCount: Int,
    val totalIncomeRials: Long,
    val totalExpenseRials: Long
)

data class TransactionReconciliationPlan(
    val keptTransactions: List<Transaction>,
    val updatedTransactions: List<Transaction>,
    val duplicateIdsToDelete: List<Long>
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

        val seenRawSms = HashSet<String>()
        val seenCompositeKeys = HashSet<String>()

        for (tx in ordered) {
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

        return TransactionReconciliationPlan(
            keptTransactions = kept,
            updatedTransactions = updated,
            duplicateIdsToDelete = duplicateIds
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
        val normalizedType = if (tx.isDeposit) "DEPOSIT" else "WITHDRAWAL"

        if (tx.rawSms.isNotBlank()) {
            val parsed = BankSmsParser.parse(
                smsText = tx.rawSms,
                customRules = rules,
                templates = templates,
                fallbackTimestampMillis = tx.timestamp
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
                val fixedType = parsed.type
                val fixedCategory = when {
                    fixedType == "DEPOSIT" && (tx.category == "هزینه" || tx.category == "خرید") -> "درآمد"
                    fixedType == "WITHDRAWAL" && tx.category == "درآمد" -> "هزینه"
                    else -> tx.category
                }
                return tx.copy(
                    bankName = fixedBank,
                    cardNumber = fixedCard,
                    type = fixedType,
                    amount = parsed.amountRials.coerceAtLeast(0L),
                    balance = parsed.balanceRials ?: tx.balance?.coerceAtLeast(0L),
                    category = fixedCategory,
                    shamsiDate = normalizedDate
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
        val type = if (tx.isDeposit) "DEPOSIT" else "WITHDRAWAL"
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

        plan.duplicateIdsToDelete.forEach { dupId ->
            txDao.deleteById(dupId)
        }
        plan.updatedTransactions.forEach { updatedTx ->
            txDao.update(updatedTx)
        }

        val allCards = cardDao.getAllCardsSync()
        val cardsToUpdate = syncCardsFromTransactions(allCards, plan.keptTransactions)
        cardsToUpdate.forEach { updatedCard ->
            cardDao.update(updatedCard)
        }

        val totalIncome = plan.keptTransactions
            .filter { it.isDeposit }
            .sumOf { it.amount.coerceAtLeast(0L) }
        val totalExpense = plan.keptTransactions
            .filter { !it.isDeposit }
            .sumOf { it.amount.coerceAtLeast(0L) }

        return RecalculationReport(
            checkedCount = allTxs.size,
            repairedCount = plan.updatedTransactions.size,
            removedDuplicatesCount = plan.duplicateIdsToDelete.size,
            updatedCardsCount = cardsToUpdate.size,
            totalIncomeRials = totalIncome,
            totalExpenseRials = totalExpense
        )
    }
}
