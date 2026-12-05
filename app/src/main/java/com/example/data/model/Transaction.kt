package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [
        Index("timestamp"),
        Index("category"),
        Index("cardNumber"),
        Index("bankName")
    ]
)
data class Transaction(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bankName: String,
    val cardNumber: String,
    val type: String, // "DEPOSIT" (واریز), "WITHDRAWAL" (برداشت), or "TRANSFER" (انتقال بین حساب‌ها)
    val amount: Long, // in Rials
    val balance: Long? = null, // in Rials
    val category: String, // "درآمد", "هزینه", "خرید", "انتقال", "سایر"
    val description: String,
    val timestamp: Long,
    val shamsiDate: String, // e.g. "1405/08/24"
    val timeString: String, // e.g. "14:32"
    val rawSms: String = ""
) {
    val isTransfer: Boolean
        get() = type.trim().equals("TRANSFER", ignoreCase = true) || type.trim() == "انتقال"

    val isDeposit: Boolean
        get() = !isTransfer && (type.trim().equals("DEPOSIT", ignoreCase = true) || type.trim() == "واریز")

    val isWithdrawal: Boolean
        get() = !isTransfer && !isDeposit
}
