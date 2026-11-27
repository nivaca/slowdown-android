// SPDX-License-Identifier: GPL-3.0-or-later
// El puente entre Kotlin (Engine.kt) y el motor: un solo reproductor para toda la aplicación.
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <thread>
#include <vector>
#include <memory>
#include <mutex>
#include <string>

#include "decoder.h"
#include "engine.h"
#include "exporter.h"
#include "notes.h"
#include "output.h"
#include "pitch.h"

using namespace slowdown;

namespace {

std::mutex mutex;  // abrir y cerrar, de a uno
Player* player() {
    static Player instance(std::make_unique<AAudioOutput>());
    return &instance;
}
std::unique_ptr<Decoder> decoder;

std::shared_ptr<Audio> audio() { return player()->audio(); }
std::unique_ptr<Export> job;  // la exportación en curso, o la última

// Las cinco ganancias del ecualizador, de un int[] de Kotlin (las que falten, 0)
Gains gains_of(JNIEnv* env, jintArray array) {
    Gains gains{};
    if (!array) return gains;
    jsize n = std::min<jsize>(env->GetArrayLength(array), EQ_BANDS);
    env->GetIntArrayRegion(array, 0, n, gains.data());
    return gains;
}

// Los cuadros de A a B (segundos) de AUDIO, en un solo canal (la media de todos), en double; los que ya están.
std::vector<double> mono(const Audio& audio, double a, double b) {
    int64_t start = std::max<int64_t>(0, int64_t(a * audio.rate)), end = int64_t(b * audio.rate);
    if (end <= start) return {};
    std::vector<float> frames(size_t((end - start) * audio.channels));
    int64_t got = audio.read(start, end, frames.data());
    std::vector<double> out(size_t(std::max<int64_t>(0, got)));
    for (size_t i = 0; i < out.size(); ++i) {
        double sum = 0;
        for (int c = 0; c < audio.channels; ++c) sum += frames[i * size_t(audio.channels) + size_t(c)];
        out[i] = sum / audio.channels;
    }
    return out;
}

jdoubleArray array(JNIEnv* env, const std::vector<double>& values) {
    jdoubleArray out = env->NewDoubleArray(jsize(values.size()));
    env->SetDoubleArrayRegion(out, 0, jsize(values.size()), values.data());
    return out;
}

std::atomic<double> tracked{0.0};  // el avance del seguimiento de la altura en curso
// Cada seguimiento con su propia señal de parar: uno detenido no vuelve a andar porque empiece otro
std::mutex tracking_mutex;
std::shared_ptr<std::atomic<bool>> stop_tracking;

}  // namespace

#define FN(type, name) extern "C" JNIEXPORT type JNICALL Java_io_github_nivaca_slowdown_Engine_##name

FN(jstring, nativeOpen)(JNIEnv* env, jobject, jint fd, jlong offset, jlong length) {
    std::lock_guard<std::mutex> guard(mutex);
    player()->unload();
    decoder.reset();
    std::string error;
    decoder = Decoder::open(fd, offset, length, error);
    if (!decoder) return env->NewStringUTF(error.c_str());
    if (!player()->load(decoder->audio())) return env->NewStringUTF("output");
    return nullptr;
}

FN(void, nativeClose)(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> guard(mutex);
    player()->unload();
    decoder.reset();
}

FN(jint, rate)(JNIEnv*, jobject) { auto a = audio(); return a ? a->rate : 0; }
FN(jint, channels)(JNIEnv*, jobject) { auto a = audio(); return a ? a->channels : 0; }
FN(jlong, decoded)(JNIEnv*, jobject) { auto a = audio(); return a ? a->decoded() : 0; }
FN(jboolean, done)(JNIEnv*, jobject) { auto a = audio(); return a && a->done(); }
FN(jboolean, failed)(JNIEnv*, jobject) { auto a = audio(); return a && a->failed(); }
FN(jfloat, loudest)(JNIEnv*, jobject) { auto a = audio(); return a ? a->loudest() : 0.0f; }
FN(jdouble, duration)(JNIEnv*, jobject) { return player()->duration(); }

FN(void, peaks)(JNIEnv* env, jobject, jdouble start, jdouble fpp, jfloatArray out) {
    auto a = audio();
    jsize size = env->GetArrayLength(out);
    jfloat* values = env->GetFloatArrayElements(out, nullptr);
    if (a) a->peaks(start, fpp, size / 2, values);
    else std::fill(values, values + size, 0.0f);
    env->ReleaseFloatArrayElements(out, values, 0);
}

FN(void, play)(JNIEnv*, jobject, jint beats, jdouble bpm, jdouble offset) { player()->play(beats, bpm, offset); }
FN(void, pause)(JNIEnv*, jobject) { player()->pause(); }
FN(void, stop)(JNIEnv*, jobject) { player()->stop(); }
FN(void, seek)(JNIEnv*, jobject, jdouble seconds) { player()->seek(seconds); }
FN(jboolean, playing)(JNIEnv*, jobject) { return player()->playing(); }
FN(jboolean, takeEnded)(JNIEnv*, jobject) { return player()->take_ended(); }
FN(jdouble, position)(JNIEnv*, jobject) { return player()->position(); }

FN(void, setSpeed)(JNIEnv*, jobject, jdouble speed) { player()->set_speed(speed); }
FN(void, setPitch)(JNIEnv*, jobject, jdouble semitones) { player()->set_pitch(semitones); }
FN(void, setFormants)(JNIEnv*, jobject, jboolean on) { player()->set_formants(on); }
FN(void, setQuality)(JNIEnv*, jobject, jint quality) { player()->set_quality(quality); }
FN(void, setHearing)(JNIEnv*, jobject, jint channels, jint filter) { player()->set_hearing(channels, filter); }
FN(void, setEqualizer)(JNIEnv* env, jobject, jintArray gains) {
    player()->set_equalizer(gains_of(env, gains));
}
FN(void, setVolume)(JNIEnv*, jobject, jdouble volume) { player()->set_volume(volume); }

FN(void, setLoop)(JNIEnv*, jobject, jdouble start, jdouble end) {
    if (start < 0) player()->set_loop(std::nullopt);
    else player()->set_loop(std::make_pair(start, end));
}

FN(jboolean, looping)(JNIEnv*, jobject) { return player()->loop().has_value(); }

// El pulso que suena en una cuenta previa, por 100, más cuántos son; -1 si no hay cuenta.
FN(jint, counting)(JNIEnv*, jobject) {
    auto c = player()->counting();
    return c ? c->first * 100 + c->second : -1;
}

// La exportación: empieza en un hilo; su avance (0 a 1), si terminó, su error, cancelarla
FN(jstring, exportStart)(JNIEnv* env, jobject, jint fd, jint format, jdouble start, jdouble end, jdouble speed,
                         jdouble pitch, jboolean formants, jint quality, jint channels, jint filter, jintArray eq, jdouble gain) {
    auto a = audio();
    if (!a) return env->NewStringUTF("no file");
    job.reset();
    ExportSettings s;
    s.format = format;
    s.start = start;
    s.end = end;
    s.speed = speed;
    s.pitch = pitch;
    s.formants = formants;
    s.quality = quality;
    s.channels = channels;
    s.filter = filter;
    s.eq = gains_of(env, eq);
    s.gain = gain;
    job = start_export(a, fd, s);
    return nullptr;
}
FN(jdouble, exportProgress)(JNIEnv*, jobject) { return job ? job->progress() : 0.0; }
FN(jboolean, exportDone)(JNIEnv*, jobject) { return !job || job->done(); }
FN(jstring, exportError)(JNIEnv* env, jobject) {
    return job && job->done() && !job->error().empty() ? env->NewStringUTF(job->error().c_str()) : nullptr;
}
FN(void, exportCancel)(JNIEnv*, jobject) { if (job) job->cancel(); }
FN(void, exportRelease)(JNIEnv*, jobject) { job.reset(); }

FN(jdouble, maxEarlier)(JNIEnv*, jobject, jint rate, jdouble bpm) { return max_earlier(rate, bpm); }

// --- las notas (notes.h, pitch.h)

// La nota principal de A a B segundos y su espectro: [hz (0: ninguna), midi, cents, n, otras × n,
// puntos, Hz × puntos, dB × puntos, picos, (Hz, dB) × picos]; null si es demasiado corto.
FN(jdoubleArray, findNote)(JNIEnv* env, jobject, jdouble a, jdouble b, jdouble a4) {
    auto audio_ = audio();
    if (!audio_) return nullptr;
    std::vector<double> x = mono(*audio_, a, b);
    if (double(x.size()) < notes::MIN_SECONDS * audio_->rate) return nullptr;
    std::vector<double> out;
    auto found = notes::find(x, audio_->rate, a4);
    out.push_back(found ? found->hz : 0.0);
    out.push_back(found ? found->midi : 0);
    out.push_back(found ? found->cents : 0.0);
    out.push_back(found ? double(found->others.size()) : 0.0);
    if (found) for (int m : found->others) out.push_back(m);
    auto [mag, bin_hz] = notes::spectrum(x, audio_->rate);
    bool any = std::any_of(mag.begin(), mag.end(), [](double m) { return m > 0; });
    if (any) {
        auto [freqs, levels] = pitch::spectrum_points(mag, bin_hz);
        out.push_back(double(freqs.size()));
        out.insert(out.end(), freqs.begin(), freqs.end());
        out.insert(out.end(), levels.begin(), levels.end());
        auto peaks = pitch::named_peaks(mag, bin_hz);
        out.push_back(double(peaks.size()));
        for (auto [hz, db] : peaks) {
            out.push_back(hz);
            out.push_back(db);
        }
    } else {
        out.push_back(0);
        out.push_back(0);
    }
    return array(env, out);
}

// La altura de A a B segundos (bloquea: se llama desde un hilo): [inicio, fin, n, tiempos × n, Hz × n, notas,
// (inicio, fin, Hz) × notas]; null si se detuvo.
FN(jdoubleArray, trackPitch)(JNIEnv* env, jobject, jdouble a, jdouble b) {
    auto audio_ = audio();
    if (!audio_) return nullptr;
    tracked = 0.0;
    auto stop = std::make_shared<std::atomic<bool>>(false);
    {
        std::lock_guard<std::mutex> guard(tracking_mutex);
        if (stop_tracking) *stop_tracking = true;  // (el de antes, si aún anda)
        stop_tracking = stop;
    }
    double rate = audio_->rate;
    // (con lo de antes del trozo que piden los primeros cuadros, y algo después, para los últimos)
    double offset = std::max(0.0, a - pitch::detector(rate).history() / rate);
    std::vector<double> x = mono(*audio_, offset, b + 0.5);
    int threads = int(std::max(1u, std::thread::hardware_concurrency()));
    auto t = pitch::track(x, rate, offset, a, b, pitch::HOP, &tracked, stop.get(), threads);
    if (!t) return nullptr;
    std::vector<double> out = {t->start, t->end, double(t->times.size())};
    out.insert(out.end(), t->times.begin(), t->times.end());
    out.insert(out.end(), t->hz.begin(), t->hz.end());
    out.push_back(double(t->notes.size()));
    for (const auto& n : t->notes) {
        out.push_back(n.start);
        out.push_back(n.end);
        out.push_back(n.hz);
    }
    return array(env, out);
}
FN(jdouble, trackProgress)(JNIEnv*, jobject) { return tracked.load(); }
FN(void, trackCancel)(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> guard(tracking_mutex);
    if (stop_tracking) *stop_tracking = true;
}

FN(void, setTone)(JNIEnv*, jobject, jint midi, jint cents, jint chord, jint timbre, jint volume, jdouble a4,
                  jboolean on) {
    notes::ToneSettings t;
    t.midi = midi;
    t.cents = cents;
    t.chord = chord;
    t.timbre = timbre;
    t.volume = volume;
    t.a4 = a4;
    t.on = on;
    player()->set_tone(t);
}
