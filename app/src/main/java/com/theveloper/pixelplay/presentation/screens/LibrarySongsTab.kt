package com.theveloper.pixelplay.presentation.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.theveloper.pixelplay.data.model.LibraryTabId
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.StorageFilter
import com.theveloper.pixelplay.data.model.SortOption
import com.theveloper.pixelplay.data.model.SongListStyle
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import com.theveloper.pixelplay.ui.theme.scena
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.presentation.components.subcomps.EnhancedSongListItem
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.paging.compose.LazyPagingItems
import androidx.paging.LoadState
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.presentation.components.ExpressiveScrollBar
import com.theveloper.pixelplay.ui.theme.LocalShowScrollbar
import com.theveloper.pixelplay.presentation.components.songFastScrollLabel
import androidx.compose.ui.text.style.TextOverflow


/**
 * Scena list edge: rows sit this far from the screen edge and pad the same amount inside, so covers
 * line up on the 16 dp gutter while the current-track tile reaches a little further out.
 */
internal val LibraryScenaListEdge = 8.dp

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibrarySongsTab(
    songs: LazyPagingItems<Song>, // Changed from ImmutableList<Song>
    isLoading: Boolean, // Kept for initial load or other states, though Paging has its own
    playerViewModel: PlayerViewModel,
    bottomBarHeight: Dp,
    onMoreOptionsClick: (Song) -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    sortOption: SortOption, // Added sortOption parameter
    // Multi-selection parameters
    isSelectionMode: Boolean = false,
    selectedSongIds: Set<String> = emptySet(),
    onSongLongPress: (Song) -> Unit = {},
    onSongSelectionToggle: (Song) -> Unit = {},
    getSelectionIndex: (String) -> Int? = { null },
    onLocateCurrentSongVisibilityChanged: (Boolean) -> Unit = {},
    onRegisterLocateCurrentSongAction: ((() -> Unit)?) -> Unit = {},
    storageFilter: StorageFilter = StorageFilter.ALL,
    hasCurrentSong: Boolean = false,
    listStyle: SongListStyle = SongListStyle.List
) {
    val listState = rememberLazyListState()
    val dummyListState = rememberLazyListState()
    // The Grid style scrolls its own state; the two are kept on the same track when switching.
    val gridState = rememberLazyGridState()
    val isGrid = listStyle == SongListStyle.Grid
    val latestIsGrid by rememberUpdatedState(isGrid)
    LaunchedEffect(isGrid) {
        if (isGrid) {
            gridState.scrollToItem(listState.firstVisibleItemIndex)
        } else if (gridState.firstVisibleItemIndex > 0) {
            listState.scrollToItem(gridState.firstVisibleItemIndex)
        }
    }
    val pullToRefreshState = rememberPullToRefreshState()
    val coroutineScope = rememberCoroutineScope()
    val visibilityCallback by rememberUpdatedState(onLocateCurrentSongVisibilityChanged)
    val registerActionCallback by rememberUpdatedState(onRegisterLocateCurrentSongAction)
    val songFastScrollLabelProvider = remember(songs, sortOption) {
        { index: Int ->
            songFastScrollLabel(
                song = songs.peek(index),
                sortOption = sortOption
            )
        }
    }
    var lastHandledSongSortKey by remember { mutableStateOf(sortOption.storageKey) }
    var pendingSongSortScrollReset by remember { mutableStateOf(false) }
    var songSortSawRefreshLoading by remember { mutableStateOf(false) }
    val currentSongId by remember(playerViewModel) {
        playerViewModel.stablePlayerState
            .map { it.currentSong?.id }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)

    // Check if list is effectively empty (based on Paging state)
    // val isListEmpty = songs.itemCount == 0 && songs.loadState.refresh is LoadState.NotLoading
    
    // Calculate current song index for button visibility
    val currentSongListIndex = remember(songs.itemSnapshotList, currentSongId) {
        if (currentSongId == null) -1
        else {
            val snapshot = songs.itemSnapshotList
            val indexInSnapshot = snapshot.items.indexOfFirst { it.id == currentSongId }
            if (indexInSnapshot != -1) {
                indexInSnapshot + snapshot.placeholdersBefore
            } else {
                -1
            }
        }
    }

    // Scroll Handler from ViewModel
    LaunchedEffect(Unit) {
        playerViewModel.scrollToIndexEvent.collect { index ->
            if (index >= 0) {
                if (latestIsGrid) {
                    if (Math.abs(index - gridState.firstVisibleItemIndex) > 20) {
                        gridState.scrollToItem(index)
                    } else {
                        gridState.animateScrollToItem(index)
                    }
                    return@collect
                }
                 val firstVisible = listState.firstVisibleItemIndex
                 if (Math.abs(index - firstVisible) > 20) {
                     listState.scrollToItem(index)
                 } else {
                     listState.animateScrollToItem(index)
                 }
            }
        }
    }

    // New action just triggers the ViewModel request
    val locateCurrentSongAction: (() -> Unit)? = remember(currentSongId) {
        if (currentSongId == null) {
            null
        } else {
            {
                playerViewModel.requestLocateCurrentSong()
            }
        }
    }

    LaunchedEffect(locateCurrentSongAction) {
        registerActionCallback(locateCurrentSongAction)
    }

    LaunchedEffect(sortOption) {
        val currentSortKey = sortOption.storageKey
        if (currentSortKey == lastHandledSongSortKey) return@LaunchedEffect
        lastHandledSongSortKey = currentSortKey
        pendingSongSortScrollReset = true
        songSortSawRefreshLoading = false
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }

    // Apply a second reset after paging finishes refresh, to avoid key-anchor jumps.
    LaunchedEffect(songs.loadState.refresh, pendingSongSortScrollReset) {
        if (!pendingSongSortScrollReset) return@LaunchedEffect
        if (songs.loadState.refresh is LoadState.Loading) {
            songSortSawRefreshLoading = true
            return@LaunchedEffect
        }
        if (!songSortSawRefreshLoading) return@LaunchedEffect
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
        pendingSongSortScrollReset = false
    }
    
    // Visibility Logic:
    // If the song is NOT in the current snapshot (index == -1), we assume it's unloaded, so SHOW the button.
    // If the song IS in the snapshot (index != -1), we check if it's visible on screen.
    // - If visible -> Hide button
    // - If not visible -> Show button

    LaunchedEffect(currentSongListIndex, songs.itemCount, isLoading, listState, currentSongId, isGrid) {
        // If list is empty or loading, hide button
        if (songs.itemCount == 0 || isLoading) {
            visibilityCallback(false)
            return@LaunchedEffect
        }
        
        // If song is not loaded in current Paging snapshot, we ALWAYS show the button
        // because we don't know if it's visible or not, so we assume it's reachable via the button (which triggers DB lookup)
        if (currentSongListIndex == -1) {
             // Only show if we actually have a current song
             visibilityCallback(currentSongId != null)
             return@LaunchedEffect
        }

        // If song IS loaded, check visibility using layout info
        snapshotFlow {
            val visibleIndices = if (isGrid) {
                gridState.layoutInfo.visibleItemsInfo.map { it.index }
            } else {
                listState.layoutInfo.visibleItemsInfo.map { it.index }
            }
            if (visibleIndices.isEmpty()) {
                false
            } else {
                // Consider it visible if it's within the range of visible indices
                currentSongListIndex in visibleIndices.first()..visibleIndices.last()
            }
        }
            .distinctUntilChanged()
            .collect { isVisible ->
                visibilityCallback(!isVisible)
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            visibilityCallback(false)
            registerActionCallback(null)
        }
    }

    val refreshState = songs.loadState.refresh
    val reachedEndOfPagination = songs.loadState.append.endOfPaginationReached
    val shouldShowInitialLoading = songs.itemCount == 0 && isLoading

    when {
        refreshState is LoadState.Error && songs.itemCount == 0 -> {
            val error = (refreshState as LoadState.Error).error
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.library_error_loading_songs), style = MaterialTheme.typography.titleMedium)
                    Text(
                        error.localizedMessage ?: stringResource(R.string.common_error_unknown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { songs.retry() }) {
                        Text(stringResource(R.string.library_action_retry), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        shouldShowInitialLoading -> {
            // Initial loading - show skeleton placeholders
            LazyColumn(
                // Scena: rows carry their own large corners, so the list itself is not clipped. Rows sit
                // 8 dp from the edge and pad 8 dp inside, which puts covers on the 16 dp gutter.
                modifier = Modifier
                    .padding(start = LibraryScenaListEdge, end = LibraryScenaListEdge, bottom = 6.dp)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = bottomBarHeight + MiniPlayerHeight + ListExtraBottomGap)
            ) {
                items(12, key = { "skeleton_song_$it" }) { // Show 12 skeleton items
                    EnhancedSongListItem(
                        song = Song.emptySong(),
                        isPlaying = false,
                        isLoading = true,
                        isCurrentSong = false,
                        onMoreOptionsClick = {},
                        onClick = {}
                    )
                }
            }
        }
        songs.itemCount == 0 && refreshState is LoadState.NotLoading && reachedEndOfPagination -> {
            LibraryExpressiveEmptyState(
                tabId = LibraryTabId.SONGS,
                storageFilter = storageFilter,
                bottomBarHeight = bottomBarHeight
            )
        }
        else -> {
            // Songs loaded
            Box(modifier = Modifier.fillMaxSize()) {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullToRefreshState,
                            isRefreshing = isRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                ) {
                    if (isGrid) {
                        LibrarySongsGrid(
                            songs = songs,
                            gridState = gridState,
                            playerViewModel = playerViewModel,
                            bottomBarHeight = bottomBarHeight,
                            hasCurrentSong = hasCurrentSong,
                            isSelectionMode = isSelectionMode,
                            selectedSongIds = selectedSongIds,
                            getSelectionIndex = getSelectionIndex,
                            onSongLongPress = onSongLongPress,
                            onSongSelectionToggle = onSongSelectionToggle,
                            onMoreOptionsClick = onMoreOptionsClick,
                            dragLabelProvider = songFastScrollLabelProvider
                        )
                    } else Box(modifier = Modifier.fillMaxSize()) {
                        val activeListState = if (songs.itemCount > 0) listState else dummyListState
                        // Compact rows sit tight, cards get air between them.
                        val rowSpacing = when (listStyle) {
                            SongListStyle.Compact -> 0.dp
                            SongListStyle.Cards -> 8.dp
                            else -> 2.dp
                        }
                        val rowArtSize = when (listStyle) {
                            SongListStyle.Compact -> 38.dp
                            SongListStyle.Cards -> 60.dp
                            else -> 50.dp
                        }
                        val scena = MaterialTheme.scena
                        val isCards = listStyle == SongListStyle.Cards
                        LazyColumn(
                            modifier = Modifier
                                .padding(start = LibraryScenaListEdge, end = if (LocalShowScrollbar.current && (activeListState.canScrollForward || activeListState.canScrollBackward)) 22.dp else LibraryScenaListEdge, bottom = 6.dp),
                            state = activeListState,
                            verticalArrangement = Arrangement.spacedBy(rowSpacing),
                            contentPadding = PaddingValues(bottom = bottomBarHeight + MiniPlayerHeight + 30.dp)
                        ) {
                            //item(key = "songs_top_spacer") { Spacer(Modifier.height(0.dp)) }

                            items(
                                count = songs.itemCount,
                                key = { index -> songs.peek(index)?.id ?: index },
                                contentType = { "song" }
                            ) { index ->
                                val song = songs[index]
                                
                                if (song != null) {
                                    val isSelected = selectedSongIds.contains(song.id)
                                    
                                    val rememberedOnMoreOptionsClick: (Song) -> Unit = remember(onMoreOptionsClick) {
                                        { songFromListItem -> onMoreOptionsClick(songFromListItem) }
                                    }
                                    
                                    // In selection mode, click toggles selection instead of playing
                                    val rememberedOnClick: () -> Unit = remember(song, isSelectionMode) {
                                        if (isSelectionMode) {
                                            { onSongSelectionToggle(song) }
                                        } else {
                                            { playerViewModel.showAndPlaySongFromLibrary(song) }
                                        }
                                    }
                                    
                                    val rememberedOnLongPress: () -> Unit = remember(song) {
                                        { onSongLongPress(song) }
                                    }

                                    LibraryPlaybackAwareSongItem(
                                        song = song,
                                        playerViewModel = playerViewModel,
                                        isSelected = isSelected,
                                        albumArtSize = rowArtSize,
                                        dense = listStyle == SongListStyle.Compact,
                                        containerColorOverride = if (isCards) scena.bg2.copy(alpha = 0.55f) else null,
                                        highlightContainerColor = if (isCards) scena.bg3 else null,
                                        isSelectionMode = isSelectionMode,
                                        selectionIndex = if (isSelectionMode) getSelectionIndex(song.id) else null,
                                        onLongPress = rememberedOnLongPress,
                                        onMoreOptionsClick = rememberedOnMoreOptionsClick,
                                        onClick = rememberedOnClick
                                    )
                                } else {
                                     // Placeholder
                                     EnhancedSongListItem(
                                        song = Song.emptySong(),
                                        isPlaying = false,
                                        isLoading = true,
                                        isCurrentSong = false,
                                        onMoreOptionsClick = {},
                                        onClick = {}
                                     )
                                }
                            }
                        }
                        
                        // ScrollBar Overlay
                        val bottomPadding = if (hasCurrentSong)
                            bottomBarHeight + MiniPlayerHeight + 16.dp 
                        else 
                            bottomBarHeight + 16.dp

                        ExpressiveScrollBar(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 4.dp, top = 16.dp, bottom = bottomPadding),
                            listState = activeListState,
                            dragLabelProvider = songFastScrollLabelProvider
                        )
                    }
                }
            }
        }
    }
}

/** The Grid library style: covers in columns that fit the screen, with the same paging and scrollbar. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun LibrarySongsGrid(
    songs: LazyPagingItems<Song>,
    gridState: LazyGridState,
    playerViewModel: PlayerViewModel,
    bottomBarHeight: Dp,
    hasCurrentSong: Boolean,
    isSelectionMode: Boolean,
    selectedSongIds: Set<String>,
    getSelectionIndex: (String) -> Int?,
    onSongLongPress: (Song) -> Unit,
    onSongSelectionToggle: (Song) -> Unit,
    onMoreOptionsClick: (Song) -> Unit,
    dragLabelProvider: (Int) -> String?
) {
    Box(modifier = Modifier.fillMaxSize()) {
        val showScrollbar = LocalShowScrollbar.current && (gridState.canScrollForward || gridState.canScrollBackward)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            state = gridState,
            modifier = Modifier.padding(
                start = LibraryScenaListEdge,
                end = if (showScrollbar) 22.dp else LibraryScenaListEdge,
                bottom = 6.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = bottomBarHeight + MiniPlayerHeight + 30.dp)
        ) {
            items(
                count = songs.itemCount,
                key = { index -> songs.peek(index)?.id ?: index },
                contentType = { "song_tile" }
            ) { index ->
                val song = songs[index]
                if (song != null) {
                    LibraryPlaybackAwareSongTile(
                        song = song,
                        playerViewModel = playerViewModel,
                        isSelected = selectedSongIds.contains(song.id),
                        selectionIndex = if (isSelectionMode) getSelectionIndex(song.id) else null,
                        isSelectionMode = isSelectionMode,
                        onLongPress = { onSongLongPress(song) },
                        onMoreOptionsClick = onMoreOptionsClick,
                        onClick = {
                            if (isSelectionMode) onSongSelectionToggle(song)
                            else playerViewModel.showAndPlaySongFromLibrary(song)
                        }
                    )
                } else {
                    // Placeholder: a cover-sized shimmer, so the grid does not jump when it lands.
                    com.theveloper.pixelplay.presentation.components.ShimmerBox(
                        modifier = Modifier
                            .padding(6.dp)
                            .fillMaxWidth()
                            .aspectRatio(0.82f)
                            .clip(com.theveloper.pixelplay.ui.theme.Scena.ArtShape)
                    )
                }
            }
        }

        ExpressiveScrollBar(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    end = 4.dp,
                    top = 16.dp,
                    bottom = if (hasCurrentSong) bottomBarHeight + MiniPlayerHeight + 16.dp else bottomBarHeight + 16.dp
                ),
            gridState = gridState,
            dragLabelProvider = dragLabelProvider
        )
    }
}
