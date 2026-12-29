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
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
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
        val cmp = when {
            latest.first != current.first -> latest.first - current.first
            latest.second != current.second -> latest.second - current.second
            else -> latest.third - current.third
        }
        if (cmp != 0) return cmp > 0
        val currentIsPre = currentVersion.contains("-")
        val latestIsPre = latestTag.contains("-")
        return currentIsPre && !latestIsPre
    }

    fun isAllowedGitHubUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase() ?: return false
        if (host !in ALLOWED_GITHUB_HOSTS) return false
        if (host == "github.com") {
            val path = uri.rawPath.orEmpty()
            return path.startsWith("/MuaraAI/Sonora/releases/")
        }
        return true
    }

    fun sanitizeVersionForFilename(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "")
        return cleaned.trim('.').ifBlank { "latest" }.take(32)
    }

    fun pickApkAsset(assets: List<GitHubAsset>, supportedAbis: Array<String>): GitHubAsset? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && isAllowedGitHubUrl(it.downloadUrl)
        }
        if (apks.isEmpty()) return null
        for (abi in supportedAbis) {
            val aliases = when (abi.lowercase()) {
                "arm64-v8a" -> listOf("arm64-v8a", "arm64")
                "armeabi-v7a" -> listOf("armeabi-v7a", "armv7", "arm32")
                else -> listOf(abi.lowercase())
            }
            val match = apks.firstOrNull { asset ->
                aliases.any { alias -> asset.name.contains(alias, ignoreCase = true) }
            }
            if (match != null) return match
        }
        return apks.firstOrNull { it.name.contains("universal", ignoreCase = true) } ?: apks.first()
    }
}

object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/MuaraAI/Sonora/releases/latest"
    private const val MAX_API_BYTES = 1024 * 1024
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    internal fun parseReleaseJson(raw: String): GitHubRelease =
        json.decodeFromString<GitHubRelease>(raw)

    private fun readTextBounded(conn: HttpURLConnection, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) error("Response exceeds size limit")
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    suspend fun checkForUpdate(currentVersion: String): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Sonora-Android/$currentVersion")
            }
            val body = try {
                conn.connect()
                val code = conn.responseCode
                when (code) {
                    HttpURLConnection.HTTP_OK -> Unit
                    HttpURLConnection.HTTP_NOT_FOUND -> error("No public release found (HTTP 404)")
                    HttpURLConnection.HTTP_FORBIDDEN, 429 -> error("GitHub API rate limit reached. Try again later.")
                    else -> error("Update check failed (HTTP $code)")
                }
                readTextBounded(conn, MAX_API_BYTES)
            } catch (io: java.io.IOException) {
                error("No internet connection")
            } finally {
                conn.disconnect()
            }

            val release = parseReleaseJson(body)
            if (!UpdateVersionRules.isNewerVersion(currentVersion, release.tagName)) {
                return@runCatching null
            }
            val asset = UpdateVersionRules.pickApkAsset(release.assets, Build.SUPPORTED_ABIS)
            val safeReleaseUrl = release.htmlUrl
                ?.takeIf { UpdateVersionRules.isAllowedGitHubUrl(it) }
                ?: "https://github.com/MuaraAI/Sonora/releases/latest"
            AppUpdateInfo(
                versionTag = release.tagName,
                releaseNotes = release.body?.trim().orEmpty().ifBlank { "A new version of Sonora is available." },
                apkDownloadUrl = asset?.downloadUrl,
                releasePageUrl = safeReleaseUrl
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
            val safeTag = UpdateVersionRules.sanitizeVersionForFilename(update.versionTag)
            val apkFile = File(updatesDir, "sonora-$safeTag.apk")
            val partFile = File(updatesDir, "sonora-$safeTag.apk.part")
            val dirPrefix = updatesDir.canonicalPath + File.separator
            require(apkFile.canonicalPath.startsWith(dirPrefix)) { "Invalid update path" }
            require(partFile.canonicalPath.startsWith(dirPrefix)) { "Invalid temp update path" }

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
            try {
                activeConn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_APK_BYTES) {
                                error("APK exceeds size limit")
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                partFile.delete()
                throw t
            } finally {
                activeConn.disconnect()
            }

            if (apkFile.exists()) apkFile.delete()
            if (!partFile.renameTo(apkFile)) {
                partFile.copyTo(apkFile, overwrite = true)
                partFile.delete()
            }

            if (!verifyDownloadedApk(context, apkFile)) {
                apkFile.delete()
                error("Downloaded APK failed integrity or signature verification")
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

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApk(context: Context, apkFile: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            android.content.pm.PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val installedInfo = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull() ?: return false
        val archiveVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            archiveInfo.versionCode.toLong()
        }
        val installedVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installedInfo.longVersionCode
        } else {
            installedInfo.versionCode.toLong()
        }
        if (archiveVersion <= installedVersion) return false

        val archiveSigs = signingDigests(archiveInfo)
        val installedSigs = signingDigests(installedInfo)
        if (archiveSigs.isEmpty() || installedSigs.isEmpty()) return false
        return archiveSigs.intersect(installedSigs).isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun signingDigests(info: android.content.pm.PackageInfo): Set<String> {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
        } else {
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return raw.mapTo(mutableSetOf()) { bytes ->
            md.digest(bytes).joinToString("") { "%02x".format(it) }
        }
    }
}
