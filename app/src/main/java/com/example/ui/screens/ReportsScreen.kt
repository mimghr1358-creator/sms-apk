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
    val selectedBank by viewModel.selectedBankFilter.collectAsState()
    val selectedCard by viewModel.selectedCardFilter.collectAsState()
    val availableBanks by viewModel.availableBanks.collectAsState()
    val cards by viewModel.allCards.collectAsState()
    val income by viewModel.filteredIncome.collectAsState()
    val expense by viewModel.filteredExpense.collectAsState()
    val categories by viewModel.categorySummaries.collectAsState()
    val bankSummaries by viewModel.bankSummaries.collectAsState()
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
                        text = "بررسی جریان درآمد و هزینه به تفکیک بانک و بازه زمانی",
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

            // Bank Name filter selector ("به تفکیک نام بانک")
            if (availableBanks.isNotEmpty()) {
                Text(
                    text = "فیلتر به تفکیک نام بانک:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("reports_bank_filter_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedBank == null,
                        onClick = { viewModel.selectedBankFilter.value = null },
                        label = { Text("همه بانک‌ها") },
                        shape = RoundedCornerShape(10.dp)
                    )
                    availableBanks.forEach { bank ->
                        FilterChip(
                            selected = selectedBank == bank,
                            onClick = {
                                viewModel.selectedBankFilter.value = if (selectedBank == bank) null else bank
                            },
                            label = { Text(bank) },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            // Card filter selector
            val cardsToShow = if (selectedBank == null) cards else cards.filter { it.bankName == selectedBank }
            if (cardsToShow.isNotEmpty()) {
                Text(
                    text = "فیلتر بر اساس حساب / کارت:",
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
                        label = { Text("تمام حساب‌ها") },
                        shape = RoundedCornerShape(10.dp)
                    )
                    cardsToShow.forEach { card ->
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

            // Per-Bank Performance & Balance Breakdown ("به تفکیک نام بانک")
            if (bankSummaries.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth().testTag("reports_bank_breakdown_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "عملکرد مالی و موجودی به تفکیک نام بانک",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        bankSummaries.forEachIndexed { index, summary ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = summary.bankName,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${NumberFormatUtils.toPersianDigits(summary.accountCount.toString())} حساب | ${NumberFormatUtils.toPersianDigits(summary.transactionCount.toString())} تراکنش",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "موجودی فعلی:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${NumberFormatUtils.formatWithCommas(summary.totalBalance)} تومان",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "واریز: +${NumberFormatUtils.formatWithCommas(summary.totalIncome)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = com.example.ui.theme.ColorIncome
                                        )
                                        Text(
                                            text = "برداشت: -${NumberFormatUtils.formatWithCommas(summary.totalExpense)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = com.example.ui.theme.ColorExpense
                                        )
                                    }
                                }
                            }
                            if (index < bankSummaries.lastIndex) {
                                Spacer(modifier = Modifier.height(2.dp))
                            }
                        }
                    }
                }
            }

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
