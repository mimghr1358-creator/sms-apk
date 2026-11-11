package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ParsedSmsResult
import com.example.data.parser.SampleBankMessages
import com.example.ui.MainViewModel
import com.example.ui.components.getCategoryStyling
import com.example.ui.theme.ColorExpense
import com.example.ui.theme.ColorIncome
import com.example.util.NumberFormatUtils

@Composable
fun SmsParserScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val smsInput by viewModel.smsInput.collectAsState()
    val isBulkMode by viewModel.isBulkMode.collectAsState()
    val parsedResults by viewModel.parsedResults.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("sms_parser_screen")
    ) {
        // Scrollable content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Info & Mode Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "تحلیل و ثبت هوشمند پیامک بانکی",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "پیامک بانک را کپی و اینجا پیست کنید تا خودکار اعمال شود",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "گروهی",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Switch(
                        checked = isBulkMode,
                        onCheckedChange = {
                            viewModel.isBulkMode.value = it
                            viewModel.parseCurrentInput()
                        },
                        modifier = Modifier.testTag("bulk_mode_switch")
                    )
                }
            }

            // Quick Samples Chips
            Text(
                text = "نمونه پیامک‌های پیش‌فرض بانک‌ها (جهت آزمایش سریع):",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SampleBankMessages.samples.forEach { sample ->
                    SuggestionChip(
                        onClick = { viewModel.loadSample(sample) },
                        label = { Text(sample.title, fontSize = 12.sp) },
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }

            // Paste Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            val text = clip.getItemAt(0).text?.toString() ?: ""
                            viewModel.onSmsInputChanged(text)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("paste_clipboard_button")
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("چسباندن از کلیپ‌بورد")
                }

                if (smsInput.isNotBlank()) {
                    FilledTonalButton(
                        onClick = { viewModel.onSmsInputChanged("") },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("پاک کردن")
                    }
                }
            }

            // Multiline SMS Input Field
            OutlinedTextField(
                value = smsInput,
                onValueChange = { viewModel.onSmsInputChanged(it) },
                label = { Text(if (isBulkMode) "متن چندین پیامک بانکی را اینجا وارد کنید..." else "متن پیامک بانکی را اینجا جای‌گذاری (Paste) کنید...") },
                placeholder = {
                    Text("مثال:\nبانک ملت\nبرداشت: 450,000 ریال\nاز: 1234\nمانده: 12,350,000 ریال\nخرید از فروشگاه افق کوروش")
                },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sms_input_field")
            )

            // Live Preview Card
            if (parsedResults.isNotEmpty()) {
                Text(
                    text = "اطلاعات استخراج شده از پیامک (شناسایی هوشمند):",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                parsedResults.forEachIndexed { index, result ->
                    ParsedResultCard(
                        result = result,
                        onSave = { viewModel.saveSingleParsed(result) }
                    )
                }
            }
        }

        // Bottom Action Button
        if (parsedResults.isNotEmpty() && parsedResults.any { it.isValid }) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    if (isBulkMode) {
                        viewModel.saveAllParsed()
                    } else {
                        parsedResults.firstOrNull()?.let { viewModel.saveSingleParsed(it) }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_parsed_sms_button")
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isBulkMode) "تایید و ثبت همه پیامک‌ها (${NumberFormatUtils.toPersianDigits(parsedResults.size.toString())} مورد)"
                    else "تایید و ثبت تراکنش در حسابداری",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun ParsedResultCard(
    result: ParsedSmsResult,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDeposit = result.type == "DEPOSIT"
    val (badgeColor, badgeBgColor, icon) = getCategoryStyling(result.category, isDeposit)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (result.isValid) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Status and Category row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Category badge
                Surface(
                    color = badgeBgColor,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(imageVector = icon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(16.dp))
                        Text(
                            text = "دسته‌بندی: ${result.category}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeColor
                        )
                    }
                }

                // Type badge
                Surface(
                    color = if (isDeposit) ColorIncome.copy(alpha = 0.15f) else ColorExpense.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (isDeposit) "واریز (درآمد)" else "برداشت (هزینه)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isDeposit) ColorIncome else ColorExpense,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Amount row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "مبلغ شناسایی شده:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "${NumberFormatUtils.formatWithCommas(result.amountTomans)} تومان",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (isDeposit) ColorIncome else ColorExpense
                    )
                )
            }

            // Bank and Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "بانک: ${result.bankName}", style = MaterialTheme.typography.bodySmall)
                Text(text = "کارت/حساب: ${NumberFormatUtils.toPersianDigits(result.cardNumber)}", style = MaterialTheme.typography.bodySmall)
            }

            // Description / Merchant
            if (result.description.isNotBlank()) {
                Text(
                    text = "بابت / فروشگاه: ${result.description}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Balance if present
            if (result.balanceTomans != null) {
                Text(
                    text = "مانده موجودی: ${NumberFormatUtils.formatWithCommas(result.balanceTomans)} تومان",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Date & Time
            Text(
                text = "زمان: ${NumberFormatUtils.toPersianDigits(result.shamsiDate)} ساعت ${NumberFormatUtils.toPersianDigits(result.timeString)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Error notice if invalid
            if (!result.isValid) {
                Text(
                    text = result.errorMessage ?: "خطا در استخراج پیامک",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
