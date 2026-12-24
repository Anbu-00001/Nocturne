package io.github.anbu00001.nocturne.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.tone.Brief

/** The three places along the bottom: the night just gone, the evening now, and all of them. */
enum class Tab(val label: String, val icon: Int) {
    NIGHT(Brief.Nav.LAST_NIGHT, R.drawable.ic_moon),
    TONIGHT(Brief.Nav.TONIGHT, R.drawable.ic_lamp),
    MONTH(Brief.Nav.MONTH, R.drawable.ic_calendar),
}

/** What every screen's top row holds: its name, and the way to Settings (dotted when something needs the user) or back. */
data class Top(
    val title: String,
    val back: Boolean = false,
    val fault: Boolean = false,
    val onBack: () -> Unit = {},
    val onSettings: () -> Unit = {},
)

/**
 * [tabs]: this is one of the three places and not a page opened from one; [tab] is null until it is known which.
 * The top row belongs to the screen and not to this frame, because on two of the three it is written on the sky.
 */
@Composable
fun Frame(tab: Tab?, tabs: Boolean = tab != null, onTab: (Tab) -> Unit = {}, content: @Composable () -> Unit) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (tabs) Tabs(tab, onTab) },
    ) { padding -> Box(Modifier.padding(padding).then(if (tabs) Modifier else Modifier.navigationBarsPadding())) { content() } }
}

@Composable
private fun Tabs(tab: Tab?, onTab: (Tab) -> Unit) {
    val p = palette
    Row(
        Modifier.fillMaxWidth().background(Color(p.nav)).navigationBarsPadding().selectableGroup().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (place in Tab.entries) {
            val on = place == tab
            Column(
                Modifier.weight(1f).selectable(on, role = Role.Tab) { onTab(place) }.heightIn(min = 68.dp).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Box(
                    Modifier.clip(CircleShape).background(if (on) Color(p.tonal) else Color.Transparent).padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Icon(painterResource(place.icon), contentDescription = null, Modifier.size(22.dp), tint = Color(if (on) p.onTonal else p.soft))
                }
                Text(
                    place.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                    color = Color(if (on) p.ink else p.soft),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** A page without a sky of its own: the name on top and [content] under it. */
@Composable
fun Page(top: Top, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
    TopRow(top, onSky = false)
    content()
}

/** [onSky] when it is written over the sky, which is dark in every look. */
@Composable
fun TopRow(top: Top, onSky: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    val ink = if (onSky) p.onSky else p.ink
    StatusBarIcons(dark = p.light && !onSky)
    Row(
        modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(start = if (top.back) 4.dp else 24.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (top.back) SymbolButton(R.drawable.ic_back, Brief.Nav.BACK, ink, onClick = top.onBack)
        Text(top.title, Modifier.weight(1f).semantics { heading() }, color = Color(ink), style = MaterialTheme.typography.headlineSmall)
        if (!top.back) {
            val dot = (if (onSky) p.sun else p.attention).takeIf { top.fault }
            SymbolButton(R.drawable.ic_settings, Brief.Nav.SETTINGS, ink, dot = dot, state = Brief.Nav.NEEDS_YOU.takeIf { top.fault }, onClick = top.onSettings)
        }
    }
}

/**
 * Behind the phone's own clock and battery, which could not be read against a page scrolled up under them. Unseen while the
 * page stands at its top, where the sky or the page itself is behind them; whole once it has moved a little, [down] pixels.
 */
@Composable
fun BoxScope.StatusStrip(color: Int = palette.sky[0], down: () -> Int) = Box(
    Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
        .drawBehind { drawRect(Color(color), alpha = (down() / 24.dp.toPx()).coerceIn(0f, 1f)) },
)

/** How far a list has moved. */
fun LazyListState.down(): Int = if (firstVisibleItemIndex > 0) Int.MAX_VALUE else firstVisibleItemScrollOffset

/** The clock and battery are white over the sky and dark over a light page. */
@Composable
internal fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val lightBottom = palette.light
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = lightBottom
        }
    }
}
