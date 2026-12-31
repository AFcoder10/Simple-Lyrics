package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.HomeShelf
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.ShelfItem
import com.lyrq.player.core.Track
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

private val HOME_MOODS = listOf("Energize", "Relax", "Focus", "Workout", "Commute")

/**
 * BitChord-inspired monochrome editorial Home screen with progressive live-blurred header,
 * 3x2 Speed Dial artwork grid, tall Top Picks gallery cards, and aligned horizontal shelves.
 */
@Composable
fun HomeScreen(
    hazeState: HazeState,
    currentTrackKey: String?,
    recentTracks: List<Track>,
    bottomPadding: Dp,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenSettings: () -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    val blurOn = LocalLiveBlurEnabled.current
    val listState = rememberLazyListState()
    var shelves by remember { mutableStateOf<List<HomeShelf>>(emptyList()) }
    var moodTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var selectedMoodIdx by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(true) }
    var moodLoading by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        shelves = AppContainer.sourceResolver.getHomeShelves()
        loading = false
    }

    LaunchedEffect(selectedMoodIdx) {
        if (selectedMoodIdx < 0) {
            moodTracks = emptyList()
            moodLoading = false
            return@LaunchedEffect
        }
        moodLoading = true
        val mood = HOME_MOODS[selectedMoodIdx]
        moodTracks = AppContainer.sourceResolver.search("$mood music", SearchFilter.SONGS).tracks
        moodLoading = false
    }

    val headerBlurFraction by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
            }
        }
    }

    val speedDialTracks = remember(shelves, recentTracks) {
        val fromShelves = shelves.flatMap { s ->
            s.items.filterIsInstance<ShelfItem.TrackItem>().map { it.track }
        }
        (recentTracks + fromShelves).distinctBy { it.stableKey }.take(6)
    }

    val topPicks = remember(shelves) {
        shelves.flatMap { it.items }
            .filterNot { it is ShelfItem.ArtistItem }
            .distinctBy { itemKey(it) }
            .take(8)
    }

    val topPickKeys = remember(topPicks) { topPicks.mapTo(HashSet()) { itemKey(it) } }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        // Scrollable content tagged as Haze backdrop source for BOTH top header & bottom chrome
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState),
            contentPadding = PaddingValues(top = statusBarTop + 70.dp, bottom = bottomPadding + 28.dp),
            verticalArrangement = Arrangement.spacedBy(LayoutTokens.SectionGap),
        ) {
            // 1. Mood Filter Pills (tap active pill to clear)
            item("mood_pills") {
                FilterPillRow(
                    labels = HOME_MOODS,
                    selectedIndex = selectedMoodIdx,
                    onSelect = { idx ->
                        selectedMoodIdx = if (selectedMoodIdx == idx) -1 else idx
                    },
                )
            }

            if (selectedMoodIdx >= 0) {
                if (moodLoading) {
                    item("mood_loading") { TrackListSkeleton(count = 6) }
                } else if (moodTracks.isNotEmpty()) {
                    item("mood_header") { SectionHeader(title = "${HOME_MOODS[selectedMoodIdx]} mix") }
                    items(moodTracks.size, key = { "mood_${moodTracks[it].stableKey}_$it" }) { idx ->
                        val track = moodTracks[idx]
                        TrackRow(
                            track = track,
                            isCurrent = track.stableKey == currentTrackKey,
                            onClick = { onPlayTracks(moodTracks, idx) },
                            onMoreClick = { onTrackMore(track) },
                        )
                    }
                } else {
                    item("mood_empty") {
                        Text(
                            "No tracks found for ${HOME_MOODS[selectedMoodIdx]}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PlayerColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 24.dp),
                        )
                    }
                }
            } else {
                // 2. Speed Dial — clean 3x2 square artwork tile grid (BitChord signature)
                if (speedDialTracks.size >= 3) {
                    item("speed_dial") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = "Speed dial")
                            Column(
                                modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                speedDialTracks.chunked(3).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rowItems.forEach { track ->
                                            SpeedDialTile(
                                                track = track,
                                                isCurrent = track.stableKey == currentTrackKey,
                                                onClick = {
                                                    val idx = speedDialTracks.indexOfFirst { it.stableKey == track.stableKey }.coerceAtLeast(0)
                                                    onPlayTracks(speedDialTracks, idx)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Loading Skeletons (exact shape match to real shelves)
                if (loading && shelves.isEmpty()) {
                    item("home_skeleton") {
                        Column(verticalArrangement = Arrangement.spacedBy(LayoutTokens.SectionGap)) {
                            Column(
                                modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ShimmerBox(Modifier.width(120.dp).height(20.dp), RoundedCornerShape(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    repeat(3) {
                                        ShimmerBox(Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(10.dp))
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.padding(start = LayoutTokens.PageGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                repeat(3) {
                                    ShimmerBox(Modifier.width(172.dp).height(220.dp), RoundedCornerShape(14.dp))
                                }
                            }
                            TrackListSkeleton(count = 4)
                        }
                    }
                }

                // 4. Empty / Retry State
                if (!loading && shelves.isEmpty()) {
                    item("home_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = LayoutTokens.PageGutter, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Couldn't load Home", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary)
                            Text("Check your connection or browse via Search.", style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
                            Button(
                                onClick = { reloadKey++ },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Primary, contentColor = PlayerColors.OnPrimary),
                            ) { Text("Retry", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }

                // 5. Top Picks — tall editorial artwork cards (pure monochrome typography, zero loud tint)
                if (topPicks.isNotEmpty()) {
                    item("top_picks") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(title = "Top picks")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(topPicks, key = { "tp_${itemKey(it)}" }) { item ->
                                    TopPickPosterCard(
                                        item = item,
                                        onClick = {
                                            when (item) {
                                                is ShelfItem.TrackItem -> onPlayTracks(listOf(item.track), 0)
                                                is ShelfItem.AlbumItem -> onOpenAlbum(item.album)
                                                is ShelfItem.ArtistItem -> onOpenArtist(item.artist)
                                                is ShelfItem.PlaylistItem -> onOpenPlaylist(item.playlist)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Clean Uniform Shelves (deduplicated against Top Picks so artwork never repeats right underneath!)
                val dedupedShelves = shelves.mapNotNull { shelf ->
                    val filtered = shelf.items.filterNot { itemKey(it) in topPickKeys }
                    if (filtered.size >= 2) shelf.copy(items = filtered) else null
                }
                items(dedupedShelves, key = { "shelf_${it.title}" }) { shelf ->
                    val trackItems = shelf.items.filterIsInstance<ShelfItem.TrackItem>()
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(title = shelf.title)
                        if (trackItems.size == shelf.items.size && trackItems.size >= 4) {
                            val tracks = trackItems.map { it.track }
                            Column {
                                tracks.take(4).forEachIndexed { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isCurrent = track.stableKey == currentTrackKey,
                                        onClick = { onPlayTracks(tracks, idx) },
                                        onMoreClick = { onTrackMore(track) },
                                    )
                                }
                            }
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(shelf.items, key = { "${shelf.title}_${itemKey(it)}" }) { item ->
                                    when (item) {
                                        is ShelfItem.TrackItem -> ShelfCard(
                                            title = item.track.title,
                                            subtitle = item.track.artist,
                                            artworkUrl = item.track.artworkUrl,
                                            onClick = { onPlayTracks(listOf(item.track), 0) },
                                        )
                                        is ShelfItem.AlbumItem -> ShelfCard(
                                            title = item.album.title,
                                            subtitle = item.album.artist,
                                            artworkUrl = item.album.artworkUrl,
                                            onClick = { onOpenAlbum(item.album) },
                                        )
                                        is ShelfItem.ArtistItem -> ShelfCard(
                                            title = item.artist.name,
                                            subtitle = "Artist",
                                            artworkUrl = item.artist.artworkUrl,
                                            isCircle = true,
                                            onClick = { onOpenArtist(item.artist) },
                                        )
                                        is ShelfItem.PlaylistItem -> ShelfCard(
                                            title = item.playlist.title,
                                            subtitle = item.playlist.author.ifBlank { "Playlist" },
                                            artworkUrl = item.playlist.artworkUrl,
                                            onClick = { onOpenPlaylist(item.playlist) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Progressive Live-Blurred Glass Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .liveGlassHeader(hazeState, blurEnabled = blurOn, scrollFraction = headerBlurFraction)
                .statusBarsPadding()
                .padding(horizontal = LayoutTokens.PageGutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Home",
                style = MaterialTheme.typography.headlineLarge,
                color = PlayerColors.TextPrimary,
            )
            GlassCircleButton(
                icon = AppIcons.Settings,
                contentDescription = "Settings",
                hazeState = hazeState,
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun SpeedDialTile(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(LayoutTokens.CardArtRadius)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interaction, 0.95f)
            .clip(shape)
            .thumbnailBorder(shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        ArtworkImage(
            url = track.artworkUrl,
            contentDescription = track.title,
            shape = shape,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .padding(horizontal = 7.dp, vertical = 6.dp),
        ) {
            Text(
                text = track.title,
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TopPickPosterCard(
    item: ShelfItem,
    onClick: () -> Unit,
) {
    val title = when (item) {
        is ShelfItem.TrackItem -> item.track.title
        is ShelfItem.AlbumItem -> item.album.title
        is ShelfItem.ArtistItem -> item.artist.name
        is ShelfItem.PlaylistItem -> item.playlist.title
    }
    val subtitle = when (item) {
        is ShelfItem.TrackItem -> item.track.artist
        is ShelfItem.AlbumItem -> item.album.artist.ifBlank { "Album" }
        is ShelfItem.ArtistItem -> "Artist"
        is ShelfItem.PlaylistItem -> item.playlist.author.ifBlank { "Playlist" }
    }
    val art = when (item) {
        is ShelfItem.TrackItem -> item.track.artworkUrl
        is ShelfItem.AlbumItem -> item.album.artworkUrl
        is ShelfItem.ArtistItem -> item.artist.artworkUrl
        is ShelfItem.PlaylistItem -> item.playlist.artworkUrl
    }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)

    // Caption sits cleanly BELOW the artwork so baked-in playlist cover text never collides!
    Column(
        modifier = Modifier
            .width(172.dp)
            .pressScale(interaction, 0.96f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        ArtworkImage(
            url = art,
            contentDescription = title,
            shape = shape,
            modifier = Modifier
                .width(172.dp)
                .height(210.dp)
                .thumbnailBorder(shape),
        )
        Spacer(Modifier.height(8.dp))
        Column(modifier = Modifier.height(38.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PlayerColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PlayerColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TrackListSkeleton(count: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShimmerBox(Modifier.size(LayoutTokens.RowArtSize), RoundedCornerShape(LayoutTokens.RowArtRadius))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBox(Modifier.width(190.dp).height(14.dp), RoundedCornerShape(5.dp))
                    ShimmerBox(Modifier.width(120.dp).height(11.dp), RoundedCornerShape(5.dp))
                }
            }
        }
    }
}

private fun itemKey(item: ShelfItem): String = when (item) {
    is ShelfItem.TrackItem -> "t_${item.track.stableKey}"
    is ShelfItem.AlbumItem -> "al_${item.album.id}"
    is ShelfItem.ArtistItem -> "ar_${item.artist.id}"
    is ShelfItem.PlaylistItem -> "pl_${item.playlist.id}"
}
