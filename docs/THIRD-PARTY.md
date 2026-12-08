Open-source software used by Slowdown
=====================================

*(Español: [TERCEROS_es.md](TERCEROS_es.md))*

Slowdown is free software, under the GNU General Public License, version 3
or later (GPL-3.0-or-later). It is built on the open-source software listed
here: what the APK carries, and the tools that build and test it. Licences
are given as SPDX identifiers, as each project declares them. The full texts
are in [`LICENSES/`](../LICENSES), and inside the app (menu > Licences).

All of these licences allow their use in a program under the GPL 3. The
Rubber Band Library is under the GPL 2 "or (at your option) any later
version", and so is used here under the GPL 3. Software under the Apache
License 2.0 may be combined with a program under the GPL 3 (not with one
under the GPL 2 only). minimp3 is dedicated to the public domain (CC0), and
dr_flac and dr_wav may be taken under either of their two licences
(Unlicense or MIT No Attribution). libopus is under the three-clause BSD
licence. FAAD2, like Rubber Band, is under the GPL 2 or any later version,
and is used under the GPL 3; the copyright message that its licence asks
for reads: "Code from FAAD2 is copyright (c) Nero AG, www.nero.com". What Open from YouTube carries (below)
adds the Python Software Foundation License, the Mozilla Public Licence 2.0
(of the certificates), and two builds taken from youtubedl-android, which
is under the GPL 3 only: the APK as a whole is therefore under the GPL 3,
while Slowdown's own code stays under the GPL 3 or later.


What the APK carries
--------------------

| Software | Version | Licence | Copyright | What Slowdown does with it |
|---|---|---|---|---|
| Slowdown | | GPL-3.0-or-later | © 2026 Nicolas Vaughan | The app itself |
| [Rubber Band Library](https://breakfastquay.com/rubberband/) | 4.0.0 | GPL-2.0-or-later (or a commercial licence from Particular Programs) | © 2007–2024 Particular Programs Ltd. | Changes the speed without changing the pitch (its R3 and R2 engines) |
| [minimp3](https://github.com/lieff/minimp3) | commit `ea99364` (2026-07-27) | CC0-1.0 | lieff, dedicated to the public domain | Reads MP3 files |
| [dr_flac](https://github.com/mackron/dr_libs) | 0.13.4 (commit `dfe8377`, 2026-08-31) | Unlicense OR MIT-0 | © 2023 David Reid | Reads FLAC files |
| [dr_wav](https://github.com/mackron/dr_libs) | 0.14.6 (commit `dfe8377`, 2026-08-31) | Unlicense OR MIT-0 | © 2023 David Reid | Reads WAV, RF64 and AIFF files |
| [libopus](https://opus-codec.org) | 1.6.1 | BSD-3-Clause | © 2001–2023 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin, Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de Castro Lopo, Mozilla, Amazon | Decodes Opus (in WebM and Ogg files: what YouTube sends most) |
| [FAAD2](https://github.com/knik0/faad2) | 2.11.4 | GPL-2.0-or-later | © 2003–2005 M. Bakker, Nero AG, and the FAAD2 contributors | Decodes AAC, also HE-AAC (in MP4 and M4A files, and in Matroska) |
| [Kotlin standard library](https://kotlinlang.org) | 2.2.10 | Apache-2.0 | © JetBrains s.r.o. and Kotlin contributors | The language of the window |
| [LLVM libc++ and libc++abi](https://libcxx.llvm.org), of the Android NDK r29 | 29.0.14206865 | Apache-2.0 WITH LLVM-exception (older parts: NCSA, as the NDK's notice says) | The LLVM Project contributors | The C++ library, linked into the engine |
| [Material Icons](https://github.com/google/material-design-icons) | | Apache-2.0 | © Google LLC | The shapes of the buttons (play, pause, the arrows…), drawn from its paths |

The sources of Rubber Band, minimp3, dr_flac and dr_wav are in
[`third_party/`](../third_party), each with its licence, exactly as their
authors publish them. Of libopus (the release `opus-1.6.1.tar.gz`, checked
against the SHA-256 that Xiph.Org publishes) only what decodes is kept,
unchanged: `celt/`, `silk/` with its floating-point code, `src/` and
`include/`, with its licence and its lists of sources; not its neural
networks (`dnn/`, 23 MB, off in its default build too), its tests or its
demonstration programs. Of FAAD2 (the tag `2.11.4`) only the library
(`libfaad/` and `include/neaacdec.h`) is kept, unchanged, with its
licence; not its `faad` program. Both are compiled by
`app/src/main/cpp/codecs.cmake`, with the definitions of their own build
files. The readers of the containers around them (WebM and Matroska, Ogg,
MP4 also fragmented as DASH sends it) are Slowdown's own code, written from
the formats' specifications. Only Rubber Band's own files are compiled: its
single-file build (`single/RubberBandSingle.cpp`, with its own FFT and
resampler); none of the code that it carries from others (`src/ext/`:
KissFFT, the Speex resampler, getopt…) goes into the app. The 62 files that
are compiled all carry the same notice, of Particular Programs Ltd. under
the GPL 2 or later.

The launcher icon is that of py-slowdown, by Nicolas Vaughan
(GPL-3.0-or-later).

The app uses no other library: the window is made with Android's own
widgets, the sound goes out through Android's AAudio, and the formats that
the app does not read itself (Vorbis, ALAC, the sound of a video in other
codecs, and any AAC or Opus file whose container its readers do not
understand) are decoded by Android's codecs. These belong to the phone's
system, not to the APK. The one exception is Open from YouTube, which follows.


What Open from YouTube carries
------------------------------

Open from YouTube downloads the audio of a video with
[yt-dlp](https://github.com/yt-dlp/yt-dlp), as py-slowdown does on the
desktop. There yt-dlp is a separate program that the user installs; a phone
has none, so the APK carries it, with a Python to run it and QuickJS to
solve YouTube's JavaScript challenge. Python and QuickJS are the builds of
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android)
0.18.1: the build takes from its AAR, on Maven Central, only three files
(`libpython.so`, the interpreter; `libpython.zip.so`, its library, with
what it is linked against; `libqjs.so`), not its Kotlin code. Its Python
was compiled for Android by [Termux](https://github.com/termux/termux-packages)
(build scripts under Apache-2.0). yt-dlp is the zipapp of its release
2026.12.06, downloaded by the build and checked against its SHA-256; the
app can later update it (menu > Update yt-dlp), and yt-dlp checks what it
downloads. None of this code was changed; Slowdown's own code for this
(`Youtube.kt`, `YtDlp.kt`) translates py-slowdown's `youtube.py`.

| Software | Version | Licence | Copyright | What it does here |
|---|---|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | 2026.12.06 | Unlicense | yt-dlp contributors | Downloads the audio of the video |
| [yt-dlp-ejs](https://github.com/yt-dlp/ejs), inside yt-dlp, with [astring](https://github.com/davidbonnet/astring) 1.9.0 and [meriyah](https://github.com/meriyah/meriyah) 7.4.2 | 0.9.0 | Unlicense AND MIT AND ISC | yt-dlp contributors; © 2015 David Bonnet; © 2019 KFlash and others | Solves YouTube's JavaScript challenge, run by QuickJS |
| [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) | 0.18.1 | GPL-3.0-only | yausername, JunkFood02 and contributors | Its builds of Python and QuickJS for Android (its code is not used) |
| [Python](https://www.python.org) | 3.12.11 | PSF-2.0 | © 2001–2025 Python Software Foundation | Runs yt-dlp |
| [QuickJS](https://bellard.org/quickjs/) | 2025-04-26 | MIT | © 2017–2025 Fabrice Bellard and Charlie Gordon | yt-dlp's JavaScript runtime |
| [OpenSSL](https://www.openssl.org) | 3.5.2 | Apache-2.0 | © 1998–2025 The OpenSSL Project Authors | Python's TLS and hashes |
| [SQLite](https://sqlite.org) | 3.50.4 | blessing (public domain) | D. Richard Hipp and others | Python's `sqlite3`, which yt-dlp loads |
| [zlib](https://zlib.net) | 1.3.1 | Zlib | © 1995–2024 Jean-loup Gailly and Mark Adler | Compression, in Python |
| [bzip2](https://sourceware.org/bzip2/) | 1.0.8 | bzip2-1.0.6 | © 1996–2019 Julian Seward | Compression, in Python |
| [XZ Utils](https://tukaani.org/xz/) (liblzma) | 5.8.1 | 0BSD | Lasse Collin and others | Compression, in Python |
| [libffi](https://sourceware.org/libffi/) | | MIT | © 1996–2025 Anthony Green, Red Hat, Inc. and others | Python's `ctypes` |
| [Expat](https://libexpat.github.io) | | MIT | © 1997–2000 Thai Open Source Software Center Ltd and Clark Cooper; © 2001–2025 Expat maintainers | Python's XML parser |
| [ncurses](https://invisible-island.net/ncurses/) | 6.5 | MIT (X11 style) | © 2018–2024 Thomas E. Dickey; © 1998–2017 Free Software Foundation, Inc. | Part of the build of Python (the terminal; not used here) |
| [GNU Readline](https://tiswww.case.edu/php/chet/readline/rltop.html) | 8.3 | GPL-3.0-or-later | © 1987–2025 Free Software Foundation, Inc. | Part of the build of Python (not used here) |
| [GNU dbm](https://www.gnu.org.ua/software/gdbm/) (gdbm) | | GPL-3.0-or-later | © 1990–2025 Free Software Foundation, Inc. | Part of the build of Python (not used here) |
| libcrypt (Termux) | | BSD-2-Clause | Termux | Part of the build of Python |
| [libandroid-support](https://github.com/termux/libandroid-support) (Termux) | | Apache-2.0 AND MIT | Termux and contributors | What Android's C library lacks, for Python |
| libandroid-posix-semaphore (Termux) | | MIT | Termux | POSIX semaphores, for Python |
| [mutagen](https://github.com/quodlibet/mutagen) | 1.47.0 | GPL-2.0-or-later | © 2005 Michael Urman, Joe Wreschnig, Christoph Reiter and others | Carried with Python by youtubedl-android (yt-dlp uses it to write tags, which Slowdown does not ask for) |
| [PyCryptodome](https://www.pycryptodome.org) (pycryptodomex) | 3.23.0 | BSD-2-Clause (in part in the public domain) | Helder Eijs and others | Carried with Python by youtubedl-android (yt-dlp uses it for some sites) |
| [CA certificates](https://wiki.mozilla.org/CA), Mozilla's | | MPL-2.0 | Mozilla Foundation | The authorities that Python's TLS trusts |

The C++ library inside `libpython.zip.so` is LLVM's libc++ (listed above),
as built by the Android NDK r28.

This is the only part of Slowdown that goes online, and only when Open from
YouTube or Update yt-dlp is used: the app asks for Android's INTERNET
permission for it alone.


Where the analysis of the notes comes from
------------------------------------------

The Notes of Slowdown (Find the note, Track the pitch, the spectrum of the
selection and the reference tone) are those of py-slowdown 1.9 and 2.0. Their
code is that of py-slowdown, translated from Python to C++ and Kotlin; its
pitch detector came to py-slowdown from py-tuner, both by the same author:

| Software | Licence | What Slowdown took from it |
|---|---|---|
| [py-slowdown](https://github.com/nivaca/py-slowdown) 2.0.0, by Nicolas Vaughan | GPL-3.0-or-later | Code translated: `notes.py` (the note of a part, by the sum of its harmonics over the averaged spectrum; the reference tone) into `app/src/main/cpp/notes.cpp`, and `pitch.py` (the pitch detector, the tracking of a part, its notes, the spectrum with its clearest peaks named) into `app/src/main/cpp/pitch.cpp`; their tests, into `tests/native/test_notes.cpp` and `test_pitch.cpp`; the drawing of the curve and of the spectrum, and the `<pitch>` element of the `.slx` |
| [py-tuner](https://github.com/nivaca/py-tuner), by Nicolas Vaughan | GPL-3.0-or-later | Through py-slowdown, whose `pitch.py` was copied from py-tuner 0.3.0: the period by McLeod's method, the octave chosen from the harmonics, and each harmonic measured exactly to fit the fundamental with the inharmonicity of a string |

py-tuner owes some ideas of that detector to three other tuners, whose
sources were read, not copied, for py-tuner (no code of them is in py-tuner,
py-slowdown or Slowdown):

| Software | Licence | The ideas that reached Slowdown through py-tuner |
|---|---|---|
| [Strobie](https://github.com/dsego/strobe-tuner) (strobe-tuner), by Davorin Šego | GPL-3.0 | The prominence of a partial over its local background (its harmonic stack), used to choose the octave and to name the peaks of the spectrum; the high-pass under the range; the spectrum with its loudest peaks named |
| [Entropy Piano Tuner](https://gitlab.com/tp3/Entropy-Piano-Tuner), by Haye Hinrichsen and Christoph Wick | GPL-3.0 | The negative weights of its key recognizer's kernel, where the partials of a wrong octave would fall |
| [Tuneo](https://github.com/DonBraulio/tuneo), by Braulio Ríos | "MIT No-Competition" (MIT with a restriction on commercial app stores) | Following the note that is sounding (its octave) from one moment to the next |

The FFTs of this analysis are those of Rubber Band (its own FFT, in the
single-file build listed above).


Tools that build and test it
----------------------------

| Software | Licence | What for |
|---|---|---|
| [Gradle](https://gradle.org) and its wrapper (`gradle/wrapper/`, in the source) | Apache-2.0 | Builds the app |
| [Android Gradle Plugin](https://developer.android.com/build) and the Android SDK (build-tools, platform 36) | Apache-2.0 (the SDK under the Android Software Development Kit License) | Builds, signs and checks the APK |
| [Android NDK](https://developer.android.com/ndk) r29 (Clang, LLVM) | Apache-2.0 WITH LLVM-exception, and others in its NOTICE | Compiles the engine |
| [CMake](https://cmake.org) | BSD-3-Clause | Drives the compilation of the engine |
| [Kotlin compiler](https://kotlinlang.org) | Apache-2.0 | Compiles the window |
| [JUnit](https://junit.org/junit4/) 4.13.2 | EPL-1.0 | The tests of the Kotlin code |
| [GnuPG](https://gnupg.org) | GPL-3.0-or-later | Signs the APK, `SHA256SUMS` and the tag |
| [gh](https://cli.github.com) | MIT | Makes the releases on GitHub |
| [fdroidserver](https://gitlab.com/fdroid/fdroidserver) | AGPL-3.0-or-later | Makes the own F-Droid repository |
| [FFmpeg](https://ffmpeg.org) | GPL-3.0-or-later (as built by RPM Fusion; it is not in the app) | Made the short test files of `tests/native/data/` |
| [Inkscape](https://inkscape.org) | GPL-2.0-or-later | Draws the icon of the stores from its SVG |
