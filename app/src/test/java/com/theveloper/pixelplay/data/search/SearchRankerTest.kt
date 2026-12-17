package com.theveloper.pixelplay.data.search

import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.data.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchRankerTest {

    @Test
    fun `accents, case and punctuation are ignored`() {
        assertEquals("perche", SearchRanker.fold("Perché?"))
        assertEquals("beyonce halo", SearchRanker.fold("BEYONCÉ — Halo"))
        assertEquals("strasse", SearchRanker.fold("Straße"))
        assertEquals(SearchRanker.EXACT, SearchRanker.score("perche", "Perché"))
    }

    @Test
    fun `a name equal to the query beats one that starts with it, which beats the rest`() {
        val exact = SearchRanker.score("halo", "Halo")
        val prefix = SearchRanker.score("halo", "Halo (Live)")
        val word = SearchRanker.score("halo", "Bright Halo")
        val inside = SearchRanker.score("halo", "Shalom")
        assertTrue(exact > prefix, "$exact > $prefix")
        assertTrue(prefix > word, "$prefix > $word")
        assertTrue(word > inside, "$word > $inside")
        assertTrue(inside > 0)
        assertEquals(0, SearchRanker.score("halo", "Yesterday"))
    }

    @Test
    fun `words can be split between title and artist, in any order`() {
        val score = SearchRanker.score("queen bohemian", "Bohemian Rhapsody", "Queen")
        assertTrue(score >= SearchRanker.MIN_FUZZY, "score $score")
        assertEquals(0, SearchRanker.score("queen bohemian", "Bohemian Rhapsody", "ABBA"))
    }

    @Test
    fun `small typos are forgiven, short words must be right`() {
        assertTrue(SearchRanker.score("bohemain rapsody", "Bohemian Rhapsody", "Queen") >= SearchRanker.MIN_FUZZY)
        assertTrue(SearchRanker.score("despasito", "Despacito", "Luis Fonsi") >= SearchRanker.MIN_FUZZY)
        // A word still being typed, with a typo.
        assertTrue(SearchRanker.score("rhapsdy", "Bohemian Rhapsody") > 0)
        // Three letters: no typo allowed, or everything would match.
        assertEquals(0, SearchRanker.score("abc", "Abd"))
    }

    @Test
    fun `the examples given in the changelog work`() {
        assertTrue(SearchRanker.score("beyonse", "Beyoncé") >= SearchRanker.MIN_FUZZY)
        assertTrue(SearchRanker.score("qeen", "Queen") >= SearchRanker.MIN_FUZZY)
        assertEquals(SearchRanker.EXACT, SearchRanker.score("citta", "Città"))
    }

    @Test
    fun `edit distance counts swapped letters as one edit and stops early`() {
        assertEquals(1, SearchRanker.editDistance("bohemain", "bohemian", 2))
        assertEquals(1, SearchRanker.editDistance("rapsody", "rhapsody", 2))
        assertEquals(3, SearchRanker.editDistance("abcdef", "uvwxyz", 2))
    }

    private fun song(id: String, title: String, artist: String, album: String = "Album") = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = id.hashCode().toLong(),
        album = album,
        albumId = album.hashCode().toLong(),
        path = "/music/$id.mp3",
        contentUriString = "content://media/$id",
        albumArtUriString = null,
        duration = 200_000L,
        mimeType = "audio/mpeg",
        bitrate = null,
        sampleRate = null,
    )

    private fun names(items: List<SearchResultItem>) = items.map {
        when (it) {
            is SearchResultItem.SongItem -> "song:${it.song.title}"
            is SearchResultItem.ArtistItem -> "artist:${it.artist.name}"
            is SearchResultItem.AlbumItem -> "album:${it.album.title}"
            is SearchResultItem.PlaylistItem -> "playlist:${it.playlist.name}"
            is SearchResultItem.OnlineTrackItem -> "online:${it.track.title}"
        }
    }

    @Test
    fun `the artist named like the query is the top result, its songs follow`() {
        val songs = listOf(
            song("1", "A Night in Queens", "Someone"),
            song("2", "Bohemian Rhapsody", "Queen"),
            song("3", "Queen of the Night", "Whitney"),
        )
        val queen = Artist(id = 7, name = "Queen", songCount = 40)
        val found = songs.map { SearchResultItem.SongItem(it) } + SearchResultItem.ArtistItem(queen)

        val ranked = names(SearchResultsRanker.rank("queen", SearchFilterType.ALL, found, library = null))

        assertEquals("artist:Queen", ranked.first())
        // "Queen of the Night" starts with the query; "Bohemian Rhapsody" is by Queen.
        assertTrue(ranked.indexOf("song:Queen of the Night") < ranked.indexOf("song:Bohemian Rhapsody"), ranked.toString())
        assertTrue(ranked.indexOf("song:Bohemian Rhapsody") < ranked.indexOf("song:A Night in Queens"), ranked.toString())
    }

    @Test
    fun `the library scan finds what the database search misses`() {
        val library = SearchResultsRanker.LibraryIndex(
            songs = listOf(
                song("1", "Perché", "Mina"),
                song("2", "Bohemian Rhapsody", "Queen", album = "A Night at the Opera"),
                song("3", "Yesterday", "The Beatles"),
            ),
            albums = listOf(Album(id = 5, title = "A Night at the Opera", artist = "Queen", year = 1975, dateAdded = 0, albumArtUriString = null, songCount = 12)),
            artists = listOf(Artist(id = 9, name = "Mina", songCount = 3)),
        )

        // No accent typed, nothing from the database: the scan finds it.
        assertEquals(listOf("song:Perché"), names(SearchResultsRanker.rank("perche", SearchFilterType.ALL, emptyList(), library)))
        // A typo.
        assertEquals("song:Bohemian Rhapsody", names(SearchResultsRanker.rank("bohemain", SearchFilterType.SONGS, emptyList(), library)).first())
        // The album name finds the album first, then its song.
        assertEquals(
            listOf("album:A Night at the Opera", "song:Bohemian Rhapsody"),
            names(SearchResultsRanker.rank("night at the opera", SearchFilterType.ALL, emptyList(), library))
        )
        // The filter keeps out the other kinds.
        assertEquals(listOf("artist:Mina"), names(SearchResultsRanker.rank("mina", SearchFilterType.ARTISTS, emptyList(), library)))
    }

    @Test
    fun `songs played more go first among equal matches`() {
        val a = song("a", "Halo", "Beyoncé")
        val b = song("b", "Halo", "Depeche Mode")
        val ranked = SearchResultsRanker.rank(
            "halo", SearchFilterType.SONGS,
            listOf(SearchResultItem.SongItem(a), SearchResultItem.SongItem(b)),
            library = null,
            plays = mapOf("b" to 30),
        )
        assertEquals(listOf("b", "a"), ranked.map { (it as SearchResultItem.SongItem).song.id })
    }
}
