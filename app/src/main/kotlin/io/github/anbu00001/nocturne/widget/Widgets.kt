package io.github.anbu00001.nocturne.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.anbu00001.nocturne.MainActivity
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.hold
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.ui.Fonts
import io.github.anbu00001.nocturne.ui.clockText
import io.github.anbu00001.nocturne.ui.paletteFor
import io.github.anbu00001.nocturne.ui.spokenFaces
import io.github.anbu00001.nocturne.ui.spokenFigures
import io.github.anbu00001.nocturne.ui.spokenNight
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import kotlin.math.sqrt

/**
 * Last night on the home screen, and the user's word on it in one tap; in the evening how the day was, then good night. It is
 * the part of Nocturne that worked: of 62 nights before it existed 2 had the user's word, of the 13 after it 11 did, while the
 * app itself was opened ever less. Most looks at a tracker are glances of a few seconds (Gouveia et al., UbiComp 2015), and a
 * diary on the home screen was kept where one inside an app was not (SleepTight, Choe et al., UbiComp 2015).
 *
 * None of the widgets is a notification (spec §7): they never light the screen, sound or appear anywhere the user did not put
 * them. Plain RemoteViews, not Glance: a picture and a few places to press do not need a second Compose runtime in the APK.
 */
class NocturneWidget : PictureWidget()

/** How was today, in two taps on faces, then the week's faces given back. */
class DayWidget : PictureWidget()

/** Four weeks of nights as columns on one clock, before the light of the usual hours. */
class MonthWidget : PictureWidget()

/** A moon of one cell: last night's length by day, good night with one tap in the evening. */
class MoonWidget : PictureWidget()

abstract class PictureWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = redraw(context)

    /** Resized: a picture is drawn for the space it has. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = redraw(context)

    /** The broadcast is held until the pictures are out. */
    private fun redraw(context: Context) {
        val app = context.applicationContext as? NocturneApp ?: return
        hold(app, Widgets.refresh(app))
    }
}

/** Each widget Nocturne has, with the size its picture is shown at where none is placed yet. */
enum class WidgetKind(val receiver: Class<out PictureWidget>, val title: String, val about: String, val width: Float, val height: Float) {
    NIGHT(NocturneWidget::class.java, Brief.Widget.NIGHT, Brief.Widget.NIGHT_ABOUT, 330f, 170f),
    DAY(DayWidget::class.java, Brief.Widget.DAY, Brief.Widget.DAY_ABOUT, 330f, 90f),
    MONTH(MonthWidget::class.java, Brief.Widget.MONTH, Brief.Widget.MONTH_ABOUT, 330f, 190f),
    MOON(MoonWidget::class.java, Brief.Widget.MOON, Brief.Widget.MOON_ABOUT, 76f, 76f),
}

/**
 * What one widget shows at one size: its picture, what a screen reader says for it, and where it can be pressed. The intents are
 * made only for a widget that is put out: to Android one made for a mere picture is the same as the one on the home screen, and
 * would give that its own extras.
 */
internal class Scene(val places: Places, val spoken: String, val taps: List<Tap>, val open: (() -> PendingIntent)?, val draw: WidgetPainter.(Canvas) -> Unit)

internal class Tap(val spoken: String, val intent: () -> PendingIntent)

object Widgets {
    /** [update] off the main thread, for whoever cannot wait. */
    fun refresh(app: NocturneApp): Job = app.appScope.launch { update(app) }

    /** One redraw at a time, each reading the database itself, so that the last one out is also the newest. */
    private val drawing = Mutex()

    /** Redraws every placed widget from the database; returns once the phone has them. Costs nothing when none is placed. */
    suspend fun update(app: NocturneApp) = drawing.withLock {
        val manager = AppWidgetManager.getInstance(app) ?: return@withLock
        val placed = WidgetKind.entries.flatMap { kind -> manager.getAppWidgetIds(ComponentName(app, kind.receiver)).map { kind to it } }
        if (placed.isEmpty()) return@withLock
        val state = WidgetState.load(app, System.currentTimeMillis())
        for ((kind, id) in placed) manager.updateAppWidget(id, views(app, kind, state, sizes(manager.getAppWidgetOptions(id), kind)))
    }

    /** One widget's picture alone, for the gallery in Settings and the launcher's picker. */
    internal fun picture(context: Context, kind: WidgetKind, state: WidgetState, density: Float, colors: Palette = paletteFor(context, state.evening), w: Float = kind.width, h: Float = kind.height): Bitmap =
        WidgetPainter(context, colors, Fonts(context), corner(context)).run { scene(context, kind, state, w, h).let { scene -> picture(w, h, density) { scene.draw(this@run, this) } } }

    /** Every size the launcher may show this widget at; from Android 12 it names them. Before that it gives one range, narrow and high for a phone held upright. */
    private fun sizes(options: Bundle, kind: WidgetKind): List<SizeF> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION") // the typed getter needs API 33
            options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.filter { it.width > 0 && it.height > 0 }?.takeIf { it.isNotEmpty() }?.let { return it.distinct().take(MAX_SIZES) }
        }
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 }?.toFloat() ?: kind.width
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 }?.toFloat() ?: kind.height
        return listOf(SizeF(width, height))
    }

    /** RemoteViews takes at most 16 layouts by size; a launcher names two or four, and each one here carries a picture. */
    private const val MAX_SIZES = 6

    /**
     * All pictures of one widget together. Android refuses an update whose pictures hold more than one and a half screens of
     * pixels (AppWidgetServiceImpl), 6.9 MB on a 720 by 1612 screen; this stays well under it by drawing coarser when it must.
     */
    internal const val MOST_BYTES = 5_000_000

    internal fun densityFor(sizes: List<SizeF>, density: Float): Float {
        val bytes = sizes.sumOf { (it.width * density).toDouble() * (it.height * density) * 4 }
        return if (bytes <= MOST_BYTES) density else (density * sqrt(MOST_BYTES / bytes)).toFloat()
    }

    internal fun views(context: Context, kind: WidgetKind, state: WidgetState, sizes: List<SizeF>): RemoteViews {
        val painter = WidgetPainter(context, paletteFor(context, state.evening), Fonts(context), corner(context))
        val density = densityFor(sizes, context.resources.displayMetrics.density)
        fun one(size: SizeF): RemoteViews {
            val scene = scene(context, kind, state, size.width, size.height)
            return RemoteViews(context.packageName, scene.places.layout).apply {
                setImageViewBitmap(R.id.widget_picture, painter.picture(size.width, size.height, density) { scene.draw(painter, this) })
                setContentDescription(R.id.widget_picture, scene.spoken)
                scene.open?.let { setOnClickPendingIntent(android.R.id.background, it()) }
                val ids = if (scene.places == Places.NONE) emptyList() else if (scene.places == Places.FACES) PLACES else PLACES.take(2)
                ids.forEachIndexed { i, id ->
                    val tap = scene.taps.getOrNull(i)
                    setViewVisibility(id, if (tap == null) View.GONE else View.VISIBLE)
                    if (tap != null) {
                        setContentDescription(id, tap.spoken)
                        setOnClickPendingIntent(id, tap.intent())
                    }
                }
            }
        }
        return if (sizes.size > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RemoteViews(sizes.associateWith(::one)) else one(sizes.first())
    }

    private val PLACES = listOf(R.id.widget_place_1, R.id.widget_place_2, R.id.widget_place_3, R.id.widget_place_4, R.id.widget_place_5)

    /** The corners the launcher gives widgets from Android 12, and one like them before that. In dp. */
    private fun corner(context: Context): Float =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / context.resources.displayMetrics.density else 22f

    internal fun scene(context: Context, kind: WidgetKind, state: WidgetState, w: Float, h: Float): Scene {
        val shape = Shape.of(w, h)
        return when (kind) {
            WidgetKind.NIGHT -> when (state.moment) {
                Moment.NIGHT -> night(context, state, w, h, shape)
                Moment.DAY -> day(context, state, w, h)
                Moment.BED -> bed(context, state, w, h, shape)
                Moment.ASLEEP -> asleep(context, state, w, h, shape)
            }
            WidgetKind.DAY -> if (state.asksAboutDay) day(context, state, w, h) else week(context, state, w, h)
            WidgetKind.MONTH -> month(context, state, w, h)
            WidgetKind.MOON -> moon(context, state, w, h)
        }
    }

    private fun night(context: Context, state: WidgetState, w: Float, h: Float, shape: Shape): Scene {
        val night = state.night ?: return Scene(Places.NONE, Brief.Night.EMPTY, emptyList(), open(context, Show.NIGHT)) { night(it, w, h, state, shape, Places.NONE, emptyList()) }
        val drawn = night.drawn
        val rival = night.rival
        val name = state.olderNight
        // Whose night it is must be read before it is answered for; the narrow ones have no line left for that.
        val answerable = name == null || shape == Shape.WIDE || shape == Shape.TALL
        fun spoken(text: String) = listOfNotNull(name, text).joinToString(". ")
        if (night.canConfirm && rival != null && (name == null || w >= Shape.WIDE_WIDTH)) {
            val room = h - Places.TITLE
            val places = when {
                shape == Shape.TALL || w < Shape.WIDE_WIDTH && room >= 2 * Shape.FINGER -> Places.STACK
                w >= Shape.WIDE_WIDTH && room >= Shape.FINGER -> Places.HALVES
                // No room for two answers, and a Yes would pass for a choice between them: the app asks instead.
                shape == Shape.ROW -> return Scene(Places.NONE, spoken(Brief.Night.WHICH), emptyList(), open(context, Show.NIGHT)) { whichOnly(it, w, h, spoken(Brief.Night.WHICH)) }
                else -> return Scene(Places.NONE, spoken(spokenNight(drawn)), emptyList(), open(context, Show.NIGHT)) { night(it, w, h, state, shape, Places.NONE, emptyList()) }
            }
            // Earliest first and not likeliest first, because the order must not hint at an answer.
            val (first, second) = listOf(drawn, rival).sortedBy { it.onsetTs }
            val taps = listOf(first, second).map { option -> Tap(spokenNight(option), answer(context, WidgetTap.Does.RIGHT, option)) }
            return Scene(places, spoken(Brief.Night.WHICH), taps, open(context, Show.NIGHT)) { which(it, w, h, first, second, places, spoken(Brief.Night.WHICH)) }
        }
        val presses = when {
            shape == Shape.SMALL || !answerable -> emptyList()
            // With two readings and no room to show both, a Yes would settle on one that has a rival unseen.
            night.canConfirm && rival == null -> listOf(Press.YES, Press.FIX)
            night.canUndo && state.justAnswered -> listOf(Press.UNDO)
            else -> emptyList()
        }
        val places = if (presses.isEmpty()) Places.NONE else shape.places
        val taps = presses.map { press ->
            Tap(press.label, when (press) {
                Press.YES -> answer(context, WidgetTap.Does.RIGHT, drawn)
                Press.UNDO -> answer(context, WidgetTap.Does.UNDO, drawn)
                else -> open(context, Show.FIX, drawn.date)
            })
        }
        val question = Brief.Night.ASK.takeIf { Press.YES in presses }
        return Scene(places, listOfNotNull(spoken(spokenNight(drawn)), question).joinToString(". "), taps, open(context, Show.NIGHT)) { night(it, w, h, state, shape, places, presses) }
    }

    private fun day(context: Context, state: WidgetState, w: Float, h: Float): Scene {
        if (w < FACES_FROM || h < FACES_HIGH) return Scene(Places.NONE, Brief.Evening.ASK, emptyList(), open(context, Show.TONIGHT)) { questionOnly(it, w, h) }
        val pleasant = state.halfAnswer
        val taps = (1..5).map { value ->
            if (pleasant == null) Tap(Tone.Mind.pleasant(value), feel(context, state, value, null)) else Tap(Tone.Mind.energy(value), feel(context, state, pleasant, value))
        }
        return Scene(Places.FACES, if (pleasant == null) Brief.Evening.ASK else Brief.Evening.ENERGY, taps, null) { question(it, w, h, state) }
    }

    /** Five places of 48 dp, and room for a line above faces that can be told apart. */
    private const val FACES_FROM = 240f
    private const val FACES_HIGH = 56f

    private fun week(context: Context, state: WidgetState, w: Float, h: Float): Scene {
        val days = List(7) { state.today.minusDays(6L - it) }
        return Scene(Places.NONE, "${Brief.Patterns.DAYS}. ${spokenFaces(days, state.faces)}", emptyList(), open(context, Show.TONIGHT)) { faces(it, w, h, state) }
    }

    private fun bed(context: Context, state: WidgetState, w: Float, h: Float, shape: Shape): Scene {
        val goodNight = goodNight(context, state)
        if (shape == Shape.SMALL) return Scene(Places.NONE, Brief.Evening.GOOD_NIGHT, emptyList(), goodNight) { bed(it, w, h, state, shape, Places.NONE) }
        return Scene(shape.places, spokenEvening(state), listOf(Tap(Brief.Evening.GOOD_NIGHT, goodNight)), open(context, Show.TONIGHT)) { bed(it, w, h, state, shape, shape.places) }
    }

    private fun asleep(context: Context, state: WidgetState, w: Float, h: Float, shape: Shape): Scene {
        val spoken = "${Brief.Widget.ASLEEP}. ${spokenEvening(state)}"
        if (!state.justSaid) return Scene(Places.NONE, spoken, emptyList(), open(context, Show.TONIGHT)) { asleep(it, w, h, state, shape, Places.NONE) }
        if (shape != Shape.SMALL) {
            val back = Tap(Brief.Night.UNDO, takeBack(context, state))
            return Scene(shape.places, spoken, listOf(back), open(context, Show.TONIGHT)) { asleep(it, w, h, state, shape, shape.places) }
        }
        val (says, press) = said(context, state, WidgetPainter.undoFits(w, h))
        return Scene(Places.NONE, says, emptyList(), press) { asleep(it, w, h, state, shape, Places.NONE) }
    }

    /** Good night was said and all of the picture is one place to press: that takes it back only where the picture says so. */
    private fun said(context: Context, state: WidgetState, undo: Boolean): Pair<String, () -> PendingIntent> =
        if (state.justSaid && undo) "${Brief.Widget.ASLEEP}. ${Brief.Night.UNDO}" to takeBack(context, state) else Brief.Widget.ASLEEP to open(context, Show.TONIGHT)

    private fun spokenEvening(state: WidgetState): String = listOfNotNull(
        state.checkIn?.let { Tone.Mind.today(it.pleasant, it.energy, it.tension) },
        state.alarmAt?.let { "${Brief.Evening.ALARM} ${clockText(it, state.offsetMinutes)}" },
    ).joinToString(". ").ifEmpty { Brief.Nav.TONIGHT }

    private fun month(context: Context, state: WidgetState, w: Float, h: Float): Scene {
        val spoken = state.figures?.let(::spokenFigures) ?: Brief.Month.pending(state.nights.count { it.span != null })
        return Scene(Places.NONE, "${Brief.Widget.MONTH}. $spoken", emptyList(), open(context, Show.MONTH)) { month(it, w, h, state) }
    }

    private fun moon(context: Context, state: WidgetState, w: Float, h: Float): Scene {
        val worded = WidgetPainter.moonHasWords(w, h)
        val (spoken, tap) = when {
            state.saidAt != null -> said(context, state, worded && WidgetPainter.undoFits(w, h))
            state.beforeSleep && !worded && state.late -> Brief.Nav.TONIGHT to open(context, Show.TONIGHT)
            state.beforeSleep -> Brief.Evening.GOOD_NIGHT to goodNight(context, state, wordless = !worded)
            else -> (state.night?.drawn?.let { listOfNotNull(state.olderNight, spokenNight(it)).joinToString(". ") } ?: Brief.Night.EMPTY) to open(context, Show.NIGHT)
        }
        return Scene(Places.NONE, spoken, emptyList(), tap) { moon(it, w, h, state) }
    }

    /** Pending intents that differ in their extras alone are one and the same to Android, so every page has its own number, and Fix one for every night. */
    private enum class Show(val code: Int) { NIGHT(1), FIX(2), MONTH(7), TONIGHT(8) }

    /** Opens Nocturne on what the widget was about; [fix]: the night to put right. A fresh task, so the extras are read. */
    private fun open(context: Context, show: Show, fix: LocalDate? = null): () -> PendingIntent = {
        PendingIntent.getActivity(
            context,
            show.code + 10 * (fix?.toEpochDay() ?: 0).toInt(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(MainActivity.EXTRA_SHOW_LAST_NIGHT, show == Show.NIGHT || show == Show.FIX)
                .putExtra(MainActivity.EXTRA_FIX_NIGHT, fix?.toString())
                .putExtra(MainActivity.EXTRA_SHOW_MONTH, show == Show.MONTH)
                .putExtra(MainActivity.EXTRA_SHOW_TONIGHT, show == Show.TONIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun answer(context: Context, does: WidgetTap.Does, night: DrawnNight) =
        tapped(context, WidgetTap(does, night.date, onsetTs = night.onsetTs, wakeTs = night.wakeTs, offsetMinutes = night.offsetMinutes))

    private fun feel(context: Context, state: WidgetState, pleasant: Int, energy: Int?) =
        tapped(context, WidgetTap(WidgetTap.Does.FEEL, state.today, pleasant = pleasant, energy = energy ?: 0, until = state.until))

    private fun goodNight(context: Context, state: WidgetState, wordless: Boolean = false) =
        tapped(context, WidgetTap(WidgetTap.Does.GOOD_NIGHT, state.today, until = state.until, wordless = wordless))

    private fun takeBack(context: Context, state: WidgetState) = tapped(context, WidgetTap(WidgetTap.Does.TAKE_BACK, state.today, saidAt = state.saidAt ?: 0))

    private fun tapped(context: Context, tap: WidgetTap): () -> PendingIntent = {
        PendingIntent.getBroadcast(
            context, 0, Intent(context, WidgetTapReceiver::class.java).setData(tap.address()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
