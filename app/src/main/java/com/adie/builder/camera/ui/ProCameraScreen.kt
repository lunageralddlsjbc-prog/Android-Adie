package com.adie.builder.camera.ui

import android.view.KeyEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adie.builder.camera.model.*
import com.adie.builder.camera.viewmodel.CameraSubPage
import com.adie.builder.camera.viewmodel.ProCameraUiState
import com.adie.builder.camera.viewmodel.ProCameraViewModel
import com.adie.builder.ui.theme.AdieColors
import java.util.Locale

@Composable
fun ProCameraRoot(onExitToHub: () -> Unit) {
    val vm: ProCameraViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        vm.startSensors()
        onDispose { vm.stopSensors() }
    }

    CameraPermissionGate { permissionWarnings ->
        when (state.subPage) {
            CameraSubPage.VIEWFINDER -> ProViewfinderView(state, vm, permissionWarnings, onExitToHub)
            CameraSubPage.GALLERY -> CameraGalleryScreen(state, vm)
            CameraSubPage.EDITOR -> CameraPhotoEditorScreen(state, vm)
            CameraSubPage.SETTINGS -> CameraSettingsScreen(state, vm)
            CameraSubPage.HARDWARE_REPORT -> HardwareCapabilitiesScreen(state, vm)
        }
    }
}

@Composable
private fun ProViewfinderView(
    state: ProCameraUiState,
    vm: ProCameraViewModel,
    permissionWarnings: List<String>,
    onExitToHub: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var showStyleBar by remember { mutableStateOf(false) }
    var showEvSlider by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        vm.bindCamera(lifecycleOwner, previewView)
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { evt ->
                if (state.settings.volumeButtonCaptures &&
                    evt.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    (evt.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                        evt.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
                ) {
                    vm.onShutterPressed()
                    true
                } else false
            }
    ) {
        // Full-Screen CameraX Preview
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset -> vm.tapToFocus(previewView, offset.x, offset.y, lockAeAf = false) },
                        onLongPress = { offset -> vm.tapToFocus(previewView, offset.x, offset.y, lockAeAf = true) }
                    )
                }
        )

        // 3x3 Grid & Horizon Level Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (state.settings.showGrid) {
                val gridColor = Color.White.copy(alpha = 0.22f)
                drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1.5f)
                drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1.5f)
                drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1.5f)
                drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1.5f)
            }
            if (state.settings.showLevelIndicator) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val levelColor = if (state.telemetry.isLevel) Color(0xFFFACC15) else Color.White.copy(alpha = 0.45f)
                drawLine(levelColor, Offset(cx - 50f, cy), Offset(cx + 50f, cy), 3f)
            }
            state.focusPointNormalized?.let { (nx, ny) ->
                val fx = nx * size.width
                val fy = ny * size.height
                val reticleColor = if (state.aeAfLocked) Color(0xFFF59E0B) else Color(0xFFFACC15)
                drawRect(
                    color = reticleColor,
                    topLeft = Offset(fx - 42f, fy - 42f),
                    size = androidx.compose.ui.geometry.Size(84f, 84f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
                )
            }
        }

        // Top Bar Controls (iPhone 17 Pro Max Minimalist Header)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.48f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onExitToHub) {
                    Icon(Icons.Rounded.GridView, contentDescription = "Hub", tint = Color.White)
                }

                // Flash
                TopPillButton(
                    text = state.flashOption.label,
                    active = state.flashOption != FlashOption.OFF,
                    onClick = { vm.cycleFlash() }
                )

                // EV Slider toggle
                TopPillButton(
                    text = String.format(Locale.US, "EV %+.1f", state.evDisplayValue),
                    active = showEvSlider || state.exposureIndex != 0,
                    onClick = { showEvSlider = !showEvSlider }
                )

                // Styles toggle
                TopPillButton(
                    text = state.style.label,
                    active = showStyleBar || state.style != PhotographicStyle.STANDARD,
                    onClick = { showStyleBar = !showStyleBar }
                )

                // Hardware Info
                IconButton(onClick = { vm.selectSubPage(CameraSubPage.HARDWARE_REPORT) }) {
                    Icon(Icons.Rounded.Info, contentDescription = "Hardware Info", tint = AdieColors.CyanAccent)
                }

                // Settings
                IconButton(onClick = { vm.selectSubPage(CameraSubPage.SETTINGS) }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Camera Settings", tint = Color.White)
                }
            }

            if (permissionWarnings.isNotEmpty()) {
                Text(
                    text = "⚠ ${permissionWarnings.first()}",
                    color = AdieColors.AmberWarn,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            if (state.isRecording) {
                val mins = state.recordingSeconds / 60
                val secs = state.recordingSeconds % 60
                Surface(
                    color = Color(0xFFDC2626),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = String.format(Locale.US, "● REC %02d:%02d", mins, secs),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            } else {
                Text(
                    text = "${state.statusNotice}${if (state.aeAfLocked) " • AE/AF LOCK" else ""}",
                    color = Color(0xFFFACC15),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }

            if (showEvSlider) {
                var sliderVal by remember(state.exposureIndex) { mutableFloatStateOf(0f) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("EV", color = Color(0xFFFACC15), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Slider(
                        value = sliderVal,
                        onValueChange = {
                            sliderVal = it
                            vm.setExposureDelta(it)
                        },
                        valueRange = -1f..1f,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                }
            }

            if (showStyleBar) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PhotographicStyle.entries.forEach { st ->
                        FilterChip(
                            selected = state.style == st,
                            onClick = { vm.selectStyle(st) },
                            label = { Text(st.label, fontSize = 11.sp) }
                        )
                    }
                }
            }

            if (state.settings.showHistogram && state.histogramBins.isNotEmpty()) {
                val maxBin = (state.histogramBins.maxOrNull() ?: 1).coerceAtLeast(1)
                Canvas(modifier = Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 16.dp)) {
                    val w = size.width / state.histogramBins.size
                    state.histogramBins.forEachIndexed { idx, v ->
                        val h = (v.toFloat() / maxBin) * size.height
                        drawRect(
                            color = Color.White.copy(alpha = 0.65f),
                            topLeft = Offset(idx * w, size.height - h),
                            size = androidx.compose.ui.geometry.Size(w * 0.85f, h)
                        )
                    }
                }
            }
        }

        if (state.countdownRemaining > 0) {
            Text(
                text = "${state.countdownRemaining}",
                color = Color.White,
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        state.cameraBindError?.let { err ->
            Text(
                text = err,
                color = AdieColors.CrimsonErr,
                modifier = Modifier.align(Alignment.Center).padding(20.dp)
            )
        }

        // Bottom Camera Control Dock (Zoom Selector + Mode Dial + Shutter + Gallery + Lens Flip)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Dynamic Zoom Selector (clearly marking Optical vs Digital)
            val stops = state.hardwareReport?.availableZoomStops ?: listOf(ZoomStop(1f, "1x", true, "Optical"))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                stops.forEach { stop ->
                    val selected = kotlin.math.abs(state.currentZoomRatio - stop.factor) < 0.25f
                    Surface(
                        modifier = Modifier.clickable { vm.setZoomStop(stop) },
                        color = if (selected) Color(0xFF27272A) else Color.Black.copy(alpha = 0.5f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, if (selected) Color(0xFFFACC15) else Color.White.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = if (selected) "${stop.label} ${if (stop.isOptical) "OPT" else "DIG"}" else stop.label,
                            color = if (selected) Color(0xFFFACC15) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Camera Mode Selector
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CameraCaptureMode.entries.forEach { m ->
                    val selected = state.mode == m
                    Text(
                        text = m.label,
                        color = if (selected) Color(0xFFFACC15) else Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clickable { vm.selectMode(m) }.padding(vertical = 4.dp)
                    )
                }
            }

            // Shutter Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Button
                Surface(
                    modifier = Modifier.size(48.dp).clickable { vm.selectSubPage(CameraSubPage.GALLERY) },
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF1F2937),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
                    }
                }

                // Animated Shutter Button
                val isVideoMode = state.mode in listOf(
                    CameraCaptureMode.VIDEO, CameraCaptureMode.SLO_MO,
                    CameraCaptureMode.TIME_LAPSE, CameraCaptureMode.CINEMATIC
                )
                val shutterScale by animateFloatAsState(if (state.isCapturing) 0.88f else 1f, label = "shutter")
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable { vm.onShutterPressed() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (state.isRecording) 30.dp else 60.dp)
                            .clip(if (state.isRecording) RoundedCornerShape(8.dp) else CircleShape)
                            .background(if (isVideoMode) Color(0xFFEF4444) else Color.White)
                    )
                }

                // Front / Rear Camera Switch
                Surface(
                    modifier = Modifier.size(48.dp).clickable { vm.toggleFrontBackCamera() },
                    shape = CircleShape,
                    color = Color(0xFF1F2937)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopPillButton(text: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable { onClick() },
        color = if (active) Color(0xFFFACC15).copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (active) Color(0xFFFACC15) else Color.White.copy(alpha = 0.25f))
    ) {
        Text(
            text = text,
            color = if (active) Color(0xFFFACC15) else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}
