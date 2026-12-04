package com.example.data.parser

import com.example.data.model.BankSmsTemplate
import com.example.data.model.CategoryRule
import com.example.data.model.ParsedSmsResult
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils
import java.util.Locale

object BankSmsParser {

    private val knownBanks = listOf(
        "بانک مهر" to listOf("بانک مهر", "مهر ایران", "قرض الحسنه مهر", "قرض‌الحسنه مهر", "qmb"),
        "بانک ملت" to listOf("بانک ملت", "ملت", "mellat"),
        "بانک رفاه" to listOf("بانک رفاه", "رفاه", "refah"),
        "بانک ملی" to listOf("بانک ملی", "ملی ایران", "melli", "bmi"),
        "بلوبانک" to listOf("بلوبانک", "بلو بانک", "blubank", "blu"),
        "بانک سامان" to listOf("بانک سامان", "سامان", "saman"),
        "بانک پاسارگاد" to listOf("بانک پاسارگاد", "پاسارگاد", "pasargad", "bpi"),
        "بانک رسالت" to listOf("بانک رسالت", "رسالت", "resalat"),
        "بانک تجارت" to listOf("بانک تجارت", "تجارت", "tejarat"),
        "بانک صادرات" to listOf("بانک صادرات", "صادرات", "saderat", "bsi"),
        "بانک سپه" to listOf("بانک سپه", "سپه", "sepah"),
        "بانک کشاورزی" to listOf("بانک کشاورزی", "کشاورزی", "keshavarzi", "bki"),
        "بانک آینده" to listOf("بانک آینده", "ayandeh"),
        "بانک شهر" to listOf("بانک شهر", "shahrbank"),
        "بانک پارسیان" to listOf("بانک پارسیان", "پارسیان", "parsian"),
        "بانک مسکن" to listOf("بانک مسکن", "مسکن", "maskan"),
        "بانک دی" to listOf("بانک دی", "daybank"),
        "بانک اقتصاد نوین" to listOf("اقتصاد نوین", "enbank")
    )

    /**
     * Parses a single SMS text into structured ParsedSmsResult with per-bank template matching.
     */
    fun parse(
        smsText: String,
        customRules: List<CategoryRule> = emptyList(),
        templates: List<BankSmsTemplate> = emptyList(),
        fallbackTimestampMillis: Long = System.currentTimeMillis()
    ): ParsedSmsResult {
        if (smsText.isBlank()) {
            return ParsedSmsResult(
                bankName = "نامشخص",
                cardNumber = "----",
                type = "WITHDRAWAL",
                amountRials = 0L,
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

        val cleanedText = stripBidiControls(smsText)
        val normalized = NumberFormatUtils.toEnglishDigits(cleanedText.trim())

        if (isPasswordOrOtpSms(normalized)) {
            val fallbackJalali = JalaliCalendar.fromTimestamp(fallbackTimestampMillis)
            return ParsedSmsResult(
                bankName = detectBankName(cleanedText, normalized, ""),
                cardNumber = "----",
                type = "WITHDRAWAL",
                amountRials = 0L,
                category = "سایر",
                description = "",
                shamsiDate = fallbackJalali.format(),
                timeString = JalaliCalendar.formatTime(fallbackTimestampMillis),
                timestamp = fallbackTimestampMillis,
                rawSms = smsText,
                isValid = false,
                errorMessage = "این پیامک حاوی رمز بانکی است و تراکنش مالی محسوب نمی‌شود"
            )
        }

        if (isNonTransactionNoticeSms(normalized)) {
            val fallbackJalali = JalaliCalendar.fromTimestamp(fallbackTimestampMillis)
            return ParsedSmsResult(
                bankName = detectBankName(cleanedText, normalized, ""),
                cardNumber = "----",
                type = "WITHDRAWAL",
                amountRials = 0L,
                category = "سایر",
                description = "",
                shamsiDate = fallbackJalali.format(),
                timeString = JalaliCalendar.formatTime(fallbackTimestampMillis),
                timestamp = fallbackTimestampMillis,
                rawSms = smsText,
                isValid = false,
                errorMessage = "این پیامک صرفاً اطلاع‌رسانی (سررسید قسط، تمدید بسته یا کسر آتی) است و در محاسبات لحاظ نمی‌شود"
            )
        }

        // 1. Detect structural fields first so template matching can match by bank structure too
        val detectedCard = detectCardNumber(normalized)
        val detectedBank = detectBankName(cleanedText, normalized, detectedCard)

        // 2. Find best matching saved bank template (prefers exact account/bank match, then structural match)
        val matchedTemplate = findBestMatchingTemplate(normalized, detectedBank, detectedCard, templates)

        // Preserve extracted card/account number from SMS; only fall back to template if missing
        val cardNumber = if (detectedCard != "کارت اصلی" && detectedCard.isNotBlank()) {
            detectedCard
        } else if (matchedTemplate != null && matchedTemplate.cardIdentifier.isNotBlank()) {
            matchedTemplate.cardIdentifier
        } else {
            "کارت اصلی"
        }

        val bankName = when {
            detectedBank != "نامشخص" -> detectedBank
            matchedTemplate != null && matchedTemplate.bankName.isNotBlank() -> matchedTemplate.bankName
            else -> "نامشخص"
        }

        // 3. Detect Transaction Type (+ is strictly Deposit, - is strictly Withdrawal)
        val isDeposit = detectIsDeposit(normalized, matchedTemplate)
        val type = if (isDeposit) "DEPOSIT" else "WITHDRAWAL"

        // 4. Detect Amount and normalize everything strictly to Rials (ریال)
        val isExplicitToman = normalized.contains("تومان") || normalized.contains("تومن") ||
            normalized.contains("toman", ignoreCase = true)
        val isExplicitRial = normalized.contains("ریال") || normalized.contains("rial", ignoreCase = true)
        val amountRaw = detectAmount(normalized, detectedCard)
        val originalAmount = amountRaw ?: 0L
        val smsIsRial = when {
            isExplicitToman -> false
            isExplicitRial -> true
            matchedTemplate != null -> matchedTemplate.isRial
            else -> true
        }
        val amountRials = if (smsIsRial) originalAmount else (originalAmount * 10L)

        // 5. Detect Balance (normalized strictly to Rials)
        val balanceRaw = detectBalance(normalized)
        val balanceRials = if (balanceRaw != null) {
            if (smsIsRial) balanceRaw else (balanceRaw * 10L)
        } else {
            null
        }

        // 6. Detect Date and Time (supports YYYY/M/D, YY/MM/DD, and MM/DD)
        val (shamsiDate, timeString, timestamp) = detectDateTime(normalized, fallbackTimestampMillis)

        // 7. Detect Category
        val detectedCategory = detectCategory(normalized, isDeposit, customRules)
        val category = if (detectedCategory != "سایر" || matchedTemplate == null) {
            detectedCategory
        } else {
            matchedTemplate.defaultCategory
        }

        // 8. Detect Description
        val description = detectDescription(smsText, category, bankName, cardNumber, isDeposit)

        val isValid = originalAmount > 0

        return ParsedSmsResult(
            bankName = bankName,
            cardNumber = cardNumber,
            type = type,
            amountRials = amountRials,
            balanceRials = balanceRials,
            category = category,
            description = description,
            shamsiDate = shamsiDate,
            timeString = timeString,
            timestamp = timestamp,
            rawSms = smsText,
            isValid = isValid,
            errorMessage = if (!isValid) "مبلغ تراکنش در متن پیامک شناسایی نشد" else null,
            originalAmount = originalAmount,
            isTomanConverted = !smsIsRial,
            matchedTemplateTitle = matchedTemplate?.templateTitle
        )
    }

    /**
     * Parses multiple SMS messages separated by blank lines or bank delimiters.
     */
    fun parseMultiple(
        bulkText: String,
        customRules: List<CategoryRule> = emptyList(),
        templates: List<BankSmsTemplate> = emptyList()
    ): List<ParsedSmsResult> {
        val cleaned = stripBidiControls(bulkText).trim()
        if (cleaned.isBlank()) return emptyList()

        // Split on blank lines first; within a dense block, split when a new SMS header starts
        // without detaching a "بانک ..." header line from its immediately following "حساب..." line.
        val sections = mutableListOf<String>()
        val current = mutableListOf<String>()

        for (rawLine in cleaned.lines()) {
            val line = rawLine.trim()
            if (line.isBlank()) {
                if (current.isNotEmpty()) {
                    sections.add(current.joinToString("\n"))
                    current.clear()
                }
                continue
            }

            val engLine = NumberFormatUtils.toEnglishDigits(line)
            val prevEngLine = current.lastOrNull()?.let { NumberFormatUtils.toEnglishDigits(it) } ?: ""
            val prevIsBankHeader = current.size == 1 && prevEngLine.startsWith("بانک")
            val startsNewSms = current.isNotEmpty() && (
                engLine.startsWith("بانک ") ||
                    engLine == "بانک" ||
                    engLine.matches(Regex("^3003\\d{6,12}$")) ||
                    (engLine.matches(Regex("^حساب\\d{6,14}$")) && !prevIsBankHeader)
                )

            if (startsNewSms) {
                sections.add(current.joinToString("\n"))
                current.clear()
            }
            current.add(line)
        }
        if (current.isNotEmpty()) {
            sections.add(current.joinToString("\n"))
        }

        return sections
            .map { it.trim() }
            .filter { it.length > 10 }
            .map { parse(it, customRules, templates) }
    }

    private val passwordWordPattern = Regex(
        "(?<![\\u0600-\\u06FFa-zA-Z])رمز(?:(?![\\u0600-\\u06FFa-zA-Z])|پویا|دوم|اول|یکبار|ورود|تایید|بانکی|کارت|اینترنتی)"
    )

    private val nonPasswordOtpKeywords = listOf(
        "کد تایید", "کد ورود", "کد یکبار", "کد اعتبارسنجی",
        "otp", "verification code", "passcode", "auth code"
    )

    /**
     * Returns true for bank OTP / dynamic-password messages (e.g. any SMS containing the word "رمز"
     * such as "رمز 1776553", "رمز پویا", "رمز دوم", or verification codes without an account balance).
     * Word boundaries prevent false matches inside unrelated words like "قرمز", "هرمزگان", or "رمضان".
     */
    fun isPasswordOrOtpSms(smsText: String): Boolean {
        if (smsText.isBlank()) return false
        val normalized = NumberFormatUtils.toEnglishDigits(stripBidiControls(smsText).trim())
        if (passwordWordPattern.containsMatchIn(normalized)) {
            return true
        }
        val hasBalance = normalized.contains("مانده") || normalized.contains("موجودی")
        if (!hasBalance && nonPasswordOtpKeywords.any { normalized.contains(it, ignoreCase = true) }) {
            return true
        }
        return false
    }

    private val strictNonTransactionNoticeKeywords = listOf(
        // Loan installment due reminders (current & future months)
        "سررسید قسط", "سررسید تسهیلات", "سررسید اقساط", "سررسید چک",
        "یادآوری قسط", "یادآور قسط", "تاریخ قسط", "مبلغ قسط",
        "شماره تسهیلات", "قسط معوق", "اقساط معوق", "مهلت پرداخت",
        // SMS subscription / abonman renewal & opt-out notices
        "بسته پیامک", "بسته پیامکی", "آبونمان", "ابونمان",
        "تمدید بسته", "اشتراک پیامک", "سرویس پیامک",
        "به ازای هر حساب", "ازای هر حساب", "در صورت عدم تمایل",
        "لغو اشتراک", "تمدید خودکار", "مراجعه فرمایید", "مراجعه نمایید",
        // Future-tense / scheduled / warning deductions (not yet executed)
        "کسر خواهد شد", "برداشت خواهد شد", "واریز خواهد شد", "تمدید خواهد شد",
        "پرداخت خواهد شد", "مسدود خواهد شد",
        "کسر می گردد", "کسر میگردد", "برداشت می گردد", "برداشت میگردد",
        "کسر می شود", "کسر میشود", "برداشت می شود", "برداشت میشود",
        "نسبت به پرداخت", "نسبت به تکمیل موجودی", "اقدام فرمایید", "اقدام نمایید"
    )

    private val conditionalNoticeKeywords = listOf(
        "قسط تسهیلات", "تمدید اشتراک", "بسته اطلاع رسانی", "مشتری گرامی"
    )

    /**
     * Returns true for informational, reminder, or future-scheduled bank notices that are NOT
     * executed account transactions (e.g. loan installment due reminders "سررسید قسط تسهیلات",
     * SMS abonman renewal notices "بسته پیامک‌های با آبونمان ... کسر خواهد شد", etc.).
     */
    fun isNonTransactionNoticeSms(smsText: String): Boolean {
        if (smsText.isBlank()) return false
        val normalized = NumberFormatUtils.toEnglishDigits(stripBidiControls(smsText).trim())
            .replace("\u200C", " ") // ZWNJ -> space for resilient Persian phrase matching
            .replace(Regex("\\s+"), " ")

        if (strictNonTransactionNoticeKeywords.any { normalized.contains(it, ignoreCase = true) }) {
            return true
        }

        val hasExecutedBalance = normalized.contains("مانده") || normalized.contains("موجودی")
        val hasSignedAmount = normalized.contains(Regex("(?<![/\\d:])(?:\\d{1,3}(?:,\\d{3})+|\\d{4,})\\s*[+\\-](?!\\s*\\d)"))
        if (!hasExecutedBalance && !hasSignedAmount) {
            if (conditionalNoticeKeywords.any { normalized.contains(it, ignoreCase = true) }) {
                return true
            }
            if (normalized.contains("تمدید") && (normalized.contains("پیامک") || normalized.contains("شعب") || normalized.contains("بانکداری"))) {
                return true
            }
        }
        return false
    }

    /**
     * Unified check for any non-transaction SMS (OTP/password OR informational/reminder/future notice)
     * that must be excluded from imports, parsing, and financial recalculations.
     */
    fun isIgnoredNonTransactionSms(smsText: String): Boolean {
        return isPasswordOrOtpSms(smsText) || isNonTransactionNoticeSms(smsText)
    }

    private fun stripBidiControls(input: String): String {
        return input
            .replace(Regex("[\u200E\u200F\u202A-\u202E\u2066-\u2069\uFEFF]"), "")
            .replace(Regex("[\u2212\u2013\u2014]"), "-")
            .replace('\u064A', '\u06CC') // Arabic ي -> Persian ی
            .replace('\u0649', '\u06CC') // Arabic ى -> Persian ی
            .replace('\u0643', '\u06A9') // Arabic ك -> Persian ک
    }

    private fun findBestMatchingTemplate(
        normalized: String,
        detectedBank: String,
        detectedCard: String,
        templates: List<BankSmsTemplate>
    ): BankSmsTemplate? {
        if (templates.isEmpty()) return null

        val smsSignature = extractFormatSignature(normalized)
        var bestTemplate: BankSmsTemplate? = null
        var bestScore = 0

        for (tmpl in templates) {
            var score = 0
            val cleanId = stripBidiControls(NumberFormatUtils.toEnglishDigits(tmpl.cardIdentifier)).trim()
            if (cleanId.isNotBlank() && (normalized.contains(cleanId) || detectedCard == cleanId)) {
                score += 100
            }
            if (detectedBank != "نامشخص" && tmpl.bankName == detectedBank) {
                score += 80
            } else if (tmpl.bankName.isNotBlank() && normalized.contains(NumberFormatUtils.toEnglishDigits(tmpl.bankName))) {
                score += 75
            }

            if (tmpl.sampleSms.isNotBlank()) {
                val tmplSignature = extractFormatSignature(
                    stripBidiControls(NumberFormatUtils.toEnglishDigits(tmpl.sampleSms))
                )
                score += signatureSimilarityScore(smsSignature, tmplSignature)
            }

            if (score > bestScore && score >= 55) {
                bestScore = score
                bestTemplate = tmpl
            }
        }
        return bestTemplate
    }

    private data class FormatSignature(
        val startsWithAccountPrefix: Boolean,
        val startsWith3003: Boolean,
        val startsWithStandaloneDigits: Boolean,
        val hasBalanceWithColon: Boolean,
        val hasBalanceWithoutColon: Boolean,
        val hasTrailingSign: Boolean,
        val hasFullYearDate: Boolean,
        val hasTwoDigitYearDate: Boolean,
        val hasMonthDayOnlyDate: Boolean,
        val lineCount: Int
    )

    private fun extractFormatSignature(normalized: String): FormatSignature {
        val lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
        val firstLine = lines.firstOrNull() ?: ""
        return FormatSignature(
            startsWithAccountPrefix = firstLine.startsWith("حساب"),
            startsWith3003 = firstLine.matches(Regex("^3003\\d{6,12}$")),
            startsWithStandaloneDigits = firstLine.matches(Regex("^\\d{7,16}$")),
            hasBalanceWithColon = normalized.contains(Regex("(?:مانده|موجودی)\\s*:")),
            hasBalanceWithoutColon = normalized.contains(Regex("(?:مانده|موجودی)\\d")),
            hasTrailingSign = normalized.contains(Regex("\\d[+\\-](?!\\d)")),
            hasFullYearDate = normalized.contains(Regex("1[34]\\d{2}([/-])\\d{1,2}\\1\\d{1,2}(?![\\d:])")),
            hasTwoDigitYearDate = normalized.contains(Regex("(?<![/\\d.])\\d{2}([/-])(1[0-2]|0?[1-9])\\1(3[01]|[12]\\d|0?[1-9])(?![\\d.:])")),
            hasMonthDayOnlyDate = normalized.contains(Regex("(?<![/\\d.])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])\\s*[- ]\\s*([01]?\\d|2[0-3]):([0-5]\\d)")),
            lineCount = lines.size
        )
    }

    private fun signatureSimilarityScore(a: FormatSignature, b: FormatSignature): Int {
        var score = 0
        if (a.startsWith3003 && b.startsWith3003) score += 60
        else if (a.startsWithStandaloneDigits && b.startsWithStandaloneDigits) score += 30
        if (a.startsWithAccountPrefix && b.startsWithAccountPrefix) score += 25
        if (a.hasBalanceWithColon && b.hasBalanceWithColon) score += 20
        if (a.hasBalanceWithoutColon && b.hasBalanceWithoutColon) score += 20
        if (a.hasTrailingSign && b.hasTrailingSign) score += 15
        if (a.hasFullYearDate && b.hasFullYearDate) score += 20
        if (a.hasTwoDigitYearDate && b.hasTwoDigitYearDate) score += 35
        if (a.hasMonthDayOnlyDate && b.hasMonthDayOnlyDate) score += 35
        if (a.lineCount == b.lineCount && a.lineCount > 1) score += 10
        return score
    }

    private fun detectBankName(originalText: String, normalized: String, detectedCard: String): String {
        for ((bank, keywords) in knownBanks) {
            for (kw in keywords) {
                if (originalText.contains(kw, ignoreCase = true) || normalized.contains(kw, ignoreCase = true)) {
                    return bank
                }
            }
        }

        val lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
        val firstLine = lines.firstOrNull() ?: ""

        // Bank Mehr Iran (بانک مهر) format:
        // 300361963447 / 1,150,000- / 1405/8/24-17:38 / مانده:5,690,168
        if (firstLine.matches(Regex("^3003\\d{6,12}$")) ||
            (firstLine.matches(Regex("^\\d{10,14}$")) && normalized.contains("مانده:") &&
                normalized.contains(Regex("1[34]\\d{2}/\\d{1,2}/\\d{1,2}")))
        ) {
            return "بانک مهر"
        }

        // Bank Mellat (بانک ملت) account format:
        // حساب1256573706 / واریز14,625 / مانده4,071,016 / 05/08/20-08:43
        val hasGluedAccount = lines.any { it.matches(Regex("^حساب\\d{6,14}$")) }
        val hasTwoDigitDate = normalized.contains(Regex("(?<![/\\d.])\\d{2}([/-])(1[0-2]|0?[1-9])\\1(3[01]|[12]\\d|0?[1-9])(?![\\d.:])"))
        val hasMonthDayOnly = !hasTwoDigitDate &&
            !normalized.contains(Regex("1[34]\\d{2}([/-])\\d{1,2}\\1\\d{1,2}(?![\\d:])")) &&
            normalized.contains(Regex("(?<![/\\d.])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])\\s*[- ]\\s*([01]?\\d|2[0-3]):([0-5]\\d)"))

        if (hasGluedAccount && hasTwoDigitDate) {
            return "بانک ملت"
        }

        // Bank Refah (بانک رفاه) account format:
        // حساب70832304 / پایا3,268,000+ / مانده6,478,153 / 08/24-13:14
        // حساب391778596 / خرید10,000,000- / مانده28,172,627 / 09/04-22:10
        if (hasGluedAccount && (hasMonthDayOnly || normalized.contains(Regex("(?:پایا|ساتنا|انتقال|برداشت|واریز|خرید|کارت)[\\d,]+[+\\-]")))) {
            return "بانک رفاه"
        }

        // Card BIN prefixes
        if (detectedCard.startsWith("603770")) return "بانک کشاورزی"
        if (detectedCard.startsWith("6037")) return "بانک ملی"
        if (detectedCard.startsWith("6104")) return "بانک ملت"
        if (detectedCard.startsWith("6063")) return "بانک مهر"
        if (detectedCard.startsWith("5894")) return "بانک رفاه"
        if (detectedCard.startsWith("6219")) return "بانک سامان"
        if (detectedCard.startsWith("5022")) return "بانک پاسارگاد"
        if (detectedCard.startsWith("5859")) return "بانک تجارت"
        if (detectedCard.startsWith("5892")) return "بانک سپه"
        if (detectedCard.startsWith("6273")) return "بانک سپه"

        return "نامشخص"
    }

    private fun detectCardNumber(text: String): String {
        // 1. Masked card patterns first (e.g. 6037***5678 or ***5678)
        val maskedMatch = Regex("(?:\\b\\d{4,6})?[*xX]{2,}\\s*(\\d{4})").find(text)
        if (maskedMatch != null) {
            return maskedMatch.groupValues[1]
        }

        // 2. Explicit account/card prefixes keeping FULL account number (e.g. حساب1256573706, حساب70832304, حساب391778596)
        // Prioritize account prefixes first so Bank Refah "کارت78,035,500-" amount lines are never mistaken for card numbers.
        val accountPrefixMatch = Regex("(?:شماره\\s*حساب|حساب)\\s*[:\\-]?\\s*([\\d.]{4,20})(?![,\\d])(?!\\s*[+\\-])").find(text)
        if (accountPrefixMatch != null) {
            return accountPrefixMatch.groupValues[1].trim()
        }
        val cardPrefixMatch = Regex("(?:شماره\\s*کارت|کارت)\\s*[:\\-]?\\s*([\\d.]{4,20})(?![,\\d])(?!\\s*[+\\-])(?!\\s*(?:ریال|تومان|تومن))").find(text)
        if (cardPrefixMatch != null) {
            return cardPrefixMatch.groupValues[1].trim()
        }

        // 3. Standalone account or card number on its own line (e.g. 300361963447 or 300354736321)
        val isolatedAccountMatch = Regex("(?m)^\\s*(\\d{6,16})\\s*$").find(text)
        if (isolatedAccountMatch != null) {
            return isolatedAccountMatch.groupValues[1].trim()
        }

        // 4. First line if purely digits
        val firstLine = text.lines().firstOrNull()?.trim() ?: ""
        if (firstLine.matches(Regex("^\\d{4,16}$"))) {
            return firstLine
        }

        // 5. Generic از/به followed by card/account digits
        val fallbackPatterns = listOf(
            Regex("(?:از|به)\\s*[:\\-]?\\s*(\\d{4,16})"),
            Regex("\\b(\\d{4,16})\\s*(?=مانده|موجودی|تاریخ|ساعت)")
        )
        for (pattern in fallbackPatterns) {
            val match = pattern.find(text)
            if (match != null) {
                return match.groupValues[1].trim()
            }
        }
        return "کارت اصلی"
    }

    private fun sanitizeTextForSignAndAmount(text: String): String {
        return text
            .lines()
            .filterNot { Regex("^\\s*(?:مانده|موجودی|موجودى)(?:\\s|[:\\-\\d]|$)").containsMatchIn(it) }
            .joinToString("\n")
            .replace(Regex("(?:مانده|موجودی|موجودى)\\s*[:\\-]?\\s*[\\d,]+(?:\\s*(?:ریال|تومان|تومن))?"), " ")
            // Strip 16-digit / masked card patterns with dashes or asterisks (e.g. 6037-9918-****-1234)
            .replace(Regex("\\b\\d{4}[\\s\\-][*xX\\d]{4}[\\s\\-][*xX\\d]{4}[\\s\\-]\\d{4}\\b"), " ")
            .replace(Regex("(?:\\b\\d{4,6})?[*xX]{2,}\\s*\\d{4}\\b"), " ")
            // Strip account, tracking, reference, terminal, branch, and phone identifiers
            .replace(
                Regex("(?:شماره\\s*حساب|شماره\\s*کارت|شماره\\s*پیگیری|کد\\s*پیگیری|شماره\\s*مرجع|حساب|پیگیری|رهگیری|ارجاع|مرجع|سند|شعبه|ترمینال|پایانه|پذیرنده|تلفن)\\s*[:\\-]?\\s*[\\d.*xX-]+"),
                " "
            )
            // Strip card numbers after "کارت" ONLY when not a comma-formatted/signed amount (e.g. preserve Bank Refah "کارت78,035,500-")
            .replace(
                Regex("کارت\\s*[:\\-]?\\s*[\\d*xX](?:[\\d.*xX\\-]*[\\d*xX])?(?![\\d,+\\-])(?!\\s*[+\\-])(?!\\s*(?:ریال|تومان|تومن))"),
                " "
            )
            // Strip Shamsi dates and date-time tokens (including Bank Refah MM/DD-HH:mm)
            .replace(Regex("1[34]\\d{2}([/-])\\d{1,2}\\1\\d{1,2}(?:\\s*[- ]\\s*\\d{1,2}:\\d{2})?"), " ")
            .replace(Regex("(?<![/\\d.])\\d{2}([/-])(1[0-2]|0?[1-9])\\1(3[01]|[12]\\d|0?[1-9])(?:\\s*[- ]\\s*\\d{1,2}:\\d{2})?"), " ")
            .replace(Regex("(?<![/\\d.])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])\\s*[- ]\\s*\\d{1,2}:\\d{2}"), " ")
    }

    private fun detectIsDeposit(text: String, matchedTemplate: BankSmsTemplate? = null): Boolean {
        // Remove date-time, balance, card, account, and tracking tokens so "-" never causes false withdrawals
        val textWithoutDatesAndBalances = sanitizeTextForSignAndAmount(text)

        // 1. Strict rule: trailing or leading + (Deposit) and - (Withdrawal) on amounts, even glued to Persian text (e.g., پایا3,268,000+)
        val amountMinus = Regex("(?<![/\\d:])(?:\\d{1,3}(?:,\\d{3})+|\\d{3,})\\s*\\-(?!\\s*\\d)|(?<![/\\d:])\\-\\s*(?:\\d{1,3}(?:,\\d{3})+|\\d{3,})(?![/\\d:])").find(textWithoutDatesAndBalances)
        val amountPlus = Regex("(?<![/\\d:])(?:\\d{1,3}(?:,\\d{3})+|\\d{3,})\\s*\\+(?!\\s*\\d)|(?<![/\\d:])\\+\\s*(?:\\d{1,3}(?:,\\d{3})+|\\d{3,})(?![/\\d:])").find(textWithoutDatesAndBalances)

        if (amountMinus != null && amountPlus == null) {
            return false // Withdrawal
        }
        if (amountPlus != null && amountMinus == null) {
            return true // Deposit
        }

        // 2. Explicit keywords
        val depositWords = listOf(
            "واریز", "واریز به", "سود سپرده", "حقوق", "انتقال به کارت شما",
            "انتقال به حساب شما", "دریافت وجه", "شارژ حساب", "واریز پایا", "واریز ساتنا",
            "deposit"
        )
        val withdrawalWords = listOf(
            "برداشت", "برداشت از", "خرید", "خرید اینترنتی", "انتقال از",
            "کارت به کارت به", "پرداخت قبض", "کسر", "withdrawal"
        )

        val hasDeposit = depositWords.any { text.contains(it, ignoreCase = true) }
        val hasWithdrawal = withdrawalWords.any { text.contains(it, ignoreCase = true) }

        return when {
            hasDeposit && !hasWithdrawal -> true
            hasWithdrawal && !hasDeposit -> false
            matchedTemplate?.typePattern == "KEYWORD_DEPOSIT" -> true
            matchedTemplate?.typePattern == "KEYWORD_WITHDRAWAL" -> false
            else -> false
        }
    }

    private fun detectAmount(text: String, detectedCard: String = ""): Long? {
        // Exclude balance, masked card, account, tracking, and date expressions so non-amount numbers never inflate sums
        val textCleanedForAmounts = sanitizeTextForSignAndAmount(text)

        val amountPatterns = listOf(
            // 1. Amount with trailing sign (e.g., 1,150,000- or پایا3,268,000+)
            Regex("(?<![/\\d:])(\\d{1,3}(?:,\\d{3})+|\\d{4,})\\s*[+\\-](?!\\s*\\d)"),
            // 2. Amount with leading sign (e.g., -1,150,000 or +3,268,000)
            Regex("(?<![/\\d:])[+\\-]\\s*(\\d{1,3}(?:,\\d{3})+|\\d{4,})(?![/\\d:])"),
            // 3. Explicit "مبلغ" label (highest keyword priority)
            Regex("مبلغ\\s*[:\\-]?\\s*([\\d,]+)"),
            // 4. Explicit currency suffix (e.g., 450,000 ریال or 120,000 تومان)
            Regex("([\\d,]{3,})\\s*(?:ریال|تومان|تومن)"),
            // 5. Transaction verb directly followed by amount (e.g., واریز14,625 or برداشت: 450,000)
            Regex("(?:واریز|برداشت|کسر|پایا|ساتنا)\\s*[:\\-]?\\s*([\\d,]+)"),
            // 6. Comma-formatted standalone amount
            Regex("(\\d{1,3}(?:,\\d{3})+)"),
            // 7. Generic purchase/transfer keyword followed by number
            Regex("(?:خرید|انتقال)\\s*[:\\-]?\\s*([\\d,]+)")
        )

        val balanceRaw = detectBalance(text)
        val cleanCardDigits = detectedCard.replace(Regex("[^\\d]"), "")

        for (pattern in amountPatterns) {
            val matches = pattern.findAll(textCleanedForAmounts).toList()
            for (match in matches) {
                val numStr = match.groupValues[1].trim()
                val rawDigits = numStr.replace(",", "")
                val clean = rawDigits.toLongOrNull() ?: continue
                if (clean < 100L) continue
                // Guard against mistaking an account/card number for a transaction amount
                if (cleanCardDigits.length >= 6 && rawDigits == cleanCardDigits) continue
                if (!numStr.contains(",") && rawDigits.length >= 10 && rawDigits.startsWith("3003")) continue
                if (balanceRaw != null && clean == balanceRaw && matches.size > 1) continue
                return clean
            }
        }
        return null
    }

    private fun detectBalance(text: String): Long? {
        val balancePatterns = listOf(
            Regex("(?:مانده|موجودی|موجودى)\\s*[:\\-]?\\s*([\\d,]+)"),
            Regex("(?:مانده|موجودی|موجودى)[^\\d\\n]*([\\d,]{3,})")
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

    // Shared Shamsi date/time regex patterns
    // Priority 1: Full 4-digit Shamsi year with consistent separator (1405/8/24, 1403/08/21, 1405-08-23)
    private val fullDatePattern = Regex("(1[34]\\d{2})([/-])(1[0-2]|0?[1-9])\\2(3[01]|[12]\\d|0?[1-9])(?![\\d:])")

    // Priority 2: Month/Day + Time without year (Bank Refah format: 09/05-10:04, 09/01-19:25, 09/04-22:10, 08/24-13:14)
    // Negative lookbehind prevents matching the tail of a 3-part date like 05/08/20-08:43.
    private val monthDayWithTimePattern = Regex("(?<![/\\d.])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])\\s*[- ]\\s*([01]?\\d|2[0-3]):([0-5]\\d)(?!\\d)")

    // Priority 3: 2-digit Shamsi year with consistent separator (Bank Mellat format: 05/08/20-08:43)
    // Backreference \2 forbids mixed '/' and '-'; negative lookahead (?![\d.:]) forbids consuming HH:mm hours as a day.
    private val shortYearDatePattern = Regex("(?<![/\\d.])(\\d{2})([/-])(1[0-2]|0?[1-9])\\2(3[01]|[12]\\d|0?[1-9])(?![\\d.:])")

    // Priority 4: Month/Day standalone without inline time (09/05 on its own line)
    private val monthDayOnlyPattern = Regex("(?m)(?:^|[\\s:])(1[0-2]|0?[1-9])/(3[01]|[12]\\d|0?[1-9])(?=\\s*$)")

    private val timePattern = Regex("(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?!\\d)")

    /**
     * Returns true if the SMS text contains an explicit Shamsi date token (YYYY/MM/DD, YY/MM/DD, or MM/DD).
     */
    fun hasExplicitDate(smsText: String): Boolean {
        val normalized = NumberFormatUtils.toEnglishDigits(stripBidiControls(smsText).trim())
        return fullDatePattern.containsMatchIn(normalized) ||
            monthDayWithTimePattern.containsMatchIn(normalized) ||
            shortYearDatePattern.containsMatchIn(normalized) ||
            monthDayOnlyPattern.containsMatchIn(normalized)
    }

    private fun detectDateTime(
        text: String,
        fallbackTimestampMillis: Long = System.currentTimeMillis()
    ): Triple<String, String, Long> {
        val fullMatch = fullDatePattern.find(text)
        val monthDayWithTimeMatch = if (fullMatch == null) monthDayWithTimePattern.find(text) else null
        val shortMatch = if (fullMatch == null && monthDayWithTimeMatch == null) shortYearDatePattern.find(text) else null
        val monthDayOnlyMatch = if (fullMatch == null && monthDayWithTimeMatch == null && shortMatch == null) {
            monthDayOnlyPattern.find(text)
        } else {
            null
        }
        val timeMatch = timePattern.find(text)

        val fallbackJalali = JalaliCalendar.fromTimestamp(fallbackTimestampMillis)
        val systemCurrentJalaliYear = JalaliCalendar.now().year
        var shamsiDate = fallbackJalali.format()
        var timeString = JalaliCalendar.formatTime(fallbackTimestampMillis)
        var timestamp = fallbackTimestampMillis

        val year: Int?
        val month: Int?
        val day: Int?
        var extractedHour: Int? = null
        var extractedMinute: Int? = null

        when {
            fullMatch != null -> {
                year = fullMatch.groupValues[1].toInt()
                month = fullMatch.groupValues[3].toInt()
                day = fullMatch.groupValues[4].toInt()
            }
            monthDayWithTimeMatch != null -> {
                // Bank Refah MM/DD-HH:mm: automatically prepend current system Shamsi year (e.g. 1405)
                year = systemCurrentJalaliYear
                month = monthDayWithTimeMatch.groupValues[1].toInt()
                day = monthDayWithTimeMatch.groupValues[2].toInt()
                extractedHour = monthDayWithTimeMatch.groupValues[3].toInt()
                extractedMinute = monthDayWithTimeMatch.groupValues[4].toInt()
            }
            shortMatch != null -> {
                val yy = shortMatch.groupValues[1].toInt()
                year = if (yy in 80..99) 1300 + yy else 1400 + yy
                month = shortMatch.groupValues[3].toInt()
                day = shortMatch.groupValues[4].toInt()
            }
            monthDayOnlyMatch != null -> {
                year = systemCurrentJalaliYear
                month = monthDayOnlyMatch.groupValues[1].toInt()
                day = monthDayOnlyMatch.groupValues[2].toInt()
            }
            else -> {
                year = null
                month = null
                day = null
            }
        }

        if (year != null && month != null && day != null) {
            shamsiDate = String.format(Locale.US, "%04d/%02d/%02d", year, month, day)

            var hour = 12
            var minute = 0
            if (extractedHour != null && extractedMinute != null) {
                hour = extractedHour
                minute = extractedMinute
                timeString = String.format(Locale.US, "%02d:%02d", hour, minute)
            } else if (timeMatch != null) {
                hour = timeMatch.groupValues[1].toInt()
                minute = timeMatch.groupValues[2].toInt()
                timeString = String.format(Locale.US, "%02d:%02d", hour, minute)
            }

            try {
                val baseTime = JalaliCalendar.toTimestamp(year, month, day)
                timestamp = baseTime + (hour * 3600000L) + (minute * 60000L)
            } catch (e: Exception) {
                timestamp = fallbackTimestampMillis
            }
        } else if (timeMatch != null) {
            timeString = String.format(
                Locale.US,
                "%02d:%02d",
                timeMatch.groupValues[1].toInt(),
                timeMatch.groupValues[2].toInt()
            )
        }

        return Triple(shamsiDate, timeString, timestamp)
    }

    /**
     * Categorizes SMS into "درآمد", "هزینه", "خرید", "انتقال", or "سایر".
     */
    fun detectCategory(text: String, isDeposit: Boolean, customRules: List<CategoryRule>): String {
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

        // 2. If deposit via Paya/Satna/واریز (e.g. پایا3,268,000+), prioritize "درآمد" unless explicit outgoing transfer
        if (isDeposit && (lower.contains("واریز") || lower.contains("حقوق") || lower.contains("سود") || lower.contains("پایا") || lower.contains("ساتنا"))) {
            return "درآمد"
        }

        // 3. Check "انتقال" (Transfer)
        val transferKeywords = listOf(
            "انتقال وجه", "کارت به کارت", "پایا", "ساتنا", "پل",
            "حواله", "انتقال از", "انتقال به", "شبا", "انتقال"
        )
        if (transferKeywords.any { lower.contains(it) }) {
            return "انتقال"
        }

        // 4. Check "درآمد" (Income / Deposit)
        val incomeKeywords = listOf(
            "واریز", "حقوق", "سود سپرده", "پاداش", "سود",
            "واریز پایا", "واریز نقدی", "واریز حقوق", "انتقال به کارت شما", "دریافت وجه"
        )
        if (isDeposit || incomeKeywords.any { lower.contains(it) }) {
            return "درآمد"
        }

        // 5. Check "هزینه" (Expense / Withdrawal)
        val expenseKeywords = listOf(
            "برداشت", "قبض", "کارمزد", "قسط", "خودپرداز",
            "عوارض", "بیمه", "شارژ", "پرداخت قبض", "برداشت وجه", "کسر"
        )
        if (!isDeposit || expenseKeywords.any { lower.contains(it) }) {
            return "هزینه"
        }

        return "سایر"
    }

    private fun detectDescription(
        smsText: String,
        category: String,
        bankName: String,
        cardNumber: String,
        isDeposit: Boolean
    ): String {
        val buyMatch = Regex("خرید\\s*(?:از)?\\s*([^\n\r]+)").find(smsText)
        if (buyMatch != null) {
            val merchant = buyMatch.groupValues[1].take(35).trim()
            val engMerchant = NumberFormatUtils.toEnglishDigits(merchant)
            if (merchant.isNotBlank() &&
                !merchant.contains("مبلغ") &&
                !engMerchant.matches(Regex("^[\\d,]+\\s*[+\\-]?$"))
            ) {
                return "خرید: $merchant"
            }
        }

        val forMatch = Regex("بابت\\s*([^\n\r]+)").find(smsText)
        if (forMatch != null) {
            val reason = forMatch.groupValues[1].take(35).trim()
            if (reason.isNotBlank()) {
                return reason
            }
        }

        if (isDeposit && smsText.contains("پایا")) {
            return "واریز پایا - $bankName"
        }

        val engSms = NumberFormatUtils.toEnglishDigits(smsText)
        if (!isDeposit && Regex("کارت\\s*[\\d,]+\\s*-").containsMatchIn(engSms)) {
            return "برداشت کارتی - $bankName"
        }

        val transferMatch = Regex("(?:به|از)\\s*(?:حساب|کارت)?\\s*([^\n\r,:]+)").find(smsText)
        if (transferMatch != null) {
            val party = transferMatch.groupValues[1].take(30).trim()
            if (party.isNotBlank() && !party.matches(Regex("\\d+"))) {
                return "$category - $party"
            }
        }

        return when (category) {
            "خرید" -> "خرید فروشگاهی ($bankName)"
            "انتقال" -> "انتقال وجه ($bankName)"
            "درآمد" -> "واریز به حساب $bankName"
            "هزینه" -> "برداشت از حساب $bankName"
            else -> "تراکنش $bankName ($cardNumber)"
        }
    }
}
