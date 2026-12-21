package io.github.nea1971.weatherpilot

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Die frei wählbaren Werte für die vier Felder neben dem Windkompass. */
enum class Param(val shortRes: Int, val longRes: Int, val iconRes: Int) {
    PRESSURE(R.string.p_pressure_s, R.string.p_pressure, R.drawable.ic_p_pressure),
    PRECIP(R.string.p_precip_s, R.string.p_precip, R.drawable.ic_p_umbrella),
    PRECIP_PROB(R.string.p_precip_prob_s, R.string.p_precip_prob, R.drawable.ic_p_umbrella),
    SUNRISE(R.string.p_sunrise_s, R.string.p_sunrise, R.drawable.ic_p_sunrise),
    SUNSET(R.string.p_sunset_s, R.string.p_sunset, R.drawable.ic_p_sunset),
    HUMIDITY(R.string.p_humidity_s, R.string.p_humidity, R.drawable.ic_p_drop),
    DEW_POINT(R.string.p_dew_s, R.string.p_dew, R.drawable.ic_p_thermo),
    VISIBILITY(R.string.p_visibility_s, R.string.p_visibility, R.drawable.ic_p_eye),
    UV(R.string.p_uv_s, R.string.p_uv, R.drawable.ic_p_sun),
    CLOUDS(R.string.p_clouds_s, R.string.p_clouds, R.drawable.ic_p_cloud),
    GUSTS(R.string.p_gusts_s, R.string.p_gusts, R.drawable.ic_p_wind),
}

object Fmt {
    private const val DASH = "--"

    // ---------- Einheiten ----------

    fun temp(c: Double, s: Settings): String {
        if (c.isNaN()) return DASH
        val v = if (s.tempUnit == "F") c * 9.0 / 5.0 + 32.0 else c
        return "${v.roundToInt()}°"
    }

    fun tempUnitLabel(s: Settings) = if (s.tempUnit == "F") "°F" else "°C"

    fun windValue(kmh: Double, s: Settings): String {
        if (kmh.isNaN()) return DASH
        val v = when (s.windUnit) {
            "ms" -> kmh / 3.6
            "mph" -> kmh / 1.609344
            "kn" -> kmh / 1.852
            else -> kmh
        }
        return v.roundToInt().toString()
    }

    fun windUnitLabel(s: Settings) = when (s.windUnit) {
        "ms" -> "m/s"
        "mph" -> "mph"
        "kn" -> "kn"
        else -> "km/h"
    }

    fun pressureValue(hPa: Double, s: Settings): String {
        if (hPa.isNaN()) return DASH
        return when (s.pressureUnit) {
            "inHg" -> String.format(Locale.getDefault(), "%.2f", hPa * 0.0295300)
            "mmHg" -> (hPa * 0.750062).roundToInt().toString()
            else -> hPa.roundToInt().toString()
        }
    }

    fun precipValue(mm: Double, s: Settings): String {
        if (mm.isNaN()) return DASH
        if (s.precipUnit == "in") return String.format(Locale.getDefault(), "%.2f", mm / 25.4)
        return if (mm == mm.roundToInt().toDouble()) mm.roundToInt().toString()
        else String.format(Locale.getDefault(), "%.1f", mm)
    }

    fun time(t: LocalDateTime?, s: Settings): String {
        if (t == null) return DASH
        val pattern = if (s.use24h) "HH:mm" else "h:mm a"
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    fun hourLabel(t: LocalDateTime, s: Settings): String {
        val pattern = if (s.use24h) "HH:mm" else "h a"
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    // ---------- Frei wählbare Werte ----------

    /** Liefert Zahl und Einheit für ein Wertefeld. */
    fun param(p: Param, w: Weather, s: Settings): Pair<String, String> {
        val c = w.current
        val today = w.daily.firstOrNull()
        return when (p) {
            Param.PRESSURE -> pressureValue(c.pressure, s) to s.pressureUnit
            Param.PRECIP -> precipValue(today?.precipSum ?: Double.NaN, s) to s.precipUnit
            Param.PRECIP_PROB -> pct(today?.precipProb ?: Double.NaN) to "%"
            Param.SUNRISE -> time(today?.sunrise, s) to ""
            Param.SUNSET -> time(today?.sunset, s) to ""
            Param.HUMIDITY -> pct(c.humidity) to "%"
            Param.DEW_POINT -> temp(c.dewPoint, s) to ""
            Param.VISIBILITY -> visibility(c.visibility, s)
            Param.UV -> (today?.uvMax?.takeIf { !it.isNaN() }?.roundToInt()?.toString() ?: DASH) to ""
            Param.CLOUDS -> pct(c.cloudCover) to "%"
            Param.GUSTS -> windValue(c.gusts, s) to windUnitLabel(s)
        }
    }

    private fun pct(v: Double) = if (v.isNaN()) DASH else v.roundToInt().toString()

    private fun visibility(m: Double, s: Settings): Pair<String, String> {
        if (m.isNaN()) return DASH to ""
        return if (s.tempUnit == "F") {
            val mi = m / 1609.344
            (if (mi >= 10) mi.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", mi)) to "mi"
        } else {
            val km = m / 1000.0
            (if (km >= 10) km.roundToInt().toString() else String.format(Locale.getDefault(), "%.1f", km)) to "km"
        }
    }

    // ---------- Wettercodes (WMO) ----------

    fun icon(code: Int, isDay: Boolean): Int = when (code) {
        0 -> if (isDay) R.drawable.wi_clear_day else R.drawable.wi_clear_night
        1, 2 -> if (isDay) R.drawable.wi_partly_day else R.drawable.wi_partly_night
        3 -> R.drawable.wi_cloudy
        45, 48 -> R.drawable.wi_fog
        51, 53, 55 -> R.drawable.wi_drizzle
        56, 57, 66, 67 -> R.drawable.wi_sleet
        61, 63, 65 -> R.drawable.wi_rain
        80, 81, 82 -> if (isDay) R.drawable.wi_showers_day else R.drawable.wi_rain
        71, 73, 75, 77, 85, 86 -> R.drawable.wi_snow
        95, 96, 99 -> R.drawable.wi_thunder
        else -> R.drawable.wi_cloudy
    }

    fun text(code: Int): Int = when (code) {
        0 -> R.string.wc_0
        1 -> R.string.wc_1
        2 -> R.string.wc_2
        3 -> R.string.wc_3
        45 -> R.string.wc_45
        48 -> R.string.wc_48
        51 -> R.string.wc_51
        53 -> R.string.wc_53
        55 -> R.string.wc_55
        56, 57 -> R.string.wc_56
        61 -> R.string.wc_61
        63 -> R.string.wc_63
        65 -> R.string.wc_65
        66, 67 -> R.string.wc_66
        71 -> R.string.wc_71
        73 -> R.string.wc_73
        75 -> R.string.wc_75
        77 -> R.string.wc_77
        80 -> R.string.wc_80
        81 -> R.string.wc_81
        82 -> R.string.wc_82
        85, 86 -> R.string.wc_85
        95 -> R.string.wc_95
        96, 99 -> R.string.wc_96
        else -> R.string.wc_unknown
    }
}
