package com.djaccesible.app.ui.normal

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.djaccesible.app.LibraryState
import com.djaccesible.app.R
import com.djaccesible.app.UiState
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.app.ui.components.AccessibleStepControl
import com.djaccesible.app.ui.components.StepExtraAction
import com.djaccesible.core.domain.ControlSteps
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DeckState
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.LoadStatus
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.Track

/**
 * Vista Normal: 100% usable con lector de pantalla activo. Orden: Deck A, Mezclador, Deck B, Biblioteca.
 * Sin lógica: solo lee [mixer] y emite [DjAction].
 */
@Composable
fun NormalScreen(
    mixer: MixerState,
    ui: UiState,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    onRequestPermission: () -> Unit,
    onEnterBooth: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        // Fuera de la lista a propósito: un item de LazyColumn que sale de pantalla deja de existir
        // y su live region ya no se anuncia (fallo visto en dispositivo con TalkBack).
        AlertRegion(ui.alert)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "deckA") { DeckPanel(mixer.deckA, phrases, onAction) }
            item(key = "mixer") { MixerPanel(mixer, phrases, onAction, onEnterBooth) }
            item(key = "deckB") { DeckPanel(mixer.deckB, phrases, onAction) }
            item(key = "libraryTitle") { SectionHeading(stringResource(R.string.library_title)) }
            when (val lib = ui.library) {
                LibraryState.NeedsPermission -> item(key = "perm") {
                    Column {
                        Text(stringResource(R.string.library_permission_needed))
                        Button(onClick = onRequestPermission, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.action_grant_permission))
                        }
                    }
                }
                LibraryState.Loading -> item(key = "loading") { Text("…") }
                is LibraryState.Loaded -> {
                    if (lib.tracks.isEmpty()) {
                        item(key = "empty") { Text(stringResource(R.string.library_empty)) }
                    } else {
                        item(key = "count") { Text(stringResource(R.string.library_count, lib.tracks.size)) }
                        items(lib.tracks, key = { it.id }) { track -> TrackRow(track, onAction) }
                    }
                }
            }
        }
      }
    }
}

/**
 * Avisos importantes (pista cargada, error, quedan 30 s). Live region educada: lo dice el lector.
 * Siempre compuesta (fija sobre la lista). Sin aviso no ocupa sitio ni recibe foco.
 */
@Composable
private fun AlertRegion(alert: String?) {
    if (alert.isNullOrEmpty()) return
    Text(
        text = alert,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(top = 16.dp).semantics { heading() },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeckPanel(deck: DeckState, phrases: AndroidFeedbackPhrases, onAction: (DjAction) -> Unit) {
    val id = deck.deckId
    val name = id.name
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeading(stringResource(R.string.deck_title, name))

        // Información de la pista: un solo nodo para el lector. La posición NO es live region.
        val info = when (val status = deck.loadStatus) {
            LoadStatus.Empty -> stringResource(R.string.deck_empty)
            LoadStatus.Loading -> stringResource(R.string.deck_loading, deck.track?.title.orEmpty())
            is LoadStatus.Failed -> stringResource(R.string.deck_load_failed, status.reason)
            LoadStatus.Ready -> stringResource(
                R.string.deck_track_info,
                deck.track?.title.orEmpty(),
                deck.track?.artist ?: stringResource(R.string.unknown_artist),
                phrases.spokenDuration(deck.positionMs),
                phrases.spokenDuration(deck.remainingMs),
            )
        }
        Text(
            text = info,
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val playLabel = stringResource(if (deck.isPlaying) R.string.action_pause else R.string.action_play, name)
            val playState = phrases.playStateText(deck)
            Button(
                onClick = { onAction(DjAction.TogglePlay(id)) },
                modifier = Modifier.heightIn(min = 56.dp).semantics { stateDescription = playState },
            ) { Text(playLabel) }

            CueButton(id, onAction)

            OutlinedButton(
                onClick = {
                    onAction(if (deck.isCuePreviewing) DjAction.CueReleased(id) else DjAction.CuePressed(id))
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(
                        if (deck.isCuePreviewing) R.string.action_cue_preview_stop else R.string.action_cue_preview_start,
                        name,
                    ),
                )
            }
            OutlinedButton(onClick = { onAction(DjAction.ReturnToCue(id)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_return_to_cue, name))
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SeekButton(R.string.action_seek_back_coarse) { onAction(DjAction.SeekBy(id, -ControlSteps.SEEK_COARSE_MS)) }
            SeekButton(R.string.action_seek_back_fine) { onAction(DjAction.SeekBy(id, -ControlSteps.SEEK_FINE_MS)) }
            SeekButton(R.string.action_seek_fwd_fine) { onAction(DjAction.SeekBy(id, ControlSteps.SEEK_FINE_MS)) }
            SeekButton(R.string.action_seek_fwd_coarse) { onAction(DjAction.SeekBy(id, ControlSteps.SEEK_COARSE_MS)) }
        }

        AccessibleStepControl(
            label = stringResource(R.string.volume_label, name),
            valuePercent = deck.volumePercent,
            valueText = stringResource(R.string.percent_value, deck.volumePercent),
            onAdjust = { onAction(DjAction.AdjustVolume(id, it)) },
        )

        val pflLabel = stringResource(R.string.pfl_label, name)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = deck.pflEnabled,
                    role = Role.Switch,
                    onValueChange = { onAction(DjAction.SetPfl(id, it)) },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(pflLabel)
            Switch(checked = deck.pflEnabled, onCheckedChange = null)
        }
        HorizontalDivider()
    }
}

/**
 * Cue estilo CDJ: con el dedo, pulsar = CuePressed y soltar = CueReleased.
 * Con lector (doble toque = ACTION_CLICK): pulsar y soltar seguidos, es decir, "fijar punto cue".
 */
@Composable
private fun CueButton(id: DeckId, onAction: (DjAction) -> Unit) {
    val label = stringResource(R.string.action_cue, id.name)
    val hint = stringResource(R.string.action_cue_hint)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
        modifier = Modifier
            .heightIn(min = 56.dp)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick(label = hint) {
                    onAction(DjAction.CuePressed(id))
                    onAction(DjAction.CueReleased(id))
                    true
                }
            }
            .pointerInput(id) {
                detectTapGestures(onPress = {
                    onAction(DjAction.CuePressed(id))
                    tryAwaitRelease()
                    onAction(DjAction.CueReleased(id))
                })
            },
    ) {
        Box(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
            Text(label)
        }
    }
}

@Composable
private fun SeekButton(labelRes: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(labelRes))
    }
}

@Composable
private fun MixerPanel(
    mixer: MixerState,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    onEnterBooth: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeading(stringResource(R.string.mixer_title))
        AccessibleStepControl(
            label = stringResource(R.string.crossfader_label),
            valuePercent = mixer.crossfaderPercent,
            valueText = phrases.crossfaderText(mixer.crossfaderPercent),
            onAdjust = { onAction(DjAction.AdjustCrossfader(it)) },
            extraActions = listOf(
                StepExtraAction(stringResource(R.string.action_center_crossfader)) { onAction(DjAction.CenterCrossfader) },
                StepExtraAction(stringResource(R.string.action_full_a)) { onAction(DjAction.SetCrossfader(0)) },
                StepExtraAction(stringResource(R.string.action_full_b)) { onAction(DjAction.SetCrossfader(100)) },
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onAction(DjAction.AnnounceStatus()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_announce_status))
            }
            OutlinedButton(onClick = onEnterBooth, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_enter_booth))
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun TrackRow(track: Track, onAction: (DjAction) -> Unit) {
    val loadA = stringResource(R.string.action_load_in_desc, track.title, "A")
    val loadB = stringResource(R.string.action_load_in_desc, track.title, "B")
    val artist = track.artist ?: stringResource(R.string.unknown_artist)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 8.dp),
    ) {
        // Título + artista como un nodo, con acciones personalizadas (además de los botones visibles).
        Text(
            text = "${track.title}, $artist",
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(loadA) { onAction(DjAction.LoadTrack(DeckId.A, track)); true },
                    CustomAccessibilityAction(loadB) { onAction(DjAction.LoadTrack(DeckId.B, track)); true },
                )
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onAction(DjAction.LoadTrack(DeckId.A, track)) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = loadA },
            ) { Text(stringResource(R.string.action_load_in, "A")) }
            OutlinedButton(
                onClick = { onAction(DjAction.LoadTrack(DeckId.B, track)) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = loadB },
            ) { Text(stringResource(R.string.action_load_in, "B")) }
        }
    }
}
