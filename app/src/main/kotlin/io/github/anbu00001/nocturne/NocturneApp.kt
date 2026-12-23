package io.github.anbu00001.nocturne

import android.app.Application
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
import io.github.anbu00001.nocturne.data.NocturneDatabase
import io.github.anbu00001.nocturne.data.Reflections
import io.github.anbu00001.nocturne.data.SleepConfirmations
import io.github.anbu00001.nocturne.data.SleepReportEntity
import io.github.anbu00001.nocturne.ui.AppLabels
import io.github.anbu00001.nocturne.widget.NocturneWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual DI: one database, one harvester, shared by the UI, the worker, the receivers and the light service. Open for the whole-app test. */
open class NocturneApp : Application(), CollectorHost {

    /** Outlives any screen, so a harvest or export started from the UI finishes if the user leaves. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val database: NocturneDatabase by lazy { NocturneDatabase.open(this) }
    val labels: AppLabels by lazy { AppLabels(this) }
    val deviceProfile by lazy { DeviceProfile(this) }
    val reflections by lazy { Reflections(database) }
    val focus by lazy { FocusController(this) }

    /** The latest night, the week beside the four before, and the laptop's silence: the widget and Details read it. */
    val digests by lazy { Digests(database) }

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
        }
    }

    fun harvestNow(): Job = appScope.launch {
        harvester.harvest()
        NocturneWidget.refresh(this@NocturneApp)
    }

    override fun onHarvested() {
        NocturneWidget.refresh(this)
        appScope.launch { CheckInNotification.maybePost(this@NocturneApp) }
    }

    /**
     * One tap on "About right": the estimate on screen becomes the user's entry for the night, marked as a confirmation
     * (see [SleepConfirmations]). Nothing happens when the night was already entered or has no verdict.
     */
    fun confirmSleepEstimate(nightDate: String): Job = appScope.launch {
        if (SleepConfirmations(database).confirm(nightDate, System.currentTimeMillis())) harvester.recomputeNights()
        NocturneWidget.refresh(this@NocturneApp)
    }

    /**
     * One of the two times an unsure night offered. Marked as a confirmation, like [confirmSleepEstimate]: the times are the
     * model's own, so they say which stretch was sleep and nothing about how far its edges are off.
     */
    fun chooseSleep(nightDate: String, onsetTs: Long, wakeTs: Long, utcOffsetMinutes: Int): Job = appScope.launch {
        if (SleepConfirmations(database).choose(nightDate, onsetTs, wakeTs, utcOffsetMinutes, System.currentTimeMillis())) harvester.recomputeNights()
        NocturneWidget.refresh(this@NocturneApp)
    }

    /** The user's own sleep times for a night (spec §6.3): kept as entered, then every night is re-derived. */
    fun saveSleepReport(nightDate: String, onsetTs: Long, wakeTs: Long, utcOffsetMinutes: Int, sleepLatencyScore: Int? = null) {
        appScope.launch {
            // Dragging an edge does not ask how long falling asleep took, so an answer given earlier stays.
            val latency = sleepLatencyScore ?: database.sleep().report(nightDate)?.sleepLatencyScore
            database.sleep().upsertReport(
                SleepReportEntity(nightDate, onsetTs, wakeTs, utcOffsetMinutes, System.currentTimeMillis(), sleepLatencyScore = latency),
            )
            harvester.recomputeNights()
            NocturneWidget.refresh(this@NocturneApp)
        }
    }

    /** "I did not sleep": the night stays sleepless through every recompute and teaches no corrective offset. */
    fun saveNoSleepReport(nightDate: String, utcOffsetMinutes: Int) {
        appScope.launch {
            database.sleep().upsertReport(SleepReportEntity(nightDate, 0, 0, utcOffsetMinutes, System.currentTimeMillis(), noSleep = true))
            harvester.recomputeNights()
            NocturneWidget.refresh(this@NocturneApp)
        }
    }

    fun removeSleepReport(nightDate: String): Job = appScope.launch {
        database.sleep().deleteReport(nightDate)
        harvester.recomputeNights()
        NocturneWidget.refresh(this@NocturneApp)
    }

    /** The daily check-in: one a day, a later tap replaces it; the widget then shows it. */
    fun saveCheckIn(checkIn: CheckIn): Job = appScope.launch {
        // Answered, wherever it was: the evening notification has nothing left to ask (a square in it posts the tension row after).
        CheckInNotification.cancel(this@NocturneApp)
        val now = System.currentTimeMillis()
        CheckIns(database).save(checkIn, now, java.time.ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(now)).totalSeconds / 60)
        NocturneWidget.refresh(this@NocturneApp)
    }

    companion object {
        const val PREFS = "nocturne"
        private const val KEY_MODEL_VERSION = "modelVersion"
    }
}
