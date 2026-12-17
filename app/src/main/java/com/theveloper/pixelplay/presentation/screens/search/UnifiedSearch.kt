package com.theveloper.pixelplay.presentation.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.ui.theme.fluidClickable

/** Horizontal gutter of the Search tab. */
val SearchGutter = 16.dp

/** The filter chips, in one scrolling row. */
@Composable
fun SearchFilterRow(
    current: SearchFilterType,
    onSelect: (SearchFilterType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val filters = listOf(
        SearchFilterType.ALL to R.string.common_all,
        SearchFilterType.SONGS to R.string.library_tab_songs,
        SearchFilterType.ONLINE to R.string.search_filter_online,
        SearchFilterType.ARTISTS to R.string.library_tab_artists,
        SearchFilterType.ALBUMS to R.string.library_tab_albums,
        SearchFilterType.PLAYLISTS to R.string.library_tab_playlists,
    )
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = SearchGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(filters, key = { it.first.name }) { (type, label) ->
            val selected = type == current
            val c = MaterialTheme.colorScheme
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (selected) c.primary else c.surfaceContainerHigh)
                    .fluidClickable(pressedScale = 0.94f) { onSelect(type) }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) c.onPrimary else c.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

/** A section title with an optional action on the right ("Show all"). */
@Composable
fun SearchSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = SearchGutter, end = SearchGutter - 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** What the best local match looks like at the top of the results. */
data class TopResultModel(
    val title: String,
    val subtitle: String,
    val art: Any?,
    val round: Boolean,
)

@Composable
fun topResultModel(item: SearchResultItem): TopResultModel = when (item) {
    is SearchResultItem.SongItem -> TopResultModel(
        title = item.song.title,
        subtitle = stringResource(R.string.search_kind_song) + " · " + item.song.displayArtist,
        art = item.song.albumArtUriString,
        round = false
    )
    is SearchResultItem.ArtistItem -> TopResultModel(
        title = item.artist.name,
        subtitle = stringResource(R.string.search_kind_artist),
        art = item.artist.effectiveImageUrl,
        round = true
    )
    is SearchResultItem.AlbumItem -> TopResultModel(
        title = item.album.title,
        subtitle = stringResource(R.string.search_kind_album) + " · " + (item.album.albumArtist ?: item.album.artist),
        art = item.album.albumArtUriString,
        round = false
    )
    is SearchResultItem.PlaylistItem -> TopResultModel(
        title = item.playlist.name,
        subtitle = stringResource(R.string.search_kind_playlist),
        art = item.playlist.coverImageUri,
        round = false
    )
    is SearchResultItem.OnlineTrackItem -> TopResultModel(
        title = item.track.title,
        subtitle = item.track.artistName,
        art = item.track.albumCoverUrl,
        round = false
    )
}

/**
 * The best match, big: a tap opens it (or plays a song), the round button plays it.
 */
@Composable
fun SearchTopResultCard(
    model: TopResultModel,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val artShape: Shape = if (model.round) CircleShape else RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = SearchGutter)
            .clip(RoundedCornerShape(28.dp))
            .background(c.surfaceContainerHigh)
            .fluidClickable(pressedScale = 0.97f, onClick = onOpen)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (model.art != null) {
            SmartImage(
                model = model.art,
                contentDescription = null,
                shape = artShape,
                modifier = Modifier.size(96.dp).clip(artShape)
            )
        } else {
            Box(
                Modifier.size(96.dp).clip(artShape).background(c.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = c.onSecondaryContainer, modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                model.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                model.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = onPlay,
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.primary, contentColor = c.onPrimary)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.search_cd_play_top_result), modifier = Modifier.size(30.dp))
        }
    }
}

/** YouTube Music's completions for what is being typed. */
@Composable
fun SearchSuggestionRow(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = SearchGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(suggestions.take(8), key = { "sg_$it" }) { suggestion ->
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .fluidClickable(pressedScale = 0.95f) { onSuggestion(suggestion) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(suggestion, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            }
        }
    }
}

/**
 * What the Search tab shows before typing: the last searches and the moods to explore
 * YouTube Music with.
 */
@Composable
fun SearchStartContent(
    recentSearches: List<String>,
    moods: List<Pair<String, String>>,
    onRecent: (String) -> Unit,
    onForget: (String) -> Unit,
    onClearRecent: () -> Unit,
    onMood: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        if (recentSearches.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.search_recent_searches),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClearRecent) { Text(stringResource(R.string.online_clear_history)) }
            }
            Column(Modifier.fillMaxWidth()) {
                recentSearches.take(5).forEach { query ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .fluidClickable(pressedScale = 0.98f) { onRecent(query) }
                            .padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(c.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.History, null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(
                            query,
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.IconButton(onClick = { onForget(query) }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.search_cd_delete_search_history_item),
                                tint = c.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (moods.isNotEmpty()) {
            Text(
                stringResource(R.string.search_moods),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp)
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                moods.forEach { (label, query) ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(c.secondaryContainer)
                            .fluidClickable(pressedScale = 0.94f) { onMood(query) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSecondaryContainer, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
