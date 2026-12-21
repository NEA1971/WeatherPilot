package io.github.nea1971.weatherpilot

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Zugriff auf Open-Meteo (https://open-meteo.com): kostenlos, ohne Konto und ohne API-Schlüssel.
 * Wetterdaten: Open-Meteo.com, Lizenz CC BY 4.0.
 */
object OpenMeteo {
    private val USER_AGENT = "WeatherPilot/${BuildConfig.VERSION_NAME} (+https://github.com/NEA1971/WeatherPilot)"

    private const val CURRENT = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day," +
        "precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m," +
        "wind_gusts_10m,dew_point_2m,visibility"
    private const val HOURLY = "temperature_2m,weather_code,is_day,precipitation_probability"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset," +
        "precipitation_sum,precipitation_probability_max,uv_index_max"

    data class Place(
        val name: String,
        val admin1: String,
        val country: String,
        val lat: Double,
        val lon: Double,
        val timezone: String,
    ) {
        val detail: String get() = listOf(admin1, country).filter { it.isNotBlank() }.joinToString(", ")
    }

    /** Lädt die Vorhersage und gibt das (geprüfte) JSON zurück. Nicht im Haupt-Thread aufrufen. */
    fun fetchForecast(lat: Double, lon: Double): String {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=%s&hourly=%s&daily=%s&timezone=auto&forecast_days=6" +
                "&temperature_unit=celsius&wind_speed_unit=kmh&precipitation_unit=mm",
            lat, lon, CURRENT, HOURLY, DAILY,
        )
        val json = get(url)
        Weather.parse(json) // wirft, falls die Antwort unbrauchbar ist
        return json
    }

    /** Ortssuche über die Open-Meteo-Geocoding-API. Nicht im Haupt-Thread aufrufen. */
    fun searchPlaces(query: String, language: String): List<Place> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val lang = URLEncoder.encode(language, "UTF-8")
        val json = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=15&language=$lang&format=json")
        val arr = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Place(
                name = o.optString("name", ""),
                admin1 = o.optString("admin1", ""),
                country = o.optString("country", ""),
                lat = o.optDouble("latitude"),
                lon = o.optDouble("longitude"),
                timezone = o.optString("timezone", ""),
            )
        }
    }

    private fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 15_000
            con.readTimeout = 20_000
            con.setRequestProperty("User-Agent", USER_AGENT)
            con.setRequestProperty("Accept", "application/json")
            val code = con.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            return con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            con.disconnect()
        }
    }
}
