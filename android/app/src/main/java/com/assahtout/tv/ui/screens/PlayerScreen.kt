package com.assahtout.tv.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.assahtout.tv.R
import com.assahtout.tv.core.AppRuntime
import com.assahtout.tv.core.ChatMessageDto
import com.assahtout.tv.core.CommentDto
import com.assahtout.tv.core.LyricsEngine
import com.assahtout.tv.core.LyricsResult
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.SettingsDto
import com.assahtout.tv.core.TranscriptIndexDto
import com.assahtout.tv.core.TranscriptSearchHitDto
import com.assahtout.tv.core.VideoItemDto
import com.assahtout.tv.core.WatchBundleDto
import com.assahtout.tv.player.ExoPlayerController
import com.assahtout.tv.ui.ErrorPane
import com.assahtout.tv.ui.LoadingPane
import com.assahtout.tv.ui.StColors
import com.assahtout.tv.ui.TvButton
import com.assahtout.tv.ui.TvChip
import com.assahtout.tv.ui.TvCircleIconButton
import com.assahtout.tv.ui.TvIcons
import com.assahtout.tv.ui.TvTextField
import com.assahtout.tv.ui.VideoCard
import com.assahtout.tv.ui.formatCompactCount
import com.assahtout.tv.ui.formatDurationSecs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DrawerTab(val label: String) {
    CONTROLS("Quick Controls"),
    RELATED("Up Next"),
    CHAPTERS("Chapters"),
    INFO("Description & Stats"),
    COMMENTS("Comments"),
    CHAT("Live Chat")
}

private enum class SleepOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    M15("15 min", 15),
    M30("30 min", 30),
    M45("45 min", 45),
    M60("60 min", 60),
    END_OF_VIDEO("End of current video", -1)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(
    initialVideo: VideoItemDto,
    playlistId: String? = null,
    onPlayVideo: (VideoItemDto, String?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { ExoPlayerController(context) }
    val pState by controller.state.collectAsState()

    var currentVideo by remember(initialVideo.id) { mutableStateOf(initialVideo) }
    var bundle by remember { mutableStateOf<WatchBundleDto?>(null) }
    var settings by remember { mutableStateOf(SettingsDto()) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember(currentVideo.id) { mutableIntStateOf(0) }

    var hudVisible by remember { mutableStateOf(true) }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableStateOf(DrawerTab.CONTROLS) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var previewSeekMs by remember { mutableStateOf<Long?>(null) }
    var scrubCommitJob by remember { mutableStateOf<Job?>(null) }

    var isSubscribed by remember { mutableStateOf(false) }
    var rating by remember { mutableIntStateOf(0) }
    var inWatchLater by remember { mutableStateOf(false) }
    var inFavorites by remember { mutableStateOf(false) }

    var comments by remember { mutableStateOf<List<CommentDto>>(emptyList()) }
    var commentsCont by remember { mutableStateOf<String?>(null) }
    var commentsLoading by remember { mutableStateOf(false) }

    var chatMessages by remember { mutableStateOf<List<ChatMessageDto>>(emptyList()) }
    var chatNext by remember { mutableStateOf<String?>(null) }

    var channelSpeedSaved by remember(currentVideo.id) { mutableStateOf(false) }
    var searchOpen by remember(currentVideo.id) { mutableStateOf(false) }
    var transcriptIndex by remember(currentVideo.id) { mutableStateOf<TranscriptIndexDto?>(null) }
    var transcriptLoading by remember(currentVideo.id) { mutableStateOf(false) }
    var transcriptError by remember(currentVideo.id) { mutableStateOf<String?>(null) }
    var searchQuery by remember(currentVideo.id) { mutableStateOf("") }
    var searchHits by remember(currentVideo.id) { mutableStateOf<List<TranscriptSearchHitDto>>(emptyList()) }

    var lyricsOpen by remember(currentVideo.id) { mutableStateOf(false) }
    var lyricsLoading by remember(currentVideo.id) { mutableStateOf(false) }
    var lyricsResult by remember(currentVideo.id) { mutableStateOf<LyricsResult?>(null) }

    // AI Summary (Gemini) — one modal, regenerated on demand
    var summaryOpen by remember(currentVideo.id) { mutableStateOf(false) }
    var summaryLoading by remember(currentVideo.id) { mutableStateOf(false) }
    var summaryText by remember(currentVideo.id) { mutableStateOf<String?>(null) }
    var summaryError by remember(currentVideo.id) { mutableStateOf<String?>(null) }

    var sleepOption by remember { mutableStateOf(SleepOption.OFF) }
    var sleepDeadlineMs by remember { mutableLongStateOf(0L) }
    var sleepRemainingSecs by remember { mutableIntStateOf(0) }
    var sleepDialogOpen by remember { mutableStateOf(false) }
    var sleepTriggered by remember { mutableStateOf(false) }

    // Cinema Ambilight edge colors sampled once per video from thumbnail
    var ambientLeftTarget by remember(currentVideo.id) { mutableStateOf(Color(0xFF1A1A2E)) }
    var ambientRightTarget by remember(currentVideo.id) { mutableStateOf(Color(0xFF1A1A2E)) }
    var ambientTopTarget by remember(currentVideo.id) { mutableStateOf(Color(0xFF222238)) }
    val ambientLeft by animateColorAsState(
        targetValue = if (settings.ambientMode) ambientLeftTarget else Color.Transparent,
        animationSpec = tween(durationMillis = 900),
        label = "ambilight_left"
    )
    val ambientRight by animateColorAsState(
        targetValue = if (settings.ambientMode) ambientRightTarget else Color.Transparent,
        animationSpec = tween(durationMillis = 900),
        label = "ambilight_right"
    )
    val ambientTop by animateColorAsState(
        targetValue = if (settings.ambientMode) ambientTopTarget else Color.Transparent,
        animationSpec = tween(durationMillis = 900),
        label = "ambilight_top"
    )

    LaunchedEffect(currentVideo.id, currentVideo.thumbnail, settings.ambientMode) {
        if (!settings.ambientMode) return@LaunchedEffect
        val thumb = currentVideo.thumbnail.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(thumb)
                    .size(32, 18)
                    .allowHardware(false)
                    .bitmapConfig(Bitmap.Config.ARGB_8888)
                    .build()
                val bmp = (AppRuntime.imageLoader(context).execute(req).drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching
                fun avgEdge(x0: Int, x1: Int, y0: Int, y1: Int): Color {
                    var r = 0L; var g = 0L; var b = 0L; var n = 0L
                    for (y in y0..y1) {
                        for (x in x0..x1) {
                            val px = bmp.getPixel(x.coerceIn(0, bmp.width - 1), y.coerceIn(0, bmp.height - 1))
                            r += (px shr 16) and 0xFF
                            g += (px shr 8) and 0xFF
                            b += px and 0xFF
                            n += 1L
                        }
                    }
                    if (n == 0L) return Color(0xFF1A1A2E)
                    val boost: (Long) -> Float = { v -> ((v.toFloat() / n) / 255f * 1.3f).coerceIn(0.05f, 1f) }
                    return Color(boost(r), boost(g), boost(b), 1f)
                }
                val w = bmp.width
                val h = bmp.height
                ambientLeftTarget = avgEdge(0, (w / 5).coerceAtLeast(1), 0, (h - 1).coerceAtLeast(0))
                ambientRightTarget = avgEdge((w * 4 / 5).coerceAtMost(w - 1), (w - 1).coerceAtLeast(0), 0, (h - 1).coerceAtLeast(0))
                ambientTopTarget = avgEdge(0, (w - 1).coerceAtLeast(0), 0, (h / 4).coerceAtLeast(1))
            }
        }
    }

    val rootFocus = remember { FocusRequester() }
    val drawerFocus = remember { FocusRequester() }
    val quickRowFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val searchResultsFocus = remember { FocusRequester() }
    val lyricsFocus = remember { FocusRequester() }
    val sleepDialogFocus = remember { FocusRequester() }
    val sleepOverlayFocus = remember { FocusRequester() }
    val summaryCloseFocus = remember { FocusRequester() }
    val lyricsListState = rememberLazyListState()
    val accent = MaterialTheme.colorScheme.primary

    fun touchHud() {
        hudVisible = true
        lastInteraction = System.currentTimeMillis()
    }

    fun requestSummary(force: Boolean) {
        summaryOpen = true
        summaryLoading = true
        summaryError = null
        drawerOpen = false
        searchOpen = false
        lyricsOpen = false
        hudVisible = false
        scope.launch {
            NativeBridge.summarizeVideo(currentVideo.id, currentVideo.title, force).fold(
                onSuccess = { text ->
                    summaryText = text
                    summaryLoading = false
                },
                onFailure = { err ->
                    summaryError = err.message ?: "Could not build the summary"
                    summaryLoading = false
                }
            )
        }
    }

    fun closeSummary() {
        summaryOpen = false
        summaryLoading = false
        touchHud()
    }

    fun toggleLyrics() {
        val next = !lyricsOpen
        lyricsOpen = next
        if (next) {
            drawerOpen = false
            searchOpen = false
            hudVisible = false
            if (lyricsResult == null && !lyricsLoading) {
                lyricsLoading = true
                scope.launch {
                    val durSecs = (pState.durationMs / 1000L).takeIf { it > 0L }
                        ?: bundle?.streams?.lengthSecs
                        ?: 0L
                    lyricsResult = LyricsEngine.fetchLyrics(
                        context = context,
                        videoId = currentVideo.id,
                        rawTitle = currentVideo.title,
                        channelName = currentVideo.channelName,
                        durationSecs = durSecs
                    )
                    lyricsLoading = false
                }
            }
        } else {
            touchHud()
        }
    }

    fun applySleepOption(opt: SleepOption) {
        sleepOption = opt
        sleepTriggered = false
        sleepDialogOpen = false
        when {
            opt == SleepOption.OFF -> {
                sleepDeadlineMs = 0L
                sleepRemainingSecs = 0
            }
            opt == SleepOption.END_OF_VIDEO -> {
                sleepDeadlineMs = 0L
                sleepRemainingSecs = 0
            }
            opt.minutes != null && opt.minutes > 0 -> {
                val secs = opt.minutes * 60
                sleepRemainingSecs = secs
                sleepDeadlineMs = System.currentTimeMillis() + secs * 1000L
            }
        }
        touchHud()
    }

    fun openVideoSearch() {
        searchOpen = true
        drawerOpen = false
        hudVisible = true
        val b = bundle ?: return
        if (transcriptIndex == null && !transcriptLoading) {
            if (b.streams.captions.isEmpty()) {
                transcriptError = "No captions available for this video"
                return
            }
            transcriptLoading = true
            transcriptError = null
            scope.launch {
                NativeBridge.fetchTranscript(b.streams.captions, settings.captionsLang).fold(
                    onSuccess = { idx ->
                        transcriptIndex = idx
                        searchHits = idx.segments.take(24).map {
                            TranscriptSearchHitDto(it.startMs, it.durationMs, it.text, 50)
                        }
                        transcriptLoading = false
                    },
                    onFailure = { e ->
                        transcriptError = e.message ?: "Failed to load captions"
                        transcriptLoading = false
                    }
                )
            }
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                searchQuery = spoken
            }
        }
    }

    fun launchInVideoVoice() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a phrase to jump inside video")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            voiceSearchLauncher.launch(intent)
        } else {
            transcriptError = "Voice recognizer unavailable on this device"
        }
    }

    fun playNextVideo() {
        val next = bundle?.watch?.playlist?.items?.let { pl ->
            val idx = pl.indexOfFirst { it.id == currentVideo.id }
            if (idx >= 0 && idx + 1 < pl.size) pl[idx + 1] else null
        } ?: bundle?.watch?.related?.firstNotNullOfOrNull { it.Video }
        if (next != null) {
            scope.launch {
                controller.stopAndSave()
                currentVideo = next
            }
        }
    }

    fun scrubBy(deltaMs: Long, repeatCount: Int) {
        val dur = pState.durationMs.coerceAtLeast(0L)
        if (dur <= 0L) return
        val mult = when {
            repeatCount >= 16 -> 6L
            repeatCount >= 6 -> 3L
            else -> 1L
        }
        val base = previewSeekMs ?: pState.positionMs
        val target = (base + deltaMs * mult).coerceIn(0L, dur)
        previewSeekMs = target
        touchHud()
        if (repeatCount >= 2) {
            controller.seekToMs(target, fast = true)
        }
        scrubCommitJob?.cancel()
        scrubCommitJob = scope.launch {
            delay(140)
            controller.seekToMs(target, fast = false)
            previewSeekMs = null
        }
    }

    val activity = context as? Activity
    DisposableEffect(activity, pState.isPlaying, pState.isBuffering, sleepTriggered) {
        val win = activity?.window
        if (win != null && !sleepTriggered && (pState.isPlaying || pState.isBuffering)) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun exitPlayer() {
        scope.launch {
            controller.stopAndSave()
            onExit()
        }
    }

    fun restoreQuickRowFocus() {
        hudVisible = true
        touchHud()
        scope.launch {
            kotlinx.coroutines.yield()
            kotlinx.coroutines.yield()
            runCatching { quickRowFocus.requestFocus() }
        }
    }

    fun dismissTopOverlay(): Boolean = when {
        sleepTriggered -> {
            sleepTriggered = false
            sleepOption = SleepOption.OFF
            sleepDeadlineMs = 0L
            controller.player.playWhenReady = true
            restoreQuickRowFocus()
            true
        }
        sleepDialogOpen -> {
            sleepDialogOpen = false
            restoreQuickRowFocus()
            true
        }
        summaryOpen -> {
            closeSummary()
            restoreQuickRowFocus()
            true
        }
        lyricsOpen -> {
            lyricsOpen = false
            restoreQuickRowFocus()
            true
        }
        searchOpen -> {
            searchOpen = false
            restoreQuickRowFocus()
            true
        }
        drawerOpen -> {
            drawerOpen = false
            restoreQuickRowFocus()
            true
        }
        else -> false
    }

    BackHandler {
        if (!dismissTopOverlay()) {
            exitPlayer()
        }
    }

    LaunchedEffect(currentVideo.id, reloadNonce) {
        loading = true
        loadError = null
        comments = emptyList()
        commentsCont = null
        chatMessages = emptyList()
        chatNext = null

        settings = NativeBridge.getSettings().getOrDefault(SettingsDto())
        NativeBridge.getWatchBundle(currentVideo.id, playlistId).fold(
            onSuccess = { b ->
                bundle = b
                isSubscribed = b.isSubscribed
                rating = b.rating
                inWatchLater = b.inWatchLater
                inFavorites = b.inFavorites
                chatNext = b.watch.liveChat?.firstOrNull()

                val title = b.watch.title.ifBlank { currentVideo.title }
                val channelName = b.watch.channel.name.ifBlank { currentVideo.channelName }
                val enriched = currentVideo.copy(
                    title = title,
                    channelName = channelName,
                    channelId = b.watch.channel.id.ifBlank { currentVideo.channelId },
                    channelAvatar = b.watch.channel.avatar ?: currentVideo.channelAvatar,
                    thumbnail = b.dearrowThumbnailUrl ?: currentVideo.thumbnail,
                    durationSecs = b.streams.lengthSecs.takeIf { it > 0 } ?: currentVideo.durationSecs,
                    isLive = b.watch.isLive
                )
                currentVideo = enriched

                val capLang = if (settings.captionsEnabled) {
                    if (settings.captionsLang == "original") b.streams.originalLanguage else settings.captionsLang
                } else null

                val initSpeed = (b.channelSpeed ?: settings.defaultSpeed).toFloat().coerceIn(0.25f, 3.0f)
                channelSpeedSaved = b.channelSpeed != null && kotlin.math.abs(b.channelSpeed - 1.0) > 0.01
                val initSkipSilence = b.channelSkipSilence ?: false

                controller.load(
                    video = enriched,
                    plan = b.playback,
                    segments = b.segments,
                    resumeSecs = b.resumeSecs,
                    initialSpeed = initSpeed,
                    settings = settings,
                    selectedQuality = settings.defaultQuality,
                    selectedCodec = settings.codecPref,
                    captionsLang = capLang,
                    audioOnly = settings.audioOnly,
                    highlights = b.highlights,
                    skipSilence = initSkipSilence
                )
                NativeBridge.recordWatchStart(enriched, b.streams.lengthSecs.toDouble())
                loading = false
                touchHud()
            },
            onFailure = { e ->
                loadError = e.message ?: "Failed to load video"
                loading = false
            }
        )
    }

    // Auto-hide HUD when playing and overlays closed
    LaunchedEffect(hudVisible, drawerOpen, searchOpen, pState.isPlaying, lastInteraction) {
        if (hudVisible && !drawerOpen && !searchOpen && pState.isPlaying) {
            delay(settings.controlsHideMs.coerceAtLeast(2500L))
            if (!drawerOpen && !searchOpen && pState.isPlaying && System.currentTimeMillis() - lastInteraction >= 2400L) {
                hudVisible = false
            }
        }
    }

    // Re-index / search transcript via Rust engine off-thread as query updates
    LaunchedEffect(searchOpen, searchQuery, transcriptIndex) {
        val idx = transcriptIndex ?: return@LaunchedEffect
        if (!searchOpen) return@LaunchedEffect
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchHits = idx.segments.take(24).map {
                TranscriptSearchHitDto(it.startMs, it.durationMs, it.text, 50)
            }
        } else {
            delay(90)
            NativeBridge.searchTranscript(idx.segments, q).onSuccess { hits ->
                searchHits = hits
            }
        }
    }

    // Timed Sleep Timer countdown
    LaunchedEffect(sleepOption, sleepDeadlineMs, sleepTriggered) {
        if (sleepTriggered || sleepOption == SleepOption.OFF || sleepOption == SleepOption.END_OF_VIDEO) return@LaunchedEffect
        while (!sleepTriggered && sleepDeadlineMs > 0L) {
            val rem = ((sleepDeadlineMs - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
            sleepRemainingSecs = rem
            if (rem <= 0) {
                controller.player.playWhenReady = false
                hudVisible = false
                drawerOpen = false
                searchOpen = false
                lyricsOpen = false
                sleepDialogOpen = false
                sleepTriggered = true
                break
            }
            delay(1000L)
        }
    }

    // Autoplay next video when ended (or trigger End-of-Video Sleep Timer first)
    LaunchedEffect(pState.isEnded) {
        if (pState.isEnded && sleepOption == SleepOption.END_OF_VIDEO && !sleepTriggered) {
            controller.player.playWhenReady = false
            sleepOption = SleepOption.OFF
            sleepDeadlineMs = 0L
            hudVisible = false
            drawerOpen = false
            searchOpen = false
            lyricsOpen = false
            sleepDialogOpen = false
            sleepTriggered = true
            return@LaunchedEffect
        }
        if (pState.isEnded && settings.autoplayNext && !pState.loopVideo) {
            val next = bundle?.watch?.playlist?.items?.let { pl ->
                val idx = pl.indexOfFirst { it.id == currentVideo.id }
                if (idx >= 0 && idx + 1 < pl.size) pl[idx + 1] else null
            } ?: bundle?.watch?.related?.firstNotNullOfOrNull { it.Video }
            if (next != null) {
                controller.stopAndSave()
                currentVideo = next
            }
        }
    }

    // Poll live chat when chat tab is open
    LaunchedEffect(drawerOpen, drawerTab, chatNext) {
        if (drawerOpen && drawerTab == DrawerTab.CHAT) {
            val tok = chatNext ?: return@LaunchedEffect
            NativeBridge.getLiveChat(tok).onSuccess { batch ->
                chatMessages = (chatMessages + batch.messages).takeLast(120)
                chatNext = batch.next
                delay(batch.timeoutMs.coerceIn(2000L, 10_000L))
            }
        }
    }

    // Load initial comments when Comments tab is selected
    LaunchedEffect(drawerOpen, drawerTab) {
        if (drawerOpen && drawerTab == DrawerTab.COMMENTS && comments.isEmpty() && !commentsLoading) {
            val tok = bundle?.watch?.commentsToken ?: return@LaunchedEffect
            commentsLoading = true
            NativeBridge.getComments(tok).onSuccess { cp ->
                comments = cp.comments
                commentsCont = cp.continuation
            }
            commentsLoading = false
        }
    }

    LaunchedEffect(drawerOpen, searchOpen, lyricsOpen, sleepDialogOpen, sleepTriggered) {
        when {
            sleepTriggered -> runCatching { sleepOverlayFocus.requestFocus() }
            sleepDialogOpen -> runCatching { sleepDialogFocus.requestFocus() }
            lyricsOpen -> runCatching { lyricsFocus.requestFocus() }
            searchOpen -> runCatching { searchFocus.requestFocus() }
            drawerOpen -> runCatching { drawerFocus.requestFocus() }
            else -> runCatching { rootFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Pause immediately on main thread and persist watch stop on appScope so composition disposal never cancels it.
            if (!com.assahtout.tv.player.ExoPlayerHolder.keepBackgroundAudio) {
                controller.player.pause()
            }
            com.assahtout.tv.AssahtoutApp.instance.appScope.launch { controller.stopAndSave() }
            controller.disposeListenerOnly()
        }
    }

    fun switchFormat(
        quality: Int = pState.selectedQuality,
        codec: String = pState.selectedCodec,
        captionsLang: String? = pState.captionsLang,
        audioOnly: Boolean = pState.audioOnly
    ) {
        val b = bundle ?: return
        scope.launch {
            NativeBridge.resolvePlayback(currentVideo.id, quality, codec, null, audioOnly).onSuccess { plan ->
                val cur = controller.state.value
                val resumeAt = controller.player.currentPosition.coerceAtLeast(0L) / 1000.0
                controller.load(
                    video = currentVideo,
                    plan = plan,
                    segments = b.segments,
                    resumeSecs = resumeAt,
                    initialSpeed = cur.speed,
                    settings = settings,
                    selectedQuality = quality,
                    selectedCodec = codec,
                    captionsLang = captionsLang,
                    audioOnly = audioOnly,
                    highlights = b.highlights,
                    highlightsMode = cur.highlightsMode,
                    skipSilence = cur.skipSilenceEnabled
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onKeyEvent { ev ->
                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
                if (sleepTriggered) {
                    dismissTopOverlay()
                    return@onKeyEvent true
                }
                if (sleepDialogOpen || summaryOpen || lyricsOpen || searchOpen || drawerOpen) {
                    if (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                        dismissTopOverlay()
                        return@onKeyEvent true
                    }
                    return@onKeyEvent false
                }
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_SEARCH -> {
                        openVideoSearch()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        controller.togglePlayPause()
                        touchHud()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        controller.player.playWhenReady = true
                        touchHud()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        controller.player.playWhenReady = false
                        touchHud()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        playNextVideo()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        controller.seekToMs(0L)
                        touchHud()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        scrubBy(-(settings.seekStep * 1000.0).toLong(), ev.nativeKeyEvent.repeatCount)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        scrubBy((settings.seekStep * 1000.0).toLong(), ev.nativeKeyEvent.repeatCount)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        drawerTab = DrawerTab.RELATED
                        drawerOpen = true
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        touchHud()
                        runCatching { quickRowFocus.requestFocus() }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (drawerOpen) {
                            drawerOpen = false
                        } else {
                            hudVisible = !hudVisible
                            lastInteraction = System.currentTimeMillis()
                        }
                    },
                    onDoubleTap = { controller.togglePlayPause() }
                )
            }
    ) {
        when {
            loading -> LoadingPane("Resolving stream & SponsorBlock…")
            loadError != null -> ErrorPane(loadError!!, onRetry = { reloadNonce++ })
            else -> {
                // 1. Video Surface (or Audio-Only Cover)
                if (pState.audioOnly) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AsyncImage(
                                model = currentVideo.thumbnail,
                                contentDescription = currentVideo.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(320.dp, 180.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Text("Audio-Only Mode (Background Enabled)", color = accent, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(currentVideo.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            (LayoutInflater.from(ctx).inflate(R.layout.exo_surface_view, null, false) as PlayerView).apply {
                                isFocusable = false
                                isFocusableInTouchMode = false
                                resizeMode = pState.resizeMode
                                player = controller.player
                                tag = settings
                                applyCaptionStyle(this, settings)
                            }
                        },
                        update = { pv ->
                            if (pv.player !== controller.player) pv.player = controller.player
                            if (pv.resizeMode != pState.resizeMode) pv.resizeMode = pState.resizeMode
                            if (pv.tag != settings) {
                                pv.tag = settings
                                applyCaptionStyle(pv, settings)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 1b. Dynamic Cinema Ambilight edge aura (radial low-CPU glow along cinema margins)
                if (settings.ambientMode) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(1f)
                    ) {
                        val edgeRadius = size.maxDimension * 0.55f
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(ambientLeft.copy(alpha = 0.24f), Color.Transparent),
                                center = Offset(0f, size.height * 0.5f),
                                radius = edgeRadius
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(ambientRight.copy(alpha = 0.24f), Color.Transparent),
                                center = Offset(size.width, size.height * 0.5f),
                                radius = edgeRadius
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(ambientTop.copy(alpha = 0.20f), Color.Transparent),
                                center = Offset(size.width * 0.5f, 0f),
                                radius = edgeRadius * 0.9f
                            )
                        )
                    }
                }

                // 2. Buffering / Error indicator
                if (pState.isBuffering) {
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        LoadingPane("")
                    }
                }
                pState.error?.let { err ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                            .padding(20.dp)
                    ) {
                        Text(err, color = StColors.Error, fontSize = 15.sp)
                    }
                }

                // 3. SponsorBlock Auto-Skip Toast
                pState.skipToast?.let { msg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(24.dp)
                            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(msg, color = Color(0xFF4ADE80), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }

                // 4. Stats for Nerds Overlay
                if (pState.statsForNerds) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(24.dp)
                            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Stats for Nerds", color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                        Text("Video ID: ${currentVideo.id}  |  Source: ${pState.streamSource}", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Resolution: ${pState.videoWidth}x${pState.videoHeight} @ ${"%.1f".format(pState.videoFps)} fps (${pState.qualityLabel})", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Video Codec: ${pState.videoCodec.ifBlank { "unknown" }}  (${pState.videoBitrate / 1000} kbps)", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Audio Codec: ${pState.audioCodec.ifBlank { "embedded/HLS" }}  (${pState.audioBitrate / 1000} kbps)", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Text("Dropped Frames: ${pState.droppedFrames}  |  Buffer: ${"%.1f".format(pState.bufferHealthSecs)}s  |  Speed: ${pState.speed}x", color = Color.White, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }

                // 4b. Active Highlights HUD Pill (always accessible while Highlights mode is ON)
                if (pState.highlightsMode && pState.highlights.isNotEmpty() && !searchOpen) {
                    val activePk = pState.highlights.firstOrNull { it.index == pState.activeHighlightIndex }
                        ?: pState.highlights.first()
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 74.dp, end = 28.dp)
                            .background(Color(0xE6181818), RoundedCornerShape(22.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append("⚡ Highlight ${activePk.index}/${activePk.total}")
                                activePk.label?.let { append(" • $it") }
                            },
                            color = Color(0xFFFFD54F),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TvButton(label = "Prev", onClick = { controller.jumpHighlight(-1); touchHud() })
                        TvButton(label = "Next", onClick = { controller.jumpHighlight(1); touchHud() })
                        TvButton(label = "Exit", onClick = { controller.toggleHighlights(); touchHud() })
                    }
                }

                // 5. Official YouTube TV (Cobalt) Player OSD & Up-Next / Controls Shelf
                if ((hudVisible || drawerOpen) && !searchOpen && !lyricsOpen && !sleepDialogOpen && !sleepTriggered) {
                    val b = bundle
                    val posSecs = pState.positionMs / 1000.0
                    val activeChapter = remember(b?.watch?.chapters, pState.positionMs) {
                        b?.watch?.chapters?.lastOrNull { it.start <= posSecs }
                    }
                    var scrubFocused by remember { mutableStateOf(false) }
                    val trackHeight by animateDpAsState(
                        targetValue = if (scrubFocused) 8.dp else 4.dp,
                        animationSpec = tween(durationMillis = 120),
                        label = "scrub_track_h"
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top gradient (no boxy header card)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xD9000000), Color.Transparent)
                                    )
                                )
                        )
                        // Bottom gradient (smooth Cobalt fade)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (drawerOpen) 420.dp else 240.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            Color(0xD9000000),
                                            Color(0xF20F0F0F)
                                        )
                                    )
                                )
                        )

                        // Top-Left Title + Muted Channel, Video Meta & Return YouTube Dislike Ratio Bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.74f)
                                .align(Alignment.TopStart)
                                .padding(horizontal = 36.dp, vertical = 26.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = currentVideo.title,
                                color = StColors.TextPrimary,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                append(currentVideo.channelName)
                                b?.watch?.viewsText?.takeIf { it.isNotBlank() }?.let { append("  •  $it") }
                                b?.watch?.dateText?.takeIf { it.isNotBlank() }?.let { append("  •  $it") }
                                if (channelSpeedSaved || kotlin.math.abs(pState.speed - 1.0f) > 0.01f) {
                                    append("  •  ${"%.2f".format(pState.speed)}x")
                                }
                                if (pState.qualityLabel.isNotBlank()) {
                                    append("  •  ${pState.qualityLabel}")
                                }
                            }
                            Text(
                                text = sub,
                                color = StColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            b?.votes?.let { v ->
                                val totalVotes = (v.likes + v.dislikes).coerceAtLeast(1L)
                                val likeRatio = (v.likes.toFloat() / totalVotes.toFloat()).coerceIn(0f, 1f)
                                Spacer(Modifier.height(2.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "👍 ${formatCompactCount(v.likes)}   •   👎 ${formatCompactCount(v.dislikes)}",
                                        color = StColors.TextPrimary.copy(alpha = 0.88f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(160.dp)
                                            .height(2.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(Color(0xFF444444))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(likeRatio)
                                                .height(2.dp)
                                                .background(Color.White)
                                        )
                                    }
                                }
                            }
                        }

                        // Top-Right Active Sleep Timer Indicator Pill
                        if (sleepOption != SleepOption.OFF) {
                            val badgeText = when (sleepOption) {
                                SleepOption.END_OF_VIDEO -> "Sleep: End of video"
                                else -> {
                                    val mins = ((sleepRemainingSecs + 59) / 60).coerceAtLeast(1)
                                    "Sleep: ${mins}m"
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(horizontal = 36.dp, vertical = 26.dp)
                                    .background(StColors.OsdButtonBg, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    color = StColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Bottom Timeline + Circular Cobalt OSD Actions / Up Next Shelf
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 36.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val durMs = pState.durationMs.coerceAtLeast(1L)
                            val displayPosMs = previewSeekMs ?: pState.positionMs
                            val frac = (displayPosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                            val bufFrac = (pState.bufferedMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val timeText = when {
                                    currentVideo.isLive -> "LIVE"
                                    else -> "${formatDurationSecs(displayPosMs / 1000)} / ${formatDurationSecs(pState.durationMs / 1000)}"
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (currentVideo.isLive) {
                                        Box(
                                            modifier = Modifier
                                                .background(StColors.YouTubeRed, RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        Text(
                                            text = timeText,
                                            color = if (previewSeekMs != null || scrubFocused) Color.White else StColors.TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    activeChapter?.let { ch ->
                                        Text(
                                            text = "•  ${ch.title}",
                                            color = StColors.TextSecondary,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = if (drawerOpen) "Back to close" else "Down for Up Next",
                                    color = StColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            // Focusable Sleek YouTube Red Scrubber Track (4dp normal, 8dp focused + white thumb)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp)
                                    .onFocusChanged { scrubFocused = it.isFocused }
                                    .onKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                            when (ev.nativeKeyEvent.keyCode) {
                                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                    scrubBy(-(settings.seekStep * 1000.0).toLong(), ev.nativeKeyEvent.repeatCount)
                                                    true
                                                }
                                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                    scrubBy((settings.seekStep * 1000.0).toLong(), ev.nativeKeyEvent.repeatCount)
                                                    true
                                                }
                                                else -> false
                                            }
                                        } else false
                                    }
                                    .focusable()
                                    .pointerInput(durMs) {
                                        detectTapGestures { offset ->
                                            val pct = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            controller.seekToMs((pct * durMs).toLong())
                                            touchHud()
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Canvas(modifier = Modifier.fillMaxWidth().height(trackHeight)) {
                                    val w = size.width
                                    val h = size.height
                                    drawRoundRect(
                                        color = Color(0x40FFFFFF),
                                        size = Size(w, h),
                                        cornerRadius = CornerRadius(h / 2, h / 2)
                                    )
                                    drawRoundRect(
                                        color = Color(0x70FFFFFF),
                                        size = Size(w * bufFrac, h),
                                        cornerRadius = CornerRadius(h / 2, h / 2)
                                    )
                                    val durSec = durMs / 1000.0
                                    if (durSec > 0.0 && settings.showHeatmap) {
                                        for (pt in b?.watch?.heatmap.orEmpty()) {
                                            if (pt.size >= 3) {
                                                val hx = ((pt[0] / durSec).toFloat().coerceIn(0f, 1f)) * w
                                                val hw = ((pt[1] / durSec).toFloat().coerceAtLeast(0.004f)) * w
                                                val barH = (pt[2].toFloat().coerceIn(0.05f, 1f)) * 16.dp.toPx()
                                                drawRect(
                                                    color = Color(0x38FFFFFF),
                                                    topLeft = Offset(hx, -barH - 2f),
                                                    size = Size(hw, barH)
                                                )
                                            }
                                        }
                                    }
                                    if (durSec > 0.0 && pState.sponsorBlockEnabled) {
                                        for (seg in b?.segments.orEmpty()) {
                                            if (seg.userAction == "off") continue
                                            val sx = ((seg.start / durSec).toFloat().coerceIn(0f, 1f)) * w
                                            val ex = ((seg.end / durSec).toFloat().coerceIn(0f, 1f)) * w
                                            if (ex > sx) {
                                                drawRect(
                                                    color = Color((0xFF000000L or (seg.color and 0xFFFFFFL)).toInt()),
                                                    topLeft = Offset(sx, 0f),
                                                    size = Size((ex - sx).coerceAtLeast(3f), h)
                                                )
                                            }
                                        }
                                    }
                                    if (durMs > 0L && pState.highlights.isNotEmpty()) {
                                        val markerColor = if (pState.highlightsMode) Color(0xFFFFD54F) else Color(0xCCFFB300)
                                        for (pk in pState.highlights) {
                                            val sx = (pk.startMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) * w
                                            val ex = (pk.endMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) * w
                                            if (ex > sx) {
                                                drawRect(
                                                    color = markerColor,
                                                    topLeft = Offset(sx, 0f),
                                                    size = Size((ex - sx).coerceAtLeast(4f), h)
                                                )
                                            }
                                        }
                                    }
                                    drawRoundRect(
                                        color = StColors.YouTubeRed,
                                        size = Size(w * frac, h),
                                        cornerRadius = CornerRadius(h / 2, h / 2)
                                    )
                                    drawCircle(
                                        color = Color.White,
                                        radius = if (scrubFocused || previewSeekMs != null) 8.dp.toPx() else 5.dp.toPx(),
                                        center = Offset(w * frac, h / 2)
                                    )
                                }
                            }

                            if (!drawerOpen) {
                                // Official YouTube TV Circular 44.dp Action Row
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    item(key = "osd_play", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = if (pState.isPlaying) TvIcons.Pause else TvIcons.Play,
                                            label = if (pState.isPlaying) "Pause" else "Play",
                                            onClick = { controller.togglePlayPause(); touchHud() },
                                            modifier = Modifier.focusRequester(quickRowFocus),
                                            showLabelAlways = true
                                        )
                                    }
                                    currentVideo.channelId?.takeIf { it.isNotBlank() }?.let { cid ->
                                        item(key = "osd_channel", contentType = "osd_btn") {
                                            TvCircleIconButton(
                                                icon = TvIcons.Account,
                                                label = "Channel",
                                                onClick = {
                                                    scope.launch {
                                                        controller.stopAndSave()
                                                        onOpenChannel(cid)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    item(key = "osd_summary", contentType = "osd_btn") {
                                    TvCircleIconButton(
                                        icon = TvIcons.Bolt,
                                        label = "AI Summary",
                                        selected = summaryOpen,
                                        onClick = {
                                            touchHud()
                                            requestSummary(false)
                                        }
                                    )
                                }
                                item(key = "osd_captions", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Captions,
                                            label = if (pState.captionsLang != null) "CC: ${pState.captionsLang}" else "Captions",
                                            selected = pState.captionsLang != null,
                                            onClick = { drawerTab = DrawerTab.CONTROLS; drawerOpen = true }
                                        )
                                    }
                                    item(key = "osd_quality", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Tune,
                                            label = pState.qualityLabel.ifBlank { "Quality" },
                                            onClick = { drawerTab = DrawerTab.CONTROLS; drawerOpen = true }
                                        )
                                    }
                                    item(key = "osd_speed", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Speed,
                                            label = "${"%.2g".format(pState.speed)}x",
                                            selected = kotlin.math.abs(pState.speed - 1.0f) > 0.01f,
                                            onClick = { drawerTab = DrawerTab.CONTROLS; drawerOpen = true }
                                        )
                                    }
                                    if (pState.highlights.isNotEmpty()) {
                                        item(key = "osd_highlights", contentType = "osd_btn") {
                                            TvCircleIconButton(
                                                icon = TvIcons.Bolt,
                                                label = if (pState.highlightsMode) "Highlights ON" else "Highlights",
                                                selected = pState.highlightsMode,
                                                onClick = { controller.toggleHighlights(); touchHud() }
                                            )
                                        }
                                    }
                                    item(key = "osd_skip_silence", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.SkipSilence,
                                            label = if (pState.skipSilenceEnabled) "Silence ON" else "Skip Silence",
                                            selected = pState.skipSilenceEnabled,
                                            onClick = {
                                                val next = !pState.skipSilenceEnabled
                                                controller.setSkipSilence(next)
                                                val cid = currentVideo.channelId.orEmpty()
                                                if (cid.isNotEmpty()) {
                                                    scope.launch { NativeBridge.setChannelSkipSilence(cid, next) }
                                                }
                                                touchHud()
                                            }
                                        )
                                    }
                                    item(key = "osd_transcript", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Search,
                                            label = "Transcript",
                                            selected = searchOpen,
                                            onClick = { openVideoSearch() }
                                        )
                                    }
                                    item(key = "osd_lyrics", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Lyrics,
                                            label = "Lyrics",
                                            selected = lyricsOpen,
                                            onClick = { toggleLyrics() }
                                        )
                                    }
                                    item(key = "osd_sleep_timer", contentType = "osd_btn") {
                                        val sleepLbl = when (sleepOption) {
                                            SleepOption.OFF -> "Sleep Timer"
                                            SleepOption.END_OF_VIDEO -> "End Video"
                                            else -> "${((sleepRemainingSecs + 59) / 60).coerceAtLeast(1)}m"
                                        }
                                        TvCircleIconButton(
                                            icon = TvIcons.Bedtime,
                                            label = sleepLbl,
                                            selected = sleepOption != SleepOption.OFF,
                                            onClick = { sleepDialogOpen = true; touchHud() }
                                        )
                                    }
                                    item(key = "osd_audio_only", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.Headphones,
                                            label = if (pState.audioOnly) "Audio ON" else "Audio Only",
                                            selected = pState.audioOnly,
                                            onClick = { switchFormat(audioOnly = !pState.audioOnly) }
                                        )
                                    }
                                    item(key = "osd_like", contentType = "osd_btn") {
                                        TvCircleIconButton(
                                            icon = TvIcons.ThumbUp,
                                            label = if (rating == 1) "Liked" else "Like",
                                            selected = rating == 1,
                                            onClick = {
                                                val next = if (rating == 1) 0 else 1
                                                rating = next
                                                scope.launch { NativeBridge.setVideoRating(currentVideo.id, next) }
                                                touchHud()
                                            }
                                        )
                                    }
                                }
                            } else {
                                // Smooth Bottom Up-Next Shelf & Power Controls Tabs (Zero Opaque Box)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val tabs = buildList {
                                        add(DrawerTab.RELATED)
                                        add(DrawerTab.CONTROLS)
                                        if (!b?.watch?.chapters.isNullOrEmpty()) add(DrawerTab.CHAPTERS)
                                        add(DrawerTab.INFO)
                                        if (!settings.hideComments && b?.watch?.commentsToken != null) add(DrawerTab.COMMENTS)
                                        if (b?.watch?.liveChat != null) add(DrawerTab.CHAT)
                                    }
                                    items(tabs, key = { it.name }) { tab ->
                                        TvChip(
                                            label = tab.label,
                                            selected = drawerTab == tab,
                                            onClick = { drawerTab = tab },
                                            modifier = if (tab == DrawerTab.RELATED) Modifier.focusRequester(drawerFocus) else Modifier
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(255.dp)
                                        .padding(top = 6.dp)
                                ) {
                                    when (drawerTab) {
                                        DrawerTab.CONTROLS -> {
                                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                item {
                                                    Text("Quality", color = StColors.TextSecondary, fontSize = 12.sp)
                                                    Spacer(Modifier.height(4.dp))
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        val qualities = listOf(0 to "Auto", 4320 to "4320p", 2160 to "2160p 4K", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")
                                                        items(qualities) { (q, lbl) ->
                                                            TvButton(
                                                                label = lbl,
                                                                selected = pState.selectedQuality == q,
                                                                onClick = { switchFormat(quality = q) }
                                                            )
                                                        }
                                                    }
                                                }
                                                item {
                                                    Text("Codec & Speed", color = StColors.TextSecondary, fontSize = 12.sp)
                                                    Spacer(Modifier.height(4.dp))
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        for ((c, lbl) in listOf("av1" to "AV1", "vp9" to "VP9", "h264" to "H.264")) {
                                                            item {
                                                                TvButton(
                                                                    label = lbl,
                                                                    selected = pState.selectedCodec == c,
                                                                    onClick = { switchFormat(codec = c) }
                                                                )
                                                            }
                                                        }
                                                        for (sp in listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) {
                                                            item {
                                                                TvButton(
                                                                    label = "${sp}x",
                                                                    selected = pState.speed == sp,
                                                                    onClick = {
                                                                        controller.setSpeed(sp)
                                                                        val cid = currentVideo.channelId.orEmpty()
                                                                        if (settings.rememberSpeedPerChannel && cid.isNotEmpty()) {
                                                                            channelSpeedSaved = kotlin.math.abs(sp - 1.0f) > 0.01f
                                                                            scope.launch { NativeBridge.setChannelSpeed(cid, sp.toDouble()) }
                                                                        }
                                                                    }
                                                                )
                                                            }
                                                        }
                                                        if (channelSpeedSaved || kotlin.math.abs(pState.speed - 1.0f) > 0.01f) {
                                                            item {
                                                                TvButton(
                                                                    label = "Reset 1.0x (Channel)",
                                                                    onClick = {
                                                                        controller.setSpeed(1.0f)
                                                                        channelSpeedSaved = false
                                                                        val cid = currentVideo.channelId.orEmpty()
                                                                        if (cid.isNotEmpty()) {
                                                                            scope.launch { NativeBridge.clearChannelSpeed(cid) }
                                                                        }
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                item {
                                                    Text("Captions & Player Modes", color = StColors.TextSecondary, fontSize = 12.sp)
                                                    Spacer(Modifier.height(4.dp))
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        item {
                                                            TvButton(
                                                                label = "CC: Off",
                                                                selected = pState.captionsLang == null,
                                                                onClick = { switchFormat(captionsLang = null) }
                                                            )
                                                        }
                                                        items(b?.playback?.captions.orEmpty().take(8)) { cap ->
                                                            TvButton(
                                                                label = "CC: ${cap.name}",
                                                                selected = pState.captionsLang == cap.lang,
                                                                onClick = { switchFormat(captionsLang = cap.lang) }
                                                            )
                                                        }
                                                    }
                                                }
                                                item {
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        item {
                                                            TvButton(
                                                                label = "Audio-Only: ${if (pState.audioOnly) "ON" else "OFF"}",
                                                                selected = pState.audioOnly,
                                                                onClick = { switchFormat(audioOnly = !pState.audioOnly) }
                                                            )
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = "Stats for Nerds",
                                                                selected = pState.statsForNerds,
                                                                onClick = { controller.toggleStatsForNerds() }
                                                            )
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = "SponsorBlock: ${if (pState.sponsorBlockEnabled) "ON" else "OFF"}",
                                                                selected = pState.sponsorBlockEnabled,
                                                                onClick = { controller.toggleSponsorBlock() }
                                                            )
                                                        }
                                                        item {
                                                            val rLbl = when (pState.resizeMode) {
                                                                AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                                                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                                                                else -> "Fit"
                                                            }
                                                            TvButton(label = "Aspect: $rLbl", onClick = { controller.cycleResizeMode() })
                                                        }
                                                         item {
                                                            TvButton(
                                                                label = "Skip Silence: ${if (pState.skipSilenceEnabled) "ON" else "OFF"}",
                                                                selected = pState.skipSilenceEnabled,
                                                                onClick = {
                                                                    val next = !pState.skipSilenceEnabled
                                                                    controller.setSkipSilence(next)
                                                                    val cid = currentVideo.channelId.orEmpty()
                                                                    if (cid.isNotEmpty()) {
                                                                        scope.launch { NativeBridge.setChannelSkipSilence(cid, next) }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        if (pState.highlights.isNotEmpty()) {
                                                            item {
                                                                TvButton(
                                                                    label = if (pState.highlightsMode) "⚡ Highlights: ON" else "⚡ Highlights: OFF",
                                                                    selected = pState.highlightsMode,
                                                                    onClick = {
                                                                        controller.toggleHighlights()
                                                                        drawerOpen = false
                                                                    }
                                                                )
                                                            }
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = "🔍 Search in Video",
                                                                onClick = { openVideoSearch() }
                                                            )
                                                        }
                                                        item {
                                                            TvButton(label = "Loop: ${if (pState.loopVideo) "ON" else "OFF"}", selected = pState.loopVideo, onClick = { controller.toggleLoop() })
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = "Ambilight: ${if (settings.ambientMode) "ON" else "OFF"}",
                                                                selected = settings.ambientMode,
                                                                onClick = {
                                                                    val next = settings.copy(ambientMode = !settings.ambientMode)
                                                                    settings = next
                                                                    scope.launch { NativeBridge.updateSettings(next) }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                                item {
                                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        item {
                                                            TvButton(
                                                                label = if (rating == 1) "Liked" else "Like",
                                                                selected = rating == 1,
                                                                onClick = {
                                                                    val next = if (rating == 1) 0 else 1
                                                                    rating = next
                                                                    scope.launch { NativeBridge.setVideoRating(currentVideo.id, next) }
                                                                }
                                                            )
                                                        }
                                                        item {
                                                            val dis = b?.votes?.dislikes?.let { " (${formatCompactCount(it)})" } ?: ""
                                                            TvButton(
                                                                label = "Dislike$dis",
                                                                selected = rating == -1,
                                                                onClick = {
                                                                    val next = if (rating == -1) 0 else -1
                                                                    rating = next
                                                                    scope.launch { NativeBridge.setVideoRating(currentVideo.id, next) }
                                                                }
                                                            )
                                                        }
                                                        item {
                                                            val cid = currentVideo.channelId.orEmpty()
                                                            TvButton(
                                                                label = if (isSubscribed) "Subscribed" else "Subscribe",
                                                                selected = isSubscribed,
                                                                onClick = {
                                                                    if (cid.isNotEmpty()) {
                                                                        scope.launch {
                                                                            if (isSubscribed) {
                                                                                NativeBridge.unsubscribe(cid)
                                                                                isSubscribed = false
                                                                            } else {
                                                                                NativeBridge.subscribe(cid, currentVideo.channelName, currentVideo.channelAvatar)
                                                                                isSubscribed = true
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = if (inWatchLater) "In Watch Later" else "+ Watch Later",
                                                                selected = inWatchLater,
                                                                onClick = {
                                                                    scope.launch {
                                                                        val pls = NativeBridge.getLocalPlaylists().getOrDefault(emptyList())
                                                                        pls.firstOrNull { it.protected && it.name == "Watch later" }?.let { wl ->
                                                                            NativeBridge.togglePlaylistItem(wl.id, currentVideo).onSuccess { inWatchLater = it }
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        item {
                                                            TvButton(
                                                                label = if (inFavorites) "Favorited" else "+ Favorite",
                                                                selected = inFavorites,
                                                                onClick = {
                                                                    scope.launch {
                                                                        val pls = NativeBridge.getLocalPlaylists().getOrDefault(emptyList())
                                                                        pls.firstOrNull { it.protected && it.name == "Favorites" }?.let { fav ->
                                                                            NativeBridge.togglePlaylistItem(fav.id, currentVideo).onSuccess { inFavorites = it }
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        DrawerTab.RELATED -> {
                                            val list = b?.watch?.playlist?.items?.takeIf { it.isNotEmpty() }
                                                ?: b?.watch?.related?.mapNotNull { it.Video }.orEmpty()
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                contentPadding = PaddingValues(vertical = 4.dp)
                                            ) {
                                                items(list, key = { it.id }, contentType = { "video_card" }) { vid ->
                                                    VideoCard(
                                                        video = vid,
                                                        onClick = {
                                                            drawerOpen = false
                                                            scope.launch {
                                                                controller.stopAndSave()
                                                                currentVideo = vid
                                                            }
                                                        },
                                                        modifier = Modifier.width(252.dp)
                                                    )
                                                }
                                            }
                                        }
                                        DrawerTab.CHAPTERS -> {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                items(b?.watch?.chapters.orEmpty()) { ch ->
                                                    TvButton(
                                                        label = "${formatDurationSecs(ch.start.toLong())} • ${ch.title}",
                                                        selected = activeChapter == ch,
                                                        onClick = {
                                                            controller.seekToMs((ch.start * 1000.0).toLong())
                                                            drawerOpen = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        DrawerTab.INFO -> {
                                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                item {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        AsyncImage(
                                                            model = b?.watch?.channel?.avatar,
                                                            contentDescription = b?.watch?.channel?.name,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.size(40.dp).clip(CircleShape)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(b?.watch?.channel?.name.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold)
                                                            Text(b?.watch?.channel?.subscribersText.orEmpty(), color = StColors.TextSecondary, fontSize = 12.sp)
                                                        }
                                                        b?.watch?.channel?.id?.takeIf { it.isNotEmpty() }?.let { cid ->
                                                            TvButton(label = "Open Channel", onClick = {
                                                                scope.launch {
                                                                    controller.stopAndSave()
                                                                    onOpenChannel(cid)
                                                                }
                                                            })
                                                        }
                                                    }
                                                }
                                                item {
                                                    val stats = buildString {
                                                        append("${b?.watch?.viewsText.orEmpty()}  •  ${b?.watch?.dateText.orEmpty()}")
                                                        b?.votes?.let { v ->
                                                            append("  •  👍 ${formatCompactCount(v.likes)}  •  👎 ${formatCompactCount(v.dislikes)}")
                                                        }
                                                    }
                                                    Text(stats, color = StColors.TextSecondary, fontSize = 13.sp)
                                                    b?.votes?.let { v ->
                                                        val totalVotes = (v.likes + v.dislikes).coerceAtLeast(1L)
                                                        val ratio = (v.likes.toFloat() / totalVotes.toFloat()).coerceIn(0f, 1f)
                                                        Spacer(Modifier.height(6.dp))
                                                        Box(
                                                            modifier = Modifier
                                                                .width(200.dp)
                                                                .height(2.dp)
                                                                .clip(RoundedCornerShape(1.dp))
                                                                .background(Color(0xFF444444))
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth(ratio)
                                                                    .height(2.dp)
                                                                    .background(Color.White)
                                                            )
                                                        }
                                                    }
                                                }
                                                item {
                                                    Text(
                                                        text = b?.watch?.description.orEmpty(),
                                                        color = StColors.TextPrimary,
                                                        fontSize = 13.sp,
                                                        lineHeight = 18.sp
                                                    )
                                                }
                                            }
                                        }
                                        DrawerTab.COMMENTS -> {
                                            if (commentsLoading) {
                                                LoadingPane("Loading comments…")
                                            } else {
                                                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    items(comments) { c ->
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .background(StColors.Background, RoundedCornerShape(8.dp))
                                                                .padding(10.dp)
                                                        ) {
                                                            Text(
                                                                "${c.author} • ${c.published} • 👍 ${c.likes}",
                                                                color = if (c.isCreator) accent else StColors.TextSecondary,
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                            Spacer(Modifier.height(4.dp))
                                                            Text(c.text, color = StColors.TextPrimary, fontSize = 13.sp)
                                                        }
                                                    }
                                                    if (commentsCont != null) {
                                                        item {
                                                            TvButton(label = "Load More Comments", onClick = {
                                                                val tok = commentsCont ?: return@TvButton
                                                                scope.launch {
                                                                    NativeBridge.getComments(tok).onSuccess { cp ->
                                                                        comments = comments + cp.comments
                                                                        commentsCont = cp.continuation
                                                                    }
                                                                }
                                                            })
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        DrawerTab.CHAT -> {
                                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                items(chatMessages) { m ->
                                                    Text(
                                                        text = "${m.author}: ${m.text}",
                                                        color = StColors.TextPrimary,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. Floating In-Video Search Overlay (Voice Mic + Smart Topic Chips + Timestamped Hits)
                if (searchOpen) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x99000000))
                            .padding(horizontal = 48.dp, vertical = 32.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(0.78f)
                                .background(StColors.Surface, RoundedCornerShape(16.dp))
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(imageVector = TvIcons.Search, contentDescription = null, tint = StColors.TextSecondary, modifier = Modifier.size(20.dp))
                                TvTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = "Search spoken words in video…",
                                    imeAction = ImeAction.Search,
                                    onSubmit = {
                                        searchHits.firstOrNull()?.let { hit ->
                                            controller.seekToMs(hit.startMs)
                                            searchOpen = false
                                            touchHud()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(searchFocus)
                                        .focusProperties { down = searchResultsFocus }
                                )
                                transcriptIndex?.language?.takeIf { it.isNotBlank() }?.let { lang ->
                                    Text(
                                        text = lang,
                                        color = StColors.TextSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier
                                            .background(StColors.Chip, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                TvButton(
                                    label = "🎙️ Voice",
                                    onClick = { launchInVideoVoice() }
                                )
                                TvButton(
                                    label = "Close",
                                    onClick = {
                                        searchOpen = false
                                        touchHud()
                                    }
                                )
                            }

                            val chips = transcriptIndex?.chips.orEmpty()
                            if (chips.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    itemsIndexed(chips) { _, chip ->
                                        TvChip(
                                            label = chip,
                                            selected = searchQuery.trim().equals(chip, ignoreCase = true),
                                            onClick = {
                                                searchQuery = if (searchQuery.trim().equals(chip, ignoreCase = true)) "" else chip
                                            }
                                        )
                                    }
                                }
                            }

                            when {
                                transcriptLoading -> LoadingPane("Indexing video captions…")
                                transcriptError != null -> Text(
                                    text = transcriptError ?: "",
                                    color = StColors.TextSecondary,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                                searchHits.isEmpty() -> Text(
                                    text = "No matching spoken moments found.",
                                    color = StColors.TextSecondary,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(vertical = 16.dp)
                                )
                                else -> LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(260.dp)
                                        .focusRequester(searchResultsFocus),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    itemsIndexed(searchHits) { _, hit ->
                                        val timeLabel = formatDurationSecs(hit.startMs / 1000L)
                                        TvButton(
                                            label = "[$timeLabel]  ${hit.text}",
                                            onClick = {
                                                controller.seekToMs(hit.startMs)
                                                searchOpen = false
                                                touchHud()
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Live Synced Lyrics Overlay (LRCLIB — Apple Music TV Style)
                if (lyricsOpen) {
                    val lines = lyricsResult?.lines.orEmpty()
                    val isSynced = lyricsResult?.synced == true
                    val activeIdx = remember(lines, isSynced, pState.positionMs) {
                        if (isSynced && lines.isNotEmpty()) {
                            lines.indexOfLast { it.timeMs <= pState.positionMs }
                        } else -1
                    }

                    LaunchedEffect(activeIdx, lyricsOpen, isSynced) {
                        if (lyricsOpen && isSynced && activeIdx >= 0) {
                            val scrollTarget = (activeIdx - 2).coerceAtLeast(0)
                            runCatching { lyricsListState.animateScrollToItem(scrollTarget) }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(45f)
                            .background(Color(0xE00F0F0F))
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(horizontal = 64.dp, vertical = 38.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = lyricsResult?.track?.ifBlank { currentVideo.title } ?: currentVideo.title,
                                        color = StColors.TextPrimary,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val artistSub = lyricsResult?.artist?.takeIf { it.isNotBlank() } ?: currentVideo.channelName
                                    Text(
                                        text = if (isSynced) "$artistSub  •  Synced Lyrics" else artistSub,
                                        color = StColors.TextSecondary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TvButton(
                                    label = "Close (Back)",
                                    selected = true,
                                    onClick = {
                                        lyricsOpen = false
                                        touchHud()
                                    },
                                    modifier = Modifier.focusRequester(lyricsFocus)
                                )
                            }

                            when {
                                lyricsLoading -> LoadingPane("Fetching synced lyrics…")
                                lyricsResult?.found != true || lines.isEmpty() -> {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "No lyrics found for this track",
                                            color = StColors.TextSecondary,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                else -> {
                                    LazyColumn(
                                        state = lyricsListState,
                                        contentPadding = PaddingValues(vertical = 36.dp),
                                        verticalArrangement = Arrangement.spacedBy(22.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        itemsIndexed(
                                            items = lines,
                                            key = { idx, ln -> "lyr_${ln.timeMs}_$idx" },
                                            contentType = { _, _ -> "lyric_line" }
                                        ) { idx, line ->
                                            val isCurrent = isSynced && idx == activeIdx
                                            Text(
                                                text = line.text,
                                                color = when {
                                                    !isSynced -> Color.White.copy(alpha = 0.85f)
                                                    isCurrent -> Color.White
                                                    else -> Color.White.copy(alpha = 0.35f)
                                                },
                                                fontSize = if (isCurrent) 32.sp else 28.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                lineHeight = if (isCurrent) 42.sp else 36.sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusable()
                                                    .pointerInput(isSynced, line.timeMs) {
                                                        if (isSynced) {
                                                            detectTapGestures { controller.seekToMs(line.timeMs) }
                                                        }
                                                    }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 8. AI Summary (Gemini) modal
            if (summaryOpen) {
                val rtl = settings.summaryLanguage.equals("Darija", true) || settings.summaryLanguage.equals("Arabic", true)
                val bodyAlign = if (rtl) TextAlign.Right else TextAlign.Start
                LaunchedEffect(summaryOpen) { runCatching { summaryCloseFocus.requestFocus() } }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(52f)
                        .background(Color(0xE60F0F0F))
                        .pointerInput(Unit) { detectTapGestures { } },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .fillMaxHeight(0.82f)
                            .background(Color(0xFF272727), RoundedCornerShape(20.dp))
                            .padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "AI Summary",
                                    color = StColors.TextPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Gemini · ${settings.summaryLanguage}" + if (rtl) " · RTL" else "",
                                    color = StColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                            TvButton(label = "Close", onClick = { closeSummary() })
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = if (rtl) Alignment.TopEnd else Alignment.TopStart
                        ) {
                            when {
                                summaryLoading -> Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(color = StColors.TextPrimary, strokeWidth = 3.dp)
                                    Text(
                                        text = "Summarising this video with Gemini…",
                                        color = StColors.TextPrimary,
                                        fontSize = 16.sp
                                    )
                                }

                                summaryError != null -> Text(
                                    text = summaryError ?: "",
                                    color = Color(0xFFFF6B6B),
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp
                                )

                                else -> Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = summaryText ?: "",
                                        color = StColors.TextPrimary,
                                        fontSize = 17.sp,
                                        lineHeight = 28.sp,
                                        textAlign = bodyAlign,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton(
                                label = "Regenerate",
                                onClick = {
                                    if (!summaryLoading) requestSummary(true)
                                },
                                modifier = Modifier.focusRequester(summaryCloseFocus)
                            )
                            Text(
                                text = "Cached on this TV until you regenerate",
                                color = StColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }
            }

            // 9. Cobalt Sleep Timer Selector Dialog
                if (sleepDialogOpen) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(60f)
                            .background(Color(0xBF000000))
                            .pointerInput(Unit) { detectTapGestures { sleepDialogOpen = false; touchHud() } }
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(StColors.SurfaceElevated)
                                .border(BorderStroke(1.dp, Color(0xFF3E3E3E)), RoundedCornerShape(18.dp))
                                .padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Sleep Timer",
                                color = StColors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Pause playback and allow your TV to sleep automatically.",
                                color = StColors.TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            SleepOption.entries.forEachIndexed { idx, opt ->
                                TvButton(
                                    label = opt.label,
                                    selected = sleepOption == opt,
                                    onClick = { applySleepOption(opt) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (idx == 0) Modifier.focusRequester(sleepDialogFocus) else Modifier)
                                )
                            }
                        }
                    }
                }

                // 9. Sleep Timer Reached Overlay (#050505 calm screen, any key resumes)
                if (sleepTriggered) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(80f)
                            .background(Color(0xFF050505))
                            .focusRequester(sleepOverlayFocus)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown) {
                                    sleepTriggered = false
                                    sleepOption = SleepOption.OFF
                                    sleepDeadlineMs = 0L
                                    controller.player.playWhenReady = true
                                    touchHud()
                                    true
                                } else {
                                    false
                                }
                            }
                            .focusable()
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    sleepTriggered = false
                                    sleepOption = SleepOption.OFF
                                    sleepDeadlineMs = 0L
                                    controller.player.playWhenReady = true
                                    touchHud()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Text(
                                text = "Sleep Timer Reached",
                                color = StColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Press any key to resume",
                                color = StColors.TextSecondary,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun captionArgb(rgb: Long, opacityPct: Int): Int {
    val a = ((opacityPct.coerceIn(0, 100) * 255) / 100).coerceIn(0, 255)
    val r = ((rgb ushr 16) and 0xFF).toInt()
    val g = ((rgb ushr 8) and 0xFF).toInt()
    val b = (rgb and 0xFF).toInt()
    return AndroidColor.argb(a, r, g, b)
}

private fun applyCaptionStyle(pv: PlayerView, settings: SettingsDto) {
    val sub = pv.subtitleView ?: return
    val fgColor = captionArgb(settings.captionColor, settings.captionOpacity)
    val bgColor = if (settings.captionBackground) {
        captionArgb(settings.captionBgColor, settings.captionBgOpacity)
    } else {
        AndroidColor.TRANSPARENT
    }
    val edgeType = if (settings.captionBackground) {
        CaptionStyleCompat.EDGE_TYPE_NONE
    } else {
        when (settings.captionEdge) {
            "outline" -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
            "none" -> CaptionStyleCompat.EDGE_TYPE_NONE
            else -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        }
    }
    val typeface = when (settings.captionFont) {
        "serif" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        else -> Typeface.SANS_SERIF
    }
    val style = CaptionStyleCompat(
        fgColor,
        bgColor,
        AndroidColor.TRANSPARENT,
        edgeType,
        AndroidColor.BLACK,
        typeface
    )
    val fraction = (SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * (settings.captionSize.coerceIn(16, 96) / 40f))
        .coerceIn(0.025f, 0.12f)
    sub.setApplyEmbeddedStyles(false)
    sub.setApplyEmbeddedFontSizes(false)
    sub.setStyle(style)
    sub.setFractionalTextSize(fraction)
}
