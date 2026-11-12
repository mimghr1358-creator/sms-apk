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
    fun testUserMellatSms() {
        val sms = """
            300354736321
            50,025,000-
            1405/8/21-14:27
            مانده:76,328,011
        """.trimIndent()

        val parsed = BankSmsParser.parse(sms)
        assertTrue(parsed.isValid)
        assertEquals("بانک ملت", parsed.bankName)
        assertEquals("6321", parsed.cardNumber)
        assertEquals("WITHDRAWAL", parsed.type)
        assertEquals(50025000L, parsed.originalAmount)
        assertEquals(5002500L, parsed.amountTomans)
        assertEquals(7632801L, parsed.balanceTomans)
        assertEquals("1405/08/21", parsed.shamsiDate)
        assertEquals("14:27", parsed.timeString)
        assertEquals("هزینه", parsed.category)
    }
}
