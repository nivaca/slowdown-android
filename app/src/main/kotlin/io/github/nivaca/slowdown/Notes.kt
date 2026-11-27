// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * Las notas, como en py-slowdown (notes.py): sus nombres (C4, B♭2; en español,
 * Do4, Si♭2), su frecuencia con una afinación, la más cercana a unos hertz y sus
 * cents; lo que el motor halló en una selección (la nota principal, las otras
 * que destacan y el espectro) y la altura seguida en un trozo (su curva y sus
 * notas), que se guarda en el .slx. El análisis mismo está en el motor
 * (notes.cpp y pitch.cpp); aquí se lee lo que devuelve.
 */
package io.github.nivaca.slowdown

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

object Notes {
    const val A4 = 440.0
    val TUNINGS = listOf(415.0, 430.0, 432.0, 435.0, 438.0, 440.0, 442.0, 443.0, 444.0, 446.0)
    const val LOWEST_TONE = 24  // C1 … C7: las notas del tono de referencia
    const val HIGHEST_TONE = 96
    const val MIN_SECONDS = 0.1  // un trozo más corto no dice nada
    const val MIN_NOTE = 0.1  // ni sigue una altura

    // Los acordes y los timbres del tono, en el orden del motor (notes.h)
    val CHORDS = listOf("note", "fifth", "octave", "major", "minor")
    val TIMBRES = listOf("pure", "soft", "bright")

    /** The name of MIDI with its octave (C4 is 60), with NAMES the twelve names from C. */
    fun name(midi: Int, names: List<String>): String = "${names[Math.floorMod(midi, 12)]}${Math.floorDiv(midi, 12) - 1}"

    fun frequency(midi: Double, a4: Double = A4): Double = a4 * 2.0.pow((midi - 69) / 12)

    /** The nearest note to HZ, and how far it is from it, in cents (−50 to +50). */
    fun nearest(hz: Double, a4: Double = A4): Pair<Int, Double> {
        val exact = 69 + 12 * log2(hz / a4)
        val midi = Math.rint(exact).toInt()
        return midi to (exact - midi) * 100
    }

    /** +12 ¢, −7 ¢, or nothing when it is within 3 cents of the note. */
    fun centsText(cents: Double): String {
        val c = Math.rint(cents).toInt()  // (como round de Python: a la par en los medios)
        if (abs(c) < 3) return ""
        return "${if (c > 0) "+" else "−"}${abs(c)} ¢"
    }

    /** C4 −12 ¢ (the cents left out when they are fewer than 3). */
    fun text(hz: Double, a4: Double, names: List<String>): String {
        val (midi, cents) = nearest(hz, a4)
        return "${name(midi, names)} ${centsText(cents)}".trimEnd()
    }

    /** A4 at 440 Hz: "440"; at 415.5, "415.5". */
    fun tuningText(hz: Double): String = if (hz == Math.rint(hz)) "${hz.toInt()}" else "$hz"
}

/** What the reference tone plays: a note and cents off it, a chord on it, a timbre, a volume (0 to 100), the
 * tuning, and whether it sounds. */
data class ToneSettings(
    val midi: Int = 57,  // A3
    val cents: Int = 0,
    val chord: String = "note",
    val timbre: String = "soft",
    val volume: Int = 50,
    val a4: Double = Notes.A4,
    val on: Boolean = false,
)

/** The main note found in a part: its Hz, its note and cents (with the tuning used); other notes that stand out;
 * and the spectrum of the part (points from 30 Hz to 5 kHz, dB under the loudest) with its clearest peaks. */
data class NoteFound(
    val hz: Double,  // 0: no clear note
    val midi: Int,
    val cents: Double,
    val others: List<Int>,
    val freqs: DoubleArray,
    val levels: DoubleArray,
    val peaks: List<Pair<Double, Double>>,
) {
    val found get() = hz > 0

    companion object {
        /** What Engine.findNote gave (see jni.cpp), or null. */
        fun of(values: DoubleArray?): NoteFound? {
            values ?: return null
            var at = 0
            fun next() = values[at++]
            val hz = next()
            val midi = next().toInt()
            val cents = next()
            val others = List(next().toInt()) { next().toInt() }
            val points = next().toInt()
            val freqs = DoubleArray(points) { next() }
            val levels = DoubleArray(points) { next() }
            val peaks = List(next().toInt()) { next() to next() }
            return NoteFound(hz, midi, cents, others, freqs, levels, peaks)
        }
    }
}

/** A note heard in a tracked part: from START to END (seconds of the recording), at HZ. */
data class PitchNote(val start: Double, val end: Double, val hz: Double)

/** The pitch of a part of the recording, from START to END: at each of TIMES, HZ (0 where there is none), and
 * the notes it makes (Notes > Track the pitch). */
class PitchTrack(val start: Double, val end: Double, val times: DoubleArray, val hz: DoubleArray,
                 val notes: List<PitchNote>) {
    val found get() = hz.any { it > 0 }

    companion object {
        /** What Engine.trackPitch gave (see jni.cpp), or null. */
        fun of(values: DoubleArray?): PitchTrack? {
            values ?: return null
            var at = 0
            fun next() = values[at++]
            val start = next()
            val end = next()
            val n = next().toInt()
            val times = DoubleArray(n) { next() }
            val hz = DoubleArray(n) { next() }
            val notes = List(next().toInt()) { PitchNote(next(), next(), next()) }
            return PitchTrack(start, end, times, hz, notes)
        }
    }
}
