package com.adie.builder.data

import com.adie.builder.model.AdieSettings
import com.adie.builder.model.ApiResponseResult
import com.adie.builder.model.GitHubRunInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class NetworkAndGitHubClient {

    fun executeHttp(
        method: String,
        urlString: String,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 15000
    ): ApiResponseResult {
        val start = System.currentTimeMillis()
        return try {
            val conn = (URL(urlString.trim()).openConnection() as HttpURLConnection).apply {
                requestMethod = method.uppercase()
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (method.uppercase() in listOf("POST", "PUT", "PATCH") && body.isNotEmpty()) {
                    doOutput = true
                    if (!headers.keys.any { it.equals("Content-Type", true) }) {
                        setRequestProperty("Content-Type", "application/json")
                    }
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.readText() ?: ""
            ApiResponseResult(code, System.currentTimeMillis() - start, text)
        } catch (e: Exception) {
            ApiResponseResult(0, System.currentTimeMillis() - start, "", e.message ?: "Network error")
        }
    }

    fun pushFolderCommit(
        settings: AdieSettings,
        targetFolder: String,
        files: Map<String, String>,
        commitMessage: String
    ): Result<String> {
        if (settings.githubToken.isBlank()) {
            return Result.failure(IllegalStateException("GitHub PAT required in Settings to push edited project."))
        }
        val headers = mapOf(
            "Authorization" to "Bearer ${settings.githubToken.trim()}",
            "Accept" to "application/vnd.github+json",
            "X-GitHub-Api-Version" to "2022-11-28"
        )
        val base = "https://api.github.com/repos/${settings.githubOwner}/${settings.githubRepo}"

        val refRes = executeHttp("GET", "$base/git/ref/heads/${settings.githubBranch}", headers = headers)
        if (refRes.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Ref fetch failed (${refRes.statusCode}): ${refRes.body}"))
        }
        val headSha = JSONObject(refRes.body).getJSONObject("object").getString("sha")

        val commitRes = executeHttp("GET", "$base/git/commits/$headSha", headers = headers)
        if (commitRes.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Commit fetch failed (${commitRes.statusCode})"))
        }
        val baseTreeSha = JSONObject(commitRes.body).getJSONObject("tree").getString("sha")

        val treeArr = JSONArray()
        files.forEach { (relPath, content) ->
            treeArr.put(JSONObject().apply {
                put("path", "$targetFolder/$relPath")
                put("mode", "100644")
                put("type", "blob")
                put("content", content)
            })
        }
        val treePayload = JSONObject().apply {
            put("base_tree", baseTreeSha)
            put("tree", treeArr)
        }.toString()

        val treeRes = executeHttp("POST", "$base/git/trees", body = treePayload, headers = headers, timeoutMs = 30000)
        if (treeRes.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Tree create failed (${treeRes.statusCode}): ${treeRes.body}"))
        }
        val newTreeSha = JSONObject(treeRes.body).getString("sha")

        val newCommitPayload = JSONObject().apply {
            put("message", commitMessage)
            put("tree", newTreeSha)
            put("parents", JSONArray().put(headSha))
        }.toString()
        val newCommitRes = executeHttp("POST", "$base/git/commits", body = newCommitPayload, headers = headers)
        if (newCommitRes.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("Commit create failed (${newCommitRes.statusCode}): ${newCommitRes.body}"))
        }
        val newCommitSha = JSONObject(newCommitRes.body).getString("sha")

        val patchPayload = JSONObject().apply { put("sha", newCommitSha) }.toString()
        val patchRes = executeHttp("PATCH", "$base/git/refs/heads/${settings.githubBranch}", body = patchPayload, headers = headers)
        return if (patchRes.statusCode in 200..299) {
            Result.success("Pushed ${files.size} files to $targetFolder/ (commit ${newCommitSha.take(7)})")
        } else {
            Result.failure(IllegalStateException("Branch update failed (${patchRes.statusCode}): ${patchRes.body}"))
        }
    }

    fun triggerGitHubBuild(
        settings: AdieSettings,
        buildType: String,
        targetProject: String = "custom-app"
    ): Result<String> {
        if (settings.githubToken.isBlank()) {
            return Result.failure(IllegalStateException("GitHub Personal Access Token is required in Settings."))
        }
        val url = "https://api.github.com/repos/${settings.githubOwner}/${settings.githubRepo}/actions/workflows/build-apk.yml/dispatches"
        val payload = JSONObject().apply {
            put("ref", settings.githubBranch)
            put("inputs", JSONObject().apply {
                put("build_type", buildType)
                put("target_project", targetProject)
            })
        }.toString()
        val res = executeHttp(
            method = "POST",
            urlString = url,
            body = payload,
            headers = mapOf(
                "Authorization" to "Bearer ${settings.githubToken.trim()}",
                "Accept" to "application/vnd.github+json",
                "X-GitHub-Api-Version" to "2022-11-28"
            )
        )
        return if (res.statusCode == 204 || res.statusCode in 200..299) {
            Result.success("Dispatched CI build for $targetProject (${settings.githubOwner}/${settings.githubRepo}).")
        } else {
            Result.failure(IllegalStateException("HTTP ${res.statusCode}: ${res.error ?: res.body}"))
        }
    }

    fun fetchLatestGitHubRun(
        settings: AdieSettings,
        preferredArtifactName: String = "custom-app-verified-apk"
    ): Result<GitHubRunInfo?> {
        val headers = buildMap {
            put("Accept", "application/vnd.github+json")
            if (settings.githubToken.isNotBlank()) put("Authorization", "Bearer ${settings.githubToken.trim()}")
        }
        val runsRes = executeHttp(
            "GET",
            "https://api.github.com/repos/${settings.githubOwner}/${settings.githubRepo}/actions/runs?per_page=1",
            headers = headers
        )
        if (runsRes.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("HTTP ${runsRes.statusCode}: ${runsRes.error ?: runsRes.body}"))
        }
        val runsArr = JSONObject(runsRes.body).optJSONArray("workflow_runs") ?: JSONArray()
        if (runsArr.length() == 0) return Result.success(null)
        val run = runsArr.getJSONObject(0)
        val runId = run.getLong("id")

        var artifactId: Long? = null
        var artifactName: String? = null
        val artRes = executeHttp(
            "GET",
            "https://api.github.com/repos/${settings.githubOwner}/${settings.githubRepo}/actions/runs/$runId/artifacts",
            headers = headers
        )
        if (artRes.statusCode in 200..299) {
            val arts = JSONObject(artRes.body).optJSONArray("artifacts") ?: JSONArray()
            for (i in 0 until arts.length()) {
                val obj = arts.getJSONObject(i)
                val name = obj.getString("name")
                if (i == 0 || name == preferredArtifactName) {
                    artifactId = obj.getLong("id")
                    artifactName = name
                    if (name == preferredArtifactName) break
                }
            }
        }
        return Result.success(
            GitHubRunInfo(
                runId = runId,
                status = run.optString("status", "unknown"),
                conclusion = run.optString("conclusion", "pending"),
                htmlUrl = run.optString("html_url", ""),
                artifactId = artifactId,
                artifactName = artifactName
            )
        )
    }

    fun downloadArtifactApk(settings: AdieSettings, artifactId: Long, outDir: File): Result<File> {
        if (settings.githubToken.isBlank()) {
            return Result.failure(IllegalStateException("GitHub PAT required to download workflow artifacts."))
        }
        return try {
            outDir.mkdirs()
            val zipUrl = "https://api.github.com/repos/${settings.githubOwner}/${settings.githubRepo}/actions/artifacts/$artifactId/zip"
            val conn = (URL(zipUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                setRequestProperty("Authorization", "Bearer ${settings.githubToken.trim()}")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            if (conn.responseCode !in 200..299) {
                return Result.failure(IllegalStateException("Artifact download failed: HTTP ${conn.responseCode}"))
            }
            var extractedApk: File? = null
            ZipInputStream(conn.inputStream.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".apk")) {
                        val out = File(outDir, File(entry.name).name)
                        out.outputStream().use { zis.copyTo(it) }
                        extractedApk = out
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            extractedApk?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Artifact archive contained no .apk file."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun callOnlineAi(settings: AdieSettings, systemPrompt: String, userPrompt: String): Result<String> {
        if (settings.aiApiKey.isBlank()) {
            return Result.failure(IllegalStateException("AI API Key not configured."))
        }
        val payload = JSONObject().apply {
            put("model", settings.aiModel)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })
        }.toString()
        val res = executeHttp(
            method = "POST",
            urlString = settings.aiBaseUrl,
            body = payload,
            headers = mapOf("Authorization" to "Bearer ${settings.aiApiKey.trim()}"),
            timeoutMs = 30000
        )
        if (res.statusCode !in 200..299) {
            return Result.failure(IllegalStateException("AI HTTP ${res.statusCode}: ${res.error ?: res.body}"))
        }
        val text = JSONObject(res.body)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
        return Result.success(text)
    }
}
