// SPDX-License-Identifier: GPL-3.0-or-later
// Las notas (notes.cpp): hallar la nota, sus cents, la afinación, un acorde, el ruido; el tono de referencia, sin
// chasquidos; y el reproductor, que lo hace sonar en pausa.
#include <chrono>
#include <random>
#include <thread>

#include "check.h"
#include "engine.h"
#include "notes.h"

using namespace slowdown;
using namespace slowdown::notes;

namespace {

constexpr int RATE = 44100;

std::vector<double> sound(std::vector<int> midis, double seconds = 1.5, double cents = 0.0, double a4 = A4) {
    const double amps[] = {1.0, 0.5, 0.3, 0.2, 0.1};
    std::vector<double> wave(size_t(RATE * seconds), 0.0);
    for (int midi : midis) {
        double f = frequency(midi + cents / 100, a4);
        for (size_t i = 0; i < wave.size(); ++i)
            for (int h = 0; h < 5; ++h) wave[i] += amps[h] * std::sin(2 * M_PI * f * (h + 1) * double(i) / RATE);
    }
    double top = 0;
    for (double v : wave) top = std::max(top, std::abs(v));
    for (double& v : wave) v = float(v / top * 0.5);  // (en float, como lo que se decodifica)
    return wave;
}

class FakeOutput : public Output {
public:
    bool open(int, int, Callback) override { return true; }
    void close() override {}
    double latency() override { return 0.0; }
};

}  // namespace

int main() {
    CHECK(frequency(69) == 440.0);
    CHECK_NEAR(frequency(57), 220.0, 1e-9);
    CHECK(frequency(69, 442.0) == 442.0);
    auto [midi, cents] = nearest(261.63 * std::pow(2, 12.0 / 1200));
    CHECK(midi == 60);
    CHECK_NEAR(cents, 12, 0.1);

    for (int m : {28, 40, 45, 60, 72, 84}) {
        auto found = find(sound({m}), RATE);
        CHECK(found && found->midi == m && std::abs(found->cents) < 2 && found->others.empty());
    }
    // Los cents, y la afinación: a 415 Hz, la misma nota es un La justo; a 440, casi un semitono más bajo
    auto low = find(sound({57}, 1.5, -20), RATE);
    CHECK(low && low->midi == 57);
    if (low) CHECK_NEAR(low->cents, -20, 2);
    auto baroque = sound({57}, 1.5, 0, 415.0);
    auto at415 = find(baroque, RATE, 415.0);
    CHECK(at415 && at415->midi == 57 && std::abs(at415->cents) < 3);
    auto at440 = find(baroque, RATE);
    CHECK(at440 && at440->midi == 56);
    // Más exacta con el ajuste de los armónicos: a menos de una décima de cent
    {
        std::vector<double> x(size_t(RATE * 1.5));
        double f = frequency(57 - 0.137);
        const double amps[] = {1.0, 0.5, 0.3, 0.2, 0.1};
        for (size_t i = 0; i < x.size(); ++i) {
            double v = 0;
            for (int h = 0; h < 5; ++h) v += amps[h] * std::sin(2 * M_PI * f * (h + 1) * double(i) / RATE);
            x[i] = float(v * 0.3);
        }
        auto sharp = find(x, RATE);
        CHECK(sharp && sharp->midi == 57);
        if (sharp) CHECK_NEAR(sharp->cents, -13.7, 0.1);
    }
    // Un acorde, y una nota en mucho ruido
    auto chord = find(sound({60, 64, 67}), RATE);
    CHECK(chord && chord->midi == 60 && chord->others.size() == 2);
    if (chord && chord->others.size() == 2) {
        CHECK((chord->others[0] == 64 && chord->others[1] == 67) || (chord->others[0] == 67 && chord->others[1] == 64));
    }
    {
        auto noisy = sound({55});
        std::mt19937 rng(1);
        std::normal_distribution<double> n(0, 0.3);
        for (double& v : noisy) v += n(rng);
        auto found = find(noisy, RATE);
        CHECK(found && found->midi == 55);
    }
    // Nada que hallar: el silencio, o un trozo muy corto
    CHECK(!find(std::vector<double>(RATE, 0.0), RATE));
    CHECK(!find(sound({60}, 0.05), RATE));
    // Dos minutos, en poco tiempo
    {
        auto part = sound({50}, 2.0);
        std::vector<double> lengthy;
        for (int i = 0; i < 60; ++i) lengthy.insert(lengthy.end(), part.begin(), part.end());
        auto begin = std::chrono::steady_clock::now();
        auto found = find(lengthy, RATE);
        double took = std::chrono::duration<double>(std::chrono::steady_clock::now() - begin).count();
        CHECK(found && found->midi == 50);
        CHECK(took < 2.0);
    }

    // --- el tono de referencia
    {
        ToneSettings s;
        s.midi = 57;
        s.chord = MAJOR;
        s.timbre = PURE;
        s.volume = 100;
        s.on = true;
        auto [hz, amps] = s.partials(RATE);
        CHECK(hz.size() == 3);
        if (hz.size() == 3) {
            CHECK_NEAR(hz[0], 220.0, 1e-9);
            CHECK_NEAR(hz[1], frequency(61), 1e-9);
            CHECK_NEAR(hz[2], frequency(64), 1e-9);
        }
        double sum = 0;
        for (double a : amps) sum += a;
        CHECK_NEAR(sum, LOUDEST, 1e-12);
        ToneSettings off;
        for (double a : off.partials(RATE).second) CHECK(a == 0);
    }
    {
        Tone tone(RATE);
        CHECK(tone.silent());
        ToneSettings s;
        s.midi = 69;
        s.timbre = PURE;
        s.volume = 100;
        s.on = true;
        tone.set(s);
        std::vector<float> wave;
        auto render = [&](int blocks) {
            for (int b = 0; b < blocks; ++b) {
                std::vector<float> block(512, 0.0f);
                tone.render(block.data(), 512, 1);
                wave.insert(wave.end(), block.begin(), block.end());
            }
        };
        render(200);
        // (su frecuencia, por los cruces por cero de un segundo entero)
        int crossings = 0;
        for (size_t i = RATE / 2; i < size_t(RATE / 2 + RATE); ++i) crossings += (wave[i - 1] < 0) != (wave[i] < 0);
        CHECK(std::abs(crossings / 2.0 - 440) <= 1);
        float top = 0;
        for (float v : wave) top = std::max(top, std::abs(v));
        CHECK(top <= LOUDEST + 1e-6);
        // Otra nota, otro volumen, apagado: sin saltos entre una muestra y la siguiente
        s.midi = 64;
        tone.set(s);
        render(20);
        s.volume = 30;
        tone.set(s);
        render(20);
        s.on = false;
        tone.set(s);
        render(5);
        double step = 2 * M_PI * 440 / RATE * LOUDEST;
        double jump = 0;
        for (size_t i = 1; i < wave.size(); ++i) jump = std::max(jump, double(std::abs(wave[i] - wave[i - 1])));
        CHECK(jump < step * 1.05);
        CHECK(tone.silent());
        std::vector<float> after(512, 0.0f);
        tone.render(after.data(), 512, 1);
        for (float v : after) CHECK(v == 0.0f);
    }
    // El reproductor: el tono suena en pausa, en los dos canales; apagado, nada; lo elegido antes de abrir un
    // archivo suena al abrirlo
    {
        auto audio = tone(1.0, RATE);
        Player p(std::make_unique<FakeOutput>());
        CHECK(p.load(audio));
        std::vector<float> out(512 * 2);
        auto loudest = [&] {
            p.callback(out.data(), 512);
            float top = 0;
            for (float v : out) top = std::max(top, std::abs(v));
            return top;
        };
        CHECK(loudest() == 0.0f);
        ToneSettings s;
        s.midi = 69;
        s.timbre = PURE;
        s.volume = 100;
        s.on = true;
        p.set_tone(s);
        for (int i = 0; i < 3; ++i) loudest();
        CHECK(loudest() > 0.1f);
        bool same = true;
        for (int i = 0; i < 512; ++i) same = same && out[size_t(2 * i)] == out[size_t(2 * i + 1)];
        CHECK(same);
        s.on = false;
        p.set_tone(s);
        loudest();
        CHECK(loudest() == 0.0f);
        s.on = true;
        s.midi = 60;
        p.set_tone(s);
        p.load(audio);
        loudest();
        CHECK(loudest() > 0.01f);
        p.unload();
    }
    return finish();
}
