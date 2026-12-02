package com.assahtout.tv.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.assahtout.tv.AssahtoutApp
import com.assahtout.tv.BuildConfig
import com.assahtout.tv.R
import com.assahtout.tv.core.AppUpdater
import com.assahtout.tv.core.AuthStatusDto
import com.assahtout.tv.core.FeedCache
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.ResolvedUrlDto
import com.assahtout.tv.core.SettingsDto
import com.assahtout.tv.core.UpdateCheckDto
import com.assahtout.tv.core.VideoItemDto
import com.assahtout.tv.ui.screens.ChannelScreen
import com.assahtout.tv.ui.screens.HomeBrowseMode
import com.assahtout.tv.ui.screens.HomeScreen
import com.assahtout.tv.ui.screens.LibraryScreen
import com.assahtout.tv.ui.screens.PlayerScreen
import com.assahtout.tv.ui.screens.PlaylistScreen
import com.assahtout.tv.ui.screens.SearchScreen
import com.assahtout.tv.ui.screens.SettingsScreen
import com.assahtout.tv.ui.screens.SubscriptionsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class RailDestination(val label: String, val icon: ImageVector) {
    SEARCH("Search", TvIcons.Search),
    HOME("Home", TvIcons.Home),
    MUSIC("Music", TvIcons.Music),
    GAMING("Gaming", TvIcons.Gaming),
    SUBSCRIPTIONS("Subscriptions", TvIcons.Subscriptions),
    LIBRARY("Library", TvIcons.Library),
    SETTINGS("Settings", TvIcons.Settings),
    ABOUT("About / Updates", TvIcons.Info)
}

sealed class Route {
    data class Tab(val dest: RailDestination) : Route()
    data class Player(val video: VideoItemDto, val playlistId: String? = null) : Route()
    data class Channel(val channelId: String) : Route()
    data class Playlist(val playlistId: String) : Route()
}

private val RailCollapsedWidth = 72.dp
private val RailExpandedWidth = 220.dp
private val HeaderHeight = 60.dp
private val RailItemShape = RoundedCornerShape(22.dp)
private val RailZeroBorder = Border(BorderStroke(0.dp, Color.Transparent))
private const val PREFS_NAME = "assahtout_tv_prefs"
private const val KEY_AUTH_ONBOARDING_SEEN = "onboarding_auth_seen"

@OptIn(ExperimentalComposeUiApi::class)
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
    var showAboutOverlay by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<UpdateCheckDto?>(null) }
    var dismissedUpdateTag by remember { mutableStateOf<String?>(null) }
    var exitHintVisible by remember { mutableStateOf(false) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val backStack = remember { mutableStateListOf<Route>(Route.Tab(RailDestination.HOME)) }
    val contentFocusRequester = remember { FocusRequester() }
    val railAccountFocus = remember { FocusRequester() }
    val micFocusRequester = remember { FocusRequester() }
    val searchPillFocusRequester = remember { FocusRequester() }
    val railFocusRequesters = remember {
        RailDestination.entries.associateWith { FocusRequester() }
    }
    var railExpanded by remember { mutableStateOf(false) }
    var pendingContentFocus by remember { mutableStateOf(true) }
    var headerDownAction by remember { mutableStateOf<(() -> Unit)?>(null) }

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
        if (backStack.lastOrNull() == route) return
        if (route == Route.Tab(RailDestination.HOME)) {
            backStack.clear()
            backStack.add(route)
            return
        }
        if (backStack.isEmpty()) {
            backStack.add(Route.Tab(RailDestination.HOME))
        }
        backStack.add(route)
        if (backStack.size > 24) {
            backStack.removeAt(1)
        }
    }

    fun popBack(): Boolean {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            pendingContentFocus = true
            return true
        }
        val top = backStack.lastOrNull()
        if (top != Route.Tab(RailDestination.HOME)) {
            backStack.clear()
            backStack.add(Route.Tab(RailDestination.HOME))
            pendingContentFocus = true
            return true
        }
        return false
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

    LaunchedEffect(Unit) {
        AssahtoutApp.instance.incomingRoutes.collect { resolved ->
            handleResolvedUrl(resolved)
        }
    }

    LaunchedEffect(exitHintVisible) {
        if (exitHintVisible) {
            delay(2000L)
            exitHintVisible = false
        }
    }

    LaunchedEffect(railExpanded) {
        if (!railExpanded) {
            exitHintVisible = false
            lastBackPressMs = 0L
        }
    }

    val currentRoute = backStack.lastOrNull() ?: Route.Tab(RailDestination.HOME)
    val modalOpen = showAuthOverlay || showAboutOverlay || availableUpdate != null

    LaunchedEffect(currentRoute, pendingContentFocus, mountMainUi, showSplash, modalOpen) {
        if (pendingContentFocus && mountMainUi && !showSplash && !modalOpen && currentRoute !is Route.Player) {
            kotlinx.coroutines.yield()
            if (runCatching { contentFocusRequester.requestFocus() }.isFailure) {
                runCatching { searchPillFocusRequester.requestFocus() }
            }
            pendingContentFocus = false
        }
    }

    // Priority 1: Modals intercept Back inside their own BackHandlers.
    // Priority 2: Secondary routes pop the back-stack (collapsing rail first if expanded).
    // Priority 3: Root Home opens/focuses the Navigation Rail on first Back, then exits on double Back within 2s.
    BackHandler(enabled = !modalOpen && currentRoute !is Route.Player) {
        when {
            showSplash -> Unit
            currentRoute != Route.Tab(RailDestination.HOME) -> {
                if (railExpanded) {
                    railExpanded = false
                    pendingContentFocus = true
                } else {
                    popBack()
                }
            }
            !railExpanded -> {
                railExpanded = true
                exitHintVisible = false
                lastBackPressMs = 0L
                scope.launch {
                    kotlinx.coroutines.yield()
                    runCatching { railFocusRequesters.getValue(RailDestination.HOME).requestFocus() }
                }
            }
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2000L) {
                    (context as? Activity)?.finish()
                } else {
                    lastBackPressMs = now
                    exitHintVisible = true
                }
            }
        }
    }

    AssahtoutTheme(accentHex = settings.accent) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (showSplash && !mountMainUi) Color.Black else Color(0xFF0F0F0F))
        ) {
            if (mountMainUi) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties { canFocus = !showSplash && !modalOpen }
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
                            onExit = { popBack() }
                        )
                    } else {
                        val activeTab = (currentRoute as? Route.Tab)?.dest
                        val activeRailDest = if (activeTab == RailDestination.ABOUT) {
                            RailDestination.HOME
                        } else {
                            activeTab ?: RailDestination.HOME
                        }
                        val activeRailFocus = railFocusRequesters[activeRailDest]
                            ?: railFocusRequesters.getValue(RailDestination.HOME)
                        val showTopHeader = currentRoute is Route.Tab && currentRoute.dest in setOf(
                            RailDestination.HOME,
                            RailDestination.MUSIC,
                            RailDestination.GAMING,
                            RailDestination.SUBSCRIPTIONS,
                            RailDestination.LIBRARY
                        )
                        val isHomeBrowseTab = currentRoute is Route.Tab && currentRoute.dest in setOf(
                            RailDestination.HOME,
                            RailDestination.MUSIC,
                            RailDestination.GAMING
                        )

                        fun triggerHeaderDown() {
                            val action = headerDownAction
                            if (isHomeBrowseTab && action != null) {
                                action()
                            } else {
                                runCatching { contentFocusRequester.requestFocus() }
                            }
                        }

                        // Root 1080p Cobalt canvas (#0F0F0F): 72.dp left offset keeps cards completely stationary
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0F0F0F))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = RailCollapsedWidth)
                            ) {
                                if (showTopHeader) {
                                    CobaltTopHeaderBar(
                                        micFocusRequester = micFocusRequester,
                                        searchPillFocusRequester = searchPillFocusRequester,
                                        avatarFocusRequester = railAccountFocus,
                                        onOpenSearch = {
                                            pendingContentFocus = true
                                            navigate(Route.Tab(RailDestination.SEARCH))
                                        },
                                        onHeaderDown = { triggerHeaderDown() }
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    when (currentRoute) {
                                        is Route.Tab -> when (currentRoute.dest) {
                                            RailDestination.HOME -> HomeScreen(
                                                browseMode = HomeBrowseMode.HOME,
                                                isHomeActive = !showSplash && !modalOpen,
                                                contentFocusRequester = contentFocusRequester,
                                                railFocusRequester = activeRailFocus,
                                                searchPillFocusRequester = searchPillFocusRequester,
                                                onRegisterHeaderDown = { headerDownAction = it },
                                                authStatus = authStatus,
                                                authRefreshNonce = authRefreshNonce,
                                                onPlayVideo = { v -> navigate(Route.Player(v)) },
                                                onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                                                onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
                                            )
                                            RailDestination.MUSIC -> HomeScreen(
                                                browseMode = HomeBrowseMode.MUSIC,
                                                isHomeActive = !showSplash && !modalOpen,
                                                contentFocusRequester = contentFocusRequester,
                                                railFocusRequester = activeRailFocus,
                                                searchPillFocusRequester = searchPillFocusRequester,
                                                onRegisterHeaderDown = { headerDownAction = it },
                                                authStatus = authStatus,
                                                authRefreshNonce = authRefreshNonce,
                                                onPlayVideo = { v -> navigate(Route.Player(v)) },
                                                onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                                                onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
                                            )
                                            RailDestination.GAMING -> HomeScreen(
                                                browseMode = HomeBrowseMode.GAMING,
                                                isHomeActive = !showSplash && !modalOpen,
                                                contentFocusRequester = contentFocusRequester,
                                                railFocusRequester = activeRailFocus,
                                                searchPillFocusRequester = searchPillFocusRequester,
                                                onRegisterHeaderDown = { headerDownAction = it },
                                                authStatus = authStatus,
                                                authRefreshNonce = authRefreshNonce,
                                                onPlayVideo = { v -> navigate(Route.Player(v)) },
                                                onOpenChannel = { cid -> navigate(Route.Channel(cid)) },
                                                onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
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
                                            RailDestination.LIBRARY -> LibraryScreen(
                                                contentFocusRequester = contentFocusRequester,
                                                railFocusRequester = activeRailFocus,
                                                authStatus = authStatus,
                                                onOpenAuth = { openAuth(false) },
                                                onPlayVideo = { v -> navigate(Route.Player(v)) }
                                            )
                                            RailDestination.SETTINGS, RailDestination.ABOUT -> SettingsScreen(
                                                onSettingsChanged = { s -> settings = s },
                                                onAuthChanged = {
                                                    refreshAuthFromNative()
                                                    authRefreshNonce += 1
                                                },
                                                onShowUpdate = { upd -> availableUpdate = upd }
                                            )
                                        }
                                        is Route.Channel -> ChannelScreen(
                                            channelId = currentRoute.channelId,
                                            onBack = { popBack() },
                                            onPlayVideo = { v -> navigate(Route.Player(v)) },
                                            onOpenPlaylist = { pid -> navigate(Route.Playlist(pid)) }
                                        )
                                        is Route.Playlist -> PlaylistScreen(
                                            playlistId = currentRoute.playlistId,
                                            onBack = { popBack() },
                                            onPlayVideo = { v, pid -> navigate(Route.Player(v, pid)) }
                                        )
                                        is Route.Player -> Unit
                                    }
                                }
                            }

                            FloatingOverlayLeftRail(
                                selected = activeRailDest,
                                expanded = railExpanded,
                                authStatus = authStatus,
                                hasTopHeader = showTopHeader,
                                railFocusRequesters = railFocusRequesters,
                                railAccountFocus = railAccountFocus,
                                micFocusRequester = micFocusRequester,
                                contentFocusRequester = contentFocusRequester,
                                activeRailFocus = activeRailFocus,
                                onExpandedChange = { railExpanded = it },
                                onAvatarDown = {
                                    if (showTopHeader) triggerHeaderDown()
                                    else runCatching { railFocusRequesters.getValue(RailDestination.SEARCH).requestFocus() }
                                },
                                onSelect = { dest ->
                                    if (dest == RailDestination.ABOUT) {
                                        showAboutOverlay = true
                                    } else {
                                        pendingContentFocus = true
                                        navigate(Route.Tab(dest))
                                    }
                                },
                                onOpenAuth = { openAuth(false) },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .zIndex(10f)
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

            if (showAboutOverlay && !showSplash && !showAuthOverlay) {
                AboutUpdatesDialog(
                    onShowUpdate = { upd ->
                        showAboutOverlay = false
                        availableUpdate = upd
                    },
                    onDismiss = {
                        showAboutOverlay = false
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

            if (exitHintVisible && !showSplash && !modalOpen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp)
                        .zIndex(40f)
                        .background(Color(0xE6212121), RoundedCornerShape(24.dp))
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Press Back again to exit",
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
private fun CobaltTopHeaderBar(
    micFocusRequester: FocusRequester,
    searchPillFocusRequester: FocusRequester,
    avatarFocusRequester: FocusRequester,
    onOpenSearch: () -> Unit,
    onHeaderDown: () -> Unit
) {
    var micFocused by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HeaderHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(20.dp))

        // Circular Mic Button (38.dp)
        Surface(
            onClick = onOpenSearch,
            modifier = Modifier
                .size(38.dp)
                .focusRequester(micFocusRequester)
                .onFocusChanged { micFocused = it.isFocused }
                .focusProperties {
                    left = avatarFocusRequester
                    right = searchPillFocusRequester
                    up = micFocusRequester
                }
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            runCatching { avatarFocusRequester.requestFocus() }
                            true
                        }
                        Key.DirectionRight -> {
                            runCatching { searchPillFocusRequester.requestFocus() }
                            true
                        }
                        Key.DirectionDown -> {
                            onHeaderDown()
                            true
                        }
                        else -> false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF272727),
                focusedContainerColor = Color(0xFF3A3A3A),
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = RailZeroBorder,
                focusedBorder = Border(BorderStroke(2.dp, Color.White))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = TvIcons.Mic,
                    contentDescription = "Voice search",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // Pill Search Bar Button (300.dp x 38.dp)
        Surface(
            onClick = onOpenSearch,
            modifier = Modifier
                .width(300.dp)
                .height(38.dp)
                .focusRequester(searchPillFocusRequester)
                .onFocusChanged { searchFocused = it.isFocused }
                .focusProperties {
                    left = micFocusRequester
                    up = searchPillFocusRequester
                }
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            runCatching { micFocusRequester.requestFocus() }
                            true
                        }
                        Key.DirectionDown -> {
                            onHeaderDown()
                            true
                        }
                        else -> false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF272727),
                focusedContainerColor = Color(0xFF333333),
                contentColor = Color(0xFFAAAAAA),
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = RailZeroBorder,
                focusedBorder = Border(BorderStroke(2.dp, Color.White))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = TvIcons.Search,
                    contentDescription = "Search",
                    tint = if (searchFocused) Color.White else Color(0xFFAAAAAA),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Search",
                    fontSize = 14.sp,
                    fontWeight = if (searchFocused) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (searchFocused) Color.White else Color(0xFFAAAAAA),
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Top-Right Brand Mark: Custom circular M. ASSAHTOUT TV emblem + two-tone wordmark
        AssahtoutBrandMark(
            modifier = Modifier.padding(end = 24.dp),
            logoSize = 34.dp,
            fontSize = 17.sp
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FloatingOverlayLeftRail(
    selected: RailDestination,
    expanded: Boolean,
    authStatus: AuthStatusDto,
    hasTopHeader: Boolean,
    railFocusRequesters: Map<RailDestination, FocusRequester>,
    railAccountFocus: FocusRequester,
    micFocusRequester: FocusRequester,
    contentFocusRequester: FocusRequester,
    activeRailFocus: FocusRequester,
    onExpandedChange: (Boolean) -> Unit,
    onAvatarDown: () -> Unit,
    onSelect: (RailDestination) -> Unit,
    onOpenAuth: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val railWidth by animateDpAsState(
        targetValue = if (expanded) RailExpandedWidth else RailCollapsedWidth,
        animationSpec = tween(durationMillis = 150),
        label = "cobalt_rail_width"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "cobalt_rail_label_alpha"
    )
    val middleEntries = remember {
        listOf(
            RailDestination.SEARCH,
            RailDestination.HOME,
            RailDestination.MUSIC,
            RailDestination.GAMING,
            RailDestination.SUBSCRIPTIONS,
            RailDestination.LIBRARY
        )
    }
    val bottomEntries = remember {
        listOf(
            RailDestination.SETTINGS,
            RailDestination.ABOUT
        )
    }
    val rightTarget = if (hasTopHeader) micFocusRequester else contentFocusRequester

    Box(
        modifier = modifier
            .then(if (expanded) Modifier.width(290.dp).fillMaxHeight() else Modifier.width(railWidth).fillMaxHeight())
    ) {
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xFC0F0F0F),
                            0.72f to Color(0xF20F0F0F),
                            0.88f to Color(0xB80F0F0F),
                            1.0f to Color.Transparent
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .background(if (expanded) Color.Transparent else Color(0xFF0F0F0F))
                .padding(bottom = 12.dp)
                .onFocusChanged { state -> onExpandedChange(state.hasFocus) },
            horizontalAlignment = Alignment.Start
        ) {
            // Top 60.dp slot: 36.dp Profile Avatar aligned vertically with rail icons and top header
            val signedIn = authStatus.tvSignedIn
            val accLabel = authStatus.tvAccount?.name?.takeIf { it.isNotBlank() } ?: "Sign in"
            val avatarUrl = authStatus.tvAccount?.avatar?.takeIf { it.isNotBlank() }
            var accFocused by remember { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HeaderHeight)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Surface(
                    onClick = onOpenAuth,
                    modifier = Modifier
                        .height(44.dp)
                        .then(if (expanded) Modifier.fillMaxWidth() else Modifier.width(44.dp))
                        .focusRequester(railAccountFocus)
                        .onFocusChanged { accFocused = it.isFocused }
                        .focusProperties {
                            left = activeRailFocus
                            right = rightTarget
                            up = railAccountFocus
                            down = if (!hasTopHeader) {
                                railFocusRequesters.getValue(middleEntries.first())
                            } else {
                                FocusRequester.Default
                            }
                        }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionRight -> {
                                    runCatching { rightTarget.requestFocus() }
                                    true
                                }
                                Key.DirectionLeft -> {
                                    runCatching { activeRailFocus.requestFocus() }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (hasTopHeader) {
                                        onAvatarDown()
                                        true
                                    } else {
                                        false
                                    }
                                }
                                else -> false
                            }
                        },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent,
                        focusedContainerColor = Color(0xFF272727),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = RailZeroBorder,
                        focusedBorder = RailZeroBorder
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (accFocused) Modifier.border(2.5.dp, Color.White, CircleShape)
                                        else Modifier
                                    )
                                    .background(Color(0xFF272727)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (signedIn && avatarUrl != null) {
                                    val req = remember(avatarUrl) {
                                        ImageRequest.Builder(context)
                                            .data(avatarUrl)
                                            .size(72, 72)
                                            .precision(Precision.INEXACT)
                                            .allowHardware(true)
                                            .crossfade(100)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = req,
                                        contentDescription = accLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                    )
                                } else {
                                    Icon(
                                        imageVector = TvIcons.Account,
                                        contentDescription = accLabel,
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        if (expanded) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = accLabel,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (accFocused) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .graphicsLayer { alpha = labelAlpha }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Middle Navigation Destinations: Search, Home, Music, Gaming, Subscriptions, Library
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                middleEntries.forEachIndexed { index, dest ->
                    RailNavItem(
                        dest = dest,
                        isSelected = selected == dest,
                        expanded = expanded,
                        labelAlpha = labelAlpha,
                        focusRequester = railFocusRequesters.getValue(dest),
                        upFocus = if (index == 0) railAccountFocus else railFocusRequesters.getValue(middleEntries[index - 1]),
                        downFocus = if (index == middleEntries.lastIndex) {
                            railFocusRequesters.getValue(bottomEntries.first())
                        } else {
                            railFocusRequesters.getValue(middleEntries[index + 1])
                        },
                        contentFocusRequester = contentFocusRequester,
                        fallbackFocusRequester = micFocusRequester,
                        onSelect = { onSelect(dest) }
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Bottom Pinned Destinations: Settings + About / Updates
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                bottomEntries.forEachIndexed { index, dest ->
                    RailNavItem(
                        dest = dest,
                        isSelected = selected == dest,
                        expanded = expanded,
                        labelAlpha = labelAlpha,
                        focusRequester = railFocusRequesters.getValue(dest),
                        upFocus = if (index == 0) {
                            railFocusRequesters.getValue(middleEntries.last())
                        } else {
                            railFocusRequesters.getValue(bottomEntries[index - 1])
                        },
                        downFocus = if (index == bottomEntries.lastIndex) {
                            railFocusRequesters.getValue(dest)
                        } else {
                            railFocusRequesters.getValue(bottomEntries[index + 1])
                        },
                        contentFocusRequester = contentFocusRequester,
                        fallbackFocusRequester = micFocusRequester,
                        onSelect = { onSelect(dest) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RailNavItem(
    dest: RailDestination,
    isSelected: Boolean,
    expanded: Boolean,
    labelAlpha: Float,
    focusRequester: FocusRequester,
    upFocus: FocusRequester,
    downFocus: FocusRequester,
    contentFocusRequester: FocusRequester,
    fallbackFocusRequester: FocusRequester,
    onSelect: () -> Unit
) {
    var itemFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onSelect,
        modifier = Modifier
            .height(44.dp)
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier.width(44.dp))
            .focusRequester(focusRequester)
            .onFocusChanged { itemFocused = it.isFocused }
            .focusProperties {
                right = contentFocusRequester
                up = upFocus
                down = downFocus
            }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionRight) {
                    if (runCatching { contentFocusRequester.requestFocus() }.isFailure) {
                        runCatching { fallbackFocusRequester.requestFocus() }
                    }
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(RailItemShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0xFF272727) else Color.Transparent,
            focusedContainerColor = Color(0xFFF1F1F1),
            contentColor = if (isSelected) Color.White else Color(0xFF8E8E8E),
            focusedContentColor = Color(0xFF0F0F0F)
        ),
        border = ClickableSurfaceDefaults.border(
            border = RailZeroBorder,
            focusedBorder = Border(BorderStroke(2.dp, Color.White))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Fixed 44.dp icon slot guarantees icon never crushes during collapse/expand
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = dest.icon,
                    contentDescription = dest.label,
                    tint = when {
                        itemFocused -> Color(0xFF0F0F0F)
                        isSelected -> Color.White
                        else -> Color(0xFF8E8E8E)
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
            if (expanded) {
                Text(
                    text = dest.label,
                    fontSize = 14.sp,
                    fontWeight = if (itemFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        itemFocused -> Color(0xFF0F0F0F)
                        isSelected -> Color.White
                        else -> Color(0xFFCCCCCC)
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .graphicsLayer { alpha = labelAlpha }
                )
            }
        }
    }
}

@Composable
private fun AboutUpdatesDialog(
    onShowUpdate: (UpdateCheckDto) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }
    var statusText by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)

    LaunchedEffect(Unit) {
        kotlinx.coroutines.yield()
        runCatching { primaryFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(55f)
            .background(Color(0xD9000000))
            .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 480.dp, max = 600.dp)
                .background(StColors.Surface, RoundedCornerShape(18.dp))
                .border(1.dp, Color(0xFF333333), RoundedCornerShape(18.dp))
                .pointerInput(Unit) { detectTapGestures(onTap = {}) }
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.assahtout_brand_logo),
                    contentDescription = "M. ASSAHTOUT TV",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color(0x33FFFFFF), CircleShape)
                )
                Column {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                append("M. ASSAHTOUT ")
                            }
                            withStyle(SpanStyle(color = Color(0xFFFF1E2D), fontWeight = FontWeight.ExtraBold)) {
                                append("TV")
                            }
                        },
                        fontSize = 20.sp
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} • Developed by Mohammed Assahtout",
                        color = StColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(
                    text = "نسألكم الدعاء لي ولوالديَّ بالمغفرة وحفظهما من كل سوء 🤍",
                    color = Color(0xFFE6DFD3).copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    style = TextStyle(textDirection = TextDirection.Rtl),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1E1E1E), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            statusText?.let {
                Text(
                    text = it,
                    color = StColors.TextPrimary,
                    fontSize = 13.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(
                    label = if (checking) "Checking…" else "Check for Updates",
                    selected = true,
                    modifier = Modifier.focusRequester(primaryFocus),
                    onClick = {
                        if (checking) return@TvButton
                        checking = true
                        statusText = "Checking GitHub Releases…"
                        scope.launch {
                            NativeBridge.checkGitHubUpdate(BuildConfig.VERSION_NAME).fold(
                                onSuccess = { rel ->
                                    checking = false
                                    val newer = rel.hasUpdate &&
                                        rel.apkUrl != null &&
                                        AppUpdater.isNewerVersion(rel.tag, BuildConfig.VERSION_NAME)
                                    if (newer) {
                                        onShowUpdate(rel)
                                    } else {
                                        statusText = if (rel.apkUrl != null) {
                                            "You are up to date (latest: ${rel.tag})."
                                        } else {
                                            "Latest version installed (${BuildConfig.VERSION_NAME})."
                                        }
                                    }
                                },
                                onFailure = { e ->
                                    checking = false
                                    statusText = "Update check failed: ${e.message}"
                                }
                            )
                        }
                    }
                )
                TvButton(label = "Close", onClick = onDismiss)
            }
        }
    }
}
