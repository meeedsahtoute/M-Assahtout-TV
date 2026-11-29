package com.streamtube.tv.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.streamtube.tv.core.ChannelPageDto
import com.streamtube.tv.core.NativeBridge
import com.streamtube.tv.core.ProgressEntryDto
import com.streamtube.tv.core.RawItemDto
import com.streamtube.tv.core.VideoItemDto
import com.streamtube.tv.ui.ErrorPane
import com.streamtube.tv.ui.LoadingPane
import com.streamtube.tv.ui.StColors
import com.streamtube.tv.ui.TvButton
import com.streamtube.tv.ui.TvChip
import com.streamtube.tv.ui.VideoCard
import kotlinx.coroutines.launch

@Composable
fun ChannelScreen(
    channelId: String,
    onBack: () -> Unit,
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<ChannelPageDto?>(null) }
    var items by remember { mutableStateOf<List<RawItemDto>>(emptyList()) }
    var progress by remember { mutableStateOf<Map<String, ProgressEntryDto>>(emptyMap()) }
    var continuation by remember { mutableStateOf<String?>(null) }
    var isSubscribed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun loadTab(params: String?) {
        scope.launch {
            loading = true
            error = null
            NativeBridge.getChannel(channelId, params).fold(
                onSuccess = { res ->
                    page = res.channel
                    items = res.channel.page.items
                    continuation = res.channel.page.continuation
                    progress = res.progress
                    isSubscribed = res.isSubscribed
                    loading = false
                },
                onFailure = { e ->
                    error = e.message ?: "Failed to load channel"
                    loading = false
                }
            )
        }
    }

    LaunchedEffect(channelId) {
        loadTab(null)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Authentic YouTube TV Channel Banner + Circular Avatar + Metadata Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 14.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(StColors.Surface)
        ) {
            page?.banner?.takeIf { it.isNotBlank() }?.let { bannerUrl ->
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(bannerUrl)
                        .size(1280, 220)
                        .precision(Precision.INEXACT)
                        .crossfade(120)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x550F0F0F), Color(0xE60F0F0F))
                            )
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TvButton(label = "Back", onClick = onBack)
                page?.info?.let { info ->
                    val avatarReq = remember(info.avatar) {
                        ImageRequest.Builder(context)
                            .data(info.avatar)
                            .size(128, 128)
                            .precision(Precision.INEXACT)
                            .allowHardware(true)
                            .crossfade(120)
                            .build()
                    }
                    AsyncImage(
                        model = avatarReq,
                        contentDescription = info.name,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(StColors.SurfaceElevated)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(info.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        val meta = listOfNotNull(info.handle, info.subscribersText, info.videoCountText).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(meta, fontSize = 13.sp, color = StColors.TextSecondary)
                        }
                    }
                    TvButton(
                        label = if (isSubscribed) "Subscribed" else "Subscribe",
                        selected = isSubscribed,
                        onClick = {
                            scope.launch {
                                if (isSubscribed) {
                                    NativeBridge.unsubscribe(info.id)
                                    isSubscribed = false
                                } else {
                                    NativeBridge.subscribe(info.id, info.name, info.avatar)
                                    isSubscribed = true
                                }
                            }
                        }
                    )
                }
            }
        }

        page?.tabs?.takeIf { it.isNotEmpty() }?.let { tabs ->
            LazyRow(
                contentPadding = PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(tabs, key = { it.title }, contentType = { "channel_tab" }) { tab ->
                    TvChip(
                        label = tab.title,
                        selected = tab.selected,
                        onClick = { loadTab(tab.params) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        when {
            loading -> LoadingPane("Loading channel…")
            error != null -> ErrorPane(error!!, onRetry = { loadTab(null) })
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 270.dp),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = items,
                        key = { idx, item ->
                            when {
                                item.Video != null -> "chv_${item.Video.id}_$idx"
                                item.Playlist != null -> "chp_${item.Playlist.id}_$idx"
                                else -> "ch_$idx"
                            }
                        },
                        contentType = { _, item -> if (item.Playlist != null) "playlist_card" else "video_card" }
                    ) { _, item ->
                        when {
                            item.Video != null -> VideoCard(
                                video = item.Video,
                                progress = progress[item.Video.id],
                                onClick = { onPlayVideo(item.Video) }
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
                            key = "channel_load_more",
                            contentType = "footer",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TvButton(
                                    label = if (loadingMore) "Loading…" else "Load More",
                                    selected = true,
                                    onClick = {
                                        val tok = continuation ?: return@TvButton
                                        if (!loadingMore) {
                                            scope.launch {
                                                loadingMore = true
                                                NativeBridge.getChannelContinue(tok).onSuccess { res ->
                                                    items = items + res.items
                                                    progress = progress + res.progress
                                                    continuation = res.continuation
                                                }
                                                loadingMore = false
                                            }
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
}
