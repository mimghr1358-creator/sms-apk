package com.example.data.model

data class ParsedSmsResult(
    val bankName: String,
    val cardNumber: String,
    val type: String, // "DEPOSIT" or "WITHDRAWAL"
    val amountRials: Long,
    val balanceRials: Long? = null,
    val category: String, // "درآمد", "هزینه", "خرید", "انتقال", "سایر"
    val description: String,
    val shamsiDate: String,
    val timeString: String,
    val timestamp: Long,
    val rawSms: String,
    val isValid: Boolean = true,
    val errorMessage: String? = null,
    val originalAmount: Long = 0L,
    val isTomanConverted: Boolean = false,
    val matchedTemplateTitle: String? = null
)
