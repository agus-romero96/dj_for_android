package com.djaccesible.app.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.djaccesible.core.domain.AudioFileFormat
import com.djaccesible.core.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/** Una carpeta navegable dentro de un árbol SAF. [treeUri] es la carpeta raíz que eligió la persona. */
data class FolderRef(val treeUri: String, val documentId: String, val name: String)

data class FolderContents(val folders: List<FolderRef>, val tracks: List<Track>)

/** Metadatos que tardan en leerse: se piden en segundo plano después de listar la carpeta. */
data class TrackDetails(val artist: String?, val durationMs: Long)

/**
 * Navegador de carpetas con el Storage Access Framework (Hito 4b).
 * Las carpetas raíz se eligen una vez con ACTION_OPEN_DOCUMENT_TREE y el permiso se guarda.
 * No necesita el permiso de música: cada carpeta concede su propio acceso.
 */
class FolderRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("library_folders", Context.MODE_PRIVATE)
    private val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
    private val detailsCache = HashMap<String, TrackDetails>()

    suspend fun roots(): List<FolderRef> = withContext(Dispatchers.IO) {
        val held = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()
        savedRoots().filter { it in held }.mapNotNull { tree ->
            val uri = Uri.parse(tree)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val name = queryName(DocumentsContract.buildDocumentUriUsingTree(uri, docId)) ?: return@mapNotNull null
            FolderRef(tree, docId, name)
        }.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    /** Guarda la carpeta elegida y devuelve su referencia (o null si no se pudo leer). */
    suspend fun addRoot(treeUri: Uri): FolderRef? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.getOrElse { return@withContext null }
        val tree = treeUri.toString()
        prefs.edit().putStringSet(KEY_ROOTS, savedRoots() + tree).apply()
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val name = queryName(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)) ?: return@withContext null
        FolderRef(tree, docId, name)
    }

    suspend fun removeRoot(root: FolderRef) = withContext(Dispatchers.IO) {
        prefs.edit().putStringSet(KEY_ROOTS, savedRoots() - root.treeUri).apply()
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(root.treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    /** Lista subcarpetas y pistas (rápido: solo nombre y tipo, sin abrir los archivos). */
    suspend fun list(folder: FolderRef): FolderContents = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folder.treeUri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder.documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val folders = mutableListOf<FolderRef>()
        val tracks = mutableListOf<Track>()
        context.contentResolver.query(children, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val docId = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                val mime = c.getString(2)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    folders += FolderRef(folder.treeUri, docId, name)
                    continue
                }
                val format = formatOf(mime, name)
                if (format == AudioFileFormat.UNKNOWN) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString()
                val details = synchronized(detailsCache) { detailsCache[uri] }
                tracks += Track(
                    id = uri,
                    title = name.substringBeforeLast('.'),
                    artist = details?.artist,
                    durationMs = details?.durationMs ?: 0L,
                    uri = uri,
                    format = format,
                )
            }
        }
        FolderContents(
            folders.sortedWith { a, b -> collator.compare(a.name, b.name) },
            tracks.sortedWith { a, b -> collator.compare(a.title, b.title) },
        )
    }

    /** Artista y duración de una pista (lento: abre el archivo). Se cachea por URI. */
    suspend fun details(track: Track): TrackDetails? = withContext(Dispatchers.IO) {
        synchronized(detailsCache) { detailsCache[track.uri] }?.let { return@withContext it }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(track.uri))
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            TrackDetails(artist, duration).also { synchronized(detailsCache) { detailsCache[track.uri] = it } }
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun savedRoots(): Set<String> = prefs.getStringSet(KEY_ROOTS, emptySet()).orEmpty()

    private fun queryName(documentUri: Uri): String? = runCatching {
        context.contentResolver.query(
            documentUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    private fun formatOf(mime: String?, name: String): AudioFileFormat {
        formatFromMime(mime).takeIf { it != AudioFileFormat.UNKNOWN }?.let { return it }
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> AudioFileFormat.MP3
            "wav", "wave" -> AudioFileFormat.WAV
            "flac" -> AudioFileFormat.FLAC
            else -> AudioFileFormat.UNKNOWN
        }
    }

    private companion object {
        const val KEY_ROOTS = "roots"
    }
}

/** Compartido con [TrackRepository]. */
internal fun formatFromMime(mime: String?): AudioFileFormat = when (mime?.lowercase()) {
    "audio/mpeg", "audio/mp3" -> AudioFileFormat.MP3
    "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> AudioFileFormat.WAV
    "audio/flac", "audio/x-flac" -> AudioFileFormat.FLAC
    else -> AudioFileFormat.UNKNOWN
}
