package com.cleanhome.tv.weather

import android.content.Context
import com.cleanhome.tv.core.safely
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.HttpURLConnection
import java.net.URL

/**
 * Weather for Bangalore, fixed (no location lookup). One small request to Open-Meteo (free, no account, no key)
 * at most once an hour; the last forecast is kept so the card still shows when the internet is down.
 */
class WeatherRepository(context: Context) {
    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    private val _weather = MutableStateFlow(cached())
    val weather: StateFlow<Weather?> = _weather

    @Volatile var lastAttempt: Long = 0; private set
    @Volatile var lastError: String? = null; private set

    /** Fetches if the forecast is older than [maxAgeMs]. Blocking: call off the main thread. */
    fun refreshIfStale(maxAgeMs: Long = 60 * 60 * 1000L) {
        val now = System.currentTimeMillis()
        val age = now - (_weather.value?.fetchedAt ?: 0)
        if (age < maxAgeMs || now - lastAttempt < 5 * 60 * 1000L) return
        lastAttempt = now
        try {
            val json = get(URL_BANGALORE)
            val w = WeatherParser.parse(json, now)
            prefs.edit().putString("json", json).putLong("at", now).apply()
            _weather.value = w
            lastError = null
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    private fun cached(): Weather? = safely("weather cache", null) {
        val json = prefs.getString("json", null) ?: return@safely null
        WeatherParser.parse(json, prefs.getLong("at", 0))
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "CleanHome-TV")
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val CITY = "Bangalore"
        const val URL_BANGALORE = "https://api.open-meteo.com/v1/forecast?latitude=12.9716&longitude=77.5946" +
            "&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min" +
            "&timezone=Asia%2FKolkata&forecast_days=7"
    }
}
