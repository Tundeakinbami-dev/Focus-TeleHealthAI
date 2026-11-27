package com.focustelehealth.app.sensing

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveExposureAdvisorTest {

    @Test
    fun selectOptimalFpsPairPrefersAdaptiveHighRangeOverFixed30() {
        val ranges = listOf(
            7 to 30,
            15 to 30,
            24 to 30,
            30 to 30
        )
        val chosen = AdaptiveExposureAdvisor.selectOptimalFpsPair(ranges)
        assertEquals(24 to 30, chosen)
    }

    @Test
    fun selectOptimalFpsPairFallsBackToFixed30WhenNoAdaptiveHighRange() {
        val ranges = listOf(
            10 to 30,
            15 to 30,
            30 to 30
        )
        val chosen = AdaptiveExposureAdvisor.selectOptimalFpsPair(ranges)
        assertEquals(30 to 30, chosen)
    }

    @Test
    fun computeNextExposureIndexBoostsDimFaceAndReducesOverexposedFace() {
        assertEquals(2, AdaptiveExposureAdvisor.computeNextExposureIndex(60, 0, -6, 6))
        assertEquals(1, AdaptiveExposureAdvisor.computeNextExposureIndex(95, 0, -6, 6))
        assertEquals(0, AdaptiveExposureAdvisor.computeNextExposureIndex(140, 0, -6, 6))
        assertEquals(-1, AdaptiveExposureAdvisor.computeNextExposureIndex(190, 0, -6, 6))
        assertEquals(-2, AdaptiveExposureAdvisor.computeNextExposureIndex(230, 0, -6, 6))
    }

    @Test
    fun computeNextExposureIndexClampsToHardwareBounds() {
        assertEquals(4, AdaptiveExposureAdvisor.computeNextExposureIndex(50, 3, -4, 4))
        assertEquals(-4, AdaptiveExposureAdvisor.computeNextExposureIndex(240, -3, -4, 4))
    }
}
