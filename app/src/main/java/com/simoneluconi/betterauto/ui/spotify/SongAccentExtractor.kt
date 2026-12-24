package com.simoneluconi.betterauto.ui.spotify

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.roundToInt

/**
 * Exact album-cover accent color extractor ported verbatim from mateou8/spotify-player (`tint()`):
 * 1. Downscales album art to 12x12.
 * 2. Picks the pixel maximizing `((mx ? (mx - mn) / mx : 0) * (mx / 255) + 0.05)`,
 *    defaulting to warm off-white `rgb(216, 210, 196)` (`#D8D2C4`).
 * 3. Boosts brightness by `k = max(1, 170 / max(r, g, b, 1))`, clamped to 255.
 */
object SongAccentExtractor {
    const val DEFAULT_ACCENT_ARGB: Int = 0xFFD8D2C4.toInt()
    val DEFAULT_ACCENT: Color = Color(DEFAULT_ACCENT_ARGB)
    private const val SAMPLE_GRID = 12

    fun extract(art: ImageBitmap?): Color {
        if (art == null) return DEFAULT_ACCENT
        val src = runCatching { art.asAndroidBitmap() }.getOrNull() ?: return DEFAULT_ACCENT
        return extractFromBitmap(src)
    }

    fun extractFromBitmap(src: Bitmap?): Color {
        if (src == null || src.width <= 0 || src.height <= 0) return DEFAULT_ACCENT
        val scaled = runCatching {
            val readable = if (src.config == Bitmap.Config.HARDWARE) {
                src.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                src
            }
            val tiny = Bitmap.createScaledBitmap(readable, SAMPLE_GRID, SAMPLE_GRID, true)
            if (readable !== src && readable !== tiny) readable.recycle()
            tiny
        }.getOrNull() ?: return DEFAULT_ACCENT

        val pixels = IntArray(SAMPLE_GRID * SAMPLE_GRID)
        scaled.getPixels(pixels, 0, SAMPLE_GRID, 0, 0, SAMPLE_GRID, SAMPLE_GRID)
        if (scaled !== src) scaled.recycle()
        return Color(extractFromPixels(pixels))
    }

    internal fun extractFromPixels(pixels: IntArray): Int {
        var bestR = 216
        var bestG = 210
        var bestB = 196
        var bestScore = -1.0
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            val score = (if (mx > 0) (mx - mn).toDouble() / mx else 0.0) * (mx / 255.0) + 0.05
            if (score > bestScore) {
                bestScore = score
                bestR = r
                bestG = g
                bestB = b
            }
        }
        val maxBest = maxOf(bestR, bestG, bestB, 1)
        val k = maxOf(1.0, 170.0 / maxBest)
        val outR = minOf(255, (bestR * k).roundToInt())
        val outG = minOf(255, (bestG * k).roundToInt())
        val outB = minOf(255, (bestB * k).roundToInt())
        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    /** Deep surface tint derived from the dynamic song accent (used for Auto Next Playing bar). */
    fun darkSurfaceFrom(accent: Color): Color = Color(
        red = accent.red * 0.18f,
        green = accent.green * 0.18f,
        blue = accent.blue * 0.18f,
        alpha = 1f,
    )

    /** Subtle ambient dark background tint derived from the song accent (used if Background is set to Auto). */
    fun ambientBackgroundFrom(accent: Color): Color = Color(
        red = accent.red * 0.09f,
        green = accent.green * 0.09f,
        blue = accent.blue * 0.09f,
        alpha = 1f,
    )

    /**
     * Full dynamic palette for the 3-second connect greeting splash, modeled on `hello-mateo.html`:
     * extracts the dominant color from the user's Spotify profile photo and pairs it with a harmonious
     * analogous hue (shifted -30 deg) for the drifting gradient orbs and spinning conic ring.
     */
    fun greetingPaletteFrom(avatar: ImageBitmap?): ProfileGreetingPalette {
        if (avatar == null) return DEFAULT_GREETING_PALETTE
        return greetingPaletteFromColor(extract(avatar))
    }

    internal fun greetingPaletteFromColor(primary: Color): ProfileGreetingPalette {
        val (h, rawS, _) = rgbToHsl(primary.red, primary.green, primary.blue)
        val monochrome = rawS < 0.14f
        val sat = if (monochrome) 0.08f else rawS.coerceIn(0.62f, 0.84f)
        val deepSat = if (monochrome) 0.08f else (sat * 1.05f).coerceAtMost(0.82f)
        val brightSat = if (monochrome) 0.10f else (sat * 1.25f).coerceAtMost(1.0f)
        val similarHue = (h - 30f + 360f) % 360f
        val pastelHue = (h + 10f) % 360f

        val bgTop = hslToColor(h, deepSat, 0.20f)
        val bgMid = hslToColor(h, deepSat, 0.105f)
        val bgBottom = Color(0xFF121212)
        val radialGlow = hslToColor(h, sat, 0.38f, alpha = 0.42f)
        val orbPrimary = hslToColor(h, sat, 0.46f, alpha = 0.58f)
        val orbSimilar = hslToColor(similarHue, deepSat, 0.28f, alpha = 0.58f)
        val ringBright = hslToColor(h, brightSat, 0.68f)
        val ringPastel = hslToColor(pastelHue, if (monochrome) 0.08f else (sat * 1.15f).coerceAtMost(1.0f), 0.83f)
        val ringAnalogous = hslToColor(similarHue, deepSat, 0.28f)

        return ProfileGreetingPalette(
            bgTop = bgTop,
            bgMid = bgMid,
            bgBottom = bgBottom,
            radialGlow = radialGlow,
            orbPrimary = orbPrimary,
            orbSimilar = orbSimilar,
            ringBright = ringBright,
            ringDark = bgTop,
            ringPastel = ringPastel,
            ringAnalogous = ringAnalogous,
        )
    }

    val DEFAULT_GREETING_PALETTE = ProfileGreetingPalette(
        bgTop = Color(0xFF590C0C),
        bgMid = Color(0xFF2F0707),
        bgBottom = Color(0xFF121212),
        radialGlow = Color(0x66A32121),
        orbPrimary = Color(0x94C4262E),
        orbSimilar = Color(0x947A1248),
        ringBright = Color(0xFFFF5A5F),
        ringDark = Color(0xFF590C0C),
        ringPastel = Color(0xFFFFB3A7),
        ringAnalogous = Color(0xFF7A1248),
    )

    internal fun rgbToHsl(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) * 0.5f
        val d = max - min
        if (d <= 0.0001f) return Triple(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return Triple((h % 360f + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    internal fun hslToColor(hDeg: Float, s: Float, l: Float, alpha: Float = 1f): Color {
        val h = ((hDeg % 360f) + 360f) % 360f
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

data class ProfileGreetingPalette(
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val radialGlow: Color,
    val orbPrimary: Color,
    val orbSimilar: Color,
    val ringBright: Color,
    val ringDark: Color,
    val ringPastel: Color,
    val ringAnalogous: Color,
)
