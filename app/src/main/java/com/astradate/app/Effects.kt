package com.astradate.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ---------- 3. Звёздный фон: мерцание, медленный дрейф и параллакс при прокрутке ----------
private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val cycles: Int, val near: Boolean)

@Composable
fun StarField(scroll: () -> Int, modifier: Modifier = Modifier) {
    val stars = remember {
        val rnd = Random(7)
        List(80) { Star(rnd.nextFloat(), rnd.nextFloat(), 0.6f + rnd.nextFloat() * 1.5f, rnd.nextFloat(),
            listOf(20, 30, 40)[rnd.nextInt(3)], it % 3 == 0) }
    }
    val t by rememberInfiniteTransition(label = "stars")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "t")
    Canvas(modifier) {
        for (s in stars) {
            val x = ((s.x + t * (if (s.near) 3f else 1f)) % 1f) * size.width          // ближние звёзды плывут быстрее
            val shift = scroll() * (if (s.near) 0.25f else 0.08f)                        // и сильнее смещаются при прокрутке
            val y = (((s.y * size.height - shift) % size.height) + size.height) % size.height
            val tw = 0.5f + 0.5f * sin(2 * PI * (t * s.cycles + s.phase)).toFloat()
            drawCircle(Cream.copy(alpha = 0.2f + 0.7f * tw), s.r * density * (if (s.near) 1.3f else 1f), Offset(x, y))
        }
    }
}

// ---------- Загрузка: Луна бежит по кольцу из 27 точек ----------
@Composable
fun MoonLoader(label: String? = null, loaderSize: Dp = 96.dp) {
    val moon by rememberInfiniteTransition(label = "loader")
        .animateFloat(0f, 27f, infiniteRepeatable(tween(2700, easing = LinearEasing)), label = "m")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.size(loaderSize)) {
            val c = center
            val r = size.minDimension / 2 * 0.82f
            for (i in 0 until 27) {
                val a = Math.toRadians(-90.0 + i * 360.0 / 27)
                val p = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
                val d = ((moon - i) % 27f + 27f) % 27f
                val glow = if (d < 6f) 1f - d / 6f else 0f
                drawCircle(Gold.copy(alpha = 0.3f + 0.7f * glow), (2.2f + 2.6f * glow).dp.toPx(), p)
                if (glow > 0f) drawCircle(Gold.copy(alpha = 0.25f * glow), 8.dp.toPx(), p)
            }
            val k = r * 0.34f
            val crescent = Path.combine(
                PathOperation.Difference,
                Path().apply { addOval(Rect(c, k)) },
                Path().apply { addOval(Rect(Offset(c.x + k * 0.4f, c.y - k * 0.3f), k * 0.86f)) })
            drawPath(crescent, Gold)
        }
        if (label != null) Text(label, color = Cream, fontSize = 14.sp)
    }
}

// ---------- 2. Кольцо совместимости ----------
@Composable
fun CompatRing(percent: Int, ringSize: Dp = 110.dp) {
    val progress = remember(percent) { Animatable(0f) }
    LaunchedEffect(percent) { progress.animateTo(percent / 100f, tween(1300, easing = FastOutSlowInEasing)) }
    val color = lerp(Color(0xFF4FC3F7), Gold, progress.value.coerceIn(0f, 1f))   // от холодного к золотому
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                val topLeft = Offset(stroke / 2, stroke / 2)
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(Cream.copy(alpha = 0.12f), -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(color, -90f, 360f * progress.value, false, topLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text("${(progress.value * 100).roundToInt()}%", color = color, fontSize = (ringSize.value * 0.26f).sp,
                fontWeight = FontWeight.Bold)
        }
        Text(tr("Совместимость"), color = Cream.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}

// ---------- 1. Праздник взаимной симпатии ----------
private class Petal(val angle: Float, val speed: Float, val size: Float, val spin: Float, val delay: Float, val hue: Int)

private fun leaf(c: Offset, len: Float) = Path().apply {
    moveTo(c.x, c.y - len * 0.08f)
    cubicTo(c.x + len * 0.30f, c.y - len * 0.40f, c.x + len * 0.30f, c.y - len * 0.78f, c.x, c.y - len)
    cubicTo(c.x - len * 0.30f, c.y - len * 0.78f, c.x - len * 0.30f, c.y - len * 0.40f, c.x, c.y - len * 0.08f)
    close()
}

// Лотос раскрывается, золотые лепестки разлетаются, телефон слегка вибрирует. Касания не перехватывает.
@Composable
fun MatchCelebration(onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) { t.animateTo(1f, tween(3200, easing = LinearEasing)); onDone() }
    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(170)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(170)
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    val petals = remember {
        val r = Random(3)
        List(54) { Petal(r.nextFloat() * 360f, 220f + r.nextFloat() * 520f, 10f + r.nextFloat() * 16f,
            (r.nextFloat() - 0.5f) * 720f, r.nextFloat() * 0.12f, r.nextInt(3)) }
    }
    val colors = listOf(Gold, Color(0xFFFFE9BD), Color(0xFFFF7F3A))
    Canvas(Modifier.fillMaxSize()) {
        val tt = t.value
        val k = size.width / 360f
        val c = Offset(size.width / 2, size.height * 0.32f)
        val eased = FastOutSlowInEasing.transform((tt / 0.4f).coerceIn(0f, 1f))
        val la = (1f - (tt - 0.55f) / 0.25f).coerceIn(0f, 1f)
        if (la > 0f) {
            val glow = (tt / 0.3f).coerceIn(0f, 1f) * la
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.35f * glow), Color.Transparent), c, 190f * k), 190f * k, c)
            rotate(25f * (1f - eased), c) {
                scale(eased, c) {
                    repeat(16) { i ->
                        rotate(i * 22.5f, c) {
                            val p = leaf(c, 120f * k)
                            drawPath(p, Gold.copy(alpha = 0.18f * la))
                            drawPath(p, Gold.copy(alpha = la), style = Stroke(2f * k))
                        }
                    }
                    repeat(8) { i ->
                        rotate(i * 45f + 22.5f, c) {
                            val p = leaf(c, 70f * k)
                            drawPath(p, Gold.copy(alpha = 0.45f * la))
                            drawPath(p, Gold.copy(alpha = la), style = Stroke(1.5f * k))
                        }
                    }
                }
            }
        }
        for (p in petals) {      // лепестки разлетаются и падают
            val tau = ((tt - 0.28f - p.delay) / 0.62f).coerceIn(0f, 1f)
            if (tau > 0.001f && tau < 0.999f) {
                val out = 1f - (1f - tau) * (1f - tau)
                val rad = Math.toRadians(p.angle.toDouble())
                val dist = p.speed * out * k
                val pos = Offset(c.x + cos(rad).toFloat() * dist, c.y + sin(rad).toFloat() * dist + 300f * k * tau * tau)
                rotate(p.spin * tau, pos) {
                    drawPath(leaf(pos, p.size * 2.2f * k), colors[p.hue].copy(alpha = (1f - tau).coerceIn(0f, 1f)))
                }
            }
        }
    }
}