package com.argo.photoswipe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import kotlin.math.roundToInt

const val DARK_THRESHOLD = 28
const val BLUR_THRESHOLD = 15

class QualityItem(val item: MediaFile, val reason: String, val score: Int)

/** Luminosità media e nitidezza (varianza del laplaciano) di una miniatura, calcolate sul telefono. */
fun analyzeQuality(src: Bitmap): IntArray {
    val w = 64
    val h = 64
    val b = Bitmap.createScaledBitmap(src, w, h, true)
    val px = IntArray(w * h)
    b.getPixels(px, 0, w, 0, 0, w, h)
    val g = IntArray(w * h) {
        val p = px[it]
        (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
    }
    var sum = 0L
    for (v in g) sum += v
    val mean = (sum / g.size).toInt()
    var s1 = 0.0
    var s2 = 0.0
    var n = 0
    for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
            val i = y * w + x
            val lap = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]
            s1 += lap
            s2 += lap.toDouble() * lap
            n++
        }
    }
    val m = s1 / n
    val variance = s2 / n - m * m
    return intArrayOf(mean, variance.roundToInt())
}

/** Risultati dell'analisi già calcolati ("id,luminosità,nitidezza"). */
class QualityStore(context: Context) {
    private val file = File(context.filesDir, "quality.txt")

    fun load(): HashMap<Long, IntArray> {
        val map = HashMap<Long, IntArray>()
        if (file.exists()) {
            file.forEachLine { line ->
                val p = line.split(',')
                if (p.size == 3) {
                    val id = p[0].toLongOrNull()
                    val a = p[1].toIntOrNull()
                    val b = p[2].toIntOrNull()
                    if (id != null && a != null && b != null) map[id] = intArrayOf(a, b)
                }
            }
        }
        return map
    }

    fun append(rows: List<Pair<Long, IntArray>>) {
        if (rows.isEmpty()) return
        file.appendText(rows.joinToString("") { "${it.first},${it.second[0]},${it.second[1]}\n" })
    }
}
