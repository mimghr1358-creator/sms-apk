package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun getAllTransactions(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    fun getTransactionsByDateRange(startTime: Long, endTime: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE cardNumber = :cardNumber ORDER BY timestamp DESC")
    fun getTransactionsByCard(cardNumber: String): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE category = :category ORDER BY timestamp DESC")
    fun getTransactionsByCategory(category: String): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): Transaction?

    @Query("SELECT SUM(amount) FROM transactions WHERE type IN ('DEPOSIT', 'واریز')")
    fun getTotalIncome(): Flow<Long?>

    @Query("SELECT SUM(amount) FROM transactions WHERE type IN ('WITHDRAWAL', 'برداشت')")
    fun getTotalExpense(): Flow<Long?>

    @Query("SELECT SUM(amount) FROM transactions WHERE type IN ('DEPOSIT', 'واریز') AND timestamp BETWEEN :startTime AND :endTime")
    fun getIncomeByDateRange(startTime: Long, endTime: Long): Flow<Long?>

    @Query("SELECT SUM(amount) FROM transactions WHERE type IN ('WITHDRAWAL', 'برداشت') AND timestamp BETWEEN :startTime AND :endTime")
    fun getExpenseByDateRange(startTime: Long, endTime: Long): Flow<Long?>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun getAllTransactionsSync(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    suspend fun getTransactionsByDateRangeSync(startTime: Long, endTime: Long): List<Transaction>

    @Query("SELECT * FROM transactions WHERE cardNumber = :cardNumber ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestTransactionByCardSync(cardNumber: String): Transaction?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: Transaction): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<Transaction>): List<Long>

    @Update
    suspend fun update(transaction: Transaction)

    @Delete
    suspend fun delete(transaction: Transaction)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}
