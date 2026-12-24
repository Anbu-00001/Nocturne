package io.github.anbu00001.nocturne.ui

import android.app.AlarmManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.collector.AndroidDisplayState
import io.github.anbu00001.nocturne.core.light.Band
import io.github.anbu00001.nocturne.core.light.EveningLight
import io.github.anbu00001.nocturne.core.light.MelanopicTargets
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.time.EveningWindow
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.GoodNights
import io.github.anbu00001.nocturne.draw.FacePainter
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.draw.SkyPainter
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.roundToInt

/** The modelled light at the eyes now. [room]: the room was measured moments ago; without that it is this screen alone. */
data class LightNow(val band: Band, val room: Boolean)

/** Everything the evening's page shows. */
data class TonightState(
    val today: LocalDate,
    val offsetMinutes: Int,
    /** The evening window is open and the night is not over: the lamp, the alarm and good night belong here now. */
    val evening: Boolean,
    val window: EveningWindow = EveningWindow.PROVISIONAL,
    val checkIn: CheckIn? = null,
    val goodNightAt: Long? = null,
    val light: LightNow? = null,
    val alarmAt: Long? = null,
    /** Every day that was answered, for the seven faces shown back by day. */
    val days: Map<LocalDate, CheckIn> = emptyMap(),
)

private const val DOUBLE_TAP_MS = 600L
private const val LIGHT_EVERY_MS = 15_000L
private const val FRESH_SAMPLE_MS = 90_000L

/** The evening, or by day the day so far: how it was, the light, the alarm, and good night. */
@Composable
fun TonightScreen(app: NocturneApp, night: NightState, top: Top) {
    val context = LocalContext.current
    val checkIns by remember { CheckIns(app.database).observe { currentOffsetMinutes() } }.collectAsStateWithLifecycle(null)
    val goodNights by remember { GoodNights(app.database).observe() }.collectAsStateWithLifecycle(null)
    val days = checkIns
    val said = goodNights
    if (days == null || said == null || !night.loaded) {
        Waiting(top)
        return
    }
    val offset = currentOffsetMinutes(night.now)
    val today = CheckIn.dayAsked(night.now, offset, night.evening)
    val tonight = LocalClock.nightOf(night.now, offset)
    val light = if (night.evening) rememberLight(app) else null
    TonightContent(
        state = TonightState(
            today = today,
            offsetMinutes = offset,
            evening = night.evening,
            window = night.window,
            checkIn = days[today],
            goodNightAt = said[tonight].takeIf { night.evening },
            light = light,
            alarmAt = if (night.evening) alarmAhead(context, app.clockPackages, night.now) else null,
            days = days,
        ),
        top = top,
        onCheckIn = { app.saveCheckIn(it, today) },
        onGoodNight = { app.sayGoodNight() },
        onTakeBack = { app.takeBackGoodNight(tonight) },
        onAlarms = { SystemAccess.openAlarms(context, app.clockPackages) },
    )
}

/** Read every quarter of a minute while the page is open: the screen's own state is current then, room light needs a fresh sample. */
@Composable
private fun rememberLight(app: NocturneApp): LightNow {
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
    val display = remember(now) { displayState.snapshot() }
    val lux = sample?.takeIf { now - (it.timestamp + it.durationMs) <= FRESH_SAMPLE_MS }?.ambientLux?.toDouble()
    // Without a room reading this is the screen alone: a room prior would only restate an assumption.
    return if (lux != null) {
        LightNow(EveningLight.atEyes(lux, display.brightnessSetting, display.darkUi, display.warmFilter, profile, evening = true), room = true)
    } else {
        LightNow(EveningLight.screenAtEyes(display.brightnessSetting, display.darkUi, display.warmFilter, profile), room = false)
    }
}

private const val ALARM_FROM_MS = LocalClock.HOUR_MS
private const val ALARM_TO_MS = 18 * LocalClock.HOUR_MS

/**
 * The alarm set for the morning, or null when the phone's answer cannot be believed: AlarmManager names whichever app asked
 * for the soonest one, and an app that only keeps itself alive this way asks every few minutes (see BedtimeAlarm).
 */
fun alarmAhead(context: Context, clocks: Collection<String>, now: Long): Long? {
    val next = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
    return next.triggerTime.takeIf { next.showIntent?.creatorPackage in clocks && it - now in ALARM_FROM_MS..ALARM_TO_MS }
}

@Composable
fun TonightContent(
    state: TonightState,
    top: Top = Top(Brief.Evening.ASK),
    onCheckIn: (CheckIn) -> Unit = {},
    onGoodNight: () -> Unit = {},
    onTakeBack: () -> Unit = {},
    onAlarms: () -> Unit = {},
) {
    // Both answers show at once, and stay until the database says the same.
    var tapped by remember(state.today) { mutableStateOf<CheckIn?>(null) }
    UntilStored(tapped, tapped == state.checkIn) { tapped = null }
    val checkIn = tapped ?: state.checkIn
    var pressed by remember(state.today, state.evening) { mutableStateOf<Pressed?>(null) }
    UntilStored(pressed, (pressed?.at == null) == (state.goodNightAt == null)) { pressed = null }
    val said = pressed.let { if (it != null) it.at else state.goodNightAt }
    val scroll = rememberScrollState()
    fun answer(value: CheckIn) {
        tapped = value
        onCheckIn(value)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sky = skyHeight(maxHeight, state.evening)
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            UnderHead({
                Column {
                    TopRow(top.copy(title = if (said != null) Brief.Evening.GOOD_NIGHT else if (state.evening) Brief.Evening.ASK else Brief.Evening.ASK_BY_DAY), onSky = true)
                    // Its line stays when it has gone, or every star would move up under the finger that just chose one.
                    val asks = checkIn == null && said == null
                    Text(
                        Brief.Evening.HINT, Modifier.padding(horizontal = 24.dp).alpha(if (asks) 1f else 0f).then(if (asks) Modifier else Modifier.clearAndSetSemantics { }),
                        color = Color(palette.onSkySoft), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = HINT_LINE.sp),
                    )
                }
            }) { head -> DaySky(sky + (head - HEAD).coerceAtLeast(0.dp), head, checkIn, asleep = said != null) { pleasant, energy -> answer(CheckIn(pleasant, energy, checkIn?.tension)) } }
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedVisibility(checkIn != null && said == null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    if (checkIn != null) TensionRow(checkIn, ::answer)
                }
                if (state.evening) {
                    state.light?.let { LightCard(it) }
                    val goodNight = @Composable { modifier: Modifier ->
                        if (said == null) {
                            Button(
                                {
                                    pressed = Pressed(System.currentTimeMillis())
                                    onGoodNight()
                                },
                                modifier.heightIn(min = 68.dp), shape = CardShape,
                            ) { Text(Brief.Evening.GOOD_NIGHT, style = MaterialTheme.typography.titleMedium) }
                        } else {
                            Said(clockText(said, state.offsetMinutes), modifier.heightIn(min = 68.dp)) {
                                pressed = Pressed(null)
                                onTakeBack()
                            }
                        }
                    }
                    if (largeText(above = if (said == null) 1.3f else 1.15f)) {
                        AlarmTile(state, Modifier.fillMaxWidth(), onAlarms)
                        goodNight(Modifier.fillMaxWidth())
                    } else {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AlarmTile(state, Modifier.weight(1f).fillMaxHeight(), onAlarms)
                            goodNight(Modifier.weight(1.3f).fillMaxHeight())
                        }
                    }
                } else {
                    FacesBack(state)
                    Lane(padding = PaddingValues(0.dp)) { ListRow(R.drawable.ic_moon, Brief.Evening.from(minuteText(state.window.startMinute))) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        StatusStrip { scroll.value }
    }
}

/** Good night as it was pressed at [at], or taken back where that is null. */
private class Pressed(val at: Long?)

/** Lets go of what was [pressed] once the database has it, or after a while should it never: then the database is right. */
@Composable
private fun UntilStored(pressed: Any?, stored: Boolean, done: () -> Unit) = LaunchedEffect(pressed, stored) {
    if (pressed == null) return@LaunchedEffect
    if (!stored) delay(PRESSED_MS)
    done()
}

private const val PRESSED_MS = 5_000L

private const val HINT_LINE = 22f

/** The title and the hint under it at the phone's usual text size. */
private val HEAD = 78.dp

/** What lies under the sky by day and in the evening, with the tension row, is left to it; the sky takes the rest. */
private fun skyHeight(room: Dp, evening: Boolean): Dp = (room - if (evening) 278.dp else 252.dp).coerceIn(420.dp, 500.dp)

/** The sky alone, for the moment it takes to read the day. */
@Composable
private fun Waiting(top: Top) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = palette
    val height = skyHeight(maxHeight, p.evening)
    Box(
        Modifier.fillMaxWidth().height(height).drawWithCache {
            val sky = SkyPainter(p, size.width, size.height, size.height - SkyPainter.LAND * density, density)
            onDrawBehind {
                drawIntoCanvas {
                    sky.sky(it.nativeCanvas)
                    sky.land(it.nativeCanvas)
                }
            }
        },
    )
    TopRow(top, onSky = true)
}

/** Where the twenty-five stars stand: across how good the day was, upwards how much energy it had. Pixels. */
private class DayField(width: Float, head: Float, height: Float, density: Float) {
    val stepX = minOf(56 * density, (width - 2 * SIDE_DP * density) / 4)
    val horizon = height - SkyPainter.LAND * density
    private val first = head + ABOVE_DP * density
    val stepY = (horizon - BELOW_DP * density - first) / 4
    private val middle = width / 2
    val radius = minOf(34 * density, stepY * 0.72f)

    fun x(pleasant: Float) = middle + (pleasant - 3) * stepX
    fun y(energy: Float) = first + (5 - energy) * stepY
    fun pleasant(x: Float) = ((x - middle) / stepX + 3).coerceIn(1f, 5f)
    fun energy(y: Float) = (5 - (y - first) / stepY).coerceIn(1f, 5f)
    fun holds(at: Offset) = at.y in first - stepY / 2..y(1f) + stepY / 2

    companion object {
        const val SIDE_DP = 52
        const val ABOVE_DP = 34
        const val BELOW_DP = 58
    }
}

/**
 * The evening sky is the question: twenty-five stars, and a moon that takes on the day's face where it is put. Across is how
 * pleasant the day was and up is how much energy it had, the long-used pleasure and arousal pair; the face shows what a place
 * means before it is chosen, which twenty-five blank squares did not. Numbers are kept and no emotion is named.
 */
@Composable
private fun DaySky(height: Dp, head: Dp, checkIn: CheckIn?, asleep: Boolean, onPick: (Int, Int) -> Unit) {
    val p = palette
    val fonts = rememberFonts()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val picked by rememberUpdatedState(onPick)
    val rest = if (asleep || checkIn == null) Offset(3f, 3f) else Offset(checkIn.pleasant.toFloat(), checkIn.energy.toFloat())
    val moon = remember { Animatable(rest, Offset.VectorConverter) }
    val feeling = remember { Animatable(if (checkIn == null) Offset(3f, 3f) else rest, Offset.VectorConverter) }
    LaunchedEffect(rest, asleep) {
        launch { feeling.animateTo(if (asleep) Offset(4f, 1f) else rest, spring(stiffness = Spring.StiffnessLow)) }
        moon.animateTo(rest, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow))
    }
    var held by remember { mutableStateOf(false) }
    val face by animateFloatAsState(if (checkIn != null || held || asleep) 1f else 0f, label = "face")
    val sleep by animateFloatAsState(if (asleep) 1f else 0f, spring(stiffness = Spring.StiffnessLow), label = "sleep")
    val tension by animateFloatAsState(checkIn?.tension?.toFloat() ?: 3f, label = "brows")
    val words = skyScaled(14f, most = 1.4f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val density = LocalDensity.current
        val field = remember(maxWidth, height, head, density) { with(density) { DayField(maxWidth.toPx(), head.toPx(), height.toPx(), this.density) } }
        Box(
            Modifier.fillMaxSize()
                .drawWithCache {
                    val sky = SkyPainter(p, size.width, size.height, field.horizon, this.density)
                    val painter = DayPainter(p, field, this.density, fonts, words.toPx())
                    onDrawBehind {
                        drawIntoCanvas { canvas ->
                            val c = canvas.nativeCanvas
                            sky.sky(c)
                            sky.stars(c, strength = sleep)
                            sky.land(c, lit = !asleep)
                            painter.stars(c, moon.value, 1 - sleep)
                            painter.moon(c, moon.value, feeling.value, face, if (checkIn?.tension != null && !asleep) tension else null)
                        }
                    }
                }
                .pointerInput(field, asleep) {
                    if (asleep) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val at = Offset(field.x(moon.value.x), field.y(moon.value.y))
                        if ((down.position - at).getDistance() > field.radius * 1.3f) {
                            // A tap on a star; a swipe that starts here scrolls the page as anywhere else, and one across it does nothing.
                            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                            if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                            if (field.holds(up.position)) picked(field.pleasant(up.position.x).roundToInt(), field.energy(up.position.y).roundToInt())
                            return@awaitEachGesture
                        }
                        down.consume()
                        held = true
                        val before = moon.value
                        var star = nearest(before)
                        val grip = at - down.position
                        var to = before
                        var moved = false
                        val lifted = drag(down.id) { change ->
                            change.consume()
                            moved = moved || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (!moved) return@drag
                            val place = change.position + grip
                            to = Offset(field.pleasant(place.x), field.energy(place.y))
                            if (nearest(to) != star) {
                                star = nearest(to)
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            scope.launch {
                                moon.snapTo(to)
                                feeling.snapTo(to)
                            }
                        }
                        held = false
                        // A finger that came down beside the moon and never moved was meant for the star there; one that the phone took away for a gesture of its own said nothing.
                        val end = if (!lifted) before else nearest(if (moved) to else Offset(field.pleasant(down.position.x), field.energy(down.position.y)))
                        scope.launch { moon.animateTo(end, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) }
                        scope.launch { feeling.animateTo(end) }
                        if (lifted) picked(end.x.toInt(), end.y.toInt())
                    }
                },
        )
        if (!asleep) Stars(field, checkIn, picked)
    }
}

private fun nearest(at: Offset) = Offset(at.x.roundToInt().toFloat(), at.y.roundToInt().toFloat())

/** The stars once more for a screen reader, each a button that says what it stands for; taps by hand are read from the sky itself. */
@Composable
private fun Stars(field: DayField, checkIn: CheckIn?, onPick: (Int, Int) -> Unit) {
    val density = LocalDensity.current
    with(density) {
        for (energy in 5 downTo 1) for (pleasant in 1..5) {
            val spoken = Tone.Mind.day(pleasant, energy, null)
            Box(
                Modifier
                    .offset((field.x(pleasant.toFloat()) - field.stepX / 2).toDp(), (field.y(energy.toFloat()) - field.stepY / 2).toDp())
                    .size(field.stepX.toDp(), field.stepY.toDp())
                    .clearAndSetSemantics {
                        contentDescription = spoken
                        role = Role.Button
                        selected = checkIn?.pleasant == pleasant && checkIn.energy == energy
                        onClick {
                            onPick(pleasant, energy)
                            true
                        }
                    },
            )
        }
    }
}

private class DayPainter(private val p: Palette, private val field: DayField, private val density: Float, fonts: Fonts, private val textSize: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = fonts.regular
        textSize = this@DayPainter.textSize
    }
    private val star = Path().apply {
        val r = 4.6f * density
        val waist = 1.25f * density
        moveTo(0f, -r)
        lineTo(waist, -waist)
        lineTo(r, 0f)
        lineTo(waist, waist)
        lineTo(0f, r)
        lineTo(-waist, waist)
        lineTo(-r, 0f)
        lineTo(-waist, -waist)
        close()
    }

    /** The field with a word at each of its four edges; a word gives way when the moon comes near. */
    fun stars(canvas: Canvas, moon: Offset, strength: Float) {
        if (strength <= 0f) return
        fill.color = faded(p.star, 0.72f * strength)
        for (energy in 1..5) for (pleasant in 1..5) {
            canvas.save()
            canvas.translate(field.x(pleasant.toFloat()), field.y(energy.toFloat()))
            canvas.drawPath(star, fill)
            canvas.restore()
        }
        val lift = (text.descent() - text.ascent()) / 2 - text.descent()
        val side = field.stepX * 0.3f
        word(canvas, Brief.Evening.HARD, field.x(1f) - side, field.y(3f) + lift, Paint.Align.RIGHT, moon, strength)
        word(canvas, Brief.Evening.GOOD, field.x(5f) + side, field.y(3f) + lift, Paint.Align.LEFT, moon, strength)
        word(canvas, Brief.Evening.LIVELY, field.x(3f), field.y(5f) - 13 * density, Paint.Align.CENTER, moon, strength)
        word(canvas, Brief.Evening.TIRED, field.x(3f), field.y(1f) + 13 * density + textSize * 0.75f, Paint.Align.CENTER, moon, strength)
    }

    private fun word(canvas: Canvas, word: String, x: Float, y: Float, align: Paint.Align, moon: Offset, strength: Float) {
        val near = hypot(field.x(moon.x) - x, field.y(moon.y) - y)
        text.textAlign = align
        text.color = faded(p.onSky, strength * ((near - field.radius) / (field.radius * 0.6f)).coerceIn(0f, 1f))
        canvas.drawText(word, x, y, text)
    }

    fun moon(canvas: Canvas, at: Offset, feeling: Offset, face: Float, tension: Float?) {
        val x = field.x(at.x)
        val y = field.y(at.y)
        fill.color = faded(p.moon, 0.13f)
        canvas.drawCircle(x, y, field.radius * 1.42f, fill)
        // Not answered yet: a pale moon without a face, waiting to be put somewhere.
        fill.color = faded(p.moon, 0.56f + 0.44f * face)
        canvas.drawCircle(x, y, field.radius, fill)
        if (face <= 0f) return
        val layer = canvas.saveLayerAlpha(x - field.radius, y - field.radius, x + field.radius, y + field.radius, (255 * face).toInt())
        FacePainter.draw(canvas, p, x, y, field.radius, feeling.x, feeling.y, tension, skin = p.moon)
        canvas.restoreToCount(layer)
    }
}

/** Optional, after the star: the day's own face, calmer or tenser; the same one twice takes it back. */
@Composable
private fun TensionRow(checkIn: CheckIn, onPick: (CheckIn) -> Unit) {
    val p = palette
    Lane(padding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (tension in 1..5) {
                val on = checkIn.tension == tension
                val spoken = Tone.Mind.tension(tension)
                Box(
                    Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Button) { onPick(checkIn.copy(tension = if (on) null else tension)) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = spoken
                            selected = on
                        },
                    contentAlignment = Alignment.Center,
                ) { Face(checkIn.copy(tension = tension), 48.dp, ringed = on) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
            for (word in listOf(Brief.Evening.CALM, Brief.Evening.TENSE)) Text(word, style = MaterialTheme.typography.labelMedium, color = Color(p.soft))
        }
    }
}

/** A day's face in a square of [size]. */
@Composable
fun Face(checkIn: CheckIn, size: Dp, modifier: Modifier = Modifier, ringed: Boolean = false) {
    val p = palette
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        drawIntoCanvas { canvas ->
            val radius = this.size.minDimension / 2 * 0.8f
            FacePainter.draw(canvas.nativeCanvas, p, center.x, center.y, radius, checkIn.pleasant.toFloat(), checkIn.energy.toFloat(), checkIn.tension?.toFloat())
        }
        if (ringed) drawCircle(Color(p.accent), this.size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
    }
}

/** The light at the eyes against the evening's 10 lux: the whole modelled range under it, across it, or over it. */
fun lightLevel(band: Band): Int = when {
    band.high < MelanopicTargets.EVENING_MAX_LUX -> 0
    band.low > MelanopicTargets.EVENING_MAX_LUX -> 2
    else -> 1
}

/**
 * The light now, seen and not counted: a lamp, a word for it, and where it lies between a night's light and a day's, with a
 * gap at the evening's 10 lux. The figures are for whoever taps. Without a measured room it is this screen alone that is
 * meant, and both the picture and the word say so.
 */
@Composable
private fun LightCard(light: LightNow) {
    val p = palette
    val level = lightLevel(light.band)
    val name = when (level) {
        0 -> if (light.room) Brief.Evening.DIM else Brief.Evening.SCREEN_DIM
        1 -> if (light.room) Brief.Evening.EDGE else Brief.Evening.SCREEN_EDGE
        else -> if (light.room) Brief.Evening.BRIGHT else Brief.Evening.SCREEN_BRIGHT
    }
    val spoken = Tone.Light.now(name, luxText(light.band), light.room)
    var about by remember { mutableStateOf(false) }
    Lane(onClick = { about = true }, label = Tone.Press.about(Tone.Light.SECTION), padding = PaddingValues(start = 10.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)) {
        Row(Modifier.clearAndSetSemantics { contentDescription = spoken }.heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Lamp(level, screen = !light.room)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = Color(p.ink))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Symbol(R.drawable.ic_moon, size = 15.dp, tint = p.soft)
                    LightScale(light.band, Modifier.weight(1f))
                    Symbol(R.drawable.ic_sun, size = 17.dp, tint = p.soft)
                }
            }
        }
    }
    if (about) InfoDialog(Tone.Light.SECTION, "$spoken\n\n${Tone.Light.NOW_NOTE}") { about = false }
}

/** Where [lux] stands between 1 and 100 on a scale on which every doubling is as wide as the next, as eyes take it; 10 is its middle. */
internal fun onLightScale(lux: Double): Float = (log10(lux.coerceIn(1.0, 100.0)) / 2).toFloat()

/** Lamplight on a lane: the sun's own yellow, which the pale lanes of the day would swallow. */
private fun lamplight(p: Palette) = Color(if (p.light) p.pillTo else p.sun)

/** The scale in two empty halves with a gap at the evening's 10 lux; the whole modelled range is lit. */
@Composable
private fun LightScale(band: Band, modifier: Modifier) {
    val p = palette
    androidx.compose.foundation.Canvas(modifier.height(10.dp)) {
        val round = CornerRadius(size.height / 2)
        val gap = 3.dp.toPx()
        val middle = size.width / 2
        fun x(lux: Double) = onLightScale(lux) * size.width
        for ((from, to) in listOf(0f to middle - gap / 2, middle + gap / 2 to size.width)) {
            val line = 1.dp.toPx()
            drawRoundRect(Color(faded(p.soft, 0.8f)), Offset(from + line / 2, line / 2), Size(to - from - line, size.height - line), round, style = Stroke(line))
            val reached = if (from == 0f) band.low <= MelanopicTargets.EVENING_MAX_LUX else band.high >= MelanopicTargets.EVENING_MAX_LUX
            if (!reached) continue
            // Never thinner than a dot, or a light at one end of the scale would not be on it.
            val left = x(band.low).coerceIn(from, to - size.height)
            val right = x(band.high).coerceIn(left + size.height, to)
            drawRoundRect(lamplight(p), Offset(left, 0f), Size(right - left, size.height), round)
        }
    }
}

/** A lamp that throws more light the more there is, or a phone where [screen] is all that is known. */
@Composable
private fun Lamp(level: Int, screen: Boolean) {
    val p = palette
    val reach by animateFloatAsState(20f + 6f * level, label = "lamp")
    androidx.compose.foundation.Canvas(Modifier.size(64.dp)) {
        val u = this.size.width / 64
        val sun = lamplight(p)
        val x = this.size.width / 2
        if (screen) {
            drawCircle(sun.copy(alpha = 0.14f + 0.08f * level), reach * u, Offset(x, 32 * u))
            drawRoundRect(sun, Offset(x - 9 * u, 15 * u), Size(18 * u, 34 * u), CornerRadius(4 * u))
            drawRoundRect(Color(p.lane), Offset(x - 6.5f * u, 18.5f * u), Size(13 * u, 24 * u), CornerRadius(1.5f * u))
            return@Canvas
        }
        drawCircle(sun.copy(alpha = 0.14f + 0.08f * level), reach * u, Offset(x, 26 * u))
        val shade = androidx.compose.ui.graphics.Path().apply {
            moveTo(x - 9 * u, 12 * u)
            lineTo(x + 9 * u, 12 * u)
            lineTo(x + 16 * u, 32 * u)
            lineTo(x - 16 * u, 32 * u)
            close()
        }
        drawPath(shade, sun)
        val foot = Color(p.soft)
        drawRect(foot, Offset(x - 1.25f * u, 32 * u), Size(2.5f * u, 17 * u))
        drawRoundRect(foot, Offset(x - 10 * u, 49 * u), Size(20 * u, 3.5f * u), CornerRadius(2 * u))
    }
}

/** The morning's alarm when the phone's answer can be believed, and otherwise the way to the clock. */
@Composable
private fun AlarmTile(state: TonightState, modifier: Modifier, onAlarms: () -> Unit) {
    val p = palette
    val at = state.alarmAt?.let { clockText(it, state.offsetMinutes) }
    Row(
        modifier.clip(CardShape).background(Color(p.lane)).clickable(role = Role.Button, onClick = onAlarms)
            .then(if (at != null) Modifier.semantics(mergeDescendants = true) { contentDescription = "${Brief.Evening.ALARM} $at" } else Modifier)
            .heightIn(min = 68.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Symbol(R.drawable.ic_bell, size = 24.dp, tint = p.sun.takeUnless { p.light } ?: p.accent)
        Text(at ?: Brief.Evening.ALARMS, style = MaterialTheme.typography.titleMedium, color = Color(p.ink))
    }
}

/** It takes the place of the button that was just pressed, so for a moment the second half of a double tap undoes nothing. */
@Composable
private fun Said(at: String, modifier: Modifier, onTakeBack: () -> Unit) {
    val p = palette
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(DOUBLE_TAP_MS)
        settled = true
    }
    Row(modifier.clip(CardShape).background(Color(p.lane)).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        // Drawn as the alarm beside it is, a symbol and a time; in words it broke in the middle.
        val spoken = Brief.Evening.saidAt(at)
        Row(
            Modifier.weight(1f).clearAndSetSemantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Symbol(R.drawable.ic_moon, size = 22.dp, tint = p.sun.takeUnless { p.light } ?: p.accent)
            Text(at, style = MaterialTheme.typography.titleMedium, color = Color(p.ink), maxLines = 1)
        }
        TextButton({ if (settled) onTakeBack() }, Modifier.heightIn(min = 48.dp)) { Text(Brief.Night.UNDO, style = MaterialTheme.typography.titleSmall) }
    }
}

/** The last seven days as the faces they were given, once there is one: an answer should not vanish into the app. */
@Composable
private fun FacesBack(state: TonightState) {
    val p = palette
    val week = List(7) { state.today.minusDays(6L - it) }
    if (week.none { it in state.days }) return
    Lane(padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (day in week) {
                val checkIn = state.days[day]
                val spoken = formatNight(day.toString()) + ". " + (checkIn?.let { Tone.Mind.day(it.pleasant, it.energy, it.tension) } ?: Brief.Night.NOTHING)
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        if (checkIn != null) Face(checkIn, 38.dp) else Dot()
                    }
                    Text(dayLetter(day), style = MaterialTheme.typography.labelMedium, color = Color(if (day == state.today) p.ink else p.soft))
                }
            }
        }
    }
}

/** A day in the row without anything to show. */
@Composable
fun Dot(modifier: Modifier = Modifier) = Box(modifier.size(5.dp).clip(CircleShape).background(Color(faded(palette.soft, 0.85f))))
