package com.adie.builder.camera.model

import android.net.Uri
import android.util.Size

enum class CameraCaptureMode(val label: String) {
    CINEMATIC("CINEMATIC"),
    SLO_MO("SLO-MO"),
    TIME_LAPSE("TIME-LAPSE"),
    VIDEO("VIDEO"),
    PHOTO("PHOTO"),
    PORTRAIT("PORTRAIT"),
    NIGHT("NIGHT"),
    MACRO("MACRO")
}

enum class PhotographicStyle(
    val label: String,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val shadowLift: Float,
    val highlightRecover: Float,
    val sharpness: Float
) {
    STANDARD("Standard", 1.0f, 1.0f, 0.0f, 0.15f, 0.15f, 0.25f),
    NATURAL("Natural", 0.96f, 0.95f, 0.0f, 0.20f, 0.20f, 0.15f),
    VIBRANT("Vibrant", 1.08f, 1.24f, 0.05f, 0.18f, 0.15f, 0.30f),
    RICH_CONTRAST("Rich Contrast", 1.22f, 1.05f, -0.02f, 0.05f, 0.25f, 0.35f),
    WARM("Warm", 1.04f, 1.08f, 0.35f, 0.15f, 0.15f, 0.22f),
    COOL("Cool", 1.04f, 1.02f, -0.35f, 0.15f, 0.20f, 0.25f),
    CINEMATIC("Cinematic", 1.15f, 0.92f, 0.12f, 0.22f, 0.30f, 0.20f),
    PRO("Professional", 1.02f, 1.0f, 0.0f, 0.25f, 0.30f, 0.40f),
    CUSTOM("Custom", 1.05f, 1.05f, 0.0f, 0.18f, 0.18f, 0.30f)
}

enum class FlashOption(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

enum class OutputPhotoFormat(val label: String) {
    JPEG("JPEG"),
    JPEG_ULTRA_HDR("JPEG HDR+"),
    HEIF("HEIF"),
    RAW_DNG("RAW DNG")
}

enum class VideoQualityOption(val label: String, val targetHeight: Int) {
    HD_720("720p HD", 720),
    FHD_1080("1080p FHD", 1080),
    UHD_4K("4K UHD", 2160)
}

data class ZoomStop(
    val factor: Float,
    val label: String,
    val isOptical: Boolean,
    val lensNote: String
)

data class LensHardwareSpec(
    val cameraId: String,
    val isFront: Boolean,
    val focalLengthMm: Float,
    val minFocusDistanceDiopters: Float,
    val sensorMegapixels: Int,
    val maxDigitalZoom: Float,
    val minZoomRatio: Float,
    val maxZoomRatio: Float,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val hasFlash: Boolean,
    val supportsRaw: Boolean,
    val evRange: IntRange,
    val evStep: Float,
    val isoRange: IntRange?,
    val exposureNsRange: LongRange?,
    val hardwareLevelLabel: String,
    val videoResolutions: List<Size>,
    val supports4k: Boolean,
    val supports60Fps: Boolean,
    val supports120Fps: Boolean,
    val physicalSubIds: List<String>
)

data class HardwareCapabilitiesReport(
    val rearLens: LensHardwareSpec?,
    val frontLens: LensHardwareSpec?,
    val extraRearIds: List<String>,
    val detectedLimitations: List<String>,
    val activeSoftwareFallbacks: List<String>,
    val availableZoomStops: List<ZoomStop>
)

data class PhotoAdjustments(
    val exposureEv: Float = 0f,
    val brilliance: Float = 0f,
    val highlights: Float = 0.15f,
    val shadows: Float = 0.15f,
    val contrast: Float = 1.0f,
    val brightness: Float = 0f,
    val blackPoint: Float = 0f,
    val saturation: Float = 1.0f,
    val vibrance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val sharpness: Float = 0.25f,
    val noiseReduction: Float = 0.12f,
    val vignette: Float = 0f,
    val portraitBlur: Float = 0f,
    val rotationDeg: Int = 0
)

data class CameraSettingsState(
    val showGrid: Boolean = true,
    val showLevelIndicator: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val preserveSettings: Boolean = true,
    val volumeButtonCaptures: Boolean = true,
    val shutterSound: Boolean = true,
    val photoFormat: OutputPhotoFormat = OutputPhotoFormat.JPEG,
    val hdrEnabled: Boolean = true,
    val aiEnhancementEnabled: Boolean = true,
    val motionPhotoEnabled: Boolean = false,
    val videoQuality: VideoQualityOption = VideoQualityOption.FHD_1080,
    val videoFps: Int = 30,
    val videoStabilization: Boolean = true,
    val recordAudio: Boolean = true,
    val manualFocusEnabled: Boolean = false,
    val manualIso: Int = 0,
    val showHistogram: Boolean = false,
    val focusPeaking: Boolean = false,
    val zebraHighlights: Boolean = false,
    val timerSeconds: Int = 0
)

data class GalleryMediaItem(
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long,
    val isFavorite: Boolean = false
)
