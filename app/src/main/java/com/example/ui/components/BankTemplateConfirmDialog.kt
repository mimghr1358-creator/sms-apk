package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.ParsedSmsResult
import com.example.ui.theme.ColorExpense
import com.example.ui.theme.ColorIncome
import com.example.util.NumberFormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankTemplateConfirmDialog(
    initialResult: ParsedSmsResult,
    onDismiss: () -> Unit,
    onConfirmAndSaveTemplate: (ParsedSmsResult, saveAsTemplate: Boolean) -> Unit
) {
    var bankName by remember { mutableStateOf(initialResult.bankName) }
    var cardNumber by remember { mutableStateOf(initialResult.cardNumber) }
    var isDeposit by remember { mutableStateOf(initialResult.type == "DEPOSIT") }
    var amountText by remember { mutableStateOf(initialResult.amountTomans.toString()) }
    var balanceText by remember { mutableStateOf(initialResult.balanceTomans?.toString() ?: "") }
    var shamsiDate by remember { mutableStateOf(initialResult.shamsiDate) }
    var timeString by remember { mutableStateOf(initialResult.timeString) }
    var selectedCategory by remember { mutableStateOf(initialResult.category) }
    var description by remember { mutableStateOf(initialResult.description) }
    var saveAsTemplate by remember { mutableStateOf(true) }

    val categories = listOf("هزینه", "خرید", "انتقال", "درآمد", "سایر")
    val popularBanks = listOf("بانک ملت", "بانک ملی", "بلوبانک", "بانک سامان", "بانک پاسارگاد", "بانک تجارت", "بانک صادرات", "بانک سپه", "بانک رسالت")

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "تایید و آموزش قالب پیامک بانک",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "اطلاعات استخراج‌شده را بررسی و در صورت نیاز اصلاح کنید",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "بستن")
                    }
                }

                HorizontalDivider()

                // 1. Bank Name Selection
                Text(
                    text = "۱. نام بانک فرستنده:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("نام بانک") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("template_bank_input")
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

                // 2. Card/Account Number
                Text(
                    text = "۲. شماره کارت یا شماره حساب:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it },
                    label = { Text("شماره کارت یا ۴ رقم آخر") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("template_card_input")
                )

                // 3. Transaction Type (Deposit vs Withdrawal)
                Text(
                    text = "۳. نوع تراکنش:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isDeposit,
                        onClick = {
                            isDeposit = false
                            if (selectedCategory == "درآمد") selectedCategory = "هزینه"
                        },
                        label = { Text("برداشت از حساب (هزینه)", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorExpense.copy(alpha = 0.15f),
                            selectedLabelColor = ColorExpense
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = isDeposit,
                        onClick = {
                            isDeposit = true
                            if (selectedCategory == "هزینه" || selectedCategory == "خرید") selectedCategory = "درآمد"
                        },
                        label = { Text("واریز به حساب (درآمد)", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorIncome.copy(alpha = 0.15f),
                            selectedLabelColor = ColorIncome
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 4. Amount
                Text(
                    text = "۴. مبلغ تراکنش (به تومان):",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("مبلغ به تومان") },
                    supportingText = {
                        val num = NumberFormatUtils.extractCleanNumber(amountText) ?: 0L
                        Text("نمایش: ${NumberFormatUtils.formatWithCommas(num)} تومان (معادل ${NumberFormatUtils.formatWithCommas(num * 10L)} ریال)")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("template_amount_input")
                )

                // 5. Balance
                Text(
                    text = "۵. مانده حساب پس از تراکنش (اختیاری):",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("مانده به تومان") },
                    supportingText = {
                        val num = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                        if (num > 0) Text("نمایش: ${NumberFormatUtils.formatWithCommas(num)} تومان")
                        else Text("در صورت عدم درج در پیامک، خالی بگذارید")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // 6. Date & Time
                Text(
                    text = "۶. تاریخ و ساعت:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = shamsiDate,
                        onValueChange = { shamsiDate = it },
                        label = { Text("تاریخ شمسی (۱۴۰۵/۰۸/۲۱)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = timeString,
                        onValueChange = { timeString = it },
                        label = { Text("ساعت (۱۴:۲۷)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 7. Category
                Text(
                    text = "۷. دسته‌بندی پیش‌فرض:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }

                // Checkbox: Save template for future auto-detection
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = saveAsTemplate,
                            onCheckedChange = { saveAsTemplate = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ذخیره به عنوان قالب دائمی $bankName جهت شناسایی خودکار پیامک‌های بعدی",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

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
                            val cleanAmount = NumberFormatUtils.extractCleanNumber(amountText) ?: 0L
                            val cleanBalance = NumberFormatUtils.extractCleanNumber(balanceText)
                            val updated = initialResult.copy(
                                bankName = bankName.trim().ifBlank { "بانک من" },
                                cardNumber = cardNumber.trim().ifBlank { "کارت اصلی" },
                                type = if (isDeposit) "DEPOSIT" else "WITHDRAWAL",
                                amountTomans = cleanAmount,
                                balanceTomans = cleanBalance,
                                shamsiDate = shamsiDate.trim(),
                                timeString = timeString.trim(),
                                category = selectedCategory,
                                description = description.ifBlank { if (isDeposit) "واریز به حساب $bankName" else "برداشت از حساب $bankName" },
                                isValid = cleanAmount > 0
                            )
                            onConfirmAndSaveTemplate(updated, saveAsTemplate)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.8f).testTag("confirm_template_save_button")
                    ) {
                        Icon(Icons.Default.Savings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تایید و ذخیره الگو")
                    }
                }
            }
        }
    }
}
