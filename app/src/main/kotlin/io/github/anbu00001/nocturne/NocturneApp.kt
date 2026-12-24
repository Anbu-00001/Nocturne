package io.github.anbu00001.nocturne

import android.app.Application
import android.content.BroadcastReceiver
import io.github.anbu00001.nocturne.collector.AndroidPowerSource
import io.github.anbu00001.nocturne.collector.AndroidUsageEventSource
import io.github.anbu00001.nocturne.collector.CollectorHost
import io.github.anbu00001.nocturne.collector.DeviceProfile
import io.github.anbu00001.nocturne.collector.HarvestScheduler
import io.github.anbu00001.nocturne.collector.Harvester
import io.github.anbu00001.nocturne.core.glance.CLASSIFIER_VERSION
import io.github.anbu00001.nocturne.core.metrics.METRICS_VERSION
import io.github.anbu00001.nocturne.checkin.CheckInNotification
import io.github.anbu00001.nocturne.core.mind.CheckIn
import io.github.anbu00001.nocturne.core.sleep.SLEEP_MODEL_VERSION
import io.github.anbu00001.nocturne.focus.FocusController
import io.github.anbu00001.nocturne.sync.LanSync
import io.github.anbu00001.nocturne.sync.LanSyncScheduler
import io.github.anbu00001.nocturne.sync.PairLog
import io.github.anbu00001.nocturne.sync.SyncStore
import io.github.anbu00001.nocturne.data.CheckIns
import io.github.anbu00001.nocturne.data.DerivedTables
import io.github.anbu00001.nocturne.data.Digests
import io.github.anbu00001.nocturne.data.GoodNights
import io.github.anbu00001.nocturne.data.NightStories
import io.github.anbu00001.nocturne.data.NocturneDatabase
import io.github.anbu00001.nocturne.data.Reflections
import io.github.anbu00001.nocturne.data.SleepConfirmations
import io.github.anbu00001.nocturne.ui.AppLabels
import io.github.anbu00001.nocturne.ui.currentOffsetMinutes
import io.github.anbu00001.nocturne.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/** Manual DI: one database, one harvester, shared by the UI, the worker, the receivers and the light service. Open for the whole-app test. */
open class NocturneApp : Application(), CollectorHost {

    /** Outlives any screen, so a harvest or export started from the UI finishes if the user leaves. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val database: NocturneDatabase by lazy { NocturneDatabase.open(this) }
    val labels: AppLabels by lazy { AppLabels(this) }
    val deviceProfile by lazy { DeviceProfile(this) }
    val reflections by lazy { Reflections(database) }
    val focus by lazy { FocusController(this) }

    /** The latest night, the week beside the four before, and the laptop's silence: the debug receiver and Patterns read it. */
    val digests by lazy { Digests(database) }

    /** The clock apps on this phone: whose alarms count, and which never name the last app of a night. */
    val clockPackages: List<String> by lazy { deviceProfile.classifierConfig(false).alarmPackages.toList() }

    /** What was noticed around a night. */
    val nightStories by lazy {
        NightStories(database, deviceProfile.sleepConfig(), clockPackages, quiet = deviceProfile.classifierConfig(false).trivialPackages + clockPackages + packageName)
    }

    /** Phase 5: the paired laptop and the latest Wi-Fi exchange with it. */
    val syncStore by lazy { SyncStore(this) }
    val lanSync by lazy { LanSync(this, syncStore) }
    val pairLog by lazy { PairLog(this) }

    override val harvester: Harvester by lazy {
        Harvester(
            db = database,
            source = AndroidUsageEventSource(this),
            derived = DerivedTables(database, deviceProfile.displayProfile()),
            configFor = { keyguardSeen -> deviceProfile.classifierConfig(keyguardSeen) },
            sleepConfig = { deviceProfile.sleepConfig() },
            power = AndroidPowerSource(this),
        )
    }

    override fun onCreate() {
        super.onCreate()
        HarvestScheduler.ensureScheduled(this)
        if (syncStore.pairing != null) LanSyncScheduler.ensureScheduled(this)
        rescoreIfModelChanged()
        focus.resume()
    }

    /**
     * Spec §5: when the classifier, sleep model or regularity metrics improve, the whole history is re-scored from
     * raw_events, and the rows it writes carry a new model run (analytics §6.2). A new schema may add derived columns, which
     * only a full pass fills in on rows already stored.
     */
    private fun rescoreIfModelChanged() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val version = "$CLASSIFIER_VERSION.$SLEEP_MODEL_VERSION.$METRICS_VERSION.db${NocturneDatabase.VERSION}"
        if (prefs.getString(KEY_MODEL_VERSION, null) == version) return
        appScope.launch {
            harvester.recomputeAll()
            prefs.edit().putString(KEY_MODEL_VERSION, version).apply()
            Widgets.update(this@NocturneApp)
        }
    }

    fun harvestNow(): Job = appScope.launch {
        harvester.harvest()
        Widgets.update(this@NocturneApp)
    }

    override fun onHarvested() {
        Widgets.refresh(this)
        appScope.launch { CheckInNotification.maybePost(this@NocturneApp) }
    }

    /**
     * "Yes", or one of the two readings of an unsure night: the times that were shown become the user's entry, marked as a
     * confirmation (see [SleepConfirmations]). They are the model's own, so they say which stretch was sleep and nothing about
     * how far its edges are off. Without times it was shown as a night without sleep.
     */
    fun agree(nightDate: String, onsetTs: Long?, wakeTs: Long?, utcOffsetMinutes: Int): Job = appScope.launch {
        val now = System.currentTimeMillis()
        val nights = SleepConfirmations(database)
        answered(if (onsetTs == null || wakeTs == null) nights.chooseNoSleep(nightDate, utcOffsetMinutes, now) else nights.choose(nightDate, onsetTs, wakeTs, utcOffsetMinutes, now))
    }

    /** The same for the debug receiver, which has shown no times: the estimate as it stands. */
    fun confirmSleepEstimate(nightDate: String): Job = appScope.launch { answered(SleepConfirmations(database).confirm(nightDate, System.currentTimeMillis())) }

    /** Deriving every night again takes a moment, so the widgets show the answer first and once more when that is done. */
    private suspend fun answered(stored: Boolean) {
        Widgets.update(this)
        if (!stored) return
        harvester.recomputeNights()
        Widgets.update(this)
    }

    /** The user's own sleep times for a night (spec §6.3): kept as entered, then every night is re-derived. */
    fun saveSleepReport(nightDate: String, onsetTs: Long, wakeTs: Long, utcOffsetMinutes: Int, sleepLatencyScore: Int? = null): Job = appScope.launch {
        SleepConfirmations(database).enter(nightDate, onsetTs, wakeTs, utcOffsetMinutes, System.currentTimeMillis(), sleepLatencyScore)
        answered(true)
    }

    fun saveNoSleepReport(nightDate: String, utcOffsetMinutes: Int): Job = appScope.launch {
        SleepConfirmations(database).enterNoSleep(nightDate, utcOffsetMinutes, System.currentTimeMillis())
        answered(true)
    }

    fun removeSleepReport(nightDate: String): Job = appScope.launch {
        SleepConfirmations(database).takeBack(nightDate)
        answered(true)
    }

    /** The daily check-in: one a day, a later tap replaces it; the widget then shows it. [day]: the one that was asked about. */
    fun saveCheckIn(checkIn: CheckIn, day: LocalDate? = null): Job = appScope.launch {
        // Answered, wherever it was: the evening notification has nothing left to ask.
        CheckInNotification.cancel(this@NocturneApp)
        val now = System.currentTimeMillis()
        val offset = currentOffsetMinutes(now)
        CheckIns(database).save(checkIn, now, offset, day ?: CheckIn.dayOf(now, offset))
        Widgets.update(this@NocturneApp)
    }

    /** The phone goes down to sleep now, in the user's own word. The estimate made in the morning weighs it. */
    fun sayGoodNight(): Job = appScope.launch {
        val now = System.currentTimeMillis()
        GoodNights(database).save(now, currentOffsetMinutes(now))
        Widgets.update(this@NocturneApp)
    }

    fun takeBackGoodNight(night: LocalDate): Job = appScope.launch {
        GoodNights(database).undo(night, currentOffsetMinutes())
        Widgets.update(this@NocturneApp)
    }

    companion object {
        const val PREFS = "nocturne"
        private const val KEY_MODEL_VERSION = "modelVersion"
    }
}

/** Android gives a receiver ten seconds at the least before it calls the app stuck. */
private const val HOLD_MS = 8_000L

/**
 * Keeps a broadcast open until [work] is done. A process whose receiver has returned may be frozen on the spot, with the
 * answer stored and the widgets still asking.
 */
fun BroadcastReceiver.hold(app: NocturneApp, work: Job) {
    val pending = goAsync()
    app.appScope.launch {
        withTimeoutOrNull(HOLD_MS) { work.join() }
        pending?.finish()
    }
}
