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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Track
import com.lyrq.player.data.library.PlaylistEntity
import kotlinx.coroutines.launch

private enum class LibraryTab(val label: String) {
    PLAYLISTS("Playlists"),
    LIKED("Liked"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    DOWNLOADS("Downloads"),
    HISTORY("History"),
}

private enum class TrackSort(val label: String) {
    RECENT("Recent"),
    TITLE("Title"),
    ARTIST("Artist");

    fun next(): TrackSort = entries[(ordinal + 1) % entries.size]
}

@Composable
fun LibraryScreen(
    currentTrackKey: String?,
    bottomPadding: Dp,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenLocalPlaylist: (PlaylistEntity) -> Unit,
    onOpenAddons: () -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(LibraryTab.PLAYLISTS) }
    var sort by remember { mutableStateOf(TrackSort.RECENT) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val playlists by AppContainer.library.playlists.collectAsState()
    val playlistCounts by AppContainer.library.playlistTrackCounts.collectAsState()
    val playlistCovers by AppContainer.library.playlistCovers.collectAsState()
    val likedTracks by AppContainer.library.likedTracks.collectAsState()
    val savedAlbums by AppContainer.library.savedAlbums.collectAsState()
    val savedArtists by AppContainer.library.savedArtists.collectAsState()
    val history by AppContainer.library.history.collectAsState()
    val downloads by AppContainer.library.downloads.collectAsState()
    val dlProgress by AppContainer.downloadManager.progress.collectAsState()

    val sortedLiked = remember(likedTracks, sort) {
        when (sort) {
            TrackSort.RECENT -> likedTracks
            TrackSort.TITLE -> likedTracks.sortedBy { it.title.lowercase() }
            TrackSort.ARTIST -> likedTracks.sortedBy { it.artist.lowercase() }
        }
    }

    val totalDownloadBytes = remember(downloads) { downloads.sumOf { it.sizeBytes } }

    Column(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Library", style = MaterialTheme.typography.headlineLarge, color = PlayerColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(PlayerColors.SurfaceElevated),
                ) {
                    Icon(AppIcons.Plus, contentDescription = "New playlist", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onOpenAddons,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(PlayerColors.SurfaceElevated),
                ) {
                    Icon(AppIcons.Settings, contentDescription = "Sources & Addons", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(LibraryTab.entries) { tab ->
                val selected = tab == activeTab
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) PlayerColors.Bg else PlayerColors.TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) Color.White else PlayerColors.SurfaceElevated)
                        .clickable { activeTab = tab }
                        .padding(horizontal = 15.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding + 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (activeTab) {
                LibraryTab.PLAYLISTS -> {
                    item("liked_shortcut") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(PlayerColors.Accent.copy(alpha = 0.16f))
                                .clickable { activeTab = LibraryTab.LIKED }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(PlayerColors.Accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(AppIcons.HeartFilled, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Liked Songs", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("${likedTracks.size} song${if (likedTracks.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            }
                        }
                    }
                    if (playlists.isEmpty()) {
                        item("empty_pl") {
                            EmptyHint("No playlists yet. Tap + to create your first playlist.")
                        }
                    } else {
                        items(playlists, key = { "lpl_${it.id}" }) { pl ->
                            val count = playlistCounts[pl.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenLocalPlaylist(pl) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    url = playlistCovers[pl.id],
                                    contentDescription = pl.name,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.size(50.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$count song${if (count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                                }
                            }
                        }
                    }
                }

                LibraryTab.LIKED -> {
                    item("liked_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${sortedLiked.size} songs", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                            TextButton(onClick = { sort = sort.next() }) {
                                Text("Sort: ${sort.label}", color = PlayerColors.Accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (sortedLiked.isEmpty()) {
                        item("empty_liked") { EmptyHint("Tap the heart on any song to save it here.") }
                    } else {
                        itemsIndexed(sortedLiked, key = { _, t -> "lk_${t.stableKey}" }) { idx, track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.stableKey == currentTrackKey,
                                onClick = { onPlayTracks(sortedLiked, idx, false) },
                                onMoreClick = { onTrackMore(track) },
                            )
                        }
                    }
                }

                LibraryTab.ALBUMS -> {
                    if (savedAlbums.isEmpty()) {
                        item("empty_alb") { EmptyHint("Open any album and tap Save to keep it in your Library.") }
                    } else {
                        items(savedAlbums, key = { "sal_${it.id}" }) { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAlbum(album) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(url = album.artworkUrl, contentDescription = album.title, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(52.dp))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(album.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(album.artist.ifBlank { null }, album.year).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                                }
                            }
                        }
                    }
                }

                LibraryTab.ARTISTS -> {
                    if (savedArtists.isEmpty()) {
                        item("empty_art") { EmptyHint("Follow any artist to find them here quickly.") }
                    } else {
                        items(savedArtists, key = { "sar_${it.id}" }) { artist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArtist(artist) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(url = artist.artworkUrl, contentDescription = artist.name, shape = CircleShape, modifier = Modifier.size(52.dp))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(artist.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(artist.subscribers ?: "Artist", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                                }
                            }
                        }
                    }
                }

                LibraryTab.DOWNLOADS -> {
                    item("dl_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${downloads.size} downloaded • ${formatMb(totalDownloadBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayerColors.TextMuted,
                            )
                            if (downloads.isNotEmpty()) {
                                TextButton(onClick = { AppContainer.downloadManager.clearAll() }) {
                                    Text("Clear all", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    if (dlProgress.isNotEmpty()) {
                        items(dlProgress.entries.toList(), key = { "dlp_${it.key}" }) { (key, pct) ->
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                                Text("Downloading ${key.substringAfter(':')} (${(pct * 100).toInt()}%)", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(progress = { pct }, color = PlayerColors.Accent, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if (downloads.isEmpty() && dlProgress.isEmpty()) {
                        item("empty_dl") { EmptyHint("Download any song from the 3-dot menu or Now Playing to play offline.") }
                    } else {
                        val tracks = downloads.map { it.toTrack() }
                        itemsIndexed(downloads, key = { _, d -> "dl_${d.stableKey}" }) { idx, entity ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayTracks(tracks, idx, false) }
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(url = entity.artworkUrl, contentDescription = entity.title, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(48.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        entity.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (entity.stableKey == currentTrackKey) PlayerColors.Accent else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${entity.artist} • ${entity.qualityBadge} • ${formatMb(entity.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayerColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { AppContainer.downloadManager.remove(entity.stableKey) }) {
                                    Icon(AppIcons.Close, contentDescription = "Delete download", tint = PlayerColors.Error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                LibraryTab.HISTORY -> {
                    item("hist_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${history.size} recent", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                            if (history.isNotEmpty()) {
                                TextButton(onClick = { AppContainer.library.clearHistory() }) {
                                    Text("Clear", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    if (history.isEmpty()) {
                        item("empty_hist") { EmptyHint("Songs you play will appear here automatically.") }
                    } else {
                        itemsIndexed(history, key = { _, t -> "hs_${t.stableKey}" }) { idx, track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.stableKey == currentTrackKey,
                                onClick = { onPlayTracks(history, idx, false) },
                                onMoreClick = { onTrackMore(track) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "New playlist",
            initialName = "",
            confirmLabel = "Create",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                scope.launch { AppContainer.library.createPlaylist(name) }
                showCreateDialog = false
            },
        )
    }
}

@Composable
fun LocalPlaylistDetailScreen(
    playlist: PlaylistEntity,
    currentTrackKey: String?,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    val tracks by AppContainer.library.observePlaylistTracks(playlist.id).collectAsState(initial = emptyList())
    var displayName by remember(playlist.id) { mutableStateOf(playlist.name) }
    var showRename by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Row {
                TextButton(onClick = { showRename = true }) { Text("Rename", color = Color.White) }
                TextButton(onClick = {
                    AppContainer.library.deletePlaylist(playlist.id)
                    onBack()
                }) { Text("Delete", color = PlayerColors.Error) }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(displayName, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${tracks.size} song${if (tracks.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, false) },
                    enabled = tracks.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Accent),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(44.dp),
                ) { Text("Play") }
                OutlinedButton(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, tracks.indices.random(), true) },
                    enabled = tracks.isNotEmpty(),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(44.dp),
                ) { Text("Shuffle", color = Color.White) }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 20.dp)) {
            if (tracks.isEmpty()) {
                item("empty") { EmptyHint("Add songs via any track's 3-dot menu → Add to playlist.") }
            } else {
                itemsIndexed(tracks, key = { _, t -> "lp_${t.stableKey}" }) { idx, track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTracks(tracks, idx, false) }
                            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(url = track.artworkUrl, contentDescription = track.title, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(46.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = if (track.stableKey == currentTrackKey) PlayerColors.Accent else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { AppContainer.library.movePlaylistTrack(playlist.id, idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(30.dp)) {
                            Icon(AppIcons.ArrowUp, contentDescription = "Move up", tint = if (idx > 0) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { AppContainer.library.movePlaylistTrack(playlist.id, idx, idx + 1) }, enabled = idx < tracks.lastIndex, modifier = Modifier.size(30.dp)) {
                            Icon(AppIcons.ArrowDown, contentDescription = "Move down", tint = if (idx < tracks.lastIndex) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { AppContainer.library.removeTrackFromPlaylist(playlist.id, track.stableKey) }, modifier = Modifier.size(30.dp)) {
                            Icon(AppIcons.Close, contentDescription = "Remove", tint = PlayerColors.Error, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        PlaylistNameDialog(
            title = "Rename playlist",
            initialName = displayName,
            confirmLabel = "Save",
            onDismiss = { showRename = false },
            onConfirm = { name ->
                displayName = name
                AppContainer.library.renamePlaylist(playlist.id, name)
                showRename = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val playlists by AppContainer.library.playlists.collectAsState()
    val counts by AppContainer.library.playlistTrackCounts.collectAsState()
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.SurfaceElevated,
        contentColor = Color.White,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Add to playlist", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCreate = true }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Plus, contentDescription = null, tint = PlayerColors.Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text("New playlist…", style = MaterialTheme.typography.titleMedium, color = PlayerColors.Accent)
            }
            HorizontalDivider(color = PlayerColors.Hairline)
            playlists.forEach { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            AppContainer.library.addTrackToPlaylist(pl.id, track)
                            onDismiss()
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(pl.name, style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${counts[pl.id] ?: 0}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
                }
            }
        }
    }

    if (showCreate) {
        PlaylistNameDialog(
            title = "New playlist",
            initialName = "",
            confirmLabel = "Create & Add",
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                scope.launch {
                    val id = AppContainer.library.createPlaylist(name)
                    AppContainer.library.addTrackToPlaylist(id, track)
                }
                showCreate = false
                onDismiss()
            },
        )
    }
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PlayerColors.SurfaceElevated,
        title = { Text(title, color = Color.White) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Playlist name") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) {
                Text(confirmLabel, color = PlayerColors.Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = PlayerColors.TextSecondary) }
        },
    )
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = PlayerColors.TextMuted,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
    )
}

private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
