package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.HomeShelf
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.ShelfItem
import com.lyrq.player.core.Track
import com.lyrq.player.core.extractVibrantAccent
import java.util.Calendar

@Composable
fun HomeScreen(
    currentTrackKey: String?,
    recentTracks: List<Track>,
    addonsCount: Int,
    bottomPadding: Dp,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenAddons: () -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    var shelves by remember { mutableStateOf<List<HomeShelf>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        loading = true
        shelves = AppContainer.sourceResolver.getHomeShelves()
        loading = false
    }

    val quickPickTracks = remember(shelves, recentTracks) {
        val fromShelves = shelves.flatMap { shelf ->
            shelf.items.filterIsInstance<ShelfItem.TrackItem>().map { it.track }
        }
        (recentTracks + fromShelves).distinctBy { it.stableKey }.take(6)
    }

    val topPicks = remember(shelves) {
        shelves.flatMap { it.items }.take(8)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding + 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Greeting Header + Settings/Addons Gear
        item("header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(greetingText(), style = MaterialTheme.typography.headlineLarge, color = PlayerColors.TextPrimary)
                    Text(
                        if (addonsCount > 0) "YouTube Music + $addonsCount addon${if (addonsCount == 1) "" else "s"}" else "YouTube Music • Lyrq Player",
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayerColors.TextMuted,
                    )
                }
                IconButton(
                    onClick = onOpenAddons,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(PlayerColors.SurfaceElevated),
                ) {
                    Icon(AppIcons.Settings, contentDescription = "Sources & Addons", tint = PlayerColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Quick Picks 2-column compact grid
        if (quickPickTracks.isNotEmpty()) {
            item("quick_picks") {
                Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quick picks", style = MaterialTheme.typography.titleLarge, color = PlayerColors.TextPrimary)
                    quickPickTracks.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { track ->
                                QuickPickCard(
                                    track = track,
                                    isCurrent = track.stableKey == currentTrackKey,
                                    onClick = {
                                        val idx = quickPickTracks.indexOfFirst { it.stableKey == track.stableKey }.coerceAtLeast(0)
                                        onPlayTracks(quickPickTracks, idx)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Loading Skeleton
        if (loading && shelves.isEmpty()) {
            item("loading") {
                Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(2) {
                            ShimmerBox(modifier = Modifier.width(240.dp).height(152.dp), shape = RoundedCornerShape(18.dp))
                        }
                    }
                    repeat(4) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShimmerBox(modifier = Modifier.size(50.dp), shape = RoundedCornerShape(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ShimmerBox(modifier = Modifier.width(180.dp).height(14.dp), shape = RoundedCornerShape(6.dp))
                                ShimmerBox(modifier = Modifier.width(110.dp).height(11.dp), shape = RoundedCornerShape(6.dp))
                            }
                        }
                    }
                }
            }
        }

        // Empty / Retry State
        if (!loading && shelves.isEmpty()) {
            item("empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Couldn't load Home feed", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary)
                    Text("Check your connection or use Search to play anything.", style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextMuted)
                    Button(
                        onClick = { reloadKey++ },
                        colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Accent),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Retry") }
                }
            }
        }

        // Artwork-tinted Top Picks Hero Carousel
        if (topPicks.isNotEmpty()) {
            item("top_picks") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Top picks for you",
                        style = MaterialTheme.typography.titleLarge,
                        color = PlayerColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(topPicks, key = { itemKey(it) }) { item ->
                            HeroPickCard(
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

        // Dynamic InnerTube Shelves
        items(shelves, key = { it.title }) { shelf ->
            val trackItems = shelf.items.filterIsInstance<ShelfItem.TrackItem>()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = shelf.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = PlayerColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                if (trackItems.size == shelf.items.size && trackItems.size >= 4) {
                    val tracks = trackItems.map { it.track }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        tracks.take(5).forEachIndexed { idx, track ->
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
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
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

@Composable
private fun QuickPickCard(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) PlayerColors.Accent.copy(alpha = 0.22f) else PlayerColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            url = track.artworkUrl,
            contentDescription = track.title,
            shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
            modifier = Modifier.size(54.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelMedium,
            color = if (isCurrent) PlayerColors.Accent else PlayerColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeroPickCard(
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
        is ShelfItem.AlbumItem -> "Album • ${item.album.artist}"
        is ShelfItem.ArtistItem -> "Artist"
        is ShelfItem.PlaylistItem -> item.playlist.author.ifBlank { "Playlist" }
    }
    val art = when (item) {
        is ShelfItem.TrackItem -> item.track.artworkUrl
        is ShelfItem.AlbumItem -> item.album.artworkUrl
        is ShelfItem.ArtistItem -> item.artist.artworkUrl
        is ShelfItem.PlaylistItem -> item.playlist.artworkUrl
    }
    var tint by remember(art) { mutableStateOf(Color(0xFF28222B)) }

    Box(
        modifier = Modifier
            .width(256.dp)
            .height(148.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(tint.copy(alpha = 0.72f), PlayerColors.SurfaceElevated),
                ),
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ArtworkImage(
                url = art,
                contentDescription = title,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(116.dp),
                onBitmapLoaded = { bmp -> extractVibrantAccent(bmp)?.let { tint = it } },
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.72f), maxLines = 2, overflow = TextOverflow.Ellipsis)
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

private fun greetingText(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Late night"
}
