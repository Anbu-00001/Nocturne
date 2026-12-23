package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.collector.AndroidDisplayState
import io.github.anbu00001.nocturne.core.light.Band
import io.github.anbu00001.nocturne.core.light.EveningLight
import io.github.anbu00001.nocturne.core.light.MelanopicTargets
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log10

private const val LIGHT_EVERY_MS = 15_000L
private const val FRESH_SAMPLE_MS = 90_000L

/** The evening: how today was, and the light at the eyes now. */
@Composable
fun EveningPanel(app: NocturneApp) {
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<CheckIn?>(null) }
    var saves by remember { mutableIntStateOf(0) }
    LaunchedEffect(saves) {
        picked = withContext(Dispatchers.IO) { CheckIns(app.database).today(System.currentTimeMillis(), currentOffsetMinutes())?.checkIn }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(LIGHT_EVERY_MS)
            now = System.currentTimeMillis()
        }
    }
    val profile = remember { app.deviceProfile.displayProfile() }
    val displayState = remember { AndroidDisplayState(app) }
    val sample by remember { app.database.light().observeLatest() }.collectAsStateWithLifecycle(null)
    // The screen is on while this is read, so its own state is current; room light needs a fresh sample.
    val display = remember(now) { displayState.snapshot() }
    val lux = sample?.takeIf { now - (it.timestamp + it.durationMs) <= FRESH_SAMPLE_MS }?.ambientLux?.toDouble()
    // Without a room reading this is the screen alone: a room prior would only restate an assumption.
    val band = if (lux != null) {
        EveningLight.atEyes(lux, display.brightnessSetting, display.darkUi, display.warmFilter, profile, evening = true)
    } else {
        EveningLight.screenAtEyes(display.brightnessSetting, display.darkUi, display.warmFilter, profile)
    }
    EveningContent(picked, band) { checkIn ->
        picked = checkIn
        scope.launch {
            app.saveCheckIn(checkIn).join()
            saves++
        }
    }
}

@Composable
fun EveningContent(picked: CheckIn?, light: Band, onPick: (CheckIn) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.labelLarge
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(20.dp))
        Text(Brief.Evening.ASK, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(18.dp))
        Text(Brief.Evening.LIVELY, Modifier.align(Alignment.CenterHorizontally), style = small, color = muted)
        Spacer(Modifier.height(8.dp))
        DayPad(picked, onPick)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (word in listOf(Brief.Evening.ROUGH, Brief.Evening.DRAINED, Brief.Evening.GOOD)) Text(word, style = small, color = muted)
        }
        if (picked != null) {
            Spacer(Modifier.height(18.dp))
            TensionRow(picked, onPick)
        }
        Spacer(Modifier.height(32.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(Brief.Evening.LIGHT, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(lightLevel(light), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(12.dp))
        LightBar(light)
    }
}

/**
 * One tap picks how pleasant (across) and how energetic (up) the day was. A layout of Nocturne's own; the two dimensions
 * are the long-used pleasure and arousal pair, which a single tap supports only broadly, so numbers are stored and no
 * emotion is named. Also in the evening notification.
 */
@Composable
private fun DayPad(picked: CheckIn?, onPick: (CheckIn) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (energy in 5 downTo 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pleasant in 1..5) {
                    val on = picked?.pleasant == pleasant && picked.energy == energy
                    val spoken = Tone.Mind.today(pleasant, energy, null)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) colors.primary else colors.surfaceVariant)
                            .clickable { onPick(CheckIn(pleasant, energy, picked?.tension)) }
                            .semantics {
                                contentDescription = spoken
                                selected = on
                            },
                    )
                }
            }
        }
    }
}

/** Optional, after the square: calm to tense in five steps; the same step twice takes it back. */
@Composable
private fun TensionRow(picked: CheckIn, onPick: (CheckIn) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(Brief.Evening.CALM, style = MaterialTheme.typography.labelLarge, color = muted)
        for (tension in 1..5) {
            val on = picked.tension == tension
            Box(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) colors.primary else colors.surfaceVariant)
                    .clickable { onPick(picked.copy(tension = if (on) null else tension)) }
                    .semantics {
                        contentDescription = "${Tone.Mind.TENSION_TITLE} $tension"
                        selected = on
                    },
            )
        }
        Text(Brief.Evening.TENSE, style = MaterialTheme.typography.labelLarge, color = muted)
    }
}

/** Against the 10 lux evening target: the whole modelled range under it, across it, or over it. */
fun lightLevel(band: Band): String = when {
    band.high < MelanopicTargets.EVENING_MAX_LUX -> Brief.Evening.LOW
    band.low > MelanopicTargets.EVENING_MAX_LUX -> Brief.Evening.HIGH
    else -> Brief.Evening.MEDIUM
}

/** The modelled range on a log scale from 0.1 to 1000 lux, with 10 lux marked. */
@Composable
private fun LightBar(band: Band) {
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val label = measurer.measure(Brief.Evening.LIMIT, MaterialTheme.typography.labelMedium.copy(color = colors.onSurfaceVariant))
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        fun x(lux: Double) = ((log10(lux.coerceIn(SCALE_MIN, SCALE_MAX)) - log10(SCALE_MIN)) / (log10(SCALE_MAX) - log10(SCALE_MIN))).toFloat() * size.width
        val top = 5.dp.toPx()
        val height = 12.dp.toPx()
        val radius = CornerRadius(height / 2)
        drawRoundRect(colors.surfaceVariant, Offset(0f, top), Size(size.width, height), radius)
        val low = x(band.low)
        drawRoundRect(colors.primary, Offset(low, top), Size(maxOf(x(band.high) - low, height), height), radius)
        val limit = x(MelanopicTargets.EVENING_MAX_LUX)
        drawLine(colors.onSurfaceVariant, Offset(limit, 0f), Offset(limit, 2 * top + height), strokeWidth = 2.dp.toPx())
        drawText(label, topLeft = Offset((limit - label.size.width / 2f).coerceIn(0f, size.width - label.size.width), 2 * top + height + 2.dp.toPx()))
    }
}

private const val SCALE_MIN = 0.1
private const val SCALE_MAX = 1000.0
