package com.simoneluconi.betterauto.ui.spotify

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongAccentExtractorTest {

    @Test
    fun emptyPixelsReturnWarmDefaultAccent() {
        assertEquals(0xFFD8D2C4.toInt(), SongAccentExtractor.extractFromPixels(IntArray(0)))
    }

    @Test
    fun picksMostVibrantPixelAndBoostsDarkColorsTo170() {
        // Gray pixels have score 0.05; dark saturated blue (0, 20, 85) has highest score and boosts by 170/85 = 2.0
        val gray = 0xFF808080.toInt()
        val darkBlue = 0xFF001455.toInt()
        val result = SongAccentExtractor.extractFromPixels(intArrayOf(gray, gray, darkBlue, gray))
        assertEquals(0xFF0028AA.toInt(), result)
    }

    @Test
    fun leavesBrightVibrantColorUnchanged() {
        // Already >= 170 max channel, so k = 1.0
        val brightCoral = 0xFFFA4632.toInt()
        val darkGray = 0xFF1A1A1A.toInt()
        val result = SongAccentExtractor.extractFromPixels(intArrayOf(darkGray, brightCoral))
        assertEquals(brightCoral, result)
    }

    @Test
    fun redProfileColorGeneratesDeepRedAndAnalogousPlumPalette() {
        val palette = SongAccentExtractor.greetingPaletteFromColor(Color(0xFFC4262E))
        // Primary orb stays red-dominant; analogous orb shifts ~30 deg toward magenta/plum (higher blue than green)
        assertTrue(palette.orbPrimary.red > palette.orbPrimary.blue * 2f)
        assertTrue(palette.orbSimilar.red > palette.orbSimilar.green)
        assertTrue(palette.orbSimilar.blue > palette.orbSimilar.green)
        // Top background is deeper dark red, mid is darker still
        assertTrue(palette.bgTop.red > palette.bgMid.red)
        assertEquals(Color(0xFF121212), palette.bgBottom)
    }
}
