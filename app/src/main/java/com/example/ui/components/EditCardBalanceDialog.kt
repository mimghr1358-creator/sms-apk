package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.BankCard
import com.example.util.NumberFormatUtils

@Composable
fun EditCardBalanceDialog(
    card: BankCard,
    onDismiss: () -> Unit,
    onSaveBalance: (newBalance: Long) -> Unit
) {
    var balanceText by remember { mutableStateOf(if (card.currentBalance > 0) card.currentBalance.toString() else "") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("edit_card_balance_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "تنظیم و ویرایش مانده حساب",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "${card.bankName} (${NumberFormatUtils.toPersianDigits(card.cardNumber)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "بستن")
                    }
                }

                HorizontalDivider()

                Text(
                    text = "مانده فعلی این حساب یا کارت را به ریال وارد کنید. با ثبت هر پیامک جدید نیز مانده به صورت خودکار بروزرسانی می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Input Field
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("موجودی مانده (ریال)") },
                    placeholder = { Text("مثال: ۴۵۰۰۰۰۰۰۰") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = {
                        val num = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                        Text(
                            text = "معادل: ${NumberFormatUtils.formatWithCommas(num)} ریال (${NumberFormatUtils.formatWithCommas(num / 10L)} تومان)",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_balance_input")
                )

                // Quick Increment Chips
                Text(
                    text = "افزایش / تنظیم سریع (ریال):",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "+۱ میلیون" to 1_000_000L,
                        "+۱۰ میلیون" to 10_000_000L,
                        "+۵۰ میلیون" to 50_000_000L,
                        "+۱۰۰ میلیون" to 100_000_000L
                    ).forEach { (label, addAmount) ->
                        SuggestionChip(
                            onClick = {
                                val current = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                                balanceText = (current + addAmount).toString()
                            },
                            label = { Text(label, fontSize = 11.sp) },
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }

                val parsedNum = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                if (parsedNum <= 0L) {
                    Text(
                        text = "توجه: کارت‌ها و حساب‌های با موجودی صفر نگهداری نمی‌شوند (موجودی باید بیشتر از صفر باشد).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("انصراف")
                    }

                    Button(
                        onClick = {
                            val cleanAmount = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                            onSaveBalance(cleanAmount)
                        },
                        enabled = parsedNum > 0L,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("confirm_save_balance_button")
                    ) {
                        Text("ذخیره موجودی", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
