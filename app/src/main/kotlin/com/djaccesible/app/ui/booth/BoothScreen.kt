package com.djaccesible.app.ui.booth

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.djaccesible.app.R
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.MixerState

/**
 * Modo Cabina: horizontal, pantalla encendida, 3 zonas grandes con gestos directos.
 * Pensado para usarse con el lector PAUSADO; si sigue activo, se muestra el botón Salir
 * y cada zona ofrece acciones personalizadas para no dejar a nadie atrapado.
 */
@Composable
fun BoothScreen(
    mixer: MixerState,
    screenReaderActive: Boolean,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    onExit: () -> Unit,
) {
    LandscapeAndKeepScreenOn()
    BackHandler(onBack = onExit)

    val interpreter = remember { BoothGestureInterpreter() }
    val dispatchOutputs: (List<BoothOutput>) -> Unit = { outputs ->
        outputs.forEach {
            when (it) {
                is BoothOutput.Action -> onAction(it.action)
                BoothOutput.Exit -> onExit()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        if (screenReaderActive) {
            Text(
                text = stringResource(R.string.booth_reader_warning),
                modifier = Modifier.fillMaxWidth().padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            Button(
                onClick = onExit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 8.dp),
            ) { Text(stringResource(R.string.action_exit_booth), style = MaterialTheme.typography.titleLarge) }
        }
        Row(modifier = Modifier.fillMaxWidth().weight(0.75f)) {
            DeckZone(DeckId.A, mixer, phrases, onAction, interpreter, dispatchOutputs, Modifier.weight(1f))
            DeckZone(DeckId.B, mixer, phrases, onAction, interpreter, dispatchOutputs, Modifier.weight(1f))
        }
        CrossfaderZone(mixer, phrases, onAction, interpreter, dispatchOutputs, Modifier.fillMaxWidth().weight(0.25f))
    }
}

@Composable
private fun DeckZone(
    deck: DeckId,
    mixer: MixerState,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    interpreter: BoothGestureInterpreter,
    dispatchOutputs: (List<BoothOutput>) -> Unit,
    modifier: Modifier,
) {
    val state = mixer.deck(deck)
    val description = stringResource(R.string.booth_zone_deck, deck.name, phrases.deckStatus(state))
    val zone = if (deck == DeckId.A) BoothZone.DECK_A else BoothZone.DECK_B
    val playLabel = stringResource(if (state.isPlaying) R.string.action_pause else R.string.action_play, deck.name)
    val announce = stringResource(R.string.action_announce_status)
    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(4.dp)
            .border(2.dp, MaterialTheme.colorScheme.primary)
            .semantics {
                contentDescription = description
                customActions = listOf(
                    CustomAccessibilityAction(playLabel) { onAction(DjAction.TogglePlay(deck)); true },
                    CustomAccessibilityAction(announce) { onAction(DjAction.AnnounceStatus(deck)); true },
                )
            }
            .boothTouch(zone, interpreter, dispatchOutputs),
        contentAlignment = Alignment.Center,
    ) {
        Text(deck.name, style = MaterialTheme.typography.displayLarge)
    }
}

@Composable
private fun CrossfaderZone(
    mixer: MixerState,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    interpreter: BoothGestureInterpreter,
    dispatchOutputs: (List<BoothOutput>) -> Unit,
    modifier: Modifier,
) {
    val description = stringResource(R.string.booth_zone_crossfader, phrases.crossfaderText(mixer.crossfaderPercent))
    val center = stringResource(R.string.action_center_crossfader)
    Box(
        modifier = modifier
            .padding(4.dp)
            .border(2.dp, MaterialTheme.colorScheme.secondary)
            .semantics {
                contentDescription = description
                customActions = listOf(CustomAccessibilityAction(center) { onAction(DjAction.CenterCrossfader); true })
            }
            .boothTouch(BoothZone.CROSSFADER, interpreter, dispatchOutputs),
        contentAlignment = Alignment.Center,
    ) {
        Text("A  ◀  ${mixer.crossfaderPercent}  ▶  B", style = MaterialTheme.typography.headlineMedium)
    }
}

/** Reenvía los punteros crudos al intérprete (Kotlin puro). */
private fun Modifier.boothTouch(
    zone: BoothZone,
    interpreter: BoothGestureInterpreter,
    dispatchOutputs: (List<BoothOutput>) -> Unit,
): Modifier = pointerInput(zone) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val frame = BoothTouchFrame(
                zone = zone,
                timeMs = event.changes.firstOrNull()?.uptimeMillis ?: 0L,
                pointers = event.changes.map { BoothPointer(it.id.value, it.position.x, it.position.y, it.pressed) },
                zoneWidthPx = size.width.toFloat(),
                zoneHeightPx = size.height.toFloat(),
            )
            dispatchOutputs(interpreter.onFrame(frame))
            event.changes.forEach { it.consume() }
        }
    }
}

@Composable
private fun LandscapeAndKeepScreenOn() {
    val activity = LocalContext.current as? Activity
    val view = LocalView.current
    DisposableEffect(activity, view) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            if (previous != null) activity?.requestedOrientation = previous
        }
    }
}
