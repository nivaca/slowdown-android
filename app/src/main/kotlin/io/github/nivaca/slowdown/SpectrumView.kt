// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * El espectro de la selección, en el panel Notas, como en py-slowdown (su clase
 * Spectrum, que sigue al de py-tuner y este al de Strobie, de Davorin Šego): de
 * 30 Hz a 5 kHz en escala logarítmica, una línea en cada La (55, 110, 220… Hz),
 * los picos más claros con su nota y, en trazos, los armónicos de la nota
 * hallada.
 */
package io.github.nivaca.slowdown

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.ln

class SpectrumView(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private var freqs = DoubleArray(0)
    private var levels = DoubleArray(0)
    private var peaks: List<Pair<Double, String>> = emptyList()  // (Hz, su nombre)
    private var target = 0.0  // la nota hallada (Hz): sus armónicos se marcan

    fun show(freqs: DoubleArray, levels: DoubleArray, peaks: List<Pair<Double, String>>, target: Double) {
        this.freqs = freqs
        this.levels = levels
        this.peaks = peaks
        this.target = target
        invalidate()
    }

    fun clear() = show(DoubleArray(0), DoubleArray(0), emptyList(), 0.0)

    private val palette = Palette(context)
    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(4 * density, 3 * density), 0f)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * density }
    private val path = Path()

    private fun xOf(f: Double): Float {
        val lo = ln(LOW)
        val hi = ln(HIGH)
        return ((ln(maxOf(f, 1e-9)) - lo) / (hi - lo) * width).toFloat()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val head = 14 * density  // (la franja de los nombres de los picos)
        canvas.drawColor(palette.base)
        // las octavas, en los La
        line.color = palette.faint
        line.alpha = 70
        line.strokeWidth = 1f
        text.color = palette.faint
        var f = 55.0
        while (f < HIGH) {
            val x = xOf(f)
            canvas.drawLine(x, head, x, h, line)
            val label = Notes.tuningText(f)
            if (x + 2 * density + text.measureText(label) < w) canvas.drawText(label, x + 2 * density, h - 3 * density, text)
            f *= 2
        }
        line.alpha = 255
        if (levels.isEmpty()) return
        fun yOf(db: Double) = (head + (1 - ((db + 70) / 70).coerceIn(0.0, 1.0)) * (h - head - 16 * density)).toFloat()
        if (target > 0) {
            dashed.color = palette.wave
            dashed.alpha = 150
            dashed.strokeWidth = density
            var n = 1
            while (n * target < HIGH && n <= 16) {
                val x = xOf(n * target)
                canvas.drawLine(x, head, x, h - head, dashed)
                n++
            }
        }
        path.reset()
        for (i in freqs.indices) {
            val x = xOf(freqs[i])
            val y = yOf(levels[i])
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        line.color = palette.text
        line.strokeWidth = 1.3f * density
        canvas.drawPath(path, line)
        // los picos más claros, con su nota; uno que taparía a otro más fuerte (ya puesto) se queda sin nombre
        text.color = palette.text
        val placed = mutableListOf<Pair<Float, Float>>()
        for ((hz, label) in peaks) {
            val x = xOf(hz)
            val half = text.measureText(label) / 2 + 3 * density
            if (placed.any { (other, otherHalf) -> abs(x - other) < half + otherHalf }) continue
            placed += x to half
            canvas.drawText(label, (x - half + 3 * density).coerceIn(0f, w - 2 * half), head - 3 * density, text)
        }
    }

    companion object {
        const val LOW = 30.0
        const val HIGH = 5000.0
    }
}
