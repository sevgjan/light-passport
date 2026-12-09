package io.github.sevgjan.passport

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Draws passport pages and their stamps, both on screen and into the exported PNG. */
object StampArt {
    private val DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)

    fun date(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DATE).uppercase(Locale.ENGLISH)

    /** The page background: faint security lines, like the inside of a real passport. */
    fun DrawScope.page(number: Int) {
        drawRect(Color.Black)
        val lines = Color(0xFF151515)
        for (i in 0 until 26) {
            val y0 = size.height * (i + 0.5f) / 26f
            val p = Path()
            var x = 0f
            p.moveTo(0f, y0)
            while (x <= size.width) { x += size.width / 60f; p.lineTo(x, y0 + sin(x / size.width * 12 + i) .toFloat() * size.height * 0.008f) }
            drawPath(p, lines, style = Stroke(1.5f))
        }
        val nc = drawContext.canvas.nativeCanvas
        val paint = android.graphics.Paint().apply { isAntiAlias = true; color = Color(0xFF555555).toArgb(); textAlign = android.graphics.Paint.Align.CENTER; textSize = size.width * 0.032f; letterSpacing = 0.2f }
        nc.drawText("${number + 1}", size.width / 2, size.height * 0.985f, paint)
    }

    /** One stamp centred at [c], [s] pixels across. [scale] and [alpha] animate a fresh one landing. */
    fun DrawScope.stamp(v: Visit, c: Offset, s: Float, angle: Float, shape: Int, scale: Float = 1f, alpha: Float = 0.92f) {
        val ink = Color.White.copy(alpha = alpha)
        val sw = s * 0.022f
        withTransform({ rotate(angle, c); scale(scale, scale, c) }) {
            when (shape) {
                0 -> { drawCircle(ink, s * 0.5f, c, style = Stroke(sw)); drawCircle(ink, s * 0.43f, c, style = Stroke(sw * 0.6f)) }
                1 -> {
                    drawRoundRect(ink, Offset(c.x - s * 0.56f, c.y - s * 0.36f), Size(s * 1.12f, s * 0.72f), CornerRadius(s * 0.04f), style = Stroke(sw))
                    drawRect(ink, Offset(c.x - s * 0.5f, c.y - s * 0.3f), Size(s * 1.0f, s * 0.6f), style = Stroke(sw * 0.6f))
                }
                2 -> { drawPath(poly(c, s * 0.52f, 6, 0.0), ink, style = Stroke(sw)); drawPath(poly(c, s * 0.45f, 6, 0.0), ink, style = Stroke(sw * 0.6f)) }
                3 -> {
                    drawOval(ink, Offset(c.x - s * 0.6f, c.y - s * 0.38f), Size(s * 1.2f, s * 0.76f), style = Stroke(sw))
                    drawOval(ink, Offset(c.x - s * 0.53f, c.y - s * 0.31f), Size(s * 1.06f, s * 0.62f), style = Stroke(sw * 0.6f))
                }
                else -> { drawPath(poly(c, s * 0.52f, 8, Math.PI / 8), ink, style = Stroke(sw)); drawPath(poly(c, s * 0.45f, 8, Math.PI / 8), ink, style = Stroke(sw * 0.6f)) }
            }
            val nc = drawContext.canvas.nativeCanvas
            val p = android.graphics.Paint().apply { isAntiAlias = true; color = ink.toArgb(); textAlign = android.graphics.Paint.Align.CENTER }
            p.textSize = s * 0.075f; p.letterSpacing = 0.25f
            nc.drawText("• ARRIVED •", c.x, c.y - s * 0.17f, p)
            p.letterSpacing = 0.04f; p.isFakeBoldText = true
            p.textSize = s * 0.17f
            val name = v.city.uppercase(Locale.ROOT)
            val maxW = s * (if (shape == 1 || shape == 3) 0.95f else 0.78f)
            while (p.measureText(name) > maxW && p.textSize > s * 0.07f) p.textSize *= 0.92f
            nc.drawText(name, c.x, c.y + s * 0.05f, p)
            p.isFakeBoldText = false; p.textSize = s * 0.08f; p.letterSpacing = 0.12f
            nc.drawText(date(v.at), c.x, c.y + s * 0.17f, p)
            p.textSize = s * 0.06f
            nc.drawText(v.country, c.x, c.y + s * 0.27f, p)
            // Worn ink: a scatter of tiny gaps, the same for each stamp every time.
            val r = Random(v.id)
            repeat(70) {
                val a = r.nextDouble(0.0, Math.PI * 2); val d = s * 0.55f * kotlin.math.sqrt(r.nextFloat())
                drawCircle(Color.Black, s * (0.004f + r.nextFloat() * 0.006f), Offset(c.x + (cos(a) * d).toFloat(), c.y + (sin(a) * d).toFloat() * 0.8f))
            }
        }
        if (v.hasBack) drawCircle(Color.White, s * 0.025f, Offset(c.x + s * 0.48f, c.y + s * 0.34f))
    }

    private fun poly(c: Offset, r: Float, n: Int, start: Double) = Path().apply {
        for (k in 0..n) {
            val a = start + k * 2 * Math.PI / n
            val x = c.x + (r * cos(a)).toFloat(); val y = c.y + (r * sin(a)).toFloat()
            if (k == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** Size of a stamp on a page of this size. */
    fun stampSize(w: Float, h: Float) = min(w * 0.4f, h * 0.27f)
}
