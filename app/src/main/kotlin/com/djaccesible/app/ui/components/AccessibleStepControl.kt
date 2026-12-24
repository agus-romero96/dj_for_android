package com.djaccesible.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.djaccesible.app.R
import com.djaccesible.core.domain.ControlSteps
import kotlin.math.roundToInt

/** Acción extra (p. ej. "Centrar"): aparece como acción de accesibilidad Y como botón visible. */
data class StepExtraAction(val label: String, val onInvoke: () -> Unit)

/**
 * Sustituto accesible de un slider. Regla del proyecto: nunca un slider de arrastre como único control.
 * - Nodo principal: rol de barra ajustable (progressBarRangeInfo + setProgress). Deslizar arriba/abajo
 *   con TalkBack o las teclas de volumen mueven 10% (steps = 9).
 * - Acciones personalizadas: ±1, ±10 y extras.
 * - Botones visibles equivalentes para lectores que no exponen bien las acciones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccessibleStepControl(
    label: String,
    valuePercent: Int,
    valueText: String,
    onAdjust: (deltaPercent: Int) -> Unit,
    modifier: Modifier = Modifier,
    extraActions: List<StepExtraAction> = emptyList(),
) {
    val fine = ControlSteps.FINE
    val coarse = ControlSteps.COARSE
    val upFine = stringResource(R.string.step_up, fine)
    val downFine = stringResource(R.string.step_down, fine)
    val upCoarse = stringResource(R.string.step_up, coarse)
    val downCoarse = stringResource(R.string.step_down, coarse)

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = valueText
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = valuePercent / 100f,
                        range = 0f..1f,
                        steps = 9,
                    )
                    setProgress { target ->
                        onAdjust((target * 100).roundToInt() - valuePercent)
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(upFine) { onAdjust(fine); true },
                        CustomAccessibilityAction(downFine) { onAdjust(-fine); true },
                        CustomAccessibilityAction(upCoarse) { onAdjust(coarse); true },
                        CustomAccessibilityAction(downCoarse) { onAdjust(-coarse); true },
                    ) + extraActions.map { CustomAccessibilityAction(it.label) { it.onInvoke(); true } }
                },
        ) {
            Text("$label: $valueText", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { valuePercent / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StepButton("−$coarse", stringResource(R.string.step_down_desc, coarse, label)) { onAdjust(-coarse) }
            StepButton("−$fine", stringResource(R.string.step_down_desc, fine, label)) { onAdjust(-fine) }
            StepButton("+$fine", stringResource(R.string.step_up_desc, fine, label)) { onAdjust(fine) }
            StepButton("+$coarse", stringResource(R.string.step_up_desc, coarse, label)) { onAdjust(coarse) }
            extraActions.forEach { action ->
                OutlinedButton(onClick = action.onInvoke, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(action.label)
                }
            }
        }
    }
}

@Composable
private fun StepButton(text: String, description: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description },
    ) {
        Text(text)
    }
}
