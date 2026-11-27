// SPDX-License-Identifier: GPL-3.0-or-later
// Las notas: sus nombres, sus frecuencias, sus cents, y lo que el motor devuelve, leído.
package io.github.nivaca.slowdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private val names = "C C♯ D E♭ E F F♯ G A♭ A B♭ B".split(" ")
    private val spanish = "Do Do♯ Re Mi♭ Mi Fa Fa♯ Sol La♭ La Si♭ Si".split(" ")

    @Test
    fun namesAndFrequencies() {
        assertEquals("C4", Notes.name(60, names))
        assertEquals("A4", Notes.name(69, names))
        assertEquals("B♭2", Notes.name(46, names))
        assertEquals("Si♭2", Notes.name(46, spanish))
        assertEquals("C-1", Notes.name(0, names))
        assertEquals(440.0, Notes.frequency(69.0), 1e-12)
        assertEquals(220.0, Notes.frequency(57.0), 1e-9)
        assertEquals(442.0, Notes.frequency(69.0, 442.0), 1e-12)
        val (midi, cents) = Notes.nearest(261.63 * Math.pow(2.0, 12.0 / 1200))
        assertEquals(60, midi)
        assertEquals(12.0, cents, 0.1)
    }

    @Test
    fun centsAsPySlowdownWritesThem() {
        assertEquals("−12 ¢", Notes.centsText(-12.4))
        assertEquals("", Notes.centsText(2.0))
        assertEquals("+8 ¢", Notes.centsText(7.6))
        assertEquals("", Notes.centsText(2.5))  // (a la par, como round de Python: 2)
        assertEquals("+4 ¢", Notes.centsText(3.5))
        assertEquals("A3 −20 ¢", Notes.text(Notes.frequency(57 - 0.2), 440.0, names))
        // (afinado a 415 Hz, el mismo La es justo)
        assertEquals("A3", Notes.text(207.5, 415.0, names))
    }

    @Test
    fun readsWhatTheEngineGives() {
        val found = NoteFound.of(doubleArrayOf(220.5, 57.0, 3.9, 2.0, 64.0, 67.0, 2.0, 100.0, 200.0, -3.0, 0.0,
            1.0, 220.5, 0.0))!!
        assertTrue(found.found)
        assertEquals(57, found.midi)
        assertEquals(listOf(64, 67), found.others)
        assertEquals(2, found.freqs.size)
        assertEquals(0.0, found.levels[1], 0.0)
        assertEquals(listOf(220.5 to 0.0), found.peaks)
        assertFalse(NoteFound.of(doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0))!!.found)
        assertNull(NoteFound.of(null))
        val track = PitchTrack.of(doubleArrayOf(1.0, 2.0, 3.0, 1.0, 1.5, 2.0, 220.0, 0.0, 221.0, 1.0, 1.0, 1.9, 220.4))!!
        assertEquals(1.0, track.start, 0.0)
        assertEquals(listOf(1.0, 1.5, 2.0), track.times.toList())
        assertEquals(listOf(PitchNote(1.0, 1.9, 220.4)), track.notes)
        assertTrue(track.found)
    }
}
