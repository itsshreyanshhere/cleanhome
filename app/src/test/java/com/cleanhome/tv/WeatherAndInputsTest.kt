package com.cleanhome.tv

import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import com.cleanhome.tv.net.NetworkMonitor
import com.cleanhome.tv.system.InputOrdering
import com.cleanhome.tv.system.TvInputItem
import com.cleanhome.tv.watch.ContinueMerge
import com.cleanhome.tv.watch.WatchNextLogic
import com.cleanhome.tv.watch.WatchNextRow
import com.cleanhome.tv.weather.Sky
import com.cleanhome.tv.weather.WeatherCodes
import com.cleanhome.tv.weather.WeatherParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherAndInputsTest {
    private val sample = """
      {"latitude":12.97,"longitude":77.59,"timezone":"Asia/Kolkata",
       "current":{"time":"2026-12-16T13:00","temperature_2m":28.6,"weather_code":1,"is_day":1},
       "daily":{"time":["2026-12-16","2026-12-17","2026-12-18","2026-12-19","2026-12-20","2026-12-21","2026-12-22"],
                "weather_code":[1,3,2,45,61,95,0],
                "temperature_2m_max":[29.4,30.1,27.6,28.0,26.2,25.8,28.9],
                "temperature_2m_min":[19.6,17.2,16.5,17.0,18.4,18.1,16.2]}}
    """.trimIndent()

    @Test fun parsesOpenMeteo() {
        val w = WeatherParser.parse(sample, 123L)
        assertEquals(29, w.temp)
        assertEquals(1, w.code)
        assertEquals(29, w.high); assertEquals(20, w.low)
        assertEquals(6, w.days.size)
        assertEquals("2026-12-17", w.days.first().date)
        assertEquals(30, w.days.first().high)
        assertEquals(123L, w.fetchedAt)
    }

    @Test fun wmoCodes() {
        assertEquals(Sky.CLEAR, WeatherCodes.sky(0)); assertEquals("Sunny", WeatherCodes.label(0, true)); assertEquals("Clear", WeatherCodes.label(0, false))
        assertEquals(Sky.PARTLY, WeatherCodes.sky(2)); assertEquals("Partly cloudy", WeatherCodes.label(2))
        assertEquals(Sky.CLOUDY, WeatherCodes.sky(3))
        assertEquals(Sky.FOG, WeatherCodes.sky(45))
        assertEquals(Sky.RAIN, WeatherCodes.sky(81)); assertEquals("Showers", WeatherCodes.label(81))
        assertEquals(Sky.THUNDER, WeatherCodes.sky(95))
        assertEquals(Sky.CLOUDY, WeatherCodes.sky(1234))
    }

    private fun input(label: String, type: Int, tuner: Boolean = false) =
        TvInputItem(label, label, tuner, type, TvInputManager.INPUT_STATE_CONNECTED, "p")

    @Test fun inputsInFixedOrder() {
        val sorted = InputOrdering.sort(listOf(
            input("AV", TvInputInfo.TYPE_COMPOSITE), input("HDMI 10", TvInputInfo.TYPE_HDMI),
            input("Component", TvInputInfo.TYPE_COMPONENT), input("HDMI 2", TvInputInfo.TYPE_HDMI),
            input("Live TV", TvInputInfo.TYPE_TUNER, tuner = true), input("HDMI 1", TvInputInfo.TYPE_HDMI),
        )).map { it.label }
        assertEquals(listOf("Live TV", "HDMI 1", "HDMI 2", "HDMI 10", "Component", "AV"), sorted)
    }

    private fun row(pos: Long, dur: Long, s: String? = null, e: String? = null, t: String? = null) =
        WatchNextRow(1, "p", "Show", seasonNumber = s, episodeNumber = e, episodeTitle = t, positionMs = pos, durationMs = dur)

    @Test fun timeLeftLabels() {
        assertEquals("23 min left", WatchNextLogic.remainingLabel(row(22 * 60_000L, 45 * 60_000L)))
        assertEquals("1 h 12 min left", WatchNextLogic.remainingLabel(row(18 * 60_000L, 90 * 60_000L)))
        assertEquals("2 h left", WatchNextLogic.remainingLabel(row(60_000L, 121 * 60_000L)))
        assertEquals("1 min left", WatchNextLogic.remainingLabel(row(30_000L, 90_000L)))
        assertEquals("2 min left", WatchNextLogic.remainingLabel(row(30_000L, 100_000L))) // 70 s rounds up
        assertNull(WatchNextLogic.remainingLabel(row(0, 60 * 60_000L)))
        assertNull(WatchNextLogic.remainingLabel(row(59 * 60_000L + 30_000, 60 * 60_000L)))
        assertEquals("S1 E4 · The Long Rain · 23 min left",
            ContinueMerge.fromWatchNext(row(22 * 60_000L, 45 * 60_000L, "1", "4", "The Long Rain")).subtitle)
        assertNull(ContinueMerge.fromWatchNext(row(0, 0)).subtitle)
    }

    @Test fun ssidCleanup() {
        assertEquals("Home", NetworkMonitor.cleanSsid("\"Home\""))
        assertNull(NetworkMonitor.cleanSsid("<unknown ssid>"))
        assertNull(NetworkMonitor.cleanSsid(""))
        assertNull(NetworkMonitor.cleanSsid(null))
    }
}
