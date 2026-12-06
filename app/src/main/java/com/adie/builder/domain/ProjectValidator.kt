package com.adie.builder.domain

import com.adie.builder.data.ProjectStorage
import com.adie.builder.model.*
import com.adie.builder.nativebridge.NativeEngine

class ProjectValidator(private val storage: ProjectStorage) {

    fun validate(project: AdieProject): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        val files = storage.listProjectFiles(project)

        val required = listOf(
            "settings.gradle.kts",
            "build.gradle.kts",
            "app/build.gradle.kts",
            "app/src/main/AndroidManifest.xml",
            "app/src/main/res/values/strings.xml"
        )
        required.forEach { req ->
            if (!files.contains(req)) {
                issues.add(ValidationIssue(IssueSeverity.ERROR, req, "Missing required project file.", autoFixable = true))
            }
        }

        val pkgRegex = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")
        if (!pkgRegex.matches(project.config.packageName)) {
            issues.add(ValidationIssue(IssueSeverity.ERROR, "AppConfig", "Invalid Android package name: ${project.config.packageName}", autoFixable = true))
        }
        if (project.config.minSdk > project.config.targetSdk) {
            issues.add(ValidationIssue(IssueSeverity.ERROR, "AppConfig", "minSdk (${project.config.minSdk}) cannot exceed targetSdk (${project.config.targetSdk}).", autoFixable = true))
        }
        if (project.screens.none { it.isHome }) {
            issues.add(ValidationIssue(IssueSeverity.ERROR, "Navigation", "No Home Screen designated.", autoFixable = true))
        }

        val screenNames = project.screens.map { it.name }.toSet()
        project.screens.forEach { screen ->
            screen.components.forEach { comp ->
                if (comp.kind == ComponentKind.BUTTON && comp.actionType == ButtonActionType.NONE) {
                    issues.add(ValidationIssue(IssueSeverity.ERROR, "UI:${screen.name}", "Button '${comp.label}' has no click action.", autoFixable = true))
                }
                if (comp.kind == ComponentKind.BUTTON && comp.actionType == ButtonActionType.OPEN_SCREEN && !screenNames.contains(comp.actionTarget)) {
                    issues.add(ValidationIssue(IssueSeverity.ERROR, "UI:${screen.name}", "Button '${comp.label}' targets missing screen '${comp.actionTarget}'.", autoFixable = true))
                }
            }
        }

        val manifestText = storage.readFile(project, "app/src/main/AndroidManifest.xml")
        var usesNetwork = false
        files.filter { it.endsWith(".kt") || it.endsWith(".cpp") || it.endsWith(".xml") || it.endsWith(".kts") }
            .forEach { path ->
                val content = storage.readFile(project, path)
                if (content.contains("HttpURLConnection") || content.contains("CALL_API")) usesNetwork = true
                val nativeResult = NativeEngine.scanCodeIssues(content, path)
                nativeResult.lines().filter { it.isNotBlank() }.forEach { line ->
                    val parts = line.split("|", limit = 3)
                    if (parts.size == 3) {
                        val sev = runCatching { IssueSeverity.valueOf(parts[0]) }.getOrDefault(IssueSeverity.INFO)
                        issues.add(ValidationIssue(sev, parts[1], parts[2], autoFixable = parts[2].contains("onClick")))
                    }
                }
            }

        if (usesNetwork && !manifestText.contains("android.permission.INTERNET")) {
            issues.add(ValidationIssue(IssueSeverity.ERROR, "AndroidManifest.xml", "Network calls found without INTERNET permission.", autoFixable = true))
        }
        return issues
    }

    fun autoRepair(project: AdieProject): AdieProject {
        val safePkg = if (Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$").matches(project.config.packageName)) {
            project.config.packageName
        } else {
            "com.adie.generated.app"
        }
        val fixedPerms = project.config.permissions.toMutableSet().apply { add("android.permission.INTERNET") }.toList()
        val fixedScreens = project.screens.mapIndexed { idx, s ->
            val fixedComps = s.components.map { c ->
                if (c.kind == ComponentKind.BUTTON && (c.actionType == ButtonActionType.NONE || (c.actionType == ButtonActionType.OPEN_SCREEN && project.screens.none { it.name == c.actionTarget }))) {
                    c.copy(actionType = ButtonActionType.SHOW_DIALOG, actionTarget = "Executed ${c.label}")
                } else c
            }
            s.copy(isHome = if (project.screens.none { it.isHome }) idx == 0 else s.isHome, components = fixedComps)
        }.ifEmpty {
            listOf(UiScreenSpec(name = "HomeScreen", isHome = true))
        }

        val repaired = project.copy(
            config = project.config.copy(
                packageName = safePkg,
                minSdk = minOf(project.config.minSdk, project.config.targetSdk),
                permissions = fixedPerms
            ),
            screens = fixedScreens
        )
        return storage.saveProjectMetadataAndSyncCode(repaired)
    }
}
