package io.github.anbu00001.nocturne.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class GoodNightsTest {
    private lateinit var db: NocturneDatabase
    private val goodNights get() = GoodNights(db)

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NocturneDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun at(text: String, offsetMinutes: Int = 330) = LocalDateTime.parse(text).toInstant(ZoneOffset.ofTotalSeconds(offsetMinutes * 60)).toEpochMilli()

    @Test
    fun oneIsKeptPerNightWhereverMidnightFalls() = runTest {
        goodNights.save(at("2026-12-18T23:10"), 330)
        goodNights.save(at("2026-12-19T00:40"), 330)
        goodNights.save(at("2026-12-19T23:55"), 330)
        assertEquals(
            mapOf(LocalDate.parse("2026-12-18") to at("2026-12-19T00:40"), LocalDate.parse("2026-12-19") to at("2026-12-19T23:55")),
            goodNights.byNight(),
        )
        assertEquals(goodNights.byNight(), goodNights.observe().first())
        assertEquals(2, db.reflections().goodNights().size)
    }

    @Test
    fun theNightIsReadBackWithoutKnowingTheZone() = runTest {
        for ((offset, day) in listOf(-480 to "2026-12-01", 0 to "2026-12-02", 330 to "2026-12-03", 720 to "2026-12-04")) {
            goodNights.save(at("${day}T23:30", offset), offset)
        }
        assertEquals((1..4).map { LocalDate.parse("2026-12-0$it") }, goodNights.byNight().keys.toList())
    }

    @Test
    fun undoTakesBackOnlyThatNight() = runTest {
        goodNights.save(at("2026-12-18T23:10"), 330)
        goodNights.save(at("2026-12-19T23:10"), 330)
        goodNights.undo(LocalDate.parse("2026-12-19"), 330)
        assertEquals(setOf(LocalDate.parse("2026-12-18")), goodNights.byNight().keys)
    }

    @Test
    fun itIsNeitherAGapNorACheckIn() = runTest {
        CheckIns(db).save(CheckIn(4, 2, null), at("2026-12-18T21:00"), 330)
        goodNights.save(at("2026-12-18T23:10"), 330)
        assertEquals(emptyList<ReflectionEntity>(), db.reflections().since(0))
        assertEquals(1, CheckIns(db).all(330).size)
        assertEquals(CheckIn(4, 2, null), CheckIns(db).observe { 330 }.first()[LocalDate.parse("2026-12-18")])

        CheckIns(db).save(CheckIn(5, 5, null), at("2026-12-18T23:30"), 330)
        assertEquals("a second check-in leaves the good night alone", 1, db.reflections().goodNights().size)
        goodNights.save(at("2026-12-18T23:40"), 330)
        assertEquals("nor does saying it again touch the check-in", listOf(CheckIn(5, 5, null)), CheckIns(db).all(330).map { it.checkIn })
    }

    /**
     * The way back to the version before: its converter knows three sources and fails at any other, its gap rules leave out
     * MOOD by that name, and its check-ins drop a rating that is none.
     */
    @Test
    fun theVersionBeforeReadsPastIt() = runTest {
        goodNights.save(at("2026-12-18T23:10"), 330)
        CheckIns(db).save(CheckIn(4, 2, null), at("2026-12-18T21:00"), 330)
        val row = db.reflections().goodNights().single()
        assertTrue(row.source.name in setOf("PROMPT", "BACKFILL", "MOOD"))
        assertNull(CheckIn.ofRating(row.rating))
        fun count(where: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM reflections WHERE $where").use { it.moveToFirst(); it.getInt(0) }
        assertEquals("its gap rules", 0, count("source != 'MOOD' AND (promptedAt >= 0 OR gapEndTs >= 0)"))
        assertEquals("its replacing of a day's check-in", 1, count("source = 'MOOD' AND gapStartTs = ${CheckIn.dayStartUtc(LocalDate.parse("2026-12-18"), 330)}"))
    }

    @Test
    fun theEstimateHearsIt() = runTest {
        // Quiet from 22:32, ten minutes on the phone at 01:00, quiet again until eight.
        fun every(from: String, to: String, minutes: Long) = generateSequence(at(from)) { it + minutes * 60_000 }.takeWhile { it <= at(to) }
        val starts = every("2026-12-05T20:00", "2026-12-05T22:30", 10) + every("2026-12-06T01:00", "2026-12-06T01:10", 5) + every("2026-12-06T08:00", "2026-12-06T13:00", 10)
        db.sessions().insertAll(starts.map { session(it, "2026-12-05") }.toList())
        // The harvested history reaches from the noon before to the next evening.
        db.rawEvents().insertAll(listOf(at("2026-12-05T12:00"), at("2026-12-06T18:00")).map { RawEvent(timestamp = it, utcOffsetMinutes = 330, eventType = 15, packageName = "android") })
        val nights = NightRecomputer(db)
        suspend fun onset(): Long? = db.sleep().night("2026-12-05")?.estimatedSleepOnset

        suspend fun with(said: String?): Long {
            if (said == null) goodNights.undo(LocalDate.parse("2026-12-05"), 330) else goodNights.save(at(said), 330)
            nights.recomputeAll(SleepConfig())
            return onset()!!
        }

        val alone = with(null)
        val early = with("2026-12-05T22:31")
        val late = with("2026-12-06T01:12")
        assertTrue("moved ${(late - early) / 60_000} min", late - early > 120 * 60_000)
        // Undo brings back the estimate the phone made by itself, whichever of the two had moved it.
        val moved = if (alone == early) "2026-12-06T01:12" else "2026-12-05T22:31"
        assertNotEquals(alone, with(moved))
        assertEquals(alone, with(null))
    }

    @Test
    fun undoFindsItAfterTheClockChangedZone() = runTest {
        goodNights.save(at("2026-12-17T23:10"), 330)
        goodNights.save(at("2026-12-18T23:10"), 330)
        goodNights.undo(LocalDate.parse("2026-12-18"), 60)
        assertEquals(setOf(LocalDate.parse("2026-12-17")), goodNights.byNight().keys)
        goodNights.save(at("2026-12-17T23:40"), 480)
        assertEquals("said again elsewhere it still moves the one row", listOf(at("2026-12-17T23:40")), goodNights.byNight().values.toList())
    }
}
