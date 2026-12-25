#pragma once

#include <cstdint>

#include "AudioTypes.h"
#include "ParamSmoother.h"

namespace dj {

/** Posiciones de los mandos (0..1). La curva de volumen la aplica el Mixer. */
struct MixParams {
    float deckGain[kNumDecks] = {0.8f, 0.8f};
    bool deckPfl[kNumDecks] = {false, false};
    float crossfader = 0.5f;   // 0 = Deck A, 1 = Deck B
    float masterGain = 1.0f;
    float cueGain = 0.8f;
};

/**
 * Mezcla los decks en DOS buses: Master (público) y Cue (audífonos / PFL).
 * Ambos se calculan siempre; routeOutput decide qué sale por cada canal físico.
 * Solo aritmética sobre buffers preasignados: seguro para el hilo de audio.
 */
class Mixer {
public:
    /** Curva de potencia constante: en el centro ambos decks quedan a ~0.707 (-3 dB). */
    static void crossfaderGains(float position, float& gainA, float& gainB);

    /** Curva de volumen tipo mezclador: posición al cuadrado (70% = -6 dB, 50% = -12 dB). */
    static float faderToGain(float position);

    /** Saturación suave: lineal hasta 0.9 y redondea los picos por encima (máximo 1.0). */
    static float softClip(float x);

    /**
     * Mezcla con las ganancias suavizadas (20 ms) para que ningún cambio de mando produzca clics.
     * La primera llamada arranca desde silencio.
     */
    void process(const float* const deckBuffers[kNumDecks], int32_t numFrames,
                 const MixParams& params, float* masterOut, float* cueOut);

private:
    ParamSmoother mMasterSend[kNumDecks];  // volumen deck x crossfader x master
    ParamSmoother mCueSend[kNumDecks];     // volumen deck x PFL x volumen audífonos
};

/** Copia los buses a la salida física según el modo (Fase 1: solo MasterStereo). */
void routeOutput(OutputMode mode, const float* master, const float* cue, float* deviceOut,
                 int32_t numFrames, int32_t deviceChannels);

}  // namespace dj
