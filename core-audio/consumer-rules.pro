# Los métodos nativos se resuelven por nombre JNI: no ofuscar el puente.
-keep class com.djaccesible.core.audio.NativeAudioBridge { *; }
