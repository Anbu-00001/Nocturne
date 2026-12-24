package io.github.anbu00001.nocturne.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.anbu00001.nocturne.R
import io.github.anbu00001.nocturne.tone.Tone

/** A section's title, perhaps with its one figure; what it rests on, its limits and sources, is one tap away and never in the way. */
@Composable
fun SectionTitle(title: String, about: String? = null, value: String? = null) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        val figure = @Composable { if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val under = largeText()
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (under) figure()
        }
        if (!under) figure()
        if (about != null) {
            SymbolButton(R.drawable.ic_info, Tone.Details.about(title), palette.soft, size = 20.dp) { open = true }
        }
    }
    if (open && about != null) InfoDialog(title, about) { open = false }
}

@Composable
fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(Tone.Details.CLOSE) } },
    )
}
