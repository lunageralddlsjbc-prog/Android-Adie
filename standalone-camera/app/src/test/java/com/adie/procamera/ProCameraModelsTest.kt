package com.adie.procamera

import com.adie.procamera.model.CameraCaptureMode
import com.adie.procamera.model.PhotographicStyle
import com.adie.procamera.model.ZoomStop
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
    fun stylesAndModesMatchSpec() {
        assertEquals(9, PhotographicStyle.entries.size)
        assertTrue(CameraCaptureMode.entries.contains(CameraCaptureMode.NIGHT))
        assertTrue(CameraCaptureMode.entries.contains(CameraCaptureMode.PORTRAIT))
    }
}
