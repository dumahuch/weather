package io.github.dumahuch.pogodaapp.widget

import io.github.dumahuch.pogodaapp.weather.AlertFilter
import io.github.dumahuch.pogodaapp.weather.AlertSet
import java.time.Duration
import java.time.Instant

/**
 * Предупреждения DWD для треугольника в виджете 1×2 (08.12.2026). Фоновая задача запрашивает предупреждения раз в полчаса,
 * а виджет перерисовывается и без сети (смена размера, выход из приложения), поэтому в памяти лежит короткая запись: только
 * уровни и сроки, без места и текстов. Показываются те, что человек выбрал для уведомлений ([AlertFilter]: уровни 3 и 4
 * всегда, остальное по выбору), и только пока явление действует. Чистая логика: [WidgetAlertsTest].
 */
object WidgetAlerts {
    /** Одно предупреждение: уровень, начало и конец (конец бывает неизвестен). */
    data class Stored(val level: Int, val onset: Instant, val expires: Instant?)

    /** Записи старше этого не верим: фоновая задача давно не приходила, предупреждение могли отменить. */
    val STALE: Duration = Duration.ofHours(3)

    /** Больше этого записей не хранится: на один район столько сразу не бывает. */
    private const val MAX = 20

    /** Что запомнить из ответа: не истёкшие и выбранные человеком, склеенные, как на «Главной» ([AlertSet.shownAt]). */
    fun pick(set: AlertSet, filter: AlertFilter, now: Instant): List<Stored> =
        set.shownAt(now).filter(filter::accepts).take(MAX).map { Stored(it.level.number, it.onset, it.expires) }

    /** «время записи|уровень,начало,конец;…» в секундах; неизвестный конец пустой. */
    fun encode(list: List<Stored>, savedAt: Instant): String =
        savedAt.epochSecond.toString() + "|" + list.joinToString(";") { "${it.level},${it.onset.epochSecond},${it.expires?.epochSecond ?: ""}" }

    /** Уровень самого серьёзного предупреждения, действующего в [now], или null (нет, запись испорчена или устарела). */
    fun levelAt(text: String?, now: Instant): Int? {
        if (text.isNullOrEmpty()) return null
        val head = text.substringBefore('|', "")
        val saved = head.toLongOrNull()?.let(Instant::ofEpochSecond) ?: return null
        if (Duration.between(saved, now) > STALE) return null
        return text.substringAfter('|').split(';').filter { it.isNotEmpty() }.mapNotNull(::parse)
            .filter { !it.onset.isAfter(now) && (it.expires == null || it.expires.isAfter(now)) }
            .maxOfOrNull { it.level }
    }

    private fun parse(item: String): Stored? {
        val parts = item.split(',')
        if (parts.size != 3) return null
        val level = parts[0].toIntOrNull()?.takeIf { it in 1..4 } ?: return null
        val onset = parts[1].toLongOrNull()?.let(Instant::ofEpochSecond) ?: return null
        val expires = if (parts[2].isEmpty()) null else parts[2].toLongOrNull()?.let(Instant::ofEpochSecond) ?: return null
        return Stored(level, onset, expires)
    }
}
