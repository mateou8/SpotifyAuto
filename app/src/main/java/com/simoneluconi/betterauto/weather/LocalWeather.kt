package com.simoneluconi.betterauto.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import com.simoneluconi.betterauto.EventLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class WeatherCondition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    FOG,
    RAIN,
    SNOW,
    STORM,
}

data class WeatherSnapshot(
    val city: String,
    val tempC: Double,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val updatedAtMs: Long,
) {
    fun formattedTemp(fahrenheit: Boolean): String {
        val v = if (fahrenheit) tempC * 9.0 / 5.0 + 32.0 else tempC
        return "${v.roundToInt()}°"
    }
}

/**
 * Local city + live weather for the car display.
 * Uses the phone's LocationManager + Geocoder (with Open-Meteo reverse fallback) and Open-Meteo's
 * free forecast endpoint (no API key required). Refreshes only while the car UI is active.
 */
object LocalWeather {
    private val _snapshot = MutableStateFlow<WeatherSnapshot?>(null)
    val snapshot: StateFlow<WeatherSnapshot?> = _snapshot

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private var appContext: Context? = null
    private var activeUsers = 0
    private var pollJob: Job? = null
    private var locationManager: LocationManager? = null
    @Volatile
    private var latestLocation: Location? = null
    private var lastFetchedLocation: Location? = null
    private var lastFetchMs = 0L

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            latestLocation = location
            val prev = lastFetchedLocation
            if (prev == null || location.distanceTo(prev) >= MOVE_REFRESH_METERS) {
                scope.launch { refreshNow(force = false) }
            }
        }

        @Deprecated("Deprecated in Android API")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    fun checkPermission(context: Context): Boolean {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        _hasPermission.value = granted
        return granted
    }

    @SuppressLint("MissingPermission")
    fun acquire(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        activeUsers++
        if (!checkPermission(ctx)) return
        if (activeUsers == 1 || pollJob == null) {
            startUpdates(ctx)
        }
    }

    fun release() {
        activeUsers = (activeUsers - 1).coerceAtLeast(0)
        if (activeUsers > 0) return
        pollJob?.cancel()
        pollJob = null
        runCatching { locationManager?.removeUpdates(locationListener) }
        locationManager = null
    }

    fun forceRefresh(context: Context) {
        appContext = context.applicationContext
        if (!checkPermission(context)) return
        scope.launch { refreshNow(force = true) }
    }

    @SuppressLint("MissingPermission")
    private fun startUpdates(context: Context) {
        val lm = context.getSystemService(LocationManager::class.java)
        locationManager = lm
        latestLocation = bestLastKnown(lm) ?: latestLocation
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31 && lm.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
        }
        for (provider in providers) {
            runCatching {
                lm.requestLocationUpdates(provider, LOCATION_INTERVAL_MS, LOCATION_MIN_DISTANCE_M, locationListener, Looper.getMainLooper())
            }
        }
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                if (latestLocation == null) {
                    latestLocation = bestLastKnown(lm)
                }
                refreshNow(force = false)
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun bestLastKnown(lm: LocationManager): Location? {
        val candidates = lm.getProviders(true).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }
        return candidates.maxByOrNull { it.time }
    }

    private suspend fun refreshNow(force: Boolean) {
        val ctx = appContext ?: return
        if (!checkPermission(ctx)) return
        val loc = latestLocation ?: locationManager?.let(::bestLastKnown)?.also { latestLocation = it } ?: return
        val now = System.currentTimeMillis()
        val prev = lastFetchedLocation
        val movedEnough = prev == null || loc.distanceTo(prev) >= MOVE_REFRESH_METERS
        if (!force && !movedEnough && now - lastFetchMs < CACHE_MS && _snapshot.value != null) return

        val weather = fetchOpenMeteo(loc.latitude, loc.longitude) ?: return
        val city = resolveCity(ctx, loc.latitude, loc.longitude)
            ?: _snapshot.value?.city
            ?: ""
        lastFetchMs = now
        lastFetchedLocation = loc
        _snapshot.value = WeatherSnapshot(
            city = city,
            tempC = weather.tempC,
            condition = wmoToCondition(weather.code),
            isDay = weather.isDay,
            updatedAtMs = now,
        )
    }

    private data class MeteoResult(val tempC: Double, val code: Int, val isDay: Boolean)

    private suspend fun fetchOpenMeteo(lat: Double, lon: Double): MeteoResult? = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${"%.4f".format(Locale.US, lat)}" +
            "&longitude=${"%.4f".format(Locale.US, lon)}&current=temperature_2m,weather_code,is_day&timezone=auto"
        runCatching {
            val request = Request.Builder().url(url).header("User-Agent", "BetterAuto-Spotify/1.0").build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val current = JSONObject(body).optJSONObject("current") ?: return@use null
                MeteoResult(
                    tempC = current.getDouble("temperature_2m"),
                    code = current.optInt("weather_code", 0),
                    isDay = current.optInt("is_day", 1) == 1,
                )
            }
        }.onFailure { EventLog.log("Weather: fetch failed (${it.message})") }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveCity(context: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        if (Geocoder.isPresent()) {
            val geocoder = Geocoder(context, Locale.getDefault())
            val fromAndroid = runCatching {
                geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()?.let { addr ->
                    addr.locality
                        ?: addr.subAdminArea
                        ?: addr.adminArea
                }
            }.getOrNull()
            if (!fromAndroid.isNullOrBlank()) return@withContext fromAndroid
        }
        // Fallback when platform Geocoder is unavailable (e.g. de-Googled phones)
        runCatching {
            val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&lat=${"%.4f".format(Locale.US, lat)}&lon=${"%.4f".format(Locale.US, lon)}"
            val req = Request.Builder().url(url).header("User-Agent", "BetterAuto-Spotify/1.0").build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string() ?: return@use null)
                val addr = json.optJSONObject("address") ?: return@use null
                addr.optString("city").ifBlank {
                    addr.optString("town").ifBlank {
                        addr.optString("village").ifBlank { addr.optString("municipality") }
                    }
                }.ifBlank { null }
            }
        }.getOrNull()
    }

    internal fun wmoToCondition(code: Int): WeatherCondition = when (code) {
        0 -> WeatherCondition.CLEAR
        1, 2 -> WeatherCondition.PARTLY_CLOUDY
        3 -> WeatherCondition.CLOUDY
        45, 48 -> WeatherCondition.FOG
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> WeatherCondition.RAIN
        71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
        95, 96, 99 -> WeatherCondition.STORM
        else -> WeatherCondition.PARTLY_CLOUDY
    }

    private const val LOCATION_INTERVAL_MS = 5 * 60 * 1000L
    private const val LOCATION_MIN_DISTANCE_M = 1_500f
    private const val MOVE_REFRESH_METERS = 3_000f
    private const val POLL_INTERVAL_MS = 10 * 60 * 1000L
    private const val CACHE_MS = 10 * 60 * 1000L
}
