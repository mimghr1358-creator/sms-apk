package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.BankCard
import kotlinx.coroutines.flow.Flow

@Dao
interface BankCardDao {

    @Query("SELECT * FROM bank_cards ORDER BY id ASC")
    fun getAllCards(): Flow<List<BankCard>>

    @Query("SELECT * FROM bank_cards ORDER BY id ASC")
    suspend fun getAllCardsSync(): List<BankCard>

    @Query("SELECT * FROM bank_cards WHERE cardNumber = :cardNumber LIMIT 1")
    suspend fun getCardByNumber(cardNumber: String): BankCard?

    @Query("SELECT * FROM bank_cards WHERE bankName = :bankName LIMIT 1")
    suspend fun getCardByBank(bankName: String): BankCard?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(card: BankCard): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(cards: List<BankCard>): List<Long>

    @Update
    suspend fun update(card: BankCard)

    @Delete
    suspend fun delete(card: BankCard)

    @Query("DELETE FROM bank_cards WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bank_cards SET currentBalance = :newBalance WHERE cardNumber = :cardNumber")
    suspend fun updateBalanceByCardNumber(cardNumber: String, newBalance: Long)

    @Query("DELETE FROM bank_cards")
    suspend fun deleteAll()
}
