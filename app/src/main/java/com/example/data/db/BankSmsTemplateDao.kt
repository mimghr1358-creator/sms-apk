package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.BankSmsTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface BankSmsTemplateDao {

    @Query("SELECT * FROM bank_sms_templates ORDER BY id DESC")
    fun getAllTemplates(): Flow<List<BankSmsTemplate>>

    @Query("SELECT * FROM bank_sms_templates ORDER BY id DESC")
    suspend fun getAllTemplatesSync(): List<BankSmsTemplate>

    @Query("SELECT * FROM bank_sms_templates WHERE bankName = :bankName LIMIT 1")
    suspend fun getTemplateByBank(bankName: String): BankSmsTemplate?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: BankSmsTemplate): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(templates: List<BankSmsTemplate>): List<Long>

    @Update
    suspend fun update(template: BankSmsTemplate)

    @Delete
    suspend fun delete(template: BankSmsTemplate)

    @Query("DELETE FROM bank_sms_templates WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bank_sms_templates")
    suspend fun deleteAll()
}
