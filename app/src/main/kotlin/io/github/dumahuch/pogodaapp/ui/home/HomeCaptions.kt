package io.github.dumahuch.pogodaapp.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.forecast.PrecipitationCaption
import io.github.dumahuch.pogodaapp.ui.CaptionHue
import io.github.dumahuch.pogodaapp.ui.CaptionTints
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.QuietInk
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.components.ICON_FILL_ALPHA
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.weather.Condition
import kotlin.math.roundToInt

// Строка под температурой на «Главной»: значок и подпись рядом для влажности, ветра и осадков.

/** Подпись осадков: части суток через запятую и «и» по правилам языка («Осадки утром и вечером»), «Осадки весь день», «Завтра утром» или «Без осадков». */
@Composable
internal fun precipitationText(caption: PrecipitationCaption): String = when (caption) {
    PrecipitationCaption.None -> stringResource(R.string.precip_today_none)
    PrecipitationCaption.TomorrowMorning -> stringResource(R.string.precip_tomorrow_morning)
    is PrecipitationCaption.Today -> if (caption.allDay) {
        stringResource(R.string.precip_today_all_day)
    } else {
        val names = stringArrayResource(R.array.precip_day_parts)
        val locale = LocalLocale.current.platformLocale
        val list = android.icu.text.ListFormatter.getInstance(locale).format(caption.labels.map { names[it.ordinal] })
        stringResource(R.string.precip_today_parts, list)
    }
}

/**
 * Короткая подпись осадков для строки со значком: «Днём», «Утром и вечером», «Весь день», «Завтра утром», «Нет».
 * Слова «Осадки» нет: его заменяет значок облака с дождём; полная фраза остаётся в описании для чтения с экрана.
 */
@Composable
internal fun precipitationShortText(caption: PrecipitationCaption): String = when (caption) {
    PrecipitationCaption.None -> stringResource(R.string.precip_short_none)
    PrecipitationCaption.TomorrowMorning -> stringResource(R.string.precip_tomorrow_morning)
    is PrecipitationCaption.Today -> if (caption.allDay) {
        stringResource(R.string.precip_short_all_day)
    } else {
        val names = stringArrayResource(R.array.precip_day_parts)
        val locale = LocalLocale.current.platformLocale
        android.icu.text.ListFormatter.getInstance(locale).format(caption.labels.map { names[it.ordinal] })
            .replaceFirstChar { it.titlecase(locale) }
    }
}

/** Размер значков строки: у влажности, ветра и осадков одинаковый, чтобы стояли на одной оси (Дима 16.12.2026). */
private val CAPTION_ICON_SIZE = 20.dp

/** Прозрачность значка осадков, когда показывать нечего («Нет»). */
private const val FADED_GLYPH_ALPHA = 0.55f

/**
 * Один показатель строки под температурой: значок и подпись рядом. [description] читает экран вместо подписи (полная фраза
 * со словом: «Влажность 88 %»). [hue]: оттенок значка ([CaptionTints]). [faded]: значок ослаблен, когда показывать нечего
 * («Нет» у осадков). [wide]: подпись из слов, она стоит под значком
 * и переносится на две-три строки, если не помещается в треть.
 */
internal class Caption(
    val icon: LineIcon,
    val hue: CaptionHue,
    val text: String,
    val description: String,
    val faded: Boolean = false,
    val wide: Boolean = false,
    /** Какую страницу подробностей открывает нажатие (с 0.8.70); пусто: показатель не нажимается. */
    val metric: Metric? = null,
    /** Капля «уровень влажности»: доля заполнения 0…1 (Дима 01.12.2026); пусто: капля без уровня. */
    val level: Float? = null,
    /** Осадки: значок дождя рисуется тем же значком погоды, что на ленте «По часам» ([SmallWeatherGlyph]), чтобы дождь везде выглядел одинаково. */
    val glyph: Condition? = null,
)

/**
 * Одна строка из трёх показателей (влажность, ветер, осадки до конца дня): у каждого значок слева от цифры или слова,
 * между ними тонкие вертикальные черты. Обычный шрифт: три равные трети, у всех значок слева на одной оси. Значок и цифра
 * рядом позволили сделать их крупнее прежних мелких подписей (цифра 17 sp, значок 20 dp). Цвет приглушён ([QuietInk]): это второстепенные данные, контраст не выше нужного.
 */
@Composable
internal fun CaptionRow(items: List<Caption>, modifier: Modifier = Modifier, onOpen: (Metric) -> Unit = {}) {
    val palette = LocalPogodaPalette.current
    val text = QuietInk.text(palette.ink, palette.infoBackdrop)
    val divider = text.copy(alpha = 0.3f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Значок рядом с цифрой, только если в трети ширины помещаются и значок, и цифра целиком, и самое длинное слово
        // об осадках; иначе (узкое окно, крупный шрифт, длинные слова) раскладка столбиками (17.12.2026: «14 км/» и
        // «Keine / r» на окне 320 dp).
        val measurer = rememberTextMeasurer()
        val third = with(LocalDensity.current) { ((maxWidth - 2.dp) / 3).roundToPx() }
        val side = !largeFont() && items.all { captionSideWidth(it, measurer, text) <= third }
        CaptionLayout(items, text, divider, side, onOpen)
    }
}

/** Сколько места (px) нужно показателю со значком слева: отступы, значок, промежуток и текст (у слов самое длинное слово). */
@Composable
private fun captionSideWidth(item: Caption, measurer: TextMeasurer, color: Color): Int {
    val style = captionStyle(item, color, large = false)
    val textPx = if (item.wide) {
        item.text.split(' ').maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
    } else {
        measurer.measure(item.text, style, softWrap = false, maxLines = 1).size.width
    }
    // Запас 2 dp: на самой границе дробная ширина текста давала перенос «14 / км/ч» (окно 380 dp, шрифт 1,3).
    return with(LocalDensity.current) { (CAPTION_SIDE_PADDING * 2 + CAPTION_ICON_SIZE + CAPTION_ICON_GAP + 2.dp).roundToPx() } + textPx
}

/** Показатели строкой по третям ([side]) или столбиками: цифры со значком сверху, слова об осадках строкой ниже. */
@Composable
private fun CaptionLayout(items: List<Caption>, text: Color, divider: Color, side: Boolean, onOpen: (Metric) -> Unit) {
    if (!side) {
        // Столбиками (крупный шрифт или тесно): цифры колонками, значок над значением; слова об осадках строкой ниже во всю ширину,
        // в трети ширины «Tagsüber» рвалось посреди слова, а «Днём и после обеда» обрезалось (стенд 12.12.2026).
        val (wide, narrow) = items.partition { it.wide }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                narrow.forEachIndexed { index, item ->
                    if (index > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(divider))
                    CaptionItem(item, text, stacked = true, Modifier.weight(1f), onOpen)
                }
            }
            wide.forEach { CaptionItem(it, text, stacked = false, Modifier.fillMaxWidth(), onOpen) }
        }
        return
    }
    // Обычный шрифт: три равные трети (решение Димы 13.12.2026). Значки всех трёх стоят слева от текста на одной оси
    // по центру высоты (Дима 16.12.2026); слова об осадках переносятся на 2–3 строки, значок остаётся посередине.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { index, item ->
            if (index > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(divider))
            CaptionItem(item, text, stacked = false, Modifier.weight(1f), onOpen)
        }
    }
}

/** Один показатель: значок и цифра (или слова) рядом, при [stacked] значок над значением. Нажатие открывает его страницу. */
@Composable
private fun CaptionItem(item: Caption, text: Color, stacked: Boolean, modifier: Modifier, onOpen: (Metric) -> Unit) {
    val openLabel = stringResource(R.string.hour_show_details)
    val metric = item.metric
    val itemModifier = modifier
        // Нажатие открывает страницу подробностей показателя (решение Димы 20.11.2026); отступ по высоте
        // чуть больше прежнего (6 dp вместо 2), чтобы попасть пальцем было проще.
        .then(
            if (metric != null) {
                Modifier.focusRing(RoundedCornerShape(Radius.Medium)).clickable(role = Role.Button, onClickLabel = openLabel) { onOpen(metric) }
            } else {
                Modifier
            },
        )
        .padding(horizontal = if (stacked) 4.dp else CAPTION_SIDE_PADDING, vertical = 6.dp)
        .clearAndSetSemantics { contentDescription = item.description }
    if (stacked) {
        Column(itemModifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CaptionIcon(item)
            CaptionText(item, text, large = true)
        }
    } else {
        // Перенесённые слова занимают всю оставшуюся ширину, хотя строки короче: значок сдвигается к словам на половину
        // свободного места, чтобы пара «значок и слова» стояла по центру трети (значок прижимался к черте, 22.12.2026).
        var free by remember { mutableFloatStateOf(0f) }
        Row(
            itemModifier,
            horizontalArrangement = Arrangement.spacedBy(CAPTION_ICON_GAP, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.offset { IntOffset((free / 2f).roundToInt(), 0) }) { CaptionIcon(item) }
            CaptionText(item, text, large = largeFont()) { layout ->
                // Центрированный текст: слева от самой длинной строки столько же пустого, сколько справа.
                free = 2f * (0 until layout.lineCount).minOf { layout.getLineLeft(it) }.coerceAtLeast(0f)
            }
        }
    }
}

/** Значок показателя: осадки значком погоды, остальное контуром с оттенком. */
@Composable
private fun CaptionIcon(item: Caption) {
    val palette = LocalPogodaPalette.current
    val tint = CaptionTints.icon(palette.ink, palette.smoke, item.hue, palette.infoBackdrop)
    if (item.glyph != null) {
        SmallWeatherGlyph(
            condition = item.glyph,
            isDay = true,
            wet = false,
            size = CAPTION_ICON_SIZE,
            modifier = Modifier.alpha(if (item.faded) FADED_GLYPH_ALPHA else 1f),
        )
    } else {
        LineIconView(
            item.icon,
            CAPTION_ICON_SIZE,
            if (item.faded) QuietInk.fadedIcon(tint, palette.infoBackdrop) else tint,
            strokeWidth = 1.7f,
            fillAlpha = ICON_FILL_ALPHA,
            level = item.level,
        )
    }
}

/** Цифра или слова показателя; при крупном шрифте переносится по словам на две строки. */
@Composable
private fun CaptionText(item: Caption, color: Color, large: Boolean, onLayout: (TextLayoutResult) -> Unit = {}) {
    Text(
        item.text,
        style = captionStyle(item, color, large),
        textAlign = TextAlign.Center,
        maxLines = if (item.wide) 3 else if (large) 2 else 1,
        onTextLayout = onLayout,
    )
}

/** Стиль цифры или слов показателя. */
private fun captionStyle(item: Caption, color: Color, large: Boolean) = if (item.wide) {
    pogodaText(14f, 400, color = color, lineHeight = 1.2f)
} else {
    pogodaText(17f, 400, color = color, tabular = true, lineHeight = if (large) 1.15f else 1.25f)
}

/** Отступ показателя слева и справа, когда значок стоит рядом с цифрой. */
private val CAPTION_SIDE_PADDING = 6.dp

/** Промежуток между значком и цифрой. */
private val CAPTION_ICON_GAP = 5.dp
