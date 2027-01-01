package com.brave.jsabmusic.player

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.brave.jsabmusic.api.MediaUrlResolver
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.equalizer.HardwareEqualizerManager
import com.brave.jsabmusic.service.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Audio Playback Controller powered by AndroidX Media3 / ExoPlayer.
 * Manages high-bitrate CDN playback, gapless queues, bitrate fallback recovery,
 * audio focus, lock-screen media integration, shuffle, and repeat modes.
 */
class PlayerController(private val context: Context) {

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(audioAttributes, true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setHandleAudioBecomingNoisy(true)
        .build()

    val equalizerManager = HardwareEqualizerManager(context)

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var progressTrackerJob: Job? = null
    private var artworkJob: Job? = null

    private val _currentSong = MutableStateFlow<SongItem?>(null)
    val currentSong: StateFlow<SongItem?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<SongItem>>(emptyList())
    val queue: StateFlow<List<SongItem>> = _queue.asStateFlow()

    private val _shuffleModeEnabled = MutableStateFlow(false)
    val shuffleModeEnabled: StateFlow<Boolean> = _shuffleModeEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    /** Callback invoked when a track actively starts playing (not on passive session restore). */
    var onSongStarted: ((SongItem, List<SongItem>) -> Unit)? = null

    private var currentIndex = 0
    private var suppressNextTransitionCallback = false
    private val attemptedFallbackIds = mutableSetOf<String>()
    private var originalQueue: List<SongItem> = emptyList()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                _isPlaying.value = playing
                if (playing) {
                    _playbackError.value = null
                    startPlaybackService()
                    startProgressTracker()
                    equalizerManager.attachToAudioSession(exoPlayer.audioSessionId)
                } else {
                    stopProgressTracker()
                }
            }

            override fun onRepeatModeChanged(repeatModeVal: Int) {
                _repeatMode.value = repeatModeVal
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val mediaId = mediaItem?.mediaId ?: return
                val song = _queue.value.find { it.id == mediaId } ?: return
                _currentSong.value = song
                currentIndex = _queue.value.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
                _currentPositionMs.value = 0L
                _durationMs.value = (song.durationSeconds * 1000L).coerceAtLeast(0L)
                loadArtworkBytesForLockscreen(song)

                if (suppressNextTransitionCallback) {
                    suppressNextTransitionCallback = false
                } else {
                    onSongStarted?.invoke(song, _queue.value)
                }
                equalizerManager.attachToAudioSession(exoPlayer.audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _durationMs.value = exoPlayer.duration.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val activeSong = _currentSong.value
                val activeIndex = exoPlayer.currentMediaItemIndex
                if (activeSong != null && attemptedFallbackIds.add(activeSong.id)) {
                    val fallbackUrl = MediaUrlResolver.fallbackStreamUrls(activeSong.directStreamUrl).firstOrNull()
                    if (fallbackUrl != null && activeIndex in 0 until exoPlayer.mediaItemCount) {
                        val fallbackSong = activeSong.copy(directStreamUrl = fallbackUrl, bitrateKbps = 160)
                        val updatedQueue = _queue.value.toMutableList().apply {
                            val idx = indexOfFirst { it.id == activeSong.id }
                            if (idx >= 0) set(idx, fallbackSong)
                        }
                        _queue.value = updatedQueue
                        _currentSong.value = fallbackSong
                        createMediaItem(fallbackSong)?.let { replacement ->
                            exoPlayer.replaceMediaItem(activeIndex, replacement)
                            exoPlayer.prepare()
                            exoPlayer.play()
                            return
                        }
                    }
                }

                _playbackError.value = "Unable to stream \"${activeSong?.title ?: "track"}\""
                if (exoPlayer.hasNextMediaItem()) {
                    exoPlayer.seekToNextMediaItem()
                    exoPlayer.prepare()
                    exoPlayer.play()
                }
            }
        })
    }

    fun clearPlaybackError() {
        _playbackError.value = null
    }

    private fun startPlaybackService() {
        try {
            val serviceIntent = Intent(context, PlaybackService::class.java)
            context.startService(serviceIntent)
        } catch (_: Exception) {}
    }

    private fun loadArtworkBytesForLockscreen(song: SongItem) {
        if (song.highResArtworkUrl.isEmpty()) return
        artworkJob?.cancel()
        artworkJob = scope.launch(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(song.highResArtworkUrl)
                    .allowHardware(false)
                    .build()
                val result = (context.imageLoader.execute(request) as? SuccessResult)?.drawable
                val bitmap = (result as? BitmapDrawable)?.bitmap ?: return@launch
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
                val artworkBytes = stream.toByteArray()

                withContext(Dispatchers.Main) {
                    val currentItem = exoPlayer.currentMediaItem
                    if (currentItem != null && currentItem.mediaId == song.id) {
                        val updatedMetadata = currentItem.mediaMetadata.buildUpon()
                            .setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                            .build()
                        val updatedItem = currentItem.buildUpon()
                            .setMediaMetadata(updatedMetadata)
                            .build()
                        val idx = exoPlayer.currentMediaItemIndex
                        if (idx in 0 until exoPlayer.mediaItemCount) {
                            exoPlayer.replaceMediaItem(idx, updatedItem)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun createMediaItem(item: SongItem): MediaItem? {
        if (item.directStreamUrl.isEmpty()) return null
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setAlbumTitle(item.album)
            .apply {
                if (item.highResArtworkUrl.isNotEmpty()) {
                    setArtworkUri(Uri.parse(item.highResArtworkUrl))
                }
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(item.directStreamUrl)
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * Loads a previously saved session in paused state without starting playback
     * or re-recording history in Firestore.
     */
    fun restorePausedSession(song: SongItem, playlist: List<SongItem>) {
        if (playlist.isEmpty() || _currentSong.value != null) return
        try {
            val mediaItems = playlist.mapNotNull { createMediaItem(it) }
            if (mediaItems.isEmpty()) return
            val targetIdx = playlist.indexOfFirst { it.id == song.id }.coerceIn(0, mediaItems.size - 1)
            suppressNextTransitionCallback = true
            originalQueue = playlist
            _queue.value = playlist
            currentIndex = targetIdx
            _currentSong.value = playlist[targetIdx]
            _currentPositionMs.value = 0L
            _durationMs.value = (playlist[targetIdx].durationSeconds * 1000L).coerceAtLeast(0L)
            exoPlayer.setMediaItems(mediaItems, targetIdx, 0L)
            exoPlayer.repeatMode = _repeatMode.value
            exoPlayer.shuffleModeEnabled = false
            exoPlayer.playWhenReady = false
            exoPlayer.prepare()
            loadArtworkBytesForLockscreen(playlist[targetIdx])
        } catch (_: Exception) {}
    }

    fun playSong(song: SongItem, playlist: List<SongItem> = listOf(song)) {
        try {
            startPlaybackService()
            _playbackError.value = null

            val validSongs = playlist.filter { it.directStreamUrl.isNotEmpty() }
            if (validSongs.isEmpty()) return
            val safeIndex = validSongs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            val targetSong = validSongs[safeIndex]

            if (!_shuffleModeEnabled.value) {
                originalQueue = validSongs
            }
            _queue.value = validSongs
            currentIndex = safeIndex
            _currentSong.value = targetSong
            _currentPositionMs.value = 0L
            _durationMs.value = (targetSong.durationSeconds * 1000L).coerceAtLeast(0L)

            val mediaItems = validSongs.mapNotNull { createMediaItem(it) }
            if (mediaItems.isNotEmpty()) {
                exoPlayer.setMediaItems(mediaItems, safeIndex.coerceIn(0, mediaItems.size - 1), 0L)
                exoPlayer.repeatMode = _repeatMode.value
                exoPlayer.shuffleModeEnabled = false
                exoPlayer.prepare()
                exoPlayer.play()
                loadArtworkBytesForLockscreen(targetSong)
            }
        } catch (e: Exception) {
            _playbackError.value = "Playback error: ${e.localizedMessage ?: "unknown"}"
        }
    }

    /**
     * Plays an entire playlist, applying a uniform random permutation when [shuffle] is true.
     */
    fun playAll(playlist: List<SongItem>, shuffle: Boolean = false) {
        val playable = playlist.filter { it.directStreamUrl.isNotEmpty() }
        if (playable.isEmpty()) return
        _shuffleModeEnabled.value = shuffle
        val targetQueue = if (shuffle) playable.shuffled() else playable
        exoPlayer.shuffleModeEnabled = false
        playSong(targetQueue.first(), targetQueue)
    }

    /** Removes a disliked or skipped track from the active queue and timeline. */
    fun removeSongFromQueue(songId: String) {
        val currentQ = _queue.value
        if (currentQ.none { it.id == songId }) return
        val newQueue = currentQ.filter { it.id != songId }
        _queue.value = newQueue

        val wasCurrent = _currentSong.value?.id == songId
        for (i in 0 until exoPlayer.mediaItemCount) {
            if (exoPlayer.getMediaItemAt(i).mediaId == songId) {
                exoPlayer.removeMediaItem(i)
                break
            }
        }

        if (wasCurrent) {
            if (newQueue.isNotEmpty()) {
                if (exoPlayer.currentMediaItem == null || exoPlayer.playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekToDefaultPosition(0)
                    exoPlayer.play()
                }
            } else {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                _currentSong.value = null
                _isPlaying.value = false
                _currentPositionMs.value = 0L
                _durationMs.value = 0L
            }
        }
    }

    /**
     * Toggles uniform queue shuffle without interrupting or re-buffering the active song.
     */
    fun toggleShuffle() {
        val nextState = !_shuffleModeEnabled.value
        _shuffleModeEnabled.value = nextState
        exoPlayer.shuffleModeEnabled = false

        val current = _currentSong.value ?: return
        val currentQ = _queue.value
        if (currentQ.size > 1) {
            val remaining = if (nextState) {
                currentQ.filter { it.id != current.id }.shuffled()
            } else {
                val base = if (originalQueue.isNotEmpty()) originalQueue else currentQ
                base.filter { it.id != current.id }
            }
            val newQueue = listOf(current) + remaining
            _queue.value = newQueue
            currentIndex = 0

            val activeIdx = exoPlayer.currentMediaItemIndex
            if (activeIdx in 0 until exoPlayer.mediaItemCount) {
                if (activeIdx > 0) {
                    exoPlayer.removeMediaItems(0, activeIdx)
                }
                if (exoPlayer.mediaItemCount > 1) {
                    exoPlayer.removeMediaItems(1, exoPlayer.mediaItemCount)
                }
                val trailingItems = remaining.mapNotNull { createMediaItem(it) }
                if (trailingItems.isNotEmpty()) {
                    exoPlayer.addMediaItems(1, trailingItems)
                }
            }
        }
    }

    fun cycleRepeatMode() {
        val nextMode = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = nextMode
        exoPlayer.repeatMode = nextMode
    }

    fun togglePlay() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            startPlaybackService()
            if (exoPlayer.playbackState == Player.STATE_IDLE && _currentSong.value != null) {
                exoPlayer.prepare()
            }
            exoPlayer.play()
        }
    }

    fun skipNext() {
        if (_queue.value.isEmpty()) return
        if (_repeatMode.value == Player.REPEAT_MODE_ONE) {
            val nextIndex = (currentIndex + 1) % _queue.value.size
            playSong(_queue.value[nextIndex], _queue.value)
            return
        }
        if (exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
        } else if ((_repeatMode.value == Player.REPEAT_MODE_ALL || _shuffleModeEnabled.value) && _queue.value.isNotEmpty()) {
            exoPlayer.seekToDefaultPosition(0)
            exoPlayer.play()
        }
    }

    fun skipPrevious() {
        if (_queue.value.isEmpty()) return
        if (exoPlayer.currentPosition > 3000L) {
            exoPlayer.seekTo(0L)
            return
        }
        if (exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekToPreviousMediaItem()
        } else if (_repeatMode.value == Player.REPEAT_MODE_ALL && _queue.value.isNotEmpty()) {
            val lastIndex = _queue.value.size - 1
            exoPlayer.seekToDefaultPosition(lastIndex)
            exoPlayer.play()
        } else {
            exoPlayer.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _durationMs.value.coerceAtLeast(0L))
        exoPlayer.seekTo(clamped)
        _currentPositionMs.value = clamped
    }

    fun setVolume(volume: Float) {
        exoPlayer.volume = volume.coerceIn(0.0f, 1.0f)
    }

    private fun startProgressTracker() {
        stopProgressTracker()
        progressTrackerJob = scope.launch {
            while (isActive) {
                if (exoPlayer.isPlaying) {
                    _currentPositionMs.value = exoPlayer.currentPosition.coerceAtLeast(0L)
                    _durationMs.value = exoPlayer.duration.coerceAtLeast(0L)
                }
                delay(400)
            }
        }
    }

    private fun stopProgressTracker() {
        progressTrackerJob?.cancel()
        progressTrackerJob = null
    }

    fun release() {
        stopProgressTracker()
        equalizerManager.release()
        exoPlayer.release()
    }
}
