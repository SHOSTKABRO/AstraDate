package com.astradate.app

import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

// kind: 0 ромб, 1 широкий треугольник, 2 боковой треугольник
private class House(val x: Float, val y: Float, val kind: Int, val nx: Float, val ny: Float)

private val HOUSES = listOf(
    House(187f, 108f, 0, 187f, 181f), House(104f, 50f, 1, 104f, 98f),
    House(50f, 110f, 2, 89f, 115f), House(100f, 193f, 0, 171f, 198f),
    House(50f, 277f, 2, 89f, 282f), House(104f, 338f, 1, 104f, 298f),
    House(187f, 285f, 0, 187f, 214f), House(271f, 338f, 1, 271f, 298f),
    House(325f, 277f, 2, 286f, 282f), House(275f, 193f, 0, 204f, 198f),
    House(325f, 110f, 2, 286f, 115f), House(271f, 50f, 1, 271f, 98f))

private val MAIN = listOf("As", "Su", "Mo", "Ma", "Me", "Ju", "Ve", "Sa", "Ra", "Ke", "Ur", "Ne", "Pl")
private val EXTRA = listOf("AL", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10", "A11",
    "UL", "HL", "GL", "PP", "SL", "BB", "Gk", "Md")
// Ваши точки, которые накладываются на чужую карту (зелёным)
private val OVERLAY = listOf("Su", "Mo", "Ma", "Me", "Ju", "Ve", "Sa", "Ra", "Ke", "UL")
private val GREEN = Color(0xFF2BB673)
private val GREEN_BRIGHT = Color(0xFF39FF14)

private class ChartRow(val names: List<String>, val size: Float, val gap: Float, val overlay: Boolean)

@Composable
fun OverlayLegend() {
    Text(tr("Зелёным: ваши планеты и UL"), color = GREEN, fontSize = 11.sp)
}

// Карта «рисуется». Луна мерцает цветом. Если передан overlay, поверх карты зелёным показаны ваши планеты и UL
// (в домах чужой карты), а ваша Луна мерцает от зелёного до ярко-зелёного.
@Composable
fun ChartView(chart: AstroResult, modifier: Modifier = Modifier, overlay: AstroResult? = null) {
    val t = remember(chart) { Animatable(0f) }
    LaunchedEffect(chart) { t.animateTo(1f, tween(1500, easing = FastOutSlowInEasing)) }
    val pulse by rememberInfiniteTransition(label = "pulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")

    Canvas(modifier) {
        val u = size.width / 337f
        fun px(v: Float) = (v - 19f) * u
        fun py(v: Float) = (v - 25f) * u
        val gold = Color(0xFFE5B84B)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        fun text(s: String, x: Float, y: Float, sz: Float, color: Color, appear: Float = 1f) {
            paint.textSize = sz * u * (0.55f + 0.45f * appear)
            paint.color = color.toArgb()
            paint.alpha = (255 * appear).toInt().coerceIn(0, 255)
            drawContext.canvas.nativeCanvas.drawText(s, px(x), py(y), paint)
        }
        val lp = (t.value / 0.45f).coerceIn(0f, 1f)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(gold, Offset(px(x1), py(y1)), Offset(px(x1 + (x2 - x1) * lp), py(y1 + (y2 - y1) * lp)), strokeWidth = u)

        drawRect(Color(0xFF5D5D5D))
        drawRect(gold.copy(alpha = lp), Offset(px(20f), py(26f)), Size(335f * u, 335f * u), style = Stroke(2f * u))
        line(20f, 26f, 355f, 361f); line(355f, 26f, 20f, 361f)
        line(187.5f, 26f, 355f, 193.5f); line(355f, 193.5f, 187.5f, 361f)
        line(187.5f, 361f, 20f, 193.5f); line(20f, 193.5f, 187.5f, 26f)

        val ascSign = (chart.lon.getValue("As") / 30).toInt()
        fun house(c: AstroResult, name: String) = ((c.lon.getValue(name) / 30).toInt() - ascSign + 12) % 12
        val mains = List(12) { i -> MAIN.filter { it in chart.lon && house(chart, it) == i } }
        val extras = List(12) { i -> EXTRA.filter { it in chart.lon && house(chart, it) == i } }
        val mine = List(12) { i ->
            if (overlay == null) emptyList() else OVERLAY.filter { it in overlay.lon && house(overlay, it) == i }
        }

        for ((i, h) in HOUSES.withIndex()) {
            val appear = ((t.value - 0.3f - i * 0.04f) / 0.3f).coerceIn(0f, 1f)
            text("${(ascSign + i) % 12 + 1}", h.nx, h.ny, 12f, Color(0xFFCFF5CF), appear)
            val main = mains[i]
            val small = extras[i]
            val ov = mine[i]
            val crowded = main.size + (small.size + ov.size) / 2.0 > 4
            val size = if (crowded) 15f else 20f
            val ovSize = if (crowded) 12f else 14f
            val bigN = when (h.kind) { 0 -> 3; 1 -> 4; else -> if (crowded) 2 else 1 }
            val ovN = when (h.kind) { 0 -> 4; 1 -> 5; else -> 2 }
            val smallN = when (h.kind) { 0 -> 4; 1 -> 5; else -> 2 }
            val rows = main.chunked(bigN).map { ChartRow(it, size, size * 2, false) } +
                    ov.chunked(ovN).map { ChartRow(it, ovSize, ovSize * 2.1f, true) } +
                    small.chunked(smallN).map { ChartRow(it, 11f, 20f, false) }
            val height = rows.sumOf { (it.size + 2f).toDouble() }.toFloat()
            var top = h.y - height / 2
            if (h.kind == 1) top = if (h.y < 190f) max(top, 29f) else min(top, 358f - height)
            for (row in rows) {
                row.names.forEachIndexed { c, name ->
                    val color = when {
                        row.overlay && name == "Mo" -> lerp(GREEN, GREEN_BRIGHT, pulse)       // ваша Луна: от зелёного до ярко-зелёного
                        row.overlay -> GREEN
                        name == "Mo" -> lerp(Color(0xFFFF7F3A), Color(0xFFFF1212), pulse)    // Луна партнёра: до ярко-красного
                        name in MAIN -> Color(0xFFFF7F3A)
                        name == "AL" -> Color(0xFFEBDDFF)
                        name.startsWith("A") || name == "UL" -> Color(0xFFCDE6FF)
                        else -> Color(0xFFFFE9BD)
                    }
                    val retro = if (row.overlay) overlay?.retro else chart.retro
                    val label = if (retro != null && name in retro) "($name)" else name
                    text(label, h.x + (c - (row.names.size - 1) / 2f) * row.gap, top + row.size, row.size, color, appear)
                }
                top += row.size + 2f
            }
        }
    }
}