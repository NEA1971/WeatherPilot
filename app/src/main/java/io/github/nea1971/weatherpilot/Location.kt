package io.github.nea1971.weatherpilot

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

/** Ungefährer Standort (WLAN/Mobilfunk) und Ortsname über OpenStreetMap (Nominatim). */
object LocationHelper {

    /** Ab dieser Entfernung (Meter) wird der Ort gewechselt und der Ortsname neu abgefragt. */
    private const val MIN_DISTANCE_M = 3000f

    fun hasLocationPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(ctx: Context): Boolean =
        hasLocationPermission(ctx) &&
            ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Holt einen frischen Standort und übernimmt ihn, wenn er mehr als 3 km vom bisherigen Ort
     * entfernt ist. Gibt die (ggf. geänderten und gespeicherten) Einstellungen zurück.
     * GPS-Orte kommen nicht in die Liste der letzten Orte.
     */
    suspend fun refresh(ctx: Context, s: Settings): Settings {
        if (!hasLocationPermission(ctx)) return s
        val loc = currentLocation(ctx) ?: lastKnownLocation(ctx) ?: return s
        if (s.hasLocation) {
            val d = FloatArray(1)
            Location.distanceBetween(s.lat, s.lon, loc.latitude, loc.longitude, d)
            if (d[0] < MIN_DISTANCE_M) return s
        }
        val place = runCatching {
            withContext(Dispatchers.IO) { reverse(loc.latitude, loc.longitude, Locale.getDefault().language) }
        }.getOrNull()
        val n = s.copy(
            locName = place?.first ?: String.format(Locale.getDefault(), "%.3f, %.3f", loc.latitude, loc.longitude),
            locDetail = place?.second ?: "",
            lat = loc.latitude,
            lon = loc.longitude,
            timezone = "", // wird aus den Wetterdaten übernommen (timezone=auto)
        )
        n.save(ctx)
        WeatherCache.clear(ctx)
        return n
    }

    private fun provider(lm: LocationManager): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            lm.hasProvider(LocationManager.FUSED_PROVIDER) &&
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
        ) return LocationManager.FUSED_PROVIDER
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return LocationManager.NETWORK_PROVIDER
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return LocationManager.GPS_PROVIDER
        return null
    }

    /** Frischer Standort, höchstens 20 Sekunden warten. Erst ab Android 11, sonst null. */
    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(ctx: Context): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val prov = provider(lm) ?: return null
        return withTimeoutOrNull(20_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cancel = CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                try {
                    lm.getCurrentLocation(prov, cancel, ctx.mainExecutor) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownLocation(ctx: Context): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true)
                .mapNotNull { lm.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
        }.getOrNull()
    }

    /** Ortsname (Stadt/Gemeinde) und Zusatz (Region, Land) über Nominatim. Nicht im Haupt-Thread. */
    private fun reverse(lat: Double, lon: Double, lang: String): Pair<String, String>? {
        val url = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.4f&lon=%.4f&zoom=10&accept-language=%s",
            lat, lon, lang,
        )
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 15_000
            con.readTimeout = 20_000
            con.setRequestProperty(
                "User-Agent",
                "WeatherPilot/${BuildConfig.VERSION_NAME} (+https://github.com/NEA1971/WeatherPilot)",
            )
            if (con.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${con.responseCode}")
            val json = JSONObject(con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val a = json.optJSONObject("address") ?: return null
            val name = listOf("city", "town", "village", "municipality", "county")
                .map { a.optString(it, "") }
                .firstOrNull { it.isNotBlank() }
                ?: json.optString("name", "").ifBlank { return null }
            val detail = listOf(a.optString("state", ""), a.optString("country", ""))
                .filter { it.isNotBlank() && it != name }
                .joinToString(", ")
            return name to detail
        } finally {
            con.disconnect()
        }
    }
}
