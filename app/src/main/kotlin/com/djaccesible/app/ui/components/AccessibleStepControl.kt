package com.djaccesible.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.djaccesible.app.R
import com.djaccesible.core.domain.ControlSteps
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Acción con nombre: aparece como acción de accesibilidad y, en "Más opciones", como botón visible. */
data class StepExtraAction(val label: String, val onInvoke: () -> Unit)

/**
 * Nodo ajustable genérico: UNA sola parada para el lector.
 * - Gesto de ajuste del lector / teclas de volumen -> [onStep] con dirección +1 o -1.
 * - Un lector que fija un valor exacto (ACTION_SET_PROGRESS lejano) -> [onSetFraction].
 * - [actions] van al menú de acciones del lector.
 *
 * Compose traduce el gesto de ajuste en setProgress(actual ± rango/(steps+1)); por eso un salto
 * del tamaño de [steps] se interpreta como "un paso" y no como un valor absoluto.
 */
@Composable
fun AdjustableControl(
    label: String,
    valueText: String,
    fraction: Float,
    steps: Int,
    onStep: (direction: Int) -> Unit,
    onSetFraction: (Float) -> Unit,
    actions: List<StepExtraAction>,
    modifier: Modifier = Modifier,
    isHeading: Boolean = false,
) {
    val stepFraction = 1f / (steps + 1)
    val current = fraction.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp)
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = valueText
                if (isHeading) heading()
                progressBarRangeInfo = ProgressBarRangeInfo(current = current, range = 0f..1f, steps = steps)
                setProgress { target ->
                    val delta = target - current
                    when {
                        delta == 0f -> Unit
                        abs(delta) <= stepFraction * 1.5f -> onStep(delta.sign.toInt())
                        else -> onSetFraction(target.coerceIn(0f, 1f))
                    }
                    true
                }
                customActions = actions.map { CustomAccessibilityAction(it.label) { it.onInvoke(); true } }
            },
    ) {
        Text("$label: $valueText", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { current }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

/**
 * Control en porcentaje (volumen, crossfader). El gesto mueve de 10 en 10 cayendo siempre en
 * múltiplos de 10 (crossfader en 45 -> 50, exacto en el centro). Acciones: ±1 y ±10 + [extraActions].
 */
@Composable
fun AccessibleStepControl(
    label: String,
    valuePercent: Int,
    valueText: String,
    onAdjust: (deltaPercent: Int) -> Unit,
    modifier: Modifier = Modifier,
    extraActions: List<StepExtraAction> = emptyList(),
    isHeading: Boolean = false,
) {
    AdjustableControl(
        label = label,
        valueText = valueText,
        fraction = valuePercent / 100f,
        steps = ControlSteps.MAX_PERCENT / ControlSteps.COARSE - 1,
        onStep = { direction ->
            val target = ControlSteps.snapToCoarse(valuePercent, direction)
            // En el tope se envía igualmente el paso para que el reducer avise del límite.
            onAdjust(if (target != valuePercent) target - valuePercent else direction * ControlSteps.COARSE)
        },
        onSetFraction = { onAdjust((it * 100).roundToInt() - valuePercent) },
        actions = percentStepActions(label, onAdjust) + extraActions,
        modifier = modifier,
        isHeading = isHeading,
    )
}

@Composable
fun percentStepActions(label: String, onAdjust: (Int) -> Unit): List<StepExtraAction> {
    val fine = ControlSteps.FINE
    val coarse = ControlSteps.COARSE
    return listOf(
        StepExtraAction(stringResource(R.string.step_up_desc, fine, label)) { onAdjust(fine) },
        StepExtraAction(stringResource(R.string.step_down_desc, fine, label)) { onAdjust(-fine) },
        StepExtraAction(stringResource(R.string.step_up_desc, coarse, label)) { onAdjust(coarse) },
        StepExtraAction(stringResource(R.string.step_down_desc, coarse, label)) { onAdjust(-coarse) },
    )
}

/** Botones visibles equivalentes a las acciones (se muestran dentro de "Más opciones"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionButtons(actions: List<StepExtraAction>, modifier: Modifier = Modifier) {
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action ->
            OutlinedButton(onClick = action.onInvoke, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(action.label)
            }
        }
    }
}
