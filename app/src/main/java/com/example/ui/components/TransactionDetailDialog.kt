package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Transaction
import com.example.ui.theme.ColorExpense
import com.example.ui.theme.ColorIncome
import com.example.ui.theme.ColorTransfer
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailDialog(
    transaction: Transaction,
    onDismiss: () -> Unit,
    onSaveUpdate: (Transaction) -> Unit,
    onDelete: (Long) -> Unit
) {
    val context = LocalContext.current
    var bankName by remember { mutableStateOf(transaction.bankName) }
    var cardNumber by remember { mutableStateOf(transaction.cardNumber) }
    var txType by remember {
        mutableStateOf(
            when {
                transaction.isTransfer -> "TRANSFER"
                transaction.isDeposit -> "DEPOSIT"
                else -> "WITHDRAWAL"
            }
        )
    }
    val isDeposit = txType == "DEPOSIT"
    val isTransfer = txType == "TRANSFER"
    var amountText by remember { mutableStateOf(transaction.amount.toString()) }
    var balanceText by remember { mutableStateOf(transaction.balance?.toString() ?: "") }
    var shamsiDate by remember { mutableStateOf(transaction.shamsiDate) }
    var timeString by remember { mutableStateOf(transaction.timeString) }
    var selectedCategory by remember { mutableStateOf(transaction.category) }
    var description by remember { mutableStateOf(transaction.description) }
    var showCategoryDropdown by remember { mutableStateOf(false) }
    var dateError by remember { mutableStateOf<String?>(null) }

    val categories = listOf("خرید", "انتقال", "درآمد", "هزینه", "سایر")
    val popularBanks = listOf(
        "بانک مهر", "بانک ملت", "بانک رفاه", "بانک ملی",
        "بلوبانک", "بانک سامان", "بانک پاسارگاد", "بانک تجارت"
    )

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .testTag("transaction_detail_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "مشاهده و اصلاح تراکنش",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "بستن")
                    }
                }

                // Amount banner preview
                val previewAmount = NumberFormatUtils.extractCleanNumber(amountText) ?: transaction.amount
                val previewBalance = NumberFormatUtils.extractCleanNumber(balanceText)
                val bannerColor = when {
                    isTransfer -> ColorTransfer
                    isDeposit -> ColorIncome
                    else -> ColorExpense
                }
                val bannerTitle = when {
                    isTransfer -> "انتقال بین حساب‌ها (⇄)"
                    isDeposit -> "واریز به حساب (+)"
                    else -> "برداشت از حساب (-)"
                }
                val bannerPrefix = when {
                    isTransfer -> "⇄ "
                    isDeposit -> "+"
                    else -> "-"
                }
                Surface(
                    color = bannerColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = bannerTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = bannerColor
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$bannerPrefix${NumberFormatUtils.formatWithCommas(previewAmount)} ریال",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = bannerColor
                            )
                        )
                        if (isTransfer) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "در جمع کل درآمد و هزینه لحاظ نمی‌شود",
                                style = MaterialTheme.typography.labelSmall,
                                color = ColorTransfer
                            )
                        }
                        if (previewBalance != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "مانده حساب: ${NumberFormatUtils.formatWithCommas(previewBalance)} ریال",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Type Toggle (Withdrawal / Deposit / Transfer)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = txType == "WITHDRAWAL",
                        onClick = {
                            txType = "WITHDRAWAL"
                            if (selectedCategory == "درآمد" || selectedCategory == "انتقال") {
                                selectedCategory = "هزینه"
                            }
                        },
                        label = { Text("برداشت (-)", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorExpense.copy(alpha = 0.15f),
                            selectedLabelColor = ColorExpense
                        ),
                        modifier = Modifier.weight(1f).testTag("edit_tx_type_withdrawal")
                    )
                    FilterChip(
                        selected = txType == "DEPOSIT",
                        onClick = {
                            txType = "DEPOSIT"
                            if (selectedCategory == "هزینه" || selectedCategory == "خرید" || selectedCategory == "انتقال") {
                                selectedCategory = "درآمد"
                            }
                        },
                        label = { Text("واریز (+)", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorIncome.copy(alpha = 0.15f),
                            selectedLabelColor = ColorIncome
                        ),
                        modifier = Modifier.weight(1f).testTag("edit_tx_type_deposit")
                    )
                    FilterChip(
                        selected = txType == "TRANSFER",
                        onClick = {
                            txType = "TRANSFER"
                            selectedCategory = "انتقال"
                        },
                        label = { Text("انتقال (⇄)", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorTransfer.copy(alpha = 0.15f),
                            selectedLabelColor = ColorTransfer
                        ),
                        modifier = Modifier.weight(1f).testTag("edit_tx_type_transfer")
                    )
                }

                // Bank Name + Quick Chips
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("نام بانک") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("edit_tx_bank_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    popularBanks.forEach { bank ->
                        FilterChip(
                            selected = bankName == bank,
                            onClick = { bankName = bank },
                            label = { Text(bank, fontSize = 11.sp) }
                        )
                    }
                }

                // Account / Card Number
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it },
                    label = { Text("شماره حساب / کارت") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("edit_tx_card_input")
                )

                // Amount & Balance
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("مبلغ (ریال)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("edit_tx_amount_input")
                    )
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = { Text("مانده (ریال)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("edit_tx_balance_input")
                    )
                }

                // Editable Shamsi Date & Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = shamsiDate,
                        onValueChange = {
                            shamsiDate = it
                            dateError = null
                        },
                        label = { Text("تاریخ شمسی (۱۴۰۵/۰۸/۲۴)") },
                        isError = dateError != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f).testTag("edit_tx_date_input")
                    )
                    OutlinedTextField(
                        value = timeString,
                        onValueChange = { timeString = it },
                        label = { Text("ساعت (۱۷:۳۸)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.9f).testTag("edit_tx_time_input")
                    )
                }
                if (dateError != null) {
                    Text(
                        text = dateError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // Category selector
                ExposedDropdownMenuBox(
                    expanded = showCategoryDropdown,
                    onExpandedChange = { showCategoryDropdown = !showCategoryDropdown }
                ) {
                    OutlinedTextField(
                        value = selectedCategory,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("دسته‌بندی") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showCategoryDropdown) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    ExposedDropdownMenu(
                        expanded = showCategoryDropdown,
                        onDismissRequest = { showCategoryDropdown = false }
                    ) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    selectedCategory = cat
                                    when (cat) {
                                        "درآمد" -> txType = "DEPOSIT"
                                        "انتقال" -> txType = "TRANSFER"
                                        "هزینه", "خرید" -> if (txType != "TRANSFER") txType = "WITHDRAWAL"
                                    }
                                    showCategoryDropdown = false
                                }
                            )
                        }
                    }
                }

                // Description Input
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("توضیحات یا بابت") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Raw SMS view
                if (transaction.rawSms.isNotBlank()) {
                    Text(
                        text = "متن اصلی پیامک بانکی:",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = transaction.rawSms,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Raw SMS", transaction.rawSms))
                                },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("کپی متن پیامک", fontSize = 11.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Actions: Delete & Save
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDelete(transaction.id)
                            onDismiss()
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ColorExpense),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("delete_transaction_button")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("حذف")
                    }

                    Button(
                        onClick = {
                            val normalizedDate = JalaliCalendar.normalizeShamsiDate(shamsiDate)
                            val updatedTimestamp = if (normalizedDate != null) {
                                JalaliCalendar.parseShamsiToTimestamp(normalizedDate, timeString)
                            } else null

                            if (normalizedDate == null || updatedTimestamp == null) {
                                dateError = "تاریخ باید به فرمت ۱۴۰۵/۰۸/۲۴ وارد شود"
                                return@Button
                            }

                            val finalAmount = NumberFormatUtils.extractCleanNumber(amountText) ?: transaction.amount
                            val finalBalance = NumberFormatUtils.extractCleanNumber(balanceText)
                            val finalBank = bankName.trim().ifBlank { transaction.bankName }
                            val finalCard = NumberFormatUtils.toEnglishDigits(cardNumber).trim().ifBlank { transaction.cardNumber }
                            val finalTime = NumberFormatUtils.toEnglishDigits(timeString).trim().ifBlank { transaction.timeString }

                            onSaveUpdate(
                                transaction.copy(
                                    bankName = finalBank,
                                    cardNumber = finalCard,
                                    type = txType,
                                    amount = finalAmount,
                                    balance = finalBalance,
                                    shamsiDate = normalizedDate,
                                    timeString = finalTime,
                                    timestamp = updatedTimestamp,
                                    category = if (txType == "TRANSFER") "انتقال" else selectedCategory,
                                    description = description.trim()
                                )
                            )
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.6f).testTag("save_transaction_button")
                    ) {
                        Text("ذخیره اصلاحات", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
