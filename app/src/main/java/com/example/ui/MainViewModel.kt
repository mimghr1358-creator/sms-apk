package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.export.ExcelExporter
import com.example.data.model.*
import com.example.data.parser.BankSmsParser
import com.example.data.parser.BankSmsSample
import com.example.data.parser.SampleBankMessages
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

    // Filters
    val selectedDateFilter = MutableStateFlow(DateRangeFilter.ALL)
    val selectedCategoryFilter = MutableStateFlow<String?>(null)
    val selectedCardFilter = MutableStateFlow<String?>(null)
    val searchQuery = MutableStateFlow("")

    // SMS Parser screen states
    val smsInput = MutableStateFlow("")
    val isBulkMode = MutableStateFlow(false)
    val parsedResults = MutableStateFlow<List<ParsedSmsResult>>(emptyList())

    // Snack / Toast message event
    private val _userMessage = MutableSharedFlow<String>()
    val userMessage = _userMessage.asSharedFlow()

    init {
        // Seed default demo data if first run
        viewModelScope.launch(Dispatchers.IO) {
            val existing = transactionDao.getAllTransactionsSync()
            if (existing.isEmpty()) {
                seedDemoTransactions()
            }
        }
    }

    // Filtered transactions stream
    val filteredTransactions: StateFlow<List<Transaction>> = combine(
        allTransactions,
        selectedDateFilter,
        selectedCategoryFilter,
        selectedCardFilter,
        searchQuery
    ) { txList, dateFilter, catFilter, cardFilter, query ->
        val (startTime, endTime) = computeTimeRange(dateFilter)

        txList.filter { t ->
            val matchesTime = t.timestamp in startTime..endTime
            val matchesCategory = catFilter == null || t.category == catFilter
            val matchesCard = cardFilter == null || t.cardNumber == cardFilter
            val matchesSearch = query.isBlank() ||
                    t.description.contains(query, ignoreCase = true) ||
                    t.bankName.contains(query, ignoreCase = true) ||
                    t.category.contains(query, ignoreCase = true) ||
                    t.cardNumber.contains(query)

            matchesTime && matchesCategory && matchesCard && matchesSearch
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Aggregates for filtered data
    val filteredIncome: StateFlow<Long> = filteredTransactions.map { list ->
        list.filter { it.isDeposit }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val filteredExpense: StateFlow<Long> = filteredTransactions.map { list ->
        list.filter { !it.isDeposit }.sumOf { it.amount }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    // Category Breakdown summaries for Charts
    val categorySummaries: StateFlow<List<CategorySummary>> = filteredTransactions.map { list ->
        val expenseList = list.filter { !it.isDeposit }
        val totalExp = expenseList.sumOf { it.amount }.coerceAtLeast(1L)

        val groups = expenseList.groupBy { it.category }
        val colorMap = mapOf(
            "خرید" to 0xFF2563EBL,
            "انتقال" to 0xFFD97706L,
            "هزینه" to 0xFFDC2626L,
            "سایر" to 0xFF64748BL,
            "درآمد" to 0xFF16A34AL
        )

        groups.map { (cat, items) ->
            val sum = items.sumOf { it.amount }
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
                amount = result.amountTomans,
                balance = result.balanceTomans,
                category = result.category,
                description = result.description,
                timestamp = result.timestamp,
                shamsiDate = result.shamsiDate,
                timeString = result.timeString,
                rawSms = result.rawSms
            )
            transactionDao.insert(transaction)

            // Update or create card with current balance
            syncCardBalance(result.bankName, result.cardNumber, result.balanceTomans)

            if (saveAsTemplate && result.rawSms.isNotBlank()) {
                val template = BankSmsTemplate(
                    bankName = result.bankName,
                    templateTitle = "الگوی پیامک ${result.bankName} (${result.cardNumber})",
                    sampleSms = result.rawSms,
                    cardIdentifier = result.cardNumber,
                    typePattern = if (result.rawSms.contains("-") || result.rawSms.contains("+")) "SIGN_INDICATOR" else "KEYWORD",
                    defaultCategory = result.category,
                    isRial = result.isRialConverted
                )
                templateDao.insert(template)
                _userMessage.emit("تراکنش، مانده حساب و قالب ${result.bankName} ذخیره شدند")
            } else {
                _userMessage.emit("تراکنش و مانده حساب با موفقیت ثبت شد")
            }

            smsInput.value = ""
            parsedResults.value = emptyList()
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
                amount = result.amountTomans,
                balance = result.balanceTomans,
                category = result.category,
                description = result.description,
                timestamp = result.timestamp,
                shamsiDate = result.shamsiDate,
                timeString = result.timeString,
                rawSms = result.rawSms
            )
            transactionDao.insert(transaction)

            // Update or create card with current balance
            syncCardBalance(result.bankName, result.cardNumber, result.balanceTomans)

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
                    amount = result.amountTomans,
                    balance = result.balanceTomans,
                    category = result.category,
                    description = result.description,
                    timestamp = result.timestamp,
                    shamsiDate = result.shamsiDate,
                    timeString = result.timeString,
                    rawSms = result.rawSms
                )
            }
            transactionDao.insertAll(transactions)

            // Update card balances and cards
            validItems.forEach { res ->
                syncCardBalance(res.bankName, res.cardNumber, res.balanceTomans)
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
                _userMessage.emit("مانده حساب ${card.bankName} به ${NumberFormatUtils.formatWithCommas(newBalance)} تومان بروزرسانی شد")
            }
        }
    }

    private suspend fun syncCardBalance(bankName: String, cardNumber: String, balanceTomans: Long?) {
        val cleanCard = cardNumber.trim()
        if (cleanCard.isBlank() || cleanCard == "----") return

        val existing = cardDao.getCardByNumber(cleanCard)
        if (existing != null) {
            if (balanceTomans != null) {
                cardDao.update(existing.copy(currentBalance = balanceTomans))
            }
        } else {
            val colorHex = when {
                bankName.contains("ملت") -> "#991B1B"
                bankName.contains("ملی") -> "#0F766E"
                bankName.contains("بلو") -> "#2563EB"
                bankName.contains("سامان") -> "#1E3A8A"
                bankName.contains("پاسارگاد") -> "#D97706"
                bankName.contains("تجارت") -> "#047857"
                bankName.contains("صادرات") -> "#4338CA"
                bankName.contains("سپه") -> "#B45309"
                else -> "#334155"
            }
            cardDao.insert(
                BankCard(
                    bankName = bankName,
                    cardNumber = cleanCard,
                    cardTitle = "حساب $bankName",
                    colorHex = colorHex,
                    currentBalance = balanceTomans ?: 0L
                )
            )
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch(Dispatchers.IO) {
            transactionDao.update(transaction)
            _userMessage.emit("تغییرات ذخیره شد")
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

    fun copyCsv(context: Context) {
        val list = filteredTransactions.value
        if (list.isEmpty()) {
            viewModelScope.launch { _userMessage.emit("هیچ تراکنشی وجود ندارد") }
            return
        }
        ExcelExporter.copyToClipboard(context, list)
        viewModelScope.launch { _userMessage.emit("داده‌های اکسل در حافظه کپی شدند") }
    }

    private fun computeTimeRange(filter: DateRangeFilter): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        val jalaliNow = JalaliCalendar.now()
        val startOfToday = JalaliCalendar.toTimestamp(jalaliNow.year, jalaliNow.month, jalaliNow.day)
        val endOfToday = startOfToday + 86400000L - 1L

        return when (filter) {
            DateRangeFilter.ALL -> 0L to Long.MAX_VALUE
            DateRangeFilter.TODAY -> startOfToday to endOfToday
            DateRangeFilter.THIS_WEEK -> (now - (7 * 86400000L)) to now
            DateRangeFilter.THIS_MONTH -> {
                val startOfMonth = JalaliCalendar.toTimestamp(jalaliNow.year, jalaliNow.month, 1)
                startOfMonth to now
            }
            DateRangeFilter.THIS_YEAR -> {
                val startOfYear = JalaliCalendar.toTimestamp(jalaliNow.year, 1, 1)
                startOfYear to now
            }
            DateRangeFilter.CUSTOM -> 0L to Long.MAX_VALUE
        }
    }

    private suspend fun seedDemoTransactions() {
        val samples = listOf(
            Transaction(
                bankName = "بانک ملت",
                cardNumber = "1234",
                type = "WITHDRAWAL",
                amount = 45000L,
                balance = 4850000L,
                category = "خرید",
                description = "خرید از فروشگاه افق کوروش",
                timestamp = System.currentTimeMillis() - 3600000L * 4,
                shamsiDate = JalaliCalendar.now().format(),
                timeString = "14:20",
                rawSms = "بانک ملت\nبرداشت: 450,000 ریال\nاز: 1234\nمانده: 48,500,000 ریال\nخرید از افق کوروش"
            ),
            Transaction(
                bankName = "بانک ملی",
                cardNumber = "5678",
                type = "DEPOSIT",
                amount = 2850000L,
                balance = 18200000L,
                category = "درآمد",
                description = "واریز حقوق آبان ماه",
                timestamp = System.currentTimeMillis() - 86400000L * 2,
                shamsiDate = JalaliCalendar.now().format(),
                timeString = "09:30",
                rawSms = "بانک ملی ایران\nواریز به حساب: 6037***5678\nمبلغ: 28,500,000 ریال\nمانده: 182,000,000 ریال\nحقوق"
            ),
            Transaction(
                bankName = "بلوبانک",
                cardNumber = "9012",
                type = "WITHDRAWAL",
                amount = 120000L,
                balance = 1350000L,
                category = "انتقال",
                description = "انتقال پایا به علی رضایی",
                timestamp = System.currentTimeMillis() - 86400000L * 3,
                shamsiDate = JalaliCalendar.now().format(),
                timeString = "18:15",
                rawSms = "بلوبانک\nمبلغ 120,000 تومان\nاز حساب 9012\nانتقال به علی رضایی"
            ),
            Transaction(
                bankName = "بانک سامان",
                cardNumber = "3344",
                type = "WITHDRAWAL",
                amount = 85000L,
                balance = 2400000L,
                category = "هزینه",
                description = "پرداخت قبض گاز و برق",
                timestamp = System.currentTimeMillis() - 86400000L * 5,
                shamsiDate = JalaliCalendar.now().format(),
                timeString = "21:40",
                rawSms = "بانک سامان\nبرداشت: 850,000 ریال\nپرداخت قبوض خدماتی"
            ),
            Transaction(
                bankName = "بانک پاسارگاد",
                cardNumber = "7788",
                type = "DEPOSIT",
                amount = 450000L,
                balance = 6800000L,
                category = "درآمد",
                description = "واریز سود سپرده سرمایه گذاری",
                timestamp = System.currentTimeMillis() - 86400000L * 7,
                shamsiDate = JalaliCalendar.now().format(),
                timeString = "08:00",
                rawSms = "بانک پاسارگاد\nواریز: 4,500,000 ریال\nسود سپرده"
            )
        )
        transactionDao.insertAll(samples)

        if (cardDao.getAllCardsSync().isEmpty()) {
            cardDao.insertAll(
                listOf(
                    BankCard(bankName = "بانک ملت", cardNumber = "1234", cardTitle = "کارت اصلی خرید", colorHex = "#991B1B", currentBalance = 4850000L),
                    BankCard(bankName = "بانک ملی", cardNumber = "5678", cardTitle = "حساب حقوق", colorHex = "#0F766E", currentBalance = 18200000L),
                    BankCard(bankName = "بلوبانک", cardNumber = "9012", cardTitle = "کارت پرداخت روزمره", colorHex = "#2563EB", currentBalance = 1350000L),
                    BankCard(bankName = "بانک سامان", cardNumber = "3344", cardTitle = "حساب پس‌انداز", colorHex = "#1E3A8A", currentBalance = 2400000L),
                    BankCard(bankName = "بانک پاسارگاد", cardNumber = "7788", cardTitle = "سپرده سرمایه‌گذاری", colorHex = "#D97706", currentBalance = 6800000L)
                )
            )
        }
    }
}
