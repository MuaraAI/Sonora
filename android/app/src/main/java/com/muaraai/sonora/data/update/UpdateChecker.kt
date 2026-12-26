package com.muaraai.sonora.data.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

@Serializable
data class GitHubAsset(
    val name: String,
    @SerialName("browser_download_url") val downloadUrl: String,
    val size: Long = 0L
)

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

data class AppUpdateInfo(
    val versionTag: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val releasePageUrl: String
)

object UpdateVersionRules {
    private val ALLOWED_GITHUB_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun parseSemver(raw: String): Triple<Int, Int, Int>? {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        val parts = clean.split(".")
        if (parts.isEmpty() || parts.size > 3) return null
        val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun isNewerVersion(currentVersion: String, latestTag: String): Boolean {
        val current = parseSemver(currentVersion) ?: return false
        val latest = parseSemver(latestTag) ?: return false
        return when {
            latest.first != current.first -> latest.first > current.first
            latest.second != current.second -> latest.second > current.second
            else -> latest.third > current.third
        }
    }

    fun isAllowedGitHubUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_GITHUB_HOSTS
    }

    fun pickApkAsset(assets: List<GitHubAsset>, supportedAbis: Array<String>): GitHubAsset? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && isAllowedGitHubUrl(it.downloadUrl)
        }
        if (apks.isEmpty()) return null
        for (abi in supportedAbis) {
            val match = apks.firstOrNull { it.name.contains(abi, ignoreCase = true) }
            if (match != null) return match
        }
        return apks.firstOrNull { it.name.contains("universal", ignoreCase = true) } ?: apks.first()
    }
}

object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/MuaraAI/Sonora/releases/latest"
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(currentVersion: String): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Sonora-Android/$currentVersion")
            }
            conn.connect()
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                conn.disconnect()
                return@runCatching null
            }
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                error("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val release = json.decodeFromString<GitHubRelease>(body)
            if (!UpdateVersionRules.isNewerVersion(currentVersion, release.tagName)) {
                return@runCatching null
            }
            val asset = UpdateVersionRules.pickApkAsset(release.assets, Build.SUPPORTED_ABIS)
            AppUpdateInfo(
                versionTag = release.tagName,
                releaseNotes = release.body.trim().ifBlank { "A new version of Sonora is available." },
                apkDownloadUrl = asset?.downloadUrl,
                releasePageUrl = release.htmlUrl.ifBlank { "https://github.com/MuaraAI/Sonora/releases/latest" }
            )
        }
    }

    suspend fun downloadAndLaunchInstaller(
        context: Context,
        update: AppUpdateInfo
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = update.apkDownloadUrl ?: error("No APK asset available")
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "sonora-${update.versionTag}.apk")
            val partFile = File(updatesDir, "sonora-${update.versionTag}.apk.part")

            var currentUrl = url
            var hops = 0
            var conn: HttpURLConnection? = null
            while (hops <= 5) {
                if (!UpdateVersionRules.isAllowedGitHubUrl(currentUrl)) {
                    error("Blocked unexpected update URL")
                }
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }
                c.connect()
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location").orEmpty()
                    c.disconnect()
                    if (loc.isBlank()) error("Empty redirect")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    hops++
                    continue
                }
                conn = c
                break
            }

            val activeConn = conn ?: error("Too many redirects")
            if (activeConn.responseCode != HttpURLConnection.HTTP_OK) {
                val code = activeConn.responseCode
                activeConn.disconnect()
                error("Download failed (HTTP $code)")
            }

            var totalBytes = 0L
            activeConn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_APK_BYTES) {
                            activeConn.disconnect()
                            partFile.delete()
                            error("APK exceeds size limit")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            activeConn.disconnect()

            if (apkFile.exists()) apkFile.delete()
            if (!partFile.renameTo(apkFile)) {
                partFile.copyTo(apkFile, overwrite = true)
                partFile.delete()
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }
    }
}
