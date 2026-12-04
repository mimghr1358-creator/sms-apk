package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BankCard
import com.example.data.model.DateRangeFilter
import com.example.data.model.Transaction
import com.example.data.update.AppUpdateState
import com.example.ui.MainViewModel
import com.example.ui.components.AddCardDialog
import com.example.ui.components.BankCardItem
import com.example.ui.components.DashboardTodayChartsSection
import com.example.ui.components.EditCardBalanceDialog
import com.example.ui.components.TransactionItemCard
import com.example.ui.theme.*
import com.example.util.NumberFormatUtils

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onNavigateToTab: (Int) -> Unit,
    onSelectTransaction: (Transaction) -> Unit,
    onAddCardClick: () -> Unit,
    onRequestSmsPermissions: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transactions by viewModel.allTransactions.collectAsState()
    val cards by viewModel.allCards.collectAsState()
    val totalAccountsBalance by viewModel.totalAccountsBalance.collectAsState()
    val bankSummaries by viewModel.allBankSummaries.collectAsState()
    val todaySummary by viewModel.todaySummary.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val isUpdateBannerDismissed by viewModel.isUpdateBannerDismissed.collectAsState()
    val hasSmsPermissions by viewModel.hasSmsPermissions.collectAsState()
    val isAutoSmsEnabled by viewModel.isAutoSmsEnabled.collectAsState()
    val isSyncingSms by viewModel.isSyncingSms.collectAsState()
    val isRecalculating by viewModel.isRecalculatingFinancials.collectAsState()
    val selectedSummaryMonth by viewModel.selectedSummaryMonth.collectAsState()
    val availableSummaryMonths by viewModel.availableSummaryMonths.collectAsState()
    val summaryMonthIncome by viewModel.summaryMonthIncome.collectAsState()
    val summaryMonthExpense by viewModel.summaryMonthExpense.collectAsState()

    var editingCardForBalance by remember { mutableStateOf<BankCard?>(null) }
    var editingCardForDetails by remember { mutableStateOf<BankCard?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // -1. In-App GitHub Updater Banner (UpdateAvailable / Downloading / ReadyToInstall)
        val shouldShowUpdateBanner = when (updateState) {
            is AppUpdateState.UpdateAvailable -> !isUpdateBannerDismissed
            is AppUpdateState.Downloading -> true
            is AppUpdateState.ReadyToInstall -> true
            else -> false
        }
        if (shouldShowUpdateBanner) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth().testTag("github_update_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (val uState = updateState) {
                            is AppUpdateState.UpdateAvailable -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SystemUpdate,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Column {
                                            Text(
                                                text = "نسخه جدید ${NumberFormatUtils.toPersianDigits(uState.latestVersionName)} آماده بروزرسانی است",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                            Text(
                                                text = when (uState.isSignatureCompatible) {
                                                    true -> "امضای دیجیتال منطبق است — دانلود و نصب مستقیم در برنامه بدون پاک شدن داده‌ها"
                                                    false -> "امضای نسخه فعلی با کلید جدید متفاوت است؛ در صورت خطای نصب، یک بار نسخه قبلی را حذف و نسخه جدید را نصب کنید."
                                                    null -> "اتصال مستقیم به گیتهاب و بروزرسانی خودکار از درون برنامه"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { viewModel.dismissUpdateBanner() },
                                        modifier = Modifier.testTag("dismiss_update_banner_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "بستن اعلان",
                                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { viewModel.downloadAndInstallUpdate(context, uState) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .heightIn(min = 48.dp)
                                            .testTag("download_github_update_button")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("دانلود و بروزرسانی در برنامه", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.openUpdateDownload(context, uState.downloadUrl) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("مرورگر", fontSize = 12.sp)
                                    }
                                }
                            }
                            is AppUpdateState.Downloading -> {
                                Text(
                                    text = "در حال دانلود نسخه ${NumberFormatUtils.toPersianDigits(uState.latestVersionName)} از گیتهاب...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                if (uState.progressPercent >= 0) {
                                    LinearProgressIndicator(
                                        progress = { uState.progressPercent / 100f },
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                                    )
                                    val dlMb = String.format(java.util.Locale.US, "%.1f", uState.downloadedBytes / (1024f * 1024f))
                                    val totMb = if (uState.totalBytes > 0) String.format(java.util.Locale.US, "%.1f", uState.totalBytes / (1024f * 1024f)) else "..."
                                    Text(
                                        text = "${NumberFormatUtils.toPersianDigits(uState.progressPercent.toString())}٪ (${NumberFormatUtils.toPersianDigits(dlMb)} / ${NumberFormatUtils.toPersianDigits(totMb)} مگابایت)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                            is AppUpdateState.ReadyToInstall -> {
                                Text(
                                    text = "نسخه ${NumberFormatUtils.toPersianDigits(uState.latestVersionName)} دانلود شد و آماده نصب است",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Button(
                                    onClick = { viewModel.installReadyUpdate(context) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("install_ready_update_button")
                                ) {
                                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("نصب نسخه جدید", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }

        // 0. Auto SMS Status & Activation Banner
        item {
            if (!hasSmsPermissions) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("sms_permission_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MarkEmailUnread,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "دریافت خودکار پیامک‌های بانکی غیرفعال است",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Text(
                            text = "برای ورود خودکار پیامک‌های جدید بانک بدون نیاز به کپی کردن، مجوز دریافت و خواندن پیامک را تایید کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onRequestSmsPermissions,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.2f).testTag("grant_sms_permission_button")
                            ) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فعال‌سازی مجوز پیامک", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("تنظیمات گوشی", fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth().testTag("auto_sms_active_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isAutoSmsEnabled) Icons.Default.MarkEmailRead else Icons.Default.PauseCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isAutoSmsEnabled) "دریافت خودکار پیامک‌های جدید فعال است"
                                else "دریافت خودکار پیامک متوقف است",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        TextButton(
                            onClick = { viewModel.syncInboxBankSms(context, sinceDays = 7, silent = false) },
                            enabled = !isSyncingSms
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isSyncingSms) "در حال بررسی..." else "همگام‌سازی", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 1. Overall Account Balance & Liquidity Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("summary_card"),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(PrimaryDark, PrimaryBlue)
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "مجموع موجودی در دسترس حساب‌ها",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = "مانده نقدی کل کارت‌های بانکی ثبت‌شده",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color.White.copy(alpha = 0.7f)
                                    )
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "${NumberFormatUtils.toPersianDigits(cards.size.toString())} حساب",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = NumberFormatUtils.formatWithCommas(totalAccountsBalance),
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 32.sp
                                )
                            )
                            Text(
                                text = "ریال",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Month Selector for Deposit/Withdrawal Basis (Defaults to Current Shamsi Month)
                        val selectedMonthLabel = when (val m = selectedSummaryMonth) {
                            null -> "کل ماه‌ها"
                            viewModel.currentShamsiMonth -> "${m.displayTitle} (ماه جاری)"
                            else -> m.displayTitle
                        }
                        Text(
                            text = "مبنای درآمد و هزینه: $selectedMonthLabel",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hero_month_selector_row")
                        ) {
                            items(availableSummaryMonths, key = { it.key }) { ym ->
                                val isSelected = selectedSummaryMonth == ym
                                val isCurrent = ym == viewModel.currentShamsiMonth
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { viewModel.selectSummaryMonth(ym) }
                                        .testTag("hero_month_chip_${ym.key}")
                                ) {
                                    Text(
                                        text = if (isCurrent) "ماه جاری (${ym.monthName})" else ym.displayTitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (isSelected) PrimaryDark else Color.White,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            item(key = "all_months_chip") {
                                val isSelected = selectedSummaryMonth == null
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { viewModel.selectSummaryMonth(null) }
                                        .testTag("hero_month_chip_all")
                                ) {
                                    Text(
                                        text = "همه ماه‌ها",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (isSelected) PrimaryDark else Color.White,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Monthly Income & Expense Separated Sub-Cards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Monthly Income
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(ColorIncome.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowDownward,
                                            contentDescription = null,
                                            tint = ColorIncomeLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = "کل واریز (درآمد)",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White.copy(alpha = 0.8f),
                                            fontSize = 10.sp
                                        )
                                    )
                                }
                                Text(
                                    text = "${NumberFormatUtils.formatWithCommas(summaryMonthIncome)} ریال",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.testTag("hero_monthly_income_value")
                                )
                            }

                            // Monthly Expense
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(ColorExpense.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ArrowUpward,
                                            contentDescription = null,
                                            tint = ColorExpenseLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = "کل برداشت (هزینه)",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White.copy(alpha = 0.8f),
                                            fontSize = 10.sp
                                        )
                                    )
                                }
                                Text(
                                    text = "${NumberFormatUtils.formatWithCommas(summaryMonthExpense)} ریال",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.testTag("hero_monthly_expense_value")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Recalculate & Refresh Income/Expenses Button (strictly in Rials)
                        Button(
                            onClick = { viewModel.recalculateIncomeAndExpenses(context) },
                            enabled = !isRecalculating,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White.copy(alpha = 0.2f),
                                contentColor = Color.White,
                                disabledContainerColor = Color.White.copy(alpha = 0.12f),
                                disabledContentColor = Color.White.copy(alpha = 0.7f)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("recalculate_financials_button")
                        ) {
                            if (isRecalculating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "در حال محاسبه مجدد به ریال...",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "بروزرسانی درآمد و هزینه",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "بروزرسانی هزینه ها و درآمدها (ریال)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Quick Action Buttons
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Parse SMS button
                Button(
                    onClick = { onNavigateToTab(2) }, // Tab 2 = SmsParser
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                    modifier = Modifier.weight(1f).testTag("quick_add_sms_button")
                ) {
                    Icon(imageVector = Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ثبت پیامک", fontSize = 13.sp)
                }

                // Paste from clipboard
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            val text = clip.getItemAt(0).text?.toString() ?: ""
                            if (text.isNotBlank()) {
                                viewModel.onSmsInputChanged(text)
                                onNavigateToTab(2)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.1f).testTag("clipboard_button")
                ) {
                    Icon(imageVector = Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("چسباندن پیامک", fontSize = 13.sp)
                }

                // Excel Export
                FilledTonalButton(
                    onClick = { viewModel.exportToExcel(context) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.9f).testTag("quick_export_button")
                ) {
                    Icon(imageVector = Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("اکسل", fontSize = 13.sp)
                }
            }
        }

        // 2.5 Today's Financial Charts (Comparison Column + Hourly Breakdown)
        item {
            DashboardTodayChartsSection(
                summary = todaySummary,
                onOpenReports = {
                    viewModel.selectedReportDateFilter.value = DateRangeFilter.TODAY
                    onNavigateToTab(3) // Tab 3 = Reports
                }
            )
        }

        // 3. Per-Bank Balance Summary ("به تفکیک نام بانک")
        if (bankSummaries.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "مانده و گردش به تفکیک نام بانک",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("dashboard_bank_summaries_row")
                    ) {
                        items(bankSummaries, key = { it.bankName }) { summary ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .widthIn(min = 170.dp)
                                    .clickable {
                                        viewModel.selectedCardFilter.value = null
                                        viewModel.selectedBankFilter.value = summary.bankName
                                        onNavigateToTab(1)
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = summary.bankName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "${NumberFormatUtils.formatWithCommas(summary.totalBalance)} ریال",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "${NumberFormatUtils.toPersianDigits(summary.accountCount.toString())} حساب | ${NumberFormatUtils.toPersianDigits(summary.transactionCount.toString())} تراکنش",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Bank Cards Carousel Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "کارت‌ها و حساب‌های بانکی (${NumberFormatUtils.toPersianDigits(cards.size.toString())})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                TextButton(onClick = onAddCardClick) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("کارت جدید")
                }
            }
        }

        // Bank Cards Carousel
        item {
            if (cards.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(modifier = Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                        Text("هنوز کارتی ثبت نشده است. روی 'کارت جدید' بزنید.")
                    }
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(cards) { card ->
                        BankCardItem(
                            card = card,
                            onClick = {
                                viewModel.selectedBankFilter.value = null
                                viewModel.selectedCardFilter.value = card.cardNumber
                                onNavigateToTab(1) // Tab 1 = Transactions
                            },
                            onEditCard = {
                                editingCardForDetails = card
                            },
                            onEditBalance = {
                                editingCardForBalance = card
                            },
                            onDelete = {
                                viewModel.deleteCard(card)
                            }
                        )
                    }
                }
            }
        }

        // 5. Recent Transactions Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "آخرین تراکنش‌های ثبت شده",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                TextButton(onClick = {
                    viewModel.selectedBankFilter.value = null
                    viewModel.selectedCardFilter.value = null
                    onNavigateToTab(1)
                }) {
                    Text("مشاهده همه (${NumberFormatUtils.toPersianDigits(transactions.size.toString())})")
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(Icons.Default.ChevronLeft, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Recent items
        if (transactions.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sms,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "هنوز پیامکی ثبت نشده است",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "برای شروع، متن پیامک بانکی خود را کپی کرده و در تب ثبت پیامک وارد کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(transactions.take(6)) { transaction ->
                TransactionItemCard(
                    transaction = transaction,
                    onClick = { onSelectTransaction(transaction) },
                    onDelete = { viewModel.deleteTransaction(transaction.id) }
                )
            }
        }
    }

    // Edit Account Balance Dialog
    editingCardForBalance?.let { cardToEdit ->
        EditCardBalanceDialog(
            card = cardToEdit,
            onDismiss = { editingCardForBalance = null },
            onSaveBalance = { newBalance ->
                viewModel.updateCardBalance(cardToEdit.id, newBalance)
                editingCardForBalance = null
            }
        )
    }

    // Edit Bank Name & Card Details Dialog
    editingCardForDetails?.let { cardToEdit ->
        AddCardDialog(
            initialCard = cardToEdit,
            onDismiss = { editingCardForDetails = null },
            onSave = { updatedCard ->
                viewModel.saveCard(updatedCard)
                editingCardForDetails = null
            }
        )
    }
}
