package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "category_rules")
data class CategoryRule(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val categoryName: String, // "درآمد", "هزینه", "خرید", "انتقال", "سایر"
    val keywords: String, // Comma-separated keywords
    val isBuiltIn: Boolean = false
)
