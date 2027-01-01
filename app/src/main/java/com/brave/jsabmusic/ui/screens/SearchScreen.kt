package com.brave.jsabmusic.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.brave.jsabmusic.api.model.AlbumItem
import com.brave.jsabmusic.api.model.ArtistItem
import com.brave.jsabmusic.api.model.PlaylistItem
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.firebase.FirebaseSyncManager
import com.brave.jsabmusic.player.PlayerController
import com.brave.jsabmusic.ui.components.EmptyState
import com.brave.jsabmusic.ui.components.LoadMoreButton
import com.brave.jsabmusic.ui.components.SongList
import com.brave.jsabmusic.ui.components.formatFollowers
import com.brave.jsabmusic.ui.theme.AmoledBlack
import com.brave.jsabmusic.ui.theme.AmoledCard
import com.brave.jsabmusic.ui.theme.SovereignBlue
import com.brave.jsabmusic.ui.theme.SovereignBlueAccent
import com.brave.jsabmusic.ui.theme.SpotifyCard
import com.brave.jsabmusic.ui.theme.SpotifyElevated
import com.brave.jsabmusic.ui.theme.TextPrimary
import com.brave.jsabmusic.ui.theme.TextSecondary

private val SEARCH_TABS = listOf("Songs", "Albums", "Artists", "Playlists")

private data class BrowseCategory(
    val title: String,
    val query: String,
    val color: Color
)

private val BROWSE_CATEGORIES = listOf(
    BrowseCategory("Malayalam New", "Malayalam new songs 2026", Color(0xFF0EA5E9)),
    BrowseCategory("Hindi Chartbusters", "Hindi top hits", Color(0xFFE11D48)),
    BrowseCategory("Tamil Hits", "Tamil latest songs", Color(0xFF7C3AED)),
    BrowseCategory("Global Pop", "English global pop hits", Color(0xFF059669)),
    BrowseCategory("Arijit Singh", "Arijit Singh", Color(0xFFD97706)),
    BrowseCategory("Sushin Shyam", "Sushin Shyam", Color(0xFF2563EB)),
    BrowseCategory("Anirudh Mix", "Anirudh Ravichander", Color(0xFF9333EA)),
    BrowseCategory("Kannada Melodies", "Kannada hit songs", Color(0xFF0D9488))
)

@Composable
fun SearchScreen(
    searchQuery: String,
    selectedTab: Int,
    autoFocusRequestId: Int,
    songResults: List<SongItem>,
    albumResults: List<AlbumItem>,
    artistResults: List<ArtistItem>,
    playlistResults: List<PlaylistItem>,
    hasMoreSongs: Boolean,
    hasMoreAlbums: Boolean,
    hasMoreArtists: Boolean,
    hasMorePlaylists: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    currentSong: SongItem?,
    isPlaying: Boolean,
    likedSongs: List<SongItem>,
    dislikedIds: Set<String>,
    firebaseSyncManager: FirebaseSyncManager,
    playerController: PlayerController,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onTabSelected: (Int) -> Unit,
    onLoadMoreSongs: () -> Unit,
    onLoadMoreAlbums: () -> Unit,
    onLoadMoreArtists: () -> Unit,
    onLoadMorePlaylists: () -> Unit,
    onAlbumClick: (AlbumItem) -> Unit,
    onArtistClick: (ArtistItem) -> Unit,
    onPlaylistClick: (PlaylistItem) -> Unit,
    onSongRadio: (SongItem) -> Unit,
    onAlbumRadio: (AlbumItem) -> Unit,
    onArtistRadio: (ArtistItem) -> Unit,
    onPlaylistRadio: (PlaylistItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val searchFocusRequester = remember { FocusRequester() }
    var isInputPlaced by remember { mutableStateOf(false) }
    var isInputFocused by remember { mutableStateOf(false) }
    var lastHandledFocusId by remember { mutableIntStateOf(0) }

    val visibleSongResults = remember(songResults, dislikedIds) {
        songResults.filter { it.id !in dislikedIds }
    }

    // Request focus and show the soft keyboard exactly once after layout & window focus are ready
    LaunchedEffect(autoFocusRequestId, isInputPlaced, windowInfo.isWindowFocused) {
        if (autoFocusRequestId > lastHandledFocusId && isInputPlaced && windowInfo.isWindowFocused) {
            lastHandledFocusId = autoFocusRequestId
            if (!isInputFocused) {
                withFrameNanos { }
                try {
                    searchFocusRequester.requestFocus()
                } catch (_: IllegalStateException) {
                    return@LaunchedEffect
                }
                withFrameNanos { }
            }
            keyboardController?.show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onQueryChange,
            placeholder = {
                Text("What do you want to listen to?", color = TextSecondary, fontSize = 14.sp)
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = SovereignBlue
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = {
                        onClearQuery()
                        if (!isInputFocused) {
                            try {
                                searchFocusRequester.requestFocus()
                            } catch (_: IllegalStateException) { }
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Search",
                            tint = TextSecondary
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focusManager.clearFocus()
                keyboardController?.hide()
            }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SpotifyElevated,
                unfocusedContainerColor = SpotifyCard,
                focusedBorderColor = SovereignBlue,
                unfocusedBorderColor = Color(0xFF1E293B),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = SovereignBlue
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(searchFocusRequester)
                .onGloballyPositioned { isInputPlaced = true }
                .onFocusChanged { focusState ->
                    isInputFocused = focusState.isFocused
                }
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (searchQuery.trim().length >= 2) {
            SearchTabBar(
                selectedTab = selectedTab,
                tabs = SEARCH_TABS,
                onTabSelected = onTabSelected
            )
            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp)
                        .height(2.dp),
                    color = SovereignBlue,
                    trackColor = AmoledCard
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
            }

            val isInitialSearchEmpty = isLoading &&
                songResults.isEmpty() && albumResults.isEmpty() &&
                artistResults.isEmpty() && playlistResults.isEmpty()

            if (isInitialSearchEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = SovereignBlue)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Searching JioSaavn...", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            } else {
                when (selectedTab) {
                    0 -> SongList(
                        songs = visibleSongResults,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        likedSongs = likedSongs,
                        dislikedIds = dislikedIds,
                        firebaseSyncManager = firebaseSyncManager,
                        playerController = playerController,
                        hasMore = hasMoreSongs,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = onLoadMoreSongs,
                        showPlayCount = true,
                        modifier = Modifier.weight(1f),
                        onSongClick = { song ->
                            playerController.playSong(song, visibleSongResults)
                        },
                        onRadioPlay = onSongRadio
                    )
                    1 -> AlbumList(
                        albums = albumResults,
                        hasMore = hasMoreAlbums,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = onLoadMoreAlbums,
                        modifier = Modifier.weight(1f),
                        onAlbumClick = onAlbumClick,
                        onRadioClick = onAlbumRadio
                    )
                    2 -> ArtistList(
                        artists = artistResults,
                        hasMore = hasMoreArtists,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = onLoadMoreArtists,
                        modifier = Modifier.weight(1f),
                        onArtistClick = onArtistClick,
                        onRadioClick = onArtistRadio
                    )
                    3 -> PlaylistList(
                        playlists = playlistResults,
                        hasMore = hasMorePlaylists,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = onLoadMorePlaylists,
                        modifier = Modifier.weight(1f),
                        onPlaylistClick = onPlaylistClick,
                        onRadioClick = onPlaylistRadio
                    )
                }
            }
        } else {
            Text(
                text = "Browse Categories",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(BROWSE_CATEGORIES) { cat ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cat.color.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, cat.color.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .height(78.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onQueryChange(cat.query)
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            Text(
                                text = cat.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTabBar(
    selectedTab: Int,
    tabs: List<String>,
    onTabSelected: (Int) -> Unit
) {
    ScrollableTabRow(
        selectedTabIndex = selectedTab,
        containerColor = AmoledBlack,
        contentColor = SovereignBlue,
        edgePadding = 0.dp,
        indicator = { tabPositions ->
            TabRowDefaults.SecondaryIndicator(
                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                color = SovereignBlue
            )
        }
    ) {
        tabs.forEachIndexed { index, label ->
            Tab(
                selected = selectedTab == index,
                onClick = { onTabSelected(index) },
                text = {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                        color = if (selectedTab == index) SovereignBlue else TextSecondary
                    )
                }
            )
        }
    }
}

@Composable
private fun AlbumList(
    albums: List<AlbumItem>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    onAlbumClick: (AlbumItem) -> Unit,
    onRadioClick: (AlbumItem) -> Unit
) {
    if (albums.isEmpty()) {
        EmptyState("No albums found", modifier)
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(albums, key = { it.id }) { album ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onAlbumClick(album) },
                color = AmoledBlack
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = album.artworkUrl,
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = album.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                if (album.artist.isNotEmpty()) append(album.artist)
                                if (album.year.isNotEmpty()) {
                                    if (album.artist.isNotEmpty()) append(" · ")
                                    append(album.year)
                                }
                            },
                            fontSize = 13.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onRadioClick(album) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = "Play Album Radio",
                            tint = SovereignBlueAccent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    if (album.songCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AmoledCard)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${album.songCount} tracks",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = SovereignBlue
                            )
                        }
                    }
                }
            }
        }
        if (hasMore) {
            item { LoadMoreButton(label = "Load More Albums", isLoading = isLoadingMore, onClick = onLoadMore) }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun ArtistList(
    artists: List<ArtistItem>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    onArtistClick: (ArtistItem) -> Unit,
    onRadioClick: (ArtistItem) -> Unit
) {
    if (artists.isEmpty()) {
        EmptyState("No artists found", modifier)
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(artists, key = { it.id }) { artist ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onArtistClick(artist) },
                color = AmoledBlack
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (artist.artworkUrl.isNotEmpty()) {
                        AsyncImage(
                            model = artist.artworkUrl,
                            contentDescription = artist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(AmoledCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = SovereignBlue,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = artist.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (artist.followerCount.isNotEmpty())
                                "${formatFollowers(artist.followerCount)} followers" else "Artist",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { onRadioClick(artist) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = "Play Artist Radio",
                            tint = SovereignBlueAccent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AmoledCard)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Top Tracks",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = SovereignBlue
                        )
                    }
                }
            }
        }
        if (hasMore) {
            item { LoadMoreButton(label = "Load More Artists", isLoading = isLoadingMore, onClick = onLoadMore) }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun PlaylistList(
    playlists: List<PlaylistItem>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    onPlaylistClick: (PlaylistItem) -> Unit,
    onRadioClick: (PlaylistItem) -> Unit
) {
    if (playlists.isEmpty()) {
        EmptyState("No playlists found", modifier)
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(playlists, key = { it.id }) { playlist ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onPlaylistClick(playlist) },
                color = AmoledBlack
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (playlist.artworkUrl.isNotEmpty()) {
                        AsyncImage(
                            model = playlist.artworkUrl,
                            contentDescription = playlist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AmoledCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlaylistPlay,
                                contentDescription = null,
                                tint = SovereignBlue,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                if (playlist.songCount > 0) append("${playlist.songCount} songs")
                                if (playlist.followerCount.isNotEmpty() && playlist.followerCount != "0") {
                                    if (playlist.songCount > 0) append(" · ")
                                    append("${formatFollowers(playlist.followerCount)} followers")
                                }
                            }.ifEmpty { "Playlist" },
                            fontSize = 13.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onRadioClick(playlist) }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = "Play Playlist Radio",
                            tint = SovereignBlueAccent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AmoledCard)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Open",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = SovereignBlue
                        )
                    }
                }
            }
        }
        if (hasMore) {
            item { LoadMoreButton(label = "Load More Playlists", isLoading = isLoadingMore, onClick = onLoadMore) }
        }
        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}
