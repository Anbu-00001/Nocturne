package io.github.anbu00001.nocturne.data

import io.github.anbu00001.nocturne.core.sleep.CorrectiveOffsets
import io.github.anbu00001.nocturne.core.sleep.NightSleep
import io.github.anbu00001.nocturne.core.sleep.SleepConfig
import io.github.anbu00001.nocturne.core.sleep.SleepEstimate
import io.github.anbu00001.nocturne.core.sleep.SleepNights
import io.github.anbu00001.nocturne.core.sleep.SleepReport
import io.github.anbu00001.nocturne.core.sleep.SleepSource
import io.github.anbu00001.nocturne.core.time.LocalClock
import java.time.LocalDate

/**
 * Nights from before this install, brought back from the laptop's copy. The events they were inferred from are gone, so
 * they are primary data here: kept in their own table, read by every recompute and never rewritten by one.
 *
 * The file is CSV with [HEADER], one night a line, source INFERRED or USER_REPORTED.
 */
object RestoredNights {
    const val HEADER = "dateOfNight,onsetTs,wakeTs,confidence,source,utcOffsetMinutes"

    /** Refuses the whole file on any malformed line: half a history restored silently would look like the real one. */
    fun parse(lines: Sequence<String>): List<RestoredNightEntity> {
        val body = lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(body.firstOrNull() == HEADER) { "the first line is not \"$HEADER\"" }
        val nights = body.drop(1).mapIndexed { i, line ->
            runCatching { night(line) }.getOrElse { throw IllegalArgumentException("line ${i + 2}: ${it.message}", it) }
        }
        require(nights.isNotEmpty()) { "no nights in the file" }
        val twice = nights.groupBy { it.dateOfNight }.filterValues { it.size > 1 }.keys
        require(twice.isEmpty()) { "more than one line for ${twice.joinToString()}" }
        return nights
    }

    private fun night(line: String): RestoredNightEntity {
        val fields = line.split(',')
        require(fields.size == 6) { "${fields.size} fields, not 6" }
        val date = LocalDate.parse(fields[0])
        val onset = fields[1].toLong()
        val wake = fields[2].toLong()
        val confidence = fields[3].toDouble()
        val source = SleepSource.valueOf(fields[4])
        val offset = fields[5].toInt()
        require(wake > onset && wake - onset <= LocalClock.DAY_MS) { "wake is not within a day after onset" }
        require(confidence in 0.0..1.0) { "confidence $confidence" }
        require(offset in -18 * 60..18 * 60) { "offset $offset" }
        // Onsets run from the search window's start on the night's own evening to the end of the next day.
        val sinceMidnight = LocalClock.localMillis(onset, offset) - date.toEpochDay() * LocalClock.DAY_MS
        require(sinceMidnight in 0 until 2 * LocalClock.DAY_MS) { "onset is not on the night of $date" }
        return RestoredNightEntity(date.toString(), onset, wake, confidence, source == SleepSource.USER_REPORTED, offset)
    }

    /**
     * The nights that stand: those before the phone's own history begins. From [ownFirst] on, what this phone recorded is
     * better than a copy of what an earlier install concluded.
     */
    internal fun standing(
        rows: List<RestoredNightEntity>,
        ownFirst: LocalDate?,
        reports: Map<LocalDate, SleepReport>,
        config: SleepConfig,
    ): List<NightSleep> = rows.map { it to LocalDate.parse(it.dateOfNight) }
        .filter { (_, date) -> ownFirst == null || date < ownFirst }
        .sortedBy { (_, date) -> date }
        .map { (row, date) ->
            // Whether the user typed these times or tapped "Right" was not kept. Treated as a confirmation, a night counts
            // as their word but teaches no corrective offset, which would need the inference it was typed against.
            val theirs = if (row.userReported) SleepReport(date, row.onsetTs, row.wakeTs, confirmed = true) else null
            val night = NightSleep(
                date = date,
                offsetMinutes = row.utcOffsetMinutes,
                inferred = if (row.userReported) null else SleepEstimate(row.onsetTs, row.wakeTs, row.confidence, interruptions = 0),
                report = reports[date] ?: theirs,
                onsetTs = null,
                wakeTs = null,
                confidence = 0.0,
                source = SleepSource.INFERRED,
                interruptions = 0,
            )
            // The copy already holds any correction in force when it was made, so none is applied on top.
            SleepNights.finalise(night, CorrectiveOffsets.NONE, emptyList(), config)
        }
}
