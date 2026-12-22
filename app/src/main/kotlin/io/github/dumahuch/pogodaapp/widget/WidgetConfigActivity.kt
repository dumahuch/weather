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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.settings.AppSettings
import io.github.dumahuch.pogodaapp.settings.PreferencesSettingsStorage
import io.github.dumahuch.pogodaapp.settings.WeatherIconStyle
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaColors
import io.github.dumahuch.pogodaapp.ui.PogodaPalette
import io.github.dumahuch.pogodaapp.ui.PogodaTheme
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.forecast.PageTitle
import io.github.dumahuch.pogodaapp.ui.pogodaText
import io.github.dumahuch.pogodaapp.ui.settings.GroupHeading
import io.github.dumahuch.pogodaapp.ui.sky.SkyBackgroundSnapshot
import io.github.dumahuch.pogodaapp.ui.sky.SkySnapshotStorage
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Настройка виджета при добавлении (и позже, виджет объявлен «reconfigurable»): сколько сведений (слайдер из трёх делений),
 * фон «Небо», «Стекло» или «Без фона» (затемнение неба или непрозрачность стекла) и набор значков (на небе значка нет).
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
                ConfigScreen(initial = store.read(widgetId), appIcons = appIcons, palette = palette) { style ->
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
            ConfigForm(initial, appIcons, palette, onDone)
        }
    }
}

@Composable
private fun ConfigForm(initial: WidgetStyle, appIcons: WeatherIconStyle, palette: PogodaPalette, onDone: (WidgetStyle) -> Unit) {
    var background by remember { mutableStateOf(initial.background) }
    val opacity = remember {
        SliderState(initial.opacity.toFloat(), 0, WidgetStyle.MIN_OPACITY.toFloat()..WidgetStyle.MAX_OPACITY.toFloat())
    }
    val shade = remember {
        SliderState(initial.shade.toFloat(), 0, WidgetStyle.MIN_SHADE.toFloat()..WidgetStyle.MAX_SHADE.toFloat())
    }
    var detail by remember { mutableStateOf(initial.detail) }
    var icons by remember { mutableStateOf(initial.icons ?: appIcons) }
    val panel = RoundedCornerShape(PANEL_RADIUS)
    val sliderColors = SliderDefaults.colors(
        thumbColor = palette.accent,
        activeTrackColor = palette.accent,
        inactiveTrackColor = palette.accentSoft,
    )
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(stringResource(R.string.widget_config_title), date = null)
        Column(
            // Панель по высоте содержимого (fill = false): с весом по умолчанию она тянулась до кнопки и низ оставался пустым.
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .clip(panel)
                .background(palette.glass)
                .border(1.dp, palette.glassLine, panel)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            GroupHeading(stringResource(R.string.widget_detail_title), first = true)
            DetailSlider(detail, sliderColors, FormSides) { detail = it }
            GroupHeading(stringResource(R.string.widget_bg_title))
            BackgroundOption(R.string.widget_bg_sky, background == WidgetBackground.Sky, palette) { background = WidgetBackground.Sky }
            BackgroundOption(R.string.widget_bg_glass, background == WidgetBackground.Glass, palette) { background = WidgetBackground.Glass }
            BackgroundOption(R.string.widget_bg_none, background == WidgetBackground.None, palette) { background = WidgetBackground.None }
            when (background) {
                WidgetBackground.Sky -> {
                    Text(stringResource(R.string.widget_shade, shade.value.roundToInt()), style = OptionStyle, modifier = FormSides)
                    Slider(state = shade, onValueChange = { shade.value = it }, modifier = FormSides, colors = sliderColors)
                    Text(stringResource(R.string.widget_icons_none_on_sky), style = pogodaText(13f, 400, color = palette.ink2), modifier = FormSides)
                }
                WidgetBackground.Glass -> {
                    Text(stringResource(R.string.widget_opacity, opacity.value.roundToInt()), style = OptionStyle, modifier = FormSides)
                    Slider(state = opacity, onValueChange = { opacity.value = it }, modifier = FormSides, colors = sliderColors)
                }
                WidgetBackground.None -> Unit
            }
            if (background != WidgetBackground.Sky) {
                GroupHeading(stringResource(R.string.settings_icons))
                BackgroundOption(R.string.settings_icons_glass, icons == WeatherIconStyle.Glass, palette) { icons = WeatherIconStyle.Glass }
                BackgroundOption(R.string.settings_icons_outline, icons == WeatherIconStyle.Outline, palette) { icons = WeatherIconStyle.Outline }
            }
        }
        Button(
            onClick = {
                onDone(WidgetStyle(background, opacity.value.roundToInt(), shade.value.roundToInt(), detail, icons.takeIf { it != appIcons }))
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBackground, contentColor = palette.ink),
            // Кромка как у кнопок приложения: заливка кнопки неба слабая, без кромки «Готово» читалось как простой текст.
            border = BorderStroke(1.dp, palette.glassLine),
        ) {
            Text(stringResource(R.string.widget_done), style = pogodaText(15f, 600))
        }
    }
}

/** Слайдер из трёх делений «Минимум, Обычно, Подробно»: подписи под ним, выбранная жирная. */
@Composable
private fun DetailSlider(detail: WidgetDetail, colors: SliderColors, modifier: Modifier, onChange: (WidgetDetail) -> Unit) {
    val labels = listOf(R.string.widget_detail_minimum, R.string.widget_detail_normal, R.string.widget_detail_full)
    val state = remember {
        SliderState(detail.ordinal.toFloat(), WidgetDetail.entries.size - 2, 0f..(WidgetDetail.entries.size - 1).toFloat())
    }
    Column(modifier) {
        Slider(
            state = state,
            onValueChange = {
                state.value = it
                onChange(WidgetDetail.fromIndex(it.roundToInt()))
            },
            colors = colors,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEachIndexed { index, label ->
                Text(stringResource(label), style = pogodaText(13f, if (index == detail.ordinal) 700 else 500))
            }
        }
    }
}

/** Вариант с галочкой у выбранного, как в настройках приложения. */
@Composable
private fun BackgroundOption(label: Int, selected: Boolean, palette: PogodaPalette, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), style = if (selected) pogodaText(16f, 600) else OptionStyle, modifier = Modifier.weight(1f))
        if (selected) LineIconView(LineIcons.Check, 22.dp, palette.accent) else Spacer(Modifier.size(22.dp))
    }
}

/** Поля содержимого панели и стиль строки. */
private val FormSides = Modifier.padding(horizontal = 16.dp)
private val OptionStyle = pogodaText(16f, 500)

/** Скругление панели с настройками: как у карточек приложения. */
private val PANEL_RADIUS = 24.dp
