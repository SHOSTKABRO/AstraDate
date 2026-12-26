package com.astradate.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

// Тара-бала: считаем от накшатры рождения до накшатры, в которой Луна сегодня (1 .. 27), затем по кругу из 9
private val TARA_RU = listOf("Джанма", "Сампат", "Випат", "Кшема", "Пратьяк", "Садхана", "Наидхана", "Митра", "Парама Митра")
private val TARA_UK = listOf("Джанма", "Сампат", "Віпат", "Кшема", "Пратьяк", "Садхана", "Наїдхана", "Мітра", "Парама Мітра")
private val TARA_EN = listOf("Janma", "Sampat", "Vipat", "Kshema", "Pratyak", "Sadhana", "Naidhana", "Mitra", "Parama Mitra")

private val HINT_RU = listOf(
    "Луна в вашей накшатре рождения. Хорошо для отдыха и личных дел, не спешите с важными решениями.",
    "День богатства. Благоприятен для денег, покупок и договорённостей.",
    "День неудач. Лучше избегать риска и важных начинаний.",
    "День благополучия. Спокойный, хорош для дома и близких отношений.",
    "День препятствий. Возможны помехи, запаситесь терпением.",
    "День достижений. Хорош для работы над целями и важных дел.",
    "Непростой день. Берегите силы и не затевайте новое.",
    "День друга. Добрый для общения, знакомств и свиданий.",
    "День лучшего друга. Самый тёплый для встреч и свиданий.")
private val HINT_UK = listOf(
    "Місяць у вашій накшатрі народження. Добре для відпочинку та особистих справ, не поспішайте з важливими рішеннями.",
    "День багатства. Сприятливий для грошей, покупок і домовленостей.",
    "День невдач. Краще уникати ризику та важливих починань.",
    "День добробуту. Спокійний, добрий для дому та близьких стосунків.",
    "День перешкод. Можливі завади, запасіться терпінням.",
    "День досягнень. Добрий для роботи над цілями та важливих справ.",
    "Непростий день. Бережіть сили й не починайте нового.",
    "День друга. Добрий для спілкування, знайомств і побачень.",
    "День найкращого друга. Найтепліший для зустрічей і побачень.")
private val HINT_EN = listOf(
    "The Moon is in your birth nakshatra. Good for rest and personal matters; don't rush big decisions.",
    "A day of wealth. Favorable for money, purchases and agreements.",
    "A day of setbacks. Better to avoid risks and big new starts.",
    "A day of well-being. Calm, good for home and close relationships.",
    "A day of obstacles. Delays are possible, so be patient.",
    "A day of achievement. Good for working on goals and important tasks.",
    "A difficult day. Save your energy and don't start anything new.",
    "A day of a friend. Kind for talking, meeting people and dates.",
    "A day of the best friend. The warmest day for meetings and dates.")

@Composable
private fun MiniMoon() {
    val glow by rememberInfiniteTransition(label = "moon").animateFloat(
        0.15f, 0.45f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g")
    val crescent = remember {
        Path.combine(
            PathOperation.Difference,
            Path().apply { addOval(Rect(Offset(50f, 50f), 30f)) },
            Path().apply { addOval(Rect(Offset(63f, 41f), 26f)) })
    }
    Canvas(Modifier.size(48.dp)) {
        drawCircle(Gold.copy(alpha = glow), size.minDimension / 2)
        scale(size.width / 100f, pivot = Offset.Zero) { drawPath(crescent, Gold) }
    }
}

// Карточка «Луна сегодня»: накшатра Луны сейчас и насколько день благоприятен лично для вас
@Composable
fun MoonTodayCard(me: Person) {
    val now = remember {
        runCatching { calculateChart(LocalDate.now(ZoneOffset.UTC), LocalTime.now(ZoneOffset.UTC), 0.0, 0.0, "UTC") }.getOrNull()
    } ?: return
    val tara = ((now.nakshatraIndex - me.chart.nakshatraIndex + 27) % 27) % 9    // 0..8
    val good = tara + 1 in listOf(2, 4, 6, 8, 9)
    val tough = tara + 1 in listOf(3, 5, 7)
    val color = if (good) Gold else if (tough) Color(0xFFFF7F3A) else Cream
    val verdict = tr(if (good) "Благоприятный день" else if (tough) "Непростой день" else "Нейтральный день")
    val name = when (AppLang) { "uk" -> TARA_UK; "en" -> TARA_EN; else -> TARA_RU }[tara]
    val hint = when (AppLang) { "uk" -> HINT_UK; "en" -> HINT_EN; else -> HINT_RU }[tara]
    val shape = RoundedCornerShape(20.dp)

    Column(
        Modifier.fillMaxWidth().clip(shape).background(Card).border(1.dp, Gold.copy(alpha = 0.5f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniMoon()
            Column {
                Text(tr("Луна сегодня"), color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(tr("Накшатра Луны: %s · Луна в %s", now.nakshatraName, signIn(now.lon.getValue("Mo"))),
                    color = Cream, fontSize = 14.sp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(verdict, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 5.dp))
            Text(tr("Тара дня: %s", name), color = Cream, fontSize = 14.sp)
        }
        Text(hint, color = Cream, fontSize = 15.sp)
        Text(tr("Расчёт по традиции Тара-бала: это ориентир, а не гарантия"), color = Cream.copy(alpha = 0.55f),
            fontSize = 11.sp, textAlign = TextAlign.Start)
    }
}