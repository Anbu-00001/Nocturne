package io.github.anbu00001.nocturne.data

import androidx.room.withTransaction
import io.github.anbu00001.nocturne.core.reflect.ReflectionSource
import io.github.anbu00001.nocturne.core.time.LocalClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * "Good night", said once an evening with a tap and never asked for: the user putting the phone down to sleep, in their own
 * word and at the moment itself. Kept in the reflections table, so it needed no schema change: gapStartTs and gapEndTs are the
 * night it was said on, noon to noon local, promptedAt and answeredAt the tap. One per night; saying it again moves it, and
 * Undo removes it.
 *
 * Its source is MOOD and its rating null, which no check-in has. Versions before 24 Dec 2026 stop at a source they do not know,
 * and read past a check-in without a rating: so one of them can be installed over this one.
 *
 * Sleep inference weighs it with everything else (SleepConfig.goodNightSdMin): phone use after it still counts against it.
 */
class GoodNights(private val db: NocturneDatabase) {

    suspend fun save(now: Long, offsetMinutes: Int) {
        val start = nightStart(LocalClock.nightOf(now, offsetMinutes), offsetMinutes)
        db.withTransaction {
            db.reflections().deleteGoodNight(start)
            db.reflections().insert(
                ReflectionEntity(
                    promptedAt = now, answeredAt = now, gapStartTs = start, gapEndTs = start + LocalClock.DAY_MS,
                    rating = null, note = null, dismissed = false, source = ReflectionSource.MOOD,
                ),
            )
        }
    }

    suspend fun undo(night: LocalDate, offsetMinutes: Int) = db.reflections().deleteGoodNight(nightStart(night, offsetMinutes))

    /** When it was said, by the evening it was said on. */
    suspend fun byNight(): Map<LocalDate, Long> = byNight(db.reflections().goodNights())

    fun observe(): Flow<Map<LocalDate, Long>> = db.reflections().observeGoodNights().map(::byNight)

    /** Each row starts at a local noon, when the date in UTC is the local one for every offset up to twelve hours. */
    private fun byNight(rows: List<ReflectionEntity>): Map<LocalDate, Long> = rows.mapNotNull { row ->
        row.gapStartTs?.let { LocalDate.ofEpochDay(Math.floorDiv(it, LocalClock.DAY_MS)) to row.promptedAt }
    }.toMap()

    private fun nightStart(night: LocalDate, offsetMinutes: Int): Long =
        night.toEpochDay() * LocalClock.DAY_MS + LocalClock.NIGHT_BOUNDARY_HOUR * LocalClock.HOUR_MS - offsetMinutes * LocalClock.MINUTE_MS
}
