package kz.siva.app.logic

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kz.siva.app.core.Lang
import kz.siva.app.platform.pad2
import kz.siva.app.platform.urlEncode

/* java.time-style helpers over kotlinx-datetime, so the shared code reads like the Android original */
fun LocalDate.plusDays(n: Long): LocalDate = plus(n.toInt(), DateTimeUnit.DAY)
fun LocalDate.minusDays(n: Long): LocalDate = minus(n.toInt(), DateTimeUnit.DAY)
fun LocalDate.plusWeeks(n: Long): LocalDate = plus(n.toInt() * 7, DateTimeUnit.DAY)
fun LocalDate.minusWeeks(n: Long): LocalDate = minus(n.toInt() * 7, DateTimeUnit.DAY)
fun LocalDate.plusMonths(n: Long): LocalDate = plus(n.toInt(), DateTimeUnit.MONTH)
fun LocalDate.minusMonths(n: Long): LocalDate = minus(n.toInt(), DateTimeUnit.MONTH)
fun LocalDate.withDayOfMonth(d: Int): LocalDate = LocalDate(year, month.number, d)
fun LocalDate.isBefore(o: LocalDate) = this < o
fun LocalDate.isAfter(o: LocalDate) = this > o
val LocalDate.monthValue: Int get() = month.number
val LocalDate.dom: Int get() = day

/** Port of frontend/src/lib/calendar.ts: every date is an Almaty day (UTC+5 all year since 2024-03-01), weeks start
    on Monday. Pure, no platform APIs. */
object AlmatyDate {
    val ZONE: TimeZone = UtcOffset(hours = 5).asTimeZone()
    private val HM = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    private val YMD = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun isHm(s: String?): Boolean = s != null && HM.matches(s)
    fun isYmd(s: String?): Boolean = s != null && YMD.matches(s) && runCatching { LocalDate.parse(s) }.isSuccess
    fun toMin(hm: String): Int = hm.substring(0, 2).toInt() * 60 + hm.substring(3, 5).toInt()
    fun hm(min: Int): String { val m = min.coerceIn(0, 23 * 60 + 59); return pad2(m / 60) + ":" + pad2(m % 60) }

    fun now(): Instant = Clock.System.now()
    fun today(now: Instant = now()): LocalDate = now.toLocalDateTime(ZONE).date
    fun nowMinutes(now: Instant = now()): Int = now.toLocalDateTime(ZONE).let { it.hour * 60 + it.minute }
    fun ymd(at: Instant): String = at.toLocalDateTime(ZONE).date.toString()
    fun hmOf(at: Instant): String = at.toLocalDateTime(ZONE).let { pad2(it.hour) + ":" + pad2(it.minute) }

    /** an ISO instant from the API ("2026-11-13T09:00:00Z" / "+05:00") → Instant, null when unreadable */
    fun parseInstant(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** 0 = Monday … 6 = Sunday */
    fun weekdayMon(d: LocalDate): Int = d.dayOfWeek.isoDayNumber - 1

    fun daysBetween(a: LocalDate, b: LocalDate): Long = a.daysUntil(b).toLong()

    /** whole Monday-first weeks covering the month (4–6 rows of 7) */
    fun monthGrid(year: Int, month: Int): List<List<LocalDate>> {
        val first = LocalDate(year, month, 1)
        val start = first.minusDays(weekdayMon(first).toLong())
        val last = first.plusMonths(1).minusDays(1)
        val end = last.plusDays((6 - weekdayMon(last)).toLong())
        val weeks = mutableListOf<List<LocalDate>>()
        var d = start
        while (d <= end) { val w = d; weeks += (0..6).map { w.plusDays(it.toLong()) }; d = d.plusDays(7) }
        return weeks
    }

    fun weekOf(d: LocalDate): List<LocalDate> { val mon = d.minusDays(weekdayMon(d).toLong()); return (0..6).map { mon.plusDays(it.toLong()) } }

    val MONTHS = mapOf(
        Lang.KK to listOf("Қаңтар", "Ақпан", "Наурыз", "Сәуір", "Мамыр", "Маусым", "Шілде", "Тамыз", "Қыркүйек", "Қазан", "Қараша", "Желтоқсан"),
        Lang.RU to listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"),
        Lang.EN to listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"),
    )
    private val MONTHS_SHORT = mapOf(
        Lang.KK to listOf("қаң", "ақп", "нау", "сәу", "мам", "мау", "шіл", "там", "қыр", "қаз", "қар", "жел"),
        Lang.RU to listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"),
        Lang.EN to listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
    )
    val WEEK_SHORT = mapOf(
        Lang.KK to listOf("Дс", "Сс", "Ср", "Бс", "Жм", "Сб", "Жс"),
        Lang.RU to listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"),
        Lang.EN to listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"),
    )
    val WEEK_LONG = mapOf(
        Lang.KK to listOf("Дүйсенбі", "Сейсенбі", "Сәрсенбі", "Бейсенбі", "Жұма", "Сенбі", "Жексенбі"),
        Lang.RU to listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"),
        Lang.EN to listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
    )

    /** "13 қар" / "13 ноя" / "Nov 13", with the year when it is not the current one */
    fun fDate(d: LocalDate, lang: Lang, today: LocalDate = today()): String {
        val m = MONTHS_SHORT.getValue(lang)[d.monthValue - 1]
        val y = if (d.year != today.year) " ${d.year}" else ""
        return if (lang == Lang.EN) "$m ${d.dom}$y" else "${d.dom} $m$y"
    }

    /** Google Calendar «add event» link, the twin of googleCalendarUrl() */
    fun googleCalendarUrl(title: String, date: LocalDate, time: String?, end: String? = null, details: String? = null, location: String? = null): String {
        val compact = { x: LocalDate -> x.toString().replace("-", "") }
        val dates: String
        var tz = ""
        if (time != null && isHm(time)) {
            val start = toMin(time)
            val endMin = if (end != null && isHm(end) && toMin(end) > start) toMin(end) else start + 60
            val endDay = if (endMin >= 1440) date.plusDays(1) else date
            val em = endMin % 1440
            dates = "${compact(date)}T${time.replace(":", "")}00/${compact(endDay)}T${pad2(em / 60)}${pad2(em % 60)}00"
            tz = "&ctz=" + urlEncode("Asia/Almaty")
        } else {
            dates = "${compact(date)}/${compact(date.plusDays(1))}"
        }
        return "https://calendar.google.com/calendar/render?action=TEMPLATE&text=" + urlEncode(title) + "&dates=" + dates +
            (details?.let { "&details=" + urlEncode(it) } ?: "") + (location?.let { "&location=" + urlEncode(it) } ?: "") + tz
    }
}
