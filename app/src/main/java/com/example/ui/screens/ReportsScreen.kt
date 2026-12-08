package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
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
import com.example.data.model.Transaction
import com.example.ui.MainViewModel
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.DailyTotalsBreakdownSection
import com.example.ui.components.IncomeExpenseBarChart
import com.example.ui.components.PeriodLargeNumbersSummaryCard
import com.example.ui.components.TransactionDetailDialog
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

@Composable
fun ReportsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val selectedDateFilter by viewModel.selectedReportDateFilter.collectAsState()
    val selectedBank by viewModel.selectedBankFilter.collectAsState()
    val selectedCard by viewModel.selectedCardFilter.collectAsState()
    val availableBanks by viewModel.availableBanks.collectAsState()
    val cards by viewModel.allCards.collectAsState()
    val income by viewModel.reportIncome.collectAsState()
    val expense by viewModel.reportExpense.collectAsState()
    val categories by viewModel.reportCategorySummaries.collectAsState()
    val bankSummaries by viewModel.reportBankSummaries.collectAsState()
    val dailySummaries by viewModel.reportDailySummaries.collectAsState()
    val transactions by viewModel.reportTransactions.collectAsState()
    val isRecalculating by viewModel.isRecalculatingFinancials.collectAsState()

    var selectedTransactionForDetail by remember { mutableStateOf<Transaction?>(null) }

    val todayDisplay = remember { NumberFormatUtils.toPersianDigits(JalaliCalendar.now().toDisplayString()) }
    val todayShamsi = remember { JalaliCalendar.now().format() }
    val currentMonthDisplay = remember { JalaliCalendar.currentYearMonth().displayTitle }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "گزارش‌های مالی و تفکیک روزانه",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                    Text(
                        text = when (selectedDateFilter) {
                            DateRangeFilter.TODAY -> "گزارش روز جاری: $todayDisplay (${NumberFormatUtils.toPersianDigits(todayShamsi)})"
                            DateRangeFilter.THIS_MONTH -> "گزارش ماه جاری: $currentMonthDisplay — تفکیک روزبه‌روز"
                            else -> "بررسی جریان درآمد و هزینه به تفکیک روز و بانک (${selectedDateFilter.title})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = { viewModel.recalculateIncomeAndExpenses(context) },
                        enabled = !isRecalculating,
                        modifier = Modifier.testTag("reports_recalculate_button")
                    ) {
                        if (isRecalculating) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "بروزرسانی هزینه‌ها و درآمدها")
                        }
                    }
                    FilledTonalIconButton(
                        onClick = { viewModel.exportReportToExcel(context) },
                        modifier = Modifier.testTag("reports_export_button")
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = "خروجی اکسل")
                    }
                }
            }

            // Date Range Selection Chips (THIS_MONTH is default for immediate daily breakdown)
            Text(
                text = "انتخاب بازه تاریخی (پیش‌فرض ماه جاری):",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("reports_date_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DateRangeFilter.values().filter { it != DateRangeFilter.CUSTOM }.forEach { filter ->
                    FilterChip(
                        selected = selectedDateFilter == filter,
                        onClick = { viewModel.selectedReportDateFilter.value = filter },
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

            // Large Bold Numbers Summary (No comparison/hourly column charts for Today)
            PeriodLargeNumbersSummaryCard(
                income = income,
                expense = expense,
                transactionCount = transactions.size,
                title = when (selectedDateFilter) {
                    DateRangeFilter.TODAY -> "آمار درآمد و هزینه امروز"
                    DateRangeFilter.THIS_MONTH -> "آمار درآمد و هزینه $currentMonthDisplay"
                    else -> "آمار درآمد و هزینه (${selectedDateFilter.title})"
                },
                subtitle = when (selectedDateFilter) {
                    DateRangeFilter.TODAY -> "$todayDisplay (${NumberFormatUtils.toPersianDigits(todayShamsi)})"
                    DateRangeFilter.THIS_MONTH -> "بازه انتخابی: ماه جاری ($currentMonthDisplay)"
                    else -> "بازه انتخابی: ${selectedDateFilter.title}"
                }
            )

            // Day-by-Day Financial Totals Breakdown ("جمع مبلغ روزانه به تفکیک روز")
            DailyTotalsBreakdownSection(
                dailySummaries = dailySummaries,
                todayShamsi = todayShamsi,
                periodTitle = if (selectedDateFilter == DateRangeFilter.THIS_MONTH) {
                    currentMonthDisplay
                } else {
                    selectedDateFilter.title
                },
                onTransactionClick = { tx -> selectedTransactionForDetail = tx },
                onTransactionDelete = { id -> viewModel.deleteTransaction(id) }
            )

            if (selectedDateFilter != DateRangeFilter.TODAY) {
                IncomeExpenseBarChart(
                    income = income,
                    expense = expense
                )
            }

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
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
                        )
                        bankSummaries.forEachIndexed { index, summary ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = summary.bankName,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${NumberFormatUtils.toPersianDigits(summary.accountCount.toString())} حساب | ${NumberFormatUtils.toPersianDigits(summary.transactionCount.toString())} تراکنش",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "موجودی فعلی:",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${NumberFormatUtils.formatWithCommas(summary.totalBalance)} ریال",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 17.sp
                                            )
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "واریز: +${NumberFormatUtils.formatWithCommas(summary.totalIncome)} ریال",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = com.example.ui.theme.ColorIncome
                                        )
                                        Text(
                                            text = "برداشت: -${NumberFormatUtils.formatWithCommas(summary.totalExpense)} ریال",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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

            // Chart 3: Category Donut Chart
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
                            onClick = { viewModel.exportReportToExcel(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1.3f).testTag("export_excel_action")
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("دریافت فایل اکسل")
                        }

                        OutlinedButton(
                            onClick = { viewModel.copyReportCsv(context) },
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

    selectedTransactionForDetail?.let { tx ->
        TransactionDetailDialog(
            transaction = tx,
            onDismiss = { selectedTransactionForDetail = null },
            onSaveUpdate = { updated -> viewModel.updateTransaction(updated) },
            onDelete = { id -> viewModel.deleteTransaction(id) }
        )
    }
}
