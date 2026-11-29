package com.streamtube.tv.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.streamtube.tv.core.AuthStatusDto
import com.streamtube.tv.core.ExploreCategoryDto
import com.streamtube.tv.core.FeedCache
import com.streamtube.tv.core.NativeBridge
import com.streamtube.tv.core.ProgressEntryDto
import com.streamtube.tv.core.RawItemDto
import com.streamtube.tv.core.VideoItemDto
import com.streamtube.tv.ui.ErrorPane
import com.streamtube.tv.ui.LoadingPane
import com.streamtube.tv.ui.ShortsCard
import com.streamtube.tv.ui.StColors
import com.streamtube.tv.ui.TvAccountButton
import com.streamtube.tv.ui.TvButton
import com.streamtube.tv.ui.TvChip
import com.streamtube.tv.ui.TvIcons
import com.streamtube.tv.ui.VideoCard
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    authStatus: AuthStatusDto = AuthStatusDto(),
    authRefreshNonce: Int = 0,
    onOpenAuth: () -> Unit = {},
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenSearch: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val memInitial = remember { FeedCache.readHomeFeedMemory("for_you") }

    var categories by remember { mutableStateOf<List<ExploreCategoryDto>>(emptyList()) }
    var selectedChip by remember { mutableStateOf("for_you") }
    var items by remember { mutableStateOf(memInitial?.items.orEmpty()) }
    var progress by remember { mutableStateOf(memInitial?.progress.orEmpty()) }
    var continuation by remember { mutableStateOf(memInitial?.continuation) }
    var shortsShelf by remember { mutableStateOf<List<VideoItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(memInitial == null || memInitial.items.isEmpty()) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val activeChipFocusRequester = remember { FocusRequester() }
    val firstVideoFocusRequester = remember { FocusRequester() }

    fun load(chip: String, cont: String? = null, forceSpinner: Boolean = true) {
        scope.launch {
            if (cont == null) {
                if (forceSpinner && items.isEmpty()) loading = true else refreshing = true
                error = null
            } else {
                if (loadingMore) return@launch
                loadingMore = true
            }

            NativeBridge.getHomeFeed(chip, cont).fold(
                onSuccess = { res ->
                    if (cont == null) {
                        items = res.items
                        progress = res.progress
                        FeedCache.writeHomeFeed(context, chip, res)
                    } else {
                        val seen = HashSet<String>(items.size)
                        for (existing in items) {
                            (existing.Video?.id ?: existing.Playlist?.id ?: existing.Channel?.id)?.let { seen.add(it) }
                        }
                        val append = res.items.filter { raw ->
                            val id = raw.Video?.id ?: raw.Playlist?.id ?: raw.Channel?.id
                            id == null || seen.add(id)
                        }
                        items = items + append
                        progress = progress + res.progress
                    }
                    continuation = res.continuation
                    loading = false
                    refreshing = false
                    loadingMore = false
                },
                onFailure = { e ->
                    if (cont == null && items.isEmpty()) {
                        error = e.message ?: "Failed to load feed"
                    }
                    loading = false
                    refreshing = false
                    loadingMore = false
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        val catsDeferred = async { FeedCache.readExploreCategories(context) }
        val homeDeferred = async { FeedCache.readHomeFeed(context, "for_you") }
        catsDeferred.await()?.let { categories = it }
        homeDeferred.await()?.let { cached ->
            if (cached.items.isNotEmpty()) {
                items = cached.items
                progress = cached.progress
                continuation = cached.continuation
                loading = false
            }
        }
        launch {
            NativeBridge.getExploreCategories().onSuccess { freshCats ->
                categories = freshCats
                FeedCache.writeExploreCategories(context, freshCats)
            }
        }
        launch {
            NativeBridge.getShortsFeed(null, null).onSuccess { res ->
                val list = res.items.mapNotNull { it.Video }.take(12)
                if (list.isNotEmpty()) shortsShelf = list
            }
        }
        load(chip = "for_you", cont = null, forceSpinner = items.isEmpty())
    }

    LaunchedEffect(authRefreshNonce) {
        if (authRefreshNonce > 0) {
            load(chip = selectedChip, cont = null, forceSpinner = false)
        }
    }

    LaunchedEffect(gridState, continuation, items.size) {
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }
            .map { (last, total) -> total > 0 && last >= total - 5 }
            .distinctUntilChanged()
            .collect { nearEnd ->
                val tok = continuation
                if (nearEnd && tok != null && !loadingMore && !loading) {
                    load(selectedChip, tok)
                }
            }
    }

    val chips = remember(categories) {
        buildList {
            add("for_you" to "All")
            add("recent" to "Recently uploaded")
            add("subscriptions" to "Subscriptions")
            for (c in categories) {
                add("explore:${c.channelId}" to c.name)
            }
        }
    }

    val inlineShorts = remember(items, shortsShelf) {
        val fromFeed = items.mapNotNull { it.Video }.filter { it.isShort }
        if (fromFeed.isNotEmpty()) fromFeed else shortsShelf
    }
    val mainItems = remember(items) {
        items.filter { it.Video?.isShort != true }
    }
    val hasVideos = mainItems.isNotEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        // Cobalt Topic Chips Header + Right Utility Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                modifier = Modifier
                    .weight(1f)
                    .clipToBounds()
            ) {
                itemsIndexed(
                    items = chips,
                    key = { _, item -> item.first },
                    contentType = { _, _ -> "category_chip" }
                ) { idx, (key, label) ->
                    val isActiveChip = (selectedChip == key) || (idx == 0 && chips.none { it.first == selectedChip })
                    TvChip(
                        label = label,
                        selected = selectedChip == key,
                        onClick = {
                            if (selectedChip != key) {
                                selectedChip = key
                                scope.launch {
                                    val cached = FeedCache.readHomeFeed(context, key)
                                    if (cached != null && cached.items.isNotEmpty()) {
                                        items = cached.items
                                        progress = cached.progress
                                        continuation = cached.continuation
                                        loading = false
                                    } else {
                                        items = emptyList()
                                        loading = true
                                    }
                                    load(key, forceSpinner = items.isEmpty())
                                }
                            }
                        },
                        modifier = Modifier
                            .then(if (isActiveChip) Modifier.focusRequester(activeChipFocusRequester) else Modifier)
                            .then(if (!hasVideos && isActiveChip) Modifier.focusRequester(contentFocusRequester) else Modifier)
                            .focusProperties {
                                if (idx == 0) left = railFocusRequester
                                down = if (hasVideos) firstVideoFocusRequester else FocusRequester.Default
                            }
                            .onPreviewKeyEvent { ev ->
                                when {
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && hasVideos -> {
                                        scope.launch {
                                            runCatching { gridState.scrollToItem(0) }
                                            kotlinx.coroutines.yield()
                                            runCatching { firstVideoFocusRequester.requestFocus() }
                                        }
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && idx == 0 -> {
                                        runCatching { railFocusRequester.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            }
                    )
                }
            }

            TvAccountButton(
                authStatus = authStatus,
                onClick = onOpenAuth,
                modifier = Modifier
                    .focusProperties {
                        down = if (hasVideos) firstVideoFocusRequester else FocusRequester.Default
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && hasVideos) {
                            scope.launch {
                                runCatching { gridState.scrollToItem(0) }
                                kotlinx.coroutines.yield()
                                runCatching { firstVideoFocusRequester.requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    }
            )
            TvButton(
                label = if (refreshing) "Syncing…" else "Refresh",
                onClick = { if (!refreshing) load(selectedChip, forceSpinner = false) },
                modifier = Modifier
                    .focusProperties {
                        down = if (hasVideos) firstVideoFocusRequester else FocusRequester.Default
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && hasVideos) {
                            scope.launch {
                                runCatching { gridState.scrollToItem(0) }
                                kotlinx.coroutines.yield()
                                runCatching { firstVideoFocusRequester.requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    }
            )
        }

        when {
            loading -> LoadingPane("Loading home feed…")
            error != null && items.isEmpty() -> ErrorPane(error!!, onRetry = { load(selectedChip) })
            items.isEmpty() -> ErrorPane("No videos found for this feed.", onRetry = { load(selectedChip) })
            else -> {
                val topRow = remember(mainItems) { mainItems.take(3) }
                val remaining = remember(mainItems) { if (mainItems.size > 3) mainItems.drop(3) else emptyList() }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = topRow,
                        key = { idx, item -> rawItemKey("top", idx, item) },
                        contentType = { _, item -> rawItemContentType(item) }
                    ) { idx, item ->
                        val cardModifier = Modifier
                            .then(
                                if (idx == 0) {
                                    Modifier
                                        .focusRequester(firstVideoFocusRequester)
                                        .focusRequester(contentFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .focusProperties {
                                up = activeChipFocusRequester
                                if (idx % 3 == 0) left = railFocusRequester
                            }
                            .onPreviewKeyEvent { ev ->
                                when {
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp -> {
                                        runCatching { activeChipFocusRequester.requestFocus() }
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && idx % 3 == 0 -> {
                                        runCatching { railFocusRequester.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            }
                        HomeRawCard(item, progress, onPlayVideo, onOpenChannel, onOpenPlaylist, modifier = cardModifier)
                    }

                    if (inlineShorts.isNotEmpty() && selectedChip == "for_you") {
                        item(
                            key = "home_shorts_shelf",
                            contentType = "shorts_shelf",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = TvIcons.Shorts,
                                        contentDescription = "Shorts",
                                        tint = StColors.YouTubeRed,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = "Shorts",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = StColors.TextPrimary
                                    )
                                }
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    itemsIndexed(
                                        items = inlineShorts,
                                        key = { idx, s -> "h_short_${s.id}_$idx" },
                                        contentType = { _, _ -> "shorts_card" }
                                    ) { idx, s ->
                                        ShortsCard(
                                            video = s,
                                            onClick = { onPlayVideo(s) },
                                            modifier = if (idx == 0) {
                                                Modifier
                                                    .focusProperties { left = railFocusRequester }
                                                    .onPreviewKeyEvent { ev ->
                                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                                                            runCatching { railFocusRequester.requestFocus() }
                                                            true
                                                        } else {
                                                            false
                                                        }
                                                    }
                                            } else {
                                                Modifier
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = remaining,
                        key = { idx, item -> rawItemKey("grid", idx, item) },
                        contentType = { _, item -> rawItemContentType(item) }
                    ) { idx, item ->
                        val cardModifier = if (idx % 3 == 0) {
                            Modifier
                                .focusProperties { left = railFocusRequester }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
                                        runCatching { railFocusRequester.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                        } else {
                            Modifier
                        }
                        HomeRawCard(item, progress, onPlayVideo, onOpenChannel, onOpenPlaylist, modifier = cardModifier)
                    }

                    if (continuation != null) {
                        item(
                            key = "load_more_footer",
                            contentType = "footer",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TvButton(
                                    label = if (loadingMore) "Loading more…" else "Load More",
                                    onClick = {
                                        if (!loadingMore) continuation?.let { load(selectedChip, it) }
                                    },
                                    selected = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rawItemKey(prefix: String, idx: Int, item: RawItemDto): String = when {
    item.Video != null -> "${prefix}_v_${item.Video.id}_$idx"
    item.Playlist != null -> "${prefix}_p_${item.Playlist.id}_$idx"
    item.Channel != null -> "${prefix}_c_${item.Channel.id}_$idx"
    else -> "${prefix}_raw_$idx"
}

private fun rawItemContentType(item: RawItemDto): String = when {
    item.Video != null -> "video_card"
    item.Playlist != null -> "playlist_card"
    else -> "channel_card"
}

@Composable
private fun HomeRawCard(
    item: RawItemDto,
    progress: Map<String, ProgressEntryDto>,
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        item.Video != null -> VideoCard(
            video = item.Video,
            progress = progress[item.Video.id],
            onClick = { onPlayVideo(item.Video) },
            modifier = modifier
        )
        item.Playlist != null -> VideoCard(
            video = VideoItemDto(
                id = item.Playlist.firstVideoId ?: item.Playlist.id,
                title = "[Playlist] ${item.Playlist.title}",
                channelName = item.Playlist.channelName.orEmpty(),
                thumbnail = item.Playlist.thumbnail.orEmpty(),
                durationText = item.Playlist.videoCountText
            ),
            onClick = { onOpenPlaylist(item.Playlist.id) },
            modifier = modifier,
            prefetchOnFocus = false
        )
        item.Channel != null -> VideoCard(
            video = VideoItemDto(
                id = item.Channel.id,
                title = item.Channel.name,
                channelName = item.Channel.subscribersText ?: "Channel",
                thumbnail = item.Channel.avatar.orEmpty()
            ),
            onClick = { onOpenChannel(item.Channel.id) },
            modifier = modifier,
            prefetchOnFocus = false
        )
    }
}
