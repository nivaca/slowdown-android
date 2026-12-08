// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Pruebas de Youtube.kt, las de tests/test_youtube.py de py-slowdown que no
 * corren yt-dlp: los enlaces reconocidos, lo que yt-dlp recibe, sus líneas
 * de progreso y de audio, los nombres de lo descargado, las versiones y los
 * enlaces simbólicos del zip de Python.
 */
package io.github.nivaca.slowdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class YoutubeTest {
    private val id = "1ORFirKSpXs"

    @Test
    fun theVideoOfALink() {
        val links = listOf(
            "https://www.youtube.com/watch?v=1ORFirKSpXs&list=RD1ORFirKSpXs" to id,
            // (lo que YouTube añade después, de la radio o de la búsqueda, no cuenta)
            "https://www.youtube.com/watch?v=1ORFirKSpXs&list=RD1ORFirKSpXs&start_radio=1" +
                "&pp=ygUQY29sdHJhbmUgbGliZXJpYaAHAQ%3D%3D" to id,
            "https://www.youtube.com/watch?list=RD1ORFirKSpXs&start_radio=1&v=1ORFirKSpXs&pp=ygUQ%3D%3D" to id,
            "https://music.youtube.com/watch?v=1ORFirKSpXs&list=RD1ORFirKSpXs&si=Xy_1-2&feature=share" to id,
            "https://music.youtube.com/watch?v=1ORFirKSpXs&si=abc" to id,
            "youtube.com/watch?v=1ORFirKSpXs" to id,
            "  https://youtu.be/1ORFirKSpXs?t=42 " to id,
            "https://m.youtube.com/watch?feature=share&v=1ORFirKSpXs" to id,
            "https://www.youtube.com/shorts/1ORFirKSpXs" to id,
            "https://www.youtube-nocookie.com/embed/1ORFirKSpXs" to id,
            "https://www.youtube.com/playlist?list=RD1ORFirKSpXs" to null,
            "https://www.youtube.com/watch?v=short" to null,
            "https://notyoutube.com/watch?v=1ORFirKSpXs" to null,
            "https://vimeo.com/1ORFirKSpXs" to null,
            "ftp://youtube.com/watch?v=1ORFirKSpXs" to null,
            "/home/me/Liberia.mp3" to null,
            "" to null,
            "two words" to null,
        )
        for ((link, found) in links) assertEquals(link, found, Youtube.videoId(link))
    }

    @Test
    fun theLinkInWhatIsShared() {
        // The YouTube app shares the link alone; a browser, sometimes the title before it
        assertEquals("https://youtu.be/1ORFirKSpXs?si=abc", Youtube.linkIn("https://youtu.be/1ORFirKSpXs?si=abc"))
        assertEquals("https://youtu.be/1ORFirKSpXs", Youtube.linkIn("Liberia - John Coltrane\nhttps://youtu.be/1ORFirKSpXs"))
        assertNull(Youtube.linkIn("https://vimeo.com/1 and nothing else"))
        assertNull(Youtube.linkIn(""))
    }

    @Test
    fun theArgumentsAskForTheVideoAlone() {
        val args = Youtube.arguments(id, "/music")
        assertEquals("https://www.youtube.com/watch?v=1ORFirKSpXs", args.last())
        assertTrue("--no-playlist" in args && "--ignore-config" in args)
        assertEquals("bestaudio/best", args[args.indexOf("-f") + 1])
        assertEquals("/music", args[args.indexOf("-P") + 1])
        // (QuickJS, el entorno de JavaScript que va en el APK, primero)
        val withRuntime = Youtube.arguments(id, "/music", Youtube.runtime("/lib/libqjs.so"))
        assertEquals(listOf("--js-runtimes", "quickjs:/lib/libqjs.so"), withRuntime.take(2))
    }

    @Test
    fun theFastTryAsksTheVisionosClientAlone() {
        val fast = Youtube.arguments(id, "/music", Youtube.runtime("/lib/libqjs.so"), fast = true)
        assertEquals("youtube:player_client=visionos;skip=hls", fast[fast.indexOf("--extractor-args") + 1])
        assertEquals("https://www.youtube.com/watch?v=1ORFirKSpXs", fast.last())
        // (sin él, los clientes de yt-dlp, como en el escritorio)
        assertFalse("--extractor-args" in Youtube.arguments(id, "/music"))
    }

    @Test
    fun theBytesOfAProgressLine() {
        assertEquals(1024L to 3433755L, Youtube.bytes("1024 3433755 NA"))
        assertEquals(50L to 100L, Youtube.bytes("50 NA 100.0"))
        assertNull(Youtube.bytes("50 NA NA"))
    }

    @Test
    fun thePhasesOfYtDlpLines() {
        assertEquals(Youtube.Phase.READING, Youtube.phaseOf("[youtube] Extracting URL: https://www.youtube.com/watch?v=x"))
        assertEquals(Youtube.Phase.SOLVING, Youtube.phaseOf("[youtube] [jsc:quickjs] Solving JS challenges using quickjs"))
        assertEquals(Youtube.Phase.DOWNLOADING, Youtube.phaseOf("[info] dQw4w9WgXcQ: Downloading 1 format(s): 251"))
        assertEquals(Youtube.Phase.DOWNLOADING, Youtube.phaseOf("[download] Destination: /x/y.webm"))
        assertNull(Youtube.phaseOf("WARNING: something"))
    }

    @Test
    fun theBarMovesOnAndNeverBack() {
        val p = Youtube.Progress(0)
        // Python arranca: el tiempo mueve la barra, sin pasar del fin de la fase
        val a = p.at(1000)
        assertTrue(a > 0.0 && a < 0.15)
        assertTrue(p.at(60_000) <= 0.15 + 1e-9)
        p.line("[youtube] Extracting URL: https://www.youtube.com/watch?v=x", 60_000)
        assertEquals(Youtube.Phase.READING, p.phase)
        val b = p.at(61_000)
        assertTrue(b > a && b < 0.30)
        // Una línea de una fase anterior no la hace volver
        p.line("[youtube] x: Downloading webpage", 61_000)
        assertEquals(Youtube.Phase.READING, p.phase)
        // La descarga: lo que queda, por bytes
        val start = p.at(62_000)
        p.bytes(0, 1000, 62_000)
        assertEquals(Youtube.Phase.DOWNLOADING, p.phase)
        p.bytes(500, 1000, 62_500)
        assertEquals(start + (1 - start) / 2, p.at(62_500), 1e-9)
        // Otra vez, con los clientes lentos: la barra se queda donde estaba, y vuelve a avanzar
        val before = p.at(63_000)
        p.again(63_000)
        assertEquals(Youtube.Phase.SOLVING, p.phase)
        assertEquals(before, p.at(63_000), 1e-9)
        p.bytes(1000, 1000, 80_000)
        assertEquals(1.0, p.at(80_000), 1e-9)
    }

    @Test
    fun theShareDownloaded() {
        assertEquals(0.25, Youtube.share("50 200 NA")!!, 1e-12)
        assertEquals(0.5, Youtube.share("50 NA 100")!!, 1e-12)  // (sin total: el calculado)
        assertEquals(1.0, Youtube.share("300 200 NA")!!, 1e-12)
        assertNull(Youtube.share("50 NA NA"))
        assertNull(Youtube.share("NA 100 NA"))
    }

    @Test
    fun theAudioInWords() {
        assertEquals("Opus, 301 kbps", Youtube.audioOf("opus 301.2"))
        assertEquals("AAC, 258 kbps", Youtube.audioOf("mp4a.40.2 258"))
        assertEquals("Opus", Youtube.audioOf("opus NA"))
        assertEquals("", Youtube.audioOf("none NA"))
    }

    @Test
    fun whatIsADownloadOfTheVideo() {
        assertTrue(Youtube.isDownloadOf("Liberia [1ORFirKSpXs].webm", id))
        // (MediaStore puede cambiar la extensión según el tipo)
        assertTrue(Youtube.isDownloadOf("Liberia [1ORFirKSpXs].weba", id))
        assertFalse(Youtube.isDownloadOf("Liberia [1ORFirKSpXs].webm.part", id))
        assertFalse(Youtube.isDownloadOf("Liberia [1ORFirKSpXs].slx", id))
        assertFalse(Youtube.isDownloadOf("Liberia [1ORFirKSpXX].webm", id))
        assertFalse(Youtube.isDownloadOf("Liberia [1ORFirKSpXs]", id))
    }

    @Test
    fun whatYtDlpSaidOfTheChallenge() {
        assertTrue(Youtube.unsolved("WARNING: [youtube] n challenge solving failed"))
        assertTrue(Youtube.unsolved("ERROR: Only images are available for download"))
        assertFalse(Youtube.unsolved("ERROR: Video unavailable"))
    }

    @Test
    fun whenUpdatingYtDlpMayHelp() {
        assertTrue(Youtube.updateMayHelp("[youtube] abc: Requested format is not available"))
        assertTrue(Youtube.updateMayHelp("[youtube] abc: Unable to extract nsig function"))
        assertFalse(Youtube.updateMayHelp("[youtube] abc: Unable to download API page: [Errno 7] No address associated with hostname"))
        assertFalse(Youtube.updateMayHelp("[youtube] abc: Private video. Sign in if you've been granted access"))
        assertFalse(Youtube.updateMayHelp("[youtube] abc: Video unavailable"))
        assertFalse(Youtube.updateMayHelp("[youtube] abc: Sign in to confirm you’re not a bot"))
    }

    @Test
    fun whichVersionIsNewer() {
        assertTrue(Youtube.newer("2026.12.06", "2025.11.12"))
        assertTrue(Youtube.newer("2026.12.06.123456", "2026.12.06"))
        assertFalse(Youtube.newer("2026.12.06", "2026.12.06"))
        assertFalse(Youtube.newer("2025.11.12", "2026.01.01"))
    }

    @Test
    fun theTypeOfADownload() {
        // (Android refuses "audio/webm": WebM, even with only Opus in it, is video for its media store)
        assertEquals("video/webm", Youtube.mimeOf("webm"))
        assertEquals("audio/mp4", Youtube.mimeOf("M4A"))
        assertEquals("video/mp4", Youtube.mimeOf("mp4"))
    }

    @Test
    fun theSymlinksOfAZip() {
        // A zip as Termux's Python is: a library, and its short name as a link to it (its Unix mode, 0120777)
        val zip = File.createTempFile("python", ".zip")
        try {
            ZipOutputStream(zip.outputStream()).use { out ->
                for ((name, text) in listOf("usr/lib/libz.so.1.3.1" to "ELF…", "usr/lib/libz.so" to "libz.so.1.3.1")) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(text.toByteArray())
                    out.closeEntry()
                }
            }
            markAsLink(zip, "usr/lib/libz.so")
            assertEquals(setOf("usr/lib/libz.so"), Youtube.symlinks(zip))
        } finally {
            zip.delete()
        }
    }

    // Pone, en el directorio central, «hecho en Unix» y el modo de un enlace a la entrada NAME
    private fun markAsLink(zip: File, name: String) {
        val bytes = zip.readBytes()
        val wanted = name.toByteArray()
        var at = 0
        while (at < bytes.size - 46) {
            val central = bytes[at] == 0x50.toByte() && bytes[at + 1] == 0x4b.toByte() &&
                bytes[at + 2] == 0x01.toByte() && bytes[at + 3] == 0x02.toByte()
            if (central) {
                val length = (bytes[at + 28].toInt() and 0xff) or ((bytes[at + 29].toInt() and 0xff) shl 8)
                if (bytes.copyOfRange(at + 46, at + 46 + length).contentEquals(wanted)) {
                    RandomAccessFile(zip, "rw").use { f ->
                        f.seek(at + 5L)
                        f.write(3)  // (hecho en Unix)
                        f.seek(at + 38L)
                        val mode = 0xA1FF  // (0120777: un enlace simbólico)
                        f.write(byteArrayOf(0, 0, (mode and 0xff).toByte(), (mode shr 8).toByte()))
                    }
                    return
                }
            }
            at++
        }
        error("no entry $name")
    }
}
