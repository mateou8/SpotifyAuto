package com.simoneluconi.betterauto.navigation

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.simoneluconi.betterauto.EventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GoogleMapsTurnState(
    val distanceText: String,
    val distanceMeters: Double?,
    val instruction: String,
    val secondTurn: String?,
    val etaText: String,
    val turnIcon: ImageBitmap?,
    /** True while a turn is within [GoogleMapsNavMonitor.TURN_AHEAD_METERS] (or immediately imminent). */
    val turnAhead: Boolean,
    /** True while holding the popup for a few seconds right after completing a turn. */
    val holdingAfterTurn: Boolean,
    val updatedAtElapsedMs: Long,
) {
    val shouldShowPopup: Boolean get() = turnAhead || holdingAfterTurn
}

/**
 * Passive, Shizuku-free observer for real Google Maps navigation notifications via [NotificationListenerService].
 * Automatically shows a turn-by-turn popup in place of the album cover whenever a turn is within 500 m,
 * and keeps it visible for 5 seconds after the turn completes before smoothly returning to album art.
 */
object GoogleMapsNavMonitor {
    const val MAPS_PACKAGE = "com.google.android.apps.maps"
    const val TURN_AHEAD_METERS = 500.0
    const val POST_TURN_HOLD_MS = 5_000L
    private const val ICON_PX = 256

    private val _turn = MutableStateFlow<GoogleMapsTurnState?>(null)
    val turn: StateFlow<GoogleMapsTurnState?> = _turn

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private var holdExpiryJob: Job? = null
    private var activeNavKey: String? = null
    private var holdUntilElapsedMs: Long = 0L
    private var lastTurnAhead = false
    private var lastInstruction = ""
    private var lastLoggedSummary = ""
    private var lastDebugSummary = ""

    internal fun onConnected(service: NotificationListenerService) {
        worker.launch {
            val active = runCatching { service.activeNotifications }.getOrNull().orEmpty()
            val mapsActive = active.filter { it.packageName == MAPS_PACKAGE }
            val navSbn = mapsActive
                .filter { isGoogleMapsNavNotification(it) }
                .maxByOrNull { navPriority(it) }
            if (navSbn != null) {
                handleNavNotification(service, navSbn)
            } else {
                mapsActive.firstOrNull { isOngoingNotification(it) }?.let { logDebugSnapshot(it, emptyList(), matched = false) }
                clearState()
            }
        }
    }

    internal fun onDisconnected() {
        worker.launch { clearState() }
    }

    internal fun onPosted(service: NotificationListenerService, sbn: StatusBarNotification) {
        if (sbn.packageName != MAPS_PACKAGE) return
        worker.launch {
            if (isGoogleMapsNavNotification(sbn)) {
                handleNavNotification(service, sbn)
            } else {
                if (isOngoingNotification(sbn)) {
                    logDebugSnapshot(sbn, emptyList(), matched = false)
                }
                if (sbn.key == activeNavKey) {
                    clearState()
                }
            }
        }
    }

    internal fun onRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName != MAPS_PACKAGE) return
        worker.launch {
            if (sbn.key == activeNavKey) {
                EventLog.log("Maps nav: navigation ended")
                clearState()
            }
        }
    }

    /** Allows the driver to tap the turn card to dismiss it early back to album art until the next turn. */
    fun dismissCurrentHold() {
        worker.launch {
            holdExpiryJob?.cancel()
            holdExpiryJob = null
            holdUntilElapsedMs = 0L
            val cur = _turn.value ?: return@launch
            if (cur.holdingAfterTurn && !cur.turnAhead) {
                _turn.value = cur.copy(holdingAfterTurn = false)
            }
        }
    }

    private fun clearState() {
        holdExpiryJob?.cancel()
        holdExpiryJob = null
        activeNavKey = null
        holdUntilElapsedMs = 0L
        lastTurnAhead = false
        lastInstruction = ""
        lastLoggedSummary = ""
        lastDebugSummary = ""
        _turn.value = null
    }

    private fun isOngoingNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        return sbn.isOngoing ||
            (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0
    }

    @Suppress("DEPRECATION")
    private fun navPriority(sbn: StatusBarNotification): Int {
        val n = sbn.notification ?: return 0
        var score = 0
        if (n.category == Notification.CATEGORY_NAVIGATION) score += 4
        if (isNavChannel(n.channelId)) score += 3
        if (n.bigContentView != null || n.contentView != null) score += 2
        return score
    }

    private fun isNavChannel(channelId: String?): Boolean {
        val ch = channelId?.lowercase().orEmpty()
        return ch.contains("nav") || ch.contains("guid") || ch.contains("turn") || ch.contains("route")
    }

    @Suppress("DEPRECATION")
    private fun isGoogleMapsNavNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != MAPS_PACKAGE) return false
        val n = sbn.notification ?: return false
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        if (!isOngoingNotification(sbn)) return false

        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val combined = "$title $text $sub"

        val isExplicitNav = n.category == Notification.CATEGORY_NAVIGATION || isNavChannel(n.channelId)
        if (!isExplicitNav && DOWNLOAD_HINT_REGEX.containsMatchIn(combined)) return false
        if (isExplicitNav) return true

        val hasNavAction = n.actions?.any { action ->
            val label = action?.title?.toString().orEmpty()
            NAV_ACTION_REGEX.containsMatchIn(label)
        } == true
        if (hasNavAction) return true

        // Modern Google Maps on Android 12-16 / Samsung One UI often renders live navigation inside a custom RemoteViews
        // with empty EXTRA_TITLE/EXTRA_TEXT and no CATEGORY_NAVIGATION.
        if (n.bigContentView != null || n.contentView != null) return true

        return parseDistance(combined) != null || ETA_HINT_REGEX.containsMatchIn(combined)
    }

    @Suppress("DEPRECATION")
    private suspend fun handleNavNotification(service: NotificationListenerService, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val extras = n.extras
        activeNavKey = sbn.key

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
            .orEmpty()

        val rvContent = if (n.bigContentView != null || n.contentView != null) {
            withContext(Dispatchers.Main) { extractRemoteViewsContent(service, n) }
        } else {
            RemoteViewsContent(emptyList(), null)
        }

        logDebugSnapshot(sbn, rvContent.texts, matched = true)

        val extrasParsed = parseNavFields(
            title = title,
            text = bigText.ifBlank { text },
            subText = subText,
            textLines = textLines,
        )
        val rvParsed = if (rvContent.texts.isNotEmpty()) parseNavLines(rvContent.texts) else null

        val parsed = mergeParsed(extrasParsed, rvParsed)
        val icon = extractTurnIcon(service, n) ?: rvContent.icon ?: _turn.value?.turnIcon
        val now = SystemClock.elapsedRealtime()

        val turnAhead = isTurnAhead(parsed.distanceMeters, parsed.instruction)
        val maneuverChanged = lastInstruction.isNotBlank() &&
            parsed.instruction.isNotBlank() &&
            !parsed.instruction.equals(lastInstruction, ignoreCase = true)

        if (turnAhead) {
            holdExpiryJob?.cancel()
            holdExpiryJob = null
            holdUntilElapsedMs = 0L
        } else if (lastTurnAhead || (maneuverChanged && now < holdUntilElapsedMs)) {
            holdUntilElapsedMs = now + POST_TURN_HOLD_MS
            scheduleHoldExpiry(holdUntilElapsedMs)
        }

        val holding = !turnAhead && now < holdUntilElapsedMs
        lastTurnAhead = turnAhead
        if (parsed.instruction.isNotBlank()) lastInstruction = parsed.instruction

        val summary = "dist='${parsed.distanceText}'(${parsed.distanceMeters?.toInt()}m) instr='${parsed.instruction}' next2='${parsed.secondTurn.orEmpty()}' eta='${parsed.etaText}'"
        if (summary != lastLoggedSummary) {
            lastLoggedSummary = summary
            EventLog.log("Maps nav: $summary")
        }

        _turn.value = GoogleMapsTurnState(
            distanceText = parsed.distanceText,
            distanceMeters = parsed.distanceMeters,
            instruction = parsed.instruction,
            secondTurn = parsed.secondTurn,
            etaText = parsed.etaText,
            turnIcon = icon,
            turnAhead = turnAhead,
            holdingAfterTurn = holding,
            updatedAtElapsedMs = now,
        )
    }

    @Suppress("DEPRECATION")
    private fun logDebugSnapshot(sbn: StatusBarNotification, rvTexts: List<String>, matched: Boolean) {
        val n = sbn.notification ?: return
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val actions = n.actions?.mapNotNull { it?.title?.toString()?.trim() }?.joinToString(",").orEmpty()
        val hasRv = (n.bigContentView != null) || (n.contentView != null)
        val msg = "matched=$matched cat=${n.category} ch=${n.channelId} rv=$hasRv title='$title' text='$text' sub='$sub' rvTexts=${rvTexts.take(5)} actions=[$actions]"
        if (msg != lastDebugSummary) {
            lastDebugSummary = msg
            EventLog.log("Maps debug: $msg")
        }
    }

    private data class RemoteViewsContent(
        val texts: List<String>,
        val icon: ImageBitmap?,
    )

    @Suppress("DEPRECATION")
    private fun extractRemoteViewsContent(service: NotificationListenerService, n: Notification): RemoteViewsContent {
        val mapsCtx = runCatching {
            service.createPackageContext(MAPS_PACKAGE, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrDefault(service)
        val collectedTexts = LinkedHashSet<String>()
        var bestIcon: ImageBitmap? = null

        fun inspect(rv: RemoteViews?) {
            if (rv == null) return
            val root = runCatching { rv.apply(mapsCtx, FrameLayout(mapsCtx)) }.getOrNull()
                ?: runCatching { rv.apply(service, FrameLayout(service)) }.getOrNull()
                ?: return
            walkView(root, collectedTexts) { img ->
                if (bestIcon == null) {
                    bestIcon = img
                }
            }
        }

        inspect(n.bigContentView)
        if (collectedTexts.isEmpty() || bestIcon == null) {
            inspect(n.contentView)
        }
        return RemoteViewsContent(collectedTexts.toList(), bestIcon)
    }

    private fun walkView(view: View, texts: LinkedHashSet<String>, onIcon: (ImageBitmap) -> Unit) {
        if (view.visibility != View.VISIBLE) return
        when (view) {
            is TextView -> {
                val raw = view.text?.toString()?.trim().orEmpty()
                if (raw.isNotBlank() && !isNavButtonLabel(raw)) {
                    texts.add(raw)
                }
            }
            is ImageView -> {
                val drawable = view.drawable
                if (drawable != null) {
                    val w = drawable.intrinsicWidth
                    val h = drawable.intrinsicHeight
                    if (w in 24..512 && h in 24..512) {
                        drawableToImageBitmap(drawable)?.let(onIcon)
                    }
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walkView(view.getChildAt(i), texts, onIcon)
            }
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap? = runCatching {
        val unwrapped: Drawable = if (drawable is AdaptiveIconDrawable) drawable.foreground ?: drawable else drawable
        val bmp = when (unwrapped) {
            is BitmapDrawable -> unwrapped.bitmap
            else -> unwrapped.toBitmap(ICON_PX, ICON_PX)
        }
        bmp?.asImageBitmap()
    }.getOrNull()

    private fun mergeParsed(extras: ParsedNavFields, rv: ParsedNavFields?): ParsedNavFields {
        if (rv == null) return extras
        val extrasEmpty = extras.distanceText.isBlank() && extras.instruction.isBlank()
        if (extrasEmpty) return rv
        return ParsedNavFields(
            distanceText = extras.distanceText.ifBlank { rv.distanceText },
            distanceMeters = extras.distanceMeters ?: rv.distanceMeters,
            instruction = extras.instruction.ifBlank { rv.instruction },
            secondTurn = extras.secondTurn ?: rv.secondTurn,
            etaText = extras.etaText.ifBlank { rv.etaText },
        )
    }

    private fun scheduleHoldExpiry(targetElapsedMs: Long) {
        holdExpiryJob?.cancel()
        holdExpiryJob = worker.launch {
            val wait = (targetElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(100L)
            delay(wait)
            val cur = _turn.value ?: return@launch
            if (!cur.turnAhead && SystemClock.elapsedRealtime() >= holdUntilElapsedMs) {
                holdUntilElapsedMs = 0L
                _turn.value = cur.copy(holdingAfterTurn = false)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractTurnIcon(context: Context, n: Notification): ImageBitmap? {
        n.getLargeIcon()?.let { decodeIcon(context, it)?.let { bmp -> return bmp } }
        val raw = runCatching { n.extras?.get(Notification.EXTRA_LARGE_ICON) }.getOrNull()
        when (raw) {
            is Icon -> decodeIcon(context, raw)?.let { return it }
            is Bitmap -> return raw.asImageBitmap()
        }
        (n.largeIcon as? Bitmap)?.let { return it.asImageBitmap() }
        return null
    }

    private fun decodeIcon(context: Context, icon: Icon): ImageBitmap? = runCatching {
        val loaded = icon.loadDrawable(context) ?: return@runCatching null
        val unwrapped: Drawable = if (loaded is AdaptiveIconDrawable) loaded.foreground ?: loaded else loaded
        val bmp = when (unwrapped) {
            is BitmapDrawable -> unwrapped.bitmap
            else -> unwrapped.toBitmap(ICON_PX, ICON_PX)
        }
        bmp?.asImageBitmap()
    }.getOrNull()

    internal data class ParsedNavFields(
        val distanceText: String,
        val distanceMeters: Double?,
        val instruction: String,
        val secondTurn: String?,
        val etaText: String,
    )

    internal fun parseNavFields(
        title: String,
        text: String,
        subText: String,
        textLines: List<String> = emptyList(),
    ): ParsedNavFields {
        // Split out an explicit second turn if Google Maps provides "Then ..." / "Następnie ..." or multiple lines
        val split = splitTwoTurns(text, textLines)
        val primaryText = split.first
        val secondTurn = split.second

        val titleDist = parseDistance(title)
        val textDist = parseDistance(primaryText)

        val chosenDist = titleDist ?: textDist
        val distanceText = chosenDist?.first.orEmpty()
        val distanceMeters = chosenDist?.second

        val rawInstruction = when {
            titleDist != null -> {
                val strippedTitle = stripDistancePrefix(title, titleDist.first)
                when {
                    primaryText.isNotBlank() && strippedTitle.isNotBlank() && !primaryText.equals(strippedTitle, ignoreCase = true) ->
                        "$strippedTitle · $primaryText"
                    primaryText.isNotBlank() -> primaryText
                    strippedTitle.isNotBlank() -> strippedTitle
                    else -> title
                }
            }
            textDist != null -> {
                val strippedText = stripDistancePrefix(primaryText, textDist.first)
                when {
                    title.isNotBlank() && strippedText.isNotBlank() && !title.equals(strippedText, ignoreCase = true) ->
                        "$title · $strippedText"
                    title.isNotBlank() -> title
                    strippedText.isNotBlank() -> strippedText
                    else -> primaryText
                }
            }
            else -> listOf(title, primaryText).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        }

        return ParsedNavFields(
            distanceText = distanceText,
            distanceMeters = distanceMeters,
            instruction = rawInstruction.trim(),
            secondTurn = secondTurn?.takeIf { it.isNotBlank() },
            etaText = subText.trim(),
        )
    }

    /**
     * Parses a flat list of visible TextView strings extracted from Google Maps' custom RemoteViews
     * (e.g. ["250 m", "ul. Marszałkowska", "Następnie skręć w lewo", "14 min · 8,2 km · 16:15"]).
     */
    internal fun parseNavLines(rawLines: List<String>): ParsedNavFields {
        val cleaned = rawLines
            .flatMap { it.lines() }
            .map { it.trim() }
            .filter { it.isNotBlank() && !isNavButtonLabel(it) }
            .distinct()

        if (cleaned.isEmpty()) {
            return ParsedNavFields("", null, "", null, "")
        }

        var etaText = ""
        val maneuverLines = mutableListOf<String>()
        for (line in cleaned) {
            if (etaText.isBlank() && isEtaLine(line)) {
                etaText = line
            } else {
                maneuverLines.add(line)
            }
        }

        var distanceText = ""
        var distanceMeters: Double? = null
        var secondTurn: String? = null
        val turn1Parts = mutableListOf<String>()

        for (line in maneuverLines) {
            val leadThen = LEADING_THEN_REGEX.find(line)
            if (leadThen != null) {
                val rest = line.substring(leadThen.range.last + 1).trim()
                if (rest.isNotBlank() && secondTurn == null) {
                    secondTurn = rest
                }
                continue
            }

            val inlineSplit = splitTwoTurns(line, emptyList())
            val primaryPart = inlineSplit.first
            if (inlineSplit.second != null && secondTurn == null) {
                secondTurn = inlineSplit.second
            }

            val dist = if (distanceText.isBlank()) parseDistance(primaryPart) else null
            if (dist != null) {
                distanceText = dist.first
                distanceMeters = dist.second
                val stripped = stripDistancePrefix(primaryPart, dist.first)
                if (stripped.isNotBlank()) turn1Parts.add(stripped)
            } else if (primaryPart.isNotBlank()) {
                if (turn1Parts.isEmpty()) {
                    turn1Parts.add(primaryPart)
                } else if (secondTurn == null) {
                    secondTurn = primaryPart
                }
            }
        }

        return ParsedNavFields(
            distanceText = distanceText,
            distanceMeters = distanceMeters,
            instruction = turn1Parts.joinToString(" · ").trim(),
            secondTurn = secondTurn?.takeIf { it.isNotBlank() },
            etaText = etaText.trim(),
        )
    }

    internal fun isNavButtonLabel(text: String): Boolean {
        val t = text.trim().lowercase()
        return t in NAV_BUTTON_LABELS
    }

    private fun isEtaLine(line: String): Boolean {
        if (LEADING_THEN_REGEX.containsMatchIn(line)) return false
        return ETA_HINT_REGEX.containsMatchIn(line)
    }

    private fun splitTwoTurns(text: String, textLines: List<String>): Pair<String, String?> {
        if (textLines.size >= 2) {
            return textLines[0] to textLines[1]
        }
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.size >= 2) {
            return lines[0] to lines[1]
        }
        val match = THEN_SPLIT_REGEX.find(text)
        if (match != null) {
            val first = text.substring(0, match.range.first).trim().trimEnd(',', '.', ';', '·', '-', '–')
            val second = text.substring(match.range.last + 1).trim()
            if (first.isNotBlank() && second.isNotBlank()) return first to second
        }
        return text to null
    }

    internal fun isTurnAhead(distanceMeters: Double?, instruction: String): Boolean {
        if (distanceMeters != null) return distanceMeters <= TURN_AHEAD_METERS
        // If Google Maps omits distance (e.g. "Turn right now" / "Jesteś u celu"), show when instruction is non-empty
        return instruction.isNotBlank()
    }

    internal fun parseDistance(input: String): Pair<String, Double>? {
        val match = DISTANCE_REGEX.find(input) ?: return null
        val numberStr = match.groupValues[1].replace(',', '.')
        val unit = match.groupValues[2].lowercase()
        val value = numberStr.toDoubleOrNull() ?: return null
        val meters = when (unit) {
            "km" -> value * 1_000.0
            "m" -> value
            "mi" -> value * 1_609.34
            "ft" -> value * 0.3048
            "yd" -> value * 0.9144
            else -> return null
        }
        val formatted = "${match.groupValues[1]} $unit"
        return formatted to meters
    }

    private fun stripDistancePrefix(source: String, distText: String): String {
        val match = DISTANCE_REGEX.find(source) ?: return source.trim()
        val stripped = (source.substring(0, match.range.first) + source.substring(match.range.last + 1))
            .trim()
            .trimStart('·', '-', '–', '—', ',', ':', ' ')
            .trimEnd('·', '-', '–', '—', ',', ':', ' ')
        return if (stripped.equals(distText, ignoreCase = true)) "" else stripped
    }

    private val DISTANCE_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(km|m|mi|ft|yd)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val THEN_SPLIT_REGEX = Regex(
        """(?:\s*[,·;–-]\s*|\s+)(?:then|następnie|potem|poi)\s+""",
        RegexOption.IGNORE_CASE,
    )

    private val LEADING_THEN_REGEX = Regex(
        """^(?:then|następnie|potem|poi)\b[\s,:·–-]*""",
        RegexOption.IGNORE_CASE,
    )

    private val ETA_HINT_REGEX = Regex("""\b(\d+\s*(min|godz\.?|h|hr))\b""", RegexOption.IGNORE_CASE)

    private val NAV_ACTION_REGEX = Regex(
        """\b(exit|zakończ|wyjdź|zamknij|stop|cancel|mute|wycisz)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val DOWNLOAD_HINT_REGEX = Regex(
        """\b(downloading|pobieranie|updating|aktualizacja|offline map|mapa offline)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val NAV_BUTTON_LABELS = setOf(
        "exit",
        "exit navigation",
        "zakończ",
        "zakończ nawigację",
        "wyjdź",
        "wyjdź z nawigacji",
        "zamknij",
        "mute",
        "unmute",
        "wycisz",
        "wyłącz wyciszenie",
        "re-center",
        "wyśrodkuj",
        "dismiss",
        "odrzuć",
        "maps",
        "mapy",
        "google maps",
    )
}
