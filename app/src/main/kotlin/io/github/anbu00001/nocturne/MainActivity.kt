package io.github.anbu00001.nocturne

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.anbu00001.nocturne.collector.LightService
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.ui.AdvancedScreen
import io.github.anbu00001.nocturne.ui.DetailsScreen
import io.github.anbu00001.nocturne.ui.FocusScreen
import io.github.anbu00001.nocturne.ui.Frame
import io.github.anbu00001.nocturne.ui.MonthScreen
import io.github.anbu00001.nocturne.ui.NightDetailsScreen
import io.github.anbu00001.nocturne.ui.NightScreen
import io.github.anbu00001.nocturne.ui.NightViewModel
import io.github.anbu00001.nocturne.ui.NocturneTheme
import io.github.anbu00001.nocturne.ui.OnboardingScreen
import io.github.anbu00001.nocturne.ui.SettingsScreen
import io.github.anbu00001.nocturne.ui.SystemAccess
import io.github.anbu00001.nocturne.ui.nightTitle
import io.github.anbu00001.nocturne.ui.rememberFault
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NocturneApp
        // The widget opens a fresh task, so these are read once here and there is no onNewIntent to handle.
        val showLastNight = intent?.getBooleanExtra(EXTRA_SHOW_LAST_NIGHT, false) == true
        val enterTimes = intent?.getBooleanExtra(EXTRA_ENTER_TIMES, false) == true
        setContent {
            NocturneRoot(app, pickNight = showLastNight, fixAtOnce = enterTimes)
        }
    }

    companion object {
        /** From the widget: open on the latest night even in the evening; with [EXTRA_ENTER_TIMES], ready for fixing. */
        const val EXTRA_SHOW_LAST_NIGHT = "showLastNight"
        const val EXTRA_ENTER_TIMES = "enterTimes"
    }
}

private const val KEY_ONBOARDED = "onboarded"

@Composable
private fun NocturneRoot(app: NocturneApp, pickNight: Boolean, fixAtOnce: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(NocturneApp.PREFS, Context.MODE_PRIVATE) }
    var usageAccess by remember { mutableStateOf(SystemAccess.hasUsageAccess(context)) }
    var batteryExempt by remember { mutableStateOf(SystemAccess.isIgnoringBatteryOptimizations(context)) }
    var onboarded by remember { mutableStateOf(prefs.getBoolean(KEY_ONBOARDED, false)) }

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
        NocturneTheme {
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
        Main(app, usageAccess, batteryExempt, pickNight, fixAtOnce)
    }
}

/** Where the app is: Night and Month are the two places, everything else is opened from one of them and goes back to it. */
private const val NIGHT = "night"
private const val MONTH = "month"
private const val SETTINGS = "settings"
private const val ADVANCED = "advanced"
private const val FOCUS = "focus"
private const val DETAILS = "details"

/** Followed by the night's date. */
private const val NIGHT_DETAILS = "night:"

@Composable
private fun Main(app: NocturneApp, usageAccess: Boolean, batteryExempt: Boolean, pickNight: Boolean, fixAtOnce: Boolean) {
    val vm = viewModel { NightViewModel(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    var path by rememberSaveable { mutableStateOf(listOf(NIGHT)) }
    // From the widget in the evening: the night it showed, not the evening's question.
    var pending by rememberSaveable { mutableStateOf(pickNight) }
    LaunchedEffect(pending, state.loaded) {
        if (pending && state.loaded) {
            if (state.evening) state.night?.let { vm.pick(it.ribbon.date) }
            pending = false
        }
    }
    val here = path.last()
    val fault = rememberFault(app, usageAccess, batteryExempt, here)
    fun open(place: String) { path = path + place }
    BackHandler(enabled = path.size > 1) { path = path.dropLast(1) }

    NocturneTheme(evening = state.windowOpen) {
        Frame(
            title = when {
                here == NIGHT && state.evening -> Brief.Night.TONIGHT
                here == NIGHT -> state.night?.let { nightTitle(it.ribbon.date, state.today) }.orEmpty()
                here == MONTH -> Brief.Nav.MONTH
                here == SETTINGS -> Brief.Nav.SETTINGS
                here == ADVANCED -> Brief.Settings.ADVANCED
                here == FOCUS -> Brief.Settings.FOCUS
                here.startsWith(NIGHT_DETAILS) -> nightTitle(LocalDate.parse(here.removePrefix(NIGHT_DETAILS)), state.today)
                else -> Brief.Nav.DETAILS
            },
            root = path.size == 1,
            month = here == MONTH,
            fault = fault != null,
            onBack = { path = path.dropLast(1) },
            onSettings = { open(SETTINGS) },
            onNight = {
                path = listOf(NIGHT)
                vm.pick(null)
            },
            onMonth = { path = listOf(MONTH) },
        ) {
            when {
                here == NIGHT -> NightScreen(app, fixAtOnce) { open(NIGHT_DETAILS + it) }
                here == MONTH -> MonthScreen(app, onPick = {
                    vm.pick(it)
                    path = listOf(NIGHT)
                }, onDetails = { open(DETAILS) })
                here == SETTINGS -> SettingsScreen(app, usageAccess, batteryExempt, onFocus = { open(FOCUS) }, onAdvanced = { open(ADVANCED) })
                here == ADVANCED -> AdvancedScreen(app, usageAccess, batteryExempt)
                here == FOCUS -> FocusScreen(app)
                here.startsWith(NIGHT_DETAILS) -> NightDetailsScreen(app, here.removePrefix(NIGHT_DETAILS))
                else -> DetailsScreen(app)
            }
        }
    }
}
