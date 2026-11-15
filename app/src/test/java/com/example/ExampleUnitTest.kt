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
}


