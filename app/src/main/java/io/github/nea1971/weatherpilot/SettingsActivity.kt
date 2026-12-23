package io.github.nea1971.weatherpilot

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Schon gefundenes Update beim Öffnen anzeigen (nicht erneut nach dem Drehen)
        if (savedInstanceState == null) UpdateChecker.pending = UpdateChecker.available(this)
        setContent {
            val ctx = LocalContext.current
            val dark = isSystemInDarkTheme()
            val scheme = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = scheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen()
                    UpdateDialog()
                }
            }
        }
    }

    /** Antippen des Update-Hinweises im Widget, während die App schon offen ist. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == UpdateChecker.ACTION_SHOW) UpdateChecker.pending = UpdateChecker.available(this)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var s by remember {
        mutableStateOf(Settings.load(ctx))
    }

    /** Änderung speichern. Den Ort kann der Hintergrund-Abruf inzwischen geändert haben, er bleibt dann erhalten. */
    fun update(n: Settings, reschedule: Boolean = false, newPlace: Boolean = false) {
        s = if (newPlace) n else n.withPlaceOf(Settings.load(ctx))
        s.save(ctx)
        WidgetRenderer.updateAll(ctx)
        if (reschedule) UpdateScheduler.schedule(ctx, replace = true)
    }

    fun selectPlace(p: RecentPlace) {
        update(s.withPlace(p).copy(locMode = Settings.LOC_OFF), newPlace = true)
        UpdateScheduler.schedule(ctx, replace = false)
        UpdateScheduler.runNow(ctx)
    }

    var hasLoc by remember { mutableStateOf(LocationHelper.hasLocationPermission(ctx)) }
    var hasBg by remember { mutableStateOf(LocationHelper.hasBackgroundPermission(ctx)) }
    var locating by remember { mutableStateOf(false) }
    var pendingMode by remember { mutableStateOf<String?>(null) }

    /** Standort bestimmen und Wetter laden. [manual] = per Knopf: immer frisch suchen und Fehler melden. */
    fun locateNow(manual: Boolean = false) {
        if (locating || !LocationHelper.hasLocationPermission(ctx)) return
        locating = true
        scope.launch {
            try {
                WeatherUpdater.run(ctx, locate = true, fresh = manual)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                WeatherCache.setFailed(ctx, true)
                if (manual) Toast.makeText(ctx, R.string.load_failed, Toast.LENGTH_LONG).show()
            } finally {
                locating = false
            }
            s = s.withPlaceOf(Settings.load(ctx))
            WidgetRenderer.updateAll(ctx)
        }
    }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasBg = LocationHelper.hasBackgroundPermission(ctx)
    }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLoc = granted
        val mode = pendingMode
        pendingMode = null
        if (granted && mode != null) {
            update(s.copy(locMode = mode))
            locateNow()
            if (mode == Settings.LOC_BACKGROUND && !LocationHelper.hasBackgroundPermission(ctx)) {
                bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
    }

    fun chooseMode(mode: String) {
        if (mode == Settings.LOC_OFF) {
            update(s.copy(locMode = mode))
            return
        }
        if (!LocationHelper.hasLocationPermission(ctx)) {
            pendingMode = mode
            locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            return
        }
        update(s.copy(locMode = mode))
        locateNow()
        if (mode == Settings.LOC_BACKGROUND && !LocationHelper.hasBackgroundPermission(ctx)) {
            bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    // Beim Öffnen der App: Standort aktualisieren (Modus "Im Hintergrund" und "Nur beim Öffnen")
    LaunchedEffect(Unit) {
        if (s.locMode != Settings.LOC_OFF) locateNow()
    }

    // Beim Öffnen auch nach Updates sehen, falls die tägliche Prüfung fällig ist
    LaunchedEffect(Unit) {
        if (UpdateChecker.autoCheck(ctx)) {
            WidgetRenderer.updateAll(ctx)
            UpdateChecker.pending = UpdateChecker.available(ctx)
        }
    }

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<OpenMeteo.Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var fetchedAt by remember { mutableLongStateOf(WeatherCache.fetchedAt(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            fetchedAt = WeatherCache.fetchedAt(ctx)
            s = s.withPlaceOf(Settings.load(ctx)) // Ort kann im Hintergrund gewechselt haben
            hasLoc = LocationHelper.hasLocationPermission(ctx)
            hasBg = LocationHelper.hasBackgroundPermission(ctx)
            delay(2000)
        }
    }

    fun search() {
        if (query.isBlank() || searching) return
        searchError = null
        val coords = Coordinates.parse(query)
        if (coords != null && !coords.valid) {
            results = emptyList()
            searchError = ctx.getString(R.string.search_bad_coords)
            return
        }
        searching = true
        scope.launch {
            val lang = Locale.getDefault().language
            if (coords != null) {
                // Koordinaten: genau diesen Punkt anbieten, Ortsname über OpenStreetMap (falls erreichbar)
                val place = withContext(Dispatchers.IO) {
                    runCatching { LocationHelper.reverse(coords.lat, coords.lon, lang) }.getOrNull()
                }
                results = listOf(
                    OpenMeteo.Place(
                        name = place?.first
                            ?: LocationHelper.coordinateName(coords.lat, coords.lon),
                        admin1 = place?.second ?: "",
                        country = "",
                        lat = coords.lat,
                        lon = coords.lon,
                        timezone = "", // kommt aus den Wetterdaten (timezone=auto)
                    ),
                )
                searching = false
                return@launch
            }
            try {
                results = withContext(Dispatchers.IO) { OpenMeteo.searchPlaces(query, lang) }
                if (results.isEmpty()) searchError = ctx.getString(R.string.search_none)
            } catch (e: Exception) {
                searchError = ctx.getString(R.string.search_failed, e.message ?: "")
            }
            searching = false
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp),
    ) {
        item { Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
        } }

        // ---------- Ort ----------
        item { Section(stringResource(R.string.sec_location)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            var placeMenu by remember { mutableStateOf(false) }
            Box {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            enabled = s.hasLocation,
                            onClick = {},
                            onLongClick = { placeMenu = true },
                        )
                        .padding(vertical = 4.dp),
                ) {
                    Text(
                        if (s.hasLocation) s.placeLabel else stringResource(R.string.no_location),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (s.hasLocation) {
                        Text(stringResource(R.string.long_press_hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
                DropdownMenu(expanded = placeMenu, onDismissRequest = { placeMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.save_place)) },
                        onClick = {
                            placeMenu = false
                            val cur = s.currentAsRecent()
                            update(
                                s.copy(
                                    recent = (listOf(cur) + s.recent.filterNot { it.sameAs(cur) })
                                        .take(Settings.MAX_RECENT),
                                ),
                            )
                            Toast.makeText(ctx, R.string.place_saved, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
            Choice(
                stringResource(R.string.loc_mode), s.locMode,
                listOf(
                    Settings.LOC_OFF to stringResource(R.string.loc_off),
                    Settings.LOC_BACKGROUND to stringResource(R.string.loc_background),
                    Settings.LOC_OPEN to stringResource(R.string.loc_open),
                ),
            ) { chooseMode(it) }
            if (s.locMode != Settings.LOC_OFF) {
                if (!hasLoc) {
                    Text(stringResource(R.string.loc_need_permission), color = MaterialTheme.colorScheme.error)
                } else if (s.locMode == Settings.LOC_BACKGROUND && !hasBg) {
                    Text(stringResource(R.string.loc_need_background), color = MaterialTheme.colorScheme.error)
                }
                if (!hasLoc || (s.locMode == Settings.LOC_BACKGROUND && !hasBg)) {
                    TextButton(onClick = {
                        ctx.startActivity(
                            Intent(
                                AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", ctx.packageName, null),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text(stringResource(R.string.open_app_settings)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = hasLoc && !locating, onClick = { locateNow(manual = true) }) {
                        Text(stringResource(R.string.locate_now))
                    }
                    if (locating) {
                        Spacer(Modifier.width(12.dp))
                        CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                if (searching) CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                else Button(onClick = { search() }) { Text(stringResource(R.string.search)) }
            }
            searchError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
            }
        } }
        items(results.size) { i -> Column(modifier = Modifier.fillMaxWidth()) {
            val p = results[i]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selectPlace(RecentPlace(p.name, p.detail, p.lat, p.lon, p.timezone))
                        results = emptyList()
                        query = ""
                    }
                    .padding(vertical = 10.dp),
            ) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    String.format(Locale.getDefault(), "%s  (%.3f, %.3f)", p.detail, p.lat, p.lon),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            HorizontalDivider()
        } }

        if (s.recent.isNotEmpty() && results.isEmpty()) {
            item { Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.recent_places),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
            } }
            items(s.recent.size) { i -> Column(modifier = Modifier.fillMaxWidth()) {
                val r = s.recent[i]
                val current = s.isCurrent(r)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = !current) { selectPlace(r) }
                            .padding(vertical = 8.dp),
                    ) {
                        Text(
                            if (current) r.name + "  (" + stringResource(R.string.current_place) + ")" else r.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        if (r.detail.isNotBlank()) {
                            Text(r.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    TextButton(onClick = { update(s.copy(recent = s.recent.filterNot { it.sameAs(r) })) }) {
                        Text("✕", style = MaterialTheme.typography.titleMedium)
                    }
                }
                HorizontalDivider()
            } }
        }

        // ---------- Einheiten ----------
        item { Section(stringResource(R.string.sec_units)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            Choice(
                stringResource(R.string.unit_temp), s.tempUnit,
                listOf("C" to "°C", "F" to "°F"),
            ) { update(s.copy(tempUnit = it)) }
            Choice(
                stringResource(R.string.unit_wind), s.windUnit,
                listOf("kmh" to "km/h", "ms" to "m/s", "mph" to "mph", "kn" to "kn"),
            ) { update(s.copy(windUnit = it)) }
            Choice(
                stringResource(R.string.unit_pressure), s.pressureUnit,
                listOf("mbar" to "mbar", "hPa" to "hPa", "inHg" to "inHg", "mmHg" to "mmHg"),
            ) { update(s.copy(pressureUnit = it)) }
            Choice(
                stringResource(R.string.unit_precip), s.precipUnit,
                listOf("mm" to "mm", "in" to "in"),
            ) { update(s.copy(precipUnit = it)) }
            Choice(
                stringResource(R.string.unit_time), if (s.use24h) "24" else "12",
                listOf("24" to stringResource(R.string.time_24), "12" to stringResource(R.string.time_12)),
            ) { update(s.copy(use24h = it == "24")) }
        } }

        // ---------- Anzeige ----------
        item { Section(stringResource(R.string.sec_display)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            val paramOptions = Param.entries.map { it.name to stringResource(it.longRes) }
            for (i in 0 until 4) {
                Choice(
                    stringResource(R.string.slot_n, i + 1), s.slots[i].name, paramOptions,
                ) { name ->
                    val list = s.slots.toMutableList()
                    list[i] = Param.valueOf(name)
                    update(s.copy(slots = list))
                }
            }
            Choice(
                stringResource(R.string.hourly_step), s.hourlyStep.toString(),
                listOf("1" to stringResource(R.string.step_1h), "3" to stringResource(R.string.step_3h)),
            ) { update(s.copy(hourlyStep = it.toInt())) }

            Text(
                stringResource(R.string.transparency, s.transparency),
                modifier = Modifier.padding(top = 12.dp),
            )
            var slider by remember { mutableStateOf(s.transparency.toFloat()) }
            Slider(
                value = slider,
                onValueChange = { slider = it; s = s.copy(transparency = it.roundToInt()) },
                onValueChangeFinished = { update(s.copy(transparency = slider.roundToInt())) },
                valueRange = 0f..100f,
                steps = 19,
            )
        } }

        // ---------- Aktualisierung ----------
        item { Section(stringResource(R.string.sec_update)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            Choice(
                stringResource(R.string.interval), s.intervalMin.toString(),
                listOf(
                    "30" to stringResource(R.string.int_30),
                    "60" to stringResource(R.string.int_60),
                    "120" to stringResource(R.string.int_120),
                    "180" to stringResource(R.string.int_180),
                    "360" to stringResource(R.string.int_360),
                ),
            ) { update(s.copy(intervalMin = it.toInt()), reschedule = true) }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            ) {
                Text(stringResource(R.string.wifi_only), modifier = Modifier.weight(1f))
                Switch(checked = s.wifiOnly, onCheckedChange = { update(s.copy(wifiOnly = it), reschedule = true) })
            }

            Text(
                stringResource(
                    R.string.last_update,
                    if (fetchedAt > 0) {
                        DateFormat.getDateFormat(ctx).format(Date(fetchedAt)) + " " +
                            DateFormat.getTimeFormat(ctx).format(Date(fetchedAt))
                    } else {
                        "--"
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                enabled = s.hasLocation,
                onClick = {
                    UpdateScheduler.runNow(ctx)
                    Toast.makeText(ctx, R.string.update_started, Toast.LENGTH_SHORT).show()
                },
            ) { Text(stringResource(R.string.update_now)) }
        } }

        // ---------- App-Updates ----------
        item { Section(stringResource(R.string.sec_app_updates)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            var autoUpdate by remember { mutableStateOf(UpdateChecker.isAuto(ctx)) }
            var checking by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            ) {
                Text(stringResource(R.string.upd_auto), modifier = Modifier.weight(1f))
                Switch(checked = autoUpdate, onCheckedChange = {
                    autoUpdate = it
                    UpdateChecker.setAuto(ctx, it)
                })
            }
            OutlinedButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    scope.launch {
                        val msg = UpdateChecker.checkNow(ctx)
                        checking = false
                        WidgetRenderer.updateAll(ctx)
                        if (msg != null) Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    }
                },
            ) { Text(stringResource(R.string.upd_check_now)) }
        } }

        // ---------- Über ----------
        item { Section(stringResource(R.string.sec_about)) }
        item { Column(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(32.dp))
        } }
    }
}

@Composable
private fun Section(title: String) {
    Column(modifier = Modifier.padding(top = 20.dp, bottom = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** Zeile mit Bezeichnung und aufklappbarer Auswahl. */
@Composable
private fun Choice(
    label: String,
    current: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = true }
            .padding(vertical = 10.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Box {
            Text(
                options.firstOrNull { it.first == current }?.second ?: current,
                color = MaterialTheme.colorScheme.primary,
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (key, text) ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = {
                            open = false
                            onSelect(key)
                        },
                    )
                }
            }
        }
    }
}

