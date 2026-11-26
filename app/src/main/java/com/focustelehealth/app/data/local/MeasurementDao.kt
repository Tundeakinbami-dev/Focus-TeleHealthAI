package com.focustelehealth.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeasurement(measurement: MeasurementEntity): Long

    @Query("SELECT * FROM measurements ORDER BY timestamp DESC")
    fun getAllMeasurements(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements WHERE timestamp >= :sinceTimestamp ORDER BY timestamp ASC")
    fun getMeasurementsSince(sinceTimestamp: Long): Flow<List<MeasurementEntity>>

    @Query("DELETE FROM measurements WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM measurements")
    suspend fun clearAll(): Int
}
