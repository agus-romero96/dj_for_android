#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <vector>

#include "TestHarness.h"
#include "engine/Deck.h"

using dj::Deck;
using dj::PcmBuffer;

namespace {

constexpr float kLevel = 0.5f;
constexpr int kRamp = dj::kEngineSampleRate / 200;  // 240 cuadros

PcmBuffer* constantBuffer(int64_t frames) {
    auto* b = new PcmBuffer();
    b->samples.assign(static_cast<size_t>(frames) * 2, static_cast<int16_t>(kLevel * 32768));
    return b;
}

std::vector<float> render(Deck& deck, int frames) {
    std::vector<float> out(static_cast<size_t>(frames) * 2);
    deck.render(out.data(), frames);
    return out;
}

float maxStep(const std::vector<float>& out, float previous) {
    float m = std::fabs(out[0] - previous);
    for (size_t i = 2; i < out.size(); i += 2) m = std::max(m, std::fabs(out[i] - out[i - 2]));
    return m;
}

}  // namespace

TEST_CASE(play_con_rampa, "Deck: Play sube en 5 ms, sin clic") {
    Deck deck;
    PcmBuffer* buffer = constantBuffer(48000);
    deck.publishBuffer(buffer);
    deck.setPlaying(true);
    auto out = render(deck, 480);
    CHECK(out[0] < kLevel * 0.01f);
    CHECK_NEAR(out[(kRamp - 1) * 2], kLevel, 1e-4);
    CHECK(maxStep(out, 0.0f) < kLevel / kRamp + 1e-4f);
    delete deck.publishBuffer(nullptr);
}

TEST_CASE(pausa_con_rampa, "Deck: pausa baja en 5 ms y congela la posición") {
    Deck deck;
    deck.publishBuffer(constantBuffer(48000));
    deck.setPlaying(true);
    auto playing = render(deck, 480);
    deck.setPlaying(false);
    auto out = render(deck, 480);
    CHECK(maxStep(out, playing.back()) < kLevel / kRamp + 1e-4f);
    CHECK_NEAR(out[kRamp * 2], 0.0, 1e-6);
    CHECK(deck.positionFrames() <= 480 + kRamp);
    const int64_t frozen = deck.positionFrames();
    render(deck, 480);
    CHECK(deck.positionFrames() == frozen);
    delete deck.publishBuffer(nullptr);
}

TEST_CASE(salto_sin_clic, "Deck: un salto sonando baja, salta y sube sin clic") {
    Deck deck;
    deck.publishBuffer(constantBuffer(48000 * 10));
    deck.setPlaying(true);
    auto playing = render(deck, 480);
    deck.seekToFrame(48000 * 5);
    CHECK(deck.positionFrames() == 48000 * 5);  // el sondeo ya ve el destino
    auto out = render(deck, 960);
    CHECK(maxStep(out, playing.back()) < kLevel / kRamp + 1e-4f);
    // 240 cuadros bajando en la posición vieja, luego 720 desde el destino.
    // (Más un cuadro de silencio justo en el fondo de la rampa.)
    CHECK(std::llabs(deck.positionFrames() - (48000 * 5 + (960 - kRamp))) <= 1);
    CHECK_NEAR(out[959 * 2], kLevel, 1e-4);
    delete deck.publishBuffer(nullptr);
}

TEST_CASE(salto_en_pausa_inmediato, "Deck: un salto en pausa se aplica al momento") {
    Deck deck;
    deck.publishBuffer(constantBuffer(48000));
    deck.seekToFrame(1000);
    auto out = render(deck, 256);
    CHECK(deck.positionFrames() == 1000);
    CHECK_NEAR(out[255 * 2], 0.0, 1e-7);
    delete deck.publishBuffer(nullptr);
}

TEST_CASE(fin_de_pista, "Deck: al final de la pista pasa a pausa y marca el fin") {
    Deck deck;
    deck.publishBuffer(constantBuffer(1000));
    deck.setPlaying(true);
    render(deck, 2048);
    CHECK(deck.hasEnded());
    CHECK(!deck.isPlaying());
    CHECK(deck.positionFrames() == 1000);
    delete deck.publishBuffer(nullptr);
}

TEST_CASE(sin_pista_silencio, "Deck: sin pista solo produce silencio") {
    Deck deck;
    deck.setPlaying(true);
    auto out = render(deck, 128);
    CHECK(std::all_of(out.begin(), out.end(), [](float v) { return v == 0.0f; }));
}
