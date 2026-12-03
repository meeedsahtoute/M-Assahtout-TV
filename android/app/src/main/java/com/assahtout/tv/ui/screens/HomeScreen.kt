package com.assahtout.tv.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.assahtout.tv.core.AuthStatusDto
import com.assahtout.tv.core.FeedCache
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.ProgressEntryDto
import com.assahtout.tv.core.RawItemDto
import com.assahtout.tv.core.SearchFilterDto
import com.assahtout.tv.core.VideoItemDto
import com.assahtout.tv.ui.ErrorPane
import com.assahtout.tv.ui.TvLandscapeVideoCard
import com.assahtout.tv.ui.TvShelfSkeletonRow
import com.assahtout.tv.ui.TvSquareMediaCard
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

enum class HomeBrowseMode {
    HOME,
    MUSIC,
    GAMING
}

private enum class ShelfLayoutKind {
    LANDSCAPE_16_9,
    SQUARE_1_1
}

private data class HomeShelfData(
    val key: String,
    val title: String,
    val kind: ShelfLayoutKind,
    val items: List<RawItemDto>
)

private const val EXPLORE_MUSIC = "explore:UC-9-kyTW8ZkZNDHQJ6FgpwQ"
private const val EXPLORE_GAMING = "explore:UCOpNcN46UbXVtpKMrmU4Abg"
private const val EXPLORE_NEWS = "explore:UCYfdidRxbB8Qhf0Nx7ioOYw"
private const val EXPLORE_SPORTS = "explore:UCEgdi0XIXXZ-qJOFPf4JSKw"
private const val EXPLORE_LIVE = "explore:UC4R8DWoMoI7CAwX8_LjQHig"
private const val EXPLORE_LEARNING = "explore:UCtFRv9O2AHqOZjjynzrv-xg"

private val FAMILY_UNSAFE_TRIGGERS = listOf(
    "explicit", "uncensored", "nsfw", "18+", "adult only", "sexy", "bikini",
    "lingerie", "twerk", "strip", "naked", "nude", "hot & talking",
    "hot and talking", "wap", "onlyfans", "sensual", "erotic", "seductive",
    "dirty", "boudoir", "playboy", "fetish"
)

private val WAP_WORD_REGEX = Regex("(?<![\\p{L}\\p{N}])wap(?![\\p{L}\\p{N}])")

internal fun isFamilySafeVideo(title: String, channel: String): Boolean {
    val t = title.lowercase()
    val c = channel.lowercase()
    for (kw in FAMILY_UNSAFE_TRIGGERS) {
        if (kw == "wap") {
            if (WAP_WORD_REGEX.containsMatchIn(t) || WAP_WORD_REGEX.containsMatchIn(c)) return false
        } else if (t.contains(kw) || c.contains(kw)) {
            return false
        }
    }
    return true
}

internal fun RawItemDto.isFamilySafe(): Boolean = when {
    Video != null -> isFamilySafeVideo(Video.title, Video.channelName)
    Playlist != null -> isFamilySafeVideo(Playlist.title, Playlist.channelName.orEmpty())
    Channel != null -> isFamilySafeVideo(Channel.name, Channel.handle.orEmpty())
    else -> true
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    browseMode: HomeBrowseMode = HomeBrowseMode.HOME,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    searchPillFocusRequester: FocusRequester,
    onRegisterHeaderDown: ((() -> Unit)?) -> Unit = {},
    authStatus: AuthStatusDto = AuthStatusDto(),
    authRefreshNonce: Int = 0,
    isHomeActive: Boolean = true,
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val memPrimary = remember(browseMode) {
        when (browseMode) {
            HomeBrowseMode.HOME -> FeedCache.readHomeFeedMemory("for_you")
            HomeBrowseMode.MUSIC -> FeedCache.readHomeFeedMemory(EXPLORE_MUSIC)
            HomeBrowseMode.GAMING -> FeedCache.readHomeFeedMemory(EXPLORE_GAMING)
        }
    }
    val memMusic = remember(browseMode) {
        if (browseMode == HomeBrowseMode.HOME) {
            FeedCache.readHomeFeedMemory(EXPLORE_LEARNING)
        } else {
            FeedCache.readHomeFeedMemory(EXPLORE_MUSIC)
        }
    }

    var primaryItems by remember(browseMode) { mutableStateOf(memPrimary?.items.orEmpty()) }
    var musicItems by remember(browseMode) { mutableStateOf(memMusic?.items.orEmpty()) }
    var recentItems by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var subsOrLiveItems by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var gamingItems by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var newsOrSportsItems by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var progressMap by remember(browseMode) { mutableStateOf(memPrimary?.progress.orEmpty()) }
    var loading by remember(browseMode) { mutableStateOf(memPrimary == null || memPrimary.items.isEmpty()) }
    var error by remember(browseMode) { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    val listState = rememberLazyListState()
    val shelfFirstCardRequesters = remember { List(6) { FocusRequester() } }
    val rowStates = remember { List(6) { LazyListState() } }
    var lastFocusedShelf by remember(browseMode) { mutableIntStateOf(0) }
    val lastFocusedCardInShelf = remember(browseMode) { mutableStateMapOf<Int, Int>() }
    var hasAppliedInitialFocus by remember(browseMode) { mutableStateOf(false) }

    LaunchedEffect(browseMode, authRefreshNonce, reloadNonce) {
        error = null
        when (browseMode) {
            HomeBrowseMode.HOME -> {
                val diskHome = async { FeedCache.readHomeFeed(context, "for_you") }
                val diskFeatured = async { FeedCache.readHomeFeed(context, EXPLORE_LEARNING) }
                val diskRecent = async { FeedCache.readHomeFeed(context, "recent") }
                val diskGaming = async { FeedCache.readHomeFeed(context, EXPLORE_GAMING) }

                diskHome.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && primaryItems.isEmpty()) {
                        primaryItems = cached.items
                        progressMap = progressMap + cached.progress
                        loading = false
                    }
                }
                diskFeatured.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && musicItems.isEmpty()) {
                        musicItems = cached.items
                    }
                }
                diskRecent.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && recentItems.isEmpty()) {
                        recentItems = cached.items
                    }
                }
                diskGaming.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && gamingItems.isEmpty()) {
                        gamingItems = cached.items
                    }
                }

                val forYouJob = async { NativeBridge.getHomeFeed("for_you", null) }
                val featuredLearningJob = async { NativeBridge.getHomeFeed(EXPLORE_LEARNING, null) }
                val featuredSportsJob = async { NativeBridge.getHomeFeed(EXPLORE_SPORTS, null) }
                val recentJob = async { NativeBridge.getHomeFeed("recent", null) }
                val subsOrLiveJob = async {
                    if (authStatus.tvSignedIn) {
                        NativeBridge.getHomeFeed("subscriptions", null)
                    } else {
                        NativeBridge.getHomeFeed(EXPLORE_LIVE, null)
                    }
                }
                val gamingJob = async { NativeBridge.getHomeFeed(EXPLORE_GAMING, null) }
                val newsJob = async { NativeBridge.getHomeFeed(EXPLORE_NEWS, null) }

                forYouJob.await().fold(
                    onSuccess = { res ->
                        primaryItems = res.items
                        progressMap = progressMap + res.progress
                        loading = false
                        launch { FeedCache.writeHomeFeed(context, "for_you", res) }
                    },
                    onFailure = { e ->
                        if (primaryItems.isEmpty()) error = e.message ?: "Failed to load home feed"
                        loading = false
                    }
                )
                val featuredPool = ArrayList<RawItemDto>()
                featuredLearningJob.await().onSuccess { res ->
                    featuredPool.addAll(res.items)
                    progressMap = progressMap + res.progress
                    if (res.items.isNotEmpty()) {
                        launch { FeedCache.writeHomeFeed(context, EXPLORE_LEARNING, res) }
                    }
                }
                featuredSportsJob.await().onSuccess { res ->
                    featuredPool.addAll(res.items)
                    progressMap = progressMap + res.progress
                }
                var resolvedFeatured = dedupeRawItems(featuredPool)
                if (resolvedFeatured.isNotEmpty()) {
                    musicItems = resolvedFeatured
                } else {
                    resolvedFeatured = musicItems
                }
                val primaryIds = primaryItems.mapTo(HashSet(primaryItems.size)) { rawItemStableId(it) }
                val distinctFeaturedCount = resolvedFeatured.count {
                    it.Video?.isShort != true && it.isFamilySafe() && !primaryIds.contains(rawItemStableId(it))
                }
                if (distinctFeaturedCount < 4) {
                    NativeBridge.search("documentary science nature 4k", SearchFilterDto(), null).onSuccess { res ->
                        if (res.items.isNotEmpty()) {
                            val combined = dedupeRawItems(resolvedFeatured + res.items)
                            musicItems = combined
                            progressMap = progressMap + res.progress
                            launch { FeedCache.writeHomeFeed(context, EXPLORE_LEARNING, res) }
                        }
                    }
                }
                recentJob.await().onSuccess { res ->
                    if (res.items.isNotEmpty()) {
                        recentItems = res.items
                        progressMap = progressMap + res.progress
                        launch { FeedCache.writeHomeFeed(context, "recent", res) }
                    }
                }
                subsOrLiveJob.await().onSuccess { res ->
                    if (res.items.isNotEmpty()) {
                        subsOrLiveItems = res.items
                        progressMap = progressMap + res.progress
                    } else if (authStatus.tvSignedIn) {
                        NativeBridge.getHomeFeed(EXPLORE_LIVE, null).onSuccess { liveRes ->
                            subsOrLiveItems = liveRes.items
                            progressMap = progressMap + liveRes.progress
                        }
                    }
                }
                gamingJob.await().onSuccess { res ->
                    if (res.items.isNotEmpty()) {
                        gamingItems = res.items
                        progressMap = progressMap + res.progress
                        launch { FeedCache.writeHomeFeed(context, EXPLORE_GAMING, res) }
                    }
                }
                newsJob.await().onSuccess { res ->
                    if (res.items.isNotEmpty()) {
                        newsOrSportsItems = res.items
                        progressMap = progressMap + res.progress
                    }
                }
            }

            HomeBrowseMode.MUSIC -> {
                val diskMusic = async { FeedCache.readHomeFeed(context, EXPLORE_MUSIC) }
                diskMusic.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && primaryItems.isEmpty()) {
                        primaryItems = cached.items
                        progressMap = progressMap + cached.progress
                        loading = false
                    }
                }
                val musicJob = async { NativeBridge.getHomeFeed(EXPLORE_MUSIC, null) }
                val liveJob = async { NativeBridge.getHomeFeed(EXPLORE_LIVE, null) }
                val forYouJob = async { NativeBridge.getHomeFeed("for_you", null) }

                musicJob.await().fold(
                    onSuccess = { res ->
                        primaryItems = res.items
                        musicItems = res.items
                        progressMap = progressMap + res.progress
                        loading = false
                        launch { FeedCache.writeHomeFeed(context, EXPLORE_MUSIC, res) }
                    },
                    onFailure = { e ->
                        if (primaryItems.isEmpty()) error = e.message ?: "Failed to load music feed"
                        loading = false
                    }
                )
                liveJob.await().onSuccess { res ->
                    subsOrLiveItems = res.items
                    progressMap = progressMap + res.progress
                }
                forYouJob.await().onSuccess { res ->
                    recentItems = res.items
                    progressMap = progressMap + res.progress
                }
            }

            HomeBrowseMode.GAMING -> {
                val diskGaming = async { FeedCache.readHomeFeed(context, EXPLORE_GAMING) }
                diskGaming.await()?.let { cached ->
                    if (cached.items.isNotEmpty() && primaryItems.isEmpty()) {
                        primaryItems = cached.items
                        progressMap = progressMap + cached.progress
                        loading = false
                    }
                }
                val gamingJob = async { NativeBridge.getHomeFeed(EXPLORE_GAMING, null) }
                val liveJob = async { NativeBridge.getHomeFeed(EXPLORE_LIVE, null) }
                val sportsJob = async { NativeBridge.getHomeFeed(EXPLORE_SPORTS, null) }
                val newsJob = async { NativeBridge.getHomeFeed(EXPLORE_NEWS, null) }

                gamingJob.await().fold(
                    onSuccess = { res ->
                        primaryItems = res.items
                        gamingItems = res.items
                        progressMap = progressMap + res.progress
                        loading = false
                        launch { FeedCache.writeHomeFeed(context, EXPLORE_GAMING, res) }
                    },
                    onFailure = { e ->
                        if (primaryItems.isEmpty()) error = e.message ?: "Failed to load gaming feed"
                        loading = false
                    }
                )
                liveJob.await().onSuccess { res ->
                    subsOrLiveItems = res.items
                    progressMap = progressMap + res.progress
                }
                sportsJob.await().onSuccess { res ->
                    recentItems = res.items
                    progressMap = progressMap + res.progress
                }
                newsJob.await().onSuccess { res ->
                    newsOrSportsItems = res.items
                    progressMap = progressMap + res.progress
                }
            }
        }
    }

    val shelves = remember(
        browseMode,
        primaryItems,
        musicItems,
        recentItems,
        subsOrLiveItems,
        gamingItems,
        newsOrSportsItems,
        authStatus.tvSignedIn
    ) {
        buildShelvesForMode(
            browseMode = browseMode,
            primaryItems = primaryItems,
            musicItems = musicItems,
            recentItems = recentItems,
            subsOrLiveItems = subsOrLiveItems,
            gamingItems = gamingItems,
            newsOrSportsItems = newsOrSportsItems,
            signedIn = authStatus.tvSignedIn
        )
    }

    val hasAnyCards = shelves.isNotEmpty()
    val safeActiveShelf = lastFocusedShelf.coerceIn(0, (shelves.size - 1).coerceAtLeast(0))

    fun focusShelfAt(shelfIndex: Int) {
        if (shelves.isEmpty()) {
            runCatching { searchPillFocusRequester.requestFocus() }
            return
        }
        val clamped = shelfIndex.coerceIn(0, shelves.lastIndex)
        scope.launch {
            runCatching { listState.animateScrollToItem(clamped) }
            repeat(4) {
                yield()
                if (runCatching { shelfFirstCardRequesters[clamped].requestFocus() }.isSuccess) {
                    return@launch
                }
                delay(16L)
            }
        }
    }

    DisposableEffect(shelves.size) {
        onRegisterHeaderDown { focusShelfAt(0) }
        onDispose { onRegisterHeaderDown(null) }
    }

    LaunchedEffect(isHomeActive, shelves.firstOrNull()?.items?.isNotEmpty()) {
        if (isHomeActive && !hasAppliedInitialFocus && shelves.isNotEmpty() && shelves.first().items.isNotEmpty()) {
            delay(80L)
            var focused = runCatching { shelfFirstCardRequesters[0].requestFocus() }.isSuccess
            if (!focused) {
                delay(140L)
                focused = runCatching { shelfFirstCardRequesters[0].requestFocus() }.isSuccess
            }
            if (focused) {
                hasAppliedInitialFocus = true
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            loading && shelves.isEmpty() -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    item(key = "skel_0") { TvShelfSkeletonRow(titleWidth = 190.dp, isSquare = false) }
                    item(key = "skel_1") {
                        TvShelfSkeletonRow(
                            titleWidth = 170.dp,
                            isSquare = browseMode != HomeBrowseMode.GAMING
                        )
                    }
                    item(key = "skel_2") { TvShelfSkeletonRow(titleWidth = 165.dp, isSquare = false) }
                }
            }

            error != null && shelves.isEmpty() -> {
                ErrorPane(
                    message = error!!,
                    onRetry = {
                        loading = true
                        reloadNonce += 1
                    }
                )
            }

            shelves.isEmpty() -> {
                ErrorPane(
                    message = "No videos found for this feed.",
                    onRetry = {
                        loading = true
                        reloadNonce += 1
                    }
                )
            }

            else -> {
                val verticalInertia = com.assahtout.tv.ui.rememberScrollInertiaTilt(listState, maxDegrees = 2.4f)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    itemsIndexed(
                        items = shelves,
                        key = { _, shelf -> shelf.key },
                        contentType = { _, shelf -> shelf.kind.name }
                    ) { shelfIdx, shelf ->
                        val rowState = rowStates[shelfIdx.coerceIn(0, rowStates.lastIndex)]
                        val rowInertia = com.assahtout.tv.ui.rememberScrollInertiaTilt(rowState, maxDegrees = 2.0f)
                        val firstCardRequester = shelfFirstCardRequesters[shelfIdx.coerceIn(0, shelfFirstCardRequesters.lastIndex)]

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    cameraDistance = 14f * density
                                    rotationX = verticalInertia
                                    rotationY = rowInertia
                                }
                        ) {
                            Text(
                                text = shelf.title,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 20.dp, bottom = 6.dp)
                            )

                            LazyRow(
                                state = rowState,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                contentPadding = PaddingValues(start = 20.dp, end = 56.dp, top = 8.dp, bottom = 8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(
                                    items = shelf.items,
                                    key = { cardIdx, raw -> "${shelf.key}_${rawItemStableId(raw)}_$cardIdx" },
                                    contentType = { _, _ -> shelf.kind.name }
                                ) { cardIdx, raw ->
                                    val videoDto = remember(raw) { raw.toDisplayVideoItem() }
                                    val handleCardClick = {
                                        when {
                                            raw.Video != null -> onPlayVideo(raw.Video)
                                            raw.Playlist != null -> onOpenPlaylist(raw.Playlist.id)
                                            raw.Channel != null -> onOpenChannel(raw.Channel.id)
                                        }
                                    }

                                    val cardModifier = Modifier
                                        .then(
                                            if (cardIdx == 0) {
                                                Modifier
                                                    .focusRequester(firstCardRequester)
                                                    .then(
                                                        if (shelfIdx == safeActiveShelf) {
                                                            Modifier.focusRequester(contentFocusRequester)
                                                        } else {
                                                            Modifier
                                                        }
                                                    )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                lastFocusedShelf = shelfIdx
                                                lastFocusedCardInShelf[shelfIdx] = cardIdx
                                                val visible = rowState.layoutInfo.visibleItemsInfo
                                                val info = visible.firstOrNull { it.index == cardIdx }
                                                val vpEnd = rowState.layoutInfo.viewportEndOffset
                                                val needsScroll = info == null ||
                                                    info.offset < 12 ||
                                                    (info.offset + info.size) > (vpEnd - 24)
                                                if (needsScroll) {
                                                    scope.launch {
                                                        runCatching { rowState.animateScrollToItem(cardIdx) }
                                                    }
                                                }
                                            }
                                        }
                                        .focusProperties {
                                            if (cardIdx == 0) left = railFocusRequester
                                            up = if (shelfIdx == 0) {
                                                searchPillFocusRequester
                                            } else {
                                                shelfFirstCardRequesters[(shelfIdx - 1).coerceAtLeast(0)]
                                            }
                                            if (shelfIdx < shelves.lastIndex) {
                                                down = shelfFirstCardRequesters[(shelfIdx + 1).coerceAtMost(shelfFirstCardRequesters.lastIndex)]
                                            }
                                        }
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when {
                                                ev.key == Key.DirectionLeft && cardIdx == 0 -> {
                                                    runCatching { railFocusRequester.requestFocus() }
                                                    true
                                                }
                                                ev.key == Key.DirectionUp && shelfIdx == 0 -> {
                                                    runCatching { searchPillFocusRequester.requestFocus() }
                                                    true
                                                }
                                                ev.key == Key.DirectionUp && shelfIdx > 0 -> {
                                                    focusShelfAt(shelfIdx - 1)
                                                    true
                                                }
                                                ev.key == Key.DirectionDown && shelfIdx < shelves.lastIndex -> {
                                                    focusShelfAt(shelfIdx + 1)
                                                    true
                                                }
                                                else -> false
                                            }
                                        }

                                    when (shelf.kind) {
                                        ShelfLayoutKind.LANDSCAPE_16_9 -> TvLandscapeVideoCard(
                                            video = videoDto,
                                            progress = if (raw.Video != null) progressMap[raw.Video.id] else null,
                                            onClick = handleCardClick,
                                            modifier = cardModifier,
                                            prefetchOnFocus = raw.Video != null
                                        )
                                        ShelfLayoutKind.SQUARE_1_1 -> TvSquareMediaCard(
                                            video = videoDto,
                                            onClick = handleCardClick,
                                            modifier = cardModifier,
                                            prefetchOnFocus = raw.Video != null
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
}

private fun buildShelvesForMode(
    browseMode: HomeBrowseMode,
    primaryItems: List<RawItemDto>,
    musicItems: List<RawItemDto>,
    recentItems: List<RawItemDto>,
    subsOrLiveItems: List<RawItemDto>,
    gamingItems: List<RawItemDto>,
    newsOrSportsItems: List<RawItemDto>,
    signedIn: Boolean
): List<HomeShelfData> {
    val usedIds = HashSet<String>(64)
    fun takeUniqueNonShorts(source: List<RawItemDto>, limit: Int = 18): List<RawItemDto> {
        if (source.isEmpty()) return emptyList()
        val picked = ArrayList<RawItemDto>(limit.coerceAtMost(source.size))
        for (item in source) {
            if (item.Video?.isShort == true) continue
            if (!item.isFamilySafe()) continue
            val stableId = rawItemStableId(item)
            if (usedIds.add(stableId)) {
                picked.add(item)
                if (picked.size >= limit) break
            }
        }
        return picked
    }

    val cleanPrimary = primaryItems.filter { it.Video?.isShort != true && it.isFamilySafe() }
        .ifEmpty { primaryItems.filter { it.isFamilySafe() } }
    return when (browseMode) {
        HomeBrowseMode.HOME -> {
            val out = ArrayList<HomeShelfData>(5)
            val recommendedList = takeUniqueNonShorts(cleanPrimary, 18)
            if (recommendedList.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "home_recommended",
                        title = "Recommended videos",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = recommendedList
                    )
                )
            }
            val featuredList = takeUniqueNonShorts(musicItems, 18)
            if (featuredList.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "home_featured_square",
                        title = "Featured & Trending",
                        kind = ShelfLayoutKind.SQUARE_1_1,
                        items = featuredList
                    )
                )
            }
            val recentList = takeUniqueNonShorts(recentItems, 18)
            if (recentList.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "home_recent",
                        title = "Recently uploaded",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = recentList
                    )
                )
            }
            val subLiveList = takeUniqueNonShorts(subsOrLiveItems, 18)
            if (subLiveList.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "home_subs_or_live",
                        title = if (signedIn) "Subscriptions" else "Live & Trending",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = subLiveList
                    )
                )
            }
            val gnCombined = takeUniqueNonShorts(dedupeRawItems(gamingItems + newsOrSportsItems), 18)
            if (gnCombined.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "home_gaming_news",
                        title = "Gaming & News",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = gnCombined
                    )
                )
            }
            out
        }

        HomeBrowseMode.MUSIC -> {
            val out = ArrayList<HomeShelfData>(3)
            val topMusicPool = dedupeRawItems(cleanPrimary.ifEmpty { musicItems } + musicItems)
            val topMusic = takeUniqueNonShorts(topMusicPool, 12)
            if (topMusic.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "music_recommended",
                        title = "Music videos",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = topMusic
                    )
                )
            }
            val quickPicks = takeUniqueNonShorts(topMusicPool, 18)
            if (quickPicks.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "music_quick_picks",
                        title = "Quick picks",
                        kind = ShelfLayoutKind.SQUARE_1_1,
                        items = quickPicks
                    )
                )
            }
            val liveMusic = takeUniqueNonShorts(subsOrLiveItems.ifEmpty { recentItems }, 18)
            if (liveMusic.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "music_live",
                        title = "Live & Performances",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = liveMusic
                    )
                )
            }
            out
        }

        HomeBrowseMode.GAMING -> {
            val out = ArrayList<HomeShelfData>(3)
            val topGaming = takeUniqueNonShorts(cleanPrimary.ifEmpty { gamingItems }, 18)
            if (topGaming.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "gaming_trending",
                        title = "Gaming",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = topGaming
                    )
                )
            }
            val liveGaming = takeUniqueNonShorts(subsOrLiveItems, 18)
            if (liveGaming.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "gaming_live",
                        title = "Live streams",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = liveGaming
                    )
                )
            }
            val sportsNews = takeUniqueNonShorts(dedupeRawItems(recentItems + newsOrSportsItems), 18)
            if (sportsNews.isNotEmpty()) {
                out.add(
                    HomeShelfData(
                        key = "gaming_sports_news",
                        title = "Sports & News",
                        kind = ShelfLayoutKind.LANDSCAPE_16_9,
                        items = sportsNews
                    )
                )
            }
            out
        }
    }
}

private fun dedupeRawItems(list: List<RawItemDto>): List<RawItemDto> {
    if (list.isEmpty()) return emptyList()
    val seen = HashSet<String>(list.size)
    return list.filter { raw -> seen.add(rawItemStableId(raw)) }
}

private fun rawItemStableId(item: RawItemDto): String = when {
    item.Video != null -> "v:${item.Video.id}"
    item.Playlist != null -> "p:${item.Playlist.id}"
    item.Channel != null -> "c:${item.Channel.id}"
    else -> "other:${item.hashCode()}"
}

private fun RawItemDto.toDisplayVideoItem(): VideoItemDto = when {
    Video != null -> Video
    Playlist != null -> VideoItemDto(
        id = Playlist.firstVideoId ?: Playlist.id,
        title = Playlist.title,
        channelName = Playlist.channelName.orEmpty(),
        thumbnail = Playlist.thumbnail.orEmpty(),
        durationText = Playlist.videoCountText
    )
    Channel != null -> VideoItemDto(
        id = Channel.id,
        title = Channel.name,
        channelName = Channel.subscribersText ?: "Channel",
        thumbnail = Channel.avatar.orEmpty()
    )
    else -> VideoItemDto()
}
