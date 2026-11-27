// SPDX-License-Identifier: GPL-3.0-or-later
// Las notas: cuál suena en un trozo de la grabación, y un tono de referencia (el notes.py de py-slowdown).
//
// find() busca la nota principal de unos cuadros: promedia su espectro (ventanas
// de Hann de unos 0,37 s, a lo sumo MAX_WINDOWS repartidas por el trozo) y, para
// cada fundamental posible entre E1 y C7, de diez en diez cents, suma lo que hay
// en sus armónicos, cada uno con menos peso que el anterior. La fundamental que
// más suma es la nota; su frecuencia se afina luego en el pico de su armónico más
// fuerte, y después con pitch::sharpen (el ajuste de los armónicos de py-tuner),
// que la mide a centésimas de cent. También da las otras notas que destacan (las
// de un acorde), sin las octavas ni la duodécima de la principal.
//
// Tone hace el tono de referencia que suena con la grabación, o solo: una nota (o
// un acorde sobre ella), con un timbre de pocos armónicos, que la salida pide a
// trozos (render). Cada cambio pasa de lo anterior a lo nuevo a lo largo del trozo
// siguiente, para que no se oiga un chasquido.
#pragma once

#include <optional>
#include <utility>
#include <vector>

namespace slowdown {
namespace notes {

constexpr double A4 = 440.0;
constexpr int LOWEST = 28, HIGHEST = 96;  // las fundamentales que se buscan: E1 a C7, en números MIDI
constexpr int HARMONICS = 10;
constexpr int MAX_WINDOWS = 120;
constexpr double MIN_SECONDS = 0.1;

double frequency(double midi, double a4 = A4);
std::pair<int, double> nearest(double hz, double a4 = A4);  // (MIDI, cents −50..+50)

struct Found {
    double hz = 0;
    int midi = 0;
    double cents = 0;
    std::vector<int> others;  // other notes that stand out, the strongest first
};

// The average magnitude spectrum of X (mono), and the Hz of each of its bins.
std::pair<std::vector<double>, double> spectrum(const std::vector<double>& x, int rate);
std::optional<Found> find(const std::vector<double>& x, int rate, double a4 = A4);

// --- el tono de referencia

enum Chord { NOTE = 0, FIFTH, OCTAVE, MAJOR, MINOR };
enum Timbre { PURE = 0, SOFT, BRIGHT };
constexpr double LOUDEST = 0.35;  // the amplitude of the tone at volume 100

struct ToneSettings {
    int midi = 57;  // A3
    int cents = 0;
    int chord = NOTE;
    int timbre = SOFT;
    int volume = 50;
    double a4 = A4;
    bool on = false;
    // (Hz, amplitude) of each sine wave of the tone
    std::pair<std::vector<double>, std::vector<double>> partials(int rate) const;
};

class Tone {
public:
    explicit Tone(int rate) : rate_(rate) {}
    void set(const ToneSettings& settings);  // desde el próximo trozo
    bool silent() const { return !pending_ && !audible(); }
    // The next FRAMES frames, added to OUT (CHANNELS interleaved).
    void render(float* out, int frames, int channels);

private:
    int rate_;
    std::vector<double> hz_, amps_, phases_;  // lo que suena ahora
    bool pending_ = false;
    std::vector<double> want_hz_, want_amps_;  // lo que debe sonar desde el próximo trozo
    bool audible() const;
};

}  // namespace notes
}  // namespace slowdown
