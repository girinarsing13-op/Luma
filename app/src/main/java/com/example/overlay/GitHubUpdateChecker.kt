package com.example.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object NoRepoConfigured : UpdateCheckState
    data class UpToDate(val currentVersion: String, val latestTag: String, val htmlUrl: String) : UpdateCheckState
    data class UpdateAvailable(val currentVersion: String, val release: GitHubReleaseInfo) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

/**
 * Checks GitHub Releases API (https://api.github.com/repos/<owner>/<repo>/releases/latest)
 * for newer Nova Island versions. Never downloads or executes code internally — opens the
 * official release/APK page in the user's browser via ACTION_VIEW.
 */
object GitHubUpdateChecker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repoRegex = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")

    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    fun sanitizeRepo(input: String): String {
        return input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .trim('/')
    }

    fun isValidRepo(repo: String): Boolean = repoRegex.matches(sanitizeRepo(repo))

    fun checkNow(rawRepo: String) {
        val repo = sanitizeRepo(rawRepo)
        if (repo.isEmpty()) {
            _state.value = UpdateCheckState.NoRepoConfigured
            return
        }
        if (!repoRegex.matches(repo)) {
            _state.value = UpdateCheckState.Error("Enter repository as owner/repo (for example: yourname/luma).")
            return
        }

        _state.value = UpdateCheckState.Checking
        scope.launch {
            _state.value = fetchLatestRelease(repo)
        }
    }

    fun openReleaseUrl(context: Context, url: String): Boolean {
        val uri = try {
            val parsed = Uri.parse(url)
            if (parsed.scheme != "https") return false
            parsed
        } catch (_: Throwable) {
            return false
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun fetchLatestRelease(repo: String): UpdateCheckState {
        val urlStr = "https://api.github.com/repos/$repo/releases/latest"
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "LUMA/${BuildConfig.VERSION_NAME} (Android)")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code == 404) {
                    return UpdateCheckState.Error("No published GitHub release found for $repo.")
                }
                if (code !in 200..299) {
                    return UpdateCheckState.Error("GitHub returned HTTP $code.")
                }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "").trim()
                val title = json.optString("name", "").trim().ifBlank { tag }
                val notes = json.optString("body", "").trim()
                val htmlUrl = json.optString("html_url", "https://github.com/$repo/releases").trim()
                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "").takeIf { it.startsWith("https://") }
                            break
                        }
                    }
                }
                val current = BuildConfig.VERSION_NAME
                if (tag.isEmpty() || parseSemVer(tag) == null) {
                    return UpdateCheckState.Error("Release response had no valid version tag.")
                }
                if (isNewerVersion(latestTag = tag, currentVersion = current)) {
                    UpdateCheckState.UpdateAvailable(
                        currentVersion = current,
                        release = GitHubReleaseInfo(
                            tagName = tag,
                            title = title,
                            notes = notes,
                            htmlUrl = htmlUrl,
                            apkDownloadUrl = apkUrl
                        )
                    )
                } else {
                    UpdateCheckState.UpToDate(
                        currentVersion = current,
                        latestTag = tag,
                        htmlUrl = htmlUrl
                    )
                }
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            UpdateCheckState.Error(t.message ?: "Could not reach GitHub.")
        }
    }

    internal fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latest = parseSemVer(latestTag) ?: return false
        val cur = parseSemVer(currentVersion) ?: return false
        val maxLen = maxOf(latest.size, cur.size)
        for (i in 0 until maxLen) {
            val l = latest.getOrElse(i) { 0 }
            val c = cur.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    internal fun parseSemVer(v: String): List<Int>? {
        val cleaned = v.trim().removePrefix("v").removePrefix("V").substringBefore("-").substringBefore("+")
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(".")
        if (parts.isEmpty() || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }
}
