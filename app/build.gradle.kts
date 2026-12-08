// SPDX-License-Identifier: GPL-3.0-or-later
import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
}

// La clave de firma está fuera de git, en keystore.properties (véase el
// README).  Sin ese archivo, como en el servidor de F-Droid, que firma con
// su propia clave, la versión release sale sin firmar.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply {
    if (keystoreFile.isFile) keystoreFile.inputStream().use { load(it) }
}

android {
    namespace = "io.github.nivaca.slowdown"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.nivaca.slowdown"
        minSdk = 31
        targetSdk = 36
        versionCode = 13
        versionName = "2.1"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        if (keystoreFile.isFile) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // F-Droid pide no incluir este bloque, que va cifrado con una clave de Google.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            // Python y QuickJS se ejecutan como programas, así que sus archivos deben quedar en el disco, en
            // nativeLibraryDir, y no solo dentro del APK
            useLegacyPackaging = true
            // (libpython.zip.so es un zip, no una biblioteca: no hay nada que quitarle)
            keepDebugSymbols += listOf("**/libpython.so", "**/libpython.zip.so", "**/libqjs.so")
        }
    }

    testOptions {
        unitTests.all {
            it.maxParallelForks = Runtime.getRuntime().availableProcessors()
        }
    }
}

// Abrir de YouTube corre yt-dlp, un programa en Python. Python para Android (3.12, compilado por Termux, con
// sus bibliotecas y sus certificados) y QuickJS, que resuelve el acertijo en JavaScript de YouTube, vienen de
// youtubedl-android: de su AAR se toman solo esos binarios, no su código (que traería AndroidX, Jackson y
// Apache Commons); YtDlp.kt los corre.
val youtubedl: Configuration = configurations.create("youtubedl") { isTransitive = false }

dependencies {
    testImplementation("junit:junit:4.13.2")
    youtubedl("io.github.junkfood02.youtubedl-android:library:0.18.1@aar")
}

// yt-dlp itself: the zipapp of a fixed release, checked against its SHA-256 (the one of its SHA2-256SUMS), so
// that every build carries the same bytes. The app can update it later (menu > Update yt-dlp).
val YT_DLP_VERSION = "2026.12.06"
val YT_DLP_SHA256 = "72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d"

// Los binarios de arm64 del AAR, como bibliotecas nativas del APK: Android las deja en nativeLibraryDir, la
// única carpeta de la que una app puede ejecutar programas.
abstract class UnpackYoutubedl : DefaultTask() {
    @get:InputFiles abstract val archive: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations
    @get:Inject abstract val archives: ArchiveOperations

    @TaskAction
    fun unpack() {
        files.sync {
            from(archives.zipTree(archive.singleFile)) {
                include("jni/arm64-v8a/libpython.so", "jni/arm64-v8a/libpython.zip.so", "jni/arm64-v8a/libqjs.so")
                eachFile { path = "arm64-v8a/$name" }
            }
            includeEmptyDirs = false
            into(output)
        }
    }
}

// The yt-dlp zipapp, fetched once (kept in build/) and refused if its SHA-256 is not the one expected
abstract class FetchYtDlp : DefaultTask() {
    @get:Input abstract val version: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun fetch() {
        val folder = output.get().asFile
        val target = File(folder, "yt-dlp")
        fun digest(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (!target.isFile || digest(target) != sha256.get()) {
            val url = "https://github.com/yt-dlp/yt-dlp/releases/download/${version.get()}/yt-dlp"
            val part = File(folder, "yt-dlp.part")
            URI(url).toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            val found = digest(part)
            if (found != sha256.get()) {
                part.delete()
                throw GradleException("yt-dlp ${version.get()} from $url has SHA-256 $found, not ${sha256.get()}")
            }
            part.renameTo(target)
        }
        // (la versión que trae el APK, para no cambiar por ella una más nueva que la app ya bajó)
        File(folder, "yt-dlp.version").writeText(version.get())
    }
}

val unpackYoutubedl = tasks.register<UnpackYoutubedl>("unpackYoutubedl") {
    archive.from(youtubedl)
    output.set(layout.buildDirectory.dir("generated/youtubedl/jniLibs"))
}
val fetchYtDlp = tasks.register<FetchYtDlp>("fetchYtDlp") {
    version.set(YT_DLP_VERSION)
    sha256.set(YT_DLP_SHA256)
    output.set(layout.buildDirectory.dir("generated/youtubedl/assets"))
}

// Los textos de las licencias (LICENSES/) van también dentro del APK, como sus assets: la GPL y la licencia
// Apache piden que viajen con el programa compilado, y la ventana los muestra (menú > Licencias).
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addStaticSourceDirectory(rootProject.file("LICENSES").path)
        variant.sources.assets?.addGeneratedSourceDirectory(fetchYtDlp, FetchYtDlp::output)
        variant.sources.jniLibs?.addGeneratedSourceDirectory(unpackYoutubedl, UnpackYoutubedl::output)
    }
}

// Al final de cada versión release firmada, el APK se copia también a
// dist/ como slowdown-VERSIÓN.apk, en lugar de los anteriores, para que
// dist/ tenga siempre el más nuevo.  Sin firma (como en F-Droid) no se copia
// nada.
//
// Además, si gpg tiene la clave secreta del proyecto, el APK de dist/ lleva
// una firma OpenPGP aparte (.apk.asc), como los paquetes de py-slowdown. La
// clave es SIGNING_KEY, o la que diga la variable SLOWDOWN_GPG_KEY; gpg pide
// su contraseña (o la toma de gpg-agent, si la recuerda).  Sin la clave, el
// APK queda solo con su firma de Android.

// The project's OpenPGP key (Nicolas Vaughan, ed25519, 2026), the same as
// py-slowdown's (packaging/build-rpm.sh); its public half is GPG-KEY-slowdown.asc.
val SIGNING_KEY = "81870643CA221AF90C30554EBE6832CD35994948"

fun run(vararg command: String): Pair<Int, String> {
    val p = ProcessBuilder(*command).redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    return p.waitFor() to out
}

val distApk = tasks.register("distApk") {
    doLast {
        val version = android.defaultConfig.versionName
        val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        if (!apk.isFile) return@doLast
        val dist = rootProject.file("dist")
        dist.mkdirs()
        dist.listFiles { f ->
            f.name.startsWith("slowdown-") && (f.name.endsWith(".apk") || f.name.endsWith(".apk.asc"))
        }?.forEach { it.delete() }
        val out = File(dist, "slowdown-$version.apk")
        apk.copyTo(out, overwrite = true)
        println("dist/${out.name}")

        // F-Droid compila la etiqueta vVERSIÓN y compara su APK con este
        // (compilación reproducible); el APK guarda el commit del que sale,
        // así que solo coincide si se compiló desde la etiqueta, sin cambios.
        val root = rootProject.projectDir.path
        val tag = "v$version"
        val head = try { run("git", "-C", root, "rev-parse", "HEAD").second.trim() } catch (_: java.io.IOException) { "" }
        val tagged = try { run("git", "-C", root, "rev-parse", "--verify", "-q", "$tag^{commit}") } catch (_: java.io.IOException) { 1 to "" }
        val dirty = try { run("git", "-C", root, "status", "--porcelain", "--untracked-files=no").second.isNotBlank() } catch (_: java.io.IOException) { false }
        when {
            tagged.first != 0 ->
                println("Note: there is no tag $tag yet; F-Droid will compare its build of $tag with the APK of that release.")
            tagged.second.trim() != head || dirty ->
                println("WARNING: this APK is not built from the tag $tag" +
                        (if (dirty) " (the work tree has changes)" else "") +
                        ", so it will not match F-Droid's build. For the release, build from $tag.")
            else -> println("Built from the tag $tag.")
        }

        val key = System.getenv("SLOWDOWN_GPG_KEY")?.takeIf { it.isNotBlank() } ?: SIGNING_KEY
        val hasKey = try {
            run("gpg", "--batch", "--list-secret-keys", key).first == 0
        } catch (_: java.io.IOException) {
            false                                  // no gpg at all
        }
        if (!hasKey) {
            println("Not signed with OpenPGP: gpg has no secret key $key")
            return@doLast
        }
        val (code, text) = run("gpg", "--batch", "--yes", "--armor", "--local-user", key,
                                "--detach-sign", out.path)
        if (code != 0) throw GradleException("gpg could not sign ${out.name}:\n$text")
        val (ok, check) = run("gpg", "--batch", "--verify", out.path + ".asc", out.path)
        if (ok != 0) throw GradleException("the signature of ${out.name} does not verify:\n$check")
        println("dist/${out.name}.asc")
    }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(distApk) }
