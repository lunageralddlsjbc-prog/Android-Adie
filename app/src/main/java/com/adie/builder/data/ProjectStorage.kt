package com.adie.builder.data

import android.content.Context
import com.adie.builder.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectStorage(private val context: Context) {

    private val projectsRoot = File(context.filesDir, "projects").apply { mkdirs() }

    fun ensureDefaultProject(): List<AdieProject> {
        val existing = loadAllProjects()
        if (existing.isNotEmpty()) return existing
        val starter = createProject("AdieStarterApp", ProjectTemplate.COMPOSE_NDK)
        return listOf(starter)
    }

    fun loadAllProjects(): List<AdieProject> {
        val dirs = projectsRoot.listFiles { f -> f.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val meta = File(dir, "adie_project.json")
            if (meta.exists()) runCatching { decodeProject(meta.readText()) }.getOrNull() else null
        }.sortedByDescending { it.updatedAt }
    }

    fun createProject(name: String, template: ProjectTemplate): AdieProject {
        val cleanName = name.trim().replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "AdieApp" }
        val pkg = "com.adie.${cleanName.lowercase().replace("-", "")}"
        val id = UUID.randomUUID().toString().take(8)
        val folderName = "${cleanName}_$id"

        val homeScreen = UiScreenSpec(
            name = "HomeScreen",
            isHome = true,
            components = listOf(
                UiComponentSpec(kind = ComponentKind.TEXT, label = "$cleanName Workspace", fontSizeSp = 20),
                UiComponentSpec(kind = ComponentKind.CARD, label = "NDK + Jetpack Compose Active"),
                UiComponentSpec(
                    kind = ComponentKind.BUTTON,
                    label = "Execute Primary Action",
                    actionType = ButtonActionType.SHOW_DIALOG,
                    actionTarget = "Executed from $cleanName"
                )
            )
        )
        val project = AdieProject(
            id = id,
            folderName = folderName,
            template = template,
            config = AppConfig(appName = cleanName, packageName = pkg),
            screens = listOf(homeScreen)
        )
        writeFullProjectFiles(project, overwriteMainActivity = true)
        return project
    }

    fun saveProjectMetadataAndSyncCode(project: AdieProject, overwriteMainActivity: Boolean = false): AdieProject {
        val updated = project.copy(updatedAt = System.currentTimeMillis())
        writeFullProjectFiles(updated, overwriteMainActivity = overwriteMainActivity)
        return updated
    }

    fun duplicateProject(source: AdieProject): AdieProject {
        val newId = UUID.randomUUID().toString().take(8)
        val newName = "${source.config.appName}Copy"
        val copy = source.copy(
            id = newId,
            folderName = "${newName}_$newId",
            config = source.config.copy(appName = newName),
            updatedAt = System.currentTimeMillis()
        )
        writeFullProjectFiles(copy, overwriteMainActivity = true)
        return copy
    }

    fun renameProject(project: AdieProject, newName: String): AdieProject {
        val clean = newName.trim().ifEmpty { project.config.appName }
        val updated = project.copy(
            config = project.config.copy(appName = clean),
            updatedAt = System.currentTimeMillis()
        )
        saveProjectMetadataAndSyncCode(updated, overwriteMainActivity = false)
        return updated
    }

    fun deleteProject(project: AdieProject) {
        File(projectsRoot, project.folderName).deleteRecursively()
    }

    fun listProjectFiles(project: AdieProject): List<String> {
        val root = File(projectsRoot, project.folderName)
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.name != "adie_project.json" }
            .map { it.relativeTo(root).path }
            .sorted()
            .toList()
    }

    fun readFile(project: AdieProject, relativePath: String): String {
        val file = File(File(projectsRoot, project.folderName), relativePath)
        return if (file.exists()) file.readText() else ""
    }

    fun writeFile(project: AdieProject, relativePath: String, content: String) {
        val file = File(File(projectsRoot, project.folderName), relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    fun collectAllTextFiles(project: AdieProject): Map<String, String> {
        writeFullProjectFiles(project, overwriteMainActivity = false)
        return listProjectFiles(project).associateWith { rel -> readFile(project, rel) }
    }

    fun exportProjectZip(project: AdieProject, outFile: File): File {
        writeFullProjectFiles(project, overwriteMainActivity = false)
        val root = File(projectsRoot, project.folderName)
        ZipOutputStream(outFile.outputStream().buffered()).use { zos ->
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(root).path
                zos.putNextEntry(ZipEntry(rel))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        return outFile
    }

    fun importProjectZip(input: InputStream, archiveName: String): AdieProject {
        val id = UUID.randomUUID().toString().take(8)
        val clean = archiveName.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9_-]"), "").ifEmpty { "ImportedApp" }
        val folder = "${clean}_$id"
        val targetDir = File(projectsRoot, folder).apply { mkdirs() }

        ZipInputStream(input.buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(targetDir, entry.name)
                if (out.canonicalPath.startsWith(targetDir.canonicalPath)) {
                    if (entry.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zis.copyTo(it) }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val meta = File(targetDir, "adie_project.json")
        if (meta.exists()) {
            val loaded = decodeProject(meta.readText()).copy(id = id, folderName = folder, updatedAt = System.currentTimeMillis())
            meta.writeText(encodeProject(loaded))
            return loaded
        }
        val fallback = AdieProject(
            id = id,
            folderName = folder,
            template = ProjectTemplate.MATERIAL_APP,
            config = AppConfig(appName = clean, packageName = "com.adie.${clean.lowercase()}"),
            screens = listOf(UiScreenSpec(name = "HomeScreen", isHome = true))
        )
        meta.writeText(encodeProject(fallback))
        return fallback
    }

    private fun writeFullProjectFiles(project: AdieProject, overwriteMainActivity: Boolean) {
        val root = File(projectsRoot, project.folderName).apply { mkdirs() }
        File(root, "adie_project.json").writeText(encodeProject(project))

        val pkgPath = project.config.packageName.replace(".", "/")
        val permsXml = project.config.permissions.joinToString("\n") {
            """    <uses-permission android:name="$it" />"""
        }

        writeFile(project, "settings.gradle.kts", """
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "${project.config.appName}"
include(":app")
        """.trimIndent())

        writeFile(project, "gradle.properties", """
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
        """.trimIndent())

        writeFile(project, "build.gradle.kts", """
plugins {
    id("com.android.application") version "8.9.2" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}
        """.trimIndent())

        writeFile(project, "app/build.gradle.kts", """
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "${project.config.packageName}"
    compileSdk = ${project.config.compileSdk}

    defaultConfig {
        applicationId = "${project.config.packageName}"
        minSdk = ${project.config.minSdk}
        targetSdk = ${project.config.targetSdk}
        versionCode = ${project.config.versionCode}
        versionName = "${project.config.versionName}"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}
        """.trimIndent())

        writeFile(project, "app/src/main/AndroidManifest.xml", """
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
$permsXml
    <application
        android:label="@string/app_name"
        android:allowBackup="true">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
        """.trimIndent())

        writeFile(project, "app/src/main/res/values/strings.xml", """
<resources>
    <string name="app_name">${project.config.appName}</string>
</resources>
        """.trimIndent())

        val mainPath = "app/src/main/java/$pkgPath/MainActivity.kt"
        val mainFile = File(root, mainPath)
        if (overwriteMainActivity || !mainFile.exists()) {
            val code = if (project.template == ProjectTemplate.PHOTO_ENHANCER) {
                runCatching {
                    context.assets.open("templates/PhotoEnhancerMainActivity.kt.template")
                        .bufferedReader().readText()
                        .replace("__PACKAGE__", project.config.packageName)
                }.getOrElse { generateComposeMainActivity(project) }
            } else {
                generateComposeMainActivity(project)
            }
            writeFile(project, mainPath, code)
        }

        if (project.template == ProjectTemplate.COMPOSE_NDK) {
            writeFile(project, "app/src/main/cpp/CMakeLists.txt", """
cmake_minimum_required(VERSION 3.22.1)
project("${project.config.appName.lowercase()}_native")
add_library(native_core SHARED native-lib.cpp)
find_library(log-lib log)
target_link_libraries(native_core ${'$'}{log-lib})
            """.trimIndent())

            writeFile(project, "app/src/main/cpp/native-lib.cpp", """
#include <jni.h>
#include <string>

extern "C" JNIEXPORT jstring JNICALL
Java_${project.config.packageName.replace(".", "_")}_MainActivity_nativeBanner(JNIEnv* env, jobject) {
    std::string msg = "NDK C++17 Active for ${project.config.appName}";
    return env->NewStringUTF(msg.c_str());
}
            """.trimIndent())
        }
    }

    fun generateComposeMainActivity(project: AdieProject): String {
        val home = project.screens.firstOrNull { it.isHome } ?: project.screens.firstOrNull()
        val bodyLines = StringBuilder()
        home?.components?.forEach { comp ->
            when (comp.kind) {
                ComponentKind.TEXT -> bodyLines.append("            Text(\"${comp.label.replace("\"", "'")}\")\n")
                ComponentKind.BUTTON -> {
                    val actionCode = when (comp.actionType) {
                        ButtonActionType.NONE -> "/* NO ACTION */"
                        ButtonActionType.OPEN_SCREEN -> "currentScreen = \"${comp.actionTarget}\""
                        ButtonActionType.SHOW_DIALOG -> "dialogMessage = \"${comp.actionTarget.replace("\"", "'")}\""
                        ButtonActionType.OPEN_URL -> "dialogMessage = \"Opening ${comp.actionTarget}\""
                        ButtonActionType.SAVE_RECORD -> "dialogMessage = \"Saved record: ${comp.actionTarget}\""
                        ButtonActionType.CALL_API -> "dialogMessage = \"Triggered API: ${comp.actionTarget}\""
                    }
                    bodyLines.append("""
            Button(onClick = { $actionCode }) {
                Text("${comp.label.replace("\"", "'")}")
            }
                    """.trimEnd() + "\n")
                }
                ComponentKind.TEXT_FIELD -> bodyLines.append("            OutlinedTextField(value = inputState, onValueChange = { inputState = it }, label = { Text(\"${comp.label}\") })\n")
                ComponentKind.CARD -> bodyLines.append("            Card { Text(\"${comp.label}\", modifier = Modifier.padding(12.dp)) }\n")
                ComponentKind.SWITCH -> bodyLines.append("            Switch(checked = switchState, onCheckedChange = { switchState = it })\n")
                ComponentKind.SLIDER -> bodyLines.append("            Slider(value = sliderState, onValueChange = { sliderState = it })\n")
                ComponentKind.PROGRESS_BAR -> bodyLines.append("            LinearProgressIndicator(progress = { 0.7f })\n")
            }
        }

        return """
package ${project.config.packageName}

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                GeneratedAppRoot()
            }
        }
    }
}

@Composable
fun GeneratedAppRoot() {
    var currentScreen by remember { mutableStateOf("${home?.name ?: "HomeScreen"}") }
    var inputState by remember { mutableStateOf("") }
    var switchState by remember { mutableStateOf(true) }
    var sliderState by remember { mutableFloatStateOf(0.5f) }
    var dialogMessage by remember { mutableStateOf<String?>(null) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("${project.config.appName} - " + currentScreen)
$bodyLines
        }
    }
    if (dialogMessage != null) {
        AlertDialog(
            onDismissRequest = { dialogMessage = null },
            confirmButton = { TextButton(onClick = { dialogMessage = null }) { Text("OK") } },
            title = { Text("${project.config.appName}") },
            text = { Text(dialogMessage ?: "") }
        )
    }
}
        """.trimIndent()
    }

    private fun encodeProject(p: AdieProject): String {
        val root = JSONObject()
        root.put("id", p.id)
        root.put("folderName", p.folderName)
        root.put("template", p.template.name)
        root.put("updatedAt", p.updatedAt)

        val cfg = JSONObject().apply {
            put("appName", p.config.appName)
            put("packageName", p.config.packageName)
            put("versionName", p.config.versionName)
            put("versionCode", p.config.versionCode)
            put("minSdk", p.config.minSdk)
            put("targetSdk", p.config.targetSdk)
            put("compileSdk", p.config.compileSdk)
            put("author", p.config.author)
            put("description", p.config.description)
            put("themeMode", p.config.themeMode)
            put("permissions", JSONArray(p.config.permissions))
        }
        root.put("config", cfg)

        val screensArr = JSONArray()
        p.screens.forEach { s ->
            val sObj = JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("isHome", s.isHome)
            }
            val compsArr = JSONArray()
            s.components.forEach { c ->
                compsArr.put(JSONObject().apply {
                    put("id", c.id)
                    put("kind", c.kind.name)
                    put("label", c.label)
                    put("bgColorHex", c.bgColorHex)
                    put("textColorHex", c.textColorHex)
                    put("fontSizeSp", c.fontSizeSp)
                    put("paddingDp", c.paddingDp)
                    put("cornerRadiusDp", c.cornerRadiusDp)
                    put("actionType", c.actionType.name)
                    put("actionTarget", c.actionTarget)
                })
            }
            sObj.put("components", compsArr)
            screensArr.put(sObj)
        }
        root.put("screens", screensArr)
        return root.toString(2)
    }

    private fun decodeProject(raw: String): AdieProject {
        val obj = JSONObject(raw)
        val cfgObj = obj.getJSONObject("config")
        val permsJson = cfgObj.optJSONArray("permissions") ?: JSONArray()
        val perms = (0 until permsJson.length()).map { permsJson.getString(it) }

        val config = AppConfig(
            appName = cfgObj.getString("appName"),
            packageName = cfgObj.getString("packageName"),
            versionName = cfgObj.optString("versionName", "1.0.0"),
            versionCode = cfgObj.optInt("versionCode", 1),
            minSdk = cfgObj.optInt("minSdk", 26),
            targetSdk = cfgObj.optInt("targetSdk", 35),
            compileSdk = cfgObj.optInt("compileSdk", 35),
            author = cfgObj.optString("author", "lunageralddlsjbc-prog"),
            description = cfgObj.optString("description", ""),
            themeMode = cfgObj.optString("themeMode", "Dark"),
            permissions = perms
        )

        val screensArr = obj.getJSONArray("screens")
        val screens = (0 until screensArr.length()).map { idx ->
            val sObj = screensArr.getJSONObject(idx)
            val compsArr = sObj.getJSONArray("components")
            val comps = (0 until compsArr.length()).map { cIdx ->
                val c = compsArr.getJSONObject(cIdx)
                UiComponentSpec(
                    id = c.getString("id"),
                    kind = ComponentKind.valueOf(c.getString("kind")),
                    label = c.getString("label"),
                    bgColorHex = c.optString("bgColorHex", "#1B2432"),
                    textColorHex = c.optString("textColorHex", "#E2E8F0"),
                    fontSizeSp = c.optInt("fontSizeSp", 15),
                    paddingDp = c.optInt("paddingDp", 12),
                    cornerRadiusDp = c.optInt("cornerRadiusDp", 8),
                    actionType = ButtonActionType.valueOf(c.optString("actionType", "NONE")),
                    actionTarget = c.optString("actionTarget", "")
                )
            }
            UiScreenSpec(
                id = sObj.getString("id"),
                name = sObj.getString("name"),
                isHome = sObj.optBoolean("isHome", false),
                components = comps
            )
        }

        return AdieProject(
            id = obj.getString("id"),
            folderName = obj.getString("folderName"),
            template = ProjectTemplate.valueOf(obj.optString("template", "COMPOSE_NDK")),
            config = config,
            screens = screens,
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }
}
