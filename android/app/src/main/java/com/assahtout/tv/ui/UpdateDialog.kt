package com.assahtout.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import com.assahtout.tv.BuildConfig
import com.assahtout.tv.core.ApkDownloadProgress
import com.assahtout.tv.core.ApkInstallResult
import com.assahtout.tv.core.AppUpdater
import com.assahtout.tv.core.UpdateCheckDto
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun UpdateDialog(
    info: UpdateCheckDto,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }

    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(ApkDownloadProgress()) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var needsInstallPerm by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun triggerInstall(apkFile: File, openSettingsIfDenied: Boolean = true) {
        when (val result = AppUpdater.launchApkInstaller(context, apkFile)) {
            ApkInstallResult.Launched -> {
                needsInstallPerm = false
                errorMsg = null
                onDismiss()
            }
            ApkInstallResult.MissingPermission -> {
                needsInstallPerm = true
                errorMsg = if (openSettingsIfDenied && AppUpdater.openUnknownSourcesSettings(context)) {
                    "Enable \"Install unknown apps\" for M. ASSAHTOUT TV in system settings, then return here to finish installing."
                } else {
                    "Allow \"Install unknown apps\" for M. ASSAHTOUT TV in Android TV Settings → Apps → Security & restrictions, then select Retry Install."
                }
            }
            is ApkInstallResult.SignatureMismatch -> {
                needsInstallPerm = false
                errorMsg = result.message
            }
            is ApkInstallResult.InvalidApk -> {
                downloadedApk = null
                needsInstallPerm = false
                errorMsg = result.message
            }
            is ApkInstallResult.LaunchFailed -> {
                needsInstallPerm = false
                errorMsg = result.message
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && needsInstallPerm) {
                val readyApk = downloadedApk
                if (readyApk != null && AppUpdater.canInstallUnknownApps(context)) {
                    triggerInstall(readyApk, openSettingsIfDenied = false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun startDownload() {
        if (downloading) return
        val existing = downloadedApk
        if (existing != null && existing.exists() && existing.length() > 0L) {
            triggerInstall(existing)
            return
        }
        downloading = true
        errorMsg = null
        needsInstallPerm = false
        progress = ApkDownloadProgress(0L, info.apkSize)
        scope.launch {
            AppUpdater.downloadApkWithProgress(context, info) { p ->
                progress = p
            }.fold(
                onSuccess = { apkFile ->
                    downloading = false
                    downloadedApk = apkFile
                    triggerInstall(apkFile)
                },
                onFailure = { e ->
                    downloading = false
                    downloadedApk = null
                    val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    errorMsg = "Update failed: $detail"
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.yield()
        runCatching { primaryFocus.requestFocus() }
    }

    BackHandler {
        if (!downloading) onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(70f)
            .background(Color(0xCC000000))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(StColors.SurfaceElevated)
                .border(BorderStroke(1.dp, Color(0xFF3E3E3E)), RoundedCornerShape(18.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Update Available • ${info.tag}",
                color = StColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            val sizeMb = if (info.apkSize > 0L) "  •  ${"%.1f".format(info.apkSize / (1024f * 1024f))} MB" else ""
            Text(
                text = "Installed: v${BuildConfig.VERSION_NAME}  →  New: ${info.name.ifBlank { info.tag }}$sizeMb",
                color = StColors.TextSecondary,
                fontSize = 14.sp
            )

            if (info.notes.isNotBlank()) {
                Text(
                    text = info.notes.trim(),
                    color = StColors.TextPrimary.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StColors.Background, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                )
            }

            if (downloading) {
                val total = progress.totalBytes.coerceAtLeast(1L)
                val pct = ((progress.downloadedBytes.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 100f)
                val dlMb = progress.downloadedBytes / (1024f * 1024f)
                val totMb = progress.totalBytes / (1024f * 1024f)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        color = StColors.YouTubeRed,
                        trackColor = Color(0xFF444444),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    val dlText = if (progress.totalBytes > 0L) {
                        "Downloading: ${"%.1f".format(dlMb)} MB / ${"%.1f".format(totMb)} MB (${pct.toInt()}%)"
                    } else {
                        "Downloading: ${"%.1f".format(dlMb)} MB…"
                    }
                    Text(dlText, color = StColors.TextSecondary, fontSize = 13.sp)
                }
            }

            errorMsg?.let { err ->
                Text(
                    text = err,
                    color = if (needsInstallPerm) StColors.TextPrimary else StColors.Error,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (needsInstallPerm) Color(0xFF282828) else Color(0x33EF5350),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(12.dp)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (needsInstallPerm && downloadedApk != null) {
                    TvButton(
                        label = "Allow Unknown Apps",
                        selected = true,
                        onClick = {
                            if (!AppUpdater.openUnknownSourcesSettings(context)) {
                                errorMsg = "Could not open System Settings automatically. Open Android TV Settings → Apps → Security & restrictions → Unknown sources, enable M. ASSAHTOUT TV, then choose Retry Install."
                            }
                        },
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                    TvButton(
                        label = "Retry Install",
                        onClick = { downloadedApk?.let { triggerInstall(it) } }
                    )
                } else {
                    TvButton(
                        label = if (downloading) "Downloading…" else "Update Now",
                        selected = true,
                        onClick = { startDownload() },
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                }
                TvButton(
                    label = "Later",
                    onClick = { if (!downloading) onDismiss() }
                )
            }
        }
    }
}
