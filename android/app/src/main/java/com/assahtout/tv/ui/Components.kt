package com.assahtout.tv.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.assahtout.tv.R
import com.assahtout.tv.core.AuthStatusDto
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.ProgressEntryDto
import com.assahtout.tv.core.VideoItemDto
import kotlinx.coroutines.delay

private val ThumbShape = RoundedCornerShape(12.dp)
private val ShortsShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(4.dp)
private val PillShape = RoundedCornerShape(20.dp)
private val ZeroBorder = Border(BorderStroke(0.dp, Color.Transparent))

/**
 * Unified M. ASSAHTOUT TV brand mark matching the Windows desktop header:
 * razor-sharp nodpi circular emblem + two-tone "M. ASSAHTOUT TV" wordmark.
 */
@Composable
fun AssahtoutBrandMark(
    modifier: Modifier = Modifier,
    logoSize: Dp = 34.dp,
    fontSize: TextUnit = 17.sp,
    showWordmark: Boolean = true
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.assahtout_brand_logo),
            contentDescription = "M. ASSAHTOUT TV",
            modifier = Modifier
                .size(logoSize)
                .clip(CircleShape)
                .border(1.dp, Color(0x33FFFFFF), CircleShape),
            contentScale = ContentScale.Crop
        )
        if (showWordmark) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                        append("M. ASSAHTOUT ")
                    }
                    withStyle(SpanStyle(color = Color(0xFFFF1E2D), fontWeight = FontWeight.ExtraBold)) {
                        append("TV")
                    }
                },
                fontSize = fontSize,
                letterSpacing = 0.5.sp,
                maxLines = 1
            )
        }
    }
}

fun formatDurationSecs(secs: Long): String {
    val s = secs.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val rem = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, rem) else "%d:%02d".format(m, rem)
}

fun formatCompactCount(n: Long): String = when {
    n >= 1_000_000_000L -> "%.1fB".format(n / 1e9).replace(".0B", "B")
    n >= 1_000_000L -> "%.1fM".format(n / 1e6).replace(".0M", "M")
    n >= 1_000L -> "%.1fK".format(n / 1e3).replace(".0K", "K")
    else -> n.toString()
}

/**
 * YouTube TV (Cobalt) inverted pill chip: #272727 default -> #F1F1F1 with #0F0F0F text when focused or selected.
 */
@Composable
fun TvChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "chip_scale"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) StColors.FocusPillBg else StColors.Chip,
            focusedContainerColor = StColors.FocusPillBg,
            contentColor = if (selected) StColors.FocusPillFg else StColors.TextPrimary,
            focusedContentColor = StColors.FocusPillFg
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * YouTube TV (Cobalt) action pill button: #272727 resting, inverting cleanly to #F1F1F1 / #0F0F0F on focus.
 */
@Composable
fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "btn_scale"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) StColors.FocusPillBg else StColors.Chip,
            focusedContainerColor = StColors.FocusPillBg,
            contentColor = if (selected) StColors.FocusPillFg else StColors.TextPrimary,
            focusedContentColor = StColors.FocusPillFg
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(1.dp, accent.copy(alpha = 0.0f))) else ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
        )
    }
}

/**
 * Official YouTube TV circular OSD / Shorts action button (44.dp #CC272727 -> solid #F1F1F1 on focus)
 * with clean label rendered underneath when focused or active.
 */
@Composable
fun TvCircleIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showLabelAlways: Boolean = false,
    size: Dp = 44.dp
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.08f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "circle_btn_scale"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (selected) StColors.FocusPillBg else StColors.OsdButtonBg,
                focusedContainerColor = StColors.FocusPillBg,
                contentColor = if (selected) StColors.FocusPillFg else StColors.TextPrimary,
                focusedContentColor = StColors.FocusPillFg
            ),
            border = ClickableSurfaceDefaults.border(
                border = ZeroBorder,
                focusedBorder = ZeroBorder
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (focused || selected || showLabelAlways) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                color = if (focused) Color.White else StColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Shared D-Pad focusable Sign In / Account Profile pill for TV screen headers.
 */
@Composable
fun TvAccountButton(
    authStatus: AuthStatusDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val signedIn = authStatus.tvSignedIn
    val accName = authStatus.tvAccount?.name?.takeIf { it.isNotBlank() } ?: "Account"
    val avatarUrl = authStatus.tvAccount?.avatar?.takeIf { it.isNotBlank() }
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(PillShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StColors.Chip,
            focusedContainerColor = StColors.FocusPillBg,
            contentColor = StColors.TextPrimary,
            focusedContentColor = StColors.FocusPillFg
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            if (signedIn && avatarUrl != null) {
                val req = remember(avatarUrl) {
                    ImageRequest.Builder(context)
                        .data(avatarUrl)
                        .size(64, 64)
                        .precision(Precision.INEXACT)
                        .allowHardware(true)
                        .crossfade(120)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = accName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = TvIcons.Account,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = if (signedIn) accName else "Sign In",
                fontSize = 13.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * TV-friendly single-line text input that lets D-Pad directional keys and Enter
 * escape focus cleanly instead of trapping remote navigation inside EditText.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = StColors.TextMuted) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onSearch = {
                onSubmit?.invoke()
                keyboardController?.hide()
                focusManager.moveFocus(FocusDirection.Down)
            },
            onDone = {
                onSubmit?.invoke()
                keyboardController?.hide()
                focusManager.moveFocus(FocusDirection.Right)
            }
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = StColors.TextPrimary,
            focusedBorderColor = Color.White,
            unfocusedBorderColor = StColors.Border,
            focusedContainerColor = StColors.SurfaceElevated,
            unfocusedContainerColor = StColors.Surface
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.key) {
                Key.DirectionDown -> {
                    keyboardController?.hide()
                    focusManager.moveFocus(FocusDirection.Down)
                    true
                }
                Key.DirectionUp -> {
                    keyboardController?.hide()
                    focusManager.moveFocus(FocusDirection.Up)
                    true
                }
                Key.DirectionRight -> {
                    keyboardController?.hide()
                    focusManager.moveFocus(FocusDirection.Right)
                    true
                }
                Key.DirectionLeft -> {
                    keyboardController?.hide()
                    focusManager.moveFocus(FocusDirection.Left)
                    true
                }
                Key.Enter, Key.NumPadEnter -> {
                    if (onSubmit != null) {
                        onSubmit()
                        keyboardController?.hide()
                        focusManager.moveFocus(FocusDirection.Down)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    )
}

/**
 * Computes damped scroll-velocity inertia tilt in degrees for LazyColumn / LazyRow feeds.
 */
@Composable
fun rememberScrollInertiaTilt(listState: LazyListState, maxDegrees: Float = 2.6f): Float {
    var targetTilt by remember(listState) { mutableFloatStateOf(0f) }
    LaunchedEffect(listState) {
        var lastPos = listState.firstVisibleItemIndex * 1000 + listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex * 1000 + listState.firstVisibleItemScrollOffset }
            .collect { pos ->
                val delta = pos - lastPos
                lastPos = pos
                targetTilt = if (delta == 0) 0f else (delta / 120f).coerceIn(-maxDegrees, maxDegrees)
                delay(70L)
                targetTilt = 0f
            }
    }
    val tilt by animateFloatAsState(
        targetValue = targetTilt,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scroll_inertia_tilt"
    )
    return tilt
}

/**
 * Cobalt 16:9 Landscape Video Card (exact 260.dp x 146.dp thumbnail for 1080p TV xhdpi):
 * - Apple TV-style 3D perspective tilt, spring elevation, and dynamic edge spotlight glow on focus
 * - Never wraps text lines below in a focus border
 * - Explicit Coil 520x292 RGB_565 downscaling + 400ms speculative stream prefetch
 */
@Composable
fun TvLandscapeVideoCard(
    video: VideoItemDto,
    progress: ProgressEntryDto? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prefetchOnFocus: Boolean = true,
    showBadgePills: Boolean = true
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused, video.id, prefetchOnFocus) {
        if (focused && prefetchOnFocus && video.id.length == 11) {
            delay(400L)
            NativeBridge.prefetchVideoAsync(video.id)
        }
    }

    val focusProgress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 420f
        ),
        label = "cobalt_landscape_focus_spring"
    )
    val thumbScale = 1f + 0.055f * focusProgress
    val resumeFraction = remember(progress) {
        if (progress != null && progress.duration > 0.0) {
            (progress.progress / progress.duration).toFloat().coerceIn(0f, 1f)
        } else 0f
    }
    val thumbUrl = video.compactThumbnail?.takeIf { it.isNotBlank() } ?: video.thumbnail
    val thumbReq = remember(thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .size(520, 292)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .crossfade(100)
            .build()
    }
    val badgeHints = remember(video.title, video.descriptionSnippet, showBadgePills) {
        if (!showBadgePills) emptyList() else extractQualityBadgeHints(video.title, video.descriptionSnippet)
    }
    val statsLine = remember(video.viewsText, video.publishedText) {
        listOfNotNull(
            video.viewsText?.takeIf { it.isNotBlank() },
            video.publishedText?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(260.dp)
            .zIndex(if (focused) 2f else 0f)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(ThumbShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = Color(0xFFEAEAEA),
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Focus ring + scale live strictly on the 260.dp x 146.dp thumbnail Box
            Box(
                modifier = Modifier
                    .width(260.dp)
                    .height(146.dp)
                    .zIndex(if (focused) 2f else 0f)
                    .graphicsLayer {
                        cameraDistance = 12f * density
                        scaleX = thumbScale
                        scaleY = thumbScale
                        rotationX = 2.6f * focusProgress
                        rotationY = -2.0f * focusProgress
                        translationY = -4.dp.toPx() * focusProgress
                    }
                    .then(
                        if (focusProgress > 0.02f) {
                            Modifier.border(
                                width = 3.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.95f * focusProgress),
                                        Color(0xFFCCCCCC).copy(alpha = 0.78f * focusProgress),
                                        Color.White.copy(alpha = 0.98f * focusProgress)
                                    )
                                ),
                                shape = ThumbShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(ThumbShape)
                    .background(Color(0xFF1E1E1E))
            ) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
                if (focusProgress > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.14f * focusProgress),
                                        Color.Transparent
                                    ),
                                    center = Offset(72f, 36f),
                                    radius = 240f
                                )
                            )
                    )
                }
                if (video.isLive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0xFFCC0000), BadgeShape)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!video.durationText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), BadgeShape)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = video.durationText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (resumeFraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color(0x66FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(resumeFraction)
                                .height(3.dp)
                                .background(StColors.YouTubeRed)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = video.title.ifBlank { video.id },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (focused) Color.White else Color(0xFFEAEAEA)
            )
            if (video.channelName.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = video.channelName,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color(0xFFAAAAAA)
                )
            }
            if (badgeHints.isNotEmpty() || statsLine.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (pill in badgeHints) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF272727), RoundedCornerShape(3.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = pill,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFCCCCCC),
                                maxLines = 1
                            )
                        }
                    }
                    if (statsLine.isNotBlank()) {
                        Text(
                            text = statsLine,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = Color(0xFFAAAAAA)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Cobalt 1:1 Square Music / Quick-Pick Card (exact 156.dp x 156.dp thumbnail):
 * - 3.dp solid #FFFFFF focus border + 1.04x GPU scale applied STRICTLY to the thumbnail Box
 * - Explicit Coil 312x312 RGB_565 downscaling
 */
@Composable
fun TvSquareMediaCard(
    video: VideoItemDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prefetchOnFocus: Boolean = true
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused, video.id, prefetchOnFocus) {
        if (focused && prefetchOnFocus && video.id.length == 11) {
            delay(400L)
            NativeBridge.prefetchVideoAsync(video.id)
        }
    }

    val thumbScale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 110),
        label = "cobalt_square_thumb_scale"
    )
    val thumbUrl = video.compactThumbnail?.takeIf { it.isNotBlank() } ?: video.thumbnail
    val thumbReq = remember(thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .size(312, 312)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .crossfade(100)
            .build()
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(156.dp)
            .zIndex(if (focused) 2f else 0f)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(ThumbShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = Color(0xFFEAEAEA),
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(156.dp)
                    .zIndex(if (focused) 2f else 0f)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .then(
                        if (focused) Modifier.border(3.dp, Color.White, ThumbShape)
                        else Modifier
                    )
                    .clip(ThumbShape)
                    .background(Color(0xFF1E1E1E))
            ) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
                if (!video.durationText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0xCC000000), BadgeShape)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = video.durationText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = video.title.ifBlank { video.id },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (focused) Color.White else Color(0xFFEAEAEA)
            )
            if (video.channelName.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = video.channelName,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = Color(0xFFAAAAAA)
                )
            }
        }
    }
}

private fun extractQualityBadgeHints(title: String, snippet: String?): List<String> {
    val combined = if (snippet.isNullOrBlank()) title else "$title $snippet"
    val out = ArrayList<String>(2)
    if (Regex("""\b(4K|2160p|UHD)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined)) {
        out.add("4K")
    } else if (Regex("""\b(1080p|Full\s?HD|FHD)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined)) {
        out.add("HD")
    }
    if (Regex("""\b(HDR|Dolby)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined) && out.size < 2) {
        out.add("HDR")
    }
    return out
}

/**
 * Lightweight dark skeleton row shown while shelves load so initial 1080p layout never jumps.
 */
@Composable
fun TvShelfSkeletonRow(
    titleWidth: Dp = 180.dp,
    isSquare: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .padding(start = 20.dp)
                .width(titleWidth)
                .height(18.dp)
                .background(Color(0xFF1E1E1E), RoundedCornerShape(6.dp))
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            repeat(if (isSquare) 5 else 4) {
                Column(
                    modifier = Modifier.width(if (isSquare) 156.dp else 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isSquare) 156.dp else 260.dp)
                            .height(if (isSquare) 156.dp else 146.dp)
                            .background(Color(0xFF1E1E1E), ThumbShape)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .height(14.dp)
                            .background(Color(0xFF1E1E1E), RoundedCornerShape(4.dp))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(12.dp)
                            .background(Color(0xFF181818), RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}

/**
 * Authentic YouTube TV (Cobalt) 16:9 Video Card:
 * - Crisp 2.5.dp #FFFFFF focus ring wrapping the thumbnail + GPU-only 1.04x graphicsLayer scale
 * - 400ms speculative stream prefetch when focused on D-Pad
 * - RGB_565 480x270 downsampled thumbnails + 34.dp circular channel avatar + 2-line title + 1-line meta
 */
@Composable
fun VideoCard(
    video: VideoItemDto,
    progress: ProgressEntryDto? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prefetchOnFocus: Boolean = true
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused, video.id, prefetchOnFocus) {
        if (focused && prefetchOnFocus && video.id.length == 11) {
            delay(400L)
            NativeBridge.prefetchVideoAsync(video.id)
        }
    }

    val focusProgress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 420f
        ),
        label = "video_card_spring"
    )
    val focusScale = 1f + 0.05f * focusProgress
    val resumeFraction = remember(progress) {
        if (progress != null && progress.duration > 0.0) {
            (progress.progress / progress.duration).toFloat().coerceIn(0f, 1f)
        } else 0f
    }
    val thumbUrl = video.compactThumbnail?.takeIf { it.isNotBlank() } ?: video.thumbnail
    val thumbReq = remember(thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .size(480, 270)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .crossfade(120)
            .build()
    }
    val avatarUrl = video.channelAvatar?.takeIf { it.isNotBlank() }
    val avatarReq = remember(avatarUrl) {
        avatarUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(96, 96)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(120)
                .build()
        }
    }
    val metaText = remember(video.channelName, video.viewsText, video.publishedText) {
        listOfNotNull(
            video.channelName.takeIf { it.isNotBlank() },
            video.viewsText?.takeIf { it.isNotBlank() },
            video.publishedText?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .zIndex(if (focused) 2f else 0f)
            .graphicsLayer {
                cameraDistance = 12f * density
                scaleX = focusScale
                scaleY = focusScale
                rotationX = 2.4f * focusProgress
                rotationY = -1.8f * focusProgress
                translationY = -3.dp.toPx() * focusProgress
            }
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(ThumbShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = StColors.TextPrimary,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .then(
                        if (focusProgress > 0.02f) {
                            Modifier.border(
                                width = 2.5.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        StColors.FocusRing.copy(alpha = 0.96f * focusProgress),
                                        Color(0xFFCCCCCC).copy(alpha = 0.75f * focusProgress),
                                        StColors.FocusRing.copy(alpha = 0.96f * focusProgress)
                                    )
                                ),
                                shape = ThumbShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(ThumbShape)
                    .background(StColors.Surface)
            ) {
                AsyncImage(
                    model = thumbReq,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize()
                )
                if (focusProgress > 0.02f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.14f * focusProgress),
                                        Color.Transparent
                                    ),
                                    center = Offset(72f, 36f),
                                    radius = 240f
                                )
                            )
                    )
                }
                if (video.isLive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(StColors.YouTubeRed, BadgeShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!video.durationText.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(StColors.BadgeDark, BadgeShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = video.durationText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (resumeFraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color(0x66FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(resumeFraction)
                                .height(3.dp)
                                .background(StColors.YouTubeRed)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (avatarReq != null) {
                    AsyncImage(
                        model = avatarReq,
                        contentDescription = video.channelName,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(StColors.SurfaceElevated)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title.ifBlank { video.id },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (focused) Color.White else StColors.TextPrimary
                    )
                    if (metaText.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = metaText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = StColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Authentic YouTube TV 9:16 vertical Shorts Shelf card with 270x480 RGB_565 image,
 * crisp 2.5.dp #FFFFFF focus ring, and bottom gradient title + view overlay.
 */
@Composable
fun ShortsCard(
    video: VideoItemDto,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(focused, video.id) {
        if (focused && video.id.length == 11) {
            delay(400L)
            NativeBridge.prefetchVideoAsync(video.id)
        }
    }

    val focusScale by animateFloatAsState(
        targetValue = if (focused) 1.04f else 1f,
        animationSpec = tween(durationMillis = 110),
        label = "shorts_card_scale"
    )
    val thumbUrl = video.compactThumbnail?.takeIf { it.isNotBlank() } ?: video.thumbnail
    val thumbReq = remember(thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .size(270, 480)
            .precision(Precision.INEXACT)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowRgb565(true)
            .crossfade(120)
            .build()
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(164.dp)
            .aspectRatio(9f / 16f)
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(ShortsShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent
        ),
        border = ClickableSurfaceDefaults.border(
            border = ZeroBorder,
            focusedBorder = ZeroBorder
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (focused) Modifier.border(2.5.dp, StColors.FocusRing, ShortsShape)
                    else Modifier
                )
                .clip(ShortsShape)
                .background(StColors.Surface)
        ) {
            AsyncImage(
                model = thumbReq,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xD9000000))
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = video.title.ifBlank { "YouTube Short" },
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    video.viewsText?.takeIf { it.isNotBlank() }?.let { views ->
                        Text(
                            text = views,
                            color = StColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LoadingPane(message: String = "Loading…") {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(color = StColors.YouTubeRed)
            if (message.isNotEmpty()) {
                Text(message, color = StColors.TextSecondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun ErrorPane(message: String, onRetry: (() -> Unit)? = null) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Text(message, color = StColors.Error, fontSize = 14.sp)
            if (onRetry != null) {
                TvButton(label = "Retry", onClick = onRetry, selected = true)
            }
        }
    }
}

@Composable
fun QrCodeImage(content: String, size: Dp = 180.dp, modifier: Modifier = Modifier) {
    val bitmap = remember(content) { generateQrBitmap(content, 384) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "QR Code",
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(6.dp)
        )
    }
}

private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    return runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        bmp
    }.getOrNull()
}
