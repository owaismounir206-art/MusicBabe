package com.theveloper.pixelplay.data.youtube

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SameSongFallbackTest {

    private fun hit(id: String, title: String, uploader: String, seconds: Long = 200) =
        YouTubeTrack(videoId = id, title = title, uploader = uploader, durationSeconds = seconds, thumbnailUrl = null)

    @Test
    fun `another upload of the same song by the same artist is kept`() {
        val hits = listOf(
            hit("topic000001", "SPIN", "Kroi", seconds = 196),
            hit("video000001", "Kroi - SPIN (Official Video)", "KroiVEVO", seconds = 230),
            hit("lyrics00001", "Kroi - SPIN (Testo / Lyrics)", "Lyrics Italia", seconds = 197),
        )

        val ranked = YouTubeExtractor.rankSameSong(hits, "SPIN", "Kroi", expectedSeconds = 196)

        assertThat(ranked.map { it.videoId }).containsExactly("topic000001", "lyrics00001", "video000001").inOrder()
    }

    @Test
    fun `a song with the same title by someone else is never played instead`() {
        val hits = listOf(
            hit("megan000001", "Spin (feat. Victoria Monét)", "Megan Thee Stallion", seconds = 188),
            hit("pulse000001", "Spin with the pulse", "Deep Nyvum", seconds = 249),
        )

        assertThat(YouTubeExtractor.rankSameSong(hits, "SPIN", "Kroi", expectedSeconds = 196)).isEmpty()
    }

    @Test
    fun `live, cover and remix versions are left out unless the song is one`() {
        val hits = listOf(
            hit("live0000001", "SPIN (Live)", "Kroi"),
            hit("cover000001", "SPIN - cover", "Kroi"),
            hit("remix000001", "SPIN (Remix)", "Kroi"),
            hit("studio00001", "SPIN", "Kroi"),
        )

        assertThat(YouTubeExtractor.rankSameSong(hits, "SPIN", "Kroi", 200).map { it.videoId })
            .containsExactly("studio00001")
        assertThat(YouTubeExtractor.rankSameSong(hits, "SPIN (Live)", "Kroi", 200).map { it.videoId })
            .contains("live0000001")
    }

    @Test
    fun `an upload minutes longer is another version`() {
        val hits = listOf(
            hit("extended001", "SPIN", "Kroi", seconds = 600),
            hit("right000001", "SPIN", "Kroi", seconds = 205),
        )

        assertThat(YouTubeExtractor.rankSameSong(hits, "SPIN", "Kroi", 200).map { it.videoId })
            .containsExactly("right000001")
    }

    @Test
    fun `accents and one of several artists are enough`() {
        val hits = listOf(hit("halo0000001", "Halo", "Beyonce", seconds = 261))

        assertThat(YouTubeExtractor.rankSameSong(hits, "Halo", "Beyoncé", 261)).hasSize(1)
        assertThat(YouTubeExtractor.rankSameSong(hits, "Halo", "Beyoncé, Jay-Z", 261)).hasSize(1)
    }

    @Test
    fun `with no artist known the title decides`() {
        val hits = listOf(hit("spin0000001", "SPIN", "Kroi"), hit("other000001", "Ballare", "Kroi"))

        assertThat(YouTubeExtractor.rankSameSong(hits, "SPIN", "", 0).map { it.videoId }).containsExactly("spin0000001")
    }

    @Test
    fun `song and artist are read from a video title and channel`() {
        assertThat(YouTubeExtractor.songFromVideo("Kroi - SPIN (Official Video)", "KroiVEVO"))
            .isEqualTo("SPIN (Official Video)" to "Kroi")
        assertThat(YouTubeExtractor.songFromVideo("SPIN", "Kroi - Topic")).isEqualTo("SPIN" to "Kroi")
        assertThat(YouTubeExtractor.songFromVideo("Rolling in the Deep", "AdeleVEVO")).isEqualTo("Rolling in the Deep" to "Adele")
    }
}
