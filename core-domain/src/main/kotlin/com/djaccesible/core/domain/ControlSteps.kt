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

    /**
     * Siguiente múltiplo de [COARSE] en la dirección indicada (+1 sube, -1 baja), limitado a 0..100.
     * Con el gesto de ajuste del lector, el crossfader en 45 sube a 50 (cae exacto en el centro)
     * y no a 55. Si ya está en el tope, devuelve el mismo valor.
     */
    fun snapToCoarse(current: Int, direction: Int): Int {
        val target = when {
            direction > 0 -> (current / COARSE + 1) * COARSE
            direction < 0 -> ((current + COARSE - 1) / COARSE - 1) * COARSE
            else -> current
        }
        return target.coerceIn(MIN_PERCENT, MAX_PERCENT)
    }
}
