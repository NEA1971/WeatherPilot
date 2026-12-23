package io.github.nea1971.weatherpilot

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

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
    val recent: List<RecentPlace> = emptyList(),   // zuletzt verwendete Orte, neuester zuerst
    val locMode: String = LOC_OFF,                 // off, background, open
) {
    val hasLocation: Boolean get() = !lat.isNaN() && !lon.isNaN()

    val placeLabel: String
        get() = listOf(locName, locDetail).filter { it.isNotBlank() }.joinToString(", ")

    /** Ort wählen und vorne in die Liste der letzten Orte setzen (max. 5, ohne Doppelte). */
    fun withPlace(p: RecentPlace): Settings = copy(
        locName = p.name,
        locDetail = p.detail,
        lat = p.lat,
        lon = p.lon,
        timezone = p.timezone,
        recent = (listOf(p) + recent.filterNot { it.sameAs(p) }).take(MAX_RECENT),
    )

    /** Der aktuelle Ort als Eintrag für die Liste der letzten Orte. */
    fun currentAsRecent(): RecentPlace = RecentPlace(locName, locDetail, lat, lon, timezone)

    /** Diese Einstellungen, aber mit dem Ort aus [o]. */
    fun withPlaceOf(o: Settings): Settings = copy(
        locName = o.locName,
        locDetail = o.locDetail,
        lat = o.lat,
        lon = o.lon,
        timezone = o.timezone,
    )

    fun isCurrent(p: RecentPlace): Boolean = hasLocation && p.sameAs(lat, lon)

    /** Ältere Einstellungen ohne Liste: aktuellen Ort als ersten Eintrag übernehmen. */
    fun withCurrentInRecent(): Settings =
        if (!hasLocation || recent.any { isCurrent(it) }) this
        else copy(recent = (listOf(RecentPlace(locName, locDetail, lat, lon, timezone)) + recent).take(MAX_RECENT))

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
            .putString("recent", RecentPlace.toJson(recent))
            .putString("locMode", locMode)
            .apply()
    }

    companion object {
        const val MAX_RECENT = 5
        const val LOC_OFF = "off"
        const val LOC_BACKGROUND = "background"
        const val LOC_OPEN = "open"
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
                recent = RecentPlace.fromJson(p.getString("recent", null)),
                locMode = p.getString("locMode", LOC_OFF) ?: LOC_OFF,
            ).let { if (p.contains("recent")) it else it.withCurrentInRecent() }
        }
    }
}

/** Ein zuletzt verwendeter Ort. */
data class RecentPlace(
    val name: String,
    val detail: String,
    val lat: Double,
    val lon: Double,
    val timezone: String,
) {
    val label: String get() = listOf(name, detail).filter { it.isNotBlank() }.joinToString(", ")

    /** Stehen statt eines Ortsnamens nur Koordinaten da? */
    val nameMissing: Boolean get() = detail.isBlank() && (name.isBlank() || Coordinates.parse(name) != null)

    fun sameAs(la: Double, lo: Double): Boolean = abs(lat - la) < 0.001 && abs(lon - lo) < 0.001
    fun sameAs(o: RecentPlace): Boolean = sameAs(o.lat, o.lon)

    companion object {
        fun toJson(list: List<RecentPlace>): String {
            val arr = JSONArray()
            list.forEach {
                arr.put(
                    JSONObject()
                        .put("name", it.name)
                        .put("detail", it.detail)
                        .put("lat", it.lat)
                        .put("lon", it.lon)
                        .put("tz", it.timezone),
                )
            }
            return arr.toString()
        }

        fun fromJson(json: String?): List<RecentPlace> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    RecentPlace(
                        name = o.optString("name", ""),
                        detail = o.optString("detail", ""),
                        lat = o.getDouble("lat"),
                        lon = o.getDouble("lon"),
                        timezone = o.optString("tz", ""),
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

/** Zwischenspeicher für die zuletzt geladenen Wetterdaten und den Ort, zu dem sie gehören. */
object WeatherCache {
    /** Ort und Wetter gemeinsam in einem Schritt übernehmen. */
    fun commit(ctx: Context, json: String, place: RecentPlace, recent: List<RecentPlace>) {
        // Nachgeholten Ortsnamen auch in die Liste der letzten Orte übernehmen
        val list = recent.map { if (it.nameMissing && it.sameAs(place)) place else it }
        Settings.prefs(ctx).edit()
            .putString("locName", place.name)
            .putString("locDetail", place.detail)
            .putString("lat", place.lat.toString())
            .putString("lon", place.lon.toString())
            .putString("timezone", place.timezone)
            .putString("recent", RecentPlace.toJson(list))
            .putString("weatherJson", json)
            .putString("weatherPlace", RecentPlace.toJson(listOf(place)))
            .putLong("fetchedAt", System.currentTimeMillis())
            .putBoolean("failed", false)
            .apply()
    }

    /** Der Ort, zu dem das gespeicherte Wetter gehört (null bei Daten aus älteren Versionen). */
    fun place(ctx: Context): RecentPlace? =
        RecentPlace.fromJson(Settings.prefs(ctx).getString("weatherPlace", null)).firstOrNull()

    /** Ist der letzte Abruf fehlgeschlagen? */
    fun failed(ctx: Context): Boolean = Settings.prefs(ctx).getBoolean("failed", false)

    fun setFailed(ctx: Context, on: Boolean) {
        Settings.prefs(ctx).edit().putBoolean("failed", on).apply()
    }

    fun json(ctx: Context): String? = Settings.prefs(ctx).getString("weatherJson", null)

    fun fetchedAt(ctx: Context): Long = Settings.prefs(ctx).getLong("fetchedAt", 0L)

    fun load(ctx: Context): Weather? =
        json(ctx)?.let { runCatching { Weather.parse(it) }.getOrNull() }

    /** Zeitpunkt des letzten Abrufversuchs (auch erfolglos), gegen Endlosschleifen. */
    fun markAttempt(ctx: Context) {
        Settings.prefs(ctx).edit().putLong("lastAttempt", System.currentTimeMillis()).apply()
    }

    fun lastAttempt(ctx: Context): Long = Settings.prefs(ctx).getLong("lastAttempt", 0L)
}
