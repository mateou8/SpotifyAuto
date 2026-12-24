package com.simoneluconi.betterauto.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleMapsNavMonitorTest {

    @Test
    fun parsesPolishAndEnglishDistances() {
        val m = GoogleMapsNavMonitor.parseDistance("250 m")
        assertNotNull(m)
        assertEquals(250.0, m!!.second, 0.1)

        val kmComma = GoogleMapsNavMonitor.parseDistance("1,2 km")
        assertNotNull(kmComma)
        assertEquals(1200.0, kmComma!!.second, 0.1)

        val shortKm = GoogleMapsNavMonitor.parseDistance("0,3 km · Zjazd")
        assertNotNull(shortKm)
        assertEquals(300.0, shortKm!!.second, 0.1)

        val ft = GoogleMapsNavMonitor.parseDistance("500 ft")
        assertNotNull(ft)
        assertEquals(152.4, ft!!.second, 0.5)
    }

    @Test
    fun triggersTurnAheadWithin500MetersOnly() {
        val close = GoogleMapsNavMonitor.parseNavFields(
            title = "250 m",
            text = "Skręć w prawo w ul. Marszałkowska",
            subText = "14 min · 8,2 km · 16:15",
        )
        assertEquals("250 m", close.distanceText)
        assertEquals("Skręć w prawo w ul. Marszałkowska", close.instruction)
        assertEquals("14 min · 8,2 km · 16:15", close.etaText)
        assertTrue(GoogleMapsNavMonitor.isTurnAhead(close.distanceMeters, close.instruction))

        val far = GoogleMapsNavMonitor.parseNavFields(
            title = "ul. Piłsudskiego",
            text = "4,5 km · Jedź prosto",
            subText = "12 min · 7,0 km",
        )
        assertEquals("4,5 km", far.distanceText)
        assertFalse(GoogleMapsNavMonitor.isTurnAhead(far.distanceMeters, far.instruction))

        val twoTurns = GoogleMapsNavMonitor.parseNavFields(
            title = "200 m",
            text = "Skręć w prawo w ul. Główna, następnie skręć w lewo w ul. Polna",
            subText = "8 min · 3,4 km",
        )
        assertEquals("Skręć w prawo w ul. Główna", twoTurns.instruction)
        assertEquals("skręć w lewo w ul. Polna", twoTurns.secondTurn)
    }

    @Test
    fun parsesRemoteViewsTextLinesWithTwoTurnsAndFiltersButtons() {
        val polish = GoogleMapsNavMonitor.parseNavLines(
            listOf(
                "250 m",
                "ul. Marszałkowska",
                "Następnie skręć w lewo w ul. Świętokrzyska",
                "14 min · 8,2 km · 16:15",
                "Zakończ nawigację",
                "Wycisz",
            ),
        )
        assertEquals("250 m", polish.distanceText)
        assertEquals(250.0, polish.distanceMeters!!, 0.1)
        assertEquals("ul. Marszałkowska", polish.instruction)
        assertEquals("skręć w lewo w ul. Świętokrzyska", polish.secondTurn)
        assertEquals("14 min · 8,2 km · 16:15", polish.etaText)

        val english = GoogleMapsNavMonitor.parseNavLines(
            listOf(
                "400 m · Main St",
                "Then turn right onto Oak Ave",
                "12 min · 5.4 km · 17:05",
                "Exit navigation",
            ),
        )
        assertEquals("400 m", english.distanceText)
        assertEquals("Main St", english.instruction)
        assertEquals("turn right onto Oak Ave", english.secondTurn)
        assertEquals("12 min · 5.4 km · 17:05", english.etaText)
    }
}
