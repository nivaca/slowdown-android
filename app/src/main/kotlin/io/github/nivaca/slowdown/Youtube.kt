// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El audio de un video de YouTube (o de YouTube Music), como en py-slowdown
 * (youtube.py): videoId reconoce el enlace (watch?v=, youtu.be/, shorts/,
 * music.youtube.com…) y se queda solo con el video, aunque el enlace sea de
 * una lista; arguments da lo que yt-dlp recibe para guardar el audio tal como
 * YouTube lo manda (Opus o AAC, sin convertirlo), con el título y la identidad
 * del video en el nombre («Título [ID].webm»); share y audioOf leen las líneas
 * que yt-dlp escribe para nosotros. Aquí no hay nada de Android: YtDlp.kt corre
 * el programa, y MainActivity guarda el audio en Música/Slowdown.
 */
package io.github.nivaca.slowdown

import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import java.net.URLDecoder

object Youtube {
    // Los sitios de YouTube cuyos enlaces se reconocen
    private val HOSTS = listOf("youtube.com", "youtu.be", "youtube-nocookie.com")
    // Una identidad de video: once letras, cifras, «-» o «_»
    private val ID = Regex("[A-Za-z0-9_-]{11}")
    // What yt-dlp leaves half downloaded, or on the way; never opened
    val PARTIAL = listOf(".part", ".ytdl", ".temp", ".slx")
    // Las líneas que yt-dlp escribe para nosotros (--print y --progress-template) empiezan así
    const val MARK = "@@"

    /** The id of the YouTube video that TEXT links to, or null if it is not such a link. A link to a list
     * (…&list=…) gives the video it shows, never the list. */
    fun videoId(text: String): String? {
        var link = text.trim()
        if (link.isEmpty() || link.any { it.isWhitespace() }) return null
        if ("://" !in link) link = "https://$link"  // (www.youtube.com/watch?v=… pegado sin el esquema)
        val uri = try { URI(link) } catch (_: Exception) { return null }
        if (uri.scheme?.lowercase() !in listOf("http", "https")) return null
        val host = (uri.host ?: return null).lowercase()
        if (HOSTS.none { host == it || host.endsWith(".$it") }) return null
        val path = (uri.rawPath ?: "").split("/").filter { it.isNotEmpty() }
        val found = when {
            host.endsWith("youtu.be") -> path.firstOrNull()
            path.firstOrNull() == "watch" -> query(uri.rawQuery)["v"]
            path.size >= 2 && path[0] in listOf("shorts", "embed", "live", "v") -> path[1]
            else -> null
        }
        return found?.takeIf { ID.matches(it) }
    }

    // The first value of each key of a query (as Python's parse_qs, which keeps only non-empty values)
    private fun query(raw: String?): Map<String, String> {
        val out = mutableMapOf<String, String>()
        for (pair in (raw ?: "").split("&")) {
            val key = pair.substringBefore("=")
            val value = pair.substringAfter("=", "")
            if (key.isEmpty() || value.isEmpty()) continue
            val name = try { URLDecoder.decode(key, "UTF-8") } catch (_: Exception) { continue }
            if (name !in out) out[name] = try { URLDecoder.decode(value, "UTF-8") } catch (_: Exception) { continue }
        }
        return out
    }

    /** The first YouTube link in TEXT (what another app shares: the link alone, or a title and the link). */
    fun linkIn(text: String): String? = text.split(Regex("\\s+")).firstOrNull { videoId(it) != null }

    /** The plain address of the video ID (no list, no time). */
    fun watchUrl(id: String) = "https://www.youtube.com/watch?v=$id"

    /** Whether the file NAME is the audio of video ID, as yt-dlp names it: «Title [ID].ext» (not a part). */
    fun isDownloadOf(name: String, id: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot < 0) return false
        val stem = name.substring(0, dot)
        val ext = name.substring(dot).lowercase()
        return stem.endsWith("[$id]") && ext !in PARTIAL
    }

    /** yt-dlp's arguments to save the audio of video ID in FOLDER, with the JavaScript RUNTIME option, and to
     * tell us, one line each, its title, its audio, how much it has downloaded and where the file ended up. */
    fun arguments(id: String, folder: String, runtime: List<String> = emptyList(), fast: Boolean = false): List<String> =
        runtime + (if (fast) FAST else emptyList()) + listOf(
        "--no-playlist", "--no-mtime", "--newline", "--no-colors", "--ignore-config", "--no-simulate",
        // (el mejor audio, tal cual; si no lo hay aparte, el video entero, que también se lee)
        "-f", "bestaudio/best",
        "-P", folder,
        // (el título cortado a 150 bytes, que algunos sistemas de archivos no admiten nombres largos)
        "-o", "%(title).150B [%(id)s].%(ext)s",
        "--progress",
        "--progress-template", "download:${MARK}P %(progress.downloaded_bytes)s %(progress.total_bytes)s " +
            "%(progress.total_bytes_estimate)s",
        "--print", "before_dl:${MARK}T %(title)s",
        "--print", "before_dl:${MARK}A %(acodec)s %(abr)s",
        "--print", "after_move:${MARK}F %(filepath)s",
        "--", watchUrl(id),
    )

    /** The first try, which asks YouTube's visionos client alone: it gives the same audio without the JavaScript
     * challenge, which QuickJS takes 10 to 15 s to solve on a phone, and without the list of the HLS formats. If it
     * fails, the download is tried again with yt-dlp's own clients. */
    val FAST = listOf("--extractor-args", "youtube:player_client=visionos;skip=hls")

    /** yt-dlp's option for QuickJS at PATH, its JavaScript runtime here. */
    fun runtime(path: String) = listOf("--js-runtimes", "quickjs:$path")

    /** The share downloaded (0 to 1) that a progress line of ours says, or null. */
    fun share(line: String): Double? {
        val words = line.trim().split(Regex("\\s+"))
        if (words.size < 2) return null
        val done = words[0].toDoubleOrNull() ?: return null
        // (el total, si yt-dlp lo sabe; si no, lo que calcula)
        for (total in words.subList(1, minOf(3, words.size))) {
            val t = total.toDoubleOrNull() ?: continue
            if (t > 0) return minOf(1.0, done / t)
        }
        return null
    }

    /** The bytes downloaded and the total (or what yt-dlp estimates) that a progress line of ours says, or null. */
    fun bytes(line: String): Pair<Long, Long>? {
        val words = line.trim().split(Regex("\\s+"))
        val done = words.getOrNull(0)?.toDoubleOrNull() ?: return null
        val total = words.drop(1).take(2).firstNotNullOfOrNull { w -> w.toDoubleOrNull()?.takeIf { it > 0 } } ?: return null
        return done.toLong() to total.toLong()
    }

    /** What a download is doing, in the order it does it. */
    enum class Phase { PREPARING, STARTING, READING, SOLVING, DOWNLOADING }

    /** The phase that a line of yt-dlp begins, or null. */
    fun phaseOf(line: String): Phase? = when {
        line.startsWith("[download] Destination") || line.startsWith("[info]") && "Downloading" in line ->
            Phase.DOWNLOADING
        "Solving JS challenges" in line -> Phase.SOLVING
        line.startsWith("[youtube]") -> Phase.READING
        else -> null
    }

    /**
     * Where a download is, from 0 to 1, for its bar. The phases that say nothing while they last (Python starting,
     * the video's page, the challenge) move the bar by time, ever more slowly toward their end; the download moves
     * it by bytes over what is left. It never goes back, also when the download is tried again. NOW is in
     * milliseconds, from any clock.
     */
    class Progress(now: Long, first: Phase = Phase.STARTING) {
        var phase = first
            private set
        var done = 0L
            private set
        var total = 0L
            private set
        private var since = now
        private var base = 0.0
        private var shown = 0.0

        // Hasta dónde llega cada fase que avanza por tiempo, y en cuántos segundos hace casi dos tercios de eso
        private fun end(p: Phase) = when (p) {
            Phase.PREPARING -> 0.10
            Phase.STARTING -> 0.15
            Phase.READING -> 0.30
            Phase.SOLVING -> 0.60
            Phase.DOWNLOADING -> 1.0
        }
        private fun pace(p: Phase) = when (p) {
            Phase.PREPARING -> 6.0
            Phase.STARTING -> 2.0
            Phase.READING -> 1.5
            Phase.SOLVING -> 10.0
            Phase.DOWNLOADING -> 1.0
        }

        /** A line of yt-dlp: its phase, if it begins a later one. */
        @Synchronized
        fun line(line: String, now: Long) {
            val p = phaseOf(line) ?: return
            if (p.ordinal > phase.ordinal) enter(p, now)
        }

        /** The download is tried again (with the slower clients): the challenge comes, the bar stays. */
        @Synchronized
        fun again(now: Long) {
            done = 0
            total = 0
            enter(Phase.SOLVING, now, force = true)
        }

        @Synchronized
        fun enter(p: Phase, now: Long, force: Boolean = false) {
            if (!force && p.ordinal <= phase.ordinal) return
            base = at(now)
            phase = p
            since = now
        }

        /** Bytes downloaded, of TOTAL. */
        @Synchronized
        fun bytes(done: Long, total: Long, now: Long) {
            if (phase != Phase.DOWNLOADING) enter(Phase.DOWNLOADING, now)
            this.done = done
            this.total = total
        }

        /** Where the bar is at NOW. */
        @Synchronized
        fun at(now: Long): Double {
            val value = if (phase == Phase.DOWNLOADING) {
                if (total > 0) base + (1 - base) * minOf(1.0, done.toDouble() / total) else base
            } else {
                // (por tiempo: se acerca al final de la fase sin llegar nunca)
                val t = (now - since).coerceAtLeast(0) / 1000.0
                val goal = maxOf(base, end(phase))
                base + (goal - base) * (1 - kotlin.math.exp(-t / pace(phase)))
            }
            shown = maxOf(shown, value)
            return shown
        }
    }

    /** The audio that a line of ours says (codec and kbit/s), in words: "Opus, 301 kbps". */
    fun audioOf(line: String): String {
        val words = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val codec = words.firstOrNull() ?: "none"
        // mp4a.40.2 is AAC
        val name = when {
            codec == "opus" -> "Opus"
            codec == "vorbis" -> "Vorbis"
            codec.startsWith("mp4a") -> "AAC"
            else -> codec
        }
        val rate = words.getOrNull(1)?.toDoubleOrNull()?.let { Math.rint(it).toInt() }
            ?: return if (codec != "none") name else ""
        return "$name, $rate kbps"
    }

    /** Whether what yt-dlp said (its errors and warnings) means that YouTube's JavaScript challenge was not
     * solved: then only pictures are offered, or nothing. */
    fun unsolved(said: String): Boolean = said.lowercase().let { "challenge" in it || "only images" in it }

    /** Whether a newer yt-dlp may get past the error MESSAGE: not when the network failed, nor when the video
     * itself cannot be had (private, removed, for members, asking to sign in). */
    fun updateMayHelp(message: String): Boolean {
        val m = message.lowercase()
        val notYtDlp = listOf("errno", "timed out", "network is unreachable", "temporary failure in name resolution",
            "private video", "video unavailable", "has been removed", "members-only", "join this channel",
            "sign in", "not available in your country", "premieres in", "live event will begin")
        return notYtDlp.none { it in m }
    }

    /** Whether version A of yt-dlp (as 2026.12.06, or 2026.12.06.123456 for a nightly) is newer than B. */
    fun newer(a: String, b: String): Boolean {
        val x = a.trim().split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.trim().split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { 0 }
            val q = y.getOrElse(i) { 0 }
            if (p != q) return p > q
        }
        return false
    }

    /** The MIME type to keep a download with EXT (webm, m4a…) under, as Android's media store knows them: WebM
     * only as video, even with Opus alone in it ("audio/webm" is refused). */
    fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "webm", "weba" -> "video/webm"
        "m4a", "mp4a", "aac" -> "audio/mp4"
        "opus", "ogg", "oga" -> "audio/ogg"
        "mp3" -> "audio/mpeg"
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        else -> "application/octet-stream"
    }

    /** The entries of the zip FILE that are symbolic links (as Termux's Python keeps its libraries: libz.so →
     * libz.so.1.3.1), read from the zip's central directory, where the Unix mode of each entry is. */
    fun symlinks(file: File): Set<String> {
        RandomAccessFile(file, "r").use { zip ->
            // El final del directorio central: su firma está en los últimos 64 KiB (con el comentario)
            val tail = minOf(zip.length(), 65_557L).toInt()
            val end = ByteArray(tail)
            zip.seek(zip.length() - tail)
            zip.readFully(end)
            var at = tail - 22
            while (at >= 0 && le32(end, at) != 0x06054b50L) at--
            if (at < 0) return emptySet()
            val count = le16(end, at + 10)
            val size = le32(end, at + 12).toInt()
            val start = le32(end, at + 16)
            val dir = ByteArray(size)
            zip.seek(start)
            zip.readFully(dir)
            val out = mutableSetOf<String>()
            var p = 0
            repeat(count) {
                if (le32(dir, p) != 0x02014b50L) return out
                val madeBy = le16(dir, p + 4) shr 8  // 3: Unix
                val nameLength = le16(dir, p + 28)
                val extra = le16(dir, p + 30)
                val comment = le16(dir, p + 32)
                val mode = (le32(dir, p + 38) shr 16).toInt()
                val name = String(dir, p + 46, nameLength, Charsets.UTF_8)
                if (madeBy == 3 && mode and 0xF000 == 0xA000) out += name
                p += 46 + nameLength + extra + comment
            }
            return out
        }
    }

    private fun le16(b: ByteArray, at: Int) = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, at: Int) = (le16(b, at).toLong()) or (le16(b, at + 2).toLong() shl 16)
}
