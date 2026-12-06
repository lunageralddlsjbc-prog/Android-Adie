package com.adie.procamera.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adie.procamera.model.OutputPhotoFormat
import com.adie.procamera.model.VideoQualityOption
import com.adie.procamera.viewmodel.CameraSubPage
import com.adie.procamera.viewmodel.ProCameraUiState
import com.adie.procamera.viewmodel.ProCameraViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraSettingsScreen(state: ProCameraUiState, vm: ProCameraViewModel) {
    val s = state.settings
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { vm.selectSubPage(CameraSubPage.VIEWFINDER) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Pro Camera Settings", fontSize = 16.sp) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                CamSettingsCard("GENERAL") {
                    SettingSwitch("3x3 Composition Grid", s.showGrid) { vm.updateSettings(s.copy(showGrid = it)) }
                    SettingSwitch("Gyroscope Horizon Level", s.showLevelIndicator) { vm.updateSettings(s.copy(showLevelIndicator = it)) }
                    SettingSwitch("Mirror Front Camera", s.mirrorFrontCamera) { vm.updateSettings(s.copy(mirrorFrontCamera = it)) }
                    SettingSwitch("Volume Button Capture", s.volumeButtonCaptures) { vm.updateSettings(s.copy(volumeButtonCaptures = it)) }
                    SettingSwitch("Shutter & Video Sounds", s.shutterSound) { vm.updateSettings(s.copy(shutterSound = it)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 3, 10).forEach { sec ->
                            FilterChip(selected = s.timerSeconds == sec, onClick = { vm.updateSettings(s.copy(timerSeconds = sec)) }, label = { Text(if (sec == 0) "Timer Off" else "${sec}s") })
                        }
                    }
                }
            }
            item {
                CamSettingsCard("COMPUTATIONAL PHOTOGRAPHY") {
                    SettingSwitch("3-Frame Burst Alignment & Stack", s.multiFrameBurstEnabled) { vm.updateSettings(s.copy(multiFrameBurstEnabled = it)) }
                    SettingSwitch("Auto Black-Level Dehaze + Face HDR", s.hdrEnabled) { vm.updateSettings(s.copy(hdrEnabled = it)) }
                    SettingSwitch("NDK C++17 Bilateral Denoise & Sharpen", s.aiEnhancementEnabled) { vm.updateSettings(s.copy(aiEnhancementEnabled = it)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutputPhotoFormat.entries.forEach { fmt ->
                            FilterChip(selected = s.photoFormat == fmt, onClick = { vm.updateSettings(s.copy(photoFormat = fmt)) }, label = { Text(fmt.label, fontSize = 11.sp) })
                        }
                    }
                }
            }
            item {
                CamSettingsCard("VIDEO RECORDING") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoQualityOption.entries.forEach { q ->
                            FilterChip(selected = s.videoQuality == q, onClick = { vm.updateSettings(s.copy(videoQuality = q)) }, label = { Text(q.label, fontSize = 11.sp) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(24, 30, 60).forEach { fps ->
                            FilterChip(selected = s.videoFps == fps, onClick = { vm.updateSettings(s.copy(videoFps = fps)) }, label = { Text("$fps FPS") })
                        }
                    }
                    SettingSwitch("Video Stabilization (OIS/EIS)", s.videoStabilization) { vm.updateSettings(s.copy(videoStabilization = it)) }
                    SettingSwitch("Record Microphone Audio", s.recordAudio) { vm.updateSettings(s.copy(recordAudio = it)) }
                }
            }
            item {
                CamSettingsCard("ADVANCED OVERLAYS") {
                    SettingSwitch("Live Luma Histogram", s.showHistogram) { vm.updateSettings(s.copy(showHistogram = it)) }
                }
            }
        }
    }
}

@Composable
private fun CamSettingsCard(title: String, border: Color = Color(0xFF282B3C), content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Color(0xFF141620), border = BorderStroke(1.dp, border), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = Color(0xFF22D3EE), fontSize = 12.sp)
            content()
        }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HardwareCapabilitiesScreen(state: ProCameraUiState, vm: ProCameraViewModel) {
    val hw = state.hardwareReport
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { vm.selectSubPage(CameraSubPage.VIEWFINDER) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Device Camera Hardware & Fallbacks", fontSize = 15.sp) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            hw?.rearLens?.let { rear ->
                item {
                    CamSettingsCard("REAR CAMERA #${rear.cameraId} (${rear.hardwareLevelLabel})") {
                        Text("Sensor: ${rear.sensorMegapixels}MP | Focal: ${rear.focalLengthMm}mm", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Zoom Range: ${rear.minZoomRatio}x – ${rear.maxZoomRatio}x | Flash: ${rear.hasFlash}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("OIS: ${rear.hasOis} | EIS: ${rear.hasEis} | RAW DNG: ${rear.supportsRaw}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("4K Video: ${rear.supports4k} | 60FPS: ${rear.supports60Fps} | 120FPS: ${rear.supports120Fps}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            hw?.frontLens?.let { front ->
                item {
                    CamSettingsCard("FRONT CAMERA #${front.cameraId} (${front.hardwareLevelLabel})") {
                        Text("Sensor: ${front.sensorMegapixels}MP | Flash: ${front.hasFlash} | EIS: ${front.hasEis}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            item {
                CamSettingsCard("DETECTED HARDWARE LIMITATIONS", Color(0xFFF59E0B)) {
                    if (hw?.detectedLimitations.isNullOrEmpty()) Text("No major restrictions detected.", fontSize = 12.sp)
                    else hw?.detectedLimitations?.forEach { Text("• $it", fontSize = 12.sp) }
                }
            }
            item {
                CamSettingsCard("ACTIVE SOFTWARE & NDK C++17 FALLBACKS", Color(0xFF10B981)) {
                    hw?.activeSoftwareFallbacks?.forEach { Text("• $it", fontSize = 12.sp) }
                }
            }
        }
    }
}
