package io.github.nea1971.weatherpilot

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** Aktuelle Werte (immer metrisch: °C, km/h, hPa, mm, m). */
data class Current(
    val time: LocalDateTime?,
    val temp: Double,
    val feels: Double,
    val code: Int,
    val isDay: Boolean,
    val humidity: Double,
    val dewPoint: Double,
    val precip: Double,
    val cloudCover: Double,
    val pressure: Double,
    val windSpeed: Double,
    val windDir: Double,
    val gusts: Double,
    val visibility: Double,
)

data class Hour(
    val time: LocalDateTime,
    val temp: Double,
    val code: Int,
    val isDay: Boolean,
    val precipProb: Double,
)

data class Day(
    val date: LocalDate,
    val code: Int,
    val tMax: Double,
    val tMin: Double,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
    val precipSum: Double,
    val precipProb: Double,
    val uvMax: Double,
)

data class Weather(
    val timezone: String,
    val current: Current,
    val hourly: List<Hour>,
    val daily: List<Day>,
) {
    companion object {
        fun parse(json: String): Weather {
            val root = JSONObject(json)
            val tz = root.optString("timezone", "")

            val c = root.getJSONObject("current")
            val current = Current(
                time = parseDateTime(c.optString("time", "")),
                temp = c.num("temperature_2m"),
                feels = c.num("apparent_temperature"),
                code = c.optInt("weather_code", 0),
                isDay = c.optInt("is_day", 1) == 1,
                humidity = c.num("relative_humidity_2m"),
                dewPoint = c.num("dew_point_2m"),
                precip = c.num("precipitation"),
                cloudCover = c.num("cloud_cover"),
                pressure = c.num("pressure_msl"),
                windSpeed = c.num("wind_speed_10m"),
                windDir = c.num("wind_direction_10m"),
                gusts = c.num("wind_gusts_10m"),
                visibility = c.num("visibility"),
            )

            val h = root.getJSONObject("hourly")
            val hTime = h.getJSONArray("time")
            val hTemp = h.optJSONArray("temperature_2m")
            val hCode = h.optJSONArray("weather_code")
            val hDay = h.optJSONArray("is_day")
            val hProb = h.optJSONArray("precipitation_probability")
            val hourly = (0 until hTime.length()).mapNotNull { i ->
                val t = parseDateTime(hTime.optString(i)) ?: return@mapNotNull null
                Hour(
                    time = t,
                    temp = hTemp.num(i),
                    code = hCode?.optInt(i, 0) ?: 0,
                    isDay = (hDay?.optInt(i, 1) ?: 1) == 1,
                    precipProb = hProb.num(i),
                )
            }

            val d = root.getJSONObject("daily")
            val dTime = d.getJSONArray("time")
            val dCode = d.optJSONArray("weather_code")
            val dMax = d.optJSONArray("temperature_2m_max")
            val dMin = d.optJSONArray("temperature_2m_min")
            val dRise = d.optJSONArray("sunrise")
            val dSet = d.optJSONArray("sunset")
            val dSum = d.optJSONArray("precipitation_sum")
            val dProb = d.optJSONArray("precipitation_probability_max")
            val dUv = d.optJSONArray("uv_index_max")
            val daily = (0 until dTime.length()).mapNotNull { i ->
                val date = runCatching { LocalDate.parse(dTime.optString(i)) }.getOrNull()
                    ?: return@mapNotNull null
                Day(
                    date = date,
                    code = dCode?.optInt(i, 0) ?: 0,
                    tMax = dMax.num(i),
                    tMin = dMin.num(i),
                    sunrise = parseDateTime(dRise?.optString(i) ?: ""),
                    sunset = parseDateTime(dSet?.optString(i) ?: ""),
                    precipSum = dSum.num(i),
                    precipProb = dProb.num(i),
                    uvMax = dUv.num(i),
                )
            }
            return Weather(tz, current, hourly, daily)
        }

        private fun parseDateTime(s: String): LocalDateTime? =
            if (s.isBlank()) null else runCatching { LocalDateTime.parse(s) }.getOrNull()

        private fun JSONObject.num(key: String): Double =
            if (isNull(key)) Double.NaN else optDouble(key, Double.NaN)

        private fun JSONArray?.num(i: Int): Double =
            if (this == null || isNull(i)) Double.NaN else optDouble(i, Double.NaN)
    }
}
