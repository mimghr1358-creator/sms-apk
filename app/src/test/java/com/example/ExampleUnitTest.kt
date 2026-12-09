package com.example

import com.example.data.export.ExcelExporter
import com.example.data.model.Transaction
import com.example.data.parser.BankSmsParser
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testPersianDigitsAndCommaFormat() {
        val formatted = NumberFormatUtils.formatWithCommas(1250000L, toPersian = true)
        assertEquals("۱,۲۵۰,۰۰۰", formatted)

        val cleanNum = NumberFormatUtils.extractCleanNumber("مبلغ: ۱,۵۰۰,۰۰۰ ریال")
        assertEquals(1500000L, cleanNum)
    }

    @Test
    fun testJalaliDateConversion() {
        // Test Gregorian to Jalali (e.g. 2024-03-20 is around 1403-01-01)
        val jDate = JalaliCalendar.fromGregorian(2024, 3, 20)
        assertEquals(1403, jDate.year)
        assertEquals(1, jDate.month)
        assertEquals("فروردین", jDate.monthName)
    }

    @Test
    fun testBankSmsParserMellatPurchase() {
        val sms = """
            بانک ملت
            برداشت: 450,000 ریال
            از: 1234
            مانده: 12,350,000 ریال
            1403/08/21 - 18:30
            خرید از فروشگاه افق کوروش
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک ملت", parsed.bankName)
        assertEquals("1234", parsed.cardNumber)
        assertEquals("WITHDRAWAL", parsed.type)
        assertEquals(450000L, parsed.amountRials) // 450,000 Rials preserved exactly
        assertEquals(12350000L, parsed.balanceRials)
        assertFalse(parsed.isTomanConverted)
        assertEquals("خرید", parsed.category)
        assertTrue(parsed.description.contains("افق کوروش"))
    }

    @Test
    fun testBankSmsParserMelliDeposit() {
        val sms = """
            بانک ملی ایران
            واریز به حساب: 6037***5678
            مبلغ: 28,500,000 ریال
            مانده: 35,200,000 ریال
            1403/08/20 09:15
            واریز حقوق و دستمزد
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک ملی", parsed.bankName)
        assertEquals("5678", parsed.cardNumber)
        assertEquals("DEPOSIT", parsed.type)
        assertEquals(28500000L, parsed.amountRials)
        assertEquals(35200000L, parsed.balanceRials)
        assertEquals("درآمد", parsed.category)
    }

    @Test
    fun testBankSmsParserTransfer() {
        val sms = """
            بلوبانک
            مبلغ 120,000 تومان
            از حساب 9012
            انتقال به کارت علی
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بلوبانک", parsed.bankName)
        assertEquals(1200000L, parsed.amountRials) // 120,000 Tomans -> 1,200,000 Rials
        assertTrue(parsed.isTomanConverted)
        assertEquals("انتقال", parsed.category)
    }

    @Test
    fun testBankSmsParserFallbackToOther() {
        val sms = """
            بانک سامان
            کسر کارمزد سالانه سرویس
            مبلغ 15,000 تومان
            کارت 4433
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals(150000L, parsed.amountRials) // 15,000 Tomans -> 150,000 Rials
        assertTrue(parsed.isTomanConverted)
        // Since it has "کارمزد", it categorizes as هزینه
        assertTrue(parsed.category == "هزینه" || parsed.category == "سایر")
    }

    @Test
    fun testCsvExportFormat() {
        val txList = listOf(
            Transaction(
                id = 1L,
                bankName = "بانک ملت",
                cardNumber = "1234",
                type = "WITHDRAWAL",
                amount = 45000L,
                balance = 1200000L,
                category = "خرید",
                description = "خرید افق کوروش",
                timestamp = 1700000000000L,
                shamsiDate = "1403/08/21",
                timeString = "14:30",
                rawSms = "تست"
            )
        )

        val csv = ExcelExporter.generateCsvContent(txList)
        assertTrue(csv.contains("ردیف,شناسه,تاریخ شمسی"))
        assertTrue(csv.contains("مبلغ (ریال)"))
        assertTrue(csv.contains("بانک ملت"))
        assertTrue(csv.contains("خرید"))
        assertTrue(csv.contains("45000"))
    }

    @Test
    fun testUserBankMehrSms1() {
        val sms = """
            ${'\u202A'}300361963447${'\u202C'}
            1,150,000-
            1405/8/24-17:38
            مانده:5,690,168
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک مهر", parsed.bankName)
        assertEquals("300361963447", parsed.cardNumber)
        assertEquals("WITHDRAWAL", parsed.type)
        assertEquals(1150000L, parsed.originalAmount)
        assertEquals(1150000L, parsed.amountRials)
        assertEquals(5690168L, parsed.balanceRials)
        assertEquals("1405/08/24", parsed.shamsiDate)
        assertEquals("17:38", parsed.timeString)
        assertEquals("هزینه", parsed.category)
    }

    @Test
    fun testUserBankMehrSms2() {
        val sms = """
            300354736321
            2,000,000-
            1405/8/23-20:04
            مانده:51,946,011
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک مهر", parsed.bankName)
        assertEquals("300354736321", parsed.cardNumber)
        assertEquals("WITHDRAWAL", parsed.type)
        assertEquals(2000000L, parsed.originalAmount)
        assertEquals(2000000L, parsed.amountRials)
        assertEquals(51946011L, parsed.balanceRials)
        assertEquals("1405/08/23", parsed.shamsiDate)
        assertEquals("20:04", parsed.timeString)
    }

    @Test
    fun testUserBankMellatSms() {
        val sms = """
            حساب1256573706
            واریز14,625
            مانده4,071,016
            05/08/20-08:43
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک ملت", parsed.bankName)
        assertEquals("1256573706", parsed.cardNumber)
        assertEquals("DEPOSIT", parsed.type)
        assertEquals(14625L, parsed.originalAmount)
        assertEquals(14625L, parsed.amountRials)
        assertEquals(4071016L, parsed.balanceRials)
        assertEquals("1405/08/20", parsed.shamsiDate)
        assertEquals("08:43", parsed.timeString)
        assertEquals("درآمد", parsed.category)
    }

    @Test
    fun testUserBankRefahSms() {
        val sms = """
            حساب70832304
            پایا3,268,000+
            مانده6,478,153
            08/24-13:14
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک رفاه", parsed.bankName)
        assertEquals("70832304", parsed.cardNumber)
        assertEquals("DEPOSIT", parsed.type)
        assertEquals(3268000L, parsed.originalAmount)
        assertEquals(3268000L, parsed.amountRials)
        assertEquals(6478153L, parsed.balanceRials)
        assertTrue(parsed.shamsiDate.endsWith("/08/24"))
        assertEquals("13:14", parsed.timeString)
        assertEquals("درآمد", parsed.category)
    }

    @Test
    fun testTemplateMatchingPreservesDistinctAccountAndUnit() {
        val mehrTemplate = com.example.data.model.BankSmsTemplate(
            bankName = "بانک مهر",
            templateTitle = "الگوی اختصاصی بانک مهر",
            sampleSms = "300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168",
            cardIdentifier = "300361963447",
            typePattern = "SIGN_INDICATOR",
            defaultCategory = "هزینه",
            isRial = false
        )

        val secondAccountSms = """
            300354736321
            50,025,000-
            1405/8/21-14:27
            مانده:76,328,011
        """.trimIndent()

        val parsed = BankSmsParser.parse(secondAccountSms, templates = listOf(mehrTemplate))
        assertTrue(parsed.isValid)
        assertEquals("بانک مهر", parsed.bankName)
        assertEquals("300354736321", parsed.cardNumber)
        assertEquals("WITHDRAWAL", parsed.type)
        // Since template isRial = false (SMS in Tomans), values are converted ×10 to Rials
        assertEquals(500250000L, parsed.amountRials)
        assertEquals(763280110L, parsed.balanceRials)
        assertTrue(parsed.isTomanConverted)
        assertEquals("1405/08/21", parsed.shamsiDate)
        assertEquals("14:27", parsed.timeString)
    }

    @Test
    fun testJalaliNormalizeAndTimestamp() {
        assertEquals("1405/08/20", JalaliCalendar.normalizeShamsiDate("05/8/20"))
        assertEquals("1405/08/24", JalaliCalendar.normalizeShamsiDate("۱۴۰۵/۸/۲۴"))
        assertNull(JalaliCalendar.normalizeShamsiDate("1405/13/01"))

        val ts = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "17:38")
        assertNotNull(ts)
        assertTrue(ts!! > 0L)
    }

    @Test
    fun testAutoSmsFilteringAcceptsBankAndRejectsOtp() {
        val bankSms = """
            300361963447
            1,150,000-
            1405/8/24-17:38
            مانده:5,690,168
        """.trimIndent()
        val parsedBank = BankSmsParser.parse(bankSms)
        assertTrue(
            com.example.data.sms.SmsImportManager.isBankTransactionSms(
                bankSms,
                "9830009417",
                parsedBank
            )
        )

        val otpSms = "بانک ملت\nرمز پویا کارت شما: 458129\nمبلغ: 250,000 ریال"
        val parsedOtp = BankSmsParser.parse(otpSms)
        assertFalse(
            com.example.data.sms.SmsImportManager.isBankTransactionSms(
                otpSms,
                "MELLAT",
                parsedOtp
            )
        )

        val personalSms = "سلام، مبلغ 50,000 تومان رو فردا برام واریز کن"
        val parsedPersonal = BankSmsParser.parse(personalSms)
        assertFalse(
            com.example.data.sms.SmsImportManager.isBankTransactionSms(
                personalSms,
                "+989121234567",
                parsedPersonal
            )
        )
    }

    @Test
    fun testDuplicateSmsDetectionAndFallbackTimestamp() {
        val smsWithoutDate = """
            بانک ملت
            واریز14,625
            حساب1256573706
            مانده4,071,016
        """.trimIndent()
        val customTs = JalaliCalendar.parseShamsiToTimestamp("1405/08/19", "10:15")!!
        val parsed = BankSmsParser.parse(smsWithoutDate, fallbackTimestampMillis = customTs)
        assertEquals("1405/08/19", parsed.shamsiDate)
        assertEquals("10:15", parsed.timeString)
        assertEquals(customTs, parsed.timestamp)

        val existing = listOf(
            Transaction(
                id = 1L,
                bankName = parsed.bankName,
                cardNumber = parsed.cardNumber,
                type = parsed.type,
                amount = parsed.amountRials,
                balance = parsed.balanceRials,
                category = parsed.category,
                description = parsed.description,
                timestamp = parsed.timestamp,
                shamsiDate = parsed.shamsiDate,
                timeString = parsed.timeString,
                rawSms = smsWithoutDate
            )
        )
        assertTrue(com.example.data.sms.SmsImportManager.isDuplicateTransaction(existing, parsed))
    }

    @Test
    fun testTodayChartAggregatorSummaryAndHourlyBuckets() {
        val targetDate = JalaliCalendar.JalaliDate(1405, 8, 24)
        val todayMorningTs = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "09:15")!!
        val todayEvening1Ts = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "17:38")!!
        val todayEvening2Ts = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "18:05")!!
        val yesterdayTs = JalaliCalendar.parseShamsiToTimestamp("1405/08/23", "11:00")!!

        val transactions = listOf(
            Transaction(
                id = 1L,
                bankName = "بانک ملت",
                cardNumber = "1256573706",
                type = "DEPOSIT",
                amount = 500_000L,
                balance = 4_000_000L,
                category = "درآمد",
                description = "واریز صبح",
                timestamp = todayMorningTs,
                shamsiDate = "1405/08/24",
                timeString = "09:15",
                rawSms = ""
            ),
            Transaction(
                id = 2L,
                bankName = "بانک مهر",
                cardNumber = "300361963447",
                type = "WITHDRAWAL",
                amount = 150_000L,
                balance = 3_850_000L,
                category = "خرید",
                description = "خرید عصر",
                timestamp = todayEvening1Ts,
                shamsiDate = "1405/08/24",
                timeString = "۱۷:۳۸",
                rawSms = ""
            ),
            Transaction(
                id = 3L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "WITHDRAWAL",
                amount = 50_000L,
                balance = 3_800_000L,
                category = "هزینه",
                description = "پرداخت عصر",
                timestamp = todayEvening2Ts,
                shamsiDate = "1405/08/24",
                timeString = "18:05",
                rawSms = ""
            ),
            Transaction(
                id = 4L,
                bankName = "بانک ملت",
                cardNumber = "1256573706",
                type = "DEPOSIT",
                amount = 999_000L,
                balance = 3_500_000L,
                category = "درآمد",
                description = "تراکنش دیروز",
                timestamp = yesterdayTs,
                shamsiDate = "1405/08/23",
                timeString = "11:00",
                rawSms = ""
            )
        )

        val summary = com.example.data.model.TodayChartAggregator.buildTodaySummary(
            transactions = transactions,
            targetJalali = targetDate
        )

        assertEquals("1405/08/24", summary.shamsiDate)
        assertEquals(500_000L, summary.income)
        assertEquals(200_000L, summary.expense)
        assertEquals(300_000L, summary.net)
        assertEquals(3, summary.transactionCount)
        assertEquals(6, summary.hourlyBuckets.size)

        // Bucket 2 covers 08:00..12:00
        val bucket0812 = summary.hourlyBuckets[2]
        assertEquals(500_000L, bucket0812.income)
        assertEquals(0L, bucket0812.expense)
        assertEquals(1, bucket0812.count)

        // Bucket 4 covers 16:00..20:00 (handles Persian digits "۱۷:۳۸" and English "18:05")
        val bucket1620 = summary.hourlyBuckets[4]
        assertEquals(0L, bucket1620.income)
        assertEquals(200_000L, bucket1620.expense)
        assertEquals(2, bucket1620.count)
    }

    @Test
    fun testGitHubRepoSlugNormalization() {
        val mgr = com.example.data.update.GitHubUpdateManager
        assertEquals("octocat/bank-sms", mgr.normalizeRepoSlug("octocat/bank-sms"))
        assertEquals("octocat/bank-sms", mgr.normalizeRepoSlug("https://github.com/octocat/bank-sms.git"))
        assertEquals("octocat/bank-sms", mgr.normalizeRepoSlug("github.com/octocat/bank-sms/releases"))
        assertEquals("", mgr.normalizeRepoSlug("only-owner"))
        assertEquals("", mgr.normalizeRepoSlug("   "))
    }

    @Test
    fun testGitHubReleaseVersionParsingAndComparison() {
        val mgr = com.example.data.update.GitHubUpdateManager

        assertEquals(
            108,
            mgr.parseRemoteVersionCode(
                tagName = "v1.2.8",
                releaseName = "نسخه 1.2.8",
                body = "- **Version Code**: 108\n- **Version Name**: 1.2.8"
            )
        )
        assertEquals(
            112,
            mgr.parseRemoteVersionCode(
                tagName = "debug-apk-build-12-1",
                releaseName = null,
                body = null
            )
        )

        val mockReleaseJson = """
            {
              "tag_name": "v1.2.5",
              "name": "نسخه 1.2.5 (Build #5)",
              "html_url": "https://github.com/user/bank-sms/releases/tag/v1.2.5",
              "body": "### بروزرسانی\n- **Version Name**: 1.2.5\n- **Version Code**: 105",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/user/bank-sms/releases/download/v1.2.5/checksums.txt"
                },
                {
                  "name": "bank-sms-v1.2.5.apk",
                  "browser_download_url": "https://github.com/user/bank-sms/releases/download/v1.2.5/bank-sms-v1.2.5.apk"
                }
              ]
            }
        """.trimIndent()

        val available = mgr.parseLatestReleaseJson(
            jsonBody = mockReleaseJson,
            currentVersionCode = 103,
            currentVersionName = "1.2.3"
        )
        assertTrue(available is com.example.data.update.AppUpdateState.UpdateAvailable)
        val updateInfo = available as com.example.data.update.AppUpdateState.UpdateAvailable
        assertEquals("1.2.5", updateInfo.latestVersionName)
        assertEquals(105, updateInfo.latestVersionCode)
        assertTrue(updateInfo.downloadUrl.endsWith("bank-sms-v1.2.5.apk"))

        val upToDate = mgr.parseLatestReleaseJson(
            jsonBody = mockReleaseJson,
            currentVersionCode = 105,
            currentVersionName = "1.2.5"
        )
        assertTrue(upToDate is com.example.data.update.AppUpdateState.UpToDate)
    }

    @Test
    fun testGitHubReleaseSigningSha256Compatibility() {
        val mgr = com.example.data.update.GitHubUpdateManager
        val persistentSha = "B1:89:18:93:4E:DB:20:DC:AF:75:B5:E6:24:E7:86:BD:3C:59:C1:6D:1C:5B:CF:3F:E0:42:C5:09:64:AD:C4:C3"
        val differentSha = "AA:BB:CC:DD:4E:DB:20:DC:AF:75:B5:E6:24:E7:86:BD:3C:59:C1:6D:1C:5B:CF:3F:E0:42:C5:09:64:AD:C4:C3"

        val releaseJson = """
            {
              "tag_name": "v1.3.7",
              "name": "نسخه 1.3.7 (Build #7)",
              "html_url": "https://github.com/user/bank-sms/releases/tag/v1.3.7",
              "body": "### بروزرسانی\n- **Version Name**: 1.3.7\n- **Version Code**: 1071\n- **Signing SHA-256**: $persistentSha",
              "assets": [
                {
                  "name": "bank-sms-v1.3.7.apk",
                  "browser_download_url": "https://github.com/user/bank-sms/releases/download/v1.3.7/bank-sms-v1.3.7.apk"
                }
              ]
            }
        """.trimIndent()

        val compatibleState = mgr.parseLatestReleaseJson(
            jsonBody = releaseJson,
            currentVersionCode = 1061,
            currentVersionName = "1.3.6",
            installedSigningSha256 = persistentSha.lowercase()
        ) as com.example.data.update.AppUpdateState.UpdateAvailable
        assertEquals(1071, compatibleState.latestVersionCode)
        assertEquals(persistentSha, compatibleState.remoteSigningSha256)
        assertEquals(true, compatibleState.isSignatureCompatible)

        val incompatibleState = mgr.parseLatestReleaseJson(
            jsonBody = releaseJson,
            currentVersionCode = 105,
            currentVersionName = "1.2.5",
            installedSigningSha256 = differentSha
        ) as com.example.data.update.AppUpdateState.UpdateAvailable
        assertEquals(false, incompatibleState.isSignatureCompatible)
    }

    @Test
    fun testRialCurrencyMigratorRecoversExactRialsAndPreservesAlreadyRial() {
        val migrator = com.example.data.db.RialCurrencyMigrator

        // Case 1: Legacy truncated Toman record (14,625 Rials was truncated to 1,462 Tomans)
        val legacyTruncatedTx = Transaction(
            id = 1L,
            bankName = "بانک ملت",
            cardNumber = "1256573706",
            type = "DEPOSIT",
            amount = 1462L,
            balance = 407101L,
            category = "درآمد",
            description = "واریز",
            timestamp = 1700000000000L,
            shamsiDate = "1405/08/20",
            timeString = "08:43",
            rawSms = "حساب1256573706\nواریز14,625\nمانده4,071,016\n05/08/20-08:43"
        )
        val migrated1 = migrator.convertLegacyTransactionToRial(legacyTruncatedTx)
        assertEquals(14625L, migrated1.amount)
        assertEquals(4071016L, migrated1.balance)

        // Case 2: Record already saved in Rials (should NOT be inflated ×10)
        val alreadyRialTx = Transaction(
            id = 2L,
            bankName = "بانک مهر",
            cardNumber = "300361963447",
            type = "WITHDRAWAL",
            amount = 1150000L,
            balance = 5690168L,
            category = "هزینه",
            description = "برداشت",
            timestamp = 1700000001000L,
            shamsiDate = "1405/08/24",
            timeString = "17:38",
            rawSms = "300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168"
        )
        val migrated2 = migrator.convertLegacyTransactionToRial(alreadyRialTx)
        assertEquals(1150000L, migrated2.amount)
        assertEquals(5690168L, migrated2.balance)

        // Case 3: Manual record with no rawSms (converted ×10 to Rials)
        val manualTx = Transaction(
            id = 3L,
            bankName = "بانک ملی",
            cardNumber = "5678",
            type = "WITHDRAWAL",
            amount = 250000L,
            balance = 1000000L,
            category = "خرید",
            description = "خرید دستی",
            timestamp = 1700000002000L,
            shamsiDate = "1405/08/24",
            timeString = "19:00",
            rawSms = ""
        )
        val migrated3 = migrator.convertLegacyTransactionToRial(manualTx)
        assertEquals(2500000L, migrated3.amount)
        assertEquals(10000000L, migrated3.balance)

        // Case 4: Card balance synced to exact migrated transaction balance (407,101 -> 4,071,016)
        val legacyCard = com.example.data.model.BankCard(
            id = 1L,
            bankName = "بانک ملت",
            cardNumber = "1256573706",
            cardTitle = "حساب بانک ملت",
            colorHex = "#B91C1C",
            currentBalance = 407101L
        )
        val migratedCard = migrator.convertLegacyCardToRial(legacyCard, listOf(migrated1, migrated2, migrated3))
        assertEquals(4071016L, migratedCard.currentBalance)
    }

    @Test
    fun testDepositWithBalanceDashNotMisclassifiedAsExpense() {
        val sms = """
            بانک ملت
            واریز به حساب 1256573706
            مبلغ: 3,500,000 ریال
            مانده - 12,450,000
            1405/08/24-11:20
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("DEPOSIT", parsed.type)
        assertEquals(3500000L, parsed.amountRials)
        assertEquals(12450000L, parsed.balanceRials)
    }

    @Test
    fun testBankSmsParserIgnoresMaskedCardDashesAndPrioritizesMablagh() {
        val depositWithDashedCard = """
            بانک صادرات
            واریز به کارت 6037-6915-****-1234
            مبلغ: 2,400,000 ریال
            مانده: 9,850,000 ریال
            پیگیری: 884512
            1405/08/24-14:15
        """.trimIndent()

        val parsedDeposit = BankSmsParser.parse(depositWithDashedCard)
        assertTrue(parsedDeposit.isValid)
        assertEquals("DEPOSIT", parsedDeposit.type)
        assertEquals(2400000L, parsedDeposit.amountRials)
        assertEquals(9850000L, parsedDeposit.balanceRials)

        val withdrawalWithTerminalCode = """
            بانک سپه
            خرید 987654
            کارت: 5892-1012-****-4455
            مبلغ: 750,000 ریال
            مانده: 4,250,000 ریال
            1405/08/24-16:40
        """.trimIndent()

        val parsedWithdrawal = BankSmsParser.parse(withdrawalWithTerminalCode)
        assertTrue(parsedWithdrawal.isValid)
        assertEquals("WITHDRAWAL", parsedWithdrawal.type)
        assertEquals(750000L, parsedWithdrawal.amountRials)
        assertEquals(4250000L, parsedWithdrawal.balanceRials)
    }

    @Test
    fun testFinancialRecalculatorFixesMisclassifiedAndDuplicatesInRials() {
        val smsWithdrawal = "300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168"
        val smsDeposit = "حساب1256573706\nواریز14,625\nمانده4,071,016\n05/08/20-08:43"

        val corruptedList = listOf(
            // Legacy Toman truncated withdrawal
            Transaction(
                id = 1L,
                bankName = "بانک مهر",
                cardNumber = "300361963447",
                type = "WITHDRAWAL",
                amount = 115000L,
                balance = 569016L,
                category = "هزینه",
                description = "برداشت",
                timestamp = 1700000001000L,
                shamsiDate = "1405/08/24",
                timeString = "17:38",
                rawSms = smsWithdrawal
            ),
            // Exact duplicate of id=1 that was double-counting expenses
            Transaction(
                id = 2L,
                bankName = "بانک مهر",
                cardNumber = "300361963447",
                type = "WITHDRAWAL",
                amount = 1150000L,
                balance = 5690168L,
                category = "هزینه",
                description = "برداشت",
                timestamp = 1700000001000L,
                shamsiDate = "1405/08/24",
                timeString = "17:38",
                rawSms = smsWithdrawal
            ),
            // Deposit misclassified as WITHDRAWAL + truncated amount
            Transaction(
                id = 3L,
                bankName = "بانک ملت",
                cardNumber = "1256573706",
                type = "WITHDRAWAL",
                amount = 1462L,
                balance = 407101L,
                category = "هزینه",
                description = "واریز",
                timestamp = 1700000002000L,
                shamsiDate = "1405/08/20",
                timeString = "08:43",
                rawSms = smsDeposit
            )
        )

        val plan = com.example.data.db.FinancialRecalculator.reconcileTransactionsInRials(corruptedList)
        assertEquals(2, plan.keptTransactions.size)
        assertEquals(listOf(2L), plan.duplicateIdsToDelete)

        val totalIncome = plan.keptTransactions.filter { it.isDeposit }.sumOf { it.amount }
        val totalExpense = plan.keptTransactions.filter { !it.isDeposit }.sumOf { it.amount }
        assertEquals(14625L, totalIncome)
        assertEquals(1150000L, totalExpense)
    }

    @Test
    fun testGitHubReleaseRejectsIncompleteStarterApkAsset() {
        val mgr = com.example.data.update.GitHubUpdateManager
        val incompleteJson = """
            {
              "tag_name": "v1.3.15",
              "name": "نسخه 1.3.15 (Build #15)",
              "html_url": "https://github.com/user/bank-sms/releases/tag/v1.3.15",
              "body": "- **Version Name**: 1.3.15\n- **Version Code**: 1151",
              "assets": [
                {
                  "name": "bank-sms-v1.3.15.apk",
                  "browser_download_url": "https://github.com/user/bank-sms/releases/download/v1.3.15/bank-sms-v1.3.15.apk",
                  "size": 0,
                  "state": "starter"
                }
              ]
            }
        """.trimIndent()

        val result = mgr.parseLatestReleaseJson(
            jsonBody = incompleteJson,
            currentVersionCode = 1101,
            currentVersionName = "1.3.10"
        )
        assertTrue(result is com.example.data.update.AppUpdateState.Error)
    }

    @Test
    fun testBankRefahAccount70832304And391778596DateTimeAndCardAmount() {
        val currentYear = JalaliCalendar.now().year

        // Sample 1: Account 70832304 with کارت78,035,500- and 09/01-19:25
        val smsCardWithdrawal = """
            بانک رفاه
            حساب70832304
            کارت78,035,500-
            مانده474,549,399
            09/01-19:25
        """.trimIndent()
        val parsed1 = BankSmsParser.parse(smsCardWithdrawal)
        assertTrue(parsed1.isValid)
        assertEquals("بانک رفاه", parsed1.bankName)
        assertEquals("70832304", parsed1.cardNumber)
        assertEquals("WITHDRAWAL", parsed1.type)
        assertEquals(78_035_500L, parsed1.amountRials)
        assertEquals(474_549_399L, parsed1.balanceRials)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/01", currentYear), parsed1.shamsiDate)
        assertEquals("19:25", parsed1.timeString)
        assertEquals(
            JalaliCalendar.parseShamsiToTimestamp(String.format(java.util.Locale.US, "%04d/09/01", currentYear), "19:25"),
            parsed1.timestamp
        )

        // Sample 2: Account 391778596 with خرید10,000,000- and 09/04-22:10
        val smsPurchase = """
            بانک رفاه
            حساب391778596
            خرید10,000,000-
            مانده28,172,627
            09/04-22:10
        """.trimIndent()
        val parsed2 = BankSmsParser.parse(smsPurchase)
        assertTrue(parsed2.isValid)
        assertEquals("بانک رفاه", parsed2.bankName)
        assertEquals("391778596", parsed2.cardNumber)
        assertEquals("WITHDRAWAL", parsed2.type)
        assertEquals(10_000_000L, parsed2.amountRials)
        assertEquals(28_172_627L, parsed2.balanceRials)
        assertEquals("خرید", parsed2.category)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/04", currentYear), parsed2.shamsiDate)
        assertEquals("22:10", parsed2.timeString)
        assertEquals(
            JalaliCalendar.parseShamsiToTimestamp(String.format(java.util.Locale.US, "%04d/09/04", currentYear), "22:10"),
            parsed2.timestamp
        )

        // Sample 3: Account 70832304 with پایا2,935,000+ and 09/05-10:04
        val smsPayaDeposit = """
            بانک رفاه
            حساب70832304
            پایا2,935,000+
            مانده417,455,899
            09/05-10:04
        """.trimIndent()
        val parsed3 = BankSmsParser.parse(smsPayaDeposit)
        assertTrue(parsed3.isValid)
        assertEquals("بانک رفاه", parsed3.bankName)
        assertEquals("70832304", parsed3.cardNumber)
        assertEquals("DEPOSIT", parsed3.type)
        assertEquals(2_935_000L, parsed3.amountRials)
        assertEquals(417_455_899L, parsed3.balanceRials)
        assertEquals("درآمد", parsed3.category)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/05", currentYear), parsed3.shamsiDate)
        assertEquals("10:04", parsed3.timeString)
        assertEquals(
            JalaliCalendar.parseShamsiToTimestamp(String.format(java.util.Locale.US, "%04d/09/05", currentYear), "10:04"),
            parsed3.timestamp
        )
    }

    @Test
    fun testBankRefahBulkParseAndRecalculatorRepairsCorrupted1409Dates() {
        val currentYear = JalaliCalendar.now().year
        val bulkSms = """
            بانک رفاه
            حساب391778596
            خرید10,000,000-
            مانده28,172,627
            09/04-22:10
            بانک رفاه
            حساب70832304
            پایا2,935,000+
            مانده417,455,899
            09/05-10:04
        """.trimIndent()

        val bulkParsed = BankSmsParser.parseMultiple(bulkSms)
        assertEquals(2, bulkParsed.size)
        assertEquals("391778596", bulkParsed[0].cardNumber)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/04", currentYear), bulkParsed[0].shamsiDate)
        assertEquals("22:10", bulkParsed[0].timeString)
        assertEquals("70832304", bulkParsed[1].cardNumber)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/05", currentYear), bulkParsed[1].shamsiDate)
        assertEquals("10:04", bulkParsed[1].timeString)

        // Simulate previously corrupted DB transactions saved with year 1409 and truncated کارت amount
        val corruptedTs1 = JalaliCalendar.parseShamsiToTimestamp("1409/01/19", "19:25")!!
        val corruptedTs2 = JalaliCalendar.parseShamsiToTimestamp("1409/05/10", "10:04")!!
        val corruptedList = listOf(
            Transaction(
                id = 10L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "WITHDRAWAL",
                amount = 35_500L, // truncated by old sanitizeTextForSignAndAmount bug
                balance = 474_549_399L,
                category = "هزینه",
                description = "برداشت از حساب بانک رفاه",
                timestamp = corruptedTs1,
                shamsiDate = "1409/01/19",
                timeString = "19:25",
                rawSms = "بانک رفاه\nحساب70832304\nکارت78,035,500-\nمانده474,549,399\n09/01-19:25"
            ),
            Transaction(
                id = 11L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "DEPOSIT",
                amount = 2_935_000L,
                balance = 417_455_899L,
                category = "درآمد",
                description = "واریز پایا - بانک رفاه",
                timestamp = corruptedTs2,
                shamsiDate = "1409/05/10",
                timeString = "10:04",
                rawSms = "بانک رفاه\nحساب70832304\nپایا2,935,000+\nمانده417,455,899\n09/05-10:04"
            )
        )

        val plan = com.example.data.db.FinancialRecalculator.reconcileTransactionsInRials(corruptedList)
        assertEquals(2, plan.keptTransactions.size)
        assertEquals(2, plan.updatedTransactions.size)

        val fixed1 = plan.keptTransactions.first { it.id == 10L }
        assertEquals(78_035_500L, fixed1.amount)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/01", currentYear), fixed1.shamsiDate)
        assertEquals("19:25", fixed1.timeString)
        assertEquals(
            JalaliCalendar.parseShamsiToTimestamp(String.format(java.util.Locale.US, "%04d/09/01", currentYear), "19:25"),
            fixed1.timestamp
        )

        val fixed2 = plan.keptTransactions.first { it.id == 11L }
        assertEquals(2_935_000L, fixed2.amount)
        assertEquals(String.format(java.util.Locale.US, "%04d/09/05", currentYear), fixed2.shamsiDate)
        assertEquals("10:04", fixed2.timeString)
        assertEquals(
            JalaliCalendar.parseShamsiToTimestamp(String.format(java.util.Locale.US, "%04d/09/05", currentYear), "10:04"),
            fixed2.timestamp
        )
    }

    @Test
    fun testPasswordSmsContainingRamzIsRejectedAndPurged() {
        val refahOtpSms = """
            بانک رفاه
            خريد
            ايرانسل
            مبلغ 815,310
            رمز 1776553
        """.trimIndent()

        val refahTemplate = com.example.data.model.BankSmsTemplate(
            bankName = "بانک رفاه",
            templateTitle = "الگوی استاندارد بانک رفاه",
            sampleSms = "بانک رفاه\nحساب70832304\nپایا2,935,000+\nمانده417,455,899\n09/05-10:04",
            cardIdentifier = "70832304",
            typePattern = "SIGN_INDICATOR",
            defaultCategory = "درآمد",
            isRial = true
        )

        assertTrue(BankSmsParser.isPasswordOrOtpSms(refahOtpSms))
        assertTrue(BankSmsParser.isPasswordOrOtpSms("رمز:123456\nمبلغ 500,000"))
        assertTrue(BankSmsParser.isPasswordOrOtpSms("بانک ملی\nرمزپویا 654321\nمبلغ 100,000 ریال"))

        val parsedOtp = BankSmsParser.parse(refahOtpSms, templates = listOf(refahTemplate))
        assertFalse(parsedOtp.isValid)
        assertEquals(0L, parsedOtp.amountRials)
        assertFalse(
            com.example.data.sms.SmsImportManager.isBankTransactionSms(
                refahOtpSms,
                "REFAH",
                parsedOtp
            )
        )

        // Ensure unrelated Persian words containing the letters "رمز" (e.g. قرمز، هرمزگان) are NOT falsely rejected
        val legitimateMerchantSms = """
            بانک ملت
            برداشت: 450,000 ریال
            از: 1234
            مانده: 12,350,000 ریال
            1405/09/05 - 14:20
            خرید از فروشگاه سیب قرمز هرمزگان
        """.trimIndent()
        assertFalse(BankSmsParser.isPasswordOrOtpSms(legitimateMerchantSms))
        val parsedLegit = BankSmsParser.parse(legitimateMerchantSms)
        assertTrue(parsedLegit.isValid)
        assertEquals(450_000L, parsedLegit.amountRials)

        // Ensure FinancialRecalculator purges previously imported "رمز" SMS from existing DB
        val existingWithOtp = listOf(
            Transaction(
                id = 100L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "WITHDRAWAL",
                amount = 815_310L,
                balance = null,
                category = "خرید",
                description = "خرید: ایرانسل",
                timestamp = 1700000000000L,
                shamsiDate = "1405/09/05",
                timeString = "12:00",
                rawSms = refahOtpSms
            ),
            Transaction(
                id = 101L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "DEPOSIT",
                amount = 2_935_000L,
                balance = 417_455_899L,
                category = "درآمد",
                description = "واریز پایا - بانک رفاه",
                timestamp = 1700000001000L,
                shamsiDate = "1405/09/05",
                timeString = "10:04",
                rawSms = "بانک رفاه\nحساب70832304\nپایا2,935,000+\nمانده417,455,899\n09/05-10:04"
            )
        )

        val plan = com.example.data.db.FinancialRecalculator.reconcileTransactionsInRials(existingWithOtp)
        assertEquals(listOf(100L), plan.invalidOtpIdsToDelete)
        assertEquals(1, plan.keptTransactions.size)
        assertEquals(101L, plan.keptTransactions.first().id)
    }

    @Test
    fun testLoanInstallmentDueAndSmsSubscriptionNoticesAreRejectedAndPurged() {
        val refahLoanReminder = """
            *بانک رفاه* :بابت سررسید قسط تسهیلات
            آقا/خانم مهدي محقق راد
             در شعبه: ۸۰۰
            شماره تسهیلات: ۸۰۰۷۴۶۰۱۶۰۸۹۱۱۲
            تاریخ قسط: ۱۴۰۵/۰۹/۱۴
            مبلغ قسط: ۳۹,۰۰۹,۰۰۰ ریال
        """.trimIndent()

        val refahFutureMonthLoanReminder = """
            *بانک رفاه* :بابت سررسید قسط تسهیلات
            آقا/خانم مهدي محقق راد
             در شعبه: ۸۰۰
            شماره تسهیلات: ۸۰۰۷۴۶۰۱۶۰۸۹۱۱۲
            تاریخ قسط: ۱۴۰۵/۱۰/۱۴
            مبلغ قسط: ۳۹,۰۰۹,۰۰۰ ریال
        """.trimIndent()

        val mellatSubscriptionNotice = """
            بانک ملت
            مشتری گرامی بسته پیامک‌های با آبونمان شما در تاریخ 1405/09/14 تمدید و مبلغ 300,000 ریال به ازای هر حساب، کسر خواهد شد. در صورت عدم تمایل به یکی از شعب/بانکداری اینترنتی مراجعه فرمایید.
        """.trimIndent()

        val mellatFutureMonthNotice = """
            بانک ملت
            مشتری گرامی بسته پیامک‌های با آبونمان شما در تاریخ 1406/02/14 تمدید و مبلغ 350,000 ریال به ازای هر حساب، کسر خواهد شد. در صورت عدم تمایل به یکی از شعب/بانکداری اینترنتی مراجعه فرمایید.
        """.trimIndent()

        listOf(
            refahLoanReminder,
            refahFutureMonthLoanReminder,
            mellatSubscriptionNotice,
            mellatFutureMonthNotice
        ).forEach { noticeSms ->
            assertTrue(BankSmsParser.isNonTransactionNoticeSms(noticeSms))
            assertTrue(BankSmsParser.isIgnoredNonTransactionSms(noticeSms))
            val parsed = BankSmsParser.parse(noticeSms)
            assertFalse(parsed.isValid)
            assertEquals(0L, parsed.amountRials)
            assertFalse(
                com.example.data.sms.SmsImportManager.isBankTransactionSms(
                    noticeSms,
                    "BANK",
                    parsed
                )
            )
        }

        // Verify previously imported notice transactions are purged automatically by FinancialRecalculator
        val existingWithNotices = listOf(
            Transaction(
                id = 201L,
                bankName = "بانک رفاه",
                cardNumber = "کارت اصلی",
                type = "WITHDRAWAL",
                amount = 39_009_000L,
                balance = null,
                category = "هزینه",
                description = "سررسید قسط تسهیلات",
                timestamp = 1700000010000L,
                shamsiDate = "1405/09/14",
                timeString = "09:00",
                rawSms = refahLoanReminder
            ),
            Transaction(
                id = 202L,
                bankName = "بانک ملت",
                cardNumber = "کارت اصلی",
                type = "WITHDRAWAL",
                amount = 300_000L,
                balance = null,
                category = "خرید",
                description = "خرید - ازای هر حساب، کسر خواهد شد. در",
                timestamp = 1700000011000L,
                shamsiDate = "1405/09/14",
                timeString = "10:00",
                rawSms = mellatSubscriptionNotice
            ),
            Transaction(
                id = 203L,
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "DEPOSIT",
                amount = 2_935_000L,
                balance = 417_455_899L,
                category = "درآمد",
                description = "واریز پایا - بانک رفاه",
                timestamp = 1700000012000L,
                shamsiDate = "1405/09/05",
                timeString = "10:04",
                rawSms = "بانک رفاه\nحساب70832304\nپایا2,935,000+\nمانده417,455,899\n09/05-10:04"
            )
        )

        val plan = com.example.data.db.FinancialRecalculator.reconcileTransactionsInRials(existingWithNotices)
        assertEquals(listOf(201L, 202L), plan.invalidOtpIdsToDelete)
        assertEquals(1, plan.keptTransactions.size)
        assertEquals(203L, plan.keptTransactions.first().id)
    }

    @Test
    fun testShamsiYearMonthMatchingAndDefaultGitHubRepo() {
        val azar1405 = JalaliCalendar.ShamsiYearMonth(1405, 9)
        assertEquals("1405/09", azar1405.key)
        assertEquals("آذر ۱۴۰۵", azar1405.displayTitle)
        assertTrue(azar1405.matches("1405/09/05", 0L))
        assertTrue(azar1405.matches("۱۴۰۵/۹/۱۴", 0L))
        assertFalse(azar1405.matches("1405/08/24", 0L))

        val extracted = JalaliCalendar.extractYearMonth("1405/09/04", 0L)
        assertEquals(azar1405, extracted)

        assertEquals(
            "mimghr1358-creator/sms-apk",
            com.example.data.update.GitHubUpdateManager.DEFAULT_GITHUB_REPO
        )
    }

    @Test
    fun testSimultaneousInterAccountTransferWithFeeExcludedFromIncomeAndExpense() {
        val currentYear = JalaliCalendar.now().year
        val shamsiDate = String.format(java.util.Locale.US, "%04d/09/05", currentYear)
        val tsSource = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "14:25")!!
        val tsDest = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "14:26")!!
        val tsRealIncome = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "09:10")!!
        val tsRealExpense = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "18:30")!!

        val sourceTransferWithdrawal = Transaction(
            id = 301L,
            bankName = "بانک رفاه",
            cardNumber = "70832304",
            type = "WITHDRAWAL",
            amount = 10_007_200L, // 10,000,000 transferred + 7,200 Rials fee
            balance = 407_448_699L,
            category = "هزینه",
            description = "برداشت کارت",
            timestamp = tsSource,
            shamsiDate = shamsiDate,
            timeString = "14:25",
            rawSms = "بانک رفاه\nحساب70832304\nکارت10,007,200-\nمانده407,448,699\n09/05-14:25"
        )
        val destTransferDeposit = Transaction(
            id = 302L,
            bankName = "بانک ملت",
            cardNumber = "1256573706",
            type = "DEPOSIT",
            amount = 10_000_000L,
            balance = 14_071_016L,
            category = "درآمد",
            description = "واریز به حساب",
            timestamp = tsDest,
            shamsiDate = shamsiDate,
            timeString = "14:26",
            rawSms = "بانک ملت\nحساب1256573706\nواریز10,000,000\nمانده14,071,016\n$shamsiDate-14:26"
        )
        val realIncome = Transaction(
            id = 303L,
            bankName = "بانک رفاه",
            cardNumber = "70832304",
            type = "DEPOSIT",
            amount = 2_935_000L,
            balance = 417_455_899L,
            category = "درآمد",
            description = "واریز پایا",
            timestamp = tsRealIncome,
            shamsiDate = shamsiDate,
            timeString = "09:10",
            rawSms = "بانک رفاه\nحساب70832304\nپایا2,935,000+\nمانده417,455,899\n09/05-09:10"
        )
        val realExpense = Transaction(
            id = 304L,
            bankName = "بانک ملت",
            cardNumber = "1256573706",
            type = "WITHDRAWAL",
            amount = 450_000L,
            balance = 13_621_016L,
            category = "خرید",
            description = "خرید از فروشگاه افق کوروش",
            timestamp = tsRealExpense,
            shamsiDate = shamsiDate,
            timeString = "18:30",
            rawSms = "بانک ملت\nبرداشت: 450,000 ریال\nحساب1256573706\nمانده: 13,621,016 ریال\n$shamsiDate-18:30\nخرید از فروشگاه افق کوروش"
        )

        val detection = com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(
            listOf(sourceTransferWithdrawal, destTransferDeposit, realIncome, realExpense)
        )
        assertEquals(1, detection.detectedPairsCount)
        assertEquals(2, detection.updatedTransactions.size)

        val markedSource = detection.transactions.first { it.id == 301L }
        val markedDest = detection.transactions.first { it.id == 302L }
        assertTrue(markedSource.isTransfer)
        assertFalse(markedSource.isDeposit)
        assertFalse(markedSource.isWithdrawal)
        assertEquals("TRANSFER", markedSource.type)
        assertEquals("انتقال", markedSource.category)
        assertTrue(markedSource.description.contains("انتقال به بانک ملت"))
        assertTrue(markedSource.description.contains("کارمزد ۷,۲۰۰ ریال"))

        assertTrue(markedDest.isTransfer)
        assertFalse(markedDest.isDeposit)
        assertFalse(markedDest.isWithdrawal)
        assertEquals("TRANSFER", markedDest.type)
        assertEquals("انتقال", markedDest.category)
        assertTrue(markedDest.description.contains("انتقال از بانک رفاه"))

        // Recalculator must detect the pair and exclude both legs from income/expense totals
        val plan = com.example.data.db.FinancialRecalculator.reconcileTransactionsInRials(
            listOf(sourceTransferWithdrawal, destTransferDeposit, realIncome, realExpense)
        )
        assertEquals(1, plan.detectedTransfersCount)
        val totalIncome = plan.keptTransactions.filter { it.isDeposit }.sumOf { it.amount }
        val totalExpense = plan.keptTransactions.filter { it.isWithdrawal }.sumOf { it.amount }
        assertEquals(2_935_000L, totalIncome)
        assertEquals(450_000L, totalExpense)

        // TodayChartAggregator must also exclude transfer legs from today's income & expense
        val todaySummary = com.example.data.model.TodayChartAggregator.buildTodaySummary(
            transactions = plan.keptTransactions,
            targetJalali = JalaliCalendar.JalaliDate(currentYear, 9, 5)
        )
        assertEquals(2_935_000L, todaySummary.income)
        assertEquals(450_000L, todaySummary.expense)

        // Excel export must label TRANSFER clearly
        val csv = ExcelExporter.generateCsvContent(listOf(markedSource))
        assertTrue(csv.contains("انتقال بین حساب‌ها"))
    }

    @Test
    fun testZeroFeeTransferDetectedAndNonTransfersNotFalselyMatched() {
        val shamsiDate = "1405/09/05"
        val tsBase = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "11:00")!!
        val tsPlus2Min = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "11:02")!!
        val tsPlus30Min = JalaliCalendar.parseShamsiToTimestamp(shamsiDate, "11:30")!!

        // 1. Zero-fee simultaneous transfer across distinct accounts -> matched
        val zeroFeeW = Transaction(
            id = 401L, bankName = "بانک رفاه", cardNumber = "70832304",
            type = "WITHDRAWAL", amount = 5_000_000L, balance = 10_000_000L,
            category = "هزینه", description = "برداشت", timestamp = tsBase,
            shamsiDate = shamsiDate, timeString = "11:00", rawSms = ""
        )
        val zeroFeeD = Transaction(
            id = 402L, bankName = "بانک رفاه", cardNumber = "391778596",
            type = "DEPOSIT", amount = 5_000_000L, balance = 15_000_000L,
            category = "درآمد", description = "واریز", timestamp = tsPlus2Min,
            shamsiDate = shamsiDate, timeString = "11:02", rawSms = ""
        )
        val zeroFeeRes = com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(zeroFeeW, zeroFeeD))
        assertEquals(1, zeroFeeRes.detectedPairsCount)
        assertFalse(zeroFeeRes.transactions.first { it.id == 401L }.description.contains("کارمزد"))

        // 2. Same account withdrawal + deposit -> NOT matched
        val sameAccD = zeroFeeD.copy(id = 403L, cardNumber = "70832304")
        assertEquals(0, com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(zeroFeeW, sameAccD)).detectedPairsCount)

        // 3. Withdrawal smaller than deposit -> NOT matched
        val smallerW = zeroFeeW.copy(id = 404L, amount = 4_990_000L)
        assertEquals(0, com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(smallerW, zeroFeeD)).detectedPairsCount)

        // 4. More than 10 minutes apart -> NOT matched
        val lateD = zeroFeeD.copy(id = 405L, timestamp = tsPlus30Min, timeString = "11:30")
        assertEquals(0, com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(zeroFeeW, lateD)).detectedPairsCount)

        // 5. Difference far above bank fee cap (2,000,000 Rials diff on 8M) -> NOT matched
        val bigDiffW = zeroFeeW.copy(id = 406L, amount = 10_000_000L)
        val bigDiffD = zeroFeeD.copy(id = 407L, amount = 8_000_000L)
        assertEquals(0, com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(bigDiffW, bigDiffD)).detectedPairsCount)

        // 6. Explicit POS store purchase -> NOT matched
        val posPurchase = zeroFeeW.copy(
            id = 408L,
            description = "خرید از فروشگاه افق کوروش",
            rawSms = "خرید از فروشگاه افق کوروش مبلغ 5,000,000 ریال"
        )
        assertEquals(0, com.example.data.db.InternalTransferDetector.detectAndMarkTransfers(listOf(posPurchase, zeroFeeD)).detectedPairsCount)
    }

    @Test
    fun testGitHubTokenNormalizationAndReleaseListFallback() {
        val mgr = com.example.data.update.GitHubUpdateManager
        assertEquals("ghp_abc123", mgr.normalizeToken("  Bearer ghp_abc123  "))
        assertEquals("github_pat_xyz", mgr.normalizeToken("token \"github_pat_xyz\""))
        assertEquals("https://github.com/mimghr1358-creator/sms-apk/releases", mgr.buildReleasesPageUrl("mimghr1358-creator/sms-apk"))

        // Empty list [] returns null (signals public repo with no releases yet)
        assertNull(mgr.parseReleaseListJson("[]", currentVersionCode = 1151, currentVersionName = "1.3.15"))

        // List with a draft + a prerelease containing valid APK asset and API URL for private repo download
        val listJson = """
            [
              {
                "tag_name": "v1.3.17-draft",
                "draft": true,
                "prerelease": false,
                "html_url": "https://github.com/mimghr1358-creator/sms-apk/releases/tag/v1.3.17-draft",
                "body": "- **Version Code**: 1171",
                "assets": []
              },
              {
                "tag_name": "v1.3.16",
                "name": "نسخه 1.3.16 (Build #16)",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/mimghr1358-creator/sms-apk/releases/tag/v1.3.16",
                "body": "- **Version Name**: 1.3.16\n- **Version Code**: 1161",
                "assets": [
                  {
                    "name": "sms-apk-v1.3.16.apk",
                    "url": "https://api.github.com/repos/mimghr1358-creator/sms-apk/releases/assets/998877",
                    "browser_download_url": "https://github.com/mimghr1358-creator/sms-apk/releases/download/v1.3.16/sms-apk-v1.3.16.apk",
                    "size": 15234000,
                    "state": "uploaded"
                  }
                ]
              }
            ]
        """.trimIndent()

        val state = mgr.parseReleaseListJson(
            jsonBody = listJson,
            currentVersionCode = 1151,
            currentVersionName = "1.3.15"
        )
        assertTrue(state is com.example.data.update.AppUpdateState.UpdateAvailable)
        val update = state as com.example.data.update.AppUpdateState.UpdateAvailable
        assertEquals("1.3.16", update.latestVersionName)
        assertEquals(1161, update.latestVersionCode)
        assertEquals(
            "https://api.github.com/repos/mimghr1358-creator/sms-apk/releases/assets/998877",
            update.apiAssetUrl
        )
    }

    @Test
    fun testDailyReportAggregatorGroupsByShamsiDateAndExcludesTransfers() {
        val tsDay5Morning = JalaliCalendar.parseShamsiToTimestamp("1405/09/05", "09:15")!!
        val tsDay5Noon = JalaliCalendar.parseShamsiToTimestamp("1405/09/05", "12:30")!!
        val tsDay5Evening = JalaliCalendar.parseShamsiToTimestamp("1405/09/05", "19:45")!!
        val tsDay4Afternoon = JalaliCalendar.parseShamsiToTimestamp("1405/09/04", "16:20")!!

        val txs = listOf(
            // Day 4 expense
            Transaction(
                id = 501L, bankName = "بانک رفاه", cardNumber = "391778596",
                type = "WITHDRAWAL", amount = 10_000_000L, balance = 28_172_627L,
                category = "خرید", description = "خرید", timestamp = tsDay4Afternoon,
                shamsiDate = "1405/9/4", timeString = "16:20", rawSms = ""
            ),
            // Day 5 income (Persian digits in shamsiDate should merge into canonical 1405/09/05)
            Transaction(
                id = 502L, bankName = "بانک رفاه", cardNumber = "70832304",
                type = "DEPOSIT", amount = 2_935_000L, balance = 417_455_899L,
                category = "درآمد", description = "واریز پایا", timestamp = tsDay5Morning,
                shamsiDate = "۱۴۰۵/۰۹/۰۵", timeString = "09:15", rawSms = ""
            ),
            // Day 5 expense (unpadded English digits 1405/9/5 -> merges with 1405/09/05)
            Transaction(
                id = 503L, bankName = "بانک ملت", cardNumber = "1256573706",
                type = "WITHDRAWAL", amount = 935_000L, balance = 10_000_000L,
                category = "خرید", description = "خرید سوپرمارکت", timestamp = tsDay5Evening,
                shamsiDate = "1405/9/5", timeString = "19:45", rawSms = ""
            ),
            // Day 5 internal transfer -> excluded from income & expense, counted in transferCount/Total
            Transaction(
                id = 504L, bankName = "بانک رفاه", cardNumber = "70832304",
                type = "TRANSFER", amount = 5_007_200L, balance = 412_448_699L,
                category = "انتقال", description = "انتقال به بانک ملت", timestamp = tsDay5Noon,
                shamsiDate = "1405/09/05", timeString = "12:30", rawSms = ""
            )
        )

        val daily = com.example.data.model.DailyReportAggregator.buildDailySummaries(txs)
        assertEquals(2, daily.size)

        // Newest day first: 1405/09/05
        val day5 = daily[0]
        assertEquals("1405/09/05", day5.shamsiDate)
        assertEquals("۵ آذر ۱۴۰۵", day5.displayDate)
        assertEquals(2_935_000L, day5.income)
        assertEquals(935_000L, day5.expense)
        assertEquals(2_000_000L, day5.net)
        assertEquals(1, day5.transferCount)
        assertEquals(5_007_200L, day5.transferTotal)
        assertEquals(3, day5.transactionCount)
        // Transactions inside day sorted newest first
        assertEquals(listOf(503L, 504L, 502L), day5.transactions.map { it.id })

        // Older day: 1405/09/04
        val day4 = daily[1]
        assertEquals("1405/09/04", day4.shamsiDate)
        assertEquals("۴ آذر ۱۴۰۵", day4.displayDate)
        assertEquals(0L, day4.income)
        assertEquals(10_000_000L, day4.expense)
        assertEquals(-10_000_000L, day4.net)
        assertEquals(0, day4.transferCount)
        assertEquals(1, day4.transactionCount)
    }

    @Test
    fun testGitHubReleaseLenientParserHandlesRealPayloadNullsBomAndHtml() {
        val mgr = com.example.data.update.GitHubUpdateManager

        // Realistic GitHub API JSON with UTF-8 BOM, nested author/uploader objects, and explicit null fields
        val realLikeJson = "\uFEFF" + """
            {
              "url": "https://api.github.com/repos/mimghr1358-creator/sms-apk/releases/12345",
              "html_url": "https://github.com/mimghr1358-creator/sms-apk/releases/tag/v1.3.18",
              "id": 12345,
              "author": { "login": "mimghr1358-creator", "id": 1, "site_admin": false },
              "tag_name": "v1.3.18",
              "name": null,
              "draft": false,
              "prerelease": false,
              "body": "### بروزرسانی\n- **Version Name**: 1.3.18\n- **Version Code**: 1181",
              "assets": [
                {
                  "url": "https://api.github.com/repos/mimghr1358-creator/sms-apk/releases/assets/555",
                  "id": 555,
                  "name": "sms-apk-v1.3.18.apk",
                  "label": null,
                  "uploader": { "login": "github-actions[bot]" },
                  "state": null,
                  "size": 16123456,
                  "browser_download_url": "https://github.com/mimghr1358-creator/sms-apk/releases/download/v1.3.18/sms-apk-v1.3.18.apk"
                }
              ],
              "reactions": { "total_count": 0 }
            }
        """.trimIndent()

        val result = mgr.parseLatestReleaseJson(
            jsonBody = realLikeJson,
            currentVersionCode = 1151,
            currentVersionName = "1.3.15"
        )
        assertTrue(result is com.example.data.update.AppUpdateState.UpdateAvailable)
        val available = result as com.example.data.update.AppUpdateState.UpdateAvailable
        assertEquals("1.3.18", available.latestVersionName)
        assertEquals(1181, available.latestVersionCode)
        assertTrue(available.downloadUrl.endsWith("sms-apk-v1.3.18.apk"))

        // Non-JSON HTML (e.g. proxy/captive portal) returns explicit clear error
        val htmlResult = mgr.parseLatestReleaseJson("<!DOCTYPE html><html><body>Blocked</body></html>")
        assertTrue(htmlResult is com.example.data.update.AppUpdateState.Error)
        assertTrue((htmlResult as com.example.data.update.AppUpdateState.Error).message.contains("JSON"))
    }
}








