package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DateRangeFilter
import com.example.ui.MainViewModel
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.IncomeExpenseBarChart
import com.example.util.NumberFormatUtils

@Composable
fun ReportsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedDateFilter by viewModel.selectedDateFilter.collectAsState()
    val selectedCard by viewModel.selectedCardFilter.collectAsState()
    val cards by viewModel.allCards.collectAsState()
    val income by viewModel.filteredIncome.collectAsState()
    val expense by viewModel.filteredExpense.collectAsState()
    val categories by viewModel.categorySummaries.collectAsState()
    val transactions by viewModel.filteredTransactions.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("reports_screen")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "گزارش‌های مالی و نمودارها",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "بررسی جریان درآمد و هزینه در بازه‌های تاریخی",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalIconButton(
                    onClick = { viewModel.exportToExcel(context) },
                    modifier = Modifier.testTag("reports_export_button")
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = "خروجی اکسل")
                }
            }

            // Date Range Selection Chips
            Text(
                text = "انتخاب بازه تاریخی:",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DateRangeFilter.values().filter { it != DateRangeFilter.CUSTOM }.forEach { filter ->
                    FilterChip(
                        selected = selectedDateFilter == filter,
                        onClick = { viewModel.selectedDateFilter.value = filter },
                        label = { Text(filter.title) },
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }

            // Card filter selector
            if (cards.isNotEmpty()) {
                Text(
                    text = "فیلتر بر اساس کارت بانکی:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCard == null,
                        onClick = { viewModel.selectedCardFilter.value = null },
                        label = { Text("تمام کارت‌ها") },
                        shape = RoundedCornerShape(10.dp)
                    )
                    cards.forEach { card ->
                        FilterChip(
                            selected = selectedCard == card.cardNumber,
                            onClick = { viewModel.selectedCardFilter.value = card.cardNumber },
                            label = { Text("${card.bankName} (${NumberFormatUtils.toPersianDigits(card.cardNumber)})") },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            // Chart 1: Income vs Expense Comparison Bar
            IncomeExpenseBarChart(
                income = income,
                expense = expense
            )

            // Chart 2: Category Donut Chart
            CategoryDonutChart(
                categories = categories,
                totalAmount = expense,
                title = "دسته‌بندی هزینه‌ها (خرید، انتقال، هزینه، سایر)"
            )

            // Excel Export Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "خروجی اکسل برای تحلیلهای دقیقتر",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "شامل ${NumberFormatUtils.toPersianDigits(transactions.size.toString())} تراکنش با فرمت استاندارد CSV و کدگذاری UTF-8 (سازگار کامل با فونت‌های فارسی اکسل).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.exportToExcel(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1.3f).testTag("export_excel_action")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("دریافت فایل اکسل")
                        }

                        OutlinedButton(
                            onClick = { viewModel.copyCsv(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).testTag("copy_csv_action")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("کپی داده‌ها")
                        }
                    }
                }
            }
        }
    }
}
