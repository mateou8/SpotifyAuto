package com.simoneluconi.betterauto.phone

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Person
import android.bluetooth.BluetoothManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.projection.Projection
import com.simoneluconi.betterauto.transport.wireless.WirelessConnector
import com.simoneluconi.betterauto.transport.wireless.WirelessState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class CallBannerPhase {
    RINGING,
    ACTIVE,
}

data class CallBannerState(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val callerName: String,
    val phase: CallBannerPhase,
    val avatar: ImageBitmap?,
    /** [SystemClock.elapsedRealtime] when the call became [CallBannerPhase.ACTIVE]. */
    val startedAtElapsedMs: Long,
) {
    val isDialer: Boolean
        get() = packageName in DIALER_PACKAGES || appLabel.equals("Phone", ignoreCase = true) ||
            appLabel.equals("Telefon", ignoreCase = true)

    val isMessenger: Boolean
        get() = packageName in MESSENGER_PACKAGES || appLabel.contains("messenger", ignoreCase = true)

    companion object {
        private val MESSENGER_PACKAGES = setOf(
            "com.facebook.orca",
            "com.facebook.mlite",
        )

        private val DIALER_PACKAGES = setOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.oneplus.dialer",
            "com.miui.dialer",
        )
    }
}

/**
 * Passive, read-only call observer fed by [com.simoneluconi.betterauto.media.MediaListenerService].
 * Detects regular phone calls as well as Messenger, WhatsApp, Telegram, Discord, Signal, etc.
 * purely from their Android call notifications — never intercepts audio, never launches any UI on
 * the phone screen, and never cancels or modifies the app's call notification.
 */
object CallBannerMonitor {
    private const val AVATAR_PX = 512
    private const val CALL_STYLE_TEMPLATE = "android.app.Notification\$CallStyle"
    private const val EXTRA_CALL_TYPE = "android.callType"
    private const val EXTRA_CALL_PERSON = "android.callPerson"
    private const val EXTRA_ANSWER_INTENT = "android.answerIntent"
    private const val EXTRA_DECLINE_INTENT = "android.declineIntent"
    private const val EXTRA_HANG_UP_INTENT = "android.hangUpIntent"
    private const val CALL_TYPE_INCOMING = 1
    private const val CALL_TYPE_ONGOING = 2
    private const val CALL_TYPE_SCREENING = 3

    private val _activeCall = MutableStateFlow<CallBannerState?>(null)
    val activeCall: StateFlow<CallBannerState?> = _activeCall

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val callsByKey = LinkedHashMap<String, CallBannerState>()

    @Volatile
    private var listenerService: NotificationListenerService? = null
    private var audioWatchJob: Job? = null
    private var lastObservedAudioMode = AudioManager.MODE_NORMAL
    private var didOverrideVoipAudio = false
    private var lastVoipRerouteAtMs = 0L

    /**
     * Messenger & Phone often cancel the incoming-call notification (which holds the caller photo)
     * and post a brand-new ongoing notification (without a photo) when you pick up.
     * Caching recent avatars and caller names per package/caller keeps the profile picture intact!
     */
    private val avatarByCaller = LinkedHashMap<String, ImageBitmap>()
    private val lastAvatarByPackage = HashMap<String, Pair<Long, ImageBitmap>>()
    private val lastCallerByPackage = HashMap<String, Pair<Long, String>>()
    private const val RECENT_CACHE_MS = 90_000L

    internal fun onConnected(service: NotificationListenerService) {
        listenerService = service
        worker.launch {
            callsByKey.clear()
            val active = runCatching { service.activeNotifications }.getOrNull().orEmpty()
            for (sbn in active) {
                parseCall(service, sbn)?.let { callsByKey[it.key] = it }
            }
            publish()
            syncAudioWatcher()
        }
    }

    internal fun onDisconnected() {
        listenerService = null
        worker.launch {
            audioWatchJob?.cancel()
            audioWatchJob = null
            callsByKey.clear()
            publish()
        }
    }

    internal fun onPosted(service: NotificationListenerService, sbn: StatusBarNotification) {
        listenerService = service
        worker.launch {
            val parsed = parseCall(service, sbn)
            if (parsed != null) {
                val prev = callsByKey[parsed.key]
                callsByKey[parsed.key] = parsed
                if (prev == null || prev.phase != parsed.phase) {
                    EventLog.log("Call monitor: ${parsed.phase.name.lowercase()} via ${parsed.appLabel} (${parsed.callerName})")
                }
                publish()
                syncAudioWatcher()
            } else if (callsByKey.remove(sbn.key) != null) {
                EventLog.log("Call monitor: ended (${sbn.packageName})")
                publish()
                syncAudioWatcher()
            }
        }
    }

    internal fun onRemoved(sbn: StatusBarNotification) {
        worker.launch {
            if (callsByKey.remove(sbn.key) != null) {
                EventLog.log("Call monitor: ended (${sbn.packageName})")
                publish()
                syncAudioWatcher()
            }
        }
    }

    /**
     * Watches [AudioManager.getMode] every 350ms ONLY while a call notification is active.
     * Catches the pickup transition (MODE_RINGTONE/MODE_NORMAL -> MODE_IN_CALL/MODE_IN_COMMUNICATION)
     * even when Messenger or the Dialer posts its notification slightly before AudioManager flips modes.
     */
    private fun syncAudioWatcher() {
        val hasCalls = callsByKey.isNotEmpty()
        if (!hasCalls) {
            audioWatchJob?.cancel()
            audioWatchJob = null
            if (didOverrideVoipAudio) {
                didOverrideVoipAudio = false
                lastVoipRerouteAtMs = 0L
                listenerService?.let { clearPhoneCallAudioOverride(it) }
            }
            return
        }
        listenerService?.let { maybeRouteActiveCallToPhone(it) }
        if (audioWatchJob?.isActive == true) return
        val svc = listenerService ?: return
        lastObservedAudioMode = currentAudioMode(svc)
        audioWatchJob = worker.launch {
            while (isActive && callsByKey.isNotEmpty()) {
                delay(350L)
                val service = listenerService ?: break
                val mode = currentAudioMode(service)
                if (mode != lastObservedAudioMode) {
                    EventLog.log("Call monitor: audio mode $lastObservedAudioMode -> $mode")
                    lastObservedAudioMode = mode
                    val active = runCatching { service.activeNotifications }.getOrNull().orEmpty()
                    val activeKeys = HashSet<String>(active.size)
                    for (sbn in active) {
                        activeKeys.add(sbn.key)
                        val parsed = parseCall(service, sbn)
                        if (parsed != null) {
                            val prev = callsByKey[parsed.key]
                            callsByKey[parsed.key] = parsed
                            if (prev == null || prev.phase != parsed.phase) {
                                EventLog.log("Call monitor: ${parsed.phase.name.lowercase()} via ${parsed.appLabel} (${parsed.callerName})")
                            }
                        } else {
                            callsByKey.remove(sbn.key)
                        }
                    }
                    callsByKey.keys.retainAll(activeKeys)
                    publish()
                }
                maybeRouteActiveCallToPhone(service)
            }
        }
    }

    /**
     * Never allow VoIP/Messenger (or Bluetooth-SCO) call audio to stay on the head unit's Bluetooth
     * (e.g. Orllo) while connected to BetterAuto: continuously monitors and switches off Orllo back
     * to the phone earpiece / wired headset (debounced 1.2 s), without interfering with other
     * Bluetooth earbuds or user-selected speakerphone.
     */
    @SuppressLint("MissingPermission")
    private fun maybeRouteActiveCallToPhone(context: Context) {
        val connectedToCar = Projection.active != null || WirelessConnector.status.value == WirelessState.Connected
        if (!connectedToCar) return
        val activeCall = callsByKey.values.firstOrNull { it.phase == CallBannerPhase.ACTIVE } ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastVoipRerouteAtMs < 1_200L) return

        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val mode = runCatching { audio.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        if (mode != AudioManager.MODE_IN_COMMUNICATION && mode != AudioManager.MODE_IN_CALL) return

        if (Build.VERSION.SDK_INT >= 31) {
            val current = runCatching { audio.communicationDevice }.getOrNull() ?: return
            val isBt = current.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || current.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            if (!isBt) return

            val available = runCatching { audio.availableCommunicationDevices }.getOrNull().orEmpty()
            val btDevices = available.filter {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            val carAddr = WirelessConnector.savedDevice(context)
            val carName = carAddr?.let { addr ->
                runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(addr)?.name }.getOrNull()
            }?.takeIf { it.isNotBlank() }

            val matchesCar = when {
                carAddr != null && current.address.equals(carAddr, ignoreCase = true) -> true
                carName != null && current.productName.toString().contains(carName, ignoreCase = true) -> true
                btDevices.size <= 1 -> true
                else -> false
            }
            if (!matchesCar) return

            val target = available.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            } ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?: return

            val ok = runCatching { audio.setCommunicationDevice(target) }.getOrDefault(false)
            @Suppress("DEPRECATION")
            runCatching {
                audio.isBluetoothScoOn = false
                audio.stopBluetoothSco()
            }
            if (ok) {
                didOverrideVoipAudio = true
                lastVoipRerouteAtMs = now
                EventLog.log("Call monitor: routed ${activeCall.appLabel} audio off car Bluetooth (${current.productName}) -> phone (${target.productName})")
            }
        } else {
            @Suppress("DEPRECATION")
            if (audio.isBluetoothScoOn) {
                runCatching {
                    audio.isBluetoothScoOn = false
                    audio.stopBluetoothSco()
                }
                didOverrideVoipAudio = true
                lastVoipRerouteAtMs = now
                EventLog.log("Call monitor: stopped Bluetooth SCO so ${activeCall.appLabel} stays on phone")
            }
        }
    }

    private fun clearPhoneCallAudioOverride(context: Context) {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching { context.getSystemService(AudioManager::class.java)?.clearCommunicationDevice() }
        }
    }

    private fun currentAudioMode(context: Context): Int = runCatching {
        context.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL
    }.getOrDefault(AudioManager.MODE_NORMAL)

    private fun publish() {
        // Prefer an ACTIVE call over a RINGING one if multiple notifications exist (e.g., telecom + VoIP)
        _activeCall.value = callsByKey.values.firstOrNull { it.phase == CallBannerPhase.ACTIVE }
            ?: callsByKey.values.lastOrNull()
    }

    private fun parseCall(service: NotificationListenerService, sbn: StatusBarNotification): CallBannerState? {
        val n = sbn.notification ?: return null
        if (sbn.packageName == service.packageName) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.category == Notification.CATEGORY_MISSED_CALL) return null

        val extras = n.extras ?: return null
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val isCallStyle = template == CALL_STYLE_TEMPLATE
        val isCallCategory = n.category == Notification.CATEGORY_CALL
        val isOngoing = (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0
        val hasFullScreen = n.fullScreenIntent != null
        val usesChronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val callType = extras.getInt(EXTRA_CALL_TYPE, -1)
        // IMPORTANT: Android's Notification.CallStyle.addExtras() writes EXTRA_ANSWER_INTENT, EXTRA_DECLINE_INTENT,
        // and EXTRA_HANG_UP_INTENT with NULL values when unused — so containsKey() is always true!
        // Always check for a non-null value instead of containsKey().
        @Suppress("DEPRECATION")
        val hasAnswerIntent = runCatching { extras.get(EXTRA_ANSWER_INTENT) != null }.getOrDefault(false)
        @Suppress("DEPRECATION")
        val hasDeclineIntent = runCatching { extras.get(EXTRA_DECLINE_INTENT) != null }.getOrDefault(false)
        @Suppress("DEPRECATION")
        val hasHangUpIntent = runCatching { extras.get(EXTRA_HANG_UP_INTENT) != null }.getOrDefault(false)
        val actionTitles = n.actions.orEmpty().mapNotNull { it.title?.toString()?.trim() }
        val audioMode = runCatching {
            service.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL
        }.getOrDefault(AudioManager.MODE_NORMAL)

        val titleRaw = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val textRaw = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        val isKnownVoip = sbn.packageName in KNOWN_CALL_APPS
        val phase = classifyCallPhase(
            isCallStyle = isCallStyle,
            isCallCategory = isCallCategory,
            isKnownVoip = isKnownVoip,
            isOngoing = isOngoing,
            hasFullScreen = hasFullScreen,
            usesChronometer = usesChronometer,
            callType = callType,
            hasAnswerIntent = hasAnswerIntent,
            hasDeclineIntent = hasDeclineIntent,
            hasHangUpIntent = hasHangUpIntent,
            audioMode = audioMode,
            actionTitles = actionTitles,
            title = titleRaw,
            text = textRaw,
        ) ?: return null

        val prevExisting = callsByKey[sbn.key]
        if (prevExisting == null || prevExisting.phase != phase) {
            EventLog.log(
                "Call debug [${sbn.packageName}]: phase=$phase style=$isCallStyle cat=${n.category} " +
                    "type=$callType chrono=$usesChronometer fs=$hasFullScreen ongoing=$isOngoing " +
                    "ans=$hasAnswerIntent dec=$hasDeclineIntent hang=$hasHangUpIntent audio=$audioMode " +
                    "title='$titleRaw' text='$textRaw' actions=$actionTitles"
            )
        }

        val person = extractCallPerson(extras)
        val personName = person?.name?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val appLabel = resolveAppLabel(service, sbn.packageName)
        val rawCallerName = personName
            ?: titleRaw.takeIf { it.isNotBlank() && !it.equals(appLabel, ignoreCase = true) && !isGenericCallLabel(it) }
            ?: textRaw.takeIf { it.isNotBlank() && !isGenericCallLabel(it) }
        val nowElapsed = SystemClock.elapsedRealtime()
        val cachedCaller = lastCallerByPackage[sbn.packageName]
            ?.takeIf { nowElapsed - it.first <= RECENT_CACHE_MS }
            ?.second
        val callerName = rawCallerName ?: cachedCaller ?: titleRaw.ifBlank { appLabel }
        if (rawCallerName != null) {
            lastCallerByPackage[sbn.packageName] = nowElapsed to rawCallerName
        }

        val prev = callsByKey[sbn.key]
        val callerCacheKey = "${sbn.packageName}|${callerName.lowercase()}"
        val directAvatar = extractAvatar(service, n, person)
        val avatar = when {
            directAvatar != null -> {
                avatarByCaller[callerCacheKey] = directAvatar
                if (avatarByCaller.size > 32) {
                    avatarByCaller.remove(avatarByCaller.keys.first())
                }
                lastAvatarByPackage[sbn.packageName] = nowElapsed to directAvatar
                directAvatar
            }
            prev?.avatar != null -> prev.avatar
            avatarByCaller[callerCacheKey] != null -> avatarByCaller[callerCacheKey]
            else -> lastAvatarByPackage[sbn.packageName]
                ?.takeIf { nowElapsed - it.first <= RECENT_CACHE_MS }
                ?.second
        }

        val startedAtElapsedMs = when {
            phase == CallBannerPhase.ACTIVE && usesChronometer && n.`when` > 0L -> {
                val ageMs = (System.currentTimeMillis() - n.`when`).coerceIn(0L, MAX_CALL_AGE_MS)
                nowElapsed - ageMs
            }
            phase == CallBannerPhase.ACTIVE && prev?.phase == CallBannerPhase.ACTIVE -> prev.startedAtElapsedMs
            phase == CallBannerPhase.ACTIVE -> nowElapsed
            else -> nowElapsed
        }

        return CallBannerState(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = appLabel,
            callerName = callerName,
            phase = phase,
            avatar = avatar,
            startedAtElapsedMs = startedAtElapsedMs,
        )
    }

    @Suppress("DEPRECATION")
    private fun extractCallPerson(extras: android.os.Bundle): Person? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(EXTRA_CALL_PERSON, Person::class.java)
        } else {
            extras.getParcelable(EXTRA_CALL_PERSON) as? Person
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun extractAvatar(context: Context, n: Notification, person: Person?): ImageBitmap? {
        // 1. CallStyle person icon
        person?.icon?.let { decodeIcon(context, it)?.let { bmp -> return bmp } }
        // 2. Standard large Icon (API 23+)
        n.getLargeIcon()?.let { decodeIcon(context, it)?.let { bmp -> return bmp } }
        // 3. Extras large icon (can be Icon or Bitmap depending on app / Android version)
        val extras = n.extras
        if (extras != null) {
            decodeExtraIconOrBitmap(context, extras, Notification.EXTRA_LARGE_ICON)?.let { return it }
            decodeExtraIconOrBitmap(context, extras, Notification.EXTRA_LARGE_ICON_BIG)?.let { return it }
            // 4. EXTRA_PEOPLE_LIST (used by Messenger, WhatsApp, and Dialer)
            val people = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java)
                } else {
                    extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                }
            }.getOrNull().orEmpty()
            for (p in people) {
                p?.icon?.let { decodeIcon(context, it)?.let { bmp -> return bmp } }
            }
        }
        // 5. MessagingStyle sender icon fallback
        val msgStyle = runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n) }.getOrNull()
        msgStyle?.messages?.lastOrNull()?.person?.icon?.toIcon(context)?.let {
            decodeIcon(context, it)?.let { bmp -> return bmp }
        }
        // 6. Legacy largeIcon Bitmap field
        (n.largeIcon as? Bitmap)?.let { return it.asImageBitmap() }
        return null
    }

    @Suppress("DEPRECATION")
    private fun decodeExtraIconOrBitmap(context: Context, extras: android.os.Bundle, key: String): ImageBitmap? {
        val raw = runCatching { extras.get(key) }.getOrNull() ?: return null
        return when (raw) {
            is Icon -> decodeIcon(context, raw)
            is Bitmap -> raw.asImageBitmap()
            else -> null
        }
    }

    private fun isGenericCallLabel(value: String): Boolean {
        val lower = value.trim().lowercase()
        return ONGOING_TEXT_HINTS.any { lower == it } ||
            INCOMING_TEXT_HINTS.any { lower == it } ||
            lower == "call" || lower == "połączenie"
    }

    private fun decodeIcon(context: Context, icon: Icon): ImageBitmap? = runCatching {
        val loaded = icon.loadDrawable(context) ?: return@runCatching null
        // Android 12+ CallStyle / Messenger often wraps avatars in AdaptiveIconDrawable (108dp canvas with 1.5x zoom/mask)
        // which cuts off the top & bottom of the caller's photo. Unwrap the raw foreground bitmap when available!
        val unwrapped: Drawable = if (loaded is AdaptiveIconDrawable) {
            loaded.foreground ?: loaded
        } else {
            loaded
        }
        val bmp = when (unwrapped) {
            is BitmapDrawable -> unwrapped.bitmap
            else -> {
                val iw = unwrapped.intrinsicWidth
                val ih = unwrapped.intrinsicHeight
                if (iw > 0 && ih > 0) {
                    val scale = AVATAR_PX.toFloat() / maxOf(iw, ih).toFloat()
                    val w = (iw * scale).toInt().coerceAtLeast(1)
                    val h = (ih * scale).toInt().coerceAtLeast(1)
                    unwrapped.toBitmap(w, h)
                } else {
                    unwrapped.toBitmap(AVATAR_PX, AVATAR_PX)
                }
            }
        }
        bmp?.asImageBitmap()
    }.getOrNull()

    private fun resolveAppLabel(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    /**
     * Pure classifier for call notifications across stock dialers, Samsung/Xiaomi dialers,
     * Messenger, WhatsApp, Telegram, Discord, Signal, etc. Returns null if not an active/ringing call.
     *
     * Strictly keeps pre-pickup calls (incoming ringing OR outgoing dialing before answer) in
     * [CallBannerPhase.RINGING] so the duration timer ONLY starts once the call is actually picked up.
     */
    internal fun classifyCallPhase(
        isCallStyle: Boolean,
        isCallCategory: Boolean,
        isKnownVoip: Boolean,
        isOngoing: Boolean,
        hasFullScreen: Boolean,
        usesChronometer: Boolean,
        callType: Int,
        hasAnswerIntent: Boolean,
        hasDeclineIntent: Boolean = false,
        hasHangUpIntent: Boolean = false,
        audioMode: Int = AudioManager.MODE_NORMAL,
        actionTitles: List<String>,
        title: String,
        text: String,
    ): CallBannerPhase? {
        val combinedText = "$title $text".lowercase()
        if (!isOngoing && !isCallStyle && MISSED_CALL_HINTS.any { it in combinedText }) return null

        val hasAnswerAction = hasAnswerIntent || hasDeclineIntent || actionTitles.any { a ->
            val lower = a.lowercase()
            ANSWER_ACTION_HINTS.any { it in lower }
        }
        val hasOngoingAction = hasHangUpIntent || actionTitles.any { a ->
            val lower = a.lowercase()
            ONGOING_ACTION_HINTS.any { it in lower }
        }
        val saysIncomingOrDialing = INCOMING_TEXT_HINTS.any { it in combinedText } ||
            CONNECTING_WORD_REGEX.containsMatchIn(combinedText)
        val isRingingAudio = audioMode == AudioManager.MODE_RINGTONE
        val isLiveAudio = audioMode == AudioManager.MODE_IN_CALL || audioMode == AudioManager.MODE_IN_COMMUNICATION

        val looksLikeCall = isCallStyle || isCallCategory ||
            (isKnownVoip && (isOngoing || hasFullScreen) && (hasAnswerAction || usesChronometer || hasOngoingAction))
        if (!looksLikeCall) return null

        // Non-ongoing CATEGORY_CALL without any call signals is usually a missed-call or reminder
        if (isCallCategory && !isCallStyle && !isOngoing && !hasFullScreen && !hasAnswerAction && !hasOngoingAction && !usesChronometer) {
            return null
        }

        // Definite RINGING / pre-pickup signals take priority so the timer NEVER starts before pickup:
        if (callType == CALL_TYPE_INCOMING || callType == CALL_TYPE_SCREENING) return CallBannerPhase.RINGING
        if (hasAnswerAction) return CallBannerPhase.RINGING
        if (isRingingAudio) return CallBannerPhase.RINGING
        if (saysIncomingOrDialing && !usesChronometer) return CallBannerPhase.RINGING

        // Definite ACTIVE (picked up) signals:
        // Note: many apps (e.g. Messenger, Samsung Phone) keep fullScreenIntent attached even after pickup
        // or omit EXTRA_SHOW_CHRONOMETER, so live call audio (MODE_IN_CALL / MODE_IN_COMMUNICATION) or
        // CALL_TYPE_ONGOING / hangUpIntent without answer buttons reliably means the call was picked up!
        if (usesChronometer) return CallBannerPhase.ACTIVE
        if (isLiveAudio) return CallBannerPhase.ACTIVE
        if (callType == CALL_TYPE_ONGOING) return CallBannerPhase.ACTIVE
        if (hasHangUpIntent) return CallBannerPhase.ACTIVE
        if (hasFullScreen) return CallBannerPhase.RINGING
        if (isOngoing && hasOngoingAction) return CallBannerPhase.ACTIVE
        if (isOngoing && ONGOING_TEXT_HINTS.any { it in combinedText }) return CallBannerPhase.ACTIVE

        // Still uncertain (e.g. ongoing ringing notification before chronometer starts): keep as RINGING
        return CallBannerPhase.RINGING
    }

    fun formatCallDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }

    private const val MAX_CALL_AGE_MS = 12L * 60 * 60 * 1000

    private val KNOWN_CALL_APPS = setOf(
        "com.facebook.orca",            // Messenger
        "com.facebook.mlite",           // Messenger Lite
        "com.whatsapp",                 // WhatsApp
        "com.whatsapp.w4b",             // WhatsApp Business
        "org.telegram.messenger",       // Telegram
        "org.telegram.messenger.web",
        "com.discord",                  // Discord
        "org.thoughtcrime.securesms",   // Signal
        "com.viber.voip",               // Viber
        "com.instagram.android",        // Instagram
        "com.snapchat.android",         // Snapchat
        "com.microsoft.teams",          // Microsoft Teams
        "com.google.android.apps.tachyon", // Google Meet / Duo
        "com.skype.raider",             // Skype
    )

    private val MISSED_CALL_HINTS = listOf(
        "missed call", "missed voice", "missed video",
        "nieodebrane", "nieodebrana", "połączenie nieodebrane",
        "chiamata persa",
    )

    private val ANSWER_ACTION_HINTS = listOf(
        "answer", "accept", "pick up", "decline", "reject",
        "odbierz", "przyjmij", "odrzuć",
        "rispondi", "rifiuta",
    )

    private val ONGOING_ACTION_HINTS = listOf(
        "hang up", "end call", "disconnect", "leave", "mute", "speaker", "hold",
        "rozłącz", "zakończ", "wycisz", "głośnik", "opuść",
        "termina", "chiudi", "muto",
    )

    private val CONNECTING_WORD_REGEX = Regex("(^|\\s)łączenie(\\s|\\.\\.\\.|…|$)")

    private val INCOMING_TEXT_HINTS = listOf(
        "incoming", "calling", "is calling", "ringing", "dialing", "connecting",
        "przychodzące", "dzwoni", "dzwonienie", "połączenie przychodzące", "wybieranie", "sygnał",
        "chiamata in arrivo", "sta chiamando",
    )

    private val ONGOING_TEXT_HINTS = listOf(
        "ongoing", "in call", "on call", "voice call", "video call", "call in progress", "tap to return",
        "trwa połączenie", "połączenie głosowe", "połączenie wideo", "w trakcie",
        "chiamata in corso",
    )
}
