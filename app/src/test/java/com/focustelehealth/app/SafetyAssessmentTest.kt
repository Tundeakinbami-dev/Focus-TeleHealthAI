package com.focustelehealth.app

import com.focustelehealth.app.domain.SafetyAssessment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyAssessmentTest {

    @Test
    fun criticalSymptomsTriggerImmediateEmergencyAdvice() {
        val result = SafetyAssessment.evaluateSymptoms(
            hasChestPain = true,
            hasSevereBreathingDifficulty = false,
            hasDizzinessOrFainting = false,
            hasSuddenWeaknessOrNumbness = false
        )

        assertEquals(SafetyAssessment.UrgencyLevel.EMERGENCY_SEEK_CARE, result.urgencyLevel)
        assertTrue(result.requiresImmediateEmergencyCare)
        assertTrue(result.recommendedAction.contains("emergency", ignoreCase = true))
    }

    @Test
    fun normalVitalsProduceStandardRangeStatus() {
        val result = SafetyAssessment.evaluateVitalsInformational(
            pulseBpm = 72,
            breathingRateBpm = 16
        )

        assertEquals(SafetyAssessment.UrgencyLevel.INFORMATIONAL, result.urgencyLevel)
        assertEquals("Standard Range", result.indicatorBadge)
    }

    @Test
    fun outOfRangeVitalsTriggerInformationalAttention() {
        val result = SafetyAssessment.evaluateVitalsInformational(
            pulseBpm = 115, // elevated resting pulse
            breathingRateBpm = 16
        )

        assertEquals(SafetyAssessment.UrgencyLevel.WARRANTS_ATTENTION, result.urgencyLevel)
        assertEquals("Informational Attention", result.indicatorBadge)
    }

    @Test
    fun outOfRangeBreathingRateTriggersInformationalAttention() {
        val result = SafetyAssessment.evaluateVitalsInformational(
            pulseBpm = 72,
            breathingRateBpm = 28
        )

        assertEquals(SafetyAssessment.UrgencyLevel.WARRANTS_ATTENTION, result.urgencyLevel)
        assertEquals("Informational Attention", result.indicatorBadge)
    }
}
