package io.github.anbu00001.nocturne.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.anbu00001.nocturne.core.event.EventType
import io.github.anbu00001.nocturne.core.glance.SessionKind
import io.github.anbu00001.nocturne.core.glance.WakeTrigger
import io.github.anbu00001.nocturne.core.music.PhoneMusic
import io.github.anbu00001.nocturne.core.night.CueKind
import io.github.anbu00001.nocturne.core.night.NightCue
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NightStoriesTest {
    private lateinit var db: NocturneDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NocturneDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun at(text: String) = LocalDateTime.parse("2026-12-$text").toInstant(ZoneOffset.ofHoursMinutes(5, 30)).toEpochMilli()
    private val stories get() = stories(SleepConfig())
    private fun stories(config: SleepConfig) = NightStories(db, config, clockPackages = listOf("clock"), quiet = setOf("clock", "nocturne", "home"))

    private suspend fun use(packageName: String, from: String, to: String, trigger: WakeTrigger = WakeTrigger.UNKNOWN, unlocked: Boolean = true) {
        val start = at(from)
        val end = at(to)
        db.sessions().insertAll(
            listOf(session(start, "2026-12-18").copy(endTs = end, lastActivityTs = end, dominantPackage = packageName, appCount = 1, unlocked = unlocked, trigger = trigger, kind = SessionKind.EXTENDED)),
        )
        db.sessions().insertApps(listOf(SessionAppEntity(start, packageName, end - start)))
    }

    private val night = night("2026-12-18", at("18T23:40"), at("19T07:10"))

    @Test
    fun everySourceAddsItsOwnMoment() = runTest {
        use("video", "18T22:30", "18T23:20")
        use("clock", "18T23:22", "18T23:23")
        use("chat", "18T23:30", "18T23:39")
        use("reader", "19T03:00", "19T03:06")
        use("clock", "19T07:00", "19T07:01", WakeTrigger.ALARM, unlocked = false)
        use("nocturne", "19T07:10", "19T07:12")
        use("maps", "19T07:20", "19T07:25")
        db.laptop().insertSpans(listOf(LaptopSpanEntity("desk", at("18T21:00"), at("18T22:15"), null, null)))
        db.laptop().insertMusic(listOf(LaptopMusicEntity("desk", at("18T22:50"), at("18T23:50"))))
        db.sleep().insertPowerSample(PowerSampleEntity(at("18T23:15"), false, 60))
        db.sleep().insertPowerSample(PowerSampleEntity(at("18T23:30"), true, 60))
        GoodNights(db).save(at("18T23:38"), 330)

        assertEquals(
            listOf(
                NightCue(CueKind.LAPTOP, at("18T22:15")),
                NightCue(CueKind.CLOCK, at("18T23:22")),
                NightCue(CueKind.CHARGER, at("18T23:30")),
                NightCue(CueKind.GOOD_NIGHT, at("18T23:38")),
                NightCue(CueKind.LAST_APP, at("18T23:39"), packageName = "chat"),
                NightCue(CueKind.MUSIC, at("18T23:50")),
                NightCue(CueKind.PHONE, at("19T03:00"), at("19T03:06")),
                NightCue(CueKind.ALARM, at("19T07:00")),
                NightCue(CueKind.FIRST_APP, at("19T07:20"), packageName = "maps"),
            ),
            stories.of(night),
        )
    }

    @Test
    fun aRestoredNightHasNoStoryAndNeitherHasOneWithoutSleep() = runTest {
        assertEquals(emptyList<NightCue>(), stories.of(night))
        use("video", "18T22:30", "18T23:20")
        assertEquals(emptyList<NightCue>(), stories.of(night.copy(noSleep = true)))
        assertEquals(emptyList<NightCue>(), stories.of(night.copy(estimatedSleepOnset = null)))
        assertEquals(listOf(CueKind.LAST_APP), stories.of(night).map { it.kind })
    }

    private suspend fun opened(vararg apps: Pair<String, String>) =
        db.rawEvents().insertAll(apps.map { (at, app) -> RawEvent(timestamp = at(at), utcOffsetMinutes = 330, eventType = EventType.ACTIVITY_RESUMED, packageName = app) })

    @Test
    fun theLastAppIsTheOnePutDownLastNotTheOneUsedLongest() = runTest {
        use("video", "18T21:00", "18T23:38")
        opened("18T21:00" to "home", "18T21:01" to "video", "18T23:20" to "reader", "18T23:37" to "home")
        use("chat", "19T07:12", "19T07:40")
        opened("19T07:12" to "reader", "19T07:12:04" to "home", "19T07:12:08" to "maps", "19T07:14" to "chat")
        assertEquals(
            listOf(
                NightCue(CueKind.LAST_APP, at("18T23:37"), packageName = "reader"),
                NightCue(CueKind.FIRST_APP, at("19T07:12:08"), packageName = "maps"),
            ),
            stories.of(night),
        )
    }

    @Test
    fun aScreenLeftToTimeOutStillTellsTheLastApp() = runTest {
        // Read until 23:40 with a half-hour timeout: the screen went dark at 00:10, long after the estimated onset.
        val start = at("18T23:00")
        db.sessions().insertAll(
            listOf(session(start, "2026-12-18").copy(endTs = at("19T00:10"), lastActivityTs = at("18T23:40"), dominantPackage = "reader", appCount = 1, kind = SessionKind.EXTENDED)),
        )
        opened("18T23:00" to "reader")
        val config = SleepConfig(screenOffTimeoutMs = 30 * 60_000L)
        assertEquals(listOf(NightCue(CueKind.LAST_APP, at("18T23:40"), packageName = "reader")), stories(config).of(night))
    }

    @Test
    fun theNoticeBeforeAnAlarmIsNotARing() = runTest {
        suspend fun alarm(at: String, seconds: Long, active: Long) = db.sessions().insertAll(
            listOf(
                session(at(at), "2026-12-18").copy(
                    endTs = at(at) + seconds * 1000, lastActivityTs = at(at) + active * 1000, unlocked = false, trigger = WakeTrigger.ALARM, kind = SessionKind.GLANCE_NO_UNLOCK,
                ),
            ),
        )
        alarm("19T06:45", seconds = 10, active = 0)
        alarm("19T07:00", seconds = 12, active = 9)
        assertEquals(listOf(NightCue(CueKind.ALARM, at("19T07:00"))), stories.of(night))
    }

    @Test
    fun musicFromThePhonesOwnPlayerCounts() = runTest {
        val (player, service) = PhoneMusic.PLAYBACK_SERVICES.entries.first()
        db.rawEvents().insertAll(
            listOf(
                RawEvent(timestamp = at("18T23:00"), utcOffsetMinutes = 330, eventType = EventType.FOREGROUND_SERVICE_START, packageName = player, className = service),
                RawEvent(timestamp = at("18T23:55"), utcOffsetMinutes = 330, eventType = EventType.FOREGROUND_SERVICE_STOP, packageName = player, className = service),
            ),
        )
        assertEquals(listOf(NightCue(CueKind.MUSIC, at("18T23:55"))), stories.of(night))
        // Read from around this night alone, and the same as from the whole history.
        db.sleep().upsertNights(listOf(night))
        val music = MusicHistory(db)
        assertEquals(music.report().byNight.getValue("2026-12-18"), music.of(night))
        assertEquals(music.spans(), music.spans(at("18T19:00"), at("19T09:00")))
        assertEquals(null, music.of(night.copy(estimatedSleepOnset = null)))
    }
}
