package com.djaccesible.core.audio

/** Descriptor de archivo ya abierto por la capa `app` (p. ej. desde un content:// URI). */
data class TrackSource(val fd: Int, val offset: Long, val length: Long)

/** La capa `app` sabe abrir URIs; el motor solo recibe descriptores. */
interface TrackSourceOpener {
    /** Abre la pista y ejecuta [block] con el descriptor; se encarga de cerrarlo. */
    fun <T> withSource(uri: String, block: (TrackSource) -> T): T
}
