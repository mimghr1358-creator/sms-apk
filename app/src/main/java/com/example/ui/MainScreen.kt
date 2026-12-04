package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.Transaction
import com.example.data.sms.SmsImportManager
import com.example.data.update.AppUpdateState
import com.example.ui.components.AddCardDialog
import com.example.ui.components.TransactionDetailDialog
import com.example.ui.screens.*
import kotlinx.coroutines.flow.collectLatest

sealed class ScreenTab(val title: String, val icon: ImageVector, val tag: String) {
    object Dashboard : ScreenTab("داشبورد", Icons.Default.Dashboard, "tab_dashboard")
    object Transactions : ScreenTab("تراکنش‌ها", Icons.Default.ReceiptLong, "tab_transactions")
    object SmsParser : ScreenTab("ثبت پیامک", Icons.Default.Sms, "tab_sms_parser")
    object Reports : ScreenTab("گزارش‌ها", Icons.Default.BarChart, "tab_reports")
    object Cards : ScreenTab("کارت‌ها", Icons.Default.CreditCard, "tab_cards")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Persian RTL layout support
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        var selectedTabIndex by remember { mutableStateOf(0) }
        val tabs = listOf(
            ScreenTab.Dashboard,
            ScreenTab.Transactions,
            ScreenTab.SmsParser,
            ScreenTab.Reports,
            ScreenTab.Cards
        )

        val snackbarHostState = remember { SnackbarHostState() }
        var selectedTransactionForDetail by remember { mutableStateOf<Transaction?>(null) }
        var showAddCardDialog by remember { mutableStateOf(false) }
        var requestedOnceThisSession by remember { mutableStateOf(false) }

        val smsPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
        ) { results ->
            viewModel.refreshSmsStatus(context)
            val readGranted = results[Manifest.permission.READ_SMS] == true ||
                SmsImportManager.hasReadSmsPermission(context)
            val receiveGranted = results[Manifest.permission.RECEIVE_SMS] == true ||
                SmsImportManager.hasReceiveSmsPermission(context)
            if (readGranted && viewModel.isAutoSmsEnabled.value) {
                viewModel.syncInboxBankSms(context, sinceDays = 7, silent = false)
            } else if (!receiveGranted && !readGranted) {
                // Keep UI clear; user can grant via App Info if restricted
            }
        }

        val requestSmsPermissions = {
            smsPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.RECEIVE_SMS,
                    Manifest.permission.READ_SMS
                )
            )
        }

        val openAppSettings = {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }

        // Automatically prompt once on startup if SMS permission is missing,
        // and sync missed recent bank SMS whenever the app comes back to foreground.
        LaunchedEffect(Unit) {
            viewModel.refreshSmsStatus(context)
            if (!SmsImportManager.hasAllSmsPermissions(context) && !requestedOnceThisSession) {
                requestedOnceThisSession = true
                requestSmsPermissions()
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    viewModel.refreshSmsStatus(context)
                    if (SmsImportManager.hasReadSmsPermission(context) && SmsImportManager.isAutoImportEnabled(context)) {
                        viewModel.syncInboxBankSms(context, sinceDays = 3, silent = true)
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        LaunchedEffect(Unit) {
            viewModel.userMessage.collectLatest { msg ->
                snackbarHostState.showSnackbar(
                    message = msg,
                    duration = SnackbarDuration.Short
                )
            }
        }

        val isSyncingSms by viewModel.isSyncingSms.collectAsState()
        val updateState by viewModel.updateState.collectAsState()

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                text = "حسابدار هوشمند پیامکی",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp
                                )
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    actions = {
                        IconButton(
                            onClick = {
                                when (val st = updateState) {
                                    is AppUpdateState.UpdateAvailable -> {
                                        selectedTabIndex = 0
                                        viewModel.downloadAndInstallUpdate(context, st)
                                    }
                                    is AppUpdateState.ReadyToInstall -> {
                                        viewModel.installReadyUpdate(context)
                                    }
                                    is AppUpdateState.Checking, is AppUpdateState.Downloading -> {
                                        selectedTabIndex = 0
                                    }
                                    else -> {
                                        viewModel.checkForGitHubUpdate(silent = false)
                                    }
                                }
                            },
                            modifier = Modifier.testTag("appbar_github_update_action")
                        ) {
                            when (updateState) {
                                is AppUpdateState.Checking, is AppUpdateState.Downloading -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                is AppUpdateState.UpdateAvailable, is AppUpdateState.ReadyToInstall -> {
                                    BadgedBox(badge = { Badge() }) {
                                        Icon(
                                            Icons.Default.SystemUpdate,
                                            contentDescription = "بروزرسانی برنامه از گیتهاب",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                else -> {
                                    Icon(
                                        Icons.Default.SystemUpdate,
                                        contentDescription = "بررسی بروزرسانی گیتهاب"
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                if (SmsImportManager.hasReadSmsPermission(context)) {
                                    viewModel.syncInboxBankSms(context, sinceDays = 7, silent = false)
                                } else {
                                    requestSmsPermissions()
                                }
                            },
                            enabled = !isSyncingSms,
                            modifier = Modifier.testTag("appbar_sync_sms_action")
                        ) {
                            if (isSyncingSms) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Default.Sync, contentDescription = "دریافت پیامک‌های بانکی جدید")
                            }
                        }
                        IconButton(
                            onClick = { selectedTabIndex = 2 },
                            modifier = Modifier.testTag("appbar_sms_action")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "ثبت پیامک")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            icon = { Icon(imageVector = tab.icon, contentDescription = tab.title) },
                            label = { Text(tab.title, fontSize = 11.sp, fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal) },
                            modifier = Modifier.testTag(tab.tag)
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                when (selectedTabIndex) {
                    0 -> DashboardScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { selectedTabIndex = it },
                        onSelectTransaction = { selectedTransactionForDetail = it },
                        onAddCardClick = { showAddCardDialog = true },
                        onRequestSmsPermissions = requestSmsPermissions,
                        onOpenAppSettings = openAppSettings
                    )
                    1 -> TransactionsScreen(
                        viewModel = viewModel,
                        onSelectTransaction = { selectedTransactionForDetail = it }
                    )
                    2 -> SmsParserScreen(
                        viewModel = viewModel,
                        onRequestSmsPermissions = requestSmsPermissions,
                        onOpenAppSettings = openAppSettings
                    )
                    3 -> ReportsScreen(
                        viewModel = viewModel
                    )
                    4 -> CardsAndSettingsScreen(
                        viewModel = viewModel,
                        onAddCardClick = { showAddCardDialog = true },
                        onRequestSmsPermissions = requestSmsPermissions,
                        onOpenAppSettings = openAppSettings
                    )
                }
            }
        }

        // Transaction Detail / Edit Dialog
        selectedTransactionForDetail?.let { tx ->
            TransactionDetailDialog(
                transaction = tx,
                onDismiss = { selectedTransactionForDetail = null },
                onSaveUpdate = { updated -> viewModel.updateTransaction(updated) },
                onDelete = { id -> viewModel.deleteTransaction(id) }
            )
        }

        // Add Card Dialog
        if (showAddCardDialog) {
            AddCardDialog(
                onDismiss = { showAddCardDialog = false },
                onSave = { card -> viewModel.saveCard(card) }
            )
        }
    }
}
