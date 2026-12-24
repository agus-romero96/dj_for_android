package com.djaccesible.app.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.djaccesible.core.domain.AudioFileFormat
import com.djaccesible.core.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pistas locales MP3 / WAV / FLAC desde MediaStore. (Hito 4: añadir selector SAF.) */
class TrackRepository(private val context: Context) {

    suspend fun loadLocalTracks(): List<Track> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        buildList {
            context.contentResolver.query(collection, projection, selection, null, sort)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                while (c.moveToNext()) {
                    val format = formatFromMime(c.getString(mimeCol))
                    if (format == AudioFileFormat.UNKNOWN) continue
                    val id = c.getLong(idCol)
                    add(
                        Track(
                            id = id.toString(),
                            title = c.getString(titleCol) ?: "",
                            artist = c.getString(artistCol)?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                            durationMs = c.getLong(durationCol),
                            uri = ContentUris.withAppendedId(collection, id).toString(),
                            format = format,
                        ),
                    )
                }
            }
        }
    }

    private fun formatFromMime(mime: String?): AudioFileFormat = when (mime?.lowercase()) {
        "audio/mpeg", "audio/mp3" -> AudioFileFormat.MP3
        "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> AudioFileFormat.WAV
        "audio/flac", "audio/x-flac" -> AudioFileFormat.FLAC
        else -> AudioFileFormat.UNKNOWN
    }
}
