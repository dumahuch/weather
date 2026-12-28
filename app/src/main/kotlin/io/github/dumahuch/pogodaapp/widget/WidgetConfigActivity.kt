package io.github.dumahuch.pogodaapp.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaColors
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.forecast.PageTitle
import io.github.dumahuch.pogodaapp.ui.forecast.percentText
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.settings.Segmented
import io.github.dumahuch.pogodaapp.ui.sky.SkyBackgroundSnapshot
import io.github.dumahuch.pogodaapp.ui.sky.SkySnapshotStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Настройка виджета при добавлении (и позже, виджет объявлен «reconfigurable», доска 16 макета): сверху сам виджет в своём
 * размере, он меняется вместе с выбором; сколько сведений, фон «Небо», «Стекло» или «Без фона», затемнение неба или
 * плотность стекла и набор значков (на небе значка нет). Переключатели те же, что в настройках приложения.
 * Выбор хранится для каждого виджета отдельно ([WidgetStyleStore]). Если человек вышел без «Готово», система не добавляет
 * виджет. Окно открывает лаунчер, поэтому активность объявлена доступной снаружи (только для действия настройки).
 *
 * Фон окна: небо по сохранённому прогнозу, нарисованное в крупном размере (снимок приложения для этого мал: 96 px), форма лежит на стеклянной панели цветов снимка.
 * Без прогноза (приложение ещё не открывали) вместо ровной голубой заливки окна рисуется градиент неба.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        // Окно открыто снаружи (его зовёт лаунчер, но может и чужое приложение): чужой или выдуманный номер не принимаем.
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || !isOurWidget(widgetId)) {
            finish()
            return
        }
        val snapshot = SkySnapshotStorage.load(this)
        val palette = snapshot?.palette ?: PogodaPalette.Neutral
        // Значки системных панелей: тёмные при тёмном тексте (светлое небо), светлые при светлом.
        val bars = if (palette.darkInk) {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        } else {
            SystemBarStyle.dark(Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val store = WidgetStyleStore(this)
        val appIcons = AppSettings(PreferencesSettingsStorage(this)).iconStyle.value
        setContent {
            PogodaTheme {
                ConfigScreen(widgetId, initial = store.read(widgetId), appIcons = appIcons, palette = palette) { style ->
                    store.write(widgetId, style)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                    WidgetUpdater.renderInBackground(this, intArrayOf(widgetId))
                    finish()
                }
            }
        }
    }
}

/** Небо для фона окна по сохранённому прогнозу или пусто (прогноза нет, небо не нарисовалось): тогда виден градиент. */
private fun renderSky(context: Context): ImageBitmap? = try {
    val metrics = context.resources.displayMetrics
    val height = (SKY_WIDTH * metrics.heightPixels.toFloat() / metrics.widthPixels).roundToInt().coerceAtLeast(1)
    SkyBackgroundSnapshot(context).renderLarge(SKY_WIDTH, height)?.asImageBitmap()
} catch (e: RuntimeException) {
    Log.w("PogodaWidget", "Не удалось нарисовать небо для окна настройки", e)
    null
}

/** Ширина неба окна настройки в пикселях: на экран в 1080 px это растяжение 2,5 раза, без видимой зернистости. */
private const val SKY_WIDTH = 432

/** Номер выдан системой одному из наших виджетов (в том числе только что добавляемому, пока он ждёт настройки). */
private fun Context.isOurWidget(widgetId: Int): Boolean =
    widgetId in AppWidgetManager.getInstance(this).getAppWidgetIds(ComponentName(this, WeatherWidgetProvider::class.java))

/** Небо приложения на весь экран (без снимка градиент неба) и форма поверх него цветами палитры этого неба. */
@Composable
private fun ConfigScreen(
    widgetId: Int,
    initial: WidgetStyle,
    appIcons: WeatherIconStyle,
    palette: PogodaPalette,
    onDone: (WidgetStyle) -> Unit,
) {
    val context = LocalContext.current
    // Небо рисуется заново в крупном размере: 96-пиксельный снимок на весь экран давал квадраты (Дима, 11.12.2026).
    val sky by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.Default) { renderSky(context) } }
    Box(modifier = Modifier.fillMaxSize().background(PogodaColors.SkyBrush)) {
        sky?.let {
            Image(bitmap = it, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium, modifier = Modifier.fillMaxSize())
        }
        CompositionLocalProvider(LocalContentColor provides palette.ink, LocalPogodaPalette provides palette) {
            ConfigForm(widgetId, initial, appIcons, palette, onDone)
        }
    }
}

@Composable
private fun ConfigForm(widgetId: Int, initial: WidgetStyle, appIcons: WeatherIconStyle, palette: PogodaPalette, onDone: (WidgetStyle) -> Unit) {
    var style by remember { mutableStateOf(initial.copy(icons = initial.icons ?: appIcons)) }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.widget_config_title), date = null)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Preview(widgetId, style)
            ConfigPanel(style, palette) { style = it }
        }
        Button(
            // Набор значков запоминается, только если он отличается от общего в настройках приложения.
            onClick = { onDone(style.copy(icons = style.icons?.takeIf { it != appIcons })) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DoneFill, contentColor = ComposeColor.White),
            // Кромка отделяет тёмную кнопку от ночного неба.
            border = BorderStroke(1.dp, palette.glassLine),
        ) {
            Text(stringResource(R.string.widget_done), style = pogodaText(15f, 600, color = ComposeColor.White))
        }
    }
}

/** Виджет в своём размере на нейтральной подложке (обои телефона приложению недоступны); крупный уменьшен, чтобы влезал. */
@Composable
private fun Preview(widgetId: Int, style: WidgetStyle) {
    val context = LocalContext.current
    // Пока рисуется новая картинка, остаётся прежняя.
    val picture by produceState<Pair<ImageBitmap, WidgetFrame>?>(null, style) {
        value = withContext(Dispatchers.Default) { renderPreview(context, widgetId, style) } ?: value
    }
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * PREVIEW_SHARE).toDp() }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PANEL_RADIUS))
            .background(PreviewBack)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        picture?.let { (image, frame) ->
            val k = minOf(1f, this.maxWidth.value / frame.widthDp, maxHeight.value / frame.heightDp)
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.size((frame.widthDp * k).dp, (frame.heightDp * k).dp),
            )
        }
    }
}

private fun renderPreview(context: Context, widgetId: Int, style: WidgetStyle): Pair<ImageBitmap, WidgetFrame>? = try {
    val updater = WidgetUpdater(context.applicationContext)
    val frame = updater.frame(widgetId)
    updater.bitmap(updater.model(), frame, style).asImageBitmap() to frame
} catch (e: RuntimeException) {
    Log.w("PogodaWidget", "Не удалось нарисовать виджет для окна настройки", e)
    null
}

/** Переключатели на стеклянной панели. */
@Composable
private fun ConfigPanel(style: WidgetStyle, palette: PogodaPalette, onChange: (WidgetStyle) -> Unit) {
    val panel = RoundedCornerShape(PANEL_RADIUS)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(panel)
            .background(palette.glass)
            .border(1.dp, palette.glassLine, panel)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label(stringResource(R.string.widget_detail_title))
        Segmented(
            labels = listOf(R.string.widget_detail_minimum, R.string.widget_detail_normal, R.string.widget_detail_full).map { stringResource(it) },
            selected = style.detail.ordinal,
            onSelect = { onChange(style.copy(detail = WidgetDetail.fromIndex(it))) },
        )
        Label(stringResource(R.string.widget_bg_title))
        Segmented(
            labels = listOf(R.string.widget_bg_sky, R.string.widget_bg_glass, R.string.widget_bg_none).map { stringResource(it) },
            selected = style.background.ordinal,
            onSelect = { onChange(style.copy(background = WidgetBackground.entries[it])) },
        )
        when (style.background) {
            WidgetBackground.Sky -> PercentSlider(R.string.widget_shade, style.shade, WidgetStyle.MIN_SHADE, WidgetStyle.MAX_SHADE, palette) {
                onChange(style.copy(shade = it))
            }
            WidgetBackground.Glass -> PercentSlider(R.string.widget_opacity, style.opacity, WidgetStyle.MIN_OPACITY, WidgetStyle.MAX_OPACITY, palette) {
                onChange(style.copy(opacity = it))
            }
            WidgetBackground.None -> Unit
        }
        if (style.background != WidgetBackground.Sky) {
            Label(stringResource(R.string.widget_icon_title))
            Segmented(
                labels = listOf(R.string.widget_icon_glass, R.string.widget_icon_outline).map { stringResource(it) },
                selected = if (style.icons == WeatherIconStyle.Outline) 1 else 0,
                onSelect = { onChange(style.copy(icons = if (it == 1) WeatherIconStyle.Outline else WeatherIconStyle.Glass)) },
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = pogodaText(14f, 600), modifier = Modifier.padding(top = 4.dp).semantics { heading() })
}

/** Движок с названием слева и процентом справа. */
@Composable
private fun PercentSlider(title: Int, value: Int, from: Int, to: Int, palette: PogodaPalette, onChange: (Int) -> Unit) {
    val name = stringResource(title)
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(name, style = pogodaText(14f, 600))
        Text(percentText(value), style = pogodaText(14f, 500))
    }
    val state = remember(title) { SliderState(value.toFloat(), 0, from.toFloat()..to.toFloat()) }
    Slider(
        state = state,
        onValueChange = {
            state.value = it
            onChange(it.roundToInt())
        },
        modifier = Modifier.semantics { contentDescription = name },
        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent, inactiveTrackColor = palette.accentSoft),
    )
}

/** Скругление панели с настройками: как у карточек приложения. */
private val PANEL_RADIUS = 24.dp

/** Подложка под виджетом и тёмная заливка кнопки «Готово». */
private val PreviewBack = Brush.verticalGradient(listOf(ComposeColor(0xFF4A5C78), ComposeColor(0xFF232C3D)))
private val DoneFill = ComposeColor(0xFF14202E)

/** Наибольшая доля высоты окна под картинку виджета. */
private const val PREVIEW_SHARE = 0.34f
