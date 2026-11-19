package com.example.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed class AppUpdateState {
    object Idle : AppUpdateState()
    object Checking : AppUpdateState()
    object RepoNotConfigured : AppUpdateState()
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val latestTag: String? = null
    ) : AppUpdateState()

    data class UpdateAvailable(
        val latestVersionName: String,
        val latestVersionCode: Int?,
        val downloadUrl: String,
        val releaseUrl: String,
        val releaseNotes: String
    ) : AppUpdateState()

    data class Error(val message: String) : AppUpdateState()
}

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String = "",
    @Json(name = "name") val name: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "prerelease") val prerelease: Boolean = false,
    @Json(name = "assets") val assets: List<GitHubAssetDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubAssetDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "browser_download_url") val browserDownloadUrl: String = ""
)

object GitHubUpdateManager {

    private const val PREFS_NAME = "github_update_prefs"
    private const val KEY_GITHUB_REPO = "github_repo_slug"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    fun getConfiguredRepo(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_GITHUB_REPO, null)?.trim().orEmpty()
        if (saved.isNotBlank()) return saved
        return normalizeRepoSlug(BuildConfig.GITHUB_REPO)
    }

    fun saveConfiguredRepo(context: Context, rawInput: String): String {
        val normalized = normalizeRepoSlug(rawInput)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_GITHUB_REPO, normalized).apply()
        return normalized
    }

    /**
     * Normalizes either "owner/repo" or full GitHub URLs into "owner/repo".
     */
    fun normalizeRepoSlug(input: String): String {
        val trimmed = input.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("github.com/")
            .removeSuffix("/")
            .removeSuffix(".git")

        val parts = trimmed.split("/").filter { it.isNotBlank() }
        if (parts.size < 2) return ""
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        val validSegment = Regex("^[A-Za-z0-9._-]+$")
        if (!validSegment.matches(owner) || !validSegment.matches(repo)) return ""
        return "$owner/$repo"
    }

    fun parseRemoteVersionCode(tagName: String, releaseName: String?, body: String?): Int? {
        val combinedText = listOfNotNull(body, releaseName, tagName).joinToString("\n")

        // 1. Explicit "Version Code: 105" or "**Version Code**: 105"
        val explicitCode = Regex("(?i)version\\s*code\\**\\s*[:=]\\s*\\**(\\d+)").find(combinedText)
        if (explicitCode != null) {
            return explicitCode.groupValues[1].toIntOrNull()
        }

        // 2. Legacy workflow tag "debug-apk-build-<run>-<attempt>"
        val legacyRun = Regex("(?i)debug-apk-build-(\\d+)").find(tagName)
        if (legacyRun != null) {
            val run = legacyRun.groupValues[1].toIntOrNull()
            if (run != null && run > 0) return 100 + run
        }

        // 3. Semver-like tag "v1.2.<run>"
        val semverPatch = Regex("^v?\\d+\\.\\d+\\.(\\d+)").find(tagName.trim())
        if (semverPatch != null) {
            val run = semverPatch.groupValues[1].toIntOrNull()
            if (run != null && run > 0) return 100 + run
        }

        // 4. "Build #<run>" or "Run Number: <run>"
        val buildNum = Regex("(?i)(?:build\\s*#|run\\s*number\\**\\s*[:=]\\s*\\**)(\\d+)").find(combinedText)
        if (buildNum != null) {
            val run = buildNum.groupValues[1].toIntOrNull()
            if (run != null && run > 0) return 100 + run
        }

        return null
    }

    fun isRemoteVersionNewer(
        currentVersionCode: Int,
        currentVersionName: String,
        remoteVersionCode: Int?,
        remoteVersionName: String
    ): Boolean {
        if (remoteVersionCode != null) {
            return remoteVersionCode > currentVersionCode
        }
        val currentParts = extractNumericVersionParts(currentVersionName)
        val remoteParts = extractNumericVersionParts(remoteVersionName)
        val maxLen = maxOf(currentParts.size, remoteParts.size)
        for (i in 0 until maxLen) {
            val c = currentParts.getOrElse(i) { 0 }
            val r = remoteParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun extractNumericVersionParts(version: String): List<Int> {
        return Regex("\\d+").findAll(version).mapNotNull { it.value.toIntOrNull() }.toList()
    }

    fun parseLatestReleaseJson(
        jsonBody: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): AppUpdateState {
        return try {
            val adapter = moshi.adapter(GitHubReleaseDto::class.java)
            val release = adapter.fromJson(jsonBody)
                ?: return AppUpdateState.Error("پاسخ نامعتبر از سرور گیتهاب دریافت شد")

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            }
            val downloadUrl = apkAsset?.browserDownloadUrl?.ifBlank { release.htmlUrl } ?: release.htmlUrl
            val remoteVersionCode = parseRemoteVersionCode(release.tagName, release.name, release.body)
            val displayVersion = release.tagName.trim().removePrefix("v").ifBlank {
                release.name?.trim().orEmpty().ifBlank { "جدید" }
            }

            if (isRemoteVersionNewer(currentVersionCode, currentVersionName, remoteVersionCode, displayVersion) &&
                downloadUrl.isNotBlank()
            ) {
                val summaryNotes = release.body.orEmpty()
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("###") }
                    .take(3)
                    .joinToString("\n")

                AppUpdateState.UpdateAvailable(
                    latestVersionName = displayVersion,
                    latestVersionCode = remoteVersionCode,
                    downloadUrl = downloadUrl,
                    releaseUrl = release.htmlUrl,
                    releaseNotes = summaryNotes
                )
            } else {
                AppUpdateState.UpToDate(
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    latestTag = release.tagName.ifBlank { null }
                )
            }
        } catch (e: Exception) {
            AppUpdateState.Error("خطا در پردازش اطلاعات انتشار گیتهاب")
        }
    }

    suspend fun checkLatestRelease(
        repoSlug: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val cleanRepo = normalizeRepoSlug(repoSlug)
        if (cleanRepo.isBlank()) {
            return@withContext AppUpdateState.RepoNotConfigured
        }

        val url = "https://api.github.com/repos/$cleanRepo/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "BankSmsManager-Android/$currentVersionName")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val bodyStr = response.body?.string().orEmpty()
                        parseLatestReleaseJson(bodyStr, currentVersionCode, currentVersionName)
                    }
                    404 -> AppUpdateState.Error("انتشاری (Release) در مخزن $cleanRepo یافت نشد یا مخزن خصوصی است")
                    403 -> AppUpdateState.Error("محدودیت موقت درخواست به گیتهاب؛ کمی بعد دوباره تلاش کنید")
                    else -> AppUpdateState.Error("خطا در اتصال به گیتهاب (کد ${response.code})")
                }
            }
        } catch (e: Exception) {
            AppUpdateState.Error("عدم دسترسی به اینترنت یا گیتهاب")
        }
    }

    fun openDownloadUrl(context: Context, url: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
