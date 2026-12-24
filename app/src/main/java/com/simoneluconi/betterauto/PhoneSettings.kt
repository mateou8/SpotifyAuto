package com.simoneluconi.betterauto

import com.simoneluconi.betterauto.ui.verticalScrollWithBar
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.Dialog
import com.simoneluconi.betterauto.ui.CarIcon
import com.simoneluconi.betterauto.ui.CarIcons
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simoneluconi.betterauto.audio.ShizukuAudio
import com.simoneluconi.betterauto.projection.Projection
import com.simoneluconi.betterauto.projection.TouchMemory
import com.simoneluconi.betterauto.settings.ChoiceSetting
import com.simoneluconi.betterauto.settings.HomeMapMode
import com.simoneluconi.betterauto.settings.LauncherSettings
import com.simoneluconi.betterauto.settings.ListSetting
import com.simoneluconi.betterauto.settings.PhoneNote
import com.simoneluconi.betterauto.settings.ActionSetting
import com.simoneluconi.betterauto.settings.SettingItem
import com.simoneluconi.betterauto.settings.SettingsCatalog
import com.simoneluconi.betterauto.settings.SettingsCategory
import com.simoneluconi.betterauto.settings.SettingsSurface
import com.simoneluconi.betterauto.settings.UiSize
import com.simoneluconi.betterauto.ui.launcher.optionLabel
import com.simoneluconi.betterauto.ui.launcher.settingNote
import com.simoneluconi.betterauto.ui.launcher.settingValue
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.ui.theme.LocalCarColors
import com.simoneluconi.betterauto.ui.theme.WarningAmber

/** A page inside the phone's settings: a category or a list of one of its settings. */
private sealed interface SettingsPage {
    data class Category(val category: SettingsCategory) : SettingsPage
    data class Items(val key: String) : SettingsPage
}

/**
 * The car screen's settings on the phone: a short home with one row per category, each opening its page
 * ([SettingsCatalog] plus the phone-only [PhoneSettingsSections]). [start] opens straight on a category
 * (the home page's shortcuts): Back then leaves.
 */
@Composable
fun PhoneSettingsPage(onBack: () -> Unit, start: SettingsCategory? = null) {
    val context = LocalContext.current
    val settings = remember { LauncherSettings.get(context) }
    // Saved as text: survives the activity being recreated
    var path by rememberSaveable { mutableStateOf(start?.let { "c:${it.name}" } ?: "") }
    val page = decode(path)
    fun up() {
        path = when (page) {
            null -> return onBack()
            is SettingsPage.Category -> if (start != null) return onBack() else ""
            is SettingsPage.Items -> categoryOf(page.key)?.let { "c:${it.name}" } ?: ""
        }
    }
    BackHandler { up() }
    // Each page keeps where it was scrolled to: back lands where the driver left it, not at the top
    val scrolls = remember { HashMap<String, ScrollState>() }
    val title = when (page) {
        null -> stringResource(R.string.phone_settings_title)
        is SettingsPage.Category -> stringResource(page.category.title)
        is SettingsPage.Items -> SettingsCatalog.all.firstOrNull { it.key == page.key }?.let { stringResource(it.title) }.orEmpty()
    }
    key(path) {
        PhonePage(title, onBack = ::up, scroll = scrolls.getOrPut(path) { ScrollState(0) }) {
            when (page) {
                null -> SettingsHome(settings) { path = "c:${it.name}" }
                is SettingsPage.Category -> CategoryPage(page.category, settings) { path = "l:${it.key}" }
                is SettingsPage.Items -> Unit
            }
        }
    }
}

private fun decode(path: String): SettingsPage? = when {
    path.startsWith("c:") -> SettingsCategory.entries.firstOrNull { it.name == path.drop(2) }?.let { SettingsPage.Category(it) }
    path.startsWith("l:") -> SettingsPage.Items(path.drop(2))
    else -> null
}

private fun categoryOf(key: String) = SettingsCatalog.all.firstOrNull { it.key == key }?.category

/** A page of the phone app: back button, title, then [content] scrolling. */
@Composable
internal fun PhonePage(
    title: String,
    onBack: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalCarColors.current
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .verticalScrollWithBar(scroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                CarIcon(CarIcons.Back, colors.text, Modifier.size(24.dp))
            }
            CarLabel(title, 26.sp, colors.text, Modifier.weight(1f), weight = FontWeight.ExtraBold, shrinkToFit = true)
        }
        content()
    }
}

/** Clean Spotify car screen settings: home page element toggles + essential display controls. */
@Composable
private fun SettingsHome(settings: LauncherSettings, onOpen: (SettingsCategory) -> Unit) {
    val colors = LocalCarColors.current
    val showNextPlaying by settings.showHomeNextPlaying.collectAsStateWithLifecycle()
    val showCity by settings.showHomeCity.collectAsStateWithLifecycle()
    val showClock by settings.showHomeClock.collectAsStateWithLifecycle()
    val showTitle by settings.showHomeTitle.collectAsStateWithLifecycle()
    val showArtists by settings.showHomeArtists.collectAsStateWithLifecycle()
    val showProgressBar by settings.showHomeProgressBar.collectAsStateWithLifecycle()
    val showCallOverlay by settings.showCallOverlay.collectAsStateWithLifecycle()
    val homeArtRoundCorners by settings.homeArtRoundCorners.collectAsStateWithLifecycle()
    val playlistsTileView by settings.playlistsTileView.collectAsStateWithLifecycle()
    val carBgColor by settings.carBgColor.collectAsStateWithLifecycle()
    val nextPlayingBgColor by settings.nextPlayingBgColor.collectAsStateWithLifecycle()
    val nextPlayingTextColor by settings.nextPlayingTextColor.collectAsStateWithLifecycle()
    val digitalVibrance by settings.digitalVibrance.collectAsStateWithLifecycle()
    val carBrightness by settings.carBrightness.collectAsStateWithLifecycle()

    CarLabel(stringResource(R.string.phone_settings_hint), 15.sp, colors.text2, Modifier.padding(horizontal = 4.dp), maxLines = 3)

    CarLabel("Home page elements", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 4.dp), weight = FontWeight.Bold)
    PhoneCard {
        PhoneSwitchLine(
            title = "Next playing",
            description = "Show the upcoming song bar on the home page",
            on = showNextPlaying,
        ) { settings.setShowHomeNextPlaying(!showNextPlaying) }
        PhoneLine()
        PhoneSwitchLine(
            title = "City & weather",
            description = "Show local city, weather icon and temperature",
            on = showCity,
        ) { settings.setShowHomeCity(!showCity) }
        PhoneLine()
        PhoneSwitchLine(
            title = "Clock",
            description = "Show the digital clock in the top-right corner",
            on = showClock,
        ) { settings.setShowHomeClock(!showClock) }
        PhoneLine()
        PhoneSwitchLine(
            title = "Song title",
            description = "Show the track title (hiding centers the rest)",
            on = showTitle,
        ) { settings.setShowHomeTitle(!showTitle) }
        PhoneLine()
        PhoneSwitchLine(
            title = "Artists / producers",
            description = "Show artists under the title (hiding centers the rest)",
            on = showArtists,
        ) { settings.setShowHomeArtists(!showArtists) }
        PhoneLine()
        PhoneSwitchLine(
            title = "Progress bar",
            description = "Show the song progress bar (hiding centers the rest)",
            on = showProgressBar,
        ) { settings.setShowHomeProgressBar(!showProgressBar) }
        PhoneLine()
        PhoneSwitchLine(
            title = "Call display",
            description = "Show incoming & active calls (Phone, Messenger, WhatsApp…) info-only on the car screen",
            on = showCallOverlay,
        ) { settings.setShowCallOverlay(!showCallOverlay) }
        PhoneLine()
        ArtCornersChoiceRow(
            round = homeArtRoundCorners,
            onSelect = settings::setHomeArtRoundCorners,
        )
        PhoneLine()
        PlaylistLayoutChoiceRow(
            tiles = playlistsTileView,
            onSelect = settings::setPlaylistsTileView,
        )
    }

    CarLabel("Car UI colors", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 6.dp), weight = FontWeight.Bold)
    PhoneCard {
        ColorSwatchChoiceRow(
            title = "Background color",
            description = "Main car screen background (Black or Auto song tint)",
            selectedArgb = carBgColor,
            presets = CAR_BG_COLOR_PRESETS,
            allowAutoSong = true,
            onSelect = settings::setCarBgColor,
        )
        PhoneLine()
        ColorSwatchChoiceRow(
            title = "Next playing background",
            description = "Fill color of the Next playing bar (Auto follows each song's cover)",
            selectedArgb = nextPlayingBgColor,
            presets = NEXT_PLAYING_BG_PRESETS,
            allowAutoSong = true,
            onSelect = settings::setNextPlayingBgColor,
        )
        PhoneLine()
        ColorSwatchChoiceRow(
            title = "Next playing text color",
            description = "Text and icon color inside the Next playing bar (Auto follows each song's cover)",
            selectedArgb = nextPlayingTextColor,
            presets = NEXT_PLAYING_TEXT_PRESETS,
            allowAutoSong = true,
            onSelect = settings::setNextPlayingTextColor,
        )
        PhoneLine()
        PercentSliderRow(
            title = "Brightness",
            description = "Dim for night driving or boost brightness on the car screen (30% – 150%)",
            percent = carBrightness,
            minVal = LauncherSettings.MIN_CAR_BRIGHTNESS,
            maxVal = LauncherSettings.MAX_CAR_BRIGHTNESS,
            defaultVal = LauncherSettings.DEFAULT_CAR_BRIGHTNESS,
            onChange = settings::setCarBrightness,
        )
        PhoneLine()
        PercentSliderRow(
            title = "Digital vibrance",
            description = "Boost or soften color saturation on the car screen (50% – 200%)",
            percent = digitalVibrance,
            minVal = LauncherSettings.MIN_DIGITAL_VIBRANCE,
            maxVal = LauncherSettings.MAX_DIGITAL_VIBRANCE,
            defaultVal = LauncherSettings.DEFAULT_DIGITAL_VIBRANCE,
            onChange = settings::setDigitalVibrance,
        )
    }

    val separateScaling by settings.separateScaling.collectAsStateWithLifecycle()
    val maxAlbumCover by settings.maxAlbumCover.collectAsStateWithLifecycle()
    val homeScale by settings.homeScalePercent.collectAsStateWithLifecycle()
    val drawerScale by settings.drawerScalePercent.collectAsStateWithLifecycle()
    val displayKeys = listOf("clock", "temperature_unit", "video_quality", "touch_forget")
    val displayItems = displayKeys.mapNotNull { key ->
        SettingsCatalog.all.firstOrNull { it.key == key && SettingsSurface.PHONE in it.surfaces }
    }
    CarLabel("Display", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 6.dp), weight = FontWeight.Bold)
    PhoneCard {
        PhoneCheckboxLine(
            title = "Max album cover size",
            description = "Always make the album cover as big as possible, leaving 20 px from the screen edges",
            checked = maxAlbumCover,
        ) { settings.setMaxAlbumCover(!maxAlbumCover) }
        PhoneLine()
        PhoneCheckboxLine(
            title = "Separate scaling",
            description = "Use different scale percentages for the home page and queue / playlists",
            checked = separateScaling,
        ) { settings.setSeparateScaling(!separateScaling) }
        PhoneLine()
        if (separateScaling) {
            UiScaleChoiceRow(
                title = "Home page scale",
                description = "Resize the player home screen (70% – 150%)",
                selectedPercent = homeScale,
                onSelectPercent = settings::setHomeScalePercent,
            )
            PhoneLine()
            UiScaleChoiceRow(
                title = "Queue & playlists scale",
                description = "Resize the queue and playlists screen (70% – 150%)",
                selectedPercent = drawerScale,
                onSelectPercent = settings::setDrawerScalePercent,
            )
        } else {
            UiScaleChoiceRow(
                title = "Screen scale",
                description = "Resize both home and queue / playlists together (70% – 150%)",
                selectedPercent = homeScale,
                onSelectPercent = settings::setUnifiedScalePercent,
            )
        }
        if (displayItems.isNotEmpty()) {
            PhoneLine()
            SettingRows(displayItems, settings) {}
        }
    }
}

@Composable
private fun PercentSliderRow(
    title: String,
    description: String,
    percent: Int,
    minVal: Int,
    maxVal: Int,
    defaultVal: Int,
    onChange: (Int) -> Unit,
) {
    val colors = LocalCarColors.current
    var trackWidthPx by remember { mutableIntStateOf(1) }

    fun fractionToPercent(x: Float): Int {
        val f = (x / trackWidthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        val raw = minVal + f * (maxVal - minVal)
        // Snap cleanly to 5% increments
        return (kotlin.math.round(raw / 5f).toInt() * 5).coerceIn(minVal, maxVal)
    }

    val fraction = ((percent - minVal).toFloat() / (maxVal - minVal)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CarLabel(title, 16.sp, colors.text, weight = FontWeight.Bold)
                CarLabel(description, 13.sp, colors.text2, maxLines = 2)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CarLabel("$percent%", 16.sp, colors.focus, weight = FontWeight.ExtraBold, tabularNumbers = true)
                if (percent != defaultVal) {
                    Chip("Reset", selected = false) { onChange(defaultVal) }
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(minVal, maxVal) {
                    detectTapGestures { offset -> onChange(fractionToPercent(offset.x)) }
                }
                .pointerInput(minVal, maxVal) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onChange(fractionToPercent(change.position.x))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val trackBg = colors.surface2
            val activeColor = colors.focus
            val neutralMark = colors.text2.copy(alpha = 0.5f)
            Canvas(Modifier.fillMaxWidth().height(32.dp)) {
                val trackH = 8.dp.toPx()
                val top = (size.height - trackH) / 2f
                val mid = size.height / 2f
                val r = CornerRadius(trackH / 2f, trackH / 2f)
                drawRoundRect(trackBg, Offset(0f, top), Size(size.width, trackH), r)
                // Subtle tick mark at defaultVal (100% neutral)
                val neutralX = size.width * ((defaultVal - minVal).toFloat() / (maxVal - minVal))
                drawCircle(neutralMark, radius = 3.dp.toPx(), center = Offset(neutralX, mid))
                val thumbX = (size.width * fraction).coerceIn(12.dp.toPx(), size.width - 12.dp.toPx())
                drawRoundRect(activeColor, Offset(0f, top), Size(thumbX, trackH), r)
                drawCircle(Color.White, radius = 12.dp.toPx(), center = Offset(thumbX, mid))
                drawCircle(activeColor, radius = 8.dp.toPx(), center = Offset(thumbX, mid))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtCornersChoiceRow(
    round: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(
            title = "Album cover & map corners",
            description = "Choose sharp square edges or rounded corners on the home screen",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Sharp", selected = !round) { onSelect(false) }
            Chip("Round", selected = round) { onSelect(true) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaylistLayoutChoiceRow(
    tiles: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(
            title = "Playlists view",
            description = "Display playlists as a list or as picture tiles with a square Play button",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("List", selected = !tiles) { onSelect(false) }
            Chip("Tiles", selected = tiles) { onSelect(true) }
        }
    }
}

/**
 * Dedicated Navigation tab: Shizuku pairing + short setup instructions, map application selector,
 * map display behavior, and touch calibration.
 */
@Composable
fun NavigationPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    val settings = remember { LauncherSettings.get(context) }

    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val shizukuChanges by ShizukuAudio.changes.collectAsStateWithLifecycle()
    val shizukuStep = remember(resumes, shizukuChanges) { shizukuMapsStep(context) }

    val mapsEnabled by settings.mapsEnabled.collectAsStateWithLifecycle()
    val homeMapMode by settings.homeMapMode.collectAsStateWithLifecycle()
    val mapAppPackage by settings.mapAppPackage.collectAsStateWithLifecycle()
    val mapTouchOffsetX by settings.mapTouchOffsetX.collectAsStateWithLifecycle()
    val mapTouchOffsetY by settings.mapTouchOffsetY.collectAsStateWithLifecycle()
    val mapTouchScaleX by settings.mapTouchScaleX.collectAsStateWithLifecycle()
    val mapTouchScaleY by settings.mapTouchScaleY.collectAsStateWithLifecycle()

    PhonePage(stringResource(R.string.nav_card_title), onBack = onBack) {
        CarLabel("Map settings", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 4.dp), weight = FontWeight.Bold)
        PhoneCard {
            PhoneSwitchLine(
                title = "Enable maps on car screen",
                description = "Turn off to hide the Maps button and disable maps on the car screen",
                on = mapsEnabled,
            ) { settings.setMapsEnabled(!mapsEnabled) }
            if (mapsEnabled) {
                PhoneLine()
                HomeMapModeChoiceRow(
                    selected = homeMapMode,
                    onSelect = settings::setHomeMapMode,
                )
                PhoneLine()
                MapAppChoiceRow(
                    selectedPackage = mapAppPackage,
                    onSelect = settings::setMapAppPackage,
                )
            }
        }

        CarLabel("Shizuku pairing", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 6.dp), weight = FontWeight.Bold)
        StepCard(shizukuStep)

        PhoneCard {
            CarLabel("How to pair & use Maps", 17.sp, colors.text, weight = FontWeight.Bold)
            val instructions = listOf(
                "1. Install the free Shizuku app (no root or PC needed).",
                "2. In phone Settings → Developer options, turn on Wireless debugging.",
                "3. Open Shizuku → Pairing, enter the 6-digit code, then go back and tap Start until it says running.",
                "4. Come back here and tap Allow.",
                "5. On the car screen: tap Maps to open in the cover slot, hold Maps for fullscreen, swipe right from the left edge to exit fullscreen, and swipe left from the right edge to go back.",
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in instructions) {
                    CarLabel(line, 14.sp, colors.text2, maxLines = 4, lineHeight = 20.sp)
                }
            }
        }

        CarLabel("Touch calibration", 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 6.dp), weight = FontWeight.Bold)
        PhoneCard {
            TouchCalibrationSection(
                offsetX = mapTouchOffsetX,
                offsetY = mapTouchOffsetY,
                scaleX = mapTouchScaleX,
                scaleY = mapTouchScaleY,
                onOffsetX = settings::setMapTouchOffsetX,
                onOffsetY = settings::setMapTouchOffsetY,
                onScaleX = settings::setMapTouchScaleX,
                onScaleY = settings::setMapTouchScaleY,
                onResetMapTouch = settings::resetMapTouchCalibration,
            )
        }
    }
}

private val CAR_BG_COLOR_PRESETS = listOf(
    "Black" to 0xFF000000.toInt(),
    "Charcoal" to 0xFF0D0F12.toInt(),
    "Midnight" to 0xFF07111F.toInt(),
    "Forest" to 0xFF06140C.toInt(),
    "Plum" to 0xFF140A1A.toInt(),
    "Wine" to 0xFF1A0A0D.toInt(),
    "Slate" to 0xFF14181E.toInt(),
)

private val NEXT_PLAYING_BG_PRESETS = listOf(
    "Dark green" to 0xFF0E351D.toInt(),
    "Charcoal" to 0xFF17191D.toInt(),
    "Deep blue" to 0xFF0D2438.toInt(),
    "Deep purple" to 0xFF241436.toInt(),
    "Deep red" to 0xFF361216.toInt(),
    "Dark amber" to 0xFF33240C.toInt(),
    "Black" to 0xFF000000.toInt(),
)

private val NEXT_PLAYING_TEXT_PRESETS = listOf(
    "Light green" to 0xFF86EFAC.toInt(),
    "White" to 0xFFFFFFFF.toInt(),
    "Light blue" to 0xFF7DD3FC.toInt(),
    "Gold" to 0xFFFDE047.toInt(),
    "Coral" to 0xFFFCA5A5.toInt(),
    "Lavender" to 0xFFD8B4FE.toInt(),
    "Orange" to 0xFFFDBA74.toInt(),
)

private fun formatHexColor(argb: Int): String = String.format("#%06X", argb and 0xFFFFFF)

private fun parseHexColor(input: String): Int? {
    val clean = input.trim().removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatchChoiceRow(
    title: String,
    description: String,
    selectedArgb: Int,
    presets: List<Pair<String, Int>>,
    allowAutoSong: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalCarColors.current
    val isAuto = allowAutoSong && selectedArgb == LauncherSettings.COLOR_AUTO_SONG
    val isPreset = !isAuto && presets.any { it.second == selectedArgb }
    var customOpen by remember(selectedArgb) { mutableStateOf(!isAuto && !isPreset) }
    val fallbackHex = presets.firstOrNull()?.second ?: 0xFF000000.toInt()
    var hexText by remember(selectedArgb) {
        mutableStateOf(formatHexColor(if (isAuto) fallbackHex else selectedArgb))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(title = title, description = description)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (allowAutoSong) {
                Chip("Auto (song)", selected = isAuto && !customOpen) {
                    customOpen = false
                    onSelect(LauncherSettings.COLOR_AUTO_SONG)
                }
            }
            for ((label, argb) in presets) {
                val selected = !isAuto && argb == selectedArgb && !customOpen
                val bg = if (selected) colors.focus else colors.surface2
                val fg = if (selected) Color.White else colors.text
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            customOpen = false
                            onSelect(argb)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                    )
                    CarLabel(label, 14.sp, fg, weight = if (selected) FontWeight.Bold else FontWeight.Medium)
                }
            }
            Chip(
                label = if (!isAuto && !isPreset) "Custom (${formatHexColor(selectedArgb)})" else "Custom",
                selected = customOpen || (!isAuto && !isPreset),
            ) {
                customOpen = true
                hexText = formatHexColor(if (isAuto) fallbackHex else selectedArgb)
            }
        }

        if (customOpen) {
            val parsed = parseHexColor(hexText)
            val previewColor = Color(parsed ?: if (isAuto) fallbackHex else selectedArgb)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(previewColor)
                        .border(2.dp, colors.line, CircleShape),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .border(1.dp, if (parsed != null) colors.focus else WarningAmber, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = hexText,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it == '#' || it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.take(7)
                            hexText = filtered.uppercase()
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(colors.focus),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { parsed?.let(onSelect) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Chip("Apply", selected = parsed != null) {
                    parsed?.let(onSelect)
                }
            }
            if (parsed == null) {
                CarLabel("Enter a 6-digit hex color like #0E351D", 12.sp, WarningAmber)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeMapModeChoiceRow(
    selected: HomeMapMode,
    onSelect: (HomeMapMode) -> Unit,
) {
    val options = listOf(
        HomeMapMode.OFF to "Off",
        HomeMapMode.WHEN_NAVIGATING to "When navigating",
        HomeMapMode.ALWAYS to "Always",
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(
            title = "Map instead of album cover",
            description = "Tap Maps to toggle in album slot, hold Maps for fullscreen, swipe right from left edge to exit fullscreen, swipe left from right edge to go back",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in options) {
                Chip(label, selected = value == selected) { onSelect(value) }
            }
        }
    }
}

private val KNOWN_MAP_APPS = listOf(
    "com.google.android.apps.maps" to "Google Maps",
    "com.waze" to "Waze",
    "pl.neptis.yanosik.mobi.android" to "Yanosik",
    "pl.aqurat.automapa" to "AutoMapa",
    "cz.seznam.mapy" to "Mapy.cz",
    "net.osmand" to "OsmAnd",
    "net.osmand.plus" to "OsmAnd+",
    "app.organicmaps" to "Organic Maps",
    "com.here.app.maps" to "HERE WeGo",
    "com.sygic.aura" to "Sygic",
    "com.tomtom.gplay.navapp" to "TomTom GO",
    "com.tomtom.speedcams.android.map" to "TomTom AmiGO",
    "com.generalmagic.magicearth" to "Magic Earth",
    "com.huawei.maps.app" to "Petal Maps",
    "ru.yandex.yandexmaps" to "Yandex Maps",
)

private data class InstalledAppChoice(val packageName: String, val label: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapAppChoiceRow(
    selectedPackage: String,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    var showAllAppsDialog by remember { mutableStateOf(false) }

    val allApps by produceState<List<InstalledAppChoice>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                    InstalledAppChoice(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }
    }

    val installedByPkg = remember(allApps) { allApps.associateBy { it.packageName } }
    val quickChoices = remember(installedByPkg, selectedPackage) {
        val list = mutableListOf<InstalledAppChoice>()
        for ((pkg, fallbackName) in KNOWN_MAP_APPS) {
            val installed = installedByPkg[pkg]
            if (installed != null) {
                list.add(installed)
            } else if (pkg == selectedPackage) {
                list.add(InstalledAppChoice(pkg, fallbackName))
            }
        }
        if (list.none { it.packageName == selectedPackage }) {
            val customLabel = installedByPkg[selectedPackage]?.label ?: selectedPackage
            list.add(InstalledAppChoice(selectedPackage, customLabel))
        }
        list
    }

    val currentLabel = installedByPkg[selectedPackage]?.label
        ?: KNOWN_MAP_APPS.firstOrNull { it.first == selectedPackage }?.second
        ?: selectedPackage

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(
            title = "Map application",
            description = "Selected: $currentLabel — choose which navigation app opens when you tap or hold Maps",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (choice in quickChoices) {
                Chip(choice.label, selected = choice.packageName == selectedPackage) {
                    onSelect(choice.packageName)
                }
            }
            Chip("Other app…", selected = false) {
                showAllAppsDialog = true
            }
        }
    }

    if (showAllAppsDialog) {
        Dialog(onDismissRequest = { showAllAppsDialog = false }) {
            val scroll = rememberScrollState()
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CarLabel("Choose map application", 20.sp, colors.text, weight = FontWeight.ExtraBold)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScrollWithBar(scroll),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (allApps.isEmpty()) {
                        CarLabel("Loading installed apps…", 15.sp, colors.text2)
                    } else {
                        for (app in allApps) {
                            val picked = app.packageName == selectedPackage
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (picked) colors.focus.copy(alpha = 0.2f) else colors.surface2)
                                    .clickable {
                                        onSelect(app.packageName)
                                        showAllAppsDialog = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    CarLabel(app.label, 16.sp, colors.text, weight = FontWeight.Bold, maxLines = 1)
                                    CarLabel(app.packageName, 12.sp, colors.text2, maxLines = 1)
                                }
                                if (picked) {
                                    CarIcon(CarIcons.Check, colors.focus, Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Chip("Close", selected = false) { showAllAppsDialog = false }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TouchCalibrationSection(
    offsetX: Int,
    offsetY: Int,
    scaleX: Int,
    scaleY: Int,
    onOffsetX: (Int) -> Unit,
    onOffsetY: (Int) -> Unit,
    onScaleX: (Int) -> Unit,
    onScaleY: (Int) -> Unit,
    onResetMapTouch: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PhoneTitleBlock(
            title = "Car touchscreen calibration",
            description = "Fix taps landing in the wrong place: run 2-point calibration directly on your car screen while connected",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Calibrate car screen", selected = true) {
                val active = Projection.active
                if (active != null) {
                    active.calibrate()
                    statusMessage = "Calibration targets opened on your car screen — tap both crosshairs."
                } else {
                    statusMessage = "Connect to your car first, then tap Calibrate car screen."
                }
            }
            Chip("Reset car touch", selected = false) {
                TouchMemory(context).forget()
                Projection.active?.forgetTouches()
                statusMessage = "Saved car touch calibration cleared."
            }
        }
        statusMessage?.let { msg ->
            CarLabel(msg, 13.sp, colors.focus, maxLines = 3, weight = FontWeight.SemiBold)
        }

        PhoneLine()
        PhoneTitleBlock(
            title = "Map touch fine-tuning",
            description = "Adjust if taps inside the mirrored map app are still slightly shifted or scaled (applies live)",
        )
        CalibrationStepperRow("Offset X", "${if (offsetX > 0) "+" else ""}$offsetX px", onMinus = { onOffsetX(offsetX - 5) }, onPlus = { onOffsetX(offsetX + 5) })
        CalibrationStepperRow("Offset Y", "${if (offsetY > 0) "+" else ""}$offsetY px", onMinus = { onOffsetY(offsetY - 5) }, onPlus = { onOffsetY(offsetY + 5) })
        CalibrationStepperRow("Scale X", "$scaleX%", onMinus = { onScaleX(scaleX - 1) }, onPlus = { onScaleX(scaleX + 1) })
        CalibrationStepperRow("Scale Y", "$scaleY%", onMinus = { onScaleY(scaleY - 1) }, onPlus = { onScaleY(scaleY + 1) })
        if (offsetX != 0 || offsetY != 0 || scaleX != 100 || scaleY != 100) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Chip("Reset map touch", selected = false, onClick = onResetMapTouch)
            }
        }
    }
}

@Composable
private fun CalibrationStepperRow(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val colors = LocalCarColors.current
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        CarLabel(label, 15.sp, colors.text, weight = FontWeight.SemiBold)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface2)
                    .clickable(onClick = onMinus),
                contentAlignment = Alignment.Center,
            ) {
                CarLabel("−", 20.sp, colors.text, weight = FontWeight.ExtraBold)
            }
            CarLabel(
                valueText,
                15.sp,
                colors.text,
                Modifier.widthIn(min = 66.dp),
                weight = FontWeight.Bold,
                tabularNumbers = true,
            )
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface2)
                    .clickable(onClick = onPlus),
                contentAlignment = Alignment.Center,
            ) {
                CarLabel("+", 20.sp, colors.text, weight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun PhoneCheckboxLine(
    title: String,
    description: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = LocalCarColors.current
    Row(
        Modifier.fillMaxWidth().rowHighlight(onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PhoneTitleBlock(title, description, null, Modifier.weight(1f))
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (checked) colors.focus else colors.surface2)
                .border(2.dp, if (checked) colors.focus else colors.line, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                CarIcon(CarIcons.Check, Color.White, Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UiScaleChoiceRow(
    title: String,
    description: String,
    selectedPercent: Int,
    onSelectPercent: (Int) -> Unit,
) {
    val colors = LocalCarColors.current
    val presets = listOf(70, 80, 90, 100, 110, 120, 135, 150)
    val isCustomValue = selectedPercent !in presets
    var customOpen by rememberSaveable(title) { mutableStateOf(isCustomValue) }
    var inputText by rememberSaveable(title) { mutableStateOf(selectedPercent.toString()) }
    var errorText by remember(title) { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedPercent) {
        if (!customOpen) inputText = selectedPercent.toString()
    }

    fun applyCustom() {
        val parsed = inputText.trim().toIntOrNull()
        if (parsed == null || parsed !in LauncherSettings.MIN_SCALE_PERCENT..LauncherSettings.MAX_SCALE_PERCENT) {
            errorText = "Enter a value between ${LauncherSettings.MIN_SCALE_PERCENT}% and ${LauncherSettings.MAX_SCALE_PERCENT}%"
            return
        }
        errorText = null
        onSelectPercent(parsed)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(title, description)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (preset in presets) {
                Chip("$preset%", selected = !customOpen && selectedPercent == preset) {
                    customOpen = false
                    errorText = null
                    inputText = preset.toString()
                    onSelectPercent(preset)
                }
            }
            val customLabel = if (isCustomValue) "Custom ($selectedPercent%)" else "Custom"
            Chip(customLabel, selected = customOpen || isCustomValue) {
                customOpen = !customOpen
                if (customOpen) {
                    inputText = selectedPercent.toString()
                    errorText = null
                }
            }
        }
        if (customOpen) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .border(1.dp, if (errorText != null) WarningAmber else colors.line, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.weight(1f)) {
                        if (inputText.isEmpty()) {
                            CarLabel("70 – 150", 16.sp, colors.text2)
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                inputText = digits
                                errorText = null
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.text,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            cursorBrush = SolidColor(colors.focus),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { applyCustom() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    CarLabel("%", 16.sp, colors.text2, weight = FontWeight.Bold)
                }
                PillButton("Apply", primary = true) { applyCustom() }
            }
            errorText?.let {
                CarLabel(it, 13.sp, WarningAmber, weight = FontWeight.Bold, maxLines = 2)
            }
        }
    }
}

/**
 * One category: its settings in a card, its phone-only sections, the options of its widgets (saying so
 * when a widget isn't on the home screen), then the rarely used ones under "More options".
 */
@Composable
private fun CategoryPage(category: SettingsCategory, settings: LauncherSettings, onOpenList: (ListSetting) -> Unit) {
    val colors = LocalCarColors.current
    val items = SettingsCatalog.items(category, SettingsSurface.PHONE)
    val sections = PhoneSettingsSections.all.filter { it.category == category }
    val main = items.filter { !it.more && it.widget == null }
    if (main.isNotEmpty()) PhoneCard { SettingRows(main, settings, onOpenList) }
    for (section in sections.filter { !it.more && it.widget == null }) SectionCard(section)

    val widgetItems = items.filter { !it.more && it.widget != null }
    val widgetSections = sections.filter { !it.more && it.widget != null }
    if (widgetItems.isNotEmpty() || widgetSections.isNotEmpty()) {
        CarLabel(stringResource(R.string.settings_widget_options), 17.sp, colors.text, Modifier.padding(start = 4.dp, top = 6.dp), weight = FontWeight.Bold)
        if (widgetItems.isNotEmpty()) PhoneCard { SettingRows(widgetItems, settings, onOpenList) }
        for (section in widgetSections) SectionCard(section)
    }

    val extraItems = items.filter { it.more }
    val extraSections = sections.filter { it.more }
    if (extraItems.isNotEmpty() || extraSections.isNotEmpty()) {
        var open by rememberSaveable { mutableStateOf(false) }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .clickable { open = !open }
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarLabel(stringResource(if (open) R.string.settings_less else R.string.settings_more), 16.sp, colors.text, Modifier.weight(1f), weight = FontWeight.Bold)
            CarIcon(CarIcons.Chevron, colors.text2, Modifier.size(22.dp).rotate(if (open) -90f else 90f))
        }
        if (open) {
            if (extraItems.isNotEmpty()) PhoneCard { SettingRows(extraItems, settings, onOpenList) }
            for (section in extraSections) SectionCard(section)
        }
    }
}

@Composable
private fun SettingRows(items: List<SettingItem>, settings: LauncherSettings, onOpenList: (ListSetting) -> Unit) {
    items.forEachIndexed { i, item ->
        if (i > 0) PhoneLine()
        val note = settingNote(item, settings)
        when (item) {
            is ChoiceSetting<*> -> if (item.isSwitch) PhoneSwitchRow(item, settings) else PhoneChoiceRow(item, settings)
            is ListSetting -> PhoneLinkRow(stringResource(item.title), stringResource(item.description), settingValue(item, settings), note) { onOpenList(item) }
            is PhoneNote -> Unit
            is ActionSetting -> PhoneActionRow(item, note)
        }
    }
}

/** A setting that is an action: its button on the right, saying so once done. */
@Composable
private fun PhoneActionRow(item: ActionSetting, note: String?) {
    val context = LocalContext.current
    var done by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhoneTitleBlock(stringResource(item.title), stringResource(item.description), note, Modifier.weight(1f))
        // A chip's pill: on the card's own color a plain one would not show
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(LocalCarColors.current.surface2)
                .clickable(enabled = !done) {
                    item.run(context, SettingsSurface.PHONE)
                    done = true
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            CarLabel(stringResource(if (done) item.done else item.button), 15.sp, LocalCarColors.current.text, weight = FontWeight.Bold)
        }
    }
}

/** A phone-only section: its title and description, then its own content, in a card. */
@Composable
private fun SectionCard(section: PhoneSettingsSection, notPlaced: Boolean = false) {
    PhoneCard {
        PhoneTitleBlock(
            stringResource(section.title), stringResource(section.description),
            if (notPlaced) stringResource(R.string.settings_widget_not_placed) else null,
        )
        section.Content()
    }
}

/** Title, the plain description under it, and a highlighted line when it doesn't apply right now. */
@Composable
internal fun PhoneTitleBlock(title: String, description: String, note: String? = null, modifier: Modifier = Modifier) {
    val colors = LocalCarColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        CarLabel(title, 16.sp, colors.text, weight = FontWeight.Bold, maxLines = 2)
        CarLabel(description, 14.sp, colors.text2, maxLines = 5, lineHeight = 19.sp)
        note?.let { CarLabel(it, 14.sp, colors.focus, weight = FontWeight.Bold, maxLines = 2) }
    }
}

@Composable
internal fun PhoneCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(LocalCarColors.current.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
internal fun PhoneLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalCarColors.current.line))
}

@Composable
private fun <T> PhoneSwitchRow(item: ChoiceSetting<T>, settings: LauncherSettings) {
    val value by item.state(settings).collectAsStateWithLifecycle()
    // Why the last tap did nothing, until the next one
    var refused by remember { mutableStateOf<Int?>(null) }
    PhoneSwitchLine(stringResource(item.title), stringResource(item.description), on = value == true, note = refused?.let { stringResource(it) }) {
        refused = item.options.firstOrNull { it.value != value }?.let { item.select(settings, it.value, SettingsSurface.PHONE) }
    }
}

/**
 * A whole row that reacts to a tap. Its highlight reaches [RowBleed] past the text on both sides: clipped
 * flush with the text, the rounded corners would cut the first letter of the last line.
 */
private fun Modifier.rowHighlight(onClick: () -> Unit): Modifier = this
    .layout { measurable, constraints ->
        val bleed = RowBleed.roundToPx()
        val wide = if (constraints.hasBoundedWidth) {
            constraints.copy(minWidth = constraints.minWidth + 2 * bleed, maxWidth = constraints.maxWidth + 2 * bleed)
        } else {
            constraints
        }
        val placeable = measurable.measure(wide)
        layout((placeable.width - 2 * bleed).coerceAtLeast(0), placeable.height) { placeable.place(-bleed, 0) }
    }
    .clip(RoundedCornerShape(16.dp))
    .clickable(onClick = onClick)
    .padding(horizontal = RowBleed)

private val RowBleed = 10.dp

/** On/off as one row: the whole row toggles. */
@Composable
internal fun PhoneSwitchLine(title: String, description: String, on: Boolean, note: String? = null, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().rowHighlight(onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PhoneTitleBlock(title, description, note, Modifier.weight(1f))
        PhoneSwitch(on)
    }
}

@Composable
internal fun PhoneSwitch(on: Boolean) {
    val colors = LocalCarColors.current
    Box(
        Modifier
            .size(width = 52.dp, height = 30.dp)
            .background(if (on) colors.focus else colors.surface2, RoundedCornerShape(50))
            .border(1.dp, if (on) colors.focus else colors.line, RoundedCornerShape(50))
            .padding(4.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(22.dp).background(if (on) Color.White else colors.text2, CircleShape))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PhoneChoiceRow(item: ChoiceSetting<T>, settings: LauncherSettings) {
    val selected by item.state(settings).collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PhoneTitleBlock(stringResource(item.title), stringResource(item.description))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in item.options) {
                Chip(optionLabel(option), selected = option.value == selected) {
                    item.select(settings, option.value, SettingsSurface.PHONE)
                }
            }
        }
    }
}

/** A row that opens a page, with its current value on the right. */
@Composable
internal fun PhoneLinkRow(title: String, description: String, value: String?, note: String? = null, onClick: () -> Unit) {
    val colors = LocalCarColors.current
    Row(
        Modifier.fillMaxWidth().rowHighlight(onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhoneTitleBlock(title, description, note, Modifier.weight(1f))
        value?.let { CarLabel(it, 15.sp, colors.text, Modifier.widthIn(max = 140.dp), weight = FontWeight.Bold, maxLines = 2) }
        CarIcon(CarIcons.Chevron, colors.text2, Modifier.size(22.dp))
    }
}

/** One item of a list: icon (or [leading]), name, a check when ticked; the whole row toggles. */
@Composable
internal fun PhoneTickRow(
    label: String,
    ticked: Boolean,
    icon: ImageBitmap? = null,
    leading: (@Composable () -> Unit)? = null,
    detail: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalCarColors.current
    Row(
        Modifier.fillMaxWidth().rowHighlight(onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when {
            icon != null -> Image(icon, contentDescription = null, modifier = Modifier.size(36.dp).clip(CircleShape))
            leading != null -> Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { leading() }
        }
        Column(Modifier.weight(1f)) {
            CarLabel(label, 16.sp, colors.text, weight = FontWeight.SemiBold, maxLines = 2)
            detail?.let { CarLabel(it, 13.sp, colors.text2, maxLines = 2) }
        }
        Box(
            Modifier
                .size(26.dp)
                .background(if (ticked) colors.focus else Color.Transparent, CircleShape)
                .border(2.dp, if (ticked) colors.focus else colors.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (ticked) CarIcon(CarIcons.Check, Color.White, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun Chip(label: String, selected: Boolean, icon: ImageBitmap? = null, onClick: () -> Unit) {
    val colors = LocalCarColors.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) colors.focus.copy(alpha = 0.22f) else colors.surface2)
            .clickable(onClick = onClick)
            .padding(start = if (icon != null) 6.dp else 16.dp, end = 16.dp, top = if (icon != null) 6.dp else 10.dp, bottom = if (icon != null) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(28.dp).clip(CircleShape)) }
        CarLabel(label, 15.sp, colors.text, weight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
    }
}
