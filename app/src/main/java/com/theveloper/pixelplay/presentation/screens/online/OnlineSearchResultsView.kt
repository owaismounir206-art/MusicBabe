package com.theveloper.pixelplay.presentation.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.online.OnlineSearchResults
import com.theveloper.pixelplay.ui.theme.Scena
import com.theveloper.pixelplay.ui.theme.fluidClickable

/**
 * Everything YouTube Music found for a query: the top result, songs, videos, artists, albums and
 * playlists. Shown by the Search tab under the "Online" filter.
 */
@Composable
fun OnlineSearchResultsView(results: OnlineSearchResults, actions: OnlineActions, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(28.dp)) {
        (results.songs.firstOrNull() ?: results.videos.firstOrNull())?.let { top ->
            Column(Modifier.padding(horizontal = Scena.Gutter)) {
                Text(stringResource(R.string.online_top_result), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .fluidClickable(pressedScale = 0.97f) { actions.playSongs(listOf(top) + results.songs.drop(1), 0, top.title) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.theveloper.pixelplay.presentation.components.SmartImage(
                        model = top.thumbnailUrl, contentDescription = null,
                        modifier = Modifier.size(88.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(top.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                        Text(top.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(36.dp))
                }
            }
        }
        if (results.songs.isNotEmpty()) {
            Column {
                val title = stringResource(R.string.online_results_songs)
                OnlineSectionHeader(title = title, onPlayAll = { actions.playSongs(results.songs, 0, title) })
                Spacer(Modifier.height(8.dp))
                Column(Modifier.padding(horizontal = Scena.Gutter - 4.dp)) {
                    results.songs.take(8).forEachIndexed { index, song ->
                        OnlineSongRow(song = song, onClick = { actions.playSongs(results.songs, index, title) }, actions = actions)
                    }
                }
            }
        }
        if (results.videos.isNotEmpty()) {
            Column {
                val title = stringResource(R.string.online_shelf_videos)
                OnlineSectionHeader(title = title)
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Scena.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(results.videos, key = { it.key }) { video ->
                        OnlineVideoCard(video = video, onClick = { actions.playSongs(results.videos, results.videos.indexOf(video), title) })
                    }
                }
            }
        }
        ResultCards(stringResource(R.string.online_results_artists), results.artists, actions)
        ResultCards(stringResource(R.string.online_results_albums), results.albums, actions)
        ResultCards(stringResource(R.string.online_results_playlists), results.playlists, actions)
    }
}

@Composable
private fun ResultCards(
    title: String,
    items: List<com.theveloper.pixelplay.data.online.OnlineCollectionItem>,
    actions: OnlineActions
) {
    if (items.isEmpty()) return
    Column {
        OnlineSectionHeader(title = title)
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = Scena.Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { it.key }) { item ->
                OnlineCard(item = item, onClick = { actions.open(item) })
            }
        }
    }
}
