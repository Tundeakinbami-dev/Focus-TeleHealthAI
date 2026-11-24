package com.focustelehealth.app

import com.focustelehealth.app.sensing.DemoVitalsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoVitalsProviderTest {

    @Test
    fun demoVitalsProduceSpecifiedValues() {
        val reading = DemoVitalsProvider.createDemoReading()

        assertEquals(74, reading.pulseBpm)
        assertEquals(70, reading.hrvRmssdMs)
        assertEquals(15, reading.breathingRateBpm)
        assertEquals(98, reading.manualSpo2Pct)
        assertTrue("Demo vitals must be flagged as demo data", reading.isDemoData)
    }
}
