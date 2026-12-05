package com.brave.jsabmusic.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.brave.jsabmusic.api.FeedCurator
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.firebase.FirebaseSyncManager
import com.brave.jsabmusic.player.PlayerController
import com.brave.jsabmusic.ui.theme.AmoledBlack
import com.brave.jsabmusic.ui.theme.AmoledCard
import com.brave.jsabmusic.ui.theme.GoldAccent
import com.brave.jsabmusic.ui.theme.HeartRed
import com.brave.jsabmusic.ui.theme.RadarEmerald
import com.brave.jsabmusic.ui.theme.SovereignBlue
import com.brave.jsabmusic.ui.theme.SovereignBlueAccent
import com.brave.jsabmusic.ui.theme.SpotifyCard
import com.brave.jsabmusic.ui.theme.TextPrimary
import com.brave.jsabmusic.ui.theme.TextSecondary

@Composable
fun PlayAllHeaderRow(
    title: String,
    subtitle: String = "",
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    isEnabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isEnabled) SovereignBlue else AmoledCard,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = isEnabled, onClick = onPlayAll)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play All",
                        tint = if (isEnabled) AmoledBlack else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Play All",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isEnabled) AmoledBlack else TextSecondary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AmoledCard,
                border = BorderStroke(1.dp, if (isEnabled) SovereignBlue else Color(0xFF1E293B)),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = isEnabled, onClick = onShuffleAll)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle All",
                        tint = if (isEnabled) SovereignBlue else TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Shuffle",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isEnabled) SovereignBlue else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun LoadMoreButton(
    label: String,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = AmoledCard,
            border = BorderStroke(1.dp, SovereignBlue.copy(alpha = 0.5f)),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(enabled = !isLoading, onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = SovereignBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Loading...",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SovereignBlueAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = SovereignBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
fun SongList(
    songs: List<SongItem>,
    currentSong: SongItem?,
    isPlaying: Boolean,
    likedSongs: List<SongItem>,
    firebaseSyncManager: FirebaseSyncManager,
    playerController: PlayerController? = null,
    dislikedIds: Set<String> = emptySet(),
    emptyMessage: String = "No songs found",
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    showRank: Boolean = false,
    showReleaseDate: Boolean = false,
    showPlayCount: Boolean = false,
    modifier: Modifier = Modifier,
    onSongClick: (SongItem) -> Unit,
    onRadioPlay: ((SongItem) -> Unit)? = null
) {
    val likedIds = remember(likedSongs) { likedSongs.map { it.id }.toSet() }
    val visibleSongs = remember(songs, dislikedIds) {
        songs.filter { it.id !in dislikedIds }
    }

    if (visibleSongs.isEmpty()) {
        EmptyState(emptyMessage, modifier)
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        itemsIndexed(visibleSongs, key = { _, song -> song.id }) { index, song ->
            SongRowItem(
                song = song,
                isCurrentlyPlaying = currentSong?.id == song.id && isPlaying,
                isLiked = likedIds.contains(song.id),
                isDisliked = dislikedIds.contains(song.id),
                rankNumber = if (showRank) index + 1 else null,
                showReleaseDate = showReleaseDate,
                showPlayCount = showPlayCount,
                onLikeToggle = { firebaseSyncManager.toggleLike(song) },
                onDislikeToggle = {
                    firebaseSyncManager.toggleDislike(song)
                    playerController?.removeSongFromQueue(song.id)
                },
                onRadioPlay = onRadioPlay?.let { cb -> { cb(song) } },
                onClick = { onSongClick(song) }
            )
        }
        if (hasMore && onLoadMore != null) {
            item {
                LoadMoreButton(
                    label = "Load More Songs",
                    isLoading = isLoadingMore,
                    onClick = onLoadMore
                )
            }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
fun SongRowItem(
    song: SongItem,
    isCurrentlyPlaying: Boolean,
    isLiked: Boolean = false,
    isDisliked: Boolean = false,
    rankNumber: Int? = null,
    showReleaseDate: Boolean = false,
    showPlayCount: Boolean = false,
    onLikeToggle: () -> Unit = {},
    onDislikeToggle: () -> Unit = {},
    onRadioPlay: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = if (isCurrentlyPlaying) Color(0xFF0F172A) else AmoledBlack
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rankNumber != null) {
                Text(
                    text = "$rankNumber",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (rankNumber <= 3) GoldAccent else TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }

            AsyncImage(
                model = song.highResArtworkUrl,
                contentDescription = song.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(8.dp))
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrentlyPlaying) SovereignBlue else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val metaTag = when {
                    showReleaseDate && song.releaseDate.isNotEmpty() ->
                        "Released ${FeedCurator.formatReleaseDateShort(song.releaseDate)}"
                    showPlayCount && song.playCount > 0L ->
                        FeedCurator.formatPlayCount(song.playCount)
                    else -> ""
                }
                if (metaTag.isNotEmpty()) {
                    Text(
                        text = metaTag,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (showReleaseDate) RadarEmerald else SovereignBlueAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onRadioPlay != null) {
                IconButton(
                    onClick = onRadioPlay,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiTethering,
                        contentDescription = "Play Radio",
                        tint = SovereignBlueAccent,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            IconButton(
                onClick = onLikeToggle,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = "Like Song",
                    tint = if (isLiked) HeartRed else TextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = onDislikeToggle,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (isDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                    contentDescription = "Dislike Song",
                    tint = if (isDisliked) Color(0xFFEF4444) else TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(AmoledCard)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${song.bitrateKbps}K",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SovereignBlue
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                color = TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SpotifyCard,
                    border = BorderStroke(1.dp, SovereignBlue),
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onRetry)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Retry",
                            tint = SovereignBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retry",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SovereignBlue
                        )
                    }
                }
            }
        }
    }
}

fun formatFollowers(raw: String): String {
    val count = raw.toLongOrNull() ?: return raw
    return when {
        count >= 1_000_000 -> "${count / 1_000_000}M"
        count >= 1_000 -> "${count / 1_000}K"
        else -> count.toString()
    }
}
