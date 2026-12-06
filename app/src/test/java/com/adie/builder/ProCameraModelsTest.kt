package com.adie.builder

import com.adie.builder.camera.model.CameraCaptureMode
import com.adie.builder.camera.model.PhotographicStyle
import com.adie.builder.camera.model.ZoomStop
import com.adie.builder.model.NavSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProCameraModelsTest {
    @Test
    fun zoomStopDistinguishesOpticalAndDigital() {
        val optical = ZoomStop(1.0f, "1x", isOptical = true, lensNote = "Optical")
        val digital = ZoomStop(5.0f, "5x", isOptical = false, lensNote = "Digital / Super-Res")
        assertTrue(optical.isOptical)
        assertFalse(digital.isOptical)
    }

    @Test
    fun cameraModesAndStylesExist() {
        assertTrue(CameraCaptureMode.entries.contains(CameraCaptureMode.NIGHT))
        assertTrue(CameraCaptureMode.entries.contains(CameraCaptureMode.PORTRAIT))
        assertEquals(9, PhotographicStyle.entries.size)
        assertTrue(NavSection.entries.contains(NavSection.PRO_CAMERA))
    }
}
