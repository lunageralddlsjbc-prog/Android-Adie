package com.adie.builder.camera.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adie.builder.camera.model.OutputPhotoFormat
import com.adie.builder.camera.model.VideoQualityOption
import com.adie.builder.camera.viewmodel.CameraSubPage
import com.adie.builder.camera.viewmodel.ProCameraUiState
import com.adie.builder.camera.viewmodel.ProCameraViewModel
import com.adie.builder.ui.components.AdiePanel
import com.adie.builder.ui.theme.AdieColors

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
                title = { Text("Camera Settings", fontSize = 16.sp) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AdiePanel {
                    Text("GENERAL", color = AdieColors.CyanAccent, fontSize = 12.sp)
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
                AdiePanel {
                    Text("PHOTO & COMPUTATIONAL ENGINE", color = AdieColors.CyanAccent, fontSize = 12.sp)
                    SettingSwitch("Smart HDR Tone Mapping", s.hdrEnabled) { vm.updateSettings(s.copy(hdrEnabled = it)) }
                    SettingSwitch("NDK C++ AI Sharpening & Denoise", s.aiEnhancementEnabled) { vm.updateSettings(s.copy(aiEnhancementEnabled = it)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutputPhotoFormat.entries.forEach { fmt ->
                            FilterChip(selected = s.photoFormat == fmt, onClick = { vm.updateSettings(s.copy(photoFormat = fmt)) }, label = { Text(fmt.label, fontSize = 11.sp) })
                        }
                    }
                }
            }
            item {
                AdiePanel {
                    Text("VIDEO RECORDING", color = AdieColors.CyanAccent, fontSize = 12.sp)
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
                    SettingSwitch("Electronic/Optical Video Stabilization", s.videoStabilization) { vm.updateSettings(s.copy(videoStabilization = it)) }
                    SettingSwitch("Record Microphone Audio", s.recordAudio) { vm.updateSettings(s.copy(recordAudio = it)) }
                }
            }
            item {
                AdiePanel {
                    Text("ADVANCED OVERLAYS", color = AdieColors.CyanAccent, fontSize = 12.sp)
                    SettingSwitch("Live Luma Histogram", s.showHistogram) { vm.updateSettings(s.copy(showHistogram = it)) }
                    SettingSwitch("Focus Peaking Indicator", s.focusPeaking) { vm.updateSettings(s.copy(focusPeaking = it)) }
                    SettingSwitch("Zebra Highlight Warnings", s.zebraHighlights) { vm.updateSettings(s.copy(zebraHighlights = it)) }
                }
            }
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
                    AdiePanel {
                        Text("REAR CAMERA #${rear.cameraId} (${rear.hardwareLevelLabel})", color = AdieColors.CyanAccent, fontSize = 12.sp)
                        Text("Sensor: ${rear.sensorMegapixels}MP | Focal: ${rear.focalLengthMm}mm", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Zoom Range: ${rear.minZoomRatio}x – ${rear.maxZoomRatio}x | Flash: ${rear.hasFlash}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("OIS: ${rear.hasOis} | EIS: ${rear.hasEis} | RAW DNG: ${rear.supportsRaw}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("4K Video: ${rear.supports4k} | 60FPS: ${rear.supports60Fps} | 120FPS: ${rear.supports120Fps}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Extra Rear Physical IDs: ${hw.extraRearIds.ifEmpty { listOf("None") }.joinToString()}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            hw?.frontLens?.let { front ->
                item {
                    AdiePanel {
                        Text("FRONT CAMERA #${front.cameraId} (${front.hardwareLevelLabel})", color = AdieColors.CyanAccent, fontSize = 12.sp)
                        Text("Sensor: ${front.sensorMegapixels}MP | Flash: ${front.hasFlash} | EIS: ${front.hasEis}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            item {
                AdiePanel(borderColor = AdieColors.AmberWarn.copy(alpha = 0.6f)) {
                    Text("DETECTED HARDWARE LIMITATIONS", color = AdieColors.AmberWarn, fontSize = 12.sp)
                    if (hw?.detectedLimitations.isNullOrEmpty()) {
                        Text("No major hardware restrictions detected.", fontSize = 12.sp)
                    } else {
                        hw?.detectedLimitations?.forEach { Text("• $it", fontSize = 12.sp) }
                    }
                }
            }
            item {
                AdiePanel(borderColor = AdieColors.EmeraldOk.copy(alpha = 0.6f)) {
                    Text("ACTIVE SOFTWARE & NDK C++ FALLBACKS", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                    hw?.activeSoftwareFallbacks?.forEach { Text("• $it", fontSize = 12.sp) }
                }
            }
        }
    }
}
