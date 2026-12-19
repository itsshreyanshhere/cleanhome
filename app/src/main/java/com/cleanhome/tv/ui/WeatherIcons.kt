package com.cleanhome.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import com.cleanhome.tv.weather.Sky
import kotlin.math.cos
import kotlin.math.sin

private val SUN = Color(0xFFFFC94D)
private val CLOUD = Color(0xFFF2F4F8)
private val RAIN = Color(0xFF7CC4FF)
private val MOON = Color(0xFFE8E4D0)

/** Weather glyphs drawn in a 48-unit box, matching the mockup. */
@Composable
fun WeatherIcon(sky: Sky, isDay: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 48f
        when (sky) {
            Sky.CLEAR -> if (isDay) sun(u, 24f, 24f, 9f, true) else moon(u, 24f, 24f, 11f)
            Sky.PARTLY -> {
                if (isDay) sun(u, 18f, 17f, 8f, false) else moon(u, 18f, 16f, 8f)
                cloud(u, 26.5f, 33f, 1f)
            }
            Sky.CLOUDY -> cloud(u, 24f, 29f, 1.1f)
            Sky.FOG -> {
                cloud(u, 24f, 24f, 1f)
                for (y in listOf(36f, 41f)) drawLine(CLOUD, Offset(10 * u, y * u), Offset(38 * u, y * u), 2.6f * u, StrokeCap.Round)
            }
            Sky.DRIZZLE, Sky.RAIN, Sky.SNOW -> {
                cloud(u, 24f, 22f, 1f)
                val heavy = sky == Sky.RAIN
                for (x in listOf(17f, 25f, 33f)) {
                    if (sky == Sky.SNOW) drawCircle(CLOUD, 1.8f * u, Offset(x * u, 39f * u))
                    else drawLine(RAIN, Offset(x * u, 36f * u), Offset((x - 2) * u, (if (heavy) 42f else 40f) * u), 3f * u, StrokeCap.Round)
                }
            }
            Sky.THUNDER -> {
                cloud(u, 24f, 22f, 1f)
                val bolt = Path().apply {
                    moveTo(25f * u, 30f * u); lineTo(19f * u, 39f * u); lineTo(24f * u, 39f * u)
                    lineTo(21f * u, 46f * u); lineTo(30f * u, 35f * u); lineTo(25f * u, 35f * u); close()
                }
                drawPath(bolt, SUN)
            }
        }
    }
}

private fun DrawScope.sun(u: Float, cx: Float, cy: Float, r: Float, rays: Boolean) {
    drawCircle(SUN, r * u, Offset(cx * u, cy * u))
    val n = if (rays) 8 else 5
    for (i in 0 until n) {
        val a = if (rays) i * Math.PI / 4 else Math.PI + i * Math.PI / 4
        val r1 = r + 3.5f; val r2 = r + 7.5f
        drawLine(SUN, Offset((cx + cos(a) * r1).toFloat() * u, (cy + sin(a) * r1).toFloat() * u),
            Offset((cx + cos(a) * r2).toFloat() * u, (cy + sin(a) * r2).toFloat() * u), 2.8f * u, StrokeCap.Round)
    }
}

private fun DrawScope.moon(u: Float, cx: Float, cy: Float, r: Float) {
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset((cx - r) * u, (cy - r) * u), Size(2 * r * u, 2 * r * u))) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset((cx - r * 0.35f) * u, (cy - r * 1.15f) * u), Size(2 * r * u, 2 * r * u))) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, bite), MOON)
}

/** A cloud centred near (cx, cy) in 48-units, scaled by [s]. */
private fun DrawScope.cloud(u: Float, cx: Float, cy: Float, s: Float) {
    fun c(dx: Float, dy: Float, r: Float) = drawCircle(CLOUD, r * s * u, Offset((cx + dx * s) * u, (cy + dy * s) * u))
    c(-8f, 1.5f, 6.5f); c(-1f, -3.5f, 9f); c(8f, 0.5f, 7f)
    drawRoundRect(CLOUD, Offset((cx - 14.5f * s) * u, (cy + 0.5f * s) * u), Size(29f * s * u, 8f * s * u),
        androidx.compose.ui.geometry.CornerRadius(4f * s * u))
}
