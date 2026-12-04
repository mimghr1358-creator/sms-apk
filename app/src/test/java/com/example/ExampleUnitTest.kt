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
}




