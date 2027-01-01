# Changelog

All notable changes to **JSABMusic** are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.0.0/).
Versioning follows [Semantic Versioning](https://semver.org/).

---

## [5.0.1] — 2027-01-01

### Fixed
- **Instant Search Focus & Keyboard Opening (`SearchScreen`):** Moved auto-focus inside `SearchScreen` using a monotonic `autoFocusRequestId`, waiting for layout placement and window focus (`onGloballyPositioned` + `LocalWindowInfo.isWindowFocused` + `withFrameNanos`) instead of a hardcoded `delay(60)` with swallowed exceptions. Removed the duplicate `keyboardController?.show()` call inside `onFocusChanged` and simplified the Clear button so Samsung Keyboard / Gboard opens reliably on the first tap.
- **Edge-to-Edge IME Insets (`targetSdk 35`):** Switched `android:windowSoftInputMode` from `adjustNothing` back to `adjustResize`, removed duplicate `.statusBarsPadding().navigationBarsPadding()` on `Scaffold`, moved `navigationBarsPadding()` onto the bottom nav bar surface, and added `consumeWindowInsets(innerPadding)` + `imePadding()` in `SearchScreen`.
- **400 ms Root Recomposition Storm:** Isolated `currentPositionMs` and `durationMs` collection into `MiniPlayerProgressBar` so playback progress ticks only recompose the 2 dp progress bar rather than `MainPlayerScreen`, `SearchScreen`, and `OutlinedTextField`. Memoized `getTimeGreeting()` and deduplicated `dislikedIds` filtering in `SearchScreen`.
- **Main-Thread Feed, JSON, DES & Persistence Stalls:** Wrapped `JioSaavnApiClient.getHomeFeedForLanguage` and `fetchMoreReleaseRadar` in `withContext(Dispatchers.IO)`, added `getMemoryCachedFeed` / `getCachedFeedAsync` so initial composition never reads/parses disk JSON on Main, moved `SharedPreferences` JSON writes in `FirebaseSyncManager` onto a serialized `Dispatchers.IO` lane, and broke the Firestore listener write-back loop with `lastSyncedUid` and equality guards.
- **Coil `ImageLoader` Leak:** Reused `context.imageLoader` and cancelled superseded artwork jobs in `PlayerController.loadArtworkBytesForLockscreen` to prevent thread/memory churn and GC pauses.
- **Bounded Search API Timeouts:** Added a `15s` default `callTimeout`, a dedicated `searchClient` (`5s` connect / `7s` read / `8s` call timeout), and a `10s` `withTimeoutOrNull` budget around `searchSongsPage` (including its `autocomplete.get` → `song.getDetails` fallback chain) to eliminate worst-case ~66 s stalls on empty/slow responses.

---

## [5.0.0] — 2026-12-05

### Removed
- Removed flawed "Today's Top 5" chart indexing (`charts[0]`) and static mock fallback songs with duplicated audio hashes.
- Removed dead legacy WebView artifacts (`assets/inject.js`, `assets/adblock_filter.txt`, `androidx.webkit:webkit`, unused `EqualizerManager.kt`, and unused ProGuard rules).

### Added
- **Per-Language Release Radar (`FeedCurator.curateReleaseRadar`):** Aggregates `content.getAlbums` and `webapi.getLaunchData` per section (`All`, `Malayalam`, `Tamil`, `Hindi`, `English`, `Kannada`, `International`, `Others`), expands top newest album releases in parallel, enforces strict language filtering, sorts newest-first by release date, and supports paginated **Load More Releases**.
- **Per-Section Most Played Hits (`FeedCurator.curateMostPlayedHits`):** Displays the top 5 highest-played tracks first under each tab (**Most Played Worldwide** under `All`, **Most Played Malayalam** under `Malayalam`, **Most Played Hindi** under `Hindi`, **Most Played Tamil** under `Tamil`, etc.) with `#1..N` rank badges, formatted play counts, expandable **Show More Hits**, daily calendar rollover + 6-hour TTL, and disk snapshot persistence.
- **Automated JVM Unit Tests:** Added `FeedCuratorAndResolverTest` covering DES decryption, metadata parsing, Release Radar date sorting/language filtering, and Worldwide Hits play-count ranking; integrated `testDebugUnitTest` into CI.
- **Modular UI Architecture:** Split monolithic activity into `HomeScreen`, `SearchScreen`, `LibraryScreens`, `SharedComponents`, and `UserProfileSheet`, plus system `BackHandler` navigation.

### Fixed
- **Paused Session Restore:** Added `PlayerController.restorePausedSession` so app launch restores queue state without triggering brief audio playback or overwriting listening history.
- **Zero-Stutter Shuffle & Playback Fallback:** Reordered queue items around the active track without re-buffering and added automatic 160 kbps fallback recovery on CDN playback errors.
- **Now Playing Scrubber & Lifecycle:** Switched `Slider` seek to `onValueChangeFinished` to eliminate drag audio stutter and auto-dismissed `NowPlayingSheet` when the queue becomes empty.
- **Collection Sheet & Auth Listener Safety:** Cancelled prior collection fetches to prevent modal race conditions and detached all 3 Firestore listeners on Sign Out.

---

## [4.1.0] — 2026-11-25

### Fixed
- **Live Daily Trends & Chart Refresh:**
  - Replaced static keyword-search home feeds with JioSaavn's live `webapi.getLaunchData` and `playlist.getDetails` chart endpoints (`India Superhits Top 50` per language).
  - Added 4-hour cache TTL + `onResume()` automatic stale-cache eviction and a manual Refresh Trends button.
  - Stopped caching static fallback feeds on cold-start timeouts so network recovery always pulls live data.
- **Instant First-Tap Search Keyboard:**
  - Switched `android:windowSoftInputMode` to `adjustNothing` to eliminate edge-to-edge full-screen relayout stalls on Samsung One UI 8.5.
  - Isolated Search into a dedicated tab with `FocusRequester` + `SoftwareKeyboardController.show()` so the keyboard opens immediately on the first tap.

### Enhanced
- **Spotify-Grade Mobile UX & Navigation:**
  - Added a Spotify-style Bottom Navigation Bar (`Home`, `Search`, `Liked`, `Recent`) and floating Mini-Player with a 2dp live playback progress bar.
  - Added `CollectionDetailSheet` so tapping any Album, Artist, or Playlist opens an interactive Spotify-style tracklist sheet with Play All, Shuffle, Radio, and per-track playback.
  - Added a 2-column "Jump back in" quick-picks grid on Home and a "Browse All" mood/language grid on Search.

---

## [4.0.0] — 2026-11-16

### Added
- **On-Demand Lazy Pagination Across All Search Tabs:**
  - Initial search queries now load an ultra-fast Page 1 (`n=10` songs, `n=5` albums, `n=5` artists, `n=5` playlists) in under ~250ms.
  - Added dedicated **Load More (10+)** action button at the bottom of Songs, Albums, Artists, and Playlists search tabs for on-demand lazy chunk loading without jarring UI flickers or resets.
  - Category pagination state tracking (`songPage`, `albumPage`, `artistPage`, `playlistPage`) and end-of-results detection (`hasMore`).
- **Strict Top-5 Daily Trends & Lazy Language Hub:**
  - When opening the app or navigating any language tab (All, Malayalam, Tamil, Hindi, English, Kannada, International, Others), the feed loads strictly the **latest Top 5 tracks, Top 5 albums, Top 5 artists, and Top 5 playlists** for today.
  - Added a dedicated **Load More Trending (Top 5)** pagination trigger under the Trending Songs list, allowing infinite on-demand loading of fresh songs in 5-track chunks without memory bloat.
  - Updated instant curated fallback feeds for all supported languages with 5 pristine 320 kbps tracks and Top 5 metadata.
- **Non-Intrusive Search Loading Indicator:**
  - Replaced full-screen blocking loading spinners with a sleek `LinearProgressIndicator` directly beneath the search tab bar, allowing users to inspect and interact with existing results while background searches resolve.

### Enhanced
- **Instant Search String & Keystroke Responsiveness:**
  - Decoupled `searchQuery` text input state updates from background network coroutine dispatches. Typing on Samsung Keyboard and Gboard now registers with 0ms visual latency.
  - Keystroke debounce set to 280ms to prevent network rate limiting and redundant coroutine dispatches.
- **Direct Protocol CDN Query Optimization:**
  - Eliminated legacy multi-pass cascaded network roundtrips where searching a keyword would redundantly download entire album tracks and multiple autocomplete queries.
  - Single-query paginated endpoints (`search.getResults`, `search.getAlbumResults`, `search.getArtistResults`, `search.getPlaylistResults`) cut search network latency from >4s to <250ms.
- **Deep Artist Schema Extraction in `parseSongJson`:**
  - Added multi-tier fallback parsing for track artists across `primary_artists`, `singers`, `music`, `artistMap`, and `subtitle`, ensuring tracks always show accurate artist names.
- **Full Backward Compatibility:**
  - Cloud Firestore sync for Liked Music, 7-day listening history, cloud session backup, and disliked track eviction (`users/{uid}/disliked_songs`) remain 100% active and backward-compatible.

---

## [3.1.1] — 2026-10-19

### Enhanced
- **ExoPlayer Dislike Eviction:** Hardened `removeSongFromQueue` to unconditionally remove the media item from ExoPlayer's underlying timeline, guaranteeing that a disliked song is completely purged even if it was currently being played when the button was tapped.
- **Firebase Firestore Dislike Synchronization:** Disliked songs are now automatically backed up to Cloud Firestore (`users/{uid}/disliked_songs/{songId}`) with real-time snapshot synchronization, ensuring personal blacklist preferences persist across devices and re-installations.
- **Defensive Dislike Filtering in SongList:** Added an internal secondary filter to `SongList` so that disliked tracks are purged at the UI component level before composing.

---

## [3.1.0] — 2026-10-19

### Added
- **Radio Mode (Continuous Related / Themed Music):**
  - Tapping the new **Radio icon** (`WifiTethering`) on any Song, Album, Artist, or Playlist launches an uninterrupted stream of ~25 related, mood-matched songs.
  - Multi-pass recommendation engine: leverages JioSaavn song-based recommendation API (`reco.getSongRecos`), supplemented by same-artist top tracks and album style matches.
  - Available on Search results (all tabs), Trending feed, Liked Music, 7-day history, and inside the full Now Playing sheet.
- **Dislike Button (Never Play This Track Again):**
  - Added a **Thumbs Down** action button (`Icons.Filled.ThumbDown` / `Icons.Outlined.ThumbDown`) to each song row and the Now Playing sheet.
  - Disliking a song immediately purges it from the active playback queue (skipping to next if currently playing).
  - Automatically un-likes the song if previously favorited.
  - Permanently filters the disliked song from all playback queues, search songs, trending feeds, liked music, and history across app restarts.
  - Stored locally in encrypted SharedPreferences for zero-friction personal preference persistence.

### Fixed
- **Trending Feed (Static to Dynamic Lazy-Loading):**
  - Resolved cache pollution bug where initial static fallback feeds prevented live network feeds from ever loading.
  - Background live refresh now queries JioSaavn API for fresh trending songs, top albums, artists, and playlists for every selected language.
  - Added daily cache eviction (`evictStaleCacheIfNeeded`) to ensure trending content updates automatically every calendar day.
- **Shuffle All (Uniform Random Playback of ALL Tracks):**
  - Fixed loop bug where ExoPlayer's internal shuffle order would cycle through a repeating subset of tracks (e.g. 3 -> 7 -> 8 -> 2).
  - The playback controller now pre-shuffles the queue into a uniform random permutation and runs ExoPlayer with internal shuffle disabled, guaranteeing that every single song in the playlist is played exactly once before repeating.
- **Top Albums, Artists & Playlists Playback:**
  - Enhanced JSON response parsing across `getAlbumSongs`, `getArtistSongs`, and `getPlaylistSongs` to support various object/array schemas returned by JioSaavn API endpoints.
  - Added normalized phonetic search fallback for artists with dots and punctuation (e.g. "A.R. Rahman" -> "AR Rahman").

---

## [3.0.2] — 2026-09-29

### Fixed
- **Artist Top Songs Now Play (Search & Trending):** `getArtistSongs()` now uses the artist's display name as a fallback when the JioSaavn ID returns no results. Searching "A R Rahman" and tapping the artist card now correctly plays his songs.
- **Trending/Explore Albums & Playlists Now Play:** `getAlbumSongs()` and `getPlaylistSongs()` now detect placeholder IDs (curated cards) and fall back to name-based search queries. All trending cards across Malayalam, Tamil, Hindi, and all other language tabs are now fully playable.
- **Lock Screen Widget (Samsung One UI):** Changed notification channel from `IMPORTANCE_DEFAULT` to `IMPORTANCE_HIGH` and bumped channel ID to `jsab_music_playback_v4`. Android requires a new channel ID when changing importance; this ensures Samsung One UI shows the media player controls on the lock screen.

### Removed (Code Cleanup)
- `adblock/AdBlockEngine.kt` — dead code, never used by any active component.
- `bridge/PlaybackStateData.kt`, `bridge/WebInterfaceBridge.kt` — legacy WebView bridge files, not connected to the Compose UI.
- `storage/LocalMusicStore.kt` — offline cache stub, not wired to any active feature.
- `util/CookieSyncManager.kt`, `util/UserAgentManager.kt` — WebView utilities from a previous architecture.
- `ui/BackgroundWebView.kt` — standalone WebView component, replaced entirely by native Compose.

---

## [3.0.1] — 2026-09-28

### Fixed
- **Startup ANR ("Application Not Responding"):** Decoupled idle service creation from strict foreground service promotion. AndroidX Media3 manages foreground promotion when playback actually starts, completely resolving `ForegroundServiceDidNotStartInTimeException` and UI thread freezes.
- **Lock Screen & AOD Music Player Widget on Samsung One UI 8.5 / Android 16:**
  - Upgraded Notification Channel from `IMPORTANCE_LOW` to `IMPORTANCE_DEFAULT` with new channel ID `jsab_music_playback_v3` and `lockscreenVisibility = Notification.VISIBILITY_PUBLIC`.
  - Added explicit runtime permission check and launcher for `android.permission.POST_NOTIFICATIONS` (Android 13+).
  - Media session controls (Play/Pause, Next Track, Previous Track, Seekbar, dynamic artwork) render prominently on the lock screen and Always On Display.
- **Instant Zero-Latency Launch & Explore Hub:**
  - Replaced blocking network calls on app launch with instant curated feeds (`getInstantInitialFeed`) across all languages.
  - Explore screen and language chips load in 0ms with zero loading spinners or blank screens.
  - Implemented lightweight parallel background fetchers with short timeouts for live refresh.
  - Added thread-safe in-memory caching (`ConcurrentHashMap`) for language feeds.
- **Service Lifecycle Safety:** Prevented ExoPlayer from being released prematurely on service disconnects, ensuring uninterrupted audio playback.

---

## [3.0.0] — 2026-09-28

### Added
- **Multi-Language Explore Hub:**
  - Dynamic language filter chips: **English**, **Malayalam**, **Tamil**, **Hindi**, **Kannada**, **International**, and **Others**.
  - Curated Trending Tracks, Top Albums, Popular Artists, and Featured Playlists.
  - Instant drill-down streaming for all categories.
- **Hardened Continuous Background Playback for Samsung Galaxy Devices:**
  - `START_STICKY` service recovery to prevent Samsung Smart Manager from killing playback.
  - Partial WakeLocks and Wi-Fi High-Performance Locks for uninterrupted streaming when the screen is locked.
  - Audio focus management with automatic ducking and resume.
- **Fuzzy Music Search Engine:**
  - Multi-query permutation search allowing flexible matching (e.g. "Lagan" matches "Lagaan").
  - Deduplicated search results across Songs, Albums, Artists, and Playlists.
- **Cloud Firestore Backward Compatibility:**
  - 100% backward compatible with existing Firebase Cloud Firestore profiles, liked songs (`users/{uid}/liked_songs`), and 7-day history (`users/{uid}/history`).

---

## [2.2.0] — 2026-09-18

### Added
- **Sovereign Blue & Doll Mascot Brand Overhaul:**
  - Removed legacy JioSaavn styling and green branding.
  - Introduced custom peaceful doll mascot vector icon (`ic_serene_doll_music.xml`) wearing studio headphones.
  - Updated launcher icons (`ic_launcher_foreground.xml`) to the new peaceful doll music emblem.
  - New brand tagline: *"Enjoy the beauty of sovereign music"*.
  - Serene celestial blue color palette (`SovereignBlue`, `SovereignBlueAccent`, `AmoledCard`, `PeacefulNightSurface`).
- **Playback Controls & Modes:**
  - **Shuffle All & Play All** buttons on Trending, Liked Music, and Recently Listened views.
  - **Repeat Mode Controls** (`Repeat Off`, `Repeat All`, `Repeat One`) with cycle action in `PlayerController` and `NowPlayingSheet`.
  - **Shuffle Mode Toggle** directly accessible on the `NowPlayingSheet` with glowing active state indicator.
- **Firebase Cloud Persistence & Google Authentication (`FirebaseSyncManager.kt`):**
  - **Google Sign-In:** Linked with Firebase Auth. Automatic anonymous session support for immediate guest listening without forced login walls.
  - **Cloud-Synced Liked Music Playlist:** Heart button in `NowPlayingSheet`, mini-player, and list rows; saves to Firestore (`users/{uid}/liked_songs`).
  - **7-Day Recently Listened History:** Automatic playback tracking with 7-day retention in Firestore (`users/{uid}/history`).
  - **Cloud Session Restoration:** Remembers last played song and queue in Firestore (`users/{uid}/session/last_played`); automatically restores library and queue upon reinstall.
- **Library Navigation:**
  - Added primary section switcher: **Explore** (Trending & Search), **Liked Music** (favorites playlist), and **Recent** (7-day history).
  - Added User Profile sheet showing Google avatar, display name, email, cloud sync status, and Sign-In/Out controls.

### Changed
- `PlayerController.kt`: Exposed `shuffleModeEnabled`, `repeatMode`, added `toggleShuffle()`, `cycleRepeatMode()`, `playAll()`, and `onSongStarted` callback.
- `NowPlayingSheet.kt`: Added Shuffle, Repeat, and Like buttons with Sovereign Blue accents.
- `MainActivity.kt`: Integrated FirebaseSyncManager, UserProfileSheet, Section switcher, and Play All / Shuffle All action rows.
- `app/build.gradle.kts`: Bumped `versionCode = 4`, `versionName = "2.2.0"`, added Firebase BoM 33.1.2 and Google Auth libraries.
- `proguard-rules.pro`: Added keep rules for Firebase, Firestore, and Google Play Services Auth.

---

## [2.1.0] — 2026-09-14

### Added
- **Bifurcated Search Engine** — Search results are now split into four dedicated tabs:
  - **Songs** — individual track results (existing endpoint, now in its own tab)
  - **Albums** — album-level results via `search.getAlbumResults`; shows artist, year, and track count badge
  - **Artists** — artist results via `search.getArtistResults`; shows circular avatar or fallback icon and formatted follower count (K/M)
  - **Playlists** — curated playlist results via `search.getPlaylistResults`; shows song count and follower count
- **Parallel API Queries** — `JioSaavnApiClient.searchAll()` fires all four search endpoints simultaneously using Kotlin `async`/`await` for near-instant results.
- **Drill-Down Playback** — Tapping any Album, Artist, or Playlist card:
  - Fetches the full song list from the appropriate JioSaavn endpoint
  - Loads the entire list into the `PlayerController` queue for gapless playback
  - Auto-plays the first track
- **New Data Models** — `AlbumItem`, `ArtistItem`, `PlaylistItem`, `SearchResults` aggregate wrapper.
- **New API Methods** — `getAlbumSongs(albumId)`, `getArtistSongs(artistId)`, `getPlaylistSongs(listId)`.
- **Stable LazyColumn Keys** — All list composables now use item ID as stable key for correct Compose diffing.
- **ProGuard** — Added `keep` rules for all new data models and OkHttp, ensuring release builds don't strip API response classes.

### Changed
- `JioSaavnApiClient` — Refactored to a shared private `getJson(url)` helper, eliminating repeated `OkHttpClient.newCall` boilerplate across all endpoints.
- `JioSaavnApiClient.getTrendingSongs()` — Now delegates to the new `getPlaylistSongs()` instead of duplicating playlist fetch logic.
- `MainActivity` — Search bar placeholder updated to mention "albums, playlists".
- `build.gradle.kts` — `versionCode` bumped from `1` → `3`; `versionName` from `"1.0.0"` → `"2.1.0"`.
- CI workflow (`build-apk.yml`) — Output APK filenames and release tag updated to `v2.1.0`.

### Fixed
- **Duplicate Listening-Time Bug** — Song-only search was returning the same track multiple times across different search contexts. Bifurcation into category tabs eliminates duplicates entirely.
- **`Modifier.weight(1f)` Compile Safety** — `weight()` modifier is now applied inside the `ColumnScope` caller (`MainPlayerScreen`) and threaded as a `Modifier` parameter to list composables, preventing a potential compile error on strict Compose versions.

---

## [2.0.2] — 2026-09-13

### Fixed
- Verified DES Key Implementation (`38346591`) for 320 kbps stream decryption.
- Deep `more_info` JSON schema extraction for `encrypted_media_url`, `primary_artists`, `duration`.
- Zero Startup ANR: non-blocking foreground service binding.

---

## [2.0.0] — 2026-09-12

### Added
- Complete rewrite: eliminated WebView abstraction, replaced with Pure Native AndroidX Media3 / ExoPlayer.
- Protocol-Level 0% Advertisements — direct Akamai/Cloudflare CDN streaming.
- 320 kbps DES-ECB hardware decryption (`MediaUrlResolver`).
- Samsung Hardware Audio HAL Equalizer — 5-band DSP + Sub-Bass Boost, 8 studio presets.
- Persistent Screen-Off Background MediaSessionService (Android 14/15/16 compliant).
- Gapless playlist queue management via Media3.
- Sleep Timer with acoustic fade-out.

---

## [1.0.4] — Milestone 1 (YouTube Music)

> See [AI-Governed-Music-Player-PoC](https://github.com/shibinantony/AI-Governed-Music-Player-PoC)
