// SPDX-License-Identifier: GPL-3.0-or-later
// Las grabaciones de hace poco (la pantalla de inicio): cómo se guardan, y en qué orden.
package io.github.nivaca.slowdown

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentsTest {
    private fun recent(n: Int, level: Float = 0f) = Recent("content://x/$n", "song $n.mp3", FloatArray(Recents.COLUMNS) { level })

    @Test
    fun writtenAndReadAgain() {
        val summary = FloatArray(Recents.COLUMNS) { it / (Recents.COLUMNS - 1f) }
        val list = listOf(Recent("content://a/b%20c", "b c.mp3", summary), recent(2))
        val back = Recents.read(Recents.write(list))
        assertEquals(list.map { it.uri to it.name }, back.map { it.uri to it.name })
        for (i in summary.indices) assertEquals(summary[i], back[0].summary[i], 1f / 255)
        assertEquals(0, Recents.read(null).size)
    }

    @Test
    fun theLastOpenedFirst() {
        var list = (1..Recents.DEFAULT).map { recent(it, 0.5f) }
        list = Recents.opened(list, recent(3))  // (vuelve sin figura: se queda con la que tenía)
        assertEquals("content://x/3", list[0].uri)
        assertEquals(0.5f, list[0].summary[0], 1e-6f)
        list = Recents.opened(list, recent(99))
        assertEquals(Recents.DEFAULT, list.size)
        assertEquals("content://x/99", list[0].uri)
    }

    @Test
    fun asManyAsChosen() {
        // Diez si no se elige otra cosa, como py-slowdown
        val many = (1..30).map { recent(it) }
        assertEquals(10, Recents.read(Recents.write(many)).size)
        // Con cinco, las cinco más nuevas; leer con menos también recorta
        val five = Recents.opened(many, recent(99), keep = 5)
        assertEquals(listOf(99, 1, 2, 3, 4).map { "content://x/$it" }, five.map { it.uri })
        assertEquals(3, Recents.read(Recents.write(many, 30), keep = 3).size)
        assertEquals(30, Recents.read(Recents.write(many, 30), keep = 30).size)
    }

    @Test
    fun aSummaryAtTheScaleOfTheLoudest() {
        val peaks = floatArrayOf(-0.1f, 0.2f, -0.5f, 0.25f, 0f, 0f)
        assertEquals(listOf(0.4f, 1f, 0f), Recents.summary(peaks).toList())
    }
}
