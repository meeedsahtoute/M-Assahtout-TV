package com.streamtube.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.streamtube.tv.R
import com.streamtube.tv.core.AuthStatusDto
import com.streamtube.tv.core.DeviceCodeDto
import com.streamtube.tv.core.NativeBridge
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Flagship Android TV / Google TV authentication overlay using YouTube's OAuth 2.0
 * Device Flow (bypassing WebView `403 disallowed_useragent`) with 100% D-Pad focus safety.
 */
@Composable
fun AuthOverlay(
    authStatus: AuthStatusDto,
    isFirstRunWelcome: Boolean,
    onAuthUpdated: (AuthStatusDto) -> Unit,
    onSynced: () -> Unit,
    onContinueAsGuest: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary
    val logoBitmap = remember { ImageBitmap.imageResource(context.resources, R.drawable.ic_header_logo) }

    var showWelcomeGate by remember(isFirstRunWelcome, authStatus.tvSignedIn) {
        mutableStateOf(isFirstRunWelcome && !authStatus.tvSignedIn)
    }
    var deviceCode by remember { mutableStateOf<DeviceCodeDto?>(null) }
    var requestingCode by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var remainingSecs by remember { mutableIntStateOf(0) }
    var flowJob by remember { mutableStateOf<Job?>(null) }
    var requestGen by remember { mutableIntStateOf(0) }
    var autoStarted by remember { mutableStateOf(false) }

    val primaryFocus = remember { FocusRequester() }

    fun startDeviceFlow(forceNew: Boolean = false) {
        if (requestingCode) return
        if (!forceNew && deviceCode != null) return
        flowJob?.cancel()
        val myGen = ++requestGen
        showWelcomeGate = false
        requestingCode = true
        errorMsg = null
        statusMsg = null
        deviceCode = null
        flowJob = scope.launch {
            NativeBridge.startTvLogin().fold(
                onSuccess = { dc ->
                    if (myGen == requestGen) {
                        deviceCode = dc
                        remainingSecs = dc.expiresIn.toInt().coerceAtLeast(60)
                        requestingCode = false
                    }
                },
                onFailure = { e ->
                    if (myGen == requestGen) {
                        errorMsg = e.message ?: "Unable to reach Google sign-in service. Check your connection."
                        requestingCode = false
                    }
                }
            )
        }
    }

    // Automatically begin Device Flow once when opened directly while signed out
    LaunchedEffect(Unit) {
        if (!autoStarted && !authStatus.tvSignedIn && !isFirstRunWelcome) {
            autoStarted = true
            startDeviceFlow(forceNew = false)
        }
    }

    // Request focus whenever the active card mode changes so D-Pad never gets lost behind the modal
    LaunchedEffect(showWelcomeGate, authStatus.tvSignedIn, deviceCode?.userCode, errorMsg) {
        kotlinx.coroutines.yield()
        runCatching { primaryFocus.requestFocus() }
    }

    // Countdown timer while device code is shown
    LaunchedEffect(deviceCode?.deviceCode) {
        val dc = deviceCode ?: return@LaunchedEffect
        remainingSecs = dc.expiresIn.toInt().coerceAtLeast(60)
        while (remainingSecs > 0 && deviceCode?.deviceCode == dc.deviceCode) {
            delay(1000L)
            remainingSecs = (remainingSecs - 1).coerceAtLeast(0)
        }
    }

    // Resilient OAuth 2.0 Device Flow polling loop
    LaunchedEffect(deviceCode?.deviceCode) {
        val dc = deviceCode ?: return@LaunchedEffect
        var intervalMs = (dc.interval.coerceAtLeast(5L)) * 1000L
        var transientErrors = 0
        while (deviceCode?.deviceCode == dc.deviceCode) {
            delay(intervalMs)
            if (deviceCode?.deviceCode != dc.deviceCode) break
            val res = NativeBridge.pollTvLogin(dc)
            if (deviceCode?.deviceCode != dc.deviceCode) break
            if (res.isFailure) {
                val msg = res.exceptionOrNull()?.message ?: "Sign-in failed"
                val isRedeemedOrInvalid = msg.contains("invalid_request", ignoreCase = true) ||
                    msg.contains("redeemed", ignoreCase = true)
                val isFatal = isRedeemedOrInvalid ||
                    msg.contains("expired", ignoreCase = true) ||
                    msg.contains("cancelled", ignoreCase = true) ||
                    msg.contains("denied", ignoreCase = true) ||
                    msg.contains("failed", ignoreCase = true)
                transientErrors += 1
                if (isFatal || transientErrors >= 4) {
                    errorMsg = if (isRedeemedOrInvalid) {
                        "This code was already used or expired. Select Try Again for a new code."
                    } else {
                        msg
                    }
                    deviceCode = null
                    break
                }
                continue
            }
            transientErrors = 0
            val poll = res.getOrNull()
            when (poll?.status) {
                "slow_down" -> intervalMs += 2000L
                "done" -> {
                    deviceCode = null
                    val fresh = NativeBridge.getAuthStatus().getOrNull() ?: authStatus.copy(
                        tvSignedIn = true,
                        tvAccount = poll.account
                    )
                    onAuthUpdated(fresh)
                    statusMsg = "Signed in as ${poll.account?.name ?: "YouTube account"}. Syncing…"
                    syncing = true
                    NativeBridge.syncTvAccount().onSuccess { rep ->
                        statusMsg = "Synced +${rep.subscriptionsAdded} subs, +${rep.historyAdded} history"
                    }
                    syncing = false
                    onSynced()
                    delay(900L)
                    onDismiss()
                    break
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            requestGen += 1
            flowJob?.cancel()
            flowJob = null
            deviceCode = null
        }
    }

    BackHandler {
        if (isFirstRunWelcome && !authStatus.tvSignedIn) {
            onContinueAsGuest()
        } else {
            onDismiss()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(Color(0xD908080B))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 44.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(StColors.Surface)
                .border(BorderStroke(1.dp, StColors.Border), RoundedCornerShape(20.dp))
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            when {
                // ── Mode 1: Signed-In Profile & Sync ──
                authStatus.tvSignedIn -> {
                    val acc = authStatus.tvAccount
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val avatarUrl = acc?.avatar?.takeIf { it.isNotBlank() }
                        if (avatarUrl != null) {
                            val req = remember(avatarUrl) {
                                ImageRequest.Builder(context)
                                    .data(avatarUrl)
                                    .size(128, 128)
                                    .precision(Precision.INEXACT)
                                    .allowHardware(true)
                                    .crossfade(false)
                                    .build()
                            }
                            AsyncImage(
                                model = req,
                                contentDescription = acc.name,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.Medium,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(StColors.SurfaceElevated)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (acc?.name?.firstOrNull() ?: 'Y').uppercaseChar().toString(),
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = acc?.name?.ifBlank { "YouTube Account" } ?: "YouTube Account",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = buildList {
                                acc?.handle?.takeIf { it.isNotBlank() }?.let { add(it) }
                                add("Google TV Session Active")
                                if (authStatus.webConnected) add("Cookies Connected")
                            }.joinToString(" • ")
                            Text(subtitle, fontSize = 14.sp, color = StColors.TextSecondary)
                        }
                    }

                    statusMsg?.let { msg ->
                        Text(msg, fontSize = 14.sp, color = StColors.Success, fontWeight = FontWeight.Medium)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(
                            label = if (syncing) "Syncing Account…" else "Sync Subscriptions & History",
                            selected = true,
                            onClick = {
                                if (!syncing) {
                                    scope.launch {
                                        syncing = true
                                        statusMsg = "Syncing subscriptions, history, and searches…"
                                        NativeBridge.syncTvAccount().fold(
                                            onSuccess = { r ->
                                                statusMsg = "Synced +${r.subscriptionsAdded} subs, +${r.historyAdded} history, +${r.searchesAdded} searches"
                                                onSynced()
                                            },
                                            onFailure = { e -> statusMsg = e.message ?: "Sync failed" }
                                        )
                                        syncing = false
                                    }
                                }
                            },
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        TvButton(
                            label = "Sign Out",
                            onClick = {
                                scope.launch {
                                    NativeBridge.signOutTv()
                                    val fresh = NativeBridge.getAuthStatus().getOrNull() ?: AuthStatusDto()
                                    onAuthUpdated(fresh)
                                    onSynced()
                                    statusMsg = null
                                }
                            }
                        )
                        TvButton(label = "Close", onClick = onDismiss)
                    }
                }

                // ── Mode 2: First-Run Welcome / Guest Choice ──
                showWelcomeGate -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Image(
                            bitmap = logoBitmap,
                            contentDescription = "M. ASSAHTOUT TV",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Welcome to M. ASSAHTOUT TV",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Sign in with Google to sync your personal feed, subscriptions, playlists, and watch history across devices.",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = StColors.TextSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(
                            label = if (requestingCode) "Starting Sign-In…" else "Sign In / Sign Up with Google",
                            selected = true,
                            onClick = { startDeviceFlow(forceNew = false) },
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        TvButton(
                            label = "Continue as Guest",
                            onClick = onContinueAsGuest
                        )
                    }
                }

                // ── Mode 3: Split-Screen OAuth 2.0 TV Device Flow ──
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1.15f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = TvIcons.Account,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = "Sign In or Create Account",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }

                            Text(
                                text = "1. Scan the QR code with your phone camera, or open google.com/device in any browser.",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = StColors.TextPrimary
                            )
                            Text(
                                text = "2. Enter the activation code shown on the right and sign in (or create a Google account).",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = StColors.TextPrimary
                            )
                            Text(
                                text = "3. Your TV connects and syncs automatically once approved.",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = StColors.TextSecondary
                            )

                            when {
                                requestingCode -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = accent,
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.5.dp
                                        )
                                        Text("Requesting Google TV activation code…", fontSize = 14.sp, color = StColors.TextSecondary)
                                    }
                                }
                                errorMsg != null -> {
                                    Text(errorMsg!!, fontSize = 14.sp, color = StColors.Error)
                                }
                                statusMsg != null -> {
                                    Text(statusMsg!!, fontSize = 14.sp, color = StColors.Success, fontWeight = FontWeight.Medium)
                                }
                                deviceCode != null -> {
                                    val mins = remainingSecs / 60
                                    val secs = remainingSecs % 60
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = accent,
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.5.dp
                                        )
                                        Text(
                                            text = "Waiting for approval… (%d:%02d)".format(mins, secs),
                                            fontSize = 14.sp,
                                            color = StColors.LinkBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (errorMsg != null) {
                                    TvButton(
                                        label = "Try Again",
                                        selected = true,
                                        onClick = { if (!requestingCode) startDeviceFlow(forceNew = true) },
                                        modifier = Modifier.focusRequester(primaryFocus)
                                    )
                                    TvButton(
                                        label = if (isFirstRunWelcome) "Continue as Guest" else "Cancel",
                                        onClick = {
                                            if (isFirstRunWelcome) onContinueAsGuest() else onDismiss()
                                        }
                                    )
                                } else {
                                    TvButton(
                                        label = if (requestingCode) "Requesting…" else "Get New Code",
                                        onClick = { if (!requestingCode) startDeviceFlow(forceNew = true) }
                                    )
                                    TvButton(
                                        label = if (isFirstRunWelcome) "Continue as Guest" else "Cancel",
                                        selected = deviceCode != null,
                                        onClick = {
                                            if (isFirstRunWelcome) onContinueAsGuest() else onDismiss()
                                        },
                                        modifier = Modifier.focusRequester(primaryFocus)
                                    )
                                }
                            }
                        }

                        // Right Pane: High-Contrast QR + Oversized Activation Code
                        val dc = deviceCode
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(0.85f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(StColors.Background)
                                .border(BorderStroke(1.dp, StColors.Border), RoundedCornerShape(16.dp))
                                .padding(20.dp)
                        ) {
                            if (dc != null) {
                                QrCodeImage(content = dc.verificationUrl, size = 184.dp)
                                Text(
                                    text = dc.verificationUrl.removePrefix("https://").removePrefix("www."),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StColors.LinkBlue,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(StColors.SurfaceElevated)
                                        .padding(vertical = 12.dp, horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dc.userCode,
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 3.sp,
                                        color = Color.White,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.size(184.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = accent)
                                }
                                Text(
                                    text = "Preparing device code…",
                                    fontSize = 14.sp,
                                    color = StColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
