package io.github.nea1971.weatherpilot

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Ein Release auf GitHub. */
data class ReleaseInfo(val version: String, val tag: String, val url: String, val notes: String)

/**
 * Update-Prüfung über GitHub: fragt das neueste veröffentlichte Release ab
 * (Entwürfe und Vorabversionen zählen nicht) und vergleicht es mit der installierten Version.
 * Ein gefundenes Update wird gemerkt, damit das Widget darauf hinweisen kann.
 * Es wird nichts heruntergeladen oder installiert.
 */
object UpdateChecker {

    /** Aktion des Widget-Hinweises: Einstellungen öffnen und den Update-Dialog zeigen. */
    const val ACTION_SHOW = "io.github.nea1971.weatherpilot.SHOW_UPDATE"

    private const val API = "https://api.github.com/repos/NEA1971/WeatherPilot/releases/latest"
    private const val PAGE = "https://github.com/NEA1971/WeatherPilot/releases"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Update, für das gerade der Dialog angezeigt wird (null = kein Dialog). */
    var pending by mutableStateOf<ReleaseInfo?>(null)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("update", Context.MODE_PRIVATE)

    fun isAuto(ctx: Context): Boolean = prefs(ctx).getBoolean("auto", true)

    fun setAuto(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("auto", on).apply()
    }

    /** Das gemerkte Update – oder null, wenn keins bekannt oder es inzwischen installiert ist. */
    fun available(ctx: Context): ReleaseInfo? {
        val p = prefs(ctx)
        val tag = p.getString("tag", null) ?: return null
        val version = tag.trimStart('v', 'V')
        if (!isNewer(version, BuildConfig.VERSION_NAME)) return null
        return ReleaseInfo(version, tag, p.getString("url", null) ?: PAGE, p.getString("notes", null) ?: "")
    }

    /** Automatische Prüfung: höchstens einmal am Tag, und nur wenn eingeschaltet. true = es wurde geprüft. */
    suspend fun autoCheck(ctx: Context): Boolean {
        if (!isAuto(ctx)) return false
        val age = System.currentTimeMillis() - prefs(ctx).getLong("lastCheck", 0L)
        if (age in 0 until DAY_MS) return false
        val rel = fetch() ?: return false
        remember(ctx, rel)
        return true
    }

    /** Prüfung auf Knopfdruck. Gibt eine Meldung zurück oder null, wenn der Dialog erscheint. */
    suspend fun checkNow(ctx: Context): String? {
        val rel = fetch() ?: return ctx.getString(R.string.upd_failed)
        remember(ctx, rel)
        return if (isNewer(rel.version, BuildConfig.VERSION_NAME)) {
            pending = rel
            null
        } else {
            ctx.getString(R.string.upd_none, BuildConfig.VERSION_NAME)
        }
    }

    private fun remember(ctx: Context, rel: ReleaseInfo) {
        val p = prefs(ctx)
        val e = p.edit().putLong("lastCheck", System.currentTimeMillis())
        if (isNewer(rel.version, BuildConfig.VERSION_NAME) && p.getString("skipped", null) != rel.tag) {
            e.putString("tag", rel.tag).putString("url", rel.url).putString("notes", rel.notes)
        } else {
            e.remove("tag").remove("url").remove("notes")
        }
        e.apply()
    }

    /** "Überspringen": für diese Version keinen Hinweis mehr zeigen. */
    fun skip(ctx: Context, rel: ReleaseInfo) {
        prefs(ctx).edit()
            .putString("skipped", rel.tag)
            .remove("tag").remove("url").remove("notes")
            .apply()
        pending = null
    }

    fun openPage(ctx: Context, rel: ReleaseInfo) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
        pending = null
    }

    private suspend fun fetch(): ReleaseInfo? = withContext(Dispatchers.IO) {
        try {
            val con = URL(API).openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 10_000
                con.readTimeout = 10_000
                con.setRequestProperty("Accept", "application/vnd.github+json")
                con.setRequestProperty("User-Agent", "WeatherPilot/${BuildConfig.VERSION_NAME}")
                if (con.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
                val o = JSONObject(con.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                val tag = o.optString("tag_name", "")
                if (tag.isBlank()) return@withContext null
                ReleaseInfo(
                    version = tag.trimStart('v', 'V'),
                    tag = tag,
                    url = o.optString("html_url", "").takeIf { it.startsWith("https://github.com/") } ?: PAGE,
                    notes = o.optString("body", "").trim(),
                )
            } finally {
                con.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Ist [remote] neuer als [local]? Vergleicht Zahl für Zahl (0.9.10 > 0.9.9). */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.trim().trimStart('v', 'V').substringBefore('-')
            .split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}

/** Dialog "Update verfügbar". */
@Composable
fun UpdateDialog() {
    val rel = UpdateChecker.pending ?: return
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { UpdateChecker.pending = null },
        title = { Text(stringResource(R.string.upd_title, rel.version)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(
                        R.string.upd_text,
                        BuildConfig.VERSION_NAME,
                        "WeatherPilot_${rel.version}.apk",
                    ),
                )
                if (rel.notes.isNotBlank()) {
                    Text(
                        rel.notes.take(1500),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { UpdateChecker.openPage(ctx, rel) }) { Text(stringResource(R.string.upd_open)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    UpdateChecker.skip(ctx, rel)
                    WidgetRenderer.updateAll(ctx)
                }) { Text(stringResource(R.string.upd_skip)) }
                TextButton(onClick = { UpdateChecker.pending = null }) { Text(stringResource(R.string.upd_later)) }
            }
        },
    )
}
