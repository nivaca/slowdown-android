// SPDX-License-Identifier: GPL-3.0-or-later
// La altura (pitch.cpp): las pruebas del pitch.py de py-slowdown (las de py-tuner, y las de seguir la altura, partir
// en notas, afinar la nota y el espectro), con las mismas señales sintéticas.
#include <algorithm>
#include <atomic>
#include <random>

#include "check.h"
#include "notes.h"
#include "pitch.h"

using namespace slowdown;
using namespace slowdown::pitch;

namespace {

constexpr int RATE = 48000;

double cents(double f, double ref) { return 1200 * std::log2(f / ref); }

// Una cuerda pulsada cuyo PRIMER PARCIAL es F1 Hz: parciales en n·f0·√(1+B·n²), de amplitud 1/n (el primero por
// FUNDAMENTAL), cada uno apagándose algo más rápido que el de abajo, fases al azar y ruido blanco SNR_DB debajo.
std::vector<double> string(double f1, double seconds = 1.0, int rate = RATE, double b = 1e-4, int harmonics = 20,
                           double fundamental = 1.0, double snr_db = 40.0, double decay = 0.5, unsigned seed = 0) {
    std::mt19937 rng(seed);
    std::uniform_real_distribution<double> phase(0, 2 * M_PI);
    size_t n = size_t(seconds * rate);
    std::vector<double> x(n, 0.0);
    double f0 = f1 / std::sqrt(1 + b);
    for (int h = 1; h <= harmonics; ++h) {
        double fn = h * f0 * std::sqrt(1 + b * h * h);
        if (fn > 0.45 * rate) break;
        double a = (h == 1 ? fundamental : 1.0) / h, p = phase(rng);
        for (size_t i = 0; i < n; ++i) {
            double t = double(i) / rate;
            x[i] += a * std::exp(-decay * std::sqrt(double(h)) * t) * std::sin(2 * M_PI * fn * t + p);
        }
    }
    double top = 0, power = 0;
    for (double v : x) top = std::max(top, std::abs(v));
    for (double& v : x) { v *= 0.5 / top; power += v * v; }
    if (snr_db < 1000) {
        std::normal_distribution<double> noise(0, std::sqrt(power / double(n) / std::pow(10, snr_db / 10)));
        for (double& v : x) v += noise(rng);
    }
    return x;
}

std::vector<double> sine(double f, size_t n, int rate = RATE, double amplitude = 0.5, double phase = 0.3) {
    std::vector<double> x(n);
    for (size_t i = 0; i < n; ++i) x[i] = amplitude * std::sin(2 * M_PI * f * double(i) / rate + phase);
    return x;
}

// El error (cents) de cada cuadro a lo largo de X; NaN donde no se halló nada.
std::vector<double> errors(const std::vector<double>& x, double f1, const Detector& det, size_t hop = 2400) {
    std::vector<double> out;
    size_t h = size_t(det.history());
    for (size_t end = h; end <= x.size(); end += hop) {
        Estimate e = det.analyze(x.data() + end - h, h);
        out.push_back(e.found() ? cents(e.frequency, f1) : std::nan(""));
    }
    return out;
}

double worst(const std::vector<double>& err) {
    double w = 0;
    for (double e : err) w = std::isnan(e) ? 1e9 : std::max(w, std::abs(e));
    return w;
}

// Notas una tras otra, PARTS = (midi, segundos, cents), cada una con cinco armónicos, un ataque corto y una caída,
// y un poco de ruido.
struct Part { int midi; double seconds, cents; };
std::vector<double> melody(const std::vector<Part>& parts, int rate = 44100, double noise = 0.002) {
    std::vector<double> x;
    const double amps[] = {1, 0.5, 0.3, 0.2, 0.1};
    for (const Part& p : parts) {
        double f = notes::frequency(p.midi + p.cents / 100);
        for (size_t i = 0; i < size_t(rate * p.seconds); ++i) {
            double t = double(i) / rate, v = 0;
            for (int h = 0; h < 5; ++h) v += amps[h] * std::sin(2 * M_PI * f * (h + 1) * t);
            x.push_back(v * std::min(1.0, t / 0.01) * std::exp(-1.5 * t));
        }
    }
    double top = 0;
    for (double v : x) top = std::max(top, std::abs(v));
    std::mt19937 rng(3);
    std::normal_distribution<double> n(0, noise > 0 ? noise : 1);
    for (double& v : x) v = 0.4 * v / top + (noise > 0 ? n(rng) : 0.0);
    return x;
}

}  // namespace

int main() {
    // Las cuerdas al aire, de la más grave del bajo de cinco a la más aguda del violín: cada cuadro, a menos de
    // una décima de cent
    struct { double f1, b; } strings[] = {{30.868, 8e-5}, {41.203, 5e-5}, {82.407, 1e-4}, {146.832, 1e-4},
                                           {195.998, 2e-5}, {329.628, 3e-4}, {440.0, 5e-5}, {659.255, 5e-5}};
    Detector det;
    det.rate = RATE;
    for (auto s : strings) {
        double w = worst(errors(string(s.f1, 1.2, RATE, s.b, 20, 1.0, 40, 0.5, unsigned(s.f1)), s.f1, det));
        if (w >= 0.1) std::fprintf(stderr, "string %g: %g cents\n", s.f1, w);
        CHECK(w < 0.1);
    }
    // Una fundamental débil (un micrófono pequeño) y una que falta
    for (double f1 : {41.203, 82.407, 196.0}) CHECK(worst(errors(string(f1, 1.2, RATE, 1e-4, 20, 0.02), f1, det)) < 0.1);
    CHECK(worst(errors(string(55.0, 1.2, RATE, 0.0, 20, 0.0), 55.0, det)) < 0.2);
    // La inarmonicidad se ajusta y no sesga
    {
        auto x = string(82.407, 1.2, RATE, 5e-4);
        size_t h = size_t(det.history());
        Estimate e = det.analyze(x.data() + x.size() - h, h);
        CHECK(std::abs(cents(e.frequency, 82.407)) < 0.1);
        CHECK_NEAR(e.inharmonicity, 5e-4, 5e-4 * 0.15);
        CHECK(e.partials.size() >= 8);
    }
    // Un segundo armónico fuerte no es un error de octava
    {
        std::vector<double> x(RATE);
        for (int i = 0; i < RATE; ++i) {
            double t = double(i) / RATE;
            x[size_t(i)] = 0.2 * std::sin(2 * M_PI * 110 * t) + 0.8 * std::sin(2 * M_PI * 220 * t + 1.0) +
                           0.3 * std::sin(2 * M_PI * 330 * t);
        }
        CHECK(std::abs(cents(det.analyze(x.data(), x.size()).frequency, 110.0)) < 0.05);
    }
    // Una senoidal pura, exacta
    for (double f : {31.0, 100.0, 440.0 * std::pow(2, 0.37 / 1200), 1000.0}) {
        auto x = sine(f, RATE);
        CHECK(std::abs(cents(det.analyze(x.data(), x.size()).frequency, f)) < 0.01);
    }
    // Otras frecuencias de muestreo
    for (int rate : {44100, 96000}) {
        Detector d;
        d.rate = rate;
        auto x = string(110.0, 1.0, rate);
        size_t h = size_t(d.history());
        CHECK(std::abs(cents(d.analyze(x.data() + x.size() - h, h).frequency, 110.0)) < 0.1);
    }
    // El silencio, lo muy bajo y el ruido no tienen altura
    {
        std::vector<double> zero(size_t(det.history()), 0.0);
        CHECK(!det.analyze(zero.data(), zero.size()).found());
        CHECK(det.analyze(zero.data(), zero.size()).level < -1e299);
        auto quiet = string(110.0, 1.0, RATE, 1e-4, 20, 1.0, 1e9);
        for (double& v : quiet) v *= 1e-4;
        CHECK(!det.analyze(quiet.data() + quiet.size() - zero.size(), zero.size()).found());
        CHECK(!det.analyze(nullptr, 0).found());
        std::mt19937 rng(5);
        std::normal_distribution<double> n(0, 0.1);
        int found = 0;
        for (int k = 0; k < 10; ++k) {
            std::vector<double> noise(zero.size());
            for (double& v : noise) v = n(rng);
            found += det.analyze(noise.data(), noise.size()).found();
        }
        CHECK(found == 0);
    }
    // El NSDF de una senoidal tiene su pico en el período; el nivel; los tamaños de los cuadros
    {
        auto x = sine(100, 4800, RATE, 1.0, 0.0);
        auto n = nsdf(x, 600);
        CHECK_NEAR(n[0], 1.0, 1e-9);
        size_t best = 100;
        for (size_t i = 100; i < n.size(); ++i) if (n[i] > n[best]) best = i;
        CHECK(best == 480);
        std::vector<double> ones(100, 1.0), tenth(100, 0.1);
        CHECK_NEAR(level_db(ones.data(), 100), 0.0, 1e-9);
        CHECK_NEAR(level_db(tenth.data(), 100), -20.0, 1e-9);
        Detector d;
        d.rate = 48000;
        d.fmin = 40;
        CHECK(d.fine_size(1000) == MIN_FINE);
        CHECK(d.fine_size(40) == 19200);
        CHECK(d.history() >= d.coarse_size());
    }
    // Sin un cuadro fino entero, ninguna altura (en vez de una mala)
    {
        auto x = string(110.0);
        size_t fine = size_t(det.fine_size(110.0));
        CHECK(!det.analyze(x.data() + x.size() - (fine - 100), fine - 100).found());
        CHECK(det.analyze(x.data() + x.size() - fine, fine).found());
    }
    // Los armónicos impares débiles no suben una octava
    {
        std::mt19937 rng(1);
        std::uniform_real_distribution<double> phase(0, 6);
        std::normal_distribution<double> noise(0, 1e-4);
        std::vector<double> x(RATE, 0.0);
        double f = 82.41;
        for (int h = 1; h <= 12; ++h) {
            double a = (h % 2 == 0 ? 1.0 : 0.06) / h, p = phase(rng);
            for (int i = 0; i < RATE; ++i) x[size_t(i)] += a * std::sin(2 * M_PI * h * f * i / RATE + p);
        }
        double top = 0;
        for (double v : x) top = std::max(top, std::abs(v));
        for (double& v : x) v = 0.4 * v / top + noise(rng);
        Detector d;
        d.rate = RATE;
        d.fmin = 50;
        d.fmax = 700;
        CHECK(std::abs(cents(d.analyze(x.data(), x.size()).frequency, f)) < 0.1);
    }
    // El filtro paso alto no mueve la fase de lo que está por encima
    {
        std::vector<double> x(48000), clean(48000);
        for (size_t i = 0; i < x.size(); ++i) {
            double t = double(i) / RATE;
            clean[i] = std::sin(2 * M_PI * 440 * t);
            x[i] = clean[i] + 0.5 * std::sin(2 * M_PI * 3 * t) + 0.3;
        }
        auto y = highpass(x, RATE, 30.0);
        double w = 0;
        for (size_t i = 2000; i < x.size() - 2000; ++i) w = std::max(w, std::abs(y[i] - clean[i]));
        CHECK(w < 0.02);
    }

    // --- seguir la altura, partir en notas, afinar, el espectro
    {
        std::vector<Part> parts = {{55, 0.5, 7}, {57, 0.5, -12}, {59, 0.3, 0}, {60, 0.7, 20}, {40, 0.6, 0},
                                   {28, 0.8, -5}, {84, 0.5, 3}};
        auto x = melody(parts);
        double length = double(x.size()) / 44100;
        std::atomic<double> progress{0.0};
        for (int threads : {1, 4}) {
            auto t = track(x, 44100, 0.0, 0.0, length, HOP, &progress, nullptr, threads);
            CHECK(t && t->found() && t->times.size() == t->hz.size());
            CHECK(progress.load() == 1.0);
            CHECK(t->notes.size() == parts.size());
            double start = 0;
            for (size_t i = 0; i < std::min(parts.size(), t->notes.size()); ++i) {
                auto [midi, off] = notes::nearest(t->notes[i].hz);
                CHECK(midi == parts[i].midi);
                CHECK_NEAR(off, parts[i].cents, 0.2);
                CHECK(t->notes[i].start >= start - 0.05 && t->notes[i].start <= start + 0.15);
                CHECK(t->notes[i].end <= start + parts[i].seconds + 0.05);
                start += parts[i].seconds;
            }
        }
        // Un trozo que empieza en el segundo 10 de la grabación, seguido del 10,5 al 11,5
        auto y = melody({{57, 2.5, 0}});
        auto t = track(y, 44100, 10.0, 10.5, 11.5);
        CHECK(t && t->start == 10.5 && t->end == 11.5);
        CHECK(t->times.front() >= 10.49 && t->times.back() <= 11.51);
        CHECK(t->notes.size() == 1 && notes::nearest(t->notes[0].hz).first == 57);
        // Detenido, nada; el silencio, sin altura
        std::atomic<bool> cancel{true};
        CHECK(!track(y, 44100, 0.0, 0.0, 1.0, HOP, nullptr, &cancel));
        auto quiet = track(std::vector<double>(44100, 0.0), 44100, 0.0, 0.0, 1.0);
        CHECK(quiet && !quiet->found() && quiet->notes.empty());
        // La cola baja (50 dB menos) no cuenta
        auto loud = melody({{57, 0.6, 0}});
        auto soft = melody({{64, 0.6, 0}}, 44100, 0.0);
        for (double v : soft) loud.push_back(v * std::pow(10, -50.0 / 20));
        auto tail = track(loud, 44100, 0.0, 0.0, double(loud.size()) / 44100);
        CHECK(tail && tail->notes.size() == 1 && notes::nearest(tail->notes[0].hz).first == 57);
    }
    // Partir en notas: los valores sueltos, el vibrato, los huecos
    {
        std::vector<double> times, hz;
        for (int i = 0; i < 100; ++i) times.push_back(i * 0.02);
        hz.assign(100, 220.0);
        hz[10] = hz[11] = 440.0;
        for (int i = 20; i < 50; ++i) hz[size_t(i)] = 220 * std::pow(2, 30 * std::sin((i - 20) / 3.0) / 1200);
        hz[50] = hz[51] = 0.0;
        for (int i = 70; i < 75; ++i) hz[size_t(i)] = 0.0;
        for (int i = 75; i < 100; ++i) hz[size_t(i)] = 330.0;
        auto found = split(times, hz);
        CHECK(found.size() == 2);
        if (found.size() == 2) {
            CHECK(found[0].start == 0 && std::abs(found[0].end - times[69]) < 1e-9);
            CHECK(std::abs(found[0].hz / 220.0 - 1) < 0.01 && std::abs(found[1].hz - 330.0) < 1e-9);
        }
        CHECK(split({0, 0.02, 0.04, 0.06}, {220, 220, 220, 220}).empty());
    }
    // Afinar a centésimas de cent
    {
        auto x = string(146.832 * std::pow(2, -13.0 / 1200), 1.0, RATE, 1e-4, 20, 1.0, 40, 0.5, 2);
        CHECK_NEAR(cents(sharpen(x, RATE, 146.0), 146.832), -13, 0.05);
        CHECK(sharpen(x, RATE, 146.832 * 1.2) == 0.0);
        CHECK(sharpen(std::vector<double>(100, 0.0), RATE, 146.0) == 0.0);
    }
    // El espectro del panel y sus picos
    {
        std::mt19937 rng(0);
        std::normal_distribution<double> noise(0, 0.001);
        std::vector<double> x(44100);
        for (size_t i = 0; i < x.size(); ++i) {
            double t = double(i) / 44100;
            x[i] = std::sin(2 * M_PI * 220 * t) + 0.3 * std::sin(2 * M_PI * 660 * t) + noise(rng);
        }
        auto [mag, bin_hz] = notes::spectrum(x, 44100);
        auto [freqs, levels] = spectrum_points(mag, bin_hz);
        CHECK(freqs.size() == 300 && levels.size() == 300);
        CHECK_NEAR(*std::max_element(levels.begin(), levels.end()), 0.0, 0.5);
        CHECK(freqs.front() > SPECTRUM_LOW && freqs.back() < SPECTRUM_HIGH);
        auto peaks = named_peaks(mag, bin_hz);
        CHECK(peaks.size() >= 2);
        if (peaks.size() >= 2) {
            CHECK(std::lround(peaks[0].first) == 220 && std::lround(peaks[1].first) == 660);
            CHECK_NEAR(peaks[1].second, 20 * std::log10(0.3), 1.0);
        }
    }
    return finish();
}
