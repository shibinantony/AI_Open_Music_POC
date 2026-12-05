package com.brave.jsabmusic

import com.brave.jsabmusic.api.FeedCurator
import com.brave.jsabmusic.api.MediaUrlResolver
import com.brave.jsabmusic.api.MusicLanguage
import com.brave.jsabmusic.api.model.SongItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedCuratorAndResolverTest {

    private val encryptedSample =
        "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyryhkSYK5IH2E7FCO52VR6yhNbcEbes5iCcja4+W8xhE0SwtCJToN4Bw7tS9a8Gtq"

    @Test
    fun resolveStreamUrl_decryptsTo320KbpsAnd160KbpsCorrectly() {
        val (url320, bitrate320) = MediaUrlResolver.resolveStreamUrl(encryptedSample, "", supports320Kbps = true)
        assertEquals("https://aac.saavncdn.com/871/c2febd353f3a076a406fa37510f31f9f_320.mp4", url320)
        assertEquals(320, bitrate320)

        val (url160, bitrate160) = MediaUrlResolver.resolveStreamUrl(encryptedSample, "", supports320Kbps = false)
        assertEquals("https://aac.saavncdn.com/871/c2febd353f3a076a406fa37510f31f9f_160.mp4", url160)
        assertEquals(160, bitrate160)

        val fallbacks = MediaUrlResolver.fallbackStreamUrls(url320)
        assertTrue(fallbacks.contains(url160))
    }

    @Test
    fun upgradeArtworkUrl_upgradesTo500x500Https() {
        val upgraded = MediaUrlResolver.upgradeArtworkUrl("http://c.saavncdn.com/871/test-150x150.jpg")
        assertEquals("https://c.saavncdn.com/871/test-500x500.jpg", upgraded)
    }

    @Test
    fun parseSongJson_extractsMetadataPlayCountAndReleaseDate() {
        val raw = JSONObject(
            """
            {
              "id": "track_1",
              "title": "Kaaval Mizhiye (From &quot;Athimanoharam&quot;)",
              "language": "malayalam",
              "play_count": "21602234",
              "image": "http://c.saavncdn.com/974/test-150x150.jpg",
              "more_info": {
                "album": "Athimanoharam",
                "primary_artists": "K.S. Harisankar &amp; Shreya",
                "duration": "245",
                "release_date": "2026-11-29",
                "320kbps": "true",
                "encrypted_media_url": "$encryptedSample"
              }
            }
            """.trimIndent()
        )

        val parsed = FeedCurator.parseSongJson(raw)!!
        assertEquals("Kaaval Mizhiye (From \"Athimanoharam\")", parsed.title)
        assertEquals("K.S. Harisankar & Shreya", parsed.artist)
        assertEquals("malayalam", parsed.language)
        assertEquals(21_602_234L, parsed.playCount)
        assertEquals("2026-11-29", parsed.releaseDate)
        assertEquals(320, parsed.bitrateKbps)
        assertEquals(245L, parsed.durationSeconds)
    }

    @Test
    fun curateReleaseRadar_filtersByLanguageAndSortsNewestFirst() {
        val pool = listOf(
            SongItem("1", "Old Mal", "A", "Alb", 200, "", directStreamUrl = "https://x/1.mp4", releaseDate = "2026-10-01", language = "malayalam"),
            SongItem("2", "Hindi Track", "B", "Alb", 200, "", directStreamUrl = "https://x/2.mp4", releaseDate = "2026-12-05", language = "hindi"),
            SongItem("3", "Newest Mal", "C", "Alb", 200, "", directStreamUrl = "https://x/3.mp4", releaseDate = "2026-12-04", language = "malayalam"),
            SongItem("3", "Newest Mal Duplicate", "C", "Alb", 200, "", directStreamUrl = "https://x/3.mp4", releaseDate = "2026-12-04", language = "malayalam")
        )

        val malReleases = FeedCurator.curateReleaseRadar(pool, MusicLanguage.MALAYALAM)
        assertEquals(listOf("3", "1"), malReleases.map { it.id })

        val allReleases = FeedCurator.curateReleaseRadar(pool, MusicLanguage.ALL)
        assertEquals(listOf("2", "3", "1"), allReleases.map { it.id })
    }

    @Test
    fun curateMostPlayedHits_ranksHighestWorldwidePlaysFirst() {
        val pool = listOf(
            SongItem("a", "Hit Low", "A", "Alb", 200, "", directStreamUrl = "https://x/a.mp4", playCount = 500_000L, language = "english"),
            SongItem("b", "Hit Peak", "B", "Alb", 200, "", directStreamUrl = "https://x/b.mp4", playCount = 163_914_881L, language = "english"),
            SongItem("c", "Regional Only", "C", "Alb", 200, "", directStreamUrl = "https://x/c.mp4", playCount = 200_000_000L, language = "hindi")
        )

        val englishHits = FeedCurator.curateMostPlayedHits(pool, MusicLanguage.ENGLISH)
        assertEquals(listOf("b", "a"), englishHits.map { it.id })

        val allHits = FeedCurator.curateMostPlayedHits(pool, MusicLanguage.ALL)
        assertEquals(listOf("c", "b", "a"), allHits.map { it.id })
    }

    @Test
    fun formattingHelpers_formatPlayCountAndReleaseDateCleanly() {
        assertEquals("163.9M plays", FeedCurator.formatPlayCount(163_914_881L))
        assertEquals("21.7M plays", FeedCurator.formatPlayCount(21_676_361L))
        assertEquals("8.6K plays", FeedCurator.formatPlayCount(8_601L))
        assertEquals("Dec 04, 2026", FeedCurator.formatReleaseDateShort("2026-12-04"))
    }
}
