package com.astradate.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

// Страница входа: сверху Google, ниже вход по почте, регистрация и «забыли пароль» рядом с почтой
@Composable
fun LoginPage() {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var screen by remember { mutableStateOf("login") }   // login, register, reset
    val auth = remember { FirebaseAuth.getInstance() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val webClientId = stringResource(R.string.default_web_client_id)

    if (screen == "register") {
        ProfileScreen(uid = "", newAccount = true, emailInit = email, onBack = { screen = "login" })
        return
    }
    if (screen == "reset") {
        ResetPasswordPage(email, { email = it }) { screen = "login" }
        return
    }

    fun googleSignIn() {
        focus.clearFocus()
        error = ""
        scope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(webClientId).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(context).getCredential(context, request).credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .addOnFailureListener { error = authError(it) }
                } else error = tr("Google вернул неизвестный ответ")
            } catch (e: Exception) {
                error = tr("Вход через Google не получился: %s", e.localizedMessage ?: "")
            }
        }
    }

    fun emailSignIn() {
        focus.clearFocus()     // убираем курсор и клавиатуру, чтобы они не перехватывали нажатия
        if (email.isBlank() || password.length < 6) {
            error = tr("Введите почту и пароль не короче 6 знаков")
            return
        }
        error = ""
        auth.signInWithEmailAndPassword(email.trim(), password).addOnFailureListener { error = authError(it) }
    }

    val ui = LocalUi.current
    // Всё помещается на высоком экране без прокрутки. При ошибке, клавиатуре или низком экране страница прокручивается.
    Page(showTitle = false, scroll = ui.avail < 760.dp || error.isNotEmpty()) {
        TextButton(
            onClick = { setLang(context, nextLang(AppLang)) },
            modifier = Modifier.align(Alignment.End).padding(top = 10.dp)
        ) {
            Text(AppLang.uppercase(), color = Gold, fontSize = 16.sp)
        }
        AstraLogo(iconSize = (ui.avail - 650.dp).coerceIn(56.dp, 170.dp))   // логотип занимает то, что осталось
        if (ui.avail > 700.dp) Text(tr("Найдите свою космическую пару по лунным накшатрам"), color = Cream, fontSize = 15.sp,
            textAlign = TextAlign.Center)

        // 1. Google
        OutlinedButton(
            onClick = { googleSignIn() }, shape = RoundedCornerShape(16.dp),
            border = BorderStroke(2.dp, Gold), modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text("G", color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(tr("Войти через Google"), color = Cream, fontSize = 18.sp)
        }

        // разделитель
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).height(1.dp).background(Gold.copy(alpha = 0.35f)))
            Text(tr("или"), color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
            Box(Modifier.weight(1f).height(1.dp).background(Gold.copy(alpha = 0.35f)))
        }

        // 2. Почта и пароль
        OutlinedTextField(
            value = email, onValueChange = { email = it }, label = { Text(tr("Почта")) },
            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text(tr("Пароль")) },
            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(if (showPassword) tr("Скрыть") else tr("Показать"), color = Gold, fontSize = 12.sp)
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { emailSignIn() }))
        if (error.isNotEmpty()) Text(error, color = Color(0xFFFF8A80), fontSize = 14.sp, textAlign = TextAlign.Center)
        GoldButton(tr("Войти"), Modifier.fillMaxWidth()) { emailSignIn() }

        // 3. Ссылки рядом с входом по почте
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { screen = "reset" }) { Text(tr("Забыли пароль?"), color = Gold, fontSize = 14.sp) }
            TextButton(onClick = { screen = "register" }) { Text(tr("Регистрация по почте"), color = Gold, fontSize = 14.sp) }
        }
    }
}