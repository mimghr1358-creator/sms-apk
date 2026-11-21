package com.example.data.db

import android.content.Context
import com.example.data.model.BankCard
import com.example.data.model.Transaction
import com.example.data.parser.BankSmsParser

/**
 * One-time lossless migrator that converts previously stored Toman-based records
 * to exact Rials (ریال) when upgrading from earlier app versions.
 *
 * When a transaction contains its original `rawSms`, exact Rial digits are recovered
 * directly from the SMS (preventing both rounding loss from previous `/10` division
 * and accidental `×10` inflation of records that were already saved in Rials).
 */
object RialCurrencyMigrator {

    private const val PREFS_NAME = "currency_migration_prefs"
    private const val KEY_MIGRATED_TO_RIAL_V1 = "migrated_to_rial_v1"

    fun isMigrated(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_MIGRATED_TO_RIAL_V1, false)
    }

    fun markMigrated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_MIGRATED_TO_RIAL_V1, true).apply()
    }

    /**
     * Pure conversion helper (unit-testable) for a single legacy transaction.
     */
    fun convertLegacyTransactionToRial(tx: Transaction): Transaction {
        if (tx.rawSms.isNotBlank()) {
            val parsed = BankSmsParser.parse(tx.rawSms)
            if (parsed.isValid && parsed.amountRials > 0L) {
                val newAmount = when {
                    tx.amount == parsed.amountRials -> parsed.amountRials
                    tx.amount == (parsed.amountRials / 10L) -> parsed.amountRials
                    else -> tx.amount * 10L
                }
                val newBalance = when {
                    tx.balance == null -> null
                    parsed.balanceRials != null && tx.balance == parsed.balanceRials -> parsed.balanceRials
                    parsed.balanceRials != null && tx.balance == (parsed.balanceRials / 10L) -> parsed.balanceRials
                    else -> tx.balance * 10L
                }
                return tx.copy(amount = newAmount, balance = newBalance)
            }
        }
        return tx.copy(
            amount = tx.amount * 10L,
            balance = tx.balance?.times(10L)
        )
    }

    /**
     * Pure conversion helper (unit-testable) for a legacy bank card using migrated transactions.
     */
    fun convertLegacyCardToRial(card: BankCard, migratedTransactions: List<Transaction>): BankCard {
        val latestTxBalance = migratedTransactions
            .filter { it.cardNumber == card.cardNumber && it.balance != null }
            .maxByOrNull { it.timestamp }
            ?.balance

        val newBalance = when {
            latestTxBalance != null &&
                (card.currentBalance == latestTxBalance || card.currentBalance == (latestTxBalance / 10L)) ->
                latestTxBalance
            else -> card.currentBalance * 10L
        }
        return card.copy(currentBalance = newBalance)
    }

    suspend fun migrateIfNeeded(context: Context, db: AppDatabase): Boolean {
        if (isMigrated(context)) return false

        val txDao = db.transactionDao()
        val cardDao = db.bankCardDao()
        val existingTxs = txDao.getAllTransactionsSync()
        val existingCards = cardDao.getAllCardsSync()

        // Fresh install: nothing legacy to convert; seedDemoTransactions will populate in Rials
        if (existingTxs.isEmpty() && existingCards.isEmpty()) {
            markMigrated(context)
            return false
        }

        val migratedTxs = existingTxs.map { tx ->
            val updated = convertLegacyTransactionToRial(tx)
            if (updated != tx) {
                txDao.update(updated)
            }
            updated
        }

        existingCards.forEach { card ->
            val updatedCard = convertLegacyCardToRial(card, migratedTxs)
            if (updatedCard != card) {
                cardDao.update(updatedCard)
            }
        }

        // Reset legacy templates that had isRial=false solely to bypass the old /10 Toman division
        val templateDao = db.bankSmsTemplateDao()
        templateDao.getAllTemplatesSync().forEach { tmpl ->
            val sampleHasToman = tmpl.sampleSms.contains("تومان") ||
                tmpl.sampleSms.contains("تومن") ||
                tmpl.sampleSms.contains("toman", ignoreCase = true)
            if (!tmpl.isRial && !sampleHasToman) {
                templateDao.update(tmpl.copy(isRial = true))
            }
        }

        markMigrated(context)
        return true
    }
}
