package com.brave.jsabmusic.api

import com.brave.jsabmusic.api.model.AlbumItem
import com.brave.jsabmusic.api.model.ArtistItem
import com.brave.jsabmusic.api.model.PlaylistItem
import com.brave.jsabmusic.api.model.SongItem
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Supported language/region sections for Release Radar and Most Played Hits curation.
 */
enum class MusicLanguage(
    val code: String,
    val displayName: String,
    val cookieValue: String,
    val allowedLanguages: Set<String>,
    val worldwideChartIds: List<String>
) {
    ALL(
        code = "all",
        displayName = "All",
        cookieValue = "hindi,english,malayalam,tamil,kannada,telugu,punjabi",
        allowedLanguages = emptySet(),
        worldwideChartIds = listOf(
            "1134548194", // India Superhits Top 50
            "947987697",  // Global Pop
            "1134595537", // International: India Superhits Top 50
            "1134543272", // Hindi: India Superhits Top 50
            "1134705865", // Malayalam: India Superhits Top 50
            "1134651042"  // Tamil: India Superhits Top 50
        )
    ),
    MALAYALAM(
        code = "malayalam",
        displayName = "Malayalam",
        cookieValue = "malayalam",
        allowedLanguages = setOf("malayalam"),
        worldwideChartIds = listOf("1134705865", "951898142", "1139764479")
    ),
    TAMIL(
        code = "tamil",
        displayName = "Tamil",
        cookieValue = "tamil",
        allowedLanguages = setOf("tamil"),
        worldwideChartIds = listOf("1134651042", "1026391929", "1139646951")
    ),
    HINDI(
        code = "hindi",
        displayName = "Hindi",
        cookieValue = "hindi",
        allowedLanguages = setOf("hindi"),
        worldwideChartIds = listOf("1134543272", "946682072", "1139074020")
    ),
    ENGLISH(
        code = "english",
        displayName = "English",
        cookieValue = "english",
        allowedLanguages = setOf("english"),
        worldwideChartIds = listOf("1134595537", "945969391", "87510850")
    ),
    KANNADA(
        code = "kannada",
        displayName = "Kannada",
        cookieValue = "kannada",
        allowedLanguages = setOf("kannada"),
        worldwideChartIds = listOf("1134591169", "948035636", "1139761568")
    ),
    INTERNATIONAL(
        code = "international",
        displayName = "International",
        cookieValue = "english",
        allowedLanguages = setOf("english", "spanish", "french", "korean", "japanese", "portuguese", "italian", "german"),
        worldwideChartIds = listOf("947987697", "1134595537", "89593838", "902306817")
    ),
    OTHERS(
        code = "others",
        displayName = "Others",
        cookieValue = "telugu,punjabi",
        allowedLanguages = setOf("telugu", "punjabi", "marathi", "bengali", "gujarati", "bhojpuri", "haryanvi"),
        worldwideChartIds = listOf("1134643225", "1134543511", "951897805", "946945296")
    );

    fun matchesLanguage(songLanguage: String): Boolean {
        if (allowedLanguages.isEmpty()) return true
        val normalized = songLanguage.trim().lowercase(Locale.US)
        if (normalized.isEmpty() || normalized == "unknown") return true
        return normalized in allowedLanguages
    }
}

/**
 * Aggregated Home Feed payload for a given [MusicLanguage] section.
 */
data class LanguageHomeFeed(
    val language: MusicLanguage,
    val releaseRadarSongs: List<SongItem> = emptyList(),
    val mostPlayedSongs: List<SongItem> = emptyList(),
    val topAlbums: List<AlbumItem> = emptyList(),
    val topArtists: List<ArtistItem> = emptyList(),
    val topPlaylists: List<PlaylistItem> = emptyList(),
    val fetchedAtMs: Long = 0L,
    val fetchedDayKey: String = ""
)

/**
 * Pure JSON parsing, HTML unescaping, release-date ranking, and play-count ranking utilities.
 */
object FeedCurator {

    private val NUMERIC_HTML_ENTITY = Regex("&#(\\d+);")
    private val HEX_HTML_ENTITY = Regex("&#x([0-9a-fA-F]+);")

    fun currentDayKey(nowMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
    }

    /**
     * Filters, deduplicates, and sorts tracks for Release Radar:
     * strictly newest release date first (`YYYY-MM-DD` descending), breaking ties by play count.
     */
    fun curateReleaseRadar(
        songs: List<SongItem>,
        language: MusicLanguage
    ): List<SongItem> {
        return songs
            .asSequence()
            .filter { it.directStreamUrl.isNotEmpty() && language.matchesLanguage(it.language) }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<SongItem> { it.releaseDate.ifEmpty { "0000-00-00" } }
                    .thenByDescending { it.playCount }
            )
            .toList()
    }

    /**
     * Filters, deduplicates, and ranks tracks for Most Played Hits Worldwide:
     * strictly highest play count descending, breaking ties by release date descending.
     */
    fun curateMostPlayedHits(
        songs: List<SongItem>,
        language: MusicLanguage
    ): List<SongItem> {
        return songs
            .asSequence()
            .filter { it.directStreamUrl.isNotEmpty() && language.matchesLanguage(it.language) }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<SongItem> { it.playCount }
                    .thenByDescending { it.releaseDate.ifEmpty { "0000-00-00" } }
            )
            .toList()
    }

    fun formatPlayCount(count: Long): String {
        if (count <= 0L) return ""
        return when {
            count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB plays", count / 1_000_000_000.0)
            count >= 1_000_000L -> String.format(Locale.US, "%.1fM plays", count / 1_000_000.0)
            count >= 1_000L -> String.format(Locale.US, "%.1fK plays", count / 1_000.0)
            else -> "$count plays"
        }
    }

    fun formatReleaseDateShort(isoDate: String): String {
        val clean = isoDate.trim()
        if (clean.length < 10) return clean
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val formatter = SimpleDateFormat("MMM dd, yyyy", Locale.US)
            val date = parser.parse(clean.substring(0, 10)) ?: return clean
            formatter.format(date)
        } catch (_: Exception) {
            clean
        }
    }

    fun parseSongJson(obj: JSONObject, fallbackReleaseDate: String = "", fallbackLanguage: String = ""): SongItem? {
        val moreInfo = obj.optJSONObject("more_info")

        val id = obj.optString("id").ifEmpty {
            obj.optString("song_id").ifEmpty {
                moreInfo?.optString("id") ?: ""
            }
        }
        if (id.isEmpty()) return null

        val rawTitle = obj.optString("title").ifEmpty {
            obj.optString("song").ifEmpty {
                moreInfo?.optString("song") ?: ""
            }
        }
        val title = unescapeHtml(rawTitle).ifEmpty { "Unknown Track" }

        var rawArtist = moreInfo?.optString("primary_artists")?.ifEmpty { null }
            ?: moreInfo?.optString("singers")?.ifEmpty { null }
            ?: moreInfo?.optString("music")?.ifEmpty { null }
            ?: obj.optString("subtitle")?.ifEmpty { null }
            ?: obj.optString("primary_artists")?.ifEmpty { null }
            ?: obj.optString("singers")?.ifEmpty { null }
            ?: obj.optString("artist")?.ifEmpty { null }

        if (rawArtist.isNullOrEmpty() && moreInfo != null) {
            val artistMap = moreInfo.optJSONObject("artistMap")
            val primaryArtists = artistMap?.optJSONArray("primary_artists")
            if (primaryArtists != null && primaryArtists.length() > 0) {
                val names = mutableListOf<String>()
                for (i in 0 until primaryArtists.length()) {
                    val aObj = primaryArtists.optJSONObject(i)
                    val name = aObj?.optString("name")
                    if (!name.isNullOrEmpty()) names.add(name)
                }
                if (names.isNotEmpty()) rawArtist = names.joinToString(", ")
            }
        }

        val artist = unescapeHtml(rawArtist ?: "").ifEmpty { "JioSaavn Artist" }
        val rawAlbum = moreInfo?.optString("album") ?: obj.optString("album")
        val album = unescapeHtml(rawAlbum)
        val duration = moreInfo?.optString("duration")?.toLongOrNull()
            ?: moreInfo?.optLong("duration", 0L)?.takeIf { it > 0L }
            ?: obj.optString("duration").toLongOrNull()
            ?: obj.optLong("duration", 180L)

        val playCount = parseFlexibleLong(obj.opt("play_count"))
            .takeIf { it > 0L }
            ?: parseFlexibleLong(moreInfo?.opt("play_count"))

        val releaseDate = (moreInfo?.optString("release_date")?.ifEmpty { null }
            ?: obj.optString("release_date").ifEmpty { null }
            ?: fallbackReleaseDate).orEmpty()

        val language = (obj.optString("language").ifEmpty { null }
            ?: moreInfo?.optString("language")?.ifEmpty { null }
            ?: fallbackLanguage).orEmpty().lowercase(Locale.US)

        val rawImage = obj.optString("image").ifEmpty {
            obj.optString("artwork").ifEmpty {
                moreInfo?.optString("image") ?: ""
            }
        }
        val artwork = MediaUrlResolver.upgradeArtworkUrl(rawImage)

        val encryptedMediaUrl = moreInfo?.optString("encrypted_media_url") ?: obj.optString("encrypted_media_url")
        val mediaPreviewUrl = moreInfo?.optString("media_preview_url") ?: obj.optString("media_preview_url")
        val has320Flag = moreInfo?.optString("320kbps") ?: obj.optString("320kbps")
        val supports320 = has320Flag != "false"

        val (streamUrl, bitrate) = MediaUrlResolver.resolveStreamUrl(encryptedMediaUrl, mediaPreviewUrl, supports320)
        if (streamUrl.isEmpty()) return null

        return SongItem(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationSeconds = duration,
            highResArtworkUrl = artwork,
            encryptedMediaUrl = encryptedMediaUrl,
            mediaPreviewUrl = mediaPreviewUrl,
            directStreamUrl = streamUrl,
            playCount = playCount,
            releaseDate = releaseDate,
            language = language,
            bitrateKbps = bitrate
        )
    }

    fun parseAlbumJson(obj: JSONObject): AlbumItem? {
        val moreInfo = obj.optJSONObject("more_info")
        val type = obj.optString("type")
        val id = if (type == "song" && moreInfo != null) {
            moreInfo.optString("album_id").ifEmpty { obj.optString("id") }
        } else {
            obj.optString("id")
        }.ifEmpty { return null }

        val rawName = if (type == "song" && moreInfo != null) {
            moreInfo.optString("album").ifEmpty { obj.optString("title") }
        } else {
            obj.optString("title").ifEmpty { obj.optString("album_id") }
        }
        val name = unescapeHtml(rawName).ifEmpty { return null }

        val year = moreInfo?.optString("year")?.ifEmpty { null }
            ?: obj.optString("year").ifEmpty { null }
            ?: moreInfo?.optString("release_date")?.take(4)
            ?: ""

        val rawArtist = moreInfo?.optString("primary_artists")?.ifEmpty { null }
            ?: moreInfo?.optString("music")?.ifEmpty { null }
            ?: obj.optString("subtitle")?.ifEmpty { null }
            ?: obj.optString("primary_artists")?.ifEmpty { null }
            ?: obj.optString("music")
            ?: ""
        val artist = unescapeHtml(rawArtist)
        val rawImage = obj.optString("image").ifEmpty { moreInfo?.optString("image") ?: "" }
        val artwork = MediaUrlResolver.upgradeArtworkUrl(rawImage)
        val songCount = moreInfo?.optString("song_count")?.toIntOrNull()
            ?: moreInfo?.optInt("song_count", 0)
            ?: obj.optInt("song_count", 0)

        return AlbumItem(id = id, name = name, year = year, artist = artist, artworkUrl = artwork, songCount = songCount)
    }

    fun parseArtistJson(obj: JSONObject): ArtistItem? {
        val id = obj.optString("id").ifEmpty { obj.optString("artistid") }.ifEmpty { return null }
        val name = unescapeHtml(obj.optString("title").ifEmpty { obj.optString("name") }).ifEmpty { return null }
        val rawImage = obj.optString("image").ifEmpty { "" }
        val artwork = MediaUrlResolver.upgradeArtworkUrl(rawImage)
        val followers = obj.optJSONObject("more_info")?.optString("follower_count") ?: obj.optString("follower_count")
        return ArtistItem(id = id, name = name, artworkUrl = artwork, followerCount = followers)
    }

    fun parsePlaylistJson(obj: JSONObject): PlaylistItem? {
        val moreInfo = obj.optJSONObject("more_info")
        val id = obj.optString("id").ifEmpty { return null }
        val name = unescapeHtml(obj.optString("title")).ifEmpty { return null }
        val rawImage = obj.optString("image").ifEmpty { moreInfo?.optString("image") ?: "" }
        val artwork = MediaUrlResolver.upgradeArtworkUrl(rawImage)
        val songCount = moreInfo?.optString("song_count")?.toIntOrNull()
            ?: moreInfo?.optInt("song_count", 0)
            ?: obj.optString("count").toIntOrNull()
            ?: obj.optInt("song_count", 0)
        val followers = moreInfo?.optString("follower_count") ?: obj.optString("follower_count")
        return PlaylistItem(id = id, name = name, artworkUrl = artwork, songCount = songCount, followerCount = followers)
    }

    private fun parseFlexibleLong(value: Any?): Long {
        return when (value) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    fun unescapeHtml(input: String): String {
        if (input.isEmpty()) return ""
        var text = input
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&rsquo;", "'")
            .replace("&lsquo;", "'")
            .replace("&rdquo;", "\"")
            .replace("&ldquo;", "\"")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")

        text = NUMERIC_HTML_ENTITY.replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        text = HEX_HTML_ENTITY.replace(text) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        return text.trim()
    }
}
