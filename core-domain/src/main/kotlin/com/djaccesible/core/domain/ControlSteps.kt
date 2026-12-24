package com.djaccesible.core.domain

/** Pasos de los controles. Todos los valores de mezcla son enteros en porcentaje 0..100. */
object ControlSteps {
    const val MIN_PERCENT = 0
    const val MAX_PERCENT = 100
    const val CENTER_PERCENT = 50

    const val FINE = 1
    const val COARSE = 10

    const val SEEK_FINE_MS = 1_000L
    const val SEEK_COARSE_MS = 10_000L

    /** Aviso crítico de fin de pista. */
    const val ENDING_SOON_MS = 30_000L

    const val DEFAULT_DECK_VOLUME = 80
}
