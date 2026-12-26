package com.astradate.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.time.LocalDate
import java.time.LocalTime

val Night = Color(0xFF121433)
val Card = Color(0xFF1C1F4A)
val Gold = Color(0xFFE5B84B)
val Cream = Color(0xFFF6EFD9)

// Карточка человека: имя, пол и посчитанная карта
class Person(val name: String, val gender: String, val chart: AstroResult, val uid: String = "")

fun personFrom(me: Map<String, Any>): Person {
    val chart = calculateChart(
        LocalDate.parse(me["birthDate"] as String, DATE), LocalTime.parse(me["birthTime"] as String),
        (me["birthLat"] as Number).toDouble(), (me["birthLon"] as Number).toDouble(),
        me["birthTimeZone"] as String)
    return Person(me["name"] as? String ?: tr("Вы"), me["gender"] as? String ?: "", chart)
}

// Публичная анкета другого человека из базы (без даты рождения и ссылок)
fun profileToPerson(id: String, d: Map<String, Any>?): Person? {
    if (d == null) return null
    return runCatching {
        val lon = (d["chart"] as Map<*, *>).entries.associate { it.key.toString() to (it.value as Number).toDouble() }
        val retro = (d["retro"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
        Person(d["name"] as? String ?: "", d["gender"] as? String ?: "", AstroResult(lon, retro), id)
    }.getOrNull()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        AppLang = initialLang(this)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { AppRoot() }
    }
}

enum class Screen { HOME, SEARCH, EDIT, MATCHES, MATCH, LIKED, CHAT, CHATS }

// Сколько уведомлений: pairs (симпатии и новые пары), chats (непрочитанные чаты)
class Badges(val pairs: Int, val chats: Int) { val total get() = pairs + chats }
val LocalBadge = compositionLocalOf { Badges(0, 0) }

// Красный круг с цифрой строго по центру (пустой текст даёт просто точку)
@Composable
fun RedDot(count: String, pulse: Boolean = false) {
    val scale = if (pulse) rememberInfiniteTransition(label = "dot")
        .animateFloat(1f, 1.18f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s").value else 1f
    Box(Modifier.size(20.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(Color.Red, CircleShape),
        contentAlignment = Alignment.Center) {
        Text(count, color = Color.White, fontSize = 11.sp, lineHeight = 11.sp, textAlign = TextAlign.Center)
    }
}

// Три экрана: «Моя карта» (вход), «Поиск» и «Изменить данные»
@Composable
fun AppShell(me: Map<String, Any>) {
    var screen by remember { mutableStateOf(Screen.HOME) }
    val uid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val chartResult = remember(me) { runCatching { personFrom(me) } }
    val myself = chartResult.getOrNull()
    val problem = chartResult.exceptionOrNull()?.let { "${it::class.java.simpleName}: ${it.message}" }
    val links = (me["links"] as? List<*>)?.map { it.toString() } ?: emptyList()
    var current by remember { mutableStateOf<Person?>(null) }
    var banner by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var celebrate by remember { mutableStateOf(false) }   // играть ли праздник на экране пары
    var chatBack by remember { mutableStateOf(Screen.MATCH) }  // куда вернуться из чата
    val prefs = LocalContext.current.getSharedPreferences("astradate", Context.MODE_PRIVATE)
    var seenAt by remember { mutableLongStateOf(prefs.getLong("seenMatches_$uid", 0L)) }
    var chatSeen by remember {
        mutableStateOf(prefs.all.filter { it.key.startsWith("chat_${uid}_") }.entries
            .associate { it.key.removePrefix("chat_${uid}_") to ((it.value as? Long) ?: 0L) })
    }
    val inbox = rememberInbox(uid, seenAt, chatSeen, if (screen == Screen.CHAT) current?.uid else null) { banner = it }
    LaunchedEffect(banner) { if (banner != null) { delay(5000); banner = null } }
    BackHandler(enabled = screen != Screen.HOME) {
        screen = if (screen == Screen.CHAT) chatBack else Screen.HOME
    }

    CompositionLocalProvider(
        LocalBadge provides Badges(inbox.pendingLikes.size + inbox.newMatches, inbox.unreadChats),
        LocalMenu provides MenuState(menuOpen) { menuOpen = !menuOpen },
        LocalUi provides rememberUi()
    ) {
        Box(Modifier.fillMaxSize()) {
            when (screen) {
                Screen.HOME -> HomeScreen(myself, links, problem) { screen = it }
                Screen.SEARCH -> SearchScreen(myself, { screen = it }) { current = it; celebrate = true; screen = Screen.MATCH }
                Screen.EDIT -> ProfileScreen(uid, me) { screen = Screen.HOME }
                Screen.MATCHES -> MatchesScreen(inbox.pendingLikes, inbox.sentLikes, inbox.blockedByMe, { screen = it },
                    { current = it; celebrate = false; screen = Screen.MATCH }, { current = it; screen = Screen.LIKED }) {
                    seenAt = System.currentTimeMillis()
                    prefs.edit().putLong("seenMatches_$uid", seenAt).apply()
                }
                Screen.CHATS -> ChatsScreen(inbox.unreadPids, { screen = it }) {
                    current = it; chatBack = Screen.CHATS; screen = Screen.CHAT
                }
                Screen.MATCH -> {
                    val c = current
                    if (c != null) MatchScreen(c, myself, celebrate) { if (it == Screen.CHAT) chatBack = Screen.MATCH; screen = it }
                    else HomeScreen(myself, links, problem) { screen = it }
                }
                Screen.CHAT -> {
                    val c = current
                    if (c != null) ChatScreen(c, chatBack, { screen = it }) { pid, latest ->
                        val now = maxOf(System.currentTimeMillis(), latest)
                        prefs.edit().putLong("chat_${uid}_$pid", now).apply()
                        chatSeen = chatSeen + (pid to now)
                    } else HomeScreen(myself, links, problem) { screen = it }
                }
                Screen.LIKED -> {
                    val c = current
                    if (c != null) LikedScreen(c, myself, { screen = it }) { current = it; celebrate = true; screen = Screen.MATCH }
                    else HomeScreen(myself, links, problem) { screen = it }
                }
            }
            SideMenu(menuOpen, screen, { target -> menuOpen = false; screen = target }, { menuOpen = false },
                { menuOpen = false; signOut() }, { menuOpen = false; deleteDialog = true })
            if (deleteDialog) DeleteAccountDialog { deleteDialog = false }
            banner?.let { text ->
                Box(Modifier.fillMaxWidth().safeDrawingPadding().padding(12.dp)) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Gold)
                        .clickable { banner = null; screen = Screen.MATCHES }.padding(16.dp)) {
                        Text(text, color = Night, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

fun normalizeLink(l: String): String = when {
    l.startsWith("@") -> "https://t.me/" + l.drop(1)
    l.startsWith("http://") || l.startsWith("https://") -> l
    else -> "https://$l"
}

@Composable
fun HomeScreen(me: Person?, links: List<String>, problem: String?, go: (Screen) -> Unit) {
    var zoomed by remember { mutableStateOf(false) }
    val side = LocalUi.current.chartSide(if (links.isNotEmpty()) 650.dp else 550.dp, 200.dp)
    Box(Modifier.fillMaxSize()) {
        Shell(go) {
            val name = me?.name?.ifBlank { null } ?: userName()
            Text(tr("Намасте, %s", name), color = Cream, fontSize = 20.sp)
            if (me == null) {
                Text(tr("Не получилось посчитать карту. Проверьте данные рождения."), color = Cream,
                    textAlign = TextAlign.Center)
                if (problem != null) Text(problem, color = Cream.copy(alpha = 0.5f), fontSize = 11.sp, textAlign = TextAlign.Center)
            } else {
                FlipArchCard(
                    minHeight = side + 100.dp,
                    front = { flip ->
                        ChartView(me.chart, Modifier.size(side).clickable { zoomed = true })
                        Text(tr("Нажмите на карту, чтобы увеличить"), color = Cream.copy(alpha = 0.7f), fontSize = 12.sp)
                        Column(   // весь текст нажимается: карточка переворачивается
                            Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(me.chart.nakshatraName, color = Cream, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text(tr("Нажмите, чтобы повернуть"), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
                        }
                    },
                    back = { flip -> NakshatraBack(me.chart, null, flip) })
                MoonTodayCard(me)
            }
            if (links.isNotEmpty()) {
                Text(tr("Мои ссылки (их увидят только пары)"), color = Cream, fontSize = 12.sp)
                LinkIcons(links)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GoldButton(tr("Найти пару"), Modifier.weight(1f), 16.sp) { go(Screen.SEARCH) }
                OutlineButton(tr("Изменить данные"), Modifier.weight(1f), 16.sp) { go(Screen.EDIT) }
            }
        }
        if (zoomed && me != null) ZoomOverlay(me.chart) { zoomed = false }
    }
}

@Composable
fun SearchScreen(myself: Person?, go: (Screen) -> Unit, onMatch: (Person) -> Unit) {
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid }
    var others by remember { mutableStateOf<List<Person>?>(null) }
    var pairs by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { loadPairsCount { pairs = it } }
    var hidden by remember { mutableStateOf<Set<String>>(emptySet()) }
    var seen by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Загружаем порцию анкет, не повторяя уже показанных. Когда все просмотрены, круг начинается заново.
    fun reload(hiddenIds: Set<String>) {
        others = null
        loadProfilesPage { page ->
            val base = page.filter { it.uid != myUid && it.uid !in hiddenIds }
            var fresh = base.filter { it.uid !in seen }
            if (fresh.isEmpty()) { seen = emptySet(); fresh = base }
            seen = seen + fresh.map { it.uid }
            others = fresh
        }
    }
    LaunchedEffect(Unit) { loadHiddenIds(myUid ?: "") { hidden = it; reload(it) } }
    val everyone = remember(others) { others ?: emptyList() }
    var order by remember(everyone) { mutableStateOf(everyone.shuffled()) }  // случайный порядок
    var index by remember(everyone) { mutableIntStateOf(0) }                 // без повторов за круг
    var zoomed by remember { mutableStateOf(false) }
    val person = order.getOrNull(index)
    val swipe = rememberSwipeController()
    val ui = LocalUi.current
    val side = ui.chartSide(440.dp)
    fun like(p: Person) {
        if (myUid != null && p.uid.isNotEmpty()) likePerson(myUid, p) { onMatch(p) }
        hidden = hidden + p.uid
        index++
    }

    Box(Modifier.fillMaxSize()) {
        Shell(go) {
            Counter(target = pairs, compact = ui.compact)
            Text(tr("пар нашли взаимную симпатию"), color = Cream, fontSize = 13.sp)
            if (person == null) {
                if (others == null) MoonLoader() else Text(
                    when {
                        others == null -> tr("Загрузка…")
                        everyone.isEmpty() -> tr("Пока никого нет. Пригласите друзей!")
                        else -> tr("Вы посмотрели всех")
                    }, color = Cream, fontSize = 22.sp, textAlign = TextAlign.Center)
                if (others != null) GoldButton(tr("Смотреть заново"), Modifier.fillMaxWidth()) { reload(hidden) }
            } else {
                val next = order.getOrNull(index + 1)
                val compat = myself?.let { compatibility(it.chart.nakshatraIndex, person.chart.nakshatraIndex) }
                Box(Modifier.fillMaxWidth()) {
                    if (next != null) Box(   // следующая карточка выглядывает из-под текущей
                        Modifier.matchParentSize()
                            .graphicsLayer { scaleX = 0.93f; scaleY = 0.97f; translationY = 14.dp.toPx() }
                            .clip(ArchShape).background(Card.copy(alpha = 0.6f))
                            .border(1.dp, Gold.copy(alpha = 0.35f), ArchShape))
                    SwipeCard(key = index, controller = swipe, onLike = { like(person) }, onSkip = { index++ }) {
                        FlipArchCard(
                            minHeight = side + 115.dp,
                            front = { flip ->
                                ChartView(person.chart, Modifier.size(side).clickable { zoomed = true }, overlay = myself?.chart)
                                if (myself != null) OverlayLegend()
                                Column(   // весь текст нажимается: карточка переворачивается
                                    Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(person.name, color = Cream, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                    Text("${tr(person.gender)} · ${person.chart.nakshatraName}", color = Cream, fontSize = 18.sp)
                                    if (compat != null) Text(tr("Совместимость %d%%", compat), color = Gold, fontSize = 17.sp)
                                    Text(tr("Нажмите, чтобы повернуть"), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
                                }
                            },
                            back = { flip -> NakshatraBack(person.chart, compat, flip) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlineButton(tr("Дальше"), Modifier.weight(1f)) { swipe.swipe(false) }
                    GoldButton(tr("Симпатия"), Modifier.weight(1f)) { swipe.swipe(true) }
                }
                ReportLink(person) { hidden = hidden + person.uid; index++ }
            }
        }
        if (zoomed && person != null) ZoomOverlay(person.chart, myself?.chart) { zoomed = false }
    }
}

// Общий фон с мандалами, шапка с меню и подпись внизу
// Подпись внизу каждой страницы (прячется, когда открыта клавиатура)
@Composable
fun Footer() {
    if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) return
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("SHOSTKABRO", color = Gold, fontSize = 22.sp, fontFamily = FontFamily(Font(R.font.shostkabro)))
    }
}

// Общий фон с мандалами, шапка с меню и подпись, прижатая к низу
@Composable
fun Shell(go: (Screen) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize().background(Night)) {
        StarField({ scrollState.value }, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            mandala(Offset(size.width, 90.dp.toPx()))
            mandala(Offset(0f, size.height - 60.dp.toPx()))
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) { Header(go) }   // закреплена сверху
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState)
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (LocalUi.current.compact) 8.dp else 14.dp)
            ) {
                content()
            }
            Footer()
        }
    }
}

@Composable
fun Header(go: (Screen) -> Unit) {
    val badges = LocalBadge.current
    val menu = LocalMenu.current
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box {
            TextButton(onClick = menu.toggle) { BurgerIcon(menu.open) }
            if (badges.total > 0 && !menu.open) Box(Modifier.align(Alignment.TopEnd)) {
                RedDot("${badges.total}", pulse = true)
            }
        }
        Text("AstraDate", color = Gold, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        TextButton(onClick = { setLang(ctx, nextLang(AppLang)) }) {
            Text(AppLang.uppercase(), color = Gold, fontSize = 16.sp)
        }
    }
}

@Composable
fun ArchCard(minHeight: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val arch = RoundedCornerShape(150.dp, 150.dp, 28.dp, 28.dp)
    val top = if (LocalUi.current.compact) 36.dp else 48.dp
    Column(
        Modifier.fillMaxWidth().heightIn(min = minHeight).clip(arch).background(Card).border(1.dp, Gold, arch)
            .padding(start = 18.dp, end = 18.dp, top = top, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        content = content
    )
}

@Composable
fun ZoomOverlay(chart: AstroResult, overlay: AstroResult? = null, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.96f * a.value)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center) {
        Column(
            Modifier.graphicsLayer { alpha = a.value; scaleX = 0.85f + 0.15f * a.value; scaleY = 0.85f + 0.15f * a.value },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ChartView(chart, Modifier.fillMaxWidth().aspectRatio(1f), overlay = overlay)
            if (overlay != null) OverlayLegend()
            Spacer(Modifier.height(14.dp))
            Text(chart.nakshatraName, color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                DescriptionBlock(chart.nakshatraIndex, 14.sp, Cream.copy(alpha = 0.8f))
            }
        }
    }
}

// Счётчик перелистывается от 0 до числа взаимных пар
@Composable
fun Counter(target: Int, compact: Boolean = false) {
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), tween(2500)) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        value.value.toInt().toString().padStart(4, '0').forEach { digit ->
            Box(
                Modifier.size(if (compact) 34.dp else 42.dp, if (compact) 44.dp else 54.dp).clip(RoundedCornerShape(14.dp)).background(Gold),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = digit,
                    transitionSpec = { slideInVertically { it } togetherWith slideOutVertically { -it } },
                    label = "digit"
                ) { Text(it.toString(), color = Night, fontSize = if (compact) 26.sp else 34.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

fun DrawScope.mandala(center: Offset) {
    val color = Gold.copy(alpha = 0.16f)
    val line = Stroke(1.dp.toPx())
    listOf(55, 64, 158, 170).forEach { drawCircle(color, it.dp.toPx(), center, style = line) }
    val w = 36.dp.toPx()
    val h = 96.dp.toPx()
    repeat(16) { i ->
        rotate(i * 22.5f, center) {
            drawOval(color, Offset(center.x - w / 2, center.y - 153.dp.toPx()), Size(w, h), style = line)
        }
    }
}