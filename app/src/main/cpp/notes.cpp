// SPDX-License-Identifier: GPL-3.0-or-later
// Las notas (notes.h): la nota de un trozo y el tono de referencia, del notes.py de py-slowdown.
#include "notes.h"

#include <algorithm>
#include <cmath>
#include <numeric>

#include "pitch.h"

namespace slowdown {
namespace notes {

namespace {

constexpr double PI = 3.14159265358979323846;

// El pico más alto cerca de la banda CENTER (a RADIUS bandas), afinado con una parábola: (banda, altura).
std::pair<double, double> peak(const std::vector<double>& mag, double center, double radius) {
    long low = std::max(1L, long(center - radius));
    long high = std::min(long(mag.size()) - 2, long(std::ceil(center + radius)));
    if (high < low) return {center, 0.0};
    long i = low;
    for (long k = low; k <= high; ++k) if (mag[size_t(k)] > mag[size_t(i)]) i = k;
    double a = std::log(mag[size_t(i - 1)] + 1e-12), b = std::log(mag[size_t(i)] + 1e-12),
           c = std::log(mag[size_t(i + 1)] + 1e-12);
    double shift = a - 2 * b + c < 0 ? 0.5 * (a - c) / (a - 2 * b + c) : 0.0;
    return {double(i) + std::clamp(shift, -0.5, 0.5), mag[size_t(i)]};
}

// Las otras notas que destacan, a lo sumo tres: cada nota, con lo más que suma a medio semitono de ella; cuentan
// las que suman más que sus vecinas y al menos la mitad que la principal, sin las vecinas de esta ni las que son
// armónicos suyos (o ella armónico de ellas), ni las octavas de otra ya elegida.
std::vector<int> others(const std::vector<double>& salience, size_t best, int main) {
    const int count = HIGHEST - LOWEST + 1;
    std::vector<double> per_note(size_t(count), 0.0);
    for (int m = 0; m < count; ++m) {
        int centre = (LOWEST + m) * 10 - LOWEST * 10;  // (el índice de la nota en los pasos de diez cents)
        double top = -1e300;
        for (int k = centre - 5; k <= centre + 5; ++k) {
            if (k >= 0 && k < int(salience.size())) top = std::max(top, salience[size_t(k)]);
        }
        per_note[size_t(m)] = top;
    }
    static const int RELATED[] = {-25, -24, -23, -19, -13, -12, -11, -1, 1, 12, 19, 24, 28};
    std::vector<int> order(static_cast<size_t>(count));
    std::iota(order.begin(), order.end(), 0);
    // (de la más fuerte a la más débil; entre iguales, la más aguda primero, como argsort()[::-1])
    std::stable_sort(order.begin(), order.end(), [&](int a, int b) { return per_note[size_t(a)] < per_note[size_t(b)]; });
    std::reverse(order.begin(), order.end());
    std::vector<int> found;
    for (int i : order) {
        if (per_note[size_t(i)] < salience[best] * 0.5 || found.size() == 3) break;
        if ((i > 0 && per_note[size_t(i)] < per_note[size_t(i - 1)]) ||
            (i < count - 1 && per_note[size_t(i)] < per_note[size_t(i + 1)])) continue;
        int midi = LOWEST + i;
        bool related = midi == main;
        for (int d : RELATED) if (midi == main + d) related = true;
        for (int f : found) if (std::abs(midi - f) == 12 || std::abs(midi - f) == 24) related = true;
        if (!related) found.push_back(midi);
    }
    return found;
}

}  // namespace

double frequency(double midi, double a4) { return a4 * std::pow(2.0, (midi - 69) / 12); }

std::pair<int, double> nearest(double hz, double a4) {
    double exact = 69 + 12 * std::log2(hz / a4);
    int midi = int(std::nearbyint(exact));
    return {midi, (exact - midi) * 100};
}

std::pair<std::vector<double>, double> spectrum(const std::vector<double>& x, int rate) {
    int size = 1 << std::max(10, int(std::ceil(std::log2(rate * 0.37))));  // (16384 a 44,1 kHz: unos 2,7 Hz)
    std::vector<double> mono = x;
    if (mono.size() < size_t(size)) mono.resize(size_t(size), 0.0);
    long hop = size / 2;
    std::vector<long> starts;
    for (long s = 0; s <= long(mono.size()) - size; s += hop) starts.push_back(s);
    if (starts.size() > size_t(MAX_WINDOWS)) {
        starts.clear();
        for (int i = 0; i < MAX_WINDOWS; ++i) starts.push_back(long(double(mono.size() - size_t(size)) * i / (MAX_WINDOWS - 1)));
    }
    std::vector<double> window(static_cast<size_t>(size));
    for (int i = 0; i < size; ++i) window[size_t(i)] = 0.5 - 0.5 * std::cos(2 * PI * i / (size - 1));
    std::vector<double> power(size_t(size / 2 + 1), 0.0), frame(static_cast<size_t>(size)), re, im;
    for (long start : starts) {
        for (int i = 0; i < size; ++i) frame[size_t(i)] = mono[size_t(start + i)] * window[size_t(i)];
        pitch::rfft(frame.data(), frame.size(), size, re, im);
        for (size_t k = 0; k < power.size(); ++k) power[k] += re[k] * re[k] + im[k] * im[k];
    }
    for (double& p : power) p = std::sqrt(p / double(starts.size()));
    return {power, double(rate) / size};
}

std::optional<Found> find(const std::vector<double>& x, int rate, double a4) {
    if (double(x.size()) < MIN_SECONDS * rate) return std::nullopt;
    auto [mag, bin_hz] = spectrum(x, rate);
    double quiet = 1e-6 * std::sqrt(double(x.size()));
    if (!std::any_of(mag.begin(), mag.end(), [&](double m) { return m > quiet; })) return std::nullopt;
    // Lo que se suma de cada banda: la raíz de su altura, menos el ruido de fondo de alrededor (la media de 64
    // bandas, como numpy.convolve(…, "same")): así cuentan los picos, y no el bajo ancho de una mezcla.
    size_t len = mag.size();
    std::vector<double> level(len), sums(len + 1, 0.0), clean(len);
    for (size_t k = 0; k < len; ++k) {
        level[k] = std::sqrt(mag[k]);
        sums[k + 1] = sums[k] + level[k];
    }
    for (size_t k = 0; k < len; ++k) {
        long a = std::max(0L, long(k) - 32), b = std::min(long(len), long(k) + 32);
        double floor = (sums[size_t(b)] - sums[size_t(a)]) / 64;
        clean[k] = std::max(level[k] - floor, 0.0);
    }
    const int steps = (HIGHEST - LOWEST) * 10 + 1;  // MIDI, de diez en diez cents
    std::vector<double> f0s(static_cast<size_t>(steps)), salience(static_cast<size_t>(steps), 0.0);
    for (int i = 0; i < steps; ++i) f0s[size_t(i)] = frequency(LOWEST + i / 10.0, a4);
    double nyquist = rate / 2.0 * 0.9;
    for (int h = 1; h <= HARMONICS; ++h) {
        double weight = 1 / std::pow(double(h), 0.8);
        for (int i = 0; i < steps; ++i) {
            double f = f0s[size_t(i)] * h;
            if (f > nyquist) continue;
            double bins = f / bin_hz;
            double radius = std::max(1.0, bins * (std::pow(2.0, 1.0 / 48) - 1));  // (un cuarto de semitono)
            long lo = std::clamp(long(bins - radius), 0L, long(len) - 1);
            long hi = std::clamp(long(std::ceil(bins + radius)) + 1, 1L, long(len));
            double value = 0;
            for (long k = lo; k < hi; ++k) value = std::max(value, clean[size_t(k)]);
            salience[size_t(i)] += value * weight;
        }
    }
    size_t best = size_t(std::max_element(salience.begin(), salience.end()) - salience.begin());
    if (salience[best] <= 0) return std::nullopt;
    double f0 = f0s[best];
    // La frecuencia exacta, en el pico de uno de sus cuatro primeros armónicos: el más fuerte.
    double hz = 0, height = -1;
    for (int h = 1; h <= 4; ++h) {
        if (f0 * h >= nyquist) continue;
        double center = f0 * h / bin_hz;
        auto [where, tall] = peak(mag, center, std::max(1.0, center * 0.03));
        if (tall > height) {
            height = tall;
            hz = where * bin_hz / h;
        }
    }
    // Y más exacta aún, con el ajuste de sus armónicos que viene de py-tuner, si lo hay.
    if (double sharp = pitch::sharpen(x, rate, hz); sharp > 0) hz = sharp;
    Found found;
    found.hz = hz;
    std::tie(found.midi, found.cents) = nearest(hz, a4);
    found.others = others(salience, best, found.midi);
    return found;
}

// --- el tono de referencia

std::pair<std::vector<double>, std::vector<double>> ToneSettings::partials(int rate) const {
    static const std::vector<std::vector<int>> CHORDS = {{0}, {0, 7}, {0, 12}, {0, 4, 7}, {0, 3, 7}};
    static const std::vector<std::vector<double>> TIMBRES = {
        {1.0},  // una onda senoidal
        {1.0, 0.4, 0.15, 0.06},
        {1.0, 0.6, 0.45, 0.35, 0.28, 0.22, 0.18, 0.15},
    };
    const auto& chord = CHORDS[size_t(std::clamp(this->chord, 0, int(CHORDS.size()) - 1))];
    const auto& timbre = TIMBRES[size_t(std::clamp(this->timbre, 0, int(TIMBRES.size()) - 1))];
    std::vector<double> hz, amps;
    for (int interval : chord) {
        double f = frequency(midi + interval + cents / 100.0, a4);
        for (size_t h = 0; h < timbre.size(); ++h) {
            if (f * double(h + 1) < rate / 2.0 * 0.9) {
                hz.push_back(f * double(h + 1));
                amps.push_back(timbre[h]);
            }
        }
    }
    if (hz.empty()) return {hz, amps};
    double sum = std::accumulate(amps.begin(), amps.end(), 0.0);
    double v = std::clamp(volume, 0, 100) / 100.0;
    double loud = on ? LOUDEST * v * v : 0.0;
    for (double& a : amps) a = a / sum * loud;
    return {hz, amps};
}

void Tone::set(const ToneSettings& settings) {
    std::tie(want_hz_, want_amps_) = settings.partials(rate_);
    pending_ = true;
}

bool Tone::audible() const {
    return std::any_of(amps_.begin(), amps_.end(), [](double a) { return a != 0; });
}

void Tone::render(float* out, int frames, int channels) {
    if (frames <= 0) return;
    auto add = [&](const std::vector<double>& hz, const std::vector<double>& amps, std::vector<double>& phases,
                   int ramp) {  // RAMP: 0 sin rampa, 1 de 0 a 1, -1 de 1 a 0
        for (size_t p = 0; p < hz.size(); ++p) {
            double step = 2 * PI * hz[p] / rate_;
            for (int i = 0; i < frames; ++i) {
                double g = ramp == 0 ? 1.0 : (frames > 1 ? double(i) / (frames - 1) : 1.0);
                if (ramp < 0) g = 1.0 - g;
                float v = float(std::sin(phases[p] + step * i) * amps[p] * g);
                for (int c = 0; c < channels; ++c) out[i * channels + c] += v;
            }
            phases[p] = std::fmod(phases[p] + step * frames, 2 * PI);
        }
    };
    if (!pending_) {
        if (audible()) add(hz_, amps_, phases_, 0);
        return;
    }
    pending_ = false;
    bool same = want_hz_.size() == hz_.size();
    for (size_t i = 0; same && i < hz_.size(); ++i) same = std::abs(want_hz_[i] - hz_[i]) <= 1e-8 + 1e-5 * hz_[i];
    if (same) {
        // La misma nota: solo cambia el volumen, de un extremo del trozo al otro, sin cortar las fases.
        std::vector<double> phases = phases_;
        add(hz_, amps_, phases, -1);
        add(want_hz_, want_amps_, phases_, 1);
        amps_ = want_amps_;
        return;
    }
    // Otra nota: la de antes se apaga mientras la nueva se enciende.
    add(hz_, amps_, phases_, -1);
    hz_ = want_hz_;
    amps_ = want_amps_;
    phases_.assign(hz_.size(), 0.0);
    add(hz_, amps_, phases_, 1);
}

}  // namespace notes
}  // namespace slowdown
