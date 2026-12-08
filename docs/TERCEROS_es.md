Software de código abierto que usa Slowdown
===========================================

*(English: [THIRD-PARTY.md](THIRD-PARTY.md))*

Slowdown es software libre, bajo la Licencia Pública General de GNU,
versión 3 o posterior (GPL-3.0-or-later). Se apoya en el software de código
abierto que se lista aquí: lo que lleva el APK, y las herramientas con que
se compila y se prueba. Las licencias se dan con sus identificadores SPDX,
tal como las declara cada proyecto. Los textos completos están en
[`LICENSES/`](../LICENSES), y dentro de la aplicación (menú > Licencias).

Todas estas licencias permiten usarlo en un programa bajo la GPL 3. La
biblioteca Rubber Band está bajo la GPL 2 «o (a su elección) cualquier
versión posterior», y por eso se usa aquí bajo la GPL 3. El software bajo
la Licencia Apache 2.0 puede combinarse con un programa bajo la GPL 3 (no
con uno solo bajo la GPL 2). minimp3 está dedicado al dominio público
(CC0), y dr_flac y dr_wav pueden tomarse bajo cualquiera de sus dos
licencias (Unlicense o MIT sin atribución). libopus está bajo la licencia
BSD de tres cláusulas. FAAD2, como Rubber Band, está bajo la GPL 2 o
cualquier versión posterior, y se usa bajo la GPL 3; el aviso de derechos
que pide su licencia dice: «Code from FAAD2 is copyright (c) Nero AG,
www.nero.com». Lo que lleva Abrir de YouTube
(más abajo) añade la licencia de la Python Software Foundation, la Licencia
Pública de Mozilla 2.0 (la de los certificados) y dos compilaciones tomadas
de youtubedl-android, que está bajo la GPL 3 sola: por eso el APK entero
queda bajo la GPL 3, mientras que el código propio de Slowdown sigue bajo
la GPL 3 o posterior.


Lo que lleva el APK
-------------------

| Software | Versión | Licencia | Derechos | Para qué lo usa Slowdown |
|---|---|---|---|---|
| Slowdown | | GPL-3.0-or-later | © 2026 Nicolas Vaughan | La aplicación misma |
| [Rubber Band Library](https://breakfastquay.com/rubberband/) | 4.0.0 | GPL-2.0-or-later (o una licencia comercial de Particular Programs) | © 2007–2024 Particular Programs Ltd. | Cambia la velocidad sin cambiar la altura (sus motores R3 y R2) |
| [minimp3](https://github.com/lieff/minimp3) | commit `ea99364` (2026-07-27) | CC0-1.0 | lieff, dedicado al dominio público | Lee los archivos MP3 |
| [dr_flac](https://github.com/mackron/dr_libs) | 0.13.4 (commit `dfe8377`, 2026-08-31) | Unlicense OR MIT-0 | © 2023 David Reid | Lee los archivos FLAC |
| [dr_wav](https://github.com/mackron/dr_libs) | 0.14.6 (commit `dfe8377`, 2026-08-31) | Unlicense OR MIT-0 | © 2023 David Reid | Lee los archivos WAV, RF64 y AIFF |
| [libopus](https://opus-codec.org) | 1.6.1 | BSD-3-Clause | © 2001–2023 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin, Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de Castro Lopo, Mozilla, Amazon | Decodifica el Opus (en archivos WebM y Ogg: lo que más manda YouTube) |
| [FAAD2](https://github.com/knik0/faad2) | 2.11.4 | GPL-2.0-or-later | © 2003–2005 M. Bakker, Nero AG, y los colaboradores de FAAD2 | Decodifica el AAC, también el HE-AAC (en archivos MP4 y M4A, y en Matroska) |
| [Kotlin standard library](https://kotlinlang.org) | 2.2.10 | Apache-2.0 | © JetBrains s.r.o. y los colaboradores de Kotlin | El lenguaje de la ventana |
| [LLVM libc++ y libc++abi](https://libcxx.llvm.org), del NDK de Android r29 | 29.0.14206865 | Apache-2.0 WITH LLVM-exception (las partes antiguas: NCSA, como dice el aviso del NDK) | Los colaboradores del proyecto LLVM | La biblioteca de C++, enlazada en el motor |
| [Material Icons](https://github.com/google/material-design-icons) | | Apache-2.0 | © Google LLC | Las formas de los botones (tocar, pausa, las flechas…), dibujadas con sus trazos |

El código de Rubber Band, minimp3, dr_flac y dr_wav está en
[`third_party/`](../third_party), cada uno con su licencia, tal como lo
publican sus autores. De libopus (la versión `opus-1.6.1.tar.gz`,
comprobada con el SHA-256 que publica Xiph.Org) se guarda solo lo que
decodifica, sin cambios: `celt/`, `silk/` con su código en coma flotante,
`src/` e `include/`, con su licencia y sus listas de fuentes; no sus redes
neuronales (`dnn/`, 23 MB, apagadas también en su compilación por
omisión), sus pruebas ni sus programas de demostración. De FAAD2 (la
etiqueta `2.11.4`) se guarda solo la biblioteca (`libfaad/` e
`include/neaacdec.h`), sin cambios, con su licencia; no su programa
`faad`. Los dos se compilan con `app/src/main/cpp/codecs.cmake`, con las
definiciones de sus propios archivos de compilación. Los lectores de los
contenedores que los rodean (WebM y Matroska, Ogg, MP4 también fragmentado
como lo manda DASH) son código propio de Slowdown, escrito a partir de las
especificaciones de los formatos. De Rubber Band solo se compilan sus propios archivos:
su compilación de un solo archivo (`single/RubberBandSingle.cpp`, con su FFT
y su remuestreador propios); nada del código que trae de otros (`src/ext/`:
KissFFT, el remuestreador de Speex, getopt…) entra en la aplicación. Los 62
archivos que se compilan llevan todos el mismo aviso, de Particular
Programs Ltd. bajo la GPL 2 o posterior.

El icono de la aplicación es el de py-slowdown, de Nicolas Vaughan
(GPL-3.0-or-later).

La aplicación no usa ninguna otra biblioteca: la ventana se hace con los
controles de Android, el sonido sale por AAudio de Android, y los formatos
que la aplicación no lee por sí misma (Vorbis, ALAC, el sonido de un video
en otros códecs, y el AAC o el Opus cuyo contenedor no entienden sus
lectores) los decodifican los códecs de Android. Esos son del sistema del
teléfono, no del APK. La única excepción es Abrir de YouTube, que sigue.


Lo que lleva Abrir de YouTube
-----------------------------

Abrir de YouTube descarga el audio de un video con
[yt-dlp](https://github.com/yt-dlp/yt-dlp), como py-slowdown en el
escritorio. Allí yt-dlp es un programa aparte, que el usuario instala; un
teléfono no lo tiene, así que el APK lo lleva, con un Python que lo corre y
QuickJS para resolver el acertijo en JavaScript de YouTube. Python y QuickJS
son las compilaciones de
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android)
0.18.1: la compilación toma de su AAR, en Maven Central, solo tres archivos
(`libpython.so`, el intérprete; `libpython.zip.so`, su biblioteca, con lo
que necesita; `libqjs.so`), no su código en Kotlin. Su Python lo compiló
para Android [Termux](https://github.com/termux/termux-packages) (sus
guiones de compilación, bajo Apache-2.0). yt-dlp es el zipapp de su versión
2026.12.06, que la compilación descarga y comprueba con su SHA-256; luego la
aplicación puede ponerlo al día (menú > Poner al día yt-dlp), y yt-dlp
comprueba lo que descarga. Nada de este código se cambió; el código propio
de Slowdown para esto (`Youtube.kt`, `YtDlp.kt`) traduce `youtube.py` de
py-slowdown.

| Software | Versión | Licencia | Derechos | Qué hace aquí |
|---|---|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | 2026.12.06 | Unlicense | Los colaboradores de yt-dlp | Descarga el audio del video |
| [yt-dlp-ejs](https://github.com/yt-dlp/ejs), dentro de yt-dlp, con [astring](https://github.com/davidbonnet/astring) 1.9.0 y [meriyah](https://github.com/meriyah/meriyah) 7.4.2 | 0.9.0 | Unlicense AND MIT AND ISC | Los colaboradores de yt-dlp; © 2015 David Bonnet; © 2019 KFlash y otros | Resuelve el acertijo en JavaScript de YouTube, corrido por QuickJS |
| [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) | 0.18.1 | GPL-3.0-only | yausername, JunkFood02 y colaboradores | Sus compilaciones de Python y QuickJS para Android (su código no se usa) |
| [Python](https://www.python.org) | 3.12.11 | PSF-2.0 | © 2001–2025 Python Software Foundation | Corre yt-dlp |
| [QuickJS](https://bellard.org/quickjs/) | 2025-04-26 | MIT | © 2017–2025 Fabrice Bellard y Charlie Gordon | El entorno de JavaScript de yt-dlp |
| [OpenSSL](https://www.openssl.org) | 3.5.2 | Apache-2.0 | © 1998–2025 The OpenSSL Project Authors | TLS y resúmenes de Python |
| [SQLite](https://sqlite.org) | 3.50.4 | blessing (dominio público) | D. Richard Hipp y otros | `sqlite3` de Python, que yt-dlp carga |
| [zlib](https://zlib.net) | 1.3.1 | Zlib | © 1995–2024 Jean-loup Gailly y Mark Adler | Compresión, en Python |
| [bzip2](https://sourceware.org/bzip2/) | 1.0.8 | bzip2-1.0.6 | © 1996–2019 Julian Seward | Compresión, en Python |
| [XZ Utils](https://tukaani.org/xz/) (liblzma) | 5.8.1 | 0BSD | Lasse Collin y otros | Compresión, en Python |
| [libffi](https://sourceware.org/libffi/) | | MIT | © 1996–2025 Anthony Green, Red Hat, Inc. y otros | `ctypes` de Python |
| [Expat](https://libexpat.github.io) | | MIT | © 1997–2000 Thai Open Source Software Center Ltd y Clark Cooper; © 2001–2025 los mantenedores de Expat | El lector de XML de Python |
| [ncurses](https://invisible-island.net/ncurses/) | 6.5 | MIT (al estilo X11) | © 2018–2024 Thomas E. Dickey; © 1998–2017 Free Software Foundation, Inc. | Parte de la compilación de Python (la terminal; aquí no se usa) |
| [GNU Readline](https://tiswww.case.edu/php/chet/readline/rltop.html) | 8.3 | GPL-3.0-or-later | © 1987–2025 Free Software Foundation, Inc. | Parte de la compilación de Python (aquí no se usa) |
| [GNU dbm](https://www.gnu.org.ua/software/gdbm/) (gdbm) | | GPL-3.0-or-later | © 1990–2025 Free Software Foundation, Inc. | Parte de la compilación de Python (aquí no se usa) |
| libcrypt (Termux) | | BSD-2-Clause | Termux | Parte de la compilación de Python |
| [libandroid-support](https://github.com/termux/libandroid-support) (Termux) | | Apache-2.0 AND MIT | Termux y colaboradores | Lo que le falta a la biblioteca de C de Android, para Python |
| libandroid-posix-semaphore (Termux) | | MIT | Termux | Semáforos POSIX, para Python |
| [mutagen](https://github.com/quodlibet/mutagen) | 1.47.0 | GPL-2.0-or-later | © 2005 Michael Urman, Joe Wreschnig, Christoph Reiter y otros | Viene con el Python de youtubedl-android (yt-dlp lo usa para escribir etiquetas, que Slowdown no pide) |
| [PyCryptodome](https://www.pycryptodome.org) (pycryptodomex) | 3.23.0 | BSD-2-Clause (en parte, de dominio público) | Helder Eijs y otros | Viene con el Python de youtubedl-android (yt-dlp lo usa en algunos sitios) |
| [Certificados de las autoridades](https://wiki.mozilla.org/CA) (CA certificates), los de Mozilla | | MPL-2.0 | Mozilla Foundation | Las autoridades en que confía el TLS de Python |

La biblioteca de C++ que hay dentro de `libpython.zip.so` es libc++ de
LLVM (en la lista de arriba), tal como la compila el NDK de Android r28.

Es la única parte de Slowdown que se conecta a internet, y solo al usar
Abrir de YouTube o Poner al día yt-dlp: la aplicación pide el permiso
INTERNET de Android solo para eso.


De dónde viene el análisis de las notas
---------------------------------------

Las Notas de Slowdown (Buscar la nota, Seguir la altura, el espectro de la
selección y el tono de referencia) son las de py-slowdown 1.9 y 2.0. Su código
es el de py-slowdown, traducido de Python a C++ y Kotlin; su detector de la
altura llegó a py-slowdown desde py-tuner, ambos del mismo autor:

| Software | Licencia | Lo que Slowdown tomó de él |
|---|---|---|
| [py-slowdown](https://github.com/nivaca/py-slowdown) 2.0.0, de Nicolas Vaughan | GPL-3.0-or-later | Código traducido: `notes.py` (la nota de un trozo, por la suma de sus armónicos sobre el espectro promediado; el tono de referencia) a `app/src/main/cpp/notes.cpp`, y `pitch.py` (el detector de la altura, el seguimiento de un trozo, sus notas, el espectro con sus picos más claros nombrados) a `app/src/main/cpp/pitch.cpp`; sus pruebas, a `tests/native/test_notes.cpp` y `test_pitch.cpp`; el dibujo de la curva y del espectro, y el elemento `<pitch>` del `.slx` |
| [py-tuner](https://github.com/nivaca/py-tuner), de Nicolas Vaughan | GPL-3.0-or-later | Por medio de py-slowdown, cuyo `pitch.py` se copió de py-tuner 0.3.0: el período por el método de McLeod, la octava elegida por los armónicos y cada armónico medido con exactitud para ajustar la fundamental con la inarmonicidad de una cuerda |

py-tuner debe algunas ideas de ese detector a otros tres afinadores, cuyo
código se leyó para py-tuner, sin copiarlo (ni py-tuner, ni py-slowdown, ni
Slowdown tienen nada de él):

| Software | Licencia | Las ideas que llegaron a Slowdown por py-tuner |
|---|---|---|
| [Strobie](https://github.com/dsego/strobe-tuner) (strobe-tuner), de Davorin Šego | GPL-3.0 | La prominencia de una parcial sobre el fondo que la rodea (su pila de armónicos), con la que se elige la octava y se nombran los picos del espectro; el filtro paso alto bajo el margen; el espectro con sus picos más fuertes nombrados |
| [Entropy Piano Tuner](https://gitlab.com/tp3/Entropy-Piano-Tuner), de Haye Hinrichsen y Christoph Wick | GPL-3.0 | Los pesos negativos del núcleo de su reconocedor de teclas, donde caerían las parciales de una octava equivocada |
| [Tuneo](https://github.com/DonBraulio/tuneo), de Braulio Ríos | "MIT No-Competition" (MIT con una restricción sobre las tiendas comerciales de aplicaciones) | Seguir la nota que suena (su octava) de un instante al siguiente |

Las FFT de este análisis son las de Rubber Band (su propia FFT, en la
compilación de un solo archivo que se nombra arriba).


Herramientas con que se compila y se prueba
-------------------------------------------

| Software | Licencia | Para qué |
|---|---|---|
| [Gradle](https://gradle.org) y su envoltorio (`gradle/wrapper/`, en el código) | Apache-2.0 | Compila la aplicación |
| [Android Gradle Plugin](https://developer.android.com/build) y el SDK de Android (build-tools, plataforma 36) | Apache-2.0 (el SDK, bajo la Android Software Development Kit License) | Compila, firma y comprueba el APK |
| [NDK de Android](https://developer.android.com/ndk) r29 (Clang, LLVM) | Apache-2.0 WITH LLVM-exception, y otras en su NOTICE | Compila el motor |
| [CMake](https://cmake.org) | BSD-3-Clause | Dirige la compilación del motor |
| [Compilador de Kotlin](https://kotlinlang.org) | Apache-2.0 | Compila la ventana |
| [JUnit](https://junit.org/junit4/) 4.13.2 | EPL-1.0 | Las pruebas del código en Kotlin |
| [GnuPG](https://gnupg.org) | GPL-3.0-or-later | Firma el APK, `SHA256SUMS` y la etiqueta |
| [gh](https://cli.github.com) | MIT | Hace las versiones en GitHub |
| [fdroidserver](https://gitlab.com/fdroid/fdroidserver) | AGPL-3.0-or-later | Hace el repositorio propio de F-Droid |
| [FFmpeg](https://ffmpeg.org) | GPL-3.0-or-later (como lo compila RPM Fusion; no está en la aplicación) | Hizo los archivos cortos de prueba de `tests/native/data/` |
| [Inkscape](https://inkscape.org) | GPL-2.0-or-later | Dibuja el icono de las tiendas desde su SVG |
