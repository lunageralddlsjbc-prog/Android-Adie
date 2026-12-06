package com.adie.builder.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adie.builder.model.*
import com.adie.builder.nativebridge.NativeEngine
import com.adie.builder.ui.components.AdieCyberButton
import com.adie.builder.ui.components.AdiePanel
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.viewmodel.AdieUiState
import com.adie.builder.viewmodel.AdieViewModel

@Composable
fun UiDesignerScreen(state: AdieUiState, vm: AdieViewModel) {
    val project = state.activeProject ?: return
    val currentScreen = project.screens.firstOrNull { it.id == state.selectedScreenId } ?: project.screens.first()
    var newScreenName by remember { mutableStateOf("") }
    var compLabel by remember { mutableStateOf("") }
    var selectedKind by remember { mutableStateOf(ComponentKind.BUTTON) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            AdiePanel {
                Text("SCREEN MANAGEMENT", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    project.screens.forEach { scr ->
                        FilterChip(
                            selected = scr.id == currentScreen.id,
                            onClick = { vm.selectScreen(scr.id) },
                            label = { Text(if (scr.isHome) "${scr.name} (Home)" else scr.name) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newScreenName,
                        onValueChange = { newScreenName = it },
                        label = { Text("New Screen Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AdieCyberButton("Add", Icons.Rounded.Add) {
                        vm.addScreen(newScreenName)
                        newScreenName = ""
                    }
                    AdieCyberButton("Delete", Icons.Rounded.Delete, AdieColors.CrimsonErr, enabled = project.screens.size > 1) {
                        vm.deleteScreen(currentScreen.id)
                    }
                }
            }
        }

        item {
            AdiePanel {
                Text("ADD UI COMPONENT TO ${currentScreen.name}", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ComponentKind.entries.forEach { k ->
                        FilterChip(
                            selected = selectedKind == k,
                            onClick = { selectedKind = k },
                            label = { Text(k.label, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = compLabel,
                        onValueChange = { compLabel = it },
                        label = { Text("Component Label / Text") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AdieCyberButton("Insert", Icons.Rounded.Add, AdieColors.EmeraldOk) {
                        vm.addComponent(selectedKind, compLabel)
                        compLabel = ""
                    }
                }
            }
        }

        items(currentScreen.components, key = { it.id }) { comp ->
            var labelEdit by remember(comp.id) { mutableStateOf(comp.label) }
            var targetEdit by remember(comp.id) { mutableStateOf(comp.actionTarget) }
            AdiePanel {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${comp.kind.label} [${comp.id}]", color = AdieColors.CyanAccent, fontSize = 12.sp)
                    AdieCyberButton("Remove", Icons.Rounded.Delete, AdieColors.CrimsonErr) {
                        vm.removeComponent(currentScreen.id, comp.id)
                    }
                }
                OutlinedTextField(
                    value = labelEdit,
                    onValueChange = { labelEdit = it },
                    label = { Text("Label") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (comp.kind == ComponentKind.BUTTON) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ButtonActionType.entries.filter { it != ButtonActionType.NONE }.forEach { act ->
                            FilterChip(
                                selected = comp.actionType == act,
                                onClick = { vm.updateComponent(currentScreen.id, comp.copy(label = labelEdit, actionType = act, actionTarget = targetEdit)) },
                                label = { Text(act.label, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = targetEdit,
                        onValueChange = { targetEdit = it },
                        label = { Text("Action Target (Screen / URL / Message)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                AdieCyberButton("Apply & Sync Compose Code", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                    vm.updateComponent(currentScreen.id, comp.copy(label = labelEdit, actionTarget = targetEdit))
                }
            }
        }
    }
}

@Composable
fun CodeEditorScreen(state: AdieUiState, vm: AdieViewModel) {
    var nativeScanOutput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdiePanel {
            Text("PROJECT FILES (${state.nativeInfo})", color = AdieColors.CyanAccent, fontSize = 11.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.projectFiles.forEach { file ->
                    FilterChip(
                        selected = file == state.selectedFilePath,
                        onClick = { vm.selectFile(file) },
                        label = { Text(file.substringAfterLast("/"), fontSize = 11.sp) }
                    )
                }
            }
            Text("Path: ${state.selectedFilePath}", color = AdieColors.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdieCyberButton("Save File", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                    vm.saveCurrentFile()
                }
                AdieCyberButton("C++ NDK Scan", Icons.Rounded.Security, modifier = Modifier.weight(1f)) {
                    val scan = NativeEngine.scanCodeIssues(state.editorContent, state.selectedFilePath)
                    val hash = NativeEngine.computeIntegrityHash(state.editorContent)
                    nativeScanOutput = (if (scan.isBlank()) "Clean: 0 native C++ findings." else scan.trim()) + "\nHash: $hash"
                }
            }
            if (nativeScanOutput.isNotBlank()) {
                Text(nativeScanOutput, color = AdieColors.AmberWarn, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        OutlinedTextField(
            value = state.editorContent,
            onValueChange = { vm.updateEditorContent(it) },
            modifier = Modifier.fillMaxWidth().weight(1f),
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        )
    }
}
