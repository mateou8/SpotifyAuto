package com.simoneluconi.betterauto.ui.spotify

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.simoneluconi.betterauto.EventLog
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.R
import com.simoneluconi.betterauto.audio.ShizukuAudio
import com.simoneluconi.betterauto.car.TemperatureUnit
import com.simoneluconi.betterauto.media.KeyScrub
import com.simoneluconi.betterauto.media.NowPlaying
import com.simoneluconi.betterauto.media.Track
import com.simoneluconi.betterauto.navigation.GoogleMapsNavMonitor
import com.simoneluconi.betterauto.phone.CallBannerMonitor
import com.simoneluconi.betterauto.phone.CallBannerPhase
import com.simoneluconi.betterauto.phone.CallBannerState
import com.simoneluconi.betterauto.projection.AppDensity
import com.simoneluconi.betterauto.projection.PhoneAppDisplay
import com.simoneluconi.betterauto.settings.AppLocales
import com.simoneluconi.betterauto.settings.ClockStyle
import com.simoneluconi.betterauto.settings.HomeMapMode
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.spotify.PlaylistTracksState
import com.simoneluconi.betterauto.spotify.SpotifyAuth
import com.simoneluconi.betterauto.spotify.SpotifyPlaylist
import com.simoneluconi.betterauto.spotify.SpotifyRepository
import com.simoneluconi.betterauto.spotify.SpotifyToast
import com.simoneluconi.betterauto.spotify.SpotifyToastKind
import com.simoneluconi.betterauto.spotify.SpotifyTrack
import com.simoneluconi.betterauto.spotify.SpotifyUiState
import com.simoneluconi.betterauto.ui.CarIcon
import com.simoneluconi.betterauto.ui.CarIcons
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.LazyColumnWithBar
import com.simoneluconi.betterauto.ui.LocalFormatLocale
import com.simoneluconi.betterauto.ui.carClickable
import com.simoneluconi.betterauto.ui.formatTime
import com.simoneluconi.betterauto.ui.launcher.carZone
import com.simoneluconi.betterauto.ui.launcher.contentFocus
import com.simoneluconi.betterauto.ui.theme.Archivo
import com.simoneluconi.betterauto.ui.theme.ArchivoClock
import com.simoneluconi.betterauto.ui.theme.ArchivoTitle
import com.simoneluconi.betterauto.weather.LocalWeather
import com.simoneluconi.betterauto.weather.WeatherCondition
import com.simoneluconi.betterauto.weather.WeatherSnapshot
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Pure AMOLED full-black palette with warm mateou8/spotify-player foreground & dim tones
private val PureBlack = Color(0xFF000000)
private val TextPrimary = Color(0xFFF1EEE8)
private val TextSecondary = Color(0xFF8D8A84)
private val TextMuted = Color(0xFF6B6964)
private val ProgressTrack = Color(0xFF232323)
private val ButtonFill = Color(0xFF15171A)
private val ButtonFillActive = Color(0xFF262A30)
private val DividerSubtle = Color(0xFF1E2126)
private val DestructiveRed = Color(0xFFE5484D)
private val DestructiveBright = Color(0xFFFF6B70)
private val SpotifyGreen = Color(0xFF1DB954)

// Green highlights for Queue rows & fallback accents
private val PlayLightGreen = Color(0xFF86EFAC)
private val QueueFirstDarkGreen = Color(0xFF0E351D)
private val QueueMovedVeryLightGreen = Color(0xFFB7F7CC)
private val OnLightGreenTitle = Color(0xFF061A0D)
private val OnLightGreenSubtitle = Color(0xFF1B452A)

/** Inactivity delay before the player switches to clean Sleep/Ambient mode. */
private const val CONTROLS_AUTO_HIDE_MS = 6_000L

/** Inactivity delay before the Queue & Playlists drawer closes and returns to Sleep mode. */
private const val DRAWER_AUTO_HIDE_MS = 12_000L

/** Guard window after waking from Sleep mode so the wake touch never triggers skip/pause/drawer. */
private const val WAKE_GUARD_MS = 350L

private enum class DrawerTab { QUEUE, PLAYLISTS }

private data class MapTouchCalibration(
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val scaleX: Int = 100,
    val scaleY: Int = 100,
)

private enum class MapSlotMode { NONE, REAL_GOOGLE_MAPS, SHIZUKU_SETUP }

private enum class EdgeSwipeSide { NONE, LEFT, RIGHT }

@Stable
private class TrackSwapState {
    val artAlpha = Animatable(1f)
    val artOffsetX = Animatable(0f)
    val titleAlpha = Animatable(1f)
    val titleOffsetX = Animatable(0f)
    val artistAlpha = Animatable(1f)
    val artistOffsetX = Animatable(0f)

    suspend fun snapResting() {
        artAlpha.snapTo(1f)
        artOffsetX.snapTo(0f)
        titleAlpha.snapTo(1f)
        titleOffsetX.snapTo(0f)
        artistAlpha.snapTo(1f)
        artistOffsetX.snapTo(0f)
    }

    suspend fun snapEntry(shiftPx: Float) {
        artAlpha.snapTo(0f)
        artOffsetX.snapTo(shiftPx)
        titleAlpha.snapTo(0f)
        titleOffsetX.snapTo(shiftPx)
        artistAlpha.snapTo(0f)
        artistOffsetX.snapTo(shiftPx)
    }
}

private val TrackSwapEnterEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * Pure full-black Spotify car display with Sleep & Awake modes and slide-up Queue & Playlists drawer.
 */
@Composable
fun SpotifyCarScreen(settings: LauncherSettings, modifier: Modifier = Modifier) {
    val context = LocalContext.current

    DisposableEffect(context) {
        ShizukuAudio.init(context)
        SpotifyAuth.ensureProfileLoaded(context)
        SpotifyRepository.acquire(context)
        LocalWeather.acquire(context)
        onDispose {
            PhoneAppDisplay.detach()
            SpotifyRepository.release()
            LocalWeather.release()
        }
    }

    val rawTrack by NowPlaying.track.collectAsStateWithLifecycle()
    val latestRawTrack by rememberUpdatedState(rawTrack)
    val trackKey = rawTrack?.let { "${it.title}|${it.artist}|${it.album}" }
    var shownTrackKey by remember { mutableStateOf<String?>(trackKey) }
    var displayedTrack by remember { mutableStateOf(rawTrack) }

    // Track-change slide animation modeled on index.html `swapTrack()`:
    // State lives in a @Stable TrackSwapState whose Animatables are read ONLY inside
    // Modifier.graphicsLayer { ... } so the slide runs on the GPU render layer with
    // zero Compose recompositions per frame!
    val trackSwapState = remember { TrackSwapState() }
    val swapDensity = LocalDensity.current

    if (rawTrack == null) {
        if (displayedTrack != null) displayedTrack = null
        if (shownTrackKey != null) shownTrackKey = null
    } else if (trackKey == shownTrackKey) {
        // Same song: sync live progress, play/pause, buffering, and decoded art immediately
        displayedTrack = rawTrack
    }

    LaunchedEffect(trackKey) {
        if (trackKey == null) {
            trackSwapState.snapResting()
            return@LaunchedEffect
        }
        val prevKey = shownTrackKey
        if (prevKey == null) {
            shownTrackKey = trackKey
            displayedTrack = latestRawTrack
            trackSwapState.snapResting()
            return@LaunchedEffect
        }
        if (prevKey == trackKey) return@LaunchedEffect

        val dir = if (SystemClock.elapsedRealtime() - NowPlaying.lastPreviousAtMs < 3_000L) -1f else 1f
        val shiftPx = with(swapDensity) { 44.dp.toPx() } * dir
        val oldArt = displayedTrack?.art
        val oldAlbum = displayedTrack?.album.orEmpty()
        val oldArtist = displayedTrack?.artist.orEmpty()
        val newAlbum = latestRawTrack?.album.orEmpty()
        val newArtist = latestRawTrack?.artist.orEmpty()
        val likelySameCover = oldAlbum.isNotBlank() &&
            oldAlbum.equals(newAlbum, ignoreCase = true) &&
            oldArtist.equals(newArtist, ignoreCase = true)

        // Wait BEFORE starting the slide animation until Spotify finishes delivering & decoding
        // the new song's cover art (exits immediately the moment the new bitmap is ready)
        val preWaitCapMs = if (likelySameCover) 400L else 950L
        var preWaitedMs = 0L
        while (preWaitedMs < preWaitCapMs && latestRawTrack?.art === oldArt) {
            delay(16L)
            preWaitedMs += 16L
        }

        // Phase 1: smooth exit slide left (or right on Previous) over 220 ms
        coroutineScope {
            val outSpec = tween<Float>(220, easing = FastOutLinearInEasing)
            launch { trackSwapState.artAlpha.animateTo(0f, outSpec) }
            launch { trackSwapState.artOffsetX.animateTo(-shiftPx, outSpec) }
            launch { trackSwapState.titleAlpha.animateTo(0f, outSpec) }
            launch { trackSwapState.titleOffsetX.animateTo(-shiftPx, outSpec) }
            launch { trackSwapState.artistAlpha.animateTo(0f, outSpec) }
            launch { trackSwapState.artistOffsetX.animateTo(-shiftPx, outSpec) }
        }

        // Final short grace wait if the new cover was right on the edge of finishing
        var postWaitedMs = 0L
        while (postWaitedMs < 200L && latestRawTrack?.art === oldArt) {
            delay(16L)
            postWaitedMs += 16L
        }

        // Snap to entry edge (+shiftPx, invisible), swap in new track, and let Compose commit
        // layout & upload the 1024px cover texture on 1 clean hidden frame before starting the glide!
        trackSwapState.snapEntry(shiftPx)
        shownTrackKey = trackKey
        displayedTrack = latestRawTrack
        withFrameNanos { }

        // Phase 2: silky staggered glide-in (0 ms art, 65 ms title, 130 ms artist), 440 ms expo-out
        coroutineScope {
            val inSpec = tween<Float>(440, easing = TrackSwapEnterEasing)
            launch { trackSwapState.artAlpha.animateTo(1f, inSpec) }
            launch { trackSwapState.artOffsetX.animateTo(0f, inSpec) }
            launch {
                delay(65L)
                trackSwapState.titleAlpha.animateTo(1f, inSpec)
            }
            launch {
                delay(65L)
                trackSwapState.titleOffsetX.animateTo(0f, inSpec)
            }
            launch {
                delay(130L)
                trackSwapState.artistAlpha.animateTo(1f, inSpec)
            }
            launch {
                delay(130L)
                trackSwapState.artistOffsetX.animateTo(0f, inSpec)
            }
        }
    }

    val track = displayedTrack
    val hasAccess by NowPlaying.hasAccess.collectAsStateWithLifecycle()
    val spotify by SpotifyRepository.state.collectAsStateWithLifecycle()
    val auth by SpotifyAuth.state.collectAsStateWithLifecycle()
    val userAvatar by produceState<ImageBitmap?>(null, auth.userImageUrl) {
        value = SpotifyAuth.loadAvatarBitmap(auth.userImageUrl)
    }
    var showConnectGreeting by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(3_000L)
        showConnectGreeting = false
    }
    val greetingUserName = auth.userName?.takeIf { auth.signedIn && it.isNotBlank() }
    val showStartupGreeting = showConnectGreeting && greetingUserName != null
    val weather by LocalWeather.snapshot.collectAsStateWithLifecycle()
    val clockStyle by settings.clockStyle.collectAsStateWithLifecycle()
    val tempUnit by settings.temperatureUnit.collectAsStateWithLifecycle()
    val showHomeNextPlaying by settings.showHomeNextPlaying.collectAsStateWithLifecycle()
    val showHomeCity by settings.showHomeCity.collectAsStateWithLifecycle()
    val showHomeClock by settings.showHomeClock.collectAsStateWithLifecycle()
    val showHomeProgressBar by settings.showHomeProgressBar.collectAsStateWithLifecycle()
    val showHomeTitle by settings.showHomeTitle.collectAsStateWithLifecycle()
    val showHomeArtists by settings.showHomeArtists.collectAsStateWithLifecycle()
    val showCallOverlay by settings.showCallOverlay.collectAsStateWithLifecycle()
    val homeArtRoundCorners by settings.homeArtRoundCorners.collectAsStateWithLifecycle()
    val playlistsTileView by settings.playlistsTileView.collectAsStateWithLifecycle()
    val artCorner = if (homeArtRoundCorners) 26.dp else 0.dp
    val mapsEnabled by settings.mapsEnabled.collectAsStateWithLifecycle()
    val carBgColorArgb by settings.carBgColor.collectAsStateWithLifecycle()
    val nextPlayingBgArgb by settings.nextPlayingBgColor.collectAsStateWithLifecycle()
    val nextPlayingTextArgb by settings.nextPlayingTextColor.collectAsStateWithLifecycle()

    // Exact mateou8/spotify-player dynamic accent color (pre-computed off-thread in NowPlaying.updateArt
    // so track swaps never block the UI thread with bitmap scaling)
    val rawSongAccent = track?.accent ?: SongAccentExtractor.DEFAULT_ACCENT
    val songAccent by animateColorAsState(rawSongAccent, tween(800), label = "songAccent")
    val carBgTarget = if (carBgColorArgb == LauncherSettings.COLOR_AUTO_SONG) {
        if (track != null) SongAccentExtractor.ambientBackgroundFrom(rawSongAccent) else PureBlack
    } else {
        Color(carBgColorArgb)
    }
    val carBgColor by animateColorAsState(carBgTarget, tween(800), label = "carBgColor")
    val nextPlayingBgColor = if (nextPlayingBgArgb == LauncherSettings.COLOR_AUTO_SONG) {
        SongAccentExtractor.darkSurfaceFrom(songAccent)
    } else {
        Color(nextPlayingBgArgb)
    }
    val nextPlayingTextColor = if (nextPlayingTextArgb == LauncherSettings.COLOR_AUTO_SONG) {
        songAccent
    } else {
        Color(nextPlayingTextArgb)
    }
    val homeMapMode by settings.homeMapMode.collectAsStateWithLifecycle()
    val mapAppPackage by settings.mapAppPackage.collectAsStateWithLifecycle()
    val mapTouchOffsetX by settings.mapTouchOffsetX.collectAsStateWithLifecycle()
    val mapTouchOffsetY by settings.mapTouchOffsetY.collectAsStateWithLifecycle()
    val mapTouchScaleX by settings.mapTouchScaleX.collectAsStateWithLifecycle()
    val mapTouchScaleY by settings.mapTouchScaleY.collectAsStateWithLifecycle()
    val mapTouchCalibration = remember(mapTouchOffsetX, mapTouchOffsetY, mapTouchScaleX, mapTouchScaleY) {
        MapTouchCalibration(mapTouchOffsetX, mapTouchOffsetY, mapTouchScaleX, mapTouchScaleY)
    }
    val activeCall by CallBannerMonitor.activeCall.collectAsStateWithLifecycle()
    val mapsTurn by GoogleMapsNavMonitor.turn.collectAsStateWithLifecycle()
    val shizukuChanges by ShizukuAudio.changes.collectAsStateWithLifecycle()
    val shizukuState = remember(shizukuChanges) { ShizukuAudio.state(context) }
    val shizukuReady = remember(shizukuChanges) { PhoneAppDisplay.supported(context) }

    var mapsOpen by remember { mutableStateOf(false) }
    var mapsFullscreen by remember { mutableStateOf(false) }

    val autoMapWanted = mapsEnabled && when (homeMapMode) {
        HomeMapMode.OFF -> false
        HomeMapMode.WHEN_NAVIGATING -> mapsTurn != null
        HomeMapMode.ALWAYS -> true
    }
    LaunchedEffect(mapsEnabled) {
        if (!mapsEnabled) {
            mapsOpen = false
            mapsFullscreen = false
            PhoneAppDisplay.detach()
        }
    }
    val mapSlotMode = when {
        !mapsEnabled || (!mapsOpen && !autoMapWanted) -> MapSlotMode.NONE
        shizukuReady -> MapSlotMode.REAL_GOOGLE_MAPS
        else -> MapSlotMode.SHIZUKU_SETUP
    }
    LaunchedEffect(mapSlotMode) {
        if (mapSlotMode != MapSlotMode.REAL_GOOGLE_MAPS) {
            mapsFullscreen = false
            PhoneAppDisplay.detach()
        }
    }
    val showLiveMap = mapSlotMode != MapSlotMode.NONE
    val separateScaling by settings.separateScaling.collectAsStateWithLifecycle()
    val maxAlbumCover by settings.maxAlbumCover.collectAsStateWithLifecycle()
    val digitalVibrance by settings.digitalVibrance.collectAsStateWithLifecycle()
    val carBrightness by settings.carBrightness.collectAsStateWithLifecycle()
    val colorEffect = remember(digitalVibrance, carBrightness) {
        val neutralVibrance = digitalVibrance == LauncherSettings.DEFAULT_DIGITAL_VIBRANCE
        val neutralBrightness = carBrightness == LauncherSettings.DEFAULT_CAR_BRIGHTNESS
        if ((neutralVibrance && neutralBrightness) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            null
        } else {
            val matrix = ColorMatrix()
            if (!neutralVibrance) {
                matrix.setSaturation(digitalVibrance / 100f)
            }
            if (!neutralBrightness) {
                val b = carBrightness / 100f
                matrix.postConcat(ColorMatrix().apply { setScale(b, b, b, 1f) })
            }
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix)).asComposeRenderEffect()
        }
    }
    val homeScalePercent by settings.homeScalePercent.collectAsStateWithLifecycle()
    val drawerScalePercent by settings.drawerScalePercent.collectAsStateWithLifecycle()
    val effectiveDrawerScalePercent = if (separateScaling) drawerScalePercent else homeScalePercent
    val baseDensity = LocalDensity.current

    var drawerOpen by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(DrawerTab.QUEUE) }
    var callMinimized by remember { mutableStateOf(false) }
    LaunchedEffect(activeCall?.key, activeCall?.phase) {
        callMinimized = false
    }
    val blurBackground = showCallOverlay && activeCall?.phase == CallBannerPhase.ACTIVE && !callMinimized
    val bgBlur by animateDpAsState(if (blurBackground) 18.dp else 0.dp, tween(240), label = "callBgBlur")

    // 6-second auto-sleep state on the fullscreen player & 12-second auto-hide on the drawer
    // Start in clean Sleep / Standby clock mode so startup with nothing playing shows just the big clock + city/temp
    var awake by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var drawerInteractionTick by remember { mutableIntStateOf(0) }
    var wakeGuardUntilMs by remember { mutableLongStateOf(0L) }

    fun wakeUp() {
        interactionTick++
        if (!awake) {
            awake = true
            wakeGuardUntilMs = SystemClock.uptimeMillis() + WAKE_GUARD_MS
        }
    }

    fun guardAction(action: () -> Unit) {
        if (!awake || SystemClock.uptimeMillis() < wakeGuardUntilMs) {
            wakeUp()
            return
        }
        interactionTick++
        action()
    }

    // Switch to clean Sleep / Standby clock mode after 6 seconds without touching the screen
    LaunchedEffect(awake, interactionTick, drawerOpen) {
        if (drawerOpen) return@LaunchedEffect
        if (awake) {
            delay(CONTROLS_AUTO_HIDE_MS)
            awake = false
        }
    }

    // Auto-hide Queue & Playlists drawer after 12 seconds of inactivity, going straight into Sleep mode
    LaunchedEffect(drawerOpen, drawerInteractionTick) {
        if (!drawerOpen) return@LaunchedEffect
        delay(DRAWER_AUTO_HIDE_MS)
        SpotifyRepository.closePlaylist()
        drawerOpen = false
        if (track != null) awake = false
    }

    val locale = LocalFormatLocale.current
    val fahrenheit = remember(tempUnit, locale) {
        when (tempUnit) {
            TemperatureUnit.FAHRENHEIT -> true
            TemperatureUnit.CELSIUS -> false
            TemperatureUnit.AUTO -> locale.country in setOf("US", "LR", "MM")
        }
    }

    val nowTime by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            val millisIntoMinute = System.currentTimeMillis() % 60_000L
            delay((60_000L - millisIntoMinute).coerceAtLeast(500L))
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .then(if (colorEffect != null) Modifier.graphicsLayer { renderEffect = colorEffect } else Modifier)
            .background(carBgColor)
            .onKeyEvent { event ->
                if (drawerOpen && event.type == KeyEventType.KeyDown) {
                    drawerInteractionTick++
                }
                if (!awake && !drawerOpen && event.type == KeyEventType.KeyDown) {
                    if (event.key != Key.MediaPlayPause && event.key != Key.MediaPlay &&
                        event.key != Key.MediaPause && event.key != Key.MediaNext && event.key != Key.MediaPrevious
                    ) {
                        wakeUp()
                        return@onKeyEvent true
                    }
                }
                if (event.key == Key.Back && event.type == KeyEventType.KeyUp) {
                    when {
                        mapsFullscreen -> {
                            mapsFullscreen = false
                            true
                        }
                        spotify.openPlaylist != null -> {
                            SpotifyRepository.closePlaylist()
                            true
                        }
                        drawerOpen -> {
                            drawerOpen = false
                            wakeUp()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        // Main player + drawer layer (blurs cleanly behind an active call popup)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (bgBlur > 0.dp) Modifier.blur(bgBlur) else Modifier),
        ) {
            // Fullscreen player with passive activity observer while awake (uses its own independent scale)
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density * (homeScalePercent / 100f), fontScale = 1f),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(drawerOpen) {
                            if (drawerOpen) return@pointerInput
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (awake) {
                                    interactionTick++
                                }
                            }
                        },
                ) {
                    FullscreenPlayerRoot(
                        now = nowTime,
                        clockStyle = clockStyle,
                        weather = weather,
                        fahrenheit = fahrenheit,
                        track = track,
                        swapState = trackSwapState,
                        hasAccess = hasAccess,
                        spotify = spotify,
                        awake = awake,
                        showNextPlaying = showHomeNextPlaying,
                        showCity = showHomeCity,
                        showClock = showHomeClock,
                        showProgressBar = showHomeProgressBar,
                        showTitle = showHomeTitle,
                        showArtists = showHomeArtists,
                        showLiveMap = showLiveMap,
                        mapsEnabled = mapsEnabled,
                        maxAlbumCover = maxAlbumCover,
                        artCorner = artCorner,
                        songAccent = songAccent,
                        nextPlayingBgColor = nextPlayingBgColor,
                        nextPlayingTextColor = nextPlayingTextColor,
                        mapSlotMode = if (mapsFullscreen) MapSlotMode.NONE else mapSlotMode,
                        mapsOpen = mapsOpen,
                        mapAppPackage = mapAppPackage,
                        mapTouchCalibration = mapTouchCalibration,
                        shizukuState = shizukuState,
                        onToggleMaps = {
                            guardAction {
                                if (mapsOpen) {
                                    mapsOpen = false
                                    mapsFullscreen = false
                                } else {
                                    mapsOpen = true
                                }
                            }
                        },
                        onHoldMaps = {
                            guardAction {
                                mapsOpen = true
                                if (shizukuReady) {
                                    drawerOpen = false
                                    mapsFullscreen = true
                                }
                            }
                        },
                        onCloseMaps = {
                            mapsOpen = false
                            mapsFullscreen = false
                        },
                        onWake = ::wakeUp,
                        onGuardAction = ::guardAction,
                        onOpenDrawer = { tab ->
                            guardAction {
                                activeTab = tab
                                drawerOpen = true
                                drawerInteractionTick++
                                if (spotify.signedIn) {
                                    if (tab == DrawerTab.PLAYLISTS) {
                                        if (spotify.playlists.isEmpty() && !spotify.playlistsLoading) {
                                            SpotifyRepository.refreshPlaylists()
                                        }
                                    } else {
                                        SpotifyRepository.refreshQueueIfStale()
                                    }
                                }
                            }
                        },
                        onRefreshWeather = { LocalWeather.forceRefresh(context) },
                        modifier = Modifier.fillMaxSize().carZone(),
                    )

                    // Accidental-skip wake shield: when map isn't interactive on the left, shield the whole screen;
                    // when the live map is visible on the left, FullscreenPlayerRoot shields only the player controls
                    // so you can pan & tap Center on the map anytime even during Sleep mode!
                    if (!awake && !drawerOpen && !showLiveMap) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        wakeUp()
                                        do {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                        } while (event.changes.any { it.pressed })
                                    }
                                },
                        )
                    }
                }
            }

            // Slide-up Queue & Playlists drawer on pure #000000 black (uses its own independent scale)
            AnimatedVisibility(
                visible = drawerOpen && !mapsFullscreen,
                enter = slideInVertically(tween(240)) { it } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp),
            ) {
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density * (effectiveDrawerScalePercent / 100f), fontScale = 1f),
                ) {
                    QueuePlaylistsDrawer(
                        now = nowTime,
                        clockStyle = clockStyle,
                        weather = weather,
                        fahrenheit = fahrenheit,
                        spotify = spotify,
                        track = track,
                        activeTab = activeTab,
                        playlistsTileView = playlistsTileView,
                        carBgColor = carBgColor,
                        onActivity = { drawerInteractionTick++ },
                        onSelectTab = { tab ->
                            drawerInteractionTick++
                            activeTab = tab
                            if (tab == DrawerTab.PLAYLISTS && spotify.signedIn && spotify.playlists.isEmpty() && !spotify.playlistsLoading) {
                                SpotifyRepository.refreshPlaylists()
                            }
                        },
                        onRefreshWeather = {
                            drawerInteractionTick++
                            LocalWeather.forceRefresh(context)
                        },
                        onPlaylistPlay = {
                            // ONLY Play playlist jumps straight to Sleep mode
                            SpotifyRepository.closePlaylist()
                            drawerOpen = false
                            awake = false
                        },
                        onClose = {
                            SpotifyRepository.closePlaylist()
                            drawerOpen = false
                            wakeUp()
                        },
                    )
                }
            }
        }

        // Fullscreen mirrored map app via Shizuku (swipe right from left edge to leave fullscreen; calls & toasts still appear above)
        if (mapsEnabled && mapsFullscreen && mapSlotMode == MapSlotMode.REAL_GOOGLE_MAPS) {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (bgBlur > 0.dp) Modifier.blur(bgBlur) else Modifier)
                    .background(carBgColor),
            ) {
                RealGoogleMapsBox(
                    mapAppPackage = mapAppPackage,
                    touchCalibration = mapTouchCalibration,
                    fullscreen = true,
                    onExitFullscreen = { mapsFullscreen = false },
                    onClose = {
                        mapsFullscreen = false
                        mapsOpen = false
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Clean top pop-up toast (added to queue with # place, now playing playlist, or status alerts)
        TopStatusPopup(
            toast = spotify.toast,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 22.dp),
        )

        // Centered rounded card 3-second connect greeting (matching hello-mateo.html):
        // hides everything else on pure black for 3 seconds even if Spotify is playing,
        // then the card smoothly slides out to the RIGHT while the backdrop fades away.
        AnimatedVisibility(
            visible = showStartupGreeting,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(420)),
            modifier = Modifier.fillMaxSize(),
        ) {
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density * (homeScalePercent / 100f), fontScale = 1f),
            ) {
                BoxWithConstraints(
                    Modifier
                        .fillMaxSize()
                        .background(PureBlack)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val cardW = (maxWidth * 0.78f).coerceIn(360.dp, 820.dp)
                    val cardH = (maxHeight * 0.84f).coerceIn(280.dp, 600.dp)
                    ConnectGreetingSplash(
                        userName = greetingUserName.orEmpty(),
                        avatar = userAvatar,
                        modifier = Modifier
                            .animateEnterExit(
                                enter = fadeIn(tween(220)),
                                exit = slideOutHorizontally(tween(460, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(360)),
                            )
                            .size(cardW, cardH),
                    )
                }
            }
        }

        // Passive info-only incoming / active call overlay (Phone, Messenger, WhatsApp, Telegram, Discord…)
        if (showCallOverlay) {
            CallInfoOverlay(
                call = activeCall,
                minimized = callMinimized,
                onMinimizedChange = { callMinimized = it },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Pre-Android 12 brightness dimming fallback (Android 12+ uses GPU RenderEffect above)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && carBrightness < 100) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(PureBlack.copy(alpha = (1f - carBrightness / 100f).coerceIn(0f, 0.75f))),
            )
        }
    }
}

private data class CallVisualTheme(
    val cardBg: Color,
    val badgeBg: Color,
    val accent: Color,
    val avatarBg: Color,
)

private fun callThemeFor(call: CallBannerState): CallVisualTheme = if (call.isMessenger) {
    // Messenger: clean light blue palette
    CallVisualTheme(
        cardBg = Color(0xFF0C2233),
        badgeBg = Color(0xFF153B56),
        accent = Color(0xFF7DD3FC),
        avatarBg = Color(0xFF14354D),
    )
} else {
    // Phone calls & others: clean dark gray palette
    CallVisualTheme(
        cardBg = Color(0xFF1C1E22),
        badgeBg = Color(0xFF2B2E35),
        accent = Color(0xFFD1D5DB),
        avatarBg = Color(0xFF2B2E35),
    )
}

@Composable
private fun CallInfoOverlay(
    call: CallBannerState?,
    minimized: Boolean,
    onMinimizedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (call == null) return

    val theme = remember(call.packageName, call.appLabel) { callThemeFor(call) }
    val transition = rememberInfiniteTransition(label = "callPulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_500, easing = LinearEasing), RepeatMode.Reverse),
        label = "callRingPulse",
    )
    val ripple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_100, easing = LinearEasing), RepeatMode.Restart),
        label = "callSonarRipple",
    )
    val ringWave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart),
        label = "callRingWave",
    )

    // Live ticking duration counter ONLY while call is ACTIVE (never before pickup!)
    val elapsedMs by produceState(initialValue = 0L, key1 = call.key, key2 = call.phase, key3 = call.startedAtElapsedMs) {
        if (call.phase != CallBannerPhase.ACTIVE) {
            value = 0L
            return@produceState
        }
        while (true) {
            value = (SystemClock.elapsedRealtime() - call.startedAtElapsedMs).coerceAtLeast(0L)
            delay(500L)
        }
    }

    val sourceTag = if (call.isDialer) null else call.appLabel.uppercase()

    when {
        call.phase == CallBannerPhase.RINGING -> {
            // Fancy animated INCOMING popup (sonar ripple rings + jingling phone icon + live ringing wave bars; NO timer!)
            val ringTilt = if (ringWave < 0.55f) {
                sin(ringWave / 0.55f * 6f * PI.toFloat()) * 16f
            } else {
                0f
            }
            Box(modifier.padding(horizontal = 44.dp, vertical = 28.dp), contentAlignment = Alignment.TopCenter) {
                val shape = RoundedCornerShape(38.dp)
                val borderAlpha = 0.50f + 0.45f * pulse
                Row(
                    Modifier
                        .widthIn(min = 680.dp, max = 1080.dp)
                        .clip(shape)
                        .background(theme.cardBg, shape)
                        .border(3.dp, theme.accent.copy(alpha = borderAlpha), shape)
                        .padding(horizontal = 42.dp, vertical = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    CallAvatarCircle(
                        avatar = call.avatar,
                        callerName = call.callerName,
                        size = 136.dp,
                        pulse = pulse,
                        ripple = ripple,
                        ringing = true,
                        ringWidth = 22.dp,
                        accent = theme.accent,
                        avatarBg = theme.avatarBg,
                    )
                    Column(
                        Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CarIcon(
                                CarIcons.Phone,
                                theme.accent,
                                Modifier.size(30.dp).graphicsLayer { rotationZ = ringTilt },
                            )
                            val header = if (sourceTag != null) "INCOMING CALL · $sourceTag" else "INCOMING CALL"
                            CarLabel(header, 26.sp, theme.accent, weight = FontWeight.ExtraBold, maxLines = 1)
                        }
                        CarLabel(call.callerName, 48.sp, TextPrimary, weight = FontWeight.ExtraBold, maxLines = 1, shrinkToFit = true)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            RingingWaveBars(
                                phase = ringWave,
                                color = theme.accent,
                                modifier = Modifier.width(54.dp).height(28.dp),
                            )
                            CarLabel("Pick up on your phone", 25.sp, TextSecondary, weight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }

        minimized -> {
            // Compact live top pill if the driver tucked away the call box
            Box(modifier, contentAlignment = Alignment.TopCenter) {
                val shape = RoundedCornerShape(50)
                Row(
                    Modifier
                        .padding(top = 24.dp)
                        .carClickable(shape, "Expand call overlay") { onMinimizedChange(false) }
                        .background(theme.cardBg, shape)
                        .border(2.dp, theme.accent.copy(alpha = 0.70f), shape)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(theme.accent.copy(alpha = 0.55f + 0.45f * pulse), CircleShape),
                    )
                    CarLabel(call.callerName, 24.sp, TextPrimary, weight = FontWeight.ExtraBold, maxLines = 1)
                    CarLabel("·", 24.sp, TextMuted, weight = FontWeight.Bold)
                    CarLabel(
                        CallBannerMonitor.formatCallDuration(elapsedMs),
                        24.sp,
                        theme.accent,
                        weight = FontWeight.ExtraBold,
                        tabularNumbers = true,
                    )
                }
            }
        }

        else -> {
            // Compact floating ON CALL box with 100px margin from every edge over the blurred home page
            Box(
                modifier
                    .background(PureBlack.copy(alpha = 0.48f))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                        }
                    }
                    .padding(horizontal = 52.dp, vertical = 34.dp),
                contentAlignment = Alignment.Center,
            ) {
                val cardShape = RoundedCornerShape(36.dp)
                BoxWithConstraints(
                    Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxSize()
                        .clip(cardShape)
                        .background(theme.cardBg, cardShape)
                        .border(2.5.dp, theme.accent.copy(alpha = 0.45f + 0.25f * pulse), cardShape)
                        .padding(horizontal = 36.dp, vertical = 26.dp),
                ) {
                    val cardW = maxWidth
                    val cardH = maxHeight
                    val landscapeCard = cardW >= cardH * 1.15f

                    if (landscapeCard) {
                        // Wide car screen: large circular profile photo on the left strictly bounded by cardH
                        // so neither the photo nor its animated ring can ever clip at the top or bottom
                        val ringW = 12.dp
                        val maxAvatarByHeight = (cardH - ringW * 2 - 8.dp).coerceAtLeast(64.dp)
                        val avatarSize = minOf(maxAvatarByHeight, cardW * 0.40f, 340.dp)

                        Row(
                            Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(40.dp),
                        ) {
                            CallAvatarCircle(
                                avatar = call.avatar,
                                callerName = call.callerName,
                                size = avatarSize,
                                pulse = pulse,
                                ringWidth = ringW,
                                accent = theme.accent,
                                avatarBg = theme.avatarBg,
                            )

                            Column(
                                Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        Modifier
                                            .background(theme.badgeBg, RoundedCornerShape(50))
                                            .padding(horizontal = 22.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .size(13.dp)
                                                .background(theme.accent.copy(alpha = 0.50f + 0.50f * pulse), CircleShape),
                                        )
                                        val badge = if (sourceTag != null) "ON CALL · $sourceTag" else "ON CALL"
                                        CarLabel(badge, 22.sp, theme.accent, weight = FontWeight.ExtraBold, maxLines = 1)
                                    }

                                    Row(
                                        Modifier
                                            .carClickable(RoundedCornerShape(50), "Minimize call") { onMinimizedChange(true) }
                                            .background(theme.badgeBg, RoundedCornerShape(50))
                                            .height(68.dp)
                                            .padding(horizontal = 32.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        CarIcon(CarIcons.Down, TextPrimary, Modifier.size(30.dp))
                                        CarLabel("Hide", 30.sp, TextPrimary, weight = FontWeight.ExtraBold)
                                    }
                                }

                                Column(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                                ) {
                                    CarLabel(
                                        call.callerName,
                                        if (cardH < 360.dp) 48.sp else 60.sp,
                                        TextPrimary,
                                        weight = FontWeight.ExtraBold,
                                        maxLines = 2,
                                        lineHeight = 1.1.em,
                                        shrinkToFit = true,
                                    )
                                    CarLabel(
                                        CallBannerMonitor.formatCallDuration(elapsedMs),
                                        if (cardH < 360.dp) 40.sp else 50.sp,
                                        theme.accent,
                                        weight = FontWeight.ExtraBold,
                                        tabularNumbers = true,
                                    )
                                }

                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    } else {
                        // Portrait fallback
                        val ringW = 12.dp
                        val avatarSize = minOf(cardW * 0.62f, cardH * 0.44f, 280.dp).coerceAtLeast(140.dp)
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    Modifier
                                        .background(theme.badgeBg, RoundedCornerShape(50))
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .background(theme.accent.copy(alpha = 0.50f + 0.50f * pulse), CircleShape),
                                    )
                                    val badge = if (sourceTag != null) "ON CALL · $sourceTag" else "ON CALL"
                                    CarLabel(badge, 20.sp, theme.accent, weight = FontWeight.ExtraBold, maxLines = 1)
                                }
                                Row(
                                    Modifier
                                        .carClickable(RoundedCornerShape(50), "Minimize call") { onMinimizedChange(true) }
                                        .background(theme.badgeBg, RoundedCornerShape(50))
                                        .height(62.dp)
                                        .padding(horizontal = 28.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CarIcon(CarIcons.Down, TextPrimary, Modifier.size(28.dp))
                                    CarLabel("Hide", 28.sp, TextPrimary, weight = FontWeight.ExtraBold)
                                }
                            }
                            Column(
                                Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CallAvatarCircle(
                                    avatar = call.avatar,
                                    callerName = call.callerName,
                                    size = avatarSize,
                                    pulse = pulse,
                                    ringWidth = ringW,
                                    accent = theme.accent,
                                    avatarBg = theme.avatarBg,
                                )
                                CarLabel(
                                    call.callerName,
                                    50.sp,
                                    TextPrimary,
                                    weight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    shrinkToFit = true,
                                )
                                CarLabel(
                                    CallBannerMonitor.formatCallDuration(elapsedMs),
                                    42.sp,
                                    theme.accent,
                                    weight = FontWeight.ExtraBold,
                                    tabularNumbers = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Smooth animated sound-wave bars shown while an incoming call is ringing (instead of a timer). */
@Composable
private fun RingingWaveBars(phase: Float, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val barCount = 5
        val gap = size.width * 0.10f
        val barW = (size.width - gap * (barCount - 1)) / barCount
        val centerY = size.height * 0.5f
        for (i in 0 until barCount) {
            val wave = (sin((phase * 2f * PI.toFloat()) - i * 0.75f) + 1f) * 0.5f
            val h = size.height * (0.28f + 0.72f * wave)
            val x = i * (barW + gap)
            drawRoundRect(
                color = color.copy(alpha = 0.50f + 0.50f * wave),
                topLeft = Offset(x, centerY - h * 0.5f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f),
            )
        }
    }
}

@Composable
private fun CallAvatarCircle(
    avatar: ImageBitmap?,
    callerName: String,
    size: Dp,
    pulse: Float,
    ringWidth: Dp,
    accent: Color,
    avatarBg: Color,
    ripple: Float = 0f,
    ringing: Boolean = false,
) {
    val outerSize = size + ringWidth * 2
    Box(Modifier.size(outerSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val maxR = this.size.minDimension * 0.5f
            val innerR = size.toPx() * 0.5f
            if (ringing) {
                // Three staggered expanding sonar ripple rings while ringing
                for (i in 0 until 3) {
                    val t = (ripple + i / 3f) % 1f
                    val radius = innerR + (maxR - innerR) * t
                    val alpha = (1f - t) * (1f - t) * 0.75f
                    drawCircle(
                        color = accent.copy(alpha = alpha),
                        radius = radius,
                        style = Stroke(width = (3.5f - t * 2f).coerceAtLeast(1.2f).dp.toPx()),
                    )
                }
            } else {
                val ring1 = innerR + (maxR - innerR) * (0.45f + 0.55f * pulse)
                val ring2 = innerR + (maxR - innerR) * (0.20f + 0.35f * pulse)
                drawCircle(accent.copy(alpha = 0.10f + 0.10f * (1f - pulse)), radius = ring1)
                drawCircle(accent.copy(alpha = 0.22f + 0.12f * pulse), radius = ring2)
            }
        }
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(avatarBg)
                .border(3.dp, accent.copy(alpha = 0.85f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (avatar != null) {
                Image(
                    bitmap = avatar,
                    contentDescription = callerName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                CarLabel(
                    CallBannerMonitor.initialsFor(callerName),
                    (size.value * 0.36f).sp,
                    accent,
                    weight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
private fun TopStatusPopup(toast: SpotifyToast?, modifier: Modifier = Modifier) {
    var displayed by remember { mutableStateOf<SpotifyToast?>(null) }
    if (toast != null) displayed = toast

    AnimatedVisibility(
        visible = toast != null,
        enter = slideInVertically(tween(220)) { -it } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
        modifier = modifier.padding(top = 6.dp),
    ) {
        val item = displayed ?: return@AnimatedVisibility
        val isAccent = item.kind == SpotifyToastKind.ADDED_TO_QUEUE || item.kind == SpotifyToastKind.PLAYING_PLAYLIST
        val bg = if (isAccent) QueueFirstDarkGreen else ButtonFillActive
        val borderColor = if (isAccent) PlayLightGreen.copy(alpha = 0.65f) else TextMuted.copy(alpha = 0.45f)
        val shape = RoundedCornerShape(50)

        Row(
            Modifier
                .padding(horizontal = 24.dp)
                .clip(shape)
                .background(bg, shape)
                .border(2.dp, borderColor, shape)
                .padding(horizontal = 26.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (item.kind) {
                SpotifyToastKind.ADDED_TO_QUEUE -> {
                    val place = item.queuePlace
                    if (place != null) {
                        Box(
                            Modifier
                                .background(PlayLightGreen, RoundedCornerShape(50))
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CarLabel("#$place", 24.sp, PureBlack, weight = FontWeight.ExtraBold, tabularNumbers = true)
                        }
                    }
                    CarLabel(
                        item.subtitle ?: "Added to queue",
                        24.sp,
                        PlayLightGreen,
                        weight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    CarLabel("·", 24.sp, TextMuted, weight = FontWeight.Bold)
                    CarLabel(
                        item.title,
                        26.sp,
                        TextPrimary,
                        Modifier.weight(1f, fill = false),
                        weight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
                SpotifyToastKind.PLAYING_PLAYLIST -> {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(PlayLightGreen, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CarIcon(CarIcons.Play, PureBlack, Modifier.size(22.dp))
                    }
                    CarLabel(
                        item.subtitle ?: "Now playing playlist",
                        24.sp,
                        PlayLightGreen,
                        weight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    CarLabel("·", 24.sp, TextMuted, weight = FontWeight.Bold)
                    CarLabel(
                        item.title,
                        26.sp,
                        TextPrimary,
                        Modifier.weight(1f, fill = false),
                        weight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
                SpotifyToastKind.INFO -> {
                    CarLabel(
                        item.title,
                        24.sp,
                        TextPrimary,
                        Modifier.weight(1f, fill = false),
                        weight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FullscreenPlayerRoot(
    now: LocalDateTime,
    clockStyle: ClockStyle,
    weather: WeatherSnapshot?,
    fahrenheit: Boolean,
    track: Track?,
    swapState: TrackSwapState,
    hasAccess: Boolean,
    spotify: SpotifyUiState,
    awake: Boolean,
    showNextPlaying: Boolean,
    showCity: Boolean,
    showClock: Boolean,
    showProgressBar: Boolean,
    showTitle: Boolean,
    showArtists: Boolean,
    showLiveMap: Boolean,
    mapsEnabled: Boolean,
    maxAlbumCover: Boolean,
    artCorner: Dp,
    songAccent: Color,
    nextPlayingBgColor: Color,
    nextPlayingTextColor: Color,
    mapSlotMode: MapSlotMode,
    mapsOpen: Boolean,
    mapAppPackage: String,
    mapTouchCalibration: MapTouchCalibration,
    shizukuState: ShizukuAudio.State,
    onToggleMaps: () -> Unit,
    onHoldMaps: () -> Unit,
    onCloseMaps: () -> Unit,
    onWake: () -> Unit,
    onGuardAction: (() -> Unit) -> Unit,
    onOpenDrawer: (DrawerTab) -> Unit,
    onRefreshWeather: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showTopInfo = showCity || showClock
    BoxWithConstraints(modifier) {
        if (track == null) {
            IdleStandbyClockView(
                now = now,
                clockStyle = clockStyle,
                weather = weather,
                fahrenheit = fahrenheit,
                hasAccess = hasAccess,
                awake = awake,
                showLiveMap = showLiveMap,
                mapsEnabled = mapsEnabled,
                maxAlbumCover = maxAlbumCover,
                artCorner = artCorner,
                mapSlotMode = mapSlotMode,
                mapsOpen = mapsOpen,
                mapAppPackage = mapAppPackage,
                mapTouchCalibration = mapTouchCalibration,
                shizukuState = shizukuState,
                onToggleMaps = onToggleMaps,
                onHoldMaps = onHoldMaps,
                onCloseMaps = onCloseMaps,
                onWake = onWake,
                onOpenPlaylists = { onOpenDrawer(DrawerTab.PLAYLISTS) },
                onRefreshWeather = onRefreshWeather,
                modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp),
            )
            return@BoxWithConstraints
        }

        val w = maxWidth
        val h = maxHeight
        val wide = w / h >= 1.2f
        val hasArtistText = showArtists && track.artist.isNotBlank()
        val hasTitleOrArtist = showTitle || hasArtistText
        val edgePxDp = with(LocalDensity.current) { 20f.toDp() }

        if (wide) {
            val contentH = if (maxAlbumCover) (h - edgePxDp * 2) else (h - 44.dp)
            val artSize = if (maxAlbumCover) {
                minOf(contentH, (w - edgePxDp - 30.dp) * 0.58f).coerceAtLeast(220.dp)
            } else {
                minOf(contentH * 0.96f, (w - 60.dp) * 0.50f, 660.dp).coerceAtLeast(220.dp)
            }
            val playSize = ((h - 44.dp) * 0.25f).coerceIn(114.dp, 154.dp)
            val skipSize = (playSize * 0.80f).coerceIn(92.dp, 124.dp)

            Row(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (maxAlbumCover) Modifier.padding(start = edgePxDp, top = edgePxDp, bottom = edgePxDp, end = 30.dp)
                        else Modifier.padding(horizontal = 30.dp, vertical = 22.dp),
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (maxAlbumCover) 36.dp else 46.dp),
            ) {
                AlbumPictureOrLiveMap(
                    track = track,
                    swapState = swapState,
                    size = artSize,
                    corner = artCorner,
                    mapSlotMode = mapSlotMode,
                    mapAppPackage = mapAppPackage,
                    mapTouchCalibration = mapTouchCalibration,
                    shizukuState = shizukuState,
                    onCloseMaps = onCloseMaps,
                )

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (maxAlbumCover) Modifier.padding(vertical = (22.dp - edgePxDp).coerceAtLeast(0.dp)) else Modifier),
                ) {
                    AnimatedContent(
                        targetState = awake,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                        modifier = Modifier.fillMaxSize(),
                        label = "playerMode",
                    ) { isAwake ->
                    if (isAwake) {
                        Column(
                            Modifier.fillMaxSize().padding(top = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (hasTitleOrArtist) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (showTitle) {
                                        // Condensed Archivo ExtraBold (wdth=78, line-height 1.02) matching mateou8/spotify-player
                                        CarLabel(
                                            track.title.ifBlank { stringResource(R.string.music_unknown_title) },
                                            if (h < 480.dp) 44.sp else 54.sp,
                                            TextPrimary,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = swapState.titleAlpha.value
                                                translationX = swapState.titleOffsetX.value
                                            },
                                            weight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            lineHeight = 1.02.em,
                                            shrinkToFit = true,
                                            fontFamily = ArchivoTitle,
                                            letterSpacing = (-0.01).em,
                                        )
                                    }
                                    if (hasArtistText) {
                                        CarLabel(
                                            track.artist,
                                            if (h < 480.dp) 26.sp else 30.sp,
                                            TextSecondary,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = swapState.artistAlpha.value
                                                translationX = swapState.artistOffsetX.value
                                            },
                                            weight = FontWeight.Normal,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }

                            Column(
                                Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                            ) {
                                if (showProgressBar) {
                                    MinimalProgressBar(
                                        track = track,
                                        interactive = true,
                                        showKnob = true,
                                        accentColor = songAccent,
                                        onGuardAction = onGuardAction,
                                    )
                                }
                                BigTransportRow(
                                    track = track,
                                    playSize = playSize,
                                    skipSize = skipSize,
                                    playAccent = songAccent,
                                    onGuardAction = onGuardAction,
                                )
                            }

                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                if (mapsEnabled) {
                                    MapsToggleButton(
                                        active = mapsOpen || mapSlotMode == MapSlotMode.REAL_GOOGLE_MAPS,
                                        accentColor = songAccent,
                                        onTap = onToggleMaps,
                                        onHold = onHoldMaps,
                                    )
                                }
                                Box(Modifier.weight(1f)) {
                                    QueueShowerButton(onOpen = { onOpenDrawer(DrawerTab.QUEUE) })
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (showTopInfo) {
                                TopRightInfoRow(
                                    now = now,
                                    clockStyle = clockStyle,
                                    weather = weather,
                                    fahrenheit = fahrenheit,
                                    leading = null,
                                    showCity = showCity,
                                    showClock = showClock,
                                    onRefreshWeather = onRefreshWeather,
                                )
                            }

                            // Center block: tighter spacing between title, author, and progress slider
                            Column(
                                Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            ) {
                                if (hasTitleOrArtist) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (showTitle) {
                                            CarLabel(
                                                track.title.ifBlank { stringResource(R.string.music_unknown_title) },
                                                if (h < 480.dp) 50.sp else 62.sp,
                                                TextPrimary,
                                                modifier = Modifier.graphicsLayer {
                                                    alpha = swapState.titleAlpha.value
                                                    translationX = swapState.titleOffsetX.value
                                                },
                                                weight = FontWeight.ExtraBold,
                                                maxLines = 2,
                                                lineHeight = 1.02.em,
                                                fontFamily = ArchivoTitle,
                                                letterSpacing = (-0.01).em,
                                            )
                                        }
                                        if (hasArtistText) {
                                            CarLabel(
                                                track.artist,
                                                if (h < 480.dp) 30.sp else 35.sp,
                                                TextSecondary,
                                                modifier = Modifier.graphicsLayer {
                                                    alpha = swapState.artistAlpha.value
                                                    translationX = swapState.artistOffsetX.value
                                                },
                                                weight = FontWeight.Normal,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                if (showProgressBar) {
                                    MinimalProgressBar(
                                        track = track,
                                        interactive = false,
                                        showKnob = false,
                                        accentColor = songAccent,
                                        onGuardAction = onGuardAction,
                                    )
                                }
                            }

                            if (showNextPlaying) {
                                ProminentNextPlaying(
                                    spotifyUpNext = spotify.upNext,
                                    fallbackUpNext = track.upNext,
                                    bgColor = nextPlayingBgColor,
                                    textColor = nextPlayingTextColor,
                                )
                            }
                        }
                    }
                }
                // Wake shield over the right column when live map is shown so the map stays pannable & recenterable in Sleep mode
                if (!awake && showLiveMap) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    onWake()
                                    do {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { it.consume() }
                                    } while (event.changes.any { it.pressed })
                                }
                            },
                    )
                }
                }
            }
        } else {
            val artSize = if (maxAlbumCover) {
                minOf(w - edgePxDp * 2, (h - edgePxDp * 2) * 0.58f).coerceAtLeast(200.dp)
            } else {
                minOf((w - 60.dp) * 0.84f, (h - 44.dp) * 0.50f, 520.dp).coerceAtLeast(190.dp)
            }
            val playSize = ((h - 44.dp) * 0.15f).coerceIn(112.dp, 150.dp)
            val skipSize = (playSize * 0.80f).coerceIn(92.dp, 120.dp)

            AnimatedContent(
                targetState = awake,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (maxAlbumCover) Modifier.padding(edgePxDp)
                        else Modifier.padding(horizontal = 30.dp, vertical = 22.dp),
                    ),
                label = "portraitMode",
            ) { isAwake ->
                if (isAwake) {
                    Column(
                        Modifier.fillMaxSize().padding(top = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (hasTitleOrArtist) {
                            Column(
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (showTitle) {
                                    CarLabel(
                                        track.title.ifBlank { stringResource(R.string.music_unknown_title) },
                                        46.sp, TextPrimary,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = swapState.titleAlpha.value
                                            translationX = swapState.titleOffsetX.value
                                        },
                                        weight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 1.02.em,
                                        textAlign = TextAlign.Center, fontFamily = ArchivoTitle, letterSpacing = (-0.01).em,
                                    )
                                }
                                if (hasArtistText) {
                                    CarLabel(
                                        track.artist, 28.sp, TextSecondary,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = swapState.artistAlpha.value
                                            translationX = swapState.artistOffsetX.value
                                        },
                                        weight = FontWeight.Normal, maxLines = 1,
                                    )
                                }
                            }
                        }
                        AlbumPictureOrLiveMap(
                            track = track,
                            swapState = swapState,
                            size = artSize * 0.85f,
                            corner = artCorner,
                            mapSlotMode = mapSlotMode,
                            mapAppPackage = mapAppPackage,
                            mapTouchCalibration = mapTouchCalibration,
                            shizukuState = shizukuState,
                            onCloseMaps = onCloseMaps,
                        )
                        if (showProgressBar) {
                            MinimalProgressBar(track, interactive = true, showKnob = true, accentColor = songAccent, onGuardAction = onGuardAction)
                        }
                        BigTransportRow(track, playSize = playSize, skipSize = skipSize, playAccent = songAccent, onGuardAction = onGuardAction)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (mapsEnabled) {
                                MapsToggleButton(
                                    active = mapsOpen || mapSlotMode == MapSlotMode.REAL_GOOGLE_MAPS,
                                    accentColor = songAccent,
                                    onTap = onToggleMaps,
                                    onHold = onHoldMaps,
                                )
                            }
                            Box(Modifier.weight(1f)) {
                                QueueShowerButton(onOpen = { onOpenDrawer(DrawerTab.QUEUE) })
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (showTopInfo) {
                            TopRightInfoRow(
                                now = now,
                                clockStyle = clockStyle,
                                weather = weather,
                                fahrenheit = fahrenheit,
                                leading = null,
                                showCity = showCity,
                                showClock = showClock,
                                onRefreshWeather = onRefreshWeather,
                            )
                        }
                        Column(
                            Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AlbumPictureOrLiveMap(
                                track = track,
                                swapState = swapState,
                                size = artSize,
                                corner = artCorner,
                                mapSlotMode = mapSlotMode,
                                mapAppPackage = mapAppPackage,
                                mapTouchCalibration = mapTouchCalibration,
                                shizukuState = shizukuState,
                                onCloseMaps = onCloseMaps,
                            )
                            if (hasTitleOrArtist) {
                                Column(
                                    Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (showTitle) {
                                        CarLabel(
                                            track.title.ifBlank { stringResource(R.string.music_unknown_title) },
                                            50.sp, TextPrimary,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = swapState.titleAlpha.value
                                                translationX = swapState.titleOffsetX.value
                                            },
                                            weight = FontWeight.ExtraBold, maxLines = 2, lineHeight = 1.02.em,
                                            textAlign = TextAlign.Center, fontFamily = ArchivoTitle, letterSpacing = (-0.01).em,
                                        )
                                    }
                                    if (hasArtistText) {
                                        CarLabel(
                                            track.artist, 31.sp, TextSecondary,
                                            modifier = Modifier.graphicsLayer {
                                                alpha = swapState.artistAlpha.value
                                                translationX = swapState.artistOffsetX.value
                                            },
                                            weight = FontWeight.Normal, maxLines = 1,
                                        )
                                    }
                                }
                            }
                            if (showProgressBar) {
                                MinimalProgressBar(track, interactive = false, showKnob = false, accentColor = songAccent, onGuardAction = onGuardAction)
                            }
                        }
                        if (showNextPlaying) {
                            ProminentNextPlaying(
                                spotifyUpNext = spotify.upNext,
                                fallbackUpNext = track.upNext,
                                bgColor = nextPlayingBgColor,
                                textColor = nextPlayingTextColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapsToggleButton(
    active: Boolean,
    accentColor: Color = PlayLightGreen,
    onTap: () -> Unit,
    onHold: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val latestTap by rememberUpdatedState(onTap)
    val latestHold by rememberUpdatedState(onHold)
    Row(
        Modifier
            .clip(shape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { latestTap() },
                    onLongPress = { latestHold() },
                )
            }
            .background(if (active) SongAccentExtractor.darkSurfaceFrom(accentColor) else ButtonFill, shape)
            .then(if (active) Modifier.border(2.dp, accentColor.copy(alpha = 0.7f), shape) else Modifier)
            .height(108.dp)
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CarIcon(CarIcons.Map, if (active) accentColor else TextPrimary, Modifier.size(36.dp))
        CarLabel("Maps", 26.sp, if (active) accentColor else TextPrimary, weight = FontWeight.ExtraBold)
    }
}

@Composable
private fun QueueShowerButton(onOpen: () -> Unit) {
    var swipeTotal by remember { mutableIntStateOf(0) }
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { swipeTotal = 0 },
                    onVerticalDrag = { _, dragAmount ->
                        swipeTotal += dragAmount.toInt()
                        if (swipeTotal < -36) {
                            swipeTotal = 0
                            onOpen()
                        }
                    },
                )
            }
            .carClickable(shape, "Open queue and playlists", onClick = onOpen)
            .background(ButtonFill, shape)
            .height(108.dp),
        contentAlignment = Alignment.Center,
    ) {
        CarIcon(CarIcons.Up, TextPrimary, Modifier.size(50.dp))
    }
}

@Composable
private fun ProminentNextPlaying(
    spotifyUpNext: SpotifyTrack?,
    fallbackUpNext: String?,
    bgColor: Color = QueueFirstDarkGreen,
    textColor: Color = PlayLightGreen,
) {
    val title: String
    val artist: String
    when {
        spotifyUpNext != null -> {
            title = spotifyUpNext.title
            artist = spotifyUpNext.artist
        }
        !fallbackUpNext.isNullOrBlank() -> {
            title = fallbackUpNext
            artist = ""
        }
        else -> {
            Spacer(Modifier.height(54.dp))
            return
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bgColor)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CarIcon(CarIcons.UpNext, textColor, Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            CarLabel("NEXT PLAYING", 14.sp, textColor.copy(alpha = 0.85f), weight = FontWeight.ExtraBold)
            AnimatedContent(
                targetState = title to artist,
                transitionSpec = {
                    fadeIn(tween(400, delayMillis = 250)) togetherWith fadeOut(tween(160))
                },
                label = "upNextFade",
            ) { (shownTitle, shownArtist) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CarLabel(shownTitle, 24.sp, textColor, weight = FontWeight.ExtraBold, maxLines = 1)
                    if (shownArtist.isNotBlank()) {
                        CarLabel("· $shownArtist", 21.sp, textColor.copy(alpha = 0.72f), weight = FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopRightInfoRow(
    now: LocalDateTime,
    clockStyle: ClockStyle,
    weather: WeatherSnapshot?,
    fahrenheit: Boolean,
    leading: (@Composable () -> Unit)?,
    showCity: Boolean = true,
    showClock: Boolean = true,
    onRefreshWeather: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalFormatLocale.current
    val timeText = remember(now, clockStyle, locale) { formatClock(context, now, clockStyle, locale) }
    val showWeatherBlock = showCity && weather != null

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        if (leading != null) {
            leading()
        }
        Spacer(Modifier.weight(1f))

        if (showWeatherBlock) {
            Row(
                Modifier
                    .carClickable(RoundedCornerShape(16.dp), "Weather") { onRefreshWeather() }
                    .padding(vertical = 4.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AnimatedWeatherIcon(
                    condition = weather.condition,
                    isDay = weather.isDay,
                    modifier = Modifier.size(46.dp),
                )
                CarLabel(
                    weather.formattedTemp(fahrenheit),
                    34.sp,
                    TextPrimary,
                    weight = FontWeight.ExtraBold,
                    tabularNumbers = true,
                )
                if (weather.city.isNotBlank()) {
                    CarLabel(
                        weather.city,
                        38.sp,
                        TextPrimary,
                        weight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
            }
            if (showClock) {
                Spacer(Modifier.width(14.dp))
                Box(Modifier.width(1.dp).height(38.dp).background(DividerSubtle))
                Spacer(Modifier.width(16.dp))
            }
        }

        if (showClock) {
            CarLabel(
                timeText,
                48.sp,
                TextPrimary,
                weight = FontWeight.Bold,
                tabularNumbers = true,
                fontFamily = ArchivoClock,
            )
        }
    }
}

@Composable
private fun QueuePlaylistsDrawer(
    now: LocalDateTime,
    clockStyle: ClockStyle,
    weather: WeatherSnapshot?,
    fahrenheit: Boolean,
    spotify: SpotifyUiState,
    track: Track?,
    activeTab: DrawerTab,
    playlistsTileView: Boolean,
    carBgColor: Color,
    onActivity: () -> Unit,
    onSelectTab: (DrawerTab) -> Unit,
    onRefreshWeather: () -> Unit,
    onPlaylistPlay: () -> Unit,
    onClose: () -> Unit,
) {
    var swipeDownTotal by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val edgeStartPx = with(density) { 48.dp.toPx() }
    val edgeTriggerPx = with(density) { 128.dp.toPx() }
    val edgeReleasePx = with(density) { 56.dp.toPx() }
    val edgeSlopPx = with(density) { 16.dp.toPx() }
    val pillHalfPx = with(density) { 32.dp.toPx() }
    var backSwipeProgress by remember { mutableFloatStateOf(0f) }
    var backSwipeY by remember { mutableFloatStateOf(0f) }
    var drawerHeightPx by remember { mutableIntStateOf(0) }
    val latestOnBack by rememberUpdatedState<() -> Unit> {
        onActivity()
        if (activeTab == DrawerTab.PLAYLISTS && spotify.openPlaylist != null) {
            SpotifyRepository.closePlaylist()
        } else {
            onClose()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { drawerHeightPx = it.height }
            .pointerInput(Unit) {
                var tracking = false
                var committed = false
                var pointerId = -1L
                var startX = 0f
                var startY = 0f
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val boxW = size.width
                        for (change in event.changes) {
                            val cid = change.id.value
                            val px = change.position.x
                            val py = change.position.y
                            if (!tracking && change.pressed && !change.previousPressed && px >= boxW - edgeStartPx) {
                                tracking = true
                                committed = false
                                pointerId = cid
                                startX = px
                                startY = py
                                backSwipeY = py
                                continue
                            }
                            if (tracking && cid == pointerId) {
                                val dxLeft = startX - px
                                val dy = py - startY
                                backSwipeY = py
                                if (!change.pressed) {
                                    val shouldTrigger = committed && dxLeft >= edgeReleasePx && dxLeft > abs(dy) * 1.15f
                                    if (committed) change.consume()
                                    tracking = false
                                    committed = false
                                    backSwipeProgress = 0f
                                    if (shouldTrigger) latestOnBack()
                                    continue
                                }
                                if (!committed) {
                                    if (dxLeft >= edgeSlopPx && dxLeft > abs(dy) * 1.25f) {
                                        committed = true
                                        backSwipeProgress = (dxLeft / edgeReleasePx).coerceIn(0.08f, 1.4f)
                                        change.consume()
                                    } else if (abs(dy) > edgeSlopPx || dxLeft < -edgeSlopPx) {
                                        tracking = false
                                        backSwipeProgress = 0f
                                    }
                                } else {
                                    if (dxLeft >= edgeTriggerPx && dxLeft > abs(dy) * 1.25f) {
                                        tracking = false
                                        committed = false
                                        backSwipeProgress = 0f
                                        change.consume()
                                        latestOnBack()
                                    } else {
                                        backSwipeProgress = (dxLeft / edgeReleasePx).coerceIn(0f, 1.4f)
                                        change.consume()
                                    }
                                }
                            } else if (tracking && change.pressed && !change.previousPressed) {
                                tracking = false
                                committed = false
                                backSwipeProgress = 0f
                            }
                        }
                    }
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(carBgColor),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { swipeDownTotal = 0 },
                            onVerticalDrag = { _, dragAmount ->
                                swipeDownTotal += dragAmount.toInt()
                                if (swipeDownTotal > 48) {
                                    swipeDownTotal = 0
                                    onClose()
                                }
                            },
                        )
                    },
            ) {
                TopRightInfoRow(
                    now = now,
                    clockStyle = clockStyle,
                    weather = weather,
                    fahrenheit = fahrenheit,
                    leading = {
                        val shape = RoundedCornerShape(50)
                        Row(
                            Modifier
                                .carClickable(shape, "Return to player", onClick = onClose)
                                .background(ButtonFillActive, shape)
                                .height(80.dp)
                                .padding(horizontal = 36.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            CarIcon(CarIcons.Down, TextPrimary, Modifier.size(36.dp))
                            CarLabel("Player", 30.sp, TextPrimary, weight = FontWeight.ExtraBold)
                        }
                    },
                    onRefreshWeather = onRefreshWeather,
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BigTabButton(
                    label = "Queue",
                    selected = activeTab == DrawerTab.QUEUE,
                    modifier = Modifier.weight(1f),
                ) { onSelectTab(DrawerTab.QUEUE) }

                BigTabButton(
                    label = "Playlists",
                    selected = activeTab == DrawerTab.PLAYLISTS,
                    modifier = Modifier.weight(1f),
                ) { onSelectTab(DrawerTab.PLAYLISTS) }

                if (spotify.signedIn) {
                    Box(
                        Modifier
                            .carClickable(CircleShape, "Refresh") {
                                onActivity()
                                if (activeTab == DrawerTab.QUEUE) SpotifyRepository.refreshQueue(force = true)
                                else SpotifyRepository.refreshPlaylists()
                            }
                            .background(ButtonFill, CircleShape)
                            .size(88.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CarIcon(CarIcons.Refresh, TextPrimary, Modifier.size(42.dp))
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth().carZone()) {
                when (activeTab) {
                    DrawerTab.QUEUE -> QueueListArea(spotify, track, onActivity)
                    DrawerTab.PLAYLISTS -> PlaylistsArea(spotify, playlistsTileView, onActivity, onPlaylistPlay)
                }
            }
        }

        if (backSwipeProgress > 0.08f) {
            val ready = backSwipeProgress >= 1f
            val visual = backSwipeProgress.coerceAtMost(1.2f)
            val clampedY = if (drawerHeightPx > 0) {
                (backSwipeY - pillHalfPx).coerceIn(pillHalfPx, (drawerHeightPx - pillHalfPx * 3f).coerceAtLeast(pillHalfPx))
            } else {
                0f
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = (-visual * 42.dp.toPx()).roundToInt(), y = clampedY.roundToInt()) }
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (ready) QueueFirstDarkGreen else Color(0xCC141920), CircleShape)
                    .border(2.5.dp, if (ready) PlayLightGreen else TextPrimary.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Back, if (ready) PlayLightGreen else TextPrimary, Modifier.size(30.dp))
            }
        }
    }
}

/**
 * Full-screen 3-second connect greeting modeled on `hello-mateo.html`:
 * - Dynamic gradient & drifting blurred orbs extracted from the user's Spotify profile photo
 *   paired with an analogous similar hue.
 * - Circular profile photo inside a continuously spinning conic-gradient halo ring + inner dark border.
 * - Stacked "Hello," / "<username>!" typography with staggered rise-in entrance animation.
 */
@Composable
private fun ConnectGreetingSplash(
    userName: String,
    avatar: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val rawPalette = remember(avatar) { SongAccentExtractor.greetingPaletteFrom(avatar) }
    val bgTop by animateColorAsState(rawPalette.bgTop, tween(350), label = "greetBgTop")
    val bgMid by animateColorAsState(rawPalette.bgMid, tween(350), label = "greetBgMid")
    val radialGlow by animateColorAsState(rawPalette.radialGlow, tween(350), label = "greetGlow")
    val orbPrimary by animateColorAsState(rawPalette.orbPrimary, tween(350), label = "greetOrb1")
    val orbSimilar by animateColorAsState(rawPalette.orbSimilar, tween(350), label = "greetOrb2")
    val ringBright by animateColorAsState(rawPalette.ringBright, tween(350), label = "greetRingBright")
    val ringDark by animateColorAsState(rawPalette.ringDark, tween(350), label = "greetRingDark")
    val ringPastel by animateColorAsState(rawPalette.ringPastel, tween(350), label = "greetRingPastel")
    val ringAnalogous by animateColorAsState(rawPalette.ringAnalogous, tween(350), label = "greetRingSimilar")

    val infinite = rememberInfiniteTransition(label = "greetMotion")
    val ringAngleState = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8_000, easing = LinearEasing), RepeatMode.Restart),
        label = "greetRingSpin",
    )
    val drift1State = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9_000, easing = EaseInOut), RepeatMode.Reverse),
        label = "greetDrift1",
    )
    val drift2State = infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(9_000, easing = EaseInOut), RepeatMode.Reverse),
        label = "greetDrift2",
    )

    val ringRise = remember { Animatable(0f) }
    val textRise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        ringRise.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(200L)
        textRise.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
    }

    val cardShape = RoundedCornerShape(32.dp)
    BoxWithConstraints(
        modifier
            .clip(cardShape)
            .border(1.dp, Color(0x1FFFFFFF), cardShape),
        contentAlignment = Alignment.Center,
    ) {
        // Layered ambient background: vertical profile gradient + top radial glow + 2 drifting soft orbs
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val maxDim = maxOf(w, h)

            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to bgTop,
                    0.55f to bgMid,
                    1.0f to rawPalette.bgBottom,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to radialGlow,
                    1.0f to Color.Transparent,
                    center = Offset(w * 0.50f, h * 0.30f),
                    radius = maxDim * 0.55f,
                ),
            )

            // Orb 1: top-left primary profile color, drifting smoothly
            val d1 = drift1State.value
            val orb1R = maxDim * 0.46f * (1f + 0.15f * d1)
            val orb1Center = Offset(
                x = w * 0.12f + w * 0.11f * d1,
                y = h * 0.08f + h * 0.09f * d1,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to orbPrimary,
                    0.50f to orbPrimary.copy(alpha = orbPrimary.alpha * 0.48f),
                    1.0f to Color.Transparent,
                    center = orb1Center,
                    radius = orb1R,
                ),
                radius = orb1R,
                center = orb1Center,
            )

            // Orb 2: bottom-right similar/analogous hue, drifting out of phase
            val d2 = drift2State.value
            val orb2R = maxDim * 0.48f * (1f + 0.15f * d2)
            val orb2Center = Offset(
                x = w * 0.88f - w * 0.11f * d2,
                y = h * 0.94f - h * 0.09f * d2,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to orbSimilar,
                    0.50f to orbSimilar.copy(alpha = orbSimilar.alpha * 0.48f),
                    1.0f to Color.Transparent,
                    center = orb2Center,
                    radius = orb2R,
                ),
                radius = orb2R,
                center = orb2Center,
            )
        }

        val compact = maxHeight < 500.dp || maxWidth < 720.dp
        val avatarSize = (maxHeight * 0.44f).coerceIn(148.dp, 268.dp)
        val ringPad = 6.dp
        val innerBorder = 6.dp
        val outerRingSize = avatarSize + (ringPad + innerBorder) * 2
        val riseShiftPx = with(LocalDensity.current) { 18.dp.toPx() }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 22.dp else 32.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Circular profile picture with spinning conic gradient ring + dark inner ring & drop glow
            Box(
                Modifier
                    .graphicsLayer {
                        alpha = ringRise.value
                        translationY = (1f - ringRise.value) * riseShiftPx
                    }
                    .size(outerRingSize),
                contentAlignment = Alignment.Center,
            ) {
                // Soft dark drop shadow behind the avatar ring
                Canvas(Modifier.size(outerRingSize + 48.dp)) {
                    val shadowCenter = Offset(size.width * 0.5f, size.height * 0.56f)
                    val shadowR = size.minDimension * 0.5f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.45f to Color(0xAA000000),
                            1.0f to Color.Transparent,
                            center = shadowCenter,
                            radius = shadowR,
                        ),
                        radius = shadowR,
                        center = shadowCenter,
                    )
                }

                // Spinning conic-gradient outer halo ring
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                ) {
                    rotate(ringAngleState.value) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                0.00f to ringBright,
                                0.25f to ringDark,
                                0.50f to ringPastel,
                                0.75f to ringAnalogous,
                                1.00f to ringBright,
                            ),
                        )
                    }
                }

                // Inner dark ring separator + circular Spotify profile photo (scaled 1.04 like .pic img)
                Box(
                    Modifier
                        .size(avatarSize + innerBorder * 2)
                        .clip(CircleShape)
                        .background(bgMid, CircleShape)
                        .padding(innerBorder)
                        .clip(CircleShape)
                        .background(bgTop, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatar != null) {
                        Image(
                            bitmap = avatar,
                            contentDescription = userName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.04f
                                    scaleY = 1.04f
                                },
                        )
                    } else {
                        CarLabel(
                            userName.trim().take(1).uppercase(),
                            (avatarSize.value * 0.38f).sp,
                            Color.White,
                            weight = FontWeight.Black,
                            fontFamily = Archivo,
                        )
                    }
                }
            }

            // Stacked "Hello," / "<username>!" matching hello-mateo.html h1 + span
            Column(
                Modifier
                    .graphicsLayer {
                        alpha = textRise.value
                        translationY = (1f - textRise.value) * riseShiftPx
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CarLabel(
                    "Hello,",
                    if (compact) 24.sp else 30.sp,
                    Color.White.copy(alpha = 0.70f),
                    weight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    fontFamily = Archivo,
                )
                CarLabel(
                    "$userName!",
                    if (compact) 64.sp else 88.sp,
                    Color.White,
                    weight = FontWeight.Black,
                    maxLines = 1,
                    lineHeight = 1.0.em,
                    textAlign = TextAlign.Center,
                    shrinkToFit = true,
                    fontFamily = Archivo,
                    letterSpacing = (-0.04).em,
                    shadow = Shadow(
                        color = Color(0x88000000),
                        offset = Offset(0f, 8f),
                        blurRadius = 30f,
                    ),
                )
            }
        }
    }
}

/**
 * Startup / idle standby screen when nothing is playing:
 * Pure black with a huge centered digital clock and small city + animated weather + temperature underneath.
 * Tapping wakes quick Spotify / Playlists buttons at the bottom for 6 seconds.
 */
@Composable
private fun IdleStandbyClockView(
    now: LocalDateTime,
    clockStyle: ClockStyle,
    weather: WeatherSnapshot?,
    fahrenheit: Boolean,
    hasAccess: Boolean,
    awake: Boolean,
    showLiveMap: Boolean,
    mapsEnabled: Boolean,
    maxAlbumCover: Boolean,
    artCorner: Dp,
    mapSlotMode: MapSlotMode,
    mapsOpen: Boolean,
    mapAppPackage: String,
    mapTouchCalibration: MapTouchCalibration,
    shizukuState: ShizukuAudio.State,
    onToggleMaps: () -> Unit,
    onHoldMaps: () -> Unit,
    onCloseMaps: () -> Unit,
    onWake: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onRefreshWeather: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalFormatLocale.current
    val timeText = remember(now, clockStyle, locale) { formatClock(context, now, clockStyle, locale) }

    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val wide = w / h >= 1.2f
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(36.dp, Alignment.CenterHorizontally),
            ) {
                if (mapSlotMode != MapSlotMode.NONE && wide) {
                    val cardSize = minOf(h * 0.90f, w * 0.48f, 580.dp).coerceAtLeast(220.dp)
                    when (mapSlotMode) {
                        MapSlotMode.REAL_GOOGLE_MAPS -> RealGoogleMapsBox(
                            mapAppPackage = mapAppPackage,
                            touchCalibration = mapTouchCalibration,
                            fullscreen = false,
                            corner = artCorner,
                            onExitFullscreen = {},
                            onClose = onCloseMaps,
                            modifier = Modifier.size(cardSize),
                        )
                        MapSlotMode.SHIZUKU_SETUP -> ShizukuSetupPromptBox(
                            size = cardSize,
                            corner = artCorner,
                            shizukuState = shizukuState,
                            onClose = onCloseMaps,
                        )
                        MapSlotMode.NONE -> Unit
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CarLabel(
                            timeText,
                            if (showLiveMap) 144.sp else if (h < 480.dp) 160.sp else 224.sp,
                            TextPrimary,
                            weight = FontWeight.Bold,
                            tabularNumbers = true,
                            maxLines = 1,
                            shrinkToFit = true,
                            fontFamily = ArchivoClock,
                        )

                        if (weather != null) {
                            Row(
                                Modifier
                                    .carClickable(RoundedCornerShape(16.dp), "Weather", onClick = onRefreshWeather)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AnimatedWeatherIcon(
                                    condition = weather.condition,
                                    isDay = weather.isDay,
                                    modifier = Modifier.size(36.dp),
                                )
                                if (weather.city.isNotBlank()) {
                                    CarLabel(
                                        weather.city,
                                        30.sp,
                                        TextSecondary,
                                        weight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    CarLabel("·", 28.sp, TextMuted, weight = FontWeight.Bold)
                                }
                                CarLabel(
                                    weather.formattedTemp(fahrenheit),
                                    30.sp,
                                    TextPrimary,
                                    weight = FontWeight.ExtraBold,
                                    tabularNumbers = true,
                                )
                            }
                        }

                        if (!hasAccess) {
                            CarLabel(
                                "Allow notification access in the phone app",
                                22.sp,
                                TextSecondary,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (!awake && showLiveMap) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        onWake()
                                        do {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                        } while (event.changes.any { it.pressed })
                                    }
                                },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = awake,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        Modifier
                            .carClickable(RoundedCornerShape(24.dp), "Start Spotify") {
                                NowPlaying.open(NowPlaying.SPOTIFY_PACKAGE)
                            }
                            .background(PlayLightGreen, RoundedCornerShape(24.dp))
                            .height(108.dp)
                            .padding(horizontal = 36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CarIcon(CarIcons.Play, PureBlack, Modifier.size(32.dp))
                        CarLabel("Spotify", 28.sp, PureBlack, weight = FontWeight.ExtraBold)
                    }
                    if (mapsEnabled) {
                        MapsToggleButton(
                            active = mapsOpen || mapSlotMode == MapSlotMode.REAL_GOOGLE_MAPS,
                            onTap = onToggleMaps,
                            onHold = onHoldMaps,
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        QueueShowerButton(onOpen = onOpenPlaylists)
                    }
                }
            }
        }
    }
}

/**
 * Shows either the Album Cover, the mirrored map app via Shizuku, or a Shizuku setup hint
 * in the exact same square slot.
 */
@Composable
private fun AlbumPictureOrLiveMap(
    track: Track,
    swapState: TrackSwapState,
    size: Dp,
    corner: Dp,
    mapSlotMode: MapSlotMode,
    mapAppPackage: String,
    mapTouchCalibration: MapTouchCalibration,
    shizukuState: ShizukuAudio.State,
    onCloseMaps: () -> Unit,
) {
    when (mapSlotMode) {
        MapSlotMode.REAL_GOOGLE_MAPS -> RealGoogleMapsBox(
            mapAppPackage = mapAppPackage,
            touchCalibration = mapTouchCalibration,
            fullscreen = false,
            corner = corner,
            onExitFullscreen = {},
            onClose = onCloseMaps,
            modifier = Modifier.size(size),
        )
        MapSlotMode.SHIZUKU_SETUP -> ShizukuSetupPromptBox(
            size = size,
            corner = corner,
            shizukuState = shizukuState,
            onClose = onCloseMaps,
        )
        MapSlotMode.NONE -> AlbumPicture(track, size, corner, swapState)
    }
}

/**
 * Mirrors the chosen map application directly onto a virtual display via Shizuku ([PhoneAppDisplay]),
 * with calibrated touch support and sharp/round corners matching the album cover setting:
 * - Short tap Maps button: toggle in album cover slot
 * - Hold Maps button: open fullscreen
 * - Swipe right from the left edge in fullscreen: leave fullscreen cleanly
 * - Swipe left from the right edge (fullscreen or cover slot): Android "Go Back" gesture
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun RealGoogleMapsBox(
    mapAppPackage: String,
    touchCalibration: MapTouchCalibration,
    fullscreen: Boolean,
    onExitFullscreen: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val launcherDensity = density.density
    val cornerDp = if (fullscreen) 0.dp else corner
    val cornerPx = with(density) { cornerDp.toPx() }
    val shape = RoundedCornerShape(cornerDp)
    val leftEdgeStartPx = with(density) { 56.dp.toPx() }
    val leftEdgeTriggerPx = with(density) { 108.dp.toPx() }
    val leftEdgeReleasePx = with(density) { 64.dp.toPx() }
    val rightEdgeStartPx = with(density) { if (fullscreen) 56.dp.toPx() else 44.dp.toPx() }
    val rightEdgeTriggerPx = with(density) { if (fullscreen) 140.dp.toPx() else 104.dp.toPx() }
    val rightEdgeReleasePx = with(density) { if (fullscreen) 56.dp.toPx() else 44.dp.toPx() }
    val edgeSlopPx = with(density) { 14.dp.toPx() }
    val pillHalfPx = with(density) { 32.dp.toPx() }
    val problem by PhoneAppDisplay.problem.collectAsStateWithLifecycle()
    val listener = remember(context) { GoogleMapsTextureListener(context, launcherDensity) }
    val latestCalibration by rememberUpdatedState(touchCalibration)
    val latestFullscreen by rememberUpdatedState(fullscreen)
    val latestExitFullscreen by rememberUpdatedState(onExitFullscreen)
    val latestOnClose by rememberUpdatedState(onClose)
    var leftSwipeProgress by remember { mutableFloatStateOf(0f) }
    var rightSwipeProgress by remember { mutableFloatStateOf(0f) }
    var rightSwipeY by remember { mutableFloatStateOf(0f) }
    var boxHeightPx by remember { mutableIntStateOf(0) }

    val mapAppLabel = remember(context, mapAppPackage) {
        runCatching {
            val info = context.packageManager.getApplicationInfo(mapAppPackage, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault("Maps")
    }

    LaunchedEffect(launcherDensity) {
        listener.rescale(launcherDensity)
    }
    LaunchedEffect(mapAppPackage) {
        PhoneAppDisplay.open(mapAppPackage)
    }
    LaunchedEffect(Unit) {
        PhoneAppDisplay.closed.collect { latestOnClose() }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, listener) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> listener.resume()
                Lifecycle.Event.ON_STOP -> listener.pause()
                else -> Unit
            }
        }
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) listener.pause()
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Box(
        modifier
            .onSizeChanged { boxHeightPx = it.height }
            .then(if (cornerDp > 0.dp) Modifier.clip(shape) else Modifier)
            .background(Color(0xFF0E131A), shape),
    ) {
        if (problem != null) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CarIcon(CarIcons.Map, PlayLightGreen, Modifier.size(48.dp))
                CarLabel(
                    if (problem == PhoneAppDisplay.Problem.NO_SHIZUKU) "Shizuku stopped" else "$mapAppLabel couldn't open",
                    28.sp, TextPrimary, weight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                )
                CarLabel(
                    "Open Shizuku on your phone and tap Start, then tap Retry.",
                    20.sp, TextSecondary, maxLines = 3, textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier
                            .carClickable(RoundedCornerShape(50), "Retry $mapAppLabel") {
                                PhoneAppDisplay.open(mapAppPackage)
                            }
                            .background(PlayLightGreen, RoundedCornerShape(50))
                            .height(56.dp)
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CarIcon(CarIcons.Refresh, PureBlack, Modifier.size(22.dp))
                        CarLabel("Retry", 22.sp, PureBlack, weight = FontWeight.ExtraBold)
                    }
                    Row(
                        Modifier
                            .carClickable(RoundedCornerShape(50), "Close $mapAppLabel", onClick = onClose)
                            .background(ButtonFillActive, RoundedCornerShape(50))
                            .height(56.dp)
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CarLabel("Close", 22.sp, TextPrimary, weight = FontWeight.Bold)
                    }
                }
            }
        } else {
            AndroidView(
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        isOpaque = true
                        isClickable = false
                        isFocusable = false
                        surfaceTextureListener = listener
                    }
                },
                update = { view ->
                    if (cornerPx > 0f) {
                        view.outlineProvider = object : ViewOutlineProvider() {
                            override fun getOutline(v: View, outline: Outline) {
                                outline.setRoundRect(0, 0, v.width, v.height, cornerPx)
                            }
                        }
                        view.clipToOutline = true
                    } else {
                        view.outlineProvider = ViewOutlineProvider.BACKGROUND
                        view.clipToOutline = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Route touches through Compose's pointerInput layer so ProjectedLauncher's horizontal
            // pixelAspect scale is inverted automatically and touches land at the exact pixel!
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(listener, fullscreen) {
                        val activeSlots = LinkedHashMap<Long, Int>()
                        val lastPos = HashMap<Int, Pair<Float, Float>>()
                        var edgeSide = EdgeSwipeSide.NONE
                        var edgeComposeId = -1L
                        var edgeStartX = 0f
                        var edgeStartY = 0f
                        var loggedCount = 0

                        fun allocateSlot(): Int {
                            for (slot in 0 until 16) {
                                if (slot !in activeSlots.values) return slot
                            }
                            return activeSlots.size
                        }

                        fun sendAppBack() {
                            PhoneAppDisplay.key(KeyEvent.KEYCODE_BACK, true)
                            PhoneAppDisplay.key(KeyEvent.KEYCODE_BACK, false)
                            EventLog.log("Maps gesture: right-edge swipe -> BACK")
                        }

                        fun clearEdge() {
                            edgeSide = EdgeSwipeSide.NONE
                            leftSwipeProgress = 0f
                            rightSwipeProgress = 0f
                        }

                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val cal = latestCalibration
                                    val boxW = size.width
                                    val boxH = size.height
                                    val surfW = listener.surfaceWidth.takeIf { it > 0 } ?: boxW
                                    val surfH = listener.surfaceHeight.takeIf { it > 0 } ?: boxH

                                    for (change in event.changes) {
                                        val cid = change.id.value
                                        val px = change.position.x
                                        val py = change.position.y

                                        if (edgeSide == EdgeSwipeSide.NONE && activeSlots.isEmpty() && change.pressed && !change.previousPressed) {
                                            if (latestFullscreen && px <= leftEdgeStartPx) {
                                                edgeSide = EdgeSwipeSide.LEFT
                                                edgeComposeId = cid
                                                edgeStartX = px
                                                edgeStartY = py
                                                leftSwipeProgress = 0.05f
                                                change.consume()
                                                continue
                                            }
                                            if (px >= boxW - rightEdgeStartPx) {
                                                edgeSide = EdgeSwipeSide.RIGHT
                                                edgeComposeId = cid
                                                edgeStartX = px
                                                edgeStartY = py
                                                rightSwipeY = py
                                                rightSwipeProgress = 0.05f
                                                change.consume()
                                                continue
                                            }
                                        }

                                        if (edgeSide != EdgeSwipeSide.NONE && cid == edgeComposeId) {
                                            val dx = px - edgeStartX
                                            val dy = py - edgeStartY
                                            if (edgeSide == EdgeSwipeSide.LEFT) {
                                                if (!latestFullscreen) {
                                                    clearEdge()
                                                } else if (!change.pressed) {
                                                    clearEdge()
                                                    if (dx >= leftEdgeReleasePx && dx > abs(dy) * 1.25f) {
                                                        latestExitFullscreen()
                                                    } else if (hypot(dx.toDouble(), dy.toDouble()) <= edgeSlopPx) {
                                                        sendMappedTouchPoint(0, MotionEvent.ACTION_DOWN, edgeStartX, edgeStartY, boxW, boxH, surfW, surfH, cal)
                                                        sendMappedTouchPoint(0, MotionEvent.ACTION_UP, px, py, boxW, boxH, surfW, surfH, cal)
                                                    }
                                                    change.consume()
                                                    continue
                                                } else if (dx >= leftEdgeTriggerPx && dx > abs(dy) * 1.25f) {
                                                    clearEdge()
                                                    latestExitFullscreen()
                                                    change.consume()
                                                    continue
                                                } else if (abs(dy) > edgeSlopPx && abs(dy) > dx * 1.2f) {
                                                    clearEdge()
                                                    val slot = allocateSlot()
                                                    activeSlots[cid] = slot
                                                    lastPos[slot] = px to py
                                                    sendMappedTouchPoint(slot, MotionEvent.ACTION_DOWN, edgeStartX, edgeStartY, boxW, boxH, surfW, surfH, cal)
                                                    sendMappedTouchPoint(slot, MotionEvent.ACTION_MOVE, px, py, boxW, boxH, surfW, surfH, cal)
                                                    change.consume()
                                                    continue
                                                } else {
                                                    leftSwipeProgress = (dx / leftEdgeTriggerPx).coerceIn(0f, 1f)
                                                    change.consume()
                                                    continue
                                                }
                                            } else if (edgeSide == EdgeSwipeSide.RIGHT) {
                                                val dxLeft = edgeStartX - px
                                                rightSwipeY = py
                                                if (!change.pressed) {
                                                    clearEdge()
                                                    if (dxLeft >= rightEdgeReleasePx && dxLeft > abs(dy) * 1.15f) {
                                                        sendAppBack()
                                                    } else if (hypot(dx.toDouble(), dy.toDouble()) <= edgeSlopPx) {
                                                        sendMappedTouchPoint(0, MotionEvent.ACTION_DOWN, edgeStartX, edgeStartY, boxW, boxH, surfW, surfH, cal)
                                                        sendMappedTouchPoint(0, MotionEvent.ACTION_UP, px, py, boxW, boxH, surfW, surfH, cal)
                                                    }
                                                    change.consume()
                                                    continue
                                                } else if (dxLeft >= rightEdgeTriggerPx && dxLeft > abs(dy) * 1.2f) {
                                                    clearEdge()
                                                    sendAppBack()
                                                    change.consume()
                                                    continue
                                                } else if ((abs(dy) > edgeSlopPx && abs(dy) > dxLeft * 1.2f) || dxLeft < -edgeSlopPx) {
                                                    clearEdge()
                                                    val slot = allocateSlot()
                                                    activeSlots[cid] = slot
                                                    lastPos[slot] = px to py
                                                    sendMappedTouchPoint(slot, MotionEvent.ACTION_DOWN, edgeStartX, edgeStartY, boxW, boxH, surfW, surfH, cal)
                                                    sendMappedTouchPoint(slot, MotionEvent.ACTION_MOVE, px, py, boxW, boxH, surfW, surfH, cal)
                                                    change.consume()
                                                    continue
                                                } else {
                                                    rightSwipeProgress = (dxLeft / rightEdgeReleasePx).coerceIn(0f, 1.4f)
                                                    change.consume()
                                                    continue
                                                }
                                            }
                                        }

                                        if (edgeSide != EdgeSwipeSide.NONE && change.pressed && !change.previousPressed) {
                                            clearEdge()
                                            val firstSlot = allocateSlot()
                                            activeSlots[edgeComposeId] = firstSlot
                                            lastPos[firstSlot] = edgeStartX to edgeStartY
                                            sendMappedTouchPoint(firstSlot, MotionEvent.ACTION_DOWN, edgeStartX, edgeStartY, boxW, boxH, surfW, surfH, cal)
                                        }

                                        when {
                                            change.pressed && !change.previousPressed -> {
                                                val slot = activeSlots[cid] ?: allocateSlot().also { activeSlots[cid] = it }
                                                lastPos[slot] = px to py
                                                val (mx, my) = sendMappedTouchPoint(slot, MotionEvent.ACTION_DOWN, px, py, boxW, boxH, surfW, surfH, cal)
                                                if (loggedCount < 5) {
                                                    loggedCount++
                                                    EventLog.log("Maps touch: box=${boxW}x$boxH surf=${surfW}x$surfH pos=(${px.toInt()},${py.toInt()}) -> (${mx.toInt()},${my.toInt()})")
                                                }
                                            }
                                            change.pressed && change.previousPressed -> {
                                                val slot = activeSlots[cid] ?: continue
                                                if (change.position != change.previousPosition) {
                                                    lastPos[slot] = px to py
                                                    sendMappedTouchPoint(slot, MotionEvent.ACTION_MOVE, px, py, boxW, boxH, surfW, surfH, cal)
                                                }
                                            }
                                            !change.pressed && change.previousPressed -> {
                                                val slot = activeSlots.remove(cid) ?: continue
                                                lastPos.remove(slot)
                                                sendMappedTouchPoint(slot, MotionEvent.ACTION_UP, px, py, boxW, boxH, surfW, surfH, cal)
                                            }
                                        }
                                        change.consume()
                                    }
                                }
                            }
                        } finally {
                            val cal = latestCalibration
                            val boxW = size.width
                            val boxH = size.height
                            val surfW = listener.surfaceWidth.takeIf { it > 0 } ?: boxW
                            val surfH = listener.surfaceHeight.takeIf { it > 0 } ?: boxH
                            for (slot in activeSlots.values) {
                                val (lx, ly) = lastPos[slot] ?: (0f to 0f)
                                sendMappedTouchPoint(slot, MotionEvent.ACTION_UP, lx, ly, boxW, boxH, surfW, surfH, cal)
                            }
                            activeSlots.clear()
                            lastPos.clear()
                            leftSwipeProgress = 0f
                            rightSwipeProgress = 0f
                        }
                    },
            )
        }

        // Visual edge-swipe feedback pill when swiping right from the left edge in fullscreen (exit fullscreen)
        if (fullscreen && leftSwipeProgress > 0.08f) {
            val ready = leftSwipeProgress >= 0.6f
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (leftSwipeProgress * 46f).dp)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (ready) QueueFirstDarkGreen else Color(0xCC141920), CircleShape)
                    .border(2.5.dp, if (ready) PlayLightGreen else TextPrimary.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Back, if (ready) PlayLightGreen else TextPrimary, Modifier.size(30.dp))
            }
        }

        // Visual edge-swipe feedback pill when swiping left from the right edge (Android "Go Back" gesture)
        if (rightSwipeProgress > 0.14f) {
            val ready = rightSwipeProgress >= 1f
            val visual = rightSwipeProgress.coerceAtMost(1.2f)
            val clampedY = if (boxHeightPx > 0) {
                (rightSwipeY - pillHalfPx).coerceIn(pillHalfPx, (boxHeightPx - pillHalfPx * 3f).coerceAtLeast(pillHalfPx))
            } else {
                0f
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = (-visual * 42.dp.toPx()).roundToInt(), y = clampedY.roundToInt()) }
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (ready) QueueFirstDarkGreen else Color(0xCC141920), CircleShape)
                    .border(2.5.dp, if (ready) PlayLightGreen else TextPrimary.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Back, if (ready) PlayLightGreen else TextPrimary, Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun ShizukuSetupPromptBox(
    size: Dp,
    corner: Dp,
    shizukuState: ShizukuAudio.State,
    onClose: () -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val needsAndroid14 = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val title = when {
        needsAndroid14 -> "Needs Android 14+"
        shizukuState == ShizukuAudio.State.NOT_INSTALLED -> "Install Shizuku"
        shizukuState == ShizukuAudio.State.NOT_RUNNING -> "Start Shizuku"
        else -> "Allow Shizuku"
    }
    val subtitle = when {
        needsAndroid14 -> "Mirroring real map apps requires Android 14 or newer."
        shizukuState == ShizukuAudio.State.NOT_INSTALLED -> "Open SpotifyAuto → Navigation on your phone for Shizuku pairing instructions."
        shizukuState == ShizukuAudio.State.NOT_RUNNING -> "Open the Shizuku app on your phone and tap Start."
        else -> "Open SpotifyAuto → Navigation on your phone and tap Allow."
    }

    Column(
        Modifier
            .size(size)
            .then(if (corner > 0.dp) Modifier.clip(shape) else Modifier)
            .background(ButtonFill, shape)
            .border(1.5.dp, PlayLightGreen.copy(alpha = 0.45f), shape)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CarIcon(CarIcons.Map, PlayLightGreen, Modifier.size(52.dp))
        CarLabel(title, 30.sp, TextPrimary, weight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        CarLabel(subtitle, 20.sp, TextSecondary, maxLines = 4, textAlign = TextAlign.Center)
        Row(
            Modifier
                .carClickable(RoundedCornerShape(50), "Close", onClick = onClose)
                .background(ButtonFillActive, RoundedCornerShape(50))
                .height(54.dp)
                .padding(horizontal = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarLabel("Close", 20.sp, TextPrimary, weight = FontWeight.Bold)
        }
    }
}

private class GoogleMapsTextureListener(
    private val context: Context,
    private var launcherDensity: Float,
) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null
    @Volatile
    var surfaceWidth = 0
        private set
    @Volatile
    var surfaceHeight = 0
        private set
    private var active = true

    fun rescale(density: Float) {
        if (density == launcherDensity) return
        launcherDensity = density
        attach()
    }

    fun pause() {
        if (!active) return
        active = false
        if (surface != null) PhoneAppDisplay.detach()
    }

    fun resume() {
        if (active) return
        active = true
        attach()
    }

    private fun attach() {
        val current = surface ?: return
        val w = surfaceWidth
        val h = surfaceHeight
        if (!active || w <= 0 || h <= 0) return
        PhoneAppDisplay.attach(context, current, w, h, AppDensity.dpi(w, h, launcherDensity, scale = 1.0f))
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        texture.setDefaultBufferSize(width, height)
        surface = Surface(texture)
        surfaceWidth = width
        surfaceHeight = height
        attach()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        texture.setDefaultBufferSize(width, height)
        surfaceWidth = width
        surfaceHeight = height
        attach()
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        PhoneAppDisplay.detach()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

private fun sendMappedTouchPoint(
    pointerId: Int,
    action: Int,
    x: Float,
    y: Float,
    viewW: Int,
    viewH: Int,
    surfW: Int,
    surfH: Int,
    cal: MapTouchCalibration,
): Pair<Float, Float> {
    val normX = if (viewW > 0 && surfW > 0) x * surfW / viewW else x
    val normY = if (viewH > 0 && surfH > 0) y * surfH / viewH else y
    val cx = surfW * 0.5f
    val cy = surfH * 0.5f
    val mappedX = cx + (normX - cx) * (cal.scaleX / 100f) + cal.offsetX
    val mappedY = cy + (normY - cy) * (cal.scaleY / 100f) + cal.offsetY
    PhoneAppDisplay.touch(pointerId, action, mappedX, mappedY)
    return mappedX to mappedY
}

@Composable
private fun AlbumPicture(
    track: Track,
    size: Dp,
    corner: Dp = 0.dp,
    swapState: TrackSwapState? = null,
) {
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                if (swapState != null) {
                    alpha = swapState.artAlpha.value
                    translationX = swapState.artOffsetX.value
                }
            }
            .then(if (corner > 0.dp) Modifier.clip(shape) else Modifier)
            .background(ButtonFill, shape),
        contentAlignment = Alignment.Center,
    ) {
        val art = track.art
        if (art != null) {
            Image(
                art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CarIcon(CarIcons.Music, TextMuted, Modifier.size(size * 0.36f))
        }
    }
}

@Composable
private fun BigTransportRow(
    track: Track,
    playSize: Dp,
    skipSize: Dp,
    playAccent: Color = PlayLightGreen,
    onGuardAction: (() -> Unit) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Previous
        Box(
            Modifier
                .carClickable(CircleShape, stringResource(R.string.music_previous)) {
                    onGuardAction { NowPlaying.previous() }
                }
                .background(ButtonFill, CircleShape)
                .requiredSize(skipSize),
            contentAlignment = Alignment.Center,
        ) {
            CarIcon(CarIcons.Previous, TextPrimary, Modifier.size(skipSize * 0.48f))
        }

        // Play / Pause — dynamic song accent color (mateou8/spotify-player `#play`, fixed requiredSize)
        val running by KeyScrub.running.collectAsStateWithLifecycle()
        val corner by animateIntAsState(
            targetValue = if (track.playing || track.buffering || running != 0) 50 else 30,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 320f),
            label = "playCorner",
        )
        val playShape = RoundedCornerShape(corner)
        Box(
            Modifier
                .contentFocus()
                .carClickable(playShape, stringResource(if (track.playing) R.string.music_pause else R.string.music_play)) {
                    onGuardAction { NowPlaying.playPause() }
                }
                .background(playAccent, playShape)
                .requiredSize(playSize),
            contentAlignment = Alignment.Center,
        ) {
            val icon = when {
                running > 0 -> CarIcons.FastForward
                running < 0 -> CarIcons.FastRewind
                track.buffering -> null
                track.playing -> CarIcons.Pause
                else -> CarIcons.Play
            }
            Crossfade(icon, animationSpec = tween(160), label = "playIcon") {
                if (it == null) Spinner(PureBlack, Modifier.size(playSize * 0.42f))
                else CarIcon(it, PureBlack, Modifier.size(playSize * 0.44f))
            }
        }

        // Next
        Box(
            Modifier
                .carClickable(CircleShape, stringResource(R.string.music_next)) {
                    onGuardAction { NowPlaying.next() }
                }
                .background(ButtonFill, CircleShape)
                .requiredSize(skipSize),
            contentAlignment = Alignment.Center,
        ) {
            CarIcon(CarIcons.Next, TextPrimary, Modifier.size(skipSize * 0.48f))
        }
    }
}

@Composable
private fun BigTabButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .carClickable(shape, label, onClick = onClick)
            .background(if (selected) ButtonFillActive else ButtonFill, shape)
            .height(80.dp)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        CarLabel(
            label,
            26.sp,
            if (selected) TextPrimary else TextSecondary,
            weight = FontWeight.Bold,
        )
    }
}

@Composable
private fun QueueListArea(spotify: SpotifyUiState, track: Track?, onActivity: () -> Unit) {
    if (!spotify.signedIn) {
        val localQueue = track?.queue.orEmpty()
        if (localQueue.isEmpty()) {
            SimpleDrawerMessage("Sign in to Spotify in the phone app to see & edit your queue")
            return
        }
        LazyColumnWithBar(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(localQueue, key = { _, item -> item.id }) { index, entry ->
                val bg = when {
                    index == 0 -> QueueFirstDarkGreen
                    entry.id == track?.activeQueueId -> ButtonFillActive
                    else -> ButtonFill
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .carClickable(RoundedCornerShape(24.dp), entry.title) { NowPlaying.skipToQueueItem(entry.id) }
                        .background(bg, RoundedCornerShape(24.dp))
                        .padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CarLabel(entry.title, 32.sp, TextPrimary, weight = FontWeight.Bold)
                        if (entry.subtitle.isNotBlank()) CarLabel(entry.subtitle, 25.sp, TextSecondary)
                    }
                }
            }
        }
        return
    }

    if (spotify.queueLoading && spotify.queue.isEmpty()) {
        SimpleDrawerMessage("Loading queue…")
        return
    }
    if (spotify.queue.isEmpty()) {
        SimpleDrawerMessage("Queue is empty")
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress, listState.firstVisibleItemIndex) {
        if (listState.isScrollInProgress) onActivity()
    }
    // Glued to top when at index 0; swiping down unglues automatically, swiping back to top re-glues
    val gluedToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24 }
    }
    var lastMovedKey by remember { mutableStateOf<String?>(null) }
    var pendingScrollIndex by remember { mutableStateOf<Int?>(null) }

    // Keep index 0 glued whenever queue changes while scrolled to top, or scroll to a target after reorder
    LaunchedEffect(spotify.queue, pendingScrollIndex) {
        val target = pendingScrollIndex
        pendingScrollIndex = null
        when {
            target != null && target in spotify.queue.indices -> listState.scrollToItem(target)
            gluedToTop && spotify.queue.isNotEmpty() -> listState.scrollToItem(0)
        }
    }

    LazyColumnWithBar(state = listState, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(spotify.queue, key = { _, item -> item.queueKey }) { index, item ->
            QueueItemRow(
                track = item,
                index = index,
                total = spotify.queue.size,
                artTick = spotify.artTick,
                isLastMoved = item.queueKey == lastMovedKey,
                onPlay = {
                    onActivity()
                    lastMovedKey = null
                    SpotifyRepository.playQueueItemByKey(item.queueKey)
                },
                onMoveUp = {
                    onActivity()
                    val wasAtTop = gluedToTop
                    val target = SpotifyRepository.moveQueueItemByKey(item.queueKey, delta = -1)
                    if (target >= 0) {
                        lastMovedKey = item.queueKey
                        if (wasAtTop || target == 0) {
                            pendingScrollIndex = 0
                        } else if (target <= listState.firstVisibleItemIndex) {
                            pendingScrollIndex = target
                        }
                    }
                },
                onMoveDown = {
                    onActivity()
                    val wasAtTop = gluedToTop
                    val target = SpotifyRepository.moveQueueItemByKey(item.queueKey, delta = +1)
                    if (target >= 0) {
                        lastMovedKey = item.queueKey
                        if (wasAtTop || target == 1) {
                            // Prevents the new top song from disappearing off the top when moving #1 down
                            pendingScrollIndex = 0
                        } else {
                            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: target
                            if (target >= lastVisible) {
                                pendingScrollIndex = (listState.firstVisibleItemIndex + 1).coerceAtMost(target)
                            }
                        }
                    }
                },
                onRemove = {
                    onActivity()
                    val wasAtTop = gluedToTop
                    if (lastMovedKey == item.queueKey) lastMovedKey = null
                    val removedIndex = SpotifyRepository.removeQueueItemByKey(item.queueKey)
                    if (removedIndex >= 0 && (wasAtTop || removedIndex == 0)) {
                        pendingScrollIndex = 0
                    }
                },
            )
        }
    }
}

/**
 * 1.5x bigger Queue row:
 * - First song (index == 0) highlighted in Dark Green.
 * - Last song moved with an Up/Down arrow highlighted in Very Light Green.
 * - Extra-wide (2x width) & nearly full-row-height (96 dp) Up, Down, and Delete buttons.
 */
@Composable
private fun QueueItemRow(
    track: SpotifyTrack,
    index: Int,
    total: Int,
    artTick: Int,
    isLastMoved: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val art = remember(track.imageUrl, artTick) { SpotifyRepository.artFor(track.imageUrl) }

    // Jumping a song to #1 (index == 0) always turns it Dark Green instead of Very Light Green
    val showLightMoved = isLastMoved && index > 0
    val rowBg = when {
        index == 0 -> QueueFirstDarkGreen
        showLightMoved -> QueueMovedVeryLightGreen
        else -> ButtonFill
    }
    val titleColor = if (showLightMoved) OnLightGreenTitle else TextPrimary
    val artistColor = if (showLightMoved) OnLightGreenSubtitle else TextSecondary

    Row(
        Modifier
            .fillMaxWidth()
            .background(rowBg, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Left side: art + title + artist (taps to jump/play)
        Row(
            Modifier
                .weight(1f)
                .carClickable(RoundedCornerShape(18.dp), "Play ${track.title}", onClick = onPlay)
                .padding(vertical = 4.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SmallArt(art, 92.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CarLabel(track.title, 31.sp, titleColor, weight = FontWeight.Bold, maxLines = 1)
                if (track.artist.isNotBlank()) {
                    CarLabel(track.artist, 24.sp, artistColor, weight = FontWeight.Normal, maxLines = 1)
                }
            }
        }

        // Extra-wide (2x) & nearly full-song-height (96 dp) Up / Down / Delete buttons
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExtraWideQueueOrderBtn(
                icon = CarIcons.Up,
                label = "Move up",
                enabled = index > 0,
                onLightBg = showLightMoved,
                onClick = onMoveUp,
            )
            ExtraWideQueueOrderBtn(
                icon = CarIcons.Down,
                label = "Move down",
                enabled = index < total - 1,
                onLightBg = showLightMoved,
                onClick = onMoveDown,
            )
            val deleteShape = RoundedCornerShape(22.dp)
            val deleteBg = if (showLightMoved) Color(0xFF3A1012) else DestructiveRed.copy(alpha = 0.24f)
            val deleteFg = if (showLightMoved) DestructiveBright else DestructiveRed
            Row(
                Modifier
                    .carClickable(deleteShape, "Delete ${track.title}", onClick = onRemove)
                    .background(deleteBg, deleteShape)
                    .width(220.dp)
                    .height(96.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                CarIcon(CarIcons.Close, deleteFg, Modifier.size(34.dp))
                CarLabel("Delete", 27.sp, deleteFg, weight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Twice-as-wide, nearly full-row-height Up/Down reorder button. */
@Composable
private fun ExtraWideQueueOrderBtn(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onLightBg: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val bg = when {
        !enabled && onLightBg -> OnLightGreenTitle.copy(alpha = 0.16f)
        !enabled -> PureBlack.copy(alpha = 0.35f)
        onLightBg -> OnLightGreenTitle
        else -> PureBlack
    }
    val tint = when {
        !enabled && onLightBg -> OnLightGreenTitle.copy(alpha = 0.35f)
        !enabled -> TextMuted.copy(alpha = 0.35f)
        else -> TextPrimary
    }
    Box(
        Modifier
            .then(if (enabled) Modifier.carClickable(shape, label, onClick = onClick) else Modifier)
            .background(bg, shape)
            .width(172.dp)
            .height(96.dp),
        contentAlignment = Alignment.Center,
    ) {
        CarIcon(icon, tint, Modifier.size(44.dp))
    }
}

@Composable
private fun PlaylistsArea(
    spotify: SpotifyUiState,
    tileView: Boolean,
    onActivity: () -> Unit,
    onPlaylistPlay: () -> Unit,
) {
    if (!spotify.signedIn) {
        SimpleDrawerMessage("Sign in to Spotify in the phone app to browse your playlists")
        return
    }
    val opened = spotify.openPlaylist
    if (opened != null) {
        PlaylistTracksArea(opened, spotify.artTick, onActivity, onPlaylistPlay)
        return
    }
    if (spotify.playlistsLoading && spotify.playlists.isEmpty()) {
        SimpleDrawerMessage("Loading playlists…")
        return
    }
    if (spotify.playlists.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CarLabel(
                spotify.error ?: "No playlists loaded yet",
                26.sp,
                TextSecondary,
                maxLines = 3,
                textAlign = TextAlign.Center,
            )
            Row(
                Modifier
                    .carClickable(RoundedCornerShape(50), "Retry loading playlists") {
                        onActivity()
                        SpotifyRepository.refreshPlaylists()
                    }
                    .background(PlayLightGreen, RoundedCornerShape(50))
                    .height(74.dp)
                    .padding(horizontal = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CarIcon(CarIcons.Refresh, PureBlack, Modifier.size(30.dp))
                CarLabel("Reload Playlists", 26.sp, PureBlack, weight = FontWeight.ExtraBold)
            }
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(listState.isScrollInProgress, listState.firstVisibleItemIndex) {
        if (listState.isScrollInProgress) onActivity()
    }
    if (tileView) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cols = if (maxWidth >= 780.dp) 3 else 2
            val rows = remember(spotify.playlists, cols) { spotify.playlists.chunked(cols) }
            LazyColumnWithBar(state = listState, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                itemsIndexed(rows, key = { idx, row -> row.firstOrNull()?.id ?: idx }) { _, rowPlaylists ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        for (playlist in rowPlaylists) {
                            PlaylistTileCard(
                                playlist = playlist,
                                artTick = spotify.artTick,
                                modifier = Modifier.weight(1f),
                                onPlay = {
                                    SpotifyRepository.playPlaylist(playlist, startIndex = 0, shuffle = false, showPlaylistPopup = true)
                                    onPlaylistPlay()
                                },
                                onOpen = {
                                    onActivity()
                                    SpotifyRepository.openPlaylist(playlist)
                                },
                            )
                        }
                        repeat(cols - rowPlaylists.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    } else {
        LazyColumnWithBar(state = listState, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(spotify.playlists, key = { _, p -> p.id }) { _, playlist ->
                PlaylistItemRow(
                    playlist = playlist,
                    artTick = spotify.artTick,
                    onPlay = {
                        SpotifyRepository.playPlaylist(playlist, startIndex = 0, shuffle = false, showPlaylistPopup = true)
                        onPlaylistPlay()
                    },
                    onOpen = {
                        onActivity()
                        SpotifyRepository.openPlaylist(playlist)
                    },
                )
            }
        }
    }
}

/** Full-bleed picture tile for a playlist with a bottom dark gradient, title, and bigger square Play button. */
@Composable
private fun PlaylistTileCard(
    playlist: SpotifyPlaylist,
    artTick: Int,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val cardShape = RoundedCornerShape(24.dp)
    val playShape = RoundedCornerShape(22.dp)
    val art = remember(playlist.imageUrl, artTick) { SpotifyRepository.artFor(playlist.imageUrl) }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(cardShape)
            .carClickable(cardShape, "Open ${playlist.name}", onClick = onOpen)
            .background(if (playlist.isLikedSongs) QueueFirstDarkGreen else ButtonFill, cardShape),
    ) {
        when {
            playlist.isLikedSongs -> {
                Box(
                    Modifier.fillMaxSize().padding(bottom = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CarIcon(CarIcons.HeartFilled, PlayLightGreen, Modifier.size(96.dp))
                }
            }
            art != null -> {
                Image(
                    bitmap = art,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                Box(
                    Modifier.fillMaxSize().padding(bottom = 64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CarIcon(CarIcons.Music, TextMuted, Modifier.size(80.dp))
                }
            }
        }

        // Smooth bottom gradient scrim so the playlist title stays legible over any cover art
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.42f to Color(0x99000000),
                        1.0f to Color(0xF2000000),
                    ),
                ),
        )

        // Overlay bottom row: playlist title on the left + big square Play button on the right
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CarLabel(
                playlist.name,
                27.sp,
                TextPrimary,
                Modifier.weight(1f).padding(bottom = 6.dp),
                weight = FontWeight.ExtraBold,
                maxLines = 2,
                lineHeight = 1.08.em,
            )
            Box(
                Modifier
                    .carClickable(playShape, "Play ${playlist.name}", onClick = onPlay)
                    .background(PlayLightGreen, playShape)
                    .size(104.dp),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Play, PureBlack, Modifier.size(54.dp))
            }
        }
    }
}

/** 1.5x bigger Playlist row with a big Light Green "Play" button and a bigger open arrow. */
@Composable
private fun PlaylistItemRow(
    playlist: SpotifyPlaylist,
    artTick: Int,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val art = remember(playlist.imageUrl, artTick) { SpotifyRepository.artFor(playlist.imageUrl) }

    Row(
        Modifier
            .fillMaxWidth()
            .background(ButtonFill, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Left side opens playlist tracks
        Row(
            Modifier
                .weight(1f)
                .carClickable(RoundedCornerShape(18.dp), "Open ${playlist.name}", onClick = onOpen)
                .padding(vertical = 4.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (playlist.isLikedSongs) {
                Box(
                    Modifier.size(92.dp).background(QueueFirstDarkGreen, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    CarIcon(CarIcons.HeartFilled, PlayLightGreen, Modifier.size(42.dp))
                }
            } else {
                SmallArt(art, 92.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CarLabel(playlist.name, 32.sp, TextPrimary, weight = FontWeight.Bold, maxLines = 1)
                CarLabel("${playlist.trackCount} songs", 25.sp, TextSecondary, maxLines = 1)
            }
        }

        // Big Play playlist button
        val playShape = RoundedCornerShape(24.dp)
        Row(
            Modifier
                .carClickable(playShape, "Play ${playlist.name}", onClick = onPlay)
                .background(PlayLightGreen, playShape)
                .width(240.dp)
                .height(110.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        ) {
            CarIcon(CarIcons.Play, PureBlack, Modifier.size(42.dp))
            CarLabel("Play", 32.sp, PureBlack, weight = FontWeight.ExtraBold)
        }

        // Bigger arrow button to open the playlist
        Box(
            Modifier
                .carClickable(RoundedCornerShape(24.dp), "Open ${playlist.name}", onClick = onOpen)
                .background(PureBlack, RoundedCornerShape(24.dp))
                .width(114.dp)
                .height(110.dp),
            contentAlignment = Alignment.Center,
        ) {
            CarIcon(CarIcons.Chevron, TextPrimary, Modifier.size(52.dp))
        }
    }
}

/**
 * 1.5x bigger Playlist tracks view:
 * - Bigger Back arrow and big Light Green "Play playlist" button in the header.
 * - Twice-as-wide, nearly full-song-height (340 dp × 96 dp) "Add to queue" button on every track.
 */
@Composable
private fun PlaylistTracksArea(
    opened: PlaylistTracksState,
    artTick: Int,
    onActivity: () -> Unit,
    onPlaylistPlay: () -> Unit,
) {
    var recentlyAddedUri by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(recentlyAddedUri) {
        if (recentlyAddedUri != null) {
            delay(1_400L)
            recentlyAddedUri = null
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Bigger Back arrow pill
            Box(
                Modifier
                    .carClickable(RoundedCornerShape(24.dp), "Back to playlists") {
                        onActivity()
                        SpotifyRepository.closePlaylist()
                    }
                    .background(ButtonFillActive, RoundedCornerShape(24.dp))
                    .width(120.dp)
                    .height(96.dp),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Back, TextPrimary, Modifier.size(48.dp))
            }
            CarLabel(
                opened.playlist.name,
                32.sp,
                TextPrimary,
                Modifier.weight(1f),
                weight = FontWeight.ExtraBold,
                maxLines = 1,
            )
            // Big Play playlist button
            Row(
                Modifier
                    .carClickable(RoundedCornerShape(24.dp), "Play playlist") {
                        SpotifyRepository.playPlaylist(opened.playlist, startIndex = 0, shuffle = false, showPlaylistPopup = true)
                        onPlaylistPlay()
                    }
                    .background(PlayLightGreen, RoundedCornerShape(24.dp))
                    .height(96.dp)
                    .padding(horizontal = 42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CarIcon(CarIcons.Play, PureBlack, Modifier.size(40.dp))
                CarLabel("Play playlist", 30.sp, PureBlack, weight = FontWeight.ExtraBold)
            }
        }

        when {
            opened.loading -> SimpleDrawerMessage("Loading songs…")
            opened.error != null -> SimpleDrawerMessage(opened.error)
            opened.tracks.isEmpty() -> SimpleDrawerMessage("Playlist is empty")
            else -> {
                val listState = rememberLazyListState()
                LaunchedEffect(listState.isScrollInProgress, listState.firstVisibleItemIndex) {
                    if (listState.isScrollInProgress) onActivity()
                }
                LazyColumnWithBar(state = listState, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(opened.tracks, key = { _, t -> t.queueKey }) { index, item ->
                        val added = recentlyAddedUri == item.uri
                        val art = remember(item.imageUrl, artTick) { SpotifyRepository.artFor(item.imageUrl) }
                        val shape = RoundedCornerShape(24.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(ButtonFill, shape)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .carClickable(RoundedCornerShape(18.dp), "Play ${item.title}") {
                                        onActivity()
                                        SpotifyRepository.playPlaylist(opened.playlist, startIndex = index, shuffle = false)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                SmallArt(art, 92.dp)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CarLabel(item.title, 31.sp, TextPrimary, weight = FontWeight.Bold, maxLines = 1)
                                    if (item.artist.isNotBlank()) {
                                        CarLabel(item.artist, 24.sp, TextSecondary, maxLines = 1)
                                    }
                                }
                            }
                            // Twice-as-wide, nearly full-song-height "Add to queue" button with logo + title
                            val addShape = RoundedCornerShape(22.dp)
                            Row(
                                Modifier
                                    .carClickable(addShape, "Add ${item.title} to queue") {
                                        onActivity()
                                        recentlyAddedUri = item.uri
                                        SpotifyRepository.addToQueue(item)
                                    }
                                    .background(if (added) QueueFirstDarkGreen else PureBlack, addShape)
                                    .width(340.dp)
                                    .height(96.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                            ) {
                                CarIcon(
                                    if (added) CarIcons.Check else CarIcons.UpNext,
                                    if (added) PlayLightGreen else TextPrimary,
                                    Modifier.size(36.dp),
                                )
                                CarLabel(
                                    if (added) "Added" else "Add to queue",
                                    27.sp,
                                    if (added) PlayLightGreen else TextPrimary,
                                    weight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallArt(art: androidx.compose.ui.graphics.ImageBitmap?, size: Dp) {
    val shape = RoundedCornerShape(16.dp)
    if (art != null) {
        Image(
            art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Box(
            Modifier.size(size).background(PureBlack, shape),
            contentAlignment = Alignment.Center,
        ) {
            CarIcon(CarIcons.Music, TextMuted, Modifier.size(size * 0.45f))
        }
    }
}

@Composable
private fun SimpleDrawerMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        CarLabel(text, 26.sp, TextSecondary, maxLines = 4, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MinimalProgressBar(
    track: Track,
    interactive: Boolean,
    showKnob: Boolean,
    accentColor: Color = TextPrimary,
    onGuardAction: (() -> Unit) -> Unit,
) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var barWidthPx by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var pendingSeek by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    LaunchedEffect(track.playing, track.positionUpdatedAt, track.durationMs, barWidthPx) {
        now = SystemClock.elapsedRealtime()
        val pixelStep = if (barWidthPx > 0 && track.durationMs > 0) (track.durationMs / barWidthPx).coerceIn(50L, 500L) else 500L
        val step = minOf(pixelStep, 200L)
        while (track.playing) {
            delay(step)
            now = SystemClock.elapsedRealtime()
        }
    }
    LaunchedEffect(pendingSeek) {
        if (pendingSeek == null) return@LaunchedEffect
        delay(1_500L)
        pendingSeek = null
    }

    fun position(): Long {
        val reported = track.positionAt(now)
        val pending = pendingSeek?.let { (target, at) -> target + if (track.playing) (now - at).coerceAtLeast(0) else 0 }
            ?.takeIf { kotlin.math.abs(it - reported) > 1_500L }
        return dragFraction?.let { (it * track.durationMs).toLong() } ?: pending ?: reported
    }

    val shownSeconds by remember(track) { derivedStateOf { position() / 1000 } }

    val seekModifier = if (interactive && track.canSeek && track.durationMs > 0) {
        fun commit(f: Float) {
            onGuardAction {
                val target = (f * track.durationMs).toLong()
                pendingSeek = target to SystemClock.elapsedRealtime()
                NowPlaying.seekTo(target)
            }
        }
        Modifier
            .pointerInput(track.durationMs) {
                detectTapGestures { offset -> commit((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(track.durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { dragFraction = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragFraction?.let(::commit)
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null },
                ) { change, _ ->
                    change.consume()
                    dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            }
    } else {
        Modifier
    }

    Column(seekModifier.onSizeChanged { barWidthPx = it.width }) {
        Box(
            Modifier.fillMaxWidth().height(if (showKnob) 36.dp else 18.dp).drawWithCache {
                val barHeight = 10.dp.toPx()
                val top = (size.height - barHeight) / 2
                val radius = CornerRadius(barHeight / 2)
                val middle = size.height / 2
                onDrawBehind {
                    drawRoundRect(ProgressTrack, Offset(0f, top), Size(size.width, barHeight), radius)
                    if (track.durationMs <= 0) return@onDrawBehind
                    val x = size.width * (position().toFloat() / track.durationMs).coerceIn(0f, 1f)
                    if (x > 1f) {
                        drawRoundRect(accentColor, Offset(0f, top), Size(x, barHeight), radius)
                    }
                    if (showKnob) {
                        val knob = (if (dragFraction != null) 32.dp else 24.dp).toPx()
                        drawCircle(accentColor, knob / 2, Offset(x, middle))
                    }
                }
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CarLabel(formatTime(shownSeconds * 1000), 24.sp, TextSecondary, tabularNumbers = true)
            if (track.durationMs > 0) CarLabel(formatTime(track.durationMs), 24.sp, TextSecondary, tabularNumbers = true)
        }
    }
}

@Composable
private fun Spinner(color: Color, modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "loading").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "loadingTurn",
    )
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        drawArc(
            color,
            startAngle = turn - 90f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** Smooth animated weather icon tailored to each [WeatherCondition] on pure black. */
@Composable
private fun AnimatedWeatherIcon(
    condition: WeatherCondition,
    isDay: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "weatherAnim")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart),
        label = "sunSpin",
    )
    val drift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_800, easing = LinearEasing), RepeatMode.Reverse),
        label = "cloudDrift",
    )
    val fall by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_300, easing = LinearEasing), RepeatMode.Restart),
        label = "precipFall",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart),
        label = "weatherPulse",
    )

    val sunGold = Color(0xFFFCD34D)
    val moonSilver = Color(0xFFE2E8F0)
    val cloudLight = Color(0xFFE5E7EB)
    val cloudBack = Color(0xFF9CA3AF)
    val rainBlue = Color(0xFF93C5FD)
    val snowIce = Color(0xFFE0F2FE)
    val boltYellow = Color(0xFFFDE047)

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val s = size.minDimension

        fun drawCloud(cx: Float, cy: Float, scale: Float, color: Color) {
            val r = s * 0.22f * scale
            drawCircle(color, radius = r * 0.85f, center = Offset(cx - r * 0.95f, cy + r * 0.12f))
            drawCircle(color, radius = r * 1.12f, center = Offset(cx - r * 0.12f, cy - r * 0.30f))
            drawCircle(color, radius = r * 0.92f, center = Offset(cx + r * 0.92f, cy + r * 0.06f))
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - r * 1.75f, cy - r * 0.12f),
                size = Size(r * 3.55f, r * 1.08f),
                cornerRadius = CornerRadius(r * 0.54f, r * 0.54f),
            )
        }

        fun drawSun(cx: Float, cy: Float, radius: Float, angle: Float) {
            rotate(angle, pivot = Offset(cx, cy)) {
                val rayInner = radius * 1.32f
                val rayOuter = radius * 1.78f
                val strokeW = (s * 0.062f).coerceAtLeast(2f)
                for (i in 0 until 8) {
                    val rad = (i * 45.0) * PI / 180.0
                    val dx = cos(rad).toFloat()
                    val dy = sin(rad).toFloat()
                    drawLine(
                        color = sunGold,
                        start = Offset(cx + dx * rayInner, cy + dy * rayInner),
                        end = Offset(cx + dx * rayOuter, cy + dy * rayOuter),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
            drawCircle(sunGold, radius = radius, center = Offset(cx, cy))
        }

        fun drawCrescentMoon(cx: Float, cy: Float, radius: Float, tiltDeg: Float) {
            rotate(tiltDeg, pivot = Offset(cx, cy)) {
                drawCircle(moonSilver, radius = radius, center = Offset(cx, cy))
                drawCircle(PureBlack, radius = radius * 0.86f, center = Offset(cx + radius * 0.44f, cy - radius * 0.26f))
            }
        }

        when (condition) {
            WeatherCondition.CLEAR -> {
                if (isDay) {
                    val breathe = 1f + 0.05f * sin(pulse * 2f * PI.toFloat())
                    drawSun(w * 0.5f, h * 0.5f, s * 0.22f * breathe, spin)
                } else {
                    val tilt = drift * 6f
                    drawCrescentMoon(w * 0.48f, h * 0.52f, s * 0.28f, tilt)
                    val starA = 0.35f + 0.65f * ((sin(pulse * 2f * PI.toFloat()) + 1f) * 0.5f)
                    val starB = 0.35f + 0.65f * ((sin((pulse + 0.5f) * 2f * PI.toFloat()) + 1f) * 0.5f)
                    drawCircle(moonSilver.copy(alpha = starA), radius = s * 0.048f, center = Offset(w * 0.78f, h * 0.26f))
                    drawCircle(moonSilver.copy(alpha = starB), radius = s * 0.036f, center = Offset(w * 0.68f, h * 0.72f))
                }
            }

            WeatherCondition.PARTLY_CLOUDY -> {
                if (isDay) {
                    drawSun(w * 0.64f, h * 0.34f, s * 0.16f, spin)
                } else {
                    drawCrescentMoon(w * 0.65f, h * 0.34f, s * 0.18f, drift * 5f)
                }
                drawCloud(w * 0.44f + drift * s * 0.06f, h * 0.62f, scale = 0.96f, color = cloudLight)
            }

            WeatherCondition.CLOUDY -> {
                drawCloud(w * 0.58f - drift * s * 0.05f, h * 0.42f, scale = 0.82f, color = cloudBack)
                drawCloud(w * 0.44f + drift * s * 0.06f, h * 0.60f, scale = 1.02f, color = cloudLight)
            }

            WeatherCondition.FOG -> {
                drawCloud(w * 0.50f + drift * s * 0.04f, h * 0.38f, scale = 0.84f, color = cloudLight.copy(alpha = 0.85f))
                val lineStroke = (s * 0.072f).coerceAtLeast(2.2f)
                val ys = floatArrayOf(0.66f, 0.79f, 0.91f)
                val shifts = floatArrayOf(drift, -drift * 0.85f, drift * 0.7f)
                val widths = floatArrayOf(0.64f, 0.54f, 0.44f)
                for (i in ys.indices) {
                    val half = w * widths[i] * 0.5f
                    val cx = w * 0.5f + shifts[i] * s * 0.08f
                    val y = h * ys[i]
                    drawLine(
                        color = cloudBack.copy(alpha = 0.75f - i * 0.12f),
                        start = Offset(cx - half, y),
                        end = Offset(cx + half, y),
                        strokeWidth = lineStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherCondition.RAIN -> {
                drawCloud(w * 0.50f + drift * s * 0.03f, h * 0.40f, scale = 0.94f, color = cloudLight)
                val dropStroke = (s * 0.068f).coerceAtLeast(2.2f)
                val xs = floatArrayOf(0.32f, 0.52f, 0.70f)
                val phases = floatArrayOf(0f, 0.34f, 0.67f)
                for (i in xs.indices) {
                    val t = (fall + phases[i]) % 1f
                    val alpha = if (t < 0.18f) t / 0.18f else if (t > 0.80f) (1f - t) / 0.20f else 1f
                    val startY = h * (0.58f + t * 0.28f)
                    val startX = w * xs[i] - t * s * 0.06f
                    drawLine(
                        color = rainBlue.copy(alpha = alpha.coerceIn(0f, 1f)),
                        start = Offset(startX, startY),
                        end = Offset(startX - s * 0.05f, startY + s * 0.13f),
                        strokeWidth = dropStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            WeatherCondition.SNOW -> {
                drawCloud(w * 0.50f + drift * s * 0.03f, h * 0.39f, scale = 0.94f, color = cloudLight)
                val xs = floatArrayOf(0.30f, 0.51f, 0.71f)
                val phases = floatArrayOf(0f, 0.36f, 0.68f)
                for (i in xs.indices) {
                    val t = (fall + phases[i]) % 1f
                    val alpha = if (t < 0.20f) t / 0.20f else if (t > 0.80f) (1f - t) / 0.20f else 1f
                    val sway = sin((t + phases[i]) * 2f * PI.toFloat()) * s * 0.055f
                    val cx = w * xs[i] + sway
                    val cy = h * (0.60f + t * 0.32f)
                    drawCircle(
                        color = snowIce.copy(alpha = alpha.coerceIn(0f, 1f)),
                        radius = s * 0.055f,
                        center = Offset(cx, cy),
                    )
                }
            }

            WeatherCondition.STORM -> {
                drawCloud(w * 0.50f + drift * s * 0.04f, h * 0.38f, scale = 0.95f, color = cloudBack)
                // Brief bright lightning flash
                val flashAlpha = when {
                    pulse in 0.10f..0.22f -> 1f
                    pulse in 0.26f..0.33f -> 0.85f
                    else -> 0.30f
                }
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.50f)
                    lineTo(w * 0.41f, h * 0.72f)
                    lineTo(w * 0.53f, h * 0.72f)
                    lineTo(w * 0.45f, h * 0.95f)
                    lineTo(w * 0.64f, h * 0.66f)
                    lineTo(w * 0.52f, h * 0.66f)
                    close()
                }
                drawPath(bolt, color = boltYellow.copy(alpha = flashAlpha))
                // Subtle side raindrops
                val t = fall
                val dropAlpha = if (t < 0.2f) t / 0.2f else if (t > 0.8f) (1f - t) / 0.2f else 0.85f
                val dropY = h * (0.58f + t * 0.26f)
                drawLine(
                    color = rainBlue.copy(alpha = dropAlpha.coerceIn(0f, 1f)),
                    start = Offset(w * 0.28f - t * s * 0.04f, dropY),
                    end = Offset(w * 0.28f - t * s * 0.04f - s * 0.04f, dropY + s * 0.11f),
                    strokeWidth = (s * 0.06f).coerceAtLeast(2f),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun formatClock(context: Context, at: LocalDateTime, style: ClockStyle, formats: Locale): String = when (style) {
    ClockStyle.H24 -> at.format(Clock24)
    ClockStyle.H12 -> at.format(Clock12)
    else -> at.format(if (AppLocales.is24Hours(context, formats)) Clock24 else Clock12)
}

private val Clock24: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val Clock12: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm")
