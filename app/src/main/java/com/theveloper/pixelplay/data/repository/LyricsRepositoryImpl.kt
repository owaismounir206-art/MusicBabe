package com.theveloper.pixelplay.data.repository

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.core.net.toUri
import com.google.gson.Gson
import com.kyant.taglib.TagLib
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.database.MusicDao
import com.theveloper.pixelplay.data.model.Lyrics
import com.theveloper.pixelplay.data.model.SyncedLine
import com.theveloper.pixelplay.data.model.LyricsSourcePreference
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.network.lyrics.LrcLibApiService
import com.theveloper.pixelplay.data.network.lyrics.LrcLibResponse
import com.theveloper.pixelplay.data.network.netease.NeteaseApiService
import com.theveloper.pixelplay.data.lyrics.KugouLyricsProvider
import com.theveloper.pixelplay.utils.LyricsImportSecurity
import com.theveloper.pixelplay.utils.LyricsImportValidationResult
import com.theveloper.pixelplay.utils.LogUtils
import com.theveloper.pixelplay.utils.LyricsUtils
import com.theveloper.pixelplay.utils.MultiLangRomanizer
import com.theveloper.pixelplay.utils.NetworkRetryUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val EMBEDDED_LYRICS_KEYS = listOf("LYRICS", "SYNCEDLYRICS", "TTML", "UNSYNCEDLYRICS")

private fun Lyrics.isValid(): Boolean = !synced.isNullOrEmpty() || !plain.isNullOrEmpty()

internal fun parseBestEmbeddedLyricsField(propertyMap: Map<String, Array<String>>?): Lyrics? {
    var firstPlainLyrics: Lyrics? = null

    EMBEDDED_LYRICS_KEYS.forEach { key ->
        propertyMap?.get(key).orEmpty().forEach { field ->
            if (field.isBlank()) return@forEach

            val parsedLyrics = LyricsUtils.parseLyrics(field)
            if (!parsedLyrics.isValid()) return@forEach

            val localLyrics = parsedLyrics.copy(areFromRemote = false)
            if (!localLyrics.synced.isNullOrEmpty()) return localLyrics
            if (firstPlainLyrics == null) firstPlainLyrics = localLyrics
        }
    }

    return firstPlainLyrics
}

/**
 * LyricsData for JSON disk cache (matches Rhythm's format)
 */
private data class LyricsData(
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val wordByWordLyrics: String? = null,
    /** [Lyrics.source]; missing in caches written before it existed. */
    val source: String? = null
) {
    fun hasLyrics(): Boolean =
        !plainLyrics.isNullOrBlank() ||
            !syncedLyrics.isNullOrBlank() ||
            !wordByWordLyrics.isNullOrBlank()
}

private data class RemoteSearchStrategy(
    val name: String,
    val request: suspend () -> Array<LrcLibResponse>?
)

private data class RemoteSearchBatch(
    val strategyName: String,
    val responses: List<LrcLibResponse>
)

private enum class RemoteLyricsMatchMode {
    AUTOMATIC,
    CANDIDATE
}

private data class RemoteLyricsMatch(
    val response: LrcLibResponse,
    val score: Int
)

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lrcLibApiService: LrcLibApiService,
    private val lyricsDao: com.theveloper.pixelplay.data.database.LyricsDao,
    private val okHttpClient: OkHttpClient,
    // Livello 3 del pipeline: NetEase reverse public lyrics API (no-auth, no API key).
    // Valore di default mantenuto per compatibilità con i test unitari esistenti.
    private val neteaseApiService: NeteaseApiService = NeteaseApiService(),
    // Livello 4: testi LRC da KuGou, l'ultima sorgente gratuita senza login.
    private val kugouLyricsProvider: KugouLyricsProvider = KugouLyricsProvider()
) : LyricsRepository {


    companion object {
        private const val TAG = "LyricsRepository"
        
        // Cache sizes (matching Rhythm)
        private const val MAX_LYRICS_CACHE_SIZE = 150
        
        // API rate limiting constants (matching Rhythm)
        private const val LRCLIB_MIN_DELAY = 100L
        private const val MAX_CALLS_PER_MINUTE = 30
        private const val AMLLDB_NCM_LYRICS_BASE_URL = "https://amlldb.bikonoo.com/lyrics/ncm-lyrics/"
        private const val NETWORK_RETRY_ATTEMPTS = 3
        private const val NETWORK_RETRY_INITIAL_DELAY_MS = 500L

        // Livello 2: timeout rigido per ogni strategia di chiamata a LrcLib (no-auth API).
        private const val LRCLIB_STRATEGY_TIMEOUT_MS = 3_500L

        // Livello 3: timeout e tolleranza durata per il fallback NetEase (/song/lyric).
        private const val NETEASE_LYRICS_TIMEOUT_MS = 3_500L
        private const val NETEASE_DURATION_TOLERANCE_MS = 6_000L

        private val BRACKETED_QUALIFIER_REGEX = Regex("""[\(\[\{\uFF08\uFF3B\uFF5B\u3010\u300E\u300C\u3014\u3008\u300A]([^)\]\}\uFF09\uFF3D\uFF5D\u3011\u300F\u300D\u3015\u3009\u300B]*)[\)\]\}\uFF09\uFF3D\uFF5D\u3011\u300F\u300D\u3015\u3009\u300B]""")
        private val FEATURE_QUALIFIER_REGEX = Regex("""\b(feat(?:uring)?|ft)\.?\b""", RegexOption.IGNORE_CASE)
        private val TITLE_SEPARATOR_REGEX = Regex("""\s*[-\u2013\u2014:\uFF0D\u00B7\u30FB]\s*""")
        private val TIMING_VARIANT_KEYWORDS = setOf(
            "remix",
            "mix",
            "mashup",
            "bootleg",
            "edit",
            "extended",
            "radio",
            "club",
            "vip",
            "dub",
            "live",
            "acoustic",
            "unplugged",
            "sped",
            "slowed",
            "nightcore",
            "instrumental",
            "karaoke",
            "cover",
            "demo",
            "version",
            "rework",
            "flip",
            "refix",
            "opening",
            "ending",
            "op",
            "ed",
            "theme",
            "tv",
            "size",
            "ver",
            "full",
            "movie",
            "ost",
            "soundtrack",
            "background",
            "bgm",
            "short",
            "long",
            "reprise",
            "intro",
            "outro",
            "medley",
            "bonus"
        )
        private val TITLE_DROP_QUALIFIERS = setOf(
            "explicit",
            "clean",
            "mono",
            "stereo",
            "official audio",
            "official video",
            "hi-res",
            "high-res",
            "mqa"
        )
        private val UNKNOWN_ARTISTS = setOf(
            "",
            "<unknown>",
            "unknown",
            "unknown artist",
            "various artists",
            "various"
        )
        private val ARTIST_CONNECTOR_TOKENS = setOf(
            "feat",
            "featuring",
            "ft",
            "and",
            "with",
            "x",
            "vs",
            "the"
        )
    }

    // Repository scope for background tasks
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Thread-safe LRU cache to avoid race conditions across concurrent lyrics requests.
    private val lyricsCache = LruCache<String, Lyrics>(MAX_LYRICS_CACHE_SIZE)

    // Thread-safe rate limiting state.
    private val lastApiCalls = ConcurrentHashMap<String, Long>()
    private val apiCallCounts = ConcurrentHashMap<String, RateLimitWindow>()

    // Gson for JSON cache
    private val gson = Gson()

    /**
     * Executes multiple remote search strategies in parallel and returns the first non-empty result set.
     * This keeps search responsive while preserving the existing "first useful strategy wins" behavior.
     */
    private suspend fun runSearchStrategiesFast(
        strategies: List<RemoteSearchStrategy>
    ): List<LrcLibResponse> = coroutineScope {
        if (strategies.isEmpty()) return@coroutineScope emptyList()

        val channel = Channel<RemoteSearchBatch>(capacity = strategies.size)
        val jobs = strategies.map { strategy ->
            launch {
                val responses = runCatching {
                    withNetworkRetry(operationName = "lrclib_strategy:${strategy.name}") {
                        // Livello 2: timeout rigido di 3.5s per la singola chiamata a LrcLib.
                        withTimeout(LRCLIB_STRATEGY_TIMEOUT_MS) { strategy.request() }
                    }
                }.getOrElse { error ->
                    Log.d(
                        TAG,
                        "Strategy ${strategy.name} failed after retries: ${error.message}"
                    )
                    null
                }
                    ?.toList()
                    .orEmpty()
                channel.trySend(
                    RemoteSearchBatch(
                        strategyName = strategy.name,
                        responses = responses
                    )
                )
            }
        }

        repeat(strategies.size) {
            val batch = channel.receive()
            if (batch.responses.isNotEmpty()) {
                Log.d(TAG, "Fast search hit from strategy: ${batch.strategyName} (${batch.responses.size} results)")
                jobs.forEach { it.cancel() }
                channel.close()
                return@coroutineScope batch.responses.distinctBy { it.id }
            }
        }

        channel.close()
        emptyList()
    }

    private suspend fun <T> withNetworkRetry(
        operationName: String,
        maxAttempts: Int = NETWORK_RETRY_ATTEMPTS,
        initialDelayMs: Long = NETWORK_RETRY_INITIAL_DELAY_MS,
        shouldRetry: (Throwable) -> Boolean = { it is IOException || (it is HttpException && (it.code() == 429 || it.code() >= 500)) },
        block: suspend () -> T
    ): T {
        return NetworkRetryUtils.withNetworkRetry(
            operationName = operationName,
            maxAttempts = maxAttempts,
            initialDelayMs = initialDelayMs,
            shouldRetry = shouldRetry,
            onRetry = { attempt, attempts, throwable ->
                Log.d(
                    TAG,
                    "Retrying $operationName after failure ($attempt/$attempts): ${throwable.message}"
                )
            },
            block = block
        )
    }

    private fun Int.isRetryableHttpStatusCode(): Boolean {
        return this == 429 || this in 500..599
    }

    /**
     * Calculate delay needed before next API call (matching Rhythm)
     */
    private data class RateLimitWindow(
        val windowStartMillis: Long,
        val count: Int
    )

    private fun calculateApiDelay(apiName: String, currentTime: Long): Long {
        val lastCall = lastApiCalls[apiName] ?: 0L
        val minDelay = when (apiName.lowercase()) {
            "lrclib" -> LRCLIB_MIN_DELAY
            else -> 250L
        }

        val timeSinceLastCall = currentTime - lastCall
        if (timeSinceLastCall < minDelay) {
            return minDelay - timeSinceLastCall
        }

        // Check if we're making too many calls in the current fixed 60s window
        val window = apiCallCounts[apiName]
        val callsInLastMinute = if (window != null && (currentTime - window.windowStartMillis) < 60000L) {
            window.count
        } else {
            0
        }
        if (callsInLastMinute >= MAX_CALLS_PER_MINUTE) {
            // Exponential backoff
            return minDelay * 2
        }

        return 0L
    }

    /**
     * Update last API call timestamp (matching Rhythm)
     */
    private fun updateLastApiCall(apiName: String, timestamp: Long) {
        lastApiCalls[apiName] = timestamp

        val currentWindow = apiCallCounts[apiName]
        val updatedWindow = if (currentWindow == null || (timestamp - currentWindow.windowStartMillis) >= 60000L) {
            RateLimitWindow(
                windowStartMillis = timestamp,
                count = 1
            )
        } else {
            currentWindow.copy(count = currentWindow.count + 1)
        }
        apiCallCounts[apiName] = updatedWindow
    }

    /**
     * Main lyrics fetching method with source preference support (matching Rhythm)
     */
    override suspend fun getLyrics(
        song: Song,
        sourcePreference: LyricsSourcePreference,
        forceRefresh: Boolean
    ): Lyrics? = withContext(Dispatchers.IO) {
        val cacheKey = generateCacheKey(song.id)
        val isNeteaseTrack = isNeteaseSong(song)
        
        Log.d(TAG, "===== FETCH LYRICS START: ${song.displayArtist} - ${song.title} (forceRefresh=$forceRefresh, source=$sourcePreference) =====")

        // Check in-memory cache unless force refresh (early return - matching Rhythm)
        if (!forceRefresh && !isNeteaseTrack) {
            lyricsCache.get(cacheKey)?.let { cached ->
                Log.d(TAG, "===== RETURNING IN-MEMORY CACHED LYRICS =====")
                return@withContext cached
            }
            Log.d(TAG, "===== NO IN-MEMORY CACHE HIT, proceeding to fetch =====")
        } else if (!forceRefresh && isNeteaseTrack) {
            Log.d(TAG, "===== BYPASSING IN-MEMORY CACHE FOR NETEASE TRACK =====")
        } else {
            Log.d(TAG, "===== FORCE REFRESH - BYPASSING IN-MEMORY CACHE =====")
        }

        if (!forceRefresh) {
            loadStoredLyrics(song, cacheKey, includeMemoryCache = false)?.let { stored ->
                lyricsCache.put(cacheKey, stored.first)
                Log.d(TAG, "===== RETURNING STORED LYRICS WITHOUT REMOTE FETCH =====")
                return@withContext stored.first
            }
        }

        // Define source fetchers (matching Rhythm pattern)
        val fetchFromLocal: suspend () -> Lyrics? = {
            findLocalLyricsFile(song)
        }

        val fetchFromEmbedded: suspend () -> Lyrics? = {
            loadEmbeddedLyricsFromMetadata(song)
        }

        val fetchFromAPI: suspend () -> Lyrics? = {
            fetchLyricsFromAPI(song)
        }

        val fetchWordTimed: suspend () -> Lyrics? = { fetchWordTimedLyrics(song) }

        // Livello 3: NetEase reverse public lyrics scraper (no-auth, no API key, fail-safe).
        val fetchFromNetease: suspend () -> Lyrics? = {
            fetchFromNeteaseLyrics(song)
        }

        // Livello 4: KuGou lyrics scraper (free, no login required)
        val fetchFromKugou: suspend () -> Lyrics? = {
            fetchFromKugouLyrics(song)
        }

        // Try sources in order based on preference, with fallback.
        // Remote lyrics resolution follows: local sidecar -> embedded ID3 -> LrcLib -> NetEase -> KuGou.
        val sourceFetchers: List<Pair<String, suspend () -> Lyrics?>> = when (sourcePreference) {
            LyricsSourcePreference.API_FIRST -> listOf(
                "WordTimed" to fetchWordTimed,
                "API" to fetchFromAPI,
                "NetEase" to fetchFromNetease,
                "KuGou" to fetchFromKugou,
                "Embedded" to fetchFromEmbedded,
                "Local" to fetchFromLocal
            )
            LyricsSourcePreference.EMBEDDED_FIRST -> listOf(
                "Embedded" to fetchFromEmbedded,
                "Local" to fetchFromLocal,
                "WordTimed" to fetchWordTimed,
                "API" to fetchFromAPI,
                "NetEase" to fetchFromNetease,
                "KuGou" to fetchFromKugou
            )
            LyricsSourcePreference.LOCAL_FIRST -> listOf(
                "Local" to fetchFromLocal,
                "Embedded" to fetchFromEmbedded,
                "WordTimed" to fetchWordTimed,
                "API" to fetchFromAPI,
                "NetEase" to fetchFromNetease,
                "KuGou" to fetchFromKugou
            )
        }

        // Try each source in order. If synced lyrics are found, return immediately.
        // If only plain lyrics are found, hold as fallback to allow lower tiers (e.g. NetEase) to find synced lyrics.
        var fallbackPlainLyrics: Lyrics? = null
        var fallbackPlainSourceName: String? = null

        for ((sourceName, fetcher) in sourceFetchers) {
            try {
                val lyrics = fetcher()
                if (lyrics != null && lyrics.isValid()) {
                    val isRemoteSource = sourceName == "API" || sourceName == "NetEase" || sourceName == "KuGou" || sourceName == "WordTimed" || lyrics.areFromRemote

                    if (!lyrics.synced.isNullOrEmpty()) {
                        Log.d(TAG, "Found synced lyrics from $sourceName for: ${song.displayArtist} - ${song.title}")

                        lyricsCache.put(cacheKey, lyrics)
                        if (isRemoteSource) {
                            saveLocalLyricsJson(song, lyrics)
                            writeSidecarLrcForRemote(song, lyrics)
                        }
                        return@withContext lyrics
                    } else if (fallbackPlainLyrics == null && !lyrics.plain.isNullOrEmpty()) {
                        Log.d(TAG, "Found plain lyrics from $sourceName for: ${song.displayArtist} - ${song.title}. Keeping as fallback.")
                        fallbackPlainLyrics = lyrics
                        fallbackPlainSourceName = sourceName
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error fetching from source $sourceName: ${e.message}")
                // Continue to next source
            }
        }

        // Livello extra senza login: KuGou restituisce LRC sincronizzato anche per i brani
        // che LRCLIB non ha e che NetEase espone solo agli utenti con account. Gira solo
        // quando nessun provider ha trovato niente, così chi ha già i testi non aspetta.
        if (fallbackPlainLyrics == null) {
            runCatching { fetchFromKugouLyrics(song) }.getOrNull()?.let { kugouLyrics ->
                lyricsCache.put(cacheKey, kugouLyrics)
                saveLocalLyricsJson(song, kugouLyrics)
                writeSidecarLrcForRemote(song, kugouLyrics)
                Log.d(TAG, "Kugou lyrics resolved for: ${song.displayArtist} - ${song.title}")
                return@withContext kugouLyrics
            }
        }

        // Se nessun provider ha restituito testi sincronizzati, emetti il testo plain senza inventare timestamp
        if (fallbackPlainLyrics != null) {
            Log.d(TAG, "Using plain lyrics fallback from $fallbackPlainSourceName for: ${song.displayArtist} - ${song.title}")
            lyricsCache.put(cacheKey, fallbackPlainLyrics)
            val isRemoteSource = fallbackPlainSourceName == "API" || fallbackPlainSourceName == "NetEase" || fallbackPlainSourceName == "KuGou" || fallbackPlainLyrics.areFromRemote
            if (isRemoteSource) {
                saveLocalLyricsJson(song, fallbackPlainLyrics)
            }
            return@withContext fallbackPlainLyrics
        }

        // No lyrics found from any source
        Log.d(TAG, "No lyrics found from any source for: ${song.displayArtist} - ${song.title}")
        return@withContext null
    }

    override suspend fun getStoredLyrics(song: Song): Pair<Lyrics, String>? = withContext(Dispatchers.IO) {
        val cacheKey = generateCacheKey(song.id)
        loadStoredLyrics(song, cacheKey, includeMemoryCache = true)?.also { stored ->
            lyricsCache.put(cacheKey, stored.first)
        }
    }

    /**
     * Fetches lyrics from LRCLIB API with rate limiting (matching Rhythm)
     */
    private suspend fun fetchLyricsFromAPI(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val isNetease = isNeteaseSong(song)

        if (isNetease) {
            val amlLyrics = fetchFromAmlldb(song)
            if (amlLyrics != null) {
                Log.d(TAG, "===== LOADED WORD-BY-WORD LYRICS FROM AMLLDB =====")
                return@withContext amlLyrics
            }
            Log.d(TAG, "AMLLDB unavailable for Netease song, falling back to cache/LRCLIB")
        }

        // Check JSON disk cache first (matching Rhythm)
        val cachedJson = loadLocalLyricsJson(song)
        if (cachedJson != null) {
            Log.d(TAG, "===== LOADED LYRICS FROM JSON DISK CACHE =====")
            return@withContext cachedJson
        }

        // Apply rate limiting
        val currentTime = System.currentTimeMillis()
        val delayNeeded = calculateApiDelay("lrclib", currentTime)
        if (delayNeeded > 0) {
            Log.d(TAG, "Rate limiting: waiting ${delayNeeded}ms before API call")
            delay(delayNeeded)
        }
        updateLastApiCall("lrclib", System.currentTimeMillis())

        try {
            val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
            if (cleanTitle.isBlank()) return@withContext null

            val songDurationSec = (song.duration / 1000).toInt()
            var matchedResponse: LrcLibResponse? = null

            // 1. Tenta la chiamata esatta: GET /api/get?track_name={cleanTitle}&artist_name={cleanArtist}&duration={durationSec}
            if (songDurationSec > 0) {
                val exactResponse = runCatching {
                    withNetworkRetry(operationName = "lrclib_get_exact") {
                        lrcLibApiService.getLyrics(
                            trackName = cleanTitle,
                            artistName = cleanArtist,
                            albumName = null,
                            duration = songDurationSec
                        )
                    }
                }.getOrNull()

                if (exactResponse != null && !exactResponse.syncedLyrics.isNullOrBlank()) {
                    matchedResponse = exactResponse
                } else if (exactResponse != null && !exactResponse.plainLyrics.isNullOrBlank()) {
                    matchedResponse = exactResponse
                }
            }

            // 2. Se restituisce 404 o non ha syncedLyrics, chiama immediatamente l'endpoint di ricerca flessibile:
            // GET /api/search?track_name={cleanTitle}&artist_name={cleanArtist}
            if (matchedResponse == null || matchedResponse.syncedLyrics.isNullOrBlank()) {
                val searchResults = runCatching {
                    withNetworkRetry(operationName = "lrclib_search_flexible") {
                        lrcLibApiService.searchLyrics(
                            trackName = cleanTitle,
                            artistName = cleanArtist
                        )
                    }?.toList().orEmpty()
                }.getOrNull().orEmpty()

                // 3. Ispeziona l'array JSON restituito:
                // - Filtra solo gli elementi aventi syncedLyrics != null e non vuoto.
                // - Scegli la traccia la cui duration rientra in una tolleranza di ±6 secondi rispetto alla durata del file audio.
                // - Se esistono più candidati, scegli quello con la durata più vicina.
                val songDurationDbl = song.duration / 1000.0
                val syncedCandidates = searchResults.filter { !it.syncedLyrics.isNullOrBlank() }

                val bestSynced = if (songDurationDbl > 0) {
                    syncedCandidates
                        .filter { abs(it.duration - songDurationDbl) <= 6.0 }
                        .minByOrNull { abs(it.duration - songDurationDbl) }
                } else {
                    syncedCandidates.firstOrNull()
                }

                if (bestSynced != null) {
                    matchedResponse = bestSynced
                } else if (matchedResponse == null) {
                    // Fallback: cerca candidati plain (tolleranza ±6s)
                    val plainCandidates = searchResults.filter { !it.plainLyrics.isNullOrBlank() }
                    val bestPlain = if (songDurationDbl > 0) {
                        plainCandidates
                            .filter { abs(it.duration - songDurationDbl) <= 6.0 }
                            .minByOrNull { abs(it.duration - songDurationDbl) }
                    } else {
                        plainCandidates.firstOrNull()
                    }
                    if (bestPlain != null) {
                        matchedResponse = bestPlain
                    }
                }
            }

            // Fallback secondario: se ancora nessun testo trovato, prova strategie estese (combined_query, romanized, smart_title)
            if (matchedResponse == null) {
                val fallbackStrategies = buildList {
                    add(
                        RemoteSearchStrategy("combined_query") {
                            lrcLibApiService.searchLyrics(query = "$cleanArtist $cleanTitle")
                        }
                    )
                    if (MultiLangRomanizer.isScriptThatNeedsRomanization(cleanTitle)) {
                        val romanTitle = romanizeForMatch(cleanTitle)
                        if (romanTitle != cleanTitle) {
                            add(
                                RemoteSearchStrategy("romanized_track") {
                                    lrcLibApiService.searchLyrics(trackName = romanTitle, artistName = cleanArtist)
                                }
                            )
                        }
                    }
                    val smartTitle = cleanTitleSmart(cleanTitle)
                    if (smartTitle != cleanTitle && smartTitle.isNotBlank()) {
                        add(
                            RemoteSearchStrategy("smart_track_only") {
                                lrcLibApiService.searchLyrics(trackName = smartTitle)
                            }
                        )
                    }
                }
                val extraResults = runSearchStrategiesFast(fallbackStrategies)
                if (extraResults.isNotEmpty()) {
                    val songDurationDbl = song.duration / 1000.0
                    val syncedCandidates = extraResults.filter { !it.syncedLyrics.isNullOrBlank() }
                    val bestSynced = if (songDurationDbl > 0) {
                        syncedCandidates
                            .filter { abs(it.duration - songDurationDbl) <= 6.0 }
                            .minByOrNull { abs(it.duration - songDurationDbl) }
                    } else {
                        syncedCandidates.firstOrNull()
                    }
                    if (bestSynced != null) {
                        matchedResponse = bestSynced
                    } else {
                        val plainCandidates = extraResults.filter { !it.plainLyrics.isNullOrBlank() }
                        matchedResponse = if (songDurationDbl > 0) {
                            plainCandidates
                                .filter { abs(it.duration - songDurationDbl) <= 6.0 }
                                .minByOrNull { abs(it.duration - songDurationDbl) }
                        } else {
                            plainCandidates.firstOrNull()
                        }
                    }
                }
            }

            if (matchedResponse != null) {
                val rawLyrics = matchedResponse.syncedLyrics ?: matchedResponse.plainLyrics
                if (!rawLyrics.isNullOrBlank()) {
                    val parsedLyrics = LyricsUtils.parseLyrics(rawLyrics)
                        .copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.LRCLIB)
                    if (parsedLyrics.isValid()) {
                        Log.d(TAG, "LRCLIB lyrics found - Synced: ${!matchedResponse.syncedLyrics.isNullOrBlank()}, Plain: ${!matchedResponse.plainLyrics.isNullOrBlank()}")

                        // Save to database
                        try {
                            lyricsDao.insert(
                                com.theveloper.pixelplay.data.database.LyricsEntity(
                                    songId = song.id.toLong(),
                                    content = rawLyrics,
                                    isSynced = !matchedResponse.syncedLyrics.isNullOrBlank(),
                                    source = "remote"
                                )
                            )
                        } catch (e: NumberFormatException) {
                            Log.w(TAG, "Skipping database save for non-numeric song ID: ${song.id} (possible streaming or external source). Lyrics will be cached in JSON.")
                        }

                        return@withContext parsedLyrics
                    }
                }
            }

            return@withContext null
        } catch (e: Exception) {
            Log.e(TAG, "LRCLIB lyrics fetch failed: ${e.message}", e)
            return@withContext null
        }
    }

    /**
     * Livello 3 del pipeline lyrics: NetEase Cloud Music reverse public API (no-auth, no API key).
     *
     * 1. Cerca la traccia su NetEase (`/api/cloudsearch/pc`) ripulendo il titolo da feat./parentesi
     *    e accettando solo corrispondenze con durata congruente (tolleranza ±6s).
     * 2. Recupera i testi sincronizzati (lrc) e le eventuali traduzioni (tlyric) tramite
     *    l'endpoint pubblico `/song/lyric`: la concatenazione di lrc + tlyric permette al
     *    parser LRC di accoppiare le traduzioni per timestamp identico.
     *
     * @return I testi sincronizzati parsati, o null se il livello fallisce.
     */
    /** NetEase song id of [song]: same title and a length within 15 s. */
    private suspend fun searchNeteaseSongId(query: String, cleanTitle: String, targetDurationMs: Long): Long? {
        val searchRaw = withTimeout(NETEASE_LYRICS_TIMEOUT_MS) { neteaseApiService.searchSongs(query, 10) }
        val songsArray = JSONObject(searchRaw).optJSONObject("result")?.optJSONArray("songs")
            ?: return null

        val normalizedTitle = normalizeForMatch(cleanTitle)
        var bestSongId = -1L
        var bestDurationDelta = Long.MAX_VALUE

        for (i in 0 until songsArray.length()) {
            val item = songsArray.optJSONObject(i) ?: continue
            val candidateNorm = normalizeForMatch(item.optString("name", ""))
            if (normalizedTitle.isBlank()) continue
            val isTitleMatch = candidateNorm == normalizedTitle ||
                candidateNorm.contains(normalizedTitle) ||
                normalizedTitle.contains(candidateNorm) ||
                (candidateNorm.split(" ").take(2) == normalizedTitle.split(" ").take(2))
            if (!isTitleMatch) continue

            val candidateDurationMs = item.optLong("dt", 0L)
            if (targetDurationMs > 0 && candidateDurationMs > 0 &&
                abs(candidateDurationMs - targetDurationMs) > 15_000L
            ) continue

            val delta = if (targetDurationMs > 0 && candidateDurationMs > 0) {
                abs(candidateDurationMs - targetDurationMs)
            } else 0L
            if (delta < bestDurationDelta) {
                bestDurationDelta = delta
                bestSongId = item.optLong("id", -1L)
            }
        }
        return bestSongId.takeIf { it > 0L }
    }

    /**
     * Lyrics with the real time of every word, for any song: the song is found on NetEase, then
     * its word-timed lyrics come from AMLL TTML DB (hand-made) or from NetEase's own "yrc".
     * Returns null when only line timings exist, so the line-level sources take over.
     */
    private suspend fun fetchWordTimedLyrics(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        try {
            val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
            if (cleanTitle.isBlank()) return@withContext null
            val query = listOf(cleanArtist, cleanTitle).filter { it.isNotBlank() }.joinToString(" ")
            val id = runCatching { searchNeteaseSongId(query, cleanTitle, song.duration) }.getOrNull() ?: return@withContext null
            fetchAmlldbById(id)?.takeIf { it.hasWordTimings() }?.let { return@withContext it }
            fetchFromNeteaseLyrics(song)?.takeIf { it.hasWordTimings() }
        } catch (e: Exception) {
            Log.d(TAG, "Word-timed lyrics lookup failed for '${song.title}': ${e.message}")
            null
        }
    }

    private fun Lyrics.hasWordTimings(): Boolean =
        synced.orEmpty().count { !it.words.isNullOrEmpty() } >= 3

    private suspend fun fetchFromNeteaseLyrics(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        try {
            val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
            if (cleanTitle.isBlank()) return@withContext null

            val query = listOf(cleanArtist, cleanTitle)
                .filter { it.isNotBlank() }
                .joinToString(" ")

            val bestSongId = searchNeteaseSongId(query, cleanTitle, song.duration) ?: return@withContext null

            val lyricRaw = withTimeout(NETEASE_LYRICS_TIMEOUT_MS) { neteaseApiService.getLyrics(bestSongId) }
            val lyricRoot = JSONObject(lyricRaw)
            val lrc = lyricRoot.optJSONObject("lrc")?.optString("lyric", "") ?: ""
            val translatedLrc = lyricRoot.optJSONObject("tlyric")?.optString("lyric", "") ?: ""
            if (lrc.isBlank()) return@withContext null

            val combined = if (translatedLrc.isNotBlank()) "$lrc\n$translatedLrc" else lrc
            var parsed = LyricsUtils.parseLyrics(combined)
                .copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.NETEASE)
            if (!parsed.isValid()) return@withContext null

            // Real per-word timings ("yrc"), already requested by getLyrics: prefer them when present,
            // keeping the translations paired by time from the line-level lyrics.
            val yrc = lyricRoot.optJSONObject("yrc")?.optString("lyric", "") ?: ""
            val wordLines = if (yrc.isNotBlank()) {
                runCatching { com.theveloper.pixelplay.utils.NeteaseYrcParser.parse(yrc) }.getOrDefault(emptyList())
            } else emptyList()
            if (wordLines.size >= 3) {
                val lineLevel = parsed.synced.orEmpty()
                val merged = wordLines.map { wl ->
                    val match = lineLevel.minByOrNull { abs(it.time - wl.time) }
                        ?.takeIf { abs(it.time - wl.time) <= 1_000 }
                    wl.copy(translation = match?.translation, romanization = match?.romanization)
                }
                parsed = parsed.copy(synced = merged)
            }

            Log.d(TAG, "===== FOUND NETEASE LYRICS (songId=$bestSongId) for: ${song.title} =====")
            parsed
        } catch (e: Exception) {
            Log.d(TAG, "NetEase lyrics fallback failed for '${song.title}': ${e.message}")
            null
        }
    }

    /**
     * Livello 4 del pipeline lyrics: testi LRC da KuGou ([KugouLyricsProvider], API pubbliche
     * senza chiavi). Copre i brani che LRCLIB non ha e che NetEase espone solo agli utenti
     * con account, cioè il caso più frequente quando i testi "non si trovano".
     */
    private suspend fun fetchFromKugouLyrics(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        try {
            val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
            if (cleanTitle.isBlank()) return@withContext null

            val rawLrc = kugouLyricsProvider.fetchLrc(cleanTitle, cleanArtist, song.duration)
                ?: return@withContext null
            val parsed = LyricsUtils.parseLyrics(rawLrc).copy(
                areFromRemote = true,
                source = com.theveloper.pixelplay.data.model.LyricsProvider.KUGOU
            )
            if (!parsed.isValid()) return@withContext null

            Log.d(TAG, "===== FOUND KUGOU LYRICS for: ${song.title} =====")
            parsed
        } catch (e: Exception) {
            Log.d(TAG, "KuGou lyrics fallback failed for '${song.title}': ${e.message}")
            null
        }
    }

    /**
     * Scrive il file sidecar `.lrc` accanto al file audio locale per i testi sincronizzati
     * recuperati da remoto (Livelli 2/3), così da servire il Livello 1 (cache a costo zero)
     * per tutte le richieste future dello stesso brano.
     */
    private fun writeSidecarLrcForRemote(song: Song, lyrics: Lyrics) {
        if (lyrics.synced.isNullOrEmpty()) return
        if (song.path.isBlank()) return
        runCatching { LyricsUtils.writeSidecarLrcFile(song.path, lyrics) }
            .onFailure { Log.w(TAG, "Could not write sidecar .lrc for '${song.title}': ${it.message}") }
    }

    private fun hasLyrics(response: LrcLibResponse): Boolean =
        !response.plainLyrics.isNullOrBlank() || !response.syncedLyrics.isNullOrBlank()

    private fun hasSyncedLyrics(response: LrcLibResponse): Boolean =
        !response.syncedLyrics.isNullOrBlank()

    private fun rankRemoteLyricsMatches(
        song: Song,
        responses: List<LrcLibResponse>,
        mode: RemoteLyricsMatchMode
    ): List<RemoteLyricsMatch> {
        val songDurationSeconds = song.duration / 1000.0
        if (songDurationSeconds <= 0.0) return emptyList()

        return responses
            .mapNotNull { response ->
                val score = remoteLyricsMatchScore(
                    song = song,
                    response = response,
                    mode = mode,
                    songDurationSeconds = songDurationSeconds
                ) ?: return@mapNotNull null
                RemoteLyricsMatch(response, score)
            }
            .sortedWith(
                compareByDescending<RemoteLyricsMatch> { it.score }
                    .thenByDescending { hasSyncedLyrics(it.response) }
                    .thenBy { abs(it.response.duration - songDurationSeconds) }
            )
    }

    private fun remoteLyricsMatchScore(
        song: Song,
        response: LrcLibResponse,
        mode: RemoteLyricsMatchMode,
        songDurationSeconds: Double
    ): Int? {
        if (!hasLyrics(response) || response.duration <= 0.0) return null
        if (!variantDescriptorsCompatible(song, response)) return null

        val hasSynced = hasSyncedLyrics(response)
        val durationTolerance = remoteDurationToleranceSeconds(songDurationSeconds, hasSynced, mode)
        val durationDiff = abs(response.duration - songDurationSeconds)
        if (durationDiff > durationTolerance) return null

        val titleScore = titleMatchScore(song.title, response.name, mode) ?: return null
        val artistScore = artistMatchScore(song.displayArtist, response.artistName)
        if (!isUnknownArtist(song.displayArtist) && artistScore == null) return null

        val durationScore = (durationTolerance - durationDiff).coerceAtLeast(0.0).toInt()
        val syncedScore = if (hasSynced) 10 else 0
        return titleScore + (artistScore ?: 0) + durationScore + syncedScore
    }

    private fun remoteDurationToleranceSeconds(
        songDurationSeconds: Double,
        hasSyncedLyrics: Boolean,
        mode: RemoteLyricsMatchMode
    ): Double {
        return when (mode) {
            RemoteLyricsMatchMode.AUTOMATIC -> {
                if (hasSyncedLyrics) {
                    (songDurationSeconds * 0.02).coerceIn(5.0, 8.0)
                } else {
                    (songDurationSeconds * 0.04).coerceIn(8.0, 15.0)
                }
            }
            RemoteLyricsMatchMode.CANDIDATE -> 15.0
        }
    }

    private fun titleMatchScore(songTitle: String, responseTitle: String, mode: RemoteLyricsMatchMode): Int? {
        val songBase = baseTitleForMatching(songTitle)
        val responseBase = baseTitleForMatching(responseTitle)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 70

        // Attempt Romanized match for non-Latin scripts
        if (MultiLangRomanizer.isScriptThatNeedsRomanization(songBase) || 
            MultiLangRomanizer.isScriptThatNeedsRomanization(responseBase)) {
            val songRoman = normalizeForMatch(romanizeForMatch(songBase))
            val responseRoman = normalizeForMatch(romanizeForMatch(responseBase))
            if (songRoman == responseRoman && songRoman.isNotBlank()) return 65
        }

        val songTokens = matchTokens(songBase)
        val responseTokens = matchTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        if (songTokens.size == 1 || responseTokens.size == 1) {
            if (songTokens == responseTokens) return 60
            
            // Fuzzy match for single token CJK: if one contains the other
            val s1 = songBase.replace(" ", "")
            val s2 = responseBase.replace(" ", "")
            if (s1.isNotBlank() && s2.isNotBlank()) {
                if (s1.contains(s2) || s2.contains(s1)) return 55
            }
            
            return null
        }

        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return if (mode == RemoteLyricsMatchMode.AUTOMATIC) 58 else 54
        }

        val overlap = songTokens.intersect(responseTokens).size
        val songCoverage = overlap.toDouble() / songTokens.size
        val responseCoverage = overlap.toDouble() / responseTokens.size
        val requiredSongCoverage = if (mode == RemoteLyricsMatchMode.AUTOMATIC) 0.85 else 0.75
        val requiredResponseCoverage = if (mode == RemoteLyricsMatchMode.AUTOMATIC) 0.70 else 0.55

        return if (songCoverage >= requiredSongCoverage && responseCoverage >= requiredResponseCoverage) {
            45
        } else {
            null
        }
    }

    private fun artistMatchScore(songArtist: String, responseArtist: String): Int? {
        if (isUnknownArtist(songArtist)) return 0

        val songBase = normalizeForMatch(songArtist)
        val responseBase = normalizeForMatch(responseArtist)
        if (songBase.isBlank() || responseBase.isBlank()) return null

        if (songBase == responseBase) return 30
        
        // Attempt Romanized match
        if (MultiLangRomanizer.isScriptThatNeedsRomanization(songBase) || 
            MultiLangRomanizer.isScriptThatNeedsRomanization(responseBase)) {
            val songRoman = normalizeForMatch(romanizeForMatch(songBase))
            val responseRoman = normalizeForMatch(romanizeForMatch(responseBase))
            if (songRoman == responseRoman && songRoman.isNotBlank()) return 28
        }

        if (containsWholePhrase(responseBase, songBase) || containsWholePhrase(songBase, responseBase)) {
            return 22
        }

        val songTokens = artistTokens(songBase)
        val responseTokens = artistTokens(responseBase)
        if (songTokens.isEmpty() || responseTokens.isEmpty()) return null

        val overlap = songTokens.intersect(responseTokens).size
        val smallerArtistCoverage = overlap.toDouble() / minOf(songTokens.size, responseTokens.size)
        return if (smallerArtistCoverage >= 0.5) 12 else null
    }

    private fun variantDescriptorsCompatible(song: Song, response: LrcLibResponse): Boolean {
        val songVariants = timingVariantTokens(song.title) + timingVariantTokensFromFileName(song)
        val responseVariants = timingVariantTokens(response.name)

        if (songVariants.isEmpty()) {
            return responseVariants.isEmpty()
        }

        return responseVariants == songVariants
    }

    private fun baseTitleForMatching(title: String): String {
        var base = title.replace(Regex("""^\s*\d{1,3}\s*[\._-]\s+"""), "")

        base = BRACKETED_QUALIFIER_REGEX.replace(base) { match ->
            val qualifier = match.groupValues.getOrNull(1).orEmpty()
            if (shouldDropTitleQualifier(qualifier)) " " else " $qualifier "
        }

        var parts = TITLE_SEPARATOR_REGEX.split(base)
        while (parts.size > 1 && shouldDropTitleQualifier(parts.last())) {
            parts = parts.dropLast(1)
        }

        return normalizeForMatch(parts.joinToString(" "))
    }

    private fun shouldDropTitleQualifier(value: String): Boolean {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return true
        return FEATURE_QUALIFIER_REGEX.containsMatchIn(value) ||
            timingVariantTokens(value).isNotEmpty() ||
            normalized in TITLE_DROP_QUALIFIERS
    }

    private fun timingVariantTokens(value: String): Set<String> {
        val normalized = normalizeForMatch(value)
        if (normalized.isBlank()) return emptySet()

        val tokens = matchTokens(normalized)
        val variants = tokens
            .filter { it in TIMING_VARIANT_KEYWORDS }
            .toMutableSet()

        if (Regex("""\bmash\s+up\b""").containsMatchIn(normalized)) {
            variants += "mashup"
        }
        if ("versus" in tokens || "vs" in tokens) {
            variants += "mashup"
        }

        return variants
    }

    private fun timingVariantTokensFromFileName(song: Song): Set<String> {
        val fileName = songFileName(song)
        if (fileName.isBlank()) return emptySet()

        val variants = BRACKETED_QUALIFIER_REGEX
            .findAll(fileName)
            .flatMap { match -> timingVariantTokens(match.groupValues.getOrNull(1).orEmpty()) }
            .toMutableSet()

        val titleBase = baseTitleForMatching(song.title)
        if (titleBase.isBlank()) return variants

        TITLE_SEPARATOR_REGEX.split(fileName).forEach { part ->
            val normalizedPart = normalizeForMatch(part)
            if (normalizedPart.startsWith("$titleBase ")) {
                variants += timingVariantTokens(normalizedPart.removePrefix(titleBase).trim())
            }
        }

        return variants
    }

    private fun songFileName(song: Song): String {
        if (song.path.isBlank()) return ""
        return runCatching { File(song.path).nameWithoutExtension }.getOrDefault("")
    }

    private fun artistTokens(normalizedArtist: String): Set<String> =
        matchTokens(normalizedArtist)
            .filterNot { it in ARTIST_CONNECTOR_TOKENS }
            .toSet()

    private fun matchTokens(normalizedValue: String): Set<String> =
        normalizedValue
            .split(' ')
            .filter { it.isNotBlank() }
            .toSet()

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return false
        return Regex("""(?:^|\s)${Regex.escape(needle)}(?:\s|$)""").containsMatchIn(haystack)
    }

    private fun normalizeForMatch(value: String): String {
        val withoutDiacritics = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")

        return withoutDiacritics
            .replace("&", " and ")
            .replace(Regex("""[\u2019'`]"""), "")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")
    }

    private fun isUnknownArtist(value: String): Boolean =
        normalizeForMatch(value) in UNKNOWN_ARTISTS

    private fun isNeteaseSong(song: Song): Boolean =
        song.neteaseId != null || song.contentUriString.startsWith("netease://")

    private fun resolveNeteaseSongId(song: Song): Long? {
        song.neteaseId?.let { return it }
        if (!song.contentUriString.startsWith("netease://")) return null
        return Uri.parse(song.contentUriString).host?.toLongOrNull()
    }

    private suspend fun fetchFromAmlldb(song: Song): Lyrics? =
        resolveNeteaseSongId(song)?.let { fetchAmlldbById(it) }

    private suspend fun fetchAmlldbById(neteaseSongId: Long): Lyrics? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$AMLLDB_NCM_LYRICS_BASE_URL$neteaseSongId")
            .get()
            .build()

        try {
            val ttml = withNetworkRetry(
                operationName = "amlldb_fetch:$neteaseSongId",
                shouldRetry = { throwable -> throwable is IOException }
            ) {
                okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> response.body.string()
                        response.code.isRetryableHttpStatusCode() ->
                            throw IOException("AMLLDB HTTP ${response.code} for songId=$neteaseSongId")
                        else -> ""
                    }
                }
            }

            if (ttml.isBlank() || ttml.contains("歌词不存在")) return@withContext null
            val lrc = convertAmlTtmlToLrc(ttml) ?: return@withContext null
            val parsed = LyricsUtils.parseLyrics(lrc)
            if (!parsed.isValid()) return@withContext null
            return@withContext parsed.copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.AMLL)
        } catch (e: Exception) {
            Log.w(TAG, "AMLLDB fetch failed for $neteaseSongId: ${e.message}")
            return@withContext null
        }
    }

    private fun convertAmlTtmlToLrc(ttml: String): String? {
        val lineRegex = Regex(
            "<p\\b[^>]*\\bbegin=\"([^\"]+)\"[^>]*>(.*?)</p>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val spanRegex = Regex(
            "<span\\b([^>]*)>(.*?)</span>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val beginAttrRegex = Regex("\\bbegin=\"([^\"]+)\"")
        val roleAttrRegex = Regex("\\bttm:role=\"([^\"]+)\"")

        val lrcLines = mutableListOf<String>()
        lineRegex.findAll(ttml).forEach { lineMatch ->
            val lineStartMs = parseTtmlTimeToMs(lineMatch.groupValues[1]) ?: return@forEach
            var inner = lineMatch.groupValues[2]
            val markerRegex = Regex("§§TS\\(([^)]+)\\)§§")

            inner = spanRegex.replace(inner) { spanMatch ->
                val attributes = spanMatch.groupValues[1]
                val role = roleAttrRegex.find(attributes)?.groupValues?.getOrNull(1)?.lowercase()
                if (role == "x-roman") {
                    return@replace ""
                }
                val wordStartMs = beginAttrRegex
                    .find(attributes)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.let(::parseTtmlTimeToMs)
                val text = decodeXmlEntities(spanMatch.groupValues[2])

                if (wordStartMs == null) {
                    // Keep visible text (e.g. translation) but do not inject word timing.
                    return@replace text
                }

                "§§TS(${formatTimestamp(wordStartMs.toInt())})§§$text"
            }

            val withoutXmlTags = decodeXmlEntities(inner.replace(Regex("<[^>]+>"), ""))
            val lrcInlineTagged = markerRegex.replace(withoutXmlTags, "<$1>")
            if (lrcInlineTagged.isBlank()) return@forEach

            lrcLines += "[${formatTimestamp(lineStartMs.toInt())}]$lrcInlineTagged"
        }

        return lrcLines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun parseTtmlTimeToMs(value: String): Long? {
        val raw = value.trim()
        if (raw.isEmpty()) return null

        if (raw.endsWith("s")) {
            val seconds = raw.removeSuffix("s").toDoubleOrNull() ?: return null
            return (seconds * 1000.0).toLong()
        }

        val parts = raw.split(":")
        val secondsPart = parts.lastOrNull()?.toDoubleOrNull() ?: return null
        return when (parts.size) {
            3 -> {
                val hours = parts[0].toLongOrNull() ?: return null
                val minutes = parts[1].toLongOrNull() ?: return null
                (hours * 3_600_000L) + (minutes * 60_000L) + (secondsPart * 1000.0).toLong()
            }
            2 -> {
                val minutes = parts[0].toLongOrNull() ?: return null
                (minutes * 60_000L) + (secondsPart * 1000.0).toLong()
            }
            1 -> (secondsPart * 1000.0).toLong()
            else -> null
        }
    }

    private fun decodeXmlEntities(value: String): String =
        value
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")

    /**
     * Find a local lyrics file next to the music file (matching Rhythm).
     *
     * Only the song's own folder is searched. The same-basename sidecar is tried for every
     * extension in [LyricsImportSecurity.supportedFileExtensions]: .lrc first, then .ttml, then
     * the subtitle formats .srt and .vtt. Each candidate goes through the usual size / encoding
     * validation before it is accepted.
     */
    private suspend fun findLocalLyricsFile(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        try {
            val songFile = File(song.path)
            val directory = songFile.parentFile ?: return@withContext null
            val songNameWithoutExt = songFile.nameWithoutExtension

            if (directory.exists()) {
                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                    val lyricsFile = File(directory, "$songNameWithoutExt.$extension")
                    if (!lyricsFile.exists() || !lyricsFile.canRead()) continue

                    val validated = readValidatedLocalLyrics(lyricsFile)
                    if (validated != null) {
                        Log.d(TAG, "===== FOUND LOCAL LYRICS FILE: ${lyricsFile.name} =====")
                        return@withContext validated.parsedLyrics
                    }
                }

                val cleanArtist = song.displayArtist.replace(Regex("[^a-zA-Z0-9]"), "_")
                val cleanTitle = song.title.replace(Regex("[^a-zA-Z0-9]"), "_")

                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                    val alternativeLyricsFile = File(directory, "${cleanArtist}_${cleanTitle}.$extension")
                    if (!alternativeLyricsFile.exists() || !alternativeLyricsFile.canRead()) continue

                    val validated = readValidatedLocalLyrics(alternativeLyricsFile)
                    if (validated != null) {
                        Log.d(TAG, "===== FOUND LOCAL LYRICS FILE (alt pattern): ${alternativeLyricsFile.name} =====")
                        return@withContext validated.parsedLyrics
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching for local lyrics file", e)
        }
        return@withContext null
    }

    private fun readValidatedLocalLyrics(file: File): com.theveloper.pixelplay.utils.ValidatedLyricsImport? {
        return when (val validation = LyricsImportSecurity.validateLocalLyricsFile(file)) {
            is LyricsImportValidationResult.Valid -> validation.value
            is LyricsImportValidationResult.Invalid -> null
        }
    }

    /**
     * Save lyrics to JSON disk cache (matching Rhythm)
     */
    private fun saveLocalLyricsJson(song: Song, lyrics: Lyrics) = saveLyricsJson(song.id, lyrics)

    private fun saveLyricsJson(songId: String, lyrics: Lyrics) {
        try {
            val fileName = "$songId.json"
            val lyricsDir = File(context.filesDir, "lyrics")
            lyricsDir.mkdirs()

            val wordByWordLyrics = lyrics.synced
                ?.takeIf { lines -> lines.any { !it.words.isNullOrEmpty() } }
                ?.let(::toWordByWordLrc)

            val lyricsData = LyricsData(
                plainLyrics = lyrics.plain?.joinToString("\n"),
                syncedLyrics = lyrics.synced?.joinToString("\n") { "[${formatTimestamp(it.time)}]${it.line}" },
                wordByWordLyrics = wordByWordLyrics,
                source = lyrics.source
            )

            val file = File(lyricsDir, fileName)
            val json = gson.toJson(lyricsData)
            file.writeText(json)
            Log.d(TAG, "Saved lyrics to JSON cache: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving lyrics to JSON cache: ${e.message}", e)
        }
    }

    /**
     * Load lyrics from JSON disk cache (matching Rhythm)
     */
    private suspend fun loadLocalLyricsJson(song: Song): Lyrics? {
        try {
            val data = readLyricsJsonCache(song) ?: return null
            if (data.hasLyrics()) {
                val rawLyrics = data.wordByWordLyrics ?: data.syncedLyrics ?: data.plainLyrics
                val parsed = LyricsUtils.parseLyrics(rawLyrics)
                if (parsed.isValid()) {
                    val hasWordTimestamps = parsed.synced?.any { !it.words.isNullOrEmpty() } == true
                    if (!hasWordTimestamps && data.wordByWordLyrics.isNullOrBlank()) {
                        // Legacy cache may have flattened word-by-word lines.
                        // Recover richer raw lyrics from DB when available.
                        val persistedContent = song.id.toLongOrNull()
                            ?.let { lyricsDao.getLyrics(it)?.content }
                            ?.takeIf { it.isNotBlank() }
                        if (persistedContent != null) {
                            val recovered = LyricsUtils.parseLyrics(persistedContent)
                            val recoveredHasWords = recovered.synced?.any { !it.words.isNullOrEmpty() } == true
                            if (recovered.isValid() && recoveredHasWords) {
                                saveLocalLyricsJson(song, recovered)
                                return recovered
                            }
                        }

                        if (looksLikeFlattenedWordByWordCache(parsed)) {
                            // Force a remote re-fetch instead of serving degraded cache.
                            return null
                        }
                    }
                    // The provider survives the cache, so the lyrics screen can still credit it.
                    return if (data.source != null) parsed.copy(areFromRemote = true, source = data.source) else parsed
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading JSON cache: ${e.message}", e)
        }
        return null
    }

    private fun formatTimestamp(timeMs: Int): String {
        val totalSeconds = timeMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val hundredths = (timeMs % 1000) / 10
        return String.format("%02d:%02d.%02d", minutes, seconds, hundredths)
    }

    private fun toWordByWordLrc(lines: List<SyncedLine>): String {
        return lines.joinToString("\n") { line ->
            val linePrefix = "[${formatTimestamp(line.time)}]"
            val words = line.words
            if (words.isNullOrEmpty()) {
                linePrefix + line.line
            } else {
                val wordsPart = words.mapIndexed { index, word ->
                    val separator = if (index > 0 && word.startsNewWord) " " else ""
                    "$separator<${formatTimestamp(word.time)}>${word.word}"
                }
                    .joinToString("")
                linePrefix + wordsPart
            }
        }
    }

    private fun looksLikeFlattenedWordByWordCache(lyrics: Lyrics): Boolean {
        val synced = lyrics.synced ?: return false
        var suspiciousLines = 0

        for (line in synced) {
            val text = line.line
            if (text.isBlank() || text.any { it.isWhitespace() }) continue

            val hasLongLatinRun = Regex("[A-Za-z]{10,}").containsMatchIn(text)
            if (hasLongLatinRun) {
                suspiciousLines += 1
                if (suspiciousLines >= 2) return true
            }
        }

        return false
    }

    /**
     * Load embedded lyrics from audio file metadata
     */
    private suspend fun loadEmbeddedLyricsFromMetadata(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        // Skip embedded lyrics for Telegram songs (not supported yet/streamed)
        if (song.contentUriString.startsWith("telegram://") || song.contentUriString.isEmpty()) {
            return@withContext null
        }

        // Then try to read from file metadata
        return@withContext try {
            val uri = song.contentUriString.toUri()
            val tempFile = createTempFileFromUri(uri)
            if (tempFile == null) {
                LogUtils.w(this@LyricsRepositoryImpl, "Could not create temp file from URI: ${song.contentUriString}")
                return@withContext null
            }

            try {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    val metadata = TagLib.getMetadata(fd.detachFd())
                    val propertyMap = metadata?.propertyMap
                    val parsedLyrics = parseBestEmbeddedLyricsField(propertyMap)

                    if (parsedLyrics != null) {
                        Log.d(TAG, "===== FOUND EMBEDDED LYRICS =====")
                        parsedLyrics
                    } else {
                        null
                    }
                }
            } finally {
                tempFile.delete()
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error reading lyrics from file metadata")
            null
        }
    }

    private suspend fun loadStoredLyrics(
        song: Song,
        cacheKey: String,
        includeMemoryCache: Boolean
    ): Pair<Lyrics, String>? = withContext(Dispatchers.IO) {
        song.lyrics
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { rawLyrics ->
                parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
            }

        song.id.toLongOrNull()
            ?.let { lyricsDao.getLyrics(it)?.content }
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { rawLyrics ->
                parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
            }

        readLyricsJsonCache(song)
            ?.takeIf { it.hasLyrics() }
            ?.let { data ->
                val rawLyrics = data.wordByWordLyrics ?: data.syncedLyrics ?: data.plainLyrics
                if (!rawLyrics.isNullOrBlank()) {
                    parseStoredLyrics(rawLyrics)?.let { return@withContext it to rawLyrics }
                }
            }

        if (includeMemoryCache) {
            lyricsCache.get(cacheKey)?.let { cached ->
                lyricsToRawContent(cached)?.let { rawLyrics ->
                    return@withContext cached to rawLyrics
                }
            }
        }

        null
    }

    private fun parseStoredLyrics(rawLyrics: String): Lyrics? {
        val parsedLyrics = LyricsUtils.parseLyrics(rawLyrics)
        return parsedLyrics
            .takeIf { it.isValid() }
            ?.copy(areFromRemote = false)
    }

    private fun lyricsToRawContent(lyrics: Lyrics): String? {
        val syncedLyrics = lyrics.synced
        if (!syncedLyrics.isNullOrEmpty()) {
            val hasWordTimestamps = syncedLyrics.any { !it.words.isNullOrEmpty() }
            return if (hasWordTimestamps) {
                toWordByWordLrc(syncedLyrics)
            } else {
                syncedLyrics.joinToString("\n") { line ->
                    "[${formatTimestamp(line.time)}]${line.line}"
                }
            }
        }

        return lyrics.plain
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString("\n")
            ?.takeIf { it.isNotBlank() }
    }

    private fun readLyricsJsonCache(song: Song): LyricsData? {
        val fileName = "${song.id}.json"
        val file = File(context.filesDir, "lyrics/$fileName")
        if (!file.exists()) return null

        // A file cut short by a crash would otherwise throw on every read and block the song's lyrics.
        return runCatching { gson.fromJson(file.readText(), LyricsData::class.java) }
            .onFailure {
                Log.w(TAG, "Unreadable lyrics cache for ${song.id}, removing it", it)
                file.delete()
            }
            .getOrNull()
    }

    // ========== Original methods (kept for backward compatibility) ==========

    override suspend fun fetchFromRemote(song: Song): Result<Pair<Lyrics, String>> = withContext(Dispatchers.IO) {
        try {
            LogUtils.d(this@LyricsRepositoryImpl, "Fetching lyrics from remote for: ${song.title}")

            val cacheKey = generateCacheKey(song.id)
            loadStoredLyrics(song, cacheKey, includeMemoryCache = true)?.let { stored ->
                lyricsCache.put(cacheKey, stored.first)
                LogUtils.d(
                    this@LyricsRepositoryImpl,
                    "Skipping remote lyrics fetch because stored lyrics already exist for: ${song.title}"
                )
                return@withContext Result.success(stored)
            }

            // First, try the search API which is more flexible, then pick the best match
            val searchResult = searchRemote(song)
            if (searchResult.isSuccess) {
                val (_, results) = searchResult.getOrThrow()
                if (results.isNotEmpty()) {
                    // Pick the first result (already sorted by synced priority)
                    val best = results.first()
                    val rawLyricsToSave = best.rawLyrics

                    try {
                        lyricsDao.insert(
                             com.theveloper.pixelplay.data.database.LyricsEntity(
                                 songId = song.id.toLong(),
                                 content = rawLyricsToSave,
                                 isSynced = !best.lyrics.synced.isNullOrEmpty(),
                                 source = "remote"
                             )
                        )
                    } catch (e: NumberFormatException) {
                        Log.w(TAG, "Skipping DB update for non-numeric ID: ${song.id}")
                    }

                    lyricsCache.put(cacheKey, best.lyrics)
                    saveLocalLyricsJson(song, best.lyrics)
                    LogUtils.d(this@LyricsRepositoryImpl, "Fetched and cached remote lyrics for: ${song.title}")

                    return@withContext Result.success(Pair(best.lyrics, rawLyricsToSave))
                }
            }

            // Fallback: Try the exact match API (less likely to succeed, but worth a shot).
            // Un 404 di LRCLIB significa solo "brano assente" e non deve interrompere la
            // catena: il livello NetEase qui sotto deve poter ancora trovare i testi.
            val response = runCatching {
                withNetworkRetry(operationName = "lrclib_get_lyrics") {
                    val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
                    val durationSec = (song.duration / 1000).toInt()
                    lrcLibApiService.getLyrics(
                        trackName = cleanTitle,
                        artistName = cleanArtist,
                        albumName = null,
                        duration = if (durationSec > 0) durationSec else null
                    )
                }
            }.getOrNull()

            val exactMatch = response
                ?.let { rankRemoteLyricsMatches(song, listOf(it), RemoteLyricsMatchMode.AUTOMATIC).firstOrNull()?.response }

            if (exactMatch != null) {
                val rawLyricsToSave = exactMatch.syncedLyrics ?: exactMatch.plainLyrics
                    ?: return@withContext Result.failure(NoLyricsFoundException())

                val parsedLyrics = LyricsUtils.parseLyrics(rawLyricsToSave)
                    .copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.LRCLIB)
                if (!parsedLyrics.isValid()) {
                    return@withContext Result.failure(LyricsException("Parsed lyrics are empty"))
                }

                try {
                    lyricsDao.insert(
                        com.theveloper.pixelplay.data.database.LyricsEntity(
                            songId = song.id.toLong(),
                            content = rawLyricsToSave,
                            isSynced = !parsedLyrics.synced.isNullOrEmpty(),
                            source = "remote"
                        )
                    )
                } catch (e: NumberFormatException) {
                    Log.w(TAG, "Skipping DB update for non-numeric ID in fallback: ${song.id}")
                }

                val effectiveLyrics = parsedLyrics
                if (!effectiveLyrics.synced.isNullOrEmpty()) {
                    writeSidecarLrcForRemote(song, effectiveLyrics)
                }

                lyricsCache.put(cacheKey, effectiveLyrics)
                saveLocalLyricsJson(song, effectiveLyrics)
                LogUtils.d(this@LyricsRepositoryImpl, "Fetched and cached remote lyrics (exact match) for: ${song.title}")

                Result.success(Pair(effectiveLyrics, rawLyricsToSave))
            } else {
                // Tier 3 fallback: NetEase Cloud Music reverse public scraper
                val neteaseLyrics = runCatching { fetchFromNeteaseLyrics(song) }.getOrNull()
                if (neteaseLyrics != null && neteaseLyrics.isValid()) {
                    val rawLyricsToSave = LyricsUtils.toLrcString(neteaseLyrics)
                    try {
                        lyricsDao.insert(
                            com.theveloper.pixelplay.data.database.LyricsEntity(
                                songId = song.id.toLong(),
                                content = rawLyricsToSave,
                                isSynced = !neteaseLyrics.synced.isNullOrEmpty(),
                                source = "netease"
                            )
                        )
                    } catch (e: NumberFormatException) {
                        Log.w(TAG, "Skipping DB update for non-numeric ID in NetEase fallback: ${song.id}")
                    }

                    if (!neteaseLyrics.synced.isNullOrEmpty()) {
                        writeSidecarLrcForRemote(song, neteaseLyrics)
                    }

                    lyricsCache.put(cacheKey, neteaseLyrics)
                    saveLocalLyricsJson(song, neteaseLyrics)
                    LogUtils.d(this@LyricsRepositoryImpl, "Fetched and cached remote lyrics (NetEase fallback) for: ${song.title}")

                    Result.success(Pair(neteaseLyrics, rawLyricsToSave))
                } else {
                    // Ultimo livello senza login: KuGou copre i brani assenti da LRCLIB.
                    val kugouLyrics = runCatching { fetchFromKugouLyrics(song) }.getOrNull()
                    if (kugouLyrics != null) {
                        val rawLyricsToSave = LyricsUtils.toLrcString(kugouLyrics)
                        lyricsCache.put(cacheKey, kugouLyrics)
                        saveLocalLyricsJson(song, kugouLyrics)
                        writeSidecarLrcForRemote(song, kugouLyrics)
                        LogUtils.d(
                            this@LyricsRepositoryImpl,
                            "Fetched and cached remote lyrics (KuGou fallback) for: ${song.title}"
                        )
                        Result.success(Pair(kugouLyrics, rawLyricsToSave))
                    } else {
                        LogUtils.d(this@LyricsRepositoryImpl, "No lyrics found remotely for: ${song.title}")
                        Result.failure(NoLyricsFoundException())
                    }
                }
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error fetching lyrics from remote")
            when {
                e is HttpException && e.code() == 404 -> Result.failure(NoLyricsFoundException())
                e is SocketTimeoutException -> Result.failure(LyricsException(context.getString(R.string.lyrics_fetch_timeout), e))
                e is UnknownHostException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is IOException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is HttpException -> Result.failure(LyricsException(context.getString(R.string.lyrics_server_error, e.code()), e))
                else -> Result.failure(LyricsException(context.getString(R.string.lyrics_failed_to_fetch_from_remote), e))
            }
        }
    }

    override suspend fun searchRemote(song: Song): Result<Pair<String, List<LyricsSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            LogUtils.d(this@LyricsRepositoryImpl, "Searching remote for lyrics for: ${song.title} by ${song.displayArtist}")

            val (cleanTitle, cleanArtist) = LyricsUtils.cleanTrackMetadata(song.title, song.displayArtist)
            val combinedQuery = "$cleanTitle $cleanArtist"

            // FAST STRATEGY: run all requests in parallel, keep first non-empty batch
            // FAST STRATEGY: run all requests in parallel, keep first non-empty batch
            val strategies = buildList {
                add(RemoteSearchStrategy("query+artist") {
                    lrcLibApiService.searchLyrics(query = combinedQuery, artistName = cleanArtist)
                })
                add(RemoteSearchStrategy("track+artist") {
                    lrcLibApiService.searchLyrics(trackName = cleanTitle, artistName = cleanArtist)
                })
                
                // Smart title cleanup strategy
                val smartTitle = cleanTitleSmart(cleanTitle)
                if (smartTitle != cleanTitle && smartTitle.isNotBlank()) {
                    LogUtils.d(this@LyricsRepositoryImpl, "Adding smart search strategy for: '$smartTitle' (orig: '$cleanTitle')")
                    add(RemoteSearchStrategy("smart_track_only") {
                        lrcLibApiService.searchLyrics(trackName = smartTitle)
                    })
                }

                add(RemoteSearchStrategy("track_only") {
                    lrcLibApiService.searchLyrics(trackName = cleanTitle)
                })
                add(RemoteSearchStrategy("query_title_only") {
                    lrcLibApiService.searchLyrics(query = cleanTitle)
                })
            }

            val uniqueResults = runSearchStrategiesFast(strategies)

            if (uniqueResults.isNotEmpty()) {
                val rankedMatches = rankRemoteLyricsMatches(
                    song = song,
                    responses = uniqueResults,
                    mode = RemoteLyricsMatchMode.CANDIDATE
                )
                val results = rankedMatches.mapNotNull { match ->
                    val response = match.response
                    val rawLyrics = response.syncedLyrics ?: response.plainLyrics ?: return@mapNotNull null
                    val parsedLyrics = LyricsUtils.parseLyrics(rawLyrics)
                        .copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.LRCLIB)
                    if (!parsedLyrics.isValid()) {
                        LogUtils.w(this@LyricsRepositoryImpl, "Parsed lyrics are empty for: ${song.title}")
                        return@mapNotNull null
                    }
                    val hasSynced = !response.syncedLyrics.isNullOrEmpty()
                    LogUtils.d(this@LyricsRepositoryImpl, "  Found: ${response.name} by ${response.artistName} (synced: $hasSynced)")
                    LyricsSearchResult(response, parsedLyrics, rawLyrics)
                }

                if (results.isNotEmpty()) {
                    val syncedCount = results.count { !it.record.syncedLyrics.isNullOrEmpty() }
                    LogUtils.d(this@LyricsRepositoryImpl, "Found ${results.size} lyrics for: ${song.title} ($syncedCount with synced)")
                    Result.success(Pair(combinedQuery, results))
                } else {
                    val neteaseResult = findNeteaseLyricsSearchResult(song)
                    if (neteaseResult != null) {
                        Result.success(Pair(combinedQuery, listOf(neteaseResult)))
                    } else {
                        LogUtils.d(this@LyricsRepositoryImpl, "No matching lyrics found for: ${song.title}")
                        Result.failure(NoLyricsFoundException(combinedQuery))
                    }
                }
            } else {
                val neteaseResult = findNeteaseLyricsSearchResult(song)
                if (neteaseResult != null) {
                    Result.success(Pair(combinedQuery, listOf(neteaseResult)))
                } else {
                    LogUtils.d(this@LyricsRepositoryImpl, "No lyrics found remotely for: ${song.title}")
                    Result.failure(NoLyricsFoundException(combinedQuery))
                }
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Error searching remote for lyrics")
            when {
                e is SocketTimeoutException -> Result.failure(LyricsException(context.getString(R.string.lyrics_fetch_timeout), e))
                e is UnknownHostException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is IOException -> Result.failure(LyricsException(context.getString(R.string.lyrics_network_error), e))
                e is HttpException -> Result.failure(LyricsException(context.getString(R.string.lyrics_server_error, e.code()), e))
                else -> Result.failure(LyricsException(context.getString(R.string.lyrics_failed_to_search), e))
            }
        }
    }

    private suspend fun findNeteaseLyricsSearchResult(song: Song): LyricsSearchResult? {
        val neteaseLyrics = runCatching { fetchFromNeteaseLyrics(song) }.getOrNull() ?: return null
        if (!neteaseLyrics.isValid()) return null
        val rawLyrics = LyricsUtils.toLrcString(neteaseLyrics)
        return LyricsSearchResult(
            record = LrcLibResponse(
                id = song.id.hashCode(),
                name = song.title,
                artistName = song.displayArtist,
                albumName = song.album,
                duration = song.duration / 1000.0,
                plainLyrics = if (neteaseLyrics.synced.isNullOrEmpty()) rawLyrics else null,
                syncedLyrics = if (!neteaseLyrics.synced.isNullOrEmpty()) rawLyrics else null
            ),
            lyrics = neteaseLyrics,
            rawLyrics = rawLyrics
        )
    }

    /** Risultato di ricerca manuale da KuGou, usato quando LRCLIB non restituisce nulla o per arricchire i risultati. */
    private suspend fun findKugouLyricsSearchResult(
        title: String,
        artist: String?
    ): LyricsSearchResult? {
        val rawLrc = runCatching {
            kugouLyricsProvider.fetchLrc(title, artist.orEmpty(), 0L)
        }.getOrNull() ?: return null
        val parsed = LyricsUtils.parseLyrics(rawLrc).copy(
            areFromRemote = true,
            source = com.theveloper.pixelplay.data.model.LyricsProvider.KUGOU
        )
        if (!parsed.isValid()) return null
        val hasSynced = !parsed.synced.isNullOrEmpty()
        return LyricsSearchResult(
            record = LrcLibResponse(
                id = ("$title|${artist.orEmpty()}").hashCode(),
                name = title,
                artistName = artist.orEmpty(),
                albumName = "",
                duration = 0.0,
                plainLyrics = if (hasSynced) null else rawLrc,
                syncedLyrics = if (hasSynced) rawLrc else null
            ),
            lyrics = parsed,
            rawLyrics = rawLrc
        )
    }

    /** Risultato di ricerca manuale da NetEase, per includere tracce dal catalogo NetEase. */
    private suspend fun findNeteaseLyricsSearchResult(
        title: String,
        artist: String?
    ): LyricsSearchResult? = withContext(Dispatchers.IO) {
        runCatching {
            val query = listOfNotNull(artist?.trim()?.takeIf { it.isNotBlank() }, title.trim().takeIf { it.isNotBlank() })
                .joinToString(" ")
            if (query.isBlank()) return@runCatching null
            val searchRaw = withTimeout(NETEASE_LYRICS_TIMEOUT_MS) { neteaseApiService.searchSongs(query, 5) }
            val songsArray = JSONObject(searchRaw).optJSONObject("result")?.optJSONArray("songs") ?: return@runCatching null
            if (songsArray.length() == 0) return@runCatching null
            val firstSong = songsArray.getJSONObject(0)
            val songId = firstSong.optLong("id", -1L)
            if (songId <= 0L) return@runCatching null
            val name = firstSong.optString("name", title)
            val artistName = firstSong.optJSONArray("artists")?.optJSONObject(0)?.optString("name", artist.orEmpty()) ?: artist.orEmpty()
            val lyricRaw = withTimeout(NETEASE_LYRICS_TIMEOUT_MS) { neteaseApiService.getLyrics(songId) }
            val lyricRoot = JSONObject(lyricRaw)
            val lrc = lyricRoot.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
            if (lrc.isBlank()) return@runCatching null
            val parsed = LyricsUtils.parseLyrics(lrc).copy(
                areFromRemote = true,
                source = com.theveloper.pixelplay.data.model.LyricsProvider.NETEASE
            )
            if (!parsed.isValid()) return@runCatching null
            val hasSynced = !parsed.synced.isNullOrEmpty()
            LyricsSearchResult(
                record = LrcLibResponse(
                    id = songId.toInt(),
                    name = name,
                    artistName = artistName,
                    albumName = "",
                    duration = firstSong.optDouble("duration", 0.0) / 1000.0,
                    plainLyrics = if (hasSynced) null else lrc,
                    syncedLyrics = if (hasSynced) lrc else null
                ),
                lyrics = parsed,
                rawLyrics = lrc
            )
        }.getOrNull()
    }

    override suspend fun searchRemoteByQuery(title: String, artist: String?): Result<Pair<String, List<LyricsSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = title.trim()
            val cleanArtist = artist?.trim()?.takeIf { it.isNotBlank() }
            val query = listOfNotNull(
                cleanTitle.takeIf { it.isNotBlank() },
                cleanArtist
            ).joinToString(" ")

            LogUtils.d(this@LyricsRepositoryImpl, "Manual lyrics search: title=$title, artist=$artist")

            val strategies = buildList {
                add(RemoteSearchStrategy("manual_query") { lrcLibApiService.searchLyrics(query = query) })
                if (!cleanArtist.isNullOrBlank()) {
                    add(
                        RemoteSearchStrategy("manual_track+artist") {
                            lrcLibApiService.searchLyrics(trackName = cleanTitle, artistName = cleanArtist)
                        }
                    )
                }
            }

            // Esegui ricerca concorrente su LRCLIB, KuGou e NetEase
            val lrcDeferred = async { runCatching { runSearchStrategiesFast(strategies) }.getOrDefault(emptyList()) }
            val kugouDeferred = async { runCatching { findKugouLyricsSearchResult(cleanTitle, cleanArtist) }.getOrNull() }
            val neteaseDeferred = async { runCatching { findNeteaseLyricsSearchResult(cleanTitle, cleanArtist) }.getOrNull() }

            val responses = lrcDeferred.await()
            val kugouResult = kugouDeferred.await()
            val neteaseResult = neteaseDeferred.await()

            val allResults = mutableListOf<LyricsSearchResult>()

            responses.mapNotNullTo(allResults) { response ->
                val rawLyrics = response.syncedLyrics ?: response.plainLyrics ?: return@mapNotNullTo null
                val parsed = LyricsUtils.parseLyrics(rawLyrics)
                    .copy(areFromRemote = true, source = com.theveloper.pixelplay.data.model.LyricsProvider.LRCLIB)
                if (!parsed.isValid()) return@mapNotNullTo null

                LyricsSearchResult(response, parsed, rawLyrics)
            }

            if (kugouResult != null) {
                allResults.add(kugouResult)
            }
            if (neteaseResult != null) {
                allResults.add(neteaseResult)
            }

            val results = allResults
                .distinctBy { it.rawLyrics.trim() }
                .sortedWith(
                    compareByDescending<LyricsSearchResult> { !it.record.syncedLyrics.isNullOrEmpty() }
                        .thenByDescending { it.record.artistName.isNotBlank() }
                )

            if (results.isEmpty()) {
                Result.failure(NoLyricsFoundException(query))
            } else {
                Result.success(Pair(query, results))
            }
        } catch (e: Exception) {
            LogUtils.e(this@LyricsRepositoryImpl, e, "Manual search failed")
            Result.failure(LyricsException(context.getString(R.string.lyrics_failed_to_search), e))
        }
    }

    override suspend fun updateLyrics(songId: Long, lyricsContent: String): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this@LyricsRepositoryImpl, "Updating lyrics for songId: $songId")

        val parsedLyrics = LyricsUtils.parseLyrics(lyricsContent)
        if (!parsedLyrics.isValid()) {
            LogUtils.w(this@LyricsRepositoryImpl, "Attempted to save empty lyrics for songId: $songId")
            return@withContext
        }

        lyricsDao.insert(
             com.theveloper.pixelplay.data.database.LyricsEntity(
                 songId = songId,
                 content = lyricsContent,
                 isSynced = parsedLyrics.synced?.isNotEmpty() == true,
                 source = "manual"
             )
        )

        val cacheKey = generateCacheKey(songId.toString())
        lyricsCache.put(cacheKey, parsedLyrics)
        LogUtils.d(this@LyricsRepositoryImpl, "Updated and cached lyrics for songId: $songId")
    }

    override suspend fun saveSongLyrics(songId: String, lyricsContent: String): Unit = withContext(Dispatchers.IO) {
        songId.toLongOrNull()?.let { return@withContext updateLyrics(it, lyricsContent) }
        val parsedLyrics = LyricsUtils.parseLyrics(lyricsContent)
        if (!parsedLyrics.isValid()) return@withContext
        saveLyricsJson(songId, parsedLyrics)
        lyricsCache.put(generateCacheKey(songId), parsedLyrics)
    }

    override suspend fun resetSongLyrics(songId: String): Unit = withContext(Dispatchers.IO) {
        songId.toLongOrNull()?.let { return@withContext resetLyrics(it) }
        lyricsCache.remove(generateCacheKey(songId))
        runCatching { File(context.filesDir, "lyrics/$songId.json").delete() }
    }

    override suspend fun resetLyrics(songId: Long): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this, "Resetting lyrics for songId: $songId")
        val cacheKey = generateCacheKey(songId.toString())
        lyricsCache.remove(cacheKey)
        try {
            lyricsDao.deleteLyrics(songId)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing lyrics from DB for ID: $songId", e)
        }
        
        // Also remove JSON cache
        try {
            val file = File(context.filesDir, "lyrics/${songId}.json")
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting JSON cache: ${e.message}")
        }
    }

    override suspend fun resetAllLyrics(): Unit = withContext(Dispatchers.IO) {
        LogUtils.d(this, "Resetting all lyrics")
        lyricsCache.evictAll()
        lyricsDao.deleteAll()
        
        // Also clear JSON cache directory
        try {
            val lyricsDir = File(context.filesDir, "lyrics")
            if (lyricsDir.exists()) {
                lyricsDir.listFiles()?.forEach { it.delete() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error clearing JSON cache: ${e.message}")
        }
    }

    override suspend fun scanAndAssignLocalLrcFiles(
        songs: List<Song>,
        onProgress: suspend (current: Int, total: Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        LogUtils.d(this@LyricsRepositoryImpl, "Starting bulk scan for .lrc files for ${songs.size} songs")
        val updatedCount = AtomicInteger(0)
        val processedCount = AtomicInteger(0)
        val total = songs.size

        val idsWithPersistedLyrics = songs
            .mapNotNull { it.id.toLongOrNull() }
            .chunked(900)
            .flatMap { chunk -> lyricsDao.getSongIdsWithLyrics(chunk) }
            .toHashSet()

        // Only scan songs that don't already have persisted lyrics.
        val songsToScan = songs.filter { song ->
            val songId = song.id.toLongOrNull()
            song.lyrics.isNullOrBlank() && (songId == null || songId !in idsWithPersistedLyrics)
        }
        val skippedCount = total - songsToScan.size
        processedCount.addAndGet(skippedCount)
        
        LogUtils.d(this@LyricsRepositoryImpl, "Skipping $skippedCount songs that already have lyrics. Scanning ${songsToScan.size} songs.")
        
        onProgress(processedCount.get(), total)
        
        if (songsToScan.isEmpty()) {
            return@withContext 0
        }

        val semaphore = Semaphore(8) // Limit concurrency

        coroutineScope {
            songsToScan.map { song ->
                async {
                    semaphore.withPermit {
                        try {
                            // Find lyrics file
                            val songFile = File(song.path)
                            val directory = songFile.parentFile
                            
                            if (directory != null && directory.exists()) {
                                var foundFile: File? = null
                                
                                // Strategy 1: Exact match name
                                for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                                    val exactMatch = File(directory, "${songFile.nameWithoutExtension}.$extension")
                                    if (exactMatch.exists() && exactMatch.canRead()) {
                                        foundFile = exactMatch
                                        break
                                    }
                                }
                                
                                // Strategy 2: Artist - Title
                                if (foundFile == null) {
                                    val cleanArtist = song.displayArtist.replace(Regex("[^a-zA-Z0-9]"), "_")
                                    val cleanTitle = song.title.replace(Regex("[^a-zA-Z0-9]"), "_")
                                    for (extension in LyricsImportSecurity.supportedFileExtensions()) {
                                        val altMatch = File(directory, "${cleanArtist}_${cleanTitle}.$extension")
                                        if (altMatch.exists() && altMatch.canRead()) {
                                            foundFile = altMatch
                                            break
                                        }
                                    }
                                }
                                
                                if (foundFile != null) {
                                    val validated = readValidatedLocalLyrics(foundFile)
                                    if (validated != null) {
                                        try {
                                            lyricsDao.insert(
                                                 com.theveloper.pixelplay.data.database.LyricsEntity(
                                                     songId = song.id.toLong(),
                                                     content = validated.sanitizedContent,
                                                     isSynced = validated.parsedLyrics.synced?.isNotEmpty() == true,
                                                     source = "local_file"
                                                 )
                                            )
                                            updatedCount.incrementAndGet()
                                            LogUtils.d(this@LyricsRepositoryImpl, "Auto-assigned lyrics from ${foundFile.name}")
                                        } catch (e: Exception) {
                                            Log.w(TAG, "Skipping DB update for ID in scanner: ${song.id}", e)
                                        }
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Error scanning lyrics for ${song.title}: ${e.message}")
                        }
                        
                        val current = processedCount.incrementAndGet()
                        if (current % 20 == 0 || current == total) {
                            onProgress(current, total)
                        }
                    }
                }
            }.awaitAll()
        }
        
        LogUtils.d(this@LyricsRepositoryImpl, "Bulk scan complete. Updated ${updatedCount.get()} songs.")
        return@withContext updatedCount.get()
    }

    override fun clearCache() {
        LogUtils.d(this, "Clearing lyrics in-memory cache")
        lyricsCache.evictAll()
    }

    private fun generateCacheKey(songId: String): String = songId

    private fun createTempFileFromUri(uri: Uri): File? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val fileName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) cursor.getString(nameIndex) else "temp_audio"
                    } else "temp_audio"
                } ?: "temp_audio"

                val tempFile = File.createTempFile("lyrics_", "_$fileName", context.cacheDir)
                FileOutputStream(tempFile).use { output ->
                    inputStream.copyTo(output)
                }
                tempFile
            }
        } catch (e: Exception) {
            LogUtils.e(this, e, "Error creating temp file from URI")
            null
        }
    }

    private fun cleanTitleSmart(title: String): String {
        // 1. Remove leading digits/spaces/dots/hyphens (e.g., "01 ", "01. ", "01 - ")
        // \uFF0D is the fullwidth hyphen-minus character used in fullwidth/CJK text.
        var cleaned = title.replace(Regex("^[\\d\\s.\\-\\uFF0D]+"), "")
        
        // 2. Truncate at first special char (-, (, ), Asian brackets)
        // "Taare Ginn - Envy" -> "Taare Ginn "
        // "Song (Feat. X)" -> "Song "
        val splitRegex = Regex("""[-\(\[\{\uFF08\uFF3B\uFF5B\u3010\u300E\u300C\u3014\u3008\u300A]""")
        cleaned = cleaned.split(splitRegex).firstOrNull() ?: cleaned
        
        // 3. Trim whitespace
        return cleaned.trim()
    }

    private fun romanizeForMatch(text: String): String {
        return when {
            MultiLangRomanizer.isJapanese(text) -> MultiLangRomanizer.romanizeJapanese(text) ?: text
            MultiLangRomanizer.isChinese(text) -> MultiLangRomanizer.romanizeChinese(text) ?: text
            MultiLangRomanizer.isKorean(text) -> MultiLangRomanizer.romanizeKorean(text)
            else -> text
        }
    }
}

data class LyricsSearchResult(val record: LrcLibResponse, val lyrics: Lyrics, val rawLyrics: String)

data class NoLyricsFoundException(val query: String? = null) : Exception()

class LyricsException(message: String, cause: Throwable? = null) : Exception(message, cause)
