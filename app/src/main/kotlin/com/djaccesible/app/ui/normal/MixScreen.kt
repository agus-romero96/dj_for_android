package com.djaccesible.app.ui.normal

import com.djaccesible.app.FeedbackSettings
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.djaccesible.app.R
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.app.ui.components.AccessibleStepControl
import com.djaccesible.app.ui.components.ActionButtons
import com.djaccesible.app.ui.components.AdjustableControl
import com.djaccesible.app.ui.components.StepExtraAction
import com.djaccesible.app.ui.components.percentStepActions
import com.djaccesible.core.audio.AudioApi
import com.djaccesible.core.audio.EngineInfo
import com.djaccesible.core.domain.ControlSteps
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DeckState
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.LoadStatus
import com.djaccesible.core.domain.MixerState

/**
 * Pantalla Mezcla. Paradas de foco (deck con pista):
 * Deck A (7): encabezado con info, Play, Cue, Volumen, Posición, Preescucha, Más opciones.
 * Mezclador (2): Crossfader (encabezado), Más opciones.  Deck B (7).
 * Todo lo que va en acciones del lector también está como botón en "Más opciones".
 * Column con scroll (no LazyColumn): todos los nodos existen siempre.
 */
/** Ajustes de feedback que viven en "Más opciones del mezclador". */
class FeedbackOptions(
    val settings: FeedbackSettings,
    val onVibrationChange: (Boolean) -> Unit,
    val onVoiceChange: (Boolean) -> Unit,
    val onTestVibration: () -> Unit,
)

@Composable
fun MixScreen(
    mixer: MixerState,
    engineInfo: EngineInfo?,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    feedbackOptions: FeedbackOptions,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DeckPanel(mixer.deckA, phrases, onAction)
        MixerPanel(mixer, engineInfo, phrases, onAction, feedbackOptions)
        DeckPanel(mixer.deckB, phrases, onAction)
    }
}

@Composable
private fun DeckPanel(deck: DeckState, phrases: AndroidFeedbackPhrases, onAction: (DjAction) -> Unit) {
    val id = deck.deckId
    val name = id.name
    var expanded by rememberSaveable(id) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        // 1. Encabezado + info en un solo nodo (navegable por encabezados).
        val summary = when (val status = deck.loadStatus) {
            LoadStatus.Empty -> stringResource(R.string.deck_empty)
            LoadStatus.Loading -> stringResource(R.string.deck_loading, deck.track?.title.orEmpty())
            is LoadStatus.Failed -> stringResource(R.string.deck_load_failed, status.reason)
            LoadStatus.Ready -> stringResource(
                R.string.deck_track_summary,
                deck.track?.title.orEmpty(),
                deck.track?.artist ?: stringResource(R.string.unknown_artist),
                phrases.spokenDuration(deck.remainingMs),
            )
        }
        val headingText = stringResource(R.string.deck_heading, name, summary)
        Column(modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = headingText; heading() }) {
            Text(stringResource(R.string.deck_title, name), style = MaterialTheme.typography.headlineSmall)
            Text(summary, style = MaterialTheme.typography.bodyMedium)
        }

        // 2 y 3. Play/Pausa y Cue.
        // Mitad y mitad: con fuente grande el texto pasa a otra línea por palabras, nunca a mitad.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 4.dp),
        ) {
            val playLabel = stringResource(if (deck.isPlaying) R.string.action_pause else R.string.action_play, name)
            val playState = phrases.playStateText(deck)
            Button(
                onClick = { onAction(DjAction.TogglePlay(id)) },
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp).semantics { stateDescription = playState },
            ) { Text(playLabel, textAlign = TextAlign.Center) }
            CueButton(id, onAction, Modifier.weight(1f).fillMaxHeight())
        }

        // 4. Volumen (gesto de ajuste: de 10 en 10; acciones: ±1, ±10).
        val volumeLabel = stringResource(R.string.volume_label, name)
        AccessibleStepControl(
            label = volumeLabel,
            valuePercent = deck.volumePercent,
            valueText = stringResource(R.string.percent_value, deck.volumePercent),
            onAdjust = { onAction(DjAction.AdjustVolume(id, it)) },
        )

        // 5. Posición (solo con pista lista): gesto = ±10 s; acciones: ±1 s, ±10 s, inicio.
        val seekActions = seekActions(id, onAction)
        if (deck.isReady) {
            AdjustableControl(
                label = stringResource(R.string.position_label, name),
                valueText = stringResource(
                    R.string.position_value,
                    phrases.spokenDuration(deck.positionMs),
                    phrases.spokenDuration(deck.remainingMs),
                ),
                fraction = if (deck.durationMs > 0) deck.positionMs.toFloat() / deck.durationMs else 0f,
                steps = POSITION_STEPS,
                onStep = { dir -> onAction(DjAction.SeekBy(id, dir * ControlSteps.SEEK_COARSE_MS)) },
                onSetFraction = { f -> onAction(DjAction.SeekTo(id, (f * deck.durationMs).toLong())) },
                actions = seekActions,
            )
        }

        // 6. Preescucha (PFL): visible siempre, se usa mucho al mezclar.
        SwitchRow(
            label = stringResource(R.string.pfl_label, name),
            checked = deck.pflEnabled,
            onCheckedChange = { onAction(DjAction.SetPfl(id, it)) },
        )

        // 7. Más opciones (botones visibles equivalentes a las acciones del lector).
        MoreOptionsButton(stringResource(R.string.more_options_deck, name), expanded) { expanded = !expanded }
        if (expanded) {
            val previewLabel = stringResource(
                if (deck.isCuePreviewing) R.string.action_cue_preview_stop else R.string.action_cue_preview_start,
                name,
            )
            val returnLabel = stringResource(R.string.action_return_to_cue, name)
            ActionButtons(
                listOf(
                    StepExtraAction(previewLabel) {
                        onAction(if (deck.isCuePreviewing) DjAction.CueReleased(id) else DjAction.CuePressed(id))
                    },
                    StepExtraAction(returnLabel) { onAction(DjAction.ReturnToCue(id)) },
                ) + seekActions + percentStepActions(volumeLabel) { onAction(DjAction.AdjustVolume(id, it)) },
            )
        }
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun seekActions(id: DeckId, onAction: (DjAction) -> Unit): List<StepExtraAction> = listOf(
    StepExtraAction(stringResource(R.string.action_seek_back_coarse)) {
        onAction(DjAction.SeekBy(id, -ControlSteps.SEEK_COARSE_MS))
    },
    StepExtraAction(stringResource(R.string.action_seek_fwd_coarse)) {
        onAction(DjAction.SeekBy(id, ControlSteps.SEEK_COARSE_MS))
    },
    StepExtraAction(stringResource(R.string.action_seek_back_fine)) {
        onAction(DjAction.SeekBy(id, -ControlSteps.SEEK_FINE_MS))
    },
    StepExtraAction(stringResource(R.string.action_seek_fwd_fine)) {
        onAction(DjAction.SeekBy(id, ControlSteps.SEEK_FINE_MS))
    },
    StepExtraAction(stringResource(R.string.action_seek_start)) { onAction(DjAction.SeekTo(id, 0L)) },
)

/**
 * Cue estilo CDJ: con el dedo, pulsar = CuePressed y soltar = CueReleased.
 * Con lector (doble toque = ACTION_CLICK): pulsar y soltar seguidos, es decir, "fijar punto cue".
 */
@Composable
private fun CueButton(id: DeckId, onAction: (DjAction) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.action_cue, id.name)
    val hint = stringResource(R.string.action_cue_hint)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
        modifier = modifier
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
        Box(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MixerPanel(
    mixer: MixerState,
    engineInfo: EngineInfo?,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    feedbackOptions: FeedbackOptions,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.crossfader_label)
    val adjust: (Int) -> Unit = { onAction(DjAction.AdjustCrossfader(it)) }
    val extras = listOf(
        StepExtraAction(stringResource(R.string.action_center_crossfader)) { onAction(DjAction.CenterCrossfader) },
        StepExtraAction(stringResource(R.string.action_full_a)) { onAction(DjAction.SetCrossfader(0)) },
        StepExtraAction(stringResource(R.string.action_full_b)) { onAction(DjAction.SetCrossfader(100)) },
    )
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        // 1. Crossfader: es también el encabezado de la sección (una parada menos).
        AccessibleStepControl(
            label = label,
            valuePercent = mixer.crossfaderPercent,
            valueText = phrases.crossfaderText(mixer.crossfaderPercent),
            onAdjust = adjust,
            extraActions = extras,
            isHeading = true,
        )
        // 2. Más opciones.
        MoreOptionsButton(stringResource(R.string.more_options_mixer), expanded) { expanded = !expanded }
        if (expanded) {
            val announce = StepExtraAction(stringResource(R.string.action_announce_status)) {
                onAction(DjAction.AnnounceStatus())
            }
            ActionButtons(listOf(announce))
            // Feedback: vibración (con prueba de patrones) y voz propia de la app.
            SwitchRow(
                label = stringResource(R.string.setting_vibration),
                checked = feedbackOptions.settings.vibration,
                onCheckedChange = feedbackOptions.onVibrationChange,
            )
            ActionButtons(listOf(StepExtraAction(stringResource(R.string.action_test_vibration), feedbackOptions.onTestVibration)))
            SwitchRow(
                label = stringResource(R.string.setting_voice),
                checked = feedbackOptions.settings.voice,
                onCheckedChange = feedbackOptions.onVoiceChange,
            )
            // Prueba de sonido: tono en el Master + estado del motor.
            SwitchRow(
                label = stringResource(R.string.test_tone_label),
                checked = mixer.testToneEnabled,
                onCheckedChange = { onAction(DjAction.SetTestTone(it)) },
            )
            Text(engineInfoText(engineInfo), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            ActionButtons(extras + percentStepActions(label, adjust))
        }
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun engineInfoText(info: EngineInfo?): String {
    if (info == null) return stringResource(R.string.engine_info_unavailable)
    val baseMode = stringResource(
        when {
            info.lowLatency && info.exclusive -> R.string.engine_mode_exclusive_low
            info.lowLatency -> R.string.engine_mode_shared_low
            else -> R.string.engine_mode_normal
        },
    )
    val mode = if (info.fallbackLevel > 0) stringResource(R.string.engine_mode_fallback, baseMode) else baseMode
    val api = when (info.api) {
        AudioApi.AAUDIO -> "AAudio"
        AudioApi.OPENSL_ES -> "OpenSL ES"
        AudioApi.UNKNOWN -> stringResource(R.string.unknown_value)
    }
    val latency = info.latencyMs?.let { stringResource(R.string.latency_ms, it.roundToInt()) }
        ?: stringResource(R.string.unknown_value)
    val xRuns = info.xRuns?.toString() ?: stringResource(R.string.unknown_count)
    return stringResource(
        R.string.engine_info, api, mode, info.sampleRate, latency,
        info.bufferFrames, info.bufferCapacityFrames, info.framesPerBurst, xRuns, info.restarts,
    )
}

/** Fila con interruptor: una sola parada (toggleable fusiona texto y Switch). */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Botón que despliega/pliega; el estado se dice con stateDescription (lo leen todos los lectores). */
@Composable
private fun MoreOptionsButton(label: String, expanded: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    OutlinedButton(
        onClick = onToggle,
        modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = state },
    ) { Text(label) }
}

/** 20 pasos: el gesto de ajuste se recibe como ±5% y se traduce a ±10 s. */
private const val POSITION_STEPS = 19
