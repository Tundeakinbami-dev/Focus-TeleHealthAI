package com.focustelehealth.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persisted measurement entity stored locally when the user opts in to measurement history.
 */
@Entity(tableName = "measurements")
data class MeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pulseBpm: Int?,
    val hrvRmssdMs: Int?,
    val breathingRateBpm: Int?,
    val manualSpo2Pct: Int?,
    val confidencePct: Int?,
    val timestamp: Long,
    val isDemoData: Boolean,
    val note: String? = null
)
