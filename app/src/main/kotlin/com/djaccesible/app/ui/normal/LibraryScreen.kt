package com.djaccesible.app.ui.normal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.djaccesible.app.BrowserLocation
import com.djaccesible.app.BrowserState
import com.djaccesible.app.LibraryState
import com.djaccesible.app.R
import com.djaccesible.app.data.FolderRef
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.domain.DeckId
import com.djaccesible.core.domain.Track

/** Lo que la Biblioteca puede pedir. Agrupado para no arrastrar diez lambdas por la UI. */
class LibraryActions(
    val onLoadTrack: (DeckId, Track) -> Unit,
    val onRequestPermission: () -> Unit,
    val onOpenAllTracks: () -> Unit,
    val onOpenFolder: (FolderRef) -> Unit,
    val onGoUp: () -> Unit,
    val onAddFolder: () -> Unit,
    val onRemoveRoot: (FolderRef) -> Unit,
)

/**
 * Biblioteca con navegador de carpetas (estilo Virtual DJ): al entrar en una carpeta sus pistas
 * aparecen al momento. Cada carpeta y cada pista son UNA parada de foco.
 * Pista: doble toque -> diálogo "Cargar en Deck A / B"; atajo con acciones del lector.
 * Atrás (gesto del sistema) sube de carpeta, igual que el botón visible "Subir".
 */
@Composable
fun LibraryScreen(
    library: LibraryState,
    browser: BrowserState,
    phrases: AndroidFeedbackPhrases,
    actions: LibraryActions,
) {
    var selected by remember { mutableStateOf<Track?>(null) }
    val location = browser.location

    BackHandler(enabled = location != BrowserLocation.Home, onBack = actions.onGoUp)

    when (location) {
        BrowserLocation.Home -> HomeList(library, browser.roots, actions)
        BrowserLocation.AllTracks -> {
            val tracks = (library as? LibraryState.Loaded)?.tracks
            val title = stringResource(R.string.browser_all_tracks)
            BrowserHeader(
                title = title,
                summary = tracks?.let { tracksCount(it.size) },
                upLabel = stringResource(R.string.browser_up_home),
                onGoUp = actions.onGoUp,
            )
            when (library) {
                LibraryState.NeedsPermission -> PermissionPrompt(actions.onRequestPermission)
                LibraryState.Loading -> Text(stringResource(R.string.browser_loading), Modifier.padding(top = 16.dp))
                is LibraryState.Loaded -> if (library.tracks.isEmpty()) {
                    Text(stringResource(R.string.library_empty), Modifier.padding(top = 16.dp))
                } else {
                    BrowserList(key = location) {
                        trackItems(library.tracks, phrases, onOpen = { selected = it }, actions.onLoadTrack)
                    }
                }
            }
        }
        is BrowserLocation.Folder -> {
            val folder = location.path.last()
            val contents = browser.contents
            BrowserHeader(
                title = folder.name,
                summary = contents?.let { folderSummary(it.folders.size, it.tracks.size) },
                upLabel = if (location.path.size > 1) {
                    stringResource(R.string.browser_up_to, location.path[location.path.size - 2].name)
                } else {
                    stringResource(R.string.browser_up_home)
                },
                onGoUp = actions.onGoUp,
            )
            if (contents != null) {
                BrowserList(key = location) {
                    items(contents.folders, key = { "f:" + it.documentId }) { sub ->
                        FolderRow(sub, onOpen = { actions.onOpenFolder(sub) })
                        HorizontalDivider()
                    }
                    trackItems(contents.tracks, phrases, onOpen = { selected = it }, actions.onLoadTrack)
                    if (location.path.size == 1) {
                        item(key = "remove") {
                            OutlinedButton(
                                onClick = { actions.onRemoveRoot(folder) },
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp),
                            ) { Text(stringResource(R.string.browser_remove_this)) }
                        }
                    }
                }
            }
        }
    }

    selected?.let { track ->
        LoadTrackDialog(
            track = track,
            onLoad = { deck ->
                selected = null
                actions.onLoadTrack(deck, track)
            },
            onDismiss = { selected = null },
        )
    }
}

/** Inicio: "Todas las canciones", carpetas guardadas y "Añadir carpeta". */
@Composable
private fun HomeList(library: LibraryState, roots: List<FolderRef>, actions: LibraryActions) {
    BrowserList(key = BrowserLocation.Home) {
        item(key = "all") {
            val count = (library as? LibraryState.Loaded)?.tracks?.size
            val label = stringResource(R.string.browser_all_tracks)
            EntryRow(
                title = label,
                subtitle = count?.let { tracksCount(it) },
                onClick = actions.onOpenAllTracks,
            )
            HorizontalDivider()
        }
        items(roots, key = { "r:" + it.treeUri }) { root ->
            val remove = stringResource(R.string.browser_remove_root, root.name)
            FolderRow(
                folder = root,
                onOpen = { actions.onOpenFolder(root) },
                extraActions = listOf(CustomAccessibilityAction(remove) { actions.onRemoveRoot(root); true }),
            )
            HorizontalDivider()
        }
        item(key = "add") {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (roots.isEmpty()) Text(stringResource(R.string.browser_add_hint))
                Button(onClick = actions.onAddFolder, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.browser_add_folder))
                }
            }
        }
    }
}

/** Título (encabezado, una parada) + botón "Subir". Fijos arriba: siempre a mano. */
@Composable
private fun BrowserHeader(title: String, summary: String?, upLabel: String, onGoUp: () -> Unit) {
    val text = title + ". " + (summary ?: stringResource(R.string.browser_loading))
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
    OutlinedButton(onClick = onGoUp, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(upLabel)
    }
}

/** Lista que vuelve arriba al cambiar de carpeta. */
@Composable
private fun BrowserList(key: Any, content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(key) { state.scrollToItem(0) }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), content = content)
}

private fun LazyListScope.trackItems(
    tracks: List<Track>,
    phrases: AndroidFeedbackPhrases,
    onOpen: (Track) -> Unit,
    onLoadTrack: (DeckId, Track) -> Unit,
) {
    items(tracks, key = { "t:" + it.id }) { track ->
        TrackRow(track, phrases, onOpen = { onOpen(track) }, onLoadTrack = onLoadTrack)
        HorizontalDivider()
    }
}

@Composable
private fun PermissionPrompt(onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.library_permission_needed))
        Button(onClick = onRequestPermission, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.action_grant_permission))
        }
    }
}

@Composable
private fun FolderRow(folder: FolderRef, onOpen: () -> Unit, extraActions: List<CustomAccessibilityAction> = emptyList()) {
    EntryRow(
        title = folder.name,
        subtitle = stringResource(R.string.browser_folder),
        onClick = onOpen,
        extraActions = extraActions,
    )
}

@Composable
private fun EntryRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    extraActions: List<CustomAccessibilityAction> = emptyList(),
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                if (extraActions.isNotEmpty()) customActions = extraActions
            }
            .padding(vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun TrackRow(track: Track, phrases: AndroidFeedbackPhrases, onOpen: () -> Unit, onLoadTrack: (DeckId, Track) -> Unit) {
    val loadA = stringResource(R.string.action_load_in_desc, track.title, "A")
    val loadB = stringResource(R.string.action_load_in_desc, track.title, "B")
    // Artista y duración pueden llegar después (carpetas): se omiten mientras no se conocen.
    val details = listOfNotNull(
        track.artist,
        track.durationMs.takeIf { it > 0 }?.let(phrases::spokenDuration),
        track.format.name,
    ).joinToString(", ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(loadA) { onLoadTrack(DeckId.A, track); true },
                    CustomAccessibilityAction(loadB) { onLoadTrack(DeckId.B, track); true },
                )
            }
            .padding(vertical = 8.dp),
    ) {
        Text(track.title, style = MaterialTheme.typography.titleMedium)
        Text(details, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun tracksCount(n: Int): String =
    androidx.compose.ui.res.pluralStringResource(R.plurals.tracks_count, n, n)

@Composable
private fun folderSummary(folders: Int, tracks: Int): String = when {
    folders == 0 && tracks == 0 -> stringResource(R.string.browser_empty)
    folders == 0 -> tracksCount(tracks)
    tracks == 0 -> androidx.compose.ui.res.pluralStringResource(R.plurals.folders_count, folders, folders)
    else -> tracksCount(tracks) + ", " +
        androidx.compose.ui.res.pluralStringResource(R.plurals.folders_count, folders, folders)
}

@Composable
private fun LoadTrackDialog(track: Track, onLoad: (DeckId) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.load_dialog_title, track.title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onLoad(DeckId.A) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.action_load_deck, "A"))
                }
                Button(onClick = { onLoad(DeckId.B) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.action_load_deck, "B"))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
