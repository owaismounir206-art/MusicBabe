package com.theveloper.pixelplay.presentation.screens.online

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.online.OnlineCollectionItem
import com.theveloper.pixelplay.data.online.OnlineCollectionKind
import com.theveloper.pixelplay.data.online.OnlineCollectionPage
import com.theveloper.pixelplay.data.online.OnlineMusicRepository
import com.theveloper.pixelplay.data.online.OnlineShelf
import com.theveloper.pixelplay.data.online.OnlineSongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OnlineHomeState(
    val loading: Boolean = true,
    val quickPicks: List<OnlineSongItem> = emptyList(),
    val shelves: List<OnlineShelf> = emptyList(),
    val failed: Boolean = false,
    /** Songs from the library played last, to pick up where you left off. */
    val recent: List<com.theveloper.pixelplay.data.model.Song> = emptyList(),
)

@HiltViewModel
class OnlineViewModel @Inject constructor(
    private val repository: OnlineMusicRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
) : ViewModel() {
    private val newFromArtistsTitle = context.getString(com.theveloper.pixelplay.R.string.online_new_from_artists)

    private val _home = MutableStateFlow(OnlineHomeState())
    val home: StateFlow<OnlineHomeState> = _home.asStateFlow()

    init {
        refresh()
    }

    /** Loads every shelf in parallel; each one appears as soon as it is ready. */
    fun refresh() {
        viewModelScope.launch {
            // Keep what is on screen while it reloads: no blank page on refresh.
            _home.update { it.copy(loading = true, failed = false) }
            val seeds = repository.seeds()
            _home.update { it.copy(recent = (seeds.recent + seeds.top).distinctBy { song -> song.id }.take(12)) }
            val picks = async { repository.quickPicks(seeds) }
            val videos = async { repository.musicVideos(seeds) }
            val ytHome = async { repository.youTubeMusicHome() }
            val artists = async { repository.artistShelves(seeds) }
            val covers = async { repository.coversAndRemixes(seeds) }
            val fresh = async { repository.newFromArtists(seeds, newFromArtistsTitle) }

            val newPicks = picks.await()
            _home.update { it.copy(quickPicks = newPicks.ifEmpty { it.quickPicks }) }
            val personal = listOfNotNull(fresh.await(), videos.await()) + artists.await() + listOfNotNull(covers.await())
            if (personal.isNotEmpty() || _home.value.shelves.isEmpty()) _home.update { it.copy(shelves = personal) }
            val youtube = ytHome.await()
            _home.update {
                val shelves = interleaveShelves(personal, youtube).ifEmpty { it.shelves }
                it.copy(
                    loading = false,
                    shelves = shelves,
                    failed = it.quickPicks.isEmpty() && shelves.isEmpty()
                )
            }
        }
    }

    /** Personal shelves first and then every other one, so the page alternates sources. */
    private fun interleaveShelves(personal: List<OnlineShelf>, youtube: List<OnlineShelf>): List<OnlineShelf> {
        val out = mutableListOf<OnlineShelf>()
        val p = personal.iterator()
        youtube.forEachIndexed { index, shelf ->
            out += shelf
            if (index % 2 == 0 && p.hasNext()) out += p.next()
        }
        p.forEachRemaining { out += it }
        return out.distinctBy { it.id }
    }
}

@Immutable
data class OnlineCollectionState(
    val loading: Boolean = true,
    val page: OnlineCollectionPage? = null,
    val failed: Boolean = false,
)

@HiltViewModel
class OnlineCollectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: OnlineMusicRepository,
) : ViewModel() {

    val item: OnlineCollectionItem = OnlineCollectionItem(
        kind = runCatching { OnlineCollectionKind.valueOf(savedStateHandle.get<String>("kind").orEmpty()) }
            .getOrDefault(OnlineCollectionKind.PLAYLIST),
        title = savedStateHandle.get<String>("title").orEmpty(),
        subtitle = savedStateHandle.get<String>("subtitle").orEmpty(),
        thumbnailUrl = savedStateHandle.get<String>("thumb")?.takeIf { it.isNotBlank() },
        browseId = savedStateHandle.get<String>("browseId")?.takeIf { it.isNotBlank() },
        url = savedStateHandle.get<String>("url")?.takeIf { it.isNotBlank() },
    )

    private val _state = MutableStateFlow(OnlineCollectionState())
    val state: StateFlow<OnlineCollectionState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = OnlineCollectionState(loading = true)
            val page = runCatching { repository.open(item) }.getOrNull()
            _state.value = OnlineCollectionState(
                loading = false,
                page = page,
                failed = page == null || (page.songs.isEmpty() && page.shelves.isEmpty())
            )
        }
    }
}
