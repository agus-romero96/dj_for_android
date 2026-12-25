package com.djaccesible.app.ui.normal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.djaccesible.app.MainTab
import com.djaccesible.app.R
import com.djaccesible.app.UiState
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.audio.EngineInfo
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.DjAction
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.Track

/**
 * Vista Normal: barra superior (Modo Cabina) + pestañas Mezcla / Biblioteca + avisos.
 * Objetivo de diseño: pocas paradas de foco. Sin lógica: lee estado y emite acciones.
 */
@Composable
fun NormalScreen(
    mixer: MixerState,
    ui: UiState,
    engineInfo: EngineInfo?,
    phrases: AndroidFeedbackPhrases,
    onAction: (DjAction) -> Unit,
    onTabSelected: (MainTab) -> Unit,
    onLoadTrack: (DeckId, Track) -> Unit,
    onRequestPermission: () -> Unit,
    onEnterBooth: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(onEnterBooth)
            TabRow(selectedTabIndex = ui.tab.ordinal) {
                Tab(
                    selected = ui.tab == MainTab.MIX,
                    onClick = { onTabSelected(MainTab.MIX) },
                    text = { Text(stringResource(R.string.tab_mix)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                Tab(
                    selected = ui.tab == MainTab.LIBRARY,
                    onClick = { onTabSelected(MainTab.LIBRARY) },
                    text = { Text(stringResource(R.string.tab_library)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            // Fuera del contenido desplazable a propósito: si la live region sale de pantalla
            // (item de LazyColumn) deja de existir y el lector no anuncia el aviso.
            AlertRegion(ui.alert)
            Column(modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
                when (ui.tab) {
                    MainTab.MIX -> MixScreen(mixer, engineInfo, phrases, onAction)
                    MainTab.LIBRARY -> LibraryScreen(ui.library, phrases, onLoadTrack, onRequestPermission)
                }
            }
        }
    }
}

@Composable
private fun TopBar(onEnterBooth: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Nombre de la app: decorativo, sin parada de foco (el lector ya anuncia la app al abrirla).
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clearAndSetSemantics {},
        )
        OutlinedButton(onClick = onEnterBooth, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.action_enter_booth))
        }
    }
}

/**
 * Avisos importantes (pista cargada, error, quedan 30 s). Live region educada: lo dice el lector.
 * Sin aviso no ocupa sitio ni recibe foco.
 */
@Composable
private fun AlertRegion(alert: String?) {
    if (alert.isNullOrEmpty()) return
    Text(
        text = alert,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
    )
}
