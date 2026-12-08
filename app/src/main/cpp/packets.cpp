// SPDX-License-Identifier: GPL-3.0-or-later
// Opus y AAC decodificados dentro de la aplicación: libopus y faad2, tras un lector
// propio de cada contenedor (WebM/Matroska, Ogg y MP4, también el fragmentado de
// DASH, que es como llegan los audios de YouTube).
//
// Con los códecs de Android cada paquete va y vuelve de otro proceso, y en un Moto
// g55 eso dejaba el AAC y el Opus en unas 7 a 11 veces el tiempo real: la onda de
// una canción tardaba medio minuto en llenarse.
//
// Como FFmpeg en py-slowdown, se quita lo que el codificador pone delante (el
// pre-skip del Opus; en el AAC, la lista de edición «elst» o la etiqueta iTunSMPB)
// y, si el archivo dice su largo, el relleno del final.
#include <neaacdec.h>
#include <unistd.h>
#include <opus_multistream.h>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <deque>

#include "decoder.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "slowdown", __VA_ARGS__)
#else
#include <cstdio>
#define LOG(...) (std::fprintf(stderr, __VA_ARGS__), std::fputc('\n', stderr))
#endif

namespace slowdown {

namespace {

// A block or a box larger than this is not read whole: the file is damaged
constexpr uint64_t MAX_READ = 64u << 20;

uint16_t be16(const uint8_t* p) { return uint16_t(p[0] << 8 | p[1]); }
uint32_t be32(const uint8_t* p) { return uint32_t(p[0]) << 24 | uint32_t(p[1]) << 16 | uint32_t(p[2]) << 8 | p[3]; }
uint64_t be64(const uint8_t* p) { return uint64_t(be32(p)) << 32 | be32(p + 4); }
uint16_t le16(const uint8_t* p) { return uint16_t(p[0] | p[1] << 8); }
uint32_t le32(const uint8_t* p) { return uint32_t(p[0]) | uint32_t(p[1]) << 8 | uint32_t(p[2]) << 16 | uint32_t(p[3]) << 24; }
uint64_t le64(const uint8_t* p) { return uint64_t(le32(p)) | uint64_t(le32(p + 4)) << 32; }

enum class Codec { NONE, OPUS, AAC };

// Lo que el contenedor dice de la pista de audio
struct Track {
    Codec codec = Codec::NONE;
    std::vector<uint8_t> config;  // la cabecera OpusHead, o el AudioSpecificConfig del AAC
    // En unidades de TIMESCALE por segundo: lo que se quita al principio, lo que se presenta en total (-1, no se
    // sabe) y lo que dura todo según el contenedor (para la onda, mientras se lee)
    int64_t timescale = 48000;
    int64_t skip = 0;
    int64_t total = -1;
    int64_t expected = 0;
};

struct Packet {
    std::vector<uint8_t> data;
    int64_t discard_ns = 0;  // (WebM) lo que sobra al final de este paquete
};

// Reads exactly N bytes at the position AT
bool read_at(File& f, int64_t at, void* out, size_t n) {
    return f.seek(at) && f.read(out, n) == n;
}

class Demuxer {
public:
    virtual ~Demuxer() = default;
    virtual bool open(File& f, Track& track, std::string& error) = 0;
    // 1, a packet; 0, the end; -1, an error
    virtual int next(Packet& packet, std::string& error) = 0;
};

// --- WebM and Matroska (EBML)

class WebM : public Demuxer {
public:
    bool open(File& f, Track& track, std::string& error) override {
        file = &f;
        pos = 0;
        uint32_t id;
        uint64_t size;
        bool unknown;
        if (!element(id, size, unknown) || id != EBML_HEADER || unknown) return fail(error, "webm header");
        pos += int64_t(size);
        if (!element(id, size, unknown) || id != SEGMENT) return fail(error, "webm segment");
        // Hasta el primer «cluster»: la información y las pistas
        uint64_t scale = 1000000;
        double duration = 0;
        bool chosen = false;
        while (pos < file->length) {
            int64_t at = pos;
            if (!element(id, size, unknown)) return fail(error, "webm element");
            if (id == CLUSTER) {
                pos = at;
                break;
            }
            if (unknown) return fail(error, "webm size");
            std::vector<uint8_t> body;
            if (id == INFO || id == TRACKS) {
                if (!take(size, body)) return fail(error, "webm read");
                if (id == INFO) info(body, scale, duration);
                else chosen = tracks(body, track);
            } else {
                pos += int64_t(size);
            }
        }
        if (!chosen) return fail(error, "webm: no Opus or AAC track");
        // The duration, in TIMESCALE units: only for the waveform while it is read
        track.expected = int64_t(duration * double(scale) / 1e9 * double(track.timescale));
        return true;
    }

    int next(Packet& packet, std::string& error) override {
        while (queue.empty()) {
            if (pos >= file->length) return 0;
            uint32_t id;
            uint64_t size;
            bool unknown;
            if (!element(id, size, unknown)) return 0;  // (un final cortado: lo que había)
            if (id == SEGMENT || id == CLUSTER) continue;  // entered, not skipped
            if (unknown) {
                error = "webm size";
                return -1;
            }
            if (id == SIMPLE_BLOCK && !ours(size)) {
                // (de otra pista, como la del video: se salta sin leerlo)
                pos += int64_t(size);
                continue;
            }
            if (id == SIMPLE_BLOCK || id == BLOCK_GROUP) {
                std::vector<uint8_t> body;
                if (!take(size, body)) return 0;
                if (id == SIMPLE_BLOCK) {
                    block(body.data(), body.size(), 0);
                } else {
                    // A group: its block, and what is left over at the end (DiscardPadding)
                    const uint8_t* b = nullptr;
                    size_t bn = 0;
                    int64_t discard = 0;
                    size_t p = 0;
                    while (p < body.size()) {
                        uint32_t cid;
                        uint64_t csize;
                        bool cu;
                        size_t q = p;
                        if (!vint(body.data(), body.size(), q, cid, true) || !size_of(body.data(), body.size(), q, csize, cu) ||
                            cu || csize > body.size() - q)
                            break;
                        if (cid == BLOCK) {
                            b = body.data() + q;
                            bn = size_t(csize);
                        } else if (cid == DISCARD_PADDING) {
                            discard = sint(body.data() + q, size_t(csize));
                        }
                        p = q + size_t(csize);
                    }
                    if (b) block(b, bn, discard);
                }
            } else {
                pos += int64_t(size);
            }
        }
        packet = std::move(queue.front());
        queue.pop_front();
        return 1;
    }

private:
    static constexpr uint32_t EBML_HEADER = 0x1A45DFA3, SEGMENT = 0x18538067, INFO = 0x1549A966,
                              TRACKS = 0x1654AE6B, CLUSTER = 0x1F43B675, SIMPLE_BLOCK = 0xA3, BLOCK_GROUP = 0xA0,
                              BLOCK = 0xA1, DISCARD_PADDING = 0x75A2;
    File* file = nullptr;
    int64_t pos = 0;
    uint64_t number = 0;  // el número de la pista elegida
    std::deque<Packet> queue;

    static bool fail(std::string& error, const char* why) {
        error = why;
        return false;
    }

    // Un número de largo variable en DATA desde P: con su marca (ID) o sin ella (los tamaños)
    static bool vint(const uint8_t* data, size_t n, size_t& p, uint32_t& value, bool keep_marker) {
        uint64_t v;
        int len;
        if (!raw_vint(data, n, p, v, len, keep_marker) || len > 4) return false;
        value = uint32_t(v);
        return true;
    }
    static bool raw_vint(const uint8_t* data, size_t n, size_t& p, uint64_t& value, int& len, bool keep_marker) {
        if (p >= n || data[p] == 0) return false;
        uint8_t first = data[p];
        len = 1;
        while (!(first & (0x80 >> (len - 1)))) ++len;
        if (p + size_t(len) > n) return false;
        value = keep_marker ? first : first & (0xFF >> len);
        for (int i = 1; i < len; ++i) value = value << 8 | data[p + size_t(i)];
        p += size_t(len);
        return true;
    }
    static bool size_of(const uint8_t* data, size_t n, size_t& p, uint64_t& size, bool& unknown) {
        int len;
        if (!raw_vint(data, n, p, size, len, false)) return false;
        unknown = size == (uint64_t(1) << (7 * len)) - 1;
        return true;
    }
    static uint64_t uint(const uint8_t* p, size_t n) {
        uint64_t v = 0;
        for (size_t i = 0; i < n && i < 8; ++i) v = v << 8 | p[i];
        return v;
    }
    static int64_t sint(const uint8_t* p, size_t n) {
        if (n == 0 || n > 8) return 0;
        uint64_t v = uint(p, n);
        if (p[0] & 0x80) v |= ~uint64_t(0) << (8 * n);  // (the sign, extended)
        return int64_t(v);
    }
    static double real(const uint8_t* p, size_t n) {
        if (n == 4) {
            uint32_t bits = be32(p);
            float f;
            std::memcpy(&f, &bits, 4);
            return f;
        }
        if (n == 8) {
            uint64_t bits = be64(p);
            double d;
            std::memcpy(&d, &bits, 8);
            return d;
        }
        return 0;
    }

    // El ID y el tamaño del elemento en POS (que queda en su contenido)
    bool element(uint32_t& id, uint64_t& size, bool& unknown) {
        uint8_t head[12];
        size_t n = size_t(std::min<int64_t>(12, file->length - pos));
        if (n < 2 || !read_at(*file, pos, head, n)) return false;
        size_t p = 0;
        if (!vint(head, n, p, id, true) || !size_of(head, n, p, size, unknown)) return false;
        pos += int64_t(p);
        return true;
    }

    // Si el bloque simple que empieza en POS es de la pista elegida (su número va primero)
    bool ours(uint64_t size) {
        uint8_t head[8];
        size_t n = size_t(std::min<uint64_t>(sizeof head, size));
        if (!read_at(*file, pos, head, n)) return true;  // (lo dirá la lectura entera)
        size_t p = 0;
        uint64_t num;
        int len;
        return !raw_vint(head, n, p, num, len, false) || num == number;
    }

    bool take(uint64_t size, std::vector<uint8_t>& body) {
        if (size > MAX_READ || int64_t(size) > file->length - pos) return false;
        body.resize(size_t(size));
        if (!read_at(*file, pos, body.data(), body.size())) return false;
        pos += int64_t(size);
        return true;
    }

    // Walks the children of BODY: FN(id, data, size)
    template <class Fn>
    static void children(const uint8_t* body, size_t n, Fn fn) {
        size_t p = 0;
        while (p < n) {
            uint32_t id;
            uint64_t size;
            bool unknown;
            if (!vint(body, n, p, id, true) || !size_of(body, n, p, size, unknown) || unknown || size > n - p) return;
            fn(id, body + p, size_t(size));
            p += size_t(size);
        }
    }

    static void info(const std::vector<uint8_t>& body, uint64_t& scale, double& duration) {
        children(body.data(), body.size(), [&](uint32_t id, const uint8_t* d, size_t n) {
            if (id == 0x2AD7B1) scale = std::max<uint64_t>(1, uint(d, n));
            else if (id == 0x4489) duration = real(d, n);
        });
    }

    // La primera pista de audio en Opus o AAC
    bool tracks(const std::vector<uint8_t>& body, Track& track) {
        bool found = false;
        children(body.data(), body.size(), [&](uint32_t id, const uint8_t* d, size_t n) {
            if (id != 0xAE || found) return;
            uint64_t num = 0, type = 0, delay_ns = 0;
            std::string codec;
            std::vector<uint8_t> priv;
            double rate = 0;
            children(d, n, [&](uint32_t cid, const uint8_t* cd, size_t cn) {
                if (cid == 0xD7) num = uint(cd, cn);
                else if (cid == 0x83) type = uint(cd, cn);
                else if (cid == 0x86) codec.assign(reinterpret_cast<const char*>(cd), cn);
                else if (cid == 0x63A2) priv.assign(cd, cd + cn);
                else if (cid == 0x56AA) delay_ns = uint(cd, cn);
                else if (cid == 0xE1)
                    children(cd, cn, [&](uint32_t aid, const uint8_t* ad, size_t an) {
                        if (aid == 0xB5) rate = real(ad, an);
                    });
            });
            if (type != 2) return;
            codec.resize(std::strlen(codec.c_str()));
            if (codec == "A_OPUS") {
                track.codec = Codec::OPUS;
                track.timescale = 48000;
            } else if (codec.rfind("A_AAC", 0) == 0 && !priv.empty() && rate > 0) {
                // (the AAC's delay is given by CodecDelay, if at all)
                track.codec = Codec::AAC;
                track.timescale = int64_t(std::lround(rate));
                track.skip = int64_t(double(delay_ns) * rate / 1e9 + 0.5);
            } else {
                return;
            }
            track.config = std::move(priv);
            number = num;
            found = true;
        });
        return found;
    }

    // Un bloque: los paquetes que trae (con o sin «lacing»), si es de la pista elegida
    void block(const uint8_t* d, size_t n, int64_t discard_ns) {
        size_t p = 0;
        uint64_t num;
        int len;
        if (!raw_vint(d, n, p, num, len, false) || num != number || p + 3 > n) return;
        uint8_t flags = d[p + 2];
        p += 3;
        int lacing = (flags >> 1) & 3;
        std::vector<size_t> sizes;
        if (lacing == 0) {
            sizes.push_back(n - p);
        } else {
            if (p >= n) return;
            size_t count = size_t(d[p++]) + 1;
            size_t used = 0;
            if (lacing == 1) {  // Xiph lacing
                for (size_t i = 0; i + 1 < count; ++i) {
                    size_t s = 0;
                    while (p < n && d[p] == 255) s += d[p++];
                    if (p >= n) return;
                    s += d[p++];
                    sizes.push_back(s);
                    used += s;
                }
            } else if (lacing == 3) {  // EBML: el primero entero, los demás como diferencias
                uint64_t first;
                if (!raw_vint(d, n, p, first, len, false)) return;
                sizes.push_back(size_t(first));
                used = size_t(first);
                int64_t last = int64_t(first);
                for (size_t i = 1; i + 1 < count; ++i) {
                    uint64_t raw;
                    if (!raw_vint(d, n, p, raw, len, false)) return;
                    int64_t diff = int64_t(raw) - ((int64_t(1) << (7 * len - 1)) - 1);
                    last += diff;
                    if (last < 0) return;
                    sizes.push_back(size_t(last));
                    used += size_t(last);
                }
            } else {  // fixed lacing: all of the same size
                if ((n - p) % count) return;
                sizes.assign(count - 1, (n - p) / count);
                used = (n - p) / count * (count - 1);
            }
            if (lacing != 2) {
                if (used > n - p) return;
                sizes.push_back(n - p - used);
            } else {
                sizes.push_back((n - p) / count);
            }
        }
        for (size_t i = 0; i < sizes.size(); ++i) {
            if (sizes[i] > n - p) return;
            Packet packet;
            packet.data.assign(d + p, d + p + sizes[i]);
            if (i + 1 == sizes.size()) packet.discard_ns = discard_ns;
            queue.push_back(std::move(packet));
            p += sizes[i];
        }
    }
};

// --- Ogg (solo Opus: el Vorbis va a los códecs de Android)

class Ogg : public Demuxer {
public:
    bool open(File& f, Track& track, std::string& error) override {
        file = &f;
        pos = 0;
        // La primera página de cada flujo dice qué es: se busca la del Opus
        std::vector<uint8_t> first;
        while (true) {
            if (!page()) {
                error = "ogg: no Opus stream";
                return false;
            }
            if (!(header[5] & 0x02)) {  // (no more first pages)
                error = "ogg: no Opus stream";
                return false;
            }
            if (body.size() >= 19 && std::memcmp(body.data(), "OpusHead", 8) == 0) break;
        }
        serial = le32(header + 14);
        segment = 0;
        offset = 0;
        // La cabecera, y luego las etiquetas (OpusTags), que se saltan
        std::vector<uint8_t> tags;
        if (packet(first) != 1 || packet(tags) != 1) {
            error = "ogg: headers";
            return false;
        }
        track.codec = Codec::OPUS;
        track.config = std::move(first);
        track.timescale = 48000;
        // El total, de la posición («granule») de la última página del flujo, menos el pre-skip
        int64_t last = last_granule();
        int64_t pre = le16(track.config.data() + 10);
        if (last > pre) {
            track.total = last - pre;
            track.expected = last;
        }
        return true;
    }

    int next(Packet& out, std::string& error) override {
        out.discard_ns = 0;
        int got = packet(out.data);
        if (got < 0) error = "ogg page";
        return got;
    }

private:
    File* file = nullptr;
    int64_t pos = 0;
    uint32_t serial = 0;
    uint8_t header[27 + 255] = {};
    int segments = 0;
    std::vector<uint8_t> body;
    int segment = 0;     // el siguiente segmento de la página leída
    size_t offset = 0;   // y dónde empieza en BODY
    bool ended = false;

    // La página siguiente (de cualquier flujo) en HEADER y BODY
    bool page() {
        if (!read_at(*file, pos, header, 27) || std::memcmp(header, "OggS", 4) != 0) return false;
        segments = header[26];
        if (!read_at(*file, pos + 27, header + 27, size_t(segments))) return false;
        size_t size = 0;
        for (int i = 0; i < segments; ++i) size += header[27 + i];
        body.resize(size);
        if (!read_at(*file, pos + 27 + segments, body.data(), size)) return false;
        pos += 27 + segments + int64_t(size);
        segment = 0;
        offset = 0;
        return true;
    }

    // The next packet of the chosen stream, which may go on over other pages
    int packet(std::vector<uint8_t>& out) {
        out.clear();
        while (true) {
            if (ended) return 0;
            if (segment >= segments) {
                // Página nueva, del mismo flujo
                do {
                    if (!page()) return out.empty() ? 0 : 1;
                } while (le32(header + 14) != serial);
                if (header[5] & 0x04 && segments == 0) ended = true;
                continue;
            }
            size_t s = header[27 + segment++];
            out.insert(out.end(), body.begin() + long(offset), body.begin() + long(offset + s));
            offset += s;
            if (segment >= segments && header[5] & 0x04) ended = true;  // (the last page)
            if (s < 255) return 1;
        }
    }

    int64_t last_granule() {
        int64_t span = std::min<int64_t>(file->length, 65536 + 27 + 255);
        std::vector<uint8_t> tail(static_cast<size_t>(span));
        if (!read_at(*file, file->length - span, tail.data(), tail.size())) return -1;
        for (int64_t i = span - 27; i >= 0; --i) {
            const uint8_t* p = tail.data() + i;
            if (std::memcmp(p, "OggS", 4) == 0 && le32(p + 14) == serial) {
                int64_t g = int64_t(le64(p + 6));
                if (g >= 0) return g;
            }
        }
        return -1;
    }
};

// --- MP4 (ISO BMFF), also fragmented

class Mp4 : public Demuxer {
public:
    bool open(File& f, Track& track, std::string& error) override {
        file = &f;
        int64_t at = 0;
        bool have_moov = false;
        while (at + 8 <= file->length) {
            uint8_t head[16];
            if (!read_at(*file, at, head, 8)) break;
            uint64_t size = be32(head);
            int64_t start = 8;
            if (size == 1) {
                if (!read_at(*file, at + 8, head + 8, 8)) break;
                size = be64(head + 8);
                start = 16;
            } else if (size == 0) {
                size = uint64_t(file->length - at);
            }
            if (size < uint64_t(start) || int64_t(size) > file->length - at) {
                // (a box cut at the end: what came before is good)
                if (!have_moov) return fail(error, "mp4 box");
                break;
            }
            if (std::memcmp(head + 4, "moov", 4) == 0 || std::memcmp(head + 4, "moof", 4) == 0) {
                if (size - uint64_t(start) > MAX_READ) return fail(error, "mp4 box too large");
                std::vector<uint8_t> body(size_t(size - uint64_t(start)));
                if (!read_at(*file, at + start, body.data(), body.size())) return fail(error, "mp4 read");
                if (head[4] == 'm' && head[6] == 'o' && head[7] == 'v') {
                    if (!moov(body, track, error)) return false;
                    have_moov = true;
                } else if (have_moov) {
                    moof(body, at);
                }
            }
            at += int64_t(size);
        }
        if (!have_moov) return fail(error, "mp4: no moov");
        if (samples.empty()) return fail(error, "mp4: no samples");
        // Lo que se quita y lo que se presenta: la lista de edición, o si no la etiqueta de iTunes
        track.timescale = timescale;
        track.expected = duration_ticks;
        if (edit_media_time >= 0) {
            track.skip = edit_media_time;
            if (edit_duration > 0 && movie_timescale > 0)
                track.total = int64_t((__int128)edit_duration * timescale / movie_timescale);
        } else if (smpb_delay >= 0) {
            // (en muestras del audio, que para el AAC es la escala de la pista)
            track.skip = smpb_delay;
            if (smpb_total > 0) track.total = smpb_total;
        }
        return true;
    }

    int next(Packet& packet, std::string& error) override {
        if (index >= samples.size()) return 0;
        const Sample& s = samples[index++];
        if (s.size > MAX_READ) {
            error = "mp4 sample";
            return -1;
        }
        packet.data.resize(s.size);
        packet.discard_ns = 0;
        if (!read_at(*file, s.offset, packet.data.data(), s.size)) return 0;  // (cut short: up to there)
        return 1;
    }

private:
    struct Sample {
        int64_t offset;
        uint32_t size;
    };
    File* file = nullptr;
    std::vector<Sample> samples;
    size_t index = 0;
    uint32_t track_id = 0;
    int64_t timescale = 0, movie_timescale = 0, duration_ticks = 0;
    int64_t edit_media_time = -1, edit_duration = 0;
    int64_t smpb_delay = -1, smpb_total = 0;
    uint32_t trex_duration = 0, trex_size = 0;
    bool sum_fragments = false;  // la duración, de los fragmentos (mdhd no la dice)

    static bool fail(std::string& error, const char* why) {
        error = why;
        return false;
    }

    // Walks the boxes of DATA: FN(type, contents, size)
    template <class Fn>
    static void boxes(const uint8_t* data, size_t n, Fn fn) {
        size_t p = 0;
        while (p + 8 <= n) {
            uint64_t size = be32(data + p);
            size_t start = 8;
            if (size == 1) {
                if (p + 16 > n) return;
                size = be64(data + p + 8);
                start = 16;
            } else if (size == 0) {
                size = n - p;
            }
            if (size < start || size > n - p) return;
            fn(std::string(reinterpret_cast<const char*>(data + p + 4), 4), data + p + start, size_t(size) - start);
            p += size_t(size);
        }
    }

    bool moov(const std::vector<uint8_t>& body, Track& track, std::string& error) {
        bool found = false;
        boxes(body.data(), body.size(), [&](const std::string& type, const uint8_t* d, size_t n) {
            if (type == "mvhd" && n >= 20) {
                movie_timescale = d[0] == 1 ? (n >= 24 ? be32(d + 20) : 0) : be32(d + 12);
            } else if (type == "trak" && !found) {
                found = trak(d, n, track);
            } else if (type == "mvex") {
                boxes(d, n, [&](const std::string& t, const uint8_t* e, size_t en) {
                    if (t == "trex" && en >= 24) {
                        // (los valores por omisión de los fragmentos; aquí aún no se sabe qué pista se elige)
                        trex.push_back({be32(e + 4), be32(e + 12), be32(e + 16)});
                    }
                });
            } else if (type == "udta") {
                itunes(d, n);
            }
        });
        if (!found) return fail(error, "mp4: no AAC track");
        sum_fragments = duration_ticks <= 0;
        for (auto& t : trex)
            if (t.id == track_id) {
                trex_duration = t.duration;
                trex_size = t.size;
            }
        return true;
    }

    struct Trex {
        uint32_t id, duration, size;
    };
    std::vector<Trex> trex;

    // La etiqueta iTunSMPB (moov/udta/meta/ilst/----): « 00000000 00000840 000001CA 00000000000F9E76 …»
    void itunes(const uint8_t* d, size_t n) {
        boxes(d, n, [&](const std::string& type, const uint8_t* m, size_t mn) {
            if (type != "meta" || mn < 4) return;
            boxes(m + 4, mn - 4, [&](const std::string& t, const uint8_t* l, size_t ln) {
                if (t != "ilst") return;
                boxes(l, ln, [&](const std::string& item, const uint8_t* i, size_t in) {
                    if (item != "----") return;
                    std::string name, value;
                    boxes(i, in, [&](const std::string& k, const uint8_t* v, size_t vn) {
                        if (k == "name" && vn >= 4) name.assign(reinterpret_cast<const char*>(v + 4), vn - 4);
                        else if (k == "data" && vn >= 8) value.assign(reinterpret_cast<const char*>(v + 8), vn - 8);
                    });
                    if (name != "iTunSMPB") return;
                    unsigned long long fields[4] = {};
                    if (std::sscanf(value.c_str(), " %llx %llx %llx %llx", &fields[0], &fields[1], &fields[2],
                                    &fields[3]) == 4) {
                        smpb_delay = int64_t(fields[1]);
                        smpb_total = int64_t(fields[3]);
                    }
                });
            });
        });
    }

    // Una pista: si es de sonido y en AAC, se toma con su tabla de muestras
    bool trak(const uint8_t* d, size_t n, Track& track) {
        uint32_t id = 0;
        bool sound = false;
        std::vector<uint8_t> asc;
        int64_t scale = 0, length = 0, media_time = -1, segment = 0;
        const uint8_t *stsz = nullptr, *stsc = nullptr, *stco = nullptr, *stts = nullptr;
        size_t stsz_n = 0, stsc_n = 0, stco_n = 0, stts_n = 0;
        bool co64 = false;
        boxes(d, n, [&](const std::string& type, const uint8_t* b, size_t bn) {
            if (type == "tkhd" && bn >= 24) {
                id = b[0] == 1 ? be32(b + 20) : be32(b + 12);
            } else if (type == "edts") {
                boxes(b, bn, [&](const std::string& t, const uint8_t* e, size_t en) {
                    if (t != "elst" || en < 8) return;
                    bool v1 = e[0] == 1;
                    uint32_t count = be32(e + 4);
                    size_t entry = v1 ? 20 : 12;
                    for (uint32_t i = 0; i < count && 8 + (i + 1) * entry <= en; ++i) {
                        const uint8_t* x = e + 8 + i * entry;
                        int64_t dur = v1 ? int64_t(be64(x)) : int64_t(be32(x));
                        int64_t mt = v1 ? int64_t(be64(x + 8)) : int64_t(int32_t(be32(x + 4)));
                        if (mt >= 0) {  // (empty edits, with -1, only delay the start)
                            media_time = mt;
                            segment = dur;
                            break;
                        }
                    }
                });
            } else if (type == "mdia") {
                boxes(b, bn, [&](const std::string& t, const uint8_t* m, size_t mn) {
                    if (t == "mdhd" && mn >= 20) {
                        bool v1 = m[0] == 1;
                        scale = v1 ? (mn >= 32 ? be32(m + 20) : 0) : be32(m + 12);
                        length = v1 ? (mn >= 32 ? int64_t(be64(m + 24)) : 0) : be32(m + 16);
                    } else if (t == "hdlr" && mn >= 12) {
                        sound = std::memcmp(m + 8, "soun", 4) == 0;
                    } else if (t == "minf") {
                        boxes(m, mn, [&](const std::string& t2, const uint8_t* s, size_t sn) {
                            if (t2 != "stbl") return;
                            boxes(s, sn, [&](const std::string& t3, const uint8_t* x, size_t xn) {
                                if (t3 == "stsd") asc = sample_entry(x, xn);
                                else if (t3 == "stsz") stsz = x, stsz_n = xn;
                                else if (t3 == "stsc") stsc = x, stsc_n = xn;
                                else if (t3 == "stco") stco = x, stco_n = xn, co64 = false;
                                else if (t3 == "co64") stco = x, stco_n = xn, co64 = true;
                                else if (t3 == "stts") stts = x, stts_n = xn;
                            });
                        });
                    }
                });
            }
        });
        if (!sound || asc.empty() || scale <= 0) return false;
        track.codec = Codec::AAC;
        track.config = std::move(asc);
        track_id = id;
        timescale = scale;
        duration_ticks = length;
        edit_media_time = media_time;
        edit_duration = segment;
        // La tabla de muestras (en un MP4 fragmentado está vacía: las trae cada «moof»)
        if (stsz && stsc && stco && stsz_n >= 12 && stsc_n >= 8 && stco_n >= 8) table(stsz, stsz_n, stsc, stsc_n, stco, stco_n, co64);
        if (stts && stts_n >= 8 && duration_ticks <= 0) {
            uint32_t count = be32(stts + 4);
            for (uint32_t i = 0; i < count && 8 + (i + 1) * 8 <= stts_n; ++i)
                duration_ticks += int64_t(be32(stts + 8 + i * 8)) * be32(stts + 12 + i * 8);
        }
        return true;
    }

    // De stsd: el AudioSpecificConfig de la entrada «mp4a», si es AAC (MP3 en MP4 y lo demás, no)
    static std::vector<uint8_t> sample_entry(const uint8_t* d, size_t n) {
        std::vector<uint8_t> asc;
        if (n < 8) return asc;
        boxes(d + 8, n - 8, [&](const std::string& type, const uint8_t* e, size_t en) {
            if (type != "mp4a" || en < 28 || !asc.empty()) return;
            // The version of QuickTime's sound description makes the entry longer
            uint16_t version = be16(e + 8);
            size_t skip = version == 1 ? 28 + 16 : version == 2 ? 28 + 36 : 28;
            if (skip > en) return;
            find_esds(e + skip, en - skip, asc);
        });
        return asc;
    }
    static void find_esds(const uint8_t* d, size_t n, std::vector<uint8_t>& asc) {
        boxes(d, n, [&](const std::string& type, const uint8_t* e, size_t en) {
            if (type == "wave") find_esds(e, en, asc);  // (QuickTime puts it inside a «wave» box)
            else if (type == "esds" && en > 4) esds(e + 4, en - 4, asc);
        });
    }
    // Los descriptores: ES (3) > DecoderConfig (4, con el tipo de objeto) > DecoderSpecificInfo (5)
    static void esds(const uint8_t* d, size_t n, std::vector<uint8_t>& asc) {
        size_t p = 0;
        auto descriptor = [&](uint8_t& tag, size_t& len) {
            if (p >= n) return false;
            tag = d[p++];
            len = 0;
            for (int i = 0; i < 4 && p < n; ++i) {
                uint8_t b = d[p++];
                len = len << 7 | (b & 0x7F);
                if (!(b & 0x80)) break;
            }
            return len <= n - p;
        };
        uint8_t tag;
        size_t len;
        if (!descriptor(tag, len) || tag != 3 || len < 3) return;
        uint8_t flags = d[p + 2];
        p += 3;
        if (flags & 0x80) p += 2;
        if (flags & 0x40) {
            if (p >= n) return;
            p += 1 + d[p];
        }
        if (flags & 0x20) p += 2;
        if (!descriptor(tag, len) || tag != 4 || len < 13) return;
        uint8_t object = d[p];
        // 0x40: MPEG-4 audio; 0x66–0x68: MPEG-2 AAC
        if (object != 0x40 && (object < 0x66 || object > 0x68)) return;
        p += 13;
        if (!descriptor(tag, len) || tag != 5 || len == 0) return;
        asc.assign(d + p, d + p + len);
    }

    void table(const uint8_t* stsz, size_t stsz_n, const uint8_t* stsc, size_t stsc_n, const uint8_t* stco,
               size_t stco_n, bool co64) {
        uint32_t fixed = be32(stsz + 4), count = be32(stsz + 8);
        if (!fixed && 12 + uint64_t(count) * 4 > stsz_n) return;
        uint32_t chunks = be32(stco + 4);
        if (8 + uint64_t(chunks) * (co64 ? 8 : 4) > stco_n) return;
        uint32_t runs = be32(stsc + 4);
        if (8 + uint64_t(runs) * 12 > stsc_n) return;
        samples.reserve(count);
        uint32_t sample = 0;
        for (uint32_t r = 0; r < runs && sample < count; ++r) {
            uint32_t first = be32(stsc + 8 + r * 12), per = be32(stsc + 12 + r * 12);
            uint32_t last = r + 1 < runs ? be32(stsc + 8 + (r + 1) * 12) - 1 : chunks;
            for (uint32_t c = first; c >= 1 && c <= last && c <= chunks && sample < count; ++c) {
                int64_t at = co64 ? int64_t(be64(stco + 8 + (c - 1) * 8)) : int64_t(be32(stco + 8 + (c - 1) * 4));
                for (uint32_t k = 0; k < per && sample < count; ++k, ++sample) {
                    uint32_t size = fixed ? fixed : be32(stsz + 12 + sample * 4);
                    samples.push_back({at, size});
                    at += size;
                }
            }
        }
    }

    // A fragment: the samples of the chosen track that its «trun» boxes bring
    void moof(const std::vector<uint8_t>& body, int64_t moof_at) {
        boxes(body.data(), body.size(), [&](const std::string& type, const uint8_t* d, size_t n) {
            if (type != "traf") return;
            uint32_t id = 0, def_duration = trex_duration, def_size = trex_size;
            int64_t base = moof_at;
            bool mine = false;
            int64_t next_data = -1;
            boxes(d, n, [&](const std::string& t, const uint8_t* b, size_t bn) {
                if (t == "tfhd" && bn >= 8) {
                    uint32_t flags = be32(b) & 0xFFFFFF;
                    id = be32(b + 4);
                    mine = id == track_id;
                    size_t p = 8;
                    if (flags & 0x1 && p + 8 <= bn) base = int64_t(be64(b + p)), p += 8;
                    if (flags & 0x2) p += 4;
                    if (flags & 0x8 && p + 4 <= bn) def_duration = be32(b + p), p += 4;
                    if (flags & 0x10 && p + 4 <= bn) def_size = be32(b + p), p += 4;
                } else if (t == "trun" && mine && bn >= 8) {
                    uint32_t flags = be32(b) & 0xFFFFFF, count = be32(b + 4);
                    size_t p = 8;
                    int64_t data = next_data >= 0 ? next_data : base;
                    if (flags & 0x1) {
                        if (p + 4 > bn) return;
                        data = base + int32_t(be32(b + p));
                        p += 4;
                    }
                    if (flags & 0x4) p += 4;
                    for (uint32_t i = 0; i < count; ++i) {
                        uint32_t dur = def_duration, size = def_size;
                        if (flags & 0x100) {
                            if (p + 4 > bn) return;
                            dur = be32(b + p), p += 4;
                        }
                        if (flags & 0x200) {
                            if (p + 4 > bn) return;
                            size = be32(b + p), p += 4;
                        }
                        if (flags & 0x400) p += 4;
                        if (flags & 0x800) p += 4;
                        samples.push_back({data, size});
                        data += size;
                        if (sum_fragments) duration_ticks += dur;
                    }
                    next_data = data;
                }
            });
        });
    }
};

// --- el decodificador: los paquetes del contenedor, por libopus o faad2

class PacketDecoder : public Decoder {
public:
    File file;
    std::unique_ptr<Demuxer> demux;
    Track track;
    OpusMSDecoder* opus = nullptr;
    NeAACDecHandle aac = nullptr;
    int rate = 48000;
    int64_t skip_left = 0;   // cuadros que aún se quitan al principio
    int64_t total = -1;      // los que se presentan en total (-1: todos)
    int64_t emitted = 0;
    // faad2 decodifica el primer paquete pero dice que no da nada: se guarda, para darlo como FFmpeg, que lo da
    std::vector<float> first_frame;
    int first_channels = 0;
    bool first_seen = false;
    unsigned long core_rate = 0;  // the AAC's rate without SBR
    int frame_base = 1024;        // frames per packet, without SBR
    std::vector<float> pcm;
    Packet packet;

    int errors = 0;  // paquetes dañados: se dice el primero, y al final cuántos

    ~PacketDecoder() override {
        stop();
        if (errors > 1) LOG("%s: %d damaged packets", kind(), errors);
        if (opus) opus_multistream_decoder_destroy(opus);
        if (aac) NeAACDecClose(aac);
    }
    const char* kind() const override { return track.codec == Codec::OPUS ? "opus" : "aac"; }

    bool open(std::string& error) {
        if (!demux->open(file, track, error)) return false;
        if (track.codec == Codec::OPUS) return open_opus(error);
        if (!open_aac(error)) return false;
        // Hasta saber qué sale (un AAC HE dobla la frecuencia que anuncia): entonces se crea el audio
        bool more = true;
        while (!audio_ && more) more = step(error);
        if (!audio_) {
            if (error.empty()) error = "aac: no audio";
            return false;
        }
        start_more = more;
        return true;
    }
    bool start_more = true;

    bool open_opus(std::string& error) {
        const auto& h = track.config;
        if (h.size() < 19 || std::memcmp(h.data(), "OpusHead", 8) != 0) {
            error = "opus header";
            return false;
        }
        int channels = h[9];
        int pre = le16(h.data() + 10);
        int16_t gain = int16_t(le16(h.data() + 16));
        int family = h[18];
        unsigned char mapping[2] = {0, 1};
        int streams = 1, coupled = channels > 1 ? 1 : 0;
        // More than two channels (in Vorbis order): left to Android's codecs, which mix them
        if (channels < 1 || channels > 2 || (family != 0 && family != 1)) {
            error = "opus channels";
            return false;
        }
        const unsigned char* map = mapping;
        if (family == 1) {
            if (h.size() < size_t(21 + channels)) {
                error = "opus header";
                return false;
            }
            streams = h[19];
            coupled = h[20];
            map = h.data() + 21;
        }
        int err = 0;
        opus = opus_multistream_decoder_create(48000, channels, streams, coupled, map, &err);
        if (!opus || err != OPUS_OK) {
            error = "opus decoder";
            return false;
        }
        if (gain) opus_multistream_decoder_ctl(opus, OPUS_SET_GAIN(gain));
        rate = 48000;
        skip_left = pre;
        total = track.total;
        int64_t expected = total >= 0 ? total : std::max<int64_t>(0, track.expected - pre);
        audio_ = std::make_shared<Audio>(rate, channels, expected);
        pcm.resize(size_t(5760 * channels));  // (120 ms, the longest packet)
        return true;
    }

    bool open_aac(std::string& error) {
        aac = NeAACDecOpen();
        NeAACDecConfigurationPtr config = NeAACDecGetCurrentConfiguration(aac);
        config->outputFormat = FAAD_FMT_FLOAT;
        config->downMatrix = 1;  // (más de dos canales, mezclados en estéreo por faad2)
        NeAACDecSetConfiguration(aac, config);
        unsigned long r = 0;
        unsigned char ch = 0;
        if (NeAACDecInit2(aac, track.config.data(), static_cast<unsigned long>(track.config.size()), &r, &ch) < 0) {
            error = "aac config";
            return false;
        }
        mp4AudioSpecificConfig asc{};
        if (NeAACDecAudioSpecificConfig(track.config.data(), static_cast<unsigned long>(track.config.size()), &asc) < 0) {
            error = "aac config";
            return false;
        }
        core_rate = asc.samplingFrequency;
        bool low_delay = asc.objectTypeIndex == 23;
        frame_base = low_delay ? (asc.frameLengthFlag ? 480 : 512) : (asc.frameLengthFlag ? 960 : 1024);
        return true;
    }

    // Añade lo decodificado, sin lo que se quita al principio ni lo que pasa del total
    void deliver(const float* samples, int64_t frames, int channels, int64_t trim_end = 0) {
        frames -= std::min(frames, trim_end);
        int64_t from = std::min(frames, skip_left);
        skip_left -= from;
        frames -= from;
        samples += from * channels;
        if (total >= 0) frames = std::min(frames, total - emitted);
        if (frames <= 0) return;
        append(samples, size_t(frames), channels);
        emitted += frames;
    }

    bool step(std::string& error) override {
        if (total >= 0 && emitted >= total && audio_) return false;
        int got = demux->next(packet, error);
        if (got <= 0) return false;
        if (packet.data.empty()) return true;
        if (opus) {
            int channels = audio_->channels;
            int frames = opus_multistream_decode_float(opus, packet.data.data(), opus_int32(packet.data.size()),
                                                       pcm.data(), 5760, 0);
            if (frames < 0) {
                // Un paquete dañado: se sigue, como hace un reproductor
                if (errors++ == 0) LOG("opus: damaged packet (%s)", opus_strerror(frames));
                return true;
            }
            int64_t trim = packet.discard_ns > 0 ? int64_t(double(packet.discard_ns) * 48000 / 1e9 + 0.5) : 0;
            deliver(pcm.data(), frames, channels, trim);
            return true;
        }
        NeAACDecFrameInfo info{};
        auto* out = static_cast<float*>(NeAACDecDecode(aac, &info, packet.data.data(),
                                                       static_cast<unsigned long>(packet.data.size())));
        if (info.error) {
            if (errors++ == 0) LOG("aac: damaged packet (%s)", NeAACDecGetErrorMessage(info.error));
            return true;
        }
        if (!out || info.channels == 0) return true;
        int channels = info.channels;
        if (info.samples == 0) {
            // El primer paquete: en el búfer está entero (el doble de largo si el SBR dobla la frecuencia)
            if (!first_seen) {
                first_seen = true;
                int64_t len = frame_base * (core_rate && info.samplerate == 2 * core_rate ? 2 : 1);
                first_frame.assign(out, out + len * channels);
                first_channels = channels;
            }
            return true;
        }
        int64_t frames = int64_t(info.samples / channels);
        if (!audio_) {
            rate = int(info.samplerate);
            // Lo del contenedor, a la frecuencia que sale
            auto at_rate = [&](int64_t ticks) {
                return int64_t((__int128)ticks * rate / std::max<int64_t>(1, track.timescale));
            };
            skip_left = at_rate(track.skip);
            total = track.total >= 0 ? at_rate(track.total) : -1;
            int64_t expected = total >= 0 ? total : std::max<int64_t>(0, at_rate(track.expected) - at_rate(track.skip));
            audio_ = std::make_shared<Audio>(rate, std::min(channels, 2), expected);
            LOG("aac: %d Hz, %d channels", rate, channels);
            // El primer paquete, antes que este (con otros canales que los demás, en silencio)
            if (!first_frame.empty()) {
                int64_t first = int64_t(first_frame.size()) / first_channels;
                if (first_channels != channels) first_frame.assign(size_t(first * channels), 0.0f);
                deliver(first_frame.data(), first, channels);
                first_frame.clear();
            }
        }
        deliver(out, frames, channels);
        return true;
    }
};

}  // namespace

std::unique_ptr<Decoder> open_packets(int fd, int64_t offset, int64_t length, Container container, std::string& error) {
    auto d = std::make_unique<PacketDecoder>();
    d->file.fd = ::dup(fd);
    d->file.offset = offset;
    d->file.length = length;
    switch (container) {
        case Container::WEBM: d->demux = std::make_unique<WebM>(); break;
        case Container::OGG: d->demux = std::make_unique<Ogg>(); break;
        case Container::MP4: d->demux = std::make_unique<Mp4>(); break;
    }
    if (!d->open(error)) return nullptr;
    d->start(d->start_more);
    return d;
}

}  // namespace slowdown
