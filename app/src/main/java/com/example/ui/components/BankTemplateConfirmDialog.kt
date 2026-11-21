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
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankTemplateConfirmDialog(
    initialResult: ParsedSmsResult,
    onDismiss: () -> Unit,
    onConfirmAndSaveTemplate: (ParsedSmsResult, saveAsTemplate: Boolean) -> Unit
) {
    var bankName by remember { mutableStateOf(if (initialResult.bankName == "نامشخص") "" else initialResult.bankName) }
    var cardNumber by remember { mutableStateOf(initialResult.cardNumber) }
    var isDeposit by remember { mutableStateOf(initialResult.type == "DEPOSIT") }
    var isRialBank by remember { mutableStateOf(!initialResult.isTomanConverted) }
    var amountText by remember { mutableStateOf(initialResult.amountRials.toString()) }
    var balanceText by remember { mutableStateOf(initialResult.balanceRials?.toString() ?: "") }
    var shamsiDate by remember { mutableStateOf(initialResult.shamsiDate) }
    var timeString by remember { mutableStateOf(initialResult.timeString) }
    var selectedCategory by remember { mutableStateOf(initialResult.category) }
    var description by remember { mutableStateOf(initialResult.description) }
    var saveAsTemplate by remember { mutableStateOf(true) }
    var dateError by remember { mutableStateOf<String?>(null) }

    val categories = listOf("هزینه", "خرید", "انتقال", "درآمد", "سایر")
    val popularBanks = listOf(
        "بانک مهر", "بانک ملت", "بانک رفاه", "بانک ملی", "بلوبانک",
        "بانک سامان", "بانک پاسارگاد", "بانک تجارت", "بانک صادرات", "بانک سپه", "بانک رسالت"
    )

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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "اصلاح، تایید و آموزش قالب بانک",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "تاریخ، بانک، حساب و نوع تراکنش را بررسی و اصلاح کنید",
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
                    text = "۱. نام بانک:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("نام بانک (مثال: بانک مهر)") },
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
                    text = "۲. شماره حساب یا کارت:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it },
                    label = { Text("شماره حساب کامل یا کارت") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("template_card_input")
                )

                // 3. Transaction Type (Deposit vs Withdrawal)
                Text(
                    text = "۳. نوع تراکنش (+ واریز / - برداشت):",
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
                        label = { Text("برداشت (-)", fontWeight = FontWeight.Bold) },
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
                        label = { Text("واریز (+)", fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ColorIncome.copy(alpha = 0.15f),
                            selectedLabelColor = ColorIncome
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 4. SMS Currency Unit per bank
                Text(
                    text = "۴. واحد اعداد در پیامک این بانک:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isRialBank,
                        onClick = {
                            if (!isRialBank) {
                                isRialBank = true
                                if (initialResult.originalAmount > 0L) {
                                    amountText = initialResult.originalAmount.toString()
                                } else {
                                    val currentAmt = NumberFormatUtils.extractCleanNumber(amountText)
                                    if (currentAmt != null && currentAmt >= 10L) {
                                        amountText = (currentAmt / 10L).toString()
                                    }
                                }
                                val currentBal = NumberFormatUtils.extractCleanNumber(balanceText)
                                if (currentBal != null && currentBal >= 10L) {
                                    balanceText = (currentBal / 10L).toString()
                                }
                            }
                        },
                        label = { Text("ریال (عدد مستقیم)", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isRialBank,
                        onClick = {
                            if (isRialBank) {
                                isRialBank = false
                                if (initialResult.originalAmount > 0L) {
                                    amountText = (initialResult.originalAmount * 10L).toString()
                                } else {
                                    val currentAmt = NumberFormatUtils.extractCleanNumber(amountText)
                                    if (currentAmt != null) amountText = (currentAmt * 10L).toString()
                                }
                                val currentBal = NumberFormatUtils.extractCleanNumber(balanceText)
                                if (currentBal != null) {
                                    balanceText = (currentBal * 10L).toString()
                                }
                            }
                        },
                        label = { Text("تومان (تبدیل ×۱۰ به ریال)", fontSize = 11.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // 5. Amount
                Text(
                    text = "۵. مبلغ تراکنش (به ریال):",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("مبلغ به ریال") },
                    supportingText = {
                        val num = NumberFormatUtils.extractCleanNumber(amountText) ?: 0L
                        Text("نمایش: ${NumberFormatUtils.formatWithCommas(num)} ریال")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("template_amount_input")
                )

                // 6. Balance
                Text(
                    text = "۶. مانده حساب پس از تراکنش (ریال):",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("مانده به ریال") },
                    supportingText = {
                        val num = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
                        if (num > 0) Text("نمایش: ${NumberFormatUtils.formatWithCommas(num)} ریال")
                        else Text("در صورت عدم درج در پیامک، خالی بگذارید")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // 7. Date & Time
                Text(
                    text = "۷. اصلاح تاریخ شمسی و ساعت:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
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
                        label = { Text("تاریخ (۱۴۰۵/۰۸/۲۴)") },
                        isError = dateError != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f).testTag("template_date_input")
                    )
                    OutlinedTextField(
                        value = timeString,
                        onValueChange = { timeString = it },
                        label = { Text("ساعت (۱۷:۳۸)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("template_time_input")
                    )
                }
                if (dateError != null) {
                    Text(
                        text = dateError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // 8. Category & Description
                Text(
                    text = "۸. دسته‌بندی و توضیحات:",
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
                            onClick = {
                                selectedCategory = cat
                                if (cat == "درآمد") isDeposit = true
                                else if (cat == "هزینه" || cat == "خرید") isDeposit = false
                            },
                            label = { Text(cat) }
                        )
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("بابت / توضیحات") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Checkbox: Save template for future auto-detection
                val effectiveBankLabel = bankName.trim().ifBlank { "این بانک" }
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
                            text = "ذخیره به عنوان الگوی دائمی $effectiveBankLabel (پیامک‌های بعدی این بانک خودکار شناسایی و اعمال می‌شوند)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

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
                            val normalizedDate = JalaliCalendar.normalizeShamsiDate(shamsiDate)
                            val parsedTs = if (normalizedDate != null) {
                                JalaliCalendar.parseShamsiToTimestamp(normalizedDate, timeString)
                            } else null

                            if (normalizedDate == null || parsedTs == null) {
                                dateError = "فرمت تاریخ باید به شکل 1405/08/24 باشد"
                                return@Button
                            }

                            val cleanAmount = NumberFormatUtils.extractCleanNumber(amountText) ?: 0L
                            val cleanBalance = NumberFormatUtils.extractCleanNumber(balanceText)
                            val finalBank = bankName.trim().ifBlank { "بانک من" }
                            val finalCard = NumberFormatUtils.toEnglishDigits(cardNumber).trim().ifBlank { "کارت اصلی" }
                            val engTime = NumberFormatUtils.toEnglishDigits(timeString).trim().ifBlank { "12:00" }

                            val updated = initialResult.copy(
                                bankName = finalBank,
                                cardNumber = finalCard,
                                type = if (isDeposit) "DEPOSIT" else "WITHDRAWAL",
                                amountRials = cleanAmount,
                                balanceRials = cleanBalance,
                                shamsiDate = normalizedDate,
                                timeString = engTime,
                                timestamp = parsedTs,
                                category = selectedCategory,
                                isTomanConverted = !isRialBank,
                                description = description.trim().ifBlank {
                                    if (isDeposit) "واریز به حساب $finalBank" else "برداشت از حساب $finalBank"
                                },
                                isValid = cleanAmount > 0
                            )
                            onConfirmAndSaveTemplate(updated, saveAsTemplate)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.8f).testTag("confirm_template_save_button")
                    ) {
                        Icon(Icons.Default.Savings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تایید و ذخیره")
                    }
                }
            }
        }
    }
}
