package io.github.anbu00001.nocturne.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.draw.faded
import io.github.anbu00001.nocturne.tone.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The phone's text is set so large, [above] that many times its usual size, that words beside each other have to go under each other. */
@Composable
fun largeText(above: Float = 1.3f): Boolean = LocalDensity.current.fontScale > above

/** The one thing a screen most wants pressed. */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 52.dp), enabled = enabled, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** The other ways on, in the quiet shade. On a dark page that shade alone looks like a button switched off, so it has an edge there. */
@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = palette
    Button(
        onClick,
        modifier.heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(p.tonal), contentColor = Color(p.onTonal)),
        border = if (p.light) null else BorderStroke(1.5.dp, Color(faded(p.onTonal, 0.45f))),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

val CardShape = RoundedCornerShape(24.dp)

/** A quiet surface for what belongs together; tappable when it leads somewhere. */
@Composable
fun Lane(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, label: String? = null, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Color(palette.lane))
            .then(if (onClick != null) Modifier.clickable(onClickLabel = label, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Symbol(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Int = palette.ink, spoken: String? = null) =
    Icon(painterResource(icon), spoken, modifier.size(size), tint = Color(tint))

/**
 * A symbol to press, 48 dp wherever it stands: Material's own shrinks to 40 when what lies under it can be pressed as well.
 * A [dot] on it is seen and not heard, so [state] says the same to a screen reader.
 */
@Composable
fun SymbolButton(
    @DrawableRes icon: Int, spoken: String, tint: Int, modifier: Modifier = Modifier, size: Dp = 24.dp, dot: Int? = null, state: String? = null, onClick: () -> Unit,
) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { if (state != null) stateDescription = state },
        contentAlignment = Alignment.Center,
    ) {
        BadgedBox(badge = { if (dot != null) Badge(Modifier.size(9.dp), containerColor = Color(dot)) }) { Symbol(icon, size = size, tint = tint, spoken = spoken) }
    }
}

/** The app's own icon, the way the launcher shows it; four small squares while it loads, and for an app that is gone. */
@Composable
fun AppSymbol(packageName: String, size: Dp, spoken: String?, modifier: Modifier = Modifier, tint: Int = palette.ink) = key(packageName) {
    val labels = LocalAppLabels.current
    val icon by produceState<ImageBitmap?>(labels?.known(packageName), packageName) {
        if (value == null) value = withContext(Dispatchers.IO) { labels?.icon(packageName) }
    }
    val loaded = icon
    if (loaded == null) {
        Symbol(R.drawable.ic_app, modifier, size, tint, spoken)
    } else {
        Icon(remember(loaded) { androidx.compose.ui.graphics.painter.BitmapPainter(loaded) }, spoken, modifier.size(size), tint = Color.Unspecified)
    }
}

/** One of several answers. The chosen one has a tick too, because its shade alone is easily missed. */
@Composable
fun Choice(text: String, on: Boolean, onClick: () -> Unit) = FilterChip(
    selected = on, onClick = onClick, label = { Text(text) }, leadingIcon = if (on) ({ Symbol(R.drawable.ic_check, size = 18.dp, tint = palette.onTonal) }) else null,
)

/** A row that leads somewhere or holds a switch: symbol, name, and what it is set to. */
@Composable
fun ListRow(@DrawableRes icon: Int?, title: String, modifier: Modifier = Modifier, value: String? = null, end: @Composable () -> Unit = {}) {
    val p = palette
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (icon != null) Symbol(icon, tint = p.accent)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Color(p.ink))
            if (value != null) Text(value, style = MaterialTheme.typography.bodySmall, color = Color(p.soft))
        }
        Box { end() }
    }
}

/** A row that opens what it names below it, and says which of the two it is. */
@Composable
fun Opens(@DrawableRes icon: Int, title: String, open: Boolean, onClick: () -> Unit) {
    Lane(Modifier.padding(horizontal = 20.dp, vertical = 5.dp).semantics { stateDescription = Tone.opened(open) }, onClick = onClick, padding = PaddingValues(0.dp)) {
        ListRow(icon, title) { Symbol(R.drawable.ic_forward, Modifier.rotate(if (open) 270f else 90f), size = 18.dp, tint = palette.soft) }
    }
}

/** Points on to another screen. */
@Composable
fun Onward(tint: Int = palette.soft) = Symbol(R.drawable.ic_forward, size = 18.dp, tint = tint)
