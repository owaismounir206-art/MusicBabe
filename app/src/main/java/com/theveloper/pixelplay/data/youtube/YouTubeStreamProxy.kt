package com.theveloper.pixelplay.data.youtube

import android.net.Uri
import com.theveloper.pixelplay.data.stream.CloudStreamProxy
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import java.util.concurrent.ConcurrentHashMap
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.utils.io.writeFully
import javax.inject.Inject
import timber.log.Timber
import javax.inject.Singleton

/**
 * Streams YouTube audio to ExoPlayer through the local proxy, like the NetEase and QQ proxies.
 *
 * URIs:
 * - `youtube://video/{videoId}`: a known video.
 * - `youtube://search/{query}`: resolved on first play to the best YouTube Music match, so an
 *   online search result (title + artist) plays in full without picking a video up front.
 * - `youtube://mv/{videoId}`: the picture of a music video.
 *
 * A video YouTube refuses to play is replaced by another upload of the same song.
 */
@Singleton
class YouTubeStreamProxy @Inject constructor(
    private val extractor: YouTubeExtractor
) : CloudStreamProxy<String>(extractor.httpClient) {

    override val allowedHostSuffixes = setOf("googlevideo.com", "youtube.com")
    // googlevideo URLs carry an expiry of about six hours; refresh well before that.
    override val cacheExpirationMs = 2L * 60 * 60 * 1000
    override val proxyTag = "YouTubeStreamProxy"
    override val routePath = "/youtube/{key}"
    override val routeParamName = "key"
    override val uriScheme = SCHEME
    override val routePrefix = "/youtube"

    private val userAgents = ConcurrentHashMap<String, String>()
    private val searchToVideo = ConcurrentHashMap<String, String>()
    /** A refused video and the other upload of the same song that played instead. */
    private val substitutes = ConcurrentHashMap<String, String>()

    override fun parseRouteParam(value: String): String? = value.takeIf { it.isNotBlank() }

    override fun validateId(id: String): Boolean = when {
        id.startsWith(SEARCH_KEY_PREFIX) -> id.length - SEARCH_KEY_PREFIX.length in 1..MAX_QUERY_LENGTH
        id.startsWith(VIDEO_KEY_PREFIX) -> YouTubeExtractor.isValidVideoId(id.removePrefix(VIDEO_KEY_PREFIX))
        else -> YouTubeExtractor.isValidVideoId(id)
    }

    override fun formatIdForUrl(id: String): String = Uri.encode(id)

    override fun extractIdFromUri(uri: Uri): String? {
        val value = uri.pathSegments.firstOrNull() ?: return null
        return when (uri.host) {
            "video" -> value
            "search" -> SEARCH_KEY_PREFIX + value
            "mv" -> VIDEO_KEY_PREFIX + value
            else -> null
        }
    }

    private val failures = ConcurrentHashMap<String, String>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    override fun failureReason(id: String): String? = failures[id]

    private val fetcher = YouTubeChunkedFetcher(extractor.httpClient)

    /**
     * Serves the stream piece by piece (see [YouTubeChunkedFetcher]): the response starts as soon
     * as the first small piece arrives, so a song plays while the rest is still loading.
     */
    override suspend fun serveDirect(
        call: io.ktor.server.application.ApplicationCall,
        id: String,
        streamUrl: String,
        rangeHeader: String?
    ): Boolean {
        val total = fetcher.contentLength(streamUrl) ?: return false
        if (total <= 0) return false
        val (start, end) = parseRange(rangeHeader, total) ?: run {
            call.response.header("Content-Range", "bytes */$total")
            call.respond(io.ktor.http.HttpStatusCode(416, "Range Not Satisfiable"), "")
            return true
        }
        val mime = fetcher.mimeType(streamUrl) ?: if (id.startsWith(VIDEO_KEY_PREFIX)) "video/mp4" else "audio/mp4"
        call.response.status(if (rangeHeader != null) io.ktor.http.HttpStatusCode.PartialContent else io.ktor.http.HttpStatusCode.OK)
        call.response.header("Accept-Ranges", "bytes")
        call.response.header("Content-Length", (end - start + 1).toString())
        if (rangeHeader != null) call.response.header("Content-Range", "bytes $start-$end/$total")
        call.respondBytesWriter(contentType = io.ktor.http.ContentType.parse(mime)) {
            var url = streamUrl
            var position = start
            var refreshed = false
            while (true) {
                try {
                    fetcher.fetch(url, userAgents[url], position, end) { bytes, count ->
                        writeFully(bytes, 0, count)
                        position += count
                    }
                    break
                } catch (e: YouTubeChunkedFetcher.HttpStatusException) {
                    // googlevideo can refuse a link midway (expired or revoked): carry on from
                    // the same byte with a fresh link to the same file, once.
                    if (refreshed || (e.code != 403 && e.code != 410)) throw e
                    refreshed = true
                    invalidateStreamUrl(id)
                    val fresh = getOrFetchStreamUrl(id)
                    if (fresh == null || fetcher.contentLength(fresh) != total) throw e
                    url = fresh
                }
            }
        }
        return true
    }

    /** "bytes=a-b", "bytes=a-" or "bytes=-n" against [total]; null when it cannot be satisfied. */
    private fun parseRange(header: String?, total: Long): Pair<Long, Long>? {
        if (header.isNullOrBlank()) return 0L to total - 1
        val spec = header.removePrefix("bytes=").trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val a = spec.substring(0, dash).trim()
        val b = spec.substring(dash + 1).trim()
        val (start, end) = when {
            a.isEmpty() -> (total - (b.toLongOrNull() ?: return null)).coerceAtLeast(0) to total - 1
            b.isEmpty() -> (a.toLongOrNull() ?: return null) to total - 1
            else -> (a.toLongOrNull() ?: return null) to minOf(b.toLongOrNull() ?: return null, total - 1)
        }
        return if (start in 0..end) start to end else null
    }

    /**
     * The audio of [id]. When YouTube refuses the video (age limit, country, Music Premium,
     * removed) another upload of the same song plays instead: for a search the next hits, for a
     * known video the uploads found by its title and artist. Songs, then plain videos.
     */
    override suspend fun resolveStreamUrl(id: String): String? {
        if (id.startsWith(VIDEO_KEY_PREFIX)) {
            val videoId = id.removePrefix(VIDEO_KEY_PREFIX)
            val result = runCatching { extractor.resolveVideo(videoId) }
            val stream = result.getOrNull()
            if (stream == null) {
                failures[id] = result.exceptionOrNull()?.let(::classify) ?: REASON_NO_STREAM
                return null
            }
            failures.remove(id)
            stream.userAgent?.let { userAgents[stream.url] = it }
            return stream.url
        }
        // The player asks again right after a failed warm-up: answer with that failure instead of
        // searching YouTube a second time. A lost connection is always retried.
        val failedRecently = failedAt[id]?.let { System.currentTimeMillis() - it < FAILURE_MEMORY_MS } == true
        if (failedRecently && failures[id] != null && failures[id] != REASON_NETWORK) return null
        failedAt.remove(id)
        val isSearch = id.startsWith(SEARCH_KEY_PREFIX)
        val tried = HashSet<String>()
        var firstReason: String? = null
        var lastReason = REASON_NO_STREAM

        suspend fun tryAll(videoIds: List<String>, limit: Int = Int.MAX_VALUE): String? {
            var attempts = 0
            for (videoId in videoIds) {
                if (attempts >= limit) break
                if (!tried.add(videoId)) continue
                attempts++
                val result = runCatching { extractor.resolveAudio(videoId) }
                val stream = result.getOrNull()
                if (stream != null) {
                    failures.remove(id)
                    if (isSearch) searchToVideo[id] = videoId
                    else if (videoId != id) substitutes[id] = videoId
                    stream.userAgent?.let { userAgents[stream.url] = it }
                    return stream.url
                }
                lastReason = result.exceptionOrNull()?.let(::classify) ?: REASON_NO_STREAM
                if (firstReason == null) firstReason = lastReason
                Timber.w(result.exceptionOrNull(), "YouTube audio for $videoId failed: $lastReason")
                if (lastReason == REASON_NETWORK) return null
            }
            return null
        }

        // What the song names first: its video (or the upload that replaced it), or the hit a
        // search played last time.
        val first = if (isSearch) listOfNotNull(searchToVideo[id]) else listOfNotNull(substitutes[id], id)
        tryAll(first)?.let { return it }
        if (lastReason == REASON_NETWORK) {
            failures[id] = REASON_NETWORK
            return null
        }

        val search = searchFor(id)
        if (search == null) {
            failures[id] = if (isSearch) REASON_NOT_FOUND else firstReason ?: REASON_NO_STREAM
            failedAt[id] = System.currentTimeMillis()
            return null
        }
        // Songs (official audio) first, then plain videos; a few uploads each, so a song nobody
        // can play fails in seconds.
        val searches = listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS to 3, YoutubeSearchQueryHandlerFactory.VIDEOS to 2)
        for ((filter, attempts) in searches) {
            val hits = runCatching { extractor.search(search.query, filter, SEARCH_HITS) }
                .onFailure { lastReason = classify(it) }
                .getOrDefault(emptyList())
            if (lastReason == REASON_NETWORK) break
            val ranked = if (search.title != null) {
                YouTubeExtractor.rankSameSong(hits, search.title, search.artist, search.durationMs / 1000)
            } else {
                hits
            }
            tryAll(ranked.map { it.videoId }, limit = attempts)?.let { return it }
            // A bot check holds for every video from this network: more uploads would fail too.
            if (lastReason == REASON_NETWORK || lastReason == REASON_BOT) break
        }
        // The song's own reason says more than "nothing found" or a substitute's.
        failures[id] = when {
            lastReason == REASON_NETWORK -> REASON_NETWORK
            firstReason != null -> firstReason!!
            tried.isEmpty() && lastReason == REASON_NO_STREAM -> REASON_NOT_FOUND
            else -> lastReason
        }
        failedAt[id] = System.currentTimeMillis()
        return null
    }

    /** What to search for other uploads of [key]: a search's own query, or a video's song. */
    private class AlternativeSearch(val query: String, val title: String?, val artist: String, val durationMs: Long)

    private suspend fun searchFor(key: String): AlternativeSearch? {
        if (key.startsWith(SEARCH_KEY_PREFIX)) {
            return AlternativeSearch(key.removePrefix(SEARCH_KEY_PREFIX), title = null, artist = "", durationMs = 0)
        }
        val known = synchronized(songHints) { songHints[key] }
        val (title, artist, durationMs) = known?.let { Triple(it.title, it.artist, it.durationMs) }
            ?: extractor.oEmbed(key)?.let { (videoTitle, channel) ->
                val (song, by) = YouTubeExtractor.songFromVideo(videoTitle, channel)
                Triple(song, by, 0L)
            }
            ?: return null
        val cleanArtist = artist.takeUnless { it.equals("YouTube", ignoreCase = true) }.orEmpty()
        val query = "$cleanArtist ${title.replace(BRACKETS, " ")}".replace(SPACES, " ").trim()
        if (query.isEmpty()) return null
        return AlternativeSearch(query, title, cleanArtist, durationMs)
    }

    /** A short, stable code for what YouTube answered; the player turns it into a message. */
    private fun classify(error: Throwable): String {
        val name = error.javaClass.simpleName.lowercase()
        val text = (error.message ?: "").lowercase() + " " + name
        return when {
            "signinconfirmnotbot" in name || "recaptcha" in name ||
                "sign in to confirm" in text || "not a bot" in text -> REASON_BOT
            "agerestricted" in name || ("age" in text && ("restrict" in text || "inappropriate" in text)) -> REASON_AGE
            "geographicrestriction" in name || "unsupportedcontentincountry" in name ||
                "country" in text || "region" in text -> REASON_REGION
            "premium" in name || "paidcontent" in name || "premium" in text -> REASON_PREMIUM
            "unavailable" in text || "not available" in text || "private" in text || "removed" in text ||
                "contentnotavailable" in name || "accountterminated" in name -> REASON_UNAVAILABLE
            error is java.io.IOException || "timeout" in text || "unable to resolve host" in text -> REASON_NETWORK
            else -> REASON_EXTRACTOR
        }
    }

    // googlevideo throttles requests without a Range to about real time; an open range is served
    // at full speed. ExoPlayer's own Range (seeks) replaces this one.
    override fun upstreamHeaders(streamUrl: String): Map<String, String> =
        mapOf("Range" to "bytes=0-") + userAgents[streamUrl]?.let { mapOf("User-Agent" to it) }.orEmpty()

    fun resolveYouTubeUri(uriString: String): String? = resolveUri(uriString)

    /** Resolves the stream ahead of ExoPlayer's first request, as the other proxies do. */
    suspend fun warmUpStreamUrl(uriString: String) {
        val uri = Uri.parse(uriString)
        if (uri.scheme != SCHEME) return
        val key = extractIdFromUri(uri)?.takeIf(::validateId) ?: return
        runCatching { getOrFetchStreamUrl(key) }
    }

    companion object {
        const val SCHEME = "youtube"

        const val REASON_BOT = "bot"
        const val REASON_AGE = "age"
        const val REASON_REGION = "region"
        const val REASON_UNAVAILABLE = "unavailable"
        const val REASON_NETWORK = "network"
        const val REASON_NO_STREAM = "nostream"
        const val REASON_NOT_FOUND = "notfound"
        const val REASON_EXTRACTOR = "extractor"
        const val REASON_PREMIUM = "premium"
        private const val SEARCH_KEY_PREFIX = "q~"
        private const val VIDEO_KEY_PREFIX = "v~"

        /** The music video picture (video only, up to 1080p), served in pieces like the audio. */
        fun musicVideoUri(videoId: String): String = "$SCHEME://mv/$videoId"
        private const val MAX_QUERY_LENGTH = 200
        private const val SEARCH_HITS = 6
        private const val FAILURE_MEMORY_MS = 15_000L
        /** Uploads tried per search, so a refused song fails in seconds and not in minutes. */
        private const val MAX_ATTEMPTS_PER_SEARCH = 3
        private val BRACKETS = Regex("\\(.*?\\)|\\[.*?]")
        private val SPACES = Regex("\\s+")

        /** Title, artist and length of a `youtube://video/…` song, to find it again elsewhere. */
        private data class SongHint(val title: String, val artist: String, val durationMs: Long)

        private const val MAX_SONG_HINTS = 1000
        private val songHints = object : LinkedHashMap<String, SongHint>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongHint>?) = size > MAX_SONG_HINTS
        }

        /**
         * Remembers what song a `youtube://video/…` URI is, so when YouTube refuses that video the
         * proxy can look for another upload of it by title and artist. Called as songs are queued.
         */
        fun rememberSong(uriString: String, title: String, artist: String, durationMs: Long) {
            if (!uriString.startsWith(VIDEO_URI_PREFIX) || title.isBlank()) return
            val videoId = uriString.removePrefix(VIDEO_URI_PREFIX)
            if (!YouTubeExtractor.isValidVideoId(videoId)) return
            synchronized(songHints) { songHints[videoId] = SongHint(title, artist, durationMs) }
        }

        private const val VIDEO_URI_PREFIX = "$SCHEME://video/"

        fun videoUri(videoId: String): String = VIDEO_URI_PREFIX + videoId

        fun searchUri(title: String, artist: String): String =
            "$SCHEME://search/" + Uri.encode("$artist $title".trim().take(MAX_QUERY_LENGTH))

        fun isYouTubeUri(uriString: String): Boolean = uriString.startsWith("$SCHEME://")
    }
}
