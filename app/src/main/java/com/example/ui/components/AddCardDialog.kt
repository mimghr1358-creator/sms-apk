package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.BankCard
import com.example.util.NumberFormatUtils

@Composable
fun AddCardDialog(
    initialCard: BankCard? = null,
    onDismiss: () -> Unit,
    onSave: (BankCard) -> Unit
) {
    var bankName by remember(initialCard) { mutableStateOf(initialCard?.bankName ?: "بانک ملت") }
    var cardNumber by remember(initialCard) { mutableStateOf(initialCard?.cardNumber ?: "") }
    var cardTitle by remember(initialCard) { mutableStateOf(initialCard?.cardTitle ?: "") }
    var balanceText by remember(initialCard) { mutableStateOf(if (initialCard != null) initialCard.currentBalance.toString() else "") }
    var selectedColorHex by remember(initialCard) { mutableStateOf(initialCard?.colorHex ?: "#1E3A8A") }

    val parsedBalance = NumberFormatUtils.extractCleanNumber(balanceText) ?: 0L
    val isBalanceValid = parsedBalance > 0L

    val colorOptions = listOf(
        "#1E3A8A", // Deep Navy
        "#B91C1C", // Red
        "#047857", // Emerald
        "#581C87", // Purple
        "#0284C7", // Cyan (Blu)
        "#C2410C", // Amber/Orange
        "#0F172A"  // Dark Slate
    )

    val banksList = listOf(
        "بانک رفاه", "بانک ملت", "بانک مهر", "بانک ملی", "بلوبانک", "بانک سامان",
        "بانک پاسارگاد", "بانک رسالت", "بانک تجارت", "بانک صادرات", "بانک سپه",
        "بانک کشاورزی", "بانک آینده", "بانک شهر", "بانک مسکن", "بانک پارسیان"
    )

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("add_edit_card_dialog")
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
                    Text(
                        text = if (initialCard != null) "ویرایش نام بانک و مشخصات کارت" else "افزودن کارت بانکی جدید",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "بستن")
                    }
                }

                // Bank Name Input
                OutlinedTextField(
                    value = bankName,
                    onValueChange = { bankName = it },
                    label = { Text("نام بانک (مثال: بانک رفاه، بانک ملت)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("bank_name_input")
                )

                // Quick Select Bank Name Chips
                Text(
                    text = "انتخاب سریع نام بانک:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("bank_name_quick_chips"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    banksList.forEach { bank ->
                        FilterChip(
                            selected = bankName.trim() == bank,
                            onClick = {
                                val oldBank = bankName.trim()
                                bankName = bank
                                if (cardTitle.isBlank() || cardTitle == "حساب $oldBank" || cardTitle == "کارت $oldBank") {
                                    cardTitle = "حساب $bank"
                                }
                            },
                            label = { Text(bank, fontSize = 11.sp) },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }

                // Card Number (4 digits or full)
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it.take(16) },
                    label = { Text("۴ رقم آخر کارت یا شماره حساب") },
                    placeholder = { Text("مثال: 70832304") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("card_number_input")
                )

                // Card Title
                OutlinedTextField(
                    value = cardTitle,
                    onValueChange = { cardTitle = it },
                    label = { Text("عنوان کارت یا حساب (مثال: حساب حقوق)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("card_title_input")
                )

                // Current Balance (must be > 0)
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("موجودی فعلی (ریال)") },
                    placeholder = { Text("مثال: 50000000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = balanceText.isNotBlank() && !isBalanceValid,
                    supportingText = {
                        if (!isBalanceValid) {
                            Text(
                                text = "موجودی باید بیشتر از صفر ریال باشد (حساب با موجودی صفر ثبت نمی‌شود)",
                                color = if (balanceText.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "معادل: ${NumberFormatUtils.formatWithCommas(parsedBalance)} ریال",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("card_balance_input")
                )

                // Color picker
                Text(
                    text = "رنگ کارت:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    colorOptions.forEach { hex ->
                        val color = Color(android.graphics.Color.parseColor(hex))
                        val isSelected = selectedColorHex == hex
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(color)
                                .clickable { selectedColorHex = hex }
                                .then(
                                    if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        val cleanBank = bankName.trim()
                        val cleanCardNum = cardNumber.trim()
                        val defaultTitle = if (cleanCardNum.length > 4) "حساب $cleanBank" else "کارت $cleanBank"
                        val updatedTitle = when {
                            cardTitle.isBlank() -> defaultTitle
                            initialCard != null && (cardTitle.trim() == "حساب ${initialCard.bankName}" || cardTitle.trim() == "کارت ${initialCard.bankName}") && cleanBank != initialCard.bankName -> defaultTitle
                            else -> cardTitle.trim()
                        }
                        val card = initialCard?.copy(
                            bankName = cleanBank,
                            cardNumber = cleanCardNum,
                            cardTitle = updatedTitle,
                            colorHex = selectedColorHex,
                            currentBalance = parsedBalance
                        ) ?: BankCard(
                            bankName = cleanBank,
                            cardNumber = cleanCardNum,
                            cardTitle = updatedTitle,
                            colorHex = selectedColorHex,
                            currentBalance = parsedBalance
                        )
                        onSave(card)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("save_card_button"),
                    enabled = bankName.isNotBlank() && cardNumber.isNotBlank() && isBalanceValid
                ) {
                    Text(if (initialCard != null) "ذخیره تغییرات کارت" else "ثبت کارت جدید", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
