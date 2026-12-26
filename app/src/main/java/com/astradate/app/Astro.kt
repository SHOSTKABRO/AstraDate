package com.astradate.app

import io.github.cosinekitty.astronomy.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.*

val NAKSHATRAS = listOf(
    "Ashwini", "Bharani", "Krittika", "Rohini", "Mrigashira", "Ardra", "Punarvasu", "Pushya",
    "Ashlesha", "Magha", "Purva Phalguni", "Uttara Phalguni", "Hasta", "Chitra", "Swati",
    "Vishakha", "Anuradha", "Jyeshtha", "Mula", "Purva Ashadha", "Uttara Ashadha", "Shravana",
    "Dhanishta", "Shatabhisha", "Purva Bhadrapada", "Uttara Bhadrapada", "Revati")
val NAKSHATRAS_RU = listOf(
    "Ашвини", "Бхарани", "Криттика", "Рохини", "Мригашира", "Ардра", "Пурнавасу", "Пушья", "Ашлеша", "Магха", "Пурва Пхалгуни", "Уттара Пхалгуни", "Хаста", "Читра", "Свати", "Вишакха", "Анурадха", "Джьештха", "Мула", "Пурва Ашадха", "Уттара Ашадха", "Шравана", "Дхаништха", "Шатабхиша", "Пурва Бхадрапада", "Уттара Бхадрапада", "Ревати")

val NAKSHATRAS_UK = listOf(
    "Ашвіні", "Бхарані", "Криттіка", "Рохіні", "Мрігашира", "Ардра", "Пунарвасу", "Пушья", "Ашлеша", "Магха", "Пурва Пхалгуні", "Уттара Пхалгуні", "Хаста", "Чітра", "Сваті", "Вішакха", "Анурадха", "Джйештха", "Мула", "Пурва Ашадха", "Уттара Ашадха", "Шравана", "Дханішта", "Шатабхіша", "Пурва Бхадрапада", "Уттара Бхадрапада", "Реваті")

// lon: долгота каждой точки в градусах (0-360, сидерическая), retro: ретроградные планеты
class AstroResult(val lon: Map<String, Double>, val retro: Set<String>) {
    val nakshatraIndex = (lon.getValue("Mo") * 27 / 360).toInt().coerceIn(0, 26)
    val nakshatra: String get() = NAKSHATRAS[nakshatraIndex]
    // Название накшатры на текущем языке
    val nakshatraName: String get() = when (AppLang) {
        "uk" -> NAKSHATRAS_UK[nakshatraIndex]
        "en" -> NAKSHATRAS[nakshatraIndex]
        else -> NAKSHATRAS_RU[nakshatraIndex]
    }
}

private val PLANETS = listOf(
    "Su" to Body.Sun, "Mo" to Body.Moon, "Ma" to Body.Mars, "Me" to Body.Mercury,
    "Ju" to Body.Jupiter, "Ve" to Body.Venus, "Sa" to Body.Saturn, "Ur" to Body.Uranus,
    "Ne" to Body.Neptune, "Pl" to Body.Pluto)
private val LORDS = listOf("Ma", "Ve", "Me", "Mo", "Su", "Me", "Ve", "Ma", "Ju", "Sa", "Sa", "Ju")
private val CO_LORDS = mapOf(7 to ("Ma" to "Ke"), 10 to ("Sa" to "Ra"))

private fun n360(x: Double) = ((x % 360) + 360) % 360
private fun rad(x: Double) = Math.toRadians(x)

private fun tropical(body: Body, t: Time) =
    equatorialToEcliptic(geoVector(body, t, Aberration.None)).elon

// Аянамша True Chitra: звезда Спика всегда на 180 градусах
private val spicaRa = rad((13 + 25 / 60.0 + 11.579 / 3600) * 15)
private val spicaDec = -rad(11 + 9 / 60.0 + 40.75 / 3600)
private fun ayanamsa(t: Time): Double {
    val v = Vector(cos(spicaDec) * cos(spicaRa), cos(spicaDec) * sin(spicaRa), sin(spicaDec), t)
    return n360(equatorialToEcliptic(v).elon - 180)
}

private fun ascendant(t: Time, lat: Double, lon: Double): Double {
    val th = rad(siderealTime(t) * 15 + lon)
    val c = t.ut / 36525
    val om = rad(125.04452 - 1934.136261 * c)
    val l = rad(280.4665 + 36000.7698 * c)
    val eps = rad(23.43929111 - 0.013004167 * c + 0.00256 * cos(om) + 0.00015 * cos(2 * l))
    val a = Math.toDegrees(atan2(cos(th), -(sin(th) * cos(eps) + tan(rad(lat)) * sin(eps))))
    return n360(a - ayanamsa(t))
}

// Истинный узел Луны (Раху) по положению и скорости Луны
private fun lunarNode(t: Time): Double {
    val s = geoMoonState(t)
    val hx = s.y * s.vz - s.z * s.vy
    val hy = s.z * s.vx - s.x * s.vz
    val hz = s.x * s.vy - s.y * s.vx
    val e = equatorialToEcliptic(Vector(hx, hy, hz, t)).vec
    return n360(Math.toDegrees(atan2(e.x, -e.y)) - ayanamsa(t))
}

// Последний восход до момента t и следующий за ним (центр диска, без рефракции)
private fun sunrises(t: Time, ob: Observer): Pair<Time, Time>? {
    var r = searchAltitude(Body.Sun, ob, Direction.Rise, t.addDays(-1.2), 2.0, 0.0) ?: return null
    while (true) {
        val n = searchAltitude(Body.Sun, ob, Direction.Rise, r.addDays(0.1), 2.0, 0.0) ?: return null
        if (n.ut > t.ut) return r to n
        r = n
    }
}

private fun lordSign(p: Map<String, Double>, sign: Int): Int {
    fun sg(n: String) = (p.getValue(n) / 30).toInt()
    val co = CO_LORDS[sign] ?: return sg(LORDS[sign])
    val (a, b) = co
    if ((sg(a) == sign) != (sg(b) == sign)) return sg(if (sg(a) == sign) b else a)
    fun score(n: String): Double {
        val company = PLANETS.take(7).count { it.first != n && sg(it.first) == sg(n) }
        val d = p.getValue(n) % 30
        return company * 100 + if (n == "Ra" || n == "Ke") 30 - d else d
    }
    return sg(if (score(a) >= score(b)) a else b)
}

private fun arudhas(p: Map<String, Double>): Map<String, Double> {
    val asc = (p.getValue("As") / 30).toInt()
    val out = LinkedHashMap<String, Double>()
    for (h in 0 until 12) {
        val sign = (asc + h) % 12
        val lord = lordSign(p, sign)
        var a = ((2 * lord - sign) % 12 + 12) % 12
        if (((a - sign) % 12 + 12) % 12 in listOf(0, 6)) a = (a + 9) % 12
        out[if (h == 0) "AL" else if (h == 11) "UL" else "A${h + 1}"] = a * 30.0 + 15
    }
    return out
}

// В базе городов часовые пояса записаны новыми названиями (например, Europe/Kyiv), а на старых телефонах
// справочник старый (Europe/Kiev). Пробуем оба названия, а если пояса нет вовсе, берём время по долготе.
private val ZONE_ALIASES = mapOf(
    "Europe/Kyiv" to "Europe/Kiev", "America/Nuuk" to "America/Godthab", "Pacific/Kanton" to "Pacific/Enderbury",
    "Asia/Yangon" to "Asia/Rangoon", "Asia/Kolkata" to "Asia/Calcutta", "Asia/Ho_Chi_Minh" to "Asia/Saigon",
    "Asia/Kathmandu" to "Asia/Katmandu", "Atlantic/Faroe" to "Atlantic/Faeroe",
    "America/Argentina/Buenos_Aires" to "America/Buenos_Aires", "Atlantic/Cape_Verde" to "Atlantic/Cape_Verde")

fun safeZone(id: String, lon: Double): ZoneId {
    try { return ZoneId.of(id) } catch (e: Exception) { }
    ZONE_ALIASES[id]?.let { alt -> try { return ZoneId.of(alt) } catch (e: Exception) { } }
    ZONE_ALIASES.entries.firstOrNull { it.value == id }?.let { try { return ZoneId.of(it.key) } catch (e: Exception) { } }
    return ZoneOffset.ofHours((lon / 15.0).roundToInt().coerceIn(-12, 14))
}

fun calculateChart(date: LocalDate, time: LocalTime, lat: Double, lon: Double, zone: String): AstroResult {
    val zdt = ZonedDateTime.of(date, time, safeZone(zone, lon))
    val u = zdt.withZoneSameInstant(ZoneOffset.UTC)
    val t = Time(u.year, u.monthValue, u.dayOfMonth, u.hour, u.minute, u.second.toDouble())
    val p = LinkedHashMap<String, Double>()
    for ((k, b) in PLANETS) p[k] = n360(tropical(b, t) - ayanamsa(t))

    val retro = HashSet<String>()
    for ((k, b) in PLANETS) if (k != "Su" && k != "Mo") {
        val d = n360(tropical(b, t.addDays(0.01)) - tropical(b, t.addDays(-0.01)) + 180) - 180
        if (d < 0) retro.add(k)
    }
    p["Ra"] = lunarNode(t)
    p["Ke"] = n360(p.getValue("Ra") + 180)
    p["As"] = ascendant(t, lat, lon)
    p["SL"] = n360(p.getValue("As") + (p.getValue("Mo") * 27 / 360 % 1.0) * 360)
    p["BB"] = n360(p.getValue("Ra") + n360(p.getValue("Mo") - p.getValue("Ra")) / 2)

    // Точки, которые зависят от восхода и захода Солнца
    val ob = Observer(lat, lon, 0.0)
    val rise = sunrises(t, ob)
    val set = rise?.let { searchAltitude(Body.Sun, ob, Direction.Set, it.first, 1.0, 0.0) }
    if (rise != null && set != null) {
        val (r, next) = rise
        val minutes = (t.ut - r.ut) * 1440
        val sunAtRise = n360(tropical(Body.Sun, r) - ayanamsa(r))
        p["HL"] = n360(sunAtRise + minutes * 0.5)
        p["GL"] = n360(sunAtRise + minutes * 1.25)
        val sunSign = (p.getValue("Su") / 30).toInt()
        p["PP"] = n360(p.getValue("Su") + minutes * 5 + listOf(0, 240, 120)[sunSign % 3])
        val offset = zdt.offset.totalSeconds / 86400.0
        val weekday = Math.floorMod(floor(r.ut + 2451545.0 + offset + 1.5).toInt(), 7)
        val start: Time; val length: Double; val first: Int
        if (t.ut < set.ut) { start = r; length = set.ut - r.ut; first = weekday }
        else { start = set; length = next.ut - set.ut; first = (weekday + 4) % 7 }
        val part = (6 - first) % 7
        p["Gk"] = ascendant(start.addDays(length / 8 * part), lat, lon)
        p["Md"] = ascendant(start.addDays(length / 8 * (part + 0.5)), lat, lon)
    }
    p.putAll(arudhas(p))
    return AstroResult(p, retro)
}