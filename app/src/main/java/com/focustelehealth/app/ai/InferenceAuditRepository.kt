package com.focustelehealth.app.ai

import com.focustelehealth.app.ai.model.InferenceAuditEvent
import com.focustelehealth.app.ai.model.InferenceSourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Tracks AI inference statistics and event history for complete transparency in the Privacy Centre.
 */
class InferenceAuditRepository {

    private val _onDeviceCount = MutableStateFlow(0)
    val onDeviceCount: StateFlow<Int> = _onDeviceCount.asStateFlow()

    private val _cloudCount = MutableStateFlow(0)
    val cloudCount: StateFlow<Int> = _cloudCount.asStateFlow()

    private val _failedCount = MutableStateFlow(0)
    val failedCount: StateFlow<Int> = _failedCount.asStateFlow()

    private val _auditEvents = MutableStateFlow<List<InferenceAuditEvent>>(emptyList())
    val auditEvents: StateFlow<List<InferenceAuditEvent>> = _auditEvents.asStateFlow()

    fun recordEvent(event: InferenceAuditEvent) {
        val updatedList = listOf(event) + _auditEvents.value.take(49)
        _auditEvents.value = updatedList

        if (event.success) {
            when (event.actualSource) {
                InferenceSourceType.ON_DEVICE -> _onDeviceCount.value += 1
                InferenceSourceType.IN_CLOUD -> _cloudCount.value += 1
                InferenceSourceType.UNKNOWN -> {}
            }
        } else {
            _failedCount.value += 1
        }
    }

    fun clearAuditLog() {
        _auditEvents.value = emptyList()
        _onDeviceCount.value = 0
        _cloudCount.value = 0
        _failedCount.value = 0
    }
}
