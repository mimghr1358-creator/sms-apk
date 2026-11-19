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
        assertEquals(45000L, parsed.amountTomans) // 450,000 Rials = 45,000 Tomans
        assertEquals(1235000L, parsed.balanceTomans)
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
        assertEquals(2850000L, parsed.amountTomans)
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
        assertEquals(120000L, parsed.amountTomans) // Toman preserved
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
        assertEquals(15000L, parsed.amountTomans)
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
        assertEquals(115000L, parsed.amountTomans)
        assertEquals(569016L, parsed.balanceTomans)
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
        assertEquals(200000L, parsed.amountTomans)
        assertEquals(5194601L, parsed.balanceTomans)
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
        assertEquals(1462L, parsed.amountTomans)
        assertEquals(407101L, parsed.balanceTomans)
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
        assertEquals(326800L, parsed.amountTomans)
        assertEquals(647815L, parsed.balanceTomans)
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
        // Since template isRial = false, amounts are kept directly in Tomans
        assertEquals(50025000L, parsed.amountTomans)
        assertEquals(76328011L, parsed.balanceTomans)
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
                amount = parsed.amountTomans,
                balance = parsed.balanceTomans,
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
}



