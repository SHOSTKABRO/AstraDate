package com.astradate.app

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatMessage(val from: String, val text: String, val at: Long)

const val MESSAGE_TTL_MS = 3 * 24 * 3600 * 1000L   // сообщения живут 3 дня

// Чат пары. Сообщения живут неделю: старые скрываются и удаляются по одному.
@Composable
fun ChatScreen(person: Person, backTo: Screen, go: (Screen) -> Unit, onRead: (String, Long) -> Unit) {
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val pid = remember(person.uid) { pairId(myUid, person.uid) }
    val col = remember(pid) {
        FirebaseFirestore.getInstance().collection("matches").document(pid).collection("messages")
    }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val format = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }

    DisposableEffect(pid) {
        val cutoff = Timestamp(Date(System.currentTimeMillis() - MESSAGE_TTL_MS))
        val reg = col.whereGreaterThan("at", cutoff).orderBy("at").addSnapshotListener { snap, e ->
            if (e != null) error = tr("Ошибка чата: %s", e.localizedMessage ?: "")
            if (snap != null) messages = snap.documents.map {
                ChatMessage(
                    it.getString("from") ?: "", it.getString("text") ?: "",
                    it.getTimestamp("at", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                        ?: System.currentTimeMillis())
            }
        }
        // Просроченные сообщения физически удаляются из базы
        purgeExpired(pid)
        onDispose { reg.remove() }
    }
    LaunchedEffect(messages.size) {
        onRead(pid, messages.maxOfOrNull { it.at } ?: 0L)
        if (messages.isNotEmpty()) listState.scrollToItem(messages.size - 1)
    }

    fun send() {
        val t = text.trim()
        if (t.isEmpty()) return
        text = ""
        col.add(mapOf(
            "from" to myUid, "text" to t, "at" to FieldValue.serverTimestamp(),
            "expireAt" to Timestamp(Date(System.currentTimeMillis() + MESSAGE_TTL_MS))))
            .addOnFailureListener { error = tr("Не отправилось: %s", it.localizedMessage ?: "") }
    }

    Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding().imePadding().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackArrow { go(backTo) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(person.name, color = Cream, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(tr("Сообщения исчезают через 3 дня"), color = Cream, fontSize = 12.sp)
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(messages) { m ->
                val mine = m.from == myUid
                Box(Modifier.fillMaxWidth(),
                    contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp))
                        .background(if (mine) Gold else Card).padding(10.dp)) {
                        Text(m.text, color = if (mine) Night else Cream, fontSize = 16.sp)
                        Text(format.format(Date(m.at)), color = if (mine) Night else Cream, fontSize = 10.sp)
                    }
                }
            }
        }
        if (error.isNotEmpty()) Text(error, color = Color.Red, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(1000) },
                placeholder = { Text(tr("Сообщение")) }, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f))
            Button(
                onClick = { send() }, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Night),
                modifier = Modifier.height(56.dp)
            ) { Text("➤", fontSize = 20.sp) }
        }
        Spacer(Modifier.height(6.dp))
        Footer()
    }
}

// Крупная золотая кнопка «назад» со стрелкой
@Composable
private fun BackArrow(onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(Gold).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(24.dp)) {
            val w = 3.dp.toPx()
            val mid = size.height / 2
            drawLine(Night, Offset(size.width * 0.9f, mid), Offset(size.width * 0.1f, mid), w, StrokeCap.Round)
            drawLine(Night, Offset(size.width * 0.1f, mid), Offset(size.width * 0.45f, size.height * 0.15f), w, StrokeCap.Round)
            drawLine(Night, Offset(size.width * 0.1f, mid), Offset(size.width * 0.45f, size.height * 0.85f), w, StrokeCap.Round)
        }
    }
}

// Удаляет из базы просроченные сообщения пары (порциями по 100, пока они есть).
// Запас в минуту нужен на случай, если часы телефона спешат: правила базы сверяются по времени сервера.
fun purgeExpired(pid: String) {
    val db = FirebaseFirestore.getInstance()
    val col = db.collection("matches").document(pid).collection("messages")
    val cutoff = Timestamp(Date(System.currentTimeMillis() - MESSAGE_TTL_MS - 60_000L))
    col.whereLessThan("at", cutoff).limit(100).get().addOnSuccessListener { snap ->
        if (snap.isEmpty) return@addOnSuccessListener
        val batch = db.batch()
        snap.documents.forEach { batch.delete(it.reference) }
        batch.commit().addOnSuccessListener { if (snap.size() >= 100) purgeExpired(pid) }
    }
}