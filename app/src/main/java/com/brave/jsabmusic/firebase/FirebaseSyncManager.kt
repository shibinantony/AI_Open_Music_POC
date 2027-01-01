package com.brave.jsabmusic.firebase

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.brave.jsabmusic.api.model.SongItem
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Authenticated or guest user profile model.
 */
data class UserProfile(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val isAnonymous: Boolean = false
)

/**
 * Cloud Persistence and Authentication Manager for JSAB Music.
 * Orchestrates Google Sign-In, Firebase Auth, real-time Cloud Firestore synchronization,
 * and local SharedPreferences backup for Liked Songs, 7-Day History, Dislikes, and Session Restore.
 */
class FirebaseSyncManager(private val context: Context) {

    private val tag = "FirebaseSyncManager"
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val localStoreDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val prefs: SharedPreferences =
        context.getSharedPreferences("jsab_local_store", Context.MODE_PRIVATE)

    private var auth: FirebaseAuth? = null
    private var firestore: FirebaseFirestore? = null
    private var lastSyncedUid: String? = null

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private val _likedSongs = MutableStateFlow(getLikedSongs())
    val likedSongs: StateFlow<List<SongItem>> = _likedSongs.asStateFlow()

    private val _recentlyListened = MutableStateFlow(getRecentlyListened())
    val recentlyListened: StateFlow<List<SongItem>> = _recentlyListened.asStateFlow()

    private val _dislikedIds = MutableStateFlow(getDislikedIds())
    val dislikedIds: StateFlow<Set<String>> = _dislikedIds.asStateFlow()

    private var likedListener: ListenerRegistration? = null
    private var historyListener: ListenerRegistration? = null
    private var dislikedListener: ListenerRegistration? = null

    init {
        initLocalSession()
        initializeFirebase()
    }

    private fun getOrCreateUserId(): String {
        var uid = prefs.getString("user_uid", null)
        if (uid == null) {
            uid = UUID.randomUUID().toString()
            prefs.edit().putString("user_uid", uid).apply()
        }
        return uid
    }

    private fun saveUserProfile(uid: String, displayName: String?, email: String?, photoUrl: String?, isGuest: Boolean) {
        prefs.edit().apply {
            putString("user_uid", uid)
            putString("user_display_name", displayName)
            putString("user_email", email)
            putString("user_photo_url", photoUrl)
            putBoolean("user_is_guest", isGuest)
            apply()
        }
    }

    private fun clearUserProfile() {
        prefs.edit().apply {
            remove("user_display_name")
            remove("user_email")
            remove("user_photo_url")
            remove("user_is_guest")
            apply()
        }
    }

    private data class LocalUserProfile(
        val uid: String,
        val displayName: String?,
        val email: String?,
        val photoUrl: String?,
        val isGuest: Boolean
    )

    private fun getUserProfile(): LocalUserProfile {
        val uid = getOrCreateUserId()
        return LocalUserProfile(
            uid = uid,
            displayName = prefs.getString("user_display_name", null),
            email = prefs.getString("user_email", null),
            photoUrl = prefs.getString("user_photo_url", null),
            isGuest = prefs.getBoolean("user_is_guest", true)
        )
    }

    private fun getLikedSongs(): List<SongItem> {
        return try {
            val json = prefs.getString("liked_songs", null) ?: return emptyList()
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { parseSongFromJson(array.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    private fun setLikedSongs(songs: List<SongItem>) {
        try {
            val array = JSONArray()
            songs.forEach { array.put(songToJson(it)) }
            prefs.edit().putString("liked_songs", array.toString()).apply()
        } catch (_: Exception) {}
    }

    fun toggleLike(song: SongItem) {
        val current = _likedSongs.value.toMutableList()
        val existing = current.find { it.id == song.id }
        if (existing != null) current.remove(existing) else current.add(0, song)
        _likedSongs.value = current
        scope.launch(localStoreDispatcher) { setLikedSongs(current) }

        val uid = _currentUser.value?.uid ?: return
        val db = firestore ?: return
        scope.launch {
            try {
                val docRef = db.collection("users").document(uid).collection("liked_songs").document(song.id)
                if (existing != null) {
                    docRef.delete().await()
                } else {
                    docRef.set(songToMap(song).apply { put("likedAt", System.currentTimeMillis()) }).await()
                }
            } catch (e: Exception) {
                Log.e(tag, "Error updating liked status in Firestore", e)
            }
        }
    }

    private fun getDislikedIds(): Set<String> {
        return try {
            val json = prefs.getString("disliked_ids", null) ?: return emptySet()
            val array = JSONArray(json)
            (0 until array.length()).map { array.getString(it) }.toSet()
        } catch (_: Exception) { emptySet() }
    }

    private fun saveDislikedIds(ids: Set<String>) {
        try {
            val array = JSONArray(ids.toList())
            prefs.edit().putString("disliked_ids", array.toString()).apply()
        } catch (_: Exception) {}
    }

    fun toggleDislike(song: SongItem) {
        val current = _dislikedIds.value.toMutableSet()
        var updatedLiked: List<SongItem>? = null
        if (current.contains(song.id)) {
            current.remove(song.id)
        } else {
            current.add(song.id)
            val liked = _likedSongs.value.toMutableList()
            if (liked.removeAll { it.id == song.id }) {
                _likedSongs.value = liked
                updatedLiked = liked
            }
        }
        _dislikedIds.value = current
        scope.launch(localStoreDispatcher) {
            saveDislikedIds(current)
            updatedLiked?.let { setLikedSongs(it) }
        }

        val uid = _currentUser.value?.uid ?: return
        val db = firestore ?: return
        scope.launch {
            try {
                val docRef = db.collection("users").document(uid).collection("disliked_songs").document(song.id)
                if (current.contains(song.id)) {
                    val dislikeMap = hashMapOf(
                        "dislikedId" to song.id,
                        "title" to song.title,
                        "artist" to song.artist,
                        "dislikedAt" to System.currentTimeMillis()
                    )
                    docRef.set(dislikeMap).await()
                } else {
                    docRef.delete().await()
                }
            } catch (e: Exception) {
                Log.e(tag, "Error updating disliked status in Firestore", e)
            }
        }
    }

    private fun getRecentlyListened(): List<SongItem> {
        return try {
            val json = prefs.getString("history_songs", null) ?: return emptyList()
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { parseSongFromJson(array.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    private fun setHistorySongs(songs: List<SongItem>) {
        try {
            val array = JSONArray()
            songs.forEach { array.put(songToJson(it)) }
            prefs.edit().putString("history_songs", array.toString()).apply()
        } catch (_: Exception) {}
    }

    fun recordSongPlayed(song: SongItem) {
        val current = _recentlyListened.value.toMutableList()
        current.removeAll { it.id == song.id }
        current.add(0, song)
        val pruned = current.take(200)
        _recentlyListened.value = pruned
        scope.launch(localStoreDispatcher) { setHistorySongs(pruned) }

        val uid = _currentUser.value?.uid ?: return
        val db = firestore ?: return
        scope.launch {
            try {
                db.collection("users").document(uid).collection("history").document(song.id)
                    .set(songToMap(song).apply { put("playedAt", System.currentTimeMillis()) }).await()
            } catch (e: Exception) {
                Log.e(tag, "Failed to record played song in history", e)
            }
        }
    }

    fun saveLastSession(song: SongItem, queue: List<SongItem>) {
        val queueSnapshot = queue.take(30)
        scope.launch(localStoreDispatcher) {
            try {
                val sessionJson = JSONObject().apply {
                    put("last_song", songToJson(song))
                    put("queue", JSONArray().also { arr -> queueSnapshot.forEach { arr.put(songToJson(it)) } })
                }
                prefs.edit().putString("last_session", sessionJson.toString()).apply()
            } catch (_: Exception) {}
        }

        val uid = _currentUser.value?.uid ?: return
        val db = firestore ?: return
        scope.launch {
            try {
                val sessionMap = hashMapOf(
                    "lastSong" to songToMap(song),
                    "queue" to queueSnapshot.map { songToMap(it) },
                    "updatedAt" to System.currentTimeMillis()
                )
                db.collection("users").document(uid).collection("session").document("last_played")
                    .set(sessionMap).await()
            } catch (e: Exception) {
                Log.e(tag, "Error saving last session to Firestore", e)
            }
        }
    }

    suspend fun restoreLastSession(): Pair<SongItem, List<SongItem>>? =
        kotlinx.coroutines.withContext(localStoreDispatcher) {
            try {
                val json = prefs.getString("last_session", null)
                if (json != null) {
                    val obj = JSONObject(json)
                    val song = parseSongFromJson(obj.optJSONObject("last_song"))
                    val queueArr = obj.optJSONArray("queue")
                    val queue = if (queueArr != null) {
                        (0 until queueArr.length()).mapNotNull { parseSongFromJson(queueArr.getJSONObject(it)) }
                    } else emptyList()
                    if (song != null && queue.isNotEmpty()) return@withContext Pair(song, queue)
                }
            } catch (_: Exception) {}

            val uid = _currentUser.value?.uid ?: return@withContext null
            val db = firestore ?: return@withContext null
            try {
                val doc = db.collection("users").document(uid).collection("session").document("last_played").get().await()
                if (doc.exists()) {
                    val lastSong = parseSongItem(doc.get("lastSong") as? Map<*, *>)
                    val queueList = doc.get("queue") as? List<*>
                    val queue = queueList?.mapNotNull { (it as? Map<*, *>)?.let { m -> parseSongItem(m) } } ?: emptyList()
                    if (lastSong != null && queue.isNotEmpty()) Pair(lastSong, queue) else null
                } else null
            } catch (e: Exception) {
                Log.e(tag, "Error restoring session from Firestore", e)
                null
            }
        }

    private fun initLocalSession() {
        val profile = getUserProfile()
        val name = profile.displayName ?: if (profile.isGuest) "Guest Listener" else "Signed-in Listener"
        _currentUser.value = UserProfile(
            uid = profile.uid,
            displayName = name,
            email = profile.email,
            photoUrl = profile.photoUrl,
            isAnonymous = profile.isGuest
        )
    }

    private fun initializeFirebase() {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            auth = FirebaseAuth.getInstance()
            firestore = FirebaseFirestore.getInstance()

            auth?.addAuthStateListener { firebaseAuth ->
                val fbUser = firebaseAuth.currentUser
                if (fbUser != null) {
                    val profile = UserProfile(
                        uid = fbUser.uid,
                        displayName = fbUser.displayName?.ifEmpty { null } ?: if (fbUser.isAnonymous) "Guest Listener" else "Signed-in Listener",
                        email = fbUser.email,
                        photoUrl = fbUser.photoUrl?.toString(),
                        isAnonymous = fbUser.isAnonymous
                    )
                    _currentUser.value = profile
                    saveUserProfile(profile.uid, profile.displayName, profile.email, profile.photoUrl, profile.isAnonymous)
                    syncAllToCloud(fbUser.uid)
                    attachFirestoreListeners(fbUser.uid)
                } else {
                    auth?.signInAnonymously()?.addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            task.result?.user?.let { guestUser ->
                                val guest = UserProfile(
                                    uid = guestUser.uid,
                                    displayName = "Guest Listener",
                                    email = null,
                                    photoUrl = null,
                                    isAnonymous = true
                                )
                                _currentUser.value = guest
                                saveUserProfile(guest.uid, guest.displayName, null, null, true)
                                syncAllToCloud(guestUser.uid)
                                attachFirestoreListeners(guestUser.uid)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Firebase initialization error: ${e.message}")
        }
    }

    fun syncAllToCloud(uid: String, force: Boolean = false) {
        val db = firestore ?: return
        if (!force && lastSyncedUid == uid) return
        lastSyncedUid = uid
        val likedSnapshot = _likedSongs.value
        val recentSnapshot = _recentlyListened.value
        val dislikedSnapshot = _dislikedIds.value
        scope.launch {
            try {
                val user = _currentUser.value
                val profileMap = hashMapOf(
                    "uid" to uid,
                    "displayName" to (user?.displayName ?: "Guest Listener"),
                    "email" to (user?.email ?: ""),
                    "photoUrl" to (user?.photoUrl ?: ""),
                    "isAnonymous" to (user?.isAnonymous ?: true),
                    "lastActive" to System.currentTimeMillis()
                )
                db.collection("users").document(uid).set(profileMap, SetOptions.merge()).await()

                for (song in likedSnapshot) {
                    db.collection("users").document(uid).collection("liked_songs").document(song.id)
                        .set(songToMap(song).apply { put("likedAt", System.currentTimeMillis()) })
                }
                for (song in recentSnapshot) {
                    db.collection("users").document(uid).collection("history").document(song.id)
                        .set(songToMap(song).apply { put("playedAt", System.currentTimeMillis()) })
                }
                for (dislikedId in dislikedSnapshot) {
                    db.collection("users").document(uid).collection("disliked_songs").document(dislikedId)
                        .set(hashMapOf("dislikedId" to dislikedId, "dislikedAt" to System.currentTimeMillis()))
                }
            } catch (e: Exception) {
                if (lastSyncedUid == uid) lastSyncedUid = null
                Log.e(tag, "Error syncing data to cloud: ${e.message}")
            }
        }
    }

    private fun detachFirestoreListeners() {
        likedListener?.remove(); likedListener = null
        historyListener?.remove(); historyListener = null
        dislikedListener?.remove(); dislikedListener = null
    }

    private fun attachFirestoreListeners(uid: String) {
        val db = firestore ?: return
        detachFirestoreListeners()

        try {
            likedListener = db.collection("users").document(uid).collection("liked_songs")
                .orderBy("likedAt", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) { Log.e(tag, "Liked songs listener error: ${error.message}"); return@addSnapshotListener }
                    val remoteSongs = snapshot?.documents?.mapNotNull { parseSongItem(it.data) } ?: emptyList()
                    if (remoteSongs.isNotEmpty() && remoteSongs != _likedSongs.value) {
                        _likedSongs.value = remoteSongs
                        scope.launch(localStoreDispatcher) { setLikedSongs(remoteSongs) }
                    }
                }
        } catch (e: Exception) { Log.e(tag, "Failed to attach liked songs listener", e) }

        try {
            val sevenDaysAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L
            historyListener = db.collection("users").document(uid).collection("history")
                .whereGreaterThanOrEqualTo("playedAt", sevenDaysAgo)
                .orderBy("playedAt", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) { Log.e(tag, "History listener error: ${error.message}"); return@addSnapshotListener }
                    val remoteSongs = snapshot?.documents?.mapNotNull { parseSongItem(it.data) } ?: emptyList()
                    if (remoteSongs.isNotEmpty() && remoteSongs != _recentlyListened.value) {
                        _recentlyListened.value = remoteSongs
                        scope.launch(localStoreDispatcher) { setHistorySongs(remoteSongs) }
                    }
                }
        } catch (e: Exception) { Log.e(tag, "Failed to attach history listener", e) }

        try {
            dislikedListener = db.collection("users").document(uid).collection("disliked_songs")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) { Log.e(tag, "Disliked songs listener error: ${error.message}"); return@addSnapshotListener }
                    val remoteDisliked = snapshot?.documents?.mapNotNull { it.id }?.toSet() ?: emptySet()
                    if (remoteDisliked.isNotEmpty()) {
                        val merged = (_dislikedIds.value + remoteDisliked).toSet()
                        if (merged != _dislikedIds.value) {
                            _dislikedIds.value = merged
                            scope.launch(localStoreDispatcher) { saveDislikedIds(merged) }
                        }
                    }
                }
        } catch (e: Exception) { Log.e(tag, "Failed to attach disliked songs listener", e) }
    }

    fun signInWithProfile(displayName: String, email: String, photoUrl: String? = null) {
        val uid = _currentUser.value?.uid ?: getOrCreateUserId()
        val profile = UserProfile(uid = uid, displayName = displayName, email = email, photoUrl = photoUrl, isAnonymous = false)
        _currentUser.value = profile
        saveUserProfile(uid, displayName, email, photoUrl, false)
        syncAllToCloud(uid, force = true)
        attachFirestoreListeners(uid)
    }

    fun signInWithGoogle(credential: AuthCredential, onComplete: (Boolean, String?) -> Unit) {
        val authInstance = auth ?: run { onComplete(false, "Auth service not initialized"); return }

        val current = authInstance.currentUser
        if (current != null && current.isAnonymous) {
            current.linkWithCredential(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = task.result?.user
                    val profile = UserProfile(
                        uid = user?.uid ?: getOrCreateUserId(),
                        displayName = user?.displayName ?: "Signed-in Listener",
                        email = user?.email, photoUrl = user?.photoUrl?.toString(), isAnonymous = false
                    )
                    _currentUser.value = profile
                    saveUserProfile(profile.uid, profile.displayName, profile.email, profile.photoUrl, false)
                    syncAllToCloud(profile.uid, force = true); attachFirestoreListeners(profile.uid); onComplete(true, null)
                } else {
                    authInstance.signInWithCredential(credential).addOnCompleteListener { signInTask ->
                        if (signInTask.isSuccessful) {
                            val user = signInTask.result?.user
                            val profile = UserProfile(
                                uid = user?.uid ?: getOrCreateUserId(),
                                displayName = user?.displayName ?: "Signed-in Listener",
                                email = user?.email, photoUrl = user?.photoUrl?.toString(), isAnonymous = false
                            )
                            _currentUser.value = profile
                            saveUserProfile(profile.uid, profile.displayName, profile.email, profile.photoUrl, false)
                            syncAllToCloud(profile.uid, force = true); attachFirestoreListeners(profile.uid); onComplete(true, null)
                        } else { onComplete(false, signInTask.exception?.localizedMessage) }
                    }
                }
            }
        } else {
            authInstance.signInWithCredential(credential).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = task.result?.user
                    val profile = UserProfile(
                        uid = user?.uid ?: getOrCreateUserId(),
                        displayName = user?.displayName ?: "Signed-in Listener",
                        email = user?.email, photoUrl = user?.photoUrl?.toString(), isAnonymous = false
                    )
                    _currentUser.value = profile
                    saveUserProfile(profile.uid, profile.displayName, profile.email, profile.photoUrl, false)
                    syncAllToCloud(profile.uid, force = true); attachFirestoreListeners(profile.uid); onComplete(true, null)
                } else { onComplete(false, task.exception?.localizedMessage) }
            }
        }
    }

    fun signOut() {
        detachFirestoreListeners()
        lastSyncedUid = null
        clearUserProfile()
        try { auth?.signOut() } catch (_: Exception) {}
        val guestUid = getOrCreateUserId()
        _currentUser.value = UserProfile(guestUid, "Guest Listener", null, null, true)
    }

    private fun songToMap(song: SongItem): HashMap<String, Any> = hashMapOf(
        "id" to song.id,
        "title" to song.title,
        "artist" to song.artist,
        "album" to song.album,
        "durationSeconds" to song.durationSeconds,
        "highResArtworkUrl" to song.highResArtworkUrl,
        "encryptedMediaUrl" to song.encryptedMediaUrl,
        "mediaPreviewUrl" to song.mediaPreviewUrl,
        "directStreamUrl" to song.directStreamUrl,
        "playCount" to song.playCount,
        "releaseDate" to song.releaseDate,
        "language" to song.language,
        "bitrateKbps" to song.bitrateKbps
    )

    private fun songToJson(song: SongItem): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("album", song.album)
        put("durationSeconds", song.durationSeconds)
        put("highResArtworkUrl", song.highResArtworkUrl)
        put("encryptedMediaUrl", song.encryptedMediaUrl)
        put("mediaPreviewUrl", song.mediaPreviewUrl)
        put("directStreamUrl", song.directStreamUrl)
        put("playCount", song.playCount)
        put("releaseDate", song.releaseDate)
        put("language", song.language)
        put("bitrateKbps", song.bitrateKbps)
    }

    private fun parseSongFromJson(obj: JSONObject?): SongItem? {
        if (obj == null) return null
        val id = obj.optString("id").ifEmpty { return null }
        return SongItem(
            id = id,
            title = obj.optString("title"),
            artist = obj.optString("artist"),
            album = obj.optString("album"),
            durationSeconds = obj.optLong("durationSeconds", 180L),
            highResArtworkUrl = obj.optString("highResArtworkUrl"),
            encryptedMediaUrl = obj.optString("encryptedMediaUrl"),
            mediaPreviewUrl = obj.optString("mediaPreviewUrl"),
            directStreamUrl = obj.optString("directStreamUrl"),
            playCount = obj.optLong("playCount", 0L),
            releaseDate = obj.optString("releaseDate"),
            language = obj.optString("language"),
            bitrateKbps = obj.optInt("bitrateKbps", 320)
        )
    }

    private fun parseSongItem(data: Map<*, *>?): SongItem? {
        if (data == null) return null
        val id = data["id"] as? String ?: return null
        return SongItem(
            id = id,
            title = data["title"] as? String ?: "",
            artist = data["artist"] as? String ?: "",
            album = data["album"] as? String ?: "",
            durationSeconds = (data["durationSeconds"] as? Number)?.toLong() ?: 180L,
            highResArtworkUrl = data["highResArtworkUrl"] as? String ?: "",
            encryptedMediaUrl = data["encryptedMediaUrl"] as? String ?: "",
            mediaPreviewUrl = data["mediaPreviewUrl"] as? String ?: "",
            directStreamUrl = data["directStreamUrl"] as? String ?: "",
            playCount = (data["playCount"] as? Number)?.toLong() ?: 0L,
            releaseDate = data["releaseDate"] as? String ?: "",
            language = data["language"] as? String ?: "",
            bitrateKbps = (data["bitrateKbps"] as? Number)?.toInt() ?: 320
        )
    }
}
