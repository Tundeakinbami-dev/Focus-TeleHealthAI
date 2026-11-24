package com.focustelehealth.app

import com.focustelehealth.app.ai.InferenceModeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InferenceModeManagerTest {

    @Test
    fun defaultModeIsPreferOnDevice() {
        val manager = InferenceModeManager()
        assertEquals(InferenceModeManager.AppInferenceMode.PREFER_ON_DEVICE, manager.currentMode.value)
    }

    @Test
    fun enablingStrictLockForcesOnlyOnDevice() {
        val manager = InferenceModeManager()
        manager.setStrictOfflineLock(true)

        assertTrue(manager.strictOfflineLock.value)
        assertEquals(InferenceModeManager.AppInferenceMode.ONLY_ON_DEVICE, manager.currentMode.value)
    }

    @Test
    fun strictLockPreventsChangingToCloudCapableMode() {
        val manager = InferenceModeManager()
        manager.setStrictOfflineLock(true)

        manager.setInferenceMode(InferenceModeManager.AppInferenceMode.ONLY_IN_CLOUD)
        // Should remain ONLY_ON_DEVICE
        assertEquals(InferenceModeManager.AppInferenceMode.ONLY_ON_DEVICE, manager.currentMode.value)
    }

    @Test
    fun disablingStrictLockRestoresPreferOnDevice() {
        val manager = InferenceModeManager()
        manager.setStrictOfflineLock(true)
        manager.setStrictOfflineLock(false)

        assertEquals(InferenceModeManager.AppInferenceMode.PREFER_ON_DEVICE, manager.currentMode.value)
    }
}
