package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.BankCard
import com.example.data.model.BankSmsTemplate
import com.example.data.model.CategoryRule
import com.example.data.model.Transaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        Transaction::class,
        BankCard::class,
        CategoryRule::class,
        BankSmsTemplate::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun bankCardDao(): BankCardDao
    abstract fun categoryRuleDao(): CategoryRuleDao
    abstract fun bankSmsTemplateDao(): BankSmsTemplateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Correct previously misclassified 3003... template from Bank Mellat to Bank Mehr
                db.execSQL(
                    """
                    UPDATE bank_sms_templates
                    SET bankName = 'بانک مهر',
                        templateTitle = 'الگوی استاندارد بانک مهر',
                        cardIdentifier = '300354736321'
                    WHERE sampleSms LIKE '%300354736321%' OR templateTitle = 'الگوی استاندارد پیامک بانک ملت'
                    """.trimIndent()
                )
                // Seed accurate Bank Mellat & Bank Refah templates if missing
                db.execSQL(
                    """
                    INSERT INTO bank_sms_templates (bankName, templateTitle, sampleSms, cardIdentifier, typePattern, defaultCategory, isRial, accountLineIndex, amountLineIndex, dateLineIndex, balanceLineIndex, createdAt)
                    SELECT 'بانک ملت', 'الگوی استاندارد پیامک بانک ملت', 'حساب1256573706\nواریز14,625\nمانده4,071,016\n05/08/20-08:43', '1256573706', 'KEYWORD', 'درآمد', 1, 0, 1, 3, 2, ${System.currentTimeMillis()}
                    WHERE NOT EXISTS (SELECT 1 FROM bank_sms_templates WHERE bankName = 'بانک ملت' AND cardIdentifier = '1256573706')
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO bank_sms_templates (bankName, templateTitle, sampleSms, cardIdentifier, typePattern, defaultCategory, isRial, accountLineIndex, amountLineIndex, dateLineIndex, balanceLineIndex, createdAt)
                    SELECT 'بانک رفاه', 'الگوی استاندارد پیامک بانک رفاه', 'حساب70832304\nپایا3,268,000+\nمانده6,478,153\n08/24-13:14', '70832304', 'SIGN_INDICATOR', 'درآمد', 1, 0, 1, 3, 2, ${System.currentTimeMillis()}
                    WHERE NOT EXISTS (SELECT 1 FROM bank_sms_templates WHERE bankName = 'بانک رفاه' AND cardIdentifier = '70832304')
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bank_sms_manager.db"
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Fresh database already seeds balances in Rials; skip legacy Toman migration.
                            RialCurrencyMigrator.markMigrated(context.applicationContext)
                            CoroutineScope(Dispatchers.IO).launch {
                                getInstance(context).populateDefaults()
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }

    suspend fun populateDefaults() {
        val defaultRules = listOf(
            CategoryRule(
                categoryName = "خرید",
                keywords = "خرید از,خرید,پایانه,پوز,pos,شاپرک,فروشگاه,پرداخت,اینترنتی,اسنپ,تپسی,دیجی کالا",
                isBuiltIn = true
            ),
            CategoryRule(
                categoryName = "انتقال",
                keywords = "انتقال وجه,انتقال,کارت به کارت,حواله,پایا,ساتنا,شبا,پل,انتقال از,انتقال به",
                isBuiltIn = true
            ),
            CategoryRule(
                categoryName = "درآمد",
                keywords = "واریز,حقوق,سود سپرده,پاداش,واریز پایا,واریز ساتنا,واریز نقدی,واریز سود,انتقال به کارت شما",
                isBuiltIn = true
            ),
            CategoryRule(
                categoryName = "هزینه",
                keywords = "برداشت,قبض,کارمزد,قسط,برداشت وجه,خودپرداز,عوارض,بیمه,شارژ,پرداخت قبض",
                isBuiltIn = true
            ),
            CategoryRule(
                categoryName = "سایر",
                keywords = "تسویه,کارمزد پیامک,مسدودی,اصلاحیه",
                isBuiltIn = true
            )
        )
        categoryRuleDao().insertAll(defaultRules)

        val defaultCards = listOf(
            BankCard(
                bankName = "بانک مهر",
                cardNumber = "300361963447",
                cardTitle = "حساب مهر ۱",
                colorHex = "#047857",
                currentBalance = 5690168L
            ),
            BankCard(
                bankName = "بانک مهر",
                cardNumber = "300354736321",
                cardTitle = "حساب مهر ۲",
                colorHex = "#065F46",
                currentBalance = 51946011L
            ),
            BankCard(
                bankName = "بانک ملت",
                cardNumber = "1256573706",
                cardTitle = "حساب بانک ملت",
                colorHex = "#B91C1C",
                currentBalance = 4071016L
            ),
            BankCard(
                bankName = "بانک رفاه",
                cardNumber = "70832304",
                cardTitle = "حساب بانک رفاه",
                colorHex = "#1E3A8A",
                currentBalance = 6478153L
            )
        )
        bankCardDao().insertAll(defaultCards)

        val defaultTemplates = listOf(
            BankSmsTemplate(
                bankName = "بانک مهر",
                templateTitle = "الگوی استاندارد بانک مهر",
                sampleSms = "300361963447\n1,150,000-\n1405/8/24-17:38\nمانده:5,690,168",
                cardIdentifier = "300361963447",
                typePattern = "SIGN_INDICATOR",
                defaultCategory = "هزینه",
                isRial = true,
                accountLineIndex = 0,
                amountLineIndex = 1,
                dateLineIndex = 2,
                balanceLineIndex = 3
            ),
            BankSmsTemplate(
                bankName = "بانک ملت",
                templateTitle = "الگوی استاندارد بانک ملت",
                sampleSms = "حساب1256573706\nواریز14,625\nمانده4,071,016\n05/08/20-08:43",
                cardIdentifier = "1256573706",
                typePattern = "KEYWORD",
                defaultCategory = "درآمد",
                isRial = true,
                accountLineIndex = 0,
                amountLineIndex = 1,
                dateLineIndex = 3,
                balanceLineIndex = 2
            ),
            BankSmsTemplate(
                bankName = "بانک رفاه",
                templateTitle = "الگوی استاندارد بانک رفاه",
                sampleSms = "حساب70832304\nپایا3,268,000+\nمانده6,478,153\n08/24-13:14",
                cardIdentifier = "70832304",
                typePattern = "SIGN_INDICATOR",
                defaultCategory = "درآمد",
                isRial = true,
                accountLineIndex = 0,
                amountLineIndex = 1,
                dateLineIndex = 3,
                balanceLineIndex = 2
            )
        )
        bankSmsTemplateDao().insertAll(defaultTemplates)
    }
}
