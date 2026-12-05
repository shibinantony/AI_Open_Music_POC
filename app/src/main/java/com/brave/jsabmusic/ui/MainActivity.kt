package com.brave.jsabmusic.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.brave.jsabmusic.R
import com.brave.jsabmusic.api.FeedCurator
import com.brave.jsabmusic.api.JioSaavnApiClient
import com.brave.jsabmusic.api.MusicLanguage
import com.brave.jsabmusic.api.model.AlbumItem
import com.brave.jsabmusic.api.model.ArtistItem
import com.brave.jsabmusic.api.model.PlaylistItem
import com.brave.jsabmusic.api.model.SongItem
import com.brave.jsabmusic.firebase.FirebaseSyncManager
import com.brave.jsabmusic.player.PlayerController
import com.brave.jsabmusic.service.PlaybackService
import com.brave.jsabmusic.timer.SleepTimerManager
import com.brave.jsabmusic.ui.components.CollectionDetailSheet
import com.brave.jsabmusic.ui.components.CollectionDetailState
import com.brave.jsabmusic.ui.components.EqualizerSheet
import com.brave.jsabmusic.ui.components.NowPlayingSheet
import com.brave.jsabmusic.ui.components.SleepTimerSheet
import com.brave.jsabmusic.ui.components.UserProfileSheet
import com.brave.jsabmusic.ui.components.formatFollowers
import com.brave.jsabmusic.ui.screens.HomeScreen
import com.brave.jsabmusic.ui.screens.LibrarySongScreen
import com.brave.jsabmusic.ui.screens.SearchScreen
import com.brave.jsabmusic.ui.theme.AmoledBlack
import com.brave.jsabmusic.ui.theme.HeartRed
import com.brave.jsabmusic.ui.theme.JSABMusicTheme
import com.brave.jsabmusic.ui.theme.SovereignBlue
import com.brave.jsabmusic.ui.theme.SovereignBlueAccent
import com.brave.jsabmusic.ui.theme.SpotifyCard
import com.brave.jsabmusic.ui.theme.SpotifyNavBar
import com.brave.jsabmusic.ui.theme.TextPrimary
import com.brave.jsabmusic.ui.theme.TextSecondary
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

class MainActivity : ComponentActivity() {

    private lateinit var playerController: PlayerController
    private lateinit var firebaseSyncManager: FirebaseSyncManager
    private val sleepTimerManager = SleepTimerManager()
    private var isServiceBound = false
    private var lastActiveDayKey = FeedCurator.currentDayKey()
    private val dayRefreshTick = mutableIntStateOf(0)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            isServiceBound = true
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            isServiceBound = false
        }
    }

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        JioSaavnApiClient.initPersistence(applicationContext)
        JioSaavnApiClient.evictStaleCacheIfNeeded()

        firebaseSyncManager = FirebaseSyncManager(applicationContext)
        playerController = PlaybackService.playerControllerInstance
            ?: PlayerController(applicationContext).also {
                PlaybackService.playerControllerInstance = it
            }
        sleepTimerManager.setPlayerController(playerController)

        playerController.onSongStarted = { song, queue ->
            firebaseSyncManager.recordSongPlayed(song)
            firebaseSyncManager.saveLastSession(song, queue)
        }

        checkNotificationPermission()
        bindPlaybackService()

        setContent {
            JSABMusicTheme {
                MainPlayerScreen(
                    playerController = playerController,
                    sleepTimerManager = sleepTimerManager,
                    firebaseSyncManager = firebaseSyncManager,
                    dayRefreshTick = dayRefreshTick.intValue
                )
            }
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun bindPlaybackService() {
        try {
            val serviceIntent = Intent(this, PlaybackService::class.java)
            bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)
        } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        JioSaavnApiClient.evictStaleCacheIfNeeded()
        val today = FeedCurator.currentDayKey()
        if (today != lastActiveDayKey) {
            lastActiveDayKey = today
            dayRefreshTick.intValue += 1
        }
    }

    override fun onDestroy() {
        if (isServiceBound) {
            try { unbindService(serviceConnection) } catch (_: Exception) {}
            isServiceBound = false
        }
        super.onDestroy()
    }
}

private enum class MainNavSection(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    LIKED_MUSIC("Liked"),
    RECENT("Recent")
}

private fun getTimeGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
fun MainPlayerScreen(
    playerController: PlayerController,
    sleepTimerManager: SleepTimerManager,
    firebaseSyncManager: FirebaseSyncManager,
    dayRefreshTick: Int = 0
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    // Navigation state
    var currentSection by remember { mutableStateOf(MainNavSection.HOME) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var shouldAutoFocusSearch by remember { mutableStateOf(false) }

    // Search results and pagination state
    var songResults by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var albumResults by remember { mutableStateOf<List<AlbumItem>>(emptyList()) }
    var artistResults by remember { mutableStateOf<List<ArtistItem>>(emptyList()) }
    var playlistResults by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }

    var songPage by remember { mutableIntStateOf(1) }
    var albumPage by remember { mutableIntStateOf(1) }
    var artistPage by remember { mutableIntStateOf(1) }
    var playlistPage by remember { mutableIntStateOf(1) }

    var hasMoreSongs by remember { mutableStateOf(true) }
    var hasMoreAlbums by remember { mutableStateOf(true) }
    var hasMoreArtists by remember { mutableStateOf(true) }
    var hasMorePlaylists by remember { mutableStateOf(true) }

    var isSearchLoading by remember { mutableStateOf(false) }
    var isSearchLoadingMore by remember { mutableStateOf(false) }

    // Home feed state (Release Radar + Worldwide Most Played Hits)
    var selectedLanguage by remember { mutableStateOf(MusicLanguage.ALL) }
    var homeFeed by remember { mutableStateOf(JioSaavnApiClient.getCachedFeed(MusicLanguage.ALL)) }
    var releaseRadarSongs by remember { mutableStateOf(homeFeed?.releaseRadarSongs ?: emptyList()) }
    var visibleReleaseCount by remember { mutableIntStateOf(5) }
    var mostPlayedSongs by remember { mutableStateOf(homeFeed?.mostPlayedSongs ?: emptyList()) }
    var visibleMostPlayedCount by remember { mutableIntStateOf(5) }
    var releaseRadarPage by remember { mutableIntStateOf(1) }
    var hasMoreReleases by remember { mutableStateOf(true) }
    var isReleasesLoadingMore by remember { mutableStateOf(false) }
    var isFeedLoading by remember { mutableStateOf(homeFeed == null) }
    var manualRefreshCounter by remember { mutableIntStateOf(0) }
    var lastHandledRefreshCounter by remember { mutableIntStateOf(0) }

    // Modal sheets
    var showEqualizer by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showUserProfile by remember { mutableStateOf(false) }
    var collectionDetail by remember { mutableStateOf<CollectionDetailState?>(null) }

    // Reactive player and cloud states
    val currentSong by playerController.currentSong.collectAsState()
    val isPlaying by playerController.isPlaying.collectAsState()
    val positionMs by playerController.currentPositionMs.collectAsState()
    val durationMs by playerController.durationMs.collectAsState()
    val playbackError by playerController.playbackError.collectAsState()
    val isTimerRunning by sleepTimerManager.isTimerRunning.collectAsState()
    val currentUser by firebaseSyncManager.currentUser.collectAsState()
    val likedSongs by firebaseSyncManager.likedSongs.collectAsState()
    val recentlyListened by firebaseSyncManager.recentlyListened.collectAsState()
    val dislikedIds by firebaseSyncManager.dislikedIds.collectAsState()

    var searchJob by remember { mutableStateOf<Job?>(null) }
    var collectionJob by remember { mutableStateOf<Job?>(null) }

    BackHandler(enabled = currentSection != MainNavSection.HOME) {
        focusManager.clearFocus()
        keyboardController?.hide()
        currentSection = MainNavSection.HOME
    }

    LaunchedEffect(playbackError) {
        val msg = playbackError ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        playerController.clearPlaybackError()
    }

    // Google Sign-In launcher
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken != null) {
                val credential = GoogleAuthProvider.getCredential(idToken, null)
                firebaseSyncManager.signInWithGoogle(credential) { success, errMsg ->
                    if (success) {
                        Toast.makeText(context, "Welcome, ${account.displayName ?: "Listener"}!", Toast.LENGTH_SHORT).show()
                        scope.launch {
                            val restored = firebaseSyncManager.restoreLastSession()
                            if (restored != null && playerController.currentSong.value == null) {
                                playerController.restorePausedSession(restored.first, restored.second)
                            }
                        }
                    } else {
                        Toast.makeText(context, "Sign-in notice: ${errMsg ?: "Verification failed"}", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                val name = account.displayName ?: "Google Listener"
                val email = account.email ?: ""
                firebaseSyncManager.signInWithProfile(name, email, account.photoUrl?.toString())
                Toast.makeText(context, "Signed in as $name", Toast.LENGTH_SHORT).show()
            }
        } catch (e: ApiException) {
            val hint = when (e.statusCode) {
                10 -> "Google Sign-In configuration missing SHA-1 fingerprint. Local cloud profile remains available."
                12500 -> "Google Sign-In cancelled."
                else -> "Sign-in notice (${e.statusCode}): ${e.localizedMessage ?: "Try Cloud Sync Profile"}"
            }
            Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Sign-in error: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    // Load live Release Radar & Per-Language Most Played Hits whenever section, day, or manual refresh changes
    LaunchedEffect(selectedLanguage, dayRefreshTick, manualRefreshCounter) {
        val isManualRefresh = manualRefreshCounter != lastHandledRefreshCounter
        lastHandledRefreshCounter = manualRefreshCounter

        releaseRadarPage = 1
        visibleReleaseCount = 5
        visibleMostPlayedCount = 5
        hasMoreReleases = true

        val cached = if (!isManualRefresh) JioSaavnApiClient.getCachedFeed(selectedLanguage) else null
        if (cached != null) {
            homeFeed = cached
            releaseRadarSongs = cached.releaseRadarSongs
            mostPlayedSongs = cached.mostPlayedSongs
            isFeedLoading = false
        } else {
            if (homeFeed?.language != selectedLanguage) {
                homeFeed = null
                releaseRadarSongs = emptyList()
                mostPlayedSongs = emptyList()
            }
            isFeedLoading = true
        }

        try {
            val live = JioSaavnApiClient.getHomeFeedForLanguage(
                language = selectedLanguage,
                forceRefresh = isManualRefresh
            )
            homeFeed = live
            releaseRadarSongs = live.releaseRadarSongs
            mostPlayedSongs = live.mostPlayedSongs
        } catch (_: Exception) {
        } finally {
            isFeedLoading = false
        }
    }

    // Restore last paused session cleanly without starting playback
    LaunchedEffect(Unit) {
        try {
            if (playerController.currentSong.value == null) {
                val restored = firebaseSyncManager.restoreLastSession()
                if (restored != null) {
                    playerController.restorePausedSession(restored.first, restored.second)
                }
            }
        } catch (_: Exception) {}
    }

    // Auto-focus Search input on entering Search tab
    LaunchedEffect(currentSection, shouldAutoFocusSearch) {
        if (currentSection == MainNavSection.SEARCH && shouldAutoFocusSearch) {
            delay(60)
            try {
                searchFocusRequester.requestFocus()
                keyboardController?.show()
            } catch (_: Exception) {}
            shouldAutoFocusSearch = false
        }
    }

    fun triggerSearch(query: String) {
        searchJob?.cancel()
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) {
            songResults = emptyList()
            albumResults = emptyList()
            artistResults = emptyList()
            playlistResults = emptyList()
            songPage = 1; albumPage = 1; artistPage = 1; playlistPage = 1
            hasMoreSongs = true; hasMoreAlbums = true; hasMoreArtists = true; hasMorePlaylists = true
            isSearchLoading = false
            return
        }
        searchJob = scope.launch {
            delay(280)
            isSearchLoading = true
            songPage = 1; albumPage = 1; artistPage = 1; playlistPage = 1
            try {
                val results = JioSaavnApiClient.searchAll(cleanQuery)
                songResults = results.songs
                albumResults = results.albums
                artistResults = results.artists
                playlistResults = results.playlists
                hasMoreSongs = results.songs.size >= 10
                hasMoreAlbums = results.albums.size >= 5
                hasMoreArtists = results.artists.size >= 5
                hasMorePlaylists = results.playlists.size >= 5
            } catch (_: Exception) {
            } finally {
                isSearchLoading = false
            }
        }
    }

    fun loadMoreReleases() {
        val visibleNonDislikedCount = releaseRadarSongs.count { it.id !in dislikedIds }
        if (visibleReleaseCount < visibleNonDislikedCount) {
            visibleReleaseCount = (visibleReleaseCount + 5).coerceAtMost(visibleNonDislikedCount)
            return
        }
        if (isReleasesLoadingMore || !hasMoreReleases) return
        scope.launch {
            isReleasesLoadingMore = true
            val nextPage = releaseRadarPage + 1
            val more = JioSaavnApiClient.fetchMoreReleaseRadar(selectedLanguage, page = nextPage)
            if (more.isEmpty()) {
                hasMoreReleases = false
            } else {
                val existingIds = releaseRadarSongs.map { it.id }.toSet()
                val merged = releaseRadarSongs + more.filter { it.id !in existingIds }
                releaseRadarSongs = merged.sortedWith(
                    compareByDescending<SongItem> { it.releaseDate.ifEmpty { "0000-00-00" } }
                        .thenByDescending { it.playCount }
                )
                releaseRadarPage = nextPage
                visibleReleaseCount += 5
                if (more.size < 5) hasMoreReleases = false
            }
            isReleasesLoadingMore = false
        }
    }

    fun startRadioFromSong(seedSong: SongItem) {
        scope.launch {
            Toast.makeText(context, "Starting Radio for \"${seedSong.title}\"...", Toast.LENGTH_SHORT).show()
            val radioQueue = JioSaavnApiClient.getRadioSongs(seedSong)
            val filtered = (listOf(seedSong) + radioQueue).filter { it.id !in dislikedIds }
            if (filtered.isNotEmpty()) {
                playerController.playSong(filtered.first(), filtered)
            } else {
                Toast.makeText(context, "Unable to build radio queue", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openAlbumDetail(album: AlbumItem) {
        collectionJob?.cancel()
        collectionDetail = CollectionDetailState(
            title = album.name,
            subtitle = buildString {
                if (album.artist.isNotEmpty()) append(album.artist)
                if (album.year.isNotEmpty()) {
                    if (album.artist.isNotEmpty()) append(" · ")
                    append(album.year)
                }
            }.ifEmpty { "Album" },
            badge = "ALBUM",
            artworkUrl = album.artworkUrl,
            isArtist = false,
            isLoading = true
        )
        collectionJob = scope.launch {
            val songs = JioSaavnApiClient.getAlbumSongs(album.id, album.name)
            collectionDetail = collectionDetail?.copy(isLoading = false, songs = songs)
        }
    }

    fun openArtistDetail(artist: ArtistItem) {
        collectionJob?.cancel()
        collectionDetail = CollectionDetailState(
            title = artist.name,
            subtitle = if (artist.followerCount.isNotEmpty())
                "${formatFollowers(artist.followerCount)} followers" else "Artist",
            badge = "ARTIST TOP TRACKS",
            artworkUrl = artist.artworkUrl,
            isArtist = true,
            isLoading = true
        )
        collectionJob = scope.launch {
            val songs = JioSaavnApiClient.getArtistSongs(artist.id, artist.name)
            collectionDetail = collectionDetail?.copy(isLoading = false, songs = songs)
        }
    }

    fun openPlaylistDetail(playlist: PlaylistItem) {
        collectionJob?.cancel()
        collectionDetail = CollectionDetailState(
            title = playlist.name,
            subtitle = if (playlist.songCount > 0) "${playlist.songCount} tracks" else "Playlist",
            badge = "PLAYLIST",
            artworkUrl = playlist.artworkUrl,
            isArtist = false,
            isLoading = true
        )
        collectionJob = scope.launch {
            val songs = JioSaavnApiClient.getPlaylistSongs(playlist.id, playlist.name)
            collectionDetail = collectionDetail?.copy(isLoading = false, songs = songs)
        }
    }

    Scaffold(
        containerColor = AmoledBlack,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, AmoledBlack.copy(alpha = 0.96f), AmoledBlack)
                        )
                    )
            ) {
                currentSong?.let { active ->
                    val isSongLiked = likedSongs.any { it.id == active.id }
                    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showNowPlaying = true },
                        color = SpotifyCard,
                        border = BorderStroke(1.dp, Color(0xFF1E293B)),
                        tonalElevation = 8.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = active.highResArtworkUrl,
                                    contentDescription = active.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = active.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = active.artist,
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(
                                    onClick = { firebaseSyncManager.toggleLike(active) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSongLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Like Song",
                                        tint = if (isSongLiked) HeartRed else TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { playerController.togglePlay() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = SovereignBlue,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { playerController.skipNext() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "Next Track",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp),
                                color = SovereignBlue,
                                trackColor = Color(0xFF1E293B)
                            )
                        }
                    }
                }

                Surface(
                    color = SpotifyNavBar,
                    border = BorderStroke(0.5.dp, Color(0xFF1E293B))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MainNavSection.values().forEach { section ->
                            val isSelected = currentSection == section
                            val icon = when (section) {
                                MainNavSection.HOME -> if (isSelected) Icons.Filled.Home else Icons.Outlined.Home
                                MainNavSection.SEARCH -> if (isSelected) Icons.Filled.Search else Icons.Outlined.Search
                                MainNavSection.LIKED_MUSIC -> if (isSelected) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder
                                MainNavSection.RECENT -> if (isSelected) Icons.Filled.History else Icons.Outlined.History
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (section == MainNavSection.SEARCH) {
                                            shouldAutoFocusSearch = true
                                        } else {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                        }
                                        currentSection = section
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = section.label,
                                    tint = if (isSelected) SovereignBlue else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = section.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) SovereignBlue else TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Top Greeting & Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_serene_doll_music),
                        contentDescription = "JSAB Music Logo",
                        tint = Color.Unspecified,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = getTimeGreeting(),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "JSAB Music · Ad-Free 320 kbps",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = SovereignBlueAccent
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SpotifyCard,
                    border = BorderStroke(1.dp, Color(0xFF1E293B))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                JioSaavnApiClient.clearHomeFeedCache()
                                manualRefreshCounter += 1
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Daily Feeds",
                                tint = if (isFeedLoading) SovereignBlue else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = { showEqualizer = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Studio Equalizer",
                                tint = SovereignBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = { showSleepTimer = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (isTimerRunning) SovereignBlue else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = { showUserProfile = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            if (currentUser?.photoUrl != null) {
                                AsyncImage(
                                    model = currentUser?.photoUrl,
                                    contentDescription = "User Profile",
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = "User Profile",
                                    tint = if (currentUser?.isAnonymous == false) SovereignBlue else TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            when (currentSection) {
                MainNavSection.HOME -> {
                    HomeScreen(
                        selectedLanguage = selectedLanguage,
                        homeFeed = homeFeed,
                        releaseRadarSongs = releaseRadarSongs,
                        visibleReleaseCount = visibleReleaseCount,
                        mostPlayedSongs = mostPlayedSongs,
                        visibleMostPlayedCount = visibleMostPlayedCount,
                        recentlyListened = recentlyListened,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        likedSongs = likedSongs,
                        dislikedIds = dislikedIds,
                        firebaseSyncManager = firebaseSyncManager,
                        playerController = playerController,
                        isFeedLoading = isFeedLoading,
                        hasMoreReleases = hasMoreReleases,
                        isReleasesLoadingMore = isReleasesLoadingMore,
                        onOpenSearch = {
                            shouldAutoFocusSearch = true
                            currentSection = MainNavSection.SEARCH
                        },
                        onLanguageSelected = { lang ->
                            if (selectedLanguage != lang) {
                                selectedLanguage = lang
                            }
                        },
                        onRetryFeed = {
                            JioSaavnApiClient.clearHomeFeedCache()
                            manualRefreshCounter += 1
                        },
                        onLoadMoreReleases = { loadMoreReleases() },
                        onShowMoreHits = { visibleMostPlayedCount += 10 },
                        onAlbumClick = { openAlbumDetail(it) },
                        onArtistClick = { openArtistDetail(it) },
                        onPlaylistClick = { openPlaylistDetail(it) },
                        onRadioPlay = { startRadioFromSong(it) },
                        modifier = Modifier.weight(1f)
                    )
                }

                MainNavSection.SEARCH -> {
                    SearchScreen(
                        searchQuery = searchQuery,
                        selectedTab = selectedTab,
                        searchFocusRequester = searchFocusRequester,
                        songResults = songResults,
                        albumResults = albumResults,
                        artistResults = artistResults,
                        playlistResults = playlistResults,
                        hasMoreSongs = hasMoreSongs,
                        hasMoreAlbums = hasMoreAlbums,
                        hasMoreArtists = hasMoreArtists,
                        hasMorePlaylists = hasMorePlaylists,
                        isLoading = isSearchLoading,
                        isLoadingMore = isSearchLoadingMore,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        likedSongs = likedSongs,
                        dislikedIds = dislikedIds,
                        firebaseSyncManager = firebaseSyncManager,
                        playerController = playerController,
                        onQueryChange = { q ->
                            searchQuery = q
                            triggerSearch(q)
                        },
                        onClearQuery = {
                            searchQuery = ""
                            triggerSearch("")
                            selectedTab = 0
                        },
                        onTabSelected = { selectedTab = it },
                        onLoadMoreSongs = {
                            val clean = searchQuery.trim()
                            if (!isSearchLoadingMore && hasMoreSongs && clean.length >= 2) {
                                scope.launch {
                                    isSearchLoadingMore = true
                                    val nextPage = songPage + 1
                                    val more = JioSaavnApiClient.searchSongsPage(clean, nextPage, 10)
                                    val newItems = more.filter { m -> songResults.none { it.id == m.id } }
                                    songResults = songResults + newItems
                                    songPage = nextPage
                                    if (more.isEmpty() || newItems.isEmpty() || more.size < 10) hasMoreSongs = false
                                    isSearchLoadingMore = false
                                }
                            }
                        },
                        onLoadMoreAlbums = {
                            val clean = searchQuery.trim()
                            if (!isSearchLoadingMore && hasMoreAlbums && clean.length >= 2) {
                                scope.launch {
                                    isSearchLoadingMore = true
                                    val nextPage = albumPage + 1
                                    val more = JioSaavnApiClient.searchAlbumsPage(clean, nextPage, 10)
                                    val newItems = more.filter { m -> albumResults.none { it.id == m.id } }
                                    albumResults = albumResults + newItems
                                    albumPage = nextPage
                                    if (more.isEmpty() || newItems.isEmpty() || more.size < 10) hasMoreAlbums = false
                                    isSearchLoadingMore = false
                                }
                            }
                        },
                        onLoadMoreArtists = {
                            val clean = searchQuery.trim()
                            if (!isSearchLoadingMore && hasMoreArtists && clean.length >= 2) {
                                scope.launch {
                                    isSearchLoadingMore = true
                                    val nextPage = artistPage + 1
                                    val more = JioSaavnApiClient.searchArtistsPage(clean, nextPage, 10)
                                    val newItems = more.filter { m -> artistResults.none { it.id == m.id } }
                                    artistResults = artistResults + newItems
                                    artistPage = nextPage
                                    if (more.isEmpty() || newItems.isEmpty() || more.size < 10) hasMoreArtists = false
                                    isSearchLoadingMore = false
                                }
                            }
                        },
                        onLoadMorePlaylists = {
                            val clean = searchQuery.trim()
                            if (!isSearchLoadingMore && hasMorePlaylists && clean.length >= 2) {
                                scope.launch {
                                    isSearchLoadingMore = true
                                    val nextPage = playlistPage + 1
                                    val more = JioSaavnApiClient.searchPlaylistsPage(clean, nextPage, 10)
                                    val newItems = more.filter { m -> playlistResults.none { it.id == m.id } }
                                    playlistResults = playlistResults + newItems
                                    playlistPage = nextPage
                                    if (more.isEmpty() || newItems.isEmpty() || more.size < 10) hasMorePlaylists = false
                                    isSearchLoadingMore = false
                                }
                            }
                        },
                        onAlbumClick = { openAlbumDetail(it) },
                        onArtistClick = { openArtistDetail(it) },
                        onPlaylistClick = { openPlaylistDetail(it) },
                        onSongRadio = { startRadioFromSong(it) },
                        onAlbumRadio = { album ->
                            scope.launch {
                                val songs = JioSaavnApiClient.getAlbumSongs(album.id, album.name).filter { it.id !in dislikedIds }
                                if (songs.isNotEmpty()) {
                                    val radio = JioSaavnApiClient.getRadioSongs(songs.first()).filter { it.id !in dislikedIds }
                                    val queue = (songs + radio).distinctBy { it.id }
                                    playerController.playSong(queue.first(), queue)
                                }
                            }
                        },
                        onArtistRadio = { artist ->
                            scope.launch {
                                val songs = JioSaavnApiClient.getArtistSongs(artist.id, artist.name).filter { it.id !in dislikedIds }
                                if (songs.isNotEmpty()) {
                                    val radio = JioSaavnApiClient.getRadioSongs(songs.first()).filter { it.id !in dislikedIds }
                                    val queue = (songs + radio).distinctBy { it.id }
                                    playerController.playSong(queue.first(), queue)
                                }
                            }
                        },
                        onPlaylistRadio = { playlist ->
                            scope.launch {
                                val songs = JioSaavnApiClient.getPlaylistSongs(playlist.id, playlist.name).filter { it.id !in dislikedIds }
                                if (songs.isNotEmpty()) {
                                    val radio = JioSaavnApiClient.getRadioSongs(songs.first()).filter { it.id !in dislikedIds }
                                    val queue = (songs + radio).distinctBy { it.id }
                                    playerController.playSong(queue.first(), queue)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                MainNavSection.LIKED_MUSIC -> {
                    LibrarySongScreen(
                        title = "Liked Songs",
                        subtitle = "Synced favorites",
                        emptyMessage = "No liked songs yet. Tap the heart on any song to save it here.",
                        songs = likedSongs,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        likedSongs = likedSongs,
                        dislikedIds = dislikedIds,
                        firebaseSyncManager = firebaseSyncManager,
                        playerController = playerController,
                        onRadioPlay = { startRadioFromSong(it) },
                        modifier = Modifier.weight(1f)
                    )
                }

                MainNavSection.RECENT -> {
                    LibrarySongScreen(
                        title = "Recently Played",
                        subtitle = "Last 7 days history",
                        emptyMessage = "No recently played tracks in the last 7 days.",
                        songs = recentlyListened,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        likedSongs = likedSongs,
                        dislikedIds = dislikedIds,
                        firebaseSyncManager = firebaseSyncManager,
                        playerController = playerController,
                        onRadioPlay = { startRadioFromSong(it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    collectionDetail?.let { detail ->
        CollectionDetailSheet(
            state = detail,
            currentSong = currentSong,
            isPlaying = isPlaying,
            likedSongs = likedSongs,
            dislikedIds = dislikedIds,
            firebaseSyncManager = firebaseSyncManager,
            playerController = playerController,
            onPlayAll = { songs -> playerController.playAll(songs, shuffle = false) },
            onShuffleAll = { songs -> playerController.playAll(songs, shuffle = true) },
            onRadioPlay = { startRadioFromSong(it) },
            onDismissRequest = {
                collectionJob?.cancel()
                collectionDetail = null
            }
        )
    }
    if (showNowPlaying) {
        NowPlayingSheet(
            playerController = playerController,
            firebaseSyncManager = firebaseSyncManager,
            onOpenEqualizer = { showNowPlaying = false; showEqualizer = true },
            onRadioPlay = { startRadioFromSong(it) },
            onDismissRequest = { showNowPlaying = false }
        )
    }
    if (showEqualizer) {
        EqualizerSheet(
            equalizerManager = playerController.equalizerManager,
            onDismissRequest = { showEqualizer = false }
        )
    }
    if (showSleepTimer) {
        SleepTimerSheet(
            timerManager = sleepTimerManager,
            onDismissRequest = { showSleepTimer = false }
        )
    }
    if (showUserProfile) {
        UserProfileSheet(
            firebaseSyncManager = firebaseSyncManager,
            onSignInClick = {
                try {
                    val idRes = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                    val webClientId = if (idRes != 0) context.getString(idRes) else ""
                    if (webClientId.isEmpty()) {
                        Toast.makeText(context, "Google OAuth client ID not configured; use Cloud Sync Profile.", Toast.LENGTH_LONG).show()
                        return@UserProfileSheet
                    }
                    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(webClientId)
                        .requestEmail()
                        .build()
                    googleSignInLauncher.launch(GoogleSignIn.getClient(context, gso).signInIntent)
                } catch (e: Exception) {
                    Toast.makeText(context, "Sign-In Error: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            },
            onDismissRequest = { showUserProfile = false }
        )
    }
}
