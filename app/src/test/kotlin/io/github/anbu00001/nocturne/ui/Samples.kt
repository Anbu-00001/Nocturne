package io.github.anbu00001.nocturne.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import io.github.anbu00001.nocturne.core.digest.DigestNight
import io.github.anbu00001.nocturne.core.digest.WeekDigest
import io.github.anbu00001.nocturne.core.glance.SessionKind
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.music.DayMusic
import io.github.anbu00001.nocturne.core.music.NightMusic
import io.github.anbu00001.nocturne.core.night.CueKind
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.data.MusicHistory
import io.github.anbu00001.nocturne.data.NightEntity
import io.github.anbu00001.nocturne.data.NightTotals
import io.github.anbu00001.nocturne.data.SessionEntity
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Made-up nights and days for tests that draw. */
fun ist(time: String): Long = LocalDateTime.parse(time).toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()

/** 23:10 to 06:30, estimated, with an evening window of 20:10 to 08:00. */
fun entity(date: String, onset: String = "23:10", wake: String = "06:30") = NightEntity(
    dateOfNight = date,
    estimatedSleepOnset = ist("${LocalDate.parse(date).plusDays(if (onset < "12:00") 1 else 0)}T$onset"),
    estimatedWakeTime = ist("${LocalDate.parse(date).plusDays(1)}T$wake"),
    confidence = 0.55f, source = SleepSource.INFERRED, eveningScreenMinutes = 0, postOnsetInterruptions = 0, modelledSuppressionPct = null,
    suppressionLowPct = null, suppressionHighPct = null, modelledPhaseShiftMin = null, melanopicDoseLuxHours = null, utcOffsetMinutes = 330,
    eveningWindowStartMinute = 20 * 60 + 10, eveningWindowEndMinute = 8 * 60,
)

fun drawn(date: String, onset: String = "23:10", wake: String = "06:30", confidence: Double = 0.55, theirs: Boolean = false, use: List<LongRange> = emptyList()): DrawnNight =
    entity(date, onset, wake).let { DrawnNight(LocalDate.parse(date), 330, it.estimatedSleepOnset, it.estimatedWakeTime, confidence, theirs, use) }

private val STARTS = listOf("23:40", "00:35", "22:25", "21:55", "23:10", "22:35", "00:50", "01:30", "02:10", "23:20")
private val ENDS = listOf("07:55", "09:30", "05:20", "05:10", "06:30", "05:25", "08:40", "09:50", "10:20", "06:10")

val TODAY: LocalDate = LocalDate.parse("2026-12-18")

/** A month and a half of nights that drift, some answered, one without sleep, with a three-week hole like the reinstall's. */
fun sampleMonth(): List<DrawnNight> {
    val dates = generateSequence(LocalDate.parse("2026-10-20")) { it.plusDays(1) }.takeWhile { it < TODAY }
        .filter { it <= LocalDate.parse("2026-11-21") || it >= LocalDate.parse("2026-12-10") }
    return dates.mapIndexed { i, date ->
        drawn(date.toString(), STARTS[i % 10], ENDS[i % 10], confidence = 0.15 + (i * 7 % 10) / 12.0, theirs = i % 3 == 0)
            .let { if (i == 36) it.copy(onsetTs = null, wakeTs = null, theirs = true) else it }
    }.toList()
}

/** Six weeks without a hole, two of three answered: a record that has filled up. */
fun fullRecord(): List<DrawnNight> = List(42) { i ->
    drawn(TODAY.minusDays(42L - i).toString(), STARTS[i * 3 % 10], ENDS[i * 3 % 10], confidence = 0.3 + (i * 7 % 10) / 15.0, theirs = i % 3 != 0)
}

/** [days] answered days up to today, or to yesterday. */
fun sampleFaces(days: Int, today: Boolean = true): Map<LocalDate, CheckIn> = List(days) { i ->
    TODAY.minusDays(i + if (today) 0L else 1L) to CheckIn(1 + (i * 3 + 3) % 5, 1 + (i * 2 + 1) % 5, (1 + i % 5).takeIf { i % 3 == 0 })
}.toMap()

const val CHAT = "com.example.chat"
const val VIDEO = "com.example.video"

fun sampleLabel(packageName: String): String = when (packageName) {
    CHAT -> "Chat"
    VIDEO -> "Videos"
    else -> packageName
}

/** The two made-up apps with an icon each, installed and read, so that a picture shows them the way the phone would. */
fun sampleApps(context: Context): AppLabels {
    val packages = shadowOf(context.packageManager)
    fun icon(back: Int, sign: Canvas.(Paint) -> Unit) = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { bitmap ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = back }
        Canvas(bitmap).run {
            drawRoundRect(0f, 0f, 96f, 96f, 28f, 28f, paint)
            sign(paint.apply { color = 0xFFFFFFFF.toInt() })
        }
    }
    val icons = mapOf(
        CHAT to icon(0xFF2E9E7A.toInt()) { paint ->
            drawRoundRect(20f, 24f, 76f, 64f, 18f, 18f, paint)
            drawPath(Path().apply { moveTo(30f, 56f); lineTo(30f, 78f); lineTo(52f, 60f); close() }, paint)
        },
        VIDEO to icon(0xFFD0453A.toInt()) { paint -> drawPath(Path().apply { moveTo(36f, 26f); lineTo(74f, 48f); lineTo(36f, 70f); close() }, paint) },
    )
    for ((name, icon) in icons) {
        packages.installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name }
        })
        packages.setApplicationIcon(name, BitmapDrawable(context.resources, icon))
    }
    return AppLabels(context).also { labels -> icons.keys.forEach { checkNotNull(labels.icon(it)) { "no icon for $it" } } }
}

/** What the night of 17 December is recognised by. */
val CUES = listOf(
    NightCue(CueKind.LAPTOP, ist("2026-12-17T22:12")),
    NightCue(CueKind.MUSIC, ist("2026-12-17T22:51")),
    NightCue(CueKind.LAST_APP, ist("2026-12-17T23:02"), packageName = CHAT),
    NightCue(CueKind.PHONE, ist("2026-12-18T03:30"), ist("2026-12-18T03:33"), count = 2),
    NightCue(CueKind.ALARM, ist("2026-12-18T06:30"), ist("2026-12-18T06:40"), count = 3),
    NightCue(CueKind.FIRST_APP, ist("2026-12-18T06:42"), packageName = VIDEO),
)

val USE = listOf(ist("2026-12-18T01:00")..ist("2026-12-18T01:04"), ist("2026-12-18T03:30")..ist("2026-12-18T03:33"))

/** [nights] nights of phone use, the latest the night of 17 December. */
fun sampleTotals(nights: Int): List<NightTotals> = List(nights) { i ->
    val ago = nights - i
    NightTotals(TODAY.minusDays(ago.toLong()).toString(), glances = 4 + ago * 5 % 13, lockScreenGlances = ago % 4, sessions = 9 + ago * 5 % 17, eveningScreenMs = (35 + ago * 37 % 140) * 60_000L)
}

fun sampleSessions(): List<SessionEntity> = listOf("22:05" to CHAT, "22:40" to VIDEO, "23:01" to CHAT, "23:04" to null).map { (at, app) ->
    val from = ist("2026-12-17T$at")
    SessionEntity(
        from, from + 90_000, if (app == null) SessionKind.GLANCE_NO_UNLOCK else SessionKind.SHORT, unlocked = app != null, trigger = if (app == null) WakeTrigger.NOTIFICATION else WakeTrigger.UNKNOWN,
        countsAsGlance = app == null, dominantPackage = app, appCount = if (app == null) 0 else 1, endInferred = false, utcOffsetMinutes = 330,
        nightDate = "2026-12-17", inEveningWindow = true, sleepOnsetOffsetMin = null,
    )
}

/** The light the evening is modelled to have held. */
fun litEntity(): NightEntity = entity("2026-12-17").copy(
    modelledSuppressionPct = 14f, suppressionLowPct = 6f, suppressionHighPct = 27f, lightScreenMinutes = 96, lightMeasuredMinutes = 41, lightLaptopMinutes = 38,
)

fun storyState(): StoryState = StoryState(
    date = LocalDate.parse("2026-12-17"), drawn = drawn("2026-12-17", use = USE), cues = CUES,
    totals = NightTotals("2026-12-17", glances = 9, lockScreenGlances = 3, sessions = 4, eveningScreenMs = 72 * 60_000L), usualChecks = middle(sampleTotals(28).map { it.glances.toDouble() }),
    music = NightMusic(eveningMinutes = 48, lastHourMinutes = 22, screenOffMinutes = 31, afterOnsetMinutes = 0), night = litEntity(), sessions = sampleSessions(),
)

/** The week and the late apps of [fullRecord], as the digest would work them out. */
fun sampleDigest(nights: List<DrawnNight> = fullRecord()): WeekDigest = WeekDigest.of(
    nights.mapIndexed { i, night ->
        val span = night.span
        DigestNight(
            night.date, span?.start, span?.let { it.endInclusive - it.start },
            lateAppMinutes = buildMap { if (i % 2 == 0) put(CHAT, 34.0); if (i % 3 == 0) put(VIDEO, 51.0) },
        )
    },
    nights.last().date,
)

fun sampleMusic(days: Int = 35): MusicHistory.Report = MusicHistory.Report(
    byNight = emptyMap(), split = null, anyMusic = true,
    days = List(days) { i -> (i * 29 % 97).let { minutes -> DayMusic(TODAY.minusDays((days - 1L) - i), if (i % 6 == 4) 0 else minutes, if (i % 6 == 4) 0 else minutes * (i % 4) / 4) } },
)
