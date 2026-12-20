package com.novacode.ai.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.novacode.ai.BuildConfig
import com.novacode.ai.i18n.tr
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class ReleaseInfo(
    val tagName: String,
    val version: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkUrl: String?,
    val apkSizeBytes: Long,
)

internal sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckResult
    data class NoRelease(val message: String) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

internal object AppUpdater {
    const val REPO_URL = "https://github.com/hnlyzxf/NovaCode"
    const val RELEASES_URL = "$REPO_URL/releases"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hnlyzxf/NovaCode/releases/latest"

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore('+').substringBefore(' ')

    fun compareVersions(remote: String, current: String): Int {
        val rParts = normalizeVersion(remote).substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val cParts = normalizeVersion(current).substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val cv = cParts.getOrElse(i) { 0 }
            if (rv != cv) return rv.compareTo(cv)
        }
        return 0
    }

    suspend fun checkForUpdate(currentVersion: String = BuildConfig.VERSION_NAME): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(LATEST_RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "NovaCode-Android/$currentVersion")
                    .build()
                apiClient.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        return@withContext UpdateCheckResult.NoRelease(
                            tr("仓库暂未发布任何 Release 版本", "No releases published yet"),
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext UpdateCheckResult.Failed(
                            tr("检查更新失败（HTTP ${response.code}）", "Update check failed (HTTP ${response.code})"),
                        )
                    }
                    val body = response.body.string()
                    val json = JSONObject(body)
                    val tagName = json.optString("tag_name").trim()
                    val version = normalizeVersion(tagName)
                    val htmlUrl = json.optString("html_url").ifBlank { RELEASES_URL }
                    val title = json.optString("name").ifBlank { tagName }
                    val notes = json.optString("body").trim()
                    val assets = json.optJSONArray("assets")
                    var apkName: String? = null
                    var apkUrl: String? = null
                    var apkSize = 0L
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                // Prefer arm64-v8a APK if multiple APKs exist
                                val isArm64 = name.contains("arm64", ignoreCase = true)
                                if (apkUrl == null || isArm64) {
                                    apkName = name
                                    apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                                    apkSize = asset.optLong("size", 0L)
                                    if (isArm64) break
                                }
                            }
                        }
                    }
                    val release = ReleaseInfo(
                        tagName = tagName,
                        version = version,
                        title = title,
                        notes = notes,
                        htmlUrl = htmlUrl,
                        apkName = apkName,
                        apkUrl = apkUrl,
                        apkSizeBytes = apkSize,
                    )
                    if (version.isNotBlank() && compareVersions(version, currentVersion) > 0) {
                        UpdateCheckResult.UpdateAvailable(release)
                    } else {
                        UpdateCheckResult.UpToDate(currentVersion, tagName.takeIf { it.isNotBlank() })
                    }
                }
            } catch (e: IOException) {
                UpdateCheckResult.Failed(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: tr("网络异常，无法连接 GitHub", "Network error while contacting GitHub"),
                )
            } catch (e: Exception) {
                UpdateCheckResult.Failed(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: tr("解析版本信息失败", "Failed to parse release info"),
                )
            }
        }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = release.apkUrl ?: throw IOException(tr("该版本未提供 APK 下载附件", "No APK asset found in this release"))
        val dir = File(context.cacheDir, "apk-updates").apply { mkdirs() }
        // Clean previous cached APKs
        dir.listFiles()?.forEach { old -> if (old.isFile) old.delete() }
        val safeName = (release.apkName ?: "novacode-${release.version}.apk")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val target = File(dir, safeName)
        val temp = File(dir, "$safeName.part")

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "NovaCode-Android/${BuildConfig.VERSION_NAME}")
            .build()

        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(tr("下载失败（HTTP ${response.code}）", "Download failed (HTTP ${response.code})"))
            }
            val body = response.body
            val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            var lastNotify = 0L
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastNotify >= 120L || (total > 0L && downloaded >= total)) {
                            lastNotify = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            throw IOException(tr("无法保存下载的安装包", "Failed to save downloaded APK"))
        }
        target
    }

    /** Returns true if installer launched, false if user was sent to grant install permission. */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.apk-updates", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
        else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }
}
