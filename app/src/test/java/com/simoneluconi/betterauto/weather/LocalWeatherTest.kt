package com.simoneluconi.betterauto.weather

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalWeatherTest {
    @Test
    fun mapsWmoWeatherCodesToConditions() {
        assertEquals(WeatherCondition.CLEAR, LocalWeather.wmoToCondition(0))
        assertEquals(WeatherCondition.PARTLY_CLOUDY, LocalWeather.wmoToCondition(2))
        assertEquals(WeatherCondition.CLOUDY, LocalWeather.wmoToCondition(3))
        assertEquals(WeatherCondition.FOG, LocalWeather.wmoToCondition(45))
        assertEquals(WeatherCondition.RAIN, LocalWeather.wmoToCondition(61))
        assertEquals(WeatherCondition.SNOW, LocalWeather.wmoToCondition(73))
        assertEquals(WeatherCondition.STORM, LocalWeather.wmoToCondition(95))
    }

    @Test
    fun formatsTemperatureInCelsiusAndFahrenheit() {
        val snap = WeatherSnapshot("Warsaw", 20.0, WeatherCondition.CLEAR, isDay = true, updatedAtMs = 0L)
        assertEquals("20°", snap.formattedTemp(fahrenheit = false))
        assertEquals("68°", snap.formattedTemp(fahrenheit = true))
    }
}
