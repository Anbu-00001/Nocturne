package io.github.anbu00001.nocturne.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.checkin.CheckInNotification
import io.github.anbu00001.nocturne.collector.LightSamplerService
import io.github.anbu00001.nocturne.collector.LightService
import io.github.anbu00001.nocturne.core.digest.LaptopSilence
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.export.FullExport
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.widget.WidgetKind
import io.github.anbu00001.nocturne.widget.WidgetSamples
import io.github.anbu00001.nocturne.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** The one thing that needs the user, or null when all is well. Healthy parts say nothing; Advanced holds their figures. */
sealed interface Fault {
    data object NoAccess : Fault
    data class Stale(val days: Long) : Fault
    data object Battery : Fault
    data object LightStopped : Fault
    data class LaptopQuiet(val since: Long) : Fault

    companion object {
        /** The first that applies, worst first: what loses nights, then what may, then what leaves a gap beside them. */
        fun of(
            usageAccess: Boolean,
            lastSavedAt: Long?,
            batteryExempt: Boolean,
            lightEnabled: Boolean,
            lightRunning: Boolean,
            laptopQuietSince: Long?,
            now: Long,
        ): Fault? {
            val days = lastSavedAt?.let { (now - it) / LocalClock.DAY_MS } ?: 0
            return when {
                !usageAccess -> NoAccess
                days >= 1 -> Stale(days)
                !batteryExempt -> Battery
                lightEnabled && !lightRunning -> LightStopped
                laptopQuietSince != null -> LaptopQuiet(laptopQuietSince)
                else -> null
            }
        }
    }
}

/** The fault as it stands; also behind the dot on the settings icon, since a silent failure once went unseen for two weeks. */
@Composable
fun rememberFault(app: NocturneApp, usageAccess: Boolean, batteryExempt: Boolean, key: Any?): Fault? {
    val sources = remember { combine(app.database.harvest().observeLastSuccess(), app.database.laptop().observeHosts()) { saved, hosts -> saved to hosts } }
    val read by sources.collectAsStateWithLifecycle(null)
    val (saved, hosts) = read ?: return null
    return remember(read, usageAccess, batteryExempt, key) {
        val now = System.currentTimeMillis()
        Fault.of(
            usageAccess, saved, batteryExempt, LightService.isEnabled(app), LightSamplerService.running,
            LaptopSilence.since(hosts.maxOfOrNull { it.coveredToTs }, now), now,
        )
    }
}

data class SettingsState(
    val fault: Fault? = null,
    val eveningQuestion: Boolean = true,
    val lightSensor: Boolean = false,
    val colours: DayColours = DayColours.PHONE,
    val laptop: String = Brief.Settings.NOT_PAIRED,
    /** The launcher can place a widget when asked; where it cannot, the way to do it by hand is written instead. */
    val canPlace: Boolean = true,
    val message: String? = null,
)

@Composable
fun SettingsScreen(
    app: NocturneApp, top: Top, usageAccess: Boolean, batteryExempt: Boolean, colours: DayColours,
    onColours: (DayColours) -> Unit, onFocus: () -> Unit, onAdvanced: () -> Unit,
) {
    val context = LocalContext.current
    // Switches and the sampler live outside the database; re-read whenever the screen resumes or one of them is tapped.
    var changes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        changes++
        onPauseOrDispose { }
    }
    val fault = rememberFault(app, usageAccess, batteryExempt, changes)
    val sync by app.syncStore.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var why by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        // The file is written to its end even where this screen is left before.
        if (uri != null) app.appScope.launch { message = exportAll(app, uri) }
    }
    val state = remember(fault, sync, changes, message, colours) {
        SettingsState(
            fault = fault,
            eveningQuestion = CheckInNotification.enabled(context),
            lightSensor = LightService.isEnabled(context),
            colours = colours,
            laptop = when {
                sync.pairing == null -> Brief.Settings.NOT_PAIRED
                else -> sync.lastOkAt?.let { ago(System.currentTimeMillis() - it) } ?: Brief.Settings.NEVER
            },
            canPlace = canPlaceWidgets(context),
            message = message,
        )
    }
    SettingsContent(
        state = state,
        top = top,
        onFix = {
            when (fault) {
                Fault.NoAccess -> SystemAccess.openUsageAccessSettings(context)
                is Fault.Stale -> app.harvestNow()
                Fault.Battery -> SystemAccess.requestIgnoreBatteryOptimizations(context)
                Fault.LightStopped -> LightService.ensureRunning(context)
                is Fault.LaptopQuiet -> why = true
                null -> Unit
            }
            changes++
        },
        onEveningQuestion = {
            CheckInNotification.setEnabled(context, it)
            changes++
        },
        onLightSensor = {
            LightService.setEnabled(context, it)
            changes++
        },
        onColours = onColours,
        onFocus = onFocus,
        onExport = { exporter.launch(FullExport.fileName()) },
        onWidget = { placeWidget(context, it) },
        onAdvanced = onAdvanced,
    )
    if (why) InfoDialog(Brief.Settings.LAPTOP, Tone.Laptop.QUIET_DETAIL) { why = false }
}

@Composable
fun SettingsContent(
    state: SettingsState,
    top: Top = Top(Brief.Nav.SETTINGS, back = true),
    onFix: () -> Unit = {},
    onEveningQuestion: (Boolean) -> Unit = {},
    onLightSensor: (Boolean) -> Unit = {},
    onColours: (DayColours) -> Unit = {},
    onFocus: () -> Unit = {},
    onExport: () -> Unit = {},
    onWidget: (WidgetKind) -> Unit = {},
    onAdvanced: () -> Unit = {},
) {
    val p = palette
    Page(top) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Health(state.fault, onFix)
            val inset = Modifier.padding(horizontal = 20.dp)
            Lane(inset, padding = PaddingValues(vertical = 4.dp)) {
                SwitchRow(R.drawable.ic_question, Brief.Settings.EVENING_QUESTION, state.eveningQuestion, onEveningQuestion)
                SwitchRow(R.drawable.ic_lamp, Brief.Settings.LIGHT_SENSOR, state.lightSensor, onLightSensor)
                ListRow(R.drawable.ic_colours, Brief.Settings.COLOURS)
                Colours(state.colours, onColours)
            }
            Text(Brief.Settings.WIDGETS, Modifier.padding(start = 24.dp, top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Color(p.ink))
            Gallery(state.canPlace, onWidget)
            Lane(inset, padding = PaddingValues(vertical = 4.dp)) {
                LinkRow(R.drawable.ic_laptop, Brief.Settings.LAPTOP, state.laptop, onAdvanced)
                LinkRow(R.drawable.ic_timer, Brief.Settings.FOCUS, onClick = onFocus)
                LinkRow(R.drawable.ic_export, Brief.Settings.EXPORT, onClick = onExport)
                LinkRow(R.drawable.ic_advanced, Brief.Settings.ADVANCED, onClick = onAdvanced)
            }
            state.message?.let { Text(it, inset.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Color(p.accent)) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** All well in one line, or the one thing that needs the user and the button for it. */
@Composable
private fun Health(fault: Fault?, onFix: () -> Unit) {
    val p = palette
    Row(Modifier.padding(horizontal = 24.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (fault == null) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(p.accent)), contentAlignment = Alignment.Center) { Symbol(R.drawable.ic_check, size = 18.dp, tint = p.onAccent) }
            Text(Brief.Settings.WORKING, style = MaterialTheme.typography.titleLarge, color = Color(p.ink))
        } else {
            Text(faultText(fault), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Color(p.attention))
            MainButton(faultAction(fault), onClick = onFix)
        }
    }
}

/** Every widget as it looks, a tap away from the home screen: a list of names would not say what any of them is for. */
@Composable
private fun Gallery(canPlace: Boolean, onWidget: (WidgetKind) -> Unit) {
    val p = palette
    val context = LocalContext.current
    val density = LocalDensity.current.density
    if (!canPlace) Text(Brief.Settings.HOLD_HOME, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = Color(p.soft))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (kind in WidgetKind.entries) {
            val picture = remember(kind, p, density) {
                Widgets.picture(context, kind, WidgetSamples.state(if (kind == WidgetKind.DAY) Moment.DAY else Moment.NIGHT), density * SHRUNK, p).asImageBitmap()
            }
            Column(
                Modifier.clip(CardShape).background(Color(p.lane)).then(if (canPlace) Modifier.clickable(onClickLabel = Brief.Settings.PLACE) { onWidget(kind) } else Modifier)
                    .semantics(mergeDescendants = true) { }.padding(12.dp),
            ) {
                Box(Modifier.height((WidgetKind.MONTH.height * SHRUNK).dp), contentAlignment = Alignment.Center) {
                    Image(picture, null, Modifier.size((kind.width * SHRUNK).dp, (kind.height * SHRUNK).dp), contentScale = ContentScale.FillBounds)
                }
                Text(kind.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall, color = Color(p.ink))
                Text(kind.about, Modifier.width(maxOf(kind.width * SHRUNK, 132f).dp), style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
            }
        }
    }
}

/** A widget in the gallery against one on the home screen. */
private const val SHRUNK = 0.64f

@Composable
private fun Colours(chosen: DayColours, onColours: (DayColours) -> Unit) {
    val p = palette
    val choice = @Composable { colours: DayColours, modifier: Modifier ->
        val on = colours == chosen
        Box(
            modifier.clip(CircleShape).background(if (on) Color(p.tonal) else Color.Transparent)
                .then(if (on) Modifier.border(2.dp, Color(p.accent), CircleShape) else Modifier)
                .selectable(on, role = Role.RadioButton) { onColours(colours) }.heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when (colours) {
                    DayColours.PHONE -> Brief.Settings.LIKE_PHONE
                    DayColours.LIGHT -> Brief.Settings.LIGHT
                    DayColours.DARK -> Brief.Settings.DARK
                },
                style = MaterialTheme.typography.titleSmall, color = Color(if (on) p.onTonal else p.soft), textAlign = TextAlign.Center,
            )
        }
    }
    val group = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp).fillMaxWidth().clip(CardShape).background(Color(p.page)).selectableGroup().padding(4.dp)
    if (largeText()) {
        Column(group) { for (colours in DayColours.entries) choice(colours, Modifier.fillMaxWidth()) }
    } else {
        Row(group, horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (colours in DayColours.entries) choice(colours, Modifier.weight(if (colours == DayColours.PHONE) 1.3f else 1f)) }
    }
}

@Composable
private fun SwitchRow(icon: Int, title: String, on: Boolean, onChange: (Boolean) -> Unit) =
    ListRow(icon, title, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) { Switch(checked = on, onCheckedChange = null) }

@Composable
private fun LinkRow(icon: Int, title: String, value: String? = null, onClick: () -> Unit) = ListRow(icon, title, Modifier.clickable(onClick = onClick), value) { Onward() }

fun faultText(fault: Fault): String = when (fault) {
    Fault.NoAccess -> Brief.Settings.NO_ACCESS
    is Fault.Stale -> Brief.Settings.stale(fault.days)
    Fault.Battery -> Brief.Settings.BATTERY
    Fault.LightStopped -> Brief.Settings.LIGHT_REFUSED
    is Fault.LaptopQuiet -> Brief.Settings.laptopQuiet(shortDate(Instant.ofEpochMilli(fault.since).atZone(ZoneId.systemDefault()).toLocalDate()))
}

private fun faultAction(fault: Fault): String = when (fault) {
    Fault.NoAccess, Fault.Battery -> Brief.Settings.ALLOW
    is Fault.Stale -> Brief.Settings.UPDATE_NOW
    Fault.LightStopped -> Brief.Settings.RESTART
    is Fault.LaptopQuiet -> Brief.Settings.WHY
}

private fun ago(ms: Long): String = when {
    ms < LocalClock.MINUTE_MS -> Brief.Settings.JUST_NOW
    ms < LocalClock.HOUR_MS -> Brief.Settings.minutesAgo(ms / LocalClock.MINUTE_MS)
    ms < LocalClock.DAY_MS -> Brief.Settings.hoursAgo(ms / LocalClock.HOUR_MS)
    else -> Brief.Settings.daysAgo(ms / LocalClock.DAY_MS)
}

fun canPlaceWidgets(context: Context): Boolean = AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

/** Offered at the start only while the main widget is not placed and the launcher says it can place one. */
fun canAddWidget(context: Context): Boolean =
    canPlaceWidgets(context) && AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, WidgetKind.NIGHT.receiver)).isEmpty()

/** Asks the launcher to place it, which it confirms with the user itself. */
fun placeWidget(context: Context, kind: WidgetKind) {
    AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, kind.receiver), null, null)
}

private suspend fun exportAll(app: NocturneApp, uri: Uri): String = try {
    val summary = checkNotNull(app.contentResolver.openOutputStream(uri)) { "the file could not be opened" }.use { FullExport.write(app, it) }
    Tone.Settings.exportedAll(summary.total, summary.rows.size)
} catch (e: Exception) {
    Tone.Settings.exportFailed(e.message ?: e.javaClass.simpleName)
}
