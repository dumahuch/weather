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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.Metric
import io.github.dumahuch.pogodaapp.forecast.SkyKind
import io.github.dumahuch.pogodaapp.forecast.SkyTime
import io.github.dumahuch.pogodaapp.forecast.SkyToday
import io.github.dumahuch.pogodaapp.ui.DataHue
import io.github.dumahuch.pogodaapp.ui.CaptionTints
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.QuietInk
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.ICON_FILL_ALPHA
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.largeFont
import io.github.dumahuch.pogodaapp.weather.Condition
import java.util.Locale
import kotlin.math.roundToInt

// Строка под температурой на «Главной»: значок и подпись рядом для влажности, ветра и ожидаемой погоды.

/**
 * Подпись под значком погоды в строке: «Весь день», «Всю ночь», «С 01:00», «Сейчас», «Днём», «Вечером и ночью». Что именно
 * ожидается, говорит значок; полная фраза со словом остаётся в описании для чтения с экрана.
 */
@Composable
internal fun skyTimeText(time: SkyTime): String = when (time) {
    SkyTime.AllDay -> stringResource(R.string.precip_short_all_day)
    SkyTime.AllNight -> stringResource(R.string.sky_all_night)
    SkyTime.Now -> stringResource(R.string.precip_short_now)
    // Неразрывный пробел: «С» не должно оставаться на строке без времени.
    is SkyTime.From -> stringResource(R.string.sky_from_hour, "%02d:00".format(Locale.ROOT, time.hour)).replace(' ', '\u00A0')
    is SkyTime.Parts -> {
        val names = stringArrayResource(R.array.sky_day_parts)
        val locale = LocalLocale.current.platformLocale
        android.icu.text.ListFormatter.getInstance(locale).format(time.labels.map { names[it.ordinal] })
            .replaceFirstChar { it.titlecase(locale) }
    }
}

/** То же время внутри фразы: «весь день», «утром и вечером». */
@Composable
internal fun skyTimePhrase(time: SkyTime): String {
    val locale = LocalLocale.current.platformLocale
    if (time !is SkyTime.Parts) return skyTimeText(time).replaceFirstChar { it.lowercase(locale) }
    val names = stringArrayResource(R.array.precip_day_parts)
    return android.icu.text.ListFormatter.getInstance(locale).format(time.labels.map { names[it.ordinal] })
}

/** Что ожидается, словом внутри фразы: «дождь», «облачно». */
@Composable
internal fun skyWord(sky: SkyToday): String {
    val words = stringArrayResource(R.array.sky_words)
    return if (sky.kind == SkyKind.Rain && sky.drizzle) words.last() else words[sky.kind.ordinal]
}

/** Название того, что ожидается, для описания значка. */
@Composable
internal fun skyKindName(sky: SkyToday): String = stringResource(
    when (sky.kind) {
        SkyKind.Storm -> R.string.wx_storm
        SkyKind.Snow -> R.string.wx_snow
        SkyKind.Rain -> if (sky.drizzle) R.string.wx_drizzle else R.string.wx_rain
        SkyKind.Fog -> R.string.wx_fog
        SkyKind.Cloudy -> R.string.sky_cloudy
        SkyKind.Clear -> R.string.wx_clear
    },
)

/** Значок подписи: тот же значок погоды, что на ленте «По часам». */
internal data class CaptionGlyph(val condition: Condition, val isDay: Boolean = true, val wet: Boolean = false, val drizzle: Boolean = false)

internal fun skyGlyph(sky: SkyToday): CaptionGlyph = CaptionGlyph(
    condition = when (sky.kind) {
        SkyKind.Storm -> Condition.Storm
        SkyKind.Snow -> Condition.Snow
        SkyKind.Rain -> Condition.Rain
        SkyKind.Fog -> Condition.Fog
        SkyKind.Cloudy -> if (sky.partly) Condition.Partly else Condition.Cloudy
        SkyKind.Clear -> Condition.Clear
    },
    isDay = sky.isDay,
    wet = sky.stormWet,
    drizzle = sky.drizzle,
)

/** Метка строки показателей, ушедшей столбиком: проверка вёрстки считает это находкой при обычном шрифте. */
internal const val CAPTIONS_STACKED_TAG = "captions-stacked"

/** Размер значков строки: у влажности, ветра и осадков одинаковый, чтобы стояли на одной оси (Дима 16.12.2026). */
private val CAPTION_ICON_SIZE = 20.dp

/**
 * Один показатель строки под температурой: значок и подпись рядом. [description] читает экран вместо подписи (полная фраза
 * со словом: «Влажность 88 %»). [hue]: оттенок значка ([CaptionTints]). [wide]: подпись из слов, она стоит под значком
 * и переносится на две-три строки, если не помещается в треть.
 */
internal class Caption(
    val icon: LineIcon,
    val hue: DataHue,
    val text: String,
    val description: String,
    val wide: Boolean = false,
    /** Какую страницу подробностей открывает нажатие (с 0.8.70); пусто: показатель не нажимается. */
    val metric: Metric? = null,
    /** Капля «уровень влажности»: доля заполнения 0…1 (Дима 01.12.2026); пусто: капля без уровня. */
    val level: Float? = null,
    /** Значок погоды вместо контурного, чтобы дождь, снег и облака везде выглядели одинаково ([SmallWeatherGlyph]). */
    val glyph: CaptionGlyph? = null,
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
        // Значок рядом с цифрой в одну строку, пока в ней помещаются все значки, цифры и слова об осадках: сначала равными
        // третями, длинным словам колонка шире (S25 Ultra, 360 dp, «Ganztägig», 24.12.2026), в тесноте с меньшими полями.
        // Сперва фраза целиком в одну строку («Die ganze Nacht», 31.12.2026), не вошла так: переносится по словам.
        // Не вошло и так (или крупный шрифт): столбиками (17.12.2026: «14 км/» на окне 320 dp).
        val measurer = rememberTextMeasurer()
        val available = with(LocalDensity.current) { (maxWidth - 2.dp).roundToPx() }
        var padding = CAPTION_SIDE_PADDING
        var columns: List<Int>? = null
        if (!largeFont()) {
            for ((wholePhrase, sides) in CAPTION_TRIES) {
                padding = sides
                columns = captionColumns(items.map { captionSideWidth(it, measurer, text, sides, wholePhrase) }, available)
                if (columns != null) break
            }
        }
        CaptionLayout(items, text, divider, columns.takeUnless { sharedStacked(columns == null) }, padding, onOpen)
    }
}

/**
 * Ширины колонок (px) для показателей, которым нужно [needs]: равные, пока все помещаются; тому, кому нужно больше,
 * ровно столько, остальные делят остаток поровну. Пусто, если нужное вместе шире [available].
 */
internal fun captionColumns(needs: List<Int>, available: Int): List<Int>? {
    if (needs.isEmpty() || needs.sum() > available) return null
    val widths = IntArray(needs.size)
    var rest = available
    var open = needs.indices.toList()
    while (open.isNotEmpty()) {
        val level = rest / open.size
        val over = open.filter { needs[it] > level }
        if (over.isEmpty()) {
            open.forEach { widths[it] = level }
            break
        }
        over.forEach {
            widths[it] = needs[it]
            rest -= needs[it]
        }
        open = open - over.toSet()
    }
    return widths.toList()
}

/** Общий вид строк показателей на соседних страницах («сегодня» и «завтра»): какие из них не вошли в одну строку. */
internal class CaptionsShare {
    val stacked = mutableStateMapOf<Any, Boolean>()
}

internal val LocalCaptionsShare = staticCompositionLocalOf<CaptionsShare?> { null }

/**
 * Столбиками ли эта строка: сама не вошла ([own]) или не вошла строка соседней страницы. Иначе страницы были бы разной
 * высоты и под низкой оставалась бы дыра (S25 Ultra, 24.12.2026).
 */
@Composable
private fun sharedStacked(own: Boolean): Boolean {
    val share = LocalCaptionsShare.current ?: return own
    val key = remember { Any() }
    SideEffect { share.stacked[key] = own }
    DisposableEffect(share) { onDispose { share.stacked.remove(key) } }
    return own || share.stacked.any { it.value }
}

/**
 * Сколько места (px) нужно показателю со значком слева: отступы, значок, промежуток и текст (у слов при [wholePhrase]
 * вся фраза в одну строку, иначе самое длинное слово).
 */
@Composable
private fun captionSideWidth(item: Caption, measurer: TextMeasurer, color: Color, padding: Dp, wholePhrase: Boolean): Int {
    val style = captionStyle(item, color)
    val textPx = if (item.wide && !wholePhrase) {
        item.text.split(' ').maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
    } else {
        measurer.measure(item.text, style, softWrap = false, maxLines = 1).size.width
    }
    // Запас 2 dp: на самой границе дробная ширина текста давала перенос «14 / км/ч» (окно 380 dp, шрифт 1,3).
    return with(LocalDensity.current) { (padding * 2 + CAPTION_ICON_SIZE + CAPTION_ICON_GAP + 2.dp).roundToPx() } + textPx
}

/** Показатели строкой в колонках [columns] или, без них, столбиками: цифры со значком сверху, слова об осадках строкой ниже. */
@Composable
private fun CaptionLayout(
    items: List<Caption>,
    text: Color,
    divider: Color,
    columns: List<Int>?,
    padding: Dp,
    onOpen: (Metric) -> Unit,
) {
    if (columns == null) {
        // Столбиками (крупный шрифт или тесно): цифры колонками, значок над значением; слова об осадках строкой ниже во всю ширину,
        // в трети ширины «Tagsüber» рвалось посреди слова, а «Днём и после обеда» обрезалось (стенд 12.12.2026).
        val (wide, narrow) = items.partition { it.wide }
        Column(Modifier.fillMaxWidth().testTag(CAPTIONS_STACKED_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                narrow.forEachIndexed { index, item ->
                    if (index > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(divider))
                    CaptionItem(item, text, stacked = true, CAPTION_SIDE_PADDING, Modifier.weight(1f), onOpen)
                }
            }
            wide.forEach { CaptionItem(it, text, stacked = false, CAPTION_SIDE_PADDING, Modifier.fillMaxWidth(), onOpen) }
        }
        return
    }
    // Обычный шрифт: три равные трети (решение Димы 13.12.2026), пока помещаются. Значки всех трёх стоят слева от текста на одной оси
    // по центру высоты (Дима 16.12.2026); слова об осадках переносятся на 2–3 строки, значок остаётся посередине.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { index, item ->
            if (index > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(divider))
            CaptionItem(item, text, stacked = false, padding, Modifier.weight(columns[index].toFloat()), onOpen)
        }
    }
}

/** Один показатель: значок и цифра (или слова) рядом, при [stacked] значок над значением. Нажатие открывает его страницу. */
@Composable
private fun CaptionItem(item: Caption, text: Color, stacked: Boolean, padding: Dp, modifier: Modifier, onOpen: (Metric) -> Unit) {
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
        .padding(horizontal = if (stacked) CAPTION_TIGHT_PADDING else padding, vertical = 6.dp)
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

/** Значок показателя: ожидаемая погода значком погоды, остальное контуром с оттенком. */
@Composable
private fun CaptionIcon(item: Caption) {
    val palette = LocalPogodaPalette.current
    val tint = CaptionTints.icon(palette.ink, palette.smoke, item.hue, palette.infoBackdrop)
    if (item.glyph != null) {
        SmallWeatherGlyph(
            condition = item.glyph.condition,
            isDay = item.glyph.isDay,
            wet = item.glyph.wet,
            size = CAPTION_ICON_SIZE,
            drizzle = item.glyph.drizzle,
        )
    } else {
        LineIconView(
            item.icon,
            CAPTION_ICON_SIZE,
            tint,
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
        style = captionStyle(item, color),
        textAlign = TextAlign.Center,
        maxLines = if (item.wide) 3 else if (large) 2 else 1,
        onTextLayout = onLayout,
    )
}

/** Стиль цифры или слов показателя. */
private fun captionStyle(item: Caption, color: Color) = if (item.wide) {
    TextRole.body(color)
} else {
    TextRole.value(color)
}

/** Отступ показателя слева и справа, когда значок стоит рядом с цифрой. */
private val CAPTION_SIDE_PADDING = 6.dp

/** То же в тесной строке и при столбиках. */
private val CAPTION_TIGHT_PADDING = 4.dp

/** По порядку: фраза целиком или по словам, обычные поля или тесные. */
private val CAPTION_TRIES = listOf(
    true to CAPTION_SIDE_PADDING,
    true to CAPTION_TIGHT_PADDING,
    false to CAPTION_SIDE_PADDING,
    false to CAPTION_TIGHT_PADDING,
)

/** Промежуток между значком и цифрой. */
private val CAPTION_ICON_GAP = 5.dp
