#pragma once

#include <cstdint>

namespace dj {

constexpr int kNumDecks = 2;
constexpr int kChannelCount = 2;          // Interno: siempre float estéreo intercalado.
constexpr int32_t kMaxFramesPerCallback = 4096;

enum class BusId : int { Master = 0, Cue = 1 };

/** Cómo se reparten los buses en la salida física. */
enum class OutputMode : int {
    MasterStereo = 0,  // Fase 1: solo Master.
    MonoSplit = 1,     // Fase 3: L = Master mono, R = Cue mono.
};

}  // namespace dj
