package io.github.sevgjan.passport

/** Atkinson dithering of a greyscale image (0..1 values) to one bit per pixel, row by row. */
object Dither {
    fun atkinson(gray: FloatArray, w: Int, h: Int): BooleanArray {
        val g = gray.copyOf()
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val old = g[i]
            val on = old >= 0.5f
            out[i] = on
            val err = (old - if (on) 1f else 0f) / 8f
            fun add(dx: Int, dy: Int) { val xx = x + dx; val yy = y + dy; if (xx in 0 until w && yy < h) g[yy * w + xx] += err }
            add(1, 0); add(2, 0); add(-1, 1); add(0, 1); add(1, 1); add(0, 2)
        }
        return out
    }

    /** Stretches contrast so the darkest 2% are black and the brightest 2% white, before dithering. */
    fun levels(gray: FloatArray): FloatArray {
        val sorted = gray.sortedArray()
        val lo = sorted[(sorted.size * 0.02).toInt()]
        val hi = sorted[(sorted.size * 0.98).toInt().coerceAtMost(sorted.lastIndex)]
        val span = (hi - lo).coerceAtLeast(0.05f)
        return FloatArray(gray.size) { ((gray[it] - lo) / span).coerceIn(0f, 1f) }
    }
}
