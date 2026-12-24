package io.github.anbu00001.nocturne

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.checkin.CheckInNotification
import io.github.anbu00001.nocturne.core.event.EventType
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.GoodNights
import io.github.anbu00001.nocturne.data.RawEvent
import io.github.anbu00001.nocturne.data.SleepConfirmations
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import io.github.anbu00001.nocturne.ui.spokenNight
import io.github.anbu00001.nocturne.widget.NocturneWidget
import io.github.anbu00001.nocturne.widget.WidgetKind
import io.github.anbu00001.nocturne.widget.WidgetSamples
import io.github.anbu00001.nocturne.widget.WidgetState
import io.github.anbu00001.nocturne.widget.Widgets
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.TimeZone

/** What a tap on a widget or in the evening's notification does, from the place that is pressed to the row in the database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = StartedApp::class, qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TapsTest {

    private val app: NocturneApp get() = ApplicationProvider.getApplicationContext()
    private val now get() = System.currentTimeMillis()
    private val offset get() = currentOffsetMinutes()

    /** Everything the application has begun is over. */
    private fun settle() = runBlocking { withTimeout(20_000) { while (true) (app.appScope.coroutineContext.job.children.firstOrNull { it.isActive } ?: break).join() } }

    private fun state(): WidgetState = runBlocking { WidgetState.load(app, now) }

    private val home = TimeZone.getDefault()

    /** Puts the phone where it is [hour]:[minute] now, because what a tap means depends on that and a test runs at any time. */
    private fun at(hour: Int, minute: Int = 0) {
        val utc = LocalClock.minuteOfDay(now, 0)
        val ahead = Math.floorMod(hour * 60 + minute - utc + 12 * 60, 24 * 60) - 12 * 60
        TimeZone.setDefault(TimeZone.getTimeZone("GMT%s%02d:%02d".format(if (ahead < 0) "-" else "+", Math.abs(ahead) / 60, Math.abs(ahead) % 60)))
        assertEquals(ahead, offset)
    }

    @After
    fun home() = TimeZone.setDefault(home)

    private val tonight get() = LocalClock.nightOf(now, offset)

    private fun send(intent: PendingIntent) {
        val sent = shadowOf(intent).savedIntent
        (Class.forName(sent.component!!.className).getDeclaredConstructor().newInstance() as BroadcastReceiver).onReceive(app, sent)
        settle()
    }

    /** What the place does that a screen reader calls [spoken], on a widget drawn from [state]. */
    private fun place(kind: WidgetKind, spoken: String, state: WidgetState = state(), w: Float = kind.width, h: Float = kind.height): PendingIntent {
        val scene = Widgets.scene(app, kind, state, w, h)
        val intent = scene.taps.firstOrNull { it.spoken == spoken }?.intent ?: scene.open.takeIf { scene.spoken == spoken }
        assertNotNull("nothing says $spoken: ${scene.spoken}, ${scene.taps.map { it.spoken }}", intent)
        return intent!!()
    }

    private fun press(kind: WidgetKind, spoken: String, state: WidgetState = state(), w: Float = kind.width, h: Float = kind.height) = send(place(kind, spoken, state, w, h))

    @Before
    fun started() = settle()

    // The evening.

    /** An hour before the usual sleep. */
    private fun evening(hour: Int = 22, minute: Int = 0) {
        at(hour, minute)
        app.restoreNights(sleepAt = (hour * 60 + minute + 60) % (24 * 60))
    }

    @Test
    fun theDayTakesTwoTapsOnAWidgetAndIsStoredOnce() {
        evening()
        assertEquals(Moment.DAY, state().moment)
        press(WidgetKind.NIGHT, Tone.Mind.pleasant(4))
        assertEquals(4, state().halfAnswer)
        assertTrue("half an answer is none", state().faces.isEmpty())
        // The other widget goes on where this one stopped.
        press(WidgetKind.DAY, Tone.Mind.energy(2))
        assertEquals(CheckIn(4, 2), state().checkIn)
        assertNull(state().halfAnswer)
        assertEquals(Moment.BED, state().moment)
        assertEquals(1, runBlocking { CheckIns(app.database).all(offset) }.size)
    }

    @Test
    fun aFaceOfYesterdayAnswersNothingToday() {
        evening()
        val stale = state().let { it.copy(today = it.today.minusDays(1)) }
        press(WidgetKind.NIGHT, Tone.Mind.pleasant(4), stale)
        assertNull(state().halfAnswer)
        press(WidgetKind.NIGHT, Tone.Mind.energy(4), stale.copy(halfAnswer = 4))
        assertTrue(state().faces.isEmpty())
    }

    /** At half past four the evening is still that of the day before, which is the one the faces are given to. */
    @Test
    fun anEveningThatRunsPastFourIsAskedAboutItsOwnDay() {
        evening(4, 30)
        val state = state()
        assertTrue(state.beforeSleep && state.late)
        assertEquals(tonight, state.today)
        press(WidgetKind.DAY, Tone.Mind.pleasant(4))
        assertEquals(4, state().halfAnswer)
        press(WidgetKind.DAY, Tone.Mind.energy(2))
        assertEquals(CheckIn(4, 2), state().checkIn)
        val kept = runBlocking { CheckIns(app.database).all(offset) }.single()
        assertEquals(tonight, kept.day)
        assertEquals(CheckIn.dayOf(now, offset).minusDays(1), kept.day)
    }

    private fun goodNights() = runBlocking { GoodNights(app.database).byNight() }

    @Test
    fun goodNightIsKeptAndTakenBack() {
        evening()
        app.saveCheckIn(CheckIn(4, 2))
        settle()
        press(WidgetKind.NIGHT, Brief.Evening.GOOD_NIGHT)
        assertNotNull(goodNights()[tonight])
        assertEquals(Moment.ASLEEP, state().moment)
        assertTrue(state().justSaid)
        press(WidgetKind.NIGHT, Brief.Night.UNDO)
        assertTrue(goodNights().isEmpty())
        assertEquals(Moment.BED, state().moment)
        // A moon wide enough for the word does both on its own.
        press(WidgetKind.MOON, Brief.Evening.GOOD_NIGHT, w = 160f, h = 76f)
        assertNotNull(state().saidAt)
        press(WidgetKind.MOON, "${Brief.Widget.ASLEEP}. ${Brief.Night.UNDO}", w = 160f, h = 76f)
        assertNull(state().saidAt)
        // One without room for it takes the good night, and a second tap on it takes nothing back.
        press(WidgetKind.MOON, Brief.Evening.GOOD_NIGHT)
        assertNotNull(state().saidAt)
        assertTrue(shadowOf(place(WidgetKind.MOON, Brief.Widget.ASLEEP)).isActivityIntent)
    }

    /** A home screen can be hours old, and in the morning a hand goes to the moon to see how the night was. */
    @Test
    fun aMoonWithoutAWordStoresNothingOnceTheNewDayHasBegun() {
        evening(4, 30)
        val before = state().copy(late = false)
        press(WidgetKind.MOON, Brief.Evening.GOOD_NIGHT, before)
        assertTrue("a moon left from before four", goodNights().isEmpty())
        assertTrue("one drawn now opens the evening", shadowOf(place(WidgetKind.MOON, Brief.Nav.TONIGHT)).isActivityIntent)
        // Where it says what it does it is believed at any hour of the evening.
        press(WidgetKind.MOON, Brief.Evening.GOOD_NIGHT, w = 160f, h = 76f)
        assertNotNull(goodNights()[tonight])
    }

    @Test
    fun aTapFromAnEveningGoneByStoresNothing() {
        evening()
        val stale = state().let { it.copy(today = it.today.minusDays(1), faces = mapOf(it.today.minusDays(1) to CheckIn(3, 3)), moment = Moment.BED) }
        press(WidgetKind.NIGHT, Brief.Evening.GOOD_NIGHT, stale)
        assertTrue(goodNights().isEmpty())
        app.saveCheckIn(CheckIn(4, 2))
        app.sayGoodNight()
        settle()
        // Drawn when it was fresh, pressed after the quarter of an hour in which it was offered.
        val old = state().copy(saidAt = now - WidgetState.UNDO_MS - 1_000, justSaid = true)
        press(WidgetKind.NIGHT, Brief.Night.UNDO, old)
        assertNotNull(goodNights()[tonight])
    }

    /** The evening it was drawn in has ended, though by the clock its night is not over until noon: a hand on it in the morning means the night just gone. */
    @Test
    fun aTapAfterTheEveningIsOverStoresNothing() {
        evening()
        assertTrue(state().until > now)
        val over = state().copy(until = now - 1)
        press(WidgetKind.NIGHT, Brief.Evening.GOOD_NIGHT, over.copy(moment = Moment.BED))
        press(WidgetKind.MOON, Brief.Evening.GOOD_NIGHT, over, w = 160f, h = 76f)
        assertTrue(goodNights().isEmpty())
        // Past 04:00 the faces are those of the day before only as long as the evening lasts.
        evening(4, 30)
        val faces = state()
        press(WidgetKind.DAY, Tone.Mind.pleasant(4), faces.copy(until = now - 1))
        assertNull(state().halfAnswer)
        press(WidgetKind.DAY, Tone.Mind.pleasant(4), faces)
        assertEquals(4, state().halfAnswer)
    }

    // The night.

    /** Three nights of this phone's own record: in use every twenty minutes by day, untouched from 23:00 to 07:00. */
    private fun recorded() {
        val minute = LocalClock.MINUTE_MS
        val last = LocalClock.nightOf(now, offset).minusDays(1)
        val from = last.minusDays(3).toEpochDay() * LocalClock.DAY_MS - offset * minute + 7 * LocalClock.HOUR_MS
        val events = generateSequence(from) { it + 20 * minute }.takeWhile { it < now }.filter { LocalClock.minuteOfDay(it, offset) in 7 * 60 until 23 * 60 }.flatMap { at ->
            listOf(
                RawEvent(0, at, offset, EventType.SCREEN_INTERACTIVE, "android"), RawEvent(0, at + 1_000, offset, EventType.KEYGUARD_HIDDEN, "android"),
                RawEvent(0, at + 2_000, offset, EventType.ACTIVITY_RESUMED, "com.example.chat", "Main"),
                RawEvent(0, at + 9 * minute, offset, EventType.ACTIVITY_PAUSED, "com.example.chat", "Main"),
                RawEvent(0, at + 9 * minute, offset, EventType.SCREEN_NON_INTERACTIVE, "android"), RawEvent(0, at + 9 * minute, offset, EventType.KEYGUARD_SHOWN, "android"),
            )
        }.toList()
        runBlocking {
            app.database.rawEvents().insertAll(events)
            app.harvester.recomputeAll()
        }
    }

    /** The night as the widget shows it by day, whatever the hour of this test. */
    private fun byDay() = state().copy(moment = Moment.NIGHT)

    private fun report(night: String) = runBlocking { app.database.sleep().report(night) }

    @Test
    fun yesMakesTheNightTheUsersAndUndoTakesItBack() {
        recorded()
        val asked = byDay().night!!
        assertTrue(asked.canConfirm)
        assertFalse(asked.drawn.theirs)
        val night = asked.drawn.date.toString()
        press(WidgetKind.NIGHT, Brief.Night.YES, byDay())
        assertEquals(asked.drawn.onsetTs to asked.drawn.wakeTs, report(night)!!.let { it.onsetTs to it.wakeTs })
        val answered = byDay()
        assertTrue(answered.justAnswered)
        assertTrue(answered.night!!.drawn.theirs)
        assertFalse(answered.night!!.canConfirm)
        press(WidgetKind.NIGHT, Brief.Night.UNDO, answered)
        assertNull(report(night))
        assertTrue(byDay().night!!.canConfirm)
    }

    @Test
    fun oneOfTwoReadingsBecomesTheNight() {
        recorded()
        val asked = byDay()
        val other = asked.night!!.drawn.let { it.copy(onsetTs = it.onsetTs!! + 3 * LocalClock.HOUR_MS, wakeTs = it.wakeTs!! + LocalClock.HOUR_MS) }
        press(WidgetKind.NIGHT, spokenNight(other), asked.copy(night = asked.night!!.copy(rival = other)))
        val shown = byDay().night!!.drawn
        assertEquals(other.onsetTs to other.wakeTs, shown.onsetTs to shown.wakeTs)
        assertTrue(shown.theirs)
        assertTrue(report(other.date.toString())!!.confirmed)
    }

    /** The estimate may have moved since the widget was drawn; Yes was said to the times on it. */
    @Test
    fun yesKeepsWhatTheWidgetShowed() {
        recorded()
        val asked = byDay()
        val seen = asked.night!!.drawn.let { it.copy(onsetTs = it.onsetTs!! + 25 * LocalClock.MINUTE_MS) }
        press(WidgetKind.NIGHT, Brief.Night.YES, asked.copy(night = asked.night!!.copy(drawn = seen)))
        val report = report(seen.date.toString())!!
        assertEquals(seen.onsetTs to seen.wakeTs, report.onsetTs to report.wakeTs)
        assertTrue(report.confirmed && !report.noSleep)
        // A night shown without sleep is agreed to as one.
        press(WidgetKind.NIGHT, Brief.Night.UNDO, byDay())
        press(WidgetKind.NIGHT, Brief.Night.YES, asked.copy(night = asked.night!!.copy(drawn = seen.copy(onsetTs = null, wakeTs = null), noSleep = true)))
        assertTrue(report(seen.date.toString())!!.noSleep)
        assertNull(byDay().night!!.drawn.span)
    }

    /**
     * A Yes still on the screen while the next picture is on its way was read beside its own times and is given to those. Nor
     * does a widget drawn only to be looked at, in Settings, change what the ones on the home screen say.
     */
    @Test
    fun aTapOnAnEarlierPictureKeepsItsOwnTimes() {
        recorded()
        val asked = byDay()
        val drawn = asked.night!!.drawn
        val yes = place(WidgetKind.NIGHT, Brief.Night.YES, asked)
        val fix = place(WidgetKind.NIGHT, Brief.Night.FIX, asked)
        place(WidgetKind.NIGHT, Brief.Night.YES, asked.copy(night = asked.night!!.copy(drawn = drawn.copy(onsetTs = drawn.onsetTs!! + 25 * LocalClock.MINUTE_MS))))
        place(WidgetKind.NIGHT, Brief.Night.FIX, asked.copy(night = asked.night!!.copy(drawn = drawn.copy(date = drawn.date.plusDays(1))), today = asked.today.plusDays(1)))
        for (kind in WidgetKind.entries) for (moment in Moment.entries) Widgets.picture(app, kind, WidgetSamples.state(moment), 1f)
        assertEquals(drawn.date.toString(), shadowOf(fix).savedIntent.getStringExtra(MainActivity.EXTRA_FIX_NIGHT))
        send(yes)
        assertEquals(drawn.onsetTs to drawn.wakeTs, report(drawn.date.toString())!!.let { it.onsetTs to it.wakeTs })
    }

    /** From an answer in the app to the picture on the home screen, through the broadcast's own way of redrawing. */
    @Test
    fun aPlacedWidgetFollowsAnAnswerGivenInTheApp() {
        at(10, 30)
        recorded()
        val manager = AppWidgetManager.getInstance(app)
        val placed = shadowOf(manager)
        val id = placed.createWidget(NocturneWidget::class.java, R.layout.widget_side)
        settle()
        fun picture() = placed.getViewFor(id).findViewById<ImageView>(R.id.widget_picture)
        fun sides() = (picture().drawable as BitmapDrawable).bitmap.let { it.width to it.height }
        val night = state().night!!.drawn
        assertEquals("${spokenNight(night)}. ${Brief.Night.ASK}", picture().contentDescription)
        assertEquals("before the launcher has named a size", (330 * density).toInt() to (170 * density).toInt(), sides())
        // One range, as launchers gave it before Android 12: held upright it is as narrow and as high as that goes.
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 420)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 60)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
        })
        app.agree(night.date.toString(), night.onsetTs, night.wakeTs, night.offsetMinutes)
        settle()
        assertEquals((250 * density).toInt() to (110 * density).toInt(), sides())
        assertEquals(spokenNight(night.copy(theirs = true)), picture().contentDescription)
        manager.updateAppWidgetOptions(id, Bundle().apply { putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(330f, 90f))) })
        app.removeSleepReport(night.date.toString())
        settle()
        assertEquals((330 * density).toInt() to (90 * density).toInt(), sides())
        assertEquals("${spokenNight(night)}. ${Brief.Night.ASK}", picture().contentDescription)
    }

    /** Deriving every night again takes seconds on the phone; the widget must not go on asking meanwhile. */
    @Test
    fun anAnswerShowsBeforeTheNightIsDerivedAgain() {
        recorded()
        val asked = byDay().night!!.drawn
        runBlocking { SleepConfirmations(app.database).choose(asked.date.toString(), asked.onsetTs!! + LocalClock.HOUR_MS, asked.wakeTs!!, offset, now) }
        val shown = byDay()
        assertEquals(asked.onsetTs!! + LocalClock.HOUR_MS, shown.night!!.drawn.onsetTs)
        assertTrue(shown.night!!.drawn.theirs)
        assertFalse(shown.night!!.canConfirm)
        assertTrue(shown.justAnswered)
    }

    // The notification.

    private fun notification(): Notification? = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.singleOrNull()

    private fun View.all(): List<View> = listOf(this) + if (this is android.view.ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

    private fun faces(view: View) = view.all().filter { it.hasOnClickListeners() && it.contentDescription != null }

    private fun View.isShownIn(root: View): Boolean = generateSequence(this) { if (it === root) null else it.parent as? View }.all { it.visibility == View.VISIBLE }

    private val density get() = app.resources.displayMetrics.density

    /** On a card as wide as the shade's on the phone. */
    private fun draw(name: String, view: View) {
        view.measure(View.MeasureSpec.makeMeasureSpec((344 * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.width, maxOf(view.height, 1), Bitmap.Config.ARGB_8888)
        val dark = app.resources.configuration.isNightModeActive
        view.draw(Canvas(bitmap).apply { drawColor(if (dark) 0xFF211F24.toInt() else 0xFFF4F0F4.toInt()) })
        File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theNotificationAsksTheSameTwoQuestions() {
        assertFalse("not allowed, not asked", CheckInNotification.post(app))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(CheckInNotification.post(app))
        val first = notification()!!
        // In Android's own frame, folded and open: the question is read, and each face takes a fifth of what the frame leaves.
        val frame = Notification.Builder.recoverBuilder(app, first)
        for ((name, view) in listOf("folded" to frame.createContentView(), "open" to frame.createBigContentView())) {
            val shown = view.apply(app, FrameLayout(app))
            draw("notification-$name", shown)
            assertTrue("$name does not ask", shown.all().any { it is TextView && it.text.toString() == Brief.Evening.ASK && it.isShownIn(shown) })
            val faces = faces(shown).filter { it.isShownIn(shown) }
            assertEquals((1..5).map(Tone.Mind::pleasant), faces.map { it.contentDescription })
            for (face in faces) assertTrue("$name: ${face.width / density} by ${face.height / density} dp", face.width >= 46 * density && face.height >= 48 * density)
        }
        assertEquals("silent", 0, first.defaults and (Notification.DEFAULT_SOUND or Notification.DEFAULT_VIBRATE))
        assertNull(first.sound)
        assertEquals(NotificationManager.IMPORTANCE_LOW, app.getSystemService(NotificationManager::class.java).getNotificationChannel(first.channelId).importance)

        @Suppress("DEPRECATION")
        faces(first.contentView.apply(app, FrameLayout(app)))[3].performClick()
        ShadowLooper.idleMainLooper()
        settle()
        val second = notification()!!
        @Suppress("DEPRECATION")
        val shown = second.contentView.apply(app, FrameLayout(app))
        assertEquals((1..5).map(Tone.Mind::energy), faces(shown).map { it.contentDescription })
        assertTrue("half an answer is none", state().faces.isEmpty())

        faces(shown)[1].performClick()
        ShadowLooper.idleMainLooper()
        settle()
        assertEquals(CheckIn(4, 2), state().checkIn)
        assertNull("answered, it goes", notification())
    }

    /** The question keeps the notification's own letters, which turn light in a dark shade. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-night-xhdpi")
    fun theNotificationReadsInADarkShade() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        CheckInNotification.post(app)
        val frame = Notification.Builder.recoverBuilder(app, notification()!!)
        for ((name, view) in listOf("folded" to frame.createContentView(), "open" to frame.createBigContentView())) {
            val shown = view.apply(app, FrameLayout(app))
            draw("notification-$name-dark", shown)
            val question = shown.all().filterIsInstance<TextView>().single { it.text.toString() == Brief.Evening.ASK }
            assertTrue("$name is written dark on dark", Color.luminance(question.currentTextColor) > 0.6f)
        }
    }

    @Test
    fun aQuestionAnsweredElsewhereLeavesTheShade() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        CheckInNotification.post(app)
        assertNotNull(notification())
        app.saveCheckIn(CheckIn(3, 3))
        settle()
        assertNull(notification())
    }
}
