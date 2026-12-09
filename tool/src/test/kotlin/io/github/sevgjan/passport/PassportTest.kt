package io.github.sevgjan.passport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PassportTest {
    private val cities = Cities.parse(
        """
        # test
        38.717|-9.133|PT|517802|Lisbon
        42.673|21.167|XK|550000|Pristina
        42.660|21.080|XK|30000|Fushë Kosovë
        59.913|10.739|NO|580000|Oslo
        """.trimIndent(),
    )

    @Test
    fun nearestCityPrefersWhereYouAre() {
        assertEquals("Pristina", cities.nearest(42.665, 21.165)?.name)
        assertEquals("Fushë Kosovë", cities.nearest(42.661, 21.082)?.name)
        assertEquals("XK", cities.nearest(42.67, 21.17)?.country)
        assertNull(cities.nearest(0.0, 0.0))
        assertNotNull(cities.nearest(59.9, 10.7))
    }

    @Test
    fun stampsArePlacedSixToAPageAndStayOnIt() {
        val p = (0 until 13).map { Layout.place(it, "City$it") }
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 2), p.map { it.page })
        assertTrue(p.all { it.x in 0.15f..0.85f && it.y in 0.1f..0.9f && it.angle in -14f..14f })
        assertEquals(Layout.shapeFor("Oslo"), Layout.shapeFor("oslo"))
    }

    @Test
    fun ditherKeepsAverageBrightness() {
        val w = 40; val h = 40
        val gray = FloatArray(w * h) { 0.3f }
        val on = Dither.atkinson(gray, w, h).count { it }
        assertTrue(on in 300..700, "$on of 1600 lit for 30% grey")
        val lv = Dither.levels(FloatArray(100) { it / 100f * 0.5f + 0.25f })
        assertTrue(lv.first() == 0f && lv.last() == 1f)
    }
}
