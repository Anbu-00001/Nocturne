package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.tone.Brief
import io.github.anbu00001.nocturne.tone.Tone
import io.github.anbu00001.nocturne.widget.WidgetKind

/** What the phone has to allow, step by step; each closes with a tick once it is done. */
@Composable
fun OnboardingScreen(usageAccess: Boolean, batteryExempt: Boolean, onContinue: () -> Unit) {
    val context = LocalContext.current
    val p = palette
    val scroll = rememberScrollState()
    StatusBarIcons(dark = false)
    Surface(Modifier.fillMaxSize()) {
        Box {
            Column(Modifier.verticalScroll(scroll)) {
                NightSky(null, 300.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 24.dp, lit = true) {
                    Text(Tone.APP_NAME, color = Color(p.onSky), style = MaterialTheme.typography.displaySmall.copy(fontSize = skyScaled(34f)))
                }
                Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(Tone.Onboarding.TITLE, Modifier.padding(horizontal = 4.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Color(p.ink))

                    Step(R.drawable.ic_phone, Tone.Onboarding.STEP_USAGE, usageAccess, Tone.Onboarding.USAGE_ACCESS_GRANTED) {
                        Body(Tone.Onboarding.USAGE_ACCESS_BODY)
                        MainButton(Tone.Onboarding.USAGE_ACCESS_BUTTON, Modifier.fillMaxWidth()) { SystemAccess.openUsageAccessSettings(context) }
                    }
                    Step(R.drawable.ic_charge, Tone.Onboarding.STEP_BATTERY, batteryExempt, Tone.Onboarding.BATTERY_GRANTED) {
                        Body(Tone.Onboarding.BATTERY_BODY)
                        QuietButton(Tone.Onboarding.BATTERY_BUTTON, Modifier.fillMaxWidth()) { SystemAccess.requestIgnoreBatteryOptimizations(context) }
                    }
                    Step(R.drawable.ic_settings, Tone.Onboarding.VENDOR_TITLE) {
                        Tone.Onboarding.VENDOR_STEPS.forEach { Body(it) }
                        QuietButton(Tone.Onboarding.OPEN_APP_INFO, Modifier.fillMaxWidth()) { SystemAccess.openAppInfo(context) }
                        TextButton(onClick = { SystemAccess.openUrl(context, Tone.Onboarding.VENDOR_LINK) }) { Text(Tone.Onboarding.VENDOR_LINK_LABEL, textAlign = TextAlign.Center) }
                    }
                    if (canAddWidget(context)) {
                        Step(R.drawable.ic_widget, Tone.Onboarding.STEP_WIDGET) {
                            Body(Tone.Onboarding.WIDGET_BODY)
                            QuietButton(Brief.Settings.PLACE, Modifier.fillMaxWidth()) { placeWidget(context, WidgetKind.NIGHT) }
                        }
                    }
                    MainButton(Tone.Onboarding.CONTINUE, Modifier.fillMaxWidth(), enabled = usageAccess, onClick = onContinue)
                    if (!usageAccess) {
                        Text(Tone.Onboarding.CONTINUE_NEEDS, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Color(p.soft), textAlign = TextAlign.Center)
                    }
                }
            }
            StatusStrip { scroll.value }
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Color(palette.soft))

/** One step on its lane. Once [done] only what was reached is left of it, with a tick. */
@Composable
private fun Step(icon: Int, title: String, done: Boolean = false, reached: String = "", content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Lane(padding = PaddingValues(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (done) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(p.accent)), contentAlignment = Alignment.Center) { Symbol(R.drawable.ic_check, size = 17.dp, tint = p.onAccent) }
            } else {
                Symbol(icon, size = 26.dp, tint = p.accent)
            }
            Text(if (done) reached else title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Color(p.ink))
        }
        if (!done) Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}
