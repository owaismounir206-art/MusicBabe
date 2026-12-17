package com.theveloper.pixelplay.presentation.viewmodel

import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchHistoryItem
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.data.repository.MusicRepository
import com.theveloper.pixelplay.data.repository.OnlineSearchRepository
import com.theveloper.pixelplay.data.database.EngagementDao
import com.theveloper.pixelplay.data.search.SearchResultsRanker
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.FlowPreview

/**
 * Manages search state and operations.
 * Extracted from PlayerViewModel to improve modularity.
 *
 * Responsibilities:
 * - Search query execution (local and online via Deezer)
 * - Search filter management
 * - Search history CRUD operations
 */
@Singleton
class SearchStateHolder @Inject constructor(
    private val musicRepository: MusicRepository,
    private val onlineSearchRepository: OnlineSearchRepository,
    private val libraryStateHolder: LibraryStateHolder,
    private val engagementDao: EngagementDao,
) {
    private companion object {
        const val SEARCH_DEBOUNCE_MS = 220L
        const val PLAYS_CACHE_MS = 120_000L
    }

    @Volatile private var libraryIndex: SearchResultsRanker.LibraryIndex? = null
    @Volatile private var playsCache: Map<String, Int> = emptyMap()
    @Volatile private var playsCacheAt = 0L

    /** The library folded for the ranker, rebuilt only when the library changes. */
    private fun currentLibraryIndex(): SearchResultsRanker.LibraryIndex? {
        val songs = libraryStateHolder.allSongs.value
        val albums = libraryStateHolder.albums.value
        val artists = libraryStateHolder.artists.value
        if (songs.isEmpty() && albums.isEmpty() && artists.isEmpty()) return null
        libraryIndex?.let { index ->
            if (index.songs === songs && index.albums === albums && index.artists === artists) return index
        }
        return SearchResultsRanker.LibraryIndex(songs, albums, artists).also { libraryIndex = it }
    }

    private suspend fun playCounts(): Map<String, Int> {
        val now = System.currentTimeMillis()
        if (now - playsCacheAt < PLAYS_CACHE_MS) return playsCache
        val counts = runCatching {
            withContext(Dispatchers.IO) { engagementDao.getAllEngagements() }
                .associate { it.songId to it.playCount }
        }.getOrElse { playsCache }
        playsCache = counts
        playsCacheAt = now
        return counts
    }

    private data class SearchRequest(
        val query: String,
        val requestId: Long,
    )

    // Search State
    private val _searchResults = MutableStateFlow<ImmutableList<SearchResultItem>>(persistentListOf())
    val searchResults = _searchResults.asStateFlow()

    private val _selectedSearchFilter = MutableStateFlow(SearchFilterType.ALL)
    val selectedSearchFilter = _selectedSearchFilter.asStateFlow()

    private val _isSearchingOnline = MutableStateFlow(false)
    val isSearchingOnline = _isSearchingOnline.asStateFlow()

    private val _searchHistory = MutableStateFlow<ImmutableList<SearchHistoryItem>>(persistentListOf())
    val searchHistory = _searchHistory.asStateFlow()

    private val searchRequests = MutableSharedFlow<SearchRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private val latestSearchRequestId = AtomicLong(0L)
    private var lastSearchedQuery: String = ""

    private var scope: CoroutineScope? = null
    private var searchJob: Job? = null

    /**
     * Initialize with ViewModel scope.
     */
    fun initialize(scope: CoroutineScope) {
        this.scope = scope
        observeSearchRequests()
    }

    @OptIn(FlowPreview::class)
    private fun observeSearchRequests() {
        searchJob?.cancel()
        searchJob = scope?.launch {
            searchRequests
                .debounce(SEARCH_DEBOUNCE_MS)
                .collectLatest { request ->
                    val normalizedQuery = request.query
                    lastSearchedQuery = normalizedQuery

                    if (normalizedQuery.isBlank()) {
                        if (_searchResults.value.isNotEmpty()) {
                            _searchResults.value = persistentListOf()
                        }
                        _isSearchingOnline.value = false
                        return@collectLatest
                    }

                    try {
                        val currentFilter = _selectedSearchFilter.value
                        if (currentFilter == SearchFilterType.ONLINE) {
                            _isSearchingOnline.value = true
                            val result = withContext(Dispatchers.IO) {
                                onlineSearchRepository.searchOnlineTracks(normalizedQuery)
                            }
                            _isSearchingOnline.value = false

                            if (request.requestId != latestSearchRequestId.get()) {
                                return@collectLatest
                            }

                            result.onSuccess { tracks ->
                                val items = tracks.map { SearchResultItem.OnlineTrackItem(it) }.toImmutableList()
                                _searchResults.value = items
                            }.onFailure { e ->
                                Timber.e(e, "Error searching online tracks")
                                _searchResults.value = persistentListOf()
                            }
                        } else {
                            _isSearchingOnline.value = false
                            val plays = playCounts()
                            musicRepository.searchAll(normalizedQuery, currentFilter).collect { resultsList ->
                                // Best match first (the top result), the library scanned for what
                                // the database misses: accents, typos, album names.
                                val sortedResults = withContext(Dispatchers.Default) {
                                    SearchResultsRanker.rank(
                                        query = normalizedQuery,
                                        filter = currentFilter,
                                        found = resultsList,
                                        library = currentLibraryIndex(),
                                        plays = plays,
                                    )
                                }

                                if (request.requestId != latestSearchRequestId.get()) {
                                    return@collect
                                }

                                val immutableResults = sortedResults.toImmutableList()
                                if (_searchResults.value != immutableResults) {
                                    _searchResults.value = immutableResults
                                }
                            }
                        }
                    } catch (_: CancellationException) {
                        // Superseded by a newer query; ignore.
                    } catch (e: Exception) {
                        _isSearchingOnline.value = false
                        if (request.requestId == latestSearchRequestId.get()) {
                            Timber.e(e, "Error performing search for query: $normalizedQuery")
                            _searchResults.value = persistentListOf()
                        }
                    }
                }
        }
    }

    fun updateSearchFilter(filterType: SearchFilterType) {
        val changed = _selectedSearchFilter.value != filterType
        _selectedSearchFilter.value = filterType
        if (changed && lastSearchedQuery.isNotBlank()) {
            performSearch(lastSearchedQuery)
        }
    }


    fun loadSearchHistory(limit: Int = 15) {
        scope?.launch {
            try {
                val history = withContext(Dispatchers.IO) {
                    musicRepository.getRecentSearchHistory(limit)
                }
                _searchHistory.value = history.toImmutableList()
            } catch (e: Exception) {
                Timber.e(e, "Error loading search history")
            }
        }
    }

    fun onSearchQuerySubmitted(query: String) {
        scope?.launch {
            if (query.isNotBlank()) {
                try {
                    withContext(Dispatchers.IO) {
                        musicRepository.addSearchHistoryItem(query)
                    }
                    loadSearchHistory()
                } catch (e: Exception) {
                    Timber.e(e, "Error adding search history item")
                }
            }
        }
    }

    fun performSearch(query: String) {
        val normalizedQuery = query.trim()

        val requestId = latestSearchRequestId.incrementAndGet()

        if (normalizedQuery.isBlank()) {
            if (_searchResults.value.isNotEmpty()) {
                _searchResults.value = persistentListOf()
            }
        }

        searchRequests.tryEmit(SearchRequest(normalizedQuery, requestId))
    }

    fun deleteSearchHistoryItem(query: String) {
        scope?.launch {
            try {
                withContext(Dispatchers.IO) {
                    musicRepository.deleteSearchHistoryItemByQuery(query)
                }
                loadSearchHistory()
            } catch (e: Exception) {
                Timber.e(e, "Error deleting search history item")
            }
        }
    }

    fun clearSearchHistory() {
        scope?.launch {
            try {
                withContext(Dispatchers.IO) {
                    musicRepository.clearSearchHistory()
                }
                _searchHistory.value = persistentListOf()
            } catch (e: Exception) {
                Timber.e(e, "Error clearing search history")
            }
        }
    }

    fun onCleared() {
        searchJob?.cancel()
        scope = null
    }
}
