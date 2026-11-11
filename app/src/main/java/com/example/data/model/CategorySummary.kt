package com.example.data.model

data class CategorySummary(
    val category: String,
    val totalAmount: Long,
    val count: Int,
    val percentage: Float = 0f,
    val colorHex: Long = 0xFF64748B
)

enum class DateRangeFilter(val title: String) {
    ALL("همه"),
    TODAY("امروز"),
    THIS_WEEK("این هفته"),
    THIS_MONTH("این ماه"),
    THIS_YEAR("امسال"),
    CUSTOM("بازه دلخواه")
}
