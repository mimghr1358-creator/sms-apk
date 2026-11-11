package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Transaction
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

        LaunchedEffect(Unit) {
            viewModel.userMessage.collectLatest { msg ->
                snackbarHostState.showSnackbar(
                    message = msg,
                    duration = SnackbarDuration.Short
                )
            }
        }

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
                        onAddCardClick = { showAddCardDialog = true }
                    )
                    1 -> TransactionsScreen(
                        viewModel = viewModel,
                        onSelectTransaction = { selectedTransactionForDetail = it }
                    )
                    2 -> SmsParserScreen(
                        viewModel = viewModel
                    )
                    3 -> ReportsScreen(
                        viewModel = viewModel
                    )
                    4 -> CardsAndSettingsScreen(
                        viewModel = viewModel,
                        onAddCardClick = { showAddCardDialog = true }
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
