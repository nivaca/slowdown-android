// SPDX-License-Identifier: GPL-3.0-or-later
// La altura de un trozo de la grabación, cuadro a cuadro, y las notas que la forman.
//
// Es el pitch.py de py-slowdown, pasado a C++; aquel vino casi entero de py-tuner,
// el afinador del mismo autor (https://github.com/nivaca/py-tuner): una estimación
// gruesa del período con el método de McLeod (la función de diferencia cuadrada
// normalizada, NSDF, calculada con la FFT); la elección de la octava (o la
// duodécima) por la suma de los armónicos sobre su espectro de prominencias, idea
// de Strobie (Davorin Šego) y de Entropy Piano Tuner (Hinrichsen y Wick); y un
// refinamiento fino, en el que la frecuencia de cada armónico se busca como el
// máximo exacto de la transformada de Fourier en tiempo discreto de la señal
// enventanada (Newton sobre |X(f)|²) y la fundamental sale de un ajuste por
// mínimos cuadrados ponderados al modelo de una cuerda real,
// f_n = n·f0·√(1 + B·n²), con su inarmonicidad B.
//
// Lo propio de py-slowdown: track() sigue la altura a lo largo de un trozo (una
// sola línea, la más fuerte; donde nada es periódico queda un hueco), split() lo
// parte en notas, sharpen() afina la nota que notes::find halló, y
// spectrum_points() y named_peaks() dan el espectro de la selección para el panel
// Notas. Las FFT son las de Rubber Band, siempre de un tamaño potencia de dos.
#pragma once

#include <atomic>
#include <functional>
#include <optional>
#include <utility>
#include <vector>

namespace slowdown {
namespace pitch {

constexpr int MIN_FINE = 4096;  // the smallest frame the fine stage uses, whatever the pitch

struct Partial { int n; double hz, amp; };

// What one analysis frame says: the first partial in Hz (0 when no pitch was found), the height of the NSDF peak
// (0..1), the RMS level in dBFS, the inharmonicity B and the partials that took part in the fit.
struct Estimate {
    double frequency = 0, clarity = 0, level = -1e300, inharmonicity = 0;
    std::vector<Partial> partials;
    bool found() const { return frequency > 0; }
};

double level_db(const double* x, size_t n);
std::vector<double> nsdf(const std::vector<double>& x, int max_lag);
std::pair<double, double> coarse_period(const std::vector<double>& x, double rate, double fmin, double fmax,
                                        double k = 0.9);
// (frequency, B, partials) of X, refined from F_GUESS with its harmonics
struct Refined { double hz = 0, b = 0; std::vector<Partial> partials; };
Refined refine(const double* x, size_t n, double rate, double f_guess, int max_harmonics = 16,
               double floor_db = -50.0);
std::vector<double> highpass(const std::vector<double>& x, double rate, double corner, int order = 2);
std::vector<double> prominence_db(const std::vector<double>& db, double df, double cap = 40.0);
double harmonic_score(const std::vector<double>& prom, double df, double f0, double ceiling);
double choose_octave(const std::vector<double>& x, double rate, double guess, double fmin, double fmax,
                     double periods, double prefer, const std::function<double(double)>& periodicity);

struct Detector {
    double rate = 48000, fmin = 27.5, fmax = 1500, periods = 16, min_level = -60, min_clarity = 0.75;
    int max_harmonics = 16;
    int coarse_size() const;
    int fine_size(double frequency) const;
    int history() const;
    // The pitch of the most recent samples (the end of X); PREFER (Hz, 0 for none), the note already sounding.
    Estimate analyze(const double* x, size_t n, double prefer = 0) const;
};

constexpr double LOWEST_HZ = 40.0;    // just under E1 (41.2 Hz), the lowest note notes::find looks for
constexpr double HIGHEST_HZ = 2100.0;  // y apenas sobre C7 (2093 Hz), la más aguda
constexpr double HOP = 0.02;          // seconds between two estimates of track()
constexpr double QUIET_DB = 40.0;
constexpr double JUMP_CENTS = 50.0;
constexpr int CONFIRM = 3;
constexpr double GAP = 0.07;
constexpr double MIN_NOTE = 0.1;
constexpr int FOLLOW = 10;
constexpr double ATTACK = 0.05;
constexpr double SPECTRUM_LOW = 30.0;
constexpr double SPECTRUM_HIGH = 5000.0;
constexpr double PEAK_DB = 15.0;

Detector detector(double rate);

struct Note { double start, end, hz; };

struct Track {
    double start = 0, end = 0;
    std::vector<double> times, hz;  // hz 0 where there is no pitch
    std::vector<Note> notes;
    bool found() const;
};

// The pitch of X (mono), which begins OFFSET seconds into the recording, from START to END seconds, every HOP.
// Pieces of about two seconds are tracked at once by up to THREADS threads (each piece starts without the note
// before it); PROGRESS (0..1) is set now and then, and when CANCEL becomes true, it stops and gives nothing.
std::optional<Track> track(const std::vector<double>& x, double rate, double offset, double start, double end,
                           double hop = HOP, std::atomic<double>* progress = nullptr,
                           const std::atomic<bool>* cancel = nullptr, int threads = 1);
std::vector<Note> split(const std::vector<double>& times, const std::vector<double>& hz);
// The frequency of the note near GUESS in X, measured on its harmonics, or 0.
double sharpen(const std::vector<double>& x, double rate, double guess, int most = 24);

// The spectrum MAG (bins BIN_HZ wide) as POINTS (Hz, dB under its loudest) pairs, log-spaced.
std::pair<std::vector<double>, std::vector<double>> spectrum_points(const std::vector<double>& mag, double bin_hz,
                                                                    int points = 300);
// Its clearest peaks, (Hz, dB under the loudest), the loudest first.
std::vector<std::pair<double, double>> named_peaks(const std::vector<double>& mag, double bin_hz, int most = 6);

// Las FFT reales, de un tamaño potencia de dos (SIZE): X rellenado con ceros. Espectro: n/2+1 complejos.
void rfft(const double* x, size_t n, int size, std::vector<double>& re, std::vector<double>& im);
std::vector<double> irfft(const std::vector<double>& re, const std::vector<double>& im, int size);
int pow2_at_least(double n);

}  // namespace pitch
}  // namespace slowdown
