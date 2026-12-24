package com.simoneluconi.betterauto.ui.launcher

import android.view.InputDevice
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.car.CarState
import com.simoneluconi.betterauto.car.Edges
import com.simoneluconi.betterauto.media.NowPlaying
import com.simoneluconi.betterauto.projection.Projection
import com.simoneluconi.betterauto.settings.AppLocales
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.ui.CarBringIntoView
import com.simoneluconi.betterauto.ui.CarTargets
import com.simoneluconi.betterauto.ui.LocalFormatLocale
import com.simoneluconi.betterauto.ui.spotify.SpotifyCarScreen
import com.simoneluconi.betterauto.ui.theme.CarTheme
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.min

/** True when drawing onto a projected car display, false in the phone preview. */
val LocalProjected = staticCompositionLocalOf { false }

/**
 * Design reference size: every dp/sp in the car UI is a pixel on a 1280x720 screen (720x1280 when
 * portrait), scaled cleanly to the real head unit screen.
 */
private const val DESIGN_LONG = 1280f
private const val DESIGN_SHORT = 720f

/**
 * Dedicated Spotify-only car screen root. Works both on the projected head unit display (Orllo LX AutoPlay)
 * and in the on-phone CarPreviewActivity.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherRoot(modifier: Modifier = Modifier, focus: LauncherFocus? = null, insets: Edges = Edges.None) {
    val context = LocalContext.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = (constraints.maxWidth - insets.left - insets.right).coerceAtLeast(1)
        val h = (constraints.maxHeight - insets.top - insets.bottom).coerceAtLeast(1)
        val fit = if (w >= h) min(w / DESIGN_LONG, h / DESIGN_SHORT) else min(w / DESIGN_SHORT, h / DESIGN_LONG)
        val scale = fit
        val padding = PaddingValues(
            start = (insets.left / scale).dp,
            top = (insets.top / scale).dp,
            end = (insets.right / scale).dp,
            bottom = (insets.bottom / scale).dp,
        )
        val formatChoice by remember { LauncherSettings.get(context).formatRegion }.collectAsStateWithLifecycle()
        val configuration = LocalConfiguration.current
        val formatLocale = remember(formatChoice, configuration) { AppLocales.formats(context) }
        CompositionLocalProvider(
            LocalDensity provides Density(scale, fontScale = 1f),
            LocalFormatLocale provides formatLocale,
            LocalBringIntoViewSpec provides CarBringIntoView,
            LocalProjected provides (focus != null),
        ) {
            SpotifyLauncherContent(focus, padding)
        }
    }
}

@Composable
private fun SpotifyLauncherContent(focus: LauncherFocus?, insets: PaddingValues) {
    val context = LocalContext.current
    val settings = remember { LauncherSettings.get(context) }
    val debug by settings.debugOverlay.collectAsStateWithLifecycle()
    val carBgColor by settings.carBgColor.collectAsStateWithLifecycle()

    val contentFocus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val view = LocalView.current

    DisposableEffect(focus) {
        focus?.clear = { focusManager.clearFocus(force = true) }
        focus?.ensure = {
            when {
                hasFocus -> false
                TouchCalibrationShown.value && TouchCalibrationShown.skip != null -> {
                    runCatching { TouchCalibrationShown.skip?.requestFocus() }
                    true
                }
                else -> {
                    runCatching { contentFocus.requestFocus() }
                    true
                }
            }
        }
        onDispose {
            focus?.ensure = null
            focus?.clear = null
        }
    }

    // Pure dark theme with customizable car screen background color
    val rootBg = if (carBgColor == LauncherSettings.COLOR_AUTO_SONG) {
        androidx.compose.ui.graphics.Color.Black
    } else {
        androidx.compose.ui.graphics.Color(carBgColor)
    }
    CarTheme(night = true, album = null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(rootBg)
                .onFocusChanged { hasFocus = it.hasFocus }
                .onPreviewKeyEvent { event ->
                    val down = event.type == KeyEventType.KeyDown
                    if (TouchCalibrationShown.value) {
                        if (event.key == Key.Back || event.key == Key.Escape) {
                            if (!down) Projection.active?.skipCalibration()
                            return@onPreviewKeyEvent true
                        }
                        if (!TouchCalibrationShown.hasFocus && event.key in KnobKeys) {
                            if (down) TouchCalibrationShown.skip?.let { runCatching { it.requestFocus() } }
                            return@onPreviewKeyEvent true
                        }
                    }

                    val nudge = when (event.key) {
                        Key.DirectionLeft -> FocusDirection.Left
                        Key.DirectionRight -> FocusDirection.Right
                        Key.DirectionUp -> FocusDirection.Up
                        Key.DirectionDown -> FocusDirection.Down
                        else -> null
                    }
                    val touchpadStep = event.nativeKeyEvent.source == InputDevice.SOURCE_TOUCHPAD
                    if (touchpadStep && hasFocus && !TouchCalibrationShown.value && nudge != null) {
                        if (down) {
                            when {
                                CarTargets.step(nudge, view) -> Unit
                                focusManager.moveFocus(nudge) -> Unit
                                CarZones.moveBeside(nudge) -> Unit
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (hasFocus && !TouchCalibrationShown.value && nudge != null) {
                        if (down) {
                            if (!CarZones.moveBeside(nudge)) focusManager.moveFocus(nudge)
                        }
                        return@onPreviewKeyEvent true
                    }

                    when (event.key) {
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            if (down) NowPlaying.playPause()
                            true
                        }
                        Key.MediaNext -> {
                            if (down) NowPlaying.next()
                            true
                        }
                        Key.MediaPrevious -> {
                            if (down) NowPlaying.previous()
                            true
                        }
                        else -> false
                    }
                }
                .padding(insets),
        ) {
            CompositionLocalProvider(
                LocalContentFocus provides contentFocus,
                LocalLeaveToBar provides { runCatching { contentFocus.requestFocus() } },
            ) {
                SpotifyCarScreen(settings, Modifier.fillMaxSize())
            }
            if (debug) DebugOverlay(Modifier.align(Alignment.TopEnd).padding(top = 88.dp, end = 28.dp))
            TouchCalibrationOverlay(Modifier.fillMaxSize())
        }
    }
}

private val KnobKeys = setOf(
    Key.Tab, Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown,
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
)
