package com.astradate.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

private val db get() = FirebaseFirestore.getInstance()

fun pairId(a: String, b: String) = if (a < b) "${a}_$b" else "${b}_$a"

// Ставит симпатию. Если человек уже ставил её вам, создаёт пару и вызывает onMatch.
fun likePerson(myUid: String, other: Person, onMatch: () -> Unit) {
    db.collection("likes").document("${myUid}_${other.uid}")
        .set(mapOf("from" to myUid, "to" to other.uid, "at" to FieldValue.serverTimestamp()))
        .addOnSuccessListener {
            db.collection("likes").document("${other.uid}_$myUid").get().addOnSuccessListener { back ->
                if (!back.exists()) return@addOnSuccessListener
                val batch = db.batch()
                batch.set(db.collection("matches").document(pairId(myUid, other.uid)),
                    mapOf("users" to listOf(myUid, other.uid).sorted(), "at" to FieldValue.serverTimestamp()))
                batch.set(db.collection("stats").document("global"),
                    mapOf("pairs" to FieldValue.increment(1)), SetOptions.merge())
                batch.commit().addOnSuccessListener { onMatch() }
            }
        }
}

// Те, кого не показываем в поиске: кому вы поставили симпатию, кого заблокировали
// или кто заблокировал вас
fun loadHiddenIds(myUid: String, done: (Set<String>) -> Unit) {
    val ids = mutableSetOf<String>()
    db.collection("likes").whereEqualTo("from", myUid).get().addOnCompleteListener { l ->
        if (l.isSuccessful) ids += l.result.documents.mapNotNull { it.getString("to") }
        db.collection("blocks").whereEqualTo("from", myUid).get().addOnCompleteListener { b1 ->
            if (b1.isSuccessful) ids += b1.result.documents.mapNotNull { it.getString("to") }
            db.collection("blocks").whereEqualTo("to", myUid).get().addOnCompleteListener { b2 ->
                if (b2.isSuccessful) ids += b2.result.documents.mapNotNull { it.getString("from") }
                done(ids)
            }
        }
    }
}

// Порция анкет со случайного места списка (до 30 штук), чтобы не читать всю базу
fun loadProfilesPage(done: (List<Person>) -> Unit) {
    val col = db.collection("profiles")
    val start = col.document().id
    fun finish(docs: List<com.google.firebase.firestore.DocumentSnapshot>) =
        done(docs.mapNotNull { profileToPerson(it.id, it.data) })
    col.whereGreaterThanOrEqualTo(FieldPath.documentId(), start).limit(30).get()
        .addOnSuccessListener { a ->
            if (a.size() >= 30) finish(a.documents)
            else col.whereLessThan(FieldPath.documentId(), start).limit((30 - a.size()).toLong()).get()
                .addOnSuccessListener { b -> finish(a.documents + b.documents) }
                .addOnFailureListener { finish(a.documents) }
        }
        .addOnFailureListener { done(emptyList()) }
}

// Заблокировать человека: убираем симпатию и пару с перепиской (если была), по желанию отправляем жалобу
fun blockPerson(myUid: String, otherUid: String, reason: String?) {
    if (otherUid.isEmpty()) return
    if (reason != null) db.collection("reports").add(mapOf(
        "from" to myUid, "about" to otherUid, "reason" to reason, "at" to FieldValue.serverTimestamp()))
    val batch = db.batch()
    batch.set(db.collection("blocks").document("${myUid}_$otherUid"),
        mapOf("from" to myUid, "to" to otherUid, "at" to FieldValue.serverTimestamp()))
    batch.delete(db.collection("likes").document("${myUid}_$otherUid"))
    batch.commit().addOnCompleteListener { deleteThread(pairId(myUid, otherUid)) {} }
}

// Отменить свою симпатию (пока она не стала парой)
fun cancelLike(myUid: String, otherUid: String, done: () -> Unit) {
    db.collection("likes").document("${myUid}_$otherUid").delete().addOnSuccessListener { done() }
}

// Удаляет пару целиком: сначала всю переписку, потом саму пару, счётчик пар уменьшается на единицу
fun deleteThread(pid: String, done: () -> Unit) {
    val matchRef = db.collection("matches").document(pid)
    matchRef.get().addOnCompleteListener { m ->
        if (!m.isSuccessful || !m.result.exists()) { done(); return@addOnCompleteListener }
        matchRef.update("closed", true).addOnCompleteListener {      // пометка «закрыта» разрешает удалить все сообщения
            purgeAll(matchRef.collection("messages")) {
                val batch = db.batch()
                batch.delete(matchRef)
                batch.set(db.collection("stats").document("global"),
                    mapOf("pairs" to FieldValue.increment(-1)), SetOptions.merge())
                batch.commit().addOnCompleteListener { done() }
            }
        }
    }
}

fun purgeAll(col: CollectionReference, done: () -> Unit) {
    col.limit(200).get().addOnCompleteListener { t ->
        val docs = if (t.isSuccessful) t.result.documents else emptyList()
        if (docs.isEmpty()) { done(); return@addOnCompleteListener }
        val batch = db.batch()
        docs.forEach { batch.delete(it.reference) }
        batch.commit().addOnCompleteListener { if (docs.size >= 200 && it.isSuccessful) purgeAll(col, done) else done() }
    }
}

// Разорвать пару: убираем пару вместе с перепиской и вашу симпатию
fun cancelPair(myUid: String, otherUid: String, done: () -> Unit) {
    deleteThread(pairId(myUid, otherUid)) {
        db.collection("likes").document("${myUid}_$otherUid").delete().addOnCompleteListener { done() }
    }
}

fun unblockPerson(myUid: String, otherUid: String) {
    db.collection("blocks").document("${myUid}_$otherUid").delete()
}

// Отклонить чужую симпатию: человек пропадает из ваших уведомлений, но остаётся в поиске
fun declineLike(myUid: String, otherUid: String, done: () -> Unit) {
    db.collection("declines").document("${myUid}_$otherUid")
        .set(mapOf("from" to myUid, "to" to otherUid, "at" to FieldValue.serverTimestamp()))
        .addOnSuccessListener { done() }
}

fun loadPairsCount(done: (Int) -> Unit) {
    db.collection("stats").document("global").get()
        .addOnSuccessListener { done((it.getLong("pairs") ?: 0L).toInt()) }
        .addOnFailureListener { done(0) }
}

fun loadLinks(uid: String, done: (List<String>) -> Unit) {
    db.collection("contacts").document(uid).get()
        .addOnSuccessListener { d -> done((d.get("links") as? List<*>)?.map { it.toString() } ?: emptyList()) }
        .addOnFailureListener { done(emptyList()) }
}

fun loadMatches(myUid: String, done: (List<Person>) -> Unit) {
    db.collection("matches").whereArrayContains("users", myUid).get().addOnSuccessListener { snap ->
        val ids = snap.documents.flatMap { (it.get("users") as? List<*>) ?: emptyList<Any>() }
            .map { it.toString() }.filter { it != myUid }.distinct().take(30)
        if (ids.isEmpty()) { done(emptyList()); return@addOnSuccessListener }
        db.collection("profiles").whereIn(FieldPath.documentId(), ids).get()
            .addOnSuccessListener { ps -> done(ps.documents.mapNotNull { profileToPerson(it.id, it.data) }) }
            .addOnFailureListener { done(emptyList()) }
    }.addOnFailureListener { done(emptyList()) }
}

@Composable
fun MatchScreen(person: Person, myself: Person?, celebrate: Boolean, go: (Screen) -> Unit) {
    var links by remember { mutableStateOf<List<String>?>(null) }
    var zoomed by remember { mutableStateOf(false) }
    val side = LocalUi.current.chartSide(560.dp, 220.dp)
    LaunchedEffect(person.uid) { loadLinks(person.uid) { links = it } }
    var playing by remember(celebrate) { mutableStateOf(celebrate) }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val pop by animateFloatAsState(if (started) 1f else 0.5f, spring(dampingRatio = 0.4f, stiffness = 180f), label = "pop")
    Box(Modifier.fillMaxSize()) {
        Shell(go) {
            Text(tr("Взаимная симпатия!"), color = Color(0xFFFF7F3A), fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop })
            Text(tr("Теперь вам открыты ссылки и переписка"), color = Cream, fontSize = 16.sp,
                textAlign = TextAlign.Center)
            FlipArchCard(
                minHeight = side + 110.dp,
                front = { flip ->
                    ChartView(person.chart, Modifier.size(side).clickable { zoomed = true }, overlay = myself?.chart)
                    if (myself != null) OverlayLegend()
                    Column(
                        Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(person.name, color = Cream, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("${tr(person.gender)} · ${person.chart.nakshatraName}", color = Cream, fontSize = 18.sp)
                        Text(tr("Нажмите, чтобы повернуть"), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                },
                back = { flip ->
                    NakshatraBack(person.chart,
                        myself?.let { compatibility(it.chart.nakshatraIndex, person.chart.nakshatraIndex) }, flip)
                })
            val uri = LocalUriHandler.current
            val l = links
            if (l == null) MoonLoader(tr("Загружаем ссылки…"), 64.dp)
            else if (l.isEmpty()) Text(tr("Ссылок нет"), color = Cream, fontSize = 14.sp)
            else LinkIcons(l)
            GoldButton(tr("Написать сообщение"), Modifier.fillMaxWidth()) { go(Screen.CHAT) }
            OutlineButton(tr("Смотреть дальше"), Modifier.fillMaxWidth()) { go(Screen.SEARCH) }
            ReportLink(person) { go(Screen.MATCHES) }
        }
        if (playing) MatchCelebration { playing = false }
        if (zoomed) ZoomOverlay(person.chart, myself?.chart) { zoomed = false }
    }
}

// Список чатов: у кого есть непрочитанные сообщения, рядом красный круг
@Composable
fun ChatsScreen(unread: Set<String>, go: (Screen) -> Unit, onOpenChat: (Person) -> Unit) {
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var list by remember { mutableStateOf<List<Person>?>(null) }
    LaunchedEffect(Unit) { loadMatches(myUid) { list = it } }
    Shell(go) {
        Text(tr("Сообщения"), color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        val l = list
        if (l == null) MoonLoader()
        else if (l.isEmpty()) Text(tr("Писать можно, когда есть взаимная симпатия"), color = Cream, textAlign = TextAlign.Center)
        else l.forEach { p ->
            OutlinedButton(
                onClick = { onOpenChat(p) }, shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Gold), modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("${p.name} · ${p.chart.nakshatraName}", color = Cream, fontSize = 17.sp,
                    modifier = Modifier.weight(1f))
                if (pairId(myUid, p.uid) in unread) RedDot("")
            }
        }
    }
}

@Composable
private fun PersonRow(p: Person, color: Color, onOpen: (() -> Unit)?, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { onOpen?.invoke() }, enabled = onOpen != null, shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, color), modifier = Modifier.weight(1f).height(56.dp)
        ) { Text("${p.name} · ${p.chart.nakshatraName}", color = Cream, fontSize = 17.sp) }
        OutlinedButton(
            onClick = onCancel, shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(0.dp),
            border = BorderStroke(1.dp, Color.Red), modifier = Modifier.size(56.dp)
        ) { Text("✕", color = Color.Red, fontSize = 20.sp) }
    }
}

@Composable
fun MatchesScreen(
    pending: List<String>, sent: List<String>, blocked: List<String>, go: (Screen) -> Unit,
    onOpen: (Person) -> Unit, onOpenLiked: (Person) -> Unit, onSeen: () -> Unit
) {
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var list by remember { mutableStateOf<List<Person>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var profiles by remember { mutableStateOf<Map<String, Person>>(emptyMap()) }
    var confirm by remember { mutableStateOf<Pair<String, Person>?>(null) }  // pair, sent или decline
    LaunchedEffect(reload) { loadMatches(myUid) { list = it }; onSeen() }
    LaunchedEffect(pending, sent, blocked) {
        val ids = (pending + sent + blocked).distinct().take(30)
        if (ids.isEmpty()) profiles = emptyMap()
        else db.collection("profiles").whereIn(FieldPath.documentId(), ids).get()
            .addOnSuccessListener { ps ->
                profiles = ps.documents.mapNotNull { profileToPerson(it.id, it.data) }.associateBy { it.uid }
            }
    }
    val orange = Color(0xFFFF7F3A)
    val likedMe = pending.mapNotNull { profiles[it] }
    val sentTo = sent.mapNotNull { profiles[it] }
    val blockedPeople = blocked.mapNotNull { profiles[it] }

    confirm?.let { (kind, p) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(when (kind) { "pair" -> tr("Разорвать пару?"); "sent" -> tr("Отменить симпатию?"); "unblock" -> tr("Убрать из чёрного списка?"); else -> tr("Отклонить симпатию?") }) },
            text = { Text(p.name) },
            confirmButton = {
                TextButton(onClick = {
                    when (kind) {
                        "pair" -> cancelPair(myUid, p.uid) { reload++ }
                        "sent" -> cancelLike(myUid, p.uid) { }
                        "unblock" -> unblockPerson(myUid, p.uid)
                        else -> declineLike(myUid, p.uid) { }
                    }
                    confirm = null
                }) { Text(tr("Да")) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("Нет")) } }
        )
    }

    Shell(go) {
        if (likedMe.isNotEmpty()) {
            Text(tr("Вам поставили симпатию"), color = orange, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            likedMe.forEach { p -> PersonRow(p, orange, { onOpenLiked(p) }) { confirm = "decline" to p } }
        }
        Text(tr("Ваши пары"), color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        val l = list
        if (l == null) MoonLoader()
        else if (l.isEmpty()) Text(tr("Пока нет взаимных симпатий"), color = Cream)
        else l.forEach { p -> PersonRow(p, Gold, { onOpen(p) }) { confirm = "pair" to p } }
        if (sentTo.isNotEmpty()) {
            Text(tr("Вы поставили симпатию"), color = Cream, fontSize = 18.sp)
            sentTo.forEach { p -> PersonRow(p, Cream, null) { confirm = "sent" to p } }
        }
        if (blockedPeople.isNotEmpty()) {
            Text(tr("Чёрный список"), color = Color(0xFFFF8A80), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            blockedPeople.forEach { p ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${p.name} · ${p.chart.nakshatraName}", color = Cream.copy(alpha = 0.8f), fontSize = 16.sp,
                        modifier = Modifier.weight(1f))
                    OutlineButton(tr("Вернуть"), Modifier.width(120.dp), 14.sp) { confirm = "unblock" to p }
                }
            }
        }
    }
}

// Карточка того, кто поставил вам симпатию: можно ответить тем же
@Composable
fun LikedScreen(person: Person, myself: Person?, go: (Screen) -> Unit, onMatch: (Person) -> Unit) {
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    var zoomed by remember { mutableStateOf(false) }
    val side = LocalUi.current.chartSide(560.dp, 220.dp)
    Box(Modifier.fillMaxSize()) {
        Shell(go) {
            Text(tr("Вам поставили симпатию"), color = Color(0xFFFF7F3A), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            FlipArchCard(
                minHeight = side + 110.dp,
                front = { flip ->
                    ChartView(person.chart, Modifier.size(side).clickable { zoomed = true }, overlay = myself?.chart)
                    if (myself != null) OverlayLegend()
                    Column(
                        Modifier.fillMaxWidth().clickable { flip() }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(person.name, color = Cream, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("${tr(person.gender)} · ${person.chart.nakshatraName}", color = Cream, fontSize = 18.sp)
                        Text(tr("Нажмите, чтобы повернуть"), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                },
                back = { flip ->
                    NakshatraBack(person.chart,
                        myself?.let { compatibility(it.chart.nakshatraIndex, person.chart.nakshatraIndex) }, flip)
                })
            GoldButton(tr("Симпатия в ответ"), Modifier.fillMaxWidth()) {
                likePerson(myUid, person) { onMatch(person) }
            }
            OutlineButton(tr("Назад"), Modifier.fillMaxWidth()) { go(Screen.MATCHES) }
            ReportLink(person) { go(Screen.MATCHES) }
        }
        if (zoomed) ZoomOverlay(person.chart, myself?.chart) { zoomed = false }
    }
}