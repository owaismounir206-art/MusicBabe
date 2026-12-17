package com.theveloper.pixelplay.data.search

import com.theveloper.pixelplay.data.model.Album
import com.theveloper.pixelplay.data.model.Artist
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.SearchResultItem
import com.theveloper.pixelplay.data.model.Song
import kotlin.math.ln

/**
 * Orders the search results by how well they match, best first, and adds what the database
 * search cannot find: names with accents typed without them, typos, songs found by their album.
 *
 * The first item of the list is the top result; the screen groups the rest by kind and keeps
 * this order inside each group.
 */
object SearchResultsRanker {

    private const val MAX_EXTRA_SONGS = 200
    private const val MAX_EXTRA_ALBUMS = 50
    private const val MAX_EXTRA_ARTISTS = 50
    private const val MAX_PLAY_BOOST = 6

    /** The library folded once, so that each keystroke only compares. */
    class LibraryIndex(
        val songs: List<Song>,
        val albums: List<Album>,
        val artists: List<Artist>,
    ) {
        internal val songFields: List<SongFields> = songs.map { song ->
            SongFields(
                song = song,
                title = SearchRanker.Field(song.title),
                others = listOf(
                    SearchRanker.Field(song.displayArtist),
                    SearchRanker.Field(song.album),
                )
            )
        }
        internal val albumFields: List<Pair<Album, List<SearchRanker.Field>>> = albums.map { album ->
            album to listOf(SearchRanker.Field(album.title), SearchRanker.Field(album.albumArtist ?: album.artist))
        }
        internal val artistFields: List<Pair<Artist, SearchRanker.Field>> = artists.map { artist ->
            artist to SearchRanker.Field(artist.name)
        }
    }

    internal class SongFields(val song: Song, val title: SearchRanker.Field, val others: List<SearchRanker.Field>)

    private class Scored(val item: SearchResultItem, val score: Int, val plays: Int)

    /**
     * @param found what the database search returned for [query] and [filter].
     * @param library the whole library, to find what the database search misses; null skips it.
     * @param plays how many times each song id was played, to break ties.
     */
    fun rank(
        query: String,
        filter: SearchFilterType,
        found: List<SearchResultItem>,
        library: LibraryIndex?,
        plays: Map<String, Int> = emptyMap(),
    ): List<SearchResultItem> {
        val q = SearchRanker.Query(query)
        if (q.isEmpty) return found

        val scored = ArrayList<Scored>(found.size + 32)
        val seenSongs = HashSet<String>()
        val seenAlbums = HashSet<Long>()
        val seenArtists = HashSet<Long>()
        val seenPlaylists = HashSet<String>()

        for (item in found) {
            when (item) {
                is SearchResultItem.SongItem -> if (seenSongs.add(item.song.id)) {
                    val song = item.song
                    val score = SearchRanker.score(
                        q,
                        SearchRanker.Field(song.title),
                        listOf(SearchRanker.Field(song.displayArtist), SearchRanker.Field(song.album))
                    )
                    val count = plays[song.id] ?: 0
                    // The database matched it for a reason: keep it, at the bottom if needed.
                    scored += Scored(item, boosted(score, count).coerceAtLeast(1), count)
                }
                is SearchResultItem.AlbumItem -> if (seenAlbums.add(item.album.id)) {
                    scored += Scored(item, albumScore(q, item.album).coerceAtLeast(1), 0)
                }
                is SearchResultItem.ArtistItem -> if (seenArtists.add(item.artist.id)) {
                    scored += Scored(item, SearchRanker.score(q, SearchRanker.Field(item.artist.name)).coerceAtLeast(1), item.artist.songCount)
                }
                is SearchResultItem.PlaylistItem -> if (seenPlaylists.add(item.playlist.id)) {
                    scored += Scored(item, SearchRanker.score(q, SearchRanker.Field(item.playlist.name)).coerceAtLeast(1), item.playlist.songIds.size)
                }
                is SearchResultItem.OnlineTrackItem -> scored += Scored(item, 1, 0)
            }
        }

        // The scan of the whole library: one or two letters would match half of it.
        if (library != null && q.folded.length >= 2) {
            if (filter == SearchFilterType.ALL || filter == SearchFilterType.SONGS) {
                library.songFields.asSequence()
                    .filter { it.song.id !in seenSongs }
                    .mapNotNull { fields ->
                        val score = SearchRanker.score(q, fields.title, fields.others)
                        if (score < SearchRanker.MIN_FUZZY) null
                        else {
                            val count = plays[fields.song.id] ?: 0
                            Scored(SearchResultItem.SongItem(fields.song), boosted(score, count), count)
                        }
                    }
                    .sortedByDescending { it.score }
                    .take(MAX_EXTRA_SONGS)
                    .forEach { scored += it }
            }
            if (filter == SearchFilterType.ALL || filter == SearchFilterType.ALBUMS) {
                library.albumFields.asSequence()
                    .filter { (album, _) -> album.id !in seenAlbums }
                    .mapNotNull { (album, fields) ->
                        val score = SearchRanker.score(q, fields[0], fields.drop(1))
                        if (score < SearchRanker.MIN_FUZZY) null else Scored(SearchResultItem.AlbumItem(album), score, 0)
                    }
                    .sortedByDescending { it.score }
                    .take(MAX_EXTRA_ALBUMS)
                    .forEach { scored += it }
            }
            if (filter == SearchFilterType.ALL || filter == SearchFilterType.ARTISTS) {
                library.artistFields.asSequence()
                    .filter { (artist, _) -> artist.id !in seenArtists }
                    .mapNotNull { (artist, field) ->
                        val score = SearchRanker.score(q, field)
                        if (score < SearchRanker.MIN_FUZZY) null else Scored(SearchResultItem.ArtistItem(artist), score, artist.songCount)
                    }
                    .sortedByDescending { it.score }
                    .take(MAX_EXTRA_ARTISTS)
                    .forEach { scored += it }
            }
        }

        return scored
            .sortedWith(
                compareByDescending<Scored> { it.score }
                    .thenBy { kindOrder(it.item) }
                    .thenByDescending { it.plays }
                    .thenBy { displayName(it.item).lowercase() }
            )
            .map { it.item }
    }

    private fun albumScore(q: SearchRanker.Query, album: Album): Int =
        SearchRanker.score(
            q,
            SearchRanker.Field(album.title),
            listOf(SearchRanker.Field(album.albumArtist ?: album.artist))
        )

    /** Songs played often go up a little, never past a better kind of match. */
    private fun boosted(score: Int, plays: Int): Int {
        if (score <= 0 || plays <= 0) return score
        return score + (ln(1.0 + plays) * 2).toInt().coerceAtMost(MAX_PLAY_BOOST)
    }

    /** On equal score: the artist (its name is the query), then the song, album, playlist. */
    private fun kindOrder(item: SearchResultItem): Int = when (item) {
        is SearchResultItem.ArtistItem -> 0
        is SearchResultItem.SongItem -> 1
        is SearchResultItem.AlbumItem -> 2
        is SearchResultItem.PlaylistItem -> 3
        is SearchResultItem.OnlineTrackItem -> 4
    }

    private fun displayName(item: SearchResultItem): String = when (item) {
        is SearchResultItem.SongItem -> item.song.title
        is SearchResultItem.AlbumItem -> item.album.title
        is SearchResultItem.ArtistItem -> item.artist.name
        is SearchResultItem.PlaylistItem -> item.playlist.name
        is SearchResultItem.OnlineTrackItem -> item.track.title
    }
}
