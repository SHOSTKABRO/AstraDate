package com.astradate.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

val ArchShape = RoundedCornerShape(150.dp, 150.dp, 28.dp, 28.dp)

// ---------- Меню ----------
class MenuState(val open: Boolean, val toggle: () -> Unit)
val LocalMenu = compositionLocalOf { MenuState(false) {} }

// Бургер, который плавно превращается в крестик
@Composable
fun BurgerIcon(open: Boolean, color: Color = Gold) {
    val p by animateFloatAsState(if (open) 1f else 0f, tween(350, easing = FastOutSlowInEasing), label = "burger")
    Canvas(Modifier.size(28.dp)) {
        val w = size.width
        val len = w * 0.72f
        val stroke = 2.6.dp.toPx()
        val gap = w * 0.27f
        fun bar(y: Float, deg: Float, alpha: Float) {
            rotate(deg, Offset(w / 2, y)) {
                drawLine(color.copy(alpha = alpha), Offset(w / 2 - len / 2, y), Offset(w / 2 + len / 2, y), stroke, StrokeCap.Round)
            }
        }
        bar(w / 2 - gap * (1 - p), 45f * p, 1f)
        bar(w / 2, 0f, 1f - p)
        bar(w / 2 + gap * (1 - p), -45f * p, 1f)
    }
}

// Полноэкранное меню: раскрывается кругом от бургера, пункты появляются по очереди,
// медленно вращается мандала. Шапка повторяет обычную, поэтому бургер на месте превращается в крестик.
@Composable
fun SideMenu(open: Boolean, current: Screen, go: (Screen) -> Unit, onClose: () -> Unit, onSignOut: () -> Unit, onDelete: () -> Unit) {
    val progress by animateFloatAsState(if (open) 1f else 0f, tween(450, easing = FastOutSlowInEasing), label = "menu")
    if (!open && progress == 0f) return
    val badges = LocalBadge.current
    val ctx = LocalContext.current
    BackHandler(enabled = open, onBack = onClose)
    val spin by rememberInfiniteTransition(label = "spin")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(120000, easing = LinearEasing)), label = "s")

    Box(
        Modifier.fillMaxSize()
            .drawWithContent {
                val radius = progress * hypot(size.width, size.height)
                val center = Offset(52.dp.toPx(), 52.dp.toPx())
                clipPath(Path().apply { addOval(Rect(center, radius)) }) { this@drawWithContent.drawContent() }
            }
            .background(Brush.verticalGradient(listOf(Color(0xFF1D2055), Night)))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * 0.55f)
            rotate(spin, c) { scale(1.9f, c) { mandala(c) } }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) { BurgerIcon(open = true) }
                Text("AstraDate", color = Gold, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { setLang(ctx, nextLang(AppLang)) }) {
                    Text(AppLang.uppercase(), color = Gold, fontSize = 16.sp)
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center
            ) {
                val items = listOf(
                    Triple("Моя карта", Screen.HOME, 0), Triple("Найти пару", Screen.SEARCH, 0),
                    Triple("Мои пары", Screen.MATCHES, badges.pairs), Triple("Сообщения", Screen.CHATS, badges.chats),
                    Triple("Изменить данные", Screen.EDIT, 0))
                items.forEachIndexed { i, (label, target, badge) ->
                    val appear = ((progress - 0.35f - i * 0.07f) / 0.35f).coerceIn(0f, 1f)
                    Column(Modifier.graphicsLayer { alpha = appear; translationY = (1f - appear) * 24.dp.toPx() }) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { go(target) }
                                .padding(horizontal = 10.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("0${i + 1}", color = Gold.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.width(34.dp))
                            Text(tr(label), color = if (target == current) Gold else Cream, fontSize = 24.sp, maxLines = 1,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (badge > 0) Box(Modifier.padding(end = 6.dp)) { RedDot("$badge", pulse = true) }   // запас, чтобы круг не обрезался при пульсации
                            else if (target == current) Text("●", color = Gold, fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = 0.25f)))
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp)
                    .graphicsLayer { alpha = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OutlinedButton(
                    onClick = onSignOut, shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Gold.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text(tr("Выйти"), color = Cream, fontSize = 16.sp) }
                TextButton(onClick = onDelete) { Text(tr("Удалить аккаунт"), color = Color(0xFFFF8A80), fontSize = 14.sp) }
                Footer()
            }
        }
    }
}

// Подпись «Описание» и сам текст описания накшатры
@Composable
fun DescriptionBlock(index: Int, textSize: TextUnit = 12.sp, color: Color = Cream.copy(alpha = 0.75f), maxLines: Int = Int.MAX_VALUE) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Описание"), color = Gold, fontSize = 11.sp, letterSpacing = 1.sp)
        Text(nakshatraDescription(index), color = color, fontSize = textSize, textAlign = TextAlign.Center,
            maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

// ---------- Листание карточки жестом ----------
class SwipeController {
    var fling: (Boolean) -> Unit = {}
    fun swipe(right: Boolean) = fling(right)
}

@Composable
fun rememberSwipeController() = remember { SwipeController() }

// Вправо: симпатия, влево: дальше. Кнопки тоже запускают это же движение через controller.
@Composable
fun SwipeCard(
    key: Any, controller: SwipeController, onLike: () -> Unit, onSkip: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(key) { Animatable(0f) }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val like by rememberUpdatedState(onLike)
    val skip by rememberUpdatedState(onSkip)

    fun fling(right: Boolean) {
        scope.launch {
            offsetX.animateTo(if (right) widthPx * 1.2f else -widthPx * 1.2f, tween(300, easing = FastOutLinearInEasing))
            if (right) like() else skip()
        }
    }
    SideEffect { controller.fling = { r -> fling(r) } }

    Box(
        Modifier
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .graphicsLayer {
                rotationZ = offsetX.value / 35f
                alpha = (1f - abs(offsetX.value) / (widthPx * 1.5f)).coerceIn(0f, 1f)
            }
            .pointerInput(key) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val limit = widthPx * 0.28f
                        when {
                            offsetX.value > limit -> fling(true)
                            offsetX.value < -limit -> fling(false)
                            else -> scope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.55f)) }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, spring()) } },
                    onHorizontalDrag = { change, drag ->
                        change.consume()
                        scope.launch { offsetX.snapTo(offsetX.value + drag) }
                    })
            }
    ) {
        content()
        val limit = widthPx * 0.28f
        Text(
            tr("Симпатия"), color = Gold, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart).padding(top = 40.dp, start = 24.dp)
                .graphicsLayer { alpha = (offsetX.value / limit).coerceIn(0f, 1f); rotationZ = -12f })
        Text(
            tr("Дальше"), color = Cream, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 24.dp)
                .graphicsLayer { alpha = (-offsetX.value / limit).coerceIn(0f, 1f); rotationZ = 12f })
    }
}

// ---------- Переворот карточки ----------
// front и back получают функцию flip: вызовите её, чтобы перевернуть карточку
@Composable
fun FlipArchCard(
    minHeight: Dp = 0.dp,
    front: @Composable (() -> Unit) -> Unit,
    back: @Composable (() -> Unit) -> Unit
) {
    var flipped by remember { mutableStateOf(false) }
    val rot = animateFloatAsState(if (flipped) 180f else 0f, tween(550, easing = FastOutSlowInEasing), label = "flip")
    val showBack by remember { derivedStateOf { rot.value > 90f } }   // перерисовка только в момент смены стороны
    val density = LocalDensity.current.density
    Box(Modifier.fillMaxWidth().graphicsLayer { rotationY = rot.value; cameraDistance = 14f * density }) {
        if (!showBack) {
            ArchCard(minHeight) { front { flipped = true } }
        } else {
            Box(Modifier.graphicsLayer { rotationY = 180f }) { ArchCard(minHeight) { back { flipped = false } } }
        }
    }
}

// Обратная сторона: накшатра, описание и совместимость
@Composable
fun NakshatraBack(chart: AstroResult, compat: Int?, onFlip: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable { onFlip() }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(chart.nakshatraName, color = Gold, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(nakshatraFacts(chart.nakshatraIndex), color = Gold, fontSize = 15.sp, textAlign = TextAlign.Center)
        Text(tr("Луна в %s · Лагна в %s", signIn(chart.lon.getValue("Mo")), signIn(chart.lon.getValue("As"))),
            color = Cream, fontSize = 16.sp, textAlign = TextAlign.Center)
        DescriptionBlock(chart.nakshatraIndex, 17.sp, Cream)
        if (compat != null) CompatRing(compat, 120.dp)
        Text(tr("Нажмите, чтобы вернуться"), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
    }
}

// ---------- Кнопки с живым откликом: нажатие слегка «продавливает» кнопку и даёт лёгкий тактильный отклик ----------
@Composable
fun GoldButton(text: String, modifier: Modifier, fontSize: TextUnit = 18.sp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        interactionSource = source,
        modifier = modifier.height(56.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night)
    ) { Text(text, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = 18.sp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    val haptic = LocalHapticFeedback.current
    OutlinedButton(
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        interactionSource = source,
        shape = RoundedCornerShape(16.dp), border = BorderStroke(2.dp, Gold),
        modifier = modifier.height(56.dp).graphicsLayer { scaleX = scale; scaleY = scale }
    ) { Text(text, color = Cream, fontSize = fontSize, maxLines = 1) }
}