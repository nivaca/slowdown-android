// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Lo que lleva el APK de otros, con su versión, sus autores y su licencia:
 * la ventana lo muestra (menú > Licencias), con el texto entero de cada
 * licencia, que va en los assets (LICENSES/ del código). docs/THIRD-PARTY.md
 * dice lo mismo, y para qué sirve cada cosa; una prueba comprueba que las
 * dos listas y los textos no se separen.
 */
package io.github.nivaca.slowdown

/** A piece of software that the APK carries: its name and version, who holds its copyright, its licence as an SPDX
 * expression, and the files of LICENSES/ with the full texts. */
data class Component(
    val name: String,
    val version: String,
    val holder: String,
    val license: String,
    val files: List<String>,
    val url: String,
)

object Licenses {
    val components = listOf(
        Component("Slowdown", "", "© 2026 Nicolas Vaughan", "GPL-3.0-or-later",
            listOf("GPL-3.0-or-later.txt"), "https://github.com/nivaca/slowdown-android"),
        Component("Rubber Band Library", "4.0.0", "© 2007–2024 Particular Programs Ltd.",
            "GPL-2.0-or-later", listOf("GPL-2.0-or-later.txt"), "https://breakfastquay.com/rubberband/"),
        Component("minimp3", "", "lieff", "CC0-1.0",
            listOf("CC0-1.0.txt"), "https://github.com/lieff/minimp3"),
        Component("dr_flac", "0.13.4", "© 2023 David Reid", "Unlicense OR MIT-0",
            listOf("Unlicense.txt", "MIT-0.txt"), "https://github.com/mackron/dr_libs"),
        Component("dr_wav", "0.14.6", "© 2023 David Reid", "Unlicense OR MIT-0",
            listOf("Unlicense.txt", "MIT-0.txt"), "https://github.com/mackron/dr_libs"),
        // Los decodificadores de Opus y AAC (en packets.cpp, tras los lectores propios de WebM, Ogg y MP4)
        Component("libopus", "1.6.1", "© 2001–2023 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin, " +
            "Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de Castro Lopo, Mozilla, Amazon",
            "BSD-3-Clause", listOf("BSD-3-Clause.txt"), "https://opus-codec.org"),
        Component("FAAD2", "2.11.4", "© 2003–2005 M. Bakker, Nero AG. Code from FAAD2 is copyright (c) Nero AG, " +
            "www.nero.com", "GPL-2.0-or-later", listOf("GPL-2.0-or-later.txt"), "https://github.com/knik0/faad2"),
        Component("Kotlin standard library", "2.2.10", "© JetBrains s.r.o. and Kotlin contributors",
            "Apache-2.0", listOf("Apache-2.0.txt"), "https://kotlinlang.org"),
        Component("LLVM libc++, libc++abi (Android NDK r29)", "", "The LLVM Project contributors",
            "Apache-2.0 WITH LLVM-exception", listOf("LLVM-libcxx.txt"), "https://libcxx.llvm.org"),
        Component("Material Icons", "", "© Google LLC", "Apache-2.0",
            listOf("Apache-2.0.txt"), "https://github.com/google/material-design-icons"),
        // Lo que lleva Abrir de YouTube: yt-dlp, y el Python y el QuickJS que lo corren (de youtubedl-android)
        Component("yt-dlp", "2026.12.06", "yt-dlp contributors", "Unlicense",
            listOf("Unlicense.txt"), "https://github.com/yt-dlp/yt-dlp"),
        Component("yt-dlp-ejs (inside yt-dlp, with astring 1.9.0 and meriyah 7.4.2)", "0.9.0",
            "yt-dlp contributors; © 2015 David Bonnet (astring); © 2019 KFlash and others (meriyah)",
            "Unlicense AND MIT AND ISC", listOf("Unlicense.txt", "MIT.txt", "ISC.txt"), "https://github.com/yt-dlp/ejs"),
        Component("youtubedl-android (its Python and QuickJS builds)", "0.18.1", "yausername, JunkFood02 and contributors",
            "GPL-3.0-only", listOf("GPL-3.0-or-later.txt"), "https://github.com/JunkFood02/youtubedl-android"),
        Component("Python", "3.12.11", "© 2001–2025 Python Software Foundation", "PSF-2.0",
            listOf("PSF-2.0.txt"), "https://www.python.org"),
        Component("QuickJS", "2025-04-26", "© 2017–2025 Fabrice Bellard and Charlie Gordon", "MIT",
            listOf("MIT.txt"), "https://bellard.org/quickjs/"),
        Component("OpenSSL", "3.5.2", "© 1998–2025 The OpenSSL Project Authors", "Apache-2.0",
            listOf("Apache-2.0.txt"), "https://www.openssl.org"),
        Component("SQLite", "3.50.4", "D. Richard Hipp and others, dedicated to the public domain", "blessing",
            listOf("blessing.txt"), "https://sqlite.org"),
        Component("zlib", "1.3.1", "© 1995–2024 Jean-loup Gailly and Mark Adler", "Zlib",
            listOf("Zlib.txt"), "https://zlib.net"),
        Component("bzip2", "1.0.8", "© 1996–2019 Julian Seward", "bzip2-1.0.6",
            listOf("bzip2-1.0.6.txt"), "https://sourceware.org/bzip2/"),
        Component("XZ Utils (liblzma)", "5.8.1", "Lasse Collin and others", "0BSD",
            listOf("0BSD.txt"), "https://tukaani.org/xz/"),
        Component("libffi", "", "© 1996–2025 Anthony Green, Red Hat, Inc. and others", "MIT",
            listOf("MIT.txt"), "https://sourceware.org/libffi/"),
        Component("Expat", "", "© 1997–2000 Thai Open Source Software Center Ltd and Clark Cooper; © 2001–2025 Expat maintainers",
            "MIT", listOf("MIT.txt"), "https://libexpat.github.io"),
        Component("ncurses", "6.5", "© 2018–2024 Thomas E. Dickey; © 1998–2017 Free Software Foundation, Inc.", "MIT",
            listOf("MIT.txt"), "https://invisible-island.net/ncurses/"),
        Component("GNU Readline", "8.3", "© 1987–2025 Free Software Foundation, Inc.", "GPL-3.0-or-later",
            listOf("GPL-3.0-or-later.txt"), "https://tiswww.case.edu/php/chet/readline/rltop.html"),
        Component("GNU dbm (gdbm)", "", "© 1990–2025 Free Software Foundation, Inc.", "GPL-3.0-or-later",
            listOf("GPL-3.0-or-later.txt"), "https://www.gnu.org.ua/software/gdbm/"),
        Component("libcrypt (Termux)", "", "Termux", "BSD-2-Clause",
            listOf("BSD-2-Clause.txt"), "https://github.com/termux/termux-packages"),
        Component("libandroid-support (Termux)", "", "Termux and contributors", "Apache-2.0 AND MIT",
            listOf("Apache-2.0.txt", "MIT.txt"), "https://github.com/termux/libandroid-support"),
        Component("libandroid-posix-semaphore (Termux)", "", "Termux", "MIT",
            listOf("MIT.txt"), "https://github.com/termux/termux-packages"),
        Component("mutagen", "1.47.0", "© 2005 Michael Urman, Joe Wreschnig, Christoph Reiter and others",
            "GPL-2.0-or-later", listOf("GPL-2.0-or-later.txt"), "https://github.com/quodlibet/mutagen"),
        Component("PyCryptodome (pycryptodomex)", "3.23.0", "Helder Eijs and others (in part in the public domain)",
            "BSD-2-Clause", listOf("BSD-2-Clause.txt", "Unlicense.txt"), "https://www.pycryptodome.org"),
        Component("CA certificates (Mozilla's, for Python's TLS)", "", "Mozilla Foundation", "MPL-2.0",
            listOf("MPL-2.0.txt"), "https://wiki.mozilla.org/CA"),
    )

    /** TEXT for a narrow screen: the lines of each paragraph joined, so that it wraps to the width (the texts
     * break their lines at about 72 characters); paragraphs, and the lines of a heading or a list, stay apart. */
    fun reflow(text: String): String =
        text.replace("\r\n", "\n").split(Regex("\n[ \t]*\n")).joinToString("\n\n") { paragraph ->
            val lines = paragraph.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val out = StringBuilder()
            var afterHeading = false
            for (line in lines) {
                // Un título corto en mayúsculas va en su renglón, y también una línea que empieza un punto
                val heading = line.length < 60 && line == line.uppercase() && line.any { it.isLetter() }
                val item = Regex("^([0-9]+\\.|\\([a-z0-9]+\\)|[-*•])\\s").containsMatchIn(line)
                if (out.isNotEmpty()) out.append(if (heading || item || afterHeading) "\n" else " ")
                out.append(line)
                afterHeading = heading
            }
            out.toString()
        }
}
