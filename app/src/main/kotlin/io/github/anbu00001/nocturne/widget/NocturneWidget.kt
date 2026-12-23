package io.github.anbu00001.nocturne.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.anbu00001.nocturne.MainActivity
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.ribbon.RibbonAxis
import io.github.anbu00001.nocturne.core.ribbon.RibbonNight
import io.github.anbu00001.nocturne.core.ribbon.RibbonShape
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.RibbonNights
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.ui.NightState
import io.github.anbu00001.nocturne.ui.RibbonColors
import io.github.anbu00001.nocturne.ui.RibbonPainter
import io.github.anbu00001.nocturne.ui.ShownNight
import io.github.anbu00001.nocturne.ui.clockText
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import io.github.anbu00001.nocturne.ui.dayLetter
import io.github.anbu00001.nocturne.ui.lengthText
import io.github.anbu00001.nocturne.ui.rangeText
import io.github.anbu00001.nocturne.ui.spokenNight
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What a widget draws, whatever its size. */
data class WidgetState(
    val night: ShownNight?,
    /** Up to seven nights, oldest first, the shown one last. */
    val week: List<RibbonNight> = emptyList(),
    /** Answered from here or the app moments ago: the tick is an undo until the next redraw after that. */
    val justAnswered: Boolean = false,
)

/**
 * The home-screen widget: last night as a ribbon, and the user's word on it in one tap. It is the part of Nocturne that
 * worked: of 62 nights before it existed 2 had the user's word, of the 13 after it 11 did, while the app itself was opened
 * ever less. Most looks at a tracker are glances of a few seconds (Gouveia et al., UbiComp 2015), and a diary on the home
 * screen was kept where one inside an app was not (SleepTight, Choe et al., UbiComp 2015).
 *
 * It is not a notification (spec §7): it never lights the screen, sounds or appears anywhere the user did not put it.
 * Plain RemoteViews, not Glance: a few views and a small bitmap do not need a second Compose runtime in the APK.
 */
class NocturneWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    /** Resized: a ribbon is a bitmap drawn for the space it has. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    companion object {
        private const val UNDO_MS = 15 * LocalClock.MINUTE_MS

        /** Redraws every placed widget from the database, off the main thread. Costs nothing when none is placed. */
        fun refresh(context: Context) {
            val app = context.applicationContext as NocturneApp
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, NocturneWidget::class.java))
            if (ids.isEmpty()) return
            app.appScope.launch {
                val state = load(app, System.currentTimeMillis())
                for (id in ids) manager.updateAppWidget(id, views(app, state, sizes(manager.getAppWidgetOptions(id))))
            }
        }

        private suspend fun load(app: NocturneApp, now: Long): WidgetState {
            val dao = app.database.sleep()
            val nights = dao.nights()
            val reports = dao.reports().associateBy { it.dateOfNight }
            val state = NightState.of(nights, reports, now, currentOffsetMinutes(now))
            val shown = state.night ?: return WidgetState(null)
            val date = shown.ribbon.date.toString()
            val use = RibbonNights(app.database, app.deviceProfile.sleepConfig()).of(nights.last { it.dateOfNight == date }).use
            val night = shown.copy(ribbon = shown.ribbon.copy(use = use))
            val week = (state.others.filter { it.date != shown.ribbon.date } + night.ribbon).sortedBy { it.date }.takeLast(NightState.WEEK)
            val answeredAt = reports[date]?.takeIf { it.confirmed }?.reportedAt
            return WidgetState(night, week, justAnswered = answeredAt != null && now - answeredAt in 0 until UNDO_MS)
        }

        /** Every size the launcher may show this widget at; from Android 12 it names them, before that it gives one range. */
        private fun sizes(options: Bundle): List<SizeF> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION") // the typed getter needs API 33
                options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.takeIf { it.isNotEmpty() }?.let { return it.distinct().take(MAX_SIZES) }
            }
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 250
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).takeIf { it > 0 } ?: 110
            return listOf(SizeF(width.toFloat(), height.toFloat()))
        }

        /** RemoteViews takes at most 16 layouts by size; a launcher names two or four. */
        private const val MAX_SIZES = 16

        internal fun views(context: Context, state: WidgetState, sizes: List<SizeF>): RemoteViews =
            if (sizes.size > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                RemoteViews(sizes.associateWith { views(context, state, it) })
            } else {
                views(context, state, sizes.first())
            }

        internal fun views(context: Context, state: WidgetState, size: SizeF): RemoteViews {
            val night = state.night
            val rival = night?.rival
            return when {
                size.height < ROW_BELOW_DP -> row(context, state, size)
                size.width < SQUARE_BELOW_DP -> square(context, state, size)
                night != null && rival != null -> choice(context, night.ribbon, rival, size)
                size.height < WEEK_FROM_DP -> row(context, state, size)
                else -> week(context, state, size)
            }
        }

        private const val ROW_BELOW_DP = 100f
        private const val SQUARE_BELOW_DP = 200f
        private const val WEEK_FROM_DP = 130f
        private const val BUTTONS_FROM_DP = 200f
        private const val BUTTON_DP = 56f

        private fun row(context: Context, state: WidgetState, size: SizeF): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_row)
            val buttons = headline(context, views, state, withButtons = size.width >= BUTTONS_FROM_DP)
            val width = size.width - 30 - buttons * BUTTON_DP
            views.setImageViewBitmap(R.id.widget_ribbon, ribbon(context, state.night?.ribbon, width, 14f))
            return views
        }

        private fun square(context: Context, state: WidgetState, size: SizeF): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_square)
            headline(context, views, state, withButtons = null)
            views.setTextViewText(R.id.widget_times, times(state.night))
            views.setImageViewBitmap(R.id.widget_ribbon, ribbon(context, state.night?.ribbon, size.width - 32, 24f))
            return views
        }

        private fun week(context: Context, state: WidgetState, size: SizeF): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_week)
            headline(context, views, state, withButtons = true)
            views.setTextViewText(R.id.widget_times, times(state.night))
            views.setImageViewBitmap(R.id.widget_ribbon, stack(context, state.week, size.width - 36, size.height - 84))
            return views
        }

        /** An unsure night: two answers to tap, and no tick that would agree with the first by habit. */
        private fun choice(context: Context, first: RibbonNight, second: RibbonNight, size: SizeF): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_choice)
            views.setOnClickPendingIntent(R.id.widget_root, open(context, fix = false))
            views.setTextViewText(R.id.widget_question, Brief.Widget.ASLEEP_FROM)
            val axis = RibbonAxis.of(listOf(first, second))
            val ids = listOf(
                listOf(R.id.widget_option_a, R.id.widget_option_a_from, R.id.widget_option_a_length, R.id.widget_option_a_ribbon),
                listOf(R.id.widget_option_b, R.id.widget_option_b_from, R.id.widget_option_b_length, R.id.widget_option_b_ribbon),
            )
            listOf(first, second).sortedBy { it.onsetTs }.zip(ids) { option, (box, from, length, ribbon) ->
                views.setTextViewText(from, clockText(option.onsetTs!!, option.offsetMinutes))
                views.setTextViewText(length, lengthText(option))
                views.setImageViewBitmap(ribbon, ribbon(context, option.copy(theirs = true, use = emptyList()), (size.width - 38) / 2 - 28, 10f, axis))
                views.setContentDescription(box, rangeText(option))
                val code = if (box == R.id.widget_option_a) REQUEST_OPTION_A else REQUEST_OPTION_B
                views.setOnClickPendingIntent(box, tap(context, WidgetTapReceiver.CHOOSE, option, code))
            }
            return views
        }

        /** The length and the buttons that apply. Returns how many buttons show; [withButtons] null where the layout has none. */
        private fun headline(context: Context, views: RemoteViews, state: WidgetState, withButtons: Boolean?): Int {
            val night = state.night
            views.setOnClickPendingIntent(R.id.widget_root, open(context, fix = false))
            views.setTextViewText(R.id.widget_length, night?.let { lengthText(it.ribbon) } ?: Brief.Night.EMPTY)
            if (night != null) views.setContentDescription(R.id.widget_length, spokenNight(night.ribbon))
            if (withButtons == null) return 0
            // With a second answer on offer, the tick would pass for the user's choice: opening the app asks instead.
            val right = withButtons && night != null && night.canConfirm && night.rival == null
            val undo = withButtons && night != null && night.canUndo && state.justAnswered
            val fix = withButtons && night != null && !undo && (night.canConfirm || night.canUndo)
            button(views, R.id.widget_right, right, Brief.Night.RIGHT) { tap(context, WidgetTapReceiver.RIGHT, night!!.ribbon, REQUEST_RIGHT) }
            button(views, R.id.widget_undo, undo, Brief.Night.UNDO) { tap(context, WidgetTapReceiver.UNDO, night!!.ribbon, REQUEST_UNDO) }
            button(views, R.id.widget_fix, fix, Brief.Night.FIX) { open(context, fix = true) }
            return listOf(right, undo, fix).count { it }
        }

        private fun button(views: RemoteViews, id: Int, shown: Boolean, label: String, onTap: () -> PendingIntent) {
            views.setViewVisibility(id, if (shown) View.VISIBLE else View.GONE)
            if (!shown) return
            views.setContentDescription(id, label)
            views.setOnClickPendingIntent(id, onTap())
        }

        private fun times(night: ShownNight?): String = night?.let { rangeText(it.ribbon) }.orEmpty()

        // The app's night colours (ui/Theme.kt), at every hour: a widget has no evening of its own.
        private const val GROUND = 0xFF0B0E17.toInt()
        private const val TRACK = 0xFF1A1F2C.toInt()
        private const val SLEEP = 0xFFB9B2E8.toInt()
        private const val EARLIER_SLEEP = 0xFF8E88BE.toInt()
        private const val LETTER = 0xFFA3A9B8.toInt()

        private fun ribbon(context: Context, night: RibbonNight?, widthDp: Float, heightDp: Float, axis: RibbonAxis? = null): Bitmap {
            val on = axis ?: RibbonAxis.of(listOfNotNull(night))
            return RibbonPainter.bitmap(
                maxOf(widthDp, 40f), heightDp, minOf(heightDp / 2, 8f), context.resources.displayMetrics.density,
                night?.let { RibbonShape.of(it, on) }, RibbonColors(TRACK, SLEEP, GROUND),
            )
        }

        /** Seven ribbons with their day letters in one picture; the latest is the bright one. */
        private fun stack(context: Context, week: List<RibbonNight>, widthDp: Float, heightDp: Float): Bitmap {
            val density = context.resources.displayMetrics.density
            val width = (maxOf(widthDp, 80f) * density).roundToInt()
            val height = (maxOf(heightDp, 40f) * density).roundToInt()
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val axis = RibbonAxis.of(week)
            val slot = height / NightState.WEEK.toFloat()
            val bar = slot * 0.68f
            val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = LETTER
                textSize = minOf(slot * 0.86f, 12f * density)
            }
            val left = 20 * density
            week.forEachIndexed { i, night ->
                val top = i * slot + (slot - bar) / 2
                canvas.drawText(dayLetter(night.date), 0f, top + bar / 2 - (letters.ascent() + letters.descent()) / 2, letters)
                val color = if (i == week.lastIndex) SLEEP else EARLIER_SLEEP
                RibbonPainter.draw(canvas, RectF(left, top, width.toFloat(), top + bar), RibbonShape.of(night, axis), RibbonColors(TRACK, color, GROUND), bar / 2, density)
            }
            return bitmap
        }

        private const val REQUEST_OPEN = 1
        private const val REQUEST_FIX = 2
        private const val REQUEST_RIGHT = 3
        private const val REQUEST_UNDO = 4
        private const val REQUEST_OPTION_A = 5
        private const val REQUEST_OPTION_B = 6

        /** Opens Nocturne on the night, ready for fixing after the pencil. A fresh task, so the extras are read. */
        private fun open(context: Context, fix: Boolean): PendingIntent = PendingIntent.getActivity(
            context,
            if (fix) REQUEST_FIX else REQUEST_OPEN,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(MainActivity.EXTRA_SHOW_LAST_NIGHT, true)
                .putExtra(MainActivity.EXTRA_ENTER_TIMES, fix),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun tap(context: Context, action: String, night: RibbonNight, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, WidgetTapReceiver::class.java)
                .setAction(action)
                .putExtra(WidgetTapReceiver.EXTRA_NIGHT, night.date.toString())
                .putExtra(WidgetTapReceiver.EXTRA_ONSET, night.onsetTs ?: 0)
                .putExtra(WidgetTapReceiver.EXTRA_WAKE, night.wakeTs ?: 0)
                .putExtra(WidgetTapReceiver.EXTRA_OFFSET, night.offsetMinutes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * A tap on the widget that answers for a night. Not exported: only a PendingIntent Nocturne made itself reaches it, so no
 * other app on the phone can answer. The night's date rides in the intent, so a tap on a widget drawn before the next
 * night's verdict arrived still answers for the night it was showing.
 */
class WidgetTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val night = intent.getStringExtra(EXTRA_NIGHT) ?: return
        val app = context.applicationContext as NocturneApp
        val job = when (intent.action) {
            RIGHT -> app.confirmSleepEstimate(night)
            UNDO -> app.removeSleepReport(night)
            CHOOSE -> app.chooseSleep(night, intent.getLongExtra(EXTRA_ONSET, 0), intent.getLongExtra(EXTRA_WAKE, 0), intent.getIntExtra(EXTRA_OFFSET, 0))
            else -> return
        }
        val pending = goAsync()
        job.invokeOnCompletion { pending.finish() }
    }

    companion object {
        const val RIGHT = "right"
        const val UNDO = "undo"
        const val CHOOSE = "choose"
        const val EXTRA_NIGHT = "night"
        const val EXTRA_ONSET = "onset"
        const val EXTRA_WAKE = "wake"
        const val EXTRA_OFFSET = "offset"
    }
}
