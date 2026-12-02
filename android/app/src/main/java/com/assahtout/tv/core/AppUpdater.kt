package com.assahtout.tv.core

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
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

sealed interface ApkInstallResult {
    data object Launched : ApkInstallResult
    data object MissingPermission : ApkInstallResult
    data class SignatureMismatch(val message: String) : ApkInstallResult
    data class InvalidApk(val message: String) : ApkInstallResult
    data class LaunchFailed(val message: String) : ApkInstallResult
}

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
        val packageUri = Uri.parse("package:${context.packageName}")
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri))
            }
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
            add(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }

    private fun extractCertDigests(pkgInfo: PackageInfo?): Set<String> {
        if (pkgInfo == null) return emptySet()
        val sigs: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            signingInfo.apkContentsSigners
                ?.takeIf { it.isNotEmpty() }
                ?: signingInfo.signingCertificateHistory
                ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures ?: emptyArray()
        }
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            pm.getPackageInfo(packageName, flags)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun readArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            pm.getPackageArchiveInfo(apkPath, flags)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    fun launchApkInstaller(context: Context, apkFile: File): ApkInstallResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkInstallResult.InvalidApk(
                "Downloaded APK file is missing or empty. Please retry the download."
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !canInstallUnknownApps(context)) {
            return ApkInstallResult.MissingPermission
        }

        val pm = context.packageManager
        val installedDigests = extractCertDigests(readInstalledPackageInfo(pm, context.packageName))
        val archiveInfo = readArchivePackageInfo(pm, apkFile.absolutePath)
        if (archiveInfo != null) {
            if (!archiveInfo.packageName.isNullOrBlank() && archiveInfo.packageName != context.packageName) {
                return ApkInstallResult.SignatureMismatch(
                    "Downloaded APK belongs to a different package (${archiveInfo.packageName}) and cannot upgrade this installation."
                )
            }
            val archiveDigests = extractCertDigests(archiveInfo)
            if (installedDigests.isNotEmpty() && archiveDigests.isNotEmpty() &&
                installedDigests.intersect(archiveDigests).isEmpty()
            ) {
                return ApkInstallResult.SignatureMismatch(
                    "Update APK uses a different signing certificate than the installed app (CI release keystore mismatch). Uninstall the current version once before installing this release."
                )
            }
        }

        val uri: Uri = try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        } catch (e: IllegalArgumentException) {
            return ApkInstallResult.LaunchFailed(
                "Unable to share update APK with Android PackageInstaller (FileProvider path not configured for ${apkFile.parent ?: "cache"})."
            )
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(null, uri)
        }

        val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        for (info in resolved) {
            runCatching {
                context.grantUriPermission(
                    info.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        return try {
            context.startActivity(intent)
            ApkInstallResult.Launched
        } catch (_: SecurityException) {
            ApkInstallResult.MissingPermission
        } catch (_: ActivityNotFoundException) {
            ApkInstallResult.LaunchFailed(
                "No Android package installer was found on this TV device to open the APK."
            )
        } catch (e: Exception) {
            val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "unknown error"
            ApkInstallResult.LaunchFailed(
                "Could not launch Android TV installer ($detail). Verify storage and unknown-apps permission."
            )
        }
    }

    suspend fun downloadApkWithProgress(
        context: Context,
        info: UpdateCheckDto,
        onProgress: (ApkDownloadProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val url = info.apkUrl?.takeIf { it.startsWith(ALLOWED_DOWNLOAD_PREFIX) }
                ?: error("Invalid release download URL")
            val dest = File(context.cacheDir, "M-Assahtout-TV.apk")
            val part = File(context.cacheDir, "M-Assahtout-TV.apk.part")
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
