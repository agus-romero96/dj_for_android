#include <algorithm>
#include <cmath>
#include <vector>

#include "TestHarness.h"
#include "engine/Mixer.h"

using dj::Mixer;
using dj::MixParams;

namespace {

constexpr float kA = 0.5f;   // nivel constante del Deck A
constexpr float kB = 0.25f;  // nivel constante del Deck B
constexpr int kFrames = 2048;  // más que la rampa de 960: el suavizado ya llegó al objetivo

struct Rig {
    std::vector<float> a = std::vector<float>(kFrames * 2, kA);
    std::vector<float> b = std::vector<float>(kFrames * 2, kB);
    std::vector<float> master = std::vector<float>(kFrames * 2);
    std::vector<float> cue = std::vector<float>(kFrames * 2);
    Mixer mixer;

    void run(const MixParams& p, int frames = kFrames) {
        const float* decks[dj::kNumDecks] = {a.data(), b.data()};
        mixer.process(decks, frames, p, master.data(), cue.data());
    }
    float lastMaster() const { return master[(kFrames - 1) * 2]; }
    float lastCue() const { return cue[(kFrames - 1) * 2]; }
};

MixParams fullVolume(float crossfader) {
    MixParams p;
    p.deckGain[0] = p.deckGain[1] = 1.0f;
    p.masterGain = 1.0f;
    p.cueGain = 1.0f;
    p.crossfader = crossfader;
    return p;
}

}  // namespace

TEST_CASE(crossfader_0_solo_a, "Mixer: crossfader en 0 deja solo el Deck A") {
    Rig r;
    r.run(fullVolume(0.0f));
    CHECK_NEAR(r.lastMaster(), kA, 1e-5);
}

TEST_CASE(crossfader_100_solo_b, "Mixer: crossfader en 100 deja solo el Deck B") {
    Rig r;
    r.run(fullVolume(1.0f));
    CHECK_NEAR(r.lastMaster(), kB, 1e-5);
}

TEST_CASE(crossfader_centro_menos_3db, "Mixer: crossfader en 50 deja ambos a -3 dB") {
    float ga = 0, gb = 0;
    Mixer::crossfaderGains(0.5f, ga, gb);
    CHECK_NEAR(20.0 * std::log10(ga), -3.01, 0.02);
    CHECK_NEAR(20.0 * std::log10(gb), -3.01, 0.02);
    CHECK_NEAR(ga * ga + gb * gb, 1.0, 1e-5);  // potencia constante
    Rig r;
    r.run(fullVolume(0.5f));
    CHECK_NEAR(r.lastMaster(), (kA + kB) * ga, 1e-4);
}

TEST_CASE(pfl_no_depende_del_crossfader, "Mixer: el Bus Cue solo lleva decks con PFL y no depende del crossfader") {
    Rig r;
    MixParams p = fullVolume(1.0f);  // crossfader todo a B
    p.deckPfl[0] = true;
    r.run(p);
    CHECK_NEAR(r.lastCue(), kA, 1e-5);     // A suena en audífonos aunque no en Master
    CHECK_NEAR(r.lastMaster(), kB, 1e-5);
    p.deckPfl[0] = false;
    r.run(p);
    CHECK_NEAR(r.lastCue(), 0.0, 1e-6);
}

TEST_CASE(curva_de_volumen, "Mixer: curva de volumen al cuadrado") {
    CHECK_NEAR(Mixer::faderToGain(0.0f), 0.0, 1e-7);
    CHECK_NEAR(Mixer::faderToGain(1.0f), 1.0, 1e-7);
    CHECK_NEAR(20.0 * std::log10(Mixer::faderToGain(0.5f)), -12.04, 0.02);
    CHECK_NEAR(20.0 * std::log10(Mixer::faderToGain(0.7f)), -6.2, 0.05);
    CHECK_NEAR(Mixer::faderToGain(2.0f), 1.0, 1e-7);  // fuera de rango se limita
}

TEST_CASE(saturacion_suave, "Mixer: saturación suave sin cortes") {
    CHECK_NEAR(Mixer::softClip(0.5f), 0.5, 1e-7);
    CHECK_NEAR(Mixer::softClip(0.9f), 0.9, 1e-7);
    CHECK_NEAR(Mixer::softClip(-0.5f), -0.5, 1e-7);
    CHECK(Mixer::softClip(5.0f) <= 1.0f);
    CHECK(Mixer::softClip(5.0f) > 0.99f);
    CHECK_NEAR(Mixer::softClip(-3.0f), -Mixer::softClip(3.0f), 1e-7);
    float prev = 0.0f;
    for (int i = 0; i <= 400; ++i) {  // monótona: nunca baja al subir la entrada
        const float y = Mixer::softClip(i * 0.01f);
        CHECK(y >= prev);
        prev = y;
    }
}

TEST_CASE(suavizado_sin_saltos, "Mixer: mover el crossfader de lado a lado no da saltos") {
    Rig r;
    r.run(fullVolume(0.0f));
    const float before = r.lastMaster();
    r.run(fullVolume(1.0f));
    float maxStep = std::fabs(r.master[0] - before);
    for (int f = 1; f < kFrames; ++f) {
        maxStep = std::max(maxStep, std::fabs(r.master[f * 2] - r.master[(f - 1) * 2]));
    }
    CHECK(maxStep < 0.002f);  // ~0.5 / 960 por muestra
    CHECK_NEAR(r.master[960 * 2], kB, 1e-5);  // llega al objetivo en 20 ms
}

TEST_CASE(arranca_en_silencio, "Mixer: la primera mezcla arranca desde silencio") {
    Rig r;
    r.run(fullVolume(0.0f));
    CHECK(std::fabs(r.master[0]) < 0.001f);
}
