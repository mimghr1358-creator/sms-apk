package com.example.data.parser

import com.example.data.model.BankSmsTemplate
import com.example.data.model.CategoryRule
import com.example.data.model.ParsedSmsResult
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

object BankSmsParser {

    private val knownBanks = listOf(
        "بانک ملت" to listOf("ملت", "mellat"),
        "بانک ملی" to listOf("ملی", "melli", "bmi"),
        "بلوبانک" to listOf("بلو", "بلوبانک", "blubank", "blu"),
        "بانک سامان" to listOf("سامان", "saman"),
        "بانک پاسارگاد" to listOf("پاسارگاد", "pasargad", "bpi"),
        "بانک رسالت" to listOf("رسالت", "resalat"),
        "بانک تجارت" to listOf("تجارت", "tejarat"),
        "بانک صادرات" to listOf("صادرات", "saderat", "bsi"),
        "بانک سپه" to listOf("سپه", "sepah"),
        "بانک کشاورزی" to listOf("کشاورزی", "keshavarzi", "bki"),
        "بانک آینده" to listOf("آینده", "ayandeh"),
        "بانک شهر" to listOf("شهر", "shahr"),
        "بانک رفاه" to listOf("رفاه", "refah"),
        "بانک پارسیان" to listOf("پارسیان", "parsian"),
        "بانک مسکن" to listOf("مسکن", "maskan"),
        "بانک دی" to listOf("دی", "day"),
        "بانک اقتصاد نوین" to listOf("اقتصاد نوین", "enbank"),
        "بانک مهر ایران" to listOf("مهر ایران", "qmb")
    )

    /**
     * Parses a single SMS text into structured ParsedSmsResult with template support.
     */
    fun parse(
        smsText: String,
        customRules: List<CategoryRule> = emptyList(),
        templates: List<BankSmsTemplate> = emptyList()
    ): ParsedSmsResult {
        if (smsText.isBlank()) {
            return ParsedSmsResult(
                bankName = "نامشخص",
                cardNumber = "----",
                type = "WITHDRAWAL",
                amountTomans = 0L,
                category = "سایر",
                description = "",
                shamsiDate = JalaliCalendar.now().format(),
                timeString = JalaliCalendar.formatTime(System.currentTimeMillis()),
                timestamp = System.currentTimeMillis(),
                rawSms = smsText,
                isValid = false,
                errorMessage = "متن پیامک خالی است"
            )
        }

        val normalized = NumberFormatUtils.toEnglishDigits(smsText.trim())

        // 1. Check if matches any saved bank template
        val matchedTemplate = templates.find { tmpl ->
            val idMatch = tmpl.cardIdentifier.isNotBlank() && normalized.contains(tmpl.cardIdentifier)
            val bankMatch = tmpl.bankName.isNotBlank() && (
                normalized.contains(tmpl.bankName) ||
                normalized.contains(tmpl.bankName.removePrefix("بانک").trim())
            )
            val patternMatch = tmpl.sampleSms.lines().filter { it.isNotBlank() }.size == normalized.lines().filter { it.isNotBlank() }.size &&
                    tmpl.sampleSms.contains("مانده:") && normalized.contains("مانده:")

            idMatch || (bankMatch && patternMatch)
        }

        // 2. Detect Card or Account Number
        val detectedCard = detectCardNumber(normalized)
        val cardNumber = if (matchedTemplate != null && matchedTemplate.cardIdentifier.isNotBlank()) {
            matchedTemplate.cardIdentifier
        } else {
            detectedCard
        }

        // 3. Detect Bank Name
        val detectedBank = detectBankName(smsText, normalized, cardNumber)
        val bankName = matchedTemplate?.bankName ?: detectedBank

        // 4. Detect Transaction Type (Deposit vs Withdrawal)
        val isDeposit = detectIsDeposit(normalized)
        val type = if (isDeposit) "DEPOSIT" else "WITHDRAWAL"

        // 5. Detect Amount and Rial/Toman
        val isExplicitToman = normalized.contains("تومان") || normalized.contains("toman", ignoreCase = true)
        val amountRaw = detectAmount(normalized)
        val originalAmount = amountRaw ?: 0L
        val isRial = matchedTemplate?.isRial ?: (!isExplicitToman && originalAmount >= 1000L)
        val amountTomans = if (isRial) (originalAmount / 10L).coerceAtLeast(0L) else originalAmount

        // 6. Detect Balance
        val balanceRaw = detectBalance(normalized)
        val balanceTomans = if (balanceRaw != null) {
            if (isRial) (balanceRaw / 10L).coerceAtLeast(0L) else balanceRaw
        } else {
            null
        }

        // 7. Detect Date and Time
        val (shamsiDate, timeString, timestamp) = detectDateTime(normalized)

        // 8. Detect Category
        val detectedCategory = detectCategory(normalized, isDeposit, customRules)
        val category = if (detectedCategory != "سایر" || matchedTemplate == null) {
            detectedCategory
        } else {
            matchedTemplate.defaultCategory
        }

        // 9. Detect Description
        val description = detectDescription(smsText, category, bankName, cardNumber)

        val isValid = originalAmount > 0

        return ParsedSmsResult(
            bankName = bankName,
            cardNumber = cardNumber,
            type = type,
            amountTomans = amountTomans,
            balanceTomans = balanceTomans,
            category = category,
            description = description,
            shamsiDate = shamsiDate,
            timeString = timeString,
            timestamp = timestamp,
            rawSms = smsText,
            isValid = isValid,
            errorMessage = if (!isValid) "مبلغ تراکنش در متن پیامک شناسایی نشد" else null,
            originalAmount = originalAmount,
            isRialConverted = isRial,
            matchedTemplateTitle = matchedTemplate?.templateTitle
        )
    }

    /**
     * Parses multiple SMS messages separated by blank lines or standard delimiters.
     */
    fun parseMultiple(
        bulkText: String,
        customRules: List<CategoryRule> = emptyList(),
        templates: List<BankSmsTemplate> = emptyList()
    ): List<ParsedSmsResult> {
        val rawSections = bulkText.split(Regex("(?:\r?\n){2,}|(?=بانک|واریز|برداشت|خرید|بلوبانک)"))
            .map { it.trim() }
            .filter { it.isNotBlank() && it.length > 10 }

        return rawSections.map { parse(it, customRules, templates) }
    }

    private fun detectBankName(originalText: String, normalized: String, detectedCard: String): String {
        for ((bank, keywords) in knownBanks) {
            for (kw in keywords) {
                if (originalText.contains(kw, ignoreCase = true) || normalized.contains(kw, ignoreCase = true)) {
                    return bank
                }
            }
        }

        // Bank Mellat signature format:
        // Line 1: 10-14 digit account number (e.g. 300354736321)
        // Line 2: Amount with minus or plus (e.g. 50,025,000-)
        // Line 3: Date and time (e.g. 1405/8/21-14:27)
        // Line 4: مانده:
        val lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isNotEmpty()) {
            val firstLine = lines.first()
            if (firstLine.matches(Regex("^3003\\d{6,10}$")) ||
                firstLine.matches(Regex("^\\d{10,14}$")) && normalized.contains("مانده:")
            ) {
                return "بانک ملت"
            }
        }

        if (detectedCard.startsWith("6037")) return "بانک ملی"
        if (detectedCard.startsWith("6104")) return "بانک ملت"
        if (detectedCard.startsWith("6219")) return "بانک سامان"
        if (detectedCard.startsWith("5022")) return "بانک پاسارگاد"
        if (detectedCard.startsWith("5859")) return "بانک تجارت"
        if (detectedCard.startsWith("5892")) return "بانک سپه"
        if (detectedCard.startsWith("6273")) return "بانک انصار"
        if (detectedCard.startsWith("603770")) return "بانک کشاورزی"

        return "بانک ملت" // Default for common unbranded SMS formats like account + amount-
    }

    private fun detectCardNumber(text: String): String {
        // 1. Check masked card patterns first (e.g. 6037***5678 or ***5678)
        val maskedMatch = Regex("(?:\\b\\d{4,6})?[*xX]{2,}\\s*(\\d{4})").find(text)
        if (maskedMatch != null) {
            return maskedMatch.groupValues[1]
        }

        // 2. Check standalone account or card number on its own line (e.g. 300354736321)
        val isolatedAccountMatch = Regex("(?m)^\\s*(\\d{8,16})\\s*$").find(text)
        if (isolatedAccountMatch != null) {
            val acc = isolatedAccountMatch.groupValues[1]
            return acc.takeLast(4)
        }

        // 3. Check first line if it's purely digits (e.g. 300354736321)
        val firstLine = text.lines().firstOrNull()?.trim() ?: ""
        if (firstLine.matches(Regex("^\\d{8,16}$"))) {
            return firstLine.takeLast(4)
        }

        // 4. Standard explicit card/account prefixes
        val cardPatterns = listOf(
            Regex("(?:کارت|حساب|شماره)\\s*[:\\-]?\\s*[*xX\\s-]*(\\d{4})"),
            Regex("(?:کارت|حساب|از|به)\\s*[:\\-]?\\s*(\\d{4,16})"),
            Regex("\\b(\\d{4})\\s*(?=مانده|موجودی|تاریخ|ساعت)")
        )

        for (pattern in cardPatterns) {
            val match = pattern.find(text)
            if (match != null) {
                val group = match.groupValues.last { it.isNotBlank() }
                return if (group.length > 4) group.takeLast(4) else group
            }
        }
        return "کارت اصلی"
    }

    private fun detectIsDeposit(text: String): Boolean {
        // 1. Strict regex for amount directly followed by or preceded by + or -
        // e.g., 50,025,000- or -50,025,000 or 50,025,000+ or +50,025,000
        val amountMinus = Regex("(?:^|\\s)([\\d]{1,3}(?:,[\\d]{3})+)\\s*\\-|\\-\\s*([\\d]{1,3}(?:,[\\d]{3})+)(?:\\s|$)").find(text)
        val amountPlus = Regex("(?:^|\\s)([\\d]{1,3}(?:,[\\d]{3})+)\\s*\\+|\\+\\s*([\\d]{1,3}(?:,[\\d]{3})+)(?:\\s|$)").find(text)

        if (amountMinus != null && amountPlus == null) {
            return false // Withdrawal
        }
        if (amountPlus != null && amountMinus == null) {
            return true // Deposit
        }

        // 2. Explicit words (without treating lone dashes from dates as withdrawal)
        val depositWords = listOf(
            "واریز", "واریز به", "سود سپرده", "حقوق", "انتقال به کارت شما",
            "انتقال به حساب شما", "دریافت وجه", "شارژ حساب", "واریز پایا", "واریز ساتنا",
            "deposit"
        )
        val withdrawalWords = listOf(
            "برداشت", "برداشت از", "خرید", "خرید اینترنتی", "انتقال از",
            "انتقال وجه", "کارت به کارت به", "پرداخت قبض", "کسر", "withdrawal"
        )

        val hasDeposit = depositWords.any { text.contains(it, ignoreCase = true) }
        val hasWithdrawal = withdrawalWords.any { text.contains(it, ignoreCase = true) }

        return when {
            hasDeposit && !hasWithdrawal -> true
            hasWithdrawal && !hasDeposit -> false
            text.contains("واریز:") || text.contains("واریز :") -> true
            text.contains("برداشت:") || text.contains("برداشت :") -> false
            else -> false
        }
    }

    private fun detectAmount(text: String): Long? {
        val amountPatterns = listOf(
            // 1. Amount with trailing sign, e.g., 50,025,000- or 50,025,000+
            Regex("([\\d]{1,3}(?:,[\\d]{3})+)\\s*[+\\-]"),
            // 2. Amount with leading sign, e.g., -50,025,000 or +50,025,000
            Regex("[+\\-]\\s*([\\d]{1,3}(?:,[\\d]{3})+)"),
            // 3. مبلغ: 150,000 or واریز: 150,000 or برداشت: 150,000
            Regex("(?:مبلغ|واریز|برداشت|خرید|کسر)\\s*[:\\-]?\\s*([\\d,]+)"),
            // 4. 150,000 ریال or 15,000 تومان
            Regex("([\\d,]{4,})\\s*(?:ریال|تومان|تومن)"),
            // 5. Standalone comma formatted number (exclude lines with مانده or موجودی)
            Regex("([\\d]{1,3}(?:,[\\d]{3})+)")
        )

        // If SMS has multiple numbers (e.g. amount and balance), we exclude the balance number
        val balanceRaw = detectBalance(text)

        for (pattern in amountPatterns) {
            val matches = pattern.findAll(text)
            for (match in matches) {
                val numStr = match.groupValues[1]
                val clean = numStr.replace(",", "").trim().toLongOrNull()
                // Make sure we didn't accidentally capture the balance as the amount
                if (clean != null && clean >= 100L) {
                    if (balanceRaw != null && clean == balanceRaw && matches.count() > 1) {
                        continue
                    }
                    return clean
                }
            }
        }
        return null
    }

    private fun detectBalance(text: String): Long? {
        val balancePatterns = listOf(
            Regex("(?:مانده|موجودی|موجودى)\\s*[:\\-]?\\s*([\\d,]+)"),
            Regex("(?:مانده|موجودی|موجودى)[^\\d]*([\\d,]{4,})")
        )

        for (pattern in balancePatterns) {
            val match = pattern.find(text)
            if (match != null) {
                val numStr = match.groupValues[1]
                val clean = numStr.replace(",", "").trim().toLongOrNull()
                if (clean != null && clean >= 0L) {
                    return clean
                }
            }
        }
        return null
    }

    private fun detectDateTime(text: String): Triple<String, String, Long> {
        // Matches 1405/8/21 or 1403/08/21 or 1405-8-21
        val datePattern = Regex("(140[0-9])[/-](1[0-2]|0?[1-9])[/-](3[01]|[12][0-9]|0?[1-9])\\b")
        val timePattern = Regex("([01]?[0-9]|2[0-3]):([0-5][0-9])")

        val dateMatch = datePattern.find(text)
        val timeMatch = timePattern.find(text)

        var shamsiDate = JalaliCalendar.now().format()
        var timeString = JalaliCalendar.formatTime(System.currentTimeMillis())
        var timestamp = System.currentTimeMillis()

        if (dateMatch != null) {
            val year = dateMatch.groupValues[1].toInt()
            val month = dateMatch.groupValues[2].toInt()
            val day = dateMatch.groupValues[3].toInt()
            shamsiDate = String.format("%04d/%02d/%02d", year, month, day)

            var hour = 12
            var minute = 0
            if (timeMatch != null) {
                hour = timeMatch.groupValues[1].toInt()
                minute = timeMatch.groupValues[2].toInt()
                timeString = String.format("%02d:%02d", hour, minute)
            }

            try {
                val baseTime = JalaliCalendar.toTimestamp(year, month, day)
                timestamp = baseTime + (hour * 3600000L) + (minute * 60000L)
            } catch (e: Exception) {
                timestamp = System.currentTimeMillis()
            }
        } else if (timeMatch != null) {
            timeString = String.format("%02d:%02d", timeMatch.groupValues[1].toInt(), timeMatch.groupValues[2].toInt())
        }

        return Triple(shamsiDate, timeString, timestamp)
    }

    /**
     * Categorizes SMS according to user requirement:
     * - "درآمد" (Income)
     * - "هزینه" (General expense)
     * - "خرید" (Purchase)
     * - "انتقال" (Transfer)
     * - "سایر" (Other)
     */
    fun detectCategory(text: String, isDeposit: Boolean, customRules: List<CategoryRule>): String {
        // Check custom user rules first
        for (rule in customRules) {
            val keywords = rule.keywords.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
            for (kw in keywords) {
                if (text.contains(kw, ignoreCase = true)) {
                    return rule.categoryName
                }
            }
        }

        val lower = text.lowercase()

        // 1. Check "خرید" (Purchase)
        val purchaseKeywords = listOf(
            "خرید از", "خرید", "پایانه", "پوز", "pos", "شاپرک",
            "فروشگاه", "سوپرمارکت", "خرید شارژ", "اینترنتی", "اسنپ", "تپسی", "دیجیکالا", "دیجی کالا"
        )
        if (purchaseKeywords.any { lower.contains(it) }) {
            return "خرید"
        }

        // 2. Check "انتقال" (Transfer)
        val transferKeywords = listOf(
            "انتقال وجه", "کارت به کارت", "پایا", "ساتنا", "پل",
            "حواله", "انتقال از", "انتقال به", "شبا", "انتقال"
        )
        if (transferKeywords.any { lower.contains(it) }) {
            return "انتقال"
        }

        // 3. Check "درآمد" (Income / Deposit)
        val incomeKeywords = listOf(
            "واریز", "حقوق", "سود سپرده", "پاداش", "سود",
            "واریز پایا", "واریز نقدی", "واریز حقوق", "انتقال به کارت شما", "دریافت وجه"
        )
        if (isDeposit || incomeKeywords.any { lower.contains(it) }) {
            return "درآمد"
        }

        // 4. Check "هزینه" (Expense / Withdrawal)
        val expenseKeywords = listOf(
            "برداشت", "قبض", "کارمزد", "قسط", "خودپرداز",
            "عوارض", "بیمه", "شارژ", "پرداخت قبض", "برداشت وجه", "کسر"
        )
        if (!isDeposit || expenseKeywords.any { lower.contains(it) }) {
            return "هزینه"
        }

        // 5. Default fallback
        return "سایر"
    }

    private fun detectDescription(smsText: String, category: String, bankName: String, cardNumber: String): String {
        // Look for "خرید از XYZ"
        val buyMatch = Regex("خرید\\s*(?:از)?\\s*([^\n\r]+)").find(smsText)
        if (buyMatch != null) {
            val merchant = buyMatch.groupValues[1].take(35).trim()
            if (merchant.isNotBlank() && !merchant.contains("مبلغ")) {
                return "خرید: $merchant"
            }
        }

        // Look for "بابت XYZ"
        val forMatch = Regex("بابت\\s*([^\n\r]+)").find(smsText)
        if (forMatch != null) {
            val reason = forMatch.groupValues[1].take(35).trim()
            if (reason.isNotBlank()) {
                return reason
            }
        }

        // Look for "به XYZ" or "از XYZ"
        val transferMatch = Regex("(?:به|از)\\s*(?:حساب|کارت)?\\s*([^\n\r,:]+)").find(smsText)
        if (transferMatch != null) {
            val party = transferMatch.groupValues[1].take(30).trim()
            if (party.isNotBlank() && !party.matches(Regex("\\d+"))) {
                return "$category - $party"
            }
        }

        return when (category) {
            "خرید" -> "خرید فروشگاهی"
            "انتقال" -> "انتقال وجه"
            "درآمد" -> "واریز به حساب ($cardNumber)"
            "هزینه" -> "برداشت از حساب $bankName ($cardNumber)"
            else -> "تراکنش $bankName ($cardNumber)"
        }
    }
}
