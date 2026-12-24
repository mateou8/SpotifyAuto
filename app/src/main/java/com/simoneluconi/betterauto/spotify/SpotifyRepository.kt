package com.simoneluconi.betterauto.spotify

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.media.NowPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Spotify Web API repository powering Next Playing, Playlist Browsing, and Zero-Reset Queue Editing.
 * Audio stays on the phone: this only controls Spotify's playback state and fetches metadata/artwork.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object SpotifyRepository {
    private const val API = "https://api.spotify.com/v1"
    private const val LIKED_ID = "__liked_songs__"
    private const val MAX_PLAY_URIS = 60
    private const val POLL_INTERVAL_MS = 60_000L
    private const val MIN_QUEUE_REFRESH_GAP_MS = 15_000L
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    private val _state = MutableStateFlow(SpotifyUiState())
    val state: StateFlow<SpotifyUiState> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val artDispatcher = Dispatchers.IO.limitedParallelism(4)
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val artCache = LruCache<String, ImageBitmap>(120)
    private val artLoading = HashSet<String>()

    private var appContext: Context? = null
    private var activeUsers = 0
    private var pollJob: Job? = null
    private var trackWatchJob: Job? = null
    private var endOfTrackWatchJob: Job? = null
    private var statusClearJob: Job? = null
    private var queueCounter = 0L
    private var toastCounter = 0L

    /** Tracks how many songs were manually queued via "Add to queue" in this session so new additions land at the right # place. */
    @Volatile
    private var manualQueueOffset = 0

    /** While the user just started playback, wait briefly before polling Spotify's queue. */
    @Volatile
    private var suppressPollUntilMs = 0L

    /** Respect Spotify HTTP 429 Retry-After so we never hammer a rate-limited token. */
    @Volatile
    private var rateLimitedUntilMs = 0L

    /** Last successful queue fetch timestamp to avoid redundant calls on drawer open. */
    @Volatile
    private var lastQueueFetchAtMs = 0L

    /**
     * True while the user has reordered/deleted upcoming queue items locally during the current song.
     * Instead of calling PUT /me/player/play mid-song (which resets the current song to 0:00),
     * we keep the current song playing undisturbed and commit the edited queue seamlessly via:
     * 1. Next button / steering-wheel Next ([playEditedNextIfNeeded])
     * 2. End-of-track watcher (final 1.2 s of the song)
     * 3. Track-change failsafe in [trackWatchJob] if Spotify advances early.
     */
    @Volatile
    private var hasLocalEdits = false

    /** Track key (`title|artist|album`) that was playing when the user edited the queue. */
    @Volatile
    private var editedForTrackKey: String? = null

    /** Timestamp of the last Previous press so track-change failsafe does not fight going backwards. */
    @Volatile
    private var lastPreviousAtMs = 0L

    /** Timestamp of the last edited-queue commit to prevent double-firing. */
    @Volatile
    private var lastCommitAtMs = 0L

    fun onPreviousPressed() {
        lastPreviousAtMs = SystemClock.elapsedRealtime()
    }

    fun acquire(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        SpotifyAuth.init(ctx)
        activeUsers++
        val signedIn = SpotifyAuth.state.value.signedIn
        _state.value = _state.value.copy(signedIn = signedIn)
        if (!signedIn) return
        if (activeUsers == 1 || pollJob == null) {
            startSyncLoop()
        } else if (_state.value.playlists.isEmpty() && !_state.value.playlistsLoading) {
            refreshPlaylists()
        }
    }

    fun release() {
        activeUsers = (activeUsers - 1).coerceAtLeast(0)
        if (activeUsers > 0) return
        pollJob?.cancel()
        pollJob = null
        trackWatchJob?.cancel()
        trackWatchJob = null
        endOfTrackWatchJob?.cancel()
        endOfTrackWatchJob = null
    }

    fun onSignedIn(context: Context) {
        appContext = context.applicationContext
        rateLimitedUntilMs = 0L
        _state.value = _state.value.copy(signedIn = true, error = null)
        scope.launch {
            refreshQueue(force = true)
            refreshPlaylists()
        }
        if (activeUsers > 0 && pollJob == null) startSyncLoop()
    }

    fun onSignedOut() {
        pollJob?.cancel()
        pollJob = null
        trackWatchJob?.cancel()
        trackWatchJob = null
        endOfTrackWatchJob?.cancel()
        endOfTrackWatchJob = null
        hasLocalEdits = false
        editedForTrackKey = null
        manualQueueOffset = 0
        rateLimitedUntilMs = 0L
        _state.value = SpotifyUiState(signedIn = false)
    }

    fun artFor(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        artCache.get(url)?.let { return it }
        synchronized(artLoading) {
            if (!artLoading.add(url)) return null
        }
        scope.launch(artDispatcher) {
            val bmp = runCatching {
                val req = Request.Builder().url(url).build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body?.bytes() ?: return@use null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    val target = 300
                    var sample = 1
                    while (opts.outWidth / (sample * 2) >= target && opts.outHeight / (sample * 2) >= target) {
                        sample *= 2
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                        ?.asImageBitmap()
                }
            }.getOrNull()
            synchronized(artLoading) { artLoading.remove(url) }
            if (bmp != null) {
                artCache.put(url, bmp)
                _state.value = _state.value.copy(artTick = _state.value.artTick + 1)
            }
        }
        return null
    }

    private fun currentTrackKey(): String? {
        val t = NowPlaying.track.value ?: return null
        return "${t.title}|${t.artist}|${t.album}"
    }

    private fun startSyncLoop() {
        pollJob?.cancel()
        pollJob = scope.launch {
            if (_state.value.playlists.isEmpty()) refreshPlaylists()
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (NowPlaying.track.value != null && !hasLocalEdits && now >= suppressPollUntilMs && now >= rateLimitedUntilMs) {
                    refreshQueue()
                }
                delay(POLL_INTERVAL_MS)
            }
        }
        trackWatchJob?.cancel()
        trackWatchJob = scope.launch {
            NowPlaying.track
                .map { t -> if (t == null) null else Triple("${t.title}|${t.artist}|${t.album}", t.title, t.artist) }
                .distinctUntilChanged()
                .collect { entry ->
                    if (entry == null) return@collect
                    val (newKey, newTitle, _) = entry
                    if (hasLocalEdits) {
                        val origin = editedForTrackKey
                        if (origin == null) {
                            editedForTrackKey = newKey
                            return@collect
                        }
                        val recentlyPressedPrev = SystemClock.elapsedRealtime() - lastPreviousAtMs < 3_000L
                        val recentlyCommitted = SystemClock.elapsedRealtime() - lastCommitAtMs < 3_000L
                        if (newKey != origin && !recentlyPressedPrev && !recentlyCommitted) {
                            val currentQueue = _state.value.queue
                            val expectedNext = currentQueue.firstOrNull()
                            if (expectedNext != null) {
                                if (!expectedNext.title.equals(newTitle, ignoreCase = true)) {
                                    EventLog.log("Spotify queue: track changed ($newTitle), overriding with edited next (${expectedNext.title})")
                                    playEditedNextIfNeeded()
                                } else {
                                    // Track #1 stayed the same (e.g. user reordered #2/#3) and started naturally:
                                    // pop it from our local queue without resetting playback, and keep remaining edits armed!
                                    val remaining = currentQueue.drop(1)
                                    editedForTrackKey = newKey
                                    hasLocalEdits = remaining.isNotEmpty()
                                    _state.value = _state.value.copy(
                                        currentUri = expectedNext.uri,
                                        currentTrackId = expectedNext.id,
                                        queue = remaining,
                                    )
                                    EventLog.log("Spotify queue: '${expectedNext.title}' started naturally, keeping ${remaining.size} edited tracks armed (Next: ${remaining.firstOrNull()?.title})")
                                }
                                return@collect
                            }
                        }
                        return@collect
                    }
                    delay(1_000L)
                    if (!hasLocalEdits && SystemClock.elapsedRealtime() >= suppressPollUntilMs) {
                        if (manualQueueOffset > 0) manualQueueOffset--
                        refreshQueue()
                    }
                }
        }
        // Seamlessly launch the edited queue right as the currently playing song finishes its final 1.2 s
        endOfTrackWatchJob?.cancel()
        endOfTrackWatchJob = scope.launch {
            while (isActive) {
                if (hasLocalEdits && SystemClock.elapsedRealtime() - lastCommitAtMs > 3_000L) {
                    val t = NowPlaying.track.value
                    if (t != null && t.playing && t.durationMs > 5_000L) {
                        val remaining = t.durationMs - t.positionAt(SystemClock.elapsedRealtime())
                        if (remaining in 0L..1_200L) {
                            EventLog.log("Spotify queue: end of track reached (${remaining}ms left), committing edited queue")
                            playEditedNextIfNeeded()
                        }
                    }
                }
                delay(350L)
            }
        }
    }

    fun refreshQueueIfStale() {
        if (hasLocalEdits) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastQueueFetchAtMs < MIN_QUEUE_REFRESH_GAP_MS && _state.value.queue.isNotEmpty()) return
        refreshQueue()
    }

    fun refreshQueue(force: Boolean = false, expectedCurrentUri: String? = null) {
        val ctx = appContext ?: return
        if (!SpotifyAuth.state.value.signedIn) return
        if (hasLocalEdits && !force) return
        if (isRateLimited()) return
        if (force) {
            hasLocalEdits = false
            editedForTrackKey = null
            manualQueueOffset = 0
        }
        scope.launch {
            _state.value = _state.value.copy(queueLoading = _state.value.queue.isEmpty())
            val json = getJsonWithAuth(ctx, "$API/me/player/queue")
            if (json == null) {
                _state.value = _state.value.copy(
                    queueLoading = false,
                    signedIn = SpotifyAuth.state.value.signedIn,
                )
                return@launch
            }
            if (hasLocalEdits && !force) {
                _state.value = _state.value.copy(queueLoading = false)
                return@launch
            }
            val current = json.optJSONObject("currently_playing")?.let { parseTrack(it, "current") }
            // Ignore stale pre-skip cache from Spotify's cloud queue right after we pushed a new order
            if (expectedCurrentUri != null && current != null && current.uri != expectedCurrentUri) {
                EventLog.log("Spotify queue: ignoring stale queue snapshot (cloud=${current.title}, expected=$expectedCurrentUri)")
                _state.value = _state.value.copy(queueLoading = false)
                return@launch
            }
            lastQueueFetchAtMs = SystemClock.elapsedRealtime()
            val arr = json.optJSONArray("queue") ?: JSONArray()
            val list = ArrayList<SpotifyTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseTrack(obj, "q_${++queueCounter}")?.let(list::add)
            }
            _state.value = _state.value.copy(
                signedIn = true,
                currentUri = current?.uri,
                currentTrackId = current?.id,
                queue = list,
                queueLoading = false,
                error = null,
            )
        }
    }

    fun refreshPlaylists() {
        val ctx = appContext ?: return
        if (!SpotifyAuth.state.value.signedIn) return
        if (isRateLimited()) return
        scope.launch {
            _state.value = _state.value.copy(playlistsLoading = true, error = null)
            val result = ArrayList<SpotifyPlaylist>()
            var anySuccess = false

            val likedJson = getJsonWithAuth(ctx, "$API/me/tracks?limit=1")
            if (likedJson != null) {
                anySuccess = true
                val likedTotal = likedJson.optInt("total", 0)
                result += SpotifyPlaylist(
                    id = LIKED_ID,
                    name = "Liked Songs",
                    imageUrl = null,
                    trackCount = likedTotal,
                    isLikedSongs = true,
                )
            }
            val playlistsJson = getJsonWithAuth(ctx, "$API/me/playlists?limit=50")
            if (playlistsJson != null) {
                anySuccess = true
                val items = playlistsJson.optJSONArray("items")
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val name = obj.optString("name")
                        if (id.isBlank() || name.isBlank()) continue
                        val imageUrl = bestImageUrl(obj.optJSONArray("images"))
                        val count = obj.optJSONObject("tracks")?.optInt("total", 0)
                            ?: obj.optJSONObject("items")?.optInt("total", 0)
                            ?: 0
                        result += SpotifyPlaylist(id = id, name = name, imageUrl = imageUrl, trackCount = count)
                    }
                }
            }

            if (anySuccess) {
                _state.value = _state.value.copy(
                    signedIn = true,
                    playlists = result,
                    playlistsLoading = false,
                    error = null,
                )
            } else {
                _state.value = _state.value.copy(
                    signedIn = SpotifyAuth.state.value.signedIn,
                    playlistsLoading = false,
                    error = if (_state.value.playlists.isEmpty()) "Could not load playlists — tap Reload" else null,
                )
            }
        }
    }

    fun openPlaylist(playlist: SpotifyPlaylist) {
        val ctx = appContext ?: return
        _state.value = _state.value.copy(openPlaylist = PlaylistTracksState(playlist, loading = true))
        scope.launch {
            val tracks = if (playlist.isLikedSongs) {
                fetchLikedSongs(ctx)
            } else {
                fetchPlaylistTracks(ctx, playlist.id)
            }
            if (_state.value.openPlaylist?.playlist?.id == playlist.id) {
                _state.value = _state.value.copy(
                    openPlaylist = PlaylistTracksState(
                        playlist = playlist,
                        tracks = tracks.orEmpty(),
                        loading = false,
                        error = if (tracks == null) "Could not load playlist" else null,
                    )
                )
            }
        }
    }

    fun closePlaylist() {
        _state.value = _state.value.copy(openPlaylist = null)
    }

    fun playPlaylist(
        playlist: SpotifyPlaylist,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        showPlaylistPopup: Boolean = false,
    ) {
        val ctx = appContext ?: return
        hasLocalEdits = false
        editedForTrackKey = null
        manualQueueOffset = 0
        if (showPlaylistPopup) {
            showToast(
                SpotifyToast(
                    id = ++toastCounter,
                    kind = SpotifyToastKind.PLAYING_PLAYLIST,
                    title = playlist.name,
                    subtitle = "Now playing playlist",
                ),
            )
        }
        scope.launch {
            if (shuffle) {
                putJsonWithAuth(ctx, "$API/me/player/shuffle?state=true", "")
            }
            val body = if (playlist.isLikedSongs) {
                val loaded = _state.value.openPlaylist?.takeIf { it.playlist.isLikedSongs }?.tracks
                    ?: fetchLikedSongs(ctx).orEmpty()
                val uris = loaded.drop(startIndex).take(MAX_PLAY_URIS).map { it.uri }
                if (uris.isEmpty()) {
                    showStatus("No liked songs found")
                    return@launch
                }
                JSONObject().put("uris", JSONArray(uris))
            } else {
                JSONObject()
                    .put("context_uri", "spotify:playlist:${playlist.id}")
                    .apply {
                        if (startIndex > 0) put("offset", JSONObject().put("position", startIndex))
                    }
            }
            val ok = sendPlayWithWake(ctx, body)
            if (ok) {
                suppressPollUntilMs = SystemClock.elapsedRealtime() + 2_000L
                delay(2_200L)
                if (!hasLocalEdits) refreshQueue()
            }
        }
    }

    fun addToQueue(track: SpotifyTrack) {
        val ctx = appContext ?: return
        if (hasLocalEdits) {
            val current = _state.value.queue.toMutableList()
            val insertIdx = manualQueueOffset.coerceIn(0, current.size)
            val appended = track.copy(queueKey = "q_${++queueCounter}")
            current.add(insertIdx, appended)
            manualQueueOffset = insertIdx + 1
            _state.value = _state.value.copy(queue = current)
            showToast(
                SpotifyToast(
                    id = ++toastCounter,
                    kind = SpotifyToastKind.ADDED_TO_QUEUE,
                    title = track.title,
                    subtitle = "Added to queue",
                    queuePlace = insertIdx + 1,
                ),
            )
            return
        }
        scope.launch {
            val encoded = URLEncoder.encode(track.uri, "UTF-8")
            val code = postEmptyWithAuth(ctx, "$API/me/player/queue?uri=$encoded")
            if (code in 200..299) {
                val current = _state.value.queue.toMutableList()
                val insertIdx = manualQueueOffset.coerceIn(0, current.size)
                val appended = track.copy(queueKey = "q_${++queueCounter}")
                current.add(insertIdx, appended)
                manualQueueOffset = insertIdx + 1
                _state.value = _state.value.copy(queue = current)
                showToast(
                    SpotifyToast(
                        id = ++toastCounter,
                        kind = SpotifyToastKind.ADDED_TO_QUEUE,
                        title = track.title,
                        subtitle = "Added to queue",
                        queuePlace = insertIdx + 1,
                    ),
                )
                suppressPollUntilMs = SystemClock.elapsedRealtime() + 3_000L
            } else {
                handlePlaybackError(code)
            }
        }
    }

    /**
     * Called by Next button / steering-wheel Next / end-of-track watcher / track-change failsafe.
     * Commits the edited queue seamlessly without ever interrupting the previous song mid-play.
     */
    fun playEditedNextIfNeeded(onFallbackSkip: (() -> Unit)? = null): Boolean {
        if (!hasLocalEdits) return false
        val q = _state.value.queue
        if (q.isEmpty()) {
            hasLocalEdits = false
            editedForTrackKey = null
            return false
        }
        lastCommitAtMs = SystemClock.elapsedRealtime()
        playQueueItem(0, preserveOrder = true, onFailed = onFallbackSkip)
        return true
    }

    /** Jumps directly to a queued track by its unique [queueKey]. */
    fun playQueueItemByKey(queueKey: String) {
        val idx = _state.value.queue.indexOfFirst { it.queueKey == queueKey }
        if (idx >= 0) playQueueItem(idx)
    }

    /** Jumps directly to a queued track and commits the remaining edited queue to Spotify. */
    fun playQueueItem(index: Int, preserveOrder: Boolean = hasLocalEdits, onFailed: (() -> Unit)? = null) {
        val ctx = appContext ?: return
        val currentQueue = _state.value.queue
        if (index !in currentQueue.indices) return
        hasLocalEdits = false
        editedForTrackKey = null
        manualQueueOffset = 0
        lastCommitAtMs = SystemClock.elapsedRealtime()
        val chosen = currentQueue[index]
        val remaining = currentQueue.subList(index + 1, currentQueue.size)
        val uris = (listOf(chosen) + remaining).take(MAX_PLAY_URIS).map { it.uri }

        EventLog.log("Spotify queue: playing #${index + 1} '${chosen.title}' (${uris.size} tracks in queue)")
        _state.value = _state.value.copy(
            currentUri = chosen.uri,
            currentTrackId = chosen.id,
            queue = remaining,
        )
        suppressPollUntilMs = SystemClock.elapsedRealtime() + 8_000L
        scope.launch {
            val body = JSONObject().put("uris", JSONArray(uris))
            // Send PUT /me/player/play FIRST so a shuffle call can never rate-limit or block starting the edited queue
            if (sendPlayWithWake(ctx, body)) {
                EventLog.log("Spotify queue: committed ${uris.size} tracks to Spotify (now: '${chosen.title}', next: '${remaining.firstOrNull()?.title}')")
                if (preserveOrder) {
                    delay(250L)
                    putJsonWithAuth(ctx, "$API/me/player/shuffle?state=false", "")
                }
                delay(6_000L)
                if (!hasLocalEdits) refreshQueue(expectedCurrentUri = chosen.uri)
            } else {
                EventLog.log("Spotify queue: commit FAILED for '${chosen.title}', falling back to normal skip")
                if (onFailed != null) {
                    withContext(Dispatchers.Main) { onFailed() }
                }
            }
        }
    }

    /**
     * Reorders a track by its unique [queueKey] (safe even under rapid consecutive taps!).
     * Returns the new index, or -1 if unchanged.
     */
    fun moveQueueItemByKey(queueKey: String, delta: Int): Int {
        val list = _state.value.queue.toMutableList()
        val from = list.indexOfFirst { it.queueKey == queueKey }
        val to = from + delta
        if (from !in list.indices || to !in list.indices || from == to) return -1
        val item = list.removeAt(from)
        list.add(to, item)
        hasLocalEdits = true
        editedForTrackKey = currentTrackKey()
        _state.value = _state.value.copy(queue = list)
        EventLog.log("Spotify queue: moved '${item.title}' #${from + 1} -> #${to + 1} (Next: ${list.firstOrNull()?.title})")
        return to
    }

    /** Removes a track by its unique [queueKey] without interrupting the currently playing song. */
    fun removeQueueItemByKey(queueKey: String): Int {
        val list = _state.value.queue.toMutableList()
        val index = list.indexOfFirst { it.queueKey == queueKey }
        if (index !in list.indices) return -1
        val removed = list.removeAt(index)
        hasLocalEdits = true
        editedForTrackKey = currentTrackKey()
        _state.value = _state.value.copy(queue = list)
        showStatus("Removed ${removed.title}")
        EventLog.log("Spotify queue: removed '${removed.title}' (Next: ${list.firstOrNull()?.title})")
        return index
    }

    private fun isRateLimited(): Boolean {
        val leftMs = rateLimitedUntilMs - SystemClock.elapsedRealtime()
        if (leftMs <= 0L) return false
        val sec = ((leftMs + 999L) / 1000L).coerceAtLeast(1L)
        showStatus("Spotify rate limit — wait ${sec}s")
        return true
    }

    private fun recordRateLimit(retryAfterHeader: String?) {
        val seconds = retryAfterHeader?.trim()?.toLongOrNull()?.coerceIn(5L, 120L) ?: 20L
        rateLimitedUntilMs = SystemClock.elapsedRealtime() + seconds * 1_000L
        EventLog.log("Spotify API: HTTP 429 rate limited for ${seconds}s")
        showStatus("Spotify rate limit — wait ${seconds}s")
    }

    private suspend fun sendPlayWithWake(ctx: Context, body: JSONObject): Boolean {
        val payload = body.toString()
        var code = putJsonWithAuth(ctx, "$API/me/player/play", payload)
        if (code == 404) {
            // Spotify Connect sometimes drops the active device flag on phone-only playback; try targeting the phone device ID
            val deviceId = findDeviceId(ctx)
            if (deviceId != null) {
                code = putJsonWithAuth(ctx, "$API/me/player/play?device_id=${URLEncoder.encode(deviceId, "UTF-8")}", payload)
            }
        }
        if (code == 404) {
            withContext(Dispatchers.Main) { NowPlaying.open(NowPlaying.SPOTIFY_PACKAGE) }
            delay(1_600L)
            val deviceId = findDeviceId(ctx)
            val url = if (deviceId != null) {
                "$API/me/player/play?device_id=${URLEncoder.encode(deviceId, "UTF-8")}"
            } else {
                "$API/me/player/play"
            }
            code = putJsonWithAuth(ctx, url, payload)
        }
        if (code in 200..299) return true
        handlePlaybackError(code)
        return false
    }

    private suspend fun findDeviceId(ctx: Context): String? {
        val json = getJsonWithAuth(ctx, "$API/me/player/devices") ?: return null
        val arr = json.optJSONArray("devices") ?: return null
        var activeId: String? = null
        var phoneId: String? = null
        var firstId: String? = null
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val id = d.optString("id").takeIf { it.isNotBlank() } ?: continue
            if (firstId == null) firstId = id
            if (d.optBoolean("is_active", false)) activeId = id
            if (d.optString("type").equals("Smartphone", ignoreCase = true) && phoneId == null) phoneId = id
        }
        return activeId ?: phoneId ?: firstId
    }

    private fun handlePlaybackError(code: Int) {
        if (code == 429) return // Already reported with exact Retry-After seconds
        val msg = when (code) {
            403 -> "Spotify Premium is required for remote queue & playlist control"
            404 -> "Open Spotify on your phone once to activate playback"
            401 -> "Spotify session expired — sign in again on your phone"
            else -> "Spotify request failed (HTTP $code)"
        }
        EventLog.log("Spotify API: $msg")
        showStatus(msg)
    }

    private fun showStatus(message: String) {
        showToast(
            SpotifyToast(
                id = ++toastCounter,
                kind = SpotifyToastKind.INFO,
                title = message,
            ),
        )
    }

    private fun showToast(toast: SpotifyToast) {
        _state.value = _state.value.copy(statusMessage = toast.title, toast = toast)
        statusClearJob?.cancel()
        statusClearJob = scope.launch {
            delay(3_200L)
            if (_state.value.toast?.id == toast.id) {
                _state.value = _state.value.copy(statusMessage = null, toast = null)
            }
        }
    }

    private suspend fun fetchLikedSongs(ctx: Context): List<SpotifyTrack>? {
        val json = getJsonWithAuth(ctx, "$API/me/tracks?limit=50") ?: return null
        val items = json.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<SpotifyTrack>(items.length())
        for (i in 0 until items.length()) {
            val trackObj = items.optJSONObject(i)?.optJSONObject("track") ?: continue
            parseTrack(trackObj, "liked_$i")?.let(out::add)
        }
        return out
    }

    private suspend fun fetchPlaylistTracks(ctx: Context, playlistId: String): List<SpotifyTrack>? {
        val json = getJsonWithAuth(ctx, "$API/playlists/$playlistId/items?limit=100")
            ?: getJsonWithAuth(ctx, "$API/playlists/$playlistId/tracks?limit=100")
            ?: return null
        val items = json.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<SpotifyTrack>(items.length())
        for (i in 0 until items.length()) {
            val wrapper = items.optJSONObject(i) ?: continue
            val trackObj = wrapper.optJSONObject("track") ?: wrapper.optJSONObject("item") ?: continue
            parseTrack(trackObj, "pl_${playlistId}_$i")?.let(out::add)
        }
        return out
    }

    private fun parseTrack(obj: JSONObject, key: String): SpotifyTrack? {
        val uri = obj.optString("uri")
        val title = obj.optString("name")
        if (uri.isBlank() || title.isBlank()) return null
        if (obj.optBoolean("is_local", false)) return null
        if (!uri.startsWith("spotify:track:") && !uri.startsWith("spotify:episode:")) return null
        val id = obj.optString("id").ifBlank { uri }
        val artistsArr = obj.optJSONArray("artists")
        val artists = buildList {
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    artistsArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.joinToString(", ")
        val albumObj = obj.optJSONObject("album")
        val album = albumObj?.optString("name").orEmpty()
        val imageUrl = bestImageUrl(albumObj?.optJSONArray("images"))
        val duration = obj.optLong("duration_ms", 0L)
        return SpotifyTrack(
            id = id,
            uri = uri,
            title = title,
            artist = artists,
            album = album,
            imageUrl = imageUrl,
            durationMs = duration,
            queueKey = key,
        )
    }

    private fun bestImageUrl(images: JSONArray?): String? {
        if (images == null || images.length() == 0) return null
        var fallback: String? = null
        for (i in 0 until images.length()) {
            val img = images.optJSONObject(i) ?: continue
            val url = img.optString("url").takeIf { it.isNotBlank() } ?: continue
            if (fallback == null) fallback = url
            val w = img.optInt("width", 0)
            if (w in 160..400) return url
        }
        return fallback
    }

    private suspend fun getJsonWithAuth(ctx: Context, url: String): JSONObject? = withContext(Dispatchers.IO) {
        if (SystemClock.elapsedRealtime() < rateLimitedUntilMs) return@withContext null
        var token = SpotifyAuth.validAccessToken(ctx) ?: return@withContext null
        repeat(2) { attempt ->
            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            val result = runCatching {
                http.newCall(req).execute().use { resp ->
                    Triple(resp.code, resp.body?.string(), resp.header("Retry-After"))
                }
            }.onFailure {
                EventLog.log("Spotify GET error ($url): ${it.message}")
            }.getOrNull() ?: return@withContext null

            val (code, body, retryAfter) = result
            if (code in 200..299) {
                return@withContext body?.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
            }
            if (code == 429) {
                recordRateLimit(retryAfter)
                return@withContext null
            }
            EventLog.log("Spotify GET HTTP $code for $url")
            if (code == 401 && attempt == 0) {
                token = SpotifyAuth.forceRefreshAccessToken(ctx) ?: return@withContext null
            } else {
                return@withContext null
            }
        }
        null
    }

    private suspend fun putJsonWithAuth(ctx: Context, url: String, json: String): Int = withContext(Dispatchers.IO) {
        if (isRateLimited()) return@withContext 429
        var token = SpotifyAuth.validAccessToken(ctx) ?: return@withContext 401
        repeat(2) { attempt ->
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .put(json.toRequestBody(JSON_TYPE))
                .build()
            val triple = runCatching {
                http.newCall(req).execute().use { Triple(it.code, it.header("Retry-After"), it.body?.string()) }
            }.onFailure { EventLog.log("Spotify PUT error: ${it.message}") }.getOrNull() ?: return@withContext 0

            val (code, retryAfter, errBody) = triple
            if (code == 429) {
                recordRateLimit(retryAfter)
                return@withContext 429
            }
            if (code !in 200..299) {
                EventLog.log("Spotify PUT HTTP $code for $url ${errBody?.take(180).orEmpty()}")
            }
            if (code == 401 && attempt == 0) {
                token = SpotifyAuth.forceRefreshAccessToken(ctx) ?: return@withContext 401
            } else {
                return@withContext code
            }
        }
        0
    }

    private suspend fun postEmptyWithAuth(ctx: Context, url: String): Int = withContext(Dispatchers.IO) {
        if (isRateLimited()) return@withContext 429
        var token = SpotifyAuth.validAccessToken(ctx) ?: return@withContext 401
        repeat(2) { attempt ->
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post("".toRequestBody(JSON_TYPE))
                .build()
            val triple = runCatching {
                http.newCall(req).execute().use { Triple(it.code, it.header("Retry-After"), it.body?.string()) }
            }.onFailure { EventLog.log("Spotify POST error: ${it.message}") }.getOrNull() ?: return@withContext 0

            val (code, retryAfter, errBody) = triple
            if (code == 429) {
                recordRateLimit(retryAfter)
                return@withContext 429
            }
            if (code !in 200..299) {
                EventLog.log("Spotify POST HTTP $code for $url ${errBody?.take(180).orEmpty()}")
            }
            if (code == 401 && attempt == 0) {
                token = SpotifyAuth.forceRefreshAccessToken(ctx) ?: return@withContext 401
            } else {
                return@withContext code
            }
        }
        0
    }
}
