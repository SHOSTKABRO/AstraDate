package com.astradate.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch

private val db get() = FirebaseFirestore.getInstance()

private class Wipe { var failed = false }

// Удаляет все документы запроса порциями по 200. collect позволяет запомнить данные документов до удаления.
private fun deleteQuery(q: Query, w: Wipe, collect: (DocumentSnapshot) -> Unit = {}, done: () -> Unit) {
    q.limit(200).get().addOnCompleteListener { t ->
        val docs = if (t.isSuccessful) t.result.documents else emptyList()
        if (docs.isEmpty()) { done(); return@addOnCompleteListener }
        docs.forEach(collect)
        val batch = db.batch()
        docs.forEach { batch.delete(it.reference) }
        batch.commit().addOnCompleteListener {
            if (!it.isSuccessful) w.failed = true
            if (docs.size >= 200 && it.isSuccessful) deleteQuery(q, w, collect, done) else done()
        }
    }
}

// Стирает из базы всё, что связано с аккаунтом: пары с перепиской, симпатии, блокировки, анкету, ссылки.
// Жалобы (reports) недоступны приложению: они остаются у администратора.
fun deleteAccountData(uid: String, done: (Boolean) -> Unit) {
    val w = Wipe()
    val sentTo = mutableSetOf<String>()
    fun finish() = done(!w.failed)

    // 5. Когда анкеты уже нет, можно убрать чужие записи про вас
    fun afterProfileGone() {
        deleteQuery(db.collection("likes").whereEqualTo("to", uid), w) {
            deleteQuery(db.collection("blocks").whereEqualTo("to", uid), w) {
                if (sentTo.isEmpty()) finish() else {
                    val batch = db.batch()
                    sentTo.forEach { batch.delete(db.collection("declines").document("${it}_$uid")) }
                    batch.commit().addOnCompleteListener { if (!it.isSuccessful) w.failed = true; finish() }
                }
            }
        }
    }
    // 4. Анкета, ссылки и закрытые данные
    fun removeProfile() {
        val batch = db.batch()
        batch.delete(db.collection("profiles").document(uid))
        batch.delete(db.collection("contacts").document(uid))
        batch.delete(db.collection("users").document(uid))
        batch.commit().addOnCompleteListener {
            if (!it.isSuccessful) { w.failed = true; finish() } else afterProfileGone()
        }
    }
    // 2-3. Ваши симпатии, отклонения и блокировки
    fun myRecords() {
        deleteQuery(db.collection("likes").whereEqualTo("from", uid), w, { d -> d.getString("to")?.let { sentTo += it } }) {
            deleteQuery(db.collection("declines").whereEqualTo("from", uid), w) {
                deleteQuery(db.collection("blocks").whereEqualTo("from", uid), w) { removeProfile() }
            }
        }
    }
    // 1. Пары: сначала переписка, потом сама пара
    db.collection("matches").whereArrayContains("users", uid).get().addOnCompleteListener { mt ->
        val pids = if (mt.isSuccessful) mt.result.documents.map { it.id } else emptyList()
        fun next(i: Int) { if (i >= pids.size) myRecords() else deleteThread(pids[i]) { next(i + 1) } }
        next(0)
    }
}

// Окно «Удалить аккаунт»: подтверждение (для почты нужен пароль, для Google повторный вход), затем удаление
@Composable
fun DeleteAccountDialog(onClose: () -> Unit) {
    val auth = remember { FirebaseAuth.getInstance() }
    val isGoogle = remember { auth.currentUser?.providerData?.any { it.providerId == "google.com" } == true }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val webClientId = stringResource(R.string.default_web_client_id)

    fun wipeAndDelete(u: FirebaseUser) {
        Registering = true     // пока идёт удаление, пустую анкету не показываем
        deleteAccountData(u.uid) { ok ->
            if (!ok) {
                Registering = false; busy = false
                error = tr("Не всё удалось удалить, попробуйте ещё раз")
            } else {
                u.delete()
                    .addOnSuccessListener { Registering = false; onClose() }
                    .addOnFailureListener { Registering = false; busy = false; error = authError(it) }
            }
        }
    }

    fun start() {
        val u = auth.currentUser ?: return
        busy = true
        error = ""
        if (isGoogle) {
            scope.launch {
                try {
                    val option = GetSignInWithGoogleOption.Builder(webClientId).build()
                    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                    val cred = CredentialManager.create(context).getCredential(context, request).credential
                    if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                        u.reauthenticate(GoogleAuthProvider.getCredential(token, null))
                            .addOnSuccessListener { wipeAndDelete(u) }
                            .addOnFailureListener { busy = false; error = authError(it) }
                    } else { busy = false; error = tr("Google вернул неизвестный ответ") }
                } catch (e: Exception) {
                    busy = false
                    error = tr("Вход через Google не получился: %s", e.localizedMessage ?: "")
                }
            }
        } else {
            u.reauthenticate(EmailAuthProvider.getCredential(u.email ?: "", password))
                .addOnSuccessListener { wipeAndDelete(u) }
                .addOnFailureListener { busy = false; error = authError(it) }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(tr("Удалить аккаунт навсегда?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Все ваши данные будут удалены навсегда: анкета, симпатии, пары и сообщения. Это нельзя отменить."),
                    fontSize = 14.sp)
                if (!isGoogle) Field(tr("Пароль"), password, { password = it }, secret = true)
                else Text(tr("Для подтверждения нужно будет ещё раз выбрать ваш аккаунт Google."), fontSize = 13.sp)
                if (busy) MoonLoader(tr("Удаляем данные…"), 56.dp)
                if (error.isNotEmpty()) Text(error, color = Color(0xFFFF8A80), fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { start() }, enabled = !busy && (isGoogle || password.isNotEmpty())) {
                Text(tr("Удалить навсегда"), color = Color(0xFFFF6B6B))
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(tr("Отмена")) } }
    )
}