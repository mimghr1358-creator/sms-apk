package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    version = 2,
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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bank_sms_manager.db"
                )
                    .fallbackToDestructiveMigration()
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Populate default category rules on database creation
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
                bankName = "بانک ملت",
                cardNumber = "6321",
                cardTitle = "کارت روزمره (ملت)",
                colorHex = "#B91C1C", // Red
                currentBalance = 7632801L
            ),
            BankCard(
                bankName = "بانک ملی",
                cardNumber = "5678",
                cardTitle = "کارت حقوق (ملی)",
                colorHex = "#1E3A8A", // Deep Blue
                currentBalance = 18200000L
            ),
            BankCard(
                bankName = "بلوبانک",
                cardNumber = "9012",
                cardTitle = "بلو بانک (خرید آنلاین)",
                colorHex = "#0284C7", // Cyan/Blue
                currentBalance = 1350000L
            )
        )
        bankCardDao().insertAll(defaultCards)

        val defaultTemplates = listOf(
            BankSmsTemplate(
                bankName = "بانک ملت",
                templateTitle = "الگوی استاندارد پیامک بانک ملت",
                sampleSms = "300354736321\n50,025,000-\n1405/8/21-14:27\nمانده:76,328,011",
                cardIdentifier = "6321",
                typePattern = "SIGN_INDICATOR",
                defaultCategory = "هزینه",
                isRial = true,
                accountLineIndex = 0,
                amountLineIndex = 1,
                dateLineIndex = 2,
                balanceLineIndex = 3
            )
        )
        bankSmsTemplateDao().insertAll(defaultTemplates)
    }
}
