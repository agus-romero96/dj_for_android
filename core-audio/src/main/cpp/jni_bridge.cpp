// Único punto de contacto JNI. Convierte tipos y valida; nunca se llama desde el hilo de audio.
#include <jni.h>

#include <string>

#include "engine/AudioEngine.h"

namespace {

inline dj::AudioEngine* engineFrom(jlong handle) {
    return reinterpret_cast<dj::AudioEngine*>(handle);
}

inline bool validDeck(jint deck) { return deck >= 0 && deck < dj::kNumDecks; }

}  // namespace

#define JNI_FN(name) Java_com_djaccesible_core_audio_NativeAudioBridge_##name

extern "C" {

JNIEXPORT jlong JNICALL JNI_FN(nativeCreate)(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(new dj::AudioEngine());
}

JNIEXPORT void JNICALL JNI_FN(nativeDestroy)(JNIEnv*, jobject, jlong handle) {
    delete engineFrom(handle);
}

JNIEXPORT jboolean JNICALL JNI_FN(nativeStart)(JNIEnv*, jobject, jlong handle) {
    return handle != 0 && engineFrom(handle)->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL JNI_FN(nativeStop)(JNIEnv*, jobject, jlong handle) {
    if (handle != 0) engineFrom(handle)->stop();
}

JNIEXPORT jboolean JNICALL JNI_FN(nativeNeedsRestart)(JNIEnv*, jobject, jlong handle) {
    return handle != 0 && engineFrom(handle)->needsRestart() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL JNI_FN(nativeTuneBuffer)(JNIEnv*, jobject, jlong handle) {
    return handle != 0 && engineFrom(handle)->tuneBuffer() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL JNI_FN(nativeSetTestTone)(JNIEnv*, jobject, jlong handle, jboolean enabled) {
    if (handle != 0) engineFrom(handle)->setTestTone(enabled == JNI_TRUE);
}

/** Array de dj::kInfoSize doubles (ver EngineInfoIndex) o null si no hay stream. */
JNIEXPORT jdoubleArray JNICALL JNI_FN(nativeGetEngineInfo)(JNIEnv* env, jobject, jlong handle) {
    double info[dj::kInfoSize];
    if (handle == 0 || !engineFrom(handle)->getInfo(info)) return nullptr;
    jdoubleArray result = env->NewDoubleArray(dj::kInfoSize);
    if (result != nullptr) env->SetDoubleArrayRegion(result, 0, dj::kInfoSize, info);
    return result;
}

/** Devuelve null si cargó bien, o el mensaje de error. El fd lo cierra Kotlin. */
JNIEXPORT jstring JNICALL JNI_FN(nativeLoadTrack)(JNIEnv* env, jobject, jlong handle, jint deck,
                                                  jint fd, jlong offset, jlong length) {
    if (handle == 0 || !validDeck(deck)) return env->NewStringUTF("Deck no válido");
    std::string error;
    if (engineFrom(handle)->loadTrack(deck, fd, offset, length, error)) return nullptr;
    return env->NewStringUTF(error.c_str());
}

JNIEXPORT void JNICALL JNI_FN(nativeCancelLoad)(JNIEnv*, jobject, jlong handle, jint deck) {
    if (handle != 0 && validDeck(deck)) engineFrom(handle)->cancelLoad(deck);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetPlaying)(JNIEnv*, jobject, jlong handle, jint deck,
                                                jboolean playing) {
    if (handle != 0 && validDeck(deck)) engineFrom(handle)->setPlaying(deck, playing == JNI_TRUE);
}

JNIEXPORT void JNICALL JNI_FN(nativeSeekTo)(JNIEnv*, jobject, jlong handle, jint deck,
                                            jlong positionMs) {
    if (handle != 0 && validDeck(deck)) engineFrom(handle)->seekToMs(deck, positionMs);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetDeckGain)(JNIEnv*, jobject, jlong handle, jint deck,
                                                 jfloat gain) {
    if (handle != 0 && validDeck(deck)) engineFrom(handle)->setDeckGain(deck, gain);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetPfl)(JNIEnv*, jobject, jlong handle, jint deck,
                                            jboolean enabled) {
    if (handle != 0 && validDeck(deck)) engineFrom(handle)->setPfl(deck, enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetCrossfader)(JNIEnv*, jobject, jlong handle, jfloat pos) {
    if (handle != 0) engineFrom(handle)->setCrossfader(pos);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetMasterGain)(JNIEnv*, jobject, jlong handle, jfloat gain) {
    if (handle != 0) engineFrom(handle)->setMasterGain(gain);
}

JNIEXPORT void JNICALL JNI_FN(nativeSetCueGain)(JNIEnv*, jobject, jlong handle, jfloat gain) {
    if (handle != 0) engineFrom(handle)->setCueGain(gain);
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetPositionMs)(JNIEnv*, jobject, jlong handle, jint deck) {
    return handle != 0 ? engineFrom(handle)->positionMs(deck) : 0;
}

JNIEXPORT jlong JNICALL JNI_FN(nativeGetDurationMs)(JNIEnv*, jobject, jlong handle, jint deck) {
    return handle != 0 ? engineFrom(handle)->durationMs(deck) : 0;
}

JNIEXPORT jboolean JNICALL JNI_FN(nativeHasEnded)(JNIEnv*, jobject, jlong handle, jint deck) {
    return handle != 0 && engineFrom(handle)->hasEnded(deck) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
