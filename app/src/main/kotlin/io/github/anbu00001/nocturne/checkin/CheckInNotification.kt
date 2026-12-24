package io.github.anbu00001.nocturne.checkin

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.anbu00001.nocturne.MainActivity
import io.github.anbu00001.nocturne.NocturneApp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.mind.CheckInReminder
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.draw.FacePainter
import io.github.anbu00001.nocturne.draw.Palette
import io.github.anbu00001.nocturne.hold
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * The evening check-in notification ([CheckInReminder] says when). Silent: a low-importance channel and setSilent, so
 * no sound, no vibration and no heads-up; it sits in the shade until answered, dismissed or 04:00. It holds the same two
 * questions as the widget, each five faces to tap: how the day was, then how awake it was. Nothing is stored on the first
 * tap alone; the second is saved through [NocturneApp.saveCheckIn], the same path as everywhere, and the notification goes.
 * How tense the day was is asked in the app only. A tap beside the faces opens Tonight.
 */
object CheckInNotification {
    private const val CHANNEL_ID = "checkin"
    private const val NOTIFICATION_ID = 44
    private const val KEY_ENABLED = "checkInReminder"
    private const val KEY_POSTED_DAY = "checkInPostedDay"
    private const val REQUEST_OPEN = 60

    /** 11 to 15 for the first tap, 21 to 25 for the second. */
    private const val REQUEST_PLEASANT = 10
    private const val REQUEST_ENERGY = 20
    private const val FACE_DP = 48f

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
        if (!on) cancel(context)
    }

    /** After each background harvest. Posts at most once a check-in day, and only when [CheckInReminder] allows it. */
    suspend fun maybePost(app: NocturneApp, now: Long = System.currentTimeMillis()) {
        val offset = offsetMinutes(now)
        val day = CheckIn.dayOf(now, offset)
        val localMinute = (Math.floorMod(LocalClock.localMillis(now, offset), LocalClock.DAY_MS) / LocalClock.MINUTE_MS).toInt()
        val posted = prefs(app).getString(KEY_POSTED_DAY, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val answered = CheckIns(app.database).today(now, offset) != null
        if (!CheckInReminder.shouldPost(localMinute, day, posted, answered, enabled(app))) return
        if (post(app, now)) prefs(app).edit().putString(KEY_POSTED_DAY, day.toString()).apply()
    }

    /** How the day was. False when notifications are not allowed, so the day is not marked as asked. */
    fun post(context: Context, now: Long = System.currentTimeMillis()): Boolean = ask(context, now, CheckIn.dayOf(now, offsetMinutes(now)), pleasant = null)

    /** After the first tap: how awake it was on that [day], on faces that already wear the first answer. */
    fun postSecond(context: Context, pleasant: Int, day: LocalDate, now: Long = System.currentTimeMillis()): Boolean = ask(context, now, day, pleasant)

    private fun ask(context: Context, now: Long, day: LocalDate, pleasant: Int?): Boolean {
        if (!allowed(context)) return false
        val question = if (pleasant == null) Brief.Evening.ASK else Brief.Evening.ENERGY
        val faces = (1..5).map { face(context, pleasant ?: it, if (pleasant == null) null else it) }
        fun view(layout: Int) = RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.checkin_question, question)
            FACES.forEachIndexed { i, id ->
                val value = i + 1
                setImageViewBitmap(id, faces[i])
                setContentDescription(id, if (pleasant == null) Tone.Mind.pleasant(value) else Tone.Mind.energy(value))
                setOnClickPendingIntent(id, if (pleasant == null) tap(context, REQUEST_PLEASANT + value, day, value, null) else tap(context, REQUEST_ENERGY + value, day, pleasant, value))
            }
        }
        notify(context, now, day, question, view(R.layout.notification_checkin_folded), view(R.layout.notification_checkin))
        return true
    }

    private val FACES = listOf(R.id.checkin_face_1, R.id.checkin_face_2, R.id.checkin_face_3, R.id.checkin_face_4, R.id.checkin_face_5)

    private fun face(context: Context, pleasant: Int, energy: Int?): Bitmap {
        val side = (FACE_DP * context.resources.displayMetrics.density).roundToInt()
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            FacePainter.draw(Canvas(it), Palette.EVENING, side / 2f, side / 2f, side * 0.46f, pleasant.toFloat(), energy?.toFloat() ?: FacePainter.PLAIN_ENERGY)
        }
    }

    fun cancel(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)

    private fun notify(context: Context, now: Long, day: LocalDate, question: String, small: RemoteViews, big: RemoteViews) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, Tone.Mind.NOTIFY_CHANNEL, NotificationManager.IMPORTANCE_LOW).apply {
                description = Tone.Mind.NOTIFY_CHANNEL_DESCRIPTION
                setSound(null, null)
                enableVibration(false)
            },
        )
        // Gone at 04:00, when the check-in day it asks about ends.
        val dayEnd = CheckIn.dayStartUtc(day.plusDays(1), offsetMinutes(now))
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_moon)
                .setColor(Palette.EVENING.sun)
                .setContentTitle(question)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(small)
                .setCustomBigContentView(big)
                .setContentIntent(openTonight(context))
                .setShowWhen(false)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setTimeoutAfter(maxOf(dayEnd - now, LocalClock.MINUTE_MS))
                .build(),
        )
    }

    private fun tap(context: Context, requestCode: Int, day: LocalDate, pleasant: Int, energy: Int?): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, CheckInTapReceiver::class.java)
            .putExtra(CheckInTapReceiver.EXTRA_DAY, day.toString())
            .putExtra(CheckInTapReceiver.EXTRA_PLEASANT, pleasant)
            .putExtra(CheckInTapReceiver.EXTRA_ENERGY, energy ?: 0),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openTonight(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(MainActivity.EXTRA_SHOW_TONIGHT, true),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE)

    private fun offsetMinutes(now: Long) = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds / 60
}

/**
 * A face tapped in the check-in notification. Not exported: only PendingIntents Nocturne made reach it. The day it asked about
 * rides along, and the first answer with the second tap, so half a check-in is kept nowhere.
 */
class CheckInTapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pleasant = intent.getIntExtra(EXTRA_PLEASANT, 0)
        val energy = intent.getIntExtra(EXTRA_ENERGY, 0)
        val day = LocalDate.parse(intent.getStringExtra(EXTRA_DAY) ?: return)
        if (pleasant !in 1..5) return
        if (energy !in 1..5) {
            CheckInNotification.postSecond(context, pleasant, day)
            return
        }
        val app = context.applicationContext as NocturneApp
        hold(app, app.saveCheckIn(CheckIn(pleasant, energy), day))
    }

    companion object {
        const val EXTRA_DAY = "day"
        const val EXTRA_PLEASANT = "pleasant"
        const val EXTRA_ENERGY = "energy"
    }
}
