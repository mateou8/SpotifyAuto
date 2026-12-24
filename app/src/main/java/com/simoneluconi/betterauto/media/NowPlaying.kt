package com.simoneluconi.betterauto.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata as PlatformMetadata
import android.media.session.MediaController as PlatformController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.ui.spotify.SongAccentExtractor
import com.google.common.util.concurrent.ListenableFuture
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Track(
    val packageName: String,
    val appLabel: String,
    val appIcon: ImageBitmap?,
    val title: String,
    val artist: String,
    val album: String,
    val art: ImageBitmap?,
    /** Main color of the album art, null until computed or when there is no art. */
    val accent: Color?,
    val durationMs: Long,
    val positionMs: Long,
    /** SystemClock.elapsedRealtime() of [positionMs]. */
    val positionUpdatedAt: Long,
    val speed: Float,
    val playing: Boolean,
    val shuffle: Boolean,
    val repeat: Boolean,
    /** Repeating the current track only (a kind of [repeat]). */
    val repeatOne: Boolean,
    /** Name of what is playing as a whole (playlist, album, station), when the player tells it. */
    val playlist: String?,
    val upNext: String?,
    /** The player's queue, if the app shares it (many do, some don't). */
    val queue: List<QueueEntry>,
    val activeQueueId: Long,
    /** App-specific buttons (favorite, shuffle, ...) published by the player. */
    val customActions: List<MediaAction>,
    /** The player accepts seeking to a position. */
    val canSeek: Boolean,
    /** Asked to play, still loading (a streamed track after a skip): shown as a spinner, not as paused. */
    val buffering: Boolean = false,
) {
    fun positionAt(now: Long): Long {
        val elapsed = if (playing) ((now - positionUpdatedAt) * speed).toLong() else 0L
        val position = positionMs + elapsed
        return if (durationMs > 0) position.coerceIn(0, durationMs) else position.coerceAtLeast(0)
    }
}

/** [id] is the item's position in the player's queue. */
data class QueueEntry(val id: Long, val title: String, val subtitle: String, val icon: ImageBitmap?)

/** [rank]: how much it matters in the car, lower first ([PlayerButtons]). */
data class MediaAction(val action: String, val name: String, val icon: ImageBitmap?, val rank: Int = 0)

/**
 * Follows the phone's active media session (any app: Spotify, YouTube Music, ...) and controls it
 * through a Media3 controller, which speaks both to Media3 sessions and to the older ones.
 * Needs notification access for [MediaListenerService]; [hasAccess] reports whether we have it.
 * Main thread only, except [pause], which hops there by itself.
 */
@OptIn(UnstableApi::class)
object NowPlaying {
    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track

    private val _hasAccess = MutableStateFlow(true)
    val hasAccess: StateFlow<Boolean> = _hasAccess

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * The app the Music section is tied to: [track]'s. It outlives the track by a few seconds, so a player
     * briefly dropping its session (between tracks, on a restart) doesn't make the app bar jump.
     */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    val followedApp: StateFlow<String?> = track
        .map { it?.packageName }
        .distinctUntilChanged()
        .transformLatest { if (it == null) delay(FOLLOWED_GRACE_MS); emit(it) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    private const val FOLLOWED_GRACE_MS = 5_000L
    private lateinit var appContext: Context
    private var users = 0
    private var sessionManager: MediaSessionManager? = null

    // The controller of the session being followed, the platform token it was built from, and a
    // generation number so a slow connection cannot install a controller for a session already left
    private var controller: MediaController? = null
    private var attachedToken: MediaSession.Token? = null
    private var generation = 0

    // After Spotify closes (its session disappears), stay on the standby clock and ignore any
    // zombie PAUSED/STOPPED session that Android/Spotify resurrects ~2 s later until playback starts again
    private var awaitingPlaybackAfterClose = false

    // Passive callbacks on all current Spotify PlatformControllers (even stopped/paused/empty ones).
    // Android does NOT re-fire OnActiveSessionsChangedListener when an existing session transitions
    // from PAUSED/STOPPED/NONE -> PLAYING, so watching them passively guarantees instant wakeup
    // without ever binding to or restarting Spotify's process.
    private val watchedSessions = LinkedHashMap<MediaSession.Token, PlatformController>()
    private var idlePollRunning = false
    private const val IDLE_POLL_MS = 2_000L
    private val idlePoll = object : Runnable {
        override fun run() {
            if (!idlePollRunning) return
            val msm = sessionManager
            if (msm == null || attachedToken != null) {
                idlePollRunning = false
                return
            }
            onSessionsChanged(activeSessions(msm))
            if (idlePollRunning && sessionManager != null && attachedToken == null) {
                main.postDelayed(this, IDLE_POLL_MS)
            } else {
                idlePollRunning = false
            }
        }
    }

    private val watchCallback = object : PlatformController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val s = state?.state
            if (attachedToken == null || s == PlaybackState.STATE_STOPPED || s == PlaybackState.STATE_NONE || s == PlaybackState.STATE_ERROR) {
                refresh()
            }
        }

        override fun onMetadataChanged(metadata: PlatformMetadata?) {
            if (attachedToken == null) refresh()
        }

        override fun onSessionDestroyed() = refresh()
    }

    // A play asked while no controller was connected yet (the auto-play right after the car connects):
    // carried out by the controller that connects next, if soon enough
    private var resumeAskedAt = 0L
    private const val RESUME_PENDING_MS = 10_000L

    private val actionIcons = HashMap<String, ImageBitmap?>()
    private const val MAX_QUEUE = 200
    private const val ACTION_ICON_PX = 96
    private const val QUEUE_ART_PX = 128
    private const val ART_PX = 1024
    private const val ART_BEHIND = 5
    private const val ART_AHEAD = 40
    private const val TAG = "BetterAuto"
    private val queueArtCache = LruCache<String, ImageBitmap>(80)
    private val queueArtLoading = HashSet<String>()
    private val queueArtFailed = HashMap<String, Long>()
    private const val ART_RETRY_MS = 15_000L
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val artDispatcher = Dispatchers.IO.limitedParallelism(3)

    // The album art as the player sent it (bytes or URI) and its screen-sized copy
    private var loggedQueueSize = -1
    private var loggedButtons: String? = null
    private var artKey: Any? = null
    private var artImage: ImageBitmap? = null
    private var accent: Color? = null
    private var artGeneration = 0
    private var missingArtClearPending = false
    private const val MISSING_ART_CLEAR_MS = 2_500L
    private val clearMissingArt = Runnable {
        missingArtClearPending = false
        artGeneration++
        artKey = null
        artImage = null
        accent = null
        publish()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { onSessionsChanged(it) }

    private val playerListener = object : Player.Listener {
        // One callback per batch of changes (state, metadata, queue, modes...)
        override fun onEvents(player: Player, events: Player.Events) = publish()
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (controller === this@NowPlaying.controller) refresh()
        }

        override fun onMediaButtonPreferencesChanged(controller: MediaController, mediaButtonPreferences: MutableList<CommandButton>) = publish()

        override fun onAvailableSessionCommandsChanged(controller: MediaController, commands: SessionCommands) = publish()
    }

    /** Call from the main thread; every acquire needs a matching [release]. */
    fun acquire(context: Context) {
        appContext = context.applicationContext
        users++
        if (users == 1 || !_hasAccess.value) start()
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        stopIdlePoll()
        clearWatchedSessions()
        sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        sessionManager = null
        releaseStarter()
        attach(null)
        awaitingPlaybackAfterClose = false
    }

    fun playPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() {
        val c = controller
        if (com.simoneluconi.betterauto.spotify.SpotifyRepository.playEditedNextIfNeeded(onFallbackSkip = { c?.seekToNext() })) return
        c?.seekToNext()
    }

    /**
     * The one control callable from any thread: a disconnect pauses before the phone volume comes back.
     * Always sent, not only when "playing": while the sound moves from the car back to the phone a player
     * can be buffering or briefly suppressed, and would then carry on from the phone speaker.
     */
    fun pause() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { pause() }
            return
        }
        resumeAskedAt = 0L
        val c = controller
        if (c != null) {
            c.pause()
            return
        }
        // No player followed right now: the pause key reaches whichever app has the active media session
        if (!::appContext.isInitialized) return
        val audio = appContext.getSystemService(AudioManager::class.java) ?: return
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    const val SPOTIFY_PACKAGE = "com.spotify.music"
    private val SPOTIFY_PACKAGES = setOf("com.spotify.music", "com.spotify.lite")

    /** Elapsed-realtime timestamp of the last Previous press (used by UI track-swap animation direction). */
    @Volatile
    var lastPreviousAtMs: Long = 0L
        private set

    /** Resumes Spotify, or starts it if no session is active yet. */
    fun resume() {
        val c = controller
        if (c != null) {
            if (!c.isPlaying) c.play()
            return
        }
        resumeAskedAt = SystemClock.elapsedRealtime()
        // A controller still connecting plays once it is there; reattaching now would only start it over
        if (attachedToken != null) return
        open(SPOTIFY_PACKAGE)
    }

    fun previous() {
        lastPreviousAtMs = SystemClock.elapsedRealtime()
        com.simoneluconi.betterauto.spotify.SpotifyRepository.onPreviousPressed()
        controller?.seekToPrevious()
    }

    /** Standard shuffle when the player supports it, otherwise the player's own "shuffle" button. */
    fun toggleShuffle() {
        val c = controller ?: return
        if (c.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE)) {
            c.shuffleModeEnabled = !c.shuffleModeEnabled
        } else {
            customButtonNamed(c, "shuffle")?.let { sendCustomCommand(c, it) }
        }
    }

    /** Standard repeat when the player supports it, otherwise the player's own "repeat" button. */
    fun toggleRepeat() {
        val c = controller ?: return
        if (c.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE)) {
            c.repeatMode = if (c.repeatMode != Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ALL
        } else {
            customButtonNamed(c, "repeat")?.let { sendCustomCommand(c, it) }
        }
    }

    fun skipToQueueItem(id: Long) {
        val c = controller ?: return
        if (id in 0 until c.currentTimeline.windowCount) c.seekToDefaultPosition(id.toInt())
    }

    fun sendCustomAction(action: String) {
        val c = controller ?: return
        c.mediaButtonPreferences.firstOrNull { it.sessionCommand?.customAction == action }?.let { sendCustomCommand(c, it) }
    }

    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs)

    val isPlaying: Boolean get() = controller?.isPlaying == true

    /**
     * Asks the current player to find and play [query] (an artist, a song, a playlist), like a voice request.
     * Through the session's own "play from search": Media3's way (a search-only item set on our controller)
     * leaves our controller holding that empty item, so the screen would lose the title and the cover.
     */
    fun playFromSearch(query: String): Boolean {
        val c = controller ?: return false
        val platform = sessionManager?.let { activeSessions(it) }?.firstOrNull { it.packageName == _track.value?.packageName }
        if (platform != null && (platform.playbackState?.actions ?: 0L) and PlaybackState.ACTION_PLAY_FROM_SEARCH != 0L) {
            platform.transportControls.playFromSearch(query, Bundle())
            return true
        }
        c.setMediaItem(
            MediaItem.Builder()
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).build())
                .build()
        )
        c.prepare()
        c.play()
        return true
    }

    private fun sendCustomCommand(c: MediaController, button: CommandButton) {
        button.sessionCommand?.let { c.sendCustomCommand(it, Bundle.EMPTY) }
    }

    private fun customButtonNamed(c: MediaController, word: String) =
        c.mediaButtonPreferences.firstOrNull { it.displayName.toString().contains(word, ignoreCase = true) }

    /**
     * Switches to a media app: controls its session if active, otherwise asks it to start playing. Asked as
     * Android Auto does, through its media browser, which starts the app even when it isn't running; an app that
     * refuses us there (Spotify takes only the callers it trusts) gets the play key, which a closed app often
     * ignores when it comes from another app, but not from the system: that one goes to the last player.
     */
    fun open(packageName: String) {
        awaitingPlaybackAfterClose = false
        val settings = LauncherSettings.get(appContext)
        val wasLast = settings.recentApps.value.firstOrNull() == packageName
        settings.markRecent(packageName)
        val active = sessionManager?.let { activeSessions(it) }?.firstOrNull { it.packageName == packageName }
        if (active != null) {
            attach(active)
            return
        }
        // Its session, once it shows up, is followed and played by the controller that connects to it
        resumeAskedAt = SystemClock.elapsedRealtime()
        startThroughBrowser(packageName) { notPlayed ->
            if (notPlayed == null) return@startThroughBrowser
            EventLog.log("Now playing: $packageName $notPlayed, sending it the play key${if (wasLast) " (and the system's)" else ""}")
            for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                appContext.sendBroadcast(
                    Intent(Intent.ACTION_MEDIA_BUTTON)
                        .setPackage(packageName)
                        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY))
                )
            }
            // The system's key goes to the app that played last: only when that is surely this one
            if (wasLast) appContext.getSystemService(AudioManager::class.java)?.let { audio ->
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
            }
        }
    }

    // A player started through its media browser: the connection is held while that app is followed, as Android Auto
    // holds it. Let go after 15 s, Symfonium closed its service at the next pause and the card lost the song
    private var starter: ListenableFuture<MediaBrowser>? = null
    private var starterPackage: String? = null
    private const val STARTER_TIMEOUT_MS = 4_000L

    /**
     * Connects to [packageName]'s media browser and has it play; [done] gets null once asked, or why it could not be
     * played that way (the play key is the way left).
     */
    private fun startThroughBrowser(packageName: String, done: (String?) -> Unit) {
        releaseStarter()
        val notStarted = "not started through its media browser"
        val service = appContext.packageManager
            .queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(packageName), 0)
            .firstOrNull()?.serviceInfo ?: return done(notStarted)
        val future = MediaBrowser.Builder(appContext, SessionToken(appContext, ComponentName(service.packageName, service.name))).buildAsync()
        starter = future
        starterPackage = packageName
        var finished = false
        val giveUp = Runnable {
            if (finished) return@Runnable
            finished = true
            if (starter === future) releaseStarter()
            done(notStarted)
        }
        main.postDelayed(giveUp, STARTER_TIMEOUT_MS)
        future.addListener({
            if (finished) return@addListener
            finished = true
            main.removeCallbacks(giveUp)
            val browser = runCatching { future.get() }.getOrNull()
            if (browser == null || starter !== future) {
                if (starter === future) releaseStarter()
                done(notStarted)
                return@addListener
            }
            // A player with nothing loaded ignores play: Symfonik kept its session open but emptied after a stop, and
            // the music never came. Its last queue comes back with the play key, as for a headset's (Media3's playback
            // resumption, which Android Auto uses too). The connection is held all the same
            if (browser.currentTimeline.isEmpty) {
                releaseStarter()
                done("has nothing loaded")
                return@addListener
            }
            EventLog.log("Now playing: starting $packageName through its media browser")
            browser.prepare()
            browser.play()
            // Release the MediaBrowser binding shortly after triggering playback so Android never
            // auto-restarts Spotify via BIND_AUTO_CREATE when the user closes Spotify!
            main.postDelayed({ if (starter === future) releaseStarter() }, 1_500L)
            done(null)
        }, ContextCompat.getMainExecutor(appContext))
    }

    private fun releaseStarter() {
        starter?.let { MediaBrowser.releaseFuture(it) }
        starter = null
        starterPackage = null
    }

    private fun start() {
        val msm = appContext.getSystemService(MediaSessionManager::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent(), main)
            sessionManager = msm
            _hasAccess.value = true
            onSessionsChanged(activeSessions(msm))
        } catch (_: SecurityException) {
            _hasAccess.value = false
        }
    }

    private fun refresh() {
        val msm = sessionManager ?: return
        onSessionsChanged(activeSessions(msm))
    }

    private fun activeSessions(msm: MediaSessionManager): List<PlatformController> =
        try {
            msm.getActiveSessions(listenerComponent())
        } catch (_: SecurityException) {
            emptyList()
        }

    private fun listenerComponent() = ComponentName(appContext, MediaListenerService::class.java)

    private fun startIdlePoll() {
        if (idlePollRunning || sessionManager == null || attachedToken != null) return
        idlePollRunning = true
        main.postDelayed(idlePoll, IDLE_POLL_MS)
    }

    private fun stopIdlePoll() {
        idlePollRunning = false
        main.removeCallbacks(idlePoll)
    }

    private fun syncWatchedSpotifySessions(sessions: List<PlatformController>) {
        val current = LinkedHashMap<MediaSession.Token, PlatformController>()
        for (s in sessions) {
            if (s.packageName in SPOTIFY_PACKAGES) {
                current[s.sessionToken] = s
            }
        }
        val iter = watchedSessions.entries.iterator()
        while (iter.hasNext()) {
            val (token, ctrl) = iter.next()
            if (token !in current) {
                runCatching { ctrl.unregisterCallback(watchCallback) }
                iter.remove()
            }
        }
        for ((token, ctrl) in current) {
            if (token !in watchedSessions) {
                runCatching { ctrl.registerCallback(watchCallback, main) }
                watchedSessions[token] = ctrl
            }
        }
    }

    private fun clearWatchedSessions() {
        for (ctrl in watchedSessions.values) {
            runCatching { ctrl.unregisterCallback(watchCallback) }
        }
        watchedSessions.clear()
    }

    private fun isActiveSpotifySession(session: PlatformController): Boolean {
        val state = session.playbackState?.state ?: return false
        val isActivelyPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        if (awaitingPlaybackAfterClose && !isActivelyPlaying) return false
        val activeState = when (state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_PAUSED,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_FAST_FORWARDING,
            PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_CONNECTING,
            -> true
            else -> false
        }
        if (!activeState) return false
        if (isActivelyPlaying) {
            awaitingPlaybackAfterClose = false
            return true
        }
        // Ignore ghost/resurrected background Spotify sessions that have no track loaded
        val meta = runCatching { session.metadata }.getOrNull() ?: return false
        val title = meta.getText(PlatformMetadata.METADATA_KEY_TITLE).text()
            ?: meta.getText(PlatformMetadata.METADATA_KEY_DISPLAY_TITLE).text()
        return title != null
    }

    private fun onSessionsChanged(sessions: List<PlatformController>?) {
        val all = sessions.orEmpty()
        syncWatchedSpotifySessions(all)
        val list = all.filter { it.packageName in SPOTIFY_PACKAGES && isActiveSpotifySession(it) }
        // Spotify-only display: ignore all non-Spotify sessions and dead/stopped Spotify sessions
        val best = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull()
        if (best?.sessionToken == attachedToken) {
            if (best == null) startIdlePoll() else stopIdlePoll()
            publish()
            return
        }
        attach(best)
    }

    /** Builds a controller for [session]; the screen keeps the previous track until it is connected. */
    private fun attach(session: PlatformController?) {
        generation++
        controller?.let {
            it.removeListener(playerListener)
            it.release()
        }
        controller = null
        attachedToken = session?.sessionToken
        runCatching { followed?.unregisterCallback(systemCallback) }
        followed = session
        runCatching { session?.registerCallback(systemCallback, main) }
        // Release any MediaBrowser starter binding when detaching or switching apps so Android
        // cannot resurrect a closed Spotify process via a dangling BIND_AUTO_CREATE connection
        if (session == null) {
            if (_track.value != null) awaitingPlaybackAfterClose = true
            releaseStarter()
            resumeAskedAt = 0L
            main.removeCallbacks(clearMissingArt)
            missingArtClearPending = false
            artGeneration++
            artKey = null
            artImage = null
            accent = null
            _track.value = null
            startIdlePoll()
            return
        }
        stopIdlePoll()
        if (starterPackage != null && session.packageName != starterPackage) releaseStarter()
        val expected = generation
        val tokenFuture = SessionToken.createSessionToken(appContext, session.sessionToken)
        tokenFuture.addListener({
            if (expected != generation) return@addListener
            val token = runCatching { tokenFuture.get() }.getOrNull() ?: return@addListener
            val controllerFuture = MediaController.Builder(appContext, token).setListener(controllerListener).buildAsync()
            controllerFuture.addListener({
                val built = runCatching { controllerFuture.get() }
                    .onFailure { Log.i(TAG, "Media controller for ${session.packageName}: $it") }
                    .getOrNull()
                if (expected != generation || built == null) {
                    built?.release()
                    return@addListener
                }
                controller = built
                built.addListener(playerListener)
                val kind = if (token.type == SessionToken.TYPE_SESSION) "Media3 session" else "legacy session"
                EventLog.log("Now playing: following ${session.packageName} ($kind)")
                EventLog.log(
                    "Now playing: legacy queue ${session.queue?.size ?: "none"}, timeline ${built.currentTimeline.windowCount}, " +
                        "commands timeline=${built.isCommandAvailable(Player.COMMAND_GET_TIMELINE)} " +
                        "metadata=${built.isCommandAvailable(Player.COMMAND_GET_METADATA)} " +
                        "seekItem=${built.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM)} " +
                        "custom=${built.availableSessionCommands.commands.count { it.commandCode == SessionCommand.COMMAND_CODE_CUSTOM }} " +
                        "buttons=${built.mediaButtonPreferences.size}"
                )
                if (resumeAskedAt != 0L && SystemClock.elapsedRealtime() - resumeAskedAt < RESUME_PENDING_MS) {
                    EventLog.log("Now playing: playing, as asked while connecting")
                    if (!built.isPlaying) built.play()
                }
                resumeAskedAt = 0L
                publish()
            }, appContext.mainExecutor)
        }, appContext.mainExecutor)
    }

    private fun publish() {
        val c = controller
        if (c == null) {
            // Nothing to follow; while a controller is still connecting the previous track stays
            if (attachedToken == null) _track.value = null
            return
        }
        val packageName = c.connectedToken?.packageName ?: return
        val own = c.mediaMetadata
        val metadata = if (own.title.text() == null && own.displayTitle.text() == null) systemMetadata() ?: own else own
        val playing = c.isPlaying
        val buffering = !playing && c.playWhenReady && c.playbackState == Player.STATE_BUFFERING
        val titleText = metadata.title.text() ?: metadata.displayTitle.text()
        if (!playing && !buffering && (c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED || titleText == null)) {
            _track.value = null
            return
        }
        updateArt(metadata)
        val app = MediaApps.info(appContext, packageName)
        if (playing) LauncherSettings.get(appContext).markRecent(packageName)
        val timeline = c.currentTimeline
        val active = if (timeline.isEmpty) -1 else c.currentMediaItemIndex
        if (timeline.windowCount != loggedQueueSize) {
            loggedQueueSize = timeline.windowCount
            // The system's own copy of the queue says whether a short one is the player's choice or ours
            val system = runCatching { followed?.queue?.size }.getOrNull()
            EventLog.log("Now playing: queue of ${timeline.windowCount} items, playing #${active + 1} (system's queue ${system ?: "none"})")
        }

        val next = Track(
            packageName = packageName,
            appLabel = app?.label ?: packageName,
            appIcon = app?.icon,
            title = metadata.title.text() ?: metadata.displayTitle.text() ?: "",
            artist = metadata.artist.text() ?: metadata.albumArtist.text() ?: metadata.subtitle.text() ?: "",
            album = metadata.albumTitle.text() ?: "",
            art = artImage,
            accent = if (artImage != null) accent else null,
            durationMs = (c.duration.takeIf { it != C.TIME_UNSET } ?: metadata.durationMs ?: 0L).coerceAtLeast(0),
            positionMs = c.currentPosition.coerceAtLeast(0),
            positionUpdatedAt = SystemClock.elapsedRealtime(),
            speed = c.playbackParameters.speed.takeIf { it > 0f } ?: 1f,
            playing = playing,
            buffering = buffering,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode != Player.REPEAT_MODE_OFF,
            repeatOne = c.repeatMode == Player.REPEAT_MODE_ONE,
            playlist = c.playlistMetadata.title.text(),
            upNext = nextInQueue(timeline, active),
            queue = queueEntries(timeline, active),
            activeQueueId = active.toLong(),
            customActions = c.mediaButtonPreferences.mapNotNull { button ->
                val command = button.sessionCommand?.takeIf { it.commandCode == SessionCommand.COMMAND_CODE_CUSTOM }
                    ?: return@mapNotNull null
                val name = button.displayName.toString()
                val overflowOnly = button.slots.length() > 0 && button.slots.asList().all { it == CommandButton.SLOT_OVERFLOW }
                MediaAction(
                    command.customAction, name, actionIcon(packageName, button.iconResId),
                    PlayerButtons.rank(button.icon, name, overflowOnly),
                )
            },
            canSeek = c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
        )
        // Players report the same state over and over: an equal one keeps the old object, so the screens and
        // the car's media status don't start over for nothing
        if (!sameState(_track.value, next)) _track.value = next
        rememberArtist(next.artist)
        logMissingTitle(c, next)
        // Which buttons of its own a player offers (Spotify's filled a whole row)
        val buttons = "$packageName: " + next.customActions.joinToString { it.name }
        if (buttons != loggedButtons) {
            loggedButtons = buttons
            EventLog.log("Now playing: player buttons (${next.customActions.size}) of $buttons")
        }
    }

    /**
     * A playing track with no title showed as "Unknown title" while Android had the player's title: says once per
     * track what the controller got (the command to read it, the item's own metadata, the system's session).
     */
    private fun logMissingTitle(c: MediaController, track: Track) {
        val key = if (track.title.isEmpty() && track.playing) "${track.packageName}|${c.currentMediaItemIndex}" else null
        if (key == loggedNoTitle) return
        loggedNoTitle = key
        if (key == null) return
        val item = c.currentMediaItem
        EventLog.log(
            "Now playing: no title from ${track.packageName}: metadata command ${c.isCommandAvailable(Player.COMMAND_GET_METADATA)}, " +
                "current item command ${c.isCommandAvailable(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)}, " +
                "item ${if (item == null) "none" else "with title ${item.mediaMetadata.title != null}"}, " +
                "items ${c.mediaItemCount}"
        )
    }

    private var loggedNoTitle: String? = null

    /**
     * The song as Android's own session of the player has it, when the Media3 one has none: Symfonik's Media3
     * session dropped all its items at a pause ("Unknown title" from then on, even playing again) while
     * Android's still had the title, the artist and the cover.
     */
    private fun systemMetadata(): MediaMetadata? {
        val m = runCatching { followed?.metadata }.getOrNull() ?: return null
        val title = m.getText(PlatformMetadata.METADATA_KEY_TITLE).text()
            ?: m.getText(PlatformMetadata.METADATA_KEY_DISPLAY_TITLE).text() ?: return null
        val artist = m.getText(PlatformMetadata.METADATA_KEY_ARTIST).text()
            ?: m.getText(PlatformMetadata.METADATA_KEY_ALBUM_ARTIST).text()
        val album = m.getText(PlatformMetadata.METADATA_KEY_ALBUM).text()
        val key = "$title|$artist|$album"
        // The cover as bytes once per song: the art cache compares bytes, and this runs at every player update
        if (key != systemArtKey) {
            systemArtKey = key
            val bitmap = m.getBitmap(PlatformMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(PlatformMetadata.METADATA_KEY_ART)
            systemArt = bitmap?.let { b -> runCatching { ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }.getOrNull() }
        }
        val uri = (m.getString(PlatformMetadata.METADATA_KEY_ALBUM_ART_URI) ?: m.getString(PlatformMetadata.METADATA_KEY_ART_URI))
            ?.takeIf { it.isNotBlank() }?.let(Uri::parse)
        return MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setDurationMs(m.getLong(PlatformMetadata.METADATA_KEY_DURATION).takeIf { it > 0 })
            .apply { systemArt?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } ?: uri?.let { setArtworkUri(it) } }
            .build()
    }

    private var systemArtKey: String? = null
    private var systemArt: ByteArray? = null

    /** Android's session of the player changed song, stopped, or closed. */
    private val systemCallback = object : PlatformController.Callback() {
        override fun onMetadataChanged(metadata: PlatformMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val s = state?.state
            if (s == PlaybackState.STATE_STOPPED || s == PlaybackState.STATE_NONE || s == PlaybackState.STATE_ERROR) {
                refresh()
            } else {
                publish()
            }
        }
        override fun onSessionDestroyed() = refresh()
    }

    /** The system's session of the app followed, for the log. */
    private var followed: PlatformController? = null

    /** Equal but for the position, which only moves on as [Track.positionAt] already predicts. */
    private fun sameState(old: Track?, new: Track): Boolean {
        if (old == null) return false
        if (old != new.copy(positionMs = old.positionMs, positionUpdatedAt = old.positionUpdatedAt)) return false
        return kotlin.math.abs(old.positionAt(new.positionUpdatedAt) - new.positionMs) <= POSITION_SLACK_MS
    }

    /** A report this close to the predicted position is the same playback, not a seek. */
    private const val POSITION_SLACK_MS = 100L

    private val artists = ArrayDeque<String>()

    /** Artists heard since the app started, most recent first (the main one of each song). */
    val recentArtists: List<String> get() = artists.toList()

    private fun rememberArtist(artist: String?) {
        val main = artist?.split(ArtistSeparators)?.firstOrNull()?.trim()?.takeIf { it.length > 1 } ?: return
        if (artists.firstOrNull() == main) return
        artists.remove(main)
        artists.addFirst(main)
        while (artists.size > MAX_ARTISTS) artists.removeLast()
    }

    private val ArtistSeparators = Regex("\\s*(,|/|&|;|\\bfeat\\.?|\\bft\\.?|\\bx\\b)\\s*", RegexOption.IGNORE_CASE)
    private const val MAX_ARTISTS = 30

    private fun queueEntries(timeline: Timeline, active: Int): List<QueueEntry> {
        val window = Timeline.Window()
        val count = minOf(timeline.windowCount, MAX_QUEUE)
        return (0 until count).map { index ->
            val item = timeline.getWindow(index, window).mediaItem
            val m = item.mediaMetadata
            // Art is decoded only around the playing track; players send bytes or a URI
            val wantArt = index in active - ART_BEHIND..active + ART_AHEAD
            QueueEntry(
                id = index.toLong(),
                title = m.title.text().orEmpty(),
                subtitle = m.subtitle.text() ?: m.artist.text().orEmpty(),
                icon = if (wantArt) queueArt("${item.mediaId}|${m.artworkData?.size ?: m.artworkUri}", m.artworkData, m.artworkUri) else null,
            )
        }
    }

    /** Cached art for [key], or null while it loads in the background (then the queue is republished). */
    private fun queueArt(key: String, data: ByteArray?, uri: Uri?): ImageBitmap? {
        if (data == null && uri == null) return null
        queueArtCache.get(key)?.let { return it }
        // Players may create the art on demand: retry a failed one after a while
        val failedAt = queueArtFailed[key]
        if (failedAt != null && SystemClock.elapsedRealtime() - failedAt < ART_RETRY_MS) return null
        if (!queueArtLoading.add(key)) return null
        scope.launch {
            val art = withContext(artDispatcher) { Artwork.decode(appContext, data, uri, QUEUE_ART_PX)?.asImageBitmap() }
            queueArtLoading.remove(key)
            if (art == null) {
                queueArtFailed[key] = SystemClock.elapsedRealtime()
                return@launch
            }
            queueArtFailed.remove(key)
            queueArtCache.put(key, art)
            // Many arrive together: one republish for the batch
            main.removeCallbacks(republish)
            main.postDelayed(republish, 150)
        }
        return null
    }

    private val republish = Runnable { publish() }

    /** Custom action icons are resources of the player app. */
    private fun actionIcon(packageName: String, resId: Int): ImageBitmap? {
        if (resId == 0) return null
        val key = "$packageName:$resId"
        return actionIcons.getOrPut(key) {
            runCatching {
                val res = appContext.packageManager.getResourcesForApplication(packageName)
                ResourcesCompat.getDrawable(res, resId, null)?.toBitmap(ACTION_ICON_PX, ACTION_ICON_PX)?.asImageBitmap()
            }.getOrNull()
        }
    }

    private fun nextInQueue(timeline: Timeline, active: Int): String? {
        if (active < 0 || active + 1 >= timeline.windowCount) return null
        val next = timeline.getWindow(active + 1, Timeline.Window()).mediaItem.mediaMetadata
        // Artist then album, whatever order the player uses in its own subtitle
        val artist = next.artist.text() ?: next.albumArtist.text()
        val album = next.albumTitle.text()
        val details = if (artist != null || album != null) listOfNotNull(artist, album) else listOfNotNull(next.subtitle.text())
        return (listOfNotNull(next.title.text()) + details).joinToString(" · ").ifEmpty { null }
    }

    /**
     * Album art and accent color, computed once per artwork the player sends, off the main thread.
     * Keeps the previous cover visible while the new cover arrives or decodes so track changes
     * and skips never flash a blank album box.
     */
    private fun updateArt(metadata: MediaMetadata) {
        val data = metadata.artworkData
        val uri = metadata.artworkUri
        val key: Any? = data ?: uri
        if (key == null) {
            // Spotify often emits a brief null-artwork frame between tracks or on skip;
            // keep the current cover until the new one arrives, clearing only if none shows up.
            if (artImage != null && !missingArtClearPending) {
                missingArtClearPending = true
                main.postDelayed(clearMissingArt, MISSING_ART_CLEAR_MS)
            }
            return
        }
        if (missingArtClearPending) {
            main.removeCallbacks(clearMissingArt)
            missingArtClearPending = false
        }
        // Bytes by content: Spotify sends a new copy of the same cover with every update, and taken as a new one
        // the cover went blank and back, on the screen and in the car, several times a second
        val old = artKey
        if (key === old || (key == old) || (key is ByteArray && old is ByteArray && key.contentEquals(old))) return
        artKey = key
        val expectedGen = ++artGeneration
        scope.launch {
            val (image, color) = withContext(Dispatchers.Default) {
                val bitmap = Artwork.decode(appContext, data, uri, ART_PX)
                val accentColor = bitmap?.let { SongAccentExtractor.extractFromBitmap(it) }
                bitmap?.asImageBitmap() to accentColor
            }
            if (artGeneration != expectedGen) return@launch
            artImage = image
            accent = color
            publish()
        }
    }

    private fun CharSequence?.text(): String? = this?.toString()?.takeIf { it.isNotBlank() }
}
