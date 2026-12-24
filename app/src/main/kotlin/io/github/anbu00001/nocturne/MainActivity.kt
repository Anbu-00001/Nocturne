package io.github.anbu00001.nocturne

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.anbu00001.nocturne.collector.LightService
import io.github.anbu00001.nocturne.core.time.LocalClock
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.ui.AdvancedScreen
import io.github.anbu00001.nocturne.ui.DayColours
import io.github.anbu00001.nocturne.ui.FixNight
import io.github.anbu00001.nocturne.ui.FocusScreen
import io.github.anbu00001.nocturne.ui.Frame
import io.github.anbu00001.nocturne.ui.LocalAppLabels
import io.github.anbu00001.nocturne.ui.MonthScreen
import io.github.anbu00001.nocturne.ui.NightContent
import io.github.anbu00001.nocturne.ui.NightScreen
import io.github.anbu00001.nocturne.ui.NightState
import io.github.anbu00001.nocturne.ui.NightViewModel
import io.github.anbu00001.nocturne.ui.NocturneTheme
import io.github.anbu00001.nocturne.ui.OnboardingScreen
import io.github.anbu00001.nocturne.ui.Page
import io.github.anbu00001.nocturne.ui.PatternsScreen
import io.github.anbu00001.nocturne.ui.SettingsScreen
import io.github.anbu00001.nocturne.ui.StoryScreen
import io.github.anbu00001.nocturne.ui.SystemAccess
import io.github.anbu00001.nocturne.ui.Tab
import io.github.anbu00001.nocturne.ui.TonightScreen
import io.github.anbu00001.nocturne.ui.Top
import io.github.anbu00001.nocturne.ui.nightTitle
import io.github.anbu00001.nocturne.ui.rememberFault
import io.github.anbu00001.nocturne.widget.Widgets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NocturneApp
        // A widget opens a fresh task, so these are read once here and there is no onNewIntent to handle.
        fun asked(extra: String) = intent?.getBooleanExtra(extra, false) == true
        val fix = intent?.getStringExtra(EXTRA_FIX_NIGHT)
        val tab = when {
            asked(EXTRA_SHOW_LAST_NIGHT) || fix != null -> Tab.NIGHT
            asked(EXTRA_SHOW_MONTH) -> Tab.MONTH
            asked(EXTRA_SHOW_TONIGHT) -> Tab.TONIGHT
            else -> null
        }
        setContent { CompositionLocalProvider(LocalAppLabels provides app.labels) { NocturneRoot(app, tab, fix) } }
    }

    companion object {
        /** From a widget: open on the latest night even in the evening. */
        const val EXTRA_SHOW_LAST_NIGHT = "showLastNight"

        /** The date of the night the widget showed, to be put right at once. */
        const val EXTRA_FIX_NIGHT = "fixNight"
        const val EXTRA_SHOW_MONTH = "showMonth"
        const val EXTRA_SHOW_TONIGHT = "showTonight"
    }
}

private const val KEY_ONBOARDED = "onboarded"

@Composable
private fun NocturneRoot(app: NocturneApp, openOn: Tab?, fix: String?) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE) }
    var usageAccess by remember { mutableStateOf(SystemAccess.hasUsageAccess(context)) }
    var batteryExempt by remember { mutableStateOf(SystemAccess.isIgnoringBatteryOptimizations(context)) }
    var onboarded by remember { mutableStateOf(prefs.getBoolean(KEY_ONBOARDED, false)) }
    var colours by remember { mutableStateOf(DayColours.of(context)) }
    val dark = colours.dark(isSystemInDarkTheme())

    // Usage access can only be granted in Settings, so re-check every time the user comes back.
    LifecycleResumeEffect(Unit) {
        usageAccess = SystemAccess.hasUsageAccess(context)
        batteryExempt = SystemAccess.isIgnoringBatteryOptimizations(context)
        if (usageAccess) app.harvestNow()
        // An app in the foreground may always start a foreground service: the light sampler's surest restart.
        LightService.ensureRunning(context)
        onPauseOrDispose { }
    }

    if (!usageAccess || !onboarded) {
        NocturneTheme(dark = dark) {
            OnboardingScreen(
                usageAccess = usageAccess,
                batteryExempt = batteryExempt,
                onContinue = {
                    prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
                    onboarded = true
                },
            )
        }
    } else {
        Main(app, usageAccess, batteryExempt, openOn, fix, dark, colours) {
            colours = it
            DayColours.set(context, it)
            Widgets.refresh(app)
        }
    }
}

// Everything that is not one of the three places is opened from one of them and goes back to it.
private const val SETTINGS = "settings"
private const val ADVANCED = "advanced"
private const val FOCUS = "focus"
private const val PATTERNS = "patterns"

// These two are followed by the night's date.
private const val FIX = "fix:"
private const val STORY = "story:"

/** After this long away the app opens where the hour says, as if new; before it, where it was left. */
private const val AWAY_MS = 20 * LocalClock.MINUTE_MS

/** How long a night may take to be read or worked out while a page waits for it. */
private const val PATIENCE_MS = 2_500L

@Composable
private fun Main(
    app: NocturneApp, usageAccess: Boolean, batteryExempt: Boolean, openOn: Tab?, fix: String?,
    dark: Boolean, colours: DayColours, onColours: (DayColours) -> Unit,
) {
    val vm = viewModel { NightViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(openOn) }
    var opened by rememberSaveable { mutableStateOf(listOfNotNull(fix?.let { FIX + it })) }
    val here = opened.lastOrNull()
    val places = rememberSaveableStateHolder()
    fun open(place: String) { opened = opened + place }
    fun back() {
        val left = opened.lastOrNull() ?: return
        opened = opened.dropLast(1)
        // Opened again it starts anew: a list from its top, Fix from the night's own times.
        places.removeState(left)
        if (left.startsWith(FIX) && !state.picked) vm.pick(null)
    }

    // The hour chooses the place only when the app is opened or come back to, never while it is being looked at.
    var resumes by remember { mutableIntStateOf(0) }
    // Kept with the page itself, because Android may have ended the app since.
    var leftAt by rememberSaveable { mutableLongStateOf(0L) }
    LifecycleResumeEffect(Unit) {
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS && opened.none { it.startsWith(FIX) }) {
            opened.forEach(places::removeState)
            opened = emptyList()
            tab = null
        }
        resumes++
        onPauseOrDispose { leftAt = SystemClock.elapsedRealtime() }
    }
    LaunchedEffect(resumes, tab == null) {
        if (tab != null) return@LaunchedEffect
        vm.pick(null)
        val fresh = vm.state.first { it.loaded && System.currentTimeMillis() - it.now < 2 * LocalClock.MINUTE_MS }
        // In the morning the night is a moment from being known: the harvest that began with the app brings it.
        val over = !fresh.evening || fresh.late && withTimeoutOrNull(PATIENCE_MS) { vm.state.first { !it.evening } } != null
        tab = if (over) Tab.NIGHT else Tab.TONIGHT
    }

    val fault = rememberFault(app, usageAccess, batteryExempt, here ?: tab)
    BackHandler(enabled = opened.isNotEmpty()) { back() }

    NocturneTheme(evening = state.windowOpen, dark = dark) {
        Frame(tab, tabs = opened.isEmpty(), onTab = {
            if (it == Tab.NIGHT) vm.pick(null)
            tab = it
        }) {
            fun root(title: String) = Top(title, fault = fault != null, onSettings = { open(SETTINGS) })
            fun page(title: String) = Top(title, back = true, onBack = ::back)
            // Each place keeps its own scroll while something is open on top of it.
            places.SaveableStateProvider(here ?: tab?.name ?: "") {
                when {
                    here == SETTINGS -> SettingsScreen(app, page(Brief.Nav.SETTINGS), usageAccess, batteryExempt, colours, onColours, onFocus = { open(FOCUS) }, onAdvanced = { open(ADVANCED) })
                    here == ADVANCED -> Page(page(Brief.Settings.ADVANCED)) { AdvancedScreen(app, usageAccess, batteryExempt) }
                    here == FOCUS -> Page(page(Brief.Settings.FOCUS)) { FocusScreen(app) }
                    here == PATTERNS -> PatternsScreen(app, state.today, page(Brief.Nav.PATTERNS))
                    here?.startsWith(FIX) == true -> {
                        val date = LocalDate.parse(here.removePrefix(FIX))
                        LaunchedEffect(date) {
                            vm.pick(date)
                            // A night that has lost its times since the widget was drawn leaves nothing to put right.
                            if (withTimeoutOrNull(PATIENCE_MS) { vm.state.first { it.night?.drawn?.date == date } } == null) back()
                        }
                        state.night?.takeIf { it.drawn.date == date }?.let { night ->
                            FixNight(
                                app, night,
                                onSave = { onset, wake, latency ->
                                    vm.save(night.drawn.date, onset, wake, night.drawn.offsetMinutes, latency)
                                    back()
                                },
                                onNoSleep = {
                                    vm.noSleep(night.drawn)
                                    back()
                                },
                                onCancel = ::back,
                            )
                        }
                    }
                    here != null -> LocalDate.parse(here.removePrefix(STORY)).let { StoryScreen(app, it, page(nightTitle(it, state.today))) }
                    // The sky is there at once; which page stands under it is not known yet.
                    tab == null -> NightContent(NightState(), root(""))
                    tab == Tab.NIGHT -> NightScreen(app, vm, state, root(nightTitle(state)), onFix = { night -> open(FIX + night) }, onStory = { open(STORY + it) })
                    tab == Tab.TONIGHT -> TonightScreen(app, state, root(Brief.Evening.ASK))
                    tab == Tab.MONTH -> MonthScreen(app, state.today, root(Brief.Nav.MONTH), onPick = {
                        vm.pick(it)
                        tab = Tab.NIGHT
                    }, onPatterns = { open(PATTERNS) })
                }
            }
        }
    }
}
