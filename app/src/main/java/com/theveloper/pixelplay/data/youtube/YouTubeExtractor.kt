package com.theveloper.pixelplay.data.youtube

import com.theveloper.pixelplay.data.network.enforceCleartextPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** A YouTube search hit, enough to show it and to play it later by [videoId]. */
data class YouTubeTrack(
    val videoId: String,
    val title: String,
    val uploader: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    /** Album name, when the source knows it (YouTube Music radio does). */
    val album: String = "",
)

/** As a [Song] that streams through `YouTubeStreamProxy`. */
fun YouTubeTrack.toSong(): com.theveloper.pixelplay.data.model.Song = com.theveloper.pixelplay.data.model.Song(
    id = "online_yt_$videoId",
    title = title,
    artist = uploader.ifBlank { "YouTube" },
    artistId = kotlin.math.abs(uploader.hashCode().toLong()).coerceAtLeast(1000L),
    album = album.ifBlank { "YouTube" },
    albumId = kotlin.math.abs(album.ifBlank { "YouTube" }.hashCode().toLong()).coerceAtLeast(1000L),
    path = "https://music.youtube.com/watch?v=$videoId",
    contentUriString = YouTubeStreamProxy.videoUri(videoId),
    albumArtUriString = thumbnailUrl,
    duration = durationSeconds * 1000L,
    genre = "Online",
    mimeType = "audio/mp4",
    bitrate = 128_000,
    sampleRate = 44_100
)

data class YouTubeVideoDetails(
    val likeCount: Long?,
    val viewCount: Long?,
    val uploadDate: String?,
    val channelId: String?,
    /** Chapters of the video: (start in ms, title). */
    val chapters: List<Pair<Long, String>> = emptyList(),
)

data class YouTubeComment(
    val author: String,
    val avatarUrl: String?,
    val text: String,
    val likeCount: Int?,
    val date: String,
    val replyCount: Int,
)

/** A playable stream URL plus the User-Agent googlevideo ties it to. */
data class YouTubeStream(val url: String, val userAgent: String?, val mimeType: String?)

/**
 * YouTube search and stream resolution through NewPipeExtractor. Streaming only: nothing here
 * writes media to disk.
 */
@Singleton
class YouTubeExtractor @Inject constructor() {

    /**
     * Own client on purpose: the app-wide OkHttpClient forces its own User-Agent, which YouTube
     * rejects for the requests NewPipe makes and for the stream URLs it returns.
     */
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .enforceCleartextPolicy()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val locale = Locale.getDefault()
            NewPipe.init(OkHttpNewPipeDownloader(httpClient), Localization(locale.language, locale.country.ifBlank { null }))
            initialized = true
        }
    }

    suspend fun searchSongs(query: String, limit: Int = 20): List<YouTubeTrack> =
        search(query, YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, limit)

    suspend fun search(query: String, filter: String, limit: Int = 20): List<YouTubeTrack> = withContext(Dispatchers.IO) {
        ensureInit()
        val service = ServiceList.YouTube
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
        SearchInfo.getInfo(service, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { item ->
                val id = runCatching { service.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
                YouTubeTrack(
                    videoId = id,
                    title = item.name,
                    uploader = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                    durationSeconds = item.duration,
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url
                )
            }
            .take(limit)
    }

    /**
     * Albums, playlists or artists for [query]: [filter] is one of the YouTube Music filters
     * (`MUSIC_ALBUMS`, `MUSIC_PLAYLISTS`, `MUSIC_ARTISTS`).
     */
    suspend fun searchCollections(
        query: String,
        filter: String,
        limit: Int = 12
    ): List<com.theveloper.pixelplay.data.online.OnlineCollectionItem> = withContext(Dispatchers.IO) {
        ensureInit()
        val service = ServiceList.YouTube
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
        SearchInfo.getInfo(service, handler).relatedItems
            .mapNotNull { item ->
                val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                when (item) {
                    is org.schabi.newpipe.extractor.playlist.PlaylistInfoItem -> com.theveloper.pixelplay.data.online.OnlineCollectionItem(
                        kind = if (filter == YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS) {
                            com.theveloper.pixelplay.data.online.OnlineCollectionKind.ALBUM
                        } else {
                            com.theveloper.pixelplay.data.online.OnlineCollectionKind.PLAYLIST
                        },
                        title = item.name,
                        subtitle = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                        thumbnailUrl = thumb,
                        url = item.url
                    )
                    is org.schabi.newpipe.extractor.channel.ChannelInfoItem -> com.theveloper.pixelplay.data.online.OnlineCollectionItem(
                        kind = com.theveloper.pixelplay.data.online.OnlineCollectionKind.ARTIST,
                        title = item.name.removeSuffix(" - Topic"),
                        thumbnailUrl = thumb,
                        browseId = item.url.substringAfter("/channel/", "").substringBefore('?').takeIf { it.startsWith("UC") },
                        url = item.url
                    )
                    else -> null
                }
            }
            .take(limit)
    }

    /** Name, uploader, art and songs of a YouTube playlist or album (OLAK…) by its URL. */
    suspend fun playlist(url: String): com.theveloper.pixelplay.data.online.OnlineCollectionPage = withContext(Dispatchers.IO) {
        ensureInit()
        val service = ServiceList.YouTube
        val info = org.schabi.newpipe.extractor.playlist.PlaylistInfo.getInfo(service, url)
        val songs = info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { item ->
                val id = runCatching { service.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
                com.theveloper.pixelplay.data.online.OnlineSongItem(
                    videoId = id,
                    title = item.name,
                    artist = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                    album = info.name.orEmpty(),
                    durationSeconds = item.duration.coerceAtLeast(0),
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url
                )
            }
        com.theveloper.pixelplay.data.online.OnlineCollectionPage(
            title = info.name.orEmpty(),
            subtitle = info.uploaderName.orEmpty().removeSuffix(" - Topic"),
            thumbnailUrl = info.thumbnails.maxByOrNull { it.width }?.url ?: songs.firstOrNull()?.thumbnailUrl,
            songs = songs
        )
    }

    /**
     * Best YouTube match for a song known by title and artist. With [expectedDurationMs] the hit
     * closest in length wins among the first few, so live or extended versions are skipped.
     */
    suspend fun findVideoId(
        title: String,
        artist: String,
        expectedDurationMs: Long = 0,
        musicVideo: Boolean = false
    ): String? {
        val query = "$artist $title".trim()
        val hits = if (musicVideo) {
            search(query, YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS, 5)
                .ifEmpty { search("$query official video", YoutubeSearchQueryHandlerFactory.VIDEOS, 5) }
        } else {
            searchSongs(query, 5).ifEmpty { search(query, YoutubeSearchQueryHandlerFactory.VIDEOS, 5) }
        }
        if (hits.isEmpty()) return null
        if (musicVideo) return pickMusicVideo(hits, title, artist, expectedDurationMs / 1000)?.videoId
        if (expectedDurationMs <= 0) return hits.first().videoId
        val expected = expectedDurationMs / 1000
        return hits.take(3).minByOrNull { abs(it.durationSeconds - expected) }?.videoId
    }

    /**
     * Songs to play after [videoId]: YouTube Music's radio of it, which lists songs and official
     * videos and marks anything else (covers, clips, memes, trailers) so it is left out. If the
     * radio does not answer, the plain YouTube "up next", kept to artists' song channels.
     */
    suspend fun relatedSongs(videoId: String, limit: Int = 10): List<YouTubeTrack> = withContext(Dispatchers.IO) {
        val radio = runCatching { musicRadio(videoId) }
            .onFailure { Timber.w(it, "YouTube Music radio failed, using the watch page") }
            .getOrDefault(emptyList())
        radio.ifEmpty { songsFromWatchPage(videoId) }
            .filter { it.videoId != videoId }
            .distinctBy { it.videoId }
            .take(limit)
    }

    /** YouTube Music's radio of [videoId] (playlist "RDAMVM…"), songs only. */
    private fun musicRadio(videoId: String): List<YouTubeTrack> {
        require(isValidVideoId(videoId)) { "Invalid YouTube video id" }
        val locale = Locale.getDefault()
        val body = kotlinx.serialization.json.buildJsonObject {
            put("context", kotlinx.serialization.json.buildJsonObject {
                put("client", kotlinx.serialization.json.buildJsonObject {
                    put("clientName", kotlinx.serialization.json.JsonPrimitive("WEB_REMIX"))
                    put("clientVersion", kotlinx.serialization.json.JsonPrimitive(MUSIC_CLIENT_VERSION))
                    put("hl", kotlinx.serialization.json.JsonPrimitive(locale.language.ifBlank { "en" }))
                    put("gl", kotlinx.serialization.json.JsonPrimitive(locale.country.ifBlank { "US" }))
                })
            })
            put("videoId", kotlinx.serialization.json.JsonPrimitive(videoId))
            put("playlistId", kotlinx.serialization.json.JsonPrimitive("RDAMVM$videoId"))
            put("isAudioOnly", kotlinx.serialization.json.JsonPrimitive(true))
        }.toString()
        val request = okhttp3.Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/next?prettyPrint=false")
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", WEB_USER_AGENT)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", MUSIC_CLIENT_VERSION)
            .build()
        val root = httpClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "YouTube Music radio: HTTP ${response.code}" }
            kotlinx.serialization.json.Json.parseToJsonElement(response.body.string())
        }
        return com.theveloper.pixelplay.data.online.YouTubeMusicParser.radioSongs(root, videoId).map { song ->
            YouTubeTrack(
                videoId = song.videoId,
                title = song.title,
                uploader = song.artist,
                durationSeconds = song.durationSeconds,
                thumbnailUrl = song.thumbnailUrl,
                album = song.album,
            )
        }
    }

    /** The plain YouTube "up next" of [videoId], kept to uploads of artists' song channels. */
    private fun songsFromWatchPage(videoId: String): List<YouTubeTrack> {
        val service = ServiceList.YouTube
        return streamInfo(videoId).relatedStreams
            .filterIsInstance<StreamInfoItem>()
            .filter { it.duration in 60..900 && isSongChannel(it.uploaderName.orEmpty()) }
            .mapNotNull { item ->
                val id = runCatching { service.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
                YouTubeTrack(
                    videoId = id,
                    title = item.name,
                    uploader = item.uploaderName.orEmpty().removeSuffix(" - Topic"),
                    durationSeconds = item.duration,
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url
                )
            }
    }

    /** Best progressive audio stream: AAC/M4A first (plays everywhere), then highest bitrate. */
    suspend fun resolveAudio(videoId: String): YouTubeStream? = withContext(Dispatchers.IO) {
        val info = streamInfo(videoId)
        info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isOriginalAudio() }
            .sortedWith(compareByDescending<AudioStream> { it.format?.mimeType == "audio/mp4" }.thenByDescending {
                if (YouTubeQuality.lowAudio()) -it.averageBitrate else it.averageBitrate
            })
            .firstOrNull()
            ?.let { YouTubeStream(it.content, userAgentFor(it.content), it.format?.mimeType) }
    }

    /** Video-only H.264 stream up to [maxHeight], muted: the audio comes from the song player. */
    suspend fun resolveVideo(videoId: String, maxHeight: Int = YouTubeQuality.videoHeight()): YouTubeStream? = withContext(Dispatchers.IO) {
        val info = streamInfo(videoId)
        val candidates = (info.videoOnlyStreams + info.videoStreams)
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height in 1..maxHeight }
        candidates
            .sortedWith(compareByDescending<VideoStream> { it.format?.mimeType == "video/mp4" }.thenByDescending { it.height })
            .firstOrNull()
            ?.let { YouTubeStream(it.content, userAgentFor(it.content), it.format?.mimeType) }
    }

    /**
     * The video to save: H.264 in MP4 (what MediaMuxer and every player handle), the highest up to
     * [maxHeight]; video only, the audio is added by the downloader.
     */
    suspend fun resolveVideoForDownload(videoId: String, maxHeight: Int = YouTubeQuality.downloadHeight): YouTubeStream? = withContext(Dispatchers.IO) {
        val info = streamInfo(videoId)
        info.videoOnlyStreams
            .filter {
                it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height in 1..maxHeight &&
                    it.format?.mimeType == "video/mp4" && it.codec?.startsWith("avc") == true
            }
            .maxByOrNull { it.height }
            ?.let { YouTubeStream(it.content, userAgentFor(it.content), it.format?.mimeType) }
    }

    /** Likes, views and upload date of a video, as YouTube shows them under the player. */
    suspend fun details(videoId: String): YouTubeVideoDetails = withContext(Dispatchers.IO) {
        val info = streamInfo(videoId)
        YouTubeVideoDetails(
            likeCount = info.likeCount.takeIf { it >= 0 },
            viewCount = info.viewCount.takeIf { it >= 0 },
            uploadDate = info.textualUploadDate,
            channelId = runCatching { info.uploaderUrl?.substringAfter("/channel/", "")?.substringBefore('?') }
                .getOrNull()?.takeIf { it.startsWith("UC") },
            chapters = runCatching { info.streamSegments.map { it.startTimeSeconds * 1000L to it.title } }.getOrDefault(emptyList())
        )
    }

    /** The first page of comments of a video. */
    suspend fun comments(videoId: String): List<YouTubeComment> = withContext(Dispatchers.IO) {
        require(isValidVideoId(videoId)) { "Invalid YouTube video id" }
        ensureInit()
        val info = org.schabi.newpipe.extractor.comments.CommentsInfo.getInfo(
            ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId"
        )
        info.relatedItems.map { c ->
            YouTubeComment(
                author = c.uploaderName.orEmpty(),
                avatarUrl = c.uploaderAvatars.maxByOrNull { it.width }?.url,
                text = c.commentText?.content.orEmpty().replace(Regex("<[^>]+>"), ""),
                likeCount = c.likeCount.takeIf { it >= 0 },
                date = c.textualUploadDate.orEmpty(),
                replyCount = c.replyCount.takeIf { it > 0 } ?: 0
            )
        }
    }

    /**
     * Title and channel of a video from YouTube's oEmbed endpoint, which answers even for videos
     * the player refuses (age limit, country, Music Premium). Null when the video is gone.
     */
    suspend fun oEmbed(videoId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (!isValidVideoId(videoId)) return@withContext null
        val url = "https://www.youtube.com/oembed?format=json&url=" +
            java.net.URLEncoder.encode("https://www.youtube.com/watch?v=$videoId", "UTF-8")
        val request = okhttp3.Request.Builder().url(url).header("User-Agent", WEB_USER_AGENT).build()
        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val json = org.json.JSONObject(response.body.string())
                val title = json.optString("title").trim()
                title.takeIf { it.isNotEmpty() }?.let { it to json.optString("author_name").trim() }
            }
        }.getOrNull()
    }

    private fun streamInfo(videoId: String): StreamInfo {
        require(isValidVideoId(videoId)) { "Invalid YouTube video id" }
        ensureInit()
        return StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
    }

    private fun AudioStream.isOriginalAudio(): Boolean =
        audioTrackType.let { it == null || it.name == "ORIGINAL" }

    /** googlevideo ties a stream URL to the client that asked for it: send that client's User-Agent. */
    private fun userAgentFor(url: String): String? = when {
        YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> YoutubeParsingHelper.getVisionOsUserAgent(null)
        else -> WEB_USER_AGENT
    }

    companion object {
        /** Versions that are not the official video, matched at the start of a word ("lyrics", not "alive"). */
        private val VERSION_WORDS = listOf("lyric", "live", "cover", "karaoke", "reaction", "instrumental", "remix", "sped up", "slowed")
            .map { Regex("(^| )" + Regex.escape(it)) }

        /** Versions with other audio than the song: a lyric video still plays the same recording. */
        private val OTHER_AUDIO_WORDS = listOf("live", "cover", "karaoke", "reaction", "instrumental", "remix", "sped up", "slowed", "8d")
            .map { Regex("(^| )" + Regex.escape(it) + "( |$)") }

        /**
         * The official video among search hits: the title must name the song, the artist counts,
         * versions the song does not ask for (lyric video, live, cover…) lose, and with a known
         * length the closest one wins. Search order breaks ties.
         */
        internal fun pickMusicVideo(
            hits: List<YouTubeTrack>,
            title: String,
            artist: String,
            expectedSeconds: Long
        ): YouTubeTrack? {
            val wantedTitle = normalizeForMatch(title, keepBrackets = false)
            val wantedFull = normalizeForMatch(title, keepBrackets = true)
            val wantedArtist = normalizeForMatch(artist, keepBrackets = false)
            return hits.take(5).withIndex().maxByOrNull { (rank, hit) ->
                val hitTitle = normalizeForMatch(hit.title, keepBrackets = false)
                val hitFull = normalizeForMatch(hit.title, keepBrackets = true)
                val hitText = "$hitFull ${normalizeForMatch(hit.uploader, keepBrackets = true)}"
                var score = -rank * 0.1
                if (wantedTitle.isNotEmpty() && hitTitle.contains(wantedTitle)) score += 3.0
                // The song names a version itself ("… (Live at Wembley)"): that exact version wins.
                if (wantedFull != wantedTitle && hitFull.contains(wantedFull)) score += 1.0
                if (wantedArtist.isNotEmpty() && hitText.contains(wantedArtist)) score += 1.5
                VERSION_WORDS.forEach { word ->
                    if (word.containsMatchIn(hitFull) && !word.containsMatchIn(wantedFull)) score -= 2.0
                }
                if (expectedSeconds > 0 && hit.durationSeconds > 0) {
                    // Official videos often add an intro or an outro: being longer costs less than being shorter.
                    val delta = hit.durationSeconds - expectedSeconds
                    score -= if (delta >= 0) delta / 60.0 else -delta / 20.0
                }
                score
            }?.value
        }

        /**
         * Other uploads of the song [title] by [artist], best first, to play when its own video is
         * refused. A hit must name the song and, when [artist] is known, the artist (in its title or
         * channel); versions the song does not ask for (live, cover, karaoke…) and hits much longer
         * or shorter than [expectedSeconds] are left out, since another song or version would be
         * worse than an error.
         */
        internal fun rankSameSong(
            hits: List<YouTubeTrack>,
            title: String,
            artist: String,
            expectedSeconds: Long
        ): List<YouTubeTrack> {
            val wantedTitle = normalizeForMatch(title, keepBrackets = false)
            if (wantedTitle.isEmpty()) return emptyList()
            val wantedFull = normalizeForMatch(title, keepBrackets = true)
            val artistNames = artist.split(ARTIST_SEPARATORS)
                .map { normalizeForMatch(it, keepBrackets = false) }
                .filter { it.isNotEmpty() }
            return hits.withIndex().mapNotNull { (rank, hit) ->
                val hitTitle = normalizeForMatch(hit.title, keepBrackets = false)
                val hitFull = normalizeForMatch(hit.title, keepBrackets = true)
                val hitText = " $hitFull ${normalizeForMatch(hit.uploader, keepBrackets = true)} "
                if (!" $hitTitle ".contains(" $wantedTitle ")) return@mapNotNull null
                if (artistNames.isNotEmpty() && artistNames.none { hitText.contains(" $it ") }) return@mapNotNull null
                if (OTHER_AUDIO_WORDS.any { it.containsMatchIn(hitFull) && !it.containsMatchIn(wantedFull) }) return@mapNotNull null
                val delta = if (expectedSeconds > 0 && hit.durationSeconds > 0) hit.durationSeconds - expectedSeconds else 0
                if (abs(delta) > MAX_LENGTH_DIFFERENCE_SECONDS) return@mapNotNull null
                var score = -rank * 0.1 - abs(delta) / 30.0
                if (hitTitle == wantedTitle) score += 1.0
                hit to score
            }.sortedByDescending { it.second }.map { it.first }
        }

        private val ARTIST_SEPARATORS =
            Regex("\\s*(?:,|&|/|;|\\bfeat\\.?|\\bft\\.?|\\bx\\b|\\bcon\\b|\\band\\b|\\be\\b)\\s*", RegexOption.IGNORE_CASE)

        /**
         * Song title and artist from a video's title and channel: "Artist - Song (Official Video)"
         * gives ("Song (Official Video)", "Artist"); a title without a dash ("Song" on "Artist - Topic"
         * or "ArtistVEVO") takes the artist from the channel.
         */
        internal fun songFromVideo(videoTitle: String, channel: String): Pair<String, String> {
            val dash = videoTitle.indexOf(" - ")
            if (dash > 0) {
                val after = videoTitle.substring(dash + 3).trim()
                if (after.isNotEmpty()) return after to videoTitle.substring(0, dash).trim()
            }
            return videoTitle.trim() to channel.removeSuffix(" - Topic").removeSuffix("VEVO").trim()
        }

        private val COMBINING_MARKS = Regex("\\p{Mn}+")

        /** A song can differ from another upload by an intro or an outro, not by minutes. */
        private const val MAX_LENGTH_DIFFERENCE_SECONDS = 45L

        /** Lowercase words only; without [keepBrackets] "(feat. …)", "[Official Video]" and the like go. */
        internal fun normalizeForMatch(text: String, keepBrackets: Boolean): String =
            java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replace(COMBINING_MARKS, "")
                .let { if (keepBrackets) it else it.replace(Regex("\\(.*?\\)|\\[.*?]"), " ") }
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()

        /**
         * An artist's auto-generated song channel ("Artist - Topic") or a label's VEVO channel: on
         * the plain YouTube "up next" anything else is as likely a clip or a meme as a song.
         */
        internal fun isSongChannel(channel: String): Boolean =
            channel.endsWith(" - Topic") || channel.endsWith("VEVO")

        private const val MUSIC_CLIENT_VERSION = "1.20251015.03.00"

        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
        fun isValidVideoId(id: String): Boolean = VIDEO_ID.matches(id)
    }
}

/** NewPipe [Downloader] on OkHttp. */
private class OkHttpNewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body)
            .header("User-Agent", YouTubeExtractor.WEB_USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                Timber.w("YouTube rate limited the request")
                throw ReCaptchaException("reCaptcha challenge requested", request.url())
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body.string(),
                response.request.url.toString()
            )
        }
    }
}

/**
 * Streaming quality from the listening options: audio high or low, the music video height, and
 * data saver (low audio and 360p video on mobile data).
 */
object YouTubeQuality {
    @Volatile var lowAudioAlways = false
    @Volatile var videoMaxHeight = 720
    @Volatile var downloadHeight = 1080
    @Volatile var dataSaver = false
    @Volatile var isMetered: () -> Boolean = { false }

    fun lowAudio(): Boolean = lowAudioAlways || (dataSaver && isMetered())
    fun videoHeight(): Int = if (dataSaver && isMetered()) minOf(360, videoMaxHeight) else videoMaxHeight
}
