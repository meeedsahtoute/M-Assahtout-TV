package com.streamtube.tv.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.streamtube.tv.core.AuthStatusDto
import com.streamtube.tv.core.FeedCache
import com.streamtube.tv.core.NativeBridge
import com.streamtube.tv.core.RawItemDto
import com.streamtube.tv.core.SubscriptionDto
import com.streamtube.tv.core.VideoItemDto
import com.streamtube.tv.ui.LoadingPane
import com.streamtube.tv.ui.StColors
import com.streamtube.tv.ui.TvAccountButton
import com.streamtube.tv.ui.TvButton
import com.streamtube.tv.ui.VideoCard
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SubscriptionsScreen(
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    authStatus: AuthStatusDto = AuthStatusDto(),
    authRefreshNonce: Int = 0,
    onOpenAuth: () -> Unit = {},
    onPlayVideo: (VideoItemDto) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val memFeed = remember { FeedCache.readSubscriptionsFeedMemory() }

    var subs by remember { mutableStateOf<List<SubscriptionDto>>(emptyList()) }
    var items by remember { mutableStateOf(memFeed?.items.orEmpty()) }
    var progress by remember { mutableStateOf(memFeed?.progress.orEmpty()) }
    var loading by remember { mutableStateOf(memFeed == null || memFeed.items.isEmpty()) }
    var refreshing by remember { mutableStateOf(false) }

    fun refreshFeed(silent: Boolean = false) {
        scope.launch {
            if (!silent) refreshing = true
            NativeBridge.refreshSubscriptionsFeed().onSuccess { res ->
                items = res.items
                progress = res.progress
                FeedCache.writeSubscriptionsFeed(context, res)
            }
            NativeBridge.getSubscriptions().onSuccess { list ->
                subs = list
                FeedCache.writeSubscriptionsList(context, list)
            }
            refreshing = false
        }
    }

    LaunchedEffect(Unit) {
        val subsDisk = async { FeedCache.readSubscriptionsList(context) }
        val feedDisk = async { FeedCache.readSubscriptionsFeed(context) }
        subsDisk.await()?.let { subs = it }
        feedDisk.await()?.let { cached ->
            if (cached.items.isNotEmpty()) {
                items = cached.items
                progress = cached.progress
                loading = false
            }
        }

        val freshSubs = NativeBridge.getSubscriptions().getOrDefault(subs)
        subs = freshSubs
        if (freshSubs.isNotEmpty()) FeedCache.writeSubscriptionsList(context, freshSubs)

        val cached = NativeBridge.getCachedSubscriptionsFeed().getOrNull()
        if (cached != null && cached.items.isNotEmpty()) {
            items = cached.items
            progress = cached.progress
            loading = false
            FeedCache.writeSubscriptionsFeed(context, cached)
            refreshFeed(silent = true)
        } else if (freshSubs.isNotEmpty()) {
            NativeBridge.refreshSubscriptionsFeed().onSuccess { res ->
                items = res.items
                progress = res.progress
                FeedCache.writeSubscriptionsFeed(context, res)
            }
            loading = false
        } else {
            NativeBridge.getHomeFeed("subscriptions").onSuccess { res ->
                items = res.items
                progress = res.progress
                FeedCache.writeSubscriptionsFeed(context, res)
            }
            loading = false
        }
    }

    LaunchedEffect(authRefreshNonce) {
        if (authRefreshNonce > 0) {
            refreshFeed(silent = false)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Subscriptions (${subs.size})",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = StColors.TextPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TvAccountButton(
                    authStatus = authStatus,
                    onClick = onOpenAuth,
                    modifier = Modifier
                        .then(if (subs.isEmpty()) Modifier.focusRequester(contentFocusRequester) else Modifier)
                        .focusProperties { left = railFocusRequester }
                )
                TvButton(
                    label = if (refreshing) "Syncing…" else "Refresh All",
                    onClick = { if (!refreshing) refreshFeed(silent = false) },
                    selected = refreshing
                )
            }
        }

        if (subs.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = subs,
                    key = { _, sub -> sub.channelId },
                    contentType = { _, _ -> "sub_channel" }
                ) { idx, sub ->
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(
                        targetValue = if (focused) 1.06f else 1f,
                        animationSpec = tween(durationMillis = 100),
                        label = "sub_scale"
                    )
                    val avatarReq = remember(sub.avatar) {
                        ImageRequest.Builder(context)
                            .data(sub.avatar)
                            .size(96, 96)
                            .precision(Precision.INEXACT)
                            .allowHardware(true)
                            .crossfade(120)
                            .build()
                    }
                    Surface(
                        onClick = { onOpenChannel(sub.channelId) },
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .onFocusChanged { focused = it.isFocused }
                            .then(
                                if (idx == 0) {
                                    Modifier
                                        .focusRequester(contentFocusRequester)
                                        .focusProperties { left = railFocusRequester }
                                } else Modifier
                            ),
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(0.dp, Color.Transparent)),
                            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent))
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(78.dp)
                                .padding(vertical = 4.dp)
                        ) {
                            AsyncImage(
                                model = avatarReq,
                                contentDescription = sub.name,
                                contentScale = ContentScale.Crop,
                                filterQuality = FilterQuality.Low,
                                modifier = Modifier
                                    .size(52.dp)
                                    .then(
                                        if (focused) Modifier.border(2.5.dp, Color.White, CircleShape)
                                        else Modifier
                                    )
                                    .clip(CircleShape)
                                    .background(StColors.SurfaceElevated)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = sub.name,
                                fontSize = 11.sp,
                                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (focused) Color.White else StColors.TextSecondary
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        when {
            loading -> LoadingPane("Loading subscriptions…")
            items.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
                ) {
                    Text(
                        text = if (authStatus.tvSignedIn) {
                            "No subscription videos yet. Subscribe to channels or refresh."
                        } else {
                            "Sign in with Google to sync your YouTube subscriptions, or subscribe to channels locally."
                        },
                        color = StColors.TextSecondary,
                        fontSize = 15.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!authStatus.tvSignedIn) {
                            TvButton(label = "Sign In with Google", selected = true, onClick = onOpenAuth)
                        }
                        TvButton(label = "Refresh", selected = authStatus.tvSignedIn, onClick = { refreshFeed(false) })
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = items,
                        key = { idx, item -> "sub_${item.Video?.id ?: idx}_$idx" },
                        contentType = { _, _ -> "video_card" }
                    ) { idx, item: RawItemDto ->
                        item.Video?.let { v ->
                            VideoCard(
                                video = v,
                                progress = progress[v.id],
                                onClick = { onPlayVideo(v) },
                                modifier = if (idx % 3 == 0) {
                                    Modifier.focusProperties { left = railFocusRequester }
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
