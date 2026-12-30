package com.lyrq.player.ui

import android.content.Context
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.Track
import kotlinx.coroutines.delay
import org.json.JSONArray

private object RecentSearches {
    private const val PREFS = "lyrq_player_search"
    private const val KEY = "recent_queries"
    private const val MAX = 10

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, query: String): List<String> {
        val clean = query.trim()
        if (clean.length < 2) return load(context)
        val next = (listOf(clean) + load(context).filterNot { it.equals(clean, ignoreCase = true) }).take(MAX)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, JSONArray(next).toString()).apply()
        return next
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

@Composable
fun SearchScreen(
    currentTrackKey: String?,
    bottomPadding: Dp,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    var searching by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(SearchResult()) }
    var recent by remember { mutableStateOf(RecentSearches.load(context)) }

    // 300 ms debounced live search
    LaunchedEffect(query, filter) {
        val q = query.trim()
        if (q.isEmpty()) {
            result = SearchResult()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(300L)
        result = AppContainer.sourceResolver.search(q, filter)
        searching = false
        if (!result.isEmpty) {
            recent = RecentSearches.add(context, q)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
        Text(
            "Search",
            style = MaterialTheme.typography.headlineLarge,
            color = PlayerColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(12.dp))

        // Rounded Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(PlayerColors.SurfaceElevated)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AppIcons.Search, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Songs, albums, artists, playlists", style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextMuted)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 15.sp, color = PlayerColors.TextPrimary),
                    cursorBrush = SolidColor(PlayerColors.Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searching) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = PlayerColors.Accent, modifier = Modifier.size(18.dp))
            } else if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                    Icon(AppIcons.Close, contentDescription = "Clear", tint = PlayerColors.TextSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Filter Pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val labels = listOf(
                SearchFilter.ALL to "All",
                SearchFilter.SONGS to "Songs",
                SearchFilter.ALBUMS to "Albums",
                SearchFilter.ARTISTS to "Artists",
                SearchFilter.PLAYLISTS to "Playlists",
            )
            items(labels) { (f, label) ->
                val selected = f == filter
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) PlayerColors.Bg else PlayerColors.TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) Color.White else PlayerColors.SurfaceElevated)
                        .clickable { filter = f }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding + 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item("recent_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Recent searches", style = MaterialTheme.typography.titleMedium, color = PlayerColors.TextSecondary)
                            TextButton(onClick = {
                                RecentSearches.clear(context)
                                recent = emptyList()
                            }) {
                                Text("Clear", color = PlayerColors.Accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    items(recent, key = { "rec_$it" }) { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { query = q }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AppIcons.Search, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(q, style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                if (result.tracks.isNotEmpty()) {
                    item("sec_songs") {
                        SectionHeader("Songs")
                    }
                    itemsIndexed(result.tracks, key = { idx, t -> "t_${idx}_${t.stableKey}" }) { idx, track ->
                        TrackRow(
                            track = track,
                            isCurrent = track.stableKey == currentTrackKey,
                            onClick = { onPlayTracks(result.tracks, idx) },
                            onMoreClick = { onTrackMore(track) },
                        )
                    }
                }
                if (result.artists.isNotEmpty()) {
                    item("sec_artists") {
                        SectionHeader("Artists")
                    }
                    item("row_artists") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(result.artists, key = { "ar_${it.id}" }) { artist ->
                                ShelfCard(
                                    title = artist.name,
                                    subtitle = "Artist",
                                    artworkUrl = artist.artworkUrl,
                                    isCircle = true,
                                    size = 112.dp,
                                    onClick = { onOpenArtist(artist) },
                                )
                            }
                        }
                    }
                }
                if (result.albums.isNotEmpty()) {
                    item("sec_albums") {
                        SectionHeader("Albums")
                    }
                    item("row_albums") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(result.albums, key = { "al_${it.id}" }) { album ->
                                ShelfCard(
                                    title = album.title,
                                    subtitle = listOfNotNull(album.artist.ifBlank { null }, album.year).joinToString(" • "),
                                    artworkUrl = album.artworkUrl,
                                    size = 140.dp,
                                    onClick = { onOpenAlbum(album) },
                                )
                            }
                        }
                    }
                }
                if (result.playlists.isNotEmpty()) {
                    item("sec_playlists") {
                        SectionHeader("Playlists")
                    }
                    item("row_playlists") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(result.playlists, key = { "pl_${it.id}" }) { pl ->
                                ShelfCard(
                                    title = pl.title,
                                    subtitle = pl.author.ifBlank { "Playlist" },
                                    artworkUrl = pl.artworkUrl,
                                    size = 140.dp,
                                    onClick = { onOpenPlaylist(pl) },
                                )
                            }
                        }
                    }
                }
                if (!searching && result.isEmpty) {
                    item("no_results") {
                        Text(
                            "No results for \"${query.trim()}\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = PlayerColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 32.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = PlayerColors.TextPrimary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}
