#pragma once

#include <cstdint>

#include "AudioTypes.h"

namespace dj {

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

    void process(const float* const deckBuffers[kNumDecks], int32_t numFrames,
                 const MixParams& params, float* masterOut, float* cueOut);

    // TODO(Hito 6): ParamSmoother por ganancia para evitar "zipper noise".
};

/** Copia los buses a la salida física según el modo (Fase 1: solo MasterStereo). */
void routeOutput(OutputMode mode, const float* master, const float* cue, float* deviceOut,
                 int32_t numFrames, int32_t deviceChannels);

}  // namespace dj
