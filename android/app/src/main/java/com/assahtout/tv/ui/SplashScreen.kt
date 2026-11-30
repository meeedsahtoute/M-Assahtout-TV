package com.assahtout.tv.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.assahtout.tv.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

const val TOTAL_SPLASH_MS = 3200f
private const val DIVE_START_MS = 2400f
private const val HOME_MOUNT_MS = 2000f
private const val BOKEH_COUNT = 24
private const val RIBBON_COUNT = 14

private data class BokehMote(
    val normX: Float,
    val normY: Float,
    val velX: Float,
    val velY: Float,
    val radius: Float,
    val depth: Float,
    val phase: Float,
    val kind: Int
)

private data class SpectrumRibbon(
    val startNormX: Float,
    val spreadVel: Float,
    val widthDp: Float,
    val alpha: Float,
    val kind: Int
)

private class SplashPool {
    val bokeh: List<BokehMote>
    val ribbons: List<SpectrumRibbon>

    init {
        var rng = 480600L
        fun nextRand(): Float {
            rng = rng * 6364136223846793005L + 1442695040888963407L
            val bits = (rng ushr 40).toInt() and 0xFFFFFF
            return bits.toFloat() / (1 shl 24).toFloat()
        }

        bokeh = List(BOKEH_COUNT) { i ->
            val rx = nextRand()
            val ry = nextRand()
            val vx = nextRand()
            val vy = nextRand()
            val rd = nextRand()
            val rp = nextRand()
            val depth = 0.35f + rd * 1.15f
            BokehMote(
                normX = 0.08f + rx * 0.84f,
                normY = 0.08f + ry * 0.84f,
                velX = (vx - 0.5f) * 0.022f,
                velY = -(0.012f + vy * 0.026f),
                radius = 10f + depth * 28f,
                depth = depth,
                phase = rp * (2f * PI.toFloat()),
                kind = i % 3
            )
        }

        val patterns = floatArrayOf(
            -0.015f, 0.015f, -0.042f, 0.042f, -0.075f, 0.075f, -0.115f,
            0.115f, -0.165f, 0.165f, -0.220f, 0.220f, -0.285f, 0.285f
        )
        val widths = floatArrayOf(
            24f, 22f, 44f, 40f, 68f, 64f, 34f, 36f, 82f, 78f, 48f, 52f, 96f, 90f
        )
        val kinds = intArrayOf(0, 2, 1, 0, 0, 1, 2, 0, 1, 2, 0, 1, 0, 2)

        ribbons = List(RIBBON_COUNT) { i ->
            val baseOff = patterns[i]
            val dir = if (baseOff < 0f) -1f else 1f
            val tier = (i / 2 + 1).toFloat()
            val r1 = nextRand()
            val r2 = nextRand()
            SpectrumRibbon(
                startNormX = baseOff * 0.35f,
                spreadVel = dir * (0.42f + tier * 0.19f + r1 * 0.08f),
                widthDp = widths[i],
                alpha = 0.32f + r2 * 0.42f,
                kind = kinds[i]
            )
        }
    }
}

private fun cubicBezier(p1x: Float, p1y: Float, p2x: Float, p2y: Float, tInput: Float): Float {
    val t = tInput.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f) return t
    fun eval(u: Float, p1: Float, p2: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
    }
    var lo = 0f
    var hi = 1f
    var u = t
    for (i in 0 until 10) {
        val x = eval(u, p1x, p2x)
        if (abs(x - t) < 1e-4f) break
        if (x < t) lo = u else hi = u
        u = 0.5f * (lo + hi)
    }
    return eval(u, p1y, p2y).coerceIn(0f, 1f)
}

private fun silkEase(t: Float): Float = cubicBezier(0.16f, 1f, 0.3f, 1f, t)
private fun diveEase(t: Float): Float = cubicBezier(0.45f, 0f, 0.2f, 1f, t)

/**
 * Flagship 3.2-second 60fps optical cinema splash screen + 48 kHz stereo audio,
 * delivering 100% parity with Desktop `src/ui/splash.rs` on Android TV & Google TV.
 */
@Composable
fun SplashScreen(
    onMountHome: () -> Unit,
    onHomeTransitionProgress: (Float) -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val pool = remember { SplashPool() }
    val splashFocus = remember { FocusRequester() }

    var elapsedMs by remember { mutableFloatStateOf(0f) }
    var homeMounted by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    fun finishNow() {
        if (completed) return
        completed = true
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
        if (!homeMounted) {
            homeMounted = true
            onMountHome()
        }
        onHomeTransitionProgress(1f)
        onFinished()
    }

    // Start 48 kHz cinema WAV audio synced to frame 0
    LaunchedEffect(Unit) {
        kotlinx.coroutines.yield()
        runCatching { splashFocus.requestFocus() }
        runCatching {
            val afd = context.resources.openRawResourceFd(R.raw.intro_cinema)
            if (afd != null) {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    prepare()
                    start()
                }
                mediaPlayer = mp
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                mediaPlayer?.let { mp ->
                    if (mp.isPlaying) mp.stop()
                    mp.release()
                }
            }
            mediaPlayer = null
        }
    }

    // 60fps frame-accurate optical timeline
    LaunchedEffect(Unit) {
        var startNanos = 0L
        while (!completed) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                val ms = ((frameNanos - startNanos) / 1_000_000.0).toFloat()
                elapsedMs = ms.coerceIn(0f, TOTAL_SPLASH_MS)
                if (!homeMounted && elapsedMs >= HOME_MOUNT_MS) {
                    homeMounted = true
                    onMountHome()
                }
                if (elapsedMs >= DIVE_START_MS) {
                    val dp = ((elapsedMs - DIVE_START_MS) / (TOTAL_SPLASH_MS - DIVE_START_MS)).coerceIn(0f, 1f)
                    onHomeTransitionProgress(silkEase(dp))
                }
                if (elapsedMs >= TOTAL_SPLASH_MS) {
                    finishNow()
                }
            }
        }
    }

    val diveP = ((elapsedMs - DIVE_START_MS) / (TOTAL_SPLASH_MS - DIVE_START_MS)).coerceIn(0f, 1f)
    val diveCurve = diveEase(diveP)
    val backdropAlpha = (1f - silkEase(diveP)).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(splashFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter,
                        Key.Spacebar,
                        Key.Back,
                        Key.Escape -> {
                            finishNow()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { finishNow() })
            }
    ) {
        val vwPx = with(density) { maxWidth.toPx().coerceAtLeast(720f) }
        val vhPx = with(density) { maxHeight.toPx().coerceAtLeast(480f) }
        val uiScale = (vhPx / 860f).coerceIn(0.68f, 1.35f)
        val cx = vwPx * 0.5f
        val cy = vhPx * 0.44f

        val emergeRaw = ((elapsedMs - 480f) / 720f).coerceIn(0f, 1f)
        val emergeCurve = silkEase(emergeRaw)
        val focusPull = silkEase(((elapsedMs - 480f) / 420f).coerceIn(0f, 1f))
        val emergeScale = 0.84f + 0.16f * emergeCurve
        val logoScale = emergeScale * (1f + 9f * diveCurve)
        val baseLogoPx = 220f * uiScale
        val logoAlpha = when {
            elapsedMs < 480f -> 0f
            elapsedMs < 760f -> silkEase(((elapsedMs - 480f) / 240f).coerceIn(0f, 1f))
            elapsedMs >= DIVE_START_MS -> (1f - diveCurve * 1.15f).coerceIn(0f, 1f)
            else -> 1f
        }

        val textEase = silkEase(((elapsedMs - 1150f) / 1050f).coerceIn(0f, 1f))
        val textSlideYPx = 12f * uiScale * (1f - textEase)
        val textAlpha = ((elapsedMs - 1150f) / 340f).coerceIn(0f, 1f) * (1f - diveCurve * 2.1f).coerceIn(0f, 1f)
        val subAlpha = ((elapsedMs - 1340f) / 380f).coerceIn(0f, 1f) * (1f - diveCurve * 2.3f).coerceIn(0f, 1f)
        val beamProgress = silkEase(((elapsedMs - 1220f) / 860f).coerceIn(0f, 1f))

        // Hardware-accelerated GPU canvas for backdrop, radial backlight, bokeh, prism slit, and ribbons
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = Color.Black.copy(alpha = backdropAlpha))

            // Atmospheric Ruby-Crimson Radial Backlight (300ms - 3200ms)
            val backlightBuild = if (elapsedMs < 300f) 0f else silkEase(((elapsedMs - 300f) / 480f).coerceIn(0f, 1f))
            val pulse = 0.90f + 0.10f * sin(elapsedMs * 0.0028f)
            val backlightAlpha = backlightBuild * pulse * (1f - diveCurve * 0.85f).coerceIn(0f, 1f)
            if (backlightAlpha > 0.005f) {
                val glowMult = 1f + 0.55f * diveCurve
                val rad1 = 360f * uiScale * glowMult
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFF0033).copy(alpha = 0.34f * backlightAlpha),
                            Color(0xFF991B1B).copy(alpha = 0.24f * backlightAlpha),
                            Color(0xFF450A0A).copy(alpha = 0.14f * backlightAlpha),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = rad1
                    ),
                    radius = rad1,
                    center = Offset(cx, cy)
                )
            }

            // 24 Slow-Drifting PS5-Style Bokeh Light Motes
            val tSec = elapsedMs / 1000f
            val bokehGlobal = (0.18f + 0.82f * (elapsedMs / 320f)).coerceIn(0f, 1f) * (1f - diveCurve * 1.15f).coerceIn(0f, 1f)
            if (bokehGlobal > 0.01f) {
                for (m in pool.bokeh) {
                    val bx = (m.normX + m.velX * tSec) * vwPx
                    val by = (m.normY + m.velY * tSec) * vhPx
                    val r = m.radius * uiScale
                    val shimmer = 0.55f + 0.45f * sin(tSec * 1.9f + m.phase)
                    val a = bokehGlobal * shimmer * (0.42f + 0.36f * (m.depth / 1.5f))
                    if (a > 0.01f) {
                        val c = when (m.kind) {
                            0 -> Color(0xFFFF2E55)
                            1 -> Color(0xFFF5F5F7)
                            else -> Color(0xFFFFD6DE)
                        }
                        drawCircle(color = c.copy(alpha = (a * 0.16f).coerceIn(0f, 1f)), radius = r, center = Offset(bx, by))
                        drawCircle(color = c.copy(alpha = (a * 0.34f).coerceIn(0f, 1f)), radius = r * 0.42f, center = Offset(bx, by))
                    }
                }
            }

            // Phase 1 (0ms - 640ms): Optical Prism Slit + Volumetric Bloom
            if (elapsedMs < 640f) {
                val openEase = silkEase(((elapsedMs + 30f) / 380f).coerceIn(0f, 1f))
                val slitFade = if (elapsedMs > 360f) {
                    1f - silkEase(((elapsedMs - 360f) / 260f).coerceIn(0f, 1f))
                } else {
                    (0.35f + 0.65f * (elapsedMs / 110f)).coerceIn(0f, 1f)
                }
                val slitW = (440f * uiScale * openEase).coerceAtMost(vwPx * 0.72f)
                if (slitW > 2f && slitFade > 0.01f) {
                    val bloomW = slitW * 1.15f
                    val bloomH = (56f + 160f * openEase) * uiScale
                    drawOval(
                        color = Color(0xFFFF1E42).copy(alpha = (slitFade * 0.24f).coerceIn(0f, 1f)),
                        topLeft = Offset(cx - bloomW * 0.5f, cy - bloomH * 0.5f),
                        size = Size(bloomW, bloomH)
                    )
                    val coreH = (2.5f + 1.5f * openEase) * uiScale
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF991B1B).copy(alpha = 0f),
                                Color(0xFFFF0033).copy(alpha = slitFade * 0.92f),
                                Color(0xFF991B1B).copy(alpha = 0f)
                            ),
                            startX = cx - slitW * 0.5f,
                            endX = cx + slitW * 0.5f
                        ),
                        topLeft = Offset(cx - slitW * 0.5f, cy - coreH * 0.5f),
                        size = Size(slitW, coreH)
                    )
                    val whiteW = slitW * 0.56f
                    val whiteH = 1.5f * uiScale
                    drawRect(
                        color = Color.White.copy(alpha = (slitFade * 0.94f).coerceIn(0f, 1f)),
                        topLeft = Offset(cx - whiteW * 0.5f, cy - whiteH * 0.5f),
                        size = Size(whiteW, whiteH)
                    )
                }
            }

            // Focus-pull aura halo (480ms - 900ms)
            if (logoAlpha > 0.005f && focusPull < 0.99f) {
                val haloA = (1f - focusPull) * logoAlpha * 0.42f
                val haloRadius = (baseLogoPx * logoScale * (1.14f - 0.14f * focusPull)) * 0.5f
                drawCircle(
                    color = Color(0xFFFF0033).copy(alpha = haloA.coerceIn(0f, 1f)),
                    radius = haloRadius,
                    center = Offset(cx, cy)
                )
            }

            // Phase 4 (2400ms - 3200ms): 14 Optical Spectrum Ribbons
            if (elapsedMs >= DIVE_START_MS) {
                val ribbonIn = ((elapsedMs - DIVE_START_MS) / 140f).coerceIn(0f, 1f)
                val ribbonOut = 1f - ((diveP - 0.68f) / 0.32f).coerceIn(0f, 1f)
                val globalA = ribbonIn * ribbonOut
                if (globalA > 0.01f) {
                    for (r in pool.ribbons) {
                        val rx = cx + (r.startNormX + r.spreadVel * diveCurve * 1.35f) * vwPx
                        val rw = r.widthDp * uiScale * (0.75f + 1.25f * diveCurve)
                        if (rx + rw * 0.5f >= 0f && rx - rw * 0.5f <= vwPx) {
                            val a = (r.alpha * globalA * 0.85f).coerceIn(0f, 1f)
                            val (edgeC, coreC) = when (r.kind) {
                                0 -> Color(0xFF991B1B) to Color(0xFFFF0033)
                                1 -> Color(0xFF7F1D1D) to Color(0xFFDC2626)
                                else -> Color(0xFFA8A8B3) to Color(0xFFF5F5F7)
                            }
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(edgeC.copy(alpha = 0f), coreC.copy(alpha = a), edgeC.copy(alpha = 0f)),
                                    startX = rx - rw * 0.5f,
                                    endX = rx + rw * 0.5f
                                ),
                                topLeft = Offset(rx - rw * 0.5f, 0f),
                                size = Size(rw, vhPx)
                            )
                        }
                    }
                }
            }
        }

        // Phase 2 & 4: Circular 4K Logo + Specular Glass Sweep + Orbiting Bezel Glint
        if (logoAlpha > 0.005f) {
            val baseLogoDp = with(density) { baseLogoPx.toDp() }
            val topLeftX = (cx - baseLogoPx * 0.5f).roundToInt()
            val topLeftY = (cy - baseLogoPx * 0.5f).roundToInt()

            Box(
                modifier = Modifier
                    .offset { IntOffset(topLeftX, topLeftY) }
                    .size(baseLogoDp)
                    .graphicsLayer {
                        scaleX = logoScale
                        scaleY = logoScale
                        alpha = logoAlpha
                    }
                    .clip(CircleShape)
                    .border(1.5.dp, Color(0x33FFFFFF), CircleShape)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.assahtout_brand_logo),
                    contentDescription = "M. ASSAHTOUT TV",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Specular glass sweep + orbiting bezel rim glint
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val sheenP = (elapsedMs - 680f) / 1150f
                    if (sheenP in -0.25f..1.25f && diveP < 0.75f) {
                        val sweepW = w * 0.34f
                        val sweepX = -sweepW + sheenP * (w + sweepW * 1.6f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0f),
                                    Color(0xFFF5F5F7).copy(alpha = (0.34f * logoAlpha).coerceIn(0f, 1f)),
                                    Color(0xFFFF4D6D).copy(alpha = 0f)
                                ),
                                startX = sweepX,
                                endX = sweepX + sweepW
                            ),
                            topLeft = Offset(sweepX, 0f),
                            size = Size(sweepW, w)
                        )
                    }

                    if (elapsedMs >= 520f && diveP < 0.85f) {
                        val rimP = ((elapsedMs - 520f) / 1820f).coerceIn(0f, 1.2f)
                        val rimAlpha = ((elapsedMs - 520f) / 180f).coerceIn(0f, 1f) * (1f - diveCurve * 1.4f).coerceIn(0f, 1f)
                        val angleRad = (-135f + rimP * 360f) * (PI.toFloat() / 180f)
                        val bezelR = w * 0.478f
                        val gx = w * 0.5f + cos(angleRad) * bezelR
                        val gy = w * 0.5f + sin(angleRad) * bezelR
                        drawCircle(
                            color = Color(0xFFFF4D6D).copy(alpha = (0.45f * rimAlpha).coerceIn(0f, 1f)),
                            radius = 13f * uiScale,
                            center = Offset(gx, gy)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = (0.90f * rimAlpha).coerceIn(0f, 1f)),
                            radius = 4.5f * uiScale,
                            center = Offset(gx, gy)
                        )
                    }
                }
            }
        }

        // Phase 3 Editorial Luxury Typography ("M. ASSAHTOUT" + Beam + "TV EDITION")
        if (textAlpha > 0.01f) {
            val diveZoom = 1f + 1.8f * diveCurve
            val titleFontSp = (27f * uiScale * diveZoom).sp
            val titleSpacingSp = ((4.2f + 6.8f * textEase) * uiScale * diveZoom).sp
            val subFontSp = (12f * uiScale * diveZoom).sp
            val subSpacingSp = ((2.6f + 3.8f * textEase) * uiScale * diveZoom).sp
            val beamMaxW = with(density) { (340f * uiScale * diveZoom).toDp() }
            val beamW = beamMaxW * beamProgress
            val topY = (cy + baseLogoPx * 0.5f + 26f * uiScale + textSlideYPx).roundToInt()

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, topY) }
                    .graphicsLayer { alpha = textAlpha }
            ) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Color(0xFFF5F5F7), fontWeight = FontWeight.Bold)) {
                            append("M. ASSAHTOUT ")
                        }
                        withStyle(SpanStyle(color = Color(0xFFFF1E2D), fontWeight = FontWeight.ExtraBold)) {
                            append("TV")
                        }
                    },
                    fontSize = titleFontSp,
                    letterSpacing = titleSpacingSp
                )
                if (beamProgress > 0.01f) {
                    Spacer(Modifier.height((10f * uiScale).dp))
                    Box(
                        modifier = Modifier
                            .width(beamW)
                            .height((1.5f * uiScale).dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFFF0033).copy(alpha = 0f),
                                        Color(0xFFF5F5F7).copy(alpha = 0.95f),
                                        Color(0xFFFF0033).copy(alpha = 0f)
                                    )
                                )
                            )
                    )
                }
                if (subAlpha > 0.01f) {
                    Spacer(Modifier.height((9f * uiScale).dp))
                    Text(
                        text = "TV EDITION",
                        fontSize = subFontSp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = subSpacingSp,
                        color = Color(0xFFA8A8B3).copy(alpha = subAlpha)
                    )
                    Spacer(Modifier.height((16f * uiScale).dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        Text(
                            text = "نسألكم الدعاء لي ولوالديَّ بالمغفرة وحفظهما من كل سوء 🤍",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            style = TextStyle(textDirection = TextDirection.Rtl),
                            color = Color(0xFFE6DFD3).copy(alpha = 0.85f * subAlpha),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp)
                        )
                    }
                }
            }
        }

        // Subtle remote skip hint during Phases 1-3 (overscan safe)
        if (diveP < 0.35f) {
            val hintA = ((1f - diveP * 3f).coerceIn(0f, 1f) * 0.58f)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 28.dp)
                    .graphicsLayer { alpha = hintA }
            ) {
                Text(
                    text = "Press OK or Back to skip",
                    fontSize = 13.sp,
                    color = Color(0xFFA8A8B3)
                )
            }
        }
    }
}
