package io.github.anbu00001.nocturne.widget

import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.night.DrawnNight
import io.github.anbu00001.nocturne.core.night.Moment
import io.github.anbu00001.nocturne.core.night.MonthFigures
import io.github.anbu00001.nocturne.core.night.UsualHours
import io.github.anbu00001.nocturne.ui.ShownNight
import java.time.LocalDate

/** Made-up nights and days, for pictures of the widgets where none is placed yet: the gallery in Settings and the launcher's picker. */
internal object WidgetSamples {
    private val TODAY = LocalDate.of(2026, 3, 21)

    /** Asleep and awake in minutes after noon. */
    private val NIGHTS = listOf(
        690 to 1110, 705 to 1140, 740 to 1200, 800 to 1290, 780 to 1230, 700 to 1120, 680 to 1105, 715 to 1150, 730 to 1160, 760 to 1230, 820 to 1300, 770 to 1225, 690 to 1130, 700 to 1125,
        720 to 1155, 745 to 1180, 755 to 1210, 830 to 1320, 790 to 1240, 710 to 1140, 695 to 1120, 705 to 1130, 735 to 1170, 750 to 1200, 810 to 1290, 775 to 1220, 690 to 1125, 670 to 1110,
    )
    private val FACES = listOf(CheckIn(3, 3), CheckIn(4, 3), CheckIn(2, 2), CheckIn(4, 4), CheckIn(5, 4), CheckIn(3, 2))

    private val nights: List<DrawnNight> = NIGHTS.mapIndexed { i, (onset, wake) ->
        DrawnNight(TODAY.minusDays((NIGHTS.size - i).toLong()), 0, null, null, 0.7, theirs = i % 4 != 1).let { it.copy(onsetTs = it.ts(onset.toDouble()), wakeTs = it.ts(wake.toDouble())) }
    }

    fun state(moment: Moment = Moment.NIGHT) = WidgetState(
        today = TODAY,
        moment = moment,
        evening = moment != Moment.NIGHT,
        beforeSleep = moment != Moment.NIGHT,
        night = ShownNight(nights.last().copy(theirs = false), noSleep = false, canConfirm = true, canUndo = false),
        nights = nights,
        usual = UsualHours.of(nights),
        figures = MonthFigures.of(nights),
        faces = FACES.mapIndexed { i, face -> TODAY.minusDays((FACES.size - i).toLong()) to face }.toMap(),
    )
}
