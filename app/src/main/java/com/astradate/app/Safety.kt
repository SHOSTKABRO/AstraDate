package com.astradate.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth

private val REASONS = listOf(
    "Спам или реклама", "Оскорбления или угрозы", "Чужие данные или фейк",
    "Неприемлемое содержание", "Другое", "Просто заблокировать")

// Мелкая кнопка под карточкой: жалоба (по желанию) и блокировка. Жалобы читает администратор в консоли Firebase.
@Composable
fun ReportLink(person: Person, onDone: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val myUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    TextButton(onClick = { open = true }) {
        Text(tr("Пожаловаться и заблокировать"), color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(tr("Что случилось?")) },
        text = {
            Column {
                Text(tr("Человек пропадёт у вас, а переписка закроется. Жалобу увидит администратор."), fontSize = 13.sp)
                REASONS.forEach { r ->
                    TextButton(
                        onClick = {
                            open = false
                            blockPerson(myUid, person.uid, if (r == "Просто заблокировать") null else r)
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(tr(r), color = Cream, fontSize = 16.sp) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { open = false }) { Text(tr("Отмена")) } }
    )
}