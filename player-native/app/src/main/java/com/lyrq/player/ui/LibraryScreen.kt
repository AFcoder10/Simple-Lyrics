package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.derivedStateOf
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
    ROOT("Library"),
    PLAYLISTS("Playlists"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    LIKED("Songs"),
    DOWNLOADS("Downloaded"),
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
    backdrop: AppBackdrop? = null,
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
    val blurOn = LocalLiveBlurEnabled.current
    val listState = rememberLazyListState()
    var activeTab by remember { mutableStateOf(LibraryTab.ROOT) }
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

    val headerBlurFraction by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / 100f).coerceIn(0f, 1f)
            }
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .let { if (backdrop != null) it.backdropSource(backdrop) else it },
            contentPadding = PaddingValues(top = statusBarTop + 70.dp, bottom = bottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (activeTab != LibraryTab.ROOT) {
                item("lib_back") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeTab = LibraryTab.ROOT }
                            .padding(horizontal = LayoutTokens.PageGutter, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Library · ${activeTab.label}", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextSecondary)
                    }
                }
            }

            when (activeTab) {
                LibraryTab.ROOT -> {
                    item("apple_lib_menu") {
                        val rows = listOf(
                            Triple(LibraryTab.PLAYLISTS, "Playlists", AppIcons.QueueList),
                            Triple(LibraryTab.ARTISTS, "Artists", AppIcons.Library),
                            Triple(LibraryTab.ALBUMS, "Albums", AppIcons.MusicNote),
                            Triple(LibraryTab.LIKED, "Songs", AppIcons.StarOutline),
                            Triple(LibraryTab.DOWNLOADS, "Downloaded", AppIcons.Download),
                            Triple(LibraryTab.HISTORY, "History", AppIcons.Clock),
                        )
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                            rows.forEachIndexed { idx, (tab, label, icon) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeTab = tab }
                                        .padding(horizontal = LayoutTokens.PageGutter, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(16.dp))
                                    Text(label, style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary, modifier = Modifier.weight(1f))
                                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                                if (idx < rows.lastIndex) {
                                    HorizontalDivider(
                                        color = PlayerColors.Outline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = LayoutTokens.PageGutter + 38.dp),
                                    )
                                }
                            }
                        }
                    }

                    val recentAdded = (likedTracks + history).distinctBy { it.stableKey }.take(6)
                    if (recentAdded.isNotEmpty()) {
                        item("recently_added_hdr") {
                            SectionHeader("Recently Added", modifier = Modifier.padding(bottom = 10.dp))
                        }
                        item("recently_added_grid") {
                            Column(
                                modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                recentAdded.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        pair.forEach { tr ->
                                            val artShape = RoundedCornerShape(12.dp)
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        val i = recentAdded.indexOfFirst { it.stableKey == tr.stableKey }.coerceAtLeast(0)
                                                        onPlayTracks(recentAdded, i, false)
                                                    },
                                            ) {
                                                ArtworkImage(
                                                    url = tr.artworkUrl,
                                                    contentDescription = tr.title,
                                                    shape = artShape,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .aspectRatio(1f)
                                                        .thumbnailBorder(artShape),
                                                )
                                                Spacer(Modifier.height(7.dp))
                                                Text(tr.title, style = MaterialTheme.typography.titleSmall, color = PlayerColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(tr.artist, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryTab.PLAYLISTS -> {
                    item("liked_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { activeTab = LibraryTab.LIKED }
                                .padding(horizontal = LayoutTokens.PageGutter, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(LayoutTokens.RowArtSize)
                                    .clip(RoundedCornerShape(LayoutTokens.RowArtRadius))
                                    .background(PlayerColors.SurfaceElevated)
                                    .thumbnailBorder(RoundedCornerShape(LayoutTokens.RowArtRadius)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(AppIcons.HeartFilled, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Liked Songs", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary)
                                Text("${likedTracks.size} song${if (likedTracks.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            }
                            Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    item("dl_shortcut") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { activeTab = LibraryTab.DOWNLOADS }
                                .padding(horizontal = LayoutTokens.PageGutter, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(LayoutTokens.RowArtSize)
                                    .clip(RoundedCornerShape(LayoutTokens.RowArtRadius))
                                    .background(PlayerColors.SurfaceElevated)
                                    .thumbnailBorder(RoundedCornerShape(LayoutTokens.RowArtRadius)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(AppIcons.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Downloads", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary)
                                Text("${downloads.size} offline · ${formatMb(totalDownloadBytes)}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            }
                            Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (playlists.isNotEmpty()) {
                        item("pl_divider") {
                            SectionHeader("Playlists", modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
                        }
                        items(playlists, key = { "lpl_${it.id}" }) { pl ->
                            val count = playlistCounts[pl.id] ?: 0
                            val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenLocalPlaylist(pl) }
                                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    url = playlistCovers[pl.id],
                                    contentDescription = pl.name,
                                    shape = artShape,
                                    modifier = Modifier.size(LayoutTokens.RowArtSize).thumbnailBorder(artShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$count song${if (count == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                                }
                                Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                LibraryTab.LIKED -> {
                    item("liked_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = LayoutTokens.PageGutter, end = 12.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${sortedLiked.size} songs", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            TextButton(onClick = { sort = sort.next() }) {
                                Text("Sort: ${sort.label}", color = PlayerColors.Primary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (sortedLiked.isEmpty()) {
                        item("empty_liked") { EmptyHint("Like any song to save it here.") }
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
                        item("empty_alb") { EmptyHint("Save an album to keep it in your Library.") }
                    } else {
                        items(savedAlbums, key = { "sal_${it.id}" }) { album ->
                            val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAlbum(album) }
                                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    url = album.artworkUrl,
                                    contentDescription = album.title,
                                    shape = artShape,
                                    modifier = Modifier.size(LayoutTokens.RowArtSize).thumbnailBorder(artShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(album.title, style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(album.artist.ifBlank { null }, album.year).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                                }
                                Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                LibraryTab.ARTISTS -> {
                    if (savedArtists.isEmpty()) {
                        item("empty_art") { EmptyHint("Follow artists to find them here quickly.") }
                    } else {
                        items(savedArtists, key = { "sar_${it.id}" }) { artist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenArtist(artist) }
                                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    url = artist.artworkUrl,
                                    contentDescription = artist.name,
                                    shape = CircleShape,
                                    modifier = Modifier.size(LayoutTokens.RowArtSize).thumbnailBorder(CircleShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(artist.name, style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(artist.subscribers ?: "Artist", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                                }
                                Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                LibraryTab.DOWNLOADS -> {
                    item("dl_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = LayoutTokens.PageGutter, end = 12.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${downloads.size} offline · ${formatMb(totalDownloadBytes)}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            if (downloads.isNotEmpty()) {
                                TextButton(onClick = { AppContainer.downloadManager.clearAll() }) {
                                    Text("Clear all", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    if (dlProgress.isNotEmpty()) {
                        items(dlProgress.entries.toList(), key = { "dlp_${it.key}" }) { (key, pct) ->
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = LayoutTokens.PageGutter, vertical = 6.dp)) {
                                Text("Downloading ${key.substringAfter(':')} · ${(pct * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { pct },
                                    color = Color.White,
                                    trackColor = PlayerColors.Outline,
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                )
                            }
                        }
                    }
                    if (downloads.isEmpty() && dlProgress.isEmpty()) {
                        item("empty_dl") { EmptyHint("Download any song to listen offline.") }
                    } else {
                        val tracks = downloads.map { it.toTrack() }
                        itemsIndexed(downloads, key = { _, d -> "dl_${d.stableKey}" }) { idx, entity ->
                            val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayTracks(tracks, idx, false) }
                                    .padding(start = LayoutTokens.PageGutter, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkImage(
                                    url = entity.artworkUrl,
                                    contentDescription = entity.title,
                                    shape = artShape,
                                    modifier = Modifier.size(LayoutTokens.RowArtSize).thumbnailBorder(artShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        entity.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PlayerColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${entity.artist} · ${entity.qualityBadge} · ${formatMb(entity.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayerColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { AppContainer.downloadManager.remove(entity.stableKey) }) {
                                    Icon(AppIcons.Close, contentDescription = "Delete download", tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                LibraryTab.HISTORY -> {
                    item("hist_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = LayoutTokens.PageGutter, end = 12.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${history.size} recent", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
                            if (history.isNotEmpty()) {
                                TextButton(onClick = { AppContainer.library.clearHistory() }) {
                                    Text("Clear", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    if (history.isEmpty()) {
                        item("empty_hist") { EmptyHint("Songs you play appear here automatically.") }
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

        // Progressive Live-Blurred Glass Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .let {
                    if (backdrop != null) it.liveGlassHeader(backdrop, blurOn, headerBlurFraction)
                    else it.background(PlayerColors.Bg)
                }
                .statusBarsPadding()
                .padding(horizontal = LayoutTokens.PageGutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Library", style = MaterialTheme.typography.headlineLarge, color = PlayerColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassCircleButton(
                    icon = AppIcons.Plus,
                    contentDescription = "New playlist",
                    backdrop = backdrop,
                    onClick = { showCreateDialog = true },
                )
                GlassCircleButton(
                    icon = AppIcons.Settings,
                    contentDescription = "Settings",
                    backdrop = backdrop,
                    onClick = onOpenAddons,
                )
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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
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

        Column(modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter)) {
            Text(displayName, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${tracks.size} song${if (tracks.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, false) },
                    enabled = tracks.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Primary, contentColor = PlayerColors.OnPrimary),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(46.dp),
                ) { Text("Play", style = MaterialTheme.typography.labelMedium) }
                OutlinedButton(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, tracks.indices.random(), true) },
                    enabled = tracks.isNotEmpty(),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(46.dp),
                ) { Text("Shuffle", color = Color.White, style = MaterialTheme.typography.labelMedium) }
            }
        }

        Spacer(Modifier.height(14.dp))

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 24.dp)) {
            if (tracks.isEmpty()) {
                item("empty") { EmptyHint("Add songs from any track's menu → Add to playlist.") }
            } else {
                itemsIndexed(tracks, key = { _, t -> "lp_${t.stableKey}" }) { idx, track ->
                    val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTracks(tracks, idx, false) }
                            .padding(start = LayoutTokens.PageGutter, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(
                            url = track.artworkUrl,
                            contentDescription = track.title,
                            shape = artShape,
                            modifier = Modifier.size(46.dp).thumbnailBorder(artShape),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { AppContainer.library.movePlaylistTrack(playlist.id, idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.ArrowUp, contentDescription = "Move up", tint = if (idx > 0) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { AppContainer.library.movePlaylistTrack(playlist.id, idx, idx + 1) }, enabled = idx < tracks.lastIndex, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.ArrowDown, contentDescription = "Move down", tint = if (idx < tracks.lastIndex) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { AppContainer.library.removeTrackFromPlaylist(playlist.id, track.stableKey) }, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.Close, contentDescription = "Remove", tint = PlayerColors.TextMuted, modifier = Modifier.size(16.dp))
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
        containerColor = PlayerColors.SurfaceGrouped,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "Add to playlist",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCreate = true }
                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Plus, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(14.dp))
                Text("New playlist…", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            HorizontalDivider(color = PlayerColors.Outline, thickness = 0.5.dp)
            playlists.forEach { pl ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            AppContainer.library.addTrackToPlaylist(pl.id, track)
                            onDismiss()
                        }
                        .padding(horizontal = LayoutTokens.PageGutter, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(pl.name, style = MaterialTheme.typography.bodyLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${counts[pl.id] ?: 0}", style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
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
                Text(confirmLabel, color = Color.White)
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
        color = PlayerColors.TextSecondary,
        modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 28.dp),
    )
}

private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
