package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
    onRequestSmsPermissions: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val smsInput by viewModel.smsInput.collectAsState()
    val isBulkMode by viewModel.isBulkMode.collectAsState()
    val parsedResults by viewModel.parsedResults.collectAsState()
    val hasSmsPermissions by viewModel.hasSmsPermissions.collectAsState()
    val isAutoSmsEnabled by viewModel.isAutoSmsEnabled.collectAsState()
    val isSyncingSms by viewModel.isSyncingSms.collectAsState()

    var selectedResultForConfirm by remember { mutableStateOf<ParsedSmsResult?>(null) }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "تحلیل و ثبت هوشمند پیامک بانکی",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "دریافت خودکار از گوشی یا جای‌گذاری دستی پیامک",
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

            // Automatic SMS Capture & Inbox Sync Card
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth().testTag("auto_sms_control_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دریافت خودکار پیامک‌های بانکی جدید",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = if (!hasSmsPermissions) "نیازمند مجوز دسترسی به پیامک"
                                else if (isAutoSmsEnabled) "فعال — پیامک‌های جدید خودکار ثبت می‌شوند"
                                else "غیرفعال شده توسط کاربر",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!hasSmsPermissions) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = hasSmsPermissions && isAutoSmsEnabled,
                            onCheckedChange = { checked ->
                                if (checked && !hasSmsPermissions) {
                                    onRequestSmsPermissions()
                                } else {
                                    viewModel.setAutoSmsEnabled(context, checked)
                                }
                            },
                            modifier = Modifier.testTag("auto_sms_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!hasSmsPermissions) {
                            Button(
                                onClick = onRequestSmsPermissions,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("دادن مجوز پیامک", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("تنظیمات دسترسی", fontSize = 12.sp)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { viewModel.syncInboxBankSms(context, sinceDays = 7, silent = false) },
                                enabled = !isSyncingSms,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("sync_7_days_button")
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isSyncingSms) "در حال دریافت..." else "دریافت ۷ روز اخیر", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { viewModel.syncInboxBankSms(context, sinceDays = 30, silent = false) },
                                enabled = !isSyncingSms,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("sync_30_days_button")
                            ) {
                                Text("۳۰ روز اخیر", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Explanatory Banner for Bank Learning
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Psychology,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "سیستم یادگیری خودکار: با تایید و ذخیره مشخصات یک نمونه پیامک از هر بانک، الگوی آن بانک ذخیره شده و پیامک‌های بعدی به صورت اتوماتیک شناسایی و ثبت می‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            // Quick Samples Chips
            Text(
                text = "نمونه پیامک‌های آماده (برای تست سریع روی هر کدام بزنید):",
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
                    Text("مثال:\n300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168")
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
                        onUpdate = { updated -> viewModel.updateParsedResult(index, updated) },
                        onSave = { viewModel.saveSingleParsed(result) },
                        onTrainTemplate = { selectedResultForConfirm = result }
                    )
                }
            }
        }

        // Bottom Action Button
        if (parsedResults.isNotEmpty() && parsedResults.any { it.isValid }) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isBulkMode && parsedResults.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { selectedResultForConfirm = parsedResults.first() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("train_template_dialog_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("اصلاح و آموزش قالب", fontSize = 13.sp)
                    }
                }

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
                        .weight(1.4f)
                        .height(52.dp)
                        .testTag("save_parsed_sms_button")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBulkMode) "تایید و ثبت همه (${NumberFormatUtils.toPersianDigits(parsedResults.size.toString())} مورد)"
                        else "تایید و ثبت تراکنش",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Template Confirmation and Training Dialog
    selectedResultForConfirm?.let { resultToConfirm ->
        com.example.ui.components.BankTemplateConfirmDialog(
            initialResult = resultToConfirm,
            onDismiss = { selectedResultForConfirm = null },
            onConfirmAndSaveTemplate = { updatedResult, saveAsTemplate ->
                viewModel.saveTemplateAndTransaction(updatedResult, saveAsTemplate)
                selectedResultForConfirm = null
            }
        )
    }
}

@Composable
fun ParsedResultCard(
    result: ParsedSmsResult,
    onUpdate: (ParsedSmsResult) -> Unit,
    onSave: () -> Unit,
    onTrainTemplate: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDeposit = result.type == "DEPOSIT"
    val (badgeColor, badgeBgColor, icon) = getCategoryStyling(result.category, isDeposit)
    val categories = listOf("هزینه", "خرید", "انتقال", "درآمد", "سایر")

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
            // Matched Template Badge or Unknown Bank Warning
            if (!result.matchedTemplateTitle.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "الگوی تطبیق‌یافته: ${result.matchedTemplateTitle}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            } else if (result.bankName == "نامشخص") {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "نام بانک شناسایی نشد — روی «اصلاح و آموزش قالب» بزنید تا برای پیامک‌های بعدی ذخیره شود.",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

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

            // Quick Category selector chips
            Text(
                text = "انتخاب دسته‌بندی:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = result.category == cat,
                        onClick = {
                            val updatedType = when (cat) {
                                "درآمد" -> "DEPOSIT"
                                "هزینه", "خرید" -> "WITHDRAWAL"
                                else -> result.type
                            }
                            onUpdate(result.copy(category = cat, type = updatedType))
                        },
                        label = { Text(cat, fontSize = 11.sp) },
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            }

            HorizontalDivider()

            // Amount row (strictly in Rials)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "مبلغ تراکنش:",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "${NumberFormatUtils.formatWithCommas(result.amountRials)} ریال",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = if (isDeposit) ColorIncome else ColorExpense,
                            fontSize = 17.sp
                        )
                    )
                }

                // Show Toman->Rial conversion info & quick switcher if original SMS was in Tomans or user wants to toggle ×10
                if (result.originalAmount > 0 && result.isTomanConverted) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "(تبدیل‌شده از ${NumberFormatUtils.formatWithCommas(result.originalAmount)} تومان به ریال)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                val currentlyConverted = result.amountRials == result.originalAmount * 10L
                                val newAmount = if (currentlyConverted) result.originalAmount else result.originalAmount * 10L
                                onUpdate(result.copy(amountRials = newAmount, isTomanConverted = !currentlyConverted))
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = "استفاده از عدد مستقیم (${NumberFormatUtils.formatWithCommas(result.originalAmount)} ریال)",
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Bank and Card
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "بانک: ${result.bankName}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    text = "حساب/کارت: ${NumberFormatUtils.toPersianDigits(result.cardNumber)}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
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
            if (result.balanceRials != null) {
                Text(
                    text = "مانده موجودی: ${NumberFormatUtils.formatWithCommas(result.balanceRials)} ریال",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Date & Time with quick edit action
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "تاریخ و ساعت: ${NumberFormatUtils.toPersianDigits(result.shamsiDate)} - ${NumberFormatUtils.toPersianDigits(result.timeString)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                    if (onTrainTemplate != null) {
                        TextButton(
                            onClick = onTrainTemplate,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("اصلاح", fontSize = 11.sp)
                        }
                    }
                }
            }

            // Error notice if invalid
            if (!result.isValid) {
                Text(
                    text = result.errorMessage ?: "خطا در استخراج پیامک",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Card Action Buttons (Train Template / Fast Save)
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onTrainTemplate != null) {
                    OutlinedButton(
                        onClick = onTrainTemplate,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("اصلاح و آموزش قالب", fontSize = 12.sp)
                    }
                }

                if (result.isValid) {
                    Button(
                        onClick = onSave,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ثبت سریع", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
