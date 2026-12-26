package com.astradate.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

private val GoldDark = Color(0xFFB8862B)

private fun petal(x: Float, top: Float, bottom: Float, width: Float) = Path().apply {
    moveTo(x, bottom)
    cubicTo(x + width, bottom - (bottom - top) * 0.4f, x + width, top + (bottom - top) * 0.15f, x, top)
    cubicTo(x - width, top + (bottom - top) * 0.15f, x - width, bottom - (bottom - top) * 0.4f, x, bottom)
    close()
}

// Лотос с луной, 27 точек по кольцу (по числу накшатр) и переливающееся название
@Composable
fun AstraLogo(modifier: Modifier = Modifier, iconSize: Dp = 230.dp) {
    val inf = rememberInfiniteTransition(label = "logo")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(90000, easing = LinearEasing)), label = "spin")
    val moon by inf.animateFloat(0f, 27f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "moon")
    val twinkle by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "twinkle")
    val shift by inf.animateFloat(-1f, 2f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "shine")

    val outer = remember { petal(150f, 42f, 88f, 14f) }
    val inner = remember { petal(150f, 80f, 112f, 10f) }
    val crescent = remember {
        Path.combine(
            PathOperation.Difference,
            Path().apply { addOval(Rect(Offset(150f, 150f), 22f)) },
            Path().apply { addOval(Rect(Offset(158f, 144f), 19f)) })
    }
    val star = remember {
        Path().apply { moveTo(0f, -6f); lineTo(1.5f, -1.5f); lineTo(6f, 0f); lineTo(1.5f, 1.5f); lineTo(0f, 6f)
            lineTo(-1.5f, 1.5f); lineTo(-6f, 0f); lineTo(-1.5f, -1.5f); close() }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(iconSize)) {
            scale(size.width / 300f, pivot = Offset.Zero) {
                val c = Offset(150f, 150f)
                drawCircle(Gold.copy(alpha = 0.35f), 112f, c, style = Stroke(0.8f))
                drawCircle(Gold.copy(alpha = 0.25f), 100f, c,
                    style = Stroke(0.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 5f))))
                // 27 точек: по ним «бежит» луна
                for (i in 0 until 27) {
                    val a = Math.toRadians(-90.0 + i * 360.0 / 27)
                    val p = Offset(150f + 125f * cos(a).toFloat(), 150f + 125f * sin(a).toFloat())
                    val d = ((moon - i) % 27f + 27f) % 27f
                    val glow = if (d < 6f) 1f - d / 6f else 0f
                    val base = if (i % 3 == 0) 3.4f else 2.4f
                    drawCircle(Gold.copy(alpha = 0.4f + 0.6f * glow), base + 1.6f * glow, p)
                    if (glow > 0f) drawCircle(Gold.copy(alpha = 0.25f * glow), 8f, p)
                }
                rotate(spin, c) {
                    repeat(16) { i ->
                        rotate(i * 22.5f, c) {
                            drawPath(outer, Gold.copy(alpha = 0.08f))
                            drawPath(outer, Gold, style = Stroke(1.2f))
                        }
                    }
                }
                rotate(-spin * 1.5f, c) {
                    repeat(8) { i ->
                        rotate(i * 45f + 22.5f, c) {
                            drawPath(inner, Gold.copy(alpha = 0.28f))
                            drawPath(inner, Gold, style = Stroke(0.8f))
                        }
                    }
                }
                drawCircle(Night, 36f, c)
                drawCircle(Gold, 36f, c, style = Stroke(1f))
                drawPath(crescent, Gold)
                drawStar(star, Offset(180f, 121f), Cream.copy(alpha = twinkle))
                drawStar(star, Offset(124f, 179f), Cream.copy(alpha = (1.3f - twinkle).coerceIn(0f, 1f)))
            }
        }
        val w = 600f
        val brush = Brush.linearGradient(
            colorStops = arrayOf(0f to GoldDark, 0.4f to Gold, 0.5f to Color(0xFFFFF6D8), 0.6f to Gold, 1f to GoldDark),
            start = Offset(shift * w, 0f), end = Offset(shift * w + w, 0f))
        Text("AstraDate", style = TextStyle(brush = brush, fontSize = 42.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
        Text(tr("ТВОЙ САЙТ ЗНАКОМСТВ"), color = Cream.copy(alpha = 0.8f), fontSize = 13.sp, letterSpacing = 3.sp)
    }
}

private fun DrawScope.drawStar(star: Path, at: Offset, color: Color) {
    translate(at.x, at.y) { drawPath(star, color) }
}