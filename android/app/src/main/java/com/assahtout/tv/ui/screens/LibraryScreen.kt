package com.assahtout.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.assahtout.tv.core.AuthStatusDto
import com.assahtout.tv.core.HistoryEntryDto
import com.assahtout.tv.core.LocalPlaylistDto
import com.assahtout.tv.core.NativeBridge
import com.assahtout.tv.core.ProgressEntryDto
import com.assahtout.tv.core.VideoItemDto
import com.assahtout.tv.ui.ErrorPane
import com.assahtout.tv.ui.LoadingPane
import com.assahtout.tv.ui.StColors
import com.assahtout.tv.ui.TvAccountButton
import com.assahtout.tv.ui.TvButton
import com.assahtout.tv.ui.TvTextField
import com.assahtout.tv.ui.VideoCard
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LibraryScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    authStatus: AuthStatusDto = AuthStatusDto(),
    onOpenAuth: () -> Unit = {},
    onPlayVideo: (VideoItemDto) -> Unit
) {
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<List<HistoryEntryDto>>(emptyList()) }
    var shelves by remember { mutableStateOf<List<Pair<LocalPlaylistDto, List<VideoItemDto>>>>(emptyList()) }
    var progressMap by remember { mutableStateOf<Map<String, ProgressEntryDto>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var newPlaylistName by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }

    fun reloadAll() {
        scope.launch {
            loading = true
            val histDeferred = async { NativeBridge.getHistory("", 40).getOrDefault(emptyList()) }
            val pls = NativeBridge.getLocalPlaylists().getOrDefault(emptyList())
            val loadedShelves = pls.map { pl ->
                async {
                    val res = NativeBridge.getLocalPlaylistItems(pl.id).getOrNull()
                    val vids = res?.items?.mapNotNull { it.Video }.orEmpty()
                    pl to vids to (res?.progress.orEmpty())
                }
            }.map { it.await() }

            history = histDeferred.await()
            val mergedProgress = HashMap<String, ProgressEntryDto>()
            val shelfPairs = ArrayList<Pair<LocalPlaylistDto, List<VideoItemDto>>>(loadedShelves.size)
            for ((pair, pMap) in loadedShelves) {
                shelfPairs.add(pair)
                mergedProgress.putAll(pMap)
            }
            shelves = shelfPairs
            progressMap = mergedProgress
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        reloadAll()
    }

    BackHandler(enabled = showCreate) {
        showCreate = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Library", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = StColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TvAccountButton(
                    authStatus = authStatus,
                    onClick = onOpenAuth,
                    modifier = Modifier
                        .then(if (history.isEmpty() && shelves.isEmpty()) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties { left = railFocusRequester }
                )
                TvButton(label = "+ New Playlist", onClick = { showCreate = !showCreate })
                if (history.isNotEmpty()) {
                    TvButton(
                        label = "Clear History",
                        onClick = {
                            scope.launch {
                                NativeBridge.clearHistory()
                                reloadAll()
                            }
                        }
                    )
                }
            }
        }

        if (showCreate) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = "Playlist name…",
                    onSubmit = {
                        val name = newPlaylistName.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                NativeBridge.createLocalPlaylist(name).onSuccess {
                                    newPlaylistName = ""
                                    showCreate = false
                                    reloadAll()
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                TvButton(
                    label = "Create",
                    selected = true,
                    onClick = {
                        val name = newPlaylistName.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                NativeBridge.createLocalPlaylist(name).onSuccess {
                                    newPlaylistName = ""
                                    showCreate = false
                                    reloadAll()
                                }
                            }
                        }
                    }
                )
            }
        }

        when {
            loading -> LoadingPane("Loading library…")
            history.isEmpty() && shelves.all { it.second.isEmpty() } -> {
                ErrorPane("Your watch history and playlists are empty.")
            }
            else -> {
                var assignedContentFocus = false
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (history.isNotEmpty()) {
                        val takeFocusHere = !assignedContentFocus
                        assignedContentFocus = true
                        item(key = "shelf_history", contentType = "library_shelf") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "History",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = StColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 28.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 28.dp),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                                ) {
                                    itemsIndexed(
                                        items = history,
                                        key = { idx, entry -> "hist_${entry.video.id}_$idx" },
                                        contentType = { _, _ -> "video_card" }
                                    ) { idx, entry ->
                                        VideoCard(
                                            video = entry.video,
                                            progress = ProgressEntryDto(entry.progress, entry.duration),
                                            onClick = { onPlayVideo(entry.video) },
                                            modifier = Modifier
                                                .width(276.dp)
                                                .then(
                                                    if (idx == 0 && takeFocusHere) {
                                                        Modifier
                                                            .focusRequester(contentFocusRequester)
                                                            .focusProperties { left = railFocusRequester }
                                                    } else if (idx == 0) {
                                                        Modifier.focusProperties { left = railFocusRequester }
                                                    } else Modifier
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    shelves.forEach { (pl, vids) ->
                        if (vids.isNotEmpty()) {
                            val takeFocusHere = !assignedContentFocus
                            assignedContentFocus = true
                            item(key = "shelf_pl_${pl.id}", contentType = "library_shelf") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 28.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${pl.name} (${vids.size})",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = StColors.TextPrimary
                                        )
                                        if (!pl.protected) {
                                            TvButton(
                                                label = "Delete",
                                                onClick = {
                                                    scope.launch {
                                                        NativeBridge.deleteLocalPlaylist(pl.id)
                                                        reloadAll()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 28.dp),
                                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                                    ) {
                                        itemsIndexed(
                                            items = vids,
                                            key = { idx, v -> "pl_${pl.id}_${v.id}_$idx" },
                                            contentType = { _, _ -> "video_card" }
                                        ) { idx, v ->
                                            VideoCard(
                                                video = v,
                                                progress = progressMap[v.id],
                                                onClick = { onPlayVideo(v) },
                                                modifier = Modifier
                                                    .width(276.dp)
                                                    .then(
                                                        if (idx == 0 && takeFocusHere) {
                                                            Modifier
                                                                .focusRequester(contentFocusRequester)
                                                                .focusProperties { left = railFocusRequester }
                                                        } else if (idx == 0) {
                                                            Modifier.focusProperties { left = railFocusRequester }
                                                        } else Modifier
                                                    )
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
}
