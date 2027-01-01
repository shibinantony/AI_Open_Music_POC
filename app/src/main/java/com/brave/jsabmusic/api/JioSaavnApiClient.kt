package com.brave.jsabmusic.api

import android.content.Context
import android.content.SharedPreferences
import com.brave.jsabmusic.api.model.AlbumItem
import com.brave.jsabmusic.api.model.ArtistItem
import com.brave.jsabmusic.api.model.PlaylistItem
import com.brave.jsabmusic.api.model.SearchResults
import com.brave.jsabmusic.api.model.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Asynchronous REST client communicating with JioSaavn's JSON endpoints.
 * Powers Release Radar (latest releases per language section), Worldwide Most Played Hits
 * (daily-refreshed tracks ranked by play count), parallel 4-category Search, and Radio.
 */
object JioSaavnApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val searchClient = client.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private const val BASE_URL = "https://www.jiosaavn.com/api.php"
    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
    private val homeFeedCache = ConcurrentHashMap<MusicLanguage, LanguageHomeFeed>()
    private var lastCacheDayKey: String = ""
    private var prefs: SharedPreferences? = null

    fun initPersistence(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("jsab_home_feed_v5", Context.MODE_PRIVATE)
        }
    }

    /**
     * Evicts stale in-memory feeds when the calendar day rolls over or the 6-hour TTL expires.
     */
    fun evictStaleCacheIfNeeded(nowMs: Long = System.currentTimeMillis()) {
        val today = FeedCurator.currentDayKey(nowMs)
        if (lastCacheDayKey != today) {
            homeFeedCache.clear()
            lastCacheDayKey = today
            return
        }
        val expiredLanguages = homeFeedCache.entries
            .filter { (_, feed) -> feed.fetchedDayKey != today || (nowMs - feed.fetchedAtMs) > CACHE_TTL_MS }
            .map { it.key }
        expiredLanguages.forEach { homeFeedCache.remove(it) }
    }

    fun clearHomeFeedCache() {
        homeFeedCache.clear()
    }

    /**
     * Fast in-memory-only feed lookup safe to call during initial composition (zero disk/JSON I/O).
     */
    fun getMemoryCachedFeed(language: MusicLanguage): LanguageHomeFeed? {
        evictStaleCacheIfNeeded()
        return homeFeedCache[language]
    }

    /**
     * Reads memory or today's persisted snapshot on [Dispatchers.IO] so UI composition never stalls.
     */
    suspend fun getCachedFeedAsync(language: MusicLanguage): LanguageHomeFeed? =
        withContext(Dispatchers.IO) { getCachedFeed(language) }

    /**
     * Returns an immediately available cached feed for [language] (memory or today's disk snapshot),
     * or null if no live snapshot has been cached yet. Never emits synthetic or mismatched audio.
     */
    fun getCachedFeed(language: MusicLanguage): LanguageHomeFeed? {
        evictStaleCacheIfNeeded()
        homeFeedCache[language]?.let { return it }

        val storedJson = prefs?.getString("feed_${language.code}", null) ?: return null
        val parsed = deserializeFeed(storedJson, language) ?: return null
        val today = FeedCurator.currentDayKey()
        if (parsed.fetchedDayKey == today &&
            (System.currentTimeMillis() - parsed.fetchedAtMs) <= CACHE_TTL_MS
        ) {
            homeFeedCache[language] = parsed
            return parsed
        }
        return null
    }

    /**
     * Fetches the live daily-refreshed Release Radar and Worldwide Most Played Hits feed
     * for [language] completely off the Main thread (network, JSON parsing, DES decryption, persistence).
     */
    suspend fun getHomeFeedForLanguage(
        language: MusicLanguage,
        forceRefresh: Boolean = false
    ): LanguageHomeFeed = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val todayKey = FeedCurator.currentDayKey(nowMs)
        evictStaleCacheIfNeeded(nowMs)

        if (!forceRefresh) {
            getCachedFeed(language)?.let { return@withContext it }
        }

        val liveFeed = withTimeoutOrNull(12_000L) {
            val launchDeferred = async(Dispatchers.IO) {
                val url = "$BASE_URL?__call=webapi.getLaunchData&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                getJsonWithCookie(url, "L=${language.cookieValue}")
            }
            val albumsDeferred = async(Dispatchers.IO) {
                val url = "$BASE_URL?__call=content.getAlbums&n=20&p=1&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                getJsonWithCookie(url, "L=${language.cookieValue}")
            }

            val launchBody = launchDeferred.await()
            val albumsBody = albumsDeferred.await()

            val launchRoot = launchBody?.let { try { JSONObject(it) } catch (_: Exception) { null } }
            val albumsRoot = albumsBody?.let { try { JSONObject(it) } catch (_: Exception) { null } }

            // 1. Release Radar: merge content.getAlbums + webapi.getLaunchData new_albums + expand newest albums
            val releaseRadarDeferred = async {
                buildReleaseRadar(language, albumsRoot, launchRoot)
            }

            // 2. Most Played Hits Worldwide: aggregate section + global charts and sort by playCount
            val mostPlayedDeferred = async {
                buildMostPlayedHits(language, launchRoot)
            }

            // 3. New Albums, Popular Artists, Featured Charts/Playlists
            val topAlbums = parseLaunchAlbums(albumsRoot, launchRoot, language)
            val topArtists = parseLaunchArtists(launchRoot)
            val topPlaylists = parseLaunchPlaylists(launchRoot, language)

            val releaseRadar = releaseRadarDeferred.await()
            val mostPlayed = mostPlayedDeferred.await()

            if (releaseRadar.isEmpty() && mostPlayed.isEmpty() && topAlbums.isEmpty()) {
                null
            } else {
                LanguageHomeFeed(
                    language = language,
                    releaseRadarSongs = releaseRadar,
                    mostPlayedSongs = mostPlayed,
                    topAlbums = topAlbums,
                    topArtists = topArtists,
                    topPlaylists = topPlaylists,
                    fetchedAtMs = System.currentTimeMillis(),
                    fetchedDayKey = todayKey
                )
            }
        }

        if (liveFeed != null) {
            homeFeedCache[language] = liveFeed
            lastCacheDayKey = todayKey
            persistFeed(liveFeed)
            liveFeed
        } else {
            // Return last persisted snapshot if available (even if stale from yesterday) rather than empty
            val diskFallback = prefs?.getString("feed_${language.code}", null)?.let {
                deserializeFeed(it, language)
            }
            diskFallback ?: LanguageHomeFeed(language = language)
        }
    }

    /**
     * Loads subsequent pages of newly released tracks for Release Radar off the Main thread.
     */
    suspend fun fetchMoreReleaseRadar(language: MusicLanguage, page: Int): List<SongItem> = withContext(Dispatchers.IO) {
        val url = "$BASE_URL?__call=content.getAlbums&n=20&p=$page&_format=json&_marker=0&api_version=4&ctx=web6dot0"
        val albumsBody = getJsonWithCookie(url, "L=${language.cookieValue}") ?: return@withContext emptyList()
        val albumsRoot = try { JSONObject(albumsBody) } catch (_: Exception) { return@withContext emptyList() }
        buildReleaseRadar(language, albumsRoot, launchRoot = null)
    }

    private suspend fun buildReleaseRadar(
        language: MusicLanguage,
        albumsRoot: JSONObject?,
        launchRoot: JSONObject?
    ): List<SongItem> = coroutineScope {
        val collectedSongs = mutableListOf<SongItem>()
        val candidateAlbums = mutableListOf<Triple<String, String, String>>() // (releaseDate, albumId, lang)

        fun collectFromArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val itemLang = obj.optString("language").lowercase(Locale.US)
                if (!language.matchesLanguage(itemLang)) continue

                val type = obj.optString("type")
                val moreInfo = obj.optJSONObject("more_info")
                val rDate = moreInfo?.optString("release_date")?.ifEmpty { null }
                    ?: obj.optString("release_date")

                if (type == "song" || moreInfo?.has("encrypted_media_url") == true) {
                    FeedCurator.parseSongJson(obj, fallbackReleaseDate = rDate, fallbackLanguage = itemLang)?.let {
                        collectedSongs.add(it)
                    }
                } else if (type == "album") {
                    val albumId = obj.optString("id")
                    if (albumId.isNotEmpty()) {
                        candidateAlbums.add(Triple(rDate, albumId, itemLang))
                    }
                }
            }
        }

        collectFromArray(albumsRoot?.optJSONArray("data") ?: albumsRoot?.optJSONArray("results"))
        collectFromArray(launchRoot?.optJSONArray("new_albums"))

        // Expand top 3 newest albums in parallel so album releases surface as playable tracks
        val albumsToExpand = candidateAlbums
            .distinctBy { it.second }
            .sortedByDescending { it.first }
            .take(3)

        val expandedLists = albumsToExpand.map { (rDate, albumId, albumLang) ->
            async(Dispatchers.IO) {
                fetchAlbumTracksWithMetadata(albumId, fallbackReleaseDate = rDate, fallbackLanguage = albumLang)
            }
        }.awaitAll()

        expandedLists.forEach { tracks ->
            collectedSongs.addAll(tracks)
        }

        FeedCurator.curateReleaseRadar(collectedSongs, language)
    }

    private suspend fun buildMostPlayedHits(
        language: MusicLanguage,
        launchRoot: JSONObject?
    ): List<SongItem> = coroutineScope {
        val chartIds = linkedSetOf<String>()

        // Discover matching live charts from launch data without blindly taking charts[0]
        val chartsArr = launchRoot?.optJSONArray("charts")
        if (chartsArr != null && language != MusicLanguage.ALL && language != MusicLanguage.INTERNATIONAL) {
            for (i in 0 until chartsArr.length()) {
                val c = chartsArr.optJSONObject(i) ?: continue
                val cid = c.optString("id")
                val cTitle = c.optString("title").lowercase(Locale.US)
                val cLang = c.optString("language").lowercase(Locale.US)
                val matchesTarget = when (language) {
                    MusicLanguage.OTHERS -> cTitle.contains("telugu") || cTitle.contains("punjabi") ||
                        cLang == "telugu" || cLang == "punjabi"
                    else -> cTitle.contains(language.code) || cLang == language.code
                }
                if (cid.isNotEmpty() && matchesTarget) {
                    chartIds.add(cid)
                }
            }
        }

        chartIds.addAll(language.worldwideChartIds)

        val targetCharts = chartIds.take(6).toList()
        val fetchedCharts = targetCharts.map { pid ->
            async(Dispatchers.IO) {
                fetchPlaylistPageSongs(pid, page = 1, count = 30)
            }
        }.awaitAll()

        val allSongs = fetchedCharts.flatten()
        FeedCurator.curateMostPlayedHits(allSongs, language).take(50)
    }

    private fun parseLaunchAlbums(
        albumsRoot: JSONObject?,
        launchRoot: JSONObject?,
        language: MusicLanguage
    ): List<AlbumItem> {
        val list = mutableListOf<AlbumItem>()
        fun collect(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lang = obj.optString("language").lowercase(Locale.US)
                if (!language.matchesLanguage(lang)) continue
                FeedCurator.parseAlbumJson(obj)?.let { list.add(it) }
            }
        }
        collect(albumsRoot?.optJSONArray("data") ?: albumsRoot?.optJSONArray("results"))
        collect(launchRoot?.optJSONArray("new_albums"))
        return list.distinctBy { it.id }.take(10)
    }

    private fun parseLaunchArtists(launchRoot: JSONObject?): List<ArtistItem> {
        val list = mutableListOf<ArtistItem>()
        val arr = launchRoot?.optJSONArray("artist_recos") ?: return list
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            FeedCurator.parseArtistJson(obj)?.let { list.add(it) }
        }
        return list.distinctBy { it.id }.take(10)
    }

    private fun parseLaunchPlaylists(launchRoot: JSONObject?, language: MusicLanguage): List<PlaylistItem> {
        val list = mutableListOf<PlaylistItem>()
        val chartsArr = launchRoot?.optJSONArray("charts")
        if (chartsArr != null) {
            for (i in 0 until chartsArr.length()) {
                val obj = chartsArr.optJSONObject(i) ?: continue
                val title = obj.optString("title").lowercase(Locale.US)
                val lang = obj.optString("language").lowercase(Locale.US)
                val relevant = language == MusicLanguage.ALL ||
                    title.contains(language.code) ||
                    lang == language.code ||
                    (language == MusicLanguage.INTERNATIONAL && (title.contains("international") || title.contains("english")))
                if (relevant) {
                    FeedCurator.parsePlaylistJson(obj)?.let { list.add(it) }
                }
            }
        }
        val plArr = launchRoot?.optJSONArray("top_playlists")
        if (plArr != null) {
            for (i in 0 until plArr.length()) {
                val obj = plArr.optJSONObject(i) ?: continue
                FeedCurator.parsePlaylistJson(obj)?.let { list.add(it) }
            }
        }
        return list.distinctBy { it.id }.take(10)
    }

    private suspend fun fetchPlaylistPageSongs(playlistId: String, page: Int, count: Int = 25): List<SongItem> =
        withContext(Dispatchers.IO) {
            val songs = mutableListOf<SongItem>()
            try {
                val encodedId = URLEncoder.encode(playlistId, "UTF-8")
                val url = "$BASE_URL?__call=playlist.getDetails&listid=$encodedId&p=$page&n=$count&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                val body = getJson(url) ?: return@withContext songs
                val root = JSONObject(body)
                val listArr = root.optJSONArray("list") ?: root.optJSONArray("songs") ?: return@withContext songs
                for (i in 0 until listArr.length()) {
                    FeedCurator.parseSongJson(listArr.optJSONObject(i) ?: continue)?.let { songs.add(it) }
                }
            } catch (_: Exception) {}
            songs.distinctBy { it.id }
        }

    private fun fetchAlbumTracksWithMetadata(
        albumId: String,
        fallbackReleaseDate: String,
        fallbackLanguage: String
    ): List<SongItem> {
        val songs = mutableListOf<SongItem>()
        try {
            val url = "$BASE_URL?__call=content.getAlbumDetails&albumid=${URLEncoder.encode(albumId, "UTF-8")}&_format=json&_marker=0&api_version=4"
            val body = getJson(url) ?: return songs
            val json = JSONObject(body)
            val list = json.optJSONArray("list")
                ?: json.optJSONArray("songs")
                ?: json.optJSONObject("songs")?.optJSONArray("data")
                ?: return songs
            for (i in 0 until list.length()) {
                val obj = list.optJSONObject(i) ?: continue
                FeedCurator.parseSongJson(
                    obj,
                    fallbackReleaseDate = fallbackReleaseDate,
                    fallbackLanguage = fallbackLanguage
                )?.let { songs.add(it) }
            }
        } catch (_: Exception) {}
        return songs
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fast Parallel Search & Multi-Page Pagination Engine
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun getSongsByIds(ids: List<String>): List<SongItem> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<SongItem>()
        if (ids.isEmpty()) return@withContext songs
        try {
            val chunk = ids.take(15).joinToString(",")
            val url = "$BASE_URL?__call=song.getDetails&pids=$chunk&_format=json&_marker=0&api_version=4"
            val body = getSearchJson(url) ?: return@withContext songs
            val json = JSONObject(body)
            val keys = json.keys()
            while (keys.hasNext()) {
                val obj = json.optJSONObject(keys.next()) ?: continue
                FeedCurator.parseSongJson(obj)?.let { songs.add(it) }
            }
        } catch (_: Exception) {}
        songs
    }

    suspend fun searchAll(query: String): SearchResults = coroutineScope {
        val clean = query.trim()
        if (clean.isEmpty()) return@coroutineScope SearchResults()
        val songsDeferred = async { searchSongsPage(clean, page = 1, count = 10) }
        val albumsDeferred = async { searchAlbumsPage(clean, page = 1, count = 5) }
        val artistsDeferred = async { searchArtistsPage(clean, page = 1, count = 5) }
        val playlistsDeferred = async { searchPlaylistsPage(clean, page = 1, count = 5) }
        SearchResults(
            songs = songsDeferred.await(),
            albums = albumsDeferred.await(),
            artists = artistsDeferred.await(),
            playlists = playlistsDeferred.await()
        )
    }

    suspend fun searchSongsPage(query: String, page: Int, count: Int = 10): List<SongItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        withTimeoutOrNull(10_000L) {
            val songs = mutableListOf<SongItem>()
            try {
                val encodedQuery = URLEncoder.encode(clean, "UTF-8")
                val url = "$BASE_URL?__call=search.getResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&p=$page&n=$count"
                val body = getSearchJson(url)
                if (body != null) {
                    val results = JSONObject(body).optJSONArray("results")
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            FeedCurator.parseSongJson(results.optJSONObject(i) ?: continue)?.let { songs.add(it) }
                        }
                    }
                }
            } catch (_: Exception) {}

            if (page == 1 && songs.isEmpty()) {
                try {
                    val encodedQuery = URLEncoder.encode(clean, "UTF-8")
                    val autoUrl = "$BASE_URL?__call=autocomplete.get&query=$encodedQuery&_format=json&_marker=0&api_version=4"
                    val body = getSearchJson(autoUrl)
                    if (body != null) {
                        val json = JSONObject(body)
                        val pidsToFetch = mutableListOf<String>()
                        json.optJSONObject("topquery")?.optJSONArray("data")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotEmpty() }?.let { pidsToFetch.add(it) }
                            }
                        }
                        json.optJSONObject("songs")?.optJSONArray("data")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotEmpty() }?.let { pidsToFetch.add(it) }
                            }
                        }
                        if (pidsToFetch.isNotEmpty()) {
                            songs.addAll(getSongsByIds(pidsToFetch.distinct().take(count)))
                        }
                    }
                } catch (_: Exception) {}
            }

            songs.distinctBy { it.id }
        } ?: emptyList()
    }

    suspend fun searchAlbumsPage(query: String, page: Int, count: Int = 10): List<AlbumItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val albums = mutableListOf<AlbumItem>()
        try {
            val encodedQuery = URLEncoder.encode(clean, "UTF-8")
            val url = "$BASE_URL?__call=search.getAlbumResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&p=$page&n=$count"
            val body = getSearchJson(url)
            if (body != null) {
                val results = JSONObject(body).optJSONArray("results")
                if (results != null) {
                    for (i in 0 until results.length()) {
                        FeedCurator.parseAlbumJson(results.optJSONObject(i) ?: continue)?.let { albums.add(it) }
                    }
                }
            }
        } catch (_: Exception) {}
        albums.distinctBy { it.id }
    }

    suspend fun searchArtistsPage(query: String, page: Int, count: Int = 10): List<ArtistItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val artists = mutableListOf<ArtistItem>()
        try {
            val encodedQuery = URLEncoder.encode(clean, "UTF-8")
            val url = "$BASE_URL?__call=search.getArtistResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&p=$page&n=$count"
            val body = getSearchJson(url)
            if (body != null) {
                val results = JSONObject(body).optJSONArray("results")
                if (results != null) {
                    for (i in 0 until results.length()) {
                        FeedCurator.parseArtistJson(results.optJSONObject(i) ?: continue)?.let { artists.add(it) }
                    }
                }
            }
        } catch (_: Exception) {}
        artists.distinctBy { it.id }
    }

    suspend fun searchPlaylistsPage(query: String, page: Int, count: Int = 10): List<PlaylistItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val playlists = mutableListOf<PlaylistItem>()
        try {
            val encodedQuery = URLEncoder.encode(clean, "UTF-8")
            val url = "$BASE_URL?__call=search.getPlaylistResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&p=$page&n=$count"
            val body = getSearchJson(url)
            if (body != null) {
                val results = JSONObject(body).optJSONArray("results")
                if (results != null) {
                    for (i in 0 until results.length()) {
                        FeedCurator.parsePlaylistJson(results.optJSONObject(i) ?: continue)?.let { playlists.add(it) }
                    }
                }
            }
        } catch (_: Exception) {}
        playlists.distinctBy { it.id }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Drill-down: Album / Artist / Playlist Details
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun getAlbumSongs(albumId: String, albumName: String = ""): List<SongItem> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<SongItem>()
        if (albumId.isNotEmpty() && albumId.all { it.isDigit() }) {
            songs.addAll(fetchAlbumTracksWithMetadata(albumId, fallbackReleaseDate = "", fallbackLanguage = ""))
        }
        if (songs.isEmpty() && albumName.isNotEmpty()) {
            songs.addAll(searchSongsPage(albumName, page = 1, count = 20))
        }
        songs.distinctBy { it.id }
    }

    suspend fun getArtistSongs(artistId: String, artistName: String = ""): List<SongItem> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<SongItem>()
        if (artistId.isNotEmpty() && artistId.all { it.isDigit() }) {
            try {
                val url = "$BASE_URL?__call=artist.getArtistPageDetails&artistId=$artistId&_format=json&_marker=0&api_version=4&n_song=25"
                val body = getJson(url)
                if (body != null) {
                    val json = JSONObject(body)
                    val list = json.optJSONArray("topSongs")
                        ?: json.optJSONArray("songs")
                        ?: json.optJSONObject("topSongs")?.optJSONArray("songs")
                        ?: json.optJSONObject("topSongs")?.optJSONArray("data")
                    if (list != null) {
                        for (i in 0 until list.length()) {
                            FeedCurator.parseSongJson(list.optJSONObject(i) ?: continue)?.let { songs.add(it) }
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        if (songs.isEmpty() && artistName.isNotEmpty()) {
            songs.addAll(searchSongsPage(artistName, page = 1, count = 20))
            if (songs.isEmpty() && (artistName.contains(".") || artistName.contains(" "))) {
                val cleaned = artistName.replace(".", " ").replace(Regex("\\s+"), " ").trim()
                songs.addAll(searchSongsPage(cleaned, page = 1, count = 20))
            }
        }
        songs.distinctBy { it.id }
    }

    suspend fun getPlaylistSongs(playlistId: String, playlistName: String = ""): List<SongItem> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<SongItem>()
        if (playlistId.isNotEmpty() && playlistId.all { it.isDigit() }) {
            songs.addAll(fetchPlaylistPageSongs(playlistId, page = 1, count = 50))
        }
        if (songs.isEmpty() && playlistName.isNotEmpty()) {
            songs.addAll(searchSongsPage(playlistName, page = 1, count = 20))
        }
        songs.distinctBy { it.id }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Radio — Continuous Similar Songs Queue
    // ─────────────────────────────────────────────────────────────────────────

    suspend fun getRadioSongs(seedSong: SongItem): List<SongItem> = withContext(Dispatchers.IO) {
        val radioMap = LinkedHashMap<String, SongItem>()

        if (seedSong.id.isNotEmpty()) {
            try {
                val url = "$BASE_URL?__call=reco.getSongRecos&pid=${URLEncoder.encode(seedSong.id, "UTF-8")}&_format=json&_marker=0&api_version=4"
                val body = getJson(url)
                if (body != null && body.trim().startsWith("[")) {
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val s = FeedCurator.parseSongJson(arr.optJSONObject(i) ?: continue)
                        if (s != null && s.id != seedSong.id) radioMap[s.id] = s
                    }
                }
            } catch (_: Exception) {}
        }

        if (radioMap.size < 10 && seedSong.artist.isNotEmpty()) {
            val artistQuery = seedSong.artist.split(",").first().trim()
            searchSongsPage(artistQuery, page = 1, count = 12).forEach { s ->
                if (s.id != seedSong.id && !radioMap.containsKey(s.id)) radioMap[s.id] = s
            }
        }

        if (radioMap.size < 5 && seedSong.album.isNotEmpty()) {
            searchSongsPage(seedSong.album, page = 1, count = 10).forEach { s ->
                if (s.id != seedSong.id && !radioMap.containsKey(s.id)) radioMap[s.id] = s
            }
        }

        radioMap.values.take(25).toList()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Persistence Serialization (Daily Live Cache)
    // ─────────────────────────────────────────────────────────────────────────

    private fun persistFeed(feed: LanguageHomeFeed) {
        val p = prefs ?: return
        try {
            val obj = JSONObject().apply {
                put("fetchedAtMs", feed.fetchedAtMs)
                put("fetchedDayKey", feed.fetchedDayKey)
                put("releaseRadar", JSONArray().apply { feed.releaseRadarSongs.forEach { put(songToJson(it)) } })
                put("mostPlayed", JSONArray().apply { feed.mostPlayedSongs.forEach { put(songToJson(it)) } })
                put("albums", JSONArray().apply {
                    feed.topAlbums.forEach {
                        put(JSONObject().apply {
                            put("id", it.id); put("name", it.name); put("year", it.year)
                            put("artist", it.artist); put("artworkUrl", it.artworkUrl); put("songCount", it.songCount)
                        })
                    }
                })
                put("artists", JSONArray().apply {
                    feed.topArtists.forEach {
                        put(JSONObject().apply {
                            put("id", it.id); put("name", it.name)
                            put("artworkUrl", it.artworkUrl); put("followerCount", it.followerCount)
                        })
                    }
                })
                put("playlists", JSONArray().apply {
                    feed.topPlaylists.forEach {
                        put(JSONObject().apply {
                            put("id", it.id); put("name", it.name); put("artworkUrl", it.artworkUrl)
                            put("songCount", it.songCount); put("followerCount", it.followerCount)
                        })
                    }
                })
            }
            p.edit().putString("feed_${feed.language.code}", obj.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun deserializeFeed(raw: String, language: MusicLanguage): LanguageHomeFeed? {
        return try {
            val obj = JSONObject(raw)
            val releaseRadar = mutableListOf<SongItem>()
            obj.optJSONArray("releaseRadar")?.let { arr ->
                for (i in 0 until arr.length()) songFromJson(arr.optJSONObject(i))?.let { releaseRadar.add(it) }
            }
            val mostPlayed = mutableListOf<SongItem>()
            obj.optJSONArray("mostPlayed")?.let { arr ->
                for (i in 0 until arr.length()) songFromJson(arr.optJSONObject(i))?.let { mostPlayed.add(it) }
            }
            val albums = mutableListOf<AlbumItem>()
            obj.optJSONArray("albums")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    albums.add(
                        AlbumItem(
                            id = a.optString("id"),
                            name = a.optString("name"),
                            year = a.optString("year"),
                            artist = a.optString("artist"),
                            artworkUrl = a.optString("artworkUrl"),
                            songCount = a.optInt("songCount", 0)
                        )
                    )
                }
            }
            val artists = mutableListOf<ArtistItem>()
            obj.optJSONArray("artists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
                    artists.add(
                        ArtistItem(
                            id = a.optString("id"),
                            name = a.optString("name"),
                            artworkUrl = a.optString("artworkUrl"),
                            followerCount = a.optString("followerCount")
                        )
                    )
                }
            }
            val playlists = mutableListOf<PlaylistItem>()
            obj.optJSONArray("playlists")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val pl = arr.optJSONObject(i) ?: continue
                    playlists.add(
                        PlaylistItem(
                            id = pl.optString("id"),
                            name = pl.optString("name"),
                            artworkUrl = pl.optString("artworkUrl"),
                            songCount = pl.optInt("songCount", 0),
                            followerCount = pl.optString("followerCount")
                        )
                    )
                }
            }
            if (releaseRadar.isEmpty() && mostPlayed.isEmpty()) return null
            LanguageHomeFeed(
                language = language,
                releaseRadarSongs = releaseRadar,
                mostPlayedSongs = mostPlayed,
                topAlbums = albums,
                topArtists = artists,
                topPlaylists = playlists,
                fetchedAtMs = obj.optLong("fetchedAtMs", 0L),
                fetchedDayKey = obj.optString("fetchedDayKey", "")
            )
        } catch (_: Exception) { null }
    }

    private fun songToJson(song: SongItem): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("album", song.album)
        put("durationSeconds", song.durationSeconds)
        put("highResArtworkUrl", song.highResArtworkUrl)
        put("encryptedMediaUrl", song.encryptedMediaUrl)
        put("mediaPreviewUrl", song.mediaPreviewUrl)
        put("directStreamUrl", song.directStreamUrl)
        put("playCount", song.playCount)
        put("releaseDate", song.releaseDate)
        put("language", song.language)
        put("bitrateKbps", song.bitrateKbps)
    }

    private fun songFromJson(obj: JSONObject?): SongItem? {
        if (obj == null) return null
        val id = obj.optString("id").ifEmpty { return null }
        val streamUrl = obj.optString("directStreamUrl").ifEmpty { return null }
        return SongItem(
            id = id,
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            album = obj.optString("album"),
            durationSeconds = obj.optLong("durationSeconds", 180L),
            highResArtworkUrl = obj.optString("highResArtworkUrl"),
            encryptedMediaUrl = obj.optString("encryptedMediaUrl"),
            mediaPreviewUrl = obj.optString("mediaPreviewUrl"),
            directStreamUrl = streamUrl,
            playCount = obj.optLong("playCount", 0L),
            releaseDate = obj.optString("releaseDate"),
            language = obj.optString("language"),
            bitrateKbps = obj.optInt("bitrateKbps", 320)
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HTTP Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private fun getJson(url: String): String? = getJsonWithCookie(url, null, client)

    private fun getSearchJson(url: String): String? = getJsonWithCookie(url, null, searchClient)

    private fun getJsonWithCookie(
        url: String,
        cookie: String?,
        httpClient: OkHttpClient = client
    ): String? {
        return try {
            val builder = Request.Builder()
                .url(url)
                .addHeader("User-Agent", BROWSER_UA)
            if (!cookie.isNullOrEmpty()) {
                builder.addHeader("Cookie", cookie)
            }
            httpClient.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (_: Exception) { null }
    }
}
