package com.adie.procamera.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.adie.procamera.model.GalleryMediaItem
import com.adie.procamera.model.PhotoAdjustments
import com.adie.procamera.viewmodel.CameraSubPage
import com.adie.procamera.viewmodel.ProCameraUiState
import com.adie.procamera.viewmodel.ProCameraViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraGalleryScreen(state: ProCameraUiState, vm: ProCameraViewModel) {
    val context = LocalContext.current
    var filterMode by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var playingVideoItem by remember { mutableStateOf<GalleryMediaItem?>(null) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    val filtered = state.galleryItems.filter { item ->
        val matchesType = when (filterMode) {
            "Photos" -> !item.isVideo
            "Videos" -> item.isVideo
            "Favorites" -> item.isFavorite
            else -> true
        }
        matchesType && item.displayName.contains(searchQuery, ignoreCase = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { vm.selectSubPage(CameraSubPage.VIEWFINDER) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Pro Gallery (${filtered.size})", fontSize = 16.sp) },
                actions = {
                    IconButton(onClick = { vm.refreshGallery() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(searchQuery, { searchQuery = it }, label = { Text("Search photos & videos") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Photos", "Videos", "Favorites").forEach { tab ->
                    FilterChip(selected = filterMode == tab, onClick = { filterMode = tab }, label = { Text(tab) })
                }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.uri.toString() }) { item ->
                    Surface(
                        color = Color(0xFF141620),
                        border = BorderStroke(1.dp, Color(0xFF282B3C)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (!item.isVideo) {
                                    val thumb = remember(item.uri) {
                                        runCatching {
                                            context.contentResolver.openInputStream(item.uri)?.use {
                                                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 6 })
                                            }
                                        }.getOrNull()
                                    }
                                    if (thumb != null) {
                                        Image(thumb.asImageBitmap(), item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(68.dp))
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier.size(68.dp).background(Color(0xFF1F2937)).clickable { playingVideoItem = item },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.displayName, fontSize = 13.sp, color = Color.White)
                                    Text("${item.width}x${item.height} • ${item.sizeBytes / 1024} KB", color = Color(0xFF94A3B8), fontSize = 11.sp)
                                    Text(fmt.format(Date(item.dateAddedSec * 1000L)), color = Color(0xFF94A3B8), fontSize = 11.sp)
                                }
                                IconButton(onClick = { vm.toggleFavorite(item) }) {
                                    Icon(
                                        if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Favorite",
                                        tint = if (item.isFavorite) Color(0xFFEF4444) else Color(0xFF94A3B8)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!item.isVideo) {
                                    OutlinedButton(onClick = { vm.openPhotoEditor(item) }, modifier = Modifier.weight(1f)) { Text("Edit") }
                                } else {
                                    OutlinedButton(onClick = { playingVideoItem = item }, modifier = Modifier.weight(1f)) { Text("Play") }
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                            type = if (item.isVideo) "video/*" else "image/*"
                                            putExtra(Intent.EXTRA_STREAM, item.uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }, "Share"))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Share") }
                                OutlinedButton(onClick = { vm.deleteGalleryItem(item) }) { Text("Delete", color = Color(0xFFEF4444)) }
                            }
                        }
                    }
                }
            }
        }
    }

    playingVideoItem?.let { vid ->
        AlertDialog(
            onDismissRequest = { playingVideoItem = null },
            confirmButton = { TextButton(onClick = { playingVideoItem = null }) { Text("Close") } },
            title = { Text(vid.displayName, fontSize = 14.sp) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(vid.uri)
                            setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                            start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(260.dp)
                )
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraPhotoEditorScreen(state: ProCameraUiState, vm: ProCameraViewModel) {
    var showOriginalHold by remember { mutableStateOf(false) }
    val adj = state.editorAdjustments
    val displayBmp = if (showOriginalHold) state.editorSourceBitmap else state.editorPreviewBitmap

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { vm.selectSubPage(CameraSubPage.GALLERY) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Pro Photo Editor", fontSize = 15.sp) },
                actions = {
                    IconButton(onClick = { vm.undoEditor() }, enabled = state.editorUndoStack.isNotEmpty()) {
                        Icon(Icons.Rounded.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { vm.redoEditor() }, enabled = state.editorRedoStack.isNotEmpty()) {
                        Icon(Icons.Rounded.Redo, contentDescription = "Redo")
                    }
                    TextButton(onClick = { vm.saveEditedCopy() }) { Text("Save Copy", color = Color(0xFF10B981)) }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            showOriginalHold = true
                            tryAwaitRelease()
                            showOriginalHold = false
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                displayBmp?.let { bmp -> Image(bmp.asImageBitmap(), "Preview", modifier = Modifier.fillMaxSize()) }
                Text(
                    text = if (showOriginalHold) "ORIGINAL (HOLDING)" else "Hold image to compare Before/After",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(alpha = 0.55f)).padding(6.dp)
                )
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.updateEditorAdjustments(adj.copy(rotationDeg = (adj.rotationDeg + 90) % 360), true) }) { Text("Rotate 90°") }
                OutlinedButton(onClick = { vm.updateEditorAdjustments(PhotoAdjustments(), true) }) { Text("Reset") }
            }

            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { EditorSlider("Exposure", adj.exposureEv, -2f..2f) { vm.updateEditorAdjustments(adj.copy(exposureEv = it), true) } }
                item { EditorSlider("Brilliance", adj.brilliance, -1f..1f) { vm.updateEditorAdjustments(adj.copy(brilliance = it), true) } }
                item { EditorSlider("Highlights", adj.highlights, 0f..1f) { vm.updateEditorAdjustments(adj.copy(highlights = it), true) } }
                item { EditorSlider("Shadows", adj.shadows, 0f..1f) { vm.updateEditorAdjustments(adj.copy(shadows = it), true) } }
                item { EditorSlider("Contrast", adj.contrast, 0.5f..1.6f) { vm.updateEditorAdjustments(adj.copy(contrast = it), true) } }
                item { EditorSlider("Brightness", adj.brightness, -1f..1f) { vm.updateEditorAdjustments(adj.copy(brightness = it), true) } }
                item { EditorSlider("Black Point", adj.blackPoint, -0.5f..0.8f) { vm.updateEditorAdjustments(adj.copy(blackPoint = it), true) } }
                item { EditorSlider("Saturation", adj.saturation, 0f..1.8f) { vm.updateEditorAdjustments(adj.copy(saturation = it), true) } }
                item { EditorSlider("Vibrance", adj.vibrance, -0.5f..0.8f) { vm.updateEditorAdjustments(adj.copy(vibrance = it), true) } }
                item { EditorSlider("Warmth", adj.warmth, -1f..1f) { vm.updateEditorAdjustments(adj.copy(warmth = it), true) } }
                item { EditorSlider("Tint", adj.tint, -1f..1f) { vm.updateEditorAdjustments(adj.copy(tint = it), true) } }
                item { EditorSlider("Sharpness", adj.sharpness, 0f..1.2f) { vm.updateEditorAdjustments(adj.copy(sharpness = it), true) } }
                item { EditorSlider("Noise Reduction", adj.noiseReduction, 0f..0.8f) { vm.updateEditorAdjustments(adj.copy(noiseReduction = it), true) } }
                item { EditorSlider("Vignette", adj.vignette, 0f..1f) { vm.updateEditorAdjustments(adj.copy(vignette = it), true) } }
                item { EditorSlider("Portrait Blur", adj.portraitBlur, 0f..1f) { vm.updateEditorAdjustments(adj.copy(portraitBlur = it), true) } }
            }
        }
    }
}

@Composable
private fun EditorSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onFinished: (Float) -> Unit) {
    var localVal by remember(value) { mutableFloatStateOf(value) }
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp)
            Text(String.format(Locale.US, "%.2f", localVal), fontSize = 11.sp, color = Color(0xFF22D3EE))
        }
        Slider(value = localVal, onValueChange = { localVal = it }, onValueChangeFinished = { onFinished(localVal) }, valueRange = range)
    }
}
