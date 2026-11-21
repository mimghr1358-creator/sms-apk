package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bank_sms_templates")
data class BankSmsTemplate(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bankName: String, // e.g. "بانک ملت"
    val templateTitle: String, // e.g. "قالب پیامک بانک ملت"
    val sampleSms: String, // The exact sample SMS text
    val cardIdentifier: String, // e.g. "6321" or account number prefix
    val typePattern: String = "SIGN_INDICATOR", // "SIGN_INDICATOR", "KEYWORD_DEPOSIT", "KEYWORD_WITHDRAWAL"
    val defaultCategory: String = "هزینه", // "هزینه", "درآمد", "خرید", "انتقال", "سایر"
    val isRial: Boolean = true, // true = SMS amounts are in Rials (kept as-is); false = SMS amounts are in Tomans (multiplied by 10 to Rials)
    val accountLineIndex: Int = 0,
    val amountLineIndex: Int = 1,
    val dateLineIndex: Int = 2,
    val balanceLineIndex: Int = 3,
    val createdAt: Long = System.currentTimeMillis()
)
