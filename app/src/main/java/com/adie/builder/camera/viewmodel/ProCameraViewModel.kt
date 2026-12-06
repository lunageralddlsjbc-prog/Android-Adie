package com.adie.builder.camera.viewmodel

import android.Manifest
import android.app.Application
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CaptureRequest
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Range
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.adie.builder.camera.hardware.CameraHardwareInspector
import com.adie.builder.camera.model.*
import com.adie.builder.camera.processing.ComputationalPhotoEngine
import com.adie.builder.camera.sensors.CameraMotionMonitor
import com.adie.builder.camera.sensors.MotionTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

enum class CameraSubPage {
    VIEWFINDER,
    GALLERY,
    EDITOR,
    SETTINGS,
    HARDWARE_REPORT
}

data class ProCameraUiState(
    val subPage: CameraSubPage = CameraSubPage.VIEWFINDER,
    val mode: CameraCaptureMode = CameraCaptureMode.PHOTO,
    val style: PhotographicStyle = PhotographicStyle.STANDARD,
    val customAdjustments: PhotoAdjustments = PhotoAdjustments(),
    val flashOption: FlashOption = FlashOption.OFF,
    val isFrontCamera: Boolean = false,
    val currentZoomRatio: Float = 1f,
    val currentZoomLabel: String = "1x",
    val isCurrentZoomOptical: Boolean = true,
    val exposureIndex: Int = 0,
    val evDisplayValue: Float = 0f,
    val aeAfLocked: Boolean = false,
    val focusPointNormalized: Pair<Float, Float>? = null,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val isCapturing: Boolean = false,
    val countdownRemaining: Int = 0,
    val lastCapturedUri: Uri? = null,
    val statusNotice: String = "Camera initializing...",
    val hardwareReport: HardwareCapabilitiesReport? = null,
    val settings: CameraSettingsState = CameraSettingsState(),
    val telemetry: MotionTelemetry = MotionTelemetry(),
    val histogramBins: List<Int> = emptyList(),
    val galleryItems: List<GalleryMediaItem> = emptyList(),
    val selectedGalleryItem: GalleryMediaItem? = null,
    val editorSourceBitmap: Bitmap? = null,
    val editorPreviewBitmap: Bitmap? = null,
    val editorAdjustments: PhotoAdjustments = PhotoAdjustments(),
    val editorUndoStack: List<PhotoAdjustments> = emptyList(),
    val editorRedoStack: List<PhotoAdjustments> = emptyList(),
    val cameraBindError: String? = null
)

class ProCameraViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("adie_camera_prefs", Context.MODE_PRIVATE)
    private val inspector = CameraHardwareInspector(application)
    private val photoEngine = ComputationalPhotoEngine(application)
    private val motionMonitor = CameraMotionMonitor(application)
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val sound = runCatching { MediaActionSound() }.getOrNull()

    private val _state = MutableStateFlow(ProCameraUiState())
    val state: StateFlow<ProCameraUiState> = _state.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var latestPreviewView: PreviewView? = null
    private var latestOwner: LifecycleOwner? = null

    init {
        val hw = inspector.inspectDevice()
        _state.update {
            it.copy(
                hardwareReport = hw,
                settings = loadSettings(),
                statusNotice = hw.rearLens?.let { r ->
                    "Ready • ${r.sensorMegapixels}MP (${r.hardwareLevelLabel})"
                } ?: "Camera ready"
            )
        }
        viewModelScope.launch {
            motionMonitor.telemetry.collect { tel ->
                _state.update { it.copy(telemetry = tel) }
            }
        }
        refreshGallery()
    }

    fun startSensors() {
        motionMonitor.start()
    }

    fun stopSensors() {
        motionMonitor.stop()
    }

    override fun onCleared() {
        super.onCleared()
        motionMonitor.stop()
        activeRecording?.stop()
        cameraExecutor.shutdown()
        sound?.release()
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        val ctx = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            _state.update { it.copy(cameraBindError = "Camera permission is required to open preview.") }
            return
        }
        latestOwner = lifecycleOwner
        latestPreviewView = previewView

        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                cameraProvider = provider
                rebindUseCasesInternal(provider, lifecycleOwner, previewView)
            }.onFailure { err ->
                _state.update { it.copy(cameraBindError = "Camera bind error: ${err.message}") }
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun rebindUseCasesInternal(
        provider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView
    ) {
        val st = _state.value
        val selector = if (st.isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val lensSpec = if (st.isFrontCamera) st.hardwareReport?.frontLens else st.hardwareReport?.rearLens

        val previewBuilder = Preview.Builder()
        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(
                if (st.mode == CameraCaptureMode.NIGHT || st.settings.hdrEnabled)
                    ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                else
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            )
            .setFlashMode(
                when (st.flashOption) {
                    FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                    FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    else -> ImageCapture.FLASH_MODE_OFF
                }
            )

        // Apply Camera2Interop hardware controls safely when supported
        runCatching {
            val extPreview = Camera2Interop.Extender(previewBuilder)
            val extCapture = Camera2Interop.Extender(captureBuilder)

            if (st.settings.videoStabilization && lensSpec?.hasEis == true) {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            }
            if (lensSpec?.hasOis == true) {
                extCapture.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
            }
            if (st.mode in listOf(CameraCaptureMode.VIDEO, CameraCaptureMode.SLO_MO) &&
                st.settings.videoFps >= 60 && lensSpec?.supports60Fps == true
            ) {
                extPreview.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    Range(60, 60)
                )
            }
            if (st.settings.manualIso > 0 && lensSpec?.isoRange != null) {
                val iso = st.settings.manualIso.coerceIn(lensSpec.isoRange.first, lensSpec.isoRange.last)
                extCapture.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            }
        }

        val preview = previewBuilder.build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }
        val capture = captureBuilder.build()

        val targetQuality = when (st.settings.videoQuality) {
            VideoQualityOption.UHD_4K -> if (lensSpec?.supports4k == true) Quality.UHD else Quality.FHD
            VideoQualityOption.FHD_1080 -> Quality.FHD
            VideoQualityOption.HD_720 -> Quality.HD
        }
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(targetQuality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
            .build()
        val video = VideoCapture.withOutput(recorder)

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        analysis.setAnalyzer(cameraExecutor) { image ->
            if (_state.value.settings.showHistogram) {
                val bins = computeFastYHistogram(image)
                _state.update { it.copy(histogramBins = bins) }
            }
            image.close()
        }

        provider.unbindAll()
        val camera = runCatching {
            provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, video, analysis)
        }.getOrElse {
            // Fallback without ImageAnalysis if device stream limit is tight
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, video)
        }

        boundCamera = camera
        imageCapture = capture
        videoCapture = video

        camera.cameraControl.enableTorch(st.flashOption == FlashOption.TORCH && lensSpec?.hasFlash == true)
        val clampedZoom = st.currentZoomRatio.coerceIn(lensSpec?.minZoomRatio ?: 1f, lensSpec?.maxZoomRatio ?: 4f)
        camera.cameraControl.setZoomRatio(clampedZoom)

        _state.update { it.copy(cameraBindError = null) }
    }

    private fun rebindNow() {
        val p = cameraProvider ?: return
        val o = latestOwner ?: return
        val v = latestPreviewView ?: return
        rebindUseCasesInternal(p, o, v)
    }

    private fun computeFastYHistogram(image: ImageProxy): List<Int> {
        val buffer = image.planes[0].buffer
        val total = buffer.remaining()
        val bins = IntArray(32)
        val step = (total / 1500).coerceAtLeast(1)
        var i = 0
        while (i < total) {
            val luma = buffer.get(i).toInt() and 0xFF
            bins[(luma shr 3).coerceIn(0, 31)]++
            i += step
        }
        return bins.toList()
    }

    fun selectSubPage(page: CameraSubPage) {
        if (page == CameraSubPage.GALLERY) refreshGallery()
        _state.update { it.copy(subPage = page) }
    }

    fun selectMode(mode: CameraCaptureMode) {
        val prevMode = _state.value.mode
        _state.update {
            it.copy(
                mode = mode,
                statusNotice = when (mode) {
                    CameraCaptureMode.NIGHT -> "Night Mode • Multi-pass low-light enhancement"
                    CameraCaptureMode.PORTRAIT -> "Portrait Mode • Software depth bokeh"
                    CameraCaptureMode.MACRO -> "Macro Assist • Closest focus + micro-sharpening"
                    CameraCaptureMode.SLO_MO -> if (it.hardwareReport?.rearLens?.supports120Fps == true) "Slow-Mo 120FPS" else "Slow-Mo (Highest Supported FPS)"
                    else -> "${mode.label} Active"
                }
            )
        }
        if ((prevMode == CameraCaptureMode.NIGHT) != (mode == CameraCaptureMode.NIGHT)) {
            rebindNow()
        }
    }

    fun selectStyle(style: PhotographicStyle) {
        _state.update { it.copy(style = style, statusNotice = "Style: ${style.label}") }
    }

    fun toggleFrontBackCamera() {
        if (_state.value.isRecording) return
        _state.update {
            it.copy(
                isFrontCamera = !it.isFrontCamera,
                currentZoomRatio = 1f,
                currentZoomLabel = "1x",
                isCurrentZoomOptical = true,
                aeAfLocked = false
            )
        }
        rebindNow()
    }

    fun cycleFlash() {
        val next = when (_state.value.flashOption) {
            FlashOption.OFF -> FlashOption.AUTO
            FlashOption.AUTO -> FlashOption.ON
            FlashOption.ON -> FlashOption.TORCH
            FlashOption.TORCH -> FlashOption.OFF
        }
        _state.update { it.copy(flashOption = next, statusNotice = "Flash: ${next.label}") }
        val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() ?: false
        boundCamera?.cameraControl?.enableTorch(next == FlashOption.TORCH && hasFlash)
        imageCapture?.flashMode = when (next) {
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
    }

    fun setZoomStop(stop: ZoomStop) {
        boundCamera?.cameraControl?.setZoomRatio(stop.factor)
        _state.update {
            it.copy(
                currentZoomRatio = stop.factor,
                currentZoomLabel = stop.label,
                isCurrentZoomOptical = stop.isOptical,
                statusNotice = "Zoom ${stop.label} (${stop.lensNote})"
            )
        }
    }

    fun setContinuousZoom(ratio: Float) {
        val spec = if (_state.value.isFrontCamera) _state.value.hardwareReport?.frontLens else _state.value.hardwareReport?.rearLens
        val clamped = ratio.coerceIn(spec?.minZoomRatio ?: 1f, spec?.maxZoomRatio ?: 4f)
        boundCamera?.cameraControl?.setZoomRatio(clamped)
        val label = String.format(Locale.US, "%.1fx", clamped)
        val optical = clamped <= 1.05f || (clamped < 0.9f && (spec?.minZoomRatio ?: 1f) < 0.8f)
        _state.update {
            it.copy(
                currentZoomRatio = clamped,
                currentZoomLabel = label,
                isCurrentZoomOptical = optical
            )
        }
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float, lockAeAf: Boolean = false) {
        val cam = boundCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val actionBuilder = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
        if (lockAeAf) actionBuilder.disableAutoCancel()
        cam.cameraControl.startFocusAndMetering(actionBuilder.build())
        val nx = (x / previewView.width.coerceAtLeast(1)).coerceIn(0f, 1f)
        val ny = (y / previewView.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        _state.update {
            it.copy(
                focusPointNormalized = nx to ny,
                aeAfLocked = lockAeAf,
                statusNotice = if (lockAeAf) "AE/AF Locked" else "Focused"
            )
        }
    }

    fun setExposureDelta(deltaRatio: Float) {
        val cam = boundCamera ?: return
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        val step = cam.cameraInfo.exposureState.exposureCompensationStep.toFloat()
        val targetIndex = (deltaRatio * (range.upper - range.lower) * 0.5f).toInt().coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(targetIndex)
        _state.update {
            it.copy(
                exposureIndex = targetIndex,
                evDisplayValue = targetIndex * step
            )
        }
    }

    fun onShutterPressed() {
        val st = _state.value
        if (st.mode in listOf(CameraCaptureMode.VIDEO, CameraCaptureMode.SLO_MO, CameraCaptureMode.TIME_LAPSE, CameraCaptureMode.CINEMATIC)) {
            if (st.isRecording) stopVideoRecording() else startVideoRecording()
            return
        }
        if (st.isCapturing) return
        val timer = st.settings.timerSeconds
        if (timer > 0) {
            viewModelScope.launch {
                for (sec in timer downTo 1) {
                    _state.update { it.copy(countdownRemaining = sec, statusNotice = "Timer: ${sec}s") }
                    delay(1000)
                }
                _state.update { it.copy(countdownRemaining = 0) }
                capturePhotoNow()
            }
        } else {
            capturePhotoNow()
        }
    }

    private fun capturePhotoNow() {
        val cap = imageCapture ?: return
        val ctx = getApplication<Application>()
        _state.update { it.copy(isCapturing = true, statusNotice = "Capturing & NDK Processing...") }
        if (_state.value.settings.shutterSound) {
            runCatching { sound?.play(MediaActionSound.SHUTTER_CLICK) }
        }

        val tempFile = File(ctx.cacheDir, "raw_capture_${System.currentTimeMillis()}.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        cap.takePicture(opts, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val st = _state.value
                val res = photoEngine.processAndSaveCapturedPhoto(
                    tempFile = tempFile,
                    mode = st.mode,
                    style = st.style,
                    customAdj = st.customAdjustments,
                    hdrEnabled = st.settings.hdrEnabled,
                    aiEnhance = st.settings.aiEnhancementEnabled,
                    mirrorHorizontally = st.isFrontCamera && st.settings.mirrorFrontCamera,
                    format = st.settings.photoFormat,
                    isOpticalZoom = st.isCurrentZoomOptical,
                    zoomLabel = st.currentZoomLabel
                )
                res.onSuccess { uri ->
                    refreshGallery()
                    _state.update {
                        it.copy(
                            isCapturing = false,
                            lastCapturedUri = uri,
                            statusNotice = "Saved ${st.style.label} Photo (${st.currentZoomLabel})"
                        )
                    }
                }.onFailure { err ->
                    _state.update { it.copy(isCapturing = false, statusNotice = "Save error: ${err.message}") }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                _state.update { it.copy(isCapturing = false, statusNotice = "Capture error: ${exception.message}") }
            }
        })
    }

    private fun startVideoRecording() {
        val vc = videoCapture ?: return
        val ctx = getApplication<Application>()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "ADIE_VID_$stamp.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AndroidAdieCamera")
            }
        }
        val mediaOpts = MediaStoreOutputOptions.Builder(
            ctx.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        val hasAudio = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        var pending = vc.output.prepareRecording(ctx, mediaOpts)
        if (_state.value.settings.recordAudio && hasAudio) {
            @Suppress("MissingPermission")
            pending = pending.withAudioEnabled()
        }
        if (_state.value.settings.shutterSound) {
            runCatching { sound?.play(MediaActionSound.START_VIDEO_RECORDING) }
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(ctx)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    _state.update { it.copy(isRecording = true, recordingSeconds = 0, statusNotice = "Recording Video...") }
                    viewModelScope.launch {
                        while (_state.value.isRecording) {
                            delay(1000)
                            _state.update { s -> if (s.isRecording) s.copy(recordingSeconds = s.recordingSeconds + 1) else s }
                        }
                    }
                }
                is VideoRecordEvent.Finalize -> {
                    if (_state.value.settings.shutterSound) {
                        runCatching { sound?.play(MediaActionSound.STOP_VIDEO_RECORDING) }
                    }
                    val uri = event.outputResults.outputUri
                    refreshGallery()
                    _state.update {
                        it.copy(
                            isRecording = false,
                            lastCapturedUri = if (!event.hasError()) uri else it.lastCapturedUri,
                            statusNotice = if (event.hasError()) "Video error (${event.error})" else "Video saved to Movies/AndroidAdieCamera"
                        )
                    }
                }
            }
        }
    }

    private fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun refreshGallery() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val favs = prefs.getStringSet("favorite_uris", emptySet()) ?: emptySet()
            val items = mutableListOf<GalleryMediaItem>()

            fun queryCollection(uri: Uri, isVideo: Boolean) {
                val proj = arrayOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.DATE_ADDED
                )
                runCatching {
                    ctx.contentResolver.query(
                        uri, proj, null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                    )?.use { c ->
                        val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                        val nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                        val wIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                        val hIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                        val dateIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                        var count = 0
                        while (c.moveToNext() && count < 60) {
                            val id = c.getLong(idIdx)
                            val itemUri = ContentUris.withAppendedId(uri, id)
                            items.add(
                                GalleryMediaItem(
                                    uri = itemUri,
                                    displayName = c.getString(nameIdx) ?: "Media",
                                    isVideo = isVideo,
                                    sizeBytes = c.getLong(sizeIdx),
                                    width = c.getInt(wIdx),
                                    height = c.getInt(hIdx),
                                    dateAddedSec = c.getLong(dateIdx),
                                    isFavorite = favs.contains(itemUri.toString())
                                )
                            )
                            count++
                        }
                    }
                }
            }

            queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false)
            queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)

            val sorted = items.sortedByDescending { it.dateAddedSec }
            _state.update {
                it.copy(
                    galleryItems = sorted,
                    lastCapturedUri = sorted.firstOrNull()?.uri ?: it.lastCapturedUri
                )
            }
        }
    }

    fun toggleFavorite(item: GalleryMediaItem) {
        val current = (prefs.getStringSet("favorite_uris", emptySet()) ?: emptySet()).toMutableSet()
        val key = item.uri.toString()
        if (current.contains(key)) current.remove(key) else current.add(key)
        prefs.edit().putStringSet("favorite_uris", current).apply()
        refreshGallery()
    }

    fun deleteGalleryItem(item: GalleryMediaItem) {
        runCatching {
            getApplication<Application>().contentResolver.delete(item.uri, null, null)
            refreshGallery()
            _state.update { it.copy(selectedGalleryItem = null, statusNotice = "Deleted ${item.displayName}") }
        }.onFailure { err ->
            _state.update { it.copy(statusNotice = "Delete restricted by Android scoped storage: ${err.message}") }
        }
    }

    fun openPhotoEditor(item: GalleryMediaItem) {
        if (item.isVideo) return
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            runCatching {
                ctx.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    val bmp = BitmapFactory.decodeStream(stream, null, opts)
                    if (bmp != null) {
                        _state.update {
                            it.copy(
                                subPage = CameraSubPage.EDITOR,
                                selectedGalleryItem = item,
                                editorSourceBitmap = bmp,
                                editorPreviewBitmap = bmp,
                                editorAdjustments = PhotoAdjustments(),
                                editorUndoStack = emptyList(),
                                editorRedoStack = emptyList()
                            )
                        }
                    }
                }
            }
        }
    }

    fun updateEditorAdjustments(newAdj: PhotoAdjustments, pushUndo: Boolean = false) {
        val src = _state.value.editorSourceBitmap ?: return
        val prev = _state.value.editorAdjustments
        viewModelScope.launch(Dispatchers.Default) {
            val processed = photoEngine.applyAdjustmentsToBitmap(src, newAdj)
            _state.update {
                it.copy(
                    editorAdjustments = newAdj,
                    editorPreviewBitmap = processed,
                    editorUndoStack = if (pushUndo) it.editorUndoStack + prev else it.editorUndoStack,
                    editorRedoStack = if (pushUndo) emptyList() else it.editorRedoStack
                )
            }
        }
    }

    fun undoEditor() {
        val stack = _state.value.editorUndoStack
        if (stack.isEmpty()) return
        val target = stack.last()
        val current = _state.value.editorAdjustments
        val src = _state.value.editorSourceBitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val processed = photoEngine.applyAdjustmentsToBitmap(src, target)
            _state.update {
                it.copy(
                    editorAdjustments = target,
                    editorPreviewBitmap = processed,
                    editorUndoStack = stack.dropLast(1),
                    editorRedoStack = it.editorRedoStack + current
                )
            }
        }
    }

    fun redoEditor() {
        val stack = _state.value.editorRedoStack
        if (stack.isEmpty()) return
        val target = stack.last()
        val current = _state.value.editorAdjustments
        val src = _state.value.editorSourceBitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val processed = photoEngine.applyAdjustmentsToBitmap(src, target)
            _state.update {
                it.copy(
                    editorAdjustments = target,
                    editorPreviewBitmap = processed,
                    editorRedoStack = stack.dropLast(1),
                    editorUndoStack = it.editorUndoStack + current
                )
            }
        }
    }

    fun saveEditedCopy() {
        val item = _state.value.selectedGalleryItem ?: return
        val adj = _state.value.editorAdjustments
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            runCatching {
                ctx.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val full = BitmapFactory.decodeStream(stream)
                    if (full != null) {
                        val edited = photoEngine.applyAdjustmentsToBitmap(full, adj)
                        photoEngine.saveBitmapToGallery(edited, OutputPhotoFormat.JPEG_ULTRA_HDR, "Edited in Android Adie Pro Editor")
                        edited.recycle()
                        full.recycle()
                        refreshGallery()
                        _state.update { it.copy(subPage = CameraSubPage.GALLERY, statusNotice = "Saved edited copy to Gallery") }
                    }
                }
            }.onFailure { err ->
                _state.update { it.copy(statusNotice = "Editor save failed: ${err.message}") }
            }
        }
    }

    fun updateSettings(newSettings: CameraSettingsState) {
        prefs.edit()
            .putBoolean("grid", newSettings.showGrid)
            .putBoolean("level", newSettings.showLevelIndicator)
            .putBoolean("mirror_front", newSettings.mirrorFrontCamera)
            .putBoolean("vol_cap", newSettings.volumeButtonCaptures)
            .putBoolean("sound", newSettings.shutterSound)
            .putBoolean("hdr", newSettings.hdrEnabled)
            .putBoolean("ai_enh", newSettings.aiEnhancementEnabled)
            .putBoolean("motion_photo", newSettings.motionPhotoEnabled)
            .putBoolean("stab", newSettings.videoStabilization)
            .putBoolean("audio", newSettings.recordAudio)
            .putBoolean("hist", newSettings.showHistogram)
            .putBoolean("peaking", newSettings.focusPeaking)
            .putBoolean("zebra", newSettings.zebraHighlights)
            .putInt("fps", newSettings.videoFps)
            .putInt("timer", newSettings.timerSeconds)
            .putString("vqual", newSettings.videoQuality.name)
            .putString("pfmt", newSettings.photoFormat.name)
            .apply()
        val needsRebind = newSettings.videoQuality != _state.value.settings.videoQuality ||
            newSettings.videoFps != _state.value.settings.videoFps ||
            newSettings.videoStabilization != _state.value.settings.videoStabilization ||
            newSettings.hdrEnabled != _state.value.settings.hdrEnabled
        _state.update { it.copy(settings = newSettings) }
        if (needsRebind) rebindNow()
    }

    private fun loadSettings(): CameraSettingsState = CameraSettingsState(
        showGrid = prefs.getBoolean("grid", true),
        showLevelIndicator = prefs.getBoolean("level", true),
        mirrorFrontCamera = prefs.getBoolean("mirror_front", true),
        volumeButtonCaptures = prefs.getBoolean("vol_cap", true),
        shutterSound = prefs.getBoolean("sound", true),
        hdrEnabled = prefs.getBoolean("hdr", true),
        aiEnhancementEnabled = prefs.getBoolean("ai_enh", true),
        motionPhotoEnabled = prefs.getBoolean("motion_photo", false),
        videoStabilization = prefs.getBoolean("stab", true),
        recordAudio = prefs.getBoolean("audio", true),
        showHistogram = prefs.getBoolean("hist", false),
        focusPeaking = prefs.getBoolean("peaking", false),
        zebraHighlights = prefs.getBoolean("zebra", false),
        videoFps = prefs.getInt("fps", 30),
        timerSeconds = prefs.getInt("timer", 0),
        videoQuality = runCatching { VideoQualityOption.valueOf(prefs.getString("vqual", "FHD_1080")!!) }.getOrDefault(VideoQualityOption.FHD_1080),
        photoFormat = runCatching { OutputPhotoFormat.valueOf(prefs.getString("pfmt", "JPEG")!!) }.getOrDefault(OutputPhotoFormat.JPEG)
    )
}
