package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.tone.Brief

/** A title, the settings icon (with a dot when something needs the user), and the two places along the bottom. */
@Composable
fun Frame(
    title: String,
    root: Boolean = true,
    month: Boolean = false,
    fault: Boolean = false,
    onBack: () -> Unit = {},
    onSettings: () -> Unit = {},
    onNight: () -> Unit = {},
    onMonth: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Scaffold(
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(start = if (root) 24.dp else 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!root) IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), Brief.Nav.BACK, tint = muted) }
                Text(title, Modifier.weight(1f), color = muted, style = MaterialTheme.typography.titleMedium)
                if (root) {
                    IconButton(onClick = onSettings) {
                        BadgedBox(badge = { if (fault) Badge(Modifier.size(8.dp), containerColor = Attention) }) {
                            Icon(painterResource(R.drawable.ic_settings), Brief.Nav.SETTINGS, tint = muted)
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (root) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                        unselectedIconColor = muted,
                        unselectedTextColor = muted,
                    )
                    NavigationBarItem(!month, onNight, { Icon(painterResource(R.drawable.ic_night), null) }, label = { Text(Brief.Nav.NIGHT) }, colors = colors)
                    NavigationBarItem(month, onMonth, { Icon(painterResource(R.drawable.ic_month), null) }, label = { Text(Brief.Nav.MONTH) }, colors = colors)
                }
            }
        },
    ) { padding -> Box(Modifier.padding(padding)) { content() } }
}
