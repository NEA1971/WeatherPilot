package io.github.nea1971.weatherpilot

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat

/** Alle Einstellungen von WeatherPilot (gespeichert in SharedPreferences). */
data class Settings(
    val locName: String = "",
    val locDetail: String = "",
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    val timezone: String = "",
    val tempUnit: String = "C",          // C, F
    val windUnit: String = "kmh",        // kmh, ms, mph, kn
    val pressureUnit: String = "mbar",   // mbar, hPa, inHg, mmHg
    val precipUnit: String = "mm",       // mm, in
    val use24h: Boolean = true,
    val slots: List<Param> = DEFAULT_SLOTS,
    val hourlyStep: Int = 3,             // 1 oder 3 Stunden
    val transparency: Int = 40,          // 0 = deckend, 100 = ganz durchsichtig
    val intervalMin: Int = 180,          // 30, 60, 120, 180, 360
    val wifiOnly: Boolean = false,
) {
    val hasLocation: Boolean get() = !lat.isNaN() && !lon.isNaN()

    val placeLabel: String
        get() = listOf(locName, locDetail).filter { it.isNotBlank() }.joinToString(", ")

    fun save(ctx: Context) {
        prefs(ctx).edit()
            .putString("locName", locName)
            .putString("locDetail", locDetail)
            .putString("lat", if (lat.isNaN()) "" else lat.toString())
            .putString("lon", if (lon.isNaN()) "" else lon.toString())
            .putString("timezone", timezone)
            .putString("tempUnit", tempUnit)
            .putString("windUnit", windUnit)
            .putString("pressureUnit", pressureUnit)
            .putString("precipUnit", precipUnit)
            .putBoolean("use24h", use24h)
            .putString("slots", slots.joinToString(",") { it.name })
            .putInt("hourlyStep", hourlyStep)
            .putInt("transparency", transparency)
            .putInt("intervalMin", intervalMin)
            .putBoolean("wifiOnly", wifiOnly)
            .apply()
    }

    companion object {
        val DEFAULT_SLOTS = listOf(Param.PRESSURE, Param.PRECIP, Param.SUNRISE, Param.SUNSET)

        fun prefs(ctx: Context): SharedPreferences =
            ctx.getSharedPreferences("weatherpilot", Context.MODE_PRIVATE)

        fun load(ctx: Context): Settings {
            val p = prefs(ctx)
            val d = Settings()
            val slots = p.getString("slots", null)
                ?.split(",")
                ?.mapNotNull { name -> Param.entries.firstOrNull { it.name == name } }
                ?.takeIf { it.size == 4 }
                ?: DEFAULT_SLOTS
            return Settings(
                locName = p.getString("locName", "") ?: "",
                locDetail = p.getString("locDetail", "") ?: "",
                lat = p.getString("lat", "")?.toDoubleOrNull() ?: Double.NaN,
                lon = p.getString("lon", "")?.toDoubleOrNull() ?: Double.NaN,
                timezone = p.getString("timezone", "") ?: "",
                tempUnit = p.getString("tempUnit", d.tempUnit) ?: d.tempUnit,
                windUnit = p.getString("windUnit", d.windUnit) ?: d.windUnit,
                pressureUnit = p.getString("pressureUnit", d.pressureUnit) ?: d.pressureUnit,
                precipUnit = p.getString("precipUnit", d.precipUnit) ?: d.precipUnit,
                use24h = p.getBoolean("use24h", DateFormat.is24HourFormat(ctx)),
                slots = slots,
                hourlyStep = p.getInt("hourlyStep", d.hourlyStep),
                transparency = p.getInt("transparency", d.transparency),
                intervalMin = p.getInt("intervalMin", d.intervalMin),
                wifiOnly = p.getBoolean("wifiOnly", d.wifiOnly),
            )
        }
    }
}

/** Zwischenspeicher für die zuletzt geladenen Wetterdaten. */
object WeatherCache {
    fun save(ctx: Context, json: String) {
        Settings.prefs(ctx).edit()
            .putString("weatherJson", json)
            .putLong("fetchedAt", System.currentTimeMillis())
            .apply()
    }

    fun json(ctx: Context): String? = Settings.prefs(ctx).getString("weatherJson", null)

    fun fetchedAt(ctx: Context): Long = Settings.prefs(ctx).getLong("fetchedAt", 0L)

    fun clear(ctx: Context) {
        Settings.prefs(ctx).edit().remove("weatherJson").remove("fetchedAt").apply()
    }

    fun load(ctx: Context): Weather? =
        json(ctx)?.let { runCatching { Weather.parse(it) }.getOrNull() }

    /** Zeitpunkt des letzten Abrufversuchs (auch erfolglos), gegen Endlosschleifen. */
    fun markAttempt(ctx: Context) {
        Settings.prefs(ctx).edit().putLong("lastAttempt", System.currentTimeMillis()).apply()
    }

    fun lastAttempt(ctx: Context): Long = Settings.prefs(ctx).getLong("lastAttempt", 0L)
}
