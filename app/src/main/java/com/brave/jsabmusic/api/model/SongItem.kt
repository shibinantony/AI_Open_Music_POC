package com.brave.jsabmusic.api.model

/**
 * Represents a playable audio track resolved from JioSaavn.
 */
data class SongItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Long,
    val highResArtworkUrl: String,
    val encryptedMediaUrl: String = "",
    val mediaPreviewUrl: String = "",
    val directStreamUrl: String = "",
    val playCount: Long = 0L,
    val releaseDate: String = "",
    val language: String = "",
    val bitrateKbps: Int = 320
)
