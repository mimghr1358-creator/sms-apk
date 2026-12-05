package com.example.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.example.data.db.AppDatabase
import com.example.data.db.InternalTransferDetector
import com.example.data.model.BankCard
import com.example.data.model.ParsedSmsResult
import com.example.data.model.Transaction
import com.example.data.parser.BankSmsParser
import com.example.util.NumberFormatUtils

data class SmsSyncSummary(
    val scannedCount: Int,
    val importedCount: Int,
    val skippedDuplicatesCount: Int
)

object SmsImportManager {

    private const val PREFS_NAME = "bank_sms_prefs"
    private const val KEY_AUTO_IMPORT_ENABLED = "auto_import_sms_enabled"

    fun hasReceiveSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECEIVE_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasReadSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAllSmsPermissions(context: Context): Boolean {
        return hasReceiveSmsPermission(context) && hasReadSmsPermission(context)
    }

    fun isAutoImportEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_IMPORT_ENABLED, true)
    }

    fun setAutoImportEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_AUTO_IMPORT_ENABLED, enabled).apply()
    }

    /**
     * Filters out OTP codes, login verification messages, and random non-bank SMS.
     */
    fun isBankTransactionSms(
        rawSms: String,
        senderAddress: String?,
        parsed: ParsedSmsResult
    ): Boolean {
        if (BankSmsParser.isIgnoredNonTransactionSms(rawSms)) return false
        if (!parsed.isValid || parsed.amountRials <= 0L) return false

        val normalized = NumberFormatUtils.toEnglishDigits(rawSms)
            .replace('\u064A', '\u06CC')
            .replace('\u0649', '\u06CC')
            .replace('\u0643', '\u06A9')
        val hasBalanceOrAmountIndicator =
            normalized.contains("مانده") ||
                normalized.contains("موجودی") ||
                normalized.contains("واریز") ||
                normalized.contains("برداشت") ||
                normalized.contains("پایا") ||
                normalized.contains("ساتنا") ||
                normalized.contains("خرید") ||
                normalized.contains(Regex("(?<![/\\d:])(?:\\d{1,3}(?:,\\d{3})+|\\d{4,})[+\\-]"))

        // Accept if matched a learned template or recognized bank with transaction indicator
        if (parsed.matchedTemplateTitle != null) return true
        if (parsed.bankName != "نامشخص" && hasBalanceOrAmountIndicator) return true

        val hasExplicitBalance = parsed.balanceRials != null &&
            (normalized.contains("مانده") || normalized.contains("موجودی") || normalized.contains("موجودى"))
        val hasSignedAmount = normalized.contains(Regex("(?<![/\\d:])(?:\\d{1,3}(?:,\\d{3})+|\\d{4,})[+\\-]"))
        if (hasExplicitBalance && (hasSignedAmount || normalized.contains("واریز") || normalized.contains("برداشت") || normalized.contains("حساب") || normalized.contains("کارت"))) {
            return true
        }

        val sender = senderAddress.orEmpty().lowercase()
        val bankSenderHints = listOf(
            "bank", "mellat", "melli", "refah", "mehr", "saman", "pasargad",
            "tejarat", "saderat", "sepah", "keshavarzi", "blu", "resalat", "maskan"
        )
        if (bankSenderHints.any { sender.contains(it) } && hasBalanceOrAmountIndicator) {
            return true
        }

        return false
    }

    fun isDuplicateTransaction(existingList: List<Transaction>, candidate: ParsedSmsResult): Boolean {
        val cleanRaw = NumberFormatUtils.toEnglishDigits(candidate.rawSms).trim()
        val cleanCard = NumberFormatUtils.toEnglishDigits(candidate.cardNumber).trim()

        return existingList.any { existing ->
            val existingRaw = NumberFormatUtils.toEnglishDigits(existing.rawSms).trim()
            if (cleanRaw.isNotBlank() && existingRaw == cleanRaw) {
                return@any true
            }

            val sameCoreFields = existing.bankName == candidate.bankName &&
                NumberFormatUtils.toEnglishDigits(existing.cardNumber).trim() == cleanCard &&
                (existing.type == candidate.type || existing.isTransfer) &&
                existing.amount == candidate.amountRials &&
                existing.shamsiDate == candidate.shamsiDate &&
                existing.timeString == candidate.timeString

            if (!sameCoreFields) return@any false

            candidate.balanceRials == null || existing.balance == null || existing.balance == candidate.balanceRials
        }
    }

    suspend fun processIncomingSms(
        context: Context,
        senderAddress: String?,
        body: String,
        receivedAtMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (body.isBlank() || !isAutoImportEnabled(context)) return false

        val db = AppDatabase.getInstance(context.applicationContext)
        val rules = db.categoryRuleDao().getAllRulesSync()
        val templates = db.bankSmsTemplateDao().getAllTemplatesSync()

        val parsed = BankSmsParser.parse(body, rules, templates, fallbackTimestampMillis = receivedAtMillis)
        if (!isBankTransactionSms(body, senderAddress, parsed)) {
            return false
        }

        val existingTransactions = db.transactionDao().getAllTransactionsSync()
        if (isDuplicateTransaction(existingTransactions, parsed)) {
            return false
        }

        val effectiveTimestamp = if (parsed.timestamp > 0L) parsed.timestamp else receivedAtMillis
        val tx = Transaction(
            bankName = parsed.bankName,
            cardNumber = parsed.cardNumber,
            type = parsed.type,
            amount = parsed.amountRials,
            balance = parsed.balanceRials,
            category = parsed.category,
            description = parsed.description,
            timestamp = effectiveTimestamp,
            shamsiDate = parsed.shamsiDate,
            timeString = parsed.timeString,
            rawSms = body.trim()
        )
        db.transactionDao().insert(tx)
        syncCardBalanceSafely(db, tx.bankName, tx.cardNumber, tx.balance, tx.timestamp)
        InternalTransferDetector.detectAndMarkTransfersInDb(db)
        return true
    }

    suspend fun syncRecentInboxSms(
        context: Context,
        sinceDays: Int = 7
    ): SmsSyncSummary {
        if (!hasReadSmsPermission(context)) {
            return SmsSyncSummary(0, 0, 0)
        }

        val db = AppDatabase.getInstance(context.applicationContext)
        val rules = db.categoryRuleDao().getAllRulesSync()
        val templates = db.bankSmsTemplateDao().getAllTemplatesSync()
        val existingTransactions = db.transactionDao().getAllTransactionsSync().toMutableList()

        val cutoffMillis = if (sinceDays > 0) {
            System.currentTimeMillis() - (sinceDays.toLong() * 24L * 60L * 60L * 1000L)
        } else {
            0L
        }

        val selection = if (cutoffMillis > 0L) "${Telephony.Sms.DATE} >= ?" else null
        val selectionArgs = if (cutoffMillis > 0L) arrayOf(cutoffMillis.toString()) else null

        var scanned = 0
        var skippedDuplicates = 0
        val newTransactions = mutableListOf<Transaction>()

        val projection = arrayOf(
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )

        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${Telephony.Sms.DATE} ASC"
        )?.use { cursor ->
            val addressIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndex(Telephony.Sms.DATE)

            while (cursor.moveToNext()) {
                val sender = if (addressIdx >= 0) cursor.getString(addressIdx) else null
                val body = if (bodyIdx >= 0) cursor.getString(bodyIdx) ?: "" else ""
                val msgDate = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                if (body.isBlank()) continue

                scanned++
                val parsed = BankSmsParser.parse(body, rules, templates, fallbackTimestampMillis = msgDate)
                if (!isBankTransactionSms(body, sender, parsed)) {
                    continue
                }

                if (isDuplicateTransaction(existingTransactions, parsed)) {
                    skippedDuplicates++
                    continue
                }

                val effectiveTimestamp = if (parsed.timestamp > 0L) parsed.timestamp else msgDate
                val tx = Transaction(
                    bankName = parsed.bankName,
                    cardNumber = parsed.cardNumber,
                    type = parsed.type,
                    amount = parsed.amountRials,
                    balance = parsed.balanceRials,
                    category = parsed.category,
                    description = parsed.description,
                    timestamp = effectiveTimestamp,
                    shamsiDate = parsed.shamsiDate,
                    timeString = parsed.timeString,
                    rawSms = body.trim()
                )
                newTransactions.add(tx)
                existingTransactions.add(tx)
            }
        }

        if (newTransactions.isNotEmpty()) {
            val sortedBatch = newTransactions.sortedBy { it.timestamp }
            db.transactionDao().insertAll(sortedBatch)
            sortedBatch.forEach { tx ->
                syncCardBalanceSafely(db, tx.bankName, tx.cardNumber, tx.balance, tx.timestamp)
            }
            InternalTransferDetector.detectAndMarkTransfersInDb(db)
        }

        return SmsSyncSummary(
            scannedCount = scanned,
            importedCount = newTransactions.size,
            skippedDuplicatesCount = skippedDuplicates
        )
    }

    suspend fun syncCardBalanceSafely(
        db: AppDatabase,
        bankName: String,
        cardNumber: String,
        balanceRials: Long?,
        txTimestamp: Long
    ) {
        val cleanCard = NumberFormatUtils.toEnglishDigits(cardNumber).trim()
        if (cleanCard.isBlank() || cleanCard == "----" || cleanCard == "کارت اصلی") return

        val cardDao = db.bankCardDao()
        val allExisting = cardDao.getAllCardsSync()
        val existing = allExisting.find { it.cardNumber == cleanCard }
            ?: allExisting.find {
                it.bankName == bankName &&
                    it.cardNumber.length == 4 &&
                    cleanCard.length > 4 &&
                    cleanCard.endsWith(it.cardNumber)
            }

        val latestForCard = db.transactionDao().getLatestTransactionByCardSync(cleanCard)
        val shouldUpdateBalance = balanceRials != null &&
            (latestForCard == null || txTimestamp >= latestForCard.timestamp)

        if (existing != null) {
            val targetBalance = if (shouldUpdateBalance) balanceRials!! else existing.currentBalance
            if (targetBalance <= 0L) {
                cardDao.delete(existing)
            } else {
                cardDao.update(
                    existing.copy(
                        bankName = if (bankName != "نامشخص") bankName else existing.bankName,
                        cardNumber = cleanCard,
                        currentBalance = targetBalance
                    )
                )
            }
        } else {
            val initialBalance = balanceRials ?: 0L
            if (initialBalance > 0L) {
                cardDao.insert(
                    BankCard(
                        bankName = bankName,
                        cardNumber = cleanCard,
                        cardTitle = "حساب $bankName",
                        colorHex = colorHexForBank(bankName),
                        currentBalance = initialBalance
                    )
                )
            }
        }
    }

    fun colorHexForBank(bankName: String): String {
        return when {
            bankName.contains("مهر") -> "#047857"
            bankName.contains("ملت") -> "#991B1B"
            bankName.contains("رفاه") -> "#1E3A8A"
            bankName.contains("ملی") -> "#0F766E"
            bankName.contains("بلو") -> "#2563EB"
            bankName.contains("سامان") -> "#1E40AF"
            bankName.contains("پاسارگاد") -> "#D97706"
            bankName.contains("تجارت") -> "#047857"
            bankName.contains("صادرات") -> "#4338CA"
            bankName.contains("سپه") -> "#B45309"
            else -> "#334155"
        }
    }
}
