package io.github.sevgjan.passport

import kotlinx.serialization.Serializable

/** One stamp in the passport, and what's on its back. */
@Serializable
data class Visit(
    val id: Long,
    val city: String,
    val country: String,
    val lat: Double,
    val lon: Double,
    val at: Long,
    val line: List<List<Float>>? = null,
    val photo: Boolean = false,
    val sound: Boolean = false,
) {
    val hasBack: Boolean get() = line != null || photo || sound
}

data class City(val name: String, val country: String, val lat: Double, val lon: Double, val population: Int)

/** Where each stamp sits: six to a page, in a loose two-by-three grid with a little scatter. */
object Layout {
    const val PER_PAGE = 6

    data class Place(val page: Int, val x: Float, val y: Float, val angle: Float, val shape: Int)

    fun place(index: Int, city: String): Place {
        val h = hash(city + index)
        val slot = index % PER_PAGE
        val col = slot % 2
        val row = slot / 2
        val jx = ((h and 0xFF) / 255f - 0.5f) * 0.1f
        val jy = (((h shr 8) and 0xFF) / 255f - 0.5f) * 0.06f
        return Place(
            page = index / PER_PAGE,
            x = 0.27f + col * 0.46f + jx,
            y = 0.18f + row * 0.32f + jy,
            angle = (((h shr 16) and 0xFF) / 255f - 0.5f) * 28f,
            shape = shapeFor(city),
        )
    }

    /** The same city always gets the same kind of stamp. */
    fun shapeFor(city: String): Int = Math.floorMod(hash(city.lowercase()), SHAPES)

    const val SHAPES = 5

    fun hash(s: String): Int {
        var h = -0x7ee3623b
        for (c in s) { h = h xor c.code; h *= 0x01000193 }
        return h
    }
}

/** The city list, sorted by latitude so a lookup only looks at a thin band. */
class Cities(private val lat: DoubleArray, private val lon: DoubleArray, private val meta: Array<String>) {
    fun nearest(la: Double, lo: Double, maxKm: Double = 40.0): City? {
        val band = maxKm / 111.0
        var i = lowerBound(la - band)
        var best = -1
        var bestScore = Double.MAX_VALUE
        while (i < lat.size && lat[i] <= la + band) {
            val d = Where.distance(la, lo, lat[i], lon[i]) / 1000
            if (d <= maxKm) {
                val pop = meta[i].substringAfter('|').substringBefore('|').toIntOrNull() ?: 0
                // Prefer the city you're in over a bigger one down the road: distance first, size breaks near-ties.
                val score = d - kotlin.math.ln(1.0 + pop) * 0.4
                if (score < bestScore) { bestScore = score; best = i }
            }
            i++
        }
        if (best < 0) return null
        val m = meta[best].split('|')
        return City(m[2], m[0], lat[best], lon[best], m[1].toIntOrNull() ?: 0)
    }

    private fun lowerBound(x: Double): Int {
        var lo = 0; var hi = lat.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (lat[mid] < x) lo = mid + 1 else hi = mid }
        return lo
    }

    companion object {
        fun parse(txt: String): Cities {
            val lines = txt.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.toList()
            val la = DoubleArray(lines.size); val lo = DoubleArray(lines.size)
            val meta = Array(lines.size) { "" }
            lines.forEachIndexed { i, l ->
                val p = l.split('|', limit = 5)
                la[i] = p[0].toDouble(); lo[i] = p[1].toDouble(); meta[i] = "${p[2]}|${p[3]}|${p[4]}"
            }
            return Cities(la, lo, meta)
        }
    }
}
