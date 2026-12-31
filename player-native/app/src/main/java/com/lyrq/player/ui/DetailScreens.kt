package com.lyrq.player.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.Track
import com.lyrq.player.core.extractVibrantAccent

@Composable
fun AlbumDetailScreen(
    seedAlbum: Album,
    currentTrackKey: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    var album by remember(seedAlbum.id) { mutableStateOf(seedAlbum) }
    var loading by remember(seedAlbum.id) { mutableStateOf(seedAlbum.tracks.isEmpty()) }
    var accent by remember(seedAlbum.id) { mutableStateOf(Color(0xFF1F1F23)) }
    val savedIds by AppContainer.library.savedAlbumIds.collectAsState()
    val isSaved = album.id in savedIds

    LaunchedEffect(seedAlbum.id) {
        if (seedAlbum.tracks.isEmpty()) {
            loading = true
            AppContainer.sourceResolver.getAlbum(seedAlbum.id)?.let { album = it }
            loading = false
        }
    }

    DetailScaffold(
        title = album.title,
        subtitle = listOfNotNull(album.artist.ifBlank { null }, album.year).joinToString(" · "),
        artworkUrl = album.artworkUrl,
        accent = accent,
        isCircleArt = false,
        loading = loading,
        tracks = album.tracks,
        numbered = true,
        currentTrackKey = currentTrackKey,
        bottomPadding = bottomPadding,
        isSaved = isSaved,
        onToggleSave = { AppContainer.library.toggleSaveAlbum(album) },
        onAccentExtracted = { accent = it },
        onBack = onBack,
        onPlayAll = { if (album.tracks.isNotEmpty()) onPlayTracks(album.tracks, 0, false) },
        onShuffleAll = { if (album.tracks.isNotEmpty()) onPlayTracks(album.tracks, album.tracks.indices.random(), true) },
        onTrackClick = { idx -> onPlayTracks(album.tracks, idx, false) },
        onTrackMore = onTrackMore,
    )
}

@Composable
fun PlaylistDetailScreen(
    seedPlaylist: Playlist,
    currentTrackKey: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    var playlist by remember(seedPlaylist.id) { mutableStateOf(seedPlaylist) }
    var loading by remember(seedPlaylist.id) { mutableStateOf(seedPlaylist.tracks.isEmpty()) }
    var accent by remember(seedPlaylist.id) { mutableStateOf(Color(0xFF1C1E22)) }

    LaunchedEffect(seedPlaylist.id) {
        if (seedPlaylist.tracks.isEmpty()) {
            loading = true
            AppContainer.sourceResolver.getPlaylist(seedPlaylist.id)?.let { playlist = it }
            loading = false
        }
    }

    DetailScaffold(
        title = playlist.title,
        subtitle = buildString {
            if (playlist.author.isNotBlank()) append(playlist.author)
            if (playlist.tracks.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append("${playlist.tracks.size} songs")
            }
        },
        artworkUrl = playlist.artworkUrl,
        accent = accent,
        isCircleArt = false,
        loading = loading,
        tracks = playlist.tracks,
        numbered = false,
        currentTrackKey = currentTrackKey,
        bottomPadding = bottomPadding,
        onAccentExtracted = { accent = it },
        onBack = onBack,
        onPlayAll = { if (playlist.tracks.isNotEmpty()) onPlayTracks(playlist.tracks, 0, false) },
        onShuffleAll = { if (playlist.tracks.isNotEmpty()) onPlayTracks(playlist.tracks, playlist.tracks.indices.random(), true) },
        onTrackClick = { idx -> onPlayTracks(playlist.tracks, idx, false) },
        onTrackMore = onTrackMore,
    )
}

@Composable
fun ArtistDetailScreen(
    seedArtist: Artist,
    currentTrackKey: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    var artist by remember(seedArtist.id) { mutableStateOf(seedArtist) }
    var loading by remember(seedArtist.id) { mutableStateOf(seedArtist.topSongs.isEmpty() && seedArtist.albums.isEmpty()) }
    var accent by remember(seedArtist.id) { mutableStateOf(Color(0xFF1C1C20)) }
    val savedArtistIds by AppContainer.library.savedArtistIds.collectAsState()
    val isSaved = artist.id in savedArtistIds

    LaunchedEffect(seedArtist.id) {
        loading = true
        AppContainer.sourceResolver.getArtist(seedArtist.id)?.let { artist = it }
        loading = false
    }

    DetailScaffold(
        title = artist.name,
        subtitle = artist.subscribers.orEmpty(),
        artworkUrl = artist.artworkUrl,
        accent = accent,
        isCircleArt = true,
        loading = loading,
        tracks = artist.topSongs,
        numbered = false,
        currentTrackKey = currentTrackKey,
        bottomPadding = bottomPadding,
        isSaved = isSaved,
        onToggleSave = { AppContainer.library.toggleSaveArtist(artist) },
        onAccentExtracted = { accent = it },
        onBack = onBack,
        onPlayAll = { if (artist.topSongs.isNotEmpty()) onPlayTracks(artist.topSongs, 0, false) },
        onShuffleAll = { if (artist.topSongs.isNotEmpty()) onPlayTracks(artist.topSongs, artist.topSongs.indices.random(), true) },
        onTrackClick = { idx -> onPlayTracks(artist.topSongs, idx, false) },
        onTrackMore = onTrackMore,
        extraContent = {
            if (artist.albums.isNotEmpty()) {
                item("artist_albums_hdr") {
                    SectionHeader("Albums", modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
                }
                item("artist_albums_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(artist.albums, key = { "aal_${it.id}" }) { alb ->
                            ShelfCard(title = alb.title, subtitle = alb.year.orEmpty(), artworkUrl = alb.artworkUrl, onClick = { onOpenAlbum(alb) })
                        }
                    }
                }
            }
            if (artist.singles.isNotEmpty()) {
                item("artist_singles_hdr") {
                    SectionHeader("Singles & EPs", modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
                }
                item("artist_singles_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(artist.singles, key = { "asi_${it.id}" }) { alb ->
                            ShelfCard(title = alb.title, subtitle = alb.year.orEmpty(), artworkUrl = alb.artworkUrl, onClick = { onOpenAlbum(alb) })
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun DetailScaffold(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    accent: Color,
    isCircleArt: Boolean,
    loading: Boolean,
    tracks: List<Track>,
    numbered: Boolean,
    currentTrackKey: String?,
    bottomPadding: Dp,
    isSaved: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
    onAccentExtracted: (Color) -> Unit,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onTrackMore: (Track) -> Unit,
    extraContent: (LazyListScope.() -> Unit)? = null,
) {
    val artShape = if (isCircleArt) CircleShape else RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = 0.42f), PlayerColors.Bg, PlayerColors.Bg),
                ),
            ),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding + 28.dp),
        ) {
            item("detail_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LayoutTokens.PageGutter, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(AppIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        if (onToggleSave != null) {
                            IconButton(onClick = onToggleSave) {
                                Icon(
                                    imageVector = if (isSaved) AppIcons.HeartFilled else AppIcons.HeartOutline,
                                    contentDescription = if (isSaved) "Remove from library" else "Save to library",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    ArtworkImage(
                        url = artworkUrl,
                        contentDescription = title,
                        shape = artShape,
                        modifier = Modifier.size(216.dp).thumbnailBorder(artShape),
                        onBitmapLoaded = { bmp -> extractVibrantAccent(bmp)?.let(onAccentExtracted) },
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PlayerColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onPlayAll,
                            enabled = tracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Primary, contentColor = PlayerColors.OnPrimary),
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            Icon(AppIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onShuffleAll,
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape,
                            border = BorderStroke(0.75.dp, PlayerColors.Hairline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = PlayerColors.SurfaceElevated,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            Icon(AppIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            if (loading && tracks.isEmpty()) {
                items(6) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LayoutTokens.PageGutter, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ShimmerBox(modifier = Modifier.size(LayoutTokens.RowArtSize), shape = RoundedCornerShape(LayoutTokens.RowArtRadius))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ShimmerBox(modifier = Modifier.width(190.dp).height(14.dp), shape = RoundedCornerShape(5.dp))
                            ShimmerBox(modifier = Modifier.width(120.dp).height(11.dp), shape = RoundedCornerShape(5.dp))
                        }
                    }
                }
            } else {
                itemsIndexed(tracks, key = { idx, t -> "${idx}_${t.stableKey}" }) { idx, track ->
                    TrackRow(
                        track = track,
                        isCurrent = track.stableKey == currentTrackKey,
                        trackNumber = if (numbered) idx + 1 else null,
                        onClick = { onTrackClick(idx) },
                        onMoreClick = { onTrackMore(track) },
                    )
                }
            }

            extraContent?.invoke(this)
        }
    }
}
