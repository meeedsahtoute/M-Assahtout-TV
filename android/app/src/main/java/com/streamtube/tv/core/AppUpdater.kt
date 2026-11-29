package com.streamtube.tv.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ApkDownloadProgress(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L
)

object AppUpdater {
    private const val ALLOWED_DOWNLOAD_PREFIX =
        "https://github.com/meeedsahtoute/M-Assahtout-TV/releases/download/"

    private data class SemverKey(
        val major: Long,
        val minor: Long,
        val patch: Long,
        val stage: Int,
        val stageNum: Long
    ) : Comparable<SemverKey> {
        override fun compareTo(other: SemverKey): Int =
            compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }, { it.stage }, { it.stageNum })
    }

    private fun parseVersion(raw: String): SemverKey {
        val cleaned = raw.trim().removePrefix("android-tv-").trimStart('v', 'V')
        val dashIdx = cleaned.indexOf('-')
        val core = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val pre = if (dashIdx >= 0) cleaned.substring(dashIdx + 1).lowercase() else ""
        val parts = core.split('.').map { it.toLongOrNull() ?: 0L }
        val stage = when {
            pre.isEmpty() -> 9
            pre.startsWith("rc") -> 3
            pre.startsWith("beta") -> 2
            pre.startsWith("alpha") -> 1
            else -> 0
        }
        val num = pre.filter { it.isDigit() }.toLongOrNull() ?: 0L
        return SemverKey(
            major = parts.getOrElse(0) { 0L },
            minor = parts.getOrElse(1) { 0L },
            patch = parts.getOrElse(2) { 0L },
            stage = stage,
            stageNum = num
        )
    }

    fun isNewerVersion(remoteTag: String, localVersion: String): Boolean {
        if (remoteTag == "android-tv-latest") return true
        return parseVersion(remoteTag) > parseVersion(localVersion)
    }

    fun canInstallUnknownApps(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        } else {
            false
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        } else {
            Uri.fromFile(apkFile)
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun downloadApkWithProgress(
        context: Context,
        info: UpdateCheckDto,
        onProgress: (ApkDownloadProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val url = info.apkUrl?.takeIf { it.startsWith(ALLOWED_DOWNLOAD_PREFIX) }
                ?: error("Invalid release download URL")
            val dest = File(context.cacheDir, "M-Assahtout-TV-Update.apk")
            val part = File(context.cacheDir, "M-Assahtout-TV-Update.apk.part")
            part.delete()

            val client = AppRuntime.okHttpClient(context).newBuilder()
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.MINUTES)
                .build()
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Empty response body")
                val total = body.contentLength().takeIf { it > 0L } ?: info.apkSize.coerceAtLeast(0L)
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(32 * 1024)
                var downloaded = 0L
                var lastReportMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(part).use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 80L) {
                                lastReportMs = now
                                onProgress(ApkDownloadProgress(downloaded, total))
                            }
                        }
                    }
                }
                onProgress(ApkDownloadProgress(downloaded, total.coerceAtLeast(downloaded)))

                val expectedSha = info.sha256?.trim()?.lowercase()?.takeIf { it.length == 64 }
                if (expectedSha != null) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        part.delete()
                        error("APK SHA-256 verification failed")
                    }
                }
            }

            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            dest
        }
    }
}
