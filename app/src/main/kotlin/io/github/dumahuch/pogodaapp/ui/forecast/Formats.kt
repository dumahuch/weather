package io.github.dumahuch.pogodaapp.ui.forecast

import android.text.format.DateFormat
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Дата по шаблону системы для языка: «29 октября», «29. Oktober», «October 29» (шаблон «MMMMd») или «29 окт» (шаблон «MMMd»). */
private fun formatBySkeleton(date: LocalDate, locale: Locale, skeleton: String): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, skeleton)
    return DateTimeFormatter.ofPattern(pattern, locale).format(date)
}

/** «29 октября»: подпись даты в заголовке и в подробностях дня. */
internal fun fullDate(date: LocalDate, locale: Locale): String = formatBySkeleton(date, locale, "MMMMd")

/** «29 окт»: короткая дата под названием дня; точка в конце сокращения («окт.») убирается, как в макете. */
internal fun shortDate(date: LocalDate, locale: Locale): String = formatBySkeleton(date, locale, "MMMd").trimEnd('.')

/** Название дня недели из массива «Пн…Вс». */
internal fun dayName(date: LocalDate, names: List<String>): String = names[date.dayOfWeek.value - 1]

/** День недели целиком с заглавной: «Среда», «Mittwoch» (заголовок страницы дня). */
internal fun weekdayName(date: LocalDate, locale: Locale): String =
    sentenceCase(date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale), locale)

/** Время суток в тексте «7:20» (час без нуля) по часовому поясу места (дизайн-система, раздел 9). */
internal fun clockText(instant: Instant, zone: ZoneId): String {
    val local = instant.atZone(zone)
    return hourMinuteText(local.hour, local.minute)
}

/** Время суток на оси и в столбце времён «07:20»: одинаковая ширина подписей (решение Димы 22.11). */
internal fun axisClockText(instant: Instant, zone: ZoneId): String {
    val local = instant.atZone(zone)
    return "%02d:%02d".format(Locale.ROOT, local.hour, local.minute)
}

/** «7:00» в тексте для целого часа. */
internal fun hourClockText(hour: Int): String = hourMinuteText(hour, 0)

/** «07:00» на оси и в столбце часов. */
internal fun axisHourText(hour: Int): String = "%02d:00".format(Locale.ROOT, hour)

/** Час без нуля впереди, минуты с нулём: «7:05», «19:20». */
internal fun hourMinuteText(hour: Int, minute: Int): String = "%d:%02d".format(Locale.ROOT, hour, minute)

/** Вероятность осадков с неразрывным пробелом перед знаком процента: «85 %». */
internal fun percentText(value: Int): String = "$value %"
