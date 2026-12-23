package io.github.anbu00001.nocturne.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.checkin.CheckInNotification
import io.github.anbu00001.nocturne.collector.LightSamplerService
import io.github.anbu00001.nocturne.collector.LightService
import io.github.anbu00001.nocturne.core.digest.LaptopSilence
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.export.FullExport
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.widget.NocturneWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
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
    val laptop: String = Brief.Settings.NOT_PAIRED,
    val canAddWidget: Boolean = false,
    val message: String? = null,
)

@Composable
fun SettingsScreen(app: NocturneApp, usageAccess: Boolean, batteryExempt: Boolean, onFocus: () -> Unit, onAdvanced: () -> Unit) {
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
    var exportTo by remember { mutableStateOf<Uri?>(null) }
    var why by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { exportTo = it }
    LaunchedEffect(exportTo) {
        val uri = exportTo ?: return@LaunchedEffect
        message = withContext(Dispatchers.IO) { exportAll(app, uri) }
        exportTo = null
    }
    val state = remember(fault, sync, changes, message) {
        SettingsState(
            fault = fault,
            eveningQuestion = CheckInNotification.enabled(context),
            lightSensor = LightService.isEnabled(context),
            laptop = when {
                sync.pairing == null -> Brief.Settings.NOT_PAIRED
                else -> sync.lastOkAt?.let { ago(System.currentTimeMillis() - it) } ?: Brief.Settings.NEVER
            },
            canAddWidget = canAddWidget(context),
            message = message,
        )
    }
    SettingsContent(
        state = state,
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
        onFocus = onFocus,
        onExport = { exporter.launch(FullExport.fileName()) },
        onWidget = { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, NocturneWidget::class.java), null, null) },
        onAdvanced = onAdvanced,
    )
    if (why) InfoDialog(Brief.Settings.LAPTOP, Tone.Laptop.QUIET_DETAIL) { why = false }
}

@Composable
fun SettingsContent(
    state: SettingsState,
    onFix: () -> Unit = {},
    onEveningQuestion: (Boolean) -> Unit = {},
    onLightSensor: (Boolean) -> Unit = {},
    onFocus: () -> Unit = {},
    onExport: () -> Unit = {},
    onWidget: () -> Unit = {},
    onAdvanced: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(20.dp))
        val fault = state.fault
        if (fault == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                Text(Brief.Settings.WORKING, style = MaterialTheme.typography.headlineSmall)
            }
        } else {
            Text(faultText(fault), style = MaterialTheme.typography.headlineSmall, color = Attention)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onFix, modifier = Modifier.heightIn(min = 48.dp)) { Text(faultAction(fault)) }
        }
        Spacer(Modifier.height(20.dp))
        SwitchRow(Brief.Settings.EVENING_QUESTION, state.eveningQuestion, onEveningQuestion)
        SwitchRow(Brief.Settings.LIGHT_SENSOR, state.lightSensor, onLightSensor)
        if (state.canAddWidget) LinkRow(Brief.Settings.WIDGET, onClick = onWidget)
        LinkRow(Brief.Settings.LAPTOP, state.laptop, onAdvanced)
        LinkRow(Brief.Settings.FOCUS, onClick = onFocus)
        LinkRow(Brief.Settings.EXPORT, onClick = onExport)
        LinkRow(Brief.Settings.ADVANCED, onClick = onAdvanced)
        state.message?.let { Text(it, Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun SwitchRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = on, onCheckedChange = null)
    }
    HorizontalDivider()
}

@Composable
private fun LinkRow(title: String, value: String? = null, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) Text(value, color = muted)
        Icon(painterResource(R.drawable.ic_forward), contentDescription = null, Modifier.size(18.dp), tint = muted)
    }
    HorizontalDivider()
}

fun faultText(fault: Fault): String = when (fault) {
    Fault.NoAccess -> Brief.Settings.NO_ACCESS
    is Fault.Stale -> Brief.Settings.stale(fault.days)
    Fault.Battery -> Brief.Settings.BATTERY
    Fault.LightStopped -> Brief.Settings.LIGHT_REFUSED
    is Fault.LaptopQuiet -> Brief.Settings.laptopQuiet(shortDate(Instant.ofEpochMilli(fault.since).atZone(ZoneId.systemDefault()).toLocalDate()))
}

private fun faultAction(fault: Fault): String = when (fault) {
    Fault.NoAccess, Fault.Battery -> Brief.Settings.ALLOW
    is Fault.Stale -> Brief.Settings.SAVE_NOW
    Fault.LightStopped -> Brief.Settings.RESTART
    is Fault.LaptopQuiet -> Brief.Settings.WHY
}

private fun ago(ms: Long): String = if (ms < LocalClock.MINUTE_MS) Brief.Settings.JUST_NOW else Brief.Settings.ago(Tone.duration(ms))

/** Offered only while no widget is placed and the launcher says it can place one. */
fun canAddWidget(context: Context): Boolean {
    val manager = AppWidgetManager.getInstance(context) ?: return false
    return manager.isRequestPinAppWidgetSupported && manager.getAppWidgetIds(ComponentName(context, NocturneWidget::class.java)).isEmpty()
}

private suspend fun exportAll(app: NocturneApp, uri: Uri): String = try {
    val summary = checkNotNull(app.contentResolver.openOutputStream(uri)) { "the file could not be opened" }.use { FullExport.write(app, it) }
    Tone.Settings.exportedAll(summary.total, summary.rows.size)
} catch (e: Exception) {
    Tone.Settings.exportFailed(e.message ?: e.javaClass.simpleName)
}
