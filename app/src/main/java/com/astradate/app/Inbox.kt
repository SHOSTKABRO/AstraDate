package com.astradate.app

import androidx.compose.runtime.*
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

// Что нового: кто поставил вам симпатию (а вы ещё нет), кому вы поставили, и новые пары
class Inbox(
    val pendingLikes: List<String>, val sentLikes: List<String>,
    val newMatches: Int, val unreadPids: Set<String>, val blockedByMe: List<String> = emptyList()
) {
    val unreadChats get() = unreadPids.size
}

// Следит за базой, пока приложение открыто. Новое событие вызывает onEvent(текст).
@Composable
fun rememberInbox(
    myUid: String, seenAt: Long, chatSeen: Map<String, Long>, openChatWith: String?,
    onEvent: (String) -> Unit
): Inbox {
    var incoming by remember { mutableStateOf(emptyMap<String, Long>()) }
    val openWith by rememberUpdatedState(openChatWith)
    var likedMe by remember { mutableStateOf(emptySet<String>()) }
    var iLiked by remember { mutableStateOf(emptySet<String>()) }
    var declined by remember { mutableStateOf(emptySet<String>()) }
    var partners by remember { mutableStateOf(emptySet<String>()) }
    var blocked by remember { mutableStateOf(emptySet<String>()) }
    var mineBlocked by remember { mutableStateOf(emptySet<String>()) }
    var matchTimes by remember { mutableStateOf(emptyList<Long>()) }
    val event by rememberUpdatedState(onEvent)

    DisposableEffect(myUid) {
        val db = FirebaseFirestore.getInstance()
        var ready1 = false
        var ready2 = false
        val r1 = db.collection("likes").whereEqualTo("to", myUid).addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            likedMe = snap.documents.mapNotNull { it.getString("from") }.toSet()
            if (snap.metadata.isFromCache) return@addSnapshotListener
            if (ready1 && snap.documentChanges.any { it.type == DocumentChange.Type.ADDED }) {
                event(tr("Вам поставили симпатию"))
            }
            ready1 = true
        }
        val r2 = db.collection("likes").whereEqualTo("from", myUid).addSnapshotListener { snap, _ ->
            if (snap != null) iLiked = snap.documents.mapNotNull { it.getString("to") }.toSet()
        }
        val r3 = db.collection("matches").whereArrayContains("users", myUid).addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            matchTimes = snap.documents.map { it.getTimestamp("at")?.toDate()?.time ?: System.currentTimeMillis() }
            partners = snap.documents.flatMap { (it.get("users") as? List<*>) ?: emptyList<Any>() }
                .map { it.toString() }.filter { it != myUid }.toSet()
            if (snap.metadata.isFromCache) return@addSnapshotListener
            if (ready2 && snap.documentChanges.any { it.type == DocumentChange.Type.ADDED }) {
                event(tr("Новая взаимная симпатия!"))
            }
            ready2 = true
        }
        val r4 = db.collection("declines").whereEqualTo("from", myUid).addSnapshotListener { snap, _ ->
            if (snap != null) declined = snap.documents.mapNotNull { it.getString("to") }.toSet()
        }
        var blockedByMe = emptySet<String>()
        var blockedMe = emptySet<String>()
        val r5 = db.collection("blocks").whereEqualTo("from", myUid).addSnapshotListener { snap, _ ->
            if (snap != null) { blockedByMe = snap.documents.mapNotNull { it.getString("to") }.toSet(); mineBlocked = blockedByMe; blocked = blockedByMe + blockedMe }
        }
        val r6 = db.collection("blocks").whereEqualTo("to", myUid).addSnapshotListener { snap, _ ->
            if (snap != null) { blockedMe = snap.documents.mapNotNull { it.getString("from") }.toSet(); blocked = blockedByMe + blockedMe }
        }
        onDispose { r1.remove(); r2.remove(); r3.remove(); r4.remove(); r5.remove(); r6.remove() }
    }
    // Следим за последним сообщением в каждой паре
    DisposableEffect(partners) {
        val db = FirebaseFirestore.getInstance()
        partners.forEach { purgeExpired(pairId(myUid, it)) }   // убираем просроченную переписку при каждом запуске
        val regs = partners.map { partner ->
            val pid = pairId(myUid, partner)
            var ready = false
            db.collection("matches").document(pid).collection("messages")
                .orderBy("at", Query.Direction.DESCENDING).limit(1)
                .addSnapshotListener { snap, _ ->
                    if (snap == null || snap.metadata.hasPendingWrites()) return@addSnapshotListener
                    val d = snap.documents.firstOrNull()
                    val fromOther = d != null && d.getString("from") != myUid
                    if (fromOther) incoming = incoming + (pid to (d!!.getTimestamp("at")?.toDate()?.time ?: 0L))
                    if (snap.metadata.isFromCache) return@addSnapshotListener
                    if (ready && fromOther && openWith != partner &&
                        snap.documentChanges.any { it.type == DocumentChange.Type.ADDED }) event(tr("Новое сообщение"))
                    ready = true
                }
        }
        onDispose { regs.forEach { it.remove() } }
    }
    return Inbox(
        (likedMe - iLiked - declined - blocked).toList(),
        (iLiked - partners - blocked).toList(),
        matchTimes.count { it > seenAt },
        incoming.filter { (pid, t) -> t > (chatSeen[pid] ?: 0L) }.keys,
        mineBlocked.toList())
}