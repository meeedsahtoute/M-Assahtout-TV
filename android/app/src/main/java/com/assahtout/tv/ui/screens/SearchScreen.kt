package com.assahtout.tv.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.ProgressEntryDto
import com.assahtout.tv.core.RawItemDto
import com.assahtout.tv.core.SearchFilterDto
import com.assahtout.tv.core.VideoItemDto
import com.assahtout.tv.ui.ErrorPane
import com.assahtout.tv.ui.LoadingPane
import com.assahtout.tv.ui.StColors
import com.assahtout.tv.ui.TvButton
import com.assahtout.tv.ui.TvChip
import com.assahtout.tv.ui.TvCircleIconButton
import com.assahtout.tv.ui.TvIcons
import com.assahtout.tv.ui.TvTextField
import com.assahtout.tv.ui.VideoCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val KEY_ROWS: List<List<String>> = listOf(
    listOf("a", "b", "c", "d", "e", "f"),
    listOf("g", "h", "i", "j", "k", "l"),
    listOf("m", "n", "o", "p", "q", "r"),
    listOf("s", "t", "u", "v", "w", "x"),
    listOf("y", "z", "1", "2", "3", "4"),
    listOf("5", "6", "7", "8", "9", "0")
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var filter by remember { mutableStateOf(SearchFilterDto()) }
    var results by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var progress by remember { mutableStateOf<Map<String, ProgressEntryDto>>(emptyMap()) }
    var continuation by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var voiceStatus by remember { mutableStateOf<String?>(null) }
    var searchedOnce by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    fun runSearch(q: String, f: SearchFilterDto = filter, cont: String? = null) {
        val trimmed = q.trim()
        if (trimmed.isEmpty() && cont == null) return
        voiceStatus = null
        scope.launch {
            if (cont == null) {
                loading = true
                error = null
                searchedOnce = true
            } else {
                if (loadingMore) return@launch
                loadingMore = true
            }
            NativeBridge.search(trimmed, f, cont).fold(
                onSuccess = { res ->
                    val safeItems = res.items.filter { it.isFamilySafe() }
                    if (cont == null) {
                        results = safeItems
                        progress = res.progress
                    } else {
                        results = results + safeItems
                        progress = progress + res.progress
                    }
                    continuation = res.continuation
                    loading = false
                    loadingMore = false
                },
                onFailure = { e ->
                    if (cont == null) {
                        error = e.message ?: "Search failed"
                        loading = false
                    } else {
                        loadingMore = false
                    }
                }
            )
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                query = spoken
                runSearch(spoken)
            }
        }
    }

    fun launchVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search M. ASSAHTOUT TV")
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            voiceLauncher.launch(intent)
        } else {
            voiceStatus = "Voice recognizer not installed on this device"
        }
    }

    LaunchedEffect(query) {
        delay(160)
        NativeBridge.searchSuggestions(query).onSuccess { suggestions = it }
    }

    LaunchedEffect(gridState, continuation, results.size) {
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
                    runSearch(query, filter, tok)
                }
            }
    }

    // Authentic YouTube TV (Cobalt) 3-Column Split Search Screen
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left Column: 6-column A-Z / 0-9 D-Pad Keyboard + Mic + Space/Backspace/Clear
        Column(
            modifier = Modifier
                .width(296.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TvCircleIconButton(
                    icon = TvIcons.Mic,
                    label = "Voice",
                    onClick = { launchVoiceSearch() },
                    modifier = Modifier.focusProperties { left = railFocusRequester }
                )
                TvTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search…",
                    imeAction = ImeAction.Search,
                    onSubmit = { runSearch(query) },
                    modifier = Modifier.weight(1f)
                )
            }

            voiceStatus?.let { msg ->
                Text(msg, color = StColors.Warning, fontSize = 11.sp)
            }

            // 6x6 Cobalt Character Pad
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KEY_ROWS.forEachIndexed { rIdx, rowKeys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowKeys.forEachIndexed { cIdx, ch ->
                            val isOriginKey = rIdx == 0 && cIdx == 0
                            SearchKeyTile(
                                label = ch,
                                onClick = { query += ch },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .then(
                                        if (isOriginKey) {
                                            Modifier
                                                .focusRequester(contentFocusRequester)
                                                .focusProperties { left = railFocusRequester }
                                        } else if (cIdx == 0) {
                                            Modifier.focusProperties { left = railFocusRequester }
                                        } else Modifier
                                    )
                            )
                        }
                    }
                }
            }

            // Space / Backspace / Clear row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchKeyTile(
                    label = "Space",
                    onClick = { if (query.isNotEmpty() && !query.endsWith(" ")) query += " " },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(40.dp)
                        .focusProperties { left = railFocusRequester }
                )
                Surface(
                    onClick = { if (query.isNotEmpty()) query = query.dropLast(1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = StColors.Chip,
                        focusedContainerColor = StColors.FocusPillBg,
                        contentColor = StColors.TextPrimary,
                        focusedContentColor = StColors.FocusPillFg
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent)),
                        focusedBorder = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent))
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(imageVector = TvIcons.Backspace, contentDescription = "Backspace", modifier = Modifier.size(18.dp))
                    }
                }
                SearchKeyTile(
                    label = "Clear",
                    onClick = { query = "" },
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                )
            }

            TvButton(
                label = "Search",
                selected = query.isNotBlank(),
                onClick = { runSearch(query) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties { left = railFocusRequester }
            )
        }

        // Center Column: Live Suggestions List
        Column(
            modifier = Modifier
                .width(220.dp)
                .fillMaxHeight()
                .background(Color(0xFF141414), RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (query.isBlank()) "Recent & Trending" else "Suggestions",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = StColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = suggestions,
                    key = { idx, s -> "sug_${idx}_$s" },
                    contentType = { _, _ -> "suggestion_row" }
                ) { _, sugg ->
                    Surface(
                        onClick = {
                            query = sugg
                            runSearch(sugg)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = StColors.FocusPillBg,
                            contentColor = StColors.TextPrimary,
                            focusedContentColor = StColors.FocusPillFg
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent)),
                            focusedBorder = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent))
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(imageVector = TvIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                text = sugg,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Right Column: Filter Chips + 16:9 Results Grid
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val kindOptions = listOf(0 to "All", 1 to "Videos", 2 to "Channels", 3 to "Playlists")
                itemsIndexed(kindOptions, key = { _, it -> "kind_${it.first}" }, contentType = { _, _ -> "filter_chip" }) { _, (code, label) ->
                    TvChip(
                        label = label,
                        selected = filter.kind == code,
                        onClick = {
                            filter = filter.copy(kind = code)
                            if (query.isNotBlank()) runSearch(query, filter)
                        }
                    )
                }
                val sortOptions = listOf(0 to "Relevance", 2 to "Upload Date", 3 to "View Count")
                itemsIndexed(sortOptions, key = { _, it -> "sort_${it.first}" }, contentType = { _, _ -> "filter_chip" }) { _, (code, label) ->
                    TvChip(
                        label = label,
                        selected = filter.sort == code,
                        onClick = {
                            filter = filter.copy(sort = code)
                            if (query.isNotBlank()) runSearch(query, filter)
                        }
                    )
                }
                item(key = "filter_4k", contentType = "filter_chip") {
                    TvChip(
                        label = "4K",
                        selected = filter.fourK,
                        onClick = {
                            filter = filter.copy(fourK = !filter.fourK)
                            if (query.isNotBlank()) runSearch(query, filter)
                        }
                    )
                }
                item(key = "filter_live", contentType = "filter_chip") {
                    TvChip(
                        label = "Live",
                        selected = filter.live,
                        onClick = {
                            filter = filter.copy(live = !filter.live)
                            if (query.isNotBlank()) runSearch(query, filter)
                        }
                    )
                }
            }

            when {
                loading -> LoadingPane("Searching…")
                error != null -> ErrorPane(error!!, onRetry = { runSearch(query) })
                !searchedOnce -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Use the D-Pad keyboard, Voice Mic, or pick a suggestion to search",
                            color = StColors.TextSecondary,
                            fontSize = 15.sp
                        )
                    }
                }
                results.isEmpty() -> ErrorPane("No results for \"$query\"")
                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 240.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = results,
                            key = { idx, item ->
                                when {
                                    item.Video != null -> "sv_${item.Video.id}_$idx"
                                    item.Channel != null -> "sc_${item.Channel.id}_$idx"
                                    item.Playlist != null -> "sp_${item.Playlist.id}_$idx"
                                    else -> "sr_$idx"
                                }
                            },
                            contentType = { _, item ->
                                when {
                                    item.Video != null -> "video_card"
                                    item.Channel != null -> "channel_card"
                                    else -> "playlist_card"
                                }
                            }
                        ) { _, item ->
                            when {
                                item.Video != null -> VideoCard(
                                    video = item.Video,
                                    progress = progress[item.Video.id],
                                    onClick = { onPlayVideo(item.Video) }
                                )
                                item.Channel != null -> VideoCard(
                                    video = VideoItemDto(
                                        id = item.Channel.id,
                                        title = item.Channel.name,
                                        channelName = listOfNotNull(item.Channel.handle, item.Channel.subscribersText).joinToString(" • "),
                                        thumbnail = item.Channel.avatar.orEmpty()
                                    ),
                                    onClick = { onOpenChannel(item.Channel.id) },
                                    prefetchOnFocus = false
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
                                    prefetchOnFocus = false
                                )
                            }
                        }
                        if (continuation != null) {
                            item(
                                key = "search_load_more",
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
                                        label = if (loadingMore) "Loading…" else "Load More",
                                        selected = true,
                                        onClick = { if (!loadingMore) continuation?.let { runSearch(query, filter, it) } }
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

@Composable
private fun SearchKeyTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StColors.Chip,
            focusedContainerColor = StColors.FocusPillBg,
            contentColor = StColors.TextPrimary,
            focusedContentColor = StColors.FocusPillFg
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent)),
            focusedBorder = Border(androidx.compose.foundation.BorderStroke(0.dp, Color.Transparent))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}
