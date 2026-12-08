package com.example.soowiged

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface IndicatorDao {

    @Query("SELECT * FROM indicators ORDER BY displayOrder, id")
    fun observeAll(): Flow<List<IndicatorEntity>>

    @Query("SELECT * FROM indicators WHERE id = :id")
    suspend fun getById(id: Long): IndicatorEntity?

    @Insert
    suspend fun insert(indicator: IndicatorEntity): Long

    @Update
    suspend fun update(indicator: IndicatorEntity)

    @Query("UPDATE indicators SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM indicators WHERE id = :id")
    suspend fun delete(id: Long)

    // Per-coin enabled state
    @Query("SELECT indicatorId FROM coin_indicators WHERE symbol = :symbol AND enabled = 1")
    fun observeEnabledIds(symbol: String): Flow<List<Long>>

    @Query(
        "SELECT i.* FROM indicators i INNER JOIN coin_indicators c " +
                "ON c.indicatorId = i.id WHERE c.symbol = :symbol AND c.enabled = 1 " +
                "ORDER BY i.displayOrder, i.id"
    )
    suspend fun getEnabledForCoin(symbol: String): List<IndicatorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setCoinIndicator(link: CoinIndicatorEntity)
}