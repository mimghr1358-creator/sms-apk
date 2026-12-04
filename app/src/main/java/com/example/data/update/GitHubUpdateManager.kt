package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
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
        val releaseNotes: String,
        val remoteSigningSha256: String? = null,
        val isSignatureCompatible: Boolean? = null
    ) : AppUpdateState()

    data class Downloading(
        val latestVersionName: String,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState()

    data class ReadyToInstall(
        val latestVersionName: String,
        val apkFilePath: String,
        val downloadUrl: String,
        val releaseUrl: String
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
    @Json(name = "browser_download_url") val browserDownloadUrl: String = "",
    @Json(name = "size") val size: Long = -1L,
    @Json(name = "state") val state: String = "uploaded"
)

object GitHubUpdateManager {

    private const val PREFS_NAME = "github_update_prefs"
    private const val KEY_GITHUB_REPO = "github_repo_slug"
    const val DEFAULT_GITHUB_REPO = "mimghr1358-creator/sms-apk"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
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
        val buildRepo = normalizeRepoSlug(BuildConfig.GITHUB_REPO)
        return buildRepo.ifBlank { DEFAULT_GITHUB_REPO }
    }

    fun saveConfiguredRepo(context: Context, rawInput: String): String {
        val normalized = normalizeRepoSlug(rawInput)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_GITHUB_REPO, normalized).apply()
        return normalized
    }

    fun getInstalledSigningSha256(context: Context): String? {
        return try {
            val pm = context.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                } else {
                    null
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return null
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString(":") { byte -> "%02X".format(byte) }
        } catch (_: Exception) {
            null
        }
    }

    fun normalizeSha256(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        if (hex.length != 64) return null
        return hex.chunked(2).joinToString(":")
    }

    fun shortFingerprint(sha256: String?): String {
        val normalized = normalizeSha256(sha256) ?: return "نامشخص"
        val pairs = normalized.split(":")
        if (pairs.size < 8) return normalized
        return "${pairs.take(4).joinToString(":")} ... ${pairs.takeLast(3).joinToString(":")}"
    }

    fun parseRemoteSigningSha256(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val match = Regex("(?i)signing\\s*sha-?256\\**\\s*[:=]\\s*[`*]*([0-9A-Fa-f:]{64,95})").find(body)
            ?: return null
        return normalizeSha256(match.groupValues[1])
    }

    fun isSignatureCompatible(installedSha256: String?, remoteSha256: String?): Boolean? {
        val installed = normalizeSha256(installedSha256) ?: return null
        val remote = normalizeSha256(remoteSha256) ?: return null
        return installed == remote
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

        // 1. Explicit "Version Code: 1051" or "**Version Code**: 1051"
        val explicitCode = Regex("(?i)version\\s*code\\**\\s*[:=]\\s*[`*]*(\\d+)").find(combinedText)
        if (explicitCode != null) {
            return explicitCode.groupValues[1].toIntOrNull()
        }

        // 2. Legacy workflow tag "debug-apk-build-<run>-<attempt>"
        val legacyRun = Regex("(?i)debug-apk-build-(\\d+)").find(tagName)
        if (legacyRun != null) {
            val run = legacyRun.groupValues[1].toIntOrNull()
            if (run != null && run > 0) return 100 + run
        }

        // 3. Semver-like tag "v1.3.<run>" or "v1.2.<run>"
        val semverMatch = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)").find(tagName.trim())
        if (semverMatch != null) {
            val major = semverMatch.groupValues[1].toIntOrNull() ?: 1
            val minor = semverMatch.groupValues[2].toIntOrNull() ?: 0
            val run = semverMatch.groupValues[3].toIntOrNull()
            if (run != null && run > 0) {
                return if (major > 1 || minor >= 3) 1000 + (run * 10) + 1 else 100 + run
            }
        }

        // 4. "Build #<run>" or "Run Number: <run>"
        val buildNum = Regex("(?i)(?:build\\s*#|run\\s*number\\**\\s*[:=]\\s*[`*]*)(\\d+)").find(combinedText)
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
        currentVersionName: String = BuildConfig.VERSION_NAME,
        installedSigningSha256: String? = null
    ): AppUpdateState {
        return try {
            val adapter = moshi.adapter(GitHubReleaseDto::class.java)
            val release = adapter.fromJson(jsonBody)
                ?: return AppUpdateState.Error("پاسخ نامعتبر از سرور گیتهاب دریافت شد")

            val apkAsset = release.assets.firstOrNull { asset ->
                asset.name.endsWith(".apk", ignoreCase = true) &&
                    asset.browserDownloadUrl.isNotBlank() &&
                    !asset.state.equals("starter", ignoreCase = true) &&
                    asset.size != 0L
            }
            val remoteVersionCode = parseRemoteVersionCode(release.tagName, release.name, release.body)
            val remoteSha256 = parseRemoteSigningSha256(release.body)
            val compatible = isSignatureCompatible(installedSigningSha256, remoteSha256)
            val displayVersion = release.tagName.trim().removePrefix("v").ifBlank {
                release.name?.trim().orEmpty().ifBlank { "جدید" }
            }

            if (isRemoteVersionNewer(currentVersionCode, currentVersionName, remoteVersionCode, displayVersion)) {
                if (apkAsset == null) {
                    return AppUpdateState.Error(
                        "نسخه $displayVersion منتشر شده اما فایل APK آن به صورت کامل در گیتهاب بارگذاری نشده است. لطفاً کمی بعد دوباره بررسی کنید."
                    )
                }
                val downloadUrl = apkAsset.browserDownloadUrl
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
                    releaseNotes = summaryNotes,
                    remoteSigningSha256 = remoteSha256,
                    isSignatureCompatible = compatible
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
        currentVersionName: String = BuildConfig.VERSION_NAME,
        installedSigningSha256: String? = null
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
                        parseLatestReleaseJson(
                            jsonBody = bodyStr,
                            currentVersionCode = currentVersionCode,
                            currentVersionName = currentVersionName,
                            installedSigningSha256 = installedSigningSha256
                        )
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

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            } else {
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun downloadApkToCache(
        context: Context,
        downloadUrl: String,
        versionName: String,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached APKs so cache stays small
            updatesDir.listFiles()?.forEach { oldFile ->
                if (oldFile.name.endsWith(".apk", ignoreCase = true)) {
                    oldFile.delete()
                }
            }

            val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
            val targetFile = File(updatesDir, "app-update-$safeVersion.apk")

            val request = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "BankSmsManager-Android/${BuildConfig.VERSION_NAME}")
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("خطا در دانلود فایل از گیتهاب (کد ${response.code})")
                    )
                }
                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("فایل بروزرسانی از گیتهاب خالی بود"))
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastReportedPercent = -1

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            val percent = if (totalBytes > 0L) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }
                            if (percent != lastReportedPercent) {
                                lastReportedPercent = percent
                                onProgress(percent, downloadedBytes, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (!targetFile.exists() || targetFile.length() < 100_000L) {
                    targetFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("فایل دانلودشده معتبر نیست. لطفاً اتصال اینترنت را بررسی کنید.")
                    )
                }
                onProgress(100, targetFile.length(), targetFile.length())
                Result.success(targetFile)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("خطا در دانلود بروزرسانی از گیتهاب: ${e.localizedMessage ?: "عدم دسترسی"}"))
        }
    }

    fun installDownloadedApk(context: Context, apkFile: File): Boolean {
        return try {
            if (!apkFile.exists() || apkFile.length() <= 0L) return false
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
