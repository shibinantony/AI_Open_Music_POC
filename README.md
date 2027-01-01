# AI Open Music Architecture (JSABMusic v5.0.1)
### *Pure Native AndroidX Media3 Audio Player & 320 kbps Direct CDN Framework for Android 16 & Samsung One UI 8.5*

[![Platform](https://img.shields.io/badge/Platform-Android%2014%20|%2015%20|%2016-3DDC84?logo=android&logoColor=white)](https://developer.android.com/about/versions/16)
[![Architecture](https://img.shields.io/badge/Architecture-Pure%20Native%20%2B%20Media3%20ExoPlayer-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/guide/topics/media/media3)
[![Audio Quality](https://img.shields.io/badge/Audio%20Fidelity-320%20kbps%20AAC-38BDF8?logo=audiomack&logoColor=white)](#4-core-technical-pillars)
[![Cloud Sync](https://img.shields.io/badge/Cloud%20Sync-Firebase%20%2B%20Google%20Auth-FFCA28?logo=firebase&logoColor=black)](#4-core-technical-pillars)
[![GitHub Releases](https://img.shields.io/github/v/release/shibinantony/AI_Open_Music_POC?color=38BDF8&label=Latest%20Release&logo=github)](https://github.com/shibinantony/AI_Open_Music_POC/releases/latest)
[![Version](https://img.shields.io/badge/Version-v5.0.1-38BDF8)](CHANGELOG.md)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

> ### [Download Latest Production APK from GitHub Releases](https://github.com/shibinantony/AI_Open_Music_POC/releases/latest)
> **Direct APK Downloads:** [**`JSABMusic-v5.0.1-release.apk`**](https://github.com/shibinantony/AI_Open_Music_POC/releases/download/v5.0.1/JSABMusic-v5.0.1-release.apk) &bull; [**`JSABMusic-v5.0.1-debug.apk`**](https://github.com/shibinantony/AI_Open_Music_POC/releases/download/v5.0.1/JSABMusic-v5.0.1-debug.apk) &bull; [**View All Releases & Assets &rarr;**](https://github.com/shibinantony/AI_Open_Music_POC/releases)

---

## 1. Executive Problem Statement & Architectural Solution

### Problem Statement
Browser-based and WebView-wrapped mobile music clients suffer from systemic limitations on modern Android devices: server-side client fingerprinting triggers playback walls, background audio stops when the screen locks, ad-injection frameworks consume memory and battery, and legacy feed curation relies on static or misaligned chart indices that fail to surface genuine new releases or worldwide hit rankings across regional language catalogs.

### Architectural Solution
**JSABMusic (`AI_Open_Music_POC`)** eliminates the WebView layer completely in favor of a **100% Pure Native Jetpack Compose + AndroidX Media3 (ExoPlayer)** architecture engineered specifically for **Samsung Galaxy S24 FE (Android 16 / Samsung One UI 8.5)**.

In **v5.0.1**, Search responsiveness, IME handling, and UI-thread smoothness were hardened on top of the v5.0.0 architecture:
* **Instant Search Keyboard & Edge-to-Edge IME Fix:** Replaced the racy `delay(60)` + duplicate `keyboardController.show()` sequence with deterministic post-layout, window-focus-aware auto-focus inside `SearchScreen`, restored `adjustResize` with `consumeWindowInsets(innerPadding)` + `imePadding()`, isolated 400 ms mini-player progress updates into `MiniPlayerProgressBar`, offloaded feed/JSON/DES/SharedPreferences work off the Main thread, reused Coil's shared `ImageLoader`, and bounded search HTTP timeouts (8 s per call / 10 s total song search budget).
* **Per-Language Release Radar:** Replaced legacy static "Top 5" lookups with a dedicated Release Radar pipeline (`content.getAlbums` + `webapi.getLaunchData` + parallel album track expansion). Each language section (`All`, `Malayalam`, `Tamil`, `Hindi`, `English`, `Kannada`, `International`, `Others`) enforces strict language filtering, extracts `release_date` metadata, sorts strictly newest-first, and supports multi-page release pagination.
* **Daily-Refreshed Most Played Hits (5 First per Section):** Aggregates verified charts for each language tab — **Most Played Worldwide** under `All`, **Most Played Hindi** under `Hindi`, **Most Played Malayalam** under `Malayalam`, **Most Played Tamil** under `Tamil`, etc. — deduplicates entries, displays the top 5 tracks first with rank & play volume (`376.8M plays`, `21.7M plays`), and supports expanding more hits with automatic midnight calendar rollover and 6-hour cache eviction.
* **Protocol-Level 0% Advertisements & Direct 320 kbps CDN:** Decrypts media tokens via `DES/ECB/PKCS5Padding` (`MediaUrlResolver`) and streams unadulterated `320 kbps` (with automatic `160 kbps` fallback recovery) AAC/MP4 audio directly from `saavncdn.com`.
* **Resilient Background Engine & Hardware DSP Equalizer:** Uses `MediaSessionService` (`START_STICKY`), on-demand CPU/Wi-Fi wake locks during active streaming, lock-screen & Always-On-Display media widgets, and Android's native `AudioEffect` HAL (`Equalizer` + `BassBoost`).

---

## 2. Architectural Comparison Matrix

| Architectural Dimension | WebView Wrapper Approach | JSABMusic v5.0.1 (Pure Native Media3 + Firebase) |
| :--- | :--- | :--- |
| **Advertisement Suppression** | DOM / network script injection | **100% Ad-Free (Direct CDN Protocol Isolation)** |
| **Release Discovery** | Static / misaligned chart index | **Per-Language Release Radar sorted newest-first** |
| **Hit Ranking** | Unsorted playlist slices | **Worldwide Most Played sorted by `play_count` (Daily Refresh)** |
| **Audio Bitrate** | 96–160 kbps browser-capped | **320 kbps AAC (with automatic 160 kbps fallback)** |
| **Playback Controls** | Basic play/pause | **Play All, Uniform Shuffle, Repeat Off/All/One, Sleep Timer** |
| **Equalizer Processing** | JS WebAudio Biquad (high CPU) | **Hardware Audio HAL 5-Band DSP + Sub-Bass Boost** |
| **Cloud Library & History** | Fragile browser cookies | **Firebase Auth (Google Sign-In / Guest) + Cloud Firestore Sync** |
| **OS Survivability** | Killed on screen lock | **Android 14/15/16 `MediaSessionService` + On-Demand Locks** |

---

## 3. System Topology

```mermaid
graph TB
    subgraph Presentation Layer [Jetpack Compose Modular UI]
        MAIN[MainActivity — Navigation, BackHandler & Lifecycle]
        HOME[HomeScreen — Release Radar, Worldwide Hits & Language Chips]
        SEARCH[SearchScreen — 4-Tab Paginated Search & Browse Categories]
        LIB[LibrarySongScreen — Liked Songs & 7-Day History]
        NOW[NowPlayingSheet — Non-Stuttering Scrubber, Shuffle & Repeat]
        EQ[EqualizerSheet — 5-Band Hardware DSP & Reset]
        TIMER[SleepTimerSheet — Exponential Fade-Out Timer]
        PROFILE[UserProfileSheet — Google Sign-In & Cloud Profile]
    end

    subgraph Data & Ranking Layer [Direct Protocol + Daily Persistence]
        API[JioSaavnApiClient — Async Launch, Charts & Search]
        CURATOR[FeedCurator — Language Isolation, Release Date & Play Count Ranking]
        DES[MediaUrlResolver — DES-ECB 320/160 kbps Resolver]
        CACHE[SharedPreferences Daily Snapshot Cache]
    end

    subgraph Playback & Service Layer [AndroidX Media3]
        CTRL[PlayerController — Queue, Uniform Shuffle & Error Fallback]
        SVC[PlaybackService — START_STICKY MediaSessionService]
        EXO[ExoPlayer — Hardware Audio Pipeline]
        HAL[HardwareEqualizerManager — AudioEffect & BassBoost HAL]
    end

    subgraph Cloud Layer [Firebase]
        AUTH[Firebase Auth — Google Sign-In & Guest Fallback]
        FS[Cloud Firestore — Liked, 7d History, Disliked & Session Restore]
    end

    MAIN --> HOME & SEARCH & LIB & NOW & EQ & TIMER & PROFILE
    HOME & SEARCH --> API
    API --> CURATOR --> DES
    API <--> CACHE
    MAIN <--> CTRL
    CTRL --> SVC --> EXO
    EXO <--> HAL
    PROFILE --> AUTH --> FS
    CTRL -.->|On Active Track Start| FS
```

---

## 4. Core Technical Pillars

1. **Release Radar Engine (`FeedCurator.curateReleaseRadar`):**
   * Queries JioSaavn's `content.getAlbums` and `webapi.getLaunchData` scoped to the active section cookie (`L=...`).
   * Parses direct single releases and expands top newest album releases in parallel (`content.getAlbumDetails`) so album tracks appear directly in Release Radar.
   * Filters tracks against `MusicLanguage.allowedLanguages` to prevent cross-language leakage and sorts strictly descending by `release_date`.
2. **Worldwide Most Played Hits (`FeedCurator.curateMostPlayedHits`):**
   * Aggregates verified worldwide and regional chart IDs per section (`India Superhits Top 50`, `Global Pop`, `International: India Superhits Top 50`, and per-language Superhits / Most Searched charts).
   * Sorts deduplicated tracks descending by `play_count` and refreshes daily at calendar midnight or after 6 hours.
3. **Zero-Stutter Queue & Playback Recovery (`PlayerController`):**
   * Restores saved sessions in paused state (`restorePausedSession`) without triggering spurious playback or inflating play history.
   * Reorders queue items in-place during shuffle activation so active audio never stutters or re-buffers.
   * Automatically falls back from `_320.mp4` to `_160.mp4` on transient CDN asset errors.
4. **Cloud Synchronization (`FirebaseSyncManager`):**
   * Supports instant Guest sessions and optional Google Sign-In linking.
   * Synchronizes Liked Songs, 7-day listening history, Disliked track exclusions, and last active playback queue.

---

## 5. Source Architecture

```text
app/src/
├── main/
│   ├── AndroidManifest.xml
│   ├── java/com/brave/jsabmusic/
│   │   ├── api/
│   │   │   ├── FeedCurator.kt            # Language filters, release date & play count rankers
│   │   │   ├── JioSaavnApiClient.kt      # Async REST client, Release Radar & daily cache
│   │   │   ├── MediaUrlResolver.kt       # DES-ECB decryptor & bitrate fallback builder
│   │   │   └── model/                    # SongItem, AlbumItem, ArtistItem, PlaylistItem, SearchResults
│   │   ├── equalizer/
│   │   │   ├── EqualizerData.kt          # 5-band frequency definitions & 8 studio presets
│   │   │   └── HardwareEqualizerManager.kt
│   │   ├── firebase/
│   │   │   └── FirebaseSyncManager.kt    # Firebase Auth, Firestore sync & local backup
│   │   ├── player/
│   │   │   └── PlayerController.kt       # ExoPlayer orchestration, shuffle, repeat & fallback
│   │   ├── service/
│   │   │   └── PlaybackService.kt        # MediaSessionService, lock-screen widget & wake locks
│   │   ├── timer/
│   │   │   └── SleepTimerManager.kt      # Exponential acoustic fade-out countdown
│   │   └── ui/
│   │       ├── MainActivity.kt           # Entry activity, BackHandler & bottom navigation
│   │       ├── screens/                  # HomeScreen, SearchScreen, LibraryScreens
│   │       ├── components/               # NowPlaying, Equalizer, SleepTimer, Profile, CollectionDetail
│   │       └── theme/                    # AMOLED dark surface & Celestial Blue theme tokens
│   └── res/                              # Drawables, strings, themes & network security config
└── test/java/com/brave/jsabmusic/
    └── FeedCuratorAndResolverTest.kt     # JVM unit tests for decryption, parsing & ranking
```

---

## 6. Deployment & Samsung Galaxy S24 FE Setup Guide

### Target Hardware Profile
| Property | Specification |
| :--- | :--- |
| **Target Device** | Samsung Galaxy S24 FE (`SM-S711B`) |
| **Operating System** | Android 14 / 15 / 16 |
| **Platform Layer** | Samsung One UI 8.5 |
| **Minimum SDK** | Android 8.0 (API 26) |

### Installation Steps
1. Download [**`JSABMusic-v5.0.1-release.apk`**](https://github.com/shibinantony/AI_Open_Music_POC/releases/download/v5.0.1/JSABMusic-v5.0.1-release.apk) on your device.
2. Open the APK from **My Files** or your browser downloads and grant **Install unknown apps** if prompted.
3. Launch **JSAB Music** and tap **Allow** on the notification permission prompt to enable lock-screen and Always-On-Display media controls.

### Recommended Battery Optimization Setting (Samsung One UI 8.5)
To prevent Samsung Device Care / Sleeping Apps from throttling background audio during extended screen-off sessions:
1. Open **Settings** $\rightarrow$ **Apps** $\rightarrow$ **JSAB Music**.
2. Tap **Battery**.
3. Select **Unrestricted**.

---

## 7. Quality Assurance Verification Matrix

| Functional Area | Verified Behaviour |
| :--- | :--- |
| **Release Radar (`HomeScreen`)** | Each language chip (`All`, `Malayalam`, `Tamil`, `Hindi`, `English`, `Kannada`, `International`, `Others`) isolates matching new releases, expands new albums, sorts newest-first, and supports **Play All**, **Shuffle**, and **Load More Releases**. |
| **Worldwide Most Played Hits** | Ranked `#1..N` by `play_count` descending with formatted play counts, daily midnight rollover + 6h TTL refresh, and **Show More Hits** expansion. |
| **Search & Pagination** | Instant single-shot auto-focus after layout/window focus, `adjustResize` + `imePadding()` edge-to-edge IME handling, isolated `MiniPlayerProgressBar` (no 400 ms search recomposition), bounded 8 s/10 s search timeouts, clear button resets query/pagination, 4-tab parallel search (`Songs`, `Albums`, `Artists`, `Playlists`), **Browse Categories**, and **Load More** across all tabs. |
| **Now Playing & Mini-Player** | Live progress bar, non-stuttering scrubber seek (`onValueChangeFinished`), in-place Shuffle, Repeat (`Off -> All -> One`), Like, Dislike eviction, and auto-dismiss on empty queue. |
| **Equalizer & Sleep Timer** | 5-band hardware DSP + Sub-Bass Boost + Reset to Flat button + Close button; Sleep Timer countdown with 30-second exponential fade-out. |
| **Cloud Sync & Auth** | Guest session, Google Sign-In, Cloud Sync Profile modal, Sign Out listener cleanup, and paused session restore without history pollution. |

---

## 8. License

Licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE).
