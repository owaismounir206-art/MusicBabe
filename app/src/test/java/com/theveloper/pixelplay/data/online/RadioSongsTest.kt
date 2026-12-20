package com.theveloper.pixelplay.data.online

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** The radio keeps songs and official videos, never covers, clips or podcasts someone uploaded. */
class RadioSongsTest {

    private fun item(id: String, title: String, byline: String, length: String, type: String) = """
      {"playlistPanelVideoRenderer":{
        "title":{"runs":[{"text":"$title"}]},
        "longBylineText":{"runs":[$byline]},
        "thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/x=w60-h60-l90-rj","width":60},{"url":"https://lh3.googleusercontent.com/x=w226-h226-l90-rj","width":226}]},
        "lengthText":{"runs":[{"text":"$length"}]},
        "navigationEndpoint":{"watchEndpoint":{"videoId":"$id","playlistId":"RDAMVMuUaexHgTsUU",
          "watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"$type"}}}},
        "videoId":"$id"}}
    """.trimIndent()

    private val artistRun = """{"text":"Coda","navigationEndpoint":{"browseEndpoint":{"browseId":"UCItfutJpialWEStqpg7775A"}}},{"text":" • "},{"text":"BLOODY STREAM","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_SzRm2AZLWsF"}}},{"text":" • "},{"text":"2013"}"""

    private val radio = """
    {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{"contents":[
      ${item("uUaexHgTsUU", "SPIN", """{"text":"Kroi","navigationEndpoint":{"browseEndpoint":{"browseId":"UC1"}}}""", "5:06", "MUSIC_VIDEO_TYPE_ATV")},
      ${item("uz9NT98_ulk", "BLOODY STREAM", artistRun, "4:22", "MUSIC_VIDEO_TYPE_ATV")},
      ${item("t6NC6rq-JJ0", "Kroi - SPIN【cover】", """{"text":"タドスタジオ","navigationEndpoint":{"browseEndpoint":{"browseId":"UCEjX"}}},{"text":" • "},{"text":"498K visualizzazioni"}""", "5:03", "MUSIC_VIDEO_TYPE_UGC")},
      ${item("djV11Xbc914", "Take On Me", """{"text":"a-ha","navigationEndpoint":{"browseEndpoint":{"browseId":"UC2"}}}""", "4:04", "MUSIC_VIDEO_TYPE_OMV")},
      ${item("pod00000001", "Episodio 12", """{"text":"Un podcast"}""", "48:10", "MUSIC_VIDEO_TYPE_PODCAST_EPISODE")}
    ]}}}}}}]}}}}}
    """.trimIndent()

    @Test
    fun keepsSongsAndOfficialVideosWithoutTheSeed() {
        val songs = YouTubeMusicParser.radioSongs(Json.parseToJsonElement(radio), seedVideoId = "uUaexHgTsUU")
        assertEquals(listOf("uz9NT98_ulk", "djV11Xbc914"), songs.map { it.videoId })
        val first = songs.first()
        assertEquals("BLOODY STREAM", first.title)
        assertEquals("Coda", first.artist)
        assertEquals("BLOODY STREAM", first.album)
        assertEquals(262L, first.durationSeconds)
        assertEquals("https://lh3.googleusercontent.com/x=w544-h544", first.thumbnailUrl)
    }

    @Test
    fun readsEveryItemWithItsType() {
        val types = YouTubeMusicParser.queueSongs(Json.parseToJsonElement(radio)).map { it.second }
        assertEquals(
            listOf("MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_UGC", "MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"),
            types
        )
    }
}
