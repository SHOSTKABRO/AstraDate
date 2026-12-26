package com.astradate.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

fun userName(): String = FirebaseAuth.getInstance().currentUser?.displayName ?: tr("друг")
// Пока создаётся аккаунт по почте, пустую анкету не показываем
var Registering by mutableStateOf(false)

fun signOut() = FirebaseAuth.getInstance().signOut()

// Понятное сообщение вместо длинного английского текста ошибки Firebase
fun authError(e: Exception): String {
    if (e is FirebaseNetworkException) return tr("Нет соединения с интернетом")
    return when ((e as? FirebaseAuthException)?.errorCode) {
        "ERROR_INVALID_EMAIL" -> tr("Некорректный адрес почты")
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" ->
            tr("Неверная почта или пароль. Если вы регистрировались через Google, нажмите «Войти через Google».")
        "ERROR_EMAIL_ALREADY_IN_USE" -> tr("Эта почта уже зарегистрирована. Нажмите «Войти» или «Забыли пароль?».")
        "ERROR_WEAK_PASSWORD" -> tr("Слишком простой пароль: нужно не меньше 6 знаков")
        "ERROR_TOO_MANY_REQUESTS" -> tr("Слишком много попыток. Подождите несколько минут.")
        "ERROR_OPERATION_NOT_ALLOWED" -> tr("Вход по почте выключен в настройках Firebase (Authentication → Sign-in method → Email/Password).")
        else -> tr("Не получилось: %s", e.localizedMessage ?: "")
    }
}

// Публичная анкета: только имя, пол, накшатра и карта. Дата рождения и ссылки остаются закрытыми.
fun publishProfile(uid: String, me: Map<String, Any>) {
    val p = runCatching { personFrom(me) }.getOrNull() ?: return
    FirebaseFirestore.getInstance().collection("profiles").document(uid).set(mapOf(
        "name" to p.name, "gender" to p.gender, "nakshatra" to p.chart.nakshatra,
        "chart" to p.chart.lon, "retro" to p.chart.retro.toList()))
    // Ссылки лежат отдельно: их читает только сам человек и его взаимные пары
    FirebaseFirestore.getInstance().collection("contacts").document(uid)
        .set(mapOf("links" to (me["links"] ?: emptyList<String>())))
}

// Решает, какой экран показать: вход, анкету или главный
@Composable
fun AppRoot() {
    var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        FirebaseAuth.getInstance().addAuthStateListener(listener)
        onDispose { FirebaseAuth.getInstance().removeAuthStateListener(listener) }
    }
    val colors = darkColorScheme(
        primary = Gold, background = Night, surface = Night,
        onSurface = Cream, onSurfaceVariant = Cream, outline = Gold
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalUi provides rememberUi()) {
            val uid = user?.uid
            if (uid == null) LoginPage() else key(uid) { SignedIn(uid) }
        }
    }
}

@Composable
fun SignedIn(uid: String) {
    var hasProfile by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<Map<String, Any>?>(null) }
    DisposableEffect(uid) {
        val registration = FirebaseFirestore.getInstance().collection("users").document(uid)
            .addSnapshotListener(MetadataChanges.INCLUDE) { doc, e ->
                if (e != null) error = tr("Ошибка базы: %s", e.localizedMessage ?: "")
                else if (doc != null && !doc.metadata.hasPendingWrites()) {
                    if (doc.exists()) { profile = doc.data; hasProfile = true }
                    else if (!doc.metadata.isFromCache) hasProfile = false
                }
            }
        onDispose { registration.remove() }
    }
    when {
        hasProfile == true -> {
            LaunchedEffect(uid) { profile?.let { publishProfile(uid, it) } }
            AppShell(profile ?: emptyMap())
        }
        hasProfile == false -> if (Registering) Page { MoonLoader(tr("Загрузка…")) } else ProfileScreen(uid)
        else -> Page {
            Text(error.ifEmpty { tr("Загрузка… Проверьте интернет.") })
            TextButton(onClick = { signOut() }) { Text(tr("Выйти")) }
        }
    }
}

// scroll = true: страница прокручивается. scroll = false: страница неподвижна и всё стоит по центру экрана
// (используйте только когда точно всё помещается).
@Composable
fun Page(showTitle: Boolean = true, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val compact = LocalUi.current.compact
    val gap = if (compact) 8.dp else 12.dp
    Column(Modifier.fillMaxSize().background(Night).safeDrawingPadding().imePadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 24.dp, vertical = if (compact) 12.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (scroll) Arrangement.spacedBy(gap) else Arrangement.spacedBy(gap, Alignment.CenterVertically)
        ) {
            CompositionLocalProvider(LocalContentColor provides Cream) {
                if (showTitle) Text("AstraDate", color = Gold, fontSize = 30.sp)
                content()
            }
        }
        Footer()
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit,
          lines: Int = 1, secret: Boolean = false) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = lines == 1, minLines = lines, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        visualTransformation =
            if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

// Отдельное окно восстановления пароля
@Composable
fun ResetPasswordPage(email: String, onEmail: (String) -> Unit, onBack: () -> Unit) {
    var status by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(false) }
    var cooldown by remember { mutableIntStateOf(0) }
    LaunchedEffect(cooldown) { if (cooldown > 0) { delay(1000); cooldown-- } }
    val center = androidx.compose.ui.text.style.TextAlign.Center

    Page {
        Text(tr("Восстановление пароля"), color = Gold, fontSize = 22.sp)
        Text(tr("Введите почту, с которой вы регистрировались. Мы отправим на неё ссылку для нового пароля."),
            fontSize = 14.sp, textAlign = center)
        Field(tr("Почта"), email, onEmail)
        if (status.isNotEmpty()) Text(status, textAlign = center,
            color = if (ok) androidx.compose.ui.graphics.Color(0xFF8FE08F) else androidx.compose.ui.graphics.Color(0xFFFF8A80))
        GoldButton(
            if (cooldown > 0) tr("Отправить повторно через %d с", cooldown) else tr("Отправить"),
            Modifier.fillMaxWidth()
        ) {
            val e = email.trim()
            if (cooldown > 0) return@GoldButton
            if (e.isEmpty()) { ok = false; status = tr("Введите почту"); return@GoldButton }
            ok = false
            status = tr("Отправляем…")
            FirebaseAuth.getInstance().sendPasswordResetEmail(e)
                .addOnSuccessListener {
                    ok = true
                    status = tr("Письмо отправлено на %s. Откройте ссылку в нём один раз и задайте новый пароль.", e)
                    cooldown = 60
                }
                .addOnFailureListener { ok = false; status = authError(it) }
        }
        TextButton(onClick = onBack) { Text(tr("Назад ко входу")) }
        Text(tr("Откройте только последнее письмо: каждая новая ссылка отменяет прежнюю, а работает она один раз. Если письма нет, загляните в «Спам». Если Gmail предлагает перевести письмо, откройте оригинал."),
            fontSize = 12.sp, textAlign = center)
    }
}

@Composable
fun ProfileScreen(
    uid: String, existing: Map<String, Any>? = null, newAccount: Boolean = false,
    emailInit: String = "", onBack: () -> Unit = {}, onDone: () -> Unit = {}
) {
    var name by rememberSaveable { mutableStateOf(existing?.get("name") as? String ?: FirebaseAuth.getInstance().currentUser?.displayName ?: "") }
    var gender by rememberSaveable { mutableStateOf(existing?.get("gender") as? String ?: "") }
    var date by rememberSaveable { mutableStateOf(existing?.get("birthDate") as? String ?: "") }
    var time by rememberSaveable { mutableStateOf(existing?.get("birthTime") as? String ?: "") }
    var place by rememberSaveable { mutableStateOf(existing?.get("birthPlace") as? String ?: "") }
    var country by rememberSaveable { mutableStateOf(existing?.get("birthCountry") as? String ?: "") }
    var lat by rememberSaveable { mutableStateOf((existing?.get("birthLat") as? Number)?.toDouble() ?: 0.0) }
    var lon by rememberSaveable { mutableStateOf((existing?.get("birthLon") as? Number)?.toDouble() ?: 0.0) }
    var zone by rememberSaveable { mutableStateOf(existing?.get("birthTimeZone") as? String ?: "") }
    var dialog by remember { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(emailInit) }
    var password by rememberSaveable { mutableStateOf("") }
    var password2 by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val cities by produceState(emptyList<City>(), country) {
        value = emptyList()
        if (country.isNotEmpty()) value = withContext(Dispatchers.IO) { loadCities(context, country) }
    }

    fun pickDate() {
        val max = LocalDate.now().minusYears(18)
        val start = runCatching { LocalDate.parse(date, DATE) }.getOrDefault(LocalDate.of(1995, 1, 1))
        DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d).format(DATE) },
            start.year, start.monthValue - 1, start.dayOfMonth).apply {
            datePicker.maxDate = max.atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli()
        }.show()
    }

    fun pickTime() {
        TimePickerDialog(context, { _, h, m -> time = "%02d:%02d".format(h, m) }, 12, 0, true).show()
    }
    var links by rememberSaveable { mutableStateOf((existing?.get("links") as? List<*>)?.joinToString("\n") ?: "") }
    var error by remember { mutableStateOf("") }

    fun save() {
        if (newAccount) {
            val bad = when {
                email.isBlank() || !email.contains("@") -> tr("Некорректный адрес почты")
                password.length < 6 -> tr("Слишком простой пароль: нужно не меньше 6 знаков")
                password != password2 -> tr("Пароли не совпадают")
                else -> ""
            }
            if (bad.isNotEmpty()) { error = bad; return }
        }
        val birthDate = runCatching { LocalDate.parse(date, DATE) }.getOrNull()
        error = when {
            name.isBlank() || gender.isEmpty() || place.isEmpty() -> tr("Заполните имя, пол и город")
            birthDate == null -> tr("Выберите дату рождения")
            birthDate.isAfter(LocalDate.now().minusYears(18)) -> tr("Регистрация только с 18 лет")
            time.isEmpty() -> tr("Выберите время рождения")
            else -> tr("Сохраняем…")
        }
        if (error != tr("Сохраняем…")) return
        val astro = runCatching {
            calculateChart(LocalDate.parse(date, DATE), LocalTime.parse(time), lat, lon, zone)
        }.getOrNull()
        val data = mapOf(
            "nakshatra" to (astro?.nakshatra ?: ""),
            "chart" to (astro?.lon ?: emptyMap<String, Double>()),
            "retro" to (astro?.retro?.toList() ?: emptyList<String>()),
            "name" to name.trim(), "gender" to gender,
            "birthDate" to date, "birthTime" to time,
            "birthPlace" to place, "birthCountry" to country,
            "birthLat" to lat, "birthLon" to lon, "birthTimeZone" to zone,
            "links" to links.lines().map { it.trim() }.filter { it.isNotEmpty() }
        )
        fun write(u: String) {
            val change = UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()
            val user = FirebaseAuth.getInstance().currentUser
            if (user == null) { Registering = false; return }
            user.updateProfile(change).addOnCompleteListener {
                FirebaseFirestore.getInstance().collection("users").document(u).set(data, SetOptions.merge())
                    .addOnSuccessListener { publishProfile(u, data); Registering = false; onDone() }
                    .addOnFailureListener { Registering = false; error = tr("Не сохранилось: %s", it.localizedMessage ?: "") }
            }
        }
        if (!newAccount) { write(uid); return }
        Registering = true
        FirebaseAuth.getInstance().createUserWithEmailAndPassword(email.trim(), password)
            .addOnSuccessListener { res -> write(res.user?.uid ?: "") }
            .addOnFailureListener { Registering = false; error = authError(it) }
    }

    Page {
        if (newAccount) {
            Text(tr("Регистрация по почте"), color = Gold, fontSize = 22.sp)
            Field(tr("Почта"), email, { email = it })
            Field(tr("Пароль"), password, { password = it }, secret = true)
            Field(tr("Повторите пароль"), password2, { password2 = it }, secret = true)
        }
        Text(if (existing == null) tr("Расскажите о себе") else tr("Ваши данные"), fontSize = 20.sp)
        Field(tr("Имя"), name, { name = it })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("Мужчина", "Женщина").forEach {
                FilterChip(selected = gender == it, onClick = { gender = it }, label = { Text(tr(it)) },
                    shape = RoundedCornerShape(16.dp))
            }
        }
        Choice(tr("Дата рождения"), date) { pickDate() }
        Choice(tr("Время рождения"), time) { pickTime() }
        Choice(tr("Страна рождения"), if (country.isEmpty()) "" else countryName(country)) { dialog = "country" }
        Choice(tr("Город рождения"), place) { if (country.isNotEmpty()) dialog = "city" }
        Field(tr("Ссылки (каждая с новой строки)"), links, { links = it }, lines = 3)
        Text(error)
        GoldButton(if (newAccount) tr("Создать аккаунт") else tr("Сохранить"), Modifier.fillMaxWidth()) { save() }
        if (newAccount) TextButton(onClick = onBack) { Text(tr("Назад ко входу")) }
        else if (existing != null) TextButton(onClick = onDone) { Text(tr("Отмена")) }
        else TextButton(onClick = { signOut() }) { Text(tr("Выйти")) }
        Text(tr("Города: GeoNames (CC BY 4.0)"), fontSize = 11.sp)
    }

    if (dialog == "country") {
        val all = remember(AppLang) {
            Locale.getISOCountries().map { it to countryName(it) }.sortedBy { it.second }
        }
        Picker(tr("Страна"), { q -> all.filter { norm(it.second).contains(norm(q)) } },
            onClose = { dialog = "" }) { code ->
            if (code != country) { country = code; place = "" }
            dialog = ""
        }
    }
    if (dialog == "city") {
        Picker(if (cities.isEmpty()) tr("Загрузка городов…") else tr("Город (или ближайший)"),
            { q ->
                val n = norm(q)
                cities.asSequence().mapNotNull { c ->
                    val alt = c.alts.firstOrNull { norm(it).startsWith(n) }
                    when {
                        n.isNotEmpty() && alt != null -> c to "$alt (${c.name})"
                        norm(c.name).startsWith(n) -> c to c.name
                        else -> null
                    }
                }.take(40).map { (c, label) -> (c to label) to tr("%s · %s чел.", label, c.people) }.toList()
            },
            onClose = { dialog = "" }) { (c, label) ->
            place = label; lat = c.lat; lon = c.lon; zone = c.zone
            dialog = ""
        }
    }
}

val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

data class City(val name: String, val alts: List<String>, val lat: Double,
                val lon: Double, val zone: String, val people: String)

fun norm(s: String) = s.trim().lowercase().replace('ё', 'е')

fun countryName(code: String): String =
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.forLanguageTag(AppLang))

fun loadCities(context: Context, country: String): List<City> =
    context.assets.open("cities.txt").bufferedReader().useLines { lines ->
        lines.filter { it.startsWith("$country\t") }.map {
            val p = it.split('\t')
            City(p[1], p[2].split('|').filter { a -> a.isNotEmpty() },
                p[3].toDouble(), p[4].toDouble(), p[5], p[6])
        }.toList()
    }

@Composable
fun Choice(label: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Text(if (value.isEmpty()) "$label ▾" else "$label: $value", color = Cream)
    }
}

@Composable
fun <T> Picker(title: String, search: (String) -> List<Pair<T, String>>,
               onClose: () -> Unit, onPick: (T) -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Закрыть")) } },
        title = { Text(title) },
        text = {
            Column {
                Field(tr("Поиск"), query, { query = it })
                LazyColumn(Modifier.height(320.dp)) {
                    items(search(query)) { (value, label) ->
                        Text(label, Modifier.fillMaxWidth().clickable { onPick(value) }.padding(12.dp))
                    }
                }
            }
        }
    )
}