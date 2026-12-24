package com.djaccesible.app.data

import android.content.Context
import android.net.Uri
import com.djaccesible.core.audio.TrackSource
import com.djaccesible.core.audio.TrackSourceOpener
import java.io.IOException

/** Abre un content:// URI como descriptor para el decodificador nativo y lo cierra al terminar. */
class ContentTrackSourceOpener(private val context: Context) : TrackSourceOpener {
    override fun <T> withSource(uri: String, block: (TrackSource) -> T): T {
        val afd = context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")
            ?: throw IOException("No se pudo abrir el archivo")
        return afd.use {
            block(TrackSource(fd = it.parcelFileDescriptor.fd, offset = it.startOffset, length = it.length))
        }
    }
}
