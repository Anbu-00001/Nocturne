package io.github.anbu00001.nocturne.core.night

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NightCuesTest {
    private val onset = at(18, "23:40")
    private val wake = at(19, "07:10")
    private fun use(app: String, day: Int, from: String, to: String) = AppUse(app, at(day, from), at(day, to))
    private fun ring(day: Int, at: String, seconds: Long = 40, touched: Boolean = true) = AlarmRing(at(day, at), at(day, at) + seconds * 1000, touched)
    private fun List<NightCue>.of(kind: CueKind) = singleOrNull { it.kind == kind }

    @Test
    fun `the last app before sleep and the first after it frame the night`() {
        val apps = listOf(
            use("notes", 18, "19:00", "19:10"),
            use("video", 18, "23:05", "23:41"),
            use("chat", 18, "22:00", "22:30"),
            use("reader", 19, "03:00", "03:04"),
            use("chat", 19, "07:10", "07:15"),
            use("maps", 19, "08:30", "08:40"),
        )
        val cues = NightCues.of(onset, wake, apps)
        assertEquals("video", cues.of(CueKind.LAST_APP)?.packageName)
        assertEquals(at(18, "23:41"), cues.of(CueKind.LAST_APP)?.ts)
        assertEquals("chat", cues.of(CueKind.FIRST_APP)?.packageName)
        assertEquals(2, cues.size, "use in the night is told by the phone use the estimate counted")
    }

    @Test
    fun `nothing far from the sleep is told as part of it`() {
        val cues = NightCues.of(
            onset, wake,
            apps = listOf(use("video", 18, "17:00", "19:30"), use("chat", 19, "11:00", "11:05")),
            rings = listOf(ring(18, "22:00"), ring(19, "13:00")),
            laptop = listOf(at(18, "15:00")..at(18, "18:00")),
            music = listOf(at(18, "16:00")..at(18, "17:00")),
            clockSetAt = at(18, "13:00"),
        )
        assertEquals(emptyList(), cues)
    }

    @Test
    fun `phone use inside the sleep is one cue named by its longest`() {
        val cues = NightCues.of(
            onset, wake,
            use = listOf(at(18, "23:30")..at(18, "23:40"), at(19, "02:00")..at(19, "02:01"), at(19, "03:00")..at(19, "03:20"), at(19, "07:10")..at(19, "07:20")),
        )
        assertEquals(NightCue(CueKind.PHONE, at(19, "03:00"), at(19, "03:20"), count = 2), cues.single())
    }

    @Test
    fun `silencing an alarm is not told twice`() {
        val cues = NightCues.of(onset, wake, use = listOf(at(19, "06:30")..at(19, "06:31")), rings = listOf(ring(19, "06:30")))
        assertEquals(listOf(CueKind.ALARM), cues.map { it.kind })
    }

    @Test
    fun `alarms count from the first ring to the last, also just after waking`() {
        val cue = NightCues.of(onset, wake, rings = listOf(ring(19, "07:20"), ring(19, "07:00"), ring(19, "07:10"))).single()
        assertEquals(NightCue(CueKind.ALARM, at(19, "07:00"), at(19, "07:20"), count = 3), cue)
    }

    @Test
    fun `the clock's notice that an alarm is coming is not a ring`() {
        fun rung(vararg rings: AlarmRing) = NightCues.of(onset, wake, rings = rings.toList()).singleOrNull()
        val notice = ring(19, "06:45", seconds = 10, touched = false)
        assertEquals(NightCue(CueKind.ALARM, at(19, "07:00")), rung(notice, ring(19, "07:00")))
        assertEquals(1, rung(ring(19, "06:45", seconds = 9, touched = true))?.count, "answered, so it rang")
        assertEquals(2, rung(ring(19, "06:45", touched = true), ring(19, "07:00"))?.count, "two alarms a quarter of an hour apart")
        assertEquals(2, rung(ring(19, "06:50", seconds = 4, touched = false), ring(19, "07:00"))?.count, "put off with the power key and rung again")
        assertEquals(1, rung(notice)?.count, "with no ring after it nothing says which it was")
    }

    @Test
    fun `an app only passed through frames nothing`() {
        val apps = listOf(
            use("video", 18, "23:05", "23:38"),
            AppUse("share", at(18, "23:38"), at(18, "23:38") + 3_000),
            AppUse("video", at(19, "07:10"), at(19, "07:10") + 2_000),
            use("chat", 19, "07:11", "07:15"),
        )
        assertEquals(listOf("video", "chat"), NightCues.of(onset, wake, apps).map { it.packageName })
    }

    @Test
    fun `music may play on into the sleep and the laptop is told by when it was put away`() {
        val cues = NightCues.of(
            onset, wake,
            laptop = listOf(at(18, "20:00")..at(18, "21:00"), at(18, "22:00")..at(18, "23:10")),
            music = listOf(at(18, "23:00")..at(19, "00:15"), at(19, "06:00")..at(19, "06:20")),
        )
        assertEquals(at(18, "23:10"), cues.of(CueKind.LAPTOP)?.ts)
        assertEquals(at(19, "00:15"), cues.of(CueKind.MUSIC)?.ts, "music that began in the night did not lead into it")
        assertEquals(listOf(CueKind.LAPTOP, CueKind.MUSIC), cues.map { it.kind }, "in time order")
    }

    @Test
    fun `the charger is told only when the samples pin the moment`() {
        fun charger(vararg samples: Pair<Long, Boolean>) = NightCues.of(onset, wake, charging = samples.toList()).of(CueKind.CHARGER)?.ts
        assertEquals(at(18, "23:30"), charger(at(18, "23:15") to false, at(18, "23:30") to true, at(18, "23:45") to true))
        assertEquals(null, charger(at(18, "20:15") to false, at(18, "23:30") to true), "three hours without a look")
        assertEquals(null, charger(at(18, "23:30") to true, at(18, "23:45") to true), "already on it when first seen")
        assertEquals(at(18, "23:30"), charger(at(18, "20:00") to false, at(18, "20:15") to true, at(18, "20:30") to false, at(18, "23:15") to false, at(18, "23:30") to true), "the last time it went in")
    }

    @Test
    fun `with little room the ends of the night come first and time order stays`() {
        val all = NightCues.of(
            onset, wake,
            apps = listOf(use("video", 18, "23:05", "23:39"), use("chat", 19, "07:10", "07:15")),
            use = listOf(at(19, "03:00")..at(19, "03:20")),
            rings = listOf(ring(19, "07:00")),
            laptop = listOf(at(18, "22:00")..at(18, "23:10")),
            music = listOf(at(18, "23:00")..at(19, "00:15")),
            clockSetAt = at(18, "23:20"),
            goodNightAt = at(18, "23:38"),
        )
        assertEquals(8, all.size)
        assertEquals(all.sortedBy { it.ts }, all)
        assertEquals(listOf(CueKind.GOOD_NIGHT, CueKind.LAST_APP, CueKind.ALARM, CueKind.FIRST_APP), NightCues.foremost(all, 4).map { it.kind })
        assertEquals(all, NightCues.foremost(all, 20))
        assertTrue(NightCues.foremost(emptyList(), 4).isEmpty())
    }
}
