package com.example.data.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.Transaction
import com.example.util.JalaliCalendar
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

object ExcelExporter {

    /**
     * Generates a CSV string formatted for Excel with UTF-8 BOM.
     */
    fun generateCsvContent(transactions: List<Transaction>): String {
        val sb = StringBuilder()
        // Headers
        sb.append("ردیف,شناسه,تاریخ شمسی,ساعت,نام بانک,شماره کارت/حساب,نوع تراکنش,مبلغ (ریال),دسته‌بندی,مانده پس از تراکنش (ریال),توضیحات / بابت,متن خام پیامک\n")

        transactions.forEachIndexed { index, t ->
            val rowNum = index + 1
            val id = t.id
            val date = escapeCsv(t.shamsiDate)
            val time = escapeCsv(t.timeString)
            val bank = escapeCsv(t.bankName)
            val card = escapeCsv(t.cardNumber)
            val type = when {
                t.isTransfer -> "انتقال بین حساب‌ها"
                t.isDeposit -> "واریز (درآمد)"
                else -> "برداشت (هزینه)"
            }
            val amount = t.amount
            val category = escapeCsv(t.category)
            val balance = t.balance?.toString() ?: "-"
            val desc = escapeCsv(t.description)
            val raw = escapeCsv(t.rawSms.replace("\n", " ").replace("\r", " "))

            sb.append("$rowNum,$id,$date,$time,$bank,$card,$type,$amount,$category,$balance,$desc,$raw\n")
        }

        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        var str = value.trim()
        if (str.contains(",") || str.contains("\"") || str.contains("\n")) {
            str = str.replace("\"", "\"\"")
            return "\"$str\""
        }
        return str
    }

    /**
     * Exports transactions to a CSV file in app cache and launches Android Share Sheet to open in Excel or send.
     */
    fun exportAndShare(context: Context, transactions: List<Transaction>): Boolean {
        try {
            val csvContent = generateCsvContent(transactions)
            val currentDate = JalaliCalendar.now().format("-")
            val fileName = "گزارش_پیامک_بانکی_$currentDate.csv"
            val exportDir = File(context.cacheDir, "exports")
            if (!exportDir.exists()) {
                exportDir.mkdirs()
            }
            val file = File(exportDir, fileName)

            // Write with UTF-8 BOM (\uFEFF) so Excel displays Persian correctly
            FileOutputStream(file).use { fos ->
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    writer.write("\uFEFF") // UTF-8 BOM
                    writer.write(csvContent)
                    writer.flush()
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "گزارش تراکنش‌های بانکی - $currentDate")
                putExtra(Intent.EXTRA_TEXT, "خروجی اکسل تراکنش‌های بانکی (تعداد: ${transactions.size})")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "باز کردن در اکسل یا اشتراک‌گذاری")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    /**
     * Copies CSV data to clipboard so user can paste directly into Google Sheets or web Excel.
     */
    fun copyToClipboard(context: Context, transactions: List<Transaction>) {
        val csv = generateCsvContent(transactions)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Bank SMS Export", csv)
        clipboard.setPrimaryClip(clip)
    }
}
