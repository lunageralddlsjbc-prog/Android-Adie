package com.adie.procamera.hardware

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.os.Build
import com.adie.procamera.model.HardwareCapabilitiesReport
import com.adie.procamera.model.LensHardwareSpec
import com.adie.procamera.model.ZoomStop
import kotlin.math.roundToInt

class CameraHardwareInspector(private val context: Context) {

    fun inspectDevice(): HardwareCapabilitiesReport {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        var rearMain: LensHardwareSpec? = null
        var frontMain: LensHardwareSpec? = null
        val extraRear = mutableListOf<String>()

        runCatching {
            manager.cameraIdList.forEach { camId ->
                val chars = manager.getCameraCharacteristics(camId)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val spec = parseCharacteristics(camId, chars)
                when (facing) {
                    CameraCharacteristics.LENS_FACING_BACK -> {
                        if (rearMain == null) rearMain = spec else extraRear.add(camId)
                    }
                    CameraCharacteristics.LENS_FACING_FRONT -> {
                        if (frontMain == null) frontMain = spec
                    }
                }
            }
        }

        val limitations = mutableListOf<String>()
        val fallbacks = mutableListOf<String>()
        val rear = rearMain

        if (rear != null) {
            if (rear.minZoomRatio >= 0.99f && extraRear.isEmpty()) {
                limitations.add("No dedicated Ultra-Wide (0.5x) optical sensor detected.")
                fallbacks.add("0.5x wide framing unavailable optically; 1x sensor used.")
            }
            if (!rear.hasOis) {
                limitations.add("Hardware OIS unavailable on primary rear lens.")
                fallbacks.add("3-frame NDK burst alignment + Gyro/EIS stabilization active.")
            }
            if (!rear.supportsRaw) {
                limitations.add("RAW DNG capability not exposed by HAL.")
                fallbacks.add("NDK C++17 Dehaze + Face-Aware HDR tone-mapping active.")
            }
            if (!rear.supports4k) {
                limitations.add("4K UHD video unavailable; capped at ${rear.videoResolutions.firstOrNull()?.height ?: 1080}p.")
                fallbacks.add("1080p hardware encoding with EIS active.")
            }
            if (!rear.supports120Fps) {
                limitations.add("120 FPS high-speed sensor stream unsupported.")
                fallbacks.add("Slow-Mo uses highest supported FPS.")
            }
        } else {
            limitations.add("No rear camera reported by Camera2.")
        }

        return HardwareCapabilitiesReport(
            rearLens = rear,
            frontLens = frontMain,
            extraRearIds = extraRear,
            detectedLimitations = limitations,
            activeSoftwareFallbacks = fallbacks,
            availableZoomStops = buildZoomStops(rear, extraRear.isNotEmpty())
        )
    }

    private fun buildZoomStops(rear: LensHardwareSpec?, hasExtraRear: Boolean): List<ZoomStop> {
        val minZ = rear?.minZoomRatio ?: 1f
        val maxZ = rear?.maxZoomRatio ?: 4f
        val candidates = listOf(0.5f, 1f, 2f, 4f, 5f, 8f, 10f)
        return candidates.mapNotNull { z ->
            if (z < minZ && z < 1f && !hasExtraRear) null
            else if (z > maxZ && z > 2f) null
            else {
                val optical = (z < 0.9f && (minZ < 0.8f || hasExtraRear)) || z == 1f
                val label = if (z == 0.5f) "0.5x" else "${z.toInt()}x"
                ZoomStop(z.coerceIn(minZ, maxZ), label, optical, if (optical) "Optical" else "Digital / Super-Res")
            }
        }.ifEmpty {
            listOf(ZoomStop(1f, "1x", true, "Optical"), ZoomStop(2f, "2x", false, "Digital / Super-Res"))
        }
    }

    private fun parseCharacteristics(camId: String, chars: CameraCharacteristics): LensHardwareSpec {
        val facing = chars.get(CameraCharacteristics.LENS_FACING)
        val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT

        val pxArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val mp = if (pxArray != null) ((pxArray.width.toLong() * pxArray.height.toLong()) / 1_000_000.0).roundToInt() else 12
        val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.0f
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
        val hasOis = oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)

        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: intArrayOf()
        val hasEis = eisModes.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON)

        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
        val maxDigZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 4.0f

        var minZoom = 1.0f
        var maxZoom = maxDigZoom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let {
                minZoom = it.lower
                maxZoom = it.upper
            }
        }

        val aeRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val evRange = if (aeRange != null) aeRange.lower..aeRange.upper else -4..4
        val evStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.5f
        val isoR = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val expR = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)

        val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            else -> "LEGACY"
        }

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val videoSizes = map?.getOutputSizes(MediaRecorder::class.java)?.sortedByDescending { it.width * it.height } ?: emptyList()
        val supports4k = videoSizes.any { it.width >= 3840 && it.height >= 2160 }
        val hsSizes = map?.highSpeedVideoSizes ?: emptyArray()
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        val supports60 = fpsRanges.any { it.upper >= 60 }
        val supports120 = hsSizes.isNotEmpty() || fpsRanges.any { it.upper >= 120 }
        val physicalIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) chars.physicalCameraIds.toList() else emptyList()

        return LensHardwareSpec(
            cameraId = camId,
            isFront = isFront,
            focalLengthMm = focal,
            minFocusDistanceDiopters = minFocus,
            sensorMegapixels = mp,
            maxDigitalZoom = maxDigZoom,
            minZoomRatio = minZoom,
            maxZoomRatio = maxZoom,
            hasOis = hasOis,
            hasEis = hasEis,
            hasFlash = hasFlash,
            supportsRaw = supportsRaw,
            evRange = evRange,
            evStep = evStep,
            isoRange = isoR?.let { it.lower..it.upper },
            exposureNsRange = expR?.let { it.lower..it.upper },
            hardwareLevelLabel = hwLevel,
            videoResolutions = videoSizes,
            supports4k = supports4k,
            supports60Fps = supports60,
            supports120Fps = supports120,
            physicalSubIds = physicalIds
        )
    }
}
