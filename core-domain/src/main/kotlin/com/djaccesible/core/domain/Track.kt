package com.djaccesible.core.domain

enum class AudioFileFormat { MP3, WAV, FLAC, UNKNOWN }

/**
 * Pista local. [uri] es un `content://` o ruta opaca para el dominio: solo la capa `app`
 * sabe abrirla.
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val uri: String,
    val format: AudioFileFormat = AudioFileFormat.UNKNOWN,
)
