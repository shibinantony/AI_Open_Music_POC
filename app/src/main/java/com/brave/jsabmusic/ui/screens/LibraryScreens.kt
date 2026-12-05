package com.brave.jsabmusic.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.firebase.FirebaseSyncManager
import com.brave.jsabmusic.player.PlayerController
import com.brave.jsabmusic.ui.components.PlayAllHeaderRow
import com.brave.jsabmusic.ui.components.SongList

@Composable
fun LibrarySongScreen(
    title: String,
    subtitle: String,
    emptyMessage: String,
    songs: List<SongItem>,
    currentSong: SongItem?,
    isPlaying: Boolean,
    likedSongs: List<SongItem>,
    dislikedIds: Set<String>,
    firebaseSyncManager: FirebaseSyncManager,
    playerController: PlayerController,
    onRadioPlay: (SongItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleSongs = remember(songs, dislikedIds) {
        songs.filter { it.id !in dislikedIds }
    }

    Column(modifier = modifier.fillMaxSize()) {
        PlayAllHeaderRow(
            title = "$title (${visibleSongs.size})",
            subtitle = subtitle,
            onPlayAll = { playerController.playAll(visibleSongs, shuffle = false) },
            onShuffleAll = { playerController.playAll(visibleSongs, shuffle = true) },
            isEnabled = visibleSongs.isNotEmpty()
        )
        SongList(
            songs = visibleSongs,
            currentSong = currentSong,
            isPlaying = isPlaying,
            likedSongs = likedSongs,
            dislikedIds = dislikedIds,
            firebaseSyncManager = firebaseSyncManager,
            playerController = playerController,
            emptyMessage = emptyMessage,
            showPlayCount = true,
            modifier = Modifier.weight(1f),
            onSongClick = { song -> playerController.playSong(song, visibleSongs) },
            onRadioPlay = onRadioPlay
        )
    }
}
