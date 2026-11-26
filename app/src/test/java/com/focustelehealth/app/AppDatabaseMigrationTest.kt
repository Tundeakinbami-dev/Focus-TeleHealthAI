package com.focustelehealth.app

import com.focustelehealth.app.data.local.AppDatabase
import com.focustelehealth.app.data.local.MeasurementEntity
import com.focustelehealth.app.sensing.VitalsReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppDatabaseMigrationTest {

    @Test
    fun migration1To2MetadataIsConfigured() {
        assertEquals(1, AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, AppDatabase.MIGRATION_1_2.endVersion)
    }

    @Test
    fun measurementEntityAndVitalsReadingHoldSupportedMetrics() {
        val reading = VitalsReading(
            pulseBpm = 72,
            hrvRmssdMs = 64,
            breathingRateBpm = 15,
            confidencePct = 91
        )
        val entity = MeasurementEntity(
            pulseBpm = reading.pulseBpm,
            hrvRmssdMs = reading.hrvRmssdMs,
            breathingRateBpm = reading.breathingRateBpm,
            confidencePct = reading.confidencePct,
            timestamp = 1_700_000_000_000L,
            isDemoData = reading.isDemoData
        )

        assertEquals(72, entity.pulseBpm)
        assertEquals(64, entity.hrvRmssdMs)
        assertEquals(15, entity.breathingRateBpm)
        assertEquals(91, entity.confidencePct)
        assertFalse(entity.isDemoData)
    }
}
