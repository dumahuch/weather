package io.github.dumahuch.pogodaapp.widget

import android.content.Context
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.PrecipitationCaption
import io.github.dumahuch.pogodaapp.forecast.dayAmountText
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.home.temperatureDigits
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.notify.dayPartsList
import io.github.dumahuch.pogodaapp.notify.precipitationPhrase
import io.github.dumahuch.pogodaapp.ui.forecast.clockText
import io.github.dumahuch.pogodaapp.ui.forecast.dayName
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.forecast.shortDate
import io.github.dumahuch.pogodaapp.ui.home.conditionNameRes
import java.time.LocalDate
import kotlin.math.roundToInt

/** Мелкий значок и короткое значение строки сведений. */
internal class WidgetInfo(val glyph: InfoGlyph, val text: String)

/** Тексты виджета на языке телефона по модели [m]: один набор для всех размеров. */
internal class WidgetText(private val context: Context, private val m: WidgetModel) {
    private val locale = context.resources.configuration.locales[0]
    private val dayNames: List<String> = context.resources.getStringArray(R.array.days_short).toList()

    val city: String = m.placeName.orEmpty()
    val digits: String = temperatureDigits(m.temperature)
    val high: String = temperatureText(m.high)
    val low: String = temperatureText(m.low)

    fun condition(): String = context.getString(if (m.drizzle) R.string.wx_drizzle else conditionNameRes(m.condition))

    /** «Осадки утром и вечером», «Без осадков». */
    fun phrase(): String = precipitationPhrase(context, m.caption, locale)

    /** Та же фраза без слова «Осадки» («утром и вечером»), когда состояние стоит строкой выше; прочие фразы как есть. */
    fun shortPhrase(): String {
        val today = m.caption as? PrecipitationCaption.Today ?: return phrase()
        if (today.allDay) return context.getString(R.string.precip_short_all_day)
        return dayPartsList(context, today, locale)
    }

    /** «Ощущается как 4°». */
    fun feels(): String = "${context.getString(R.string.feels_like)} ${temperatureText(m.feelsLike)}"

    /** «Осадки утром и вечером, ощущается как 4°». */
    fun phraseWithFeels(): String {
        // Градусы не переносятся на отдельную строку от слова перед ними.
        val feels = feels().replaceFirstChar { it.lowercase(locale) }
        val last = feels.lastIndexOf(' ')
        return "${phrase()}, ${if (last < 0) feels else feels.replaceRange(last, last + 1, "\u00A0")}"
    }

    fun rain(): WidgetInfo? = m.precipitationChance?.let { WidgetInfo(InfoGlyph.Umbrella, percentText(it)) }

    fun sun(): WidgetInfo? = m.sunEvent?.let { WidgetInfo(if (it.rise) InfoGlyph.Sunrise else InfoGlyph.Sunset, clockText(it.at, m.zone)) }

    fun feelsInfo(): WidgetInfo = WidgetInfo(InfoGlyph.Feels, temperatureText(m.feelsLike))

    fun windInfo(): WidgetInfo? = wind()?.let { WidgetInfo(InfoGlyph.Wind, it) }

    /** Подписи и значения трёх показателей 4×4: ветер, влажность, осадки. */
    fun facts(): List<Pair<String, String>> = listOf(
        context.getString(R.string.tile_wind_now) to (wind() ?: DASH),
        context.getString(R.string.tile_humidity) to (m.humidity?.let { percentText(it) } ?: DASH),
        context.getString(R.string.tile_precipitation) to precipitation(),
    )

    fun day(date: LocalDate): String = dayName(date, dayNames)

    /** «24 дек». */
    fun date(date: LocalDate): String = shortDate(date, locale)

    fun age(hours: Int): String = sentenceCase(context.resources.getQuantityString(R.plurals.data_age_hours, hours, hours), locale)

    private fun wind(): String? = m.windKmh?.let { "${it.roundToInt()}\u00A0${context.getString(R.string.kmh_unit)}" }

    private fun precipitation(): String {
        val mm = m.precipitationMm ?: return DASH
        val text = dayAmountText(mm, m.dayDrizzle, locale).ifEmpty { "0" }
        return "$text\u00A0${context.getString(R.string.mm_unit)}"
    }

    private companion object {
        const val DASH = "–"
    }
}
