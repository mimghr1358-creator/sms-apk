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
    val type: String, // "DEPOSIT" (واریز) or "WITHDRAWAL" (برداشت)
    val amount: Long, // in Tomans
    val balance: Long? = null, // in Tomans
    val category: String, // "درآمد", "هزینه", "خرید", "انتقال", "سایر"
    val description: String,
    val timestamp: Long,
    val shamsiDate: String, // e.g. "1403/08/21"
    val timeString: String, // e.g. "14:32"
    val rawSms: String = ""
) {
    val isDeposit: Boolean
        get() = type == "DEPOSIT" || type == "واریز"
}
