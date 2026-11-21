package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.db.RialCurrencyMigrator
import com.example.data.export.ExcelExporter
import com.example.data.model.*
import com.example.data.parser.BankSmsParser
import com.example.data.parser.BankSmsSample
import com.example.data.parser.SampleBankMessages
import com.example.data.sms.SmsImportManager
import com.example.data.update.AppUpdateState
import com.example.data.update.GitHubUpdateManager
import com.example.util.JalaliCalendar
import com.example.util.NumberFormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val transactionDao = db.transactionDao()
    private val cardDao = db.bankCardDao()
    private val ruleDao = db.categoryRuleDao()
    private val templateDao = db.bankSmsTemplateDao()

    val allTransactions: StateFlow<List<Transaction>> = transactionDao.getAllTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCards: StateFlow<List<BankCard>> = cardDao.getAllCards()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalAccountsBalance: StateFlow<Long> = allCards.map { list ->
        list.sumOf { it.currentBalance }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val allRules: StateFlow<List<CategoryRule>> = ruleDao.getAllRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTemplates: StateFlow<List<BankSmsTemplate>> = templateDao.getAllTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filters (Transactions defaults to ALL; Reports defaults to TODAY)
    val selectedDateFilter = MutableStateFlow(DateRangeFilter.ALL)
    val selectedReportDateFilter = MutableStateFlow(DateRangeFilter.TODAY)
    val selectedCategoryFilter = MutableStateFlow<String?>(null)
    val selectedBankFilter = MutableStateFlow<String?>(null)
    val selectedCardFilter = MutableStateFlow<String?>(null)
    val searchQuery = MutableStateFlow("")

    // SMS Parser screen states
    val smsInput = MutableStateFlow("")
    val isBulkMode = MutableStateFlow(false)
    val parsedResults = MutableStateFlow<List<ParsedSmsResult>>(emptyList())

    // Automatic SMS capture & Inbox sync states
    val isAutoSmsEnabled = MutableStateFlow(SmsImportManager.isAutoImportEnabled(application))
    val hasSmsPermissions = MutableStateFlow(SmsImportManager.hasAllSmsPermissions(application))
    val isSyncingSms = MutableStateFlow(false)
    val lastSyncedCountText = MutableStateFlow<String?>(null)

    // GitHub Update Checker states
    val githubRepo = MutableStateFlow(GitHubUpdateManager.getConfiguredRepo(application))
    val installedSigningSha256: String? = GitHubUpdateManager.getInstalledSigningSha256(application)
    val updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val isUpdateBannerDismissed = MutableStateFlow(false)

    // Snack / Toast message event
    private val _userMessage = MutableSharedFlow<String>()
    val userMessage = _userMessage.asSharedFlow()

    init {
        // Migrate legacy Toman records to exact Rials once, or seed Rial demo data on fresh install
        viewModelScope.launch(Dispatchers.IO) {
            RialCurrencyMigrator.migrateIfNeeded(application, db)
            val existing = transactionDao.getAllTransactionsSync()
            if (existing.isEmpty()) {
                seedDemoTransactions()
            }
        }
        // Automatically check GitHub public releases if repository is configured
        if (githubRepo.value.isNotBlank()) {
            checkForGitHubUpdate(silent = true)
        }
    }

    val availableBanks: StateFlow<List<String>> = combine(
        allCards,
        allTransactions,
        allTemplates
    ) { cards, txs, templates ->
        (cards.map { it.bankName } + txs.map { it.bankName } + templates.map { it.bankName })
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "نامشخص" }
            .distinct()
            .sorted()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filtered transactions stream
    val filteredTransactions: StateFlow<List<Transaction>> = combine(
        allTransactions,
        selectedDateFilter,
        selectedCategoryFilter,
        selectedBankFilter,
        selectedCardFilter,
        searchQuery
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val txList = values[0] as List<Transaction>
        val dateFilter = values[1] as DateRangeFilter
        val catFilter = values[2] as String?
        val bankFilter = values[3] as String?
        val cardFilter = values[4] as String?
        val query = values[5] as String

        val (startTime, endTime) = computeTimeRange(dateFilter)
        val todayShamsi = JalaliCalendar.now().format()

        txList.filter { t ->
            val matchesTime = if (dateFilter == DateRangeFilter.TODAY) {
                TodayChartAggregator.isTransactionOnDate(t, todayShamsi, startTime, endTime)
            } else {
                t.timestamp in startTime..endTime
            }
            val matchesCategory = catFilter == null || t.category == catFilter
            val matchesBank = bankFilter == null || t.bankName == bankFilter
            val matchesCard = cardFilter == null || t.cardNumber == cardFilter
            val matchesSearch = query.isBlank() ||
                    t.description.contains(query, ignoreCase = true) ||
                    t.bankName.contains(query, ignoreCase = true) ||
                    t.category.contains(query, ignoreCase = true) ||
                    t.cardNumber.contains(query)

            matchesTime && matchesCategory && matchesBank && matchesCard && matchesSearch
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Aggregates for filtered data (strictly in Rials)
    val filteredIncome: StateFlow<Long> = filteredTransactions.map { list ->
        list.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val filteredExpense: StateFlow<Long> = filteredTransactions.map { list ->
        list.filter { !it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // Unfiltered Per-Bank Summaries for Dashboard (always matches Dashboard hero totals)
    val allBankSummaries: StateFlow<List<BankSummary>> = combine(
        allTransactions,
        allCards
    ) { txList, cards ->
        val bankNames = (txList.map { it.bankName } + cards.map { it.bankName })
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "نامشخص" }
            .distinct()

        bankNames.map { bank ->
            val bankTxs = txList.filter { it.bankName == bank }
            val bankCards = cards.filter { it.bankName == bank }
            BankSummary(
                bankName = bank,
                totalIncome = bankTxs.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalExpense = bankTxs.filter { !it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalBalance = bankCards.sumOf { it.currentBalance },
                accountCount = bankCards.size,
                transactionCount = bankTxs.size
            )
        }.sortedByDescending { it.totalBalance + it.totalIncome + it.totalExpense }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filtered Per-Bank Financial Summaries ("به تفکیک نام بانک")
    val bankSummaries: StateFlow<List<BankSummary>> = combine(
        filteredTransactions,
        allCards
    ) { txList, cards ->
        val bankNames = (txList.map { it.bankName } + cards.map { it.bankName })
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "نامشخص" }
            .distinct()

        bankNames.map { bank ->
            val bankTxs = txList.filter { it.bankName == bank }
            val bankCards = cards.filter { it.bankName == bank }
            BankSummary(
                bankName = bank,
                totalIncome = bankTxs.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalExpense = bankTxs.filter { !it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalBalance = bankCards.sumOf { it.currentBalance },
                accountCount = bankCards.size,
                transactionCount = bankTxs.size
            )
        }.sortedByDescending { it.totalBalance + it.totalIncome + it.totalExpense }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Category Breakdown summaries for Charts
    val categorySummaries: StateFlow<List<CategorySummary>> = filteredTransactions.map { list ->
        val expenseList = list.filter { !it.isDeposit }
        val totalExp = expenseList.sumOf { it.amount.coerceAtLeast(0L) }.coerceAtLeast(1L)

        val groups = expenseList.groupBy { it.category }
        val colorMap = mapOf(
            "خرید" to 0xFF2563EBL,
            "انتقال" to 0xFFD97706L,
            "هزینه" to 0xFFDC2626L,
            "سایر" to 0xFF64748BL,
            "درآمد" to 0xFF16A34AL
        )

        groups.map { (cat, items) ->
            val sum = items.sumOf { it.amount.coerceAtLeast(0L) }
            val pct = (sum.toFloat() / totalExp) * 100f
            CategorySummary(
                category = cat,
                totalAmount = sum,
                count = items.size,
                percentage = pct,
                colorHex = colorMap[cat] ?: 0xFF64748BL
            )
        }.sortedByDescending { it.totalAmount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Always-live Today financial summary for Dashboard charts
    val todaySummary: StateFlow<TodayFinancialSummary> = allTransactions.map { list ->
        TodayChartAggregator.buildTodaySummary(list)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TodayChartAggregator.buildTodaySummary(emptyList())
    )

    // Dedicated Reports screen streams (defaults to TODAY)
    val reportTransactions: StateFlow<List<Transaction>> = combine(
        allTransactions,
        selectedReportDateFilter,
        selectedBankFilter,
        selectedCardFilter
    ) { txList, dateFilter, bankFilter, cardFilter ->
        val (startTime, endTime) = computeTimeRange(dateFilter)
        val todayShamsi = JalaliCalendar.now().format()

        txList.filter { t ->
            val matchesTime = if (dateFilter == DateRangeFilter.TODAY) {
                TodayChartAggregator.isTransactionOnDate(t, todayShamsi, startTime, endTime)
            } else {
                t.timestamp in startTime..endTime
            }
            val matchesBank = bankFilter == null || t.bankName == bankFilter
            val matchesCard = cardFilter == null || t.cardNumber == cardFilter
            matchesTime && matchesBank && matchesCard
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reportIncome: StateFlow<Long> = reportTransactions.map { list ->
        list.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val reportExpense: StateFlow<Long> = reportTransactions.map { list ->
        list.filter { !it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val reportHourlyBuckets: StateFlow<List<HourlyFinancialBucket>> = reportTransactions.map { list ->
        TodayChartAggregator.buildHourlyBuckets(list)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TodayChartAggregator.buildHourlyBuckets(emptyList())
    )

    val reportBankSummaries: StateFlow<List<BankSummary>> = combine(
        reportTransactions,
        allCards
    ) { txList, cards ->
        val bankNames = (txList.map { it.bankName } + cards.map { it.bankName })
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "نامشخص" }
            .distinct()

        bankNames.map { bank ->
            val bankTxs = txList.filter { it.bankName == bank }
            val bankCards = cards.filter { it.bankName == bank }
            BankSummary(
                bankName = bank,
                totalIncome = bankTxs.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalExpense = bankTxs.filter { !it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalBalance = bankCards.sumOf { it.currentBalance },
                accountCount = bankCards.size,
                transactionCount = bankTxs.size
            )
        }.sortedByDescending { it.totalIncome + it.totalExpense + it.totalBalance }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reportCategorySummaries: StateFlow<List<CategorySummary>> = reportTransactions.map { list ->
        val expenseList = list.filter { !it.isDeposit }
        val totalExp = expenseList.sumOf { it.amount.coerceAtLeast(0L) }.coerceAtLeast(1L)

        val groups = expenseList.groupBy { it.category }
        val colorMap = mapOf(
            "خرید" to 0xFF2563EBL,
            "انتقال" to 0xFFD97706L,
            "هزینه" to 0xFFDC2626L,
            "سایر" to 0xFF64748BL,
            "درآمد" to 0xFF16A34AL
        )

        groups.map { (cat, items) ->
            val sum = items.sumOf { it.amount.coerceAtLeast(0L) }
            val pct = (sum.toFloat() / totalExp) * 100f
            CategorySummary(
                category = cat,
                totalAmount = sum,
                count = items.size,
                percentage = pct,
                colorHex = colorMap[cat] ?: 0xFF64748BL
            )
        }.sortedByDescending { it.totalAmount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // SMS Parsing Methods
    fun onSmsInputChanged(text: String) {
        smsInput.value = text
        if (text.isNotBlank()) {
            parseCurrentInput()
        } else {
            parsedResults.value = emptyList()
        }
    }

    fun parseCurrentInput() {
        val text = smsInput.value
        val rules = allRules.value
        val templates = allTemplates.value
        if (isBulkMode.value) {
            parsedResults.value = BankSmsParser.parseMultiple(text, rules, templates)
        } else {
            val result = BankSmsParser.parse(text, rules, templates)
            parsedResults.value = listOf(result)
        }
    }

    fun saveTemplateAndTransaction(result: ParsedSmsResult, saveAsTemplate: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val transaction = Transaction(
                bankName = result.bankName,
                cardNumber = result.cardNumber,
                type = result.type,
                amount = result.amountRials,
                balance = result.balanceRials,
                category = result.category,
                description = result.description,
                timestamp = result.timestamp,
                shamsiDate = result.shamsiDate,
                timeString = result.timeString,
                rawSms = result.rawSms
            )
            transactionDao.insert(transaction)

            // Update or create card with current balance (in Rials)
            syncCardBalance(result.bankName, result.cardNumber, result.balanceRials, result.timestamp)

            val templateSmsIsRial = !result.isTomanConverted
            if (saveAsTemplate && result.rawSms.isNotBlank()) {
                val existingTemplate = templateDao.getTemplateByBank(result.bankName)
                if (existingTemplate != null) {
                    templateDao.update(
                        existingTemplate.copy(
                            templateTitle = "الگوی اختصاصی ${result.bankName}",
                            sampleSms = result.rawSms,
                            cardIdentifier = result.cardNumber,
                            typePattern = if (result.rawSms.contains("-") || result.rawSms.contains("+")) "SIGN_INDICATOR" else "KEYWORD",
                            defaultCategory = result.category,
                            isRial = templateSmsIsRial
                        )
                    )
                } else {
                    templateDao.insert(
                        BankSmsTemplate(
                            bankName = result.bankName,
                            templateTitle = "الگوی اختصاصی ${result.bankName}",
                            sampleSms = result.rawSms,
                            cardIdentifier = result.cardNumber,
                            typePattern = if (result.rawSms.contains("-") || result.rawSms.contains("+")) "SIGN_INDICATOR" else "KEYWORD",
                            defaultCategory = result.category,
                            isRial = templateSmsIsRial
                        )
                    )
                }
                _userMessage.emit("تراکنش، مانده حساب و قالب ${result.bankName} ذخیره شدند")
            } else {
                _userMessage.emit("تراکنش و مانده حساب با موفقیت ثبت شد")
            }

            smsInput.value = ""
            parsedResults.value = emptyList()
        }
    }

    fun toggleTemplateUnit(template: BankSmsTemplate) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = template.copy(isRial = !template.isRial)
            templateDao.update(updated)
            val unitName = if (updated.isRial) "ریال (عدد مستقیم)" else "تومان (تبدیل خودکار ×۱۰ به ریال)"
            _userMessage.emit("واحد پیامک‌های ${template.bankName} به $unitName تغییر یافت")
        }
    }

    fun deleteTemplate(template: BankSmsTemplate) {
        viewModelScope.launch(Dispatchers.IO) {
            templateDao.delete(template)
            _userMessage.emit("قالب پیامک حذف شد")
        }
    }

    fun updateParsedResult(index: Int, updated: ParsedSmsResult) {
        val current = parsedResults.value.toMutableList()
        if (index in current.indices) {
            current[index] = updated
            parsedResults.value = current
        }
    }

    fun loadSample(sample: BankSmsSample) {
        isBulkMode.value = false
        smsInput.value = sample.smsText
        parseCurrentInput()
    }

    fun saveSingleParsed(result: ParsedSmsResult) {
        viewModelScope.launch(Dispatchers.IO) {
            val transaction = Transaction(
                bankName = result.bankName,
                cardNumber = result.cardNumber,
                type = result.type,
                amount = result.amountRials,
                balance = result.balanceRials,
                category = result.category,
                description = result.description,
                timestamp = result.timestamp,
                shamsiDate = result.shamsiDate,
                timeString = result.timeString,
                rawSms = result.rawSms
            )
            transactionDao.insert(transaction)

            // Update or create card with current balance (in Rials)
            syncCardBalance(result.bankName, result.cardNumber, result.balanceRials, result.timestamp)

            _userMessage.emit("تراکنش و مانده حساب با موفقیت ثبت شد")
            smsInput.value = ""
            parsedResults.value = emptyList()
        }
    }

    fun saveAllParsed() {
        viewModelScope.launch(Dispatchers.IO) {
            val validItems = parsedResults.value.filter { it.isValid }
            if (validItems.isEmpty()) {
                _userMessage.emit("هیچ تراکنش معتبری برای ذخیره یافت نشد")
                return@launch
            }

            val transactions = validItems.map { result ->
                Transaction(
                    bankName = result.bankName,
                    cardNumber = result.cardNumber,
                    type = result.type,
                    amount = result.amountRials,
                    balance = result.balanceRials,
                    category = result.category,
                    description = result.description,
                    timestamp = result.timestamp,
                    shamsiDate = result.shamsiDate,
                    timeString = result.timeString,
                    rawSms = result.rawSms
                )
            }
            transactionDao.insertAll(transactions)

            // Update card balances and cards chronologically (in Rials)
            validItems.sortedBy { it.timestamp }.forEach { res ->
                syncCardBalance(res.bankName, res.cardNumber, res.balanceRials, res.timestamp)
            }

            _userMessage.emit("${transactions.size} تراکنش و مانده‌های حساب ثبت شدند")
            smsInput.value = ""
            parsedResults.value = emptyList()
        }
    }

    fun updateCardBalance(cardId: Long, newBalance: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val cards = cardDao.getAllCardsSync()
            val card = cards.find { it.id == cardId }
            if (card != null) {
                cardDao.update(card.copy(currentBalance = newBalance))
                _userMessage.emit("مانده حساب ${card.bankName} به ${NumberFormatUtils.formatWithCommas(newBalance)} ریال بروزرسانی شد")
            }
        }
    }

    fun refreshSmsStatus(context: Context) {
        hasSmsPermissions.value = SmsImportManager.hasAllSmsPermissions(context)
        isAutoSmsEnabled.value = SmsImportManager.isAutoImportEnabled(context)
    }

    fun setAutoSmsEnabled(context: Context, enabled: Boolean) {
        SmsImportManager.setAutoImportEnabled(context, enabled)
        isAutoSmsEnabled.value = enabled
        viewModelScope.launch {
            _userMessage.emit(
                if (enabled) "دریافت خودکار پیامک‌های بانکی فعال شد"
                else "دریافت خودکار پیامک‌های بانکی متوقف شد"
            )
        }
    }

    fun syncInboxBankSms(context: Context, sinceDays: Int = 7, silent: Boolean = false) {
        if (isSyncingSms.value) return
        if (!SmsImportManager.hasReadSmsPermission(context)) {
            hasSmsPermissions.value = false
            if (!silent) {
                viewModelScope.launch {
                    _userMessage.emit("برای خواندن پیامک‌های جدید، ابتدا مجوز دسترسی به پیامک را تایید کنید")
                }
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            isSyncingSms.value = true
            try {
                val summary = SmsImportManager.syncRecentInboxSms(context, sinceDays)
                hasSmsPermissions.value = SmsImportManager.hasAllSmsPermissions(context)
                if (summary.importedCount > 0) {
                    val countFa = NumberFormatUtils.toPersianDigits(summary.importedCount.toString())
                    lastSyncedCountText.value = "$countFa پیامک بانکی جدید ثبت شد"
                    _userMessage.emit("$countFa پیامک بانکی جدید به صورت خودکار شناسایی و ثبت شد")
                } else if (!silent) {
                    _userMessage.emit("پیامک بانکی جدیدی در این بازه یافت نشد")
                }
            } catch (e: Exception) {
                if (!silent) {
                    _userMessage.emit("خطا در خواندن صندوق پیامک: ${e.localizedMessage ?: ""}")
                }
            } finally {
                isSyncingSms.value = false
            }
        }
    }

    private suspend fun syncCardBalance(bankName: String, cardNumber: String, balanceRials: Long?, txTimestamp: Long = System.currentTimeMillis()) {
        SmsImportManager.syncCardBalanceSafely(db, bankName, cardNumber, balanceRials, txTimestamp)
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch(Dispatchers.IO) {
            transactionDao.update(transaction)
            if (transaction.balance != null) {
                syncCardBalance(transaction.bankName, transaction.cardNumber, transaction.balance, transaction.timestamp)
            }
            _userMessage.emit("اصلاحات تراکنش با موفقیت ذخیره شد")
        }
    }

    fun deleteTransaction(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            transactionDao.deleteById(id)
            _userMessage.emit("تراکنش حذف شد")
        }
    }

    fun clearAllTransactions() {
        viewModelScope.launch(Dispatchers.IO) {
            transactionDao.deleteAll()
            _userMessage.emit("تمام تراکنش‌ها پاک شدند")
        }
    }

    fun saveCard(card: BankCard) {
        viewModelScope.launch(Dispatchers.IO) {
            if (card.id == 0L) {
                cardDao.insert(card)
                _userMessage.emit("کارت جدید افزوده شد")
            } else {
                cardDao.update(card)
                _userMessage.emit("اطلاعات کارت بروزرسانی شد")
            }
        }
    }

    fun deleteCard(card: BankCard) {
        viewModelScope.launch(Dispatchers.IO) {
            cardDao.delete(card)
            _userMessage.emit("کارت حذف شد")
        }
    }

    fun addCategoryKeyword(category: String, newKeyword: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val rules = ruleDao.getAllRulesSync()
            val existing = rules.find { it.categoryName == category }
            if (existing != null) {
                val updatedKw = if (existing.keywords.isBlank()) newKeyword else "${existing.keywords},$newKeyword"
                ruleDao.update(existing.copy(keywords = updatedKw))
            } else {
                ruleDao.insert(CategoryRule(categoryName = category, keywords = newKeyword))
            }
            _userMessage.emit("کلیدواژه جدید به دسته $category افزوده شد")
        }
    }

    fun exportToExcel(context: Context) {
        val list = filteredTransactions.value
        if (list.isEmpty()) {
            viewModelScope.launch { _userMessage.emit("هیچ تراکنشی برای صدور یافت نشد") }
            return
        }
        val success = ExcelExporter.exportAndShare(context, list)
        if (!success) {
            viewModelScope.launch { _userMessage.emit("خطا در ایجاد فایل اکسل") }
        }
    }

    fun exportReportToExcel(context: Context) {
        val list = reportTransactions.value
        if (list.isEmpty()) {
            viewModelScope.launch { _userMessage.emit("در این بازه گزارش، تراکنشی برای صدور یافت نشد") }
            return
        }
        val success = ExcelExporter.exportAndShare(context, list)
        if (!success) {
            viewModelScope.launch { _userMessage.emit("خطا در ایجاد فایل اکسل") }
        }
    }

    fun copyCsv(context: Context) {
        val list = filteredTransactions.value
        if (list.isEmpty()) {
            viewModelScope.launch { _userMessage.emit("هیچ تراکنشی وجود ندارد") }
            return
        }
        ExcelExporter.copyToClipboard(context, list)
        viewModelScope.launch { _userMessage.emit("داده‌های اکسل در حافظه کپی شدند") }
    }

    fun copyReportCsv(context: Context) {
        val list = reportTransactions.value
        if (list.isEmpty()) {
            viewModelScope.launch { _userMessage.emit("در این بازه گزارش، تراکنشی وجود ندارد") }
            return
        }
        ExcelExporter.copyToClipboard(context, list)
        viewModelScope.launch { _userMessage.emit("داده‌های گزارش در حافظه کپی شدند") }
    }

    // GitHub Update Checker Actions
    fun saveGitHubRepo(context: Context, rawInput: String) {
        val normalized = GitHubUpdateManager.saveConfiguredRepo(context, rawInput)
        githubRepo.value = normalized
        viewModelScope.launch {
            if (normalized.isBlank()) {
                updateState.value = AppUpdateState.RepoNotConfigured
                _userMessage.emit("فرمت آدرس مخزن گیتهاب نامعتبر است (مثال: username/repo)")
            } else {
                _userMessage.emit("مخزن گیتهاب ذخیره شد: $normalized")
                checkForGitHubUpdate(silent = false)
            }
        }
    }

    fun checkForGitHubUpdate(silent: Boolean = false) {
        val repo = githubRepo.value.trim()
        if (repo.isBlank()) {
            updateState.value = AppUpdateState.RepoNotConfigured
            if (!silent) {
                viewModelScope.launch {
                    _userMessage.emit("ابتدا آدرس مخزن عمومی گیتهاب (owner/repo) را در تنظیمات وارد کنید")
                }
            }
            return
        }

        if (updateState.value is AppUpdateState.Checking) return

        viewModelScope.launch {
            updateState.value = AppUpdateState.Checking
            val result = GitHubUpdateManager.checkLatestRelease(
                repoSlug = repo,
                installedSigningSha256 = installedSigningSha256
            )
            updateState.value = result
            if (result is AppUpdateState.UpdateAvailable) {
                isUpdateBannerDismissed.value = false
                if (!silent) {
                    _userMessage.emit("نسخه جدید ${result.latestVersionName} در گیتهاب منتشر شده است")
                }
            } else if (!silent) {
                when (result) {
                    is AppUpdateState.UpToDate ->
                        _userMessage.emit("شما از آخرین نسخه برنامه (${result.currentVersionName}) استفاده می‌کنید")
                    is AppUpdateState.Error ->
                        _userMessage.emit(result.message)
                    else -> Unit
                }
            }
        }
    }

    fun dismissUpdateBanner() {
        isUpdateBannerDismissed.value = true
    }

    fun openUpdateDownload(context: Context, url: String) {
        val opened = GitHubUpdateManager.openDownloadUrl(context, url)
        if (!opened) {
            viewModelScope.launch {
                _userMessage.emit("امکان باز کردن لینک دانلود بروزرسانی وجود نداشت")
            }
        }
    }

    private fun computeTimeRange(filter: DateRangeFilter): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        val jalaliNow = JalaliCalendar.now()
        val startOfToday = JalaliCalendar.toTimestamp(jalaliNow.year, jalaliNow.month, jalaliNow.day)
        val endOfToday = startOfToday + 86400000L - 1L
        val upperBound = maxOf(now, endOfToday)

        return when (filter) {
            DateRangeFilter.ALL -> 0L to Long.MAX_VALUE
            DateRangeFilter.TODAY -> startOfToday to endOfToday
            DateRangeFilter.THIS_WEEK -> (startOfToday - (7 * 86400000L)) to upperBound
            DateRangeFilter.THIS_MONTH -> {
                val startOfMonth = JalaliCalendar.toTimestamp(jalaliNow.year, jalaliNow.month, 1)
                startOfMonth to upperBound
            }
            DateRangeFilter.THIS_YEAR -> {
                val startOfYear = JalaliCalendar.toTimestamp(jalaliNow.year, 1, 1)
                startOfYear to upperBound
            }
            DateRangeFilter.CUSTOM -> 0L to Long.MAX_VALUE
        }
    }

    private suspend fun seedDemoTransactions() {
        val samples = listOf(
            Transaction(
                bankName = "بانک مهر",
                cardNumber = "300361963447",
                type = "WITHDRAWAL",
                amount = 1150000L,
                balance = 5690168L,
                category = "هزینه",
                description = "برداشت از حساب بانک مهر",
                timestamp = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "17:38") ?: System.currentTimeMillis(),
                shamsiDate = "1405/08/24",
                timeString = "17:38",
                rawSms = "300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168"
            ),
            Transaction(
                bankName = "بانک مهر",
                cardNumber = "300354736321",
                type = "WITHDRAWAL",
                amount = 2000000L,
                balance = 51946011L,
                category = "هزینه",
                description = "برداشت از حساب بانک مهر",
                timestamp = JalaliCalendar.parseShamsiToTimestamp("1405/08/23", "20:04") ?: System.currentTimeMillis(),
                shamsiDate = "1405/08/23",
                timeString = "20:04",
                rawSms = "300354736321\n2,000,000-\n1405/8/23-20:04\nمانده:51,946,011"
            ),
            Transaction(
                bankName = "بانک ملت",
                cardNumber = "1256573706",
                type = "DEPOSIT",
                amount = 14625L,
                balance = 4071016L,
                category = "درآمد",
                description = "واریز به حساب بانک ملت",
                timestamp = JalaliCalendar.parseShamsiToTimestamp("1405/08/20", "08:43") ?: System.currentTimeMillis(),
                shamsiDate = "1405/08/20",
                timeString = "08:43",
                rawSms = "حساب1256573706\nواریز14,625\nمانده4,071,016\n05/08/20-08:43"
            ),
            Transaction(
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                type = "DEPOSIT",
                amount = 3268000L,
                balance = 6478153L,
                category = "درآمد",
                description = "واریز پایا - بانک رفاه",
                timestamp = JalaliCalendar.parseShamsiToTimestamp("1405/08/24", "13:14") ?: System.currentTimeMillis(),
                shamsiDate = "1405/08/24",
                timeString = "13:14",
                rawSms = "حساب70832304\nپایا3,268,000+\nمانده6,478,153\n08/24-13:14"
            )
        )
        transactionDao.insertAll(samples)

        if (cardDao.getAllCardsSync().isEmpty()) {
            cardDao.insertAll(
                listOf(
                    BankCard(bankName = "بانک مهر", cardNumber = "300361963447", cardTitle = "حساب مهر ۱", colorHex = "#047857", currentBalance = 5690168L),
                    BankCard(bankName = "بانک مهر", cardNumber = "300354736321", cardTitle = "حساب مهر ۲", colorHex = "#065F46", currentBalance = 51946011L),
                    BankCard(bankName = "بانک ملت", cardNumber = "1256573706", cardTitle = "حساب بانک ملت", colorHex = "#991B1B", currentBalance = 4071016L),
                    BankCard(bankName = "بانک رفاه", cardNumber = "70832304", cardTitle = "حساب بانک رفاه", colorHex = "#1E3A8A", currentBalance = 6478153L)
                )
            )
        }
    }
}
