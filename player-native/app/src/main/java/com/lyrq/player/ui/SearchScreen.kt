package com.lyrq.player.ui

import android.content.Context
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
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

    fun remove(context: Context, query: String): List<String> {
        val next = load(context).filterNot { it.equals(query, ignoreCase = true) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, JSONArray(next).toString()).apply()
        return next
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

private val SEARCH_FILTERS = listOf(
    SearchFilter.ALL to "All",
    SearchFilter.SONGS to "Songs",
    SearchFilter.ALBUMS to "Albums",
    SearchFilter.ARTISTS to "Artists",
    SearchFilter.PLAYLISTS to "Playlists",
)

@Composable
fun SearchScreen(
    backdrop: AppBackdrop? = null,
    currentTrackKey: String?,
    bottomPadding: Dp,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onOpenAlbum: (Album) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onTrackMore: (Track) -> Unit,
) {
    val context = LocalContext.current
    val blurOn = LocalLiveBlurEnabled.current
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    var searching by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(SearchResult()) }
    var recent by remember { mutableStateOf(RecentSearches.load(context)) }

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

    val headerBlurFraction by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / 100f).coerceIn(0f, 1f)
            }
        }
    }

    val filterIdx = SEARCH_FILTERS.indexOfFirst { it.first == filter }.coerceAtLeast(0)
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .let { if (backdrop != null) it.backdropSource(backdrop) else it },
            contentPadding = PaddingValues(top = statusBarTop + 122.dp, bottom = bottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item("search_filters") {
                FilterPillRow(
                    labels = SEARCH_FILTERS.map { it.second },
                    selectedIndex = filterIdx,
                    onSelect = { filter = SEARCH_FILTERS[it].first },
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }

            if (query.isBlank()) {
                if (recent.isNotEmpty()) {
                    item("recent_hdr") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = LayoutTokens.PageGutter, end = 12.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Recent", style = MaterialTheme.typography.titleLarge, color = PlayerColors.TextPrimary)
                            TextButton(onClick = {
                                RecentSearches.clear(context)
                                recent = emptyList()
                            }) {
                                Text("Clear", style = MaterialTheme.typography.labelMedium, color = PlayerColors.TextSecondary)
                            }
                        }
                    }
                    items(recent, key = { "rec_$it" }) { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { query = q }
                                .padding(start = LayoutTokens.PageGutter, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(AppIcons.Clock, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(
                                q,
                                style = MaterialTheme.typography.bodyLarge,
                                color = PlayerColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { recent = RecentSearches.remove(context, q) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(AppIcons.Close, contentDescription = "Remove", tint = PlayerColors.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                } else {
                    // 2-column Apple Music browse category tiles (`am_search.png` layout, refined dark tonal palette)
                    val categories = listOf(
                        "Pop" to listOf(Color(0xFF3E2A3A), Color(0xFF1F1620)),
                        "Hip-Hop" to listOf(Color(0xFF28323D), Color(0xFF151920)),
                        "Bollywood" to listOf(Color(0xFF3D2F27), Color(0xFF1E1713)),
                        "R&B" to listOf(Color(0xFF2F263A), Color(0xFF18141F)),
                        "Workout" to listOf(Color(0xFF263832), Color(0xFF141E1A)),
                        "Chill" to listOf(Color(0xFF27313B), Color(0xFF15191F)),
                        "Rock" to listOf(Color(0xFF3A2929), Color(0xFF1D1414)),
                        "Electronic" to listOf(Color(0xFF2B3538), Color(0xFF151A1D)),
                    )
                    item("browse_cats") {
                        Column(
                            modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            categories.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    pair.forEach { (label, grad) ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(104.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Brush.linearGradient(grad))
                                                .border(0.5.dp, PlayerColors.Hairline, RoundedCornerShape(14.dp))
                                                .clickable { query = label },
                                            contentAlignment = Alignment.BottomStart,
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (result.tracks.isNotEmpty()) {
                    item("sec_songs") {
                        SectionHeader("Songs", modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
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
                        SectionHeader("Artists", modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                    }
                    item("row_artists") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(result.artists, key = { "ar_${it.id}" }) { artist ->
                                ShelfCard(
                                    title = artist.name,
                                    subtitle = "Artist",
                                    artworkUrl = artist.artworkUrl,
                                    isCircle = true,
                                    size = 116.dp,
                                    onClick = { onOpenArtist(artist) },
                                )
                            }
                        }
                    }
                }
                if (result.albums.isNotEmpty()) {
                    item("sec_albums") {
                        SectionHeader("Albums", modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                    }
                    item("row_albums") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(result.albums, key = { "al_${it.id}" }) { album ->
                                ShelfCard(
                                    title = album.title,
                                    subtitle = listOfNotNull(album.artist.ifBlank { null }, album.year).joinToString(" · "),
                                    artworkUrl = album.artworkUrl,
                                    onClick = { onOpenAlbum(album) },
                                )
                            }
                        }
                    }
                }
                if (result.playlists.isNotEmpty()) {
                    item("sec_playlists") {
                        SectionHeader("Playlists", modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                    }
                    item("row_playlists") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(result.playlists, key = { "pl_${it.id}" }) { pl ->
                                ShelfCard(
                                    title = pl.title,
                                    subtitle = pl.author.ifBlank { "Playlist" },
                                    artworkUrl = pl.artworkUrl,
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
                            color = PlayerColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 32.dp),
                        )
                    }
                }
            }
        }

        // Progressive Live-Blurred Glass Header + Pill Search Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .let {
                    if (backdrop != null) it.liveGlassHeader(backdrop, blurOn, headerBlurFraction)
                    else it.background(PlayerColors.Bg)
                }
                .statusBarsPadding()
                .padding(horizontal = LayoutTokens.PageGutter, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Search", style = MaterialTheme.typography.headlineLarge, color = PlayerColors.TextPrimary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(PlayerColors.SurfaceElevated)
                    .border(0.5.dp, PlayerColors.Hairline, CircleShape)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Search, contentDescription = null, tint = PlayerColors.TextSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Artists, Songs, Albums and more", style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextMuted)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 15.sp, color = PlayerColors.TextPrimary),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searching) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.size(16.dp))
                } else if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(AppIcons.Close, contentDescription = "Clear", tint = PlayerColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
