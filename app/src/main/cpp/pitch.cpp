// SPDX-License-Identifier: GPL-3.0-or-later
// La altura de un trozo, cuadro a cuadro (pitch.h): el pitch.py de py-slowdown, que viene de py-tuner.
#include "pitch.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <limits>
#include <map>
#include <memory>
#include <numeric>
#include <thread>

#include "src/common/FFT.h"

namespace slowdown {
namespace pitch {

namespace {

constexpr double PI = 3.14159265358979323846;
constexpr double NO_LEVEL = -1e300;  // el nivel del silencio (-inf en Python)

// Una FFT de Rubber Band por tamaño y por hilo: crearla cuesta (sus tablas), usarla no.
RubberBand::FFT& fft(int size) {
    thread_local std::map<int, std::unique_ptr<RubberBand::FFT>> made;
    auto& f = made[size];
    if (!f) {
        f = std::make_unique<RubberBand::FFT>(size);
        f->initDouble();
    }
    return *f;
}

double median(std::vector<double> v) {
    if (v.empty()) return 0.0;
    size_t mid = v.size() / 2;
    std::nth_element(v.begin(), v.begin() + long(mid), v.end());
    double upper = v[mid];
    if (v.size() % 2) return upper;
    double lower = *std::max_element(v.begin(), v.begin() + long(mid));
    return 0.5 * (lower + upper);
}

double cents_between(double a, double b) { return 1200.0 * std::log2(a / b); }

// numpy.hanning
std::vector<double> hanning(size_t n) {
    std::vector<double> w(n, 1.0);
    if (n > 1) for (size_t i = 0; i < n; ++i) w[i] = 0.5 - 0.5 * std::cos(2 * PI * double(i) / double(n - 1));
    return w;
}

// Una ventana simétrica de Blackman-Harris de cuatro términos: lóbulos laterales a -92 dB, de modo que un
// armónico vecino casi no desplaza el máximo de otro.
std::vector<double> blackman_harris(size_t n) {
    std::vector<double> w(n);
    for (size_t i = 0; i < n; ++i) {
        double k = double(i) * (2 * PI / double(n - 1));
        w[i] = 0.35875 - 0.48829 * std::cos(k) + 0.14128 * std::cos(2 * k) - 0.01168 * std::cos(3 * k);
    }
    return w;
}

std::vector<double> magnitudes(const double* x, size_t n, int size) {
    std::vector<double> re, im;
    rfft(x, n, size, re, im);
    std::vector<double> mag(re.size());
    for (size_t k = 0; k < re.size(); ++k) mag[k] = std::hypot(re[k], im[k]);
    return mag;
}

// La transformada de Y (ya enventanada) en F, y las de T·Y y T²·Y (t: el tiempo centrado, en segundos), en una
// pasada: las exponenciales por recurrencia, empezadas de nuevo cada tanto para que el error no crezca.
void dtft3(const std::vector<double>& y, double rate, double f, std::complex<double>& x0, std::complex<double>& x1,
           std::complex<double>& x2) {
    size_t n = y.size();
    double centre = (double(n) - 1) / 2;
    std::complex<double> s0 = 0, s1 = 0, s2 = 0;
    const double w = -2 * PI * f / rate;
    const std::complex<double> turn = std::polar(1.0, w);
    std::complex<double> e;
    for (size_t k = 0; k < n; ++k) {
        double t = (double(k) - centre) / rate;
        if (k % 256 == 0) e = std::polar(1.0, -2 * PI * f * t);
        double v = y[k];
        s0 += e * v;
        s1 += e * (t * v);
        s2 += e * (t * t * v);
        e *= turn;
    }
    x0 = s0;
    x1 = std::complex<double>(0, -2 * PI) * s1;
    x2 = -4 * PI * PI * s2;
}

// Las frecuencias cerca de GUESSES donde |DTFT(Y)| es más alta, y sus amplitudes: Newton sobre P(f) = |X(f)|²,
// con la primera y la segunda derivada de X en la misma pasada.
void peak_frequencies(const std::vector<double>& y, double rate, const std::vector<double>& guesses,
                      std::vector<double>& freqs, std::vector<double>& amps, int iterations = 4) {
    double max_step = rate / double(y.size());  // un cuarto del lóbulo principal
    freqs = guesses;
    amps.assign(guesses.size(), 0.0);
    for (size_t h = 0; h < guesses.size(); ++h) {
        double& f = freqs[h];
        std::complex<double> x0, x1, x2;
        for (int it = 0; it < iterations; ++it) {
            dtft3(y, rate, f, x0, x1, x2);
            double d1 = 2 * std::real(std::conj(x0) * x1);
            double d2 = 2 * (std::norm(x1) + std::real(std::conj(x0) * x2));
            double step = d2 < 0 ? -d1 / d2 : (d1 > 0 ? max_step : (d1 < 0 ? -max_step : 0.0));
            f += std::clamp(step, -max_step, max_step);
        }
        dtft3(y, rate, f, x0, x1, x2);
        amps[h] = std::abs(x0);
    }
}

// Qué picos cuentan como armónicos: bastante fuertes (FLOOR veces el más fuerte, y sobre NOISE) y aún cerca de
// donde se los buscó (uno que se fue a un cuarto de f0 es otra cosa).
std::vector<bool> plausible(const std::vector<double>& freqs, const std::vector<double>& guesses,
                            const std::vector<double>& amps, double f_guess, double floor, double noise) {
    std::vector<bool> keep(amps.size(), false);
    if (amps.empty()) return keep;
    double top = *std::max_element(amps.begin(), amps.end());
    if (top <= 0) return keep;
    for (size_t i = 0; i < amps.size(); ++i) {
        keep[i] = amps[i] >= top * floor && amps[i] > noise && std::abs(freqs[i] - guesses[i]) < 0.25 * f_guess;
    }
    return keep;
}

// f0 y B a partir de los parciales (n, f_n, A_n), con B ≥ 0; (0, 0) si no se puede.
std::pair<double, double> fit(const std::vector<int>& ns, const std::vector<double>& freqs,
                              const std::vector<double>& amps) {
    if (ns.empty()) return {0.0, 0.0};
    size_t m = ns.size();
    std::vector<double> y(m), w(m);
    for (size_t i = 0; i < m; ++i) {
        y[i] = freqs[i] / ns[i];
        w[i] = std::pow(ns[i] * amps[i], 2);
    }
    if (m >= 3 && *std::max_element(ns.begin(), ns.end()) >= 3) {
        // Al cuadrado, el modelo es lineal sin aproximación alguna: (f_n/n)² = f0² + f0²·B·n², por mínimos
        // cuadrados ponderados (las ecuaciones normales de dos incógnitas).
        double s00 = 0, s01 = 0, s11 = 0, t0 = 0, t1 = 0;
        for (size_t i = 0; i < m; ++i) {
            double n2 = double(ns[i]) * ns[i];
            double y2 = y[i] * y[i];
            s00 += w[i];
            s01 += w[i] * n2;
            s11 += w[i] * n2 * n2;
            t0 += w[i] * y2;
            t1 += w[i] * n2 * y2;
        }
        double det = s00 * s11 - s01 * s01;
        if (det > 1e-300 * std::max(1.0, s00 * s11)) {
            double a = (t0 * s11 - s01 * t1) / det;
            double c = (s00 * t1 - s01 * t0) / det;
            if (a > 0 && c >= 0) {
                double b = c / a;
                if (b < 0.02) return {std::sqrt(a), b};  // (en estas cuerdas B no pasa de unas milésimas)
            }
        }
    }
    // Sin ajuste posible: la media ponderada de f_n/n, sin inarmonicidad.
    double sw = 0, swy = 0;
    for (size_t i = 0; i < m; ++i) {
        sw += w[i];
        swy += w[i] * y[i];
    }
    return {sw > 0 ? swy / sw : 0.0, 0.0};
}

// Lo que cuesta cada lugar de armónico en el que no hay nada (dB de prominencia): el ruido mismo sobresale unos
// 5 o 6 dB de su cuartil, una parcial de verdad mucho más
constexpr double SLOT_COST_DB = 8.0;
constexpr double CLEAR_DB = 12.0;  // a partial this far over its background is clear
constexpr double CANDIDATES[] = {1.0 / 3, 1.0 / 2, 1.0, 2.0, 3.0};
constexpr double SWITCH_DB = 6.0;
constexpr double CONTINUITY_DB = 12.0;
constexpr double UP_PERIODICITY = 0.8;

// Cuánto sobresale cada banda del espectro de X sobre lo que la rodea, en dB, y el ancho de banda
std::pair<std::vector<double>, double> prominence(const double* x, size_t n, double rate, double cap = 40.0) {
    int size = pow2_at_least(2.0 * double(n));
    double mean = n ? std::accumulate(x, x + n, 0.0) / double(n) : 0.0;
    std::vector<double> w = hanning(n), y(n);
    for (size_t i = 0; i < n; ++i) y[i] = (x[i] - mean) * w[i];
    std::vector<double> mag = magnitudes(y.data(), n, size);
    double top = *std::max_element(mag.begin(), mag.end());
    std::vector<double> db(mag.size());
    for (size_t k = 0; k < mag.size(); ++k) db[k] = 20 * std::log10(mag[k] + 1e-12 * (top + 1e-30));
    double df = rate / size;
    return {prominence_db(db, df, cap), df};
}

}  // namespace

int pow2_at_least(double n) {
    int size = 1;
    while (size < n) size <<= 1;
    return size;
}

void rfft(const double* x, size_t n, int size, std::vector<double>& re, std::vector<double>& im) {
    std::vector<double> in(size_t(size), 0.0);
    std::copy(x, x + std::min(n, size_t(size)), in.begin());
    re.assign(size_t(size / 2 + 1), 0.0);
    im.assign(size_t(size / 2 + 1), 0.0);
    fft(size).forward(in.data(), re.data(), im.data());
}

std::vector<double> irfft(const std::vector<double>& re, const std::vector<double>& im, int size) {
    std::vector<double> out(static_cast<size_t>(size));
    fft(size).inverse(re.data(), im.data(), out.data());
    for (double& v : out) v /= size;  // (la de Rubber Band no escala)
    return out;
}

double level_db(const double* x, size_t n) {
    if (!n) return NO_LEVEL;
    double sum = 0;
    for (size_t i = 0; i < n; ++i) sum += x[i] * x[i];
    double rms = std::sqrt(sum / double(n));
    return rms > 0 ? 20 * std::log10(rms) : NO_LEVEL;
}

std::vector<double> nsdf(const std::vector<double>& x, int max_lag) {
    size_t w = x.size();
    int size = pow2_at_least(2.0 * double(w));
    std::vector<double> re, im;
    rfft(x.data(), w, size, re, im);
    for (size_t k = 0; k < re.size(); ++k) {
        re[k] = re[k] * re[k] + im[k] * im[k];
        im[k] = 0;
    }
    std::vector<double> r = irfft(re, im, size);
    // m(τ) con sumas acumuladas: la energía de x[0:w-τ] más la de x[τ:w]
    std::vector<double> sq(w + 1, 0.0);
    for (size_t i = 0; i < w; ++i) sq[i + 1] = sq[i] + x[i] * x[i];
    std::vector<double> out(size_t(max_lag + 1), 0.0);
    for (int lag = 0; lag <= max_lag && size_t(lag) <= w; ++lag) {
        double m = (sq[w - size_t(lag)] - sq[0]) + (sq[w] - sq[size_t(lag)]);
        if (m > 1e-12) out[size_t(lag)] = 2 * r[size_t(lag)] / m;
    }
    return out;
}

std::pair<double, double> coarse_period(const std::vector<double>& x, double rate, double fmin, double fmax,
                                        double k) {
    int lo = std::max(2, int(std::floor(rate / fmax)));
    int hi = int(std::ceil(rate / fmin));
    int len = int(x.size());
    if (hi + 2 >= len / 2 + len / 4) hi = len / 2 + len / 4 - 3;
    if (hi <= lo) return {0.0, 0.0};
    std::vector<double> n = nsdf(x, hi + 1);
    // Los máximos clave: el más alto de cada tramo positivo de la curva, pasado el primer cruce por cero (antes
    // está el pico trivial de τ = 0).
    int size = int(n.size());
    auto pos = [&](int i) { return n[size_t(i)] > 0; };
    int first_neg = 0;
    while (first_neg < size && pos(first_neg)) ++first_neg;
    if (first_neg == size) return {0.0, 0.0};
    std::vector<int> peaks;
    int i = first_neg;
    int end = size - 1;
    while (i < end) {
        while (i < end && !pos(i)) ++i;
        if (i >= end) break;
        int j = i, best = i;
        while (j < end && pos(j)) {
            if (n[size_t(j)] > n[size_t(best)]) best = j;
            ++j;
        }
        if (j >= end && pos(j - 1)) {
            if (best < end - 1) peaks.push_back(best);  // (un tramo que no se cierra puede no tener aún su máximo)
            break;
        }
        peaks.push_back(best);
        i = j;
    }
    std::vector<int> kept;
    for (int p : peaks) if (lo <= p && p <= hi && 0 < p && p < end) kept.push_back(p);
    if (kept.empty()) return {0.0, 0.0};
    double top = n[size_t(kept[0])];
    for (int p : kept) top = std::max(top, n[size_t(p)]);
    if (top <= 0) return {0.0, 0.0};
    int chosen = kept[0];
    for (int p : kept) if (n[size_t(p)] >= k * top) { chosen = p; break; }
    // Interpolación parabólica del pico, para un período fraccionario.
    double a = n[size_t(chosen - 1)], b = n[size_t(chosen)], c = n[size_t(chosen + 1)];
    double den = a - 2 * b + c;
    double shift = den < 0 ? 0.5 * (a - c) / den : 0.0;
    double clarity = b - 0.25 * (a - c) * shift;
    return {chosen + shift, std::min(1.0, clarity)};
}

Refined refine(const double* x, size_t n, double rate, double f_guess, int max_harmonics, double floor_db) {
    Refined out;
    if (n < 2 || f_guess <= 0) return out;
    std::vector<double> win = blackman_harris(n);
    double sw = 0, swx = 0;
    for (size_t i = 0; i < n; ++i) {
        sw += win[i];
        swx += win[i] * x[i];
    }
    double mean = swx / sw;
    std::vector<double> y(n);
    for (size_t i = 0; i < n; ++i) y[i] = (x[i] - mean) * win[i];
    int count = int(std::min(double(max_harmonics), std::floor(0.45 * rate / f_guess)));
    if (count < 1) return out;
    double floor = std::pow(10.0, floor_db / 20);
    // El ruido de fondo, en las mismas unidades que |X(f)|: la mediana del espectro, que los pocos armónicos casi
    // no mueven (de la FFT del tamaño potencia de dos más cercano, con ceros detrás). Un pico que no le saque
    // 12 dB es ruido, y con el peso n² de los armónicos altos dañaría el ajuste.
    double noise = 4 * median(magnitudes(y.data(), n, pow2_at_least(double(n))));
    // Primera pasada con los armónicos bajos, donde la inarmonicidad casi no mueve nada; de ahí salen f0 y B para
    // predecir dónde están los altos.
    std::vector<int> low;
    std::vector<double> guesses;
    for (int h = 1; h <= std::min(count, 6); ++h) {
        low.push_back(h);
        guesses.push_back(h * f_guess);
    }
    std::vector<double> freqs, amps;
    peak_frequencies(y, rate, guesses, freqs, amps);
    auto keep = plausible(freqs, guesses, amps, f_guess, floor, noise);
    auto select = [](const auto& values, const std::vector<bool>& mask) {
        std::decay_t<decltype(values)> kept;
        for (size_t i = 0; i < values.size(); ++i) if (mask[i]) kept.push_back(values[i]);
        return kept;
    };
    std::vector<int> ns = select(low, keep);
    std::vector<double> kf = select(freqs, keep), ka = select(amps, keep);
    auto [f0, b] = fit(ns, kf, ka);
    if (f0 > 0 && count > int(low.size())) {
        std::vector<int> all;
        guesses.clear();
        for (int h = 1; h <= count; ++h) {
            all.push_back(h);
            guesses.push_back(h * f0 * std::sqrt(1 + b * h * h));
        }
        peak_frequencies(y, rate, guesses, freqs, amps);
        keep = plausible(freqs, guesses, amps, f_guess, floor, noise);
        ns = select(all, keep);
        kf = select(freqs, keep);
        ka = select(amps, keep);
        std::tie(f0, b) = fit(ns, kf, ka);
    }
    for (size_t i = 0; i < ns.size(); ++i) out.partials.push_back({ns[i], kf[i], ka[i]});
    if (f0 <= 0) return out;
    out.hz = f0 * std::sqrt(1 + b);
    out.b = b;
    return out;
}

std::vector<double> highpass(const std::vector<double>& x, double rate, double corner, int order) {
    size_t n = x.size();
    if (!n) return {};
    int size = pow2_at_least(2.0 * double(n));  // (con ceros detrás, para que el filtro no dé la vuelta)
    std::vector<double> re, im;
    rfft(x.data(), n, size, re, im);
    for (size_t k = 0; k < re.size(); ++k) {
        double f = std::max(double(k) * rate / size, 1e-9);
        double gain = k == 0 ? 0.0 : 1 / std::sqrt(1 + std::pow(corner / f, 2 * order));
        re[k] *= gain;
        im[k] *= gain;
    }
    std::vector<double> out = irfft(re, im, size);
    out.resize(n);
    return out;
}

std::vector<double> prominence_db(const std::vector<double>& db, double df, double cap) {
    int len = int(db.size());
    int half = std::max(4, int(40 / df));
    int step = std::max(1, half / 4);
    // El fondo: el cuartil inferior de las bandas a 40 Hz a cada lado (los bordes repetidos), cada STEP bandas,
    // unido por rectas (como numpy.percentile e interp)
    std::vector<double> centres, background;
    std::vector<double> window(size_t(2 * half + 1));
    double where = 0.25 * (2 * half);
    size_t below = size_t(where);
    double frac = where - double(below);
    for (int c = 0; c < len; c += step) {
        for (int j = -half; j <= half; ++j) window[size_t(j + half)] = db[size_t(std::clamp(c + j, 0, len - 1))];
        std::nth_element(window.begin(), window.begin() + long(below), window.end());
        double v = window[below];
        if (frac > 0) {
            double next = *std::min_element(window.begin() + long(below) + 1, window.end());
            v += frac * (next - v);
        }
        centres.push_back(c);
        background.push_back(v);
    }
    std::vector<double> out(static_cast<size_t>(len));
    size_t seg = 0;
    for (int i = 0; i < len; ++i) {
        while (seg + 1 < centres.size() && centres[seg + 1] <= i) ++seg;
        double bg;
        if (seg + 1 >= centres.size()) bg = background.back();
        else {
            double t = (i - centres[seg]) / (centres[seg + 1] - centres[seg]);
            bg = background[seg] + t * (background[seg + 1] - background[seg]);
        }
        out[size_t(i)] = std::clamp(db[size_t(i)] - bg, 0.0, cap);
    }
    return out;
}

double harmonic_score(const std::vector<double>& prom, double df, double f0, double ceiling) {
    int count = int(std::floor(ceiling / f0));
    if (count < 1) return -std::numeric_limits<double>::infinity();
    int len = int(prom.size());
    auto peak = [&](double f) {
        int lo = int(f * 0.988 / df), hi = int(std::ceil(f * 1.012 / df)) + 1;
        if (lo >= len) return 0.0;
        double best = 0;
        bool any = false;
        for (int i = std::max(lo, 0); i < std::min(hi, len); ++i) {
            best = any ? std::max(best, prom[size_t(i)]) : prom[size_t(i)];
            any = true;
        }
        return best;
    };
    // Cada armónico suma su prominencia menos lo que cuesta un lugar vacío; cada medio armónico resta la suya
    double score = 0;
    for (int n = 1; n <= count; ++n) score += peak(n * f0) - SLOT_COST_DB - peak((n - 0.5) * f0);
    return score;
}

double choose_octave(const std::vector<double>& x, double rate, double guess, double fmin, double fmax,
                     double periods, double prefer, const std::function<double(double)>& periodicity) {
    std::vector<double> options;
    for (double r : CANDIDATES) {
        double f = guess * r;
        if (fmin <= f && f <= fmax && (r <= 1 || !periodicity || periodicity(r) >= UP_PERIODICITY)) options.push_back(f);
    }
    if (options.size() < 2) return guess;
    // Un cuadro con bastantes períodos del candidato más grave, para que sus armónicos se separen.
    double lowest = *std::min_element(options.begin(), options.end());
    size_t size = std::min(x.size(), size_t(std::max(double(MIN_FINE), periods * rate / lowest)));
    auto [prom, df] = prominence(x.data() + (x.size() - size), size, rate);
    // Los armónicos se comparan hasta poco más allá de la parcial clara más alta (y no más de doce del candidato
    // del período): por encima no hay nada que explicar, y un seno no premia a sus múltiplos.
    double top = std::min({5000.0, 0.45 * rate, 12 * guess});
    int last = -1;
    for (int i = 0; i < std::min(int(top / df), int(prom.size())); ++i) if (prom[size_t(i)] >= CLEAR_DB) last = i;
    if (last < 0) return guess;
    double ceiling = std::min(top, 1.1 * last * df);
    auto score = [&](double f) {
        double s = harmonic_score(prom, df, f, ceiling);
        if (prefer > 0 && std::abs(cents_between(f, prefer)) < 60) s += CONTINUITY_DB;
        return s;
    };
    double best = options[0], best_score = score(options[0]);
    for (size_t i = 1; i < options.size(); ++i) {
        double s = score(options[i]);
        if (s > best_score) { best = options[i]; best_score = s; }
    }
    return best_score > score(guess) + SWITCH_DB ? best : guess;
}

int Detector::coarse_size() const { return int(std::ceil(3 * rate / fmin)); }

int Detector::fine_size(double frequency) const {
    return int(std::max(double(MIN_FINE), std::ceil(periods * rate / frequency)));
}

int Detector::history() const { return std::max(coarse_size(), fine_size(fmin)); }

Estimate Detector::analyze(const double* samples, size_t n, double prefer) const {
    Estimate est;
    if (!n) return est;
    size_t recent = std::min(n, size_t(MIN_FINE * 2));
    est.level = level_db(samples + (n - recent), recent);
    if (est.level < min_level || double(n) < 4 * rate / fmax) return est;
    // sin lo que queda bajo el margen (a 0,7 de la nota más grave): la continua y el retumbo
    double mean = std::accumulate(samples, samples + n, 0.0) / double(n);
    std::vector<double> centred(n);
    for (size_t i = 0; i < n; ++i) centred[i] = samples[i] - mean;
    std::vector<double> x = highpass(centred, rate, 0.7 * fmin);
    size_t cs = std::min(n, size_t(coarse_size()));
    std::vector<double> coarse(x.end() - long(cs), x.end());
    double cm = std::accumulate(coarse.begin(), coarse.end(), 0.0) / double(cs);
    for (double& v : coarse) v -= cm;
    auto [period, clarity] = coarse_period(coarse, rate, fmin, fmax);
    est.clarity = clarity;
    if (period <= 0 || clarity < min_clarity) return est;
    // La periodicidad a una fracción del período, del mismo NSDF del paso grueso
    std::vector<double> nn = nsdf(coarse, int(std::ceil(period)) + 2);
    auto at_period = nn[size_t(std::nearbyint(period))];
    auto periodicity = [&](double ratio) {
        int i = int(std::nearbyint(period / ratio));
        if (i < 2) return 0.0;
        double best = nn[size_t(std::max(1, i - 1))];
        for (int j = std::max(1, i - 1); j < std::min(i + 2, int(nn.size())); ++j) best = std::max(best, nn[size_t(j)]);
        return best / std::max(at_period, 1e-9);
    };
    double guess = choose_octave(x, rate, rate / period, fmin, fmax, periods, prefer, periodicity);
    size_t size = size_t(fine_size(guess));
    // Sin un cuadro fino entero la estimación sería pobre: mejor ninguna.
    if (n < size) return est;
    Refined r = refine(x.data() + (n - size), size, rate, guess, max_harmonics);
    // El refinamiento no debe alejarse del período: si lo hace, algo lo engañó, y el cuadro no dice nada.
    if (r.hz <= 0 || std::abs(cents_between(r.hz, guess)) > 60) return est;
    est.frequency = r.hz;
    est.inharmonicity = r.b;
    est.partials = std::move(r.partials);
    return est;
}

Detector detector(double rate) {
    Detector d;
    d.rate = rate;
    d.fmin = LOWEST_HZ;
    d.fmax = HIGHEST_HZ;
    return d;
}

bool Track::found() const {
    return std::any_of(hz.begin(), hz.end(), [](double f) { return f > 0; });
}

namespace {

// Sin los valores sueltos: uno que no tiene al lado (antes o después) otro a menos de JUMP_CENTS.
std::vector<double> without_strays(const std::vector<double>& hz) {
    std::vector<double> out = hz;
    for (size_t i = 0; i < hz.size(); ++i) {
        if (hz[i] <= 0) continue;
        bool near = false;
        for (long j : {long(i) - 1, long(i) + 1}) {
            if (j >= 0 && j < long(hz.size()) && hz[size_t(j)] > 0 &&
                std::abs(cents_between(hz[size_t(j)], hz[i])) <= JUMP_CENTS) near = true;
        }
        if (!near) out[i] = 0.0;
    }
    return out;
}

}  // namespace

std::optional<Track> track(const std::vector<double>& x, double rate, double offset, double start, double end,
                           double hop, std::atomic<double>* progress, const std::atomic<bool>* cancel, int threads) {
    Detector det = detector(rate);
    int steps = std::max(1, int((end - start) / hop) + 1);
    std::vector<double> times(size_t(steps), 0.0), hz(size_t(steps), 0.0), levels(size_t(steps), NO_LEVEL);
    // En trozos de unos dos segundos, que toman a la vez varios hilos (en el teléfono, uno solo tardaría varias
    // veces lo que dura la parte); cada trozo empieza sin preferir la nota de antes. Los hilos piden el trozo
    // siguiente al terminar uno, así que los núcleos lentos no hacen esperar a los rápidos.
    const int PIECE = 100;
    int pieces = (steps + PIECE - 1) / PIECE;
    int workers_count = std::clamp(threads, 1, pieces);
    std::atomic<int> next{0};
    std::atomic<int> done{0};
    std::atomic<bool> stopped{false};
    auto run = [&](int first, int last) {
        double prefer = 0;
        for (int i = first; i < last; ++i) {
            if (cancel && i % 25 == 0 && cancel->load()) { stopped = true; return; }
            // El cuadro fino termina medio cuadro después del instante buscado (su largo, por la altura de antes).
            double centre = start + i * hop;
            long stop = std::min(long(x.size()), long(std::nearbyint((centre - offset) * rate +
                                                                    det.fine_size(prefer > 0 ? prefer : HIGHEST_HZ) / 2.0)));
            stop = std::max(0L, stop);
            long from = std::max(0L, stop - long(det.history()));
            Estimate est = det.analyze(x.data() + from, size_t(stop - from), prefer);
            double f = est.frequency;
            times[size_t(i)] = offset + (double(stop) - det.fine_size(f > 0 ? f : HIGHEST_HZ) / 2.0) / rate;
            hz[size_t(i)] = f;
            levels[size_t(i)] = est.level;
            prefer = f;
            int count = ++done;
            if (progress && count % 10 == 0) progress->store(double(count) / steps);
        }
    };
    auto work = [&] {
        for (int p = next++; p < pieces && !stopped; p = next++) run(p * PIECE, std::min(steps, (p + 1) * PIECE));
    };
    std::vector<std::thread> workers;
    for (int w = 1; w < workers_count; ++w) workers.emplace_back(work);
    work();
    for (auto& w : workers) w.join();
    if (stopped || (cancel && cancel->load())) return std::nullopt;
    double loudest = *std::max_element(levels.begin(), levels.end());
    if (loudest > NO_LEVEL) {
        for (size_t i = 0; i < hz.size(); ++i) if (levels[i] < loudest - QUIET_DB) hz[i] = 0.0;
    }
    hz = without_strays(hz);
    Track t;
    t.start = start;
    t.end = end;
    for (size_t i = 0; i < times.size(); ++i) {
        if (times[i] >= start - hop / 2 && times[i] <= end + hop / 2) {
            t.times.push_back(times[i]);
            t.hz.push_back(hz[i]);
        }
    }
    t.notes = split(t.times, t.hz);
    if (progress) progress->store(1.0);
    return t;
}

std::vector<Note> split(const std::vector<double>& times, const std::vector<double>& hz) {
    std::vector<Note> notes;
    size_t n = times.size();
    std::vector<double> cents(n, std::nan(""));
    for (size_t i = 0; i < n; ++i) if (hz[i] > 0) cents[i] = 1200 * std::log2(hz[i] / 440.0);
    auto close = [&](const std::vector<size_t>& run) {
        if (run.empty() || times[run.back()] - times[run.front()] < MIN_NOTE - 1e-9) return;
        std::vector<double> steady;
        for (size_t i : run) if (times[i] - times[run.front()] >= ATTACK) steady.push_back(hz[i]);
        if (steady.empty()) for (size_t i : run) steady.push_back(hz[i]);
        notes.push_back({times[run.front()], times[run.back()], median(steady)});
    };
    std::vector<size_t> run, pending;
    double last = -std::numeric_limits<double>::infinity();  // el último valor con altura
    for (size_t i = 0; i < n; ++i) {
        if (std::isnan(cents[i])) continue;
        if (!run.empty() && times[i] - last > GAP) {
            close(run);
            run.clear();
            pending.clear();
        }
        last = times[i];
        if (run.empty()) {
            run.push_back(i);
            continue;
        }
        std::vector<double> tail;
        for (size_t k = run.size() > size_t(FOLLOW) ? run.size() - FOLLOW : 0; k < run.size(); ++k) tail.push_back(cents[run[k]]);
        double centre = median(tail);
        if (std::abs(cents[i] - centre) <= JUMP_CENTS) {
            run.push_back(i);
            pending.clear();
            continue;
        }
        // Un salto: si los saltos seguidos coinciden entre sí, empieza otra nota.
        if (!pending.empty() && std::abs(cents[i] - cents[pending.back()]) > JUMP_CENTS) pending.clear();
        pending.push_back(i);
        if (int(pending.size()) >= CONFIRM) {
            close(run);
            run = pending;
            pending.clear();
        }
    }
    close(run);
    return notes;
}

double sharpen(const std::vector<double>& frames, double rate, double guess, int most) {
    if (frames.empty() || guess <= 0) return 0.0;
    double mean = std::accumulate(frames.begin(), frames.end(), 0.0) / double(frames.size());
    long len = long(frames.size());
    long size = long(std::max(double(MIN_FINE), std::ceil(16.0 * rate / guess)));
    if (len < size) {
        if (len < MIN_FINE / 2) return 0.0;
        size = len;
    }
    long count = std::min(long(most), std::max(1L, (len - size) / (size / 2) + 1));
    std::vector<long> starts;
    for (long i = 0; i < count; ++i) starts.push_back(count > 1 ? long(double(len - size) * i / (count - 1)) : 0);
    // Cada cuadro, sin lo que queda bajo el margen: con el filtro de todo el trozo, como py-slowdown, pero aplicado
    // a cada cuadro con un cuarto de segundo a cada lado (en un trozo de minutos, la FFT del trozo entero no
    // cabría en un teléfono); a esa distancia, el filtro ya no se nota.
    long margin = long(std::max(double(size), 0.25 * rate));
    std::vector<std::vector<double>> parts;
    std::vector<double> levels;
    for (long s : starts) {
        long a = std::max(0L, s - margin), b = std::min(len, s + size + margin);
        std::vector<double> piece(size_t(b - a));
        for (long i = a; i < b; ++i) piece[size_t(i - a)] = frames[size_t(i)] - mean;
        piece = highpass(piece, rate, 0.7 * LOWEST_HZ);
        parts.emplace_back(piece.begin() + (s - a), piece.begin() + (s - a + size));
        levels.push_back(level_db(parts.back().data(), size_t(size)));
    }
    double loudest = *std::max_element(levels.begin(), levels.end());
    std::vector<double> found;
    for (size_t k = 0; k < starts.size(); ++k) {
        if (levels[k] < loudest - 30) continue;
        Refined r = refine(parts[k].data(), size_t(size), rate, guess);
        if (r.hz > 0 && !r.partials.empty() && std::abs(cents_between(r.hz, guess)) <= 60) found.push_back(r.hz);
    }
    return found.empty() ? 0.0 : median(found);
}

namespace {

std::vector<double> to_db(const std::vector<double>& mag) {
    double top = *std::max_element(mag.begin(), mag.end());
    std::vector<double> db(mag.size());
    for (size_t k = 0; k < mag.size(); ++k) db[k] = 20 * std::log10(mag[k] + 1e-12 * (top + 1e-30));
    double loudest = *std::max_element(db.begin(), db.end());
    for (double& v : db) v -= loudest;
    return db;
}

}  // namespace

std::pair<std::vector<double>, std::vector<double>> spectrum_points(const std::vector<double>& mag, double bin_hz,
                                                                    int points) {
    std::vector<double> freqs, levels;
    if (mag.empty()) return {freqs, levels};
    std::vector<double> db = to_db(mag);
    double high = std::min(SPECTRUM_HIGH, double(mag.size()) * bin_hz * 0.9);
    // Lo más alto de las bandas que caen en cada punto, de escala logarítmica, para que una parcial estrecha
    // nunca quede entre dos
    std::vector<double> edges(size_t(points + 1));
    for (int i = 0; i <= points; ++i) edges[size_t(i)] = SPECTRUM_LOW * std::pow(high / SPECTRUM_LOW, double(i) / points);
    for (int i = 0; i < points; ++i) {
        long a = long(edges[size_t(i)] / bin_hz);
        long b = std::max(a + 1, long(std::ceil(edges[size_t(i + 1)] / bin_hz)));
        double level = -240.0;
        if (a < long(db.size())) {
            level = db[size_t(a)];
            for (long k = a; k < std::min(b, long(db.size())); ++k) level = std::max(level, db[size_t(k)]);
        }
        freqs.push_back(std::sqrt(edges[size_t(i)] * edges[size_t(i + 1)]));
        levels.push_back(level);
    }
    return {freqs, levels};
}

std::vector<std::pair<double, double>> named_peaks(const std::vector<double>& mag, double bin_hz, int most) {
    std::vector<std::pair<double, double>> kept;
    if (mag.size() < 4) return kept;
    std::vector<double> db = to_db(mag);
    std::vector<double> prom = prominence_db(db, bin_hz);
    long lo = std::max(1L, long(SPECTRUM_LOW / bin_hz));
    long hi = std::min(long(db.size()) - 2, long(SPECTRUM_HIGH / bin_hz));
    std::vector<std::pair<double, double>> found;
    for (long k = lo; k < hi; ++k) {
        size_t i = size_t(k);
        if (prom[i] >= PEAK_DB && db[i] >= db[i - 1] && db[i] > db[i + 1]) {
            // el máximo entre bandas, por una parábola en dB
            double a = db[i - 1], b = db[i], c = db[i + 1];
            double shift = (a - 2 * b + c) < 0 ? 0.5 * (a - c) / (a - 2 * b + c) : 0.0;
            found.push_back({(double(k) + shift) * bin_hz, b});
        }
    }
    std::stable_sort(found.begin(), found.end(), [](const auto& p, const auto& q) { return p.second > q.second; });
    for (const auto& [f, level] : found) {
        bool apart = true;
        for (const auto& g : kept) if (std::abs(cents_between(f, g.first)) <= 50) apart = false;
        if (apart) kept.push_back({f, level});
        if (int(kept.size()) == most) break;
    }
    return kept;
}

}  // namespace pitch
}  // namespace slowdown
