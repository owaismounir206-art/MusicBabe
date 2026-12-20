package com.theveloper.pixelplay.presentation.screens

import androidx.annotation.OptIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import coil.size.Size
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.drawPickRipple
import com.theveloper.pixelplay.presentation.components.drawPickSweep
import com.theveloper.pixelplay.presentation.components.pickPopScale
import com.theveloper.pixelplay.presentation.components.rememberPickPulse
import com.theveloper.pixelplay.presentation.components.subcomps.PlayingEqIcon
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.ui.theme.LocalHiddenSongIds
import com.theveloper.pixelplay.ui.theme.Scena
import com.theveloper.pixelplay.ui.theme.rememberScenaAnimationsEnabled
import com.theveloper.pixelplay.ui.theme.scena
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Pixel size the grid covers are decoded at: sharp on a two-column grid of a large phone. */
private const val SongTileCoverPx = 420

/** A [SongGridTile] that follows the player, like [LibraryPlaybackAwareSongItem] does for rows. */
@OptIn(UnstableApi::class)
@Composable
internal fun LibraryPlaybackAwareSongTile(
    song: Song,
    playerViewModel: PlayerViewModel,
    isSelected: Boolean,
    selectionIndex: Int?,
    isSelectionMode: Boolean,
    onLongPress: () -> Unit,
    onMoreOptionsClick: (Song) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playbackUiState by remember(song.id, playerViewModel) {
        playerViewModel.stablePlayerState
            .map { state ->
                val isCurrentSong = state.currentSong?.id == song.id
                LibrarySongPlaybackUiState(
                    isCurrentSong = isCurrentSong,
                    isPlaying = isCurrentSong && state.isPlaying
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = LibrarySongPlaybackUiState())

    SongGridTile(
        song = song,
        isCurrentSong = playbackUiState.isCurrentSong,
        isPlaying = playbackUiState.isPlaying,
        isSelected = isSelected,
        selectionIndex = selectionIndex,
        isSelectionMode = isSelectionMode,
        onLongPress = onLongPress,
        onMoreOptionsClick = onMoreOptionsClick,
        onClick = onClick,
        modifier = modifier
    )
}

/**
 * One track of the Grid library style: the cover on top, title and artist underneath. The current
 * track sits on a raised tile with the equaliser on its cover; a hidden track is dimmed, as in the
 * list.
 */
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SongGridTile(
    song: Song,
    isCurrentSong: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    selectionIndex: Int?,
    isSelectionMode: Boolean,
    onLongPress: () -> Unit,
    onMoreOptionsClick: (Song) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scena = MaterialTheme.scena
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val isHidden = song.id in LocalHiddenSongIds.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // The tile sinks under the finger and springs back, like the rows do.
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && animationsEnabled) 0.95f else 1f,
        animationSpec = if (pressed) {
            spring(dampingRatio = 1f, stiffness = 1400f)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        },
        label = "songTilePress"
    )
    val highlight by animateFloatAsState(
        targetValue = if (isCurrentSong) 1f else 0f,
        animationSpec = if (animationsEnabled) tween(400) else snap(),
        label = "songTileHighlight"
    )
    val selection by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (animationsEnabled) tween(250) else snap(),
        label = "songTileSelection"
    )
    // Picked: a ripple spreads over the cover, which swells a little, and light runs across the tile.
    val pickPulse = rememberPickPulse(isCurrentSong)
    val pickColor = scena.acc
    val coverDescription = when {
        isCurrentSong && !isSelectionMode && isPlaying ->
            stringResource(R.string.scena_library_cover_now_playing, song.title)
        isCurrentSong && !isSelectionMode ->
            stringResource(R.string.scena_library_cover_current, song.title)
        else -> song.title
    }

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .alpha(if (isHidden && !isCurrentSong && !isSelected) 0.45f else 1f)
            .clip(Scena.CoverShape)
            .background(lerp(Color.Transparent, scena.bg2, highlight))
            .drawBehind { drawPickSweep(pickPulse.value, pickColor) }
            .semantics { selected = isSelected }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onLongClick = onLongPress,
                onClick = { if (isSelectionMode) onLongPress() else onClick() }
            )
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    val pop = pickPopScale(pickPulse.value, amount = 0.04f)
                    scaleX = pop
                    scaleY = pop
                }
                .clip(Scena.ArtShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .drawWithContent {
                    drawContent()
                    drawPickRipple(pickPulse.value, pickColor)
                }
        ) {
            SmartImage(
                model = song.albumArtUriString,
                contentDescription = coverDescription,
                targetSize = Size(SongTileCoverPx, SongTileCoverPx),
                modifier = Modifier.fillMaxSize()
            )
            if (isCurrentSong && !isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .size(32.dp)
                        .graphicsLayer {
                            scaleX = highlight
                            scaleY = highlight
                        }
                        .clip(CircleShape)
                        .background(scena.acc),
                    contentAlignment = Alignment.Center
                ) {
                    PlayingEqIcon(
                        modifier = Modifier.size(width = 14.dp, height = 12.dp),
                        color = scena.onAcc,
                        isPlaying = isPlaying
                    )
                }
            }
            if (selection > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scena.acc.copy(alpha = 0.85f * selection)),
                    contentAlignment = Alignment.Center
                ) {
                    if (selectionIndex != null && selectionIndex >= 0) {
                        Text(
                            text = selectionIndex.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = scena.onAcc.copy(alpha = selection)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = stringResource(R.string.common_selected),
                            tint = scena.onAcc.copy(alpha = selection),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Top) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp, bottom = 4.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scena.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.displayArtist,
                    style = MaterialTheme.typography.bodySmall,
                    color = scena.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isSelectionMode) {
                IconButton(
                    onClick = { onMoreOptionsClick(song) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.common_more_options_for, song.title),
                        tint = scena.ink2,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
