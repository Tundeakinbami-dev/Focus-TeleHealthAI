package com.focustelehealth.app.data.repository

import com.focustelehealth.app.data.local.MeasurementDao
import com.focustelehealth.app.data.local.MeasurementEntity
import com.focustelehealth.app.data.local.UserPreferencesRepository
import com.focustelehealth.app.sensing.VitalsReading
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for physiological measurement persistence.
 * Respects user opt-in consent for local history.
 */
class MeasurementRepository(
    private val measurementDao: MeasurementDao,
    private val preferencesRepository: UserPreferencesRepository
) {
    fun getAllMeasurements(): Flow<List<MeasurementEntity>> {
        return measurementDao.getAllMeasurements()
    }

    fun getMeasurementsLast7Days(): Flow<List<MeasurementEntity>> {
        val sevenDaysAgo = System.currentTimeMillis() - (7 * 24 * 60 * 60 * 1000L)
        return measurementDao.getMeasurementsSince(sevenDaysAgo)
    }

    suspend fun recordReadingIfPermitted(reading: VitalsReading) {
        if (!preferencesRepository.historyEnabled.value) {
            return
        }
        val entity = MeasurementEntity(
            pulseBpm = reading.pulseBpm,
            hrvRmssdMs = reading.hrvRmssdMs,
            breathingRateBpm = reading.breathingRateBpm,
            manualSpo2Pct = reading.manualSpo2Pct,
            confidencePct = reading.confidencePct,
            timestamp = reading.timestamp,
            isDemoData = reading.isDemoData
        )
        measurementDao.insertMeasurement(entity)
    }

    suspend fun deleteMeasurement(id: Long) {
        measurementDao.deleteById(id)
    }

    suspend fun clearAllHistory() {
        measurementDao.clearAll()
    }
}
