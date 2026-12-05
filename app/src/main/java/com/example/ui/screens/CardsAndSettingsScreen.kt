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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.model.BankCard
import com.example.data.model.BankSmsTemplate
import com.example.data.update.AppUpdateState
import com.example.ui.MainViewModel
import com.example.ui.components.AddCardDialog
import com.example.ui.components.BankCardItem
import com.example.ui.components.EditCardBalanceDialog
import com.example.util.NumberFormatUtils

@Composable
fun CardsAndSettingsScreen(
    viewModel: MainViewModel,
    onAddCardClick: () -> Unit,
    onRequestSmsPermissions: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cards by viewModel.allCards.collectAsState()
    val rules by viewModel.allRules.collectAsState()
    val templates by viewModel.allTemplates.collectAsState()
    val hasSmsPermissions by viewModel.hasSmsPermissions.collectAsState()
    val isAutoSmsEnabled by viewModel.isAutoSmsEnabled.collectAsState()
    val isSyncingSms by viewModel.isSyncingSms.collectAsState()
    val githubRepo by viewModel.githubRepo.collectAsState()
    val githubToken by viewModel.githubToken.collectAsState()
    val updateState by viewModel.updateState.collectAsState()

    var repoInput by remember(githubRepo) { mutableStateOf(githubRepo) }
    var tokenInput by remember(githubToken) { mutableStateOf(githubToken) }
    var showTokenText by remember { mutableStateOf(false) }
    var showAddKeywordDialog by remember { mutableStateOf(false) }
    var selectedCategoryForRule by remember { mutableStateOf("خرید") }
    var newKeywordText by remember { mutableStateOf("") }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var editingCardForBalance by remember { mutableStateOf<BankCard?>(null) }
    var editingCardForDetails by remember { mutableStateOf<BankCard?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // GitHub App Update Management Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth().testTag("settings_github_update_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "بروزرسانی نرم‌افزار از گیتهاب",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "نسخه نصب‌شده: ${NumberFormatUtils.toPersianDigits(BuildConfig.VERSION_NAME)} (بیلد ${NumberFormatUtils.toPersianDigits(BuildConfig.VERSION_CODE.toString())})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "امضای دیجیتال: ${com.example.data.update.GitHubUpdateManager.shortFingerprint(viewModel.installedSigningSha256)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("آدرس مخزن گیتهاب (owner/repo)") },
                        placeholder = { Text("مثال: username/bank-sms-app") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("github_repo_input")
                    )

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("توکن گیتهاب (اختیاری - فقط برای مخزن خصوصی)") },
                        placeholder = { Text("ghp_... یا github_pat_...") },
                        singleLine = true,
                        visualTransformation = if (showTokenText) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tokenInput.isNotEmpty()) {
                                    IconButton(onClick = { tokenInput = "" }) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "پاک کردن توکن"
                                        )
                                    }
                                }
                                IconButton(onClick = { showTokenText = !showTokenText }) {
                                    Icon(
                                        imageVector = if (showTokenText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showTokenText) "مخفی کردن توکن" else "نمایش توکن"
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("github_token_input")
                    )

                    // Update status badge
                    when (val state = updateState) {
                        is AppUpdateState.Checking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "در حال بررسی آخرین نسخه در گیتهاب...",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        is AppUpdateState.UpdateAvailable -> {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "نسخه جدید ${NumberFormatUtils.toPersianDigits(state.latestVersionName)} آماده دانلود است!",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    if (state.isSignatureCompatible == true) {
                                        Text(
                                            text = "امضای دیجیتال سازگار است — نصب مستقیم بدون حذف داده‌ها",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = com.example.ui.theme.ColorIncome
                                        )
                                    } else if (state.isSignatureCompatible == false) {
                                        Text(
                                            text = "توجه: نسخه فعلی شما با کلید موقت قدیمی امضا شده است. فقط این یک بار نسخه قبلی را حذف و نسخه جدید را نصب کنید (قبل از حذف می‌توانید از گزارش‌ها خروجی اکسل بگیرید)؛ از این پس تمام آپدیت‌ها مستقیم نصب می‌شوند.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { viewModel.downloadAndInstallUpdate(context, state) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1.4f)
                                                .heightIn(min = 48.dp)
                                                .testTag("settings_download_update_button")
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("دانلود و نصب در برنامه", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.openUpdateDownload(context, state.downloadUrl) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("مرورگر", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                        is AppUpdateState.Downloading -> {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "در حال دانلود نسخه ${NumberFormatUtils.toPersianDigits(state.latestVersionName)} از گیتهاب...",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (state.progressPercent >= 0) {
                                        LinearProgressIndicator(
                                            progress = { state.progressPercent / 100f },
                                            modifier = Modifier.fillMaxWidth().height(8.dp)
                                        )
                                        val dlMb = String.format(java.util.Locale.US, "%.1f", state.downloadedBytes / (1024f * 1024f))
                                        val totMb = if (state.totalBytes > 0) String.format(java.util.Locale.US, "%.1f", state.totalBytes / (1024f * 1024f)) else "..."
                                        Text(
                                            text = "${NumberFormatUtils.toPersianDigits(state.progressPercent.toString())}٪ (${NumberFormatUtils.toPersianDigits(dlMb)} / ${NumberFormatUtils.toPersianDigits(totMb)} مگابایت)",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                        is AppUpdateState.ReadyToInstall -> {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "نسخه ${NumberFormatUtils.toPersianDigits(state.latestVersionName)} دانلود شد و آماده نصب است",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Button(
                                        onClick = { viewModel.installReadyUpdate(context) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_install_ready_update_button")
                                    ) {
                                        Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("نصب نسخه جدید", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        is AppUpdateState.UpToDate -> {
                            Text(
                                text = "برنامه شما به آخرین نسخه منتشرشده بروز است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = com.example.ui.theme.ColorIncome
                            )
                        }
                        is AppUpdateState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = state.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    TextButton(
                                        onClick = {
                                            val releasesUrl = com.example.data.update.GitHubUpdateManager.buildReleasesPageUrl(
                                                repoInput.ifBlank { githubRepo }
                                            )
                                            viewModel.openUpdateDownload(context, releasesUrl)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("open_github_releases_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.OpenInBrowser,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("باز کردن صفحه انتشارها در گیتهاب", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        is AppUpdateState.RepoNotConfigured -> {
                            Text(
                                text = "آدرس مخزن گیتهاب را وارد و ذخیره کنید (در بیلدهای گیتهاب به صورت خودکار تنظیم می‌شود).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AppUpdateState.Idle -> Unit
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.saveGitHubSettings(context, repoInput, tokenInput) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("save_github_repo_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ذخیره تنظیمات", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.checkForGitHubUpdate(silent = false) },
                            enabled = updateState !is AppUpdateState.Checking && updateState !is AppUpdateState.Downloading,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.1f).testTag("check_github_update_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("بررسی بروزرسانی", fontSize = 12.sp)
                        }
                    }

                    Text(
                        text = "اگر مخزن شما عمومی (Public) باشد نیازی به توکن نیست. در صورت خصوصی (Private) بودن مخزن، می‌توانید مخزن را Public کنید یا یک توکن با دسترسی Contents (Read-only) وارد نمایید.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Automatic SMS Settings Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth().testTag("settings_auto_sms_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دریافت خودکار پیامک‌های بانکی",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = if (!hasSmsPermissions) "مجوز پیامک هنوز صادر نشده است"
                                else if (isAutoSmsEnabled) "پیامک‌های جدید به محض دریافت ثبت می‌شوند"
                                else "دریافت خودکار موقتاً متوقف است",
                                style = MaterialTheme.typography.bodySmall,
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
                            }
                        )
                    }

                    Text(
                        text = "نکته اندروید ۱۳ به بالا: در صورت نصب مستقیم فایل APK، اگر گزینه دسترسی پیامک در تنظیمات قفل بود، در صفحه «اطلاعات برنامه» از منوی سه‌نقطه بالا «اجازه به تنظیمات محدود» را فعال کنید.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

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
                                Text("درخواست مجوز پیامک", fontSize = 12.sp)
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { viewModel.syncInboxBankSms(context, sinceDays = 30, silent = false) },
                                enabled = !isSyncingSms,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isSyncingSms) "در حال بررسی..." else "همگام‌سازی ۳۰ روزه", fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اطلاعات برنامه", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bank Cards Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "مدیریت کارت‌ها و حساب‌های بانکی",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "کارت‌های مختلف خود را ثبت و موجودی آنها را رصد کنید",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onAddCardClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("add_card_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("کارت جدید")
                }
            }
        }

        // Bank Cards List (Grouped by Bank Name)
        if (cards.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("کارتی ثبت نشده است. روی 'کارت جدید' بزنید.")
                    }
                }
            }
        } else {
            val cardsByBank = cards.groupBy { it.bankName }
            cardsByBank.forEach { (bankName, bankCards) ->
                val bankTotal = bankCards.sumOf { it.currentBalance }
                item(key = "bank_header_$bankName") {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$bankName (${NumberFormatUtils.toPersianDigits(bankCards.size.toString())} حساب)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "مجموع: ${NumberFormatUtils.formatWithCommas(bankTotal)} ریال",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
                items(bankCards, key = { it.id }) { card ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        BankCardItem(
                            card = card,
                            onClick = {
                                viewModel.selectedBankFilter.value = null
                                viewModel.selectedCardFilter.value = card.cardNumber
                            },
                            onEditCard = {
                                editingCardForDetails = card
                            },
                            onEditBalance = {
                                editingCardForBalance = card
                            },
                            onDelete = { viewModel.deleteCard(card) }
                        )
                    }
                }
            }
        }

        // Categorization Rules Management
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "قوانین هوشمند دسته‌بندی پیامک",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "پیامک‌ها با این کلیدواژه‌ها به صورت خودکار تفکیک می‌شوند",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(onClick = { showAddKeywordDialog = true }) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = "افزودن کلیدواژه")
                        }
                    }

                    rules.forEach { rule ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = "دسته: ${rule.categoryName}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "کلیدواژه‌ها: ${rule.keywords}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // Bank SMS Learned Templates Management (Grouped by Bank Name)
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth().testTag("bank_templates_section")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column {
                        Text(
                            text = "قالب‌های ذخیره‌شده به تفکیک نام بانک",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "مبنای تمام محاسبات ریال است؛ در صورت تومانی بودن پیامک یک بانک، مبالغ آن خودکار در ۱۰ ضرب می‌شوند",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (templates.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "هنوز قالبی ذخیره نشده است. با تایید مشخصات اولین پیامک در بخش تحلیل پیامک، الگوی اختصاصی آن بانک در اینجا ذخیره خواهد شد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        val templatesByBank = templates.groupBy { it.bankName }
                        templatesByBank.forEach { (bankName, bankTemplates) ->
                            Text(
                                text = bankName,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            bankTemplates.forEach { template ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = template.templateTitle.ifBlank { template.bankName },
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (template.cardIdentifier.isNotBlank()) {
                                                        Surface(
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                            shape = RoundedCornerShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = "حساب: ${NumberFormatUtils.toPersianDigits(template.cardIdentifier)}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                Text(
                                                    text = "دسته پیش‌فرض: ${template.defaultCategory} | واحد پیامک: ${if (template.isRial) "ریال (مستقیم)" else "تومان (×۱۰ به ریال)"}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            IconButton(
                                                onClick = { viewModel.deleteTemplate(template) },
                                                colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "حذف قالب")
                                            }
                                        }

                                        if (template.sampleSms.isNotBlank()) {
                                            Text(
                                                text = "نمونه پیامک:\n${template.sampleSms.lines().take(3).joinToString("\n")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.outline,
                                                maxLines = 3
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            OutlinedButton(
                                                onClick = { viewModel.toggleTemplateUnit(template) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (template.isRial) "تغییر واحد به تومان" else "تغییر واحد به ریال",
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Export Center Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "خروجی فایل اکسل (Excel / CSV)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "می‌توانید تمامی تراکنش‌های ثبت شده را برای تحلیل‌های بیشتر و نگهداری فایل پشتیبان با فرمت اکسل ذخیره یا به اشتراک بگذارید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.exportToExcel(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اشتراک‌گذاری اکسل")
                        }

                        OutlinedButton(
                            onClick = { viewModel.copyCsv(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("کپی داده‌ها")
                        }
                    }
                }
            }
        }

        // Danger Zone: Clear Data
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "پاکسازی داده‌ها",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "حذف تمام تراکنش‌های ثبت شده از پایگاه داده محلی",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedButton(
                        onClick = { showClearConfirmDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("پاکسازی")
                    }
                }
            }
        }
    }

    // Add Keyword Dialog
    if (showAddKeywordDialog) {
        val categories = listOf("خرید", "انتقال", "درآمد", "هزینه", "سایر")
        AlertDialog(
            onDismissRequest = { showAddKeywordDialog = false },
            title = { Text("افزودن کلیدواژه جدید به دسته‌بندی") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("دسته‌بندی هدف:")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryForRule == cat,
                                onClick = { selectedCategoryForRule = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newKeywordText,
                        onValueChange = { newKeywordText = it },
                        label = { Text("کلیدواژه (مثال: بامیلو، رفاه، تپسی)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newKeywordText.isNotBlank()) {
                            viewModel.addCategoryKeyword(selectedCategoryForRule, newKeywordText.trim())
                            newKeywordText = ""
                            showAddKeywordDialog = false
                        }
                    }
                ) {
                    Text("افزودن")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddKeywordDialog = false }) {
                    Text("انصراف")
                }
            }
        )
    }

    // Clear Confirm Dialog
    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text("آیا مطمئن هستید؟") },
            text = { Text("تمامی تراکنش‌های ثبت شده پاک خواهند شد. این عملیات قابل بازگشت نیست.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllTransactions()
                        showClearConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("بله، پاک شود")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("انصراف")
                }
            }
        )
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
