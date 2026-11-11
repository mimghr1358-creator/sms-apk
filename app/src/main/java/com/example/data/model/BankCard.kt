package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bank_cards")
data class BankCard(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bankName: String,
    val cardNumber: String, // e.g. "6037" or "1234"
    val cardTitle: String, // e.g. "کارت شخصی", "کارت حقوق"
    val colorHex: String = "#1E3A8A", // Hex color code
    val currentBalance: Long = 0L // in Tomans
)
