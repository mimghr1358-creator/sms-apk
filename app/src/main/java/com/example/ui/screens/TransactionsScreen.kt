package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import com.example.ui.components.TransactionItemCard
import com.example.util.NumberFormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    viewModel: MainViewModel,
    onSelectTransaction: (Transaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transactions by viewModel.filteredTransactions.collectAsState()
    val availableBanks by viewModel.availableBanks.collectAsState()
    val selectedCategory by viewModel.selectedCategoryFilter.collectAsState()
    val selectedDateFilter by viewModel.selectedDateFilter.collectAsState()
    val selectedBank by viewModel.selectedBankFilter.collectAsState()
    val selectedCard by viewModel.selectedCardFilter.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    val totalIncome by viewModel.filteredIncome.collectAsState()
    val totalExpense by viewModel.filteredExpense.collectAsState()
    val isRecalculating by viewModel.isRecalculatingFinancials.collectAsState()

    val categories = listOf("همه", "درآمد", "هزینه", "خرید", "انتقال", "سایر")

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("transactions_screen")
    ) {
        // Search & Export Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.searchQuery.value = it },
                placeholder = { Text("جستجو در فروشگاه، بانک، بابت...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "پاک کردن")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("transactions_search_field")
            )

            FilledTonalIconButton(
                onClick = { viewModel.recalculateIncomeAndExpenses(context) },
                enabled = !isRecalculating,
                modifier = Modifier.testTag("transactions_recalculate_button")
            ) {
                if (isRecalculating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "بروزرسانی هزینه‌ها و درآمدها")
                }
            }

            FilledTonalIconButton(
                onClick = { viewModel.exportToExcel(context) },
                modifier = Modifier.testTag("transactions_export_button")
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = "خروجی اکسل")
            }
        }

        // Bank Name Filter Chips ("به تفکیک نام بانک")
        if (availableBanks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .testTag("transactions_bank_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedBank == null,
                    onClick = { viewModel.selectedBankFilter.value = null },
                    label = { Text("همه بانک‌ها") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AccountBalance,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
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

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val isSelected = (cat == "همه" && selectedCategory == null) || (cat == selectedCategory)
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        viewModel.selectedCategoryFilter.value = if (cat == "همه") null else cat
                    },
                    label = { Text(cat) },
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        // Date Range Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DateRangeFilter.values().filter { it != DateRangeFilter.CUSTOM }.forEach { filter ->
                val isSelected = selectedDateFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.selectedDateFilter.value = filter },
                    label = { Text(filter.title) },
                    shape = RoundedCornerShape(10.dp)
                )
            }

            // Card filter reset if selected
            if (selectedCard != null) {
                InputChip(
                    selected = true,
                    onClick = { viewModel.selectedCardFilter.value = null },
                    label = { Text("حساب/کارت: ${NumberFormatUtils.toPersianDigits(selectedCard ?: "")}") },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }

        // Filter summary banner
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${NumberFormatUtils.toPersianDigits(transactions.size.toString())} تراکنش",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "درآمد: ${NumberFormatUtils.formatWithCommas(totalIncome)} ریال",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "هزینه: ${NumberFormatUtils.formatWithCommas(totalExpense)} ریال",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Transactions LazyColumn
        if (transactions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "تراکنشی با این فیلترها یافت نشد",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "می‌توانید فیلترها را تغییر داده یا پیامک جدید ثبت کنید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = transactions,
                    key = { it.id }
                ) { transaction ->
                    TransactionItemCard(
                        transaction = transaction,
                        onClick = { onSelectTransaction(transaction) },
                        onDelete = { viewModel.deleteTransaction(transaction.id) }
                    )
                }
            }
        }
    }
}
