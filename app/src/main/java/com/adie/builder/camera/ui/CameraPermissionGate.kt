package com.adie.builder.camera.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.adie.builder.ui.components.AdieCyberButton
import com.adie.builder.ui.theme.AdieColors

fun requiredCameraAppPermissions(): List<String> = buildList {
    add(Manifest.permission.CAMERA)
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        add(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        add(Manifest.permission.ACCESS_MEDIA_LOCATION)
    }
}

fun missingCameraPermissions(context: Context): List<String> =
    requiredCameraAppPermissions().filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

@Composable
fun CameraPermissionGate(content: @Composable (missingOptionalWarnings: List<String>) -> Unit) {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(missingCameraPermissions(context)) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        missing = missingCameraPermissions(context)
    }

    LaunchedEffect(Unit) {
        if (missing.isNotEmpty()) {
            launcher.launch(missing.toTypedArray())
        }
    }

    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val warnings = remember(missing) {
        missing.mapNotNull { perm ->
            when (perm) {
                Manifest.permission.RECORD_AUDIO -> "Microphone denied: Video will record without audio."
                Manifest.permission.POST_NOTIFICATIONS -> "Notifications denied: Build/export alerts muted."
                Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_EXTERNAL_STORAGE ->
                    "Storage/Media denied: Gallery browsing of older media restricted."
                else -> null
            }
        }
    }

    if (!cameraGranted) {
        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            Surface(
                color = AdieColors.SlateSurface,
                border = BorderStroke(1.dp, AdieColors.AmberWarn),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Warning, contentDescription = "Warning", tint = AdieColors.AmberWarn)
                        Text("Camera & Media Permissions Required", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                    }
                    Text(
                        "Android Adie Pro Camera needs Camera, Microphone, Storage/Media, and Notifications permissions to capture photos, record video, and alert you when processing completes.",
                        fontSize = 13.sp,
                        color = AdieColors.TextMuted
                    )
                    AdieCyberButton("Grant Permissions", Icons.Rounded.CameraAlt, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                        launcher.launch(requiredCameraAppPermissions().toTypedArray())
                    }
                    AdieCyberButton("Open Android App Settings", Icons.Rounded.Settings, AdieColors.CyanAccent, modifier = Modifier.fillMaxWidth()) {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        })
                    }
                }
            }
        }
    } else {
        content(warnings)
    }
}
