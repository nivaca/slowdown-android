// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * yt-dlp en el teléfono: el programa en Python que descarga el audio de un
 * video de YouTube, como el que py-slowdown corre en el escritorio. El APK
 * trae Python (libpython.so, el intérprete, y libpython.zip.so, su biblioteca
 * con OpenSSL y sus certificados), QuickJS (libqjs.so) y yt-dlp mismo, de una
 * versión fija (assets/yt-dlp). La primera vez, Python se desempaca en la
 * carpeta de la app y yt-dlp se copia junto a él, donde se puede poner al día;
 * se corre desde una copia desempacada de su zip (yt-dlp.d), donde Python
 * guarda sus módulos ya compilados: desde el zip los compilaba en cada
 * descarga, unos tres segundos.
 * La descarga va a la caché, y de allí a Música/Slowdown (MediaStore), como
 * cualquier audio del teléfono.
 */
package io.github.nivaca.slowdown

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.system.Os
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

class YtDlp(context: Context) {

    /** It could not be done (the message says why). SOLVER: YouTube's JavaScript challenge was not solved;
     * UPDATE: a newer yt-dlp may do it (yt-dlp failed, and not for the network or the video itself). */
    class Failure(message: String, val solver: Boolean = false, val update: Boolean = false) : Exception(message)

    /** The download was stopped. */
    class Cancelled : Exception()

    private val app = context.applicationContext
    private val native = File(app.applicationInfo.nativeLibraryDir)
    private val home = File(app.noBackupFilesDir, "youtube")
    private val python = File(home, "python")
    private val program = File(home, "yt-dlp")
    private val unpacked = File(home, "yt-dlp.d")
    private val unpackedStamp = File(home, "yt-dlp.d.stamp")
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // El proceso que corre ahora, para poder detenerlo
    @Volatile private var process: Process? = null
    private val stopped = AtomicBoolean(false)

    /** The version of yt-dlp that runs here (as 2026.12.06), once it is ready; until then, the APK's. */
    val version: String get() = prefs.getString("ytdlp_version", null) ?: bundled

    private val bundled: String by lazy {
        app.assets.open("yt-dlp.version").use { it.readBytes().toString(Charsets.UTF_8).trim() }
    }

    /** Whether Python is to be unpacked first (some seconds, the first time and after each update of the app). */
    fun needsPreparing(): Boolean = stamp() != File(home, "python.stamp").takeIf { it.isFile }?.readText() ||
        !program.isFile || !unpacked.isDirectory || unpackedStamp.takeIf { it.isFile }?.readText() != programStamp()

    // Which yt-dlp the unpacked copy is of: it is made again when the zip changes (an update, a newer APK)
    private fun programStamp() = "${program.length()} ${program.lastModified()}"

    // Lo que dice de qué APK vino el Python desempacado: si la app cambia, se desempaca otra vez
    private fun stamp(): String {
        val zip = File(native, "libpython.zip.so")
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        return "${info.longVersionCode} ${info.lastUpdateTime} ${zip.length()}"
    }

    /** Unpack Python and put yt-dlp in place, if not done yet; the APK's yt-dlp replaces the one here only if
     * it is newer (one updated in the app stays). */
    @Synchronized
    fun prepare() {
        home.mkdirs()
        val marker = File(home, "python.stamp")
        val wanted = stamp()
        if (!marker.isFile || marker.readText() != wanted) {
            marker.delete()
            python.deleteRecursively()
            unpack(File(native, "libpython.zip.so"), python)
            marker.writeText(wanted)
        }
        val current = prefs.getString("ytdlp_version", null)
        if (!program.isFile || current == null || Youtube.newer(bundled, current)) {
            val part = File(home, "yt-dlp.part")
            app.assets.open("yt-dlp").use { input -> part.outputStream().use { input.copyTo(it) } }
            part.renameTo(program)
            prefs.edit().putString("ytdlp_version", bundled).apply()
        }
        if (!unpacked.isDirectory || unpackedStamp.takeIf { it.isFile }?.readText() != programStamp()) {
            unpackedStamp.delete()
            unpacked.deleteRecursively()
            // Python's zipfile reads it (the zip has the line «#!…python3» in front); it keeps nothing outside
            val part = File(home, "yt-dlp.d.part")
            part.deleteRecursively()
            val p = builder(listOf("-c", "import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])",
                program.path, part.path)).start()
            p.outputStream.close()
            val said = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0 || !File(part, "__main__.py").isFile) {
                part.deleteRecursively()
                throw Failure("yt-dlp could not be unpacked: " + said.trim().lines().lastOrNull().orEmpty())
            }
            part.renameTo(unpacked)
            unpackedStamp.writeText(programStamp())
        }
    }

    // El zip de Python, con sus enlaces simbólicos (las bibliotecas: libz.so → libz.so.1.3.1) hechos enlaces
    private fun unpack(zip: File, into: File) {
        val links = Youtube.symlinks(zip)
        val root = into.canonicalPath + File.separator
        ZipFile(zip).use { archive ->
            for (entry in archive.entries()) {
                val target = File(into, entry.name)
                // (nada fuera de la carpeta, por si acaso)
                if (!target.canonicalPath.startsWith(root) && target.canonicalPath + File.separator != root) continue
                if (entry.isDirectory) {
                    target.mkdirs()
                    continue
                }
                target.parentFile?.mkdirs()
                if (entry.name in links) {
                    val to = archive.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                    target.delete()
                    Os.symlink(to, target.path)
                } else {
                    archive.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                }
            }
        }
    }

    // How to run Python (with ARGUMENTS: a script and its own): its libraries, its certificates and its folder
    private fun builder(arguments: List<String>): ProcessBuilder {
        val command = listOf(File(native, "libpython.so").path) + arguments
        return ProcessBuilder(command).redirectErrorStream(true).also { b ->
            val env = b.environment()
            val usr = File(python, "usr")
            env["LD_LIBRARY_PATH"] = File(usr, "lib").path
            env["SSL_CERT_FILE"] = File(usr, "etc/tls/cert.pem").path
            env["PYTHONHOME"] = usr.path
            env["PATH"] = (env["PATH"] ?: "/system/bin") + ":" + File(usr, "bin").path
            // Its cache (YouTube's player, already solved) lives in the app's cache
            env["HOME"] = app.cacheDir.path
            env["TMPDIR"] = app.cacheDir.path
            env["PYTHONIOENCODING"] = "utf-8"
            env["PYTHONUTF8"] = "1"
        }
    }

    /** Download the audio of video ID into the cache and return the file. PROGRESS learns how far it has gone
     * (from yt-dlp's lines and its bytes), TITLED the video's title, HEARD its audio ("Opus, 301 kbps"). First
     * with YouTube's fast client alone; if that fails for a reason other than the network or the video itself,
     * again with yt-dlp's own clients, which need the JavaScript challenge. Failure if yt-dlp fails, Cancelled if
     * stop() was called. */
    fun download(id: String, progress: Youtube.Progress, titled: (String) -> Unit, heard: (String) -> Unit): File {
        prepare()
        if (stopped.get()) throw Cancelled()
        progress.enter(Youtube.Phase.STARTING, now())
        return try {
            attempt(id, fast = true, progress, titled, heard)
        } catch (e: Failure) {
            if (stopped.get()) throw Cancelled()
            if (!e.update) throw e
            Log.i(TAG, "the fast client failed (${e.message}): trying yt-dlp's own clients")
            progress.again(now())
            attempt(id, fast = false, progress, titled, heard)
        }
    }

    private fun now() = android.os.SystemClock.elapsedRealtime()

    // Una vez yt-dlp, con el cliente rápido o con los suyos
    private fun attempt(id: String, fast: Boolean, progress: Youtube.Progress, titled: (String) -> Unit,
                        heard: (String) -> Unit): File {
        val folder = File(app.cacheDir, "youtube")
        folder.deleteRecursively()
        folder.mkdirs()
        val runtime = Youtube.runtime(File(native, "libqjs.so").path)
        val p = builder(listOf(unpacked.path) + Youtube.arguments(id, folder.path, runtime, fast)).start()
        process = p
        if (stopped.get()) p.destroy()
        var path: File? = null
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var last = ""  // (la última línea que no es nuestra: si Python mismo falla, la única que dice por qué)
        val tail = ArrayDeque<String>()  // las últimas líneas, para el registro del sistema si algo falla
        try {
            p.outputStream.close()
            p.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { raw ->
                val line = raw.trimEnd('\r', '\n')
                if (!line.startsWith("${Youtube.MARK}P ")) {
                    tail.addLast(line)
                    if (tail.size > 40) tail.removeFirst()
                    progress.line(line, now())
                }
                val rest = line.drop(Youtube.MARK.length + 2)
                when {
                    line.startsWith("${Youtube.MARK}P ") ->
                        Youtube.bytes(rest)?.let { (done, total) -> progress.bytes(done, total, now()) }
                    line.startsWith("${Youtube.MARK}T ") -> titled(rest)
                    line.startsWith("${Youtube.MARK}A ") -> Youtube.audioOf(rest).takeIf { it.isNotEmpty() }?.let(heard)
                    line.startsWith("${Youtube.MARK}F ") -> path = File(rest)
                    line.startsWith("ERROR:") -> errors += line.removePrefix("ERROR:").trim()
                    line.startsWith("WARNING:") -> warnings += line
                    line.isNotBlank() && !line.startsWith(Youtube.MARK) && !line.startsWith("[") -> last = line.trim()
                }
            }
        } finally {
            p.waitFor()
            process = null
        }
        val status = p.exitValue()
        if (stopped.get()) {
            folder.deleteRecursively()
            throw Cancelled()
        }
        val file = path
        if (status != 0 || file == null || !file.isFile) {
            folder.deleteRecursively()
            // (adb logcat -s Slowdown: lo que yt-dlp dijo, para saber qué falló)
            Log.w(TAG, "yt-dlp ${if (fast) "(fast client) " else ""}ended with status $status:\n" + tail.joinToString("\n"))
            val message = errors.lastOrNull() ?: last.ifEmpty { "yt-dlp ended with status $status" }
            val solver = Youtube.unsolved((errors + warnings).joinToString(" "))
            throw Failure(message, solver = solver, update = solver || Youtube.updateMayHelp(message))
        }
        return file
    }

    /** Before a download or an update: nothing stopped yet (stop() may come while Python is unpacked). */
    fun begin() = stopped.set(false)

    /** Stop what runs now (a download, an update). */
    fun stop() {
        stopped.set(true)
        process?.destroy()
    }

    /** Update yt-dlp to its newest stable release (yt-dlp does it itself, checking what it downloads), and
     * return its version then. Failure with yt-dlp's message if it cannot. */
    fun update(): String {
        prepare()
        if (stopped.get()) throw Cancelled()
        // (desde el zip, que es lo que yt-dlp sabe poner al día; la copia desempacada se rehace después)
        val p = builder(listOf(program.path, "--update-to", "stable", "--no-colors")).start()
        process = p
        val said = try {
            p.outputStream.close()
            p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } finally {
            p.waitFor()
            process = null
        }
        if (stopped.get()) throw Cancelled()
        val errors = said.lines().filter { it.startsWith("ERROR:") }.map { it.removePrefix("ERROR:").trim() }
        if (p.exitValue() != 0 || errors.isNotEmpty()) throw Failure(errors.lastOrNull() ?: said.trim().lines().last())
        val now = ask("--version")
        if (now.isNotEmpty()) prefs.edit().putString("ytdlp_version", now).apply()
        return version
    }

    // Lo que yt-dlp responde a una pregunta corta (--version), o "" si no responde
    private fun ask(vararg arguments: String): String = try {
        val p = builder(listOf(program.path) + arguments).start()
        p.outputStream.close()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor() == 0) out.lines().last().trim() else ""
    } catch (_: Exception) {
        ""
    }

    companion object {
        private const val TAG = "Slowdown"
        // Donde quedan los audios descargados, como ~/Music/py-slowdown en el escritorio
        val FOLDER = Environment.DIRECTORY_MUSIC + "/Slowdown/"
        private val DOWNLOADS = Environment.DIRECTORY_DOWNLOADS + "/Slowdown/"

        private fun audio() = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        private fun files() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        private fun downloads() = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        /** The audio of video ID already downloaded (into Music/Slowdown, or Download/Slowdown), if the app can
         * still see it. */
        fun downloaded(context: Context, id: String): Uri? {
            // (la colección de todos los archivos ve lo guardado en cualquiera de las otras)
            context.contentResolver.query(files(),
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                // «_» es comodín de LIKE, y las identidades lo tienen: el nombre se mira después
                "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf(FOLDER, DOWNLOADS, "%[$id]%"), null)?.use { c ->
                while (c.moveToNext()) {
                    if (Youtube.isDownloadOf(c.getString(1) ?: "", id))
                        return ContentUris.withAppendedId(files(), c.getLong(0))
                }
            }
            return null
        }

        /** Keep FILE (just downloaded) in Music/Slowdown, delete it from the cache, and return its address.
         * Android's media store takes only the types it knows into its audio: WebM (Opus), which it knows only as
         * video, goes into the same folder through the collection of all files, and as a last resort into
         * Download/Slowdown, which takes anything. Failure if none takes it. */
        fun keep(context: Context, file: File): Uri {
            val mime = Youtube.mimeOf(file.extension)
            val places = buildList {
                if (mime.startsWith("audio/")) add(audio() to FOLDER)
                add(files() to FOLDER)
                add(downloads() to DOWNLOADS)
            }
            val resolver = context.contentResolver
            var why = ""
            try {
                for ((collection, folder) in places) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    // (un tipo que esa colección no admite: la siguiente)
                    val uri = try {
                        resolver.insert(collection, values)
                    } catch (e: Exception) {
                        why = e.message ?: e.javaClass.simpleName
                        Log.w(TAG, "the media store did not take ${file.name} into $collection: $why")
                        null
                    } ?: continue
                    try {
                        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                            ?: throw Failure("the phone did not let the audio be saved")
                        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                    return uri
                }
            } finally {
                file.parentFile?.deleteRecursively()
            }
            throw Failure("the phone did not let the audio be saved ($why)")
        }
    }
}
