package io.github.dumahuch.pogodaapp.ui.tour

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.tour.News
import io.github.dumahuch.pogodaapp.tour.NewsItem
import io.github.dumahuch.pogodaapp.tour.TourStep
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneButton
import io.github.dumahuch.pogodaapp.ui.components.SceneFill
import io.github.dumahuch.pogodaapp.ui.components.SceneInk
import io.github.dumahuch.pogodaapp.ui.components.SceneInk2
import io.github.dumahuch.pogodaapp.ui.components.SceneMaxWidth
import io.github.dumahuch.pogodaapp.ui.components.SceneQuiet
import io.github.dumahuch.pogodaapp.ui.components.SceneShape
import io.github.dumahuch.pogodaapp.ui.components.scrollEdgeFade
import io.github.dumahuch.pogodaapp.widget.widgetSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Карточка подсказки: глава и крестик, текст (прокручивается, если не помещается), точки и кнопки. */
@Composable
internal fun TipCard(tip: TourShow.Tip, widget: Painter?, onNext: () -> Unit, onBack: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.sceneSurface().padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(tip.step.chapter), style = TextRole.caption(SceneInk2), modifier = Modifier.weight(1f))
            val label = stringResource(R.string.tour_close)
            // Рисуется 20 dp, нажимается 48: область заходит на поля карточки.
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .requiredSize(48.dp)
                        .clip(CapsuleShape)
                        .clickable(role = Role.Button, onClick = onClose)
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    LineIconView(LineIcons.Close, 20.dp, SceneInk)
                }
            }
        }
        // Каждая подсказка читается с начала, а не с места, до которого домотали прежнюю.
        key(tip.step) {
            val scroll = rememberScrollState()
            Column(
                Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, bottom = true).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tip.step == TourStep.Widget) WidgetSample(widget, WIDGET_WIDTH, Modifier.align(Alignment.CenterHorizontally))
                Text(
                    stringResource(tip.step.title),
                    style = TextRole.headline(SceneInk),
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                )
                Text(stringResource(tip.step.text), style = TextRole.body(SceneInk))
            }
        }
        TipFooter {
            Dots(tip.index, tip.steps.size)
            Row {
                if (tip.index > 0) SceneButton(SceneAction(stringResource(R.string.tour_back), onBack), Color.Transparent, SceneInk)
                SceneButton(SceneAction(stringResource(if (tip.last) R.string.tour_done else R.string.tour_next), onNext), SceneInk, Color.White)
            }
        }
    }
}

/** Точки слева, кнопки справа; вместе не помещаются (узкое окно, крупный шрифт), так точки над кнопками. */
@Composable
private fun TipFooter(content: @Composable () -> Unit) = Layout(content, Modifier.fillMaxWidth()) { (dotsOf, buttonsOf), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val dots = dotsOf.measure(loose)
    val buttons = buttonsOf.measure(loose)
    val gap = FooterGap.roundToPx()
    val width = constraints.maxWidth
    val oneRow = dots.width + gap + buttons.width <= width
    layout(width, if (oneRow) maxOf(dots.height, buttons.height) else dots.height + gap + buttons.height) {
        dots.place(0, if (oneRow) (buttons.height - dots.height) / 2 else gap / 2)
        buttons.place(width - buttons.width, if (oneRow) 0 else dots.height + gap)
    }
}

/** Сколько пройдено: точка на подсказку, нынешняя длиннее; словами для чтения с экрана. */
@Composable
private fun Dots(index: Int, count: Int, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.tour_progress, index + 1, count)
    Row(
        modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { at ->
            Box(Modifier.size(width = if (at == index) 18.dp else 6.dp, height = 6.dp).background(if (at <= index) SceneInk else DotAhead, CapsuleShape))
        }
    }
}

/** Хвостик карточки: повёрнутый квадрат, половина прячется за ней. */
@Composable
internal fun TipTail() {
    Box(Modifier.size(18.dp).rotate(45f).background(SceneFill, RoundedCornerShape(3.dp)))
}

/** «Что нового»: до четырёх новостей с картинкой; [onTour] запускает знакомство. */
@Composable
internal fun NewsCard(news: News, onClose: () -> Unit, onTour: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.widthIn(max = SceneMaxWidth).fillMaxWidth().sceneSurface().padding(start = 16.dp, top = 20.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.news_title),
                style = TextRole.headline(SceneInk),
                modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            Text(stringResource(R.string.news_version, news.version), style = TextRole.caption(SceneInk2))
        }
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).scrollEdgeFade(scroll, bottom = true).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            news.items.forEach { NewsRow(it) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SceneButton(SceneAction(stringResource(R.string.news_ok), onClose), SceneInk, Color.White)
            SceneButton(SceneAction(stringResource(R.string.news_tour), onTour), SceneQuiet, SceneInk)
        }
    }
}

/** Картинка слева от текста; тексту рядом с ней тесно (узкое окно, крупный шрифт), так над ним. */
@Composable
private fun NewsRow(item: NewsItem) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val beside = maxWidth - PictureSize - PictureGap >= NEWS_TEXT_WIDTH * LocalDensity.current.fontScale
    if (beside) {
        Row(horizontalArrangement = Arrangement.spacedBy(PictureGap), verticalAlignment = Alignment.CenterVertically) {
            NewsPicture(item)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { NewsText(item) }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NewsPicture(item)
            NewsText(item)
        }
    }
}

@Composable
@Suppress("UnusedReceiverParameter") // Две строки имеют смысл только столбцом.
private fun ColumnScope.NewsText(item: NewsItem) {
    Text(stringResource(item.title), style = TextRole.value(SceneInk), modifier = Modifier.semantics { heading() })
    Text(stringResource(item.text), style = TextRole.body(SceneInk2))
}

@Composable
private fun NewsPicture(item: NewsItem) {
    Box(Modifier.size(PictureSize).clip(RoundedCornerShape(16.dp)).background(PictureBack), contentAlignment = Alignment.Center) {
        if (item.picture != null) {
            Image(painterResource(item.picture), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            WidgetSample(rememberWidgetSample(), NEWS_WIDGET_WIDTH)
        }
    }
}

/**
 * Настоящий виджет 2×2 с погодой этого телефона, рисуется в фоне; прогноза ещё нет, так картинка из списка виджетов.
 * Пусто, пока не готово: просят заранее, до того как показать ([WidgetSample]).
 */
@Composable
internal fun rememberWidgetSample(): Painter? {
    val context = LocalContext.current
    val fallback = painterResource(R.drawable.widget_preview)
    val sample by produceState<Painter?>(null, context) {
        val picture = withContext(Dispatchers.Default) { widgetSample(context, WIDGET_WIDTH.value.toInt(), WIDGET_HEIGHT.value.toInt()) }
        value = if (picture == null) fallback else BitmapPainter(picture, filterQuality = FilterQuality.High)
    }
    return sample
}

@Composable
private fun WidgetSample(sample: Painter?, width: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(width, width * (WIDGET_HEIGHT / WIDGET_WIDTH))) {
        if (sample != null) Image(sample, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
    }
}

private fun Modifier.sceneSurface(): Modifier = shadow(12.dp, SceneShape).clip(SceneShape).background(SceneFill)

/** Виджет 2×2 на рабочем столе Pixel. */
private val WIDGET_WIDTH = 152.dp
private val WIDGET_HEIGHT = 181.dp
private val NEWS_WIDGET_WIDTH = 70.dp

private val PictureSize = 96.dp
private val PictureGap = 14.dp
private val PictureBack = Color(0xFFE9EFF2)
private val FooterGap = 8.dp
private val DotAhead = Color(0xFFB9C5CD)

/** Уже этой ширины (на единицу размера шрифта) текст рядом с картинкой рвал бы слова. */
private val NEWS_TEXT_WIDTH = 150.dp
