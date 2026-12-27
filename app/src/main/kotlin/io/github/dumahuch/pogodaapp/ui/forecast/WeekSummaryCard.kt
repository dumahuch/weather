package io.github.dumahuch.pogodaapp.ui.forecast

import android.icu.text.ListFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.DrySky
import io.github.dumahuch.pogodaapp.forecast.WeekPrecipKind
import io.github.dumahuch.pogodaapp.forecast.WeekPrecipitation
import io.github.dumahuch.pogodaapp.forecast.WeekSummary
import io.github.dumahuch.pogodaapp.forecast.WeekTemperatures
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.home.temperatureText
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.OnGlass
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.surfaceSelected
import io.github.dumahuch.pogodaapp.ui.surfaceSelectedLine
import java.time.LocalDate
import java.util.Locale

/**
 * Верхняя карточка «Прогноза» (доска 1 макета 22.12.2026): выбор недели мелкой строкой, под ним главное про осадки
 * крупнее и подробности мельче. На второй неделе ([week] = 1) главная строка осторожнее («вероятен», решение Димы
 * 26.11.2026), а миллиметров и порывов нет. [onWeek] равен null, когда второй недели нет: тогда вместо выбора подпись.
 * [summary] равен null, когда дней слишком мало для фразы. Правила сводки: [io.github.dumahuch.pogodaapp.forecast.WeekSummaries].
 */
@Composable
internal fun WeekSummaryCard(
    summary: WeekSummary?,
    today: LocalDate,
    week: Int,
    onWeek: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
) = OnGlass(LocalGlass.current) {
    val palette = LocalPogodaPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(Radius.Large), LocalGlass.current)
            // Сверху поле меньше: его добирает высота нажатия выбора недели (48 dp при видимых 28).
            .padding(start = 16.dp, top = 2.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (onWeek != null) {
            WeekSwitch(week, onWeek)
        } else {
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.forecast_this_week), style = TextRole.cardTitle(palette.ink2))
            }
        }
        if (summary != null) {
            val outlook = week > 0
            Text(
                weekHeadline(summary.precipitation, today, outlook),
                style = TextRole.headline().copy(lineBreak = LineBreak.Heading),
            )
            Text(
                weekDetails(summary, today, outlook),
                style = TextRole.body(),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Переключатель «Эта неделя» / «Следующая неделя» (Дима 26.11.2026: вместо «7 дней» / «14 дней», чтобы дни не
 * повторялись; 22.12.2026: мелкий, чтобы не заглушал текст). Не помещаются в ряд, так встают друг под другом.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekSwitch(week: Int, onWeek: (Int) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        WeekOption(stringResource(R.string.forecast_this_week), week == 0) { onWeek(0) }
        WeekOption(stringResource(R.string.forecast_next_week), week == 1) { onWeek(1) }
    }
}

/** Один вариант: видимая капсула 28 dp, нажимается полоса 48 dp. Выбранное светлее и обведено. */
@Composable
private fun WeekOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPogodaPalette.current
    val shape = RoundedCornerShape(Radius.Medium)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(shape)
            .focusRing(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val pill = if (selected) {
            Modifier.background(palette.surfaceSelected(), shape).border(1.dp, palette.surfaceSelectedLine(), shape)
        } else {
            Modifier
        }
        // Поле вокруг капсулы: при крупном шрифте она растёт и без него упиралась бы в край карточки.
        Box(
            Modifier.padding(vertical = 10.dp).heightIn(min = 28.dp).then(pill).padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = TextRole.cardTitle(if (selected) palette.ink else palette.ink2))
        }
    }
}

/** Дни словами «в четверг, 31 декабря», «сегодня», «завтра»: у дня недели всегда число (Дима 27.12.2026). */
@Composable
private fun dayWords(today: LocalDate): (LocalDate) -> String {
    val daysOn = stringArrayResource(R.array.week_days_on)
    val todayWord = stringResource(R.string.week_today)
    val tomorrowWord = stringResource(R.string.week_tomorrow)
    val locale = LocalLocale.current.platformLocale
    return { date ->
        when (date) {
            today -> todayWord
            today.plusDays(1) -> tomorrowWord
            else -> "${daysOn[date.dayOfWeek.value - 1]}, ${phraseDate(date, locale)}"
        }
    }
}

/** Главная строка: в какие дни осадки или что сухо. */
@Composable
private fun weekHeadline(precipitation: WeekPrecipitation, today: LocalDate, outlook: Boolean): String = when (precipitation) {
    is WeekPrecipitation.Dry -> stringResource(
        when (precipitation.sky) {
            DrySky.Clear -> if (outlook) R.string.week_o_dry_clear else R.string.week_dry_clear
            DrySky.Cloudy -> if (outlook) R.string.week_o_dry_cloudy else R.string.week_dry_cloudy
            DrySky.Plain -> if (outlook) R.string.week_o_dry else R.string.week_dry
        },
    )
    is WeekPrecipitation.Wet -> {
        val kind = when (precipitation.kind) {
            WeekPrecipKind.Rain -> when {
                precipitation.possible -> R.string.week_rain_maybe
                outlook -> R.string.week_o_rain
                else -> R.string.week_rain
            }
            WeekPrecipKind.Snow -> when {
                precipitation.possible -> R.string.week_snow_maybe
                outlook -> R.string.week_o_snow
                else -> R.string.week_snow
            }
            WeekPrecipKind.Mixed -> when {
                precipitation.possible -> R.string.week_precip_maybe
                outlook -> R.string.week_o_precip
                else -> R.string.week_precip
            }
        }
        if (precipitation.almostEveryDay) almostEveryDay(kind, precipitation.dryDates, today) else stringResource(kind, wetDays(precipitation, today))
    }
}

/** «Дождь почти каждый день, сухо только в субботу» или «Дождь каждый день». */
@Composable
private fun almostEveryDay(kind: Int, dryDates: List<LocalDate>, today: LocalDate): String {
    if (dryDates.isEmpty()) return stringResource(kind, stringResource(R.string.week_every_day))
    val list = ListFormatter.getInstance(LocalLocale.current.platformLocale)
    val dry = joinDays(list, dryDates.map(dayWords(today)))
    return stringResource(R.string.week_except, stringResource(kind, stringResource(R.string.week_most_days)), dry)
}

/** «со среды, 30 декабря, по пятницу, 1 января, и в воскресенье, 3 января». */
@Composable
private fun wetDays(precipitation: WeekPrecipitation.Wet, today: LocalDate): String {
    val locale = LocalLocale.current.platformLocale
    val list = ListFormatter.getInstance(locale)
    val word = dayWords(today)
    val from = stringArrayResource(R.array.week_days_from)
    val to = stringArrayResource(R.array.week_days_to)
    val fromToday = stringResource(R.string.week_from_today)
    val fromTomorrow = stringResource(R.string.week_from_tomorrow)
    return joinDays(
        list,
        precipitation.runs.map { run ->
            if (run.first == run.last) {
                word(run.first)
            } else {
                val start = when (run.first) {
                    today -> fromToday
                    today.plusDays(1) -> fromTomorrow
                    else -> "${from[run.first.dayOfWeek.value - 1]}, ${phraseDate(run.first, locale)},"
                }
                stringResource(R.string.week_from_to, start, "${to[run.last.dayOfWeek.value - 1]}, ${phraseDate(run.last, locale)}")
            }
        },
    )
}

/** Подробности под главной строкой: самый мокрый день, дневные температуры, ночь, порывы. */
@Composable
private fun weekDetails(summary: WeekSummary, today: LocalDate, outlook: Boolean): String {
    val locale = LocalLocale.current.platformLocale
    val word = dayWords(today)
    val amount = summary.wettest?.takeIf { !outlook }?.let {
        val water = "${it.mm}\u00A0${stringResource(R.string.mm_unit)}"
        if (it.only) stringResource(R.string.week_only_amount, water) else stringResource(R.string.week_wettest, word(it.date), water)
    }
    val temperatures = when (val t = summary.temperatures) {
        is WeekTemperatures.Trend -> stringResource(
            if (t.warmer) R.string.week_warming else R.string.week_cooling,
            temperatureText(t.fromC.toDouble()),
            temperatureText(t.toC.toDouble()),
        )
        is WeekTemperatures.Range -> {
            val range = if (t.lowC == t.highC) {
                stringResource(R.string.week_day_temps_flat, temperatureText(t.highC.toDouble()))
            } else {
                stringResource(R.string.week_day_temps, temperatureText(t.lowC.toDouble()), temperatureText(t.highC.toDouble()))
            }
            listOfNotNull(range, t.warmest?.let { stringResource(R.string.week_warmest, word(it)) }).joinToString(", ")
        }
    }
    val night = stringResource(
        if (summary.nightC < 0) R.string.week_night_frost else R.string.week_night,
        temperatureText(summary.nightC.toDouble()),
    )
    val gust = summary.gust?.takeIf { !outlook }?.let {
        val speed = "${it.kmh}\u00A0${stringResource(R.string.kmh_unit)}"
        // «В субботу, 2 января, порывы…», но «Сегодня порывы…»: после числа нужна запятая.
        val dated = it.date > today.plusDays(1)
        sentenceCase(stringResource(if (dated) R.string.week_gusts_dated else R.string.week_gusts, word(it.date), speed), locale)
    }
    return listOfNotNull(amount, temperatures, night, gust).joinToString(". ") + "."
}

/** Число внутри фразы: «2 января» не разрывается переносом. */
private fun phraseDate(date: LocalDate, locale: Locale): String = fullDate(date, locale).replace(' ', '\u00A0')

/**
 * Дни списком. Число после дня недели это уточнение, поэтому и перед союзом после него нужна запятая: «в четверг,
 * 31 декабря, и в субботу, 2 января»; сам [ListFormatter] её не ставит.
 */
private fun joinDays(list: ListFormatter, days: List<String>): String {
    val text = list.format(days)
    val before = days.getOrNull(days.size - 2)?.takeIf { ',' in it } ?: return text
    val end = text.lastIndexOf(before, text.length - days.last().length) + before.length
    return if (text[end] == ',') text else text.substring(0, end) + "," + text.substring(end)
}
