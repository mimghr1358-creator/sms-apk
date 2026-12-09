package com.example.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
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
        val isSignatureCompatible: Boolean? = null,
        val apiAssetUrl: String? = null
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

data class GitHubReleaseDto(
    val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList()
)

data class GitHubAssetDto(
    val name: String = "",
    val apiUrl: String = "",
    val browserDownloadUrl: String = "",
    val size: Long = -1L,
    val state: String = "uploaded"
)

object GitHubUpdateManager {

    private const val PREFS_NAME = "github_update_prefs"
    private const val KEY_GITHUB_REPO = "github_repo_slug"
    private const val KEY_GITHUB_TOKEN = "github_personal_token"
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

    fun normalizeToken(rawToken: String?): String {
        return rawToken.orEmpty()
            .trim()
            .removePrefix("Bearer ")
            .removePrefix("bearer ")
            .removePrefix("token ")
            .removePrefix("Token ")
            .trim()
            .trim('"', '\'')
    }

    fun getConfiguredToken(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return normalizeToken(prefs.getString(KEY_GITHUB_TOKEN, null))
    }

    fun saveConfiguredToken(context: Context, rawToken: String): String {
        val clean = normalizeToken(rawToken)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_GITHUB_TOKEN, clean).apply()
        return clean
    }

    fun buildReleasesPageUrl(repoSlug: String): String {
        val clean = normalizeRepoSlug(repoSlug)
        return if (clean.isNotBlank()) "https://github.com/$clean/releases" else "https://github.com"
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
        val match = Regex("(?i)signing\\s*sha-?256[*`]*\\s*[:=]\\s*[*`]*([0-9A-Fa-f:]{64,95})").find(body)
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
        val explicitCode = Regex("(?i)version\\s*code[*`]*\\s*[:=]\\s*[*`]*(\\d+)").find(combinedText)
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
        val buildNum = Regex("(?i)(?:build\\s*#|run\\s*number[*`]*\\s*[:=]\\s*[*`]*)(\\d+)").find(combinedText)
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

    private fun findValidApkAsset(release: GitHubReleaseDto): GitHubAssetDto? {
        return release.assets.firstOrNull { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) &&
                (asset.browserDownloadUrl.isNotBlank() || asset.apiUrl.isNotBlank()) &&
                !asset.state.equals("starter", ignoreCase = true) &&
                asset.size != 0L
        }
    }

    private fun evaluateReleaseDto(
        release: GitHubReleaseDto,
        currentVersionCode: Int,
        currentVersionName: String,
        installedSigningSha256: String?
    ): AppUpdateState {
        val apkAsset = findValidApkAsset(release)
        val remoteVersionCode = parseRemoteVersionCode(release.tagName, release.name, release.body)
        val remoteSha256 = parseRemoteSigningSha256(release.body)
        val compatible = isSignatureCompatible(installedSigningSha256, remoteSha256)
        val displayVersion = release.tagName.trim().removePrefix("v").ifBlank {
            release.name?.trim().orEmpty().ifBlank { "جدید" }
        }

        return if (isRemoteVersionNewer(currentVersionCode, currentVersionName, remoteVersionCode, displayVersion)) {
            if (apkAsset == null) {
                return AppUpdateState.Error(
                    "نسخه $displayVersion منتشر شده اما فایل APK آن به صورت کامل در گیتهاب بارگذاری نشده است. لطفاً کمی بعد دوباره بررسی کنید."
                )
            }
            val downloadUrl = apkAsset.browserDownloadUrl.ifBlank { apkAsset.apiUrl }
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
                isSignatureCompatible = compatible,
                apiAssetUrl = apkAsset.apiUrl.ifBlank { null }
            )
        } else {
            AppUpdateState.UpToDate(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                latestTag = release.tagName.ifBlank { null }
            )
        }
    }

    private fun readLenientString(reader: JsonReader): String? {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                null
            }
            JsonReader.Token.STRING -> reader.nextString()
            JsonReader.Token.NUMBER -> reader.nextString()
            JsonReader.Token.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readLenientBoolean(reader: JsonReader, default: Boolean = false): Boolean {
        return when (reader.peek()) {
            JsonReader.Token.BOOLEAN -> reader.nextBoolean()
            JsonReader.Token.STRING -> reader.nextString().equals("true", ignoreCase = true)
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                default
            }
            else -> {
                reader.skipValue()
                default
            }
        }
    }

    private fun readLenientLong(reader: JsonReader, default: Long = -1L): Long {
        return when (reader.peek()) {
            JsonReader.Token.NUMBER -> {
                try {
                    reader.nextLong()
                } catch (_: Exception) {
                    reader.nextDouble().toLong()
                }
            }
            JsonReader.Token.STRING -> reader.nextString().trim().toLongOrNull() ?: default
            JsonReader.Token.NULL -> {
                reader.nextNull<Unit>()
                default
            }
            else -> {
                reader.skipValue()
                default
            }
        }
    }

    private fun readAssetObject(reader: JsonReader): GitHubAssetDto {
        var name = ""
        var apiUrl = ""
        var browserDownloadUrl = ""
        var size = -1L
        var state = "uploaded"

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "name" -> name = readLenientString(reader).orEmpty()
                "url" -> apiUrl = readLenientString(reader).orEmpty()
                "browser_download_url" -> browserDownloadUrl = readLenientString(reader).orEmpty()
                "size" -> size = readLenientLong(reader, -1L)
                "state" -> state = readLenientString(reader)?.ifBlank { "uploaded" } ?: "uploaded"
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return GitHubAssetDto(
            name = name,
            apiUrl = apiUrl,
            browserDownloadUrl = browserDownloadUrl,
            size = size,
            state = state
        )
    }

    private fun readReleaseObject(reader: JsonReader): GitHubReleaseDto {
        var tagName = ""
        var name: String? = null
        var body: String? = null
        var htmlUrl = ""
        var draft = false
        var prerelease = false
        val assets = mutableListOf<GitHubAssetDto>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "tag_name" -> tagName = readLenientString(reader).orEmpty()
                "name" -> name = readLenientString(reader)
                "body" -> body = readLenientString(reader)
                "html_url" -> htmlUrl = readLenientString(reader).orEmpty()
                "draft" -> draft = readLenientBoolean(reader, false)
                "prerelease" -> prerelease = readLenientBoolean(reader, false)
                "assets" -> {
                    if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                assets.add(readAssetObject(reader))
                            } else {
                                reader.skipValue()
                            }
                        }
                        reader.endArray()
                    } else {
                        reader.skipValue()
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        return GitHubReleaseDto(
            tagName = tagName,
            name = name,
            body = body,
            htmlUrl = htmlUrl,
            draft = draft,
            prerelease = prerelease,
            assets = assets
        )
    }

    private fun newLenientJsonReader(rawBody: String): JsonReader {
        val cleaned = rawBody.trimStart('\uFEFF').trim()
        return JsonReader.of(Buffer().writeUtf8(cleaned)).apply {
            isLenient = true
        }
    }

    fun parseLatestReleaseJson(
        jsonBody: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        installedSigningSha256: String? = null
    ): AppUpdateState {
        val cleaned = jsonBody.trimStart('\uFEFF').trim()
        if (cleaned.isEmpty()) {
            return AppUpdateState.Error("پاسخ سرور گیتهاب خالی بود؛ لطفاً دوباره تلاش کنید.")
        }
        if (cleaned.startsWith("<")) {
            return AppUpdateState.Error(
                "پاسخ گیتهاب به صورت JSON دریافت نشد (ممکن است اینترنت یا فیلترشکن پاسخ را تغییر داده باشد)."
            )
        }
        if (cleaned.startsWith("[")) {
            return parseReleaseListJson(
                jsonBody = cleaned,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                installedSigningSha256 = installedSigningSha256
            ) ?: AppUpdateState.Error("هیچ انتشار (Release) فعالی در پاسخ گیتهاب یافت نشد.")
        }
        return try {
            val reader = newLenientJsonReader(cleaned)
            val release = reader.use { r ->
                if (r.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    return AppUpdateState.Error("پاسخ نامعتبر از سرور گیتهاب دریافت شد.")
                }
                readReleaseObject(r)
            }
            evaluateReleaseDto(
                release = release,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                installedSigningSha256 = installedSigningSha256
            )
        } catch (e: Exception) {
            AppUpdateState.Error("خطا در پردازش اطلاعات انتشار گیتهاب (${e.javaClass.simpleName})")
        }
    }

    /**
     * Parses a JSON array from /repos/{owner}/{repo}/releases and selects the newest published release
     * (preferring one with an uploaded APK asset). Returns null if no non-draft releases exist.
     */
    fun parseReleaseListJson(
        jsonBody: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        installedSigningSha256: String? = null
    ): AppUpdateState? {
        val cleaned = jsonBody.trimStart('\uFEFF').trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("<")) {
            return AppUpdateState.Error(
                "پاسخ گیتهاب به صورت JSON دریافت نشد (ممکن است اینترنت یا فیلترشکن پاسخ را تغییر داده باشد)."
            )
        }
        return try {
            val releases = mutableListOf<GitHubReleaseDto>()
            val reader = newLenientJsonReader(cleaned)
            reader.use { r ->
                if (r.peek() != JsonReader.Token.BEGIN_ARRAY) {
                    return AppUpdateState.Error("پاسخ نامعتبر برای لیست انتشارهای گیتهاب دریافت شد.")
                }
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                        releases.add(readReleaseObject(r))
                    } else {
                        r.skipValue()
                    }
                }
                r.endArray()
            }
            val published = releases.filter { !it.draft }
            if (published.isEmpty()) return null
            val chosen = published.firstOrNull { findValidApkAsset(it) != null } ?: published.first()
            evaluateReleaseDto(
                release = chosen,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                installedSigningSha256 = installedSigningSha256
            )
        } catch (e: Exception) {
            AppUpdateState.Error("خطا در پردازش لیست انتشارهای گیتهاب (${e.javaClass.simpleName})")
        }
    }

    private fun buildApiRequest(url: String, currentVersionName: String, cleanToken: String): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "BankSmsManager-Android/$currentVersionName")
        if (cleanToken.isNotBlank()) {
            builder.header("Authorization", "Bearer $cleanToken")
        }
        return builder.build()
    }

    suspend fun checkLatestRelease(
        repoSlug: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        installedSigningSha256: String? = null,
        githubToken: String? = null
    ): AppUpdateState = withContext(Dispatchers.IO) {
        val cleanRepo = normalizeRepoSlug(repoSlug)
        if (cleanRepo.isBlank()) {
            return@withContext AppUpdateState.RepoNotConfigured
        }
        val cleanToken = normalizeToken(githubToken)

        val latestUrl = "https://api.github.com/repos/$cleanRepo/releases/latest"
        val latestRequest = buildApiRequest(latestUrl, currentVersionName, cleanToken)

        try {
            client.newCall(latestRequest).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val bodyStr = response.body?.string().orEmpty()
                        return@withContext parseLatestReleaseJson(
                            jsonBody = bodyStr,
                            currentVersionCode = currentVersionCode,
                            currentVersionName = currentVersionName,
                            installedSigningSha256 = installedSigningSha256
                        )
                    }
                    401 -> {
                        return@withContext AppUpdateState.Error(
                            "توکن گیتهاب نامعتبر یا منقضی شده است. لطفاً یک Personal Access Token معتبر (با دسترسی Contents: Read) وارد کنید."
                        )
                    }
                    403 -> {
                        return@withContext AppUpdateState.Error(
                            if (cleanToken.isNotBlank()) {
                                "توکن گیتهاب دسترسی کافی به مخزن $cleanRepo ندارد یا محدودیت درخواست فعال شده است."
                            } else {
                                "محدودیت موقت درخواست به گیتهاب؛ کمی بعد دوباره تلاش کنید یا توکن گیتهاب وارد کنید."
                            }
                        )
                    }
                    404 -> {
                        // Fallback to /releases?per_page=10 so pre-releases or repos without a 'latest' flag still work,
                        // and so we can distinguish an empty public repo from a private/non-existent repo.
                    }
                    else -> {
                        return@withContext AppUpdateState.Error("خطا در اتصال به گیتهاب (کد ${response.code})")
                    }
                }
            }

            val listUrl = "https://api.github.com/repos/$cleanRepo/releases?per_page=10"
            val listRequest = buildApiRequest(listUrl, currentVersionName, cleanToken)
            client.newCall(listRequest).execute().use { listResponse ->
                when (listResponse.code) {
                    200 -> {
                        val bodyStr = listResponse.body?.string().orEmpty()
                        val parsed = parseReleaseListJson(
                            jsonBody = bodyStr,
                            currentVersionCode = currentVersionCode,
                            currentVersionName = currentVersionName,
                            installedSigningSha256 = installedSigningSha256
                        )
                        parsed ?: AppUpdateState.Error(
                            "مخزن $cleanRepo در دسترس است اما هنوز هیچ انتشار (Release) در آن ثبت نشده است. مطمئن شوید بیلد گیتهاب در تب Actions با موفقیت به پایان رسیده باشد."
                        )
                    }
                    401 -> AppUpdateState.Error(
                        "توکن گیتهاب نامعتبر یا منقضی شده است. لطفاً یک Personal Access Token معتبر وارد کنید."
                    )
                    404 -> AppUpdateState.Error(
                        if (cleanToken.isNotBlank()) {
                            "مخزن $cleanRepo با این توکن یافت نشد. از صحت نام مخزن و دسترسی Contents (Read-only) توکن اطمینان حاصل کنید."
                        } else {
                            "مخزن $cleanRepo خصوصی (Private) است یا یافت نشد. برای بروزرسانی مستقیم، یا مخزن را در تنظیمات گیتهاب Public کنید، یا توکن گیتهاب (Personal Access Token) را در کادر پایین وارد و ذخیره کنید."
                        }
                    )
                    403 -> AppUpdateState.Error("محدودیت دسترسی یا سقف درخواست گیتهاب؛ کمی بعد دوباره تلاش کنید.")
                    else -> AppUpdateState.Error("خطا در اتصال به گیتهاب (کد ${listResponse.code})")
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
        apiAssetUrl: String? = null,
        githubToken: String? = null,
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

            val cleanToken = normalizeToken(githubToken)
            val useAuthenticatedApiAsset = cleanToken.isNotBlank() && !apiAssetUrl.isNullOrBlank()
            val effectiveUrl = if (useAuthenticatedApiAsset) apiAssetUrl!! else downloadUrl

            val reqBuilder = Request.Builder()
                .url(effectiveUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "BankSmsManager-Android/${BuildConfig.VERSION_NAME}")
            if (useAuthenticatedApiAsset) {
                reqBuilder.header("Authorization", "Bearer $cleanToken")
                reqBuilder.header("X-GitHub-Api-Version", "2022-11-28")
            }

            downloadClient.newCall(reqBuilder.build()).execute().use { response ->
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

                if (!targetFile.exists() || targetFile.length() < 100_000L || !isValidZipApkFile(targetFile)) {
                    targetFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("فایل دانلودشده معتبر نیست (ممکن است مخزن خصوصی باشد و نیاز به توکن گیتهاب داشته باشد).")
                    )
                }
                onProgress(100, targetFile.length(), targetFile.length())
                Result.success(targetFile)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("خطا در دانلود بروزرسانی از گیتهاب: ${e.localizedMessage ?: "عدم دسترسی"}"))
        }
    }

    private fun isValidZipApkFile(file: File): Boolean {
        return try {
            file.inputStream().use { stream ->
                val b0 = stream.read()
                val b1 = stream.read()
                b0 == 0x50 && b1 == 0x4B // "PK" ZIP/APK header
            }
        } catch (_: Exception) {
            false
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
