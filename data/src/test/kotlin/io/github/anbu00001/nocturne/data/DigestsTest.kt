package io.github.anbu00001.nocturne.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.core.glance.SessionKind
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.LocalClock
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DigestsTest {

    private lateinit var db: NocturneDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NocturneDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun theGlanceIsTheLatestNightWithAVerdictItsWeekAndTheAppOpenLate() = runTest {
        // 14 nights: the game for 20 min in the hour before sleep on even nights, which run to 01:00; the rest sleep at 23:30.
        for (i in 0 until 14) {
            val date = LocalDate.parse("2026-10-20").plusDays(i.toLong())
            val late = i % 2 == 0
            val onset = if (late) ist(date.plusDays(1).toString(), "01:00") else ist(date.toString(), "23:30")
            db.sleep().upsertNights(listOf(night(date.toString(), onset, onset + 7 * HOUR)))
            // The launcher is on screen every night and must not be the app the split picks.
            use(onset - 2 * HOUR, "com.android.launcher", 40)
            if (late) use(onset - HOUR, GAME, 20)
            // Four hours before onset is outside the three the split reads.
            use(onset - 4 * HOUR, GAME, 30)
        }
        // Tonight has sessions but no verdict yet.
        db.sleep().upsertNights(listOf(night("2026-11-03", null, null)))

        val glance = Digests(db).glance(now = ist("2026-11-03", "21:00"))
        assertEquals("2026-11-02", glance.night?.dateOfNight)
        assertNull(glance.report)
        val week = checkNotNull(glance.week)
        assertEquals(LocalDate.parse("2026-11-02"), week.endDate)
        assertEquals(7, week.week?.nights)
        assertEquals(7, week.baseline?.nights)
        val split = week.lateApps.single()
        assertEquals(GAME, split.packageName)
        assertEquals(7, split.withNights)
        assertEquals(13 * 60.0, split.withMedianOnsetMinute, 0.0)
        assertEquals(7, split.withoutNights)
        assertEquals(11.5 * 60, split.withoutMedianOnsetMinute, 0.0)
        assertNull(glance.laptopQuietSince)
    }

    /** Nights restored from the laptop have times and nothing else: no app, no music and no alarm was seen, nor was there none. */
    @Test
    fun nightsFromBeforeTheRecordAreCountedNeitherWithNorWithoutAnything() = runTest {
        val first = LocalDate.parse("2026-10-20")
        for (i in 0 until 24) {
            val date = first.plusDays(i.toLong())
            val onset = ist(date.toString(), "23:30")
            db.sleep().upsertNights(listOf(night(date.toString(), onset, onset + 7 * HOUR)))
            if (i < 12) continue
            // The phone's own record: the game every other night, and an alarm in every morning.
            use(ist(date.toString(), "12:30"), "com.example.mail", 15)
            if (i % 2 == 0) use(onset - HOUR, GAME, 20)
            db.sessions().insertAll(listOf(session(onset + 7 * HOUR, 10_000).copy(trigger = WakeTrigger.ALARM, unlocked = false, nightDate = date.toString())))
            db.laptop().insertMusic(if (i % 2 == 0) listOf(LaptopMusicEntity("desk", onset - 2 * HOUR, onset - HOUR)) else emptyList())
        }
        db.rawEvents().insertAll(listOf(RawEvent(timestamp = ist("2026-11-01", "19:00"), utcOffsetMinutes = 330, eventType = 15, packageName = "android")))
        val now = ist("2026-11-13", "21:00")
        val split = checkNotNull(Digests(db).glance(now).week).lateApps.single { it.packageName == GAME }
        assertEquals(6 to 6, split.withNights to split.withoutNights)
        val music = checkNotNull(MusicHistory(db).report().split)
        assertEquals(6 to 6, music.with.nights to music.without.nights)
        val rhythm = MindHistory(db).report(now, 330)
        val alarms = listOfNotNull(rhythm.alarmsEarlyWeek, rhythm.alarmsOther)
        assertEquals("every recorded morning had one", 12 to 12, alarms.sumOf { it.mornings } to alarms.sumOf { it.nights })
        assertEquals(12, BedtimeAlarms(db).summary(listOf("com.example.clock"), first).nights)
        assertEquals("the nights themselves all count", 23, rhythm.jumps?.pairs)
    }

    @Test
    fun aLaptopThatLastSentUseDaysAgoIsQuietAndAFreshOneIsNot() = runTest {
        val covered = ist("2026-10-16", "09:50")
        db.laptop().upsertHost(LaptopHostEntity("workbook", 345, 215, 2.0, 250.0, 0, covered, covered, 26))
        assertEquals(covered, Digests(db).glance(now = ist("2026-11-10", "21:00")).laptopQuietSince)
        assertNull(Digests(db).glance(now = ist("2026-10-17", "21:00")).laptopQuietSince)
    }

    @Test
    fun confirmingKeepsTheEstimateAsTheUsersNightThroughARecompute() = runTest {
        seedTwelveNights()
        NightRecomputer(db).recomputeAll(SleepConfig())
        val before = db.sleep().nights().single { it.dateOfNight == "2026-09-05" }
        assertEquals(SleepSource.INFERRED, before.source)

        assertTrue(SleepConfirmations(db).confirm("2026-09-05", now = 42))
        val report = checkNotNull(db.sleep().report("2026-09-05"))
        assertTrue(report.confirmed)
        assertEquals(before.estimatedSleepOnset, report.onsetTs)
        assertEquals(before.estimatedWakeTime, report.wakeTs)
        assertEquals(42L, report.reportedAt)

        NightRecomputer(db).recomputeAll(SleepConfig())
        val after = db.sleep().nights().single { it.dateOfNight == "2026-09-05" }
        assertEquals(SleepSource.USER_REPORTED, after.source)
        assertEquals(1f, after.confidence)
        assertEquals(before.estimatedSleepOnset, after.estimatedSleepOnset)
        assertEquals(before.estimatedWakeTime, after.estimatedWakeTime)
        // The other nights are where they were: a confirmation teaches no offset.
        val others = db.sleep().nights().filter { it.dateOfNight != "2026-09-05" }
        assertTrue(others.all { it.estimatedSleepOnset == it.inferredSleepOnset })
    }

    @Test
    fun aTapNeverReplacesAnEntryAndThereIsNothingToConfirmWithoutAVerdict() = runTest {
        seedTwelveNights()
        db.sleep().upsertReport(SleepReportEntity("2026-09-05", ist("2026-09-06", "00:30"), ist("2026-09-06", "08:00"), 330, 0))
        NightRecomputer(db).recomputeAll(SleepConfig())
        assertFalse(SleepConfirmations(db).confirm("2026-09-05", now = 42))
        assertEquals(false, db.sleep().report("2026-09-05")?.confirmed)
        assertFalse(SleepConfirmations(db).confirm("2026-08-01", now = 42))
        db.sleep().upsertNights(listOf(night("2026-09-20", null, null)))
        assertFalse(SleepConfirmations(db).confirm("2026-09-20", now = 42))
        // A second tap on a confirmed night changes nothing.
        assertTrue(SleepConfirmations(db).confirm("2026-09-06", now = 42))
        NightRecomputer(db).recomputeAll(SleepConfig())
        assertFalse(SleepConfirmations(db).confirm("2026-09-06", now = 99))
        assertEquals(42L, db.sleep().report("2026-09-06")?.reportedAt)
    }

    /** The row may have moved between the picture and the tap, as after a laptop's import: a Yes is about what was read. */
    @Test
    fun aYesKeepsTheTimesThatWereShown() = runTest {
        seedTwelveNights()
        NightRecomputer(db).recomputeAll(SleepConfig())
        val shown = db.sleep().night("2026-09-05")!!
        val onset = shown.estimatedSleepOnset!!
        val wake = shown.estimatedWakeTime!!
        db.sleep().upsertNights(listOf(shown.copy(estimatedSleepOnset = onset + HOUR, inferredSleepOnset = onset + HOUR)))
        assertTrue(SleepConfirmations(db).choose("2026-09-05", onset, wake, 330, now = 42))
        assertEquals(onset to wake, db.sleep().report("2026-09-05")!!.let { it.onsetTs to it.wakeTs })
        assertFalse("the night is answered", SleepConfirmations(db).chooseNoSleep("2026-09-05", 330, now = 43))
        assertFalse("no night runs backwards", SleepConfirmations(db).choose("2026-09-06", wake, onset, 330, now = 44))
        assertTrue(SleepConfirmations(db).chooseNoSleep("2026-09-07", 330, now = 45))
        assertTrue(db.sleep().report("2026-09-07")!!.let { it.noSleep && it.confirmed })
        assertFalse("a night nobody knows of", SleepConfirmations(db).choose("2026-08-01", onset, wake, 330, now = 46))
    }

    /** Deriving every night again takes a moment, and what is said in it must find what was said before. */
    @Test
    fun theNightHoldsTheAnswerBeforeItIsDerivedAgain() = runTest {
        seedTwelveNights()
        NightRecomputer(db).recomputeAll(SleepConfig())
        val nights = SleepConfirmations(db)
        suspend fun row() = db.sleep().night("2026-09-05")!!
        val before = row()
        val onset = before.estimatedSleepOnset!!
        val wake = before.estimatedWakeTime!!

        assertTrue(nights.choose("2026-09-05", onset, wake, 330, now = 1))
        assertEquals(before.copy(source = SleepSource.USER_REPORTED, confidence = 1f), row())
        nights.takeBack("2026-09-05")
        assertEquals(before, row())
        assertNull(db.sleep().report("2026-09-05"))
        assertTrue("Yes straight after Undo", nights.choose("2026-09-05", onset, wake, 330, now = 2))

        nights.enter("2026-09-05", onset + HOUR, wake, 330, now = 3, sleepLatencyScore = 2)
        assertEquals(onset + HOUR to SleepSource.USER_REPORTED, row().run { estimatedSleepOnset to source })
        nights.enter("2026-09-05", onset, wake + HOUR, 330, now = 4)
        assertEquals("moving an edge says nothing about falling asleep", 2, db.sleep().report("2026-09-05")!!.sleepLatencyScore)

        nights.enterNoSleep("2026-09-05", 330, now = 5)
        assertTrue(row().run { noSleep && estimatedSleepOnset == null && estimatedWakeTime == null && source == SleepSource.USER_REPORTED })
        nights.takeBack("2026-09-05")
        assertEquals(before, row())
        // The full pass writes what the row already says.
        nights.enter("2026-09-05", onset + HOUR, wake, 330, now = 6)
        val entered = row()
        NightRecomputer(db).recomputeAll(SleepConfig())
        assertEquals(entered.run { listOf(estimatedSleepOnset, estimatedWakeTime, noSleep, confidence, source) }, row().run { listOf(estimatedSleepOnset, estimatedWakeTime, noSleep, confidence, source) })
    }

    @Test
    fun takingBackANightTheModelHadNothingForLeavesItToTheNextPass() = runTest {
        val entered = night("2026-09-20", ist("2026-09-20", "23:00"), ist("2026-09-21", "07:00")).copy(source = SleepSource.USER_REPORTED, confidence = 1f)
        db.sleep().upsertNights(listOf(entered))
        db.sleep().upsertReport(SleepReportEntity("2026-09-20", 1, 2, 330, 0))
        SleepConfirmations(db).takeBack("2026-09-20")
        assertEquals(entered, db.sleep().night("2026-09-20"))
        assertNull(db.sleep().report("2026-09-20"))
        SleepConfirmations(db).takeBack("2026-09-21")
    }

    @Test
    fun aNightFoundSleeplessIsConfirmedAsNoSleep() = runTest {
        db.sleep().upsertNights(listOf(night("2026-09-20", null, null).copy(noSleep = true, inferredNoSleep = true, confidence = 0.9f)))
        assertTrue(SleepConfirmations(db).confirm("2026-09-20", now = 42))
        val report = checkNotNull(db.sleep().report("2026-09-20"))
        assertTrue(report.noSleep && report.confirmed)
    }

    @Test
    fun oneCheckInADayALaterTapReplacesItAndTheGapRulesNeverSeeIt() = runTest {
        val checkIns = CheckIns(db)
        val evening = ist("2026-11-10", "21:30")
        checkIns.save(CheckIn(2, 4), evening, 330)
        // 01:00 the next morning is still the 10th; the tap replaces the evening's.
        val late = checkIns.save(CheckIn(4, 3, tension = 2), ist("2026-11-11", "01:00"), 330)
        assertEquals(LocalDate.parse("2026-11-10"), late.day)
        assertEquals(listOf(CheckIn(4, 3, 2)), checkIns.all(330).map { it.checkIn })
        assertEquals(CheckIn(4, 3, 2), checkIns.today(ist("2026-11-11", "03:59"), 330)?.checkIn)
        assertNull(checkIns.today(ist("2026-11-11", "04:00"), 330))
        checkIns.save(CheckIn(5, 5), ist("2026-11-11", "09:00"), 330)
        assertEquals(2, checkIns.all(330).size)
        // Not a gap reflection: the card and weekly-list rules read `since`, which leaves check-ins out.
        assertEquals(emptyList<ReflectionEntity>(), db.reflections().since(0))
        // The export carries the taps as columns.
        val out = java.io.ByteArrayOutputStream()
        DataExport.writeZip(db, out, emptyList())
        val csv = java.util.zip.ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name == "reflections.csv" }
            zip.readBytes().decodeToString()
        }
        assertTrue(csv.lines()[1].endsWith(",MOOD,4,3,2"))
        assertTrue(csv.lines()[2].endsWith(",MOOD,5,5,"))
    }

    /** Asked in an evening that ran past four, the tap is about the day that evening ended, and replaces that day's answer alone. */
    @Test
    fun aCheckInIsKeptForTheDayThatWasAskedAbout() = runTest {
        val checkIns = CheckIns(db)
        checkIns.save(CheckIn(2, 4), ist("2026-11-10", "21:30"), 330)
        checkIns.save(CheckIn(5, 5), ist("2026-11-11", "09:00"), 330)
        val late = checkIns.save(CheckIn(4, 3), ist("2026-11-11", "04:30"), 330, LocalDate.parse("2026-11-10"))
        assertEquals(LocalDate.parse("2026-11-10"), late.day)
        assertEquals(mapOf("2026-11-10" to CheckIn(4, 3), "2026-11-11" to CheckIn(5, 5)), checkIns.all(330).associate { it.day.toString() to it.checkIn })
        assertEquals(CheckIn(5, 5), checkIns.today(ist("2026-11-11", "10:00"), 330)?.checkIn)
    }

    /** The day's row was kept from another zone's 04:00: an answer given after the journey is still about the same day. */
    @Test
    fun aCheckInAfterAJourneyReplacesTheSameDays() = runTest {
        val checkIns = CheckIns(db)
        checkIns.save(CheckIn(1, 1), ist("2026-11-09", "21:30"), 330)
        checkIns.save(CheckIn(2, 4), ist("2026-11-10", "09:00"), 330)
        checkIns.save(CheckIn(4, 3), ist("2026-11-10", "18:00"), 540)
        assertEquals(mapOf("2026-11-09" to CheckIn(1, 1), "2026-11-10" to CheckIn(4, 3)), checkIns.all(540).associate { it.day.toString() to it.checkIn })
        assertEquals(2, db.reflections().checkIns().size)
        assertEquals(CheckIn(4, 3), checkIns.today(ist("2026-11-10", "18:01"), 540)?.checkIn)
    }

    @Test
    fun theRhythmReportDescribesJumpsAlarmsAndUnlocksAndWithholdsLinksWithACount() = runTest {
        val now = ist("2026-11-10", "21:00")
        // 20 nights before today, onsets alternating 23:00 and 02:00, eight hours each.
        for (i in 1..20) {
            val date = LocalDate.parse("2026-11-10").minusDays(i.toLong())
            val onset = if (i % 2 == 0) ist(date.toString(), "23:00") else ist(date.plusDays(1).toString(), "02:00")
            db.sleep().upsertNights(listOf(night(date.toString(), onset, onset + 8 * HOUR)))
            // Three alarms over 90 minutes on the mornings after Sunday to Wednesday nights, none after the others; 4 unlocks a day.
            if (date.dayOfWeek.value in setOf(7, 1, 2, 3)) {
                val first = ist(date.plusDays(1).toString(), "05:00")
                db.sessions().insertAll(listOf(0L, 45 * MINUTE, 90 * MINUTE).map { session(first + it, 10_000).copy(trigger = WakeTrigger.ALARM, unlocked = false, nightDate = date.toString()) })
            }
            db.sessions().insertAll((0 until 4).map { session(ist(date.toString(), "14:00") + it * HOUR, 60_000) })
        }
        db.rawEvents().insertAll(listOf(RawEvent(timestamp = ist("2026-10-01", "12:00"), utcOffsetMinutes = 330, eventType = 15, packageName = "android")))
        for (i in 1..12) CheckIns(db).save(CheckIn(3, 3), now - i * 24 * HOUR, 330)

        val report = MindHistory(db).report(now, 330)
        val jumps = checkNotNull(report.jumps)
        assertEquals(19, jumps.pairs)
        assertEquals(180.0, jumps.medianJumpMinutes, 0.0)
        assertEquals(19, jumps.overTwoHours)
        val early = checkNotNull(report.alarmsEarlyWeek)
        assertEquals(early.nights, early.mornings)
        assertEquals(3.0, early.medianAlarms, 0.0)
        assertEquals(90.0, early.medianSpanMinutes, 0.0)
        assertNull(report.alarmsOther)
        assertEquals(4.0, checkNotNull(report.pickupsWeek), 0.0)
        assertEquals(12, report.checkIns.size)
        assertTrue(report.links.withheld)
        assertEquals(12, report.links.days)
        assertNull(report.socialJetlagMinutes)
    }

    private fun night(date: String, onset: Long?, wake: Long?) = NightEntity(
        dateOfNight = date, estimatedSleepOnset = onset, estimatedWakeTime = wake, confidence = 0.2f, source = SleepSource.INFERRED,
        eveningScreenMinutes = 0, postOnsetInterruptions = 0, modelledSuppressionPct = null, suppressionLowPct = null,
        suppressionHighPct = null, modelledPhaseShiftMin = null, melanopicDoseLuxHours = null, utcOffsetMinutes = 330,
    )

    /** One session at [startTs] with [packageName] in front for [minutes]. */
    private suspend fun use(startTs: Long, packageName: String, minutes: Int) {
        db.sessions().insertAll(listOf(session(startTs, minutes * MINUTE)))
        db.sessions().insertApps(listOf(SessionAppEntity(startTs, packageName, minutes * MINUTE)))
    }

    /** Twelve nights: phone use every 10 min for 3 h before bed (23:00 plus 5 min a night) and 4 h from 8.5 h after. */
    private suspend fun seedTwelveNights() {
        val rows = ArrayList<SessionEntity>()
        for (i in 0 until 12) {
            val date = LocalDate.parse("2026-09-01").plusDays(i.toLong())
            val bed = ist(date.toString(), "23:00") + i * 5 * MINUTE
            generateSequence(bed - 3 * HOUR) { it + 10 * MINUTE }.takeWhile { it <= bed }.forEach { rows += session(it, 90_000) }
            val up = bed + 8 * HOUR + 30 * MINUTE
            generateSequence(up) { it + 10 * MINUTE }.takeWhile { it <= up + 4 * HOUR }.forEach { rows += session(it, 90_000) }
        }
        db.sessions().insertAll(rows)
        db.rawEvents().insertAll(
            listOf(
                RawEvent(timestamp = ist("2026-09-01", "12:00"), utcOffsetMinutes = 330, eventType = 15, packageName = "android"),
                RawEvent(timestamp = ist("2026-09-14", "12:00"), utcOffsetMinutes = 330, eventType = 15, packageName = "android"),
            ),
        )
    }

    private fun session(startTs: Long, lengthMs: Long) = SessionEntity(
        startTs = startTs, endTs = startTs + lengthMs, kind = SessionKind.SHORT, unlocked = true, trigger = WakeTrigger.UNKNOWN,
        countsAsGlance = false, dominantPackage = null, appCount = 1, endInferred = false, utcOffsetMinutes = 330,
        nightDate = LocalClock.nightOf(startTs, 330).toString(), inEveningWindow = false, sleepOnsetOffsetMin = null,
        lastActivityTs = startTs + lengthMs,
    )

    private fun ist(date: String, time: String): Long =
        LocalDateTime.parse("${date}T$time").toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()

    private companion object {
        const val MINUTE = LocalClock.MINUTE_MS
        const val HOUR = LocalClock.HOUR_MS
        const val GAME = "com.example.game"
    }
}
