package com.theveloper.pixelplay.presentation.screens.online

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.theveloper.pixelplay.data.ai.GeminiQuick
import com.theveloper.pixelplay.data.online.OnlineMusicRepository
import com.theveloper.pixelplay.data.online.OnlineSearchResults
import com.theveloper.pixelplay.data.stats.GuestMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OnlineSearchState(
    val query: String = "",
    val loading: Boolean = false,
    val results: OnlineSearchResults? = null,
    val suggestions: List<String> = emptyList(),
)

/**
 * The YouTube Music half of the Search tab: suggestions while typing, then songs, videos,
 * artists, albums and playlists. It runs next to the library search, so one query finds both.
 */
@HiltViewModel
class OnlineSearchViewModel @Inject constructor(
    private val repository: OnlineMusicRepository,
    @ApplicationContext context: Context,
    val gemini: GeminiQuick,
) : ViewModel() {
    private val historyPrefs = context.getSharedPreferences("online_search_history", Context.MODE_PRIVATE)
    private val _recentSearches = MutableStateFlow(loadHistory())

    /** The last searches, newest first. */
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _search = MutableStateFlow(OnlineSearchState())
    val search: StateFlow<OnlineSearchState> = _search.asStateFlow()

    private var searchJob: Job? = null

    private fun loadHistory(): List<String> =
        historyPrefs.getString("items", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** Keeps a query in the history: called when it is submitted or one of its results is opened. */
    fun remember(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank() || GuestMode.enabled) return
        val list = (listOf(trimmed) + _recentSearches.value.filterNot { it.equals(trimmed, true) }).take(12)
        _recentSearches.value = list
        historyPrefs.edit().putString("items", list.joinToString("\n")).apply()
    }

    fun forget(query: String) {
        val list = _recentSearches.value.filterNot { it.equals(query, true) }
        _recentSearches.value = list
        historyPrefs.edit().putString("items", list.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        historyPrefs.edit().remove("items").apply()
    }

    /** Typing: suggestions after a short pause, the full search after a longer one. */
    fun onQueryChange(query: String) {
        if (query == _search.value.query) return
        _search.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _search.value = OnlineSearchState()
            return
        }
        searchJob = viewModelScope.launch {
            delay(200)
            val suggestions = runCatching { repository.searchSuggestions(query.trim()) }.getOrDefault(emptyList())
            // runCatching also catches the cancellation of a newer keystroke: stop here then.
            ensureActive()
            _search.update { if (it.query == query) it.copy(suggestions = suggestions) else it }
            delay(400)
            runSearch(query)
        }
    }

    /** The keyboard's search key, a suggestion or a recent search: searches at once. */
    fun submit(query: String = _search.value.query) {
        if (query.isBlank()) return
        remember(query)
        _search.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(query) }
    }

    fun clear() {
        searchJob?.cancel()
        _search.value = OnlineSearchState()
    }

    private suspend fun runSearch(query: String) {
        _search.update { it.copy(loading = true) }
        // A lyric line in quotes: Gemini names the song, then it is searched.
        val trimmed = query.trim()
        val lyricLine = trimmed.removeSurrounding("\"")
            .takeIf { trimmed.length > 8 && trimmed.startsWith("\"") && trimmed.endsWith("\"") }
        val effective = lyricLine?.let { line ->
            if (!gemini.hasKey()) null
            else gemini.ask("Which song contains the lyric \"$line\"? Answer only as: Artist - Title. If unsure, answer: UNKNOWN")
                .getOrNull()?.lines()?.firstOrNull()?.trim()?.takeUnless { it.contains("UNKNOWN", true) }
        } ?: trimmed
        val results = runCatching { repository.search(effective) }.getOrNull()
        // A newer search took over: leave the state to it instead of showing "nothing found".
        currentCoroutineContext().ensureActive()
        _search.update { if (it.query == query) it.copy(loading = false, results = results) else it }
    }
}
