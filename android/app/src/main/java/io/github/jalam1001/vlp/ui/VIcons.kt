package io.github.jalam1001.vlp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Small line icons for the six sections, drawn on a 24-unit grid. */
object VIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block,
            )
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, false, true, cx - r, cy)
        arcTo(r, r, 0f, false, true, cx + r, cy)
        close()
    }

    val Sun = icon("sun") {
        circle(12f, 12f, 4f)
        for (k in 0 until 8) {
            val a = Math.PI * k / 4
            moveTo(12f + 6.5f * cos(a).toFloat(), 12f + 6.5f * sin(a).toFloat())
            lineTo(12f + 9f * cos(a).toFloat(), 12f + 9f * sin(a).toFloat())
        }
    }

    val Book = icon("book") {
        moveTo(12f, 6.5f); curveTo(10f, 5f, 6.5f, 4.5f, 3.5f, 5f); lineTo(3.5f, 18.5f)
        curveTo(6.5f, 18f, 10f, 18.5f, 12f, 20f); curveTo(14f, 18.5f, 17.5f, 18f, 20.5f, 18.5f)
        lineTo(20.5f, 5f); curveTo(17.5f, 4.5f, 14f, 5f, 12f, 6.5f); close()
        moveTo(12f, 6.5f); lineTo(12f, 20f)
    }

    val ListAlt = icon("list") {
        for (y in listOf(7f, 12f, 17f)) {
            moveTo(4.5f, y); lineTo(5f, y)
            moveTo(9f, y); lineTo(20f, y)
        }
    }

    val Gauge = icon("gauge") {
        moveTo(3.5f, 16f)
        arcTo(8.5f, 8.5f, 0f, false, true, 20.5f, 16f)
        moveTo(12f, 16f); lineTo(16f, 10f)
        moveTo(3.5f, 19.5f); lineTo(20.5f, 19.5f)
    }

    val Flask = icon("flask") {
        moveTo(9.5f, 3.5f); lineTo(14.5f, 3.5f)
        moveTo(10.5f, 3.5f); lineTo(10.5f, 9.5f); lineTo(5f, 18.5f)
        curveTo(4.4f, 19.6f, 5f, 20.5f, 6.2f, 20.5f); lineTo(17.8f, 20.5f)
        curveTo(19f, 20.5f, 19.6f, 19.6f, 19f, 18.5f); lineTo(13.5f, 9.5f); lineTo(13.5f, 3.5f)
        moveTo(7.5f, 15f); lineTo(16.5f, 15f)
    }

    val Gear = icon("gear") {
        circle(12f, 12f, 3f)
        for (k in 0 until 8) {
            val a = Math.PI * k / 4 + Math.PI / 8
            moveTo(12f + 5.5f * cos(a).toFloat(), 12f + 5.5f * sin(a).toFloat())
            lineTo(12f + 8.5f * cos(a).toFloat(), 12f + 8.5f * sin(a).toFloat())
        }
        circle(12f, 12f, 6f)
    }

    /** v0.6.0 Lux Meter: a small sun over a meter scale. */
    val Lux = icon("lux") {
        circle(12f, 9f, 3.5f)
        for (k in 0 until 8) {
            val a = Math.PI * k / 4
            moveTo(12f + 5.5f * cos(a).toFloat(), 9f + 5.5f * sin(a).toFloat())
            lineTo(12f + 7.5f * cos(a).toFloat(), 9f + 7.5f * sin(a).toFloat())
        }
        moveTo(4f, 20.5f); lineTo(20f, 20.5f)
        moveTo(6f, 20.5f); lineTo(6f, 18.5f)
        moveTo(12f, 20.5f); lineTo(12f, 18f)
        moveTo(18f, 20.5f); lineTo(18f, 18.5f)
    }
}
