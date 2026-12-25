package com.djaccesible.core.audio

import android.app.Activity

/**
 * Pantalla vacía para tests instrumentados. Algunos fabricantes (visto en JDY-LX3) congelan los
 * procesos sin pantalla visible y los tests de una librería quedan colgados para siempre.
 * Con esta actividad abierta el proceso cuenta como app en primer plano.
 */
class HoldForegroundActivity : Activity()
