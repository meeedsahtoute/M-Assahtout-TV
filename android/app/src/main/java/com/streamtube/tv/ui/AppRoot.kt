package com.streamtube.tv.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.streamtube.tv.BuildConfig
import com.streamtube.tv.R
import com.streamtube.tv.StreamTubeApp
import com.streamtube.tv.core.AppUpdater
import com.streamtube.tv.core.AuthStatusDto
import com.streamtube.tv.core.FeedCache
import com.streamtube.tv.core.NativeBridge
import com.streamtube.tv.core.ResolvedUrlDto
import com.streamtube.tv.core.SettingsDto
import com.streamtube.tv.core.UpdateCheckDto
import com.streamtube.tv.core.VideoItemDto
import com.streamtube.tv.ui.screens.ChannelScreen
import com.streamtube.tv.ui.screens.HomeScreen
import com.streamtube.tv.ui.screens.LibraryScreen
import com.streamtube.tv.ui.screens.PlayerScreen
import com.streamtube.tv.ui.screens.PlaylistScreen
import com.streamtube.tv.ui.screens.SearchScreen
import com.streamtube.tv.ui.screens.SettingsScreen
import com.streamtube.tv.ui.screens.ShortsScreen
import com.streamtube.tv.ui.screens.SubscriptionsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class RailDestination(val label: String, val icon: ImageVector) {
    SEARCH("Search", TvIcons.Search),
    HOME("Home", TvIcons.Home),
    SHORTS("Shorts", TvIcons.Shorts),
    SUBSCRIPTIONS("Subscriptions", TvIcons.Subscriptions),
    LIBRARY("Library", TvIcons.Library),
    SETTINGS("Settings", TvIcons.Settings)
}

sealed class Route {
    data class Tab(val dest: RailDestination) : Route()
    data class Player(val video: VideoItemDto, val playlistId: String? = null) : Route()
    data class Channel(val channelId: String) : Route()
    data class Playlist(val playlistId: String) : Route()
}

private val RailCollapsedWidth = 64.dp
private val RailExpandedWidth = 236.dp
private val RailItemShape = RoundedCornerShape(24.dp)
private val RailZeroBorder = Border(BorderStroke(0.dp, Color.Transparent))
private const val PREFS_NAME = "streamtube_tv_prefs"
private const val KEY_AUTH_ONBOARDING_SEEN = "onboarding_auth_seen"

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var settings by remember { mutableStateOf(SettingsDto()) }
    var authStatus by remember { mutableStateOf(AuthStatusDto()) }
    var authLoaded by remember { mutableStateOf(false) }
    var authRefreshNonce by remember { mutableIntStateOf(0) }

    var showSplash by remember { mutableStateOf(true) }
    var mountMainUi by remember { mutableStateOf(false) }
    var homeRevealProgress by remember { mutableStateOf(0f) }

    var showAuthOverlay by remember { mutableStateOf(false) }
    var firstRunWelcome by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateCheckDto?>(null) }
    var dismissedUpdateTag by remember { mutableStateOf<String?>(null) }
    var exitHintVisible by remember { mutableStateOf(false) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val backStack = remember { mutableStateListOf<Route>(Route.Tab(RailDestination.HOME)) }
    val contentFocusRequester = remember { FocusRequester() }
    val railAccountFocus = remember { FocusRequester() }
    val railFocusRequesters = remember {
        RailDestination.entries.associateWith { FocusRequester() }
    }
    var railExpanded by remember { mutableStateOf(false) }
    var pendingContentFocus by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        FeedCache.readSettings(context)?.let { settings = it }
        NativeBridge.getSettings().onSuccess { s ->
            settings = s
            FeedCache.writeSettings(context, s)
        }
        NativeBridge.getAuthStatus().onSuccess { st ->
            authStatus = st
        }
        authLoaded = true
    }

    // Show optional first-run Google Sign-In / Guest gate once splash finishes if signed out
    LaunchedEffect(showSplash, authLoaded) {
        if (!showSplash && authLoaded) {
            if (!authStatus.tvSignedIn && !prefs.getBoolean(KEY_AUTH_ONBOARDING_SEEN, false)) {
                firstRunWelcome = true
                showAuthOverlay = true
            } else {
                pendingContentFocus = true
            }
        }
    }

    // Background silent GitHub Release auto-update check (5s after launch)
    LaunchedEffect(showSplash) {
        if (!showSplash) {
            delay(5000L)
            if (settings.checkUpdates && availableUpdate == null) {
                NativeBridge.checkGitHubUpdate(BuildConfig.VERSION_NAME).onSuccess { rel ->
                    if (rel.hasUpdate &&
                        rel.apkUrl != null &&
                        rel.tag != dismissedUpdateTag &&
                        AppUpdater.isNewerVersion(rel.tag, BuildConfig.VERSION_NAME)
                    ) {
                        availableUpdate = rel
                    }
                }
            }
        }
    }

    fun markOnboardingSeen() {
        prefs.edit().putBoolean(KEY_AUTH_ONBOARDING_SEEN, true).apply()
    }

    fun openAuth(isWelcome: Boolean = false) {
        firstRunWelcome = isWelcome
        showAuthOverlay = true
    }

    fun refreshAuthFromNative() {
        scope.launch {
            NativeBridge.getAuthStatus().onSuccess { authStatus = it }
        }
    }

    fun navigate(route: Route) {
        if (route is Route.Tab) {
            backStack.clear()
            backStack.add(route)
        } else {
            backStack.add(route)
        }
    }

    fun handleResolvedUrl(res: ResolvedUrlDto) {
        when (res.kind) {
            "video" -> navigate(
                Route.Player(
                    VideoItemDto(
                        id = res.id,
                        thumbnail = "https://i.ytimg.com/vi/${res.id}/hqdefault.jpg"
                    )
                )
            )
            "channel" -> navigate(Route.Channel(res.id))
            "playlist" -> navigate(Route.Playlist(res.id))
        }
    }

    LaunchedEffect(Unit) {
        StreamTubeApp.instance.incomingRoutes.collect { resolved ->
            handleResolvedUrl(resolved)
        }
    }

    LaunchedEffect(exitHintVisible) {
        if (exitHintVisible) {
            delay(2500L)
            exitHintVisible = false
        }
    }

    val currentRoute = backStack.lastOrNull() ?: Route.Tab(RailDestination.HOME)

    LaunchedEffect(currentRoute, pendingContentFocus, mountMainUi, showSplash, showAuthOverlay) {
        if (pendingContentFocus && mountMainUi && !showSplash && !showAuthOverlay && currentRoute !is Route.Player) {
            kotlinx.coroutines.yield()
            runCatching { contentFocusRequester.requestFocus() }
            pendingContentFocus = false
        }
    }

    // Layered Back navigation: collapse rail -> pop backstack -> return Home -> double-back to exit
    BackHandler(enabled = !showSplash && !showAuthOverlay && railExpanded && currentRoute !is Route.Player) {
        railExpanded = false
        pendingContentFocus = true
    }

    BackHandler(enabled = !showSplash && !showAuthOverlay && !railExpanded && backStack.size > 1 && currentRoute !is Route.Player) {
        backStack.removeAt(backStack.lastIndex)
        pendingContentFocus = true
    }

    BackHandler(
        enabled = !showSplash && !showAuthOverlay && !railExpanded &&
            backStack.size == 1 && currentRoute is Route.Tab && currentRoute.dest != RailDestination.HOME
    ) {
        navigate(Route.Tab(RailDestination.HOME))
        pendingContentFocus = true
    }

    BackHandler(
        enabled = !showSplash && !showAuthOverlay && !railExpanded &&
            backStack.size == 1 && currentRoute is Route.Tab && currentRoute.dest == RailDestination.HOME
    ) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressMs <= 2500L) {
            (context as? Activity)?.finish()
        } else {
            lastBackPressMs = now
            exitHintVisible = true
        }
    }

    StreamTubeTheme(accentHex = settings.accent) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (showSplash && !mountMainUi) Color.Black else StColors.Background)
        ) {
            if (mountMainUi) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = !showSplash && !showAuthOverlay && availableUpdate == null }
                        .graphicsLayer {
                            alpha = if (showSplash) homeRevealProgress.coerceIn(0f, 1f) else 1f
                        }
                ) {
                    if (currentRoute is Route.Player) {
                        PlayerScreen(
                            initialVideo = currentRoute.video,
                            playlistId = currentRoute.playlistId,
                            onPlayVideo = { v, pid -> navigate(Route.Player(v, pid)) },
                            onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                            onExit = {
                                if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                else navigate(Route.Tab(RailDestination.HOME))
                                pendingContentFocus = true
                            }
                        )
                    } else {
                        val activeTab = (currentRoute as? Route.Tab)?.dest
                        val activeRailFocus = railFocusRequesters[activeTab ?: RailDestination.HOME]
                            ?: railFocusRequesters.getValue(RailDestination.HOME)

                        // Zero-reflow spatial layout with TV overscan-safe margins
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(StColors.Background)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = RailCollapsedWidth, top = 6.dp, bottom = 6.dp, end = 12.dp)
                            ) {
                                when (currentRoute) {
                                    is Route.Tab -> when (currentRoute.dest) {
                                        RailDestination.HOME -> HomeScreen(
                                            contentFocusRequester = contentFocusRequester,
                                            railFocusRequester = activeRailFocus,
                                            authStatus = authStatus,
                                            authRefreshNonce = authRefreshNonce,
                                            onOpenAuth = { openAuth(false) },
                                            onPlayVideo = { v -> navigate(Route.Player(v)) },
                                            onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                                            onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) },
                                            onOpenSearch = { navigate(Route.Tab(RailDestination.SEARCH)) }
                                        )
                                        RailDestination.SUBSCRIPTIONS -> SubscriptionsScreen(
                                            contentFocusRequester = contentFocusRequester,
                                            railFocusRequester = activeRailFocus,
                                            authStatus = authStatus,
                                            authRefreshNonce = authRefreshNonce,
                                            onOpenAuth = { openAuth(false) },
                                            onPlayVideo = { v -> navigate(Route.Player(v)) },
                                            onOpenChannel = { cid -> navigate(Route.Channel(cid)) }
                                        )
                                        RailDestination.SEARCH -> SearchScreen(
                                            contentFocusRequester = contentFocusRequester,
                                            railFocusRequester = activeRailFocus,
                                            onPlayVideo = { v -> navigate(Route.Player(v)) },
                                            onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                                            onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
                                        )
                                        RailDestination.SHORTS -> ShortsScreen(
                                            onOpenInFullPlayer = { v -> navigate(Route.Player(v)) },
                                            onOpenChannel = { cid -> navigate(Route.Channel(cid)) }
                                        )
                                        RailDestination.LIBRARY -> LibraryScreen(
                                            contentFocusRequester = contentFocusRequester,
                                            railFocusRequester = activeRailFocus,
                                            authStatus = authStatus,
                                            onOpenAuth = { openAuth(false) },
                                            onPlayVideo = { v -> navigate(Route.Player(v)) }
                                        )
                                        RailDestination.SETTINGS -> SettingsScreen(
                                            onSettingsChanged = { s ->
                                                settings = s
                                            },
                                            onAuthChanged = {
                                                refreshAuthFromNative()
                                                authRefreshNonce += 1
                                            },
                                            onShowUpdate = { upd ->
                                                availableUpdate = upd
                                            }
                                        )
                                    }
                                    is Route.Channel -> ChannelScreen(
                                        channelId = currentRoute.channelId,
                                        onBack = {
                                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                            pendingContentFocus = true
                                        },
                                        onPlayVideo = { v -> navigate(Route.Player(v)) },
                                        onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
                                    )
                                    is Route.Playlist -> PlaylistScreen(
                                        playlistId = currentRoute.playlistId,
                                        onBack = {
                                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                                            pendingContentFocus = true
                                        },
                                        onPlayVideo = { v, pid -> navigate(Route.Player(v, pid)) }
                                    )
                                    is Route.Player -> Unit
                                }
                            }

                            CollapsibleNavigationRail(
                                selected = activeTab,
                                expanded = railExpanded,
                                authStatus = authStatus,
                                railFocusRequesters = railFocusRequesters,
                                railAccountFocus = railAccountFocus,
                                contentFocusRequester = contentFocusRequester,
                                onExpandedChange = { railExpanded = it },
                                onSelect = { dest ->
                                    pendingContentFocus = true
                                    navigate(Route.Tab(dest))
                                },
                                onOpenAuth = { openAuth(false) },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .zIndex(2f)
                            )
                        }
                    }
                }
            }

            if (showAuthOverlay) {
                AuthOverlay(
                    authStatus = authStatus,
                    isFirstRunWelcome = firstRunWelcome,
                    onAuthUpdated = { fresh ->
                        authStatus = fresh
                        if (fresh.tvSignedIn) markOnboardingSeen()
                    },
                    onSynced = {
                        authRefreshNonce += 1
                    },
                    onContinueAsGuest = {
                        markOnboardingSeen()
                        showAuthOverlay = false
                        firstRunWelcome = false
                        pendingContentFocus = true
                    },
                    onDismiss = {
                        markOnboardingSeen()
                        showAuthOverlay = false
                        firstRunWelcome = false
                        pendingContentFocus = true
                    }
                )
            }

            if (availableUpdate != null && !showSplash && !showAuthOverlay) {
                val upd = availableUpdate!!
                UpdateDialog(
                    info = upd,
                    onDismiss = {
                        dismissedUpdateTag = upd.tag
                        availableUpdate = null
                        pendingContentFocus = true
                    }
                )
            }

            if (exitHintVisible && !showSplash && !showAuthOverlay) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp)
                        .zIndex(40f)
                        .background(Color(0xE6212121), RoundedCornerShape(24.dp))
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Press Back again to exit M. ASSAHTOUT TV",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (showSplash) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(100f)
                ) {
                    SplashScreen(
                        onMountHome = { mountMainUi = true },
                        onHomeTransitionProgress = { p -> homeRevealProgress = p },
                        onFinished = {
                            mountMainUi = true
                            homeRevealProgress = 1f
                            showSplash = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CollapsibleNavigationRail(
    selected: RailDestination?,
    expanded: Boolean,
    authStatus: AuthStatusDto,
    railFocusRequesters: Map<RailDestination, FocusRequester>,
    railAccountFocus: FocusRequester,
    contentFocusRequester: FocusRequester,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (RailDestination) -> Unit,
    onOpenAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val headerLogo = remember { ImageBitmap.imageResource(context.resources, R.drawable.ic_header_logo) }
    val railWidth by animateDpAsState(
        targetValue = if (expanded) RailExpandedWidth else RailCollapsedWidth,
        animationSpec = tween(durationMillis = 150),
        label = "rail_width"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 130),
        label = "rail_label_alpha"
    )
    val middleEntries = remember {
        listOf(
            RailDestination.SEARCH,
            RailDestination.HOME,
            RailDestination.SHORTS,
            RailDestination.SUBSCRIPTIONS,
            RailDestination.LIBRARY
        )
    }

    Box(
        modifier = modifier
            .then(if (expanded) Modifier.fillMaxSize() else Modifier.width(railWidth).fillMaxHeight())
    ) {
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xF50F0F0F),
                            0.28f to Color(0xE00F0F0F),
                            0.65f to Color(0x880F0F0F),
                            1.0f to Color.Transparent
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .background(if (expanded) Color.Transparent else StColors.Background)
                .padding(horizontal = 8.dp, vertical = 20.dp)
                .onFocusChanged { state ->
                    onExpandedChange(state.hasFocus)
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top: Account Avatar (YouTube TV Cobalt top-left profile slot)
            val signedIn = authStatus.tvSignedIn
            val accLabel = authStatus.tvAccount?.name?.takeIf { it.isNotBlank() } ?: "Sign in"
            val avatarUrl = authStatus.tvAccount?.avatar?.takeIf { it.isNotBlank() }
            var accFocused by remember { mutableStateOf(false) }

            Surface(
                onClick = onOpenAuth,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(railAccountFocus)
                    .onFocusChanged { accFocused = it.isFocused }
                    .focusProperties {
                        right = contentFocusRequester
                        up = railAccountFocus
                        down = railFocusRequesters.getValue(middleEntries.first())
                    },
                shape = ClickableSurfaceDefaults.shape(RailItemShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = StColors.FocusPillBg,
                    contentColor = StColors.TextPrimary,
                    focusedContentColor = StColors.FocusPillFg
                ),
                border = ClickableSurfaceDefaults.border(
                    border = RailZeroBorder,
                    focusedBorder = RailZeroBorder
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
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
                            contentDescription = accLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = TvIcons.Account,
                            contentDescription = accLabel,
                            tint = if (accFocused) StColors.FocusPillFg else StColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    if (expanded) {
                        Text(
                            text = accLabel,
                            fontSize = 14.sp,
                            fontWeight = if (accFocused) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                        )
                    }
                }
            }

            // Centered Primary Navigation Destinations (Search, Home, Shorts, Subscriptions, Library)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                middleEntries.forEachIndexed { index, dest ->
                    val isSelected = selected == dest
                    val req = railFocusRequesters.getValue(dest)
                    var itemFocused by remember { mutableStateOf(false) }

                    Surface(
                        onClick = { onSelect(dest) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(req)
                            .onFocusChanged { itemFocused = it.isFocused }
                            .focusProperties {
                                right = contentFocusRequester
                                up = if (index == 0) railAccountFocus else railFocusRequesters.getValue(middleEntries[index - 1])
                                down = if (index == middleEntries.lastIndex) {
                                    railFocusRequesters.getValue(RailDestination.SETTINGS)
                                } else {
                                    railFocusRequesters.getValue(middleEntries[index + 1])
                                }
                            },
                        shape = ClickableSurfaceDefaults.shape(RailItemShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = StColors.FocusPillBg,
                            contentColor = if (isSelected) Color.White else StColors.TextSecondary,
                            focusedContentColor = StColors.FocusPillFg
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = RailZeroBorder,
                            focusedBorder = RailZeroBorder
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .background(
                                        color = when {
                                            itemFocused -> Color.Transparent
                                            isSelected -> StColors.YouTubeRed
                                            else -> Color.Transparent
                                        },
                                        shape = RoundedCornerShape(2.dp)
                                    )
                            )
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = when {
                                    itemFocused -> StColors.FocusPillFg
                                    isSelected -> Color.White
                                    else -> StColors.TextSecondary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                            if (expanded) {
                                Text(
                                    text = dest.label,
                                    fontSize = 14.sp,
                                    fontWeight = if (itemFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom: Brand mark + Settings pinned to bottom
            val settingsSelected = selected == RailDestination.SETTINGS
            val settingsReq = railFocusRequesters.getValue(RailDestination.SETTINGS)
            var settingsFocused by remember { mutableStateOf(false) }

            Surface(
                onClick = { onSelect(RailDestination.SETTINGS) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(settingsReq)
                    .onFocusChanged { settingsFocused = it.isFocused }
                    .focusProperties {
                        right = contentFocusRequester
                        up = railFocusRequesters.getValue(middleEntries.last())
                        down = settingsReq
                    },
                shape = ClickableSurfaceDefaults.shape(RailItemShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = StColors.FocusPillBg,
                    contentColor = if (settingsSelected) Color.White else StColors.TextSecondary,
                    focusedContentColor = StColors.FocusPillFg
                ),
                border = ClickableSurfaceDefaults.border(
                    border = RailZeroBorder,
                    focusedBorder = RailZeroBorder
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(18.dp)
                            .background(
                                color = if (!settingsFocused && settingsSelected) StColors.YouTubeRed else Color.Transparent,
                                shape = RoundedCornerShape(2.dp)
                            )
                    )
                    Icon(
                        imageVector = RailDestination.SETTINGS.icon,
                        contentDescription = RailDestination.SETTINGS.label,
                        tint = when {
                            settingsFocused -> StColors.FocusPillFg
                            settingsSelected -> Color.White
                            else -> StColors.TextSecondary
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    if (expanded) {
                        Text(
                            text = RailDestination.SETTINGS.label,
                            fontSize = 14.sp,
                            fontWeight = if (settingsFocused || settingsSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                        )
                    }
                }
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .graphicsLayer { alpha = labelAlpha * 0.75f }
                ) {
                    Image(
                        bitmap = headerLogo,
                        contentDescription = "M. ASSAHTOUT TV",
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "M. ASSAHTOUT TV",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
