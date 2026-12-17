package com.theveloper.pixelplay.data.preferences

import com.google.common.truth.Truth.assertThat
import com.theveloper.pixelplay.data.model.Song
import org.junit.jupiter.api.Test

class HiddenSongsFilterTest {

    private fun song(id: String) = Song.emptySong().copy(id = id, title = "Song $id")

    private val songs = listOf(song("1"), song("2"), song("3"), song("4"))

    @Test
    fun `hidden songs are left out`() {
        val result = HiddenSongsRepository.filterPlayable(songs, hidden = setOf("2", "4"))
        assertThat(result.map { it.id }).containsExactly("1", "3").inOrder()
    }

    @Test
    fun `the tapped song plays even when it is hidden`() {
        val result = HiddenSongsRepository.filterPlayable(songs, hidden = setOf("2", "4"), keepId = "2")
        assertThat(result.map { it.id }).containsExactly("1", "2", "3").inOrder()
    }

    @Test
    fun `nothing hidden keeps the very same list`() {
        assertThat(HiddenSongsRepository.filterPlayable(songs, hidden = emptySet())).isSameInstanceAs(songs)
    }

    @Test
    fun `a list made only of hidden songs still plays`() {
        val result = HiddenSongsRepository.filterPlayable(songs, hidden = setOf("1", "2", "3", "4"))
        assertThat(result).isEqualTo(songs)
    }
}
