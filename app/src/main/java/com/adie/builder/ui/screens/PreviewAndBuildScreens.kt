package com.adie.builder.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.adie.builder.model.ButtonActionType
import com.adie.builder.model.ComponentKind
import com.adie.builder.ui.components.AdieCyberButton
import com.adie.builder.ui.components.AdiePanel
import com.adie.builder.ui.theme.AdieColors
import com.adie.builder.viewmodel.AdieUiState
import com.adie.builder.viewmodel.AdieViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

private fun isValidCompiledApk(file: File): Boolean {
    return runCatching {
        var hasManifest = false
        var hasDex = false
        ZipInputStream(file.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "AndroidManifest.xml") hasManifest = true
                if (entry.name == "classes.dex") hasDex = true
                if (hasManifest && hasDex) break
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        hasManifest && hasDex
    }.getOrDefault(false)
}

private fun launchApkInstaller(context: Context, apkFile: File): String {
    if (!isValidCompiledApk(apkFile)) {
        return "ERROR: That file is a source/archive ZIP, NOT a compiled .apk! Unzip a GitHub artifact first or use 'Trigger CI Build' below to compile your code."
    }
    if (!context.packageManager.canRequestPackageInstalls()) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return "Enable 'Allow from this source' for Android Adie, then tap Install again."
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
    return "Installer opened for ${apkFile.name}."
}

@Composable
fun PreviewScreen(state: AdieUiState, vm: AdieViewModel) {
    val project = state.activeProject ?: return
    var tabletMode by remember { mutableStateOf(false) }
    var previewDark by remember { mutableStateOf(true) }
    var activeScreenName by remember(project.id) { mutableStateOf(project.screens.firstOrNull { it.isHome }?.name ?: project.screens.first().name) }
    var dialogText by remember { mutableStateOf<String?>(null) }
    var inputValue by remember { mutableStateOf("") }
    var switchState by remember { mutableStateOf(true) }
    var sliderState by remember { mutableFloatStateOf(0.5f) }
    val uriHandler = LocalUriHandler.current

    val screen = project.screens.firstOrNull { it.name == activeScreenName } ?: project.screens.first()

    Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AdiePanel {
            Text("INTERACTIVE SANDBOX PREVIEW (Not a compiled APK)", color = AdieColors.AmberWarn, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !tabletMode, onClick = { tabletMode = false }, label = { Text("Phone") })
                FilterChip(selected = tabletMode, onClick = { tabletMode = true }, label = { Text("Tablet") })
                FilterChip(selected = previewDark, onClick = { previewDark = !previewDark }, label = { Text(if (previewDark) "Dark" else "Light") })
            }
        }

        Surface(
            modifier = Modifier.width(if (tabletMode) 420.dp else 310.dp).weight(1f),
            color = if (previewDark) Color(0xFF101720) else Color(0xFFF8FAFC),
            contentColor = if (previewDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
            border = BorderStroke(2.dp, AdieColors.CyanAccent.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(18.dp)
        ) {
            LazyColumn(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("${project.config.appName} / ${screen.name}", fontSize = 12.sp, color = AdieColors.CyanAccent)
                }
                items(screen.components, key = { it.id }) { comp ->
                    when (comp.kind) {
                        ComponentKind.TEXT -> Text(comp.label, fontSize = comp.fontSizeSp.sp)
                        ComponentKind.BUTTON -> Button(onClick = {
                            when (comp.actionType) {
                                ButtonActionType.NONE -> dialogText = "ERROR: Button has no configured action."
                                ButtonActionType.OPEN_SCREEN -> activeScreenName = comp.actionTarget
                                ButtonActionType.SHOW_DIALOG -> dialogText = comp.actionTarget
                                ButtonActionType.OPEN_URL -> runCatching { uriHandler.openUri(comp.actionTarget) }.onFailure { dialogText = "Invalid URL: ${comp.actionTarget}" }
                                ButtonActionType.SAVE_RECORD -> {
                                    vm.insertDbRow("app_records", mapOf("title" to comp.label, "payload" to comp.actionTarget, "created_at" to System.currentTimeMillis().toString()))
                                    dialogText = "Saved '${comp.actionTarget}' to SQLite app_records."
                                }
                                ButtonActionType.CALL_API -> {
                                    vm.runApiTest("GET", comp.actionTarget.ifBlank { "https://api.github.com" }, "")
                                    dialogText = "Triggered API request."
                                }
                            }
                        }) { Text(comp.label) }
                        ComponentKind.TEXT_FIELD -> OutlinedTextField(value = inputValue, onValueChange = { inputValue = it }, label = { Text(comp.label) })
                        ComponentKind.CARD -> Card { Text(comp.label, modifier = Modifier.padding(12.dp)) }
                        ComponentKind.SWITCH -> Switch(checked = switchState, onCheckedChange = { switchState = it })
                        ComponentKind.SLIDER -> Slider(value = sliderState, onValueChange = { sliderState = it })
                        ComponentKind.PROGRESS_BAR -> LinearProgressIndicator(progress = { 0.65f })
                    }
                }
            }
        }
    }

    if (dialogText != null) {
        AlertDialog(
            onDismissRequest = { dialogText = null },
            confirmButton = { TextButton(onClick = { dialogText = null }) { Text("OK") } },
            title = { Text("Preview Action Result") },
            text = { Text(dialogText.orEmpty()) }
        )
    }
}

@Composable
fun ApkBuilderScreen(state: AdieUiState, vm: AdieViewModel) {
    val project = state.activeProject ?: return
    val context = LocalContext.current
    var appName by remember(project.id) { mutableStateOf(project.config.appName) }
    var pkgName by remember(project.id) { mutableStateOf(project.config.packageName) }
    var minSdk by remember(project.id) { mutableStateOf(project.config.minSdk.toString()) }
    var variant by remember { mutableStateOf("debug") }
    var targetProj by remember { mutableStateOf("custom-app") }
    var localActionMsg by remember { mutableStateOf("") }

    val pickLocalApkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val cachedApk = File(context.cacheDir, "local_install.apk")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    cachedApk.outputStream().use { output -> input.copyTo(output) }
                }
                localActionMsg = launchApkInstaller(context, cachedApk)
            }.onFailure {
                localActionMsg = "Local APK install error: ${it.message}"
            }
        }
    }

    val saveApkToPhoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
    ) { uri ->
        val src = state.downloadedApk
        if (uri != null && src != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
                localActionMsg = "Saved ${src.name} to chosen folder."
            }.onFailure {
                localActionMsg = "Save APK failed: ${it.message}"
            }
        }
    }

    val saveProjectZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            val zip = vm.exportActiveProjectZip()
            if (zip != null) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        zip.inputStream().use { it.copyTo(out) }
                    }
                    localActionMsg = "Saved source code ZIP ${zip.name} (to compile into .apk, tap 'Build & Compile APK' below)."
                }.onFailure {
                    localActionMsg = "Save ZIP failed: ${it.message}"
                }
            }
        }
    }

    val availablePerms = listOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.POST_NOTIFICATIONS"
    )

    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdiePanel {
                Text("LOCAL INSTALL & SOURCE EXPORT", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton("Install .APK File", Icons.Rounded.GetApp, AdieColors.CyanAccent, modifier = Modifier.weight(1f)) {
                        pickLocalApkLauncher.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
                    }
                    AdieCyberButton("Save Source ZIP", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                        saveProjectZipLauncher.launch("${project.config.appName}-source.zip")
                    }
                }
                if (localActionMsg.isNotBlank()) {
                    Text(localActionMsg, color = AdieColors.AmberWarn, fontSize = 11.sp)
                }
            }
        }

        item {
            AdiePanel {
                Text("COMPILE & INSTALL VIA GITHUB ACTIONS", color = AdieColors.CyanAccent, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = targetProj == "custom-app", onClick = { targetProj = "custom-app" }, label = { Text("My Edited App", fontSize = 11.sp) })
                    FilterChip(selected = targetProj == "standalone-camera", onClick = { targetProj = "standalone-camera" }, label = { Text("Pro Camera", fontSize = 11.sp) })
                    FilterChip(selected = targetProj == "android-adie", onClick = { targetProj = "android-adie" }, label = { Text("Adie IDE", fontSize = 11.sp) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = variant == "debug", onClick = { variant = "debug" }, label = { Text("Debug APK") })
                    FilterChip(selected = variant == "release", onClick = { variant = "release" }, label = { Text("Release APK") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdieCyberButton("Build & Compile APK", Icons.Rounded.Build, AdieColors.EmeraldOk, enabled = !state.isBusy, modifier = Modifier.weight(1f)) {
                        vm.triggerCloudApkBuild(variant, targetProj)
                    }
                    AdieCyberButton("Refresh Status", Icons.Rounded.Refresh, modifier = Modifier.weight(1f)) {
                        val artName = when (targetProj) {
                            "android-adie" -> "android-adie-verified-apk"
                            "standalone-camera" -> "adie-pro-camera-verified-apk"
                            else -> "custom-app-verified-apk"
                        }
                        vm.pollGitHubBuildStatus(artName)
                    }
                }
                state.gitHubRun?.let { run ->
                    Text("Run #${run.runId}: ${run.status} (${run.conclusion})", fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    if (run.artifactId != null) {
                        AdieCyberButton("Download Compiled APK (${run.artifactName})", Icons.Rounded.Download, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                            vm.downloadLatestApkArtifact()
                        }
                    }
                }
                state.downloadedApk?.let { apk ->
                    Text("Ready on device: ${apk.name} (${apk.length() / 1024} KB)", color = AdieColors.EmeraldOk, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdieCyberButton("Install APK", Icons.Rounded.GetApp, AdieColors.CyanAccent, modifier = Modifier.weight(1f)) {
                            localActionMsg = launchApkInstaller(context, apk)
                        }
                        AdieCyberButton("Save APK File", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.weight(1f)) {
                            saveApkToPhoneLauncher.launch(apk.name)
                        }
                    }
                }
            }
        }

        item {
            AdiePanel {
                Text("ANDROID APP & PERMISSIONS CONFIG", color = AdieColors.CyanAccent, fontSize = 12.sp)
                OutlinedTextField(appName, { appName = it }, label = { Text("App Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pkgName, { pkgName = it }, label = { Text("Package Name / Application ID") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(minSdk, { minSdk = it }, label = { Text("Minimum SDK (e.g. 26)") }, modifier = Modifier.fillMaxWidth())
                availablePerms.forEach { perm ->
                    val enabled = project.config.permissions.contains(perm)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = enabled, onCheckedChange = { checked ->
                            val updated = if (checked) (project.config.permissions + perm).distinct() else project.config.permissions - perm
                            vm.updateConfig(project.config.copy(permissions = updated))
                        })
                        Text(perm.substringAfterLast("."), fontSize = 12.sp)
                    }
                }
                AdieCyberButton("Save App Configuration", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                    vm.updateConfig(project.config.copy(appName = appName, packageName = pkgName, minSdk = minSdk.toIntOrNull() ?: 26))
                }
            }
        }
    }
}

@Composable
fun BuildHistoryScreen(state: AdieUiState) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.buildHistory.isEmpty()) {
            item {
                AdiePanel { Text("No build records yet. Run Validation or Build APK.", color = AdieColors.TextMuted) }
            }
        }
        items(state.buildHistory, key = { it.id }) { rec ->
            AdiePanel(borderColor = if (rec.status.contains("FAIL")) AdieColors.CrimsonErr else AdieColors.EmeraldOk.copy(alpha = 0.5f)) {
                Text("${rec.projectName} v${rec.versionName} — ${rec.status}", fontSize = 13.sp)
                Text("${fmt.format(Date(rec.timestamp))} | ${rec.summary}", color = AdieColors.TextMuted, fontSize = 12.sp)
                Text("SHA/FNV: ${rec.checksum}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AdieColors.CyanAccent)
            }
        }
    }
}

@Composable
fun SettingsScreen(state: AdieUiState, vm: AdieViewModel) {
    var ghOwner by remember(state.settings) { mutableStateOf(state.settings.githubOwner) }
    var ghRepo by remember(state.settings) { mutableStateOf(state.settings.githubRepo) }
    var ghBranch by remember(state.settings) { mutableStateOf(state.settings.githubBranch) }
    var ghToken by remember(state.settings) { mutableStateOf(state.settings.githubToken) }
    var aiUrl by remember(state.settings) { mutableStateOf(state.settings.aiBaseUrl) }
    var aiModel by remember(state.settings) { mutableStateOf(state.settings.aiModel) }
    var aiKey by remember(state.settings) { mutableStateOf(state.settings.aiApiKey) }
    var offlineOnly by remember(state.settings) { mutableStateOf(state.settings.offlineAiOnly) }
    var darkTheme by remember(state.settings) { mutableStateOf(state.settings.darkTheme) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AdiePanel {
                Text("GITHUB ACTIONS INTEGRATION", color = AdieColors.CyanAccent, fontSize = 12.sp)
                OutlinedTextField(ghOwner, { ghOwner = it }, label = { Text("GitHub Username") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ghRepo, { ghRepo = it }, label = { Text("Repository Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ghBranch, { ghBranch = it }, label = { Text("Branch") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ghToken, { ghToken = it }, label = { Text("GitHub PAT (repo + workflow)") }, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            AdiePanel {
                Text("AI BUILDER & THEME SETTINGS", color = AdieColors.CyanAccent, fontSize = 12.sp)
                OutlinedTextField(aiUrl, { aiUrl = it }, label = { Text("AI Chat Completions URL") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(aiModel, { aiModel = it }, label = { Text("AI Model") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(aiKey, { aiKey = it }, label = { Text("AI API Key (Optional)") }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = offlineOnly, onCheckedChange = { offlineOnly = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Force Offline Deterministic AI Mode")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = darkTheme, onCheckedChange = { darkTheme = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Obsidian Dark Mode")
                }
                AdieCyberButton("Save All Settings", Icons.Rounded.Save, AdieColors.EmeraldOk, modifier = Modifier.fillMaxWidth()) {
                    vm.saveSettings(
                        state.settings.copy(
                            githubOwner = ghOwner.trim(),
                            githubRepo = ghRepo.trim(),
                            githubBranch = ghBranch.trim(),
                            githubToken = ghToken.trim(),
                            aiBaseUrl = aiUrl.trim(),
                            aiModel = aiModel.trim(),
                            aiApiKey = aiKey.trim(),
                            offlineAiOnly = offlineOnly,
                            darkTheme = darkTheme
                        )
                    )
                }
            }
        }
    }
}
