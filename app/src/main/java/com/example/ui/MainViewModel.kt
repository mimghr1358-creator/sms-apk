package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.db.FinancialRecalculator
import com.example.data.db.InternalTransferDetector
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
        .map { list -> list.filter { it.currentBalance > 0L } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalAccountsBalance: StateFlow<Long> = allCards.map { list ->
        list.sumOf { it.currentBalance.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // Current-month default selector for Hero Card (null = همه ماه‌ها)
    val currentShamsiMonth: JalaliCalendar.ShamsiYearMonth = JalaliCalendar.currentYearMonth()
    val selectedSummaryMonth = MutableStateFlow<JalaliCalendar.ShamsiYearMonth?>(currentShamsiMonth)

    val availableSummaryMonths: StateFlow<List<JalaliCalendar.ShamsiYearMonth>> = allTransactions.map { list ->
        val fromTx = list.mapNotNull { JalaliCalendar.extractYearMonth(it.shamsiDate, it.timestamp) }
        (listOf(JalaliCalendar.currentYearMonth()) + fromTx)
            .distinct()
            .sortedDescending()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf(currentShamsiMonth))

    val summaryMonthTransactions: StateFlow<List<Transaction>> = combine(
        allTransactions,
        selectedSummaryMonth
    ) { list, month ->
        if (month == null) list
        else list.filter { month.matches(it.shamsiDate, it.timestamp) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val summaryMonthIncome: StateFlow<Long> = summaryMonthTransactions.map { list ->
        list.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val summaryMonthExpense: StateFlow<Long> = summaryMonthTransactions.map { list ->
        list.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    fun selectSummaryMonth(month: JalaliCalendar.ShamsiYearMonth?) {
        selectedSummaryMonth.value = month
    }

    // Canonical all-time totals strictly in Rials (single source of truth; excludes inter-account TRANSFER)
    val totalIncome: StateFlow<Long> = allTransactions.map { list ->
        list.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val totalExpense: StateFlow<Long> = allTransactions.map { list ->
        list.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val allRules: StateFlow<List<CategoryRule>> = ruleDao.getAllRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTemplates: StateFlow<List<BankSmsTemplate>> = templateDao.getAllTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filters (Transactions defaults to ALL; Reports defaults to THIS_MONTH for daily breakdown)
    val selectedDateFilter = MutableStateFlow(DateRangeFilter.ALL)
    val selectedReportDateFilter = MutableStateFlow(DateRangeFilter.THIS_MONTH)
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
    val isRecalculatingFinancials = MutableStateFlow(false)
    val lastSyncedCountText = MutableStateFlow<String?>(null)

    // GitHub Update Checker states
    val githubRepo = MutableStateFlow(GitHubUpdateManager.getConfiguredRepo(application))
    val githubToken = MutableStateFlow(GitHubUpdateManager.getConfiguredToken(application))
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
            } else {
                FinancialRecalculator.runOneTimeAutoRepairIfNeeded(application, db)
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
        list.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    private fun computeBankSummaries(txList: List<Transaction>, cards: List<BankCard>): List<BankSummary> {
        val txBankNames = txList.map { it.bankName.trim().ifBlank { "نامشخص" } }
        val cardBankNames = cards.map { it.bankName.trim() }.filter { it.isNotBlank() && it != "نامشخص" }
        val bankNames = (txBankNames + cardBankNames).distinct()

        return bankNames.map { bank ->
            val bankTxs = txList.filter { it.bankName.trim().ifBlank { "نامشخص" } == bank }
            val bankCards = cards.filter { it.bankName.trim() == bank }
            BankSummary(
                bankName = bank,
                totalIncome = bankTxs.filter { it.isDeposit }.sumOf { it.amount.coerceAtLeast(0L) },
                totalExpense = bankTxs.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) },
                totalBalance = bankCards.sumOf { it.currentBalance.coerceAtLeast(0L) },
                accountCount = bankCards.size,
                transactionCount = bankTxs.size
            )
        }.sortedByDescending { it.totalBalance + it.totalIncome + it.totalExpense }
    }

    // Monthly Per-Bank Summaries for Dashboard (aligned with selected summary month)
    val allBankSummaries: StateFlow<List<BankSummary>> = combine(
        summaryMonthTransactions,
        allCards
    ) { txList, cards ->
        computeBankSummaries(txList, cards)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filtered Per-Bank Financial Summaries ("به تفکیک نام بانک")
    val bankSummaries: StateFlow<List<BankSummary>> = combine(
        filteredTransactions,
        allCards
    ) { txList, cards ->
        computeBankSummaries(txList, cards)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Category Breakdown summaries for Charts (expenses only, excludes inter-account TRANSFER)
    val categorySummaries: StateFlow<List<CategorySummary>> = filteredTransactions.map { list ->
        val expenseList = list.filter { it.isWithdrawal }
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

    // Dedicated Reports screen streams (defaults to THIS_MONTH)
    val reportTransactions: StateFlow<List<Transaction>> = combine(
        allTransactions,
        selectedReportDateFilter,
        selectedBankFilter,
        selectedCardFilter
    ) { txList, dateFilter, bankFilter, cardFilter ->
        val (startTime, endTime) = computeTimeRange(dateFilter)
        val todayShamsi = JalaliCalendar.now().format()
        val currentMonth = JalaliCalendar.currentYearMonth()

        txList.filter { t ->
            val matchesTime = when (dateFilter) {
                DateRangeFilter.TODAY -> TodayChartAggregator.isTransactionOnDate(t, todayShamsi, startTime, endTime)
                DateRangeFilter.THIS_MONTH -> currentMonth.matches(t.shamsiDate, t.timestamp)
                else -> t.timestamp in startTime..endTime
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
        list.filter { it.isWithdrawal }.sumOf { it.amount.coerceAtLeast(0L) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val reportDailySummaries: StateFlow<List<DailyFinancialSummary>> = reportTransactions.map { list ->
        DailyReportAggregator.buildDailySummaries(list)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
        computeBankSummaries(txList, cards)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reportCategorySummaries: StateFlow<List<CategorySummary>> = reportTransactions.map { list ->
        val expenseList = list.filter { it.isWithdrawal }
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
            val existingTransactions = transactionDao.getAllTransactionsSync()
            val isDup = SmsImportManager.isDuplicateTransaction(existingTransactions, result)
            if (!isDup) {
                val transaction = Transaction(
                    bankName = result.bankName.trim(),
                    cardNumber = result.cardNumber.trim(),
                    type = result.type,
                    amount = result.amountRials.coerceAtLeast(0L),
                    balance = result.balanceRials?.coerceAtLeast(0L),
                    category = result.category,
                    description = result.description,
                    timestamp = result.timestamp,
                    shamsiDate = result.shamsiDate,
                    timeString = result.timeString,
                    rawSms = result.rawSms
                )
                transactionDao.insert(transaction)
            }

            // Update or create card with current balance (in Rials)
            syncCardBalance(result.bankName.trim(), result.cardNumber.trim(), result.balanceRials, result.timestamp)
            val detectedPairs = InternalTransferDetector.detectAndMarkTransfersInDb(db)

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
            } else if (detectedPairs > 0) {
                _userMessage.emit("تراکنش به عنوان «انتقال بین حساب‌ها» شناسایی و ثبت شد")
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
            val existingTransactions = transactionDao.getAllTransactionsSync()
            if (SmsImportManager.isDuplicateTransaction(existingTransactions, result)) {
                _userMessage.emit("این تراکنش قبلاً ثبت شده است (تکراری)")
                return@launch
            }

            val transaction = Transaction(
                bankName = result.bankName.trim(),
                cardNumber = result.cardNumber.trim(),
                type = result.type,
                amount = result.amountRials.coerceAtLeast(0L),
                balance = result.balanceRials?.coerceAtLeast(0L),
                category = result.category,
                description = result.description,
                timestamp = result.timestamp,
                shamsiDate = result.shamsiDate,
                timeString = result.timeString,
                rawSms = result.rawSms
            )
            transactionDao.insert(transaction)

            // Update or create card with current balance (in Rials)
            syncCardBalance(result.bankName.trim(), result.cardNumber.trim(), result.balanceRials, result.timestamp)
            val detectedPairs = InternalTransferDetector.detectAndMarkTransfersInDb(db)

            if (detectedPairs > 0) {
                _userMessage.emit("انتقال همزمان بین حساب‌ها شناسایی و به عنوان «انتقال» ثبت شد")
            } else {
                _userMessage.emit("تراکنش و مانده حساب با موفقیت به ریال ثبت شد")
            }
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

            val existing = transactionDao.getAllTransactionsSync().toMutableList()
            val uniqueItems = mutableListOf<ParsedSmsResult>()
            val transactionsToInsert = mutableListOf<Transaction>()

            for (result in validItems) {
                if (SmsImportManager.isDuplicateTransaction(existing, result)) continue
                val tx = Transaction(
                    bankName = result.bankName.trim(),
                    cardNumber = result.cardNumber.trim(),
                    type = result.type,
                    amount = result.amountRials.coerceAtLeast(0L),
                    balance = result.balanceRials?.coerceAtLeast(0L),
                    category = result.category,
                    description = result.description,
                    timestamp = result.timestamp,
                    shamsiDate = result.shamsiDate,
                    timeString = result.timeString,
                    rawSms = result.rawSms
                )
                transactionsToInsert.add(tx)
                existing.add(tx)
                uniqueItems.add(result)
            }

            if (transactionsToInsert.isEmpty()) {
                _userMessage.emit("تمام تراکنش‌های این فهرست قبلاً ثبت شده‌اند")
                smsInput.value = ""
                parsedResults.value = emptyList()
                return@launch
            }

            transactionDao.insertAll(transactionsToInsert)

            // Update card balances and cards chronologically (in Rials)
            uniqueItems.sortedBy { it.timestamp }.forEach { res ->
                syncCardBalance(res.bankName.trim(), res.cardNumber.trim(), res.balanceRials, res.timestamp)
            }
            val detectedPairs = InternalTransferDetector.detectAndMarkTransfersInDb(db)

            val skipped = validItems.size - transactionsToInsert.size
            val transferSuffix = if (detectedPairs > 0) {
                " (${NumberFormatUtils.toPersianDigits(detectedPairs.toString())} انتقال بین حساب‌ها)"
            } else ""
            val msg = if (skipped > 0) {
                "${transactionsToInsert.size} تراکنش جدید ثبت شد ($skipped مورد تکراری نادیده گرفته شد)$transferSuffix"
            } else {
                "${transactionsToInsert.size} تراکنش و مانده‌های حساب به ریال ثبت شدند$transferSuffix"
            }
            _userMessage.emit(msg)
            smsInput.value = ""
            parsedResults.value = emptyList()
        }
    }

    fun updateCardBalance(cardId: Long, newBalance: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val cards = cardDao.getAllCardsSync()
            val card = cards.find { it.id == cardId }
            if (card != null) {
                if (newBalance <= 0L) {
                    cardDao.delete(card)
                    _userMessage.emit("حساب ${card.bankName} به دلیل موجودی صفر حذف شد")
                } else {
                    cardDao.update(card.copy(currentBalance = newBalance))
                    _userMessage.emit("مانده حساب ${card.bankName} به ${NumberFormatUtils.formatWithCommas(newBalance)} ریال بروزرسانی شد")
                }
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

    /**
     * Full recalculation and refresh of all incomes, expenses, and card balances strictly in Rials:
     * 1. Imports any new bank SMS from the last 30 days if SMS read permission is granted.
     * 2. Re-verifies SMS-backed transactions in Rials (fixing unit/amount/type errors).
     * 3. Removes duplicate transactions so expenses are never double-counted.
     * 4. Re-syncs all bank card balances to the latest Rial transaction balance.
     */
    fun recalculateIncomeAndExpenses(context: Context) {
        if (isRecalculatingFinancials.value) return
        viewModelScope.launch(Dispatchers.IO) {
            isRecalculatingFinancials.value = true
            try {
                var newlyImported = 0
                if (SmsImportManager.hasReadSmsPermission(context)) {
                    val syncSummary = SmsImportManager.syncRecentInboxSms(context, sinceDays = 30)
                    newlyImported = syncSummary.importedCount
                    hasSmsPermissions.value = SmsImportManager.hasAllSmsPermissions(context)
                }

                val report = FinancialRecalculator.recalculateDatabaseInRials(db)

                val details = mutableListOf<String>()
                if (newlyImported > 0) {
                    details.add("${NumberFormatUtils.toPersianDigits(newlyImported.toString())} پیامک جدید")
                }
                if (report.repairedCount > 0) {
                    details.add("${NumberFormatUtils.toPersianDigits(report.repairedCount.toString())} اصلاح تاریخ و ریال")
                }
                if (report.removedOtpCount > 0) {
                    details.add("${NumberFormatUtils.toPersianDigits(report.removedOtpCount.toString())} پیامک غیرتراکنشی حذف شد")
                }
                if (report.removedDuplicatesCount > 0) {
                    details.add("${NumberFormatUtils.toPersianDigits(report.removedDuplicatesCount.toString())} تکراری حذف شد")
                }
                if (report.detectedTransfersCount > 0) {
                    details.add("${NumberFormatUtils.toPersianDigits(report.detectedTransfersCount.toString())} انتقال بین حساب‌ها")
                }

                val incomeStr = NumberFormatUtils.formatWithCommas(report.totalIncomeRials)
                val expenseStr = NumberFormatUtils.formatWithCommas(report.totalExpenseRials)
                val prefix = if (details.isNotEmpty()) {
                    "بروزرسانی انجام شد (${details.joinToString("، ")}) — "
                } else {
                    "درآمد و هزینه‌ها به ریال بروزرسانی شد — "
                }
                _userMessage.emit("${prefix}درآمد: $incomeStr ریال | هزینه: $expenseStr ریال")
            } catch (e: Exception) {
                _userMessage.emit("خطا در بروزرسانی درآمد و هزینه‌ها: ${e.localizedMessage ?: ""}")
            } finally {
                isRecalculatingFinancials.value = false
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
            if (card.currentBalance <= 0L) {
                _userMessage.emit("کارت یا حساب با موجودی صفر ثبت نمی‌شود")
                return@launch
            }
            val cleanBank = card.bankName.trim()
            val cleanCardNum = NumberFormatUtils.toEnglishDigits(card.cardNumber).trim()
            val normalizedCard = card.copy(
                bankName = cleanBank,
                cardNumber = cleanCardNum
            )
            if (normalizedCard.id == 0L) {
                cardDao.insert(normalizedCard)
                _userMessage.emit("کارت جدید افزوده شد")
            } else {
                val previous = cardDao.getAllCardsSync().find { it.id == normalizedCard.id }
                cardDao.update(normalizedCard)
                if (previous != null && previous.bankName.trim() != cleanBank) {
                    val prevCardNum = NumberFormatUtils.toEnglishDigits(previous.cardNumber).trim()
                    val allTxs = transactionDao.getAllTransactionsSync()
                    allTxs.filter { tx ->
                        val txCard = NumberFormatUtils.toEnglishDigits(tx.cardNumber).trim()
                        txCard == cleanCardNum || txCard == prevCardNum
                    }.forEach { tx ->
                        transactionDao.update(tx.copy(bankName = cleanBank))
                    }
                    _userMessage.emit("نام بانک به «$cleanBank» و مشخصات کارت بروزرسانی شد")
                } else {
                    _userMessage.emit("اطلاعات کارت بروزرسانی شد")
                }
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
        saveGitHubSettings(context, rawInput, githubToken.value)
    }

    fun saveGitHubSettings(context: Context, rawRepoInput: String, rawTokenInput: String) {
        val normalizedRepo = GitHubUpdateManager.saveConfiguredRepo(context, rawRepoInput)
        val normalizedToken = GitHubUpdateManager.saveConfiguredToken(context, rawTokenInput)
        githubRepo.value = normalizedRepo
        githubToken.value = normalizedToken
        viewModelScope.launch {
            if (normalizedRepo.isBlank()) {
                updateState.value = AppUpdateState.RepoNotConfigured
                _userMessage.emit("فرمت آدرس مخزن گیتهاب نامعتبر است (مثال: username/repo)")
            } else {
                val tokenStatus = if (normalizedToken.isNotBlank()) " (با توکن دسترسی)" else ""
                _userMessage.emit("تنظیمات گیتهاب ذخیره شد: $normalizedRepo$tokenStatus")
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
                    _userMessage.emit("ابتدا آدرس مخزن گیتهاب (owner/repo) را در تنظیمات وارد کنید")
                }
            }
            return
        }

        if (updateState.value is AppUpdateState.Checking) return

        viewModelScope.launch {
            updateState.value = AppUpdateState.Checking
            val result = GitHubUpdateManager.checkLatestRelease(
                repoSlug = repo,
                installedSigningSha256 = installedSigningSha256,
                githubToken = githubToken.value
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

    fun downloadAndInstallUpdate(context: Context, update: AppUpdateState.UpdateAvailable) {
        if (updateState.value is AppUpdateState.Downloading) return
        isUpdateBannerDismissed.value = false
        viewModelScope.launch {
            updateState.value = AppUpdateState.Downloading(
                latestVersionName = update.latestVersionName,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = -1L
            )
            val result = GitHubUpdateManager.downloadApkToCache(
                context = context.applicationContext,
                downloadUrl = update.downloadUrl,
                versionName = update.latestVersionName,
                apiAssetUrl = update.apiAssetUrl,
                githubToken = githubToken.value,
                onProgress = { percent, downloaded, total ->
                    updateState.value = AppUpdateState.Downloading(
                        latestVersionName = update.latestVersionName,
                        progressPercent = percent,
                        downloadedBytes = downloaded,
                        totalBytes = total
                    )
                }
            )
            result.onSuccess { apkFile ->
                updateState.value = AppUpdateState.ReadyToInstall(
                    latestVersionName = update.latestVersionName,
                    apkFilePath = apkFile.absolutePath,
                    downloadUrl = update.downloadUrl,
                    releaseUrl = update.releaseUrl
                )
                if (!GitHubUpdateManager.canInstallPackages(context)) {
                    _userMessage.emit("لطفاً مجوز «نصب از منابع ناشناس» را فعال کرده و سپس روی دکمه نصب بزنید")
                    GitHubUpdateManager.openUnknownSourcesSettings(context)
                } else {
                    val launched = GitHubUpdateManager.installDownloadedApk(context, apkFile)
                    if (launched) {
                        _userMessage.emit("فایل بروزرسانی دانلود شد؛ صفحه نصب اندروید باز شد")
                    } else {
                        _userMessage.emit("فایل آماده است؛ برای نصب از دکمه نصب یا لینک مرورگر استفاده کنید")
                    }
                }
            }.onFailure { err ->
                updateState.value = update
                _userMessage.emit(err.message ?: "خطا در دانلود فایل بروزرسانی از گیتهاب")
            }
        }
    }

    fun installReadyUpdate(context: Context) {
        val ready = updateState.value as? AppUpdateState.ReadyToInstall ?: return
        val apkFile = java.io.File(ready.apkFilePath)
        if (!apkFile.exists()) {
            checkForGitHubUpdate(silent = false)
            return
        }
        if (!GitHubUpdateManager.canInstallPackages(context)) {
            viewModelScope.launch {
                _userMessage.emit("ابتدا مجوز «نصب از منابع ناشناس» را برای این برنامه فعال کنید")
            }
            GitHubUpdateManager.openUnknownSourcesSettings(context)
            return
        }
        val launched = GitHubUpdateManager.installDownloadedApk(context, apkFile)
        if (!launched) {
            openUpdateDownload(context, ready.downloadUrl)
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
