package io.github.nea1971.weatherpilot

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Das Widget selbst. Zeichnet aus dem Zwischenspeicher und sorgt für regelmäßige Abrufe. */
class WeatherWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        WidgetRenderer.updateAll(ctx)
        UpdateScheduler.schedule(ctx, replace = false)
        UpdateScheduler.refreshIfStale(ctx)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) {
        WidgetRenderer.updateAll(ctx)
    }

    override fun onEnabled(ctx: Context) {
        UpdateScheduler.schedule(ctx, replace = false)
    }

    override fun onDisabled(ctx: Context) {
        UpdateScheduler.cancel(ctx)
    }
}

/** Lädt die Wetterdaten im Hintergrund und aktualisiert das Widget. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val s = Settings.load(ctx)
        if (!s.hasLocation) {
            WidgetRenderer.updateAll(ctx)
            return Result.success()
        }
        WeatherCache.markAttempt(ctx)
        return try {
            val json = withContext(Dispatchers.IO) { OpenMeteo.fetchForecast(s.lat, s.lon) }
            WeatherCache.save(ctx, json)
            WidgetRenderer.updateAll(ctx)
            Result.success()
        } catch (e: Exception) {
            WidgetRenderer.updateAll(ctx)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

object UpdateScheduler {
    private const val PERIODIC = "weather_periodic"
    private const val NOW = "weather_now"

    /** Regelmäßigen Abruf einplanen. replace = true übernimmt geänderte Intervall-/WLAN-Einstellungen. */
    fun schedule(ctx: Context, replace: Boolean) {
        val s = Settings.load(ctx)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(s.intervalMin.toLong().coerceAtLeast(15), TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    /** Sofort abrufen (z. B. nach Ortswechsel oder per Knopf). Ignoriert „nur WLAN“. */
    fun runNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<UpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }

    /** Nur abrufen, wenn die Daten älter als das Intervall sind und der letzte Versuch > 10 Min her ist. */
    fun refreshIfStale(ctx: Context) {
        val s = Settings.load(ctx)
        if (!s.hasLocation) return
        val now = System.currentTimeMillis()
        val age = now - WeatherCache.fetchedAt(ctx)
        val sinceAttempt = now - WeatherCache.lastAttempt(ctx)
        if (age > s.intervalMin * 60_000L && sinceAttempt > 10 * 60_000L) {
            val req = OneTimeWorkRequestBuilder<UpdateWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (s.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, req)
        }
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(PERIODIC)
        WorkManager.getInstance(ctx).cancelUniqueWork(NOW)
    }
}
