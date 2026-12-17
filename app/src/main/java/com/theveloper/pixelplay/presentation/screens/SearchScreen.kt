package com.theveloper.pixelplay.presentation.screens

import com.theveloper.pixelplay.presentation.navigation.navigateSafely
import com.theveloper.pixelplay.presentation.navigation.navigateSafelyReplacing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImagePainter

import com.theveloper.pixelplay.presentation.components.MultiSelectionBottomSheet
import com.theveloper.pixelplay.presentation.components.AlbumMultiSelectionOptionSheet
import com.theveloper.pixelplay.presentation.components.PlaylistMultiSelectionBottomSheet
import com.theveloper.pixelplay.presentation.components.GenreMultiSelectionOptionSheet
import com.theveloper.pixelplay.presentation.components.subcomps.SelectionActionRow
import com.theveloper.pixelplay.presentation.components.subcomps.SelectionCountPill
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.ui.unit.sp
import com.theveloper.pixelplay.presentation.screens.online.CenteredLoading
import com.theveloper.pixelplay.presentation.screens.online.OnlineActions
import com.theveloper.pixelplay.presentation.screens.online.OnlineMessage
import com.theveloper.pixelplay.presentation.screens.online.OnlineSearchResultsView
import com.theveloper.pixelplay.presentation.screens.online.OnlineSearchState
import com.theveloper.pixelplay.presentation.screens.online.OnlineSearchViewModel
import com.theveloper.pixelplay.presentation.screens.online.OnlineSongRow
import com.theveloper.pixelplay.presentation.screens.online.RecognizeSongSheet
import com.theveloper.pixelplay.presentation.screens.online.rememberOnlineActions
import com.theveloper.pixelplay.presentation.screens.search.SearchFilterRow
import com.theveloper.pixelplay.presentation.screens.search.SearchGutter
import com.theveloper.pixelplay.presentation.screens.search.SearchSectionTitle
import com.theveloper.pixelplay.presentation.screens.search.SearchStartContent
import com.theveloper.pixelplay.presentation.screens.search.SearchSuggestionRow
import com.theveloper.pixelplay.presentation.screens.search.SearchTopResultCard
import com.theveloper.pixelplay.presentation.screens.search.TopResultModel
import com.theveloper.pixelplay.presentation.screens.search.topResultModel
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import com.theveloper.pixelplay.data.downloader.DownloadState
import com.theveloper.pixelplay.data.downloader.DownloadCandidate
import com.theveloper.pixelplay.data.downloader.DownloadRequest
import com.theveloper.pixelplay.data.downloader.DownloadStatus
import com.theveloper.pixelplay.data.downloader.DownloadTask
import com.theveloper.pixelplay.data.model.OnlineTrack
import com.theveloper.pixelplay.presentation.components.YtdlnisDownloadDialog
import com.theveloper.pixelplay.presentation.screens.search.components.SearchResultOnlineTrackItem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Genre
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.Playlist
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchHistoryItem
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.SmartImageListTargetSize
import com.theveloper.pixelplay.presentation.components.SongInfoBottomSheet
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import android.util.Log
import com.theveloper.pixelplay.ui.theme.LocalPixelPlayDarkTheme
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusModifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.components.PlaylistBottomSheet
import com.theveloper.pixelplay.presentation.components.PlaylistCover
import com.theveloper.pixelplay.presentation.components.resolveMainScreenBottomGradientHeight
import com.theveloper.pixelplay.presentation.components.resolveNavBarOccupiedHeight
import com.theveloper.pixelplay.presentation.navigation.Screen
import com.theveloper.pixelplay.presentation.screens.search.components.GenreCategoriesGrid
import com.theveloper.pixelplay.presentation.viewmodel.PlaylistViewModel
import com.theveloper.pixelplay.utils.formatSongCount
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import timber.log.Timber
import com.theveloper.pixelplay.presentation.components.subcomps.EnhancedSongListItem
import androidx.compose.ui.res.stringResource

private const val MAX_ALBUM_MULTI_SELECTION = 6

private data class SearchUiSlice(
    val selectedSearchFilter: SearchFilterType = SearchFilterType.ALL,
    val searchResults: ImmutableList<SearchResultItem> = persistentListOf()
)

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    paddingValues: PaddingValues,
    playerViewModel: PlayerViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
    navController: NavHostController,
    onSearchBarActiveChange: (Boolean) -> Unit = {},
    onlineSearchViewModel: OnlineSearchViewModel = hiltViewModel(),
) {
    var searchQuery by rememberSaveable { mutableStateOf(playerViewModel.searchQuery) }
    val statusBarTopInset = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val systemNavBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val navBarCompactMode by playerViewModel.navBarCompactMode.collectAsStateWithLifecycle()
    val bottomBarHeightDp = resolveNavBarOccupiedHeight(systemNavBarInset, navBarCompactMode)
    val bottomGradientHeight = resolveMainScreenBottomGradientHeight(navBarCompactMode)
    var showPlaylistBottomSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // Multi-selection state for songs
    val multiSelectionState = playerViewModel.multiSelectionStateHolder
    val selectedSongs by multiSelectionState.selectedSongs.collectAsStateWithLifecycle()
    val isSongSelectionMode by multiSelectionState.isSelectionMode.collectAsStateWithLifecycle()
    val selectedSongIds by multiSelectionState.selectedSongIds.collectAsStateWithLifecycle()
    var showMultiSelectionSheet by remember { mutableStateOf(false) }

    // Multi-selection state for albums
    var selectedAlbums by remember { mutableStateOf<List<Album>>(emptyList()) }
    val selectedAlbumIds = remember(selectedAlbums) { selectedAlbums.map { it.id }.toSet() }
    val isAlbumSelectionMode = selectedAlbums.isNotEmpty()
    var showAlbumMultiSelectionSheet by remember { mutableStateOf(false) }

    // Multi-selection state for playlists
    val playlistSelectionState = playerViewModel.playlistSelectionStateHolder
    val selectedPlaylists by playlistSelectionState.selectedPlaylists.collectAsStateWithLifecycle()
    val isPlaylistSelectionMode by playlistSelectionState.isSelectionMode.collectAsStateWithLifecycle()
    val selectedPlaylistIds by playlistSelectionState.selectedPlaylistIds.collectAsStateWithLifecycle()
    var showPlaylistMultiSelectionSheet by remember { mutableStateOf(false) }

    // Multi-selection state for genres
    var selectedGenres by remember { mutableStateOf<List<Genre>>(emptyList()) }
    val selectedGenreIds = remember(selectedGenres) { selectedGenres.map { it.id }.toSet() }
    val isGenreSelectionMode = selectedGenres.isNotEmpty()
    var showGenreMultiSelectionSheet by remember { mutableStateOf(false) }

    // Playlist bottom sheet songs helper state
    var playlistSheetSongs by remember { mutableStateOf<List<Song>>(emptyList()) }

    // Any selection mode check
    val anySelectionMode = isSongSelectionMode || isPlaylistSelectionMode || isAlbumSelectionMode || isGenreSelectionMode

    // BackHandler to clear selections
    BackHandler(enabled = anySelectionMode) {
        multiSelectionState.clearSelection()
        playlistSelectionState.clearSelection()
        selectedAlbums = emptyList()
        selectedGenres = emptyList()
    }

    // Long press and toggle callbacks for songs
    val onSongLongPress: (Song) -> Unit = remember(multiSelectionState, haptic) {
        { song -> 
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            multiSelectionState.toggleSelection(song) 
        }
    }
    val searchUiState by remember(playerViewModel) {
        playerViewModel.playerUiState
            .map { uiState ->
                SearchUiSlice(
                    selectedSearchFilter = uiState.selectedSearchFilter,
                    searchResults = uiState.searchResults
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = SearchUiSlice())
    val currentFilter = searchUiState.selectedSearchFilter
    val genres by playerViewModel.genres.collectAsStateWithLifecycle()
    val stablePlayerState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val favoriteSongIds by playerViewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val selectedSongForInfo by playerViewModel.selectedSongForInfo.collectAsStateWithLifecycle()
    var showSongInfoBottomSheet by remember { mutableStateOf(false) }
    var showYtdlnisDialog by remember { mutableStateOf(false) }
    var selectedOnlineTrackForDownload by remember { mutableStateOf<OnlineTrack?>(null) }
    val isSearchingOnline by playerViewModel.isSearchingOnline.collectAsStateWithLifecycle()
    val keyboardController = LocalSoftwareKeyboardController.current

    // --- Coda download: stato osservato una sola volta, condiviso con le righe ---
    val downloadTasks by playerViewModel.downloadTasks.collectAsStateWithLifecycle()
    val downloadedTrackKeys by playerViewModel.downloadedTrackKeys.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showQueryDownloadSheet by remember { mutableStateOf(false) }
    var trackedDownloadIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    /**
     * Mette in coda il download e registra l'id per il feedback (snackbar con azione
     * "Apri"/"Riprova") quando il task si conclude.
     */
    val enqueueQueryDownload: (String) -> Unit = { query ->
        val trimmedQuery = query.trim()
        if (trimmedQuery.isNotBlank()) {
            keyboardController?.hide()
            val taskId = playerViewModel.downloadQueryInApp(trimmedQuery)
            trackedDownloadIds = trackedDownloadIds + taskId
        }
    }

    val enqueueTrackDownload: (OnlineTrack) -> Unit = { track ->
        val taskId = playerViewModel.downloadSongInApp(track)
        trackedDownloadIds = trackedDownloadIds + taskId
    }
    // Feedback di fine download: snackbar con azione contestuale ("Apri" / "Riprova").
    LaunchedEffect(downloadTasks, trackedDownloadIds) {
        downloadTasks.forEach { task ->
            if (task.id !in trackedDownloadIds || !task.isFinished) return@forEach
            trackedDownloadIds = trackedDownloadIds - task.id

            val isCompleted = task.status == DownloadStatus.COMPLETED
            val actionLabel = if (isCompleted) {
                context.getString(R.string.downloads_action_open)
            } else {
                context.getString(R.string.downloads_action_retry)
            }
            val result = snackbarHostState.showSnackbar(
                message = task.message
                    ?: task.title.ifBlank { context.getString(R.string.downloads_title) },
                actionLabel = actionLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (isCompleted) {
                    playerViewModel.playDownloadedTask(task)
                } else {
                    playerViewModel.retryDownload(task.id)
                }
            }
        }
    }

    // Task della query attualmente digitata: alimenta lo stato del bottone della barra.
    val activeQueryTask = remember(downloadTasks, searchQuery) {
        val trimmedQuery = searchQuery.trim()
        downloadTasks.firstOrNull { task ->
            task.isActive && task.request is DownloadRequest.Query &&
                (trimmedQuery.isBlank() || task.title.equals(trimmedQuery, ignoreCase = true))
        } ?: downloadTasks.firstOrNull { it.isActive && it.request is DownloadRequest.Query }
    }
    val activeDownloadsCount = remember(downloadTasks) { downloadTasks.count { it.isActive } }


    val searchInputFocusRequester = remember { FocusRequester() }

    // --- YouTube Music, searched together with the library ---
    val online by onlineSearchViewModel.search.collectAsStateWithLifecycle()
    val recentSearches by onlineSearchViewModel.recentSearches.collectAsStateWithLifecycle()
    val moods = remember(context) {
        context.resources.getStringArray(R.array.online_moods).map { entry ->
            val parts = entry.split("|", limit = 2)
            parts[0] to parts.getOrElse(1) { parts[0] }
        }
    }
    LaunchedEffect(searchQuery) { onlineSearchViewModel.onQueryChange(searchQuery) }

    val setQuery: (String) -> Unit = { q ->
        searchQuery = q
        playerViewModel.updateSearchQuery(q)
    }
    /** Searches at once (keyboard, suggestion, recent search, mood) and keeps it in the history. */
    val submitQuery: (String) -> Unit = { q ->
        val trimmed = q.trim()
        if (trimmed.isNotBlank()) {
            setQuery(trimmed)
            onlineSearchViewModel.submit(trimmed)
            playerViewModel.onSearchQuerySubmitted(trimmed)
            keyboardController?.hide()
        }
    }
    val baseOnlineActions = rememberOnlineActions(playerViewModel, navController)
    val onlineActions = remember(baseOnlineActions, searchQuery) {
        OnlineActions(
            playSongs = { songs, index, name ->
                onlineSearchViewModel.remember(searchQuery)
                baseOnlineActions.playSongs(songs, index, name)
            },
            playNext = baseOnlineActions.playNext,
            addToQueue = baseOnlineActions.addToQueue,
            open = {
                onlineSearchViewModel.remember(searchQuery)
                baseOnlineActions.open(it)
            },
            save = baseOnlineActions.save
        )
    }
    // "Metti X" / "play X" said to the microphone plays the first song found.
    var pendingVoicePlay by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(online.results, pendingVoicePlay) {
        val q = pendingVoicePlay ?: return@LaunchedEffect
        val results = online.results ?: return@LaunchedEffect
        if (online.query == q) {
            if (results.songs.isNotEmpty()) onlineActions.playSongs(results.songs, 0, q)
            pendingVoicePlay = null
        }
    }
    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { spoken ->
            val playPrefix = listOf("metti ", "suona ", "play ").firstOrNull { spoken.lowercase().startsWith(it) }
            when {
                playerViewModel.handleVoiceCommand(spoken) -> Unit
                playPrefix != null -> {
                    val q = spoken.drop(playPrefix.length).trim()
                    submitQuery(q)
                    pendingVoicePlay = q
                }
                else -> submitQuery(spoken)
            }
        }
    }
    val startVoice: () -> Unit = {
        runCatching {
            voiceLauncher.launch(
                android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            )
        }
    }
    var recognizing by remember { mutableStateOf(false) }
    if (recognizing) {
        RecognizeSongSheet(
            gemini = onlineSearchViewModel.gemini,
            onFound = { found -> recognizing = false; submitQuery(found) },
            onDismiss = { recognizing = false }
        )
    }

    LaunchedEffect(Unit) {
        onSearchBarActiveChange(false)
    }

    LaunchedEffect(Unit) {
        if (playerViewModel.consumeSearchFocusRequest()) {
            delay(120L)
            searchInputFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(playerViewModel, keyboardController) {
        playerViewModel.searchNavDoubleTapEvents.collect {
            delay(40L)
            searchInputFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // Search debouncing is centralized in SearchStateHolder.
    LaunchedEffect(searchQuery, currentFilter) {
        playerViewModel.performSearch(searchQuery)
    }
    val searchResults = searchUiState.searchResults
    val handleSongMoreOptionsClick: (Song) -> Unit = { song ->
        playerViewModel.selectSongForInfo(song)
        showSongInfoBottomSheet = true
    }

    val searchbarCornerRadius = 28.dp

    val dm = LocalPixelPlayDarkTheme.current

    val gradientColorsDark = listOf(
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
        Color.Transparent
    ).toImmutableList()

    val gradientColorsLight = listOf(
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f),
        Color.Transparent
    ).toImmutableList()

    val gradientColors = if (dm) gradientColorsDark else gradientColorsLight

    val gradientBrush = remember(gradientColors) {
        Brush.verticalGradient(colors = gradientColors)
    }
    val colorScheme = MaterialTheme.colorScheme
    val bottomGradientBrush = remember(colorScheme.surfaceContainerLowest) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.2f to Color.Transparent,
                0.8f to colorScheme.surfaceContainerLowest,
                1.0f to colorScheme.surfaceContainerLowest
            )
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            onSearchBarActiveChange(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {

        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Title, "What's playing?" and the downloads, then the search field.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, top = statusBarTopInset + 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.search_title),
                    style = com.theveloper.pixelplay.ui.theme.scenaDisplay(34.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                IconButton(onClick = { recognizing = true }) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.recognize_title),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (downloadTasks.isNotEmpty()) {
                    IconButton(onClick = { navController.navigateSafely(Screen.Downloads.route) }) {
                        androidx.compose.material3.BadgedBox(
                            badge = {
                                if (activeDownloadsCount > 0) {
                                    androidx.compose.material3.Badge { Text(activeDownloadsCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = stringResource(R.string.downloads_open_hub),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = SearchGutter, top = 8.dp, end = SearchGutter, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val searchBarInputFieldColors = SearchBarDefaults.inputFieldColors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary
                )

                Box(Modifier.weight(1f)) {
                    DockedSearchBar(
                        inputField = {
                            SearchBarDefaults.InputField(
                                modifier = Modifier.focusRequester(searchInputFocusRequester),
                                query = searchQuery,
                                onQueryChange = setQuery,
                                onSearch = { query ->
                                    val q = query.trim()
                                    if (q.startsWith("mbpl:") || "open.spotify.com/" in q) {
                                        // A shared MusicBabe or Spotify playlist link opens the playlist.
                                        onlineActions.open(
                                            com.theveloper.pixelplay.data.online.OnlineCollectionItem(
                                                kind = com.theveloper.pixelplay.data.online.OnlineCollectionKind.PLAYLIST,
                                                title = if (q.startsWith("mbpl:")) "MusicBabe" else "Spotify",
                                                url = q
                                            )
                                        )
                                        setQuery("")
                                    } else {
                                        submitQuery(q)
                                    }
                                    keyboardController?.hide()
                                },
                                expanded = false,
                                onExpandedChange = {},
                                placeholder = {
                                    Text(
                                        stringResource(R.string.search_placeholder_unified),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(R.string.search_cd_search_icon),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                setQuery("")
                                                if (currentFilter != SearchFilterType.ALL) {
                                                    playerViewModel.updateSearchFilter(SearchFilterType.ALL)
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.search_cd_clear_search_query),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        IconButton(onClick = startVoice) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mic,
                                                contentDescription = stringResource(R.string.search_cd_voice),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                colors = searchBarInputFieldColors
                            )
                        },
                        expanded = false,
                        onExpandedChange = {},
                        shape = RoundedCornerShape(searchbarCornerRadius),
                        colors = SearchBarDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            dividerColor = Color.Transparent,
                            inputFieldColors = searchBarInputFieldColors
                        ),
                        content = {}
                    )
                }

                if (searchQuery.isNotBlank()) {
                    val isQueryDownloading = activeQueryTask != null
                    FilledIconButton(
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        onClick = {
                            if (!isQueryDownloading) {
                                keyboardController?.hide()
                                showQueryDownloadSheet = true
                            }
                        }
                    ) {
                        if (isQueryDownloading) {
                            CircularProgressIndicator(
                                progress = { activeQueryTask?.progress ?: 0f },
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.search_cd_download_query)
                            )
                        }
                    }
                }
            }

            val showGenreBrowse by remember(searchQuery) { derivedStateOf { searchQuery.isBlank() } }
            AnimatedContent(
                targetState = showGenreBrowse,
                transitionSpec = {
                    val switchingToGenre = targetState
                    val enter = fadeIn(animationSpec = tween(durationMillis = 320, delayMillis = 70)) +
                        slideInVertically(animationSpec = tween(durationMillis = 320)) { fullHeight ->
                            if (switchingToGenre) -fullHeight / 10 else fullHeight / 10
                        }
                    val exit = fadeOut(animationSpec = tween(durationMillis = 220)) +
                        slideOutVertically(animationSpec = tween(durationMillis = 220)) { fullHeight ->
                            if (switchingToGenre) fullHeight / 12 else -fullHeight / 12
                        }
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                label = "search_mode_transition"
            ) { isGenreMode ->
                if (isGenreMode) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (isGenreSelectionMode) {
                            SelectionActionRow(
                                selectedCount = selectedGenres.size,
                                onSelectAll = {
                                    selectedGenres = genres
                                },
                                onDeselect = { selectedGenres = emptyList() },
                                onOptionsClick = { showGenreMultiSelectionSheet = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            GenreCategoriesGrid(
                                genres = genres,
                                onGenreClick = { genre ->
                                    Timber.tag("SearchScreen")
                                        .d("Genre clicked: ${genre.name} (ID: ${genre.id})")
                                    val encodedGenreId = java.net.URLEncoder.encode(genre.id, "UTF-8")
                                    navController.navigateSafely(Screen.GenreDetail.createRoute(encodedGenreId))
                                },
                                playerViewModel = playerViewModel,
                                modifier = Modifier.padding(top = 12.dp),
                                isSelectionMode = isGenreSelectionMode,
                                selectedGenreIds = selectedGenreIds,
                                onGenreLongPress = { genre ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (selectedGenres.any { it.id == genre.id }) {
                                        selectedGenres = selectedGenres.filterNot { it.id == genre.id }
                                    } else {
                                        selectedGenres = selectedGenres + genre
                                    }
                                },
                                onGenreSelectionToggle = { genre ->
                                    if (selectedGenres.any { it.id == genre.id }) {
                                        selectedGenres = selectedGenres.filterNot { it.id == genre.id }
                                    } else {
                                        selectedGenres = selectedGenres + genre
                                    }
                                },
                                getSelectionIndex = { genreId ->
                                    val idx = selectedGenres.indexOfFirst { it.id == genreId }
                                    if (idx >= 0) idx + 1 else null
                                },
                                header = {
                                    SearchStartContent(
                                        recentSearches = recentSearches,
                                        moods = moods,
                                        onRecent = submitQuery,
                                        onForget = onlineSearchViewModel::forget,
                                        onClearRecent = onlineSearchViewModel::clearRecentSearches,
                                        onMood = { q ->
                                            playerViewModel.updateSearchFilter(SearchFilterType.ONLINE)
                                            submitQuery(q)
                                        },
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                },
                                onBrowseQuery = { q ->
                                    playerViewModel.updateSearchFilter(SearchFilterType.ONLINE)
                                    submitQuery(q)
                                }
                            )

                            SelectionCountPill(
                                selectedCount = selectedGenres.size,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .zIndex(2f)
                                    .padding(top = 16.dp)
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (anySelectionMode) {
                            val count = when {
                                isSongSelectionMode -> selectedSongs.size
                                isPlaylistSelectionMode -> selectedPlaylists.size
                                isAlbumSelectionMode -> selectedAlbums.size
                                else -> 0
                            }
                            SelectionActionRow(
                                selectedCount = count,
                                onSelectAll = {
                                    when {
                                        isSongSelectionMode -> {
                                            val songsToSelect = searchResults.filterIsInstance<SearchResultItem.SongItem>().map { it.song }
                                            multiSelectionState.selectAll(songsToSelect)
                                        }
                                        isPlaylistSelectionMode -> {
                                            val playlistsToSelect = searchResults.filterIsInstance<SearchResultItem.PlaylistItem>().map { it.playlist }
                                            playlistSelectionState.selectAll(playlistsToSelect)
                                        }
                                        isAlbumSelectionMode -> {
                                            val albumsToSelect = searchResults.filterIsInstance<SearchResultItem.AlbumItem>().map { it.album }
                                            val remaining = MAX_ALBUM_MULTI_SELECTION - selectedAlbums.size
                                            if (remaining <= 0) {
                                                playerViewModel.sendToast(
                                                    context.getString(
                                                        R.string.library_toast_max_albums_selection,
                                                        MAX_ALBUM_MULTI_SELECTION
                                                    )
                                                )
                                            } else {
                                                val toAdd = albumsToSelect.filterNot { selectedAlbumIds.contains(it.id) }.take(remaining)
                                                selectedAlbums = selectedAlbums + toAdd
                                            }
                                        }
                                    }
                                },
                                onDeselect = {
                                    multiSelectionState.clearSelection()
                                    playlistSelectionState.clearSelection()
                                    selectedAlbums = emptyList()
                                },
                                onOptionsClick = {
                                    when {
                                        isSongSelectionMode -> showMultiSelectionSheet = true
                                        isPlaylistSelectionMode -> showPlaylistMultiSelectionSheet = true
                                        isAlbumSelectionMode -> showAlbumMultiSelectionSheet = true
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp, horizontal = 24.dp)
                            )
                        } else {
                            SearchFilterRow(
                                current = currentFilter,
                                onSelect = playerViewModel::updateSearchFilter,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        // Nothing anywhere: neither in the library nor (for "All") on YouTube Music.
                        val onlineHasSomething = online.loading || online.results?.isEmpty == false
                        val nothingFound = when (currentFilter) {
                            SearchFilterType.ONLINE -> false
                            SearchFilterType.ALL -> searchResults.isEmpty() && !onlineHasSomething
                            else -> searchResults.isEmpty()
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            Crossfade(
                                targetState = nothingFound,
                                animationSpec = tween(durationMillis = 190),
                                label = "search_results_fade"
                            ) { isEmpty ->
                                if (isEmpty) {
                                    EmptySearchResults(
                                        searchQuery = searchQuery,
                                        colorScheme = colorScheme,
                                        isSearchingOnline = isSearchingOnline,
                                        onSearchOnlineClick = {
                                            playerViewModel.updateSearchFilter(SearchFilterType.ONLINE)
                                        },
                                        onDownloadQueryClick = {
                                            keyboardController?.hide()
                                            showQueryDownloadSheet = true
                                        }
                                    )
                                } else {
                                    SearchResultsList(
                                        results = searchResults,
                                        searchQuery = searchQuery,
                                        playerViewModel = playerViewModel,
                                        currentFilter = currentFilter,
                                        onOnlineTrackDownload = { track -> enqueueTrackDownload(track) },
                                        onOnlineTrackYtdlnisDownload = { track ->
                                            selectedOnlineTrackForDownload = track
                                            showYtdlnisDialog = true
                                        },
                                        downloadTasks = downloadTasks,
                                        downloadedTrackKeys = downloadedTrackKeys,
                                        onItemSelected = {
                                            if (searchQuery.isNotBlank()) {
                                                playerViewModel.onSearchQuerySubmitted(searchQuery)
                                                onlineSearchViewModel.remember(searchQuery)
                                            }
                                        },
                                        online = online,
                                        onlineActions = onlineActions,
                                        onShowFilter = playerViewModel::updateSearchFilter,
                                        onSuggestion = submitQuery,
                                        currentPlayingSongId = stablePlayerState.currentSong?.id,
                                        isPlaying = stablePlayerState.isPlaying,
                                        onSongMoreOptionsClick = handleSongMoreOptionsClick,
                                        navController = navController,
                                        isSelectionMode = isSongSelectionMode,
                                        selectedSongIds = selectedSongIds,
                                        getSelectionIndex = { songId -> multiSelectionState.getSelectionIndex(songId) },
                                        onSongLongPress = onSongLongPress,
                                        selectedAlbums = selectedAlbums,
                                        selectedPlaylists = selectedPlaylists,
                                        isAlbumSelectionMode = isAlbumSelectionMode,
                                        isPlaylistSelectionMode = isPlaylistSelectionMode,
                                        onAlbumLongPress = { album ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (selectedAlbums.any { it.id == album.id }) {
                                                selectedAlbums = selectedAlbums.filterNot { it.id == album.id }
                                            } else if (selectedAlbums.size >= MAX_ALBUM_MULTI_SELECTION) {
                                                playerViewModel.sendToast(
                                                    context.getString(
                                                        R.string.library_toast_max_albums_selection,
                                                        MAX_ALBUM_MULTI_SELECTION
                                                    )
                                                )
                                            } else {
                                                selectedAlbums = selectedAlbums + album
                                            }
                                        },
                                        onAlbumSelectionToggle = { album ->
                                            if (selectedAlbums.any { it.id == album.id }) {
                                                selectedAlbums = selectedAlbums.filterNot { it.id == album.id }
                                            } else if (selectedAlbums.size >= MAX_ALBUM_MULTI_SELECTION) {
                                                playerViewModel.sendToast(
                                                    context.getString(
                                                        R.string.library_toast_max_albums_selection,
                                                        MAX_ALBUM_MULTI_SELECTION
                                                    )
                                                )
                                            } else {
                                                selectedAlbums = selectedAlbums + album
                                            }
                                        },
                                        getAlbumSelectionIndex = { albumId ->
                                            val idx = selectedAlbums.indexOfFirst { it.id == albumId }
                                            if (idx >= 0) idx + 1 else null
                                        },
                                        onPlaylistLongPress = { playlist ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            playlistSelectionState.toggleSelection(playlist)
                                        },
                                        onPlaylistSelectionToggle = { playlist ->
                                            playlistSelectionState.toggleSelection(playlist)
                                        },
                                        getPlaylistSelectionIndex = { playlistId ->
                                            playlistSelectionState.getSelectionIndex(playlistId)
                                        }
                                    )
                                }
                            }

                            val count = when {
                                isSongSelectionMode -> selectedSongs.size
                                isPlaylistSelectionMode -> selectedPlaylists.size
                                isAlbumSelectionMode -> selectedAlbums.size
                                else -> 0
                            }
                            SelectionCountPill(
                                selectedCount = count,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .zIndex(2f)
                                    .padding(top = 16.dp)
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .height(bottomGradientHeight)
                .background(brush = bottomGradientBrush)
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 96.dp)
        )



    }

    if (showSongInfoBottomSheet && selectedSongForInfo != null) {
        val currentSong = selectedSongForInfo
        val isFavorite = remember(currentSong?.id, favoriteSongIds) {
            derivedStateOf {
                currentSong?.let { favoriteSongIds.contains(it.id) }
            }
        }.value ?: false
        val removeFromListTrigger = remember(currentSong) {
            {
                searchQuery = "$searchQuery "
            }
        }

        if (currentSong != null) {
            SongInfoBottomSheet(
                song = currentSong,
                isFavorite = isFavorite,
                removeFromListTrigger = removeFromListTrigger,
                onToggleFavorite = {
                    playerViewModel.toggleFavoriteSpecificSong(currentSong)
                },
                onDismiss = { showSongInfoBottomSheet = false },
                onPlaySong = {
                    playerViewModel.showAndPlaySong(currentSong)
                },
                onAddToQueue = {
                    playerViewModel.addSongToQueue(currentSong)
                },
                onAddNextToQueue = {
                    playerViewModel.addSongNextToQueue(currentSong)
                },
                onAddToPlayList = {
                    showPlaylistBottomSheet = true;
                },
                onDeleteFromDevice = playerViewModel::deleteFromDevice,
                onNavigateToAlbum = {
                    navController.navigateSafelyReplacing(
                        route = Screen.AlbumDetail.createRoute(currentSong.albumId),
                        patternToPop = Screen.AlbumDetail.route
                    )
                    showSongInfoBottomSheet = false
                },
                onNavigateToArtist = {
                    navController.navigateSafelyReplacing(
                        route = Screen.ArtistDetail.createRoute(currentSong.artistId),
                        patternToPop = Screen.ArtistDetail.route
                    )
                    showSongInfoBottomSheet = false
                },
                onNavigateToArtistById = { artistId ->
                    navController.navigateSafelyReplacing(
                        route = Screen.ArtistDetail.createRoute(artistId),
                        patternToPop = Screen.ArtistDetail.route
                    )
                    showSongInfoBottomSheet = false
                },
                onNavigateToGenre = {
                    currentSong.genre?.let {
                        navController.navigateSafely(Screen.GenreDetail.createRoute(java.net.URLEncoder.encode(it, "UTF-8")))
                    }
                    showSongInfoBottomSheet = false
                },
                onEditSong = { newTitle, newArtist, newAlbum, newAlbumArtist, newComposer, newGenre, newLyrics, newTrackNumber, newDiscNumber, replayGainTrackGainDb, replayGainAlbumGainDb, coverArtUpdate ->
                    playerViewModel.editSongMetadata(
                        currentSong,
                        newTitle,
                        newArtist,
                        newAlbum,
                        newAlbumArtist,
                        newComposer,
                        newGenre,
                        newLyrics,
                        newTrackNumber,
                        newDiscNumber,
                        replayGainTrackGainDb,
                        replayGainAlbumGainDb,
                        coverArtUpdate
                    )
                },
            )
        }
    }

    // Multi-Selection Bottom Sheet
    if (showMultiSelectionSheet && selectedSongs.isNotEmpty()) {
        val activity = context as? android.app.Activity
        val favoriteIds = favoriteSongIds.toSet()

        MultiSelectionBottomSheet(
            selectedSongs = selectedSongs,
            favoriteSongIds = favoriteIds,
            onDismiss = { showMultiSelectionSheet = false },
            onPlayAll = {
                playerViewModel.playSelectedSongs(selectedSongs)
                showMultiSelectionSheet = false
            },
            onAddToQueue = {
                playerViewModel.addSelectedToQueue(selectedSongs)
                showMultiSelectionSheet = false
            },
            onPlayNext = {
                playerViewModel.addSelectedAsNext(selectedSongs)
                showMultiSelectionSheet = false
            },
            onAddToPlaylist = {
                playlistSheetSongs = selectedSongs
                showMultiSelectionSheet = false
                showPlaylistBottomSheet = true
            },
            onToggleLikeAll = { shouldLike ->
                if (shouldLike) {
                    playerViewModel.likeSelectedSongs(selectedSongs)
                } else {
                    playerViewModel.unlikeSelectedSongs(selectedSongs)
                }
                showMultiSelectionSheet = false
            },
            onShareAll = {
                playerViewModel.shareSelectedAsZip(selectedSongs)
                showMultiSelectionSheet = false
            },
            onDeleteAll = { _, onComplete ->
                activity?.let {
                    playerViewModel.deleteSelectedFromDevice(it, selectedSongs) {
                        showMultiSelectionSheet = false
                        onComplete(true)
                    }
                }
            },
            onBatchEdit = {
                showMultiSelectionSheet = false
            }
        )
    }

    // Album Multi-Selection Option Sheet
    if (showAlbumMultiSelectionSheet && selectedAlbums.isNotEmpty()) {
        AlbumMultiSelectionOptionSheet(
            selectedAlbums = selectedAlbums,
            maxSelection = MAX_ALBUM_MULTI_SELECTION,
            onDismiss = { showAlbumMultiSelectionSheet = false },
            onPlay = {
                playerViewModel.playSelectedAlbums(selectedAlbums)
                selectedAlbums = emptyList()
                showAlbumMultiSelectionSheet = false
            },
            onPlayNext = {
                playerViewModel.addSelectedAlbumsAsNext(selectedAlbums)
                selectedAlbums = emptyList()
                showAlbumMultiSelectionSheet = false
            },
            onAddToQueue = {
                playerViewModel.addSelectedAlbumsToQueue(selectedAlbums)
                selectedAlbums = emptyList()
                showAlbumMultiSelectionSheet = false
            },
            onAddToPlaylist = {
                scope.launch {
                    val songs = playerViewModel.getSongsForAlbums(selectedAlbums)
                    playlistSheetSongs = songs
                    showPlaylistBottomSheet = true
                    selectedAlbums = emptyList()
                    showAlbumMultiSelectionSheet = false
                }
            }
        )
    }

    // Playlist Multi-Selection Bottom Sheet
    if (showPlaylistMultiSelectionSheet && selectedPlaylists.isNotEmpty()) {
        val activity = context as? android.app.Activity

        PlaylistMultiSelectionBottomSheet(
            selectedPlaylists = selectedPlaylists,
            onDismiss = {
                showPlaylistMultiSelectionSheet = false
            },
            onDeleteAll = {
                playlistViewModel.deletePlaylistsInBatch(selectedPlaylistIds.toList())
                showPlaylistMultiSelectionSheet = false
                playlistSelectionState.clearSelection()
            },
            onExportAll = {
                playlistViewModel.exportPlaylistsAsM3u(selectedPlaylistIds.toList())
                showPlaylistMultiSelectionSheet = false
                playlistSelectionState.clearSelection()
            },
            onMergeAll = {
                showPlaylistMultiSelectionSheet = false
                playlistSelectionState.clearSelection()
            },
            onShareAll = {
                activity?.let {
                    playlistViewModel.shareSelectedPlaylistsAsZip(selectedPlaylistIds.toList(), it)
                }
                showPlaylistMultiSelectionSheet = false
                playlistSelectionState.clearSelection()
            }
        )
    }

    // Genre Multi-Selection Option Sheet
    if (showGenreMultiSelectionSheet && selectedGenres.isNotEmpty()) {
        GenreMultiSelectionOptionSheet(
            selectedGenres = selectedGenres,
            onDismiss = { showGenreMultiSelectionSheet = false },
            onPlay = {
                playerViewModel.playSelectedGenres(selectedGenres)
                selectedGenres = emptyList()
                showGenreMultiSelectionSheet = false
            },
            onPlayNext = {
                playerViewModel.addSelectedGenresAsNext(selectedGenres)
                selectedGenres = emptyList()
                showGenreMultiSelectionSheet = false
            },
            onAddToQueue = {
                playerViewModel.addSelectedGenresToQueue(selectedGenres)
                selectedGenres = emptyList()
                showGenreMultiSelectionSheet = false
            },
            onAddToPlaylist = {
                scope.launch {
                    val songs = playerViewModel.getSongsForGenres(selectedGenres)
                    playlistSheetSongs = songs
                    showPlaylistBottomSheet = true
                    selectedGenres = emptyList()
                    showGenreMultiSelectionSheet = false
                }
            }
        )
    }

    // Playlist Bottom Sheet (Single or Multi additions)
    if (showPlaylistBottomSheet) {
        val playlistUiState by playlistViewModel.uiState.collectAsStateWithLifecycle()
        val songsToAddToPlaylist = if (playlistSheetSongs.isNotEmpty()) {
            playlistSheetSongs
        } else {
            selectedSongForInfo?.let { listOf(it) } ?: emptyList()
        }

        if (songsToAddToPlaylist.isNotEmpty()) {
            PlaylistBottomSheet(
                playlistUiState = playlistUiState,
                songs = songsToAddToPlaylist,
                onDismiss = {
                    showPlaylistBottomSheet = false
                    playlistSheetSongs = emptyList()
                },
                bottomBarHeight = bottomBarHeightDp,
                playerViewModel = playerViewModel,
            )
        }
    }

    if (showYtdlnisDialog && selectedOnlineTrackForDownload != null) {
        val track = selectedOnlineTrackForDownload!!
        YtdlnisDownloadDialog(
            track = track,
            playerViewModel = playerViewModel,
            onDismiss = {
                showYtdlnisDialog = false
                selectedOnlineTrackForDownload = null
            }
        )
    }

    if (showQueryDownloadSheet) {
        val sheetQuery = searchQuery.trim()
        SearchQueryDownloadSheet(
            query = sheetQuery,
            playerViewModel = playerViewModel,
            onDismiss = { showQueryDownloadSheet = false },
            onDownloadBestMatch = {
                showQueryDownloadSheet = false
                enqueueQueryDownload(sheetQuery)
            },
            onDownloadCandidate = { candidate ->
                showQueryDownloadSheet = false
                enqueueTrackDownload(candidate.track)
            },
            onOpenDownloadHub = {
                showQueryDownloadSheet = false
                navController.navigateSafely(Screen.Downloads.route)
            }
        )
    }

}

@Composable
fun SearchResultSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 4.dp)
    )
}

@Composable
fun SearchHistoryList(
    historyItems: List<SearchHistoryItem>,
    onHistoryClick: (String) -> Unit,
    onHistoryDelete: (String) -> Unit,
    onClearAllHistory: () -> Unit
) {
    val localDensity = LocalDensity.current
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.search_recent_searches),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (historyItems.isNotEmpty()) {
                TextButton(onClick = onClearAllHistory) {
                    Text(stringResource(R.string.search_action_clear_all), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                top = 8.dp,
            )
        ) {
            items(historyItems, key = { "history_${it.id ?: it.query}" }, contentType = { "search_history" }) { item ->
                SearchHistoryListItem(
                    item = item,
                    onHistoryClick = onHistoryClick,
                    onHistoryDelete = onHistoryDelete
                )
            }
        }
    }
}

@Composable
fun SearchHistoryListItem(
    item: SearchHistoryItem,
    onHistoryClick: (String) -> Unit,
    onHistoryDelete: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) { detectTapGestures(onTap = { onHistoryClick(item.query) }) }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = stringResource(R.string.search_cd_search_history_icon),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = item.query,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = { onHistoryDelete(item.query) }) {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = stringResource(R.string.search_cd_delete_search_history_item),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}


@Composable
fun EmptySearchResults(
    searchQuery: String,
    colorScheme: ColorScheme,
    isSearchingOnline: Boolean = false,
    onSearchOnlineClick: (() -> Unit)? = null,
    onDownloadQueryClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isSearchingOnline) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(48.dp)
                    .padding(bottom = 16.dp),
                color = colorScheme.primary
            )
            Text(
                text = stringResource(R.string.search_online_in_progress),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.search_cd_no_results),
                modifier = Modifier
                    .size(80.dp)
                    .padding(bottom = 16.dp),
                tint = colorScheme.primary.copy(alpha = 0.6f)
            )

            Text(
                text = if (searchQuery.isNotBlank()) {
                    stringResource(R.string.search_no_results_for_query, searchQuery)
                } else {
                    stringResource(R.string.search_nothing_found)
                },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.search_try_different_or_filters),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )

            if (searchQuery.isNotBlank() && onSearchOnlineClick != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onSearchOnlineClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.search_action_search_online_query, searchQuery),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (searchQuery.isNotBlank() && onDownloadQueryClick != null) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onDownloadQueryClick,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.search_action_download_query, searchQuery),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}


@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SearchResultsList(
    results: List<SearchResultItem>,
    searchQuery: String,
    playerViewModel: PlayerViewModel,
    onItemSelected: () -> Unit,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSongMoreOptionsClick: (Song) -> Unit,
    navController: NavHostController,
    currentFilter: SearchFilterType = SearchFilterType.ALL,
    onOnlineTrackDownload: (OnlineTrack) -> Unit = {},
    onOnlineTrackYtdlnisDownload: (OnlineTrack) -> Unit = {},
    downloadTasks: List<DownloadTask> = emptyList(),
    downloadedTrackKeys: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    selectedSongIds: Set<String> = emptySet(),
    getSelectionIndex: (String) -> Int? = { null },
    onSongLongPress: (Song) -> Unit = {},
    selectedAlbums: List<Album> = emptyList(),
    selectedPlaylists: List<Playlist> = emptyList(),
    isAlbumSelectionMode: Boolean = false,
    isPlaylistSelectionMode: Boolean = false,
    onAlbumLongPress: (Album) -> Unit = {},
    onAlbumSelectionToggle: (Album) -> Unit = {},
    getAlbumSelectionIndex: (Long) -> Int? = { null },
    onPlaylistLongPress: (Playlist) -> Unit = {},
    onPlaylistSelectionToggle: (Playlist) -> Unit = {},
    getPlaylistSelectionIndex: (String) -> Int? = { null },
    online: OnlineSearchState = OnlineSearchState(),
    onlineActions: OnlineActions? = null,
    onShowFilter: (SearchFilterType) -> Unit = {},
    onSuggestion: (String) -> Unit = {},
) {
    val localDensity = LocalDensity.current
    val playerStableState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()

    val groupedResults = remember(results) {
        results.groupBy { item ->
            when (item) {
                is SearchResultItem.SongItem -> SearchFilterType.SONGS
                is SearchResultItem.AlbumItem -> SearchFilterType.ALBUMS
                is SearchResultItem.ArtistItem -> SearchFilterType.ARTISTS
                is SearchResultItem.PlaylistItem -> SearchFilterType.PLAYLISTS
                is SearchResultItem.OnlineTrackItem -> SearchFilterType.ONLINE
            }
        }
    }
    val songResultsQueue = remember(groupedResults) {
        buildList {
            groupedResults[SearchFilterType.SONGS]
                ?.forEach { item ->
                    val song = (item as? SearchResultItem.SongItem)?.song ?: return@forEach
                    add(song)
                }
        }
    }
    val searchQueueName = remember(searchQuery) {
        searchQuery.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { "Search: $it" }
            ?: "Search Results"
    }
    val onSongResultClick = remember(playerViewModel, onItemSelected, songResultsQueue, searchQueueName) {
        { song: Song ->
            val playbackQueue = if (songResultsQueue.any { it.id == song.id }) {
                songResultsQueue
            } else {
                listOf(song)
            }
            playerViewModel.showAndPlaySong(song, playbackQueue, searchQueueName)
            onItemSelected()
        }
    }

    val imePadding = WindowInsets.ime.getBottom(localDensity).dp
    val systemBarPaddingBottom = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding() + 94.dp

    // One library result, as in the library lists.
    val renderResult: @Composable (SearchResultItem, Int) -> Unit = { item, index ->
        Box(modifier = Modifier.padding(start = SearchGutter, end = SearchGutter, bottom = 12.dp)) {
            when (item) {
                is SearchResultItem.SongItem -> {
                    val isSelected = selectedSongIds.contains(item.song.id)
                    val selectionIndex = getSelectionIndex(item.song.id)
                    EnhancedSongListItem(
                        song = item.song,
                        isPlaying = isPlaying,
                        isCurrentSong = currentPlayingSongId == item.song.id,
                        onMoreOptionsClick = onSongMoreOptionsClick,
                        onClick = { onSongResultClick(item.song) },
                        isSelected = isSelected,
                        selectionIndex = selectionIndex,
                        isSelectionMode = isSelectionMode,
                        onLongPress = { onSongLongPress(item.song) }
                    )
                }

                is SearchResultItem.OnlineTrackItem -> {
                    val trackKey = searchTrackKey(item.track.title, item.track.artistName)
                    val taskForTrack = downloadTasks.firstOrNull { task ->
                        task.dedupeKey == trackKey || task.title.equals(item.track.title, ignoreCase = true)
                    }
                    SearchResultOnlineTrackItem(
                        track = item.track,
                        onDownloadClick = { onOnlineTrackYtdlnisDownload(item.track) },
                        playerViewModel = playerViewModel,
                        downloadTask = taskForTrack,
                        isDownloaded = trackKey in downloadedTrackKeys
                    )
                }

                is SearchResultItem.AlbumItem -> {
                    val onPlayClick = remember(item.album, playerViewModel, onItemSelected) {
                        {
                            Timber.tag("SearchScreen")
                                .d("Album clicked: ${item.album.title}")
                            playerViewModel.playAlbum(item.album)
                            onItemSelected()
                        }
                    }
                    val onOpenClick = remember(
                        item.album,
                        playerViewModel, onItemSelected
                    ) {
                        {
                            navController.navigateSafelyReplacing(
                                route = Screen.AlbumDetail.createRoute(item.album.id),
                                patternToPop = Screen.AlbumDetail.route
                            )
                            onItemSelected()
                        }
                    }
                    val isSelected = selectedAlbums.any { it.id == item.album.id }
                    val selectionIndex = getAlbumSelectionIndex(item.album.id)
                    SearchResultAlbumItem(
                        album = item.album,
                        onPlayClick = onPlayClick,
                        onOpenClick = onOpenClick,
                        isSelected = isSelected,
                        selectionIndex = selectionIndex,
                        isSelectionMode = isAlbumSelectionMode,
                        onLongPress = { onAlbumLongPress(item.album) },
                        onSelectionToggle = { onAlbumSelectionToggle(item.album) }
                    )
                }

                is SearchResultItem.ArtistItem -> {
                    val onPlayClick = remember(item.artist, playerViewModel, onItemSelected) {
                        {
                            Timber.tag("SearchScreen")
                                .d("Artist clicked: ${item.artist.name}")
                            playerViewModel.playArtist(item.artist)
                            onItemSelected()
                        }
                    }
                    val onOpenClick = remember(
                        item.artist,
                        playerViewModel, onItemSelected
                    ) {
                        {
                            navController.navigateSafelyReplacing(
                                route = Screen.ArtistDetail.createRoute(item.artist.id),
                                patternToPop = Screen.ArtistDetail.route
                            )
                            onItemSelected()
                        }
                    }
                    SearchResultArtistItem(
                        artist = item.artist,
                        onPlayClick = onPlayClick,
                        onOpenClick = onOpenClick
                    )
                }

                is SearchResultItem.PlaylistItem -> {
                    val playlistSongs by remember(item.playlist.songIds, playerViewModel) {
                        playerViewModel.observeSongs(item.playlist.songIds)
                    }.collectAsStateWithLifecycle(initialValue = emptyList())
                    val coroutineScope = rememberCoroutineScope()
                    val onPlayClick: () -> Unit = {
                        coroutineScope.launch {
                            val songs = playerViewModel.getSongs(item.playlist.songIds)
                            if (songs.isNotEmpty()) {
                                playerViewModel.playSongs(
                                    songs,
                                    songs.first(),
                                    item.playlist.name
                                )
                                if (playerStableState.isShuffleEnabled) playerViewModel.toggleShuffle()
                            } else {
                                playerViewModel.sendToast("Empty playlist")
                            }
                            onItemSelected()
                        }
                    }
                    val onOpenClick = remember(
                        item.playlist,
                        playerViewModel, onItemSelected
                    ) {
                        {
                            navController.navigateSafely(Screen.PlaylistDetail.createRoute(item.playlist.id))
                            onItemSelected()
                        }
                    }
                    val isSelected = selectedPlaylists.any { it.id == item.playlist.id }
                    val selectionIndex = getPlaylistSelectionIndex(item.playlist.id)
                    SearchResultPlaylistItem(
                        playlist = item.playlist,
                        playlistSongs = playlistSongs,
                        onPlayClick = onPlayClick,
                        onOpenClick = onOpenClick,
                        isSelected = isSelected,
                        selectionIndex = selectionIndex,
                        isSelectionMode = isPlaylistSelectionMode,
                        onLongPress = { onPlaylistLongPress(item.playlist) },
                        onSelectionToggle = { onPlaylistSelectionToggle(item.playlist) }
                    )
                }
            }
        }
    }
    val resultKey: (SearchResultItem, Int) -> String = { item, index ->
        when (item) {
            is SearchResultItem.SongItem -> "song_${item.song.id}"
            is SearchResultItem.OnlineTrackItem -> "online_${item.track.id}"
            is SearchResultItem.AlbumItem -> "album_${item.album.id}"
            is SearchResultItem.ArtistItem -> "artist_${item.artist.id}"
            is SearchResultItem.PlaylistItem -> "playlist_${item.playlist.id}_${index}"
        }
    }
    val resultType: (SearchResultItem) -> String = { item ->
        when (item) {
            is SearchResultItem.SongItem -> "search_song"
            is SearchResultItem.OnlineTrackItem -> "search_online"
            is SearchResultItem.AlbumItem -> "search_album"
            is SearchResultItem.ArtistItem -> "search_artist"
            is SearchResultItem.PlaylistItem -> "search_playlist"
        }
    }
    val onlineSongs = online.results?.songs.orEmpty()
    val suggestions = remember(online.suggestions, searchQuery) {
        online.suggestions.filterNot { it.equals(searchQuery.trim(), ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .clip(
                RoundedCornerShape(
                    topStart = 28.dp,
                    topEnd = 28.dp
                )
            ),
        contentPadding = PaddingValues(
            top = 4.dp,
            bottom = if (imePadding <= 8.dp) (MiniPlayerHeight + systemBarPaddingBottom) else imePadding
        )
    ) {
        if (suggestions.isNotEmpty() && (currentFilter == SearchFilterType.ALL || currentFilter == SearchFilterType.ONLINE)) {
            item(key = "suggestions", contentType = "suggestions") {
                SearchSuggestionRow(suggestions, onSuggestion, Modifier.padding(bottom = 16.dp))
            }
        }
        when (currentFilter) {
            SearchFilterType.ONLINE -> item(key = "online_results", contentType = "online_results") {
                val found = online.results
                when {
                    found == null && online.loading -> CenteredLoading()
                    found == null || found.isEmpty -> OnlineMessage(
                        text = stringResource(if (online.loading) R.string.online_searching else R.string.online_no_results)
                    )
                    onlineActions != null -> OnlineSearchResultsView(found, onlineActions)
                }
            }

            SearchFilterType.ALL -> {
                // The best match first, then each kind with its best few.
                val top = results.firstOrNull()
                if (top != null) {
                    item(key = "top_title", contentType = "section_title") {
                        SearchSectionTitle(stringResource(R.string.online_top_result))
                    }
                    item(key = "top_result", contentType = "top_result") {
                        val model = topResultModel(top)
                        SearchTopResultCard(
                            model = model,
                            onOpen = {
                                when (top) {
                                    is SearchResultItem.SongItem -> onSongResultClick(top.song)
                                    is SearchResultItem.ArtistItem -> {
                                        navController.navigateSafelyReplacing(
                                            route = Screen.ArtistDetail.createRoute(top.artist.id),
                                            patternToPop = Screen.ArtistDetail.route
                                        )
                                        onItemSelected()
                                    }
                                    is SearchResultItem.AlbumItem -> {
                                        navController.navigateSafelyReplacing(
                                            route = Screen.AlbumDetail.createRoute(top.album.id),
                                            patternToPop = Screen.AlbumDetail.route
                                        )
                                        onItemSelected()
                                    }
                                    is SearchResultItem.PlaylistItem -> {
                                        navController.navigateSafely(Screen.PlaylistDetail.createRoute(top.playlist.id))
                                        onItemSelected()
                                    }
                                    is SearchResultItem.OnlineTrackItem -> Unit
                                }
                            },
                            onPlay = {
                                when (top) {
                                    is SearchResultItem.SongItem -> onSongResultClick(top.song)
                                    is SearchResultItem.ArtistItem -> { playerViewModel.playArtist(top.artist); onItemSelected() }
                                    is SearchResultItem.AlbumItem -> { playerViewModel.playAlbum(top.album); onItemSelected() }
                                    is SearchResultItem.PlaylistItem -> {
                                        navController.navigateSafely(Screen.PlaylistDetail.createRoute(top.playlist.id))
                                        onItemSelected()
                                    }
                                    is SearchResultItem.OnlineTrackItem -> Unit
                                }
                            },
                            modifier = Modifier.padding(bottom = 20.dp)
                        )
                    }
                } else if (onlineSongs.isNotEmpty() && onlineActions != null) {
                    // Nothing in the library: YouTube Music's best song is the top result.
                    item(key = "top_title", contentType = "section_title") {
                        SearchSectionTitle(stringResource(R.string.online_top_result))
                    }
                    item(key = "top_result_online", contentType = "top_result") {
                        val song = onlineSongs.first()
                        val name = stringResource(R.string.search_on_youtube_music)
                        SearchTopResultCard(
                            model = TopResultModel(
                                title = song.title,
                                subtitle = stringResource(R.string.search_kind_song) + " · " + song.artist,
                                art = song.thumbnailUrl,
                                round = false
                            ),
                            onOpen = { onlineActions.playSongs(onlineSongs, 0, name) },
                            onPlay = { onlineActions.playSongs(onlineSongs, 0, name) },
                            modifier = Modifier.padding(bottom = 20.dp)
                        )
                    }
                }

                fun section(
                    kind: SearchFilterType,
                    titleRes: Int,
                    limit: Int,
                    pick: (SearchResultItem) -> Boolean,
                ) {
                    val all = results.filter { it !== top && pick(it) }
                    if (all.isEmpty()) return
                    item(key = "title_${kind.name}", contentType = "section_title") {
                        SearchSectionTitle(
                            title = stringResource(titleRes),
                            actionLabel = if (all.size > limit) stringResource(R.string.search_show_all, all.size + if (top != null && pick(top)) 1 else 0) else null,
                            onAction = { onShowFilter(kind) }
                        )
                    }
                    val shown = all.take(limit)
                    items(
                        count = shown.size,
                        key = { index -> resultKey(shown[index], index) },
                        contentType = { index -> resultType(shown[index]) }
                    ) { index -> renderResult(shown[index], index) }
                    item(key = "gap_${kind.name}", contentType = "gap") { Spacer(Modifier.height(12.dp)) }
                }

                section(SearchFilterType.SONGS, R.string.online_results_songs, 4) { it is SearchResultItem.SongItem }

                if (onlineActions != null && (onlineSongs.isNotEmpty() || (online.loading && online.results == null))) {
                    item(key = "title_online", contentType = "section_title") {
                        SearchSectionTitle(
                            title = stringResource(R.string.search_on_youtube_music),
                            actionLabel = if (online.results != null) stringResource(R.string.search_more_online) else null,
                            onAction = { onShowFilter(SearchFilterType.ONLINE) }
                        )
                    }
                    if (onlineSongs.isEmpty()) {
                        item(key = "online_loading", contentType = "loading") { CenteredLoading() }
                    } else {
                        // The song already shown as top result is not repeated.
                        val skip = if (top == null) 1 else 0
                        val shown = onlineSongs.drop(skip).take(5)
                        items(shown.size, key = { "yt_${shown[it].key}" }, contentType = { "online_song" }) { index ->
                            val name = stringResource(R.string.search_on_youtube_music)
                            OnlineSongRow(
                                song = shown[index],
                                onClick = { onlineActions.playSongs(onlineSongs, index + skip, name) },
                                actions = onlineActions,
                                modifier = Modifier.padding(horizontal = SearchGutter - 4.dp)
                            )
                        }
                    }
                    item(key = "gap_online", contentType = "gap") { Spacer(Modifier.height(16.dp)) }
                }

                section(SearchFilterType.ARTISTS, R.string.online_results_artists, 3) { it is SearchResultItem.ArtistItem }
                section(SearchFilterType.ALBUMS, R.string.online_results_albums, 3) { it is SearchResultItem.AlbumItem }
                section(SearchFilterType.PLAYLISTS, R.string.online_results_playlists, 3) { it is SearchResultItem.PlaylistItem }
            }

            else -> items(
                count = results.size,
                key = { index -> resultKey(results[index], index) },
                contentType = { index -> resultType(results[index]) }
            ) { index -> renderResult(results[index], index) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultAlbumItem(
    album: Album,
    onOpenClick: () -> Unit,
    onPlayClick: () -> Unit,
    isSelected: Boolean = false,
    selectionIndex: Int? = null,
    isSelectionMode: Boolean = false,
    onLongPress: () -> Unit = {},
    onSelectionToggle: () -> Unit = {}
) {
    val itemShape = remember {
        AbsoluteSmoothCornerShape(
            cornerRadiusTL = 26.dp,
            smoothnessAsPercentTR = 60,
            cornerRadiusTR = 26.dp,
            smoothnessAsPercentBR = 60,
            cornerRadiusBR = 26.dp,
            smoothnessAsPercentBL = 60,
            cornerRadiusBL = 26.dp,
            smoothnessAsPercentTL = 60
        )
    }

    val selectionScale by animateFloatAsState(
        targetValue = if (isSelected) 0.98f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "albumSelectionScale"
    )
    val selectionBorderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = 200),
        label = "albumSelectionBorder"
    )

    Card(
        shape = itemShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .scale(selectionScale)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = selectionBorderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = itemShape
                    )
                } else {
                    Modifier
                }
            )
            .clip(itemShape)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onSelectionToggle()
                    } else {
                        onOpenClick()
                    }
                },
                onLongClick = onLongPress
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmartImage(
                    model = album.albumArtUriString,
                    contentDescription = "Album Art: ${album.title}",
                    targetSize = SmartImageListTargetSize,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(itemShape)
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = album.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledIconButton(
                    onClick = onPlayClick,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f),
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.common_play_album), modifier = Modifier.size(24.dp))
                }
            }
            if (isSelectionMode && isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = selectionIndex?.toString() ?: "✓",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultArtistItem(
    artist: Artist,
    onOpenClick: () -> Unit,
    onPlayClick: () -> Unit
) {
    val itemShape = remember {
        AbsoluteSmoothCornerShape(
            cornerRadiusTL = 26.dp,
            smoothnessAsPercentTR = 60,
            cornerRadiusTR = 26.dp,
            smoothnessAsPercentBR = 60,
            cornerRadiusBR = 26.dp,
            smoothnessAsPercentBL = 60,
            cornerRadiusBL = 26.dp,
            smoothnessAsPercentTL = 60
        )
    }

    Card(
        onClick = onOpenClick,
        shape = itemShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!artist.effectiveImageUrl.isNullOrBlank()) {
                SmartImage(
                    model = artist.effectiveImageUrl,
                    contentDescription = "Artist: ${artist.name}",
                    targetSize = SmartImageListTargetSize,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.rounded_artist_24),
                    contentDescription = "Artist",
                    modifier = Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                        .padding(12.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatSongCount(artist.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledIconButton(
                onClick = onPlayClick,
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.8f),
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Artist", modifier = Modifier.size(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultPlaylistItem(
    playlist: Playlist,
    playlistSongs: List<Song>,
    onOpenClick: () -> Unit,
    onPlayClick: () -> Unit,
    isSelected: Boolean = false,
    selectionIndex: Int? = null,
    isSelectionMode: Boolean = false,
    onLongPress: () -> Unit = {},
    onSelectionToggle: () -> Unit = {}
) {
    val itemShape = remember {
        AbsoluteSmoothCornerShape(
            cornerRadiusTL = 26.dp,
            smoothnessAsPercentTR = 60,
            cornerRadiusTR = 26.dp,
            smoothnessAsPercentBR = 60,
            cornerRadiusBR = 26.dp,
            smoothnessAsPercentBL = 60,
            cornerRadiusBL = 26.dp,
            smoothnessAsPercentTL = 60
        )
    }

    val selectionScale by animateFloatAsState(
        targetValue = if (isSelected) 0.98f else 1f,
        animationSpec = tween(durationMillis = 200),
        label = "playlistSelectionScale"
    )
    val selectionBorderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = 200),
        label = "playlistSelectionBorder"
    )

    Card(
        shape = itemShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .scale(selectionScale)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = selectionBorderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = itemShape
                    )
                } else {
                    Modifier
                }
            )
            .clip(itemShape)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onSelectionToggle()
                    } else {
                        onOpenClick()
                    }
                },
                onLongClick = onLongPress
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistCover(
                    playlist = playlist,
                    playlistSongs = playlistSongs,
                    size = 56.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatSongCount(playlist.songIds.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledIconButton(
                    onClick = onPlayClick,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Playlist", modifier = Modifier.size(24.dp))
                }
            }
            if (isSelectionMode && isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = selectionIndex?.toString() ?: "✓",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SearchFilterChip(
    filterType: SearchFilterType,
    currentFilter: SearchFilterType,
    playerViewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val selected = filterType == currentFilter

    val labelText = when (filterType) {
        SearchFilterType.ALL -> stringResource(R.string.common_all)
        SearchFilterType.SONGS -> stringResource(R.string.library_tab_songs)
        SearchFilterType.ALBUMS -> stringResource(R.string.library_tab_albums)
        SearchFilterType.ARTISTS -> stringResource(R.string.library_tab_artists)
        SearchFilterType.PLAYLISTS -> stringResource(R.string.library_tab_playlists)
        SearchFilterType.ONLINE -> "Online 🌐"
    }

    FilterChip(
        selected = selected,
        onClick = { playerViewModel.updateSearchFilter(filterType) },
        label = { Text(labelText) },

        modifier = modifier,
        shape = CircleShape,
        border = BorderStroke(
            width = 0.dp,
            color = Color.Transparent
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor =  MaterialTheme.colorScheme.secondaryContainer,
            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
         leadingIcon = if (selected) {
             {
                 Icon(
                     painter = painterResource(R.drawable.rounded_check_circle_24),
                     contentDescription = "Selected",
                     tint = MaterialTheme.colorScheme.onPrimary,
                     modifier = Modifier.size(FilterChipDefaults.IconSize)
                 )
             }
         } else {
             null
         }
    )
}

/** Chiave normalizzata usata per abbinare risultati online, coda download e libreria. */
private fun searchTrackKey(title: String, artist: String): String =
    "${normalizeSearchKey(title)}|${normalizeSearchKey(artist)}"

private fun normalizeSearchKey(value: String): String =
    value.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

/**
 * Foglio "Scarica" della barra di ricerca: download immediato della migliore
 * corrispondenza oppure scelta esplicita tra i risultati già validati (mai anteprime).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchQueryDownloadSheet(
    query: String,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit,
    onDownloadBestMatch: () -> Unit,
    onDownloadCandidate: (DownloadCandidate) -> Unit,
    onOpenDownloadHub: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var candidates by remember(query) { mutableStateOf<List<DownloadCandidate>>(emptyList()) }
    var isLoadingCandidates by remember(query) { mutableStateOf(true) }

    LaunchedEffect(query) {
        isLoadingCandidates = true
        candidates = playerViewModel.loadDownloadCandidates(query)
        isLoadingCandidates = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 28.dp)
        ) {
            Text(
                text = stringResource(R.string.search_download_sheet_title, query),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onDownloadBestMatch,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.search_download_action) + " • " +
                        stringResource(R.string.search_download_best_match),
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isLoadingCandidates) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (candidates.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.search_download_choose),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                candidates.forEach { candidate ->
                    DownloadCandidateRow(
                        candidate = candidate,
                        onClick = { onDownloadCandidate(candidate) }
                    )
                }
            }

            TextButton(
                onClick = onOpenDownloadHub,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(stringResource(R.string.downloads_open_hub))
            }
        }
    }
}

@Composable
private fun DownloadCandidateRow(
    candidate: DownloadCandidate,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            SmartImage(
                model = candidate.track.albumCoverUrl,
                contentDescription = candidate.track.title,
                targetSize = SmartImageListTargetSize,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${candidate.track.artistName} • ${candidate.source}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.Download,
            contentDescription = stringResource(R.string.search_download_action),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}
