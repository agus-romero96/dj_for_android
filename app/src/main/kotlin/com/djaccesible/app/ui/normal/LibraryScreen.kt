package com.djaccesible.app.ui.normal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.djaccesible.app.LibraryState
import com.djaccesible.app.R
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.Track

/**
 * Biblioteca: cada canción es UNA parada. Doble toque -> diálogo "Cargar en Deck A / B / Cancelar".
 * Atajo: acciones del lector "Cargar en Deck A/B" directamente sobre la canción.
 */
@Composable
fun LibraryScreen(
    library: LibraryState,
    phrases: AndroidFeedbackPhrases,
    onLoadTrack: (DeckId, Track) -> Unit,
    onRequestPermission: () -> Unit,
) {
    var selected by remember { mutableStateOf<Track?>(null) }

    when (library) {
        LibraryState.NeedsPermission -> Column(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.library_permission_needed))
            Button(onClick = onRequestPermission, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_grant_permission))
            }
        }
        LibraryState.Loading -> Text("…", modifier = Modifier.padding(top = 16.dp))
        is LibraryState.Loaded -> if (library.tracks.isEmpty()) {
            Text(stringResource(R.string.library_empty), modifier = Modifier.padding(top = 16.dp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "count") {
                    Text(
                        stringResource(R.string.library_count, library.tracks.size),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(library.tracks, key = { it.id }) { track ->
                    TrackRow(track, phrases, onOpen = { selected = track }, onLoadTrack = onLoadTrack)
                    HorizontalDivider()
                }
            }
        }
    }

    selected?.let { track ->
        LoadTrackDialog(
            track = track,
            onLoad = { deck ->
                selected = null
                onLoadTrack(deck, track)
            },
            onDismiss = { selected = null },
        )
    }
}

@Composable
private fun TrackRow(track: Track, phrases: AndroidFeedbackPhrases, onOpen: () -> Unit, onLoadTrack: (DeckId, Track) -> Unit) {
    val artist = track.artist ?: stringResource(R.string.unknown_artist)
    val loadA = stringResource(R.string.action_load_in_desc, track.title, "A")
    val loadB = stringResource(R.string.action_load_in_desc, track.title, "B")
    val duration = phrases.spokenDuration(track.durationMs)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(loadA) { onLoadTrack(DeckId.A, track); true },
                    CustomAccessibilityAction(loadB) { onLoadTrack(DeckId.B, track); true },
                )
            }
            .padding(vertical = 8.dp),
    ) {
        Text(track.title, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.track_row, artist, duration, track.format.name), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LoadTrackDialog(track: Track, onLoad: (DeckId) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.load_dialog_title, track.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onLoad(DeckId.A) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.action_load_deck, "A"))
                }
                Button(onClick = { onLoad(DeckId.B) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.action_load_deck, "B"))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
