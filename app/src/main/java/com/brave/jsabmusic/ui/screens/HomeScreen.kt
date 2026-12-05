package com.brave.jsabmusic.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import com.brave.jsabmusic.api.LanguageHomeFeed
import com.brave.jsabmusic.api.MusicLanguage
import com.brave.jsabmusic.api.model.AlbumItem
import com.brave.jsabmusic.api.model.ArtistItem
import com.brave.jsabmusic.api.model.PlaylistItem
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.firebase.FirebaseSyncManager
import com.brave.jsabmusic.player.PlayerController
import com.brave.jsabmusic.ui.components.EmptyState
import com.brave.jsabmusic.ui.components.LoadMoreButton
import com.brave.jsabmusic.ui.components.PlayAllHeaderRow
import com.brave.jsabmusic.ui.components.SongRowItem
import com.brave.jsabmusic.ui.theme.AmoledBlack
import com.brave.jsabmusic.ui.theme.AmoledCard
import com.brave.jsabmusic.ui.theme.RadarEmerald
import com.brave.jsabmusic.ui.theme.SovereignBlue
import com.brave.jsabmusic.ui.theme.SpotifyCard
import com.brave.jsabmusic.ui.theme.TextPrimary
import com.brave.jsabmusic.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    selectedLanguage: MusicLanguage,
    homeFeed: LanguageHomeFeed?,
    releaseRadarSongs: List<SongItem>,
    visibleReleaseCount: Int,
    mostPlayedSongs: List<SongItem>,
    visibleMostPlayedCount: Int,
    recentlyListened: List<SongItem>,
    currentSong: SongItem?,
    isPlaying: Boolean,
    likedSongs: List<SongItem>,
    dislikedIds: Set<String>,
    firebaseSyncManager: FirebaseSyncManager,
    playerController: PlayerController,
    isFeedLoading: Boolean,
    hasMoreReleases: Boolean,
    isReleasesLoadingMore: Boolean,
    onOpenSearch: () -> Unit,
    onLanguageSelected: (MusicLanguage) -> Unit,
    onRetryFeed: () -> Unit,
    onLoadMoreReleases: () -> Unit,
    onShowMoreHits: () -> Unit,
    onAlbumClick: (AlbumItem) -> Unit,
    onArtistClick: (ArtistItem) -> Unit,
    onPlaylistClick: (PlaylistItem) -> Unit,
    onRadioPlay: (SongItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val likedIds = remember(likedSongs) { likedSongs.map { it.id }.toSet() }
    val visibleReleasesAll = remember(releaseRadarSongs, dislikedIds) {
        releaseRadarSongs.filter { it.id !in dislikedIds }
    }
    val shownReleases = remember(visibleReleasesAll, visibleReleaseCount) {
        visibleReleasesAll.take(visibleReleaseCount)
    }
    val visibleMostPlayedAll = remember(mostPlayedSongs, dislikedIds) {
        mostPlayedSongs.filter { it.id !in dislikedIds }
    }
    val shownMostPlayed = remember(visibleMostPlayedAll, visibleMostPlayedCount) {
        visibleMostPlayedAll.take(visibleMostPlayedCount)
    }
    val visibleRecent = remember(recentlyListened, dislikedIds) {
        recentlyListened.filter { it.id !in dislikedIds }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Quick Search Pill
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = SpotifyCard,
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenSearch)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = SovereignBlue,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "What do you want to listen to?",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LanguageFilterChips(
            selectedLanguage = selectedLanguage,
            onLanguageSelected = onLanguageSelected
        )

        if (isFeedLoading && (visibleReleasesAll.isNotEmpty() || shownMostPlayed.isNotEmpty())) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(2.dp),
                color = SovereignBlue,
                trackColor = AmoledCard
            )
        }

        if (isFeedLoading && visibleReleasesAll.isEmpty() && shownMostPlayed.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SovereignBlue)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Loading ${selectedLanguage.displayName} Release Radar & Most Played...",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            return
        }

        if (!isFeedLoading && visibleReleasesAll.isEmpty() && shownMostPlayed.isEmpty()) {
            EmptyState(
                message = "Unable to load ${selectedLanguage.displayName} feed. Check your network connection and retry.",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                onRetry = onRetryFeed
            )
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Jump Back In Quick Picks Grid
            val quickPicks = visibleRecent.take(4)
            if (quickPicks.size >= 2) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickPicks.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { song ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SpotifyCard,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { playerController.playSong(song, visibleRecent) }
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            AsyncImage(
                                                model = song.highResArtworkUrl,
                                                contentDescription = song.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(52.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = song.title,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (currentSong?.id == song.id) SovereignBlue else TextPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(end = 8.dp)
                                            )
                                        }
                                    }
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            // ── Section 1: Release Radar (Latest Releases for Selected Language, 5 first) ──
            if (shownReleases.isNotEmpty()) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NewReleases,
                            contentDescription = null,
                            tint = RadarEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "RELEASE RADAR",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RadarEmerald
                        )
                    }
                    PlayAllHeaderRow(
                        title = if (selectedLanguage == MusicLanguage.ALL) {
                            "Latest Releases · All Languages"
                        } else {
                            "Latest in ${selectedLanguage.displayName}"
                        },
                        subtitle = "Freshly released tracks · Refreshed daily",
                        onPlayAll = { playerController.playAll(visibleReleasesAll, shuffle = false) },
                        onShuffleAll = { playerController.playAll(visibleReleasesAll, shuffle = true) },
                        isEnabled = visibleReleasesAll.isNotEmpty()
                    )
                }

                items(shownReleases, key = { "rr_${it.id}" }) { song ->
                    SongRowItem(
                        song = song,
                        isCurrentlyPlaying = currentSong?.id == song.id && isPlaying,
                        isLiked = likedIds.contains(song.id),
                        isDisliked = dislikedIds.contains(song.id),
                        showReleaseDate = true,
                        onLikeToggle = { firebaseSyncManager.toggleLike(song) },
                        onDislikeToggle = {
                            firebaseSyncManager.toggleDislike(song)
                            playerController.removeSongFromQueue(song.id)
                        },
                        onRadioPlay = { onRadioPlay(song) },
                        onClick = { playerController.playSong(song, visibleReleasesAll) }
                    )
                }

                if (shownReleases.size < visibleReleasesAll.size || hasMoreReleases) {
                    item {
                        LoadMoreButton(
                            label = "Show More Releases",
                            isLoading = isReleasesLoadingMore,
                            onClick = onLoadMoreReleases
                        )
                    }
                }
            }

            // ── Section 2: Most Played (5 first per Language Section, Worldwide on All) ──
            if (shownMostPlayed.isNotEmpty()) {
                val isGlobalTab = selectedLanguage == MusicLanguage.ALL || selectedLanguage == MusicLanguage.INTERNATIONAL
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = SovereignBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedLanguage == MusicLanguage.ALL) {
                                "MOST PLAYED WORLDWIDE"
                            } else {
                                "MOST PLAYED · ${selectedLanguage.displayName.uppercase()}"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = SovereignBlue
                        )
                    }
                    PlayAllHeaderRow(
                        title = if (selectedLanguage == MusicLanguage.ALL) {
                            "Most Played Worldwide"
                        } else {
                            "Most Played ${selectedLanguage.displayName}"
                        },
                        subtitle = if (isGlobalTab) {
                            "Highest played tracks globally · Refreshed daily"
                        } else {
                            "Top played ${selectedLanguage.displayName} tracks · Refreshed daily"
                        },
                        onPlayAll = { playerController.playAll(visibleMostPlayedAll, shuffle = false) },
                        onShuffleAll = { playerController.playAll(visibleMostPlayedAll, shuffle = true) },
                        isEnabled = visibleMostPlayedAll.isNotEmpty()
                    )
                }

                itemsIndexed(shownMostPlayed, key = { _, song -> "mp_${song.id}" }) { index, song ->
                    SongRowItem(
                        song = song,
                        isCurrentlyPlaying = currentSong?.id == song.id && isPlaying,
                        isLiked = likedIds.contains(song.id),
                        isDisliked = dislikedIds.contains(song.id),
                        rankNumber = index + 1,
                        showPlayCount = true,
                        onLikeToggle = { firebaseSyncManager.toggleLike(song) },
                        onDislikeToggle = {
                            firebaseSyncManager.toggleDislike(song)
                            playerController.removeSongFromQueue(song.id)
                        },
                        onRadioPlay = { onRadioPlay(song) },
                        onClick = { playerController.playSong(song, visibleMostPlayedAll) }
                    )
                }

                if (shownMostPlayed.size < visibleMostPlayedAll.size) {
                    item {
                        LoadMoreButton(
                            label = "Show More Hits (${visibleMostPlayedAll.size - shownMostPlayed.size} remaining)",
                            isLoading = false,
                            onClick = onShowMoreHits
                        )
                    }
                }
            }

            // ── Section 3: New Release Albums ──
            if (homeFeed?.topAlbums?.isNotEmpty() == true) {
                item {
                    SectionHeader("New Release Albums")
                    HorizontalAlbumRow(
                        albums = homeFeed.topAlbums,
                        onAlbumClick = onAlbumClick
                    )
                }
            }

            // ── Section 4: Popular Artists ──
            if (homeFeed?.topArtists?.isNotEmpty() == true) {
                item {
                    SectionHeader("Popular Artists")
                    HorizontalArtistRow(
                        artists = homeFeed.topArtists,
                        onArtistClick = onArtistClick
                    )
                }
            }

            // ── Section 5: Top Charts & Playlists ──
            if (homeFeed?.topPlaylists?.isNotEmpty() == true) {
                item {
                    SectionHeader("Top Charts & Playlists")
                    HorizontalPlaylistRow(
                        playlists = homeFeed.topPlaylists,
                        onPlaylistClick = onPlaylistClick
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(90.dp)) }
        }
    }
}

@Composable
private fun LanguageFilterChips(
    selectedLanguage: MusicLanguage,
    onLanguageSelected: (MusicLanguage) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(MusicLanguage.values(), key = { it.code }) { lang ->
            val isSelected = lang == selectedLanguage
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) SovereignBlue else AmoledCard,
                border = BorderStroke(1.dp, if (isSelected) SovereignBlue else Color(0xFF1E293B)),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onLanguageSelected(lang) }
            ) {
                Text(
                    text = lang.displayName,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) AmoledBlack else TextSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
    )
}

@Composable
private fun HorizontalAlbumRow(
    albums: List<AlbumItem>,
    onAlbumClick: (AlbumItem) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(albums, key = { it.id }) { album ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onAlbumClick(album) }
            ) {
                AsyncImage(
                    model = album.artworkUrl,
                    contentDescription = album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = album.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = album.artist.ifEmpty { "Album" },
                    fontSize = 11.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HorizontalArtistRow(
    artists: List<ArtistItem>,
    onArtistClick: (ArtistItem) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(artists, key = { it.id }) { artist ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onArtistClick(artist) }
            ) {
                if (artist.artworkUrl.isNotEmpty()) {
                    AsyncImage(
                        model = artist.artworkUrl,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(AmoledCard),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = SovereignBlue,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = artist.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun HorizontalPlaylistRow(
    playlists: List<PlaylistItem>,
    onPlaylistClick: (PlaylistItem) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(playlists, key = { it.id }) { playlist ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onPlaylistClick(playlist) }
            ) {
                AsyncImage(
                    model = playlist.artworkUrl,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = playlist.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val countText = if (playlist.songCount > 0) "${playlist.songCount} tracks" else "Chart Playlist"
                Text(
                    text = countText,
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}
