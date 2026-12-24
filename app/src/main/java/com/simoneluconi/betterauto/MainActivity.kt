package com.simoneluconi.betterauto

import com.simoneluconi.betterauto.ui.verticalScrollWithBar
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.simoneluconi.betterauto.settings.LauncherSettings
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simoneluconi.betterauto.audio.CarAudio
import com.simoneluconi.betterauto.audio.ShizukuAudio
import com.simoneluconi.betterauto.aap.AapTls
import com.simoneluconi.betterauto.ui.CarIcon
import com.simoneluconi.betterauto.ui.CarIcons
import com.simoneluconi.betterauto.ui.theme.WarningAmber
import androidx.compose.ui.window.Dialog
import androidx.core.content.edit
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.simoneluconi.betterauto.ui.CarLabel
import com.simoneluconi.betterauto.settings.SettingsCategory
import com.simoneluconi.betterauto.ui.theme.CarTheme
import com.simoneluconi.betterauto.ui.theme.LocalCarColors

/** The app on the phone: connection status, a setup checklist, the car UI preview and the protocol log. */
class MainActivity : ComponentActivity() {
    /** A page asked for by whoever opened the app (the smart-home sign-in coming back). */
    private val openRequest = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest.value = intent.getStringExtra(EXTRA_OPEN)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Only when opened: recreated (a rotation) it stays on the page the user is on
        if (savedInstanceState == null) openRequest.value = intent?.getStringExtra(EXTRA_OPEN)
        ShizukuAudio.init(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            CarTheme(night = isSystemInDarkTheme(), album = null) {
                val initialPage = remember {
                    if (openRequest.value == null &&
                        LauncherSettings.get(this@MainActivity).lastConnectType.value == com.simoneluconi.betterauto.settings.ConnectType.WIRELESS
                    ) {
                        PhonePage.WIRELESS
                    } else {
                        PhonePage.HOME
                    }
                }
                var page by rememberSaveable { mutableStateOf(initialPage) }
                val request by openRequest
                LaunchedEffect(request) {
                    when (request) {
                        OPEN_SMART_HOME -> page = PhonePage.SMART_HOME
                        // The phone certificate and the updates are sections of Settings › Advanced
                        OPEN_CERTIFICATE, OPEN_UPDATES -> page = PhonePage.ADVANCED
                    }
                    openRequest.value = null
                }
                SelfSignedNotice(onImport = { page = PhonePage.ADVANCED })
                // Kept here, above the pages: coming back from settings finds the home page where it was
                val homeScroll = rememberScrollState()
                BackHandler(enabled = page != PhonePage.HOME) { page = PhonePage.HOME }
                when (page) {
                    PhonePage.HOME -> PhoneHome(
                        scroll = homeScroll,
                        onOpenNavigation = { page = PhonePage.NAVIGATION },
                        onOpenSetup = { page = PhonePage.SETUP },
                        onOpenWireless = { page = PhonePage.WIRELESS },
                        onOpenSettings = { page = PhonePage.SETTINGS },
                        onOpenCertificate = { page = PhonePage.ADVANCED },
                        onOpenLicences = { page = PhonePage.LICENCES },
                    )
                    PhonePage.NAVIGATION -> NavigationPage(onBack = { page = PhonePage.HOME })
                    PhonePage.LICENCES -> LicencesPage(onBack = { page = PhonePage.HOME })
                    PhonePage.SETUP -> SetupPage(onBack = { page = PhonePage.HOME })
                    PhonePage.WIRELESS -> WirelessPage(onBack = { page = PhonePage.HOME })
                    PhonePage.SETTINGS -> PhoneSettingsPage(onBack = { page = PhonePage.HOME })
                    // The home page's smart-home card is a shortcut to Settings › Smart home
                    PhonePage.SMART_HOME -> PhoneSettingsPage(onBack = { page = PhonePage.HOME }, start = SettingsCategory.SMART_HOME)
                    PhonePage.ADVANCED -> PhoneSettingsPage(onBack = { page = PhonePage.HOME }, start = SettingsCategory.ADVANCED)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
    }

    override fun onPause() {
        super.onPause()
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_SMART_HOME = "smart_home"
        const val OPEN_CERTIFICATE = "certificate"
        const val OPEN_UPDATES = "updates"
    }
}

private enum class PhonePage { HOME, NAVIGATION, SETUP, WIRELESS, SETTINGS, SMART_HOME, ADVANCED, LICENCES }

@Composable
private fun PhoneHome(
    scroll: ScrollState,
    onOpenNavigation: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenWireless: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCertificate: () -> Unit,
    onOpenLicences: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    val steps = rememberSteps()

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .verticalScrollWithBar(scroll)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CarLabel(stringResource(R.string.app_name), 32.sp, colors.text, weight = FontWeight.ExtraBold)
            CarLabel(stringResource(R.string.home_subtitle), 16.sp, colors.text2, maxLines = 2)
        }
        ConnectionCard()
        com.simoneluconi.betterauto.spotify.SpotifyPhoneCard()
        NavigationCard(onOpenNavigation)
        SetupCard(steps, onOpenSetup)
        WirelessCard(onOpenWireless)
        CertificateShortcutCard(onOpenCertificate)
        SettingsCard(onOpenSettings)

        PillButton(stringResource(R.string.action_preview), primary = true, modifier = Modifier.fillMaxWidth()) {
            context.startActivity(Intent(context, CarPreviewActivity::class.java))
        }
        LogCard()
        CarLabel(
            stringResource(R.string.licences_title), 15.sp, colors.focus,
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenLicences).padding(horizontal = 4.dp, vertical = 6.dp),
            weight = FontWeight.Bold,
        )
        Column(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/simoneluconi/BetterAuto")))
                    }
                }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CarLabel("Original author", 13.sp, colors.text2)
            CarLabel("github.com/simoneluconi/BetterAuto", 15.sp, colors.focus, weight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CertificateShortcutCard(onClick: () -> Unit) {
    val colors = LocalCarColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).background(colors.surface2, CircleShape), contentAlignment = Alignment.Center) {
            CarIcon(CarIcons.Lock, colors.text2, Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CarLabel(stringResource(R.string.settings_certificate_title), 18.sp, colors.text, weight = FontWeight.Bold)
            CarLabel("Import TLS certificate for your head unit", 15.sp, colors.text2, maxLines = 2)
        }
        CarIcon(CarIcons.Chevron, colors.text2, Modifier.size(22.dp))
    }
}

/**
 * Once, at the first start with a self-signed phone certificate (our development one): it works only with
 * head units that do not check it, and a factory one refusing the connection should not come as a surprise.
 * [onImport] opens the settings where a certificate of one's own is imported.
 */
@Composable
private fun SelfSignedNotice(onImport: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalCarColors.current
    val prefs = remember { context.getSharedPreferences(NOTICE_PREFS, Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (prefs.getBoolean(KEY_SELF_SIGNED_SHOWN, false)) return@LaunchedEffect
        show = withContext(Dispatchers.Default) { AapTls.selfSigned(context) == true }
    }
    if (!show) return
    val dismiss = {
        prefs.edit { putBoolean(KEY_SELF_SIGNED_SHOWN, true) }
        show = false
    }
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surface)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(44.dp).background(colors.surface2, CircleShape), contentAlignment = Alignment.Center) {
                    CarIcon(CarIcons.Lock, WarningAmber, Modifier.size(22.dp))
                }
                CarLabel(stringResource(R.string.self_signed_title), 20.sp, colors.text, Modifier.weight(1f), weight = FontWeight.Bold, maxLines = 2)
            }
            CarLabel(stringResource(R.string.self_signed_text), 15.sp, colors.text2, maxLines = 12, lineHeight = 21.sp)
            PillButton(stringResource(R.string.action_understood), primary = true, modifier = Modifier.fillMaxWidth(), onClick = dismiss)
            PillButton(stringResource(R.string.certificate_import), primary = false, modifier = Modifier.fillMaxWidth()) {
                dismiss()
                onImport()
            }
        }
    }
}

private const val NOTICE_PREFS = "phone_notices"
private const val KEY_SELF_SIGNED_SHOWN = "self_signed_shown"

@Composable
private fun ConnectionCard() {
    val colors = LocalCarColors.current
    var headUnit by remember { mutableStateOf(EventLog.status) }
    DisposableEffect(Unit) {
        val onLine: (String) -> Unit = {}
        val onStatus: (String?) -> Unit = { headUnit = it }
        EventLog.addListeners(onLine, onStatus)
        headUnit = EventLog.status
        onDispose { EventLog.removeListeners(onLine, onStatus) }
    }
    val connected = headUnit != null
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(if (connected) colors.focus.copy(alpha = 0.16f) else colors.surface)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.size(56.dp).background(if (connected) colors.focus else colors.surface2, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CarIcon(CarIcons.Car, if (connected) Color.White else colors.text2, Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CarLabel(
                stringResource(if (connected) R.string.home_connected else R.string.home_not_connected),
                20.sp, colors.text, weight = FontWeight.Bold,
            )
            CarLabel(headUnit ?: stringResource(R.string.home_plug_in), 15.sp, colors.text2, maxLines = 2)
        }
    }
}

/** Opens the Navigation page: Shizuku pairing, map application, map mode, and touch calibration. */
@Composable
private fun NavigationCard(onClick: () -> Unit) {
    val colors = LocalCarColors.current
    val context = LocalContext.current
    val settings = remember { LauncherSettings.get(context) }
    val mapsEnabled by settings.mapsEnabled.collectAsStateWithLifecycle()
    val mapPkg by settings.mapAppPackage.collectAsStateWithLifecycle()
    val shizukuChanges by ShizukuAudio.changes.collectAsStateWithLifecycle()
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val shizukuState = remember(shizukuChanges, resumes) { ShizukuAudio.state(context) }
    val shizukuReady = mapsEnabled && shizukuState == ShizukuAudio.State.READY
    val mapLabel = remember(context, mapPkg) {
        runCatching {
            val info = context.packageManager.getApplicationInfo(mapPkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault("Maps")
    }
    val statusText = when {
        !mapsEnabled -> "Maps disabled on car screen"
        shizukuState == ShizukuAudio.State.READY -> "$mapLabel · Shizuku ready"
        shizukuState == ShizukuAudio.State.NOT_ALLOWED -> "$mapLabel · Allow Shizuku"
        shizukuState == ShizukuAudio.State.NOT_RUNNING -> "$mapLabel · Start Shizuku"
        else -> "$mapLabel · Pair Shizuku"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).background(if (shizukuReady) colors.focus else colors.surface2, CircleShape), contentAlignment = Alignment.Center) {
            CarIcon(CarIcons.Map, if (shizukuReady) Color.White else colors.text2, Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CarLabel(stringResource(R.string.nav_card_title), 18.sp, colors.text, weight = FontWeight.Bold)
            CarLabel(statusText, 15.sp, colors.text2, maxLines = 2)
        }
        CarIcon(CarIcons.Chevron, colors.text2, Modifier.size(22.dp))
    }
}

/** Opens the car screen settings page. */
@Composable
private fun SettingsCard(onClick: () -> Unit) {
    val colors = LocalCarColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).background(colors.surface2, CircleShape), contentAlignment = Alignment.Center) {
            CarIcon(CarIcons.Settings, colors.text2, Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CarLabel(stringResource(R.string.phone_settings_title), 18.sp, colors.text, weight = FontWeight.Bold)
            CarLabel(stringResource(R.string.phone_settings_card), 15.sp, colors.text2, maxLines = 2)
        }
        CarIcon(CarIcons.Chevron, colors.text2, Modifier.size(22.dp))
    }
}

@Composable
private fun LogCard() {
    val colors = LocalCarColors.current
    var open by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<String>() }
    DisposableEffect(open) {
        if (!open) return@DisposableEffect onDispose { }
        lines.clear()
        lines.addAll(EventLog.snapshot().takeLast(MAX_LOG_LINES))
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val onLine: (String) -> Unit = { line ->
            main.post {
                lines.add(line)
                if (lines.size > MAX_LOG_LINES) lines.removeAt(0)
            }
        }
        val onStatus: (String?) -> Unit = {}
        EventLog.addListeners(onLine, onStatus)
        onDispose { EventLog.removeListeners(onLine, onStatus) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarLabel(stringResource(R.string.log_title), 18.sp, colors.text, Modifier.weight(1f), weight = FontWeight.Bold)
            CarLabel(stringResource(if (open) R.string.log_hide else R.string.log_show), 15.sp, colors.focus, weight = FontWeight.Bold)
        }
        DiagnosticLogButton()
        if (open) {
            val scroll = rememberScrollState()
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScrollWithBar(scroll)
                    .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
            ) {
                BasicText(
                    lines.joinToString("\n").ifEmpty { stringResource(R.string.log_empty) },
                    style = TextStyle(color = colors.text2, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp),
                )
            }
        }
    }
}

/** The whole log as a file for the share sheet, so a driver can send it to whoever looks into a problem. */
@Composable
private fun DiagnosticLogButton() {
    val colors = LocalCarColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
        CarLabel(stringResource(R.string.diagnostic_note), 15.sp, colors.text2, maxLines = 4)
        Spacer(Modifier.size(10.dp))
        PillButton(stringResource(if (preparing) R.string.diagnostic_preparing else R.string.diagnostic_send), primary = false) {
            if (preparing) return@PillButton
            preparing = true
            scope.launch {
                val share = withContext(Dispatchers.IO) {
                    runCatching { DiagnosticLog.shareIntent(context) }
                        .onFailure { EventLog.log("Diagnostic log: could not be made, $it") }
                        .getOrNull()
                }
                preparing = false
                share?.let { runCatching { context.startActivity(it) } }
            }
        }
    }
}

@Composable
internal fun PillButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalCarColors.current
    Box(
        modifier
            .widthIn(min = 88.dp)
            .clip(RoundedCornerShape(50))
            .background(if (primary) colors.focus else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        CarLabel(label, 15.sp, if (primary) Color.White else colors.text, weight = FontWeight.Bold)
    }
}

private const val MAX_LOG_LINES = 300

internal fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("command", text))
    // Android 13+ confirms copies itself
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}
