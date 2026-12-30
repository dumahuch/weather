package io.github.dumahuch.pogodaapp.ui.map

import android.net.ConnectivityManager
import android.view.WindowInsetsController
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import io.github.dumahuch.pogodaapp.tour.TourTarget
import io.github.dumahuch.pogodaapp.ui.CapsuleShape
import io.github.dumahuch.pogodaapp.ui.Radius
import io.github.dumahuch.pogodaapp.ui.TextRole
import io.github.dumahuch.pogodaapp.ui.fitsRadarCard
import io.github.dumahuch.pogodaapp.ui.isShortMapWindow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.dumahuch.pogodaapp.AppVersion
import io.github.dumahuch.pogodaapp.R
import io.github.dumahuch.pogodaapp.forecast.sentenceCase
import io.github.dumahuch.pogodaapp.map.MapTimeline
import io.github.dumahuch.pogodaapp.ui.LocalPogodaPalette
import io.github.dumahuch.pogodaapp.ui.components.LineIcon
import io.github.dumahuch.pogodaapp.ui.components.LineIconView
import io.github.dumahuch.pogodaapp.ui.components.LineIcons
import io.github.dumahuch.pogodaapp.ui.components.LocalGlass
import io.github.dumahuch.pogodaapp.ui.components.Scene
import io.github.dumahuch.pogodaapp.ui.components.SceneAction
import io.github.dumahuch.pogodaapp.ui.components.SceneCard
import io.github.dumahuch.pogodaapp.ui.components.bottomContentPadding
import io.github.dumahuch.pogodaapp.ui.components.glassButton
import io.github.dumahuch.pogodaapp.ui.components.glassCard
import io.github.dumahuch.pogodaapp.ui.dimmed
import io.github.dumahuch.pogodaapp.ui.focusRing
import io.github.dumahuch.pogodaapp.ui.tour.tourAnchor
import io.github.dumahuch.pogodaapp.weather.Place
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Вкладка «Карта» (0.8.0): тёмная подложка basemap.de, облака ICON-D2 и дождь DWD, температура и ветер ICON-D2, метка
 * места. Слева сверху плашка с названием слоя. Над панелью времени слева легенда слоя, справа (от нижнего края вверх,
 * чтобы дотягиваться на больших экранах) кнопка «моё место», отделённая просветом, и над ней четыре слоя. Внизу стеклянная панель со
 * временем, кнопкой «играть» и шкалой. Цвета свои, тёмные ([MapPalette]): их задаёт тот, кто
 * показывает экран.
 *
 * [skyDarkInk] нужен, чтобы при уходе с карты вернуть системным значкам цвет неба: на карте они всегда светлые.
 */
@Composable
fun MapScreen(place: Place?, skyDarkInk: Boolean, wifiOnly: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val model: MapViewModel = viewModel {
        val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        MapViewModel(
            userAgent = "PogodaApp/${AppVersion.read(context).name}",
            cacheRoot = mapCacheRoot(context),
            modelRoot = mapModelRoot(context),
            metered = { connectivity?.isActiveNetworkMetered ?: true },
        )
    }
    val state by model.state.collectAsStateWithLifecycle()
    val images by model.images.collectAsStateWithLifecycle()
    var locate by remember { mutableIntStateOf(0) }
    var baseFailed by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }

    // Настройка ставится до onShown: по ней решается, качать ли кадры суток заранее.
    SideEffect { model.setWifiOnly(wifiOnly) }
    DisposableEffect(model) {
        model.setWifiOnly(wifiOnly)
        model.onShown()
        MapCacheJobs.scheduleCleanup(context)
        MapPreloadJobs.markShown(context)
        MapPreloadJobs.sync(context)
        onDispose { model.onHidden() }
    }
    LightBarIcons(restoreDark = skyDarkInk)

    Box(modifier.fillMaxSize().background(MapBackground)) {
        MapLibreHost(
            images = images,
            layer = state.layer,
            place = place,
            locateRequests = locate,
            onFailed = { baseFailed = true },
            modifier = Modifier.fillMaxSize(),
        )
        MapControls(
            state = state,
            zone = zone,
            baseFailed = baseFailed,
            canLocate = place != null,
            onLocate = { locate++ },
            onLayer = model::selectLayer,
            onRetry = model::retry,
            onPlay = model::togglePlay,
            onTime = model::scrubTo,
            onSettled = model::scrubEnd,
        )
    }
}

/**
 * Всё, что лежит поверх подложки: плашка слоя, легенда, кнопки и панель времени. Отдельно от [MapLibreHost], чтобы
 * проверка вёрстки рисовала это без карты и сети.
 */
@Composable
internal fun BoxScope.MapControls(
    state: MapUiState,
    zone: ZoneId,
    baseFailed: Boolean,
    canLocate: Boolean,
    onLocate: () -> Unit,
    onLayer: (MapLayer) -> Unit,
    onRetry: () -> Unit,
    onPlay: () -> Unit,
    onTime: (Instant) -> Unit,
    onSettled: () -> Unit,
) {
    BoxWithConstraints(Modifier.matchParentSize()) {
        val short = isShortMapWindow(maxHeight.value, LocalDensity.current.fontScale)
        // Карточке «Радар молчит» нужно место: в невысоком окне вместо неё остаётся строка состояния.
        val silent = fitsRadarCard(maxHeight.value, LocalDensity.current.fontScale) && radarSilent(state, baseFailed)
        val panel: @Composable () -> Unit = {
            val status = mapStatus(state, baseFailed).takeUnless { silent }
            TimePanel(
                state = state,
                zone = zone,
                status = statusText(status, state),
                runLine = runText(state, zone),
                onRetry = if (status?.retryable == true) onRetry else null,
                onPlay = onPlay,
                onTime = onTime,
                onSettled = onSettled,
            )
        }
        val layerName: @Composable () -> Unit = {
            LayerName(
                layer = state.layer,
                modifier = Modifier.statusBarsPadding().padding(horizontal = MapSides, vertical = 8.dp),
            )
        }
        if (short) {
            // Низкое окно (почти квадратный внешний экран, узкий телефон с крупным шрифтом): столбец кнопок не оставлял
            // панели времени места. Кнопки встают в ряд, легенда лежит под названием слоя, панель прокручивается, если не входит.
            Column(Modifier.fillMaxSize()) {
                layerName()
                MapLegend(state.layer, Modifier.padding(horizontal = MapSides), horizontal = true)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                    Column(Modifier.padding(start = MapSides, end = MapSides, bottom = bottomContentPadding())) {
                        MapButtons(state.layer, canLocate, onLocate, onLayer, inRow = true)
                        Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { panel() }
                    }
                }
            }
        } else if (silent) {
            // Карточка занимает середину, поэтому кнопки встают в ряд, как в низком окне.
            Column(Modifier.fillMaxSize()) {
                layerName()
                MapLegend(state.layer, Modifier.padding(horizontal = MapSides), horizontal = true)
                Box(Modifier.weight(1f).fillMaxWidth().padding(MapSides), contentAlignment = Alignment.Center) {
                    SceneCard(
                        Scene.Radar,
                        stringResource(R.string.radar_silent_title),
                        stringResource(R.string.radar_silent_text),
                        primary = SceneAction(stringResource(R.string.retry), onRetry),
                        shrinkPicture = true,
                    )
                }
                Column(Modifier.padding(start = MapSides, end = MapSides, bottom = bottomContentPadding())) {
                    MapButtons(state.layer, canLocate, onLocate, onLayer, inRow = true)
                    panel()
                }
            }
        } else {
            layerName()
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = MapSides, end = MapSides, bottom = bottomContentPadding()),
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                    MapLegend(state.layer)
                    Spacer(Modifier.weight(1f))
                    MapButtons(state.layer, canLocate, onLocate, onLayer)
                }
                panel()
            }
        }
    }
}

/** На тёмной карте значки строки состояния и панели жестов светлые; при уходе с карты их цвет снова как у неба. */
@Composable
private fun LightBarIcons(restoreDark: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, restoreDark) {
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        view.windowInsetsController?.setSystemBarsAppearance(0, mask)
        onDispose { view.windowInsetsController?.setSystemBarsAppearance(if (restoreDark) mask else 0, mask) }
    }
}

@Composable
private fun statusText(status: MapStatus?, state: MapUiState): String? = when (status) {
    null -> null
    MapStatus.BaseFailed -> stringResource(R.string.map_base_failed)
    MapStatus.NoConnection -> stringResource(R.string.map_no_connection)
    MapStatus.RadarFailed -> stringResource(R.string.map_radar_failed)
    MapStatus.CloudsFailed -> stringResource(R.string.map_clouds_failed)
    MapStatus.NoData -> stringResource(R.string.map_no_data)
    MapStatus.NoClouds -> stringResource(R.string.map_no_clouds)
    MapStatus.Loading -> stringResource(R.string.map_loading_frames, state.framesDone, state.framesTotal)
}

/** Плашка с названием слоя, слева сверху. */
@Composable
private fun LayerName(layer: MapLayer, modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    Row(modifier.fillMaxWidth()) {
        Text(
            stringResource(layer.label()),
            style = TextRole.captionStrong(palette.ink),
            modifier = Modifier
                .glassButton(CapsuleShape, glass)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/**
 * Кнопки справа над панелью времени: четыре слоя, под ними с просветом [LocateGap] кнопка «моё место», самая нижняя,
 * чтобы она выделялась и до неё было проще дотянуться. [inRow]: в низком окне всё в один ряд, «моё место» правая.
 */
@Composable
private fun MapButtons(layer: MapLayer, canLocate: Boolean, onLocate: () -> Unit, onLayer: (MapLayer) -> Unit, inRow: Boolean = false) {
    val layers: @Composable () -> Unit = {
        LayerButton(MapLayer.CloudsAndRain, LineIcons.Rain, selected = layer == MapLayer.CloudsAndRain, onLayer)
        LayerButton(MapLayer.RainOnly, LineIcons.Drop, selected = layer == MapLayer.RainOnly, onLayer)
        LayerButton(MapLayer.Temperature, LineIcons.Thermometer, selected = layer == MapLayer.Temperature, onLayer)
        LayerButton(MapLayer.Wind, LineIcons.Wind, selected = layer == MapLayer.Wind, onLayer)
    }
    if (inRow) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).tourAnchor(TourTarget.MapLayers), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)) {
            layers()
            Spacer(Modifier.width(4.dp))
            LocateButton(canLocate, onLocate)
        }
    } else {
        // Сдвиг на прозрачное поле кнопки: её видимый край стоит на том же поле, что край панели.
        Column(
            Modifier.offset(x = ButtonInset).tourAnchor(TourTarget.MapLayers),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            layers()
            // Вместе с промежутками столбца получается просвет [LocateGap].
            Spacer(Modifier.height(LocateGap - 8.dp))
            LocateButton(canLocate, onLocate)
        }
    }
}

@Composable
private fun LocateButton(canLocate: Boolean, onLocate: () -> Unit) {
    val locateLabel = stringResource(R.string.map_locate)
    RoundMapButton(
        LineIcons.Locate,
        tint = dimmed(LocalPogodaPalette.current.ink, canLocate),
        modifier = Modifier
            .clickable(enabled = canLocate, role = Role.Button, onClick = onLocate)
            .semantics { contentDescription = locateLabel },
    )
}

/**
 * Круглая кнопка карты, как шестерёнка на «Главной» (решение Димы 22.12.2026, раньше слои были квадратными): видимый круг
 * [ButtonSize], нажимаемая область 48. Нажатие задаёт [modifier]; выбранная [selected] светлая с тёмным значком.
 */
@Composable
private fun RoundMapButton(icon: LineIcon, tint: Color, modifier: Modifier, selected: Boolean = false) {
    val palette = LocalPogodaPalette.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).focusRing(CircleShape).then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(ButtonSize)
                .glassButton(CircleShape, LocalGlass.current)
                .then(if (selected) Modifier.background(palette.ink, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            LineIconView(icon, 20.dp, tint)
        }
    }
}

/** Видимый размер круглых кнопок и прозрачное поле вокруг него внутри нажимаемых 48 dp. */
private val ButtonSize = 44.dp
private val ButtonInset = 2.dp

/** Поля слева и справа, как на остальных экранах. */
private val MapSides = 20.dp

/** Просвет между кнопками слоёв и кнопкой «моё место». */
private val LocateGap = 16.dp

private fun MapLayer.label(): Int = when (this) {
    MapLayer.CloudsAndRain -> R.string.map_layer_clouds_rain
    MapLayer.RainOnly -> R.string.map_layer_rain
    MapLayer.Temperature -> R.string.map_layer_temperature
    MapLayer.Wind -> R.string.map_layer_wind
}

/** Кнопка слоя. */
@Composable
private fun LayerButton(layer: MapLayer, icon: LineIcon, selected: Boolean, onLayer: (MapLayer) -> Unit) {
    val label = stringResource(layer.label())
    RoundMapButton(
        icon,
        tint = if (selected) MapBackground else LocalPogodaPalette.current.ink,
        modifier = Modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = { onLayer(layer) })
            .semantics { contentDescription = label },
        selected = selected,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimePanel(
    state: MapUiState,
    zone: ZoneId,
    status: String?,
    runLine: String?,
    onRetry: (() -> Unit)?,
    onPlay: () -> Unit,
    onTime: (Instant) -> Unit,
    onSettled: () -> Unit,
) {
    val palette = LocalPogodaPalette.current
    val glass = LocalGlass.current
    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("EEE, H:mm", locale) }
    Column(
        Modifier
            .fillMaxWidth()
            .tourAnchor(TourTarget.MapTime)
            .glassCard(RoundedCornerShape(Radius.Large), glass)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
    ) {
        // Справа от времени: сначала то, что не так с кадрами; когда всё в порядке, из какого прогона модели кадры или, у
        // радара, слово «Прогноз». Не помещается рядом (узкое окно, крупный шрифт): уходит строкой ниже целиком.
        val forecast = MapTimeline.isForecast(state.time, state.now)
        val side = status ?: runLine ?: if (forecast) stringResource(R.string.map_forecast) else null
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                sentenceCase(formatter.format(state.time.atZone(zone)), locale),
                style = TextRole.headline(palette.ink).copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(end = 8.dp),
            )
            if (side != null) {
                Text(
                    side,
                    style = TextRole.caption(if (status == null && forecast) palette.accent else palette.ink2),
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .then(if (status != null && onRetry != null) Modifier.clickable(onClick = onRetry) else Modifier),
                )
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val playLabel = stringResource(if (state.playing) R.string.map_pause else R.string.map_play)
            Box(
                Modifier
                    .offset(x = -ButtonInset)
                    .size(48.dp)
                    .clip(CircleShape)
                    .focusRing(CircleShape)
                    .clickable(role = Role.Button, onClick = onPlay)
                    .semantics { contentDescription = playLabel },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(ButtonSize).background(palette.button2, CircleShape), contentAlignment = Alignment.Center) {
                    LineIconView(if (state.playing) LineIcons.Pause else LineIcons.Play, 18.dp, palette.ink)
                }
            }
            TimeRuler(
                time = state.time,
                now = state.now,
                zone = zone,
                description = stringResource(R.string.map_time_scale),
                onTime = onTime,
                onSettled = onSettled,
                modifier = Modifier.weight(1f).padding(start = 8.dp).height(timeRulerHeight()),
            )
        }
        SourceLine(Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

/** «Прогноз модели от 13:00»: из какого прогона ICON-D2 кадры на экране; у чистого радара пусто. */
@Composable
private fun runText(state: MapUiState, zone: ZoneId): String? {
    val run = state.modelRun ?: return null
    if (state.layer == MapLayer.RainOnly && MapTimeline.fromRadar(state.time, state.now)) return null
    return stringResource(R.string.map_model_run, DateTimeFormatter.ofPattern("H:mm").format(run.atZone(zone)))
}

/**
 * Источники у самих данных (условия DWD и BKG): «Quelle: Deutscher Wetterdienst» и «© GeoBasis-DE / BKG (год) CC BY 4.0»,
 * каждый своей строкой, со ссылками на DWD, BKG и текст лицензии. Год это год получения данных (подложка грузится сейчас).
 */
@Composable
private fun SourceLine(modifier: Modifier = Modifier) {
    val palette = LocalPogodaPalette.current
    val links = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
    val year = remember { LocalDate.now().year }
    val text = buildAnnotatedString {
        withLink(LinkAnnotation.Url(DWD_URL, links)) { append("Quelle: Deutscher Wetterdienst") }
        append("\n")
        withLink(LinkAnnotation.Url(BKG_URL, links)) { append("© GeoBasis-DE / BKG $year") }
        append(" ")
        withLink(LinkAnnotation.Url(CC_BY_URL, links)) { append("CC BY 4.0") }
    }
    Text(text, style = TextRole.caption(palette.ink2), modifier = modifier.padding(vertical = 4.dp))
}

private const val DWD_URL = "https://www.dwd.de"
private const val BKG_URL = "https://www.bkg.bund.de"
private const val CC_BY_URL = "https://creativecommons.org/licenses/by/4.0/"
