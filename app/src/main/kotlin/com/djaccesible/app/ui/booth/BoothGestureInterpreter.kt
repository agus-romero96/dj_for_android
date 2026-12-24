package com.djaccesible.app.ui.booth

import com.djaccesible.core.domain.DjAction

/** Zonas del Modo Cabina (horizontal). */
enum class BoothZone { DECK_A, DECK_B, CROSSFADER }

/** Evento de puntero simplificado, sin tipos de Compose: así el intérprete se prueba en JVM. */
data class BoothPointer(
    val id: Long,
    val x: Float,
    val y: Float,
    val pressed: Boolean,
)

data class BoothTouchFrame(
    val zone: BoothZone,
    val timeMs: Long,
    val pointers: List<BoothPointer>,
    /** Tamaño de la zona en px, para convertir distancias en pasos. */
    val zoneWidthPx: Float,
    val zoneHeightPx: Float,
)

sealed interface BoothOutput {
    data class Action(val action: DjAction) : BoothOutput
    /** Salida segura: 3 dedos 2 s o triple toque con 2 dedos. */
    data object Exit : BoothOutput
}

/**
 * Traduce toques a [DjAction] según la skill del proyecto:
 * - Deck: toque = TogglePlay; mantener (> [HOLD_THRESHOLD_MS]) = CuePressed/CueReleased;
 *   deslizar vertical = AdjustVolume ±1 cada [VOLUME_STEP_FRACTION] de la altura;
 *   deslizar horizontal = SeekBy; doble toque con 2 dedos = AnnounceStatus(deck).
 * - Crossfader: deslizar horizontal = AdjustCrossfader; doble toque = CenterCrossfader.
 * - Global: 3 dedos 2 s o triple toque con 2 dedos = Exit.
 *
 * TODO(Hito 9): implementar la máquina de estados y sus tests en app/src/test.
 */
class BoothGestureInterpreter {

    @Suppress("UNUSED_PARAMETER")
    fun onFrame(frame: BoothTouchFrame): List<BoothOutput> = emptyList() // Esqueleto (Hito 9).

    fun reset() = Unit

    companion object {
        const val HOLD_THRESHOLD_MS = 300L
        const val DOUBLE_TAP_WINDOW_MS = 300L
        const val EXIT_HOLD_MS = 2_000L
        const val VOLUME_STEP_FRACTION = 0.01f
        const val TOUCH_SLOP_FRACTION = 0.03f
    }
}
