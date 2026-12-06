package com.adie.builder.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.adie.builder.data.AdieDatabaseHelper
import com.adie.builder.data.NetworkAndGitHubClient
import com.adie.builder.data.ProjectStorage
import com.adie.builder.domain.ProjectValidator
import com.adie.builder.model.*
import com.adie.builder.nativebridge.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class AdieUiState(
    val activeSection: NavSection = NavSection.PROJECTS,
    val showDashboard: Boolean = true,
    val projects: List<AdieProject> = emptyList(),
    val activeProject: AdieProject? = null,
    val projectFiles: List<String> = emptyList(),
    val selectedFilePath: String = "",
    val editorContent: String = "",
    val selectedScreenId: String = "",
    val issues: List<ValidationIssue> = emptyList(),
    val chatMessages: List<ChatEntry> = emptyList(),
    val aiUndoStack: List<String> = emptyList(),
    val aiRedoStack: List<String> = emptyList(),
    val dbTables: List<String> = emptyList(),
    val selectedTable: String = "app_records",
    val tableColumns: List<String> = emptyList(),
    val tableRows: List<Map<String, String>> = emptyList(),
    val apiResponse: ApiResponseResult? = null,
    val gitHubRun: GitHubRunInfo? = null,
    val downloadedApk: File? = null,
    val buildHistory: List<BuildHistoryRecord> = emptyList(),
    val settings: AdieSettings = AdieSettings(),
    val nativeInfo: String = "",
    val diagnosticLogs: List<String> = emptyList(),
    val statusBanner: String = "Ready",
    val isBusy: Boolean = false
)

class AdieViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("adie_prefs", Context.MODE_PRIVATE)
    val storage = ProjectStorage(application)
    private val db = AdieDatabaseHelper(application)
    private val net = NetworkAndGitHubClient()
    private val validator = ProjectValidator(storage)

    private val _state = MutableStateFlow(AdieUiState())
    val state: StateFlow<AdieUiState> = _state.asStateFlow()

    init {
        val initialProjects = storage.ensureDefaultProject()
        val first = initialProjects.first()
        val files = storage.listProjectFiles(first)
        val defaultFile = files.firstOrNull { it.endsWith("MainActivity.kt") } ?: files.firstOrNull().orEmpty()
        val loadedSettings = loadSettings()
        val nativeBanner = runCatching { NativeEngine.getNativeEngineInfo() }.getOrElse { "NDK Load Error: ${it.message}" }

        _state.update {
            it.copy(
                projects = initialProjects,
                activeProject = first,
                projectFiles = files,
                selectedFilePath = defaultFile,
                editorContent = if (defaultFile.isNotEmpty()) storage.readFile(first, defaultFile) else "",
                selectedScreenId = first.screens.firstOrNull()?.id.orEmpty(),
                settings = loadedSettings,
                nativeInfo = nativeBanner,
                dbTables = db.listTables(),
                buildHistory = db.getBuildHistory(),
                chatMessages = listOf(ChatEntry(role = "AI", text = "Android Adie AI ready. Describe a screen, button, or repair task."))
            )
        }
        refreshTable("app_records")
        runValidation(recordHistory = false)
    }

    fun selectSection(section: NavSection) {
        _state.update { it.copy(activeSection = section, showDashboard = false) }
    }

    fun openDashboard() {
        _state.update { it.copy(showDashboard = true) }
    }

    private fun log(msg: String) {
        _state.update { it.copy(diagnosticLogs = (listOf(msg) + it.diagnosticLogs).take(80), statusBanner = msg) }
    }

    fun selectProject(project: AdieProject) {
        val files = storage.listProjectFiles(project)
        val firstFile = files.firstOrNull { it.endsWith("MainActivity.kt") } ?: files.firstOrNull().orEmpty()
        _state.update {
            it.copy(
                activeProject = project,
                projectFiles = files,
                selectedFilePath = firstFile,
                editorContent = if (firstFile.isNotEmpty()) storage.readFile(project, firstFile) else "",
                selectedScreenId = project.screens.firstOrNull()?.id.orEmpty()
            )
        }
        runValidation(recordHistory = false)
        log("Opened project ${project.config.appName}")
    }

    fun createProject(name: String, template: ProjectTemplate) {
        val created = storage.createProject(name, template)
        _state.update { it.copy(projects = storage.loadAllProjects()) }
        selectProject(created)
    }

    fun duplicateActiveProject() {
        val active = _state.value.activeProject ?: return
        val copy = storage.duplicateProject(active)
        _state.update { it.copy(projects = storage.loadAllProjects()) }
        selectProject(copy)
    }

    fun renameActiveProject(newName: String) {
        val active = _state.value.activeProject ?: return
        val renamed = storage.renameProject(active, newName)
        _state.update { it.copy(projects = storage.loadAllProjects()) }
        selectProject(renamed)
    }

    fun deleteProject(project: AdieProject) {
        storage.deleteProject(project)
        val remaining = storage.ensureDefaultProject()
        _state.update { it.copy(projects = remaining) }
        selectProject(remaining.first())
    }

    fun importZip(uri: Uri, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                val imported = storage.importProjectZip(stream, name)
                _state.update { it.copy(projects = storage.loadAllProjects()) }
                selectProject(imported)
            }
        }
    }

    fun exportActiveProjectZip(): File? {
        val active = _state.value.activeProject ?: return null
        val outDir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
        val zip = storage.exportProjectZip(active, File(outDir, "${active.config.appName}.zip"))
        log("Exported ${zip.name} (${zip.length()} bytes)")
        return zip
    }

    fun selectFile(path: String) {
        val active = _state.value.activeProject ?: return
        _state.update {
            it.copy(selectedFilePath = path, editorContent = storage.readFile(active, path))
        }
    }

    fun updateEditorContent(text: String) {
        _state.update { it.copy(editorContent = text) }
    }

    fun saveCurrentFile() {
        val active = _state.value.activeProject ?: return
        val path = _state.value.selectedFilePath
        if (path.isBlank()) return
        storage.writeFile(active, path, _state.value.editorContent)
        runValidation(recordHistory = false)
        log("Saved $path")
    }

    fun selectScreen(id: String) {
        _state.update { it.copy(selectedScreenId = id) }
    }

    fun addScreen(name: String) {
        val active = _state.value.activeProject ?: return
        val clean = name.trim().replace(Regex("[^A-Za-z0-9_]"), "").ifEmpty { "Screen${active.screens.size + 1}" }
        val screen = UiScreenSpec(name = clean, components = listOf(UiComponentSpec(kind = ComponentKind.TEXT, label = clean)))
        updateActiveProject(active.copy(screens = active.screens + screen))
        _state.update { it.copy(selectedScreenId = screen.id) }
    }

    fun deleteScreen(screenId: String) {
        val active = _state.value.activeProject ?: return
        if (active.screens.size <= 1) {
            log("Cannot delete the only screen.")
            return
        }
        val filtered = active.screens.filterNot { it.id == screenId }
        updateActiveProject(active.copy(screens = filtered))
        _state.update { it.copy(selectedScreenId = filtered.first().id) }
    }

    fun addComponent(kind: ComponentKind, label: String) {
        val active = _state.value.activeProject ?: return
        val screenId = _state.value.selectedScreenId
        val comp = UiComponentSpec(kind = kind, label = label.ifBlank { kind.label })
        val screens = active.screens.map { s ->
            if (s.id == screenId) s.copy(components = s.components + comp) else s
        }
        updateActiveProject(active.copy(screens = screens))
    }

    fun updateComponent(screenId: String, updatedComp: UiComponentSpec) {
        val active = _state.value.activeProject ?: return
        val screens = active.screens.map { s ->
            if (s.id == screenId) s.copy(components = s.components.map { if (it.id == updatedComp.id) updatedComp else it }) else s
        }
        val updatedProj = active.copy(screens = screens)
        val saved = storage.saveProjectMetadataAndSyncCode(updatedProj, overwriteMainActivity = true)
        selectProject(saved)
    }

    fun removeComponent(screenId: String, compId: String) {
        val active = _state.value.activeProject ?: return
        val screens = active.screens.map { s ->
            if (s.id == screenId) s.copy(components = s.components.filterNot { it.id == compId }) else s
        }
        updateActiveProject(active.copy(screens = screens))
    }

    fun updateConfig(newConfig: AppConfig) {
        val active = _state.value.activeProject ?: return
        updateActiveProject(active.copy(config = newConfig))
    }

    private fun updateActiveProject(project: AdieProject) {
        val saved = storage.saveProjectMetadataAndSyncCode(project)
        val files = storage.listProjectFiles(saved)
        val currentFile = _state.value.selectedFilePath
        _state.update {
            it.copy(
                activeProject = saved,
                projects = storage.loadAllProjects(),
                projectFiles = files,
                editorContent = if (currentFile.isNotEmpty()) storage.readFile(saved, currentFile) else it.editorContent
            )
        }
        runValidation(recordHistory = false)
    }

    fun sendAiPrompt(prompt: String) {
        val active = _state.value.activeProject ?: return
        val mainFile = _state.value.projectFiles.firstOrNull { it.endsWith("MainActivity.kt") }.orEmpty()
        val prevCode = if (mainFile.isNotEmpty()) storage.readFile(active, mainFile) else ""

        _state.update {
            it.copy(
                chatMessages = it.chatMessages + ChatEntry(role = "USER", text = prompt),
                isBusy = true
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val s = _state.value.settings
            val reply: String
            if (!s.offlineAiOnly && s.aiApiKey.isNotBlank()) {
                val res = net.callOnlineAi(
                    s,
                    "You are Android Adie, an expert Kotlin, Jetpack Compose, and Android NDK C++ assistant. Never output stub onClick={} blocks.",
                    "Project: ${active.config.appName} (${active.config.packageName}). Request: $prompt"
                )
                reply = res.getOrElse { "Online AI fallback (${it.message}):\n" + runOfflineAi(active, prompt) }
            } else {
                reply = runOfflineAi(active, prompt)
            }

            if (mainFile.isNotEmpty()) {
                _state.update {
                    it.copy(
                        aiUndoStack = it.aiUndoStack + prevCode,
                        aiRedoStack = emptyList()
                    )
                }
            }
            _state.update {
                it.copy(
                    chatMessages = it.chatMessages + ChatEntry(role = "AI", text = reply),
                    isBusy = false
                )
            }
        }
    }

    private fun runOfflineAi(project: AdieProject, prompt: String): String {
        val lower = prompt.lowercase()
        return when {
            lower.contains("fix") || lower.contains("repair") -> {
                val fixed = validator.autoRepair(project)
                _state.update { it.copy(activeProject = fixed) }
                runValidation(recordHistory = false)
                "Offline Auto-Repair applied: verified permissions, Home Screen, package name, and repaired empty button handlers."
            }
            lower.contains("login") || lower.contains("screen") -> {
                val newScreen = UiScreenSpec(
                    name = "GeneratedScreen",
                    components = listOf(
                        UiComponentSpec(kind = ComponentKind.TEXT, label = "Generated Screen"),
                        UiComponentSpec(kind = ComponentKind.TEXT_FIELD, label = "Input Field"),
                        UiComponentSpec(kind = ComponentKind.BUTTON, label = "Submit", actionType = ButtonActionType.SAVE_RECORD, actionTarget = "Submitted via AI")
                    )
                )
                updateActiveProject(project.copy(screens = project.screens + newScreen))
                "Generated functional 'GeneratedScreen' with TextField and SQLite-wired Submit button into your project."
            }
            else -> {
                val issues = validator.validate(project)
                "Offline Diagnostics (${issues.size} findings):\n" +
                    (if (issues.isEmpty()) "All 17 static checks passed cleanly." else issues.joinToString("\n") { "- [${it.severity}] ${it.source}: ${it.message}" })
            }
        }
    }

    fun undoAiChange() {
        val active = _state.value.activeProject ?: return
        val mainFile = _state.value.projectFiles.firstOrNull { it.endsWith("MainActivity.kt") } ?: return
        val stack = _state.value.aiUndoStack
        if (stack.isEmpty()) return
        val current = storage.readFile(active, mainFile)
        val previous = stack.last()
        storage.writeFile(active, mainFile, previous)
        _state.update {
            it.copy(
                aiUndoStack = stack.dropLast(1),
                aiRedoStack = it.aiRedoStack + current,
                editorContent = if (it.selectedFilePath == mainFile) previous else it.editorContent
            )
        }
        log("Undid AI change on $mainFile")
    }

    fun redoAiChange() {
        val active = _state.value.activeProject ?: return
        val mainFile = _state.value.projectFiles.firstOrNull { it.endsWith("MainActivity.kt") } ?: return
        val stack = _state.value.aiRedoStack
        if (stack.isEmpty()) return
        val current = storage.readFile(active, mainFile)
        val next = stack.last()
        storage.writeFile(active, mainFile, next)
        _state.update {
            it.copy(
                aiRedoStack = stack.dropLast(1),
                aiUndoStack = it.aiUndoStack + current,
                editorContent = if (it.selectedFilePath == mainFile) next else it.editorContent
            )
        }
        log("Redid AI change on $mainFile")
    }

    fun runValidation(recordHistory: Boolean = true): Boolean {
        val active = _state.value.activeProject ?: return false
        val start = System.currentTimeMillis()
        val issues = validator.validate(active)
        val hasErrors = issues.any { it.severity == IssueSeverity.ERROR }
        val checksum = runCatching {
            NativeEngine.computeIntegrityHash(_state.value.projectFiles.joinToString { storage.readFile(active, it) })
        }.getOrDefault("0000000000000000")

        _state.update { it.copy(issues = issues) }
        if (recordHistory) {
            val status = if (hasErrors) "VALIDATION_FAILED" else "VALIDATED"
            db.insertBuildRecord(
                BuildHistoryRecord(
                    projectName = active.config.appName,
                    versionName = active.config.versionName,
                    status = status,
                    durationSec = ((System.currentTimeMillis() - start) / 1000).toInt(),
                    summary = "${issues.count { it.severity == IssueSeverity.ERROR }} errors, ${issues.count { it.severity == IssueSeverity.WARN }} warnings",
                    checksum = checksum,
                    timestamp = System.currentTimeMillis()
                )
            )
            _state.update { it.copy(buildHistory = db.getBuildHistory()) }
        }
        log(if (hasErrors) "Validation blocked: ${issues.count { it.severity == IssueSeverity.ERROR }} error(s)" else "Validation passed (checksum $checksum)")
        return !hasErrors
    }

    fun autoRepairProject() {
        val active = _state.value.activeProject ?: return
        val repaired = validator.autoRepair(active)
        selectProject(repaired)
        log("Auto-repair completed.")
    }

    fun refreshTable(tableName: String) {
        _state.update {
            it.copy(
                dbTables = db.listTables(),
                selectedTable = tableName,
                tableColumns = db.getTableColumns(tableName),
                tableRows = db.getTableRows(tableName)
            )
        }
    }

    fun createTable(name: String, columns: String) {
        runCatching {
            db.createUserTable(name, columns)
            val safe = name.trim().replace(Regex("[^A-Za-z0-9_]"), "")
            refreshTable(safe)
            log("Created SQLite table '$safe'")
        }.onFailure { log("DB Error: ${it.message}") }
    }

    fun insertDbRow(table: String, values: Map<String, String>) {
        runCatching {
            db.insertRow(table, values)
            refreshTable(table)
            log("Inserted record into $table")
        }.onFailure { log("Insert error: ${it.message}") }
    }

    fun deleteDbRow(table: String, rowId: String) {
        db.deleteRow(table, rowId)
        refreshTable(table)
        log("Deleted row #$rowId from $table")
    }

    fun backupDbTable(table: String) {
        val file = db.backupTableToJson(table)
        log("Backed up $table -> ${file.name}")
    }

    fun restoreDbTable(table: String) {
        val count = db.restoreTableFromJson(table)
        refreshTable(table)
        log("Restored $count row(s) into $table")
    }

    fun runApiTest(method: String, url: String, body: String) {
        _state.update { it.copy(isBusy = true, gitHubRun = null, downloadedApk = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = net.executeHttp(method, url, body)
            _state.update { it.copy(apiResponse = res, isBusy = false) }
            log("API $method $url -> HTTP ${res.statusCode} (${res.latencyMs}ms)")
        }
    }

    fun triggerCloudApkBuild(buildType: String = "debug", targetProject: String = "custom-app") {
        val active = _state.value.activeProject
        val selPath = _state.value.selectedFilePath
        if (active != null && selPath.isNotBlank() && _state.value.editorContent.isNotBlank()) {
            storage.writeFile(active, selPath, _state.value.editorContent)
        }
        val ok = runValidation(recordHistory = true)
        if (!ok) {
            selectSection(NavSection.DEBUGGER)
            return
        }
        val s = _state.value.settings
        if (s.githubToken.isBlank()) {
            selectSection(NavSection.APK_BUILDER)
            log("Local validation passed. Add GitHub PAT in Settings to compile & install APK.")
            return
        }
        _state.update { it.copy(isBusy = true, gitHubRun = null, downloadedApk = null) }
        val preferredArtifact = when (targetProject) {
            "android-adie" -> "android-adie-verified-apk"
            "standalone-camera" -> "adie-pro-camera-verified-apk"
            else -> "custom-app-verified-apk"
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (targetProject == "custom-app" && active != null) {
                val filesMap = storage.collectAllTextFiles(active)
                val pushRes = net.pushFolderCommit(s, "custom-app", filesMap, "Build ${active.config.appName} from Android Adie")
                pushRes.onFailure { err ->
                    log("Push failed: ${err.message}")
                    _state.update { it.copy(isBusy = false) }
                    return@launch
                }.onSuccess { msg ->
                    log(msg)
                    kotlinx.coroutines.delay(2500)
                    pollGitHubBuildStatus(preferredArtifact)
                    _state.update { it.copy(isBusy = false) }
                    selectSection(NavSection.APK_BUILDER)
                    return@launch
                }
            }
            val res = net.triggerGitHubBuild(s, buildType, targetProject)
            res.onSuccess { msg ->
                log(msg)
                pollGitHubBuildStatus(preferredArtifact)
            }.onFailure { err ->
                log("GitHub Build Error: ${err.message}")
            }
            _state.update { it.copy(isBusy = false) }
            selectSection(NavSection.APK_BUILDER)
        }
    }

    fun pollGitHubBuildStatus(preferredArtifact: String = "adie-pro-camera-verified-apk") {
        viewModelScope.launch(Dispatchers.IO) {
            val res = net.fetchLatestGitHubRun(_state.value.settings, preferredArtifact)
            res.onSuccess { run ->
                _state.update { it.copy(gitHubRun = run) }
                if (run != null) log("CI Run #${run.runId}: ${run.status} (${run.conclusion})")
            }.onFailure { log("Status poll failed: ${it.message}") }
        }
    }

    fun downloadLatestApkArtifact() {
        val artId = _state.value.gitHubRun?.artifactId ?: return
        _state.update { it.copy(isBusy = true, gitHubRun = null, downloadedApk = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val outDir = File(getApplication<Application>().filesDir, "apks")
            val res = net.downloadArtifactApk(_state.value.settings, artId, outDir)
            res.onSuccess { apk ->
                _state.update { it.copy(downloadedApk = apk, isBusy = false) }
                val active = _state.value.activeProject
                if (active != null) {
                    db.insertBuildRecord(
                        BuildHistoryRecord(
                            projectName = active.config.appName,
                            versionName = active.config.versionName,
                            status = "APK_DOWNLOADED",
                            durationSec = 0,
                            summary = "Artifact ${apk.name} (${apk.length() / 1024} KB)",
                            checksum = NativeEngine.computeIntegrityHash(apk.name + apk.length()),
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    _state.update { it.copy(buildHistory = db.getBuildHistory()) }
                }
                log("Downloaded verified APK: ${apk.name}")
            }.onFailure { err ->
                _state.update { it.copy(isBusy = false) }
                log("Download failed: ${err.message}")
            }
        }
    }

    fun saveSettings(newSettings: AdieSettings) {
        prefs.edit()
            .putString("gh_owner", newSettings.githubOwner)
            .putString("gh_repo", newSettings.githubRepo)
            .putString("gh_branch", newSettings.githubBranch)
            .putString("gh_token", newSettings.githubToken)
            .putString("ai_url", newSettings.aiBaseUrl)
            .putString("ai_model", newSettings.aiModel)
            .putString("ai_key", newSettings.aiApiKey)
            .putBoolean("offline_ai", newSettings.offlineAiOnly)
            .putBoolean("dark_theme", newSettings.darkTheme)
            .apply()
        _state.update { it.copy(settings = newSettings) }
        log("Settings saved.")
    }

    private fun loadSettings(): AdieSettings = AdieSettings(
        githubOwner = prefs.getString("gh_owner", "lunageralddlsjbc-prog") ?: "lunageralddlsjbc-prog",
        githubRepo = prefs.getString("gh_repo", "Android-Adie") ?: "Android-Adie",
        githubBranch = prefs.getString("gh_branch", "main") ?: "main",
        githubToken = prefs.getString("gh_token", "") ?: "",
        aiBaseUrl = prefs.getString("ai_url", "https://api.openai.com/v1/chat/completions") ?: "https://api.openai.com/v1/chat/completions",
        aiModel = prefs.getString("ai_model", "gpt-4o-mini") ?: "gpt-4o-mini",
        aiApiKey = prefs.getString("ai_key", "") ?: "",
        offlineAiOnly = prefs.getBoolean("offline_ai", false),
        darkTheme = prefs.getBoolean("dark_theme", true)
    )
}
