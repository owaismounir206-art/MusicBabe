package com.theveloper.pixelplay.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.di.AppScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Songs the user hid from the library. A hidden song stays in the lists (dimmed), plays when it is
 * tapped, and is never picked on its own: shuffle, mixes, radio and recommendations leave it out,
 * and an album or playlist played from the start skips it.
 */
@Singleton
class HiddenSongsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @AppScope scope: CoroutineScope,
) {
    val hiddenIds: StateFlow<Set<String>> = dataStore.data
        .map { it[HIDDEN_SONG_IDS] ?: emptySet() }
        .catch { emit(emptySet()) }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    fun isHidden(songId: String): Boolean = songId in hiddenIds.value

    suspend fun setHidden(songId: String, hidden: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[HIDDEN_SONG_IDS] ?: emptySet()
            prefs[HIDDEN_SONG_IDS] = if (hidden) current + songId else current - songId
        }
    }

    /** [songs] without the hidden ones, keeping [keepId] (the song the user tapped). */
    fun filterPlayable(songs: List<Song>, keepId: String? = null): List<Song> =
        filterPlayable(songs, hiddenIds.value, keepId)

    companion object {
        private val HIDDEN_SONG_IDS = stringSetPreferencesKey("hidden_song_ids")

        /**
         * [songs] without those in [hidden], keeping [keepId]. When every song is hidden the list is
         * returned as it is, so playing a list made only of hidden songs still plays something.
         */
        fun filterPlayable(songs: List<Song>, hidden: Set<String>, keepId: String? = null): List<Song> {
            if (hidden.isEmpty() || songs.isEmpty()) return songs
            val kept = songs.filter { it.id == keepId || it.id !in hidden }
            return kept.ifEmpty { songs }
        }
    }
}
