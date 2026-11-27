package com.example.data.parser

data class BankSmsSample(
    val title: String,
    val bankName: String,
    val smsText: String
)

object SampleBankMessages {

    val samples = listOf(
        BankSmsSample(
            title = "بانک مهر (۳۰۰۳۶۱۹۶۳۴۴۷)",
            bankName = "بانک مهر",
            smsText = """
                300361963447
                1,150,000-
                1405/8/24-17:38
                مانده:5,690,168
            """.trimIndent()
        ),
        BankSmsSample(
            title = "بانک مهر (۳۰۰۳۵۴۷۳۶۳۲۱)",
            bankName = "بانک مهر",
            smsText = """
                300354736321
                2,000,000-
                1405/8/23-20:04
                مانده:51,946,011
            """.trimIndent()
        ),
        BankSmsSample(
            title = "بانک ملت (واریز ۱۲۵۶۵۷۳۷۰۶)",
            bankName = "بانک ملت",
            smsText = """
                حساب1256573706
                واریز14,625
                مانده4,071,016
                05/08/20-08:43
            """.trimIndent()
        ),
        BankSmsSample(
            title = "بانک رفاه (پایا ۷۰۸۳۲۳۰۴)",
            bankName = "بانک رفاه",
            smsText = """
                بانک رفاه
                حساب70832304
                پایا2,935,000+
                مانده417,455,899
                09/05-10:04
            """.trimIndent()
        ),
        BankSmsSample(
            title = "بانک رفاه (کارت ۷۰۸۳۲۳۰۴)",
            bankName = "بانک رفاه",
            smsText = """
                بانک رفاه
                حساب70832304
                کارت78,035,500-
                مانده474,549,399
                09/01-19:25
            """.trimIndent()
        ),
        BankSmsSample(
            title = "بانک رفاه (خرید ۳۹۱۷۷۸۵۹۶)",
            bankName = "بانک رفاه",
            smsText = """
                بانک رفاه
                حساب391778596
                خرید10,000,000-
                مانده28,172,627
                09/04-22:10
            """.trimIndent()
        ),
        BankSmsSample(
            title = "خرید فروشگاهی (ملت)",
            bankName = "بانک ملت",
            smsText = """
                بانک ملت
                برداشت: 450,000 ریال
                از: 1234
                مانده: 12,350,000 ریال
                1403/08/21 - 18:30
                خرید از فروشگاه افق کوروش
            """.trimIndent()
        ),
        BankSmsSample(
            title = "واریز حقوق (ملی)",
            bankName = "بانک ملی",
            smsText = """
                بانک ملی ایران
                واریز به حساب: 6037***5678
                مبلغ: 28,500,000 ریال
                مانده: 35,200,000 ریال
                1403/08/20 09:15
                واریز حقوق و دستمزد
            """.trimIndent()
        ),
        BankSmsSample(
            title = "انتقال وجه پایا (بلوبانک)",
            bankName = "بلوبانک",
            smsText = """
                انتقال با موفقیت انجام شد
                مبلغ 1,200,000 تومان
                از حساب 9012
                موجودی: 4,350,000 تومان
                انتقال کارت به کارت به علی رضایی
                1403/08/21 14:10
            """.trimIndent()
        ),
        BankSmsSample(
            title = "خرید اینترنتی (سامان)",
            bankName = "بانک سامان",
            smsText = """
                بانک سامان
                برداشت از کارت 6219***3344
                مبلغ: 3,850,000 ریال
                موجودی: 8,400,000 ریال
                خرید اینترنتی اسنپ مارکت
                1403/08/19 21:05
            """.trimIndent()
        )
    )
}
