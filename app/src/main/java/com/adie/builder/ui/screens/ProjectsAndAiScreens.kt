package com.adie.builder.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.adie.builder.model.*
import com.adie.builder.ui.components.AdieCyberButton
import com.adie.builder.ui.components.AdiePanel
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.viewmodel.AdieUiState
import com.adie.builder.viewmodel.AdieViewModel

@Composable
fun ProjectsScreen(state: AdieUiState, vm: AdieViewModel) {
    val context = LocalContext.current
    var newName by remember { mutableStateOf("") }
    var renameText by remember { mutableStateOf(state.activeProject?.config?.appName.orEmpty()) }
    var selectedTemplate by remember { mutableStateOf(ProjectTemplate.COMPOSE_NDK) }
    var saveFeedback by remember { mutableStateOf("") }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importZip(uri, "ImportedZip.zip")
    }

    val saveZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val zip = vm.exportActiveProjectZip()
            if (zip != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        zip.inputStream().use { it.copyTo(out) }
                    }
                    saveFeedback = "Saved ${zip.name} to selected folder."
                }.onFailure {
                    saveFeedback = "Save error: ${it.message}"
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AdiePanel {
                Text("CREATE NEW ANDROID PROJECT", color = AdieColors.CyanAccent, fontSize = 12.sp)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectTemplate.entries.forEach { tpl ->
                        FilterChip(
                            selected = selectedTemplate == tpl,
                            onClick = { selectedTemplate = tpl },
                            label = { Text(tpl.label, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton("Create Project", Icons.Rounded.Add, modifier = Modifier.weight(1f)) {
                        vm.createProject(newName.ifBlank { "AdieApp${state.projects.size + 1}" }, selectedTemplate)
                        newName = ""
                    }
                    AdieCyberButton("Import ZIP", Icons.Rounded.UploadFile, AdieColors.EmeraldOk) {
                        zipPicker.launch(arrayOf("application/zip", "application/octet-stream"))
                    }
                }
            }
        }

        state.activeProject?.let { active ->
            item {
                AdiePanel {
                    Text("ACTIVE PROJECT: ${active.config.appName}", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text("Rename Active Project") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdieCyberButton("Rename", Icons.Rounded.Edit, modifier = Modifier.weight(1f)) {
                            vm.renameActiveProject(renameText)
                        }
                        AdieCyberButton("Duplicate", Icons.Rounded.ContentCopy, modifier = Modifier.weight(1f)) {
                            vm.duplicateActiveProject()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdieCyberButton("Save ZIP File", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                            saveZipLauncher.launch("${active.config.appName}.zip")
                        }
                        AdieCyberButton("Share ZIP", Icons.Rounded.Share, modifier = Modifier.weight(1f)) {
                            val zip = vm.exportActiveProjectZip()
                            if (zip != null) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zip)
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }, "Share Android Project ZIP"))
                            }
                        }
                    }
                    if (saveFeedback.isNotBlank()) {
                        Text(saveFeedback, color = AdieColors.EmeraldOk, fontSize = 11.sp)
                    }
                }
            }
        }

        items(state.projects, key = { it.id }) { proj ->
            val isCurrent = proj.id == state.activeProject?.id
            AdiePanel(borderColor = if (isCurrent) AdieColors.CyanAccent else AdieColors.HairlineBorder) {
                Text("${proj.config.appName} (${proj.template.label})", style = MaterialTheme.typography.titleMedium)
                Text("Package: ${proj.config.packageName} | v${proj.config.versionName}", color = AdieColors.TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton(if (isCurrent) "Active" else "Open", Icons.Rounded.FolderOpen, modifier = Modifier.weight(1f)) {
                        vm.selectProject(proj)
                        renameText = proj.config.appName
                    }
                    AdieCyberButton("Delete", Icons.Rounded.Delete, AdieColors.CrimsonErr) {
                        vm.deleteProject(proj)
                    }
                }
            }
        }
    }
}

@Composable
fun AiBuilderScreen(state: AdieUiState, vm: AdieViewModel) {
    var prompt by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdiePanel {
            Text(
                "AI APP BUILDER (${if (state.settings.offlineAiOnly || state.settings.aiApiKey.isBlank()) "OFFLINE DETERMINISTIC ENGINE" else "ONLINE + OFFLINE HYBRID"})",
                color = AdieColors.CyanAccent,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdieCyberButton("Generate Screen", Icons.Rounded.AutoAwesome, modifier = Modifier.weight(1f)) {
                    vm.sendAiPrompt("Generate functional screen with input and SQLite submit button")
                }
                AdieCyberButton("Auto-Fix Code", Icons.Rounded.AutoFixHigh, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                    vm.sendAiPrompt("Fix and repair broken buttons or missing permissions")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdieCyberButton("Undo (${state.aiUndoStack.size})", Icons.Rounded.Undo, enabled = state.aiUndoStack.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    vm.undoAiChange()
                }
                AdieCyberButton("Redo (${state.aiRedoStack.size})", Icons.Rounded.Redo, enabled = state.aiRedoStack.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    vm.redoAiChange()
                }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.chatMessages, key = { it.id }) { msg ->
                AdiePanel(borderColor = if (msg.role == "AI") AdieColors.CyanAccent.copy(alpha = 0.4f) else AdieColors.HairlineBorder) {
                    Text(msg.role, color = if (msg.role == "AI") AdieColors.CyanAccent else AdieColors.EmeraldOk, fontSize = 11.sp)
                    Text(msg.text, fontSize = 13.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Ask AI to generate Compose, Kotlin, or C++...") },
                modifier = Modifier.weight(1f)
            )
            AdieCyberButton("Send", Icons.Rounded.Send, enabled = prompt.isNotBlank() && !state.isBusy) {
                vm.sendAiPrompt(prompt)
                prompt = ""
            }
        }
    }
}
