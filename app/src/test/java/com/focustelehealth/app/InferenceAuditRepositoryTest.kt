package com.focustelehealth.app

import com.focustelehealth.app.ai.InferenceAuditRepository
import com.focustelehealth.app.ai.model.InferenceAuditEvent
import com.focustelehealth.app.ai.model.InferenceSourceType
import com.focustelehealth.app.ai.model.SupportedLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class InferenceAuditRepositoryTest {

    @Test
    fun auditCountsIncrementCorrectly() {
        val repo = InferenceAuditRepository()

        assertEquals(0, repo.onDeviceCount.value)
        assertEquals(0, repo.cloudCount.value)
        assertEquals(0, repo.failedCount.value)

        // Successful On-Device Event
        repo.recordEvent(
            InferenceAuditEvent(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                promptTopic = "Pulse Analysis",
                language = SupportedLanguage.ENGLISH,
                requestedMode = "PREFER_ON_DEVICE",
                actualSource = InferenceSourceType.ON_DEVICE,
                success = true,
                durationMs = 120,
                details = "Executed on-device"
            )
        )
        assertEquals(1, repo.onDeviceCount.value)
        assertEquals(0, repo.cloudCount.value)

        // Successful Cloud Event
        repo.recordEvent(
            InferenceAuditEvent(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                promptTopic = "Yoruba Translation",
                language = SupportedLanguage.YORUBA,
                requestedMode = "ONLY_IN_CLOUD",
                actualSource = InferenceSourceType.IN_CLOUD,
                success = true,
                durationMs = 350,
                details = "Executed via cloud"
            )
        )
        assertEquals(1, repo.onDeviceCount.value)
        assertEquals(1, repo.cloudCount.value)

        // Failed Event (does not increment success counters)
        repo.recordEvent(
            InferenceAuditEvent(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                promptTopic = "Blocked Event",
                language = SupportedLanguage.IGBO,
                requestedMode = "ONLY_ON_DEVICE",
                actualSource = InferenceSourceType.UNKNOWN,
                success = false,
                durationMs = 5,
                details = "Blocked by strict lock"
            )
        )
        assertEquals(1, repo.onDeviceCount.value)
        assertEquals(1, repo.cloudCount.value)
        assertEquals(1, repo.failedCount.value)

        // Clear Log
        repo.clearAuditLog()
        assertEquals(0, repo.onDeviceCount.value)
        assertEquals(0, repo.cloudCount.value)
        assertEquals(0, repo.auditEvents.value.size)
    }
}
