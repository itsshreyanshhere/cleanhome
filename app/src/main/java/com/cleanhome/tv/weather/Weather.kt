package com.cleanhome.tv.weather

import org.json.JSONObject
import kotlin.math.roundToInt

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, THUNDER, SNOW }

data class WeatherDay(val date: String, val code: Int, val high: Int, val low: Int)

data class Weather(
    val temp: Int,
    val code: Int,
    val isDay: Boolean,
    val high: Int,
    val low: Int,
    /** Days after today, oldest first. */
    val days: List<WeatherDay>,
    val fetchedAt: Long,
)

/** WMO weather interpretation codes, as returned by Open-Meteo. */
object WeatherCodes {
    fun sky(code: Int): Sky = when (code) {
        0 -> Sky.CLEAR
        1, 2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        51, 53, 55, 56, 57 -> Sky.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> Sky.RAIN
        71, 73, 75, 77, 85, 86 -> Sky.SNOW
        95, 96, 99 -> Sky.THUNDER
        else -> Sky.CLOUDY
    }

    fun label(code: Int, isDay: Boolean = true): String = when (code) {
        0 -> if (isDay) "Sunny" else "Clear"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61 -> "Light rain"
        63 -> "Rain"
        65 -> "Heavy rain"
        66, 67 -> "Freezing rain"
        80, 81 -> "Showers"
        82 -> "Heavy showers"
        71, 73, 75, 77, 85, 86 -> "Snow"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm, hail"
        else -> "—"
    }
}

object WeatherParser {
    /** Parses an Open-Meteo /v1/forecast response requested with current + daily fields. */
    fun parse(json: String, fetchedAt: Long): Weather {
        val root = JSONObject(json)
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val highs = daily.getJSONArray("temperature_2m_max")
        val lows = daily.getJSONArray("temperature_2m_min")
        val days = (0 until dates.length()).map {
            WeatherDay(dates.getString(it), codes.optInt(it), highs.optDouble(it).roundToInt(), lows.optDouble(it).roundToInt())
        }
        val today = days.firstOrNull()
        return Weather(
            temp = current.getDouble("temperature_2m").roundToInt(),
            code = current.optInt("weather_code"),
            isDay = current.optInt("is_day", 1) == 1,
            high = today?.high ?: 0,
            low = today?.low ?: 0,
            days = days.drop(1),
            fetchedAt = fetchedAt,
        )
    }
}
