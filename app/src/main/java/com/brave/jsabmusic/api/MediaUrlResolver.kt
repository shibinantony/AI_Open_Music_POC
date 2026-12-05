package com.brave.jsabmusic.api

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * DES-ECB Media URL Decryption Engine for JioSaavn CDN streams.
 * Resolves encrypted media tokens into high-bitrate AAC/MP4 direct stream URLs
 * and upgrades artwork links to 500x500 HTTPS resolution.
 */
object MediaUrlResolver {

    private val DES_KEYS = listOf("38346591", "38346536")

    /**
     * Decrypts [encryptedUrl] and returns the highest available direct stream URL
     * (320 kbps when [supports320Kbps] is true, 160 kbps otherwise) along with the
     * resolved bitrate.
     */
    fun resolveStreamUrl(
        encryptedUrl: String,
        previewUrl: String,
        supports320Kbps: Boolean = true
    ): Pair<String, Int> {
        val targetSuffix = if (supports320Kbps) "_320.mp4" else "_160.mp4"
        val targetBitrate = if (supports320Kbps) 320 else 160

        if (encryptedUrl.isNotEmpty()) {
            for (keyStr in DES_KEYS) {
                try {
                    val keySpec = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "DES")
                    val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, keySpec)

                    val decodedBytes = Base64.getMimeDecoder().decode(encryptedUrl.trim())
                    val decryptedBytes = cipher.doFinal(decodedBytes)
                    val directUrl = String(decryptedBytes, Charsets.UTF_8).trim()

                    if (directUrl.startsWith("http")) {
                        val upgraded = upgradeBitrateUrl(directUrl, targetSuffix)
                        return upgraded to targetBitrate
                    }
                } catch (_: Exception) {
                    // Try secondary key
                }
            }
        }

        if (previewUrl.isNotEmpty()) {
            val resolved = upgradeBitrateUrl(
                previewUrl.replace("preview.saavncdn.com", "aac.saavncdn.com"),
                targetSuffix
            )
            return resolved to targetBitrate
        }

        return "" to 0
    }

    /** Returns the 320 kbps URL string for a song payload. */
    fun resolve320KbpsStreamUrl(encryptedUrl: String, previewUrl: String): String {
        return resolveStreamUrl(encryptedUrl, previewUrl, supports320Kbps = true).first
    }

    /** Produces fallback bitrate variants if a 320 kbps CDN object is unavailable. */
    fun fallbackStreamUrls(url: String): List<String> {
        if (url.isEmpty()) return emptyList()
        return listOf(
            url.replace("_320.mp4", "_160.mp4"),
            url.replace("_320.mp4", "_96.mp4")
        ).distinct().filter { it != url }
    }

    private fun upgradeBitrateUrl(url: String, targetSuffix: String): String {
        return url
            .replace("http://", "https://")
            .replace("_96_p.mp4", targetSuffix)
            .replace("_96.mp4", targetSuffix)
            .replace("_160.mp4", targetSuffix)
            .replace("_320.mp4", targetSuffix)
    }

    /**
     * Upgrades thumbnail URLs (e.g., 50x50, 150x150) to crisp 500x500 HTTPS artwork.
     */
    fun upgradeArtworkUrl(artworkUrl: String): String {
        if (artworkUrl.isEmpty()) return ""
        return artworkUrl
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
            .replace("http://", "https://")
    }
}
